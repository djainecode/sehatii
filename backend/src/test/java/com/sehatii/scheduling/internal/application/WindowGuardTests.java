package com.sehatii.scheduling.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.sehatii.PracticeFixtures;
import com.sehatii.WebTestBase;
import com.sehatii.WebTestSupport;
import com.sehatii.search.internal.readmodel.SearchReadModel;
import com.sehatii.shared.CodedException;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.BiFunction;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * IF-08 with real bookings on a window (slice 5, D2; module map 1.2, section 6.1, L-2). T-3004 and T-3006: an edit or a
 * deactivation of the window racing a booking inside it, on the same doctor. Both go under the doctor's advisory lock,
 * so exactly one wins: either the booking is made and the change is 409 WINDOW_HAS_BOOKINGS, or the window changes and
 * the booking is refused. Never a changed window with a booking left outside it. T-2007 (SQ-07): an edit that waits for
 * the lock counts the booking made by the transaction that held it. The clock is fixed at {@link #NOW}; the slot is the
 * next morning, inside the Tuesday window (09:00 to 12:00).
 */
class WindowGuardTests extends WebTestBase {

    static final Instant NOW = Instant.parse("2027-01-04T08:00:00Z");      // a Monday
    static final Instant SLOT = Instant.parse("2027-01-05T09:00:00Z");     // Tuesday 10:00 in Algiers
    static final int DOCTORS = 10;

    @Autowired
    BookingService booking;

    @Autowired
    SearchReadModel readModel;

    @Autowired
    TransactionTemplate transactions;

    private PracticeFixtures fixtures;

    @BeforeEach
    void fixtures() {
        fixtures = new PracticeFixtures(jdbc, accounts, readModel);
        clock.fixAt(NOW);
    }

    @AfterEach
    void deleteTheDoctors() {
        fixtures.deleteCreated();
    }

    private MockHttpServletResponse perform(MockHttpServletRequestBuilder request, String json, Cookie[] session)
            throws Exception {
        Cookie[] all = new Cookie[session.length + 1];
        all[0] = WebTestSupport.csrfCookie();
        System.arraycopy(session, 0, all, 1, session.length);
        return mvc.perform(request.contentType(MediaType.APPLICATION_JSON).content(json)
                .header(WebTestSupport.CSRF_HEADER, WebTestSupport.CSRF_VALUE).cookie(all)).andReturn().getResponse();
    }

    /** The Tuesday window moved to Wednesday, same times: the slot is no longer inside a window. */
    private MockHttpServletResponse edit(long windowId, Cookie[] session) throws Exception {
        return perform(put("/api/v1/practice/windows/" + windowId),
                "{\"dayOfWeek\": \"WEDNESDAY\", \"startTime\": \"09:00\", \"endTime\": \"12:00\", \"version\": 0}",
                session);
    }

    private MockHttpServletResponse deactivate(long windowId, Cookie[] session) throws Exception {
        return perform(post("/api/v1/practice/windows/" + windowId + "/deactivate"), "{\"version\": 0}", session);
    }

    private Object book(long patient, long offeringId) {
        try {
            return BookingConcurrencyTests.asPatient(patient, () -> booking.bookAsPatient(patient,
                    new PatientBooking(offeringId, null, SLOT, null, UUID.randomUUID())));
        } catch (Throwable t) {
            return t;
        }
    }

    private long tuesdayWindow(long offeringId) {
        return jdbc.queryForObject("select id from practitioner.availability_window where offering_id = ?",
                Long.class, offeringId);
    }

    private int futureOccupying(long offeringId) {
        return jdbc.queryForObject("select count(*) from scheduling.appointment where offering_id = ? and status in"
                + " ('REQUESTED','HELD','CONFIRMED','CHECKED_IN') and end_at > ?", Integer.class, offeringId,
                OffsetDateTime.ofInstant(NOW, ZoneOffset.UTC));
    }

    private String window(long windowId) {
        return jdbc.queryForObject("select day_of_week || ' ' || active || ' ' || version from"
                + " practitioner.availability_window where id = ?", String.class, windowId);
    }

    /** Runs the change and a booking at once for each of ten doctors; half the bookings start 400 ms late. */
    private void race(String name, BiFunction<Long, Cookie[], MockHttpServletResponse> change, int successStatus,
            String changedWindow) throws Exception {
        List<PracticeFixtures.Doctor> doctors = new ArrayList<>();
        List<Long> patients = new ArrayList<>();
        List<Cookie[]> sessions = new ArrayList<>();
        for (int i = 0; i < DOCTORS; i++) {
            PracticeFixtures.Doctor d = fixtures.doctor(name + (char) ('a' + i), "UROLOGY")
                    .inPerson("CABINET", "2501").windowDays(2).create();
            doctors.add(d);
            patients.add(fixtures.patient());
            sessions.add(accounts.session(d.accountId()));
        }
        ExecutorService pool = Executors.newFixedThreadPool(2 * DOCTORS);
        CountDownLatch ready = new CountDownLatch(2 * DOCTORS);
        CountDownLatch go = new CountDownLatch(1);
        try {
            List<Future<Object>> bookings = new ArrayList<>();
            List<Future<MockHttpServletResponse>> changes = new ArrayList<>();
            for (int i = 0; i < DOCTORS; i++) {
                long offering = doctors.get(i).offeringIds().getFirst();
                long windowId = tuesdayWindow(offering);
                long patient = patients.get(i);
                Cookie[] session = sessions.get(i);
                boolean bookingLate = i % 2 == 1;
                bookings.add(pool.submit(() -> {
                    ready.countDown();
                    go.await();
                    if (bookingLate) {
                        Thread.sleep(400);
                    }
                    return book(patient, offering);
                }));
                changes.add(pool.submit(() -> {
                    ready.countDown();
                    go.await();
                    return change.apply(windowId, session);
                }));
            }
            assertThat(ready.await(30, TimeUnit.SECONDS)).isTrue();
            go.countDown();

            int bookingWon = 0;
            int changeWon = 0;
            for (int i = 0; i < DOCTORS; i++) {
                long offering = doctors.get(i).offeringIds().getFirst();
                long windowId = tuesdayWindow(offering);
                Object b = bookings.get(i).get(60, TimeUnit.SECONDS);
                MockHttpServletResponse r = changes.get(i).get(60, TimeUnit.SECONDS);
                if (b instanceof BookingService.Booked) {
                    assertThat(r.getStatus()).as("the booking won: the change is refused").isEqualTo(409);
                    assertThat(r.getContentAsString()).contains("\"code\":\"WINDOW_HAS_BOOKINGS\"")
                            .contains("\"count\":1").contains("\"firstDate\":\"2027-01-05\"");
                    assertThat(window(windowId)).isEqualTo("2 true 0");
                    assertThat(futureOccupying(offering)).isEqualTo(1);
                    bookingWon++;
                } else {
                    assertThat(b).as("the change won: the booking is refused, nothing else")
                            .isInstanceOf(CodedException.class);
                    assertThat(r.getStatus()).isEqualTo(successStatus);
                    assertThat(window(windowId)).isEqualTo(changedWindow);
                    assertThat(futureOccupying(offering)).isZero();
                    changeWon++;
                }
            }
            assertThat(bookingWon + changeWon).isEqualTo(DOCTORS);
            System.out.println(name + " outcomes: " + bookingWon + " booking first, " + changeWon + " change first");
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void t3004_anEditRacingABooking_exactlyOneWins() throws Exception {
        race("Windowraceedit", (windowId, session) -> {
            try {
                return edit(windowId, session);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }, 200, "3 true 1");
    }

    @Test
    void t3006_aDeactivationRacingABooking_exactlyOneWins() throws Exception {
        race("Windowraceoff", (windowId, session) -> {
            try {
                return deactivate(windowId, session);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }, 204, "2 false 1");
    }

    @Test
    void t2007_sq07_anEditWaitingForTheLock_countsTheBookingMadeUnderIt() throws Exception {
        PracticeFixtures.Doctor d = fixtures.doctor("Windowsqseven", "UROLOGY").inPerson("CABINET", "2501")
                .windowDays(2).create();
        long cabinet = d.offeringIds().getFirst();
        long windowId = tuesdayWindow(cabinet);
        Cookie[] session = accounts.session(d.accountId());
        CountDownLatch locked = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            // a transaction takes the doctor's lock, writes a booking inside the window, holds it 1.5 s, commits
            Future<?> holder = pool.submit(() -> transactions.executeWithoutResult(status -> {
                jdbc.query("select pg_advisory_xact_lock(1, ?)", (ResultSetExtractor<Void>) rs -> null,
                        Math.toIntExact(d.doctorId()));
                fixtures.occupy(d, cabinet, SLOT, 20);
                locked.countDown();
                try {
                    Thread.sleep(1500);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }));
            assertThat(locked.await(10, TimeUnit.SECONDS)).isTrue();
            long started = System.nanoTime();
            MockHttpServletResponse r = edit(windowId, session);
            long waitedMs = (System.nanoTime() - started) / 1_000_000;
            holder.get(10, TimeUnit.SECONDS);

            assertThat(waitedMs).as("the edit waited for the lock").isGreaterThanOrEqualTo(1000);
            assertThat(r.getStatus()).isEqualTo(409);
            assertThat(r.getContentAsString()).contains("\"code\":\"WINDOW_HAS_BOOKINGS\"").contains("\"count\":1");
            assertThat(window(windowId)).isEqualTo("2 true 0");
        } finally {
            pool.shutdownNow();
        }
    }
}

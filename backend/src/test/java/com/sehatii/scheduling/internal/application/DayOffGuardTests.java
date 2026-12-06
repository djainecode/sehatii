package com.sehatii.scheduling.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * IF-08 with real bookings on a day off (slice 5, D3; module map 1.2, section 6.1, L-2). T-3016: a day off racing a
 * booking on its date, on the same doctor. Both go under the doctor's advisory lock, so exactly one wins: either the
 * booking is made and the day off is 409 DAY_OFF_HAS_BOOKINGS, or the day off is written and the booking is refused.
 * Never a day off over a booking. The clock is fixed at {@link #NOW}; the slot is the next morning, inside the Tuesday
 * window (09:00 to 12:00).
 */
class DayOffGuardTests extends WebTestBase {

    static final Instant NOW = Instant.parse("2027-01-04T08:00:00Z");      // a Monday
    static final Instant SLOT = Instant.parse("2027-01-05T09:00:00Z");     // Tuesday 10:00 in Algiers
    static final int DOCTORS = 10;

    @Autowired
    BookingService booking;

    @Autowired
    SearchReadModel readModel;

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

    private MockHttpServletResponse dayOff(Cookie[] session) throws Exception {
        Cookie[] all = new Cookie[session.length + 1];
        all[0] = WebTestSupport.csrfCookie();
        System.arraycopy(session, 0, all, 1, session.length);
        return mvc.perform(post("/api/v1/practice/days-off").contentType(MediaType.APPLICATION_JSON)
                .content("{\"from\": \"2027-01-05\", \"to\": \"2027-01-06\"}")
                .header(WebTestSupport.CSRF_HEADER, WebTestSupport.CSRF_VALUE).cookie(all)).andReturn().getResponse();
    }

    private Object book(long patient, long offeringId) {
        try {
            return BookingConcurrencyTests.asPatient(patient, () -> booking.bookAsPatient(patient,
                    new PatientBooking(offeringId, null, SLOT, null, UUID.randomUUID())));
        } catch (Throwable t) {
            return t;
        }
    }

    private int futureOccupying(long doctorId) {
        return jdbc.queryForObject("select count(*) from scheduling.appointment where doctor_id = ? and status in"
                + " ('REQUESTED','HELD','CONFIRMED','CHECKED_IN') and end_at > ?", Integer.class, doctorId,
                OffsetDateTime.ofInstant(NOW, ZoneOffset.UTC));
    }

    private int daysOff(long doctorId) {
        return jdbc.queryForObject("select count(*) from practitioner.day_off where doctor_id = ?", Integer.class,
                doctorId);
    }

    @Test
    void t3016_aDayOffRacingABooking_exactlyOneWins_neverADayOffOverABooking() throws Exception {
        List<PracticeFixtures.Doctor> doctors = new ArrayList<>();
        List<Long> patients = new ArrayList<>();
        List<Cookie[]> sessions = new ArrayList<>();
        for (int i = 0; i < DOCTORS; i++) {
            PracticeFixtures.Doctor d = fixtures.doctor("Dayoffrace" + (char) ('a' + i), "UROLOGY")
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
            List<Future<MockHttpServletResponse>> requests = new ArrayList<>();
            for (int i = 0; i < DOCTORS; i++) {
                long offering = doctors.get(i).offeringIds().getFirst();
                long patient = patients.get(i);
                Cookie[] session = sessions.get(i);
                boolean bookingLate = i % 2 == 1;   // half the bookings start late, so both orders are covered
                bookings.add(pool.submit(() -> {
                    ready.countDown();
                    go.await();
                    if (bookingLate) {
                        Thread.sleep(400);
                    }
                    return book(patient, offering);
                }));
                requests.add(pool.submit(() -> {
                    ready.countDown();
                    go.await();
                    return dayOff(session);
                }));
            }
            assertThat(ready.await(30, TimeUnit.SECONDS)).isTrue();
            go.countDown();

            int bookingWon = 0;
            int dayOffWon = 0;
            for (int i = 0; i < DOCTORS; i++) {
                long doctorId = doctors.get(i).doctorId();
                Object b = bookings.get(i).get(60, TimeUnit.SECONDS);
                MockHttpServletResponse r = requests.get(i).get(60, TimeUnit.SECONDS);
                if (b instanceof BookingService.Booked) {
                    assertThat(r.getStatus()).as("the booking won: the day off is refused").isEqualTo(409);
                    assertThat(r.getContentAsString()).contains("\"code\":\"DAY_OFF_HAS_BOOKINGS\"")
                            .contains("\"count\":1").contains("\"firstDate\":\"2027-01-05\"");
                    assertThat(daysOff(doctorId)).isZero();
                    assertThat(futureOccupying(doctorId)).isEqualTo(1);
                    bookingWon++;
                } else {
                    assertThat(b).as("the day off won: the booking is refused, nothing else")
                            .isInstanceOf(CodedException.class);
                    assertThat(r.getStatus()).isEqualTo(201);
                    assertThat(daysOff(doctorId)).isEqualTo(1);
                    assertThat(futureOccupying(doctorId)).isZero();
                    dayOffWon++;
                }
            }
            assertThat(bookingWon + dayOffWon).isEqualTo(DOCTORS);
            System.out.println("T-3016 outcomes: " + bookingWon + " booking first, " + dayOffWon + " day off first");
        } finally {
            pool.shutdownNow();
        }
    }
}

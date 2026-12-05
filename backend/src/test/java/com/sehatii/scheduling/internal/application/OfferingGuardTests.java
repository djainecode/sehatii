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
 * IF-08 with real bookings (slice 4, D3; module map 1.2, section 6.1, L-2): T-3013, an offering's deactivation refused
 * while it has a booking made through the engine; T-3014, a deactivation racing a booking on the same doctor. Both go
 * under the doctor's advisory lock, so exactly one of them wins: either the booking is made and the deactivation is 409
 * OFFERING_HAS_FUTURE_APPOINTMENTS, or the offering is deactivated and the booking is DOCTOR_NOT_BOOKABLE. Never an
 * inactive offering with a future booking. The clock is fixed at {@link #NOW}; the slot is the next morning.
 */
class OfferingGuardTests extends WebTestBase {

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

    private MockHttpServletResponse deactivate(long offeringId, Cookie[] session) throws Exception {
        Cookie[] all = new Cookie[session.length + 1];
        all[0] = WebTestSupport.csrfCookie();
        System.arraycopy(session, 0, all, 1, session.length);
        return mvc.perform(post("/api/v1/practice/offerings/" + offeringId + "/deactivate")
                .contentType(MediaType.APPLICATION_JSON).header(WebTestSupport.CSRF_HEADER, WebTestSupport.CSRF_VALUE)
                .cookie(all)).andReturn().getResponse();
    }

    private Object book(long patient, long offeringId) {
        try {
            return BookingConcurrencyTests.asPatient(patient, () -> booking.bookAsPatient(patient,
                    new PatientBooking(offeringId, null, SLOT, null, UUID.randomUUID())));
        } catch (Throwable t) {
            return t;
        }
    }

    private int futureOccupying(long offeringId) {
        return jdbc.queryForObject("select count(*) from scheduling.appointment where offering_id = ? and status in"
                + " ('REQUESTED','HELD','CONFIRMED','CHECKED_IN') and end_at > ?", Integer.class, offeringId,
                java.time.OffsetDateTime.ofInstant(NOW, java.time.ZoneOffset.UTC));
    }

    private boolean active(long offeringId) {
        return jdbc.queryForObject("select active from practitioner.offering where id = ?", Boolean.class,
                offeringId);
    }

    @Test
    void t3013_aBookingMadeThroughTheEngine_refusesTheDeactivation() throws Exception {
        PracticeFixtures.Doctor d = fixtures.doctor("Guardbooked", "UROLOGY").inPerson("CABINET", "2501")
                .windowDays(2).create();
        long cabinet = d.offeringIds().getFirst();
        Object booked = book(fixtures.patient(), cabinet);
        assertThat(booked).isInstanceOf(BookingService.Booked.class);

        MockHttpServletResponse response = deactivate(cabinet, accounts.session(d.accountId()));
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getContentAsString()).contains("\"code\":\"OFFERING_HAS_FUTURE_APPOINTMENTS\"")
                .contains("\"count\":1").contains("\"firstDate\":\"2027-01-05\"");
        assertThat(active(cabinet)).isTrue();
        assertThat(jdbc.queryForList("select active from practitioner.availability_window where offering_id = ?",
                Boolean.class, cabinet)).containsOnly(true);
    }

    @Test
    void t3014_aDeactivationRacingABooking_exactlyOneWins_neverAnInactiveOfferingWithABooking() throws Exception {
        List<PracticeFixtures.Doctor> doctors = new ArrayList<>();
        List<Long> patients = new ArrayList<>();
        List<Cookie[]> sessions = new ArrayList<>();
        for (int i = 0; i < DOCTORS; i++) {
            PracticeFixtures.Doctor d = fixtures.doctor("Guardrace" + (char) ('a' + i), "UROLOGY")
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
            List<Future<MockHttpServletResponse>> deactivations = new ArrayList<>();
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
                deactivations.add(pool.submit(() -> {
                    ready.countDown();
                    go.await();
                    return deactivate(offering, session);
                }));
            }
            assertThat(ready.await(30, TimeUnit.SECONDS)).isTrue();
            go.countDown();

            int bookingWon = 0;
            int deactivationWon = 0;
            for (int i = 0; i < DOCTORS; i++) {
                long offering = doctors.get(i).offeringIds().getFirst();
                Object b = bookings.get(i).get(60, TimeUnit.SECONDS);
                MockHttpServletResponse r = deactivations.get(i).get(60, TimeUnit.SECONDS);
                if (b instanceof BookingService.Booked) {
                    assertThat(r.getStatus()).as("the booking won: the deactivation is refused").isEqualTo(409);
                    assertThat(r.getContentAsString()).contains("OFFERING_HAS_FUTURE_APPOINTMENTS");
                    assertThat(active(offering)).isTrue();
                    assertThat(futureOccupying(offering)).isEqualTo(1);
                    bookingWon++;
                } else {
                    assertThat(b).as("the deactivation won: the booking is refused, nothing else")
                            .isInstanceOf(CodedException.class);
                    assertThat(((CodedException) b).code()).isEqualTo("DOCTOR_NOT_BOOKABLE");
                    assertThat(r.getStatus()).isEqualTo(200);
                    assertThat(active(offering)).isFalse();
                    assertThat(futureOccupying(offering)).isZero();
                    deactivationWon++;
                }
            }
            assertThat(bookingWon + deactivationWon).isEqualTo(DOCTORS);
            System.out.println("T-3014 outcomes: " + bookingWon + " booking first, " + deactivationWon
                    + " deactivation first");
        } finally {
            pool.shutdownNow();
        }
    }
}

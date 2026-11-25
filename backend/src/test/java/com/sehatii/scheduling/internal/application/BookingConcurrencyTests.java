package com.sehatii.scheduling.internal.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.sehatii.PracticeFixtures;
import com.sehatii.WebTestBase;
import com.sehatii.scheduling.internal.persistence.AppointmentRepository;
import com.sehatii.search.internal.readmodel.SearchReadModel;
import com.sehatii.shared.Caller;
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
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * T-3100, OP-05 check 3 (NFR-PERF-03; log 6.4; rule L-1; migrations notes 1.3, section 8, item 1; S7-05 A; guide
 * section 9): twenty patients book one slot through the booking engine at once. Exactly one succeeds, nineteen get
 * SLOT_TAKEN, nothing else is thrown (so nothing could become a 500), and the table holds one row. It runs in CI with
 * every {@code mvnw verify} (NFR-TST-01, plan 1.8 P-10).
 *
 * <p>Since slice 7's D1 it goes through the whole engine of SQ-01 (the key, IF-01, IF-07's reads, the grid, the history
 * row), on a fixture doctor with a Tuesday window and twenty patient accounts, each thread with its own patient's
 * security context, as EP-110 gives it. The clock is fixed at {@link #NOW} (IF-19; {@code WebTestBase} restarts it):
 * the slot is the next morning.
 */
class BookingConcurrencyTests extends WebTestBase {

    static final Instant NOW = Instant.parse("2027-01-04T08:00:00Z");      // a Monday
    static final Instant SLOT = Instant.parse("2027-01-05T09:00:00Z");     // Tuesday 10:00 in Algiers
    static final int THREADS = 20;

    @Autowired
    BookingService booking;

    @Autowired
    AppointmentRepository appointments;

    @Autowired
    SearchReadModel readModel;

    private PracticeFixtures fixtures;

    @BeforeEach
    void fixtures() {
        fixtures = new PracticeFixtures(jdbc, accounts, readModel);
    }

    @AfterEach
    void deleteTheDoctor() {
        fixtures.deleteCreated();
    }

    /** Runs {@code work} as this patient, with the authorities the cookie filter gives a PATIENT (S5-27 A). */
    static <T> T asPatient(long accountId, java.util.concurrent.Callable<T> work) throws Exception {
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                new Caller(accountId, "PATIENT"), null, List.of(new SimpleGrantedAuthority("ROLE_PATIENT"),
                        new SimpleGrantedAuthority("APPOINTMENT_BOOK"))));
        try {
            return work.call();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    void t3100_twentyThreadsBookOneSlot_oneSuccess_nineteenSlotTaken_oneRow() throws Exception {
        clock.fixAt(NOW);
        PracticeFixtures.Doctor d = fixtures.doctor("Concurrent", "UROLOGY").inPerson("CABINET", "2501").windowDays(2)
                .create();
        long offering = d.offeringIds().getFirst();
        List<Long> patients = new ArrayList<>();
        for (int i = 0; i < THREADS; i++) {
            patients.add(fixtures.patient());
        }
        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        CountDownLatch ready = new CountDownLatch(THREADS);
        CountDownLatch go = new CountDownLatch(1);
        try {
            List<Future<Object>> futures = new ArrayList<>();
            for (long patient : patients) {
                PatientBooking request = new PatientBooking(offering, null, SLOT, null, UUID.randomUUID());
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    go.await();
                    try {
                        return asPatient(patient, () -> booking.bookAsPatient(patient, request));
                    } catch (Throwable t) {
                        return t;
                    }
                }));
            }
            assertThat(ready.await(30, TimeUnit.SECONDS)).isTrue();
            go.countDown();

            List<BookingService.Booked> successes = new ArrayList<>();
            List<SlotTakenException> slotTaken = new ArrayList<>();
            List<Object> anythingElse = new ArrayList<>();
            for (Future<Object> f : futures) {
                Object outcome = f.get(60, TimeUnit.SECONDS);
                if (outcome instanceof BookingService.Booked b) {
                    successes.add(b);
                } else if (outcome instanceof SlotTakenException e) {
                    slotTaken.add(e);
                } else {
                    anythingElse.add(outcome);
                }
            }

            assertThat(anythingElse).as("no other outcome: nothing that could become a 500").isEmpty();
            assertThat(successes).hasSize(1).allSatisfy(b -> assertThat(b.replay()).isFalse());
            assertThat(slotTaken).hasSize(THREADS - 1)
                    .allSatisfy(e -> assertThat(e.code()).isEqualTo("SLOT_TAKEN"));
            assertThat(appointments.countByDoctorId(d.doctorId())).isEqualTo(1);
            assertThat(jdbc.queryForObject("select count(*) from scheduling.appointment_status_history h join"
                    + " scheduling.appointment a on a.id = h.appointment_id where a.doctor_id = ?", Integer.class,
                    d.doctorId())).as("one history row, the winner's").isEqualTo(1);
            System.out.println("T-3100 outcomes: " + successes.size() + " success, " + slotTaken.size()
                    + " SLOT_TAKEN, " + anythingElse.size() + " other");
        } finally {
            pool.shutdownNow();
        }
    }
}

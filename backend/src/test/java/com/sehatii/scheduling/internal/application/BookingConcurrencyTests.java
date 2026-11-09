package com.sehatii.scheduling.internal.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.sehatii.TestcontainersConfiguration;
import com.sehatii.scheduling.internal.domain.OfferingType;
import com.sehatii.scheduling.internal.persistence.AppointmentRepository;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/**
 * T-3100, OP-05 check 3 (NFR-PERF-03; log 6.4; rule L-1; migrations notes 1.3, section 8, item 1; S7-05 A; guide
 * section 9): twenty threads book one slot through the service at once. Exactly one succeeds, nineteen get
 * SLOT_TAKEN, nothing else is thrown (so nothing could become a 500), and the table holds one row. It runs in
 * CI with every {@code mvnw verify} (NFR-TST-01, plan 1.8 P-10).
 *
 * <p>The clock is fixed (IF-19), so "now" doesn't depend on the day the test runs: the slot is the next morning.
 */
@SpringBootTest
@ActiveProfiles("test")
@Import({ TestcontainersConfiguration.class, BookingConcurrencyTests.FixedTime.class })
class BookingConcurrencyTests {

    static final Instant NOW = Instant.parse("2027-01-04T08:00:00Z");
    static final Instant SLOT = Instant.parse("2027-01-05T09:00:00Z");
    static final long DOCTOR = 3100L;
    static final int THREADS = 20;

    @TestConfiguration(proxyBeanMethods = false)
    static class FixedTime {

        @Bean
        @Primary
        java.time.Clock fixedClock() {
            return java.time.Clock.fixed(NOW, ZoneOffset.UTC);
        }
    }

    @Autowired
    BookingService booking;

    @Autowired
    AppointmentRepository appointments;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void t3100_twentyThreadsBookOneSlot_oneSuccess_nineteenSlotTaken_oneRow() throws Exception {
        jdbc.update("delete from scheduling.appointment where doctor_id = ?", DOCTOR);
        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        CountDownLatch ready = new CountDownLatch(THREADS);
        CountDownLatch go = new CountDownLatch(1);
        try {
            List<Future<Object>> futures = new ArrayList<>();
            for (int i = 0; i < THREADS; i++) {
                long patient = 1000L + i;
                BookingRequest request = new BookingRequest(DOCTOR, 1L, OfferingType.CABINET, SLOT, 30, patient,
                        patient, UUID.randomUUID());
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    go.await();
                    try {
                        return booking.book(request);
                    } catch (Throwable t) {
                        return t;
                    }
                }));
            }
            assertThat(ready.await(30, TimeUnit.SECONDS)).isTrue();
            go.countDown();

            List<Long> successes = new ArrayList<>();
            List<SlotTakenException> slotTaken = new ArrayList<>();
            List<Object> anythingElse = new ArrayList<>();
            for (Future<Object> f : futures) {
                Object outcome = f.get(60, TimeUnit.SECONDS);
                if (outcome instanceof Long id) {
                    successes.add(id);
                } else if (outcome instanceof SlotTakenException e) {
                    slotTaken.add(e);
                } else {
                    anythingElse.add(outcome);
                }
            }

            assertThat(anythingElse).as("no other outcome: nothing that could become a 500").isEmpty();
            assertThat(successes).hasSize(1);
            assertThat(slotTaken).hasSize(THREADS - 1)
                    .allSatisfy(e -> assertThat(e.code()).isEqualTo("SLOT_TAKEN"));
            assertThat(appointments.countByDoctorId(DOCTOR)).isEqualTo(1);
            System.out.println("T-3100 outcomes: " + successes.size() + " success, " + slotTaken.size()
                    + " SLOT_TAKEN, " + anythingElse.size() + " other");
        } finally {
            pool.shutdownNow();
            jdbc.update("delete from scheduling.appointment where doctor_id = ?", DOCTOR);
        }
    }
}

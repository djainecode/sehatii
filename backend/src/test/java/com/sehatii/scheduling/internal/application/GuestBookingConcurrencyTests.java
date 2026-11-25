package com.sehatii.scheduling.internal.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.sehatii.GuestFlow;
import com.sehatii.PracticeFixtures;
import com.sehatii.WebTestBase;
import com.sehatii.search.internal.readmodel.SearchReadModel;
import com.sehatii.shared.CodedException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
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

/**
 * T-3102 (BR-07, DR-06; slice 7 guide, section 2): one phone books guest appointments with several doctors at once,
 * each booking with its own valid proof. The doctors' locks don't serialize them, so BR-07's guarantee is
 * {@code appointment_guest_active_uq}: exactly one booking succeeds, every other one gets
 * GUEST_ACTIVE_APPOINTMENT_EXISTS (from the engine's check, or from the index's name through {@code ConstraintCodes}),
 * nothing else is thrown, and the losers leave no guest profile and their proofs unconsumed (CV-11). The catalog's
 * two bookings are run as ten, to make the race at the index likely.
 */
class GuestBookingConcurrencyTests extends WebTestBase {

    static final Instant NOW = Instant.parse("2027-01-04T08:00:00Z");      // a Monday
    static final Instant SLOT = Instant.parse("2027-01-05T09:00:00Z");     // Tuesday 10:00 in Algiers
    static final int THREADS = 10;

    private static final SecureRandom RANDOM = new SecureRandom();

    @Autowired
    BookingService booking;

    @Autowired
    SearchReadModel readModel;

    private PracticeFixtures fixtures;

    @BeforeEach
    void fixtures() {
        fixtures = new PracticeFixtures(jdbc, accounts, readModel);
    }

    @AfterEach
    void deleteTheDoctors() {
        fixtures.deleteCreated();
    }

    /** A usable proof for the phone, as EP-018 stores it. */
    private String proof(String phoneE164) throws Exception {
        byte[] raw = new byte[32];
        RANDOM.nextBytes(raw);
        jdbc.update("insert into identity.otp_proof (proof_hash, phone, expires_at) values (?, ?, ?)",
                MessageDigest.getInstance("SHA-256").digest(raw), phoneE164,
                OffsetDateTime.ofInstant(clock.instant().plus(Duration.ofMinutes(10)), ZoneOffset.UTC));
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
    }

    @Test
    void t3102_onePhoneBooksTenDoctorsAtOnce_oneSuccess_theRestGuestActiveAppointmentExists() throws Exception {
        clock.fixAt(NOW);
        String phone = guests.newPhone();
        accounts.track(phone, null);
        List<GuestBooking> requests = new ArrayList<>();
        for (int i = 0; i < THREADS; i++) {
            PracticeFixtures.Doctor d = fixtures.doctor("Racing", "UROLOGY").inPerson("CABINET", "2501")
                    .windowDays(2).create();
            requests.add(new GuestBooking(d.offeringIds().getFirst(), null, SLOT, null, UUID.randomUUID(), "Sara",
                    "Haddad", GuestFlow.national(phone), null, proof(phone), "fr"));
        }
        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        CountDownLatch ready = new CountDownLatch(THREADS);
        CountDownLatch go = new CountDownLatch(1);
        try {
            List<Future<Object>> futures = new ArrayList<>();
            for (GuestBooking request : requests) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    go.await();
                    try {
                        return booking.bookAsGuest(request);
                    } catch (Throwable t) {
                        return t;
                    }
                }));
            }
            assertThat(ready.await(30, TimeUnit.SECONDS)).isTrue();
            go.countDown();

            List<BookingService.GuestBooked> successes = new ArrayList<>();
            List<CodedException> active = new ArrayList<>();
            List<Object> anythingElse = new ArrayList<>();
            for (Future<Object> f : futures) {
                Object outcome = f.get(60, TimeUnit.SECONDS);
                if (outcome instanceof BookingService.GuestBooked b) {
                    successes.add(b);
                } else if (outcome instanceof CodedException e && "GUEST_ACTIVE_APPOINTMENT_EXISTS".equals(e.code())) {
                    active.add(e);
                } else {
                    anythingElse.add(outcome);
                }
            }

            assertThat(anythingElse).as("no other outcome: nothing that could become a 500").isEmpty();
            assertThat(successes).hasSize(1).allSatisfy(b -> assertThat(b.replay()).isFalse());
            assertThat(active).hasSize(THREADS - 1);
            assertThat(jdbc.queryForObject("select count(*) from scheduling.appointment where guest_phone = ?",
                    Integer.class, phone)).isEqualTo(1);
            assertThat(jdbc.queryForObject("select count(*) from identity.patient_profile where phone = ?",
                    Integer.class, phone)).as("the losers' profiles rolled back").isEqualTo(1);
            assertThat(jdbc.queryForObject("select count(*) from identity.otp_proof where phone = ? and consumed_at"
                    + " is null", Integer.class, phone)).as("the losers' proofs still valid").isEqualTo(THREADS - 1);
            System.out.println("T-3102 outcomes: " + successes.size() + " success, " + active.size()
                    + " GUEST_ACTIVE_APPOINTMENT_EXISTS, " + anythingElse.size() + " other");
        } finally {
            pool.shutdownNow();
        }
    }
}

package com.sehatii.scheduling.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.sehatii.PracticeFixtures;
import com.sehatii.WebTestBase;
import com.sehatii.scheduling.internal.persistence.TransitionStore;
import com.sehatii.search.internal.readmodel.SearchReadModel;
import com.sehatii.shared.Caller;
import com.sehatii.shared.CodedException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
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
import org.springframework.transaction.support.TransactionTemplate;

/**
 * T-3101, two actors on one appointment (S5-37 A; slice 8 guide, section 1): the transitions' conditional update lets
 * one win, and the other gets the 409 that matches what the row became, never a 500 and never a second history row.
 * <ul>
 *   <li>The forced interleaving: the doctor's update holds the row, uncommitted, while the patient's cancel has read
 *       the row as CONFIRMED and waits on it; when the doctor's commits, the patient's update touches nothing, and the
 *       row read again answers INVALID_STATE_TRANSITION with CANCELLED_BY_DOCTOR. This is the zero-rows path the
 *       service can't otherwise be made to take.</li>
 *   <li>The free race: the patient and the doctor cancel ten appointments at once; each appointment has exactly one
 *       winner, one history row naming it, and a status that matches it.</li>
 * </ul>
 * The services are called on their own threads with the authorities the cookie filter gives each role (S5-27 A). The
 * winners publish EV-14, so the test waits for those publications before the clean-up.
 */
class CancellationConcurrencyTests extends WebTestBase {

    static final Instant NOW = Instant.parse("2027-01-04T08:00:00Z");
    static final Instant TUESDAY_9 = Instant.parse("2027-01-05T08:00:00Z");

    @Autowired
    CancellationService cancellations;

    @Autowired
    TransitionStore transitions;

    @Autowired
    TransactionTemplate transactionTemplate;

    @Autowired
    SearchReadModel readModel;

    private PracticeFixtures fixtures;
    private PracticeFixtures.Doctor doctor;

    @BeforeEach
    void fixtures() {
        fixtures = new PracticeFixtures(jdbc, accounts, readModel);
        clock.fixAt(NOW);
        doctor = fixtures.doctor("Race", "UROLOGY").inPerson("CABINET", "2501").create();
    }

    @AfterEach
    void deleteTheDoctor() {
        fixtures.deleteCreated();
    }

    private static <T> T as(long accountId, String role, String authority, Callable<T> work) throws Exception {
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                new Caller(accountId, role), null, List.of(new SimpleGrantedAuthority("ROLE_" + role),
                        new SimpleGrantedAuthority(authority))));
        try {
            return work.call();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private Object patientCancels(long patient, long appointment) {
        try {
            return as(patient, "PATIENT", "APPOINTMENT_MANAGE_OWN", () -> {
                cancellations.cancelForPatient(patient, appointment);
                return "PATIENT";
            });
        } catch (Throwable t) {
            return t;
        }
    }

    private Object doctorCancels(long appointment) {
        try {
            return as(doctor.accountId(), "DOCTOR", "AGENDA_MANAGE", () -> {
                cancellations.cancelForDoctor(doctor.accountId(), appointment, "The cabinet is closed", "127.0.0.1");
                return "DOCTOR";
            });
        } catch (Throwable t) {
            return t;
        }
    }

    private int history(long appointment) {
        return jdbc.queryForObject("select count(*) from scheduling.appointment_status_history where appointment_id"
                + " = ?", Integer.class, appointment);
    }

    private void waitForEv14(long appointment) {
        await().atMost(Duration.ofSeconds(15)).until(() -> jdbc.queryForObject("select count(*) from"
                + " public.event_publication where event_type like '%AppointmentCancelled' and serialized_event ~ ?",
                Integer.class, "\"appointmentId\":" + appointment + "[,}]") == 0);
    }

    @Test
    void t3101_theDoctorsUncommittedUpdateHoldsTheRow_thePatientsTouchesNothing_andAnswersTheNewStatus()
            throws Exception {
        long patient = fixtures.patient();
        long a = fixtures.appointmentFor(doctor, doctor.offeringIds().getFirst(), "CABINET", patient, TUESDAY_9, 20,
                "CONFIRMED");
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch held = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        try {
            Future<Boolean> holder = pool.submit(() -> transactionTemplate.execute(s -> {
                boolean done = transitions.cancelForDoctorSide(a, "DOCTOR", "The cabinet is closed", NOW);
                held.countDown();
                try {
                    release.await(30, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return done;
            }));
            assertThat(held.await(30, TimeUnit.SECONDS)).isTrue();
            Future<Object> patientSide = pool.submit(() -> patientCancels(patient, a));
            // the patient's update is waiting on the doctor's row lock
            await().atMost(Duration.ofSeconds(15)).until(() -> jdbc.queryForObject("select count(*) from"
                    + " pg_stat_activity where wait_event_type = 'Lock' and query like 'update scheduling.appointment"
                    + " set status = ''CANCELLED_BY_PATIENT''%'", Integer.class) == 1);
            release.countDown();
            assertThat(holder.get(30, TimeUnit.SECONDS)).isTrue();

            Object outcome = patientSide.get(30, TimeUnit.SECONDS);
            assertThat(outcome).isInstanceOfSatisfying(CodedException.class, e -> {
                assertThat(e.errorCode().name()).isEqualTo("INVALID_STATE_TRANSITION");
                assertThat(e.params()).containsEntry("currentStatus", "CANCELLED_BY_DOCTOR");
            });
            Map<String, Object> row = jdbc.queryForMap("select status, cancelled_by, cancel_reason from"
                    + " scheduling.appointment where id = ?", a);
            assertThat(row).containsEntry("status", "CANCELLED_BY_DOCTOR").containsEntry("cancelled_by", "DOCTOR")
                    .containsEntry("cancel_reason", "The cabinet is closed");
            assertThat(history(a)).as("the patient's transaction rolled back: no history row of its own").isZero();
        } finally {
            release.countDown();
            pool.shutdownNow();
        }
    }

    @Test
    void t3101_thePatientAndTheDoctorCancelTenAppointmentsAtOnce_oneWinnerEach() throws Exception {
        int count = 10;
        List<Long> patients = new ArrayList<>();
        List<Long> ids = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            long patient = fixtures.patient();
            patients.add(patient);
            ids.add(fixtures.appointmentFor(doctor, doctor.offeringIds().getFirst(), "CABINET", patient,
                    TUESDAY_9.plus(Duration.ofMinutes(20L * i)), 20, "CONFIRMED"));
        }
        ExecutorService pool = Executors.newFixedThreadPool(2 * count);
        CountDownLatch ready = new CountDownLatch(2 * count);
        CountDownLatch go = new CountDownLatch(1);
        try {
            List<Future<Object>> byPatient = new ArrayList<>();
            List<Future<Object>> byDoctor = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                long patient = patients.get(i);
                long a = ids.get(i);
                byPatient.add(pool.submit(() -> {
                    ready.countDown();
                    go.await();
                    return patientCancels(patient, a);
                }));
                byDoctor.add(pool.submit(() -> {
                    ready.countDown();
                    go.await();
                    return doctorCancels(a);
                }));
            }
            assertThat(ready.await(30, TimeUnit.SECONDS)).isTrue();
            go.countDown();

            int patientWins = 0;
            for (int i = 0; i < count; i++) {
                long a = ids.get(i);
                Object p = byPatient.get(i).get(60, TimeUnit.SECONDS);
                Object d = byDoctor.get(i).get(60, TimeUnit.SECONDS);
                List<Object> outcomes = List.of(p, d);
                assertThat(outcomes).as("appointment " + a + ": one winner").filteredOn(o -> o instanceof String)
                        .hasSize(1);
                Object loser = outcomes.stream().filter(o -> !(o instanceof String)).findFirst().orElseThrow();
                assertThat(loser).as("appointment " + a + ": the loser's answer")
                        .isInstanceOfSatisfying(CodedException.class, e -> assertThat(e.errorCode().name())
                                .isEqualTo("INVALID_STATE_TRANSITION"));
                String winner = p instanceof String ? "PATIENT" : "DOCTOR";
                patientWins += winner.equals("PATIENT") ? 1 : 0;
                assertThat(jdbc.queryForObject("select status from scheduling.appointment where id = ?", String.class,
                        a)).isEqualTo(winner.equals("PATIENT") ? "CANCELLED_BY_PATIENT" : "CANCELLED_BY_DOCTOR");
                assertThat(jdbc.queryForList("select actor_kind from scheduling.appointment_status_history where"
                        + " appointment_id = ?", String.class, a)).containsExactly(winner);
            }
            System.out.println("T-3101 outcomes: " + patientWins + " won by the patient, " + (count - patientWins)
                    + " by the doctor, " + count + " losers answered INVALID_STATE_TRANSITION");
        } finally {
            pool.shutdownNow();
            for (long a : ids) {
                waitForEv14(a);
            }
        }
    }
}

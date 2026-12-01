package com.sehatii.notification.internal.delivery;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.sehatii.PracticeFixtures;
import com.sehatii.WebTestBase;
import com.sehatii.search.internal.readmodel.SearchReadModel;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * JB-01, the delivery dispatcher, on an appointment message's row (job catalog 1.2; state diagrams 1.3, DV-02 to
 * DV-04; S5-32 B): T-1302 (DV-02: sent), T-1303 and T-6001 (a failed attempt is due again 1, 5 and 30 minutes after
 * the first, second and third failure, on a set clock), T-1304 (FAILED after the fourth), and T-6002 (the claim's
 * lease stops two runs sending one delivery). The rows are written straight through {@link DeliveryStore}, as the
 * handler writes them, so no handler's first attempt runs; each run is {@link DeliveryDispatcher#dispatchDue}, as the
 * schedule calls it. A run also takes any other row due by the set clock; the tests look at their own rows only.
 */
class DeliveryDispatcherTests extends WebTestBase {

    static final Instant NOW = Instant.parse("2027-01-04T08:00:00Z");

    @Autowired
    SearchReadModel readModel;

    @Autowired
    DeliveryStore deliveries;

    @Autowired
    DeliveryDispatcher jb01;

    @Autowired
    DeliveryAttempts attempts;

    private PracticeFixtures fixtures;

    @BeforeEach
    void fixtures() {
        fixtures = new PracticeFixtures(jdbc, accounts, readModel);
        clock.fixAt(NOW);
        // a run takes at most 100 due rows, the oldest first: rows another test's handler wrote for a recipient its
        // clean-up had already deleted (the handler runs on another thread) mustn't push this test's rows out
        jdbc.update("delete from notification.delivery where status = 'PENDING' and ((recipient_kind = 'ACCOUNT' and"
                + " recipient_id not in (select id from identity.account)) or (recipient_kind = 'PROFILE' and"
                + " recipient_id not in (select id from identity.patient_profile)))");
    }

    @AfterEach
    void deleteTheDoctors() {
        fixtures.deleteCreated();
    }

    /** A verified patient's NT-01 row for a new appointment, due now; the patient's account id and the row's id. */
    private long[] patientRow() {
        PracticeFixtures.Doctor d = fixtures.doctor("Jobone", "UROLOGY").inPerson("CABINET", "2501").windowDays(2)
                .create();
        long patient = fixtures.patient();
        fixtures.verifyEmail(patient);
        long appointment = fixtures.appointmentFor(d, d.offeringIds().getFirst(), "CABINET", patient,
                Instant.parse("2027-01-05T09:00:00Z"), 20, "CONFIRMED");
        long row = deliveries.insertAppointmentMessage("test-" + UUID.randomUUID(), "EMAIL",
                AppointmentMessages.BOOKING_CONFIRMED_PATIENT, "en", "ACCOUNT", patient, appointment, clock.instant())
                .orElseThrow();
        return new long[] { patient, row };
    }

    private Map<String, Object> row(long id) {
        return jdbc.queryForMap("select status, attempts, sent_at, failed_at, last_error from notification.delivery"
                + " where id = ?", id);
    }

    private int attemptsOf(long id) {
        return ((Number) row(id).get("attempts")).intValue();
    }

    private Instant nextAttempt(long id) {
        return jdbc.queryForObject("select next_attempt_at from notification.delivery where id = ?",
                OffsetDateTime.class, id).toInstant();
    }

    @Test
    void jb01_runsEvery30Seconds_withAFixedDelay_soItNeverOverlapsItself() throws Exception {
        Scheduled schedule = DeliveryDispatcher.class.getMethod("run").getAnnotation(Scheduled.class);
        assertThat(schedule.fixedDelayString()).as("S5-41").isEqualTo("PT30S");
        assertThat(schedule.initialDelayString()).isEqualTo("PT30S");
    }

    @Test
    void t1302_aDueRowIsSent_dv02() {
        long[] r = patientRow();
        jb01.dispatchDue();
        assertThat(row(r[1])).containsEntry("status", "SENT").containsEntry("last_error", null);
        assertThat(attemptsOf(r[1])).isEqualTo(1);
        assertThat(mail.to(accounts.emailOf(r[0]))).singleElement().satisfies(m -> {
            assertThat(m.subject()).isEqualTo("Sehatii: your appointment with Dr Test Jobone is confirmed");
            assertThat(m.text()).startsWith("Hello Test,\n\n").contains("Tuesday 05/01/2027 at 10:00 (Algeria time)");
        });
        jb01.dispatchDue();
        assertThat(mail.to(accounts.emailOf(r[0]))).as("a SENT row is never attempted again").hasSize(1);
    }

    @Test
    void t1303_t6001_failedAttemptsAreDueAgainAfter1_5_and30Minutes_andNotBefore() {
        long[] r = patientRow();
        mail.failNext(3);
        Instant at = NOW;
        for (Duration delay : DeliveryAttempts.RETRY_DELAYS) {
            jb01.dispatchDue();
            assertThat(row(r[1])).containsEntry("status", "PENDING");
            assertThat((String) row(r[1]).get("last_error")).isEqualTo("org.springframework.mail.MailSendException");
            assertThat(nextAttempt(r[1])).isEqualTo(at.plus(delay));
            // one second early: not due, not attempted
            clock.fixAt(at.plus(delay).minusSeconds(1));
            int before = attemptsOf(r[1]);
            jb01.dispatchDue();
            assertThat(attemptsOf(r[1])).isEqualTo(before);
            at = at.plus(delay);
            clock.fixAt(at);
        }
        // the fourth attempt, 36 minutes after the first, succeeds
        jb01.dispatchDue();
        assertThat(row(r[1])).containsEntry("status", "SENT");
        assertThat(attemptsOf(r[1])).isEqualTo(4);
        assertThat(at).isEqualTo(NOW.plus(Duration.ofMinutes(36)));
    }

    @Test
    void t1304_theFourthFailure_isFailed_dv04_andNothingFollows() {
        long[] r = patientRow();
        mail.failNext(4);
        Instant at = NOW;
        for (Duration delay : DeliveryAttempts.RETRY_DELAYS) {
            jb01.dispatchDue();
            at = at.plus(delay);
            clock.fixAt(at);
        }
        jb01.dispatchDue();
        assertThat(row(r[1])).containsEntry("status", "FAILED");
        assertThat(row(r[1]).get("failed_at")).isNotNull();
        assertThat(attemptsOf(r[1])).isEqualTo(4);
        clock.fixAt(at.plus(Duration.ofHours(1)));
        jb01.dispatchDue();
        assertThat(attemptsOf(r[1])).isEqualTo(4);
        assertThat(mail.to(accounts.emailOf(r[0]))).isEmpty();
    }

    @Test
    void t6002_theClaimsLease_stopsTwoRunsSendingOneDelivery() {
        long[] r = patientRow();
        mail.hold();
        // a first run claims the row and waits at the mail server
        CompletableFuture<Integer> first = CompletableFuture.supplyAsync(jb01::dispatchDue);
        await().atMost(Duration.ofSeconds(15)).until(() -> mail.waiting() == 1);
        assertThat(nextAttempt(r[1])).as("the 2-minute lease").isEqualTo(NOW.plus(DeliveryAttempts.LEASE));
        // a second run meanwhile: the row isn't due, so it isn't attempted; a direct attempt can't claim it either
        jb01.dispatchDue();
        attempts.attempt(r[1]);
        assertThat(mail.waiting()).isEqualTo(1);
        mail.release();
        first.join();
        assertThat(row(r[1])).containsEntry("status", "SENT");
        assertThat(attemptsOf(r[1])).isEqualTo(1);
        assertThat(mail.to(accounts.emailOf(r[0]))).hasSize(1);
    }

    @Test
    void aRenderError_isAFailedAttempt_andAnSmsRowHasNoTextYet() {
        long[] r = patientRow();
        jdbc.update("update identity.account set email_verified_at = null where id = ?", r[0]);
        jb01.dispatchDue();
        assertThat((String) row(r[1]).get("last_error")).isEqualTo("render: the recipient's email isn't verified");
        long appointment = jdbc.queryForObject("select (params ->> 'appointmentId')::bigint from notification.delivery"
                + " where id = ?", Long.class, r[1]);
        long sms = deliveries.insertAppointmentMessage("test-" + UUID.randomUUID(), "SMS",
                AppointmentMessages.BOOKING_CONFIRMED_PATIENT, "en", "ACCOUNT", r[0], appointment, clock.instant())
                .orElseThrow();
        jb01.dispatchDue();
        assertThat((String) row(sms).get("last_error"))
                .as("SMS texts come with the SMS depth (cut-list item 7, S9-32 B)")
                .isEqualTo("render: no SMS text for BOOKING_CONFIRMED.PATIENT");
    }
}

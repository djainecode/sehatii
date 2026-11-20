package com.sehatii.notification.internal.delivery;

import static org.assertj.core.api.Assertions.assertThat;

import com.sehatii.WebTestBase;
import com.sehatii.identity.EmailVerificationRequested;
import com.sehatii.identity.internal.persistence.AccountRowsStore;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * The delivery attempt and NT-14's row on their own (no catalog id; DV-01 to DV-04, S5-32 B, job catalog 1.1 JB-01,
 * log 9.6, S5-02 B): a failed first attempt leaves the row PENDING and due a minute later, with the error's type only;
 * the retries come 1, 5 and 30 minutes after the first, second and third failure, and the fourth failure ends in
 * FAILED; a row that isn't due is left alone; a render error is a failed attempt; the same EV-04 writes one row; a
 * retry mints a new token, so the earlier one stops working. The retries are made here by calling the attempt, as
 * JB-01 will. The clock is IF-19's.
 */
class DeliveryAttemptsTests extends WebTestBase {

    @Autowired
    DeliveryAttempts attempts;

    @Autowired
    DeliveryStore deliveries;

    @Autowired
    AccountRowsStore rows;

    @Test
    void aFailedFirstAttempt_staysPendingForJb01_andTheNextOneSends() {
        Instant t0 = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        clock.fixAt(t0);
        long account = accounts.create("PATIENT");
        long delivery = newDelivery(account, linkFor(account, t0), t0);
        mail.failNext(1);

        attempts.attempt(delivery);
        Map<String, Object> row = row(delivery);
        assertThat(row).containsEntry("status", "PENDING");
        assertThat(((Number) row.get("attempts")).intValue()).isEqualTo(1);
        assertThat(nextAttempt(delivery)).as("DV-03: 1 minute after the first")
                .isEqualTo(t0.plus(Duration.ofMinutes(1)));
        assertThat((String) row.get("last_error")).isEqualTo("org.springframework.mail.MailSendException")
                .doesNotContain("@");
        String email = accounts.emailOf(account);
        assertThat(mail.to(email)).isEmpty();

        // not due yet: the attempt leaves it alone
        clock.fixAt(t0.plusSeconds(59));
        attempts.attempt(delivery);
        assertThat(((Number) row(delivery).get("attempts")).intValue()).isEqualTo(1);

        clock.fixAt(t0.plus(Duration.ofMinutes(1)));
        attempts.attempt(delivery);
        assertThat(row(delivery)).containsEntry("status", "SENT").containsEntry("last_error", null);
        assertThat(((Number) row(delivery).get("attempts")).intValue()).isEqualTo(2);
        assertThat(mail.to(email)).hasSize(1);
    }

    @Test
    void theFourthFailure_isFinal() {
        Instant t0 = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        clock.fixAt(t0);
        long account = accounts.create("PATIENT");
        long delivery = newDelivery(account, linkFor(account, t0), t0);
        mail.failNext(4);

        Instant at = t0;
        for (Duration delay : DeliveryAttempts.RETRY_DELAYS) {
            attempts.attempt(delivery);
            assertThat(nextAttempt(delivery)).isEqualTo(at.plus(delay));
            at = at.plus(delay);
            clock.fixAt(at);
        }
        attempts.attempt(delivery);
        Map<String, Object> row = row(delivery);
        assertThat(row).containsEntry("status", "FAILED");
        assertThat(((Number) row.get("attempts")).intValue()).isEqualTo(4);
        assertThat(row.get("failed_at")).isNotNull();
        attempts.attempt(delivery);
        assertThat(((Number) row(delivery).get("attempts")).intValue()).as("nothing after FAILED").isEqualTo(4);
    }

    @Test
    void aRenderError_isAFailedAttempt_whoseErrorSaysWhy() {
        Instant t0 = clock.instant();
        long account = accounts.create("PATIENT");
        long link = linkFor(account, t0);
        jdbc.update("update identity.account_link set used_at = now() where id = ?", link);
        long delivery = newDelivery(account, link, t0);
        attempts.attempt(delivery);
        assertThat((String) row(delivery).get("last_error")).startsWith("render: the link isn't live");

        String sourceKey = "test-" + UUID.randomUUID();
        long orphan = deliveries.insertAccountEmail(sourceKey, AccountEmails.EMAIL_VERIFICATION, "en", -1L, link, t0)
                .orElseThrow();
        try {
            attempts.attempt(orphan);
            assertThat((String) row(orphan).get("last_error")).isEqualTo("render: the recipient account is gone");
            assertThat(row(orphan)).containsEntry("status", "PENDING");
        } finally {
            jdbc.update("delete from notification.delivery where id = ?", orphan);
        }
    }

    @Test
    void oneEv04WritesOneRow_andARetryMintsANewToken() {
        Instant t0 = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        clock.fixAt(t0);
        long account = accounts.create("PATIENT");
        long link = linkFor(account, t0);
        String key = EmailVerificationNotice.sourceKey(new EmailVerificationRequested(account, link));
        assertThat(key).isEqualTo("EV-04:link-" + link + ":account-" + account + ":NT-14");
        long delivery = deliveries.insertAccountEmail(key, AccountEmails.EMAIL_VERIFICATION, "fr", account, link, t0)
                .orElseThrow();
        assertThat(deliveries.insertAccountEmail(key, AccountEmails.EMAIL_VERIFICATION, "fr", account, link, t0))
                .as("delivery_source_uq: a redelivered event writes nothing").isEmpty();

        // a first attempt that reached the server but failed, then the retry: two tokens, only the newest works
        mail.failNext(1);
        attempts.attempt(delivery);
        byte[] firstHash = jdbc.queryForObject("select token_hash from identity.account_link where id = ?",
                byte[].class, link);
        clock.fixAt(t0.plus(Duration.ofMinutes(1)));
        attempts.attempt(delivery);
        byte[] secondHash = jdbc.queryForObject("select token_hash from identity.account_link where id = ?",
                byte[].class, link);
        assertThat(firstHash).isNotNull();
        assertThat(secondHash).isNotNull().isNotEqualTo(firstHash);
        assertThat(mail.to(accounts.emailOf(account))).singleElement()
                .satisfies(m -> assertThat(m.subject()).isEqualTo("Sehatii : confirmez votre adresse e-mail"));
    }

    private long linkFor(long account, Instant issuedAt) {
        return rows.issueLink(account, "EMAIL_VERIFICATION", issuedAt, issuedAt.plus(Duration.ofHours(24)));
    }

    private long newDelivery(long account, long link, Instant now) {
        return deliveries.insertAccountEmail("test-" + UUID.randomUUID(), AccountEmails.EMAIL_VERIFICATION, "en",
                account, link, now).orElseThrow();
    }

    private Map<String, Object> row(long id) {
        return jdbc.queryForMap("select status, attempts, sent_at, failed_at, last_error"
                + " from notification.delivery where id = ?", id);
    }

    private Instant nextAttempt(long id) {
        return jdbc.queryForObject("select next_attempt_at from notification.delivery where id = ?",
                OffsetDateTime.class, id).toInstant();
    }
}

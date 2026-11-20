package com.sehatii.notification.internal.delivery;

import com.sehatii.identity.AccountDirectory;
import com.sehatii.identity.AccountView;
import com.sehatii.identity.EmailVerificationRequested;
import com.sehatii.shared.Clock;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * NT-14, the email-verification email (notification catalog 1.1, section 3; FR-ACC-02; log 4.7), on EV-04
 * EmailVerificationRequested: SQ-11's handler for one account message, with its first attempt.
 *
 * <p>An account message is always sent, whatever the channel choices (log 9.2), and the verification email is the one
 * email an unverified address receives (log 4.7). So the handler writes one EMAIL delivery to the account (DV-01),
 * in the account's language (log 9.4), with the link's id in {@code params} and no address and no token (S5-02 B).
 * Its source key is the event's link, the recipient and the message, so a redelivered event writes nothing twice
 * ({@code delivery_source_uq}, log 9.6). Then the first attempt runs at once ({@link DeliveryAttempts}). A failed
 * first attempt leaves the row PENDING and due again a minute later, for the delivery dispatcher, JB-01, which makes
 * the retries (work-plan 1.3: the first attempt now, JB-01's retries with the other messages).
 *
 * <p>Like every listener it runs after the publishing transaction commits, on another thread, and the event
 * publication registry keeps EV-04 until it returns (S7-04 A). Unlike {@code @ApplicationModuleListener} it opens no
 * transaction around itself: the row commits before the attempt, and the attempt's claim, send and record are its own
 * steps, so a slow mail server holds no transaction and a crash can't send an email whose row then rolls back. An
 * account that no longer exists gets nothing, and the publication completes.
 */
@Component
public class EmailVerificationNotice {

    private static final Logger log = LoggerFactory.getLogger(EmailVerificationNotice.class);

    private final AccountDirectory directory;
    private final DeliveryStore deliveries;
    private final DeliveryAttempts attempts;
    private final Clock clock;

    EmailVerificationNotice(AccountDirectory directory, DeliveryStore deliveries, DeliveryAttempts attempts,
            Clock clock) {
        this.directory = directory;
        this.deliveries = deliveries;
        this.attempts = attempts;
        this.clock = clock;
    }

    /** The source key of NT-14 for one EV-04: its link, its recipient and the message (log 9.6). */
    static String sourceKey(EmailVerificationRequested event) {
        return "EV-04:link-" + event.linkId() + ":account-" + event.accountId() + ":NT-14";
    }

    @Async
    @TransactionalEventListener
    public void on(EmailVerificationRequested event) {
        Optional<AccountView> account = directory.accounts(List.of(event.accountId())).stream().findFirst();
        if (account.isEmpty()) {
            log.info("NT-14: account {} doesn't exist any more; nothing to send", event.accountId());
            return;
        }
        Optional<Long> delivery = deliveries.insertAccountEmail(sourceKey(event), AccountEmails.EMAIL_VERIFICATION,
                account.get().language(), event.accountId(), event.linkId(), clock.now());
        if (delivery.isEmpty()) {
            log.info("NT-14: the delivery for link {} exists already; nothing written", event.linkId());
            return;
        }
        attempts.attempt(delivery.get());
    }
}

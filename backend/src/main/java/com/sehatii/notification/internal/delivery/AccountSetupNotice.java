package com.sehatii.notification.internal.delivery;

import com.sehatii.identity.AccountDirectory;
import com.sehatii.identity.AccountSetupLinkIssued;
import com.sehatii.identity.AccountView;
import com.sehatii.shared.Clock;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * NT-11, the setup email of an approved doctor (notification catalog 1.1, section 3; FR-DOC-06; SQ-06), on EV-06
 * AccountSetupLinkIssued with role DOCTOR: SQ-11's handler for one account message, with its first attempt, as
 * {@link EmailVerificationNotice} does for NT-14.
 *
 * <p>An account message is always sent, whatever the channel choices (log 9.2). The handler writes one EMAIL delivery
 * to the account (DV-01), in the account's language (log 9.4), template {@code ACCOUNT_SETUP.DOCTOR}, with the link's
 * id in {@code params} and no address and no token (S5-02 B): the token is minted by IF-06 when the attempt renders
 * the email. The source key is the event's link, the recipient and the message, so a redelivered event writes nothing
 * twice (log 9.6). A failed first attempt leaves the row for JB-01's retries.
 *
 * <p>EV-06 with role ADMIN is NT-12 (an admin created by another admin, EP-158), which this version doesn't build:
 * it's logged and completes. An account that no longer exists gets nothing.
 */
@Component
public class AccountSetupNotice {

    private static final Logger log = LoggerFactory.getLogger(AccountSetupNotice.class);

    private final AccountDirectory directory;
    private final DeliveryStore deliveries;
    private final DeliveryAttempts attempts;
    private final Clock clock;

    AccountSetupNotice(AccountDirectory directory, DeliveryStore deliveries, DeliveryAttempts attempts, Clock clock) {
        this.directory = directory;
        this.deliveries = deliveries;
        this.attempts = attempts;
        this.clock = clock;
    }

    /** The source key of NT-11 for one EV-06: its link, its recipient and the message (log 9.6). */
    static String sourceKey(AccountSetupLinkIssued event) {
        return "EV-06:link-" + event.linkId() + ":account-" + event.accountId() + ":NT-11";
    }

    @Async
    @TransactionalEventListener
    public void on(AccountSetupLinkIssued event) {
        if (!"DOCTOR".equals(event.role())) {
            log.info("EV-06 for a {} account ({}): NT-12 isn't in this version; nothing to send", event.role(),
                    event.accountId());
            return;
        }
        Optional<AccountView> account = directory.accounts(List.of(event.accountId())).stream().findFirst();
        if (account.isEmpty()) {
            log.info("NT-11: account {} doesn't exist any more; nothing to send", event.accountId());
            return;
        }
        Optional<Long> delivery = deliveries.insertAccountEmail(sourceKey(event), AccountEmails.ACCOUNT_SETUP_DOCTOR,
                account.get().language(), event.accountId(), event.linkId(), clock.now());
        if (delivery.isEmpty()) {
            log.info("NT-11: the delivery for link {} exists already; nothing written", event.linkId());
            return;
        }
        attempts.attempt(delivery.get());
    }
}

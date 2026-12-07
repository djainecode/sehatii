package com.sehatii.notification.internal.delivery;

import com.sehatii.identity.AccountDirectory;
import com.sehatii.identity.AccountView;
import com.sehatii.notification.internal.inbox.InboxStore;
import com.sehatii.notification.internal.render.Templates;
import com.sehatii.practitioner.ApplicationSubmitted;
import com.sehatii.practitioner.PracticeQuery;
import com.sehatii.shared.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * NT-10, "doctor application received" (notification catalog 1.1, section 2; slice 3, D1), on EV-07
 * ApplicationSubmitted: one in-app message to every active admin (IF-01 {@code activeAdminIds}), in each admin's
 * language, with the applicant's names read through IF-07 {@code application}, and the application as its target, so
 * the bell opens ADM-03. In-app only: the catalog gives NT-10 no email and no SMS, so no delivery row is written.
 *
 * <p>Each message's source key is {@code EV-07:app<application>:acc<admin>:NT-10} (log 9.6), so a redelivered event
 * writes nothing twice ({@code inbox_message_source_uq}). Like the other notices it runs after the publishing
 * transaction commits, on another thread, and the event publication registry keeps EV-07 until it returns (S7-04 A).
 * An application that no longer exists gets nothing.
 */
@Component
public class ApplicationReceivedNotice {

    private static final Logger log = LoggerFactory.getLogger(ApplicationReceivedNotice.class);

    static final String TEMPLATE = "APPLICATION_RECEIVED.ADMIN";
    static final String BELL_EVENT = "APPLICATION_RECEIVED";

    private final PracticeQuery practice;
    private final AccountDirectory directory;
    private final Templates templates;
    private final InboxStore inbox;
    private final Clock clock;

    ApplicationReceivedNotice(PracticeQuery practice, AccountDirectory directory, Templates templates,
            InboxStore inbox, Clock clock) {
        this.practice = practice;
        this.directory = directory;
        this.templates = templates;
        this.inbox = inbox;
        this.clock = clock;
    }

    /** NT-10's source key for one admin (log 9.6). */
    static String sourceKey(long applicationId, long adminId) {
        return "EV-07:app" + applicationId + ":acc" + adminId + ":NT-10";
    }

    @Async
    @TransactionalEventListener
    public void on(ApplicationSubmitted event) {
        Optional<PracticeQuery.ApplicationFacts> application = practice.application(event.applicationId());
        if (application.isEmpty()) {
            log.info("NT-10: application {} doesn't exist any more; nothing to send", event.applicationId());
            return;
        }
        PracticeQuery.ApplicationFacts a = application.get();
        List<Long> admins = directory.activeAdminIds();
        Instant now = clock.now();
        int written = 0;
        for (AccountView admin : directory.accounts(admins)) {
            Templates.InApp text = templates.inApp(TEMPLATE, Templates.language(admin.language()), a.firstName(),
                    a.familyName());
            if (inbox.insert(admin.accountId(), BELL_EVENT, text.title(), text.body(), "APPLICATION",
                    a.applicationId(), sourceKey(a.applicationId(), admin.accountId()), now)) {
                written++;
            }
        }
        log.info("NT-10: application {}, {} admin message(s) written", a.applicationId(), written);
    }
}

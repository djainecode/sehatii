package com.sehatii.notification.internal.delivery;

import com.sehatii.practitioner.ApplicationRejected;
import com.sehatii.practitioner.PracticeQuery;
import com.sehatii.shared.Clock;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * NT-13, "application rejected" (notification catalog 1.1, section 3; FR-DOC-02; slice 3, D4), on EV-08
 * ApplicationRejected: SQ-11's handler for one message to the applicant, with its first attempt.
 *
 * <p>No account exists, so the recipient is the application itself (S5-43: recipient kind APPLICANT, the
 * application's id). One EMAIL delivery, in the language of the EP-050 request (V013, log 9.4), template
 * {@code APPLICATION_REJECTED.APPLICANT}, with nothing in {@code params}: the address, the names and the reason are
 * read through IF-07 when the attempt renders, so the delivery row holds no personal data (rule N-3). The source key
 * is {@code EV-08:app<application>:NT-13}, so a redelivered event writes nothing twice (log 9.6). A failed first
 * attempt leaves the row for JB-01's retries. An application that no longer exists, or isn't REJECTED, gets nothing.
 */
@Component
public class ApplicationRejectedNotice {

    private static final Logger log = LoggerFactory.getLogger(ApplicationRejectedNotice.class);

    /** NT-13's template key. */
    static final String TEMPLATE = "APPLICATION_REJECTED.APPLICANT";

    private final PracticeQuery practice;
    private final DeliveryStore deliveries;
    private final DeliveryAttempts attempts;
    private final Clock clock;

    ApplicationRejectedNotice(PracticeQuery practice, DeliveryStore deliveries, DeliveryAttempts attempts,
            Clock clock) {
        this.practice = practice;
        this.deliveries = deliveries;
        this.attempts = attempts;
        this.clock = clock;
    }

    /** NT-13's source key (log 9.6). */
    static String sourceKey(long applicationId) {
        return "EV-08:app" + applicationId + ":NT-13";
    }

    @Async
    @TransactionalEventListener
    public void on(ApplicationRejected event) {
        Optional<PracticeQuery.ApplicationFacts> application = practice.application(event.applicationId());
        if (application.isEmpty() || !"REJECTED".equals(application.get().status())) {
            log.info("NT-13: application {} isn't there or isn't rejected; nothing to send", event.applicationId());
            return;
        }
        Optional<Long> delivery = deliveries.insertApplicantEmail(sourceKey(event.applicationId()), TEMPLATE,
                application.get().language(), event.applicationId(), clock.now());
        if (delivery.isEmpty()) {
            log.info("NT-13: the delivery for application {} exists already; nothing written", event.applicationId());
            return;
        }
        attempts.attempt(delivery.get());
    }
}

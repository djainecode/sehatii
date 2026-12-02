package com.sehatii.notification.internal.delivery;

import com.sehatii.scheduling.AppointmentFacts;
import com.sehatii.scheduling.AppointmentMessageFacts;
import com.sehatii.scheduling.AppointmentReminderDue;
import com.sehatii.shared.Clock;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * NT-07, the reminder, on EV-18 AppointmentReminderDue (notification catalog 1.1, section 2; FR-NTF-05; SQ-10 then
 * SQ-11), written by {@link AppointmentNotices}: the patient side under BR-22, a registered patient in-app (the bell's
 * REMINDER) and by email by the channel rule, a guest by email when an email was given; the email carries the
 * confirm-attendance link and a cancel link ({@link AppointmentMessages}). Nothing to the doctor. A doctor-entered
 * patient gets nothing, as every message to that recipient (V1-D, FR-NTF-07).
 *
 * <p>JB-02 published the event; by the time it's handled the appointment may have been cancelled or have started (a
 * slow handler, a redelivery by JB-09): then nothing is sent, since the confirm link couldn't be minted and the
 * message would be wrong. The source key carries the kind ({@code EV-18:a<id>:24h:...}), so the 24-hour and the
 * 2-hour reminders are two messages and a redelivered event is none. It runs after JB-02's row commits, on another
 * thread, as {@link BookingNotices} does.
 */
@Component
public class ReminderNotices {

    private static final Logger log = LoggerFactory.getLogger(ReminderNotices.class);

    static final AppointmentNotices.Notice NOTICE = new AppointmentNotices.Notice("EV-18", "REMINDER",
            AppointmentMessages.REMINDER_PATIENT, "NT-07", null, null);

    private static final Set<String> KINDS = Set.of(AppointmentReminderDue.DAY_BEFORE,
            AppointmentReminderDue.TWO_HOURS_BEFORE);

    private final AppointmentNotices notices;
    private final AppointmentFacts facts;
    private final Clock clock;

    ReminderNotices(AppointmentNotices notices, AppointmentFacts facts, Clock clock) {
        this.notices = notices;
        this.facts = facts;
        this.clock = clock;
    }

    @Async
    @TransactionalEventListener
    public void on(AppointmentReminderDue event) {
        if (!KINDS.contains(event.kind())) {
            log.warn("EV-18 for appointment {}: unknown kind {}; nothing sent", event.appointmentId(), event.kind());
            return;
        }
        Optional<AppointmentMessageFacts> found = facts.facts(event.appointmentId());
        if (found.isEmpty() || !"CONFIRMED".equals(found.get().status())
                || !clock.now().isBefore(found.get().startAt())) {
            log.info("EV-18 for appointment {}: no longer confirmed and upcoming; no reminder sent",
                    event.appointmentId());
            return;
        }
        notices.send(NOTICE, event.appointmentId(), event.kind());
    }
}

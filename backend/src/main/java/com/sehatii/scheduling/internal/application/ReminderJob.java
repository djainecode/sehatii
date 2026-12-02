package com.sehatii.scheduling.internal.application;

import com.sehatii.scheduling.AppointmentReminderDue;
import com.sehatii.scheduling.internal.persistence.ReminderStore;
import com.sehatii.shared.Clock;
import com.sehatii.shared.Jobs;
import java.time.Instant;
import java.util.List;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * JB-02, the reminders (job catalog 1.2; S5-07; SQ-10, the reminders tick): every 5 minutes with a fixed delay, the
 * CONFIRMED appointments whose 24-hour or 2-hour reminder is due by IF-19's clock, at most {@link Jobs#BATCH} of each
 * kind per run. Each row in its own transaction ({@link Jobs#forEachRow}): the conditional update of its
 * {@code reminder_24h_at} or {@code reminder_2h_at}, then EV-18 {@link AppointmentReminderDue}, published in the same
 * transaction, so the event exists exactly when the timestamp does. Notification sends NT-07 after the commit.
 *
 * <p>It reads appointments, not events, so appointments booked before it existed get their reminders too. A
 * reminder that misses its window stays unsent, which is the safe side (job catalog 1.2, JB-02, failure). Attendance
 * isn't checked: a confirmed attendance doesn't skip the next reminder (log 9.3, BR-23), and its confirm link repeats
 * harmlessly (EP-136).
 */
@Component
public class ReminderJob {

    /** The job's name in the log (job catalog 1.2). */
    static final String JOB = "JB-02";

    private final ReminderStore reminders;
    private final Jobs jobs;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    ReminderJob(ReminderStore reminders, Jobs jobs, ApplicationEventPublisher events, Clock clock) {
        this.reminders = reminders;
        this.jobs = jobs;
        this.events = events;
        this.clock = clock;
    }

    /** The schedule: every 5 minutes after the previous run ended, the first a minute after startup. */
    @Scheduled(fixedDelayString = "PT5M", initialDelayString = "PT1M")
    public void run() {
        remindDue();
    }

    /**
     * One run; public so the tests call it with the clock they set. The 24-hour kind first, then the 2-hour kind, each
     * on the same "now". How many reminders it recorded and published.
     */
    public int remindDue() {
        Instant now = clock.now();
        int sent = 0;
        for (ReminderStore.Kind kind : ReminderStore.Kind.values()) {
            List<Long> due = reminders.due(kind, now, Jobs.BATCH);
            String eventKind = kind == ReminderStore.Kind.DAY_BEFORE ? AppointmentReminderDue.DAY_BEFORE
                    : AppointmentReminderDue.TWO_HOURS_BEFORE;
            int[] recorded = { 0 };
            jobs.forEachRow(JOB, due, id -> {
                if (reminders.record(kind, id, now)) {
                    events.publishEvent(new AppointmentReminderDue(id, eventKind));
                    recorded[0]++;
                }
            });
            sent += recorded[0];
        }
        return sent;
    }
}

package com.sehatii.scheduling.internal.application;

import com.sehatii.scheduling.AppointmentCompleted;
import com.sehatii.scheduling.internal.domain.AppointmentStatus;
import com.sehatii.scheduling.internal.domain.StatusChange;
import com.sehatii.scheduling.internal.persistence.StatusHistoryStore;
import com.sehatii.scheduling.internal.persistence.TransitionStore;
import com.sehatii.shared.Clock;
import com.sehatii.shared.Jobs;
import java.time.Instant;
import java.util.List;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * JB-03, the auto-completion (job catalog 1.2; BR-20; SQ-10's tick): every 15 minutes with a fixed delay, the
 * appointments still CONFIRMED (or CHECKED_IN, from ST2) 24 hours after their end by IF-19's clock, at most
 * {@link Jobs#BATCH} per run. Each row in its own transaction ({@link Jobs#forEachRow}): the conditional update to
 * COMPLETED with {@code completed_at} (AP-03), the history row with SYSTEM as actor, and EV-16
 * {@link AppointmentCompleted}.
 *
 * <p>A doctor's mark or a cancel committed first leaves the row untouched, and the job goes on (the status is the
 * guard). A late run completes later, never wrongly: the 24 hours are a minimum. No lock: COMPLETED still occupies the
 * slot, so nothing is freed.
 */
@Component
public class AutoCompletionJob {

    /** The job's name in the log (job catalog 1.2). */
    static final String JOB = "JB-03";

    private final TransitionStore transitions;
    private final StatusHistoryStore history;
    private final Jobs jobs;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    AutoCompletionJob(TransitionStore transitions, StatusHistoryStore history, Jobs jobs,
            ApplicationEventPublisher events, Clock clock) {
        this.transitions = transitions;
        this.history = history;
        this.jobs = jobs;
        this.events = events;
        this.clock = clock;
    }

    /** The schedule: every 15 minutes after the previous run ended, the first a minute after startup. */
    @Scheduled(fixedDelayString = "PT15M", initialDelayString = "PT1M")
    public void run() {
        completeDue();
    }

    /** One run; public so the tests call it with the clock they set. How many appointments it completed. */
    public int completeDue() {
        Instant now = clock.now();
        List<Long> due = transitions.dueForAutoCompletion(now, Jobs.BATCH);
        int[] completed = { 0 };
        jobs.forEachRow(JOB, due, id -> {
            AppointmentStatus from = transitions.autoComplete(id, now);
            if (from != null) {
                history.append(StatusChange.completedBySystem(id, from, now));
                events.publishEvent(new AppointmentCompleted(id));
                completed[0]++;
            }
        });
        return completed[0];
    }
}

package com.sehatii.notification.internal.delivery;

import com.sehatii.shared.Clock;
import com.sehatii.shared.Jobs;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * JB-01, the delivery dispatcher (job catalog 1.2; S5-41: every 30 seconds with a fixed delay; S5-32 B; FR-NTF-08):
 * the PENDING deliveries due by IF-19's clock, at most {@link Jobs#BATCH} per run, the oldest due first
 * ({@code delivery_due_ix}), each attempted by {@link DeliveryAttempts}. It makes the retries of every message, NT-14's
 * included (slice 1 left them to this job), and sends anything a handler wrote but couldn't attempt.
 *
 * <p>It doesn't use {@link Jobs#forEachRow}: an attempt must hold no transaction while it sends (its claim, send and
 * record are separate steps, so a slow mail server holds nothing and a crash can't send an email whose row then rolls
 * back). Rule 2 is the attempt's claim, a conditional update with a 2-minute lease (T-6002); rule 4 is the attempt's
 * record of a failure, and this loop also catches anything else, logs the row's id, and goes on.
 */
@Component
public class DeliveryDispatcher {

    private static final Logger log = LoggerFactory.getLogger(DeliveryDispatcher.class);

    private final DeliveryStore deliveries;
    private final DeliveryAttempts attempts;
    private final Clock clock;

    DeliveryDispatcher(DeliveryStore deliveries, DeliveryAttempts attempts, Clock clock) {
        this.deliveries = deliveries;
        this.attempts = attempts;
        this.clock = clock;
    }

    /** The schedule: every 30 seconds after the previous run ended, the first 30 seconds after startup. */
    @Scheduled(fixedDelayString = "PT30S", initialDelayString = "PT30S")
    public void run() {
        dispatchDue();
    }

    /** One run; public so the tests call it with the clock they set. How many due rows it attempted. */
    public int dispatchDue() {
        List<Long> due = deliveries.due(clock.now(), Jobs.BATCH);
        for (Long id : due) {
            try {
                attempts.attempt(id);
            } catch (RuntimeException e) {
                log.warn("JB-01: delivery {} not attempted ({})", id, e.getClass().getName());
            }
        }
        if (!due.isEmpty()) {
            log.info("JB-01: {} due delivery(ies) attempted", due.size());
        }
        return due.size();
    }
}

package com.sehatii.shared.internal;

import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.config.CronTask;
import org.springframework.scheduling.config.IntervalTask;
import org.springframework.scheduling.config.ScheduledTask;
import org.springframework.scheduling.config.ScheduledTaskHolder;

/**
 * The scheduler foundation (FR-AGD-04; S5-41; job catalog 1.1, section 1; guide section 18): Spring's
 * {@code @Scheduled} with a fixed delay on each job, so a job never overlaps itself (rule 5); a pool of 3 threads
 * ({@code spring.task.scheduling.pool.size}), so a daily cleanup doesn't hold up the dispatcher; cron times in
 * Africa/Algiers ({@code zone = "Africa/Algiers"} on each cron job, IF-19's {@code Clock.ZONE}); one backend, no
 * distributed lock (rule 6).
 *
 * <p>Off in the test profile ({@code sehatii.scheduling.enabled: false}): a job test calls the job's method itself,
 * with the clock it set (the T-6xxx tests, "fixed Clock"), so no job runs behind a test's back.
 *
 * <p>At startup it logs the jobs it registered, one line, so a run shows the schedule (the evidence script reads it).
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = "sehatii.scheduling.enabled", havingValue = "true", matchIfMissing = true)
class SchedulingConfiguration {

    private static final Logger log = LoggerFactory.getLogger(SchedulingConfiguration.class);

    @Bean
    ApplicationListener<ApplicationReadyEvent> scheduledJobsLog(ObjectProvider<ScheduledTaskHolder> holders) {
        return event -> {
            List<String> jobs = holders.orderedStream()
                    .flatMap(holder -> holder.getScheduledTasks().stream())
                    .map(SchedulingConfiguration::describe)
                    .sorted()
                    .toList();
            log.info("Scheduler: {} job(s): {}", jobs.size(), jobs);
        };
    }

    private static String describe(ScheduledTask scheduled) {
        String name = scheduled.getTask().toString();
        name = name.substring(name.lastIndexOf('.', name.lastIndexOf('.') - 1) + 1);
        if (scheduled.getTask() instanceof IntervalTask interval) {
            return name + " every " + interval.getIntervalDuration();
        }
        if (scheduled.getTask() instanceof CronTask cron) {
            return name + " at " + cron.getExpression();
        }
        return name;
    }
}

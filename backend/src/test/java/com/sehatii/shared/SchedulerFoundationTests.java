package com.sehatii.shared;

import static org.assertj.core.api.Assertions.assertThat;

import com.sehatii.TestcontainersConfiguration;
import com.sehatii.WebTestSupport;
import com.sehatii.shared.internal.EventResubmissionJob;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.config.TaskManagementConfigUtils;
import org.springframework.test.context.ActiveProfiles;

/**
 * The scheduler foundation (FR-AGD-04; S5-41; job catalog 1.1, section 1; guide section 18). No catalog row: each
 * job's own test comes with its slice (T-6001 to T-6008, "fixed Clock"). This shows what every job builds on:
 * {@link Jobs} handles each row in its own transaction, so a failing row rolls back alone and the others commit
 * (rules 2 and 4); the scheduler's settings are S5-41's; JB-09 runs every 10 minutes with a fixed delay; and in the
 * test profile nothing is scheduled at all, so no job runs behind a test's back.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({ TestcontainersConfiguration.class, WebTestSupport.class })
class SchedulerFoundationTests {

    @Autowired
    Jobs jobs;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    Environment env;

    @Autowired
    ApplicationContext context;

    @Test
    void eachRowRunsInItsOwnTransactionAndAFailureRollsBackAlone() {
        // a scratch table for this test only, in the test container's database
        jdbc.execute("create table if not exists public.t_jobs_probe (id bigint primary key)");
        try {
            jdbc.update("delete from public.t_jobs_probe");
            int handled = jobs.forEachRow("JB-TEST", List.of(1L, 2L, 3L), id -> {
                jdbc.update("insert into public.t_jobs_probe (id) values (?)", id);
                if (id == 2L) {
                    throw new IllegalStateException("row 2 fails on purpose");
                }
            });
            assertThat(handled).isEqualTo(2);
            assertThat(jdbc.queryForList("select id from public.t_jobs_probe order by id", Long.class))
                    .as("rows 1 and 3 committed, row 2 rolled back alone").containsExactly(1L, 3L);
        } finally {
            jdbc.execute("drop table if exists public.t_jobs_probe");
        }
    }

    @Test
    void theSettingsAreS541sAndNothingIsScheduledInTests() throws Exception {
        assertThat(env.getProperty("spring.task.scheduling.pool.size", Integer.class)).isEqualTo(3);
        assertThat(env.getProperty("sehatii.scheduling.enabled", Boolean.class)).isFalse();
        // Two switches: ours (sehatii.scheduling.enabled) and Spring Modulith Moments', whose auto-configuration
        // carries its own @EnableScheduling (D4's first run found the scheduler on because of it).
        assertThat(env.getProperty("spring.modulith.moments.enabled", Boolean.class)).isFalse();
        assertThat(context.containsBean(TaskManagementConfigUtils.SCHEDULED_ANNOTATION_PROCESSOR_BEAN_NAME))
                .as("@EnableScheduling is off in the test profile").isFalse();
        assertThat(Jobs.BATCH).isEqualTo(100);

        Scheduled jb09 = EventResubmissionJob.class.getMethod("run").getAnnotation(Scheduled.class);
        assertThat(jb09.fixedDelayString()).as("JB-09: fixed delay, so it never overlaps itself").isEqualTo("PT10M");
        assertThat(jb09.initialDelayString()).isEqualTo("PT10M");
        assertThat(EventResubmissionJob.MIN_AGE).hasMinutes(10);
    }
}

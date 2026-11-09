package com.sehatii.shared;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.sehatii.TestcontainersConfiguration;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.modulith.events.IncompleteEventPublications;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * T-2103, OP-05 check 1 (migrations notes 1.3, section 8, items 2 and 7; log 9.6; job catalog 1.1, section 5;
 * S7-04 A; guide section 7): an event survives a failed listener and is redelivered.
 *
 * <p>The publication is stored in V014's {@code public.event_publication} in the publishing transaction. The
 * listener fails, so the row stays, incomplete. The test then calls
 * {@code IncompleteEventPublications.resubmitIncompletePublications(filter)}, the same method Spring Modulith 2.1.1
 * calls at startup when {@code republish-outstanding-events-on-restart} is true
 * (PersistentApplicationEventMulticaster.afterSingletonsInstantiated, read at tag 2.1.1). The second attempt
 * succeeds, and the row is deleted at completion (S5-19 g, completion mode delete).
 */
@SpringBootTest
@ActiveProfiles("test")
@Import({ TestcontainersConfiguration.class, EventPublicationTests.Listener.class })
class EventPublicationTests {

    @TestConfiguration(proxyBeanMethods = false)
    static class Listener {

        @Bean
        FlakyListener flakyListener() {
            return new FlakyListener();
        }
    }

    @Autowired
    ApplicationEventPublisher events;

    @Autowired
    TransactionTemplate transactions;

    @Autowired
    IncompleteEventPublications incomplete;

    @Autowired
    FlakyListener listener;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    Environment env;

    @Test
    void t2103_anEventSurvivesAFailedListenerAndIsRedelivered() {
        // the settings of check 1, as Modulith 2.1.1 reads them. (D2 also asserted the registry bean's class name
        // contains "Jdbc"; in your run the bean is a JDK proxy, jdk.proxy2.$Proxy216, so that line is gone. The
        // publication row appearing in public.event_publication below is what proves the JDBC registry.)
        assertThat(env.getProperty("spring.modulith.events.republish-outstanding-events-on-restart", Boolean.class))
                .isTrue();
        assertThat(env.getProperty("spring.modulith.events.completion-mode")).isEqualTo("delete");
        assertThat(jdbc.queryForObject(
                "select table_schema from information_schema.tables where table_name = 'event_publication'",
                String.class)).isEqualTo("public");

        UUID id = UUID.randomUUID();
        String like = "%" + id + "%";

        // published in a transaction: the registry stores it with the commit
        transactions.executeWithoutResult(status -> events.publishEvent(new SkeletonCheckEvent(id)));

        // the first attempt fails; the publication stays, incomplete
        await().atMost(Duration.ofSeconds(15)).until(() -> listener.attempts(id) == 1);
        await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> assertThat(jdbc.queryForObject(
                "select count(*) from public.event_publication where completion_date is null and status = 'FAILED'"
                        + " and serialized_event like ?", Integer.class, like)).isEqualTo(1));

        // resubmitted: delivered again, completed, and deleted at completion
        incomplete.resubmitIncompletePublications(
                p -> p.getEvent() instanceof SkeletonCheckEvent e && e.id().equals(id));
        await().atMost(Duration.ofSeconds(15)).until(() -> listener.attempts(id) == 2);
        await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> assertThat(jdbc.queryForObject(
                "select count(*) from public.event_publication where serialized_event like ?", Integer.class, like))
                .isZero());
    }
}

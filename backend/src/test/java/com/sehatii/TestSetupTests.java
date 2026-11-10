package com.sehatii;

import static org.assertj.core.api.Assertions.assertThat;

import com.zaxxer.hikari.HikariDataSource;
import java.time.Duration;
import java.time.Instant;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * The test setup itself (D6, guide section 28; test plan 1.1, section 5; S7-24 and S7-25, PROPOSAL, recommended A):
 * the web context runs on the run's one container, and the shared helpers clean up what they made. No catalog id:
 * like {@code SchedulerFoundationTests}, it checks a foundation the catalog's tests stand on.
 * {@code SehatiiApplicationTests.theDatabaseIsTheRunsOneContainer} is the same check from the other context.
 */
class TestSetupTests extends WebTestBase {

    @Autowired
    DataSource dataSource;

    @Test
    void theDatabaseIsTheRunsOneContainer() {
        assertThat(((HikariDataSource) dataSource).getJdbcUrl())
                .isEqualTo(TestcontainersConfiguration.postgres().getJdbcUrl());
        assertThat(jdbc.queryForObject("show server_version", String.class)).startsWith("17.");
    }

    @Test
    void theAccountsHelperDeletesWhatItCreated_withTheirSessions() {
        long patient = accounts.create("PATIENT");
        long admin = accounts.create("ADMIN");
        accounts.session(patient);
        assertThat(count("select count(*) from identity.refresh_token where account_id = ?", patient)).isEqualTo(1);

        assertThat(accounts.deleteCreated()).isEqualTo(2);

        assertThat(count("select count(*) from identity.account where id in (?, ?)", patient, admin)).isZero();
        assertThat(count("select count(*) from identity.refresh_token where account_id = ?", patient)).isZero();
        assertThat(accounts.deleteCreated()).as("nothing left to delete").isZero();
        // the first admin, made at startup and not by the helper, stays (T-1203 reads it)
        assertThat(count("select count(*) from identity.account where lower(email) = 'admin@test.local'")).isEqualTo(1);
    }

    @Test
    void theClockCanBeStoppedAndGoesBackToTheRealTime() {
        Instant at = Instant.parse("2027-01-04T08:00:00Z");
        clock.fixAt(at);
        assertThat(clock.instant()).isEqualTo(at);
        clock.advance(Duration.ofMinutes(11));
        assertThat(clock.instant()).isEqualTo(at.plus(Duration.ofMinutes(11)));
        clock.reset();
        assertThat(Duration.between(Instant.now(), clock.instant()).abs()).isLessThan(Duration.ofSeconds(5));
    }

    private int count(String sql, Object... args) {
        Integer n = jdbc.queryForObject(sql, Integer.class, args);
        return n == null ? -1 : n;
    }
}

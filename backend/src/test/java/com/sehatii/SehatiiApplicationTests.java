package com.sehatii;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.zaxxer.hikari.HikariDataSource;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/**
 * The skeleton starts on PostgreSQL 17 with every migration applied (guide section 4).
 *
 * <p>T-2102 has two halves: "Flyway applies V001 to V013 on PostgreSQL 17" (migrations notes 1.3, section 8,
 * item 10) is checked here, with every later migration too (V014 since D2), so the list below grows with each
 * migration; "and refuses a checksum mismatch" (item 4) is OP-05 check 6, the second method (D4, guide section 20).
 */
class SehatiiApplicationTests extends DatabaseTestBase {

    /** The highest migration number in src/main/resources/db/migration: V014 since D2. */
    static final int LAST_MIGRATION = 14;

    @Autowired
    Flyway flyway;

    @Autowired
    DataSource dataSource;

    /** D6 (guide section 28): this context uses the run's one container, the one the web context uses too. */
    @Test
    void theDatabaseIsTheRunsOneContainer() {
        assertThat(((HikariDataSource) dataSource).getJdbcUrl())
                .isEqualTo(TestcontainersConfiguration.postgres().getJdbcUrl());
    }

    @Test
    void t2102_flywayAppliesEveryMigrationOnPostgres17() {
        List<Integer> applied = jdbc.queryForList(
                "select version from flyway_schema_history where success and version is not null order by installed_rank",
                String.class).stream().map(Integer::valueOf).toList();
        assertThat(applied).containsExactlyElementsOf(IntStream.rangeClosed(1, LAST_MIGRATION).boxed().toList());

        Integer failed = jdbc.queryForObject("select count(*) from flyway_schema_history where not success", Integer.class);
        assertThat(failed).isZero();

        String historySchema = jdbc.queryForObject(
                "select table_schema from information_schema.tables where table_name = 'flyway_schema_history'", String.class);
        assertThat(historySchema).isEqualTo("public");

        assertThat(jdbc.queryForObject("show server_version", String.class)).startsWith("17.");
    }

    /**
     * OP-05 check 6 (migrations notes 1.3, section 8, item 4): Boot's Flyway settings, and a changed migration stops
     * the start. Boot starts the application by calling {@code migrate()} on the Flyway it configured
     * ({@code FlywayMigrationInitializer}), and validate-on-migrate is on (Boot's default, which application.yml
     * keeps). So this takes that same configuration, migrates a fresh database on the same PostgreSQL 17, changes
     * one applied migration's checksum in the history, and calls {@code migrate()} again, as the next start would:
     * Flyway refuses with a checksum mismatch, so the application doesn't start.
     */
    @Test
    void t2102_aChangedMigrationStopsTheStart() {
        assertThat(flyway.getConfiguration().isValidateOnMigrate()).as("Boot's default, kept").isTrue();
        assertThat(flyway.getConfiguration().getLocations()).extracting(Object::toString)
                .containsExactly("classpath:db/migration");
        assertThat(flyway.getConfiguration().getTable()).isEqualTo("flyway_schema_history");

        HikariDataSource hikari = (HikariDataSource) dataSource;
        String database = "t2102_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        String url = hikari.getJdbcUrl().replaceFirst("/[^/?]+(\\?|$)", "/" + database + "$1");
        jdbc.execute("create database " + database);
        try {
            Flyway fresh = Flyway.configure(getClass().getClassLoader())
                    .configuration(flyway.getConfiguration())
                    .dataSource(url, hikari.getUsername(), hikari.getPassword())
                    .load();
            assertThat(fresh.migrate().migrationsExecuted).isEqualTo(LAST_MIGRATION);

            JdbcTemplate other = new JdbcTemplate(new DriverManagerDataSource(url, hikari.getUsername(),
                    hikari.getPassword()));
            String last = String.format("%03d", LAST_MIGRATION);
            assertThat(other.update("update public.flyway_schema_history set checksum = checksum + 1 where version = ?",
                    last)).isEqualTo(1);

            assertThatThrownBy(fresh::migrate)
                    .as("the next start refuses the changed migration")
                    .isInstanceOf(FlywayException.class)
                    .hasMessageContaining("checksum mismatch")
                    .hasMessageContaining(last);
        } finally {
            jdbc.execute("drop database if exists " + database + " with (force)");
        }
    }
}

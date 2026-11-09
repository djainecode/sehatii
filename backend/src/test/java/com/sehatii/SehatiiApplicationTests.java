package com.sehatii;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/**
 * The skeleton starts on PostgreSQL 17 with every migration applied (guide section 4).
 *
 * <p>T-2102 has two halves: "Flyway applies V001 to V013 on PostgreSQL 17" (migrations notes 1.3, section 8,
 * item 10) is checked here, with every later migration too (V014 since D2), so the list below grows with each
 * migration; "and refuses a checksum mismatch" (item 4) is OP-05 check 6, added in D4.
 */
@SpringBootTest
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class SehatiiApplicationTests {

    /** The highest migration number in src/main/resources/db/migration: V014 since D2. */
    static final int LAST_MIGRATION = 14;

    @Autowired
    JdbcTemplate jdbc;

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
}

package com.sehatii;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/**
 * The reference-data seed check (work-plan 1.2, section 4, "Reference-data seed check"; FR-SEED-01; S7-20,
 * PROPOSAL, recommended A; guide section 19.1): spike 1.1's checks 1 to 6, T-2201 to T-2206, moved into the skeleton
 * as JUnit tests on PostgreSQL 17, with the spike's own numbers ({@code spike-checks.sql} and
 * {@code spike-result.txt}). They read what V009 to V011 seeded, so a change to a seed CSV that changes a count
 * fails here first. The other 35 spike checks (T-2207 to T-2241) move in with D6's test setup.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({ TestcontainersConfiguration.class, WebTestSupport.class })
class SeedChecksTests {

    @Autowired
    JdbcTemplate jdbc;

    private int count(String sql) {
        Integer n = jdbc.queryForObject(sql, Integer.class);
        return n == null ? -1 : n;
    }

    @Test
    void t2201_seed69WilayasFiveWithACentre() {
        assertThat(count("select count(*) from directory.wilaya")).isEqualTo(69);
        assertThat(count("select count(centre_lat) from directory.wilaya")).isEqualTo(5);
    }

    @Test
    void t2202_seed152CommunesEachInsideItsWilaya() {
        assertThat(count("select count(*) from directory.commune")).isEqualTo(152);
        // the spike counted only; the title says "each inside its wilaya", so that part is checked too
        assertThat(count("select count(*) from directory.commune c left join directory.wilaya w"
                + " on w.code = c.wilaya_code where w.code is null")).isZero();
    }

    @Test
    void t2203_seed24Specialties70Services9Languages() {
        assertThat(count("select count(*) from directory.specialty")).isEqualTo(24);
        assertThat(count("select count(*) from directory.service")).isEqualTo(70);
        assertThat(count("select count(*) from directory.spoken_language")).isEqualTo(9);
    }

    @Test
    void t2204_seed324LabelsInEachOfEnArFr() {
        List<Map<String, Object>> byLanguage = jdbc.queryForList(
                "select language, count(*) as n from directory.reference_label group by language order by language");
        assertThat(byLanguage).extracting(row -> row.get("language")).containsExactly("ar", "en", "fr");
        assertThat(byLanguage).allSatisfy(row -> assertThat(((Number) row.get("n")).intValue()).isEqualTo(324));
    }

    @Test
    void t2205_seed882Synonyms() {
        assertThat(count("select count(*) from directory.reference_synonym")).isEqualTo(882);
    }

    @Test
    void t2206_seed11PlatformSettings22RolePermissions() {
        assertThat(count("select count(*) from directory.platform_setting")).isEqualTo(11);
        assertThat(count("select count(*) from identity.role_permission")).isEqualTo(22);
    }
}

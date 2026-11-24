package com.sehatii.practitioner.internal.seed;

import com.sehatii.TestcontainersConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/**
 * The base of the doctor seed's tests (S9-23 A; seed guide 0.3, section 7): the test profile with the seed turned on
 * through its property, {@code sehatii.seed.enabled}, and test data's password. Not the dev profile, which opens the
 * SMS panel and imports backend/.env.
 *
 * <p>The property makes this a third Spring test context (S7-25 A counted two: a CN-9 line). It uses the run's one
 * PostgreSQL container ({@link TestcontainersConfiguration}). The runner seeds the four doctors when this context
 * starts; each test then starts from what it needs ({@link SeededRows#deleteAll}, then a run of the seed) and deletes
 * the seeded rows when it ends, so no other test sees them (S7-24 A).
 */
@SpringBootTest(properties = { "sehatii.seed.enabled=true", "sehatii.seed.doctor-password=" + SeedTestBase.PASSWORD })
@ActiveProfiles("test")
@Import({ TestcontainersConfiguration.class, DoctorApprovedProbe.class })
abstract class SeedTestBase {

    /** Test data 1.0's password, the dev profile's value. */
    static final String PASSWORD = "TestPass-2026";

    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    protected DoctorSeed seed;

    @AfterEach
    void deleteSeededRows() {
        SeededRows.deleteAll(jdbc);
    }
}

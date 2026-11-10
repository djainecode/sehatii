package com.sehatii;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/**
 * The base of the tests that need the application on the database but not the web test support (guide section 28):
 * the contract check (T-9001), which must see only the application's own operations, the start and migration checks
 * (T-2102), Hibernate's validation (T-2101) and the spike checks (T-2207 to T-2241).
 *
 * <p>Every class extending it shares one Spring context (the same configuration means Spring's test context cache
 * returns the same context), and that context uses the run's one PostgreSQL container
 * ({@link TestcontainersConfiguration}), which {@link WebTestBase}'s context uses too. So a run starts two contexts
 * and one container (S7-25, PROPOSAL, recommended A).
 *
 * <p>Each test cleans its own rows (test plan 1.1, section 5; S7-24, PROPOSAL, recommended A): a test that commits
 * rows deletes them in a {@code finally}, and a database-only check runs in a transaction that rolls back.
 */
@SpringBootTest
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
public abstract class DatabaseTestBase {

    @Autowired
    protected JdbcTemplate jdbc;
}

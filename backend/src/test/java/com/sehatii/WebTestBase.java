package com.sehatii;

import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/**
 * The base of the web tests (guide section 28): MockMvc behind the real filter chain (S6-14 A), the shared
 * {@link WebTestSupport} (the adjustable clock, the developer-tools mode, accounts and sessions, the test-only probe
 * endpoints), and the run's one PostgreSQL container ({@link TestcontainersConfiguration}).
 *
 * <p>Every class extending it shares one Spring context. After each test this class puts the shared state back
 * (test plan 1.1, section 5; S7-24 A):
 * <ul>
 *   <li>the recording mail sender releases any held send and forgets what it recorded;</li>
 *   <li>the clock goes back to the real time and the developer-tools mode back to OFF, so a test that moved them
 *       can't change the next test's result;</li>
 *   <li>the accounts the test made through {@link WebTestSupport.Accounts} are deleted, with their rows in
 *       identity's tables (sessions, links, channel choices, profiles).</li>
 * </ul>
 * Rows a test makes another way (appointments, event publications, a scratch table) are that test's to delete, in a
 * {@code finally}. Subclasses don't redeclare the fields below.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({ TestcontainersConfiguration.class, WebTestSupport.class })
public abstract class WebTestBase {

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    protected WebTestSupport.Accounts accounts;

    @Autowired
    protected WebTestSupport.MutableClock clock;

    @Autowired
    protected WebTestSupport.MutableDevTools devTools;

    @Autowired
    protected WebTestSupport.RecordingMailSender mail;

    @Autowired
    protected WebTestSupport.GuestBookings guests;

    /** JUnit runs a subclass's own {@code @AfterEach} methods before this one. */
    @AfterEach
    protected void putTheSharedStateBack() {
        mail.reset();
        clock.reset();
        devTools.reset();
        accounts.deleteCreated();
        guests.deleteCreated();
    }
}

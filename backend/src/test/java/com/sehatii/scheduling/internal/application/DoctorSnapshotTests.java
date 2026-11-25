package com.sehatii.scheduling.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.sehatii.PracticeFixtures;
import com.sehatii.WebTestBase;
import com.sehatii.practitioner.DoctorApproved;
import com.sehatii.search.internal.readmodel.SearchReadModel;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Scheduling's EV-09 consumer (slice 6 guide 0.4, section 1.1; S9-21 A; slice 7 guide 0.2, section 1): the first
 * DoctorApproved writes the doctor's snapshot row from IF-07's facts; a second one, as the doctor seed sends at every
 * start, rewrites the minimum level and the account, and never the suspended flag. No catalog id (S9-21 A's test).
 *
 * <p>Search's EV-09 consumer handles the same events on another thread. After each publication the test also waits
 * for search's entry to be written (or rewritten), as slice 6's T-2109 does, so no refresh can land after the clean-up
 * and leave a stray entry.
 */
class DoctorSnapshotTests extends WebTestBase {

    @Autowired
    SearchReadModel readModel;

    @Autowired
    ApplicationEventPublisher events;

    @Autowired
    TransactionTemplate transactions;

    private PracticeFixtures fixtures;

    @BeforeEach
    void fixtures() {
        fixtures = new PracticeFixtures(jdbc, accounts, readModel);
    }

    @AfterEach
    void deleteTheDoctor() {
        fixtures.deleteCreated();
    }

    private Map<String, Object> snapshot(long doctorId) {
        List<Map<String, Object>> rows = jdbc.queryForList("select account_id, suspended, minimum_level, updated_at"
                + " from scheduling.doctor_snapshot where doctor_id = ?", doctorId);
        return rows.isEmpty() ? null : rows.getFirst();
    }

    /** Search's entry for the doctor: its refresh time as text, or null when there's none yet. */
    private String searchEntry(long doctorId) {
        List<String> rows = jdbc.queryForList("select refreshed_at::text from search.doctor_entry where doctor_id = ?",
                String.class, doctorId);
        return rows.isEmpty() ? null : rows.getFirst();
    }

    @Test
    void ev09WritesTheSnapshot_andARepublicationKeepsTheSuspension() {
        PracticeFixtures.Doctor d = fixtures.doctor("Approved", "UROLOGY").inPerson("CABINET", "2501").noSnapshot()
                .create();
        assertThat(snapshot(d.doctorId())).isNull();

        transactions.executeWithoutResult(s -> events.publishEvent(new DoctorApproved(d.doctorId(), d.accountId())));
        await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> assertThat(snapshot(d.doctorId())).isNotNull());
        await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> assertThat(searchEntry(d.doctorId())).isNotNull());
        String firstRefresh = searchEntry(d.doctorId());
        Map<String, Object> first = snapshot(d.doctorId());
        assertThat(((Number) first.get("account_id")).longValue()).isEqualTo(d.accountId());
        assertThat(first.get("suspended")).isEqualTo(false);
        assertThat(first.get("minimum_level")).isEqualTo("GUEST");

        // suspended meanwhile (EV-02's job, set directly), and the level raised on the profile
        jdbc.update("update scheduling.doctor_snapshot set suspended = true where doctor_id = ?", d.doctorId());
        jdbc.update("update practitioner.doctor_profile set minimum_level = 'REGISTERED' where id = ?", d.doctorId());
        transactions.executeWithoutResult(s -> events.publishEvent(new DoctorApproved(d.doctorId(), d.accountId())));
        await().atMost(Duration.ofSeconds(15)).untilAsserted(() ->
                assertThat(snapshot(d.doctorId()).get("minimum_level")).isEqualTo("REGISTERED"));
        await().atMost(Duration.ofSeconds(15)).untilAsserted(() ->
                assertThat(searchEntry(d.doctorId())).isNotEqualTo(firstRefresh));
        assertThat(snapshot(d.doctorId()).get("suspended")).as("S9-21 A: EV-09 never lifts a suspension")
                .isEqualTo(true);
    }
}

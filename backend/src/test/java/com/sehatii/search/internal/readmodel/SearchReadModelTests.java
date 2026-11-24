package com.sehatii.search.internal.readmodel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.sehatii.PracticeFixtures;
import com.sehatii.WebTestBase;
import com.sehatii.practitioner.AvailabilityChanged;
import com.sehatii.practitioner.DoctorApproved;
import com.sehatii.practitioner.DoctorProfileChanged;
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
 * Search's read model (slice 6 guide 0.4, section 2): T-2105, JB-08's rebuild, and T-2109, the consumers of EV-09,
 * EV-11 and EV-12. The doctors are written into practitioner's tables by {@link PracticeFixtures}; the read model is
 * then filled only by the code under test.
 */
class SearchReadModelTests extends WebTestBase {

    private static final String SPECIALTY = "UROLOGY";

    @Autowired
    private SearchReadModel readModel;

    @Autowired
    private SearchRebuild rebuild;

    @Autowired
    private ApplicationEventPublisher events;

    @Autowired
    private TransactionTemplate transactions;

    private PracticeFixtures fixtures;

    @BeforeEach
    void fixtures() {
        fixtures = new PracticeFixtures(jdbc, accounts, readModel);
    }

    @AfterEach
    void deleteTheDoctorsAndTheGhosts() {
        jdbc.update("delete from search.doctor_entry where slug like 'ghost-%'");
        fixtures.deleteCreated();
    }

    private Map<String, Object> entry(long doctorId) {
        List<Map<String, Object>> rows = jdbc.queryForList("select slug, first_name, family_name, specialty_code,"
                + " verified, coverage_agreement, booking_mode, public_phone, profile_exposure, location_kind,"
                + " location_code, lowest_price, lowest_price_type_name, listed from search.doctor_entry"
                + " where doctor_id = ?", doctorId);
        return rows.isEmpty() ? null : rows.getFirst();
    }

    private List<String> offerings(long doctorId) {
        return jdbc.queryForList("select type || ':' || bookable || ':' || coalesce(commune_code, '-')"
                + " from search.offering_entry where doctor_id = ? order by offering_id", String.class, doctorId);
    }

    private List<String> children(long doctorId) {
        return jdbc.queryForList("select 'term ' || kind || ' ' || code from search.doctor_term where doctor_id = ?"
                + " union all select 'language ' || language_code from search.doctor_language where doctor_id = ?"
                + " union all select 'coverage ' || c.wilaya_code || coalesce(c.commune_code, '') from"
                + " search.offering_coverage_entry c join search.offering_entry o on o.offering_id = c.offering_id"
                + " where o.doctor_id = ? order by 1", String.class, doctorId, doctorId, doctorId);
    }

    private void ghost(long doctorId, String slug) {
        jdbc.update("insert into search.doctor_entry (doctor_id, slug, first_name, family_name, specialty_code,"
                + " verified, coverage_agreement, booking_mode, profile_exposure, location_kind, location_code, listed,"
                + " refreshed_at) values (?, ?, 'Old', 'Ghost', 'UROLOGY', true, false, 'APPOINTMENTS',"
                + " 'FULL_AT_BOOKING', 'VIDEO', null, true, now() - interval '1 hour')", doctorId, slug);
    }

    @Test
    void t2105_jb08RewritesEveryListedDoctor_dropsTheOthers_andASecondRunChangesNothing() {
        PracticeFixtures.Doctor listed = fixtures.doctor("Kaci", SPECIALTY).firstName("Lina")
                .inPerson("CABINET", "2501").video().home("25", "1601").languages("ar", "kab")
                .services("UROLOGY-KIDNEY-STONES").coverageAgreement().create();
        PracticeFixtures.Doctor stale = fixtures.doctor("Mansouri", SPECIALTY).inPerson("CLINIC", "2506").create();
        PracticeFixtures.Doctor unlisted = fixtures.doctor("Nouri", SPECIALTY).cabinetWithoutWindow("2501").create();
        PracticeFixtures.Doctor suspended = fixtures.doctor("Ouali", SPECIALTY).inPerson("CABINET", "2501").create();
        PracticeFixtures.Doctor inactive = fixtures.doctor("Rahmani", SPECIALTY).inPerson("CABINET", "2501")
                .inactive().create();
        // What the read model holds before the run: a stale entry, entries of doctors no longer listed, an entry for
        // a doctor that doesn't exist, and an entry holding a listed doctor's slug under another id.
        ghost(stale.doctorId(), "ghost-stale-" + stale.doctorId());
        ghost(unlisted.doctorId(), "ghost-unlisted-" + unlisted.doctorId());
        ghost(suspended.doctorId(), "ghost-suspended-" + suspended.doctorId());
        ghost(inactive.doctorId(), "ghost-inactive-" + inactive.doctorId());
        ghost(-1, "ghost-nobody");
        ghost(-2, listed.slug());
        accounts.suspend(suspended.accountId());

        SearchRebuild.Run first = rebuild.rebuild();

        assertThat(first.failed()).isZero();
        Map<String, Object> e = entry(listed.doctorId());
        assertThat(e).isNotNull();
        assertThat(e.get("slug")).isEqualTo(listed.slug());
        assertThat(e.get("first_name")).isEqualTo("Lina");
        assertThat(e.get("family_name")).isEqualTo("Kaci");
        assertThat(e.get("specialty_code")).isEqualTo(SPECIALTY);
        assertThat(e.get("verified")).isEqualTo(true);
        assertThat(e.get("coverage_agreement")).isEqualTo(true);
        assertThat(e.get("booking_mode")).isEqualTo("APPOINTMENTS");
        assertThat(e.get("profile_exposure")).isEqualTo("FULL_AT_BOOKING");
        assertThat(e.get("location_kind")).isEqualTo("COMMUNE");
        assertThat(e.get("location_code")).isEqualTo("2501");
        assertThat(e.get("lowest_price")).isNull();
        assertThat(e.get("listed")).isEqualTo(true);
        assertThat(offerings(listed.doctorId())).containsExactly("CABINET:true:2501", "VIDEO:true:-", "HOME:true:-");
        assertThat(children(listed.doctorId())).containsExactly("coverage 161601", "coverage 25", "language ar",
                "language kab", "term SERVICE UROLOGY-KIDNEY-STONES", "term SPECIALTY UROLOGY");
        assertThat(entry(stale.doctorId()).get("family_name")).isEqualTo("Mansouri");
        assertThat(entry(stale.doctorId()).get("slug")).isEqualTo(stale.slug());
        assertThat(entry(unlisted.doctorId())).as("no live offering").isNull();
        assertThat(entry(suspended.doctorId())).as("suspended account").isNull();
        assertThat(entry(inactive.doctorId())).as("inactive profile").isNull();
        assertThat(entry(-1)).as("no such doctor").isNull();
        assertThat(entry(-2)).as("the slug's stale holder").isNull();

        List<Map<String, Object>> before = jdbc.queryForList("select doctor_id, slug, family_name, location_code"
                + " from search.doctor_entry order by doctor_id");
        List<String> beforeChildren = children(listed.doctorId());
        SearchRebuild.Run second = rebuild.rebuild();
        assertThat(second.failed()).isZero();
        assertThat(second.deleted()).isZero();
        assertThat(jdbc.queryForList("select doctor_id, slug, family_name, location_code from search.doctor_entry"
                + " order by doctor_id")).isEqualTo(before);
        assertThat(children(listed.doctorId())).isEqualTo(beforeChildren);
    }

    @Test
    void t2109_theReadModelFollowsEv09Ev11AndEv12() {
        PracticeFixtures.Doctor d = fixtures.doctor("Saidi", SPECIALTY).inPerson("CABINET", "2501")
                .video(false, null).languages("fr").create();
        long cabinet = d.offeringIds().get(0);
        long video = d.offeringIds().get(1);
        assertThat(entry(d.doctorId())).isNull();

        // EV-09: the doctor appears, with its live offerings only (the video has no window yet)
        transactions.executeWithoutResult(s -> events.publishEvent(new DoctorApproved(d.doctorId(), d.accountId())));
        await().atMost(Duration.ofSeconds(15)).untilAsserted(() ->
                assertThat(offerings(d.doctorId())).containsExactly("CABINET:true:2501"));

        // EV-11: a window on the video makes it live
        jdbc.update("insert into practitioner.availability_window (doctor_id, offering_id, day_of_week, start_time,"
                + " end_time) values (?, ?, 6, '14:00', '16:00')", d.doctorId(), video);
        transactions.executeWithoutResult(s -> events.publishEvent(new AvailabilityChanged(d.doctorId())));
        await().atMost(Duration.ofSeconds(15)).untilAsserted(() ->
                assertThat(offerings(d.doctorId())).containsExactly("CABINET:true:2501", "VIDEO:true:-"));

        // EV-12: profile facts (the coverage label, a language, the public phone)
        jdbc.update("update practitioner.doctor_profile set coverage_agreement = true, public_phone = '+21331000001'"
                + " where id = ?", d.doctorId());
        jdbc.update("insert into practitioner.doctor_spoken_language (doctor_id, language_code) values (?, 'kab')",
                d.doctorId());
        transactions.executeWithoutResult(s -> events.publishEvent(new DoctorProfileChanged(d.doctorId())));
        await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> {
            Map<String, Object> e = entry(d.doctorId());
            assertThat(e.get("coverage_agreement")).isEqualTo(true);
            assertThat(e.get("public_phone")).isEqualTo("+21331000001");
            assertThat(children(d.doctorId())).contains("language fr", "language kab");
        });

        // EV-11 again: the cabinet's window goes, the cabinet is no longer live, the location line follows
        jdbc.update("update practitioner.availability_window set active = false where offering_id = ?", cabinet);
        transactions.executeWithoutResult(s -> events.publishEvent(new AvailabilityChanged(d.doctorId())));
        await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> {
            assertThat(offerings(d.doctorId())).containsExactly("VIDEO:true:-");
            assertThat(entry(d.doctorId()).get("location_kind")).isEqualTo("VIDEO");
        });

        // EV-11 once more: nothing live, so the doctor leaves search
        jdbc.update("update practitioner.offering set active = false where doctor_id = ?", d.doctorId());
        transactions.executeWithoutResult(s -> events.publishEvent(new AvailabilityChanged(d.doctorId())));
        await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> assertThat(entry(d.doctorId())).isNull());
    }
}

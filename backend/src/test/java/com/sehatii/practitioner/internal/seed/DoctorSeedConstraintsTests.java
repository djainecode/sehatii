package com.sehatii.practitioner.internal.seed;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sehatii.practitioner.PracticeQuery;
import com.sehatii.practitioner.PracticeQuery.OfferingFacts;
import com.sehatii.practitioner.PracticeQuery.WindowFacts;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * T-2243 (S9-23 A, point 1; seed guide 0.3, section 7): the seeded rows hold V004's constraints, and IF-07's first
 * part reads them back: Doctor B with no consultation type, Doctor C on its 30-minute grid. Each refused write runs in
 * its own transaction that rolls back, and names the constraint that refused it.
 */
class DoctorSeedConstraintsTests extends SeedTestBase {

    /** A week from Sunday 29 November to Saturday 5 December 2026. */
    private static final LocalDate SUNDAY = LocalDate.of(2026, 11, 29);
    private static final LocalDate SATURDAY = LocalDate.of(2026, 12, 5);

    @Autowired
    PracticeQuery practice;

    @Autowired
    PlatformTransactionManager transactions;

    private long a;
    private long b;
    private long c;
    private long d;

    @BeforeEach
    void seedTheFour() {
        SeededRows.deleteAll(jdbc);
        seed.seed();
        a = practice.doctorIdOfSlug("test-doctor-a").orElseThrow();
        b = practice.doctorIdOfSlug("test-doctor-b").orElseThrow();
        c = practice.doctorIdOfSlug("test-doctor-c").orElseThrow();
        d = practice.doctorIdOfSlug("test-doctor-d").orElseThrow();
    }

    /** Runs the write in a transaction that rolls back, and expects the named constraint to refuse it. */
    private void refused(String constraint, String sql, Object... args) {
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            status.setRollbackOnly();
            assertThatThrownBy(() -> jdbc.update(sql, args)).isInstanceOf(DataIntegrityViolationException.class)
                    .satisfies(e -> assertThat(((DataIntegrityViolationException) e).getMostSpecificCause()
                            .getMessage()).contains(constraint));
        });
    }

    private long offeringOf(long doctorId, String type) {
        return practice.offerings(doctorId).stream().filter(o -> o.type().equals(type)).findFirst().orElseThrow()
                .offeringId();
    }

    @Test
    void t2243_theSeededRowsHoldV004AndIf07ReadsThemBack() {
        // the window exclusion: an overlapping active window on Doctor A's Sunday morning
        long cabinetA = offeringOf(a, "CABINET");
        refused("window_no_overlap_ex", "insert into practitioner.availability_window (doctor_id, offering_id,"
                + " day_of_week, start_time, end_time) values (?, ?, 7, '10:00', '11:00')", a, cabinetA);
        // the offering's location check: a CLINIC needs an address and a point
        refused("offering_location_ck", "insert into practitioner.offering (doctor_id, type) values (?, 'CLINIC')", d);
        // HOME has no address: Doctor B's has none, and one with an address is refused
        OfferingFacts homeB = practice.offering(offeringOf(b, "HOME")).orElseThrow();
        assertThat(homeB.addressLine()).isNull();
        assertThat(homeB.wilayaCode()).isNull();
        assertThat(homeB.lat()).isNull();
        refused("offering_location_ck", "insert into practitioner.offering (doctor_id, type, address_line,"
                + " wilaya_code, commune_code, lat, lng) values (?, 'HOME', 'x', '09', '0901', 36.48, 2.8283)", c);
        // the coverage row's uniqueness: a second "whole wilaya 35" row for the same offering (NULLS NOT DISTINCT)
        refused("coverage_area_uq", "insert into practitioner.offering_coverage_area (offering_id, wilaya_code)"
                + " values (?, '35')", homeB.offeringId());
        // the removed file record: four of them, and a removed record that keeps its storage key is refused
        assertThat(jdbc.queryForObject("select count(*) from practitioner.file_record f join practitioner.application"
                + " p on p.document_file_id = f.id where p.licence_key in (" + SeededRows.licenceKeys() + ")"
                + " and f.removed_at is not null and f.storage_key is null", Integer.class)).isEqualTo(4);
        refused("file_record_removed_ck", "insert into practitioner.file_record (purpose, owner_id, original_name,"
                + " content_type, size_bytes, checksum_sha256, storage_key, removed_at) values ('APPLICATION_DOCUMENT',"
                + " 1, 'x.pdf', 'application/pdf', 1, sha256(''::bytea), 'kept', now())");

        // IF-07: Doctor B has no consultation type; its slots run on the 20-minute default
        assertThat(practice.consultationTypes(b)).isEmpty();
        assertThat(practice.offerings(b)).extracting(OfferingFacts::type).containsExactly("CABINET", "HOME");
        assertThat(practice.offerings(b)).extracting(OfferingFacts::slotLengthMinutes).containsOnly(20);
        assertThat(practice.windows(b, SUNDAY, SATURDAY)).hasSize(10);

        // IF-07: Doctor C on its 30-minute grid, Sunday to Thursday 08:00 to 12:00, the offering's override
        OfferingFacts cabinetC = practice.offering(offeringOf(c, "CABINET")).orElseThrow();
        assertThat(cabinetC.slotLengthOverride()).isEqualTo(30);
        assertThat(cabinetC.slotLengthMinutes()).isEqualTo(30);
        assertThat(practice.doctor(c).orElseThrow().defaultSlotLengthMinutes()).isEqualTo(20);
        assertThat(practice.consultationTypes(c)).extracting(PracticeQuery.TypeFacts::durationMinutes)
                .containsExactly(30);
        List<WindowFacts> week = practice.windows(c, SUNDAY, SATURDAY);
        assertThat(week).extracting(WindowFacts::date).containsExactly(SUNDAY, SUNDAY.plusDays(1),
                SUNDAY.plusDays(2), SUNDAY.plusDays(3), SUNDAY.plusDays(4));
        assertThat(week).allSatisfy(w -> {
            assertThat(w.offeringId()).isEqualTo(cabinetC.offeringId());
            assertThat(w.start()).isEqualTo(LocalTime.of(8, 0));
            assertThat(w.end()).isEqualTo(LocalTime.of(12, 0));
            assertThat(Duration.between(w.start(), w.end()).toMinutes() % cabinetC.slotLengthMinutes()).isZero();
        });
        assertThat(week.stream().mapToLong(w -> Duration.between(w.start(), w.end()).toMinutes()
                / cabinetC.slotLengthMinutes()).sum()).isEqualTo(40);
        // a day off on the Monday removes that day's window (rolled back)
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            status.setRollbackOnly();
            jdbc.update("insert into practitioner.day_off (doctor_id, from_date, to_date) values (?, ?, ?)", c,
                    SUNDAY.plusDays(1), SUNDAY.plusDays(1));
            assertThat(practice.windows(c, SUNDAY, SATURDAY)).extracting(WindowFacts::date)
                    .doesNotContain(SUNDAY.plusDays(1)).hasSize(4);
        });

        // the other two through IF-07: A's video on the default, D's two types, and the doctor and account lookups
        assertThat(practice.offering(offeringOf(a, "VIDEO")).orElseThrow().slotLengthMinutes()).isEqualTo(20);
        assertThat(practice.consultationTypes(d)).extracting(PracticeQuery.TypeFacts::durationMinutes)
                .containsExactly(20, 40);
        long accountC = practice.doctor(c).orElseThrow().accountId();
        assertThat(practice.doctorIdOfAccount(accountC)).contains(c);
        assertThat(practice.doctor(c).orElseThrow().allowedSms()).isTrue();
        assertThat(practice.doctor(d).orElseThrow().allowedSms()).isFalse();
        assertThat(practice.doctor(-1)).isEmpty();
        assertThat(practice.offering(-1)).isEmpty();
    }
}

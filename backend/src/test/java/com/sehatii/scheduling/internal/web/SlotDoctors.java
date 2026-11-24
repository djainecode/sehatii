package com.sehatii.scheduling.internal.web;

import com.sehatii.WebTestSupport;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Doctors for the slot tests, written straight into practitioner's tables, as the doctor seed writes them (seed guide
 * 0.5, section 6.2), and the occupying appointments that block their cells. {@link #deleteCreated} removes them;
 * the accounts go with {@link WebTestSupport.Accounts#deleteCreated}. Tests may write across schemas; the
 * application may not.
 */
final class SlotDoctors {

    private static final AtomicInteger SEQUENCE = new AtomicInteger();

    /** A doctor: its profile, account, slug, one CABINET offering, and its types' ids (empty when it has none). */
    record Doctor(long doctorId, long accountId, String slug, long offeringId, List<Long> typeIds) {
    }

    private final JdbcTemplate jdbc;
    private final WebTestSupport.Accounts accounts;
    private final List<Long> doctors = new ArrayList<>();
    private final List<Long> appointments = new ArrayList<>();
    private final List<Long> profiles = new ArrayList<>();

    SlotDoctors(JdbcTemplate jdbc, WebTestSupport.Accounts accounts) {
        this.jdbc = jdbc;
        this.accounts = accounts;
    }

    /**
     * A doctor with a CABINET offering in Algiers on this slot length, a window from {@code start} to {@code end} on
     * each of these ISO days, a horizon of {@code weeks}, and one type per duration (none for an empty array).
     */
    Doctor create(int slotLength, int weeks, String start, String end, List<Integer> days, int... typeDurations) {
        int n = SEQUENCE.incrementAndGet();
        long account = accounts.create("DOCTOR");
        String licence = "SLOT-LIC-" + n + "-" + System.nanoTime();
        long file = jdbc.queryForObject("insert into practitioner.file_record (purpose, owner_id, original_name,"
                + " content_type, size_bytes, checksum_sha256, storage_key, removed_at) values ('APPLICATION_DOCUMENT',"
                + " 0, 'x.pdf', 'application/pdf', 1, sha256(''::bytea), null, now()) returning id", Long.class);
        long application = jdbc.queryForObject("insert into practitioner.application (first_name, family_name, email,"
                + " phone, specialty_code, licence_number, licence_key, wilaya_code, status, submitted_at, decided_at,"
                + " decided_by_account_id, document_file_id, account_id, language) values ('Slot', 'Doctor', ?, ?,"
                + " 'GENERAL-MEDICINE', ?, ?, '16', 'APPROVED', now(), now(), ?, ?, ?, 'fr') returning id", Long.class,
                "slot-doctor-" + n + "@test.local", String.format("+2135598%05d", n % 100_000), licence,
                licence.toLowerCase(), account, file, account);
        jdbc.update("update practitioner.file_record set owner_id = ? where id = ?", application, file);
        String slug = "slot-doctor-" + n + "-" + Long.toString(System.nanoTime(), 36);
        long doctor = jdbc.queryForObject("insert into practitioner.doctor_profile (account_id, application_id, slug,"
                + " specialty_code, licence_number, licence_key, verified_at, verified_by_account_id, booking_mode,"
                + " minimum_level, modification_policy, cancellation_window_hours, horizon_weeks,"
                + " default_slot_length_minutes, price_visibility, profile_exposure, allowed_email, allowed_sms)"
                + " values (?, ?, ?, 'GENERAL-MEDICINE', ?, ?, now(), ?, 'APPOINTMENTS', 'GUEST', 'FREE', 6, ?, ?,"
                + " 'HIDDEN', 'FULL_AT_BOOKING', true, false) returning id", Long.class, account, application, slug,
                licence, licence.toLowerCase(), account, weeks, slotLength);
        doctors.add(doctor);
        long offering = jdbc.queryForObject("insert into practitioner.offering (doctor_id, type, address_line,"
                + " wilaya_code, commune_code, lat, lng) values (?, 'CABINET', 'Cabinet', '16', '1601', 36.7538, 3.0588)"
                + " returning id", Long.class, doctor);
        for (int day : days) {
            jdbc.update("insert into practitioner.availability_window (doctor_id, offering_id, day_of_week,"
                    + " start_time, end_time) values (?, ?, ?, ?::time, ?::time)", doctor, offering, day, start, end);
        }
        List<Long> types = new ArrayList<>();
        for (int duration : typeDurations) {
            types.add(jdbc.queryForObject("insert into practitioner.consultation_type (doctor_id, name,"
                    + " duration_minutes) values (?, ?, ?) returning id", Long.class, doctor, "Type " + duration,
                    duration));
        }
        return new Doctor(doctor, account, slug, offering, types);
    }

    /** An occupying (CONFIRMED) guest appointment of the doctor from {@code start}, on any offering id. */
    void occupy(Doctor d, long offeringId, Instant start, int minutes) {
        int n = SEQUENCE.incrementAndGet();
        String phone = String.format("+2135597%05d", n % 100_000);
        long profile = jdbc.queryForObject("insert into identity.patient_profile (kind, first_name, family_name, phone,"
                + " language) values ('GUEST', 'Test', 'Guest', ?, 'fr') returning id", Long.class, phone);
        profiles.add(profile);
        appointments.add(jdbc.queryForObject("insert into scheduling.appointment (doctor_id, offering_id,"
                + " offering_type, duration_minutes, start_at, end_at, status, origin, patient_profile_id, guest_phone,"
                + " idempotency_key) values (?, ?, 'CABINET', ?, ?, ?, 'CONFIRMED', 'GUEST', ?, ?, gen_random_uuid())"
                + " returning id", Long.class, d.doctorId(), offeringId, minutes, utc(start),
                utc(start.plusSeconds(60L * minutes)), profile, phone));
    }

    void deleteCreated() {
        for (Long id : appointments) {
            jdbc.update("delete from scheduling.appointment where id = ?", id);
        }
        appointments.clear();
        for (Long id : profiles) {
            jdbc.update("delete from identity.patient_profile where id = ?", id);
        }
        profiles.clear();
        for (Long id : doctors) {
            jdbc.update("delete from practitioner.availability_window where doctor_id = ?", id);
            jdbc.update("delete from practitioner.consultation_type where doctor_id = ?", id);
            jdbc.update("delete from practitioner.day_off where doctor_id = ?", id);
            jdbc.update("delete from practitioner.offering where doctor_id = ?", id);
            Long application = jdbc.queryForObject("select application_id from practitioner.doctor_profile"
                    + " where id = ?", Long.class, id);
            Long file = jdbc.queryForObject("select document_file_id from practitioner.application where id = ?",
                    Long.class, application);
            jdbc.update("delete from practitioner.doctor_profile where id = ?", id);
            jdbc.update("delete from practitioner.application where id = ?", application);
            jdbc.update("delete from practitioner.file_record where id = ?", file);
        }
        doctors.clear();
    }

    private static OffsetDateTime utc(Instant instant) {
        return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}

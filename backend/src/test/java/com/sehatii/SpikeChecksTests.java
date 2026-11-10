package com.sehatii;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.sehatii.shared.ViolatedConstraint;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.test.context.transaction.AfterTransaction;
import org.springframework.transaction.annotation.Transactional;

/**
 * Spike 1.1's checks 7 to 41 (step 5, OP-05; {@code docs/04-design/schema/spike_v1.1/spike-checks.sql} and
 * {@code spike-result.txt}), T-2207 to T-2241, moved into the skeleton as JUnit tests on the run's PostgreSQL 17
 * (D6, guide section 29; checks 1 to 6 are {@code SeedChecksTests}, D4). The spike's own script stays frozen as
 * step 5's evidence; these tests are what CI runs from now on, so a migration that weakens one of these rules fails
 * the build.
 *
 * <p>What changed from the script, and why:
 * <ul>
 *   <li>The script ran its checks one after another in one throwaway database, so check 23 relied on check 22's row.
 *       Here each test is independent: it makes the rows it needs (the spike's practitioner fixtures, then the rows
 *       an earlier check had left), then runs the statement under test.</li>
 *   <li>Each test runs in a transaction that rolls back ({@code @Transactional} on a test), so nothing stays in the
 *       shared database (test plan 1.1, section 5; S7-24, PROPOSAL, recommended A). {@link #nothingStayed()} checks
 *       that after every test.</li>
 *   <li>A refusal is checked by its SQLSTATE, as the script did, and also by the constraint's name, read from
 *       PostgreSQL's error field ({@link ViolatedConstraint}), so a 23514 from the wrong check can't pass. The names
 *       come from a dry run of these statements on the migrated schema (tools/step7-d6_v1.0).</li>
 *   <li>The values are the spike's: the doctors 900001 to 900006, the 2030 dates, the {@code +2136610000xx} phones,
 *       the {@code @example.dz} emails, the accounts 500 and 501. None of them meets a row another test commits.</li>
 * </ul>
 */
@Transactional
class SpikeChecksTests extends DatabaseTestBase {

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{(\\w+)}");

    /** The fixture ids of this test: file, application, doctor, doctor2, cabinet, video. */
    private final Map<String, Long> fx = new HashMap<>();

    // ---- 2. Search terms (FR-SRC-09): the normalization and the trigram index ----

    /** T-2207, spike check 7: normalize: French accents. */
    @Test
    void t2207_normalizeFrenchAccents() {
        assertThat(normalize("Pédiatre")).isEqualTo("pediatre");
    }

    /** T-2208, spike check 8: normalize: Arabic alef and ta marbuta variants. */
    @Test
    void t2208_normalizeArabicAlefAndTaMarbutaVariants() {
        assertThat(normalize("أسنان إطفال آلام مدرسة")).isEqualTo("اسنان اطفال الام مدرسه");
    }

    /** T-2209, spike check 9: normalize: Arabic diacritics and tatweel. */
    @Test
    void t2209_normalizeArabicDiacriticsAndTatweel() {
        assertThat(normalize("طَبِيـب")).isEqualTo("طبيب");
    }

    /** T-2210, spike check 10: trigram: Darija "tbib" finds GENERAL-MEDICINE. */
    @Test
    void t2210_trigramDarijaTbibFindsGeneralMedicine() {
        Boolean found = jdbc.queryForObject("select exists (select 1 from directory.reference_synonym"
                + " where term_key % directory.normalize_term(?) and code = 'GENERAL-MEDICINE')", Boolean.class, "tbib");
        assertThat(found).as("similarity search over term_key").isTrue();
    }

    // ---- 3. Practitioner fixtures, then the window exclusion (DR-04) ----

    /** T-2211, spike check 11: window exclusion: the minute-range expression is in a gist index. */
    @Test
    void t2211_windowExclusionMinuteRangeIsInAGistIndex() {
        String indexdef = jdbc.queryForObject("select indexdef from pg_indexes where schemaname = 'practitioner'"
                + " and indexname = 'window_no_overlap_ex'", String.class);
        assertThat(indexdef).containsIgnoringCase("gist").containsIgnoringCase("int4range");
    }

    /** T-2212, spike check 12: window exclusion: an overlap on the same day, another offering, is refused. */
    @Test
    void t2212_windowOverlapSameDayAnotherOfferingIsRefused() {
        fixtures();
        assertRefused("""
                INSERT INTO practitioner.availability_window (doctor_id, offering_id, day_of_week, start_time,
                end_time) VALUES ({doctor}, {video}, 1, '11:30', '13:00')""",
                "23P01", "window_no_overlap_ex");
    }

    /** T-2213, spike check 13: window exclusion: a window that starts where another ends is accepted. */
    @Test
    void t2213_windowStartingWhereAnotherEndsIsAccepted() {
        fixtures();
        assertAccepted("""
                INSERT INTO practitioner.availability_window (doctor_id, offering_id, day_of_week, start_time,
                end_time) VALUES ({doctor}, {video}, 1, '12:00', '13:00')""");
    }

    /** T-2214, spike check 14: window exclusion: the same hours on another day are accepted. */
    @Test
    void t2214_sameHoursOnAnotherDayAreAccepted() {
        fixtures();
        assertAccepted("""
                INSERT INTO practitioner.availability_window (doctor_id, offering_id, day_of_week, start_time,
                end_time) VALUES ({doctor}, {cabinet}, 2, '09:00', '12:00')""");
    }

    /** T-2215, spike check 15: window exclusion: an inactive window may overlap. */
    @Test
    void t2215_anInactiveWindowMayOverlap() {
        fixtures();
        assertAccepted("""
                INSERT INTO practitioner.availability_window (doctor_id, offering_id, day_of_week, start_time,
                end_time, active) VALUES ({doctor}, {video}, 1, '10:00', '11:00', false)""");
    }

    /** T-2216, spike check 16: window composite FK: a window whose doctor is not its offering's is refused. */
    @Test
    void t2216_windowWhoseDoctorIsNotItsOfferingsIsRefused() {
        fixtures();
        assertRefused("""
                INSERT INTO practitioner.availability_window (doctor_id, offering_id, day_of_week, start_time,
                end_time) VALUES ({doctor2}, {cabinet}, 3, '09:00', '10:00')""",
                "23503", "window_offering_fk");
    }

    /** T-2217, spike check 17: window step: 09:07 is refused (5-minute steps). */
    @Test
    void t2217_windowAt0907IsRefused() {
        fixtures();
        assertRefused("""
                INSERT INTO practitioner.availability_window (doctor_id, offering_id, day_of_week, start_time,
                end_time) VALUES ({doctor}, {cabinet}, 4, '09:07', '10:00')""",
                "23514", "window_step_ck");
    }

    /** T-2218, spike check 18: day off: an overlapping range is refused. */
    @Test
    void t2218_overlappingDayOffIsRefused() {
        fixtures();
        run("""
                INSERT INTO practitioner.day_off (doctor_id, from_date, to_date) VALUES ({doctor}, '2030-01-05',
                '2030-01-07')""");
        assertRefused("""
                INSERT INTO practitioner.day_off (doctor_id, from_date, to_date) VALUES ({doctor}, '2030-01-07',
                '2030-01-09')""",
                "23P01", "day_off_no_overlap_ex");
    }

    /** T-2219, spike check 19: offering: a second active CABINET is refused (FR-OFF-01). */
    @Test
    void t2219_secondActiveCabinetIsRefused() {
        fixtures();
        assertRefused("""
                INSERT INTO practitioner.offering (doctor_id, type, address_line, wilaya_code, commune_code,
                lat, lng) VALUES ({doctor}, 'CABINET', 'x', '16', '1621', 36.7, 3.1)""",
                "23505", "offering_one_per_type_uq");
    }

    /** T-2220, spike check 20: offering: a CLINIC without its address is refused (BR-34). */
    @Test
    void t2220_clinicWithoutItsAddressIsRefused() {
        fixtures();
        assertRefused("""
                INSERT INTO practitioner.offering (doctor_id, type) VALUES ({doctor}, 'CLINIC')""",
                "23514", "offering_location_ck");
    }

    /** T-2221, spike check 21: doctor: phone-only without a public number is refused (FR-DOC-14). */
    @Test
    void t2221_phoneOnlyWithoutAPublicNumberIsRefused() {
        fixtures();
        assertRefused("""
                UPDATE practitioner.doctor_profile SET booking_mode = 'PHONE_ONLY' WHERE id = {doctor}""",
                "23514", "doctor_profile_phone_only_ck");
    }

    // ---- 4. Appointments: the exclusion constraint, the guest limit, the idempotency key, the checks ----

    /** T-2222, spike check 22: appointment: the first booking 10:00-10:20 is accepted. */
    @Test
    void t2222_firstBookingIsAccepted() {
        assertAccepted("""
                INSERT INTO scheduling.appointment (doctor_id, offering_id, offering_type, duration_minutes,
                start_at, end_at, status, origin, patient_profile_id, patient_account_id, guest_phone,
                idempotency_key, cancelled_at, cancelled_by, cancel_reason_kind, cancel_late) VALUES (900001, 1,
                'CABINET', 20, '2030-01-07 10:00+01'::timestamptz, '2030-01-07 10:00+01'::timestamptz +
                make_interval(mins => 20), 'CONFIRMED', 'ACCOUNT', 1, 7, NULL, gen_random_uuid(), NULL, NULL,
                NULL, NULL)""");
    }

    /** T-2223, spike check 23: appointment exclusion: 10:10-10:30 for the same doctor is refused (BR-13). */
    @Test
    void t2223_overlapForTheSameDoctorIsRefused() {
        run("""
                INSERT INTO scheduling.appointment (doctor_id, offering_id, offering_type, duration_minutes,
                start_at, end_at, status, origin, patient_profile_id, patient_account_id, guest_phone,
                idempotency_key, cancelled_at, cancelled_by, cancel_reason_kind, cancel_late) VALUES (900001, 1,
                'CABINET', 20, '2030-01-07 10:00+01'::timestamptz, '2030-01-07 10:00+01'::timestamptz +
                make_interval(mins => 20), 'CONFIRMED', 'ACCOUNT', 1, 7, NULL, gen_random_uuid(), NULL, NULL,
                NULL, NULL)""");
        assertRefused("""
                INSERT INTO scheduling.appointment (doctor_id, offering_id, offering_type, duration_minutes,
                start_at, end_at, status, origin, patient_profile_id, patient_account_id, guest_phone,
                idempotency_key, cancelled_at, cancelled_by, cancel_reason_kind, cancel_late) VALUES (900001, 1,
                'CABINET', 20, '2030-01-07 10:10+01'::timestamptz, '2030-01-07 10:10+01'::timestamptz +
                make_interval(mins => 20), 'CONFIRMED', 'ACCOUNT', 1, 7, NULL, gen_random_uuid(), NULL, NULL,
                NULL, NULL)""",
                "23P01", "appointment_no_overlap_ex");
    }

    /** T-2224, spike check 24: appointment exclusion: back to back 10:20-10:40 is accepted. */
    @Test
    void t2224_backToBackIsAccepted() {
        run("""
                INSERT INTO scheduling.appointment (doctor_id, offering_id, offering_type, duration_minutes,
                start_at, end_at, status, origin, patient_profile_id, patient_account_id, guest_phone,
                idempotency_key, cancelled_at, cancelled_by, cancel_reason_kind, cancel_late) VALUES (900001, 1,
                'CABINET', 20, '2030-01-07 10:00+01'::timestamptz, '2030-01-07 10:00+01'::timestamptz +
                make_interval(mins => 20), 'CONFIRMED', 'ACCOUNT', 1, 7, NULL, gen_random_uuid(), NULL, NULL,
                NULL, NULL)""");
        assertAccepted("""
                INSERT INTO scheduling.appointment (doctor_id, offering_id, offering_type, duration_minutes,
                start_at, end_at, status, origin, patient_profile_id, patient_account_id, guest_phone,
                idempotency_key, cancelled_at, cancelled_by, cancel_reason_kind, cancel_late) VALUES (900001, 1,
                'CABINET', 20, '2030-01-07 10:20+01'::timestamptz, '2030-01-07 10:20+01'::timestamptz +
                make_interval(mins => 20), 'CONFIRMED', 'ACCOUNT', 1, 7, NULL, gen_random_uuid(), NULL, NULL,
                NULL, NULL)""");
    }

    /** T-2225, spike check 25: appointment exclusion: a cancelled appointment doesn't occupy the slot. */
    @Test
    void t2225_cancelledAppointmentDoesNotOccupyTheSlot() {
        run("""
                INSERT INTO scheduling.appointment (doctor_id, offering_id, offering_type, duration_minutes,
                start_at, end_at, status, origin, patient_profile_id, patient_account_id, guest_phone,
                idempotency_key, cancelled_at, cancelled_by, cancel_reason_kind, cancel_late) VALUES (900001, 1,
                'CABINET', 20, '2030-01-07 10:00+01'::timestamptz, '2030-01-07 10:00+01'::timestamptz +
                make_interval(mins => 20), 'CONFIRMED', 'ACCOUNT', 1, 7, NULL, gen_random_uuid(), NULL, NULL,
                NULL, NULL)""");
        assertAccepted("""
                INSERT INTO scheduling.appointment (doctor_id, offering_id, offering_type, duration_minutes,
                start_at, end_at, status, origin, patient_profile_id, patient_account_id, guest_phone,
                idempotency_key, cancelled_at, cancelled_by, cancel_reason_kind, cancel_late) VALUES (900001, 1,
                'CABINET', 20, '2030-01-07 10:00+01'::timestamptz, '2030-01-07 10:00+01'::timestamptz +
                make_interval(mins => 20), 'CANCELLED_BY_PATIENT', 'ACCOUNT', 1, 7, NULL, gen_random_uuid(),
                now(), 'PATIENT', 'NONE', false)""");
    }

    /** T-2226, spike check 26: appointment exclusion: another doctor at the same time is accepted. */
    @Test
    void t2226_anotherDoctorAtTheSameTimeIsAccepted() {
        run("""
                INSERT INTO scheduling.appointment (doctor_id, offering_id, offering_type, duration_minutes,
                start_at, end_at, status, origin, patient_profile_id, patient_account_id, guest_phone,
                idempotency_key, cancelled_at, cancelled_by, cancel_reason_kind, cancel_late) VALUES (900001, 1,
                'CABINET', 20, '2030-01-07 10:00+01'::timestamptz, '2030-01-07 10:00+01'::timestamptz +
                make_interval(mins => 20), 'CONFIRMED', 'ACCOUNT', 1, 7, NULL, gen_random_uuid(), NULL, NULL,
                NULL, NULL)""");
        assertAccepted("""
                INSERT INTO scheduling.appointment (doctor_id, offering_id, offering_type, duration_minutes,
                start_at, end_at, status, origin, patient_profile_id, patient_account_id, guest_phone,
                idempotency_key, cancelled_at, cancelled_by, cancel_reason_kind, cancel_late) VALUES (900002, 1,
                'CABINET', 20, '2030-01-07 10:00+01'::timestamptz, '2030-01-07 10:00+01'::timestamptz +
                make_interval(mins => 20), 'CONFIRMED', 'ACCOUNT', 1, 7, NULL, gen_random_uuid(), NULL, NULL,
                NULL, NULL)""");
    }

    /** T-2227, spike check 27: appointment exclusion: a 40-minute type over the next cell is refused. */
    @Test
    void t2227_fortyMinuteTypeOverTheNextCellIsRefused() {
        run("""
                INSERT INTO scheduling.appointment (doctor_id, offering_id, offering_type, duration_minutes,
                start_at, end_at, status, origin, patient_profile_id, patient_account_id, guest_phone,
                idempotency_key, cancelled_at, cancelled_by, cancel_reason_kind, cancel_late) VALUES (900001, 1,
                'CABINET', 20, '2030-01-07 10:00+01'::timestamptz, '2030-01-07 10:00+01'::timestamptz +
                make_interval(mins => 20), 'CONFIRMED', 'ACCOUNT', 1, 7, NULL, gen_random_uuid(), NULL, NULL,
                NULL, NULL)""");
        assertRefused("""
                INSERT INTO scheduling.appointment (doctor_id, offering_id, offering_type, duration_minutes,
                start_at, end_at, status, origin, patient_profile_id, patient_account_id, guest_phone,
                idempotency_key, cancelled_at, cancelled_by, cancel_reason_kind, cancel_late) VALUES (900001, 1,
                'CABINET', 40, '2030-01-07 09:40+01'::timestamptz, '2030-01-07 09:40+01'::timestamptz +
                make_interval(mins => 40), 'CONFIRMED', 'ACCOUNT', 1, 7, NULL, gen_random_uuid(), NULL, NULL,
                NULL, NULL)""",
                "23P01", "appointment_no_overlap_ex");
    }

    /** T-2228, spike check 28: guest limit: a first active guest appointment is accepted. */
    @Test
    void t2228_firstActiveGuestAppointmentIsAccepted() {
        assertAccepted("""
                INSERT INTO scheduling.appointment (doctor_id, offering_id, offering_type, duration_minutes,
                start_at, end_at, status, origin, patient_profile_id, patient_account_id, guest_phone,
                idempotency_key, cancelled_at, cancelled_by, cancel_reason_kind, cancel_late) VALUES (900003, 1,
                'CABINET', 20, '2030-01-08 09:00+01'::timestamptz, '2030-01-08 09:00+01'::timestamptz +
                make_interval(mins => 20), 'CONFIRMED', 'GUEST', 1, NULL, '+213661000009', gen_random_uuid(),
                NULL, NULL, NULL, NULL)""");
    }

    /** T-2229, spike check 29: guest limit: a second active one for the same phone is refused (BR-07). */
    @Test
    void t2229_secondActiveGuestForTheSamePhoneIsRefused() {
        run("""
                INSERT INTO scheduling.appointment (doctor_id, offering_id, offering_type, duration_minutes,
                start_at, end_at, status, origin, patient_profile_id, patient_account_id, guest_phone,
                idempotency_key, cancelled_at, cancelled_by, cancel_reason_kind, cancel_late) VALUES (900003, 1,
                'CABINET', 20, '2030-01-08 09:00+01'::timestamptz, '2030-01-08 09:00+01'::timestamptz +
                make_interval(mins => 20), 'CONFIRMED', 'GUEST', 1, NULL, '+213661000009', gen_random_uuid(),
                NULL, NULL, NULL, NULL)""");
        assertRefused("""
                INSERT INTO scheduling.appointment (doctor_id, offering_id, offering_type, duration_minutes,
                start_at, end_at, status, origin, patient_profile_id, patient_account_id, guest_phone,
                idempotency_key, cancelled_at, cancelled_by, cancel_reason_kind, cancel_late) VALUES (900004, 1,
                'CABINET', 20, '2030-01-09 09:00+01'::timestamptz, '2030-01-09 09:00+01'::timestamptz +
                make_interval(mins => 20), 'CONFIRMED', 'GUEST', 1, NULL, '+213661000009', gen_random_uuid(),
                NULL, NULL, NULL, NULL)""",
                "23505", "appointment_guest_active_uq");
    }

    /** T-2230, spike check 30: guest limit: once the first is cancelled, a new one is accepted. */
    @Test
    void t2230_onceTheFirstIsCancelledANewGuestOneIsAccepted() {
        run("""
                INSERT INTO scheduling.appointment (doctor_id, offering_id, offering_type, duration_minutes,
                start_at, end_at, status, origin, patient_profile_id, patient_account_id, guest_phone,
                idempotency_key, cancelled_at, cancelled_by, cancel_reason_kind, cancel_late) VALUES (900003, 1,
                'CABINET', 20, '2030-01-08 09:00+01'::timestamptz, '2030-01-08 09:00+01'::timestamptz +
                make_interval(mins => 20), 'CONFIRMED', 'GUEST', 1, NULL, '+213661000009', gen_random_uuid(),
                NULL, NULL, NULL, NULL)""");
        run("""
                UPDATE scheduling.appointment SET status = 'CANCELLED_BY_PATIENT', cancelled_at = now(),
                cancelled_by = 'PATIENT', cancel_reason_kind = 'NONE', cancel_late = false WHERE guest_phone =
                '+213661000009'""");
        assertAccepted("""
                INSERT INTO scheduling.appointment (doctor_id, offering_id, offering_type, duration_minutes,
                start_at, end_at, status, origin, patient_profile_id, patient_account_id, guest_phone,
                idempotency_key, cancelled_at, cancelled_by, cancel_reason_kind, cancel_late) VALUES (900004, 1,
                'CABINET', 20, '2030-01-09 09:00+01'::timestamptz, '2030-01-09 09:00+01'::timestamptz +
                make_interval(mins => 20), 'CONFIRMED', 'GUEST', 1, NULL, '+213661000009', gen_random_uuid(),
                NULL, NULL, NULL, NULL)""");
    }

    /** T-2231, spike check 31: idempotency: the same key twice is refused (CV-12). */
    @Test
    void t2231_sameIdempotencyKeyTwiceIsRefused() {
        run("""
                INSERT INTO scheduling.appointment (doctor_id, offering_id, offering_type, duration_minutes,
                start_at, end_at, status, origin, patient_profile_id, patient_account_id, guest_phone,
                idempotency_key, cancelled_at, cancelled_by, cancel_reason_kind, cancel_late) VALUES (900005, 1,
                'CABINET', 20, '2030-01-10 09:00+01'::timestamptz, '2030-01-10 09:00+01'::timestamptz +
                make_interval(mins => 20), 'CONFIRMED', 'ACCOUNT', 1, 7, NULL,
                '00000000-0000-0000-0000-000000000001', NULL, NULL, NULL, NULL)""");
        assertRefused("""
                INSERT INTO scheduling.appointment (doctor_id, offering_id, offering_type, duration_minutes,
                start_at, end_at, status, origin, patient_profile_id, patient_account_id, guest_phone,
                idempotency_key, cancelled_at, cancelled_by, cancel_reason_kind, cancel_late) VALUES (900005, 1,
                'CABINET', 20, '2030-01-10 11:00+01'::timestamptz, '2030-01-10 11:00+01'::timestamptz +
                make_interval(mins => 20), 'CONFIRMED', 'ACCOUNT', 1, 7, NULL,
                '00000000-0000-0000-0000-000000000001', NULL, NULL, NULL, NULL)""",
                "23505", "appointment_idempotency_uq");
    }

    /** T-2232, spike check 32: check: an end that doesn't match the duration is refused. */
    @Test
    void t2232_endThatDoesNotMatchTheDurationIsRefused() {
        assertRefused("""
                INSERT INTO scheduling.appointment (doctor_id, offering_id, offering_type, duration_minutes,
                start_at, end_at, status, origin, patient_profile_id, patient_account_id, idempotency_key)
                VALUES (900006, 1, 'CABINET', 20, '2030-01-11 09:00+01', '2030-01-11 09:30+01', 'CONFIRMED',
                'ACCOUNT', 1, 7, gen_random_uuid())""",
                "23514", "appointment_length_ck");
    }

    /** T-2233, spike check 33: check: a guest booking without its phone is refused (DR-06). */
    @Test
    void t2233_guestBookingWithoutItsPhoneIsRefused() {
        assertRefused("""
                INSERT INTO scheduling.appointment (doctor_id, offering_id, offering_type, duration_minutes,
                start_at, end_at, status, origin, patient_profile_id, patient_account_id, guest_phone,
                idempotency_key, cancelled_at, cancelled_by, cancel_reason_kind, cancel_late) VALUES (900006, 1,
                'CABINET', 20, '2030-01-11 09:00+01'::timestamptz, '2030-01-11 09:00+01'::timestamptz +
                make_interval(mins => 20), 'CONFIRMED', 'GUEST', 1, NULL, NULL, gen_random_uuid(), NULL, NULL,
                NULL, NULL)""",
                "23514", "appointment_origin_patient_ck");
    }

    /** T-2234, spike check 34: check: a doctor-entered appointment with a guest phone is refused (BR-35). */
    @Test
    void t2234_doctorEnteredWithAGuestPhoneIsRefused() {
        assertRefused("""
                INSERT INTO scheduling.appointment (doctor_id, offering_id, offering_type, duration_minutes,
                start_at, end_at, status, origin, patient_profile_id, patient_account_id, guest_phone,
                idempotency_key, cancelled_at, cancelled_by, cancel_reason_kind, cancel_late) VALUES (900006, 1,
                'CABINET', 20, '2030-01-11 09:00+01'::timestamptz, '2030-01-11 09:00+01'::timestamptz +
                make_interval(mins => 20), 'CONFIRMED', 'DOCTOR_ENTERED', 1, NULL, '+213661000010',
                gen_random_uuid(), NULL, NULL, NULL, NULL)""",
                "23514", "appointment_origin_patient_ck");
    }

    /** T-2235, spike check 35: check: a doctor's cancellation marked late is refused (BR-17). */
    @Test
    void t2235_doctorsCancellationMarkedLateIsRefused() {
        assertRefused("""
                INSERT INTO scheduling.appointment (doctor_id, offering_id, offering_type, duration_minutes,
                start_at, end_at, status, origin, patient_profile_id, patient_account_id, idempotency_key,
                cancelled_at, cancelled_by, cancel_reason_kind, cancel_reason, cancel_late, cancel_window_hours)
                VALUES (900006, 1, 'CABINET', 20, '2030-01-11 09:00+01', '2030-01-11 09:20+01',
                'CANCELLED_BY_DOCTOR', 'ACCOUNT', 1, 7, gen_random_uuid(), now(), 'DOCTOR', 'WRITTEN', 'away',
                true, 6)""",
                "23514", "appointment_cancel_doctor_ck");
    }

    // ---- 5. Identity (BR-02, FR-ACC-12, BR-06, S5-23 a) ----

    /** T-2236, spike check 36: account: an email differing only by case is refused (BR-02). */
    @Test
    void t2236_emailDifferingOnlyByCaseIsRefused() {
        run("""
                INSERT INTO identity.account (role, email, phone, password_hash, first_name, family_name,
                language, setup_completed_at) VALUES ('PATIENT', 'sara@example.dz', '+213661000020', 'x',
                'Sara', 'Haddad', 'fr', now())""");
        assertRefused("""
                INSERT INTO identity.account (role, email, phone, password_hash, first_name, family_name,
                language, setup_completed_at) VALUES ('PATIENT', 'SARA@example.dz', '+213661000021', 'x',
                'Sara', 'H', 'fr', now())""",
                "23505", "account_email_uq");
    }

    /** T-2237, spike check 37: account: a phone already used by another account is refused (BR-02). */
    @Test
    void t2237_phoneAlreadyUsedByAnotherAccountIsRefused() {
        run("""
                INSERT INTO identity.account (role, email, phone, password_hash, first_name, family_name,
                language, setup_completed_at) VALUES ('PATIENT', 'a1@example.dz', '+213661000030', 'x', 'A',
                'B', 'fr', now())""");
        assertRefused("""
                INSERT INTO identity.account (role, email, phone, password_hash, first_name, family_name,
                language, setup_completed_at) VALUES ('DOCTOR', 'a2@example.dz', '+213661000030', NULL, 'A',
                'B', 'fr', NULL)""",
                "23505", "account_phone_uq");
    }

    /** T-2238, spike check 38: profile: an OWN profile with its own phone is refused (S5-23 a). */
    @Test
    void t2238_ownProfileWithItsOwnPhoneIsRefused() {
        assertRefused("""
                WITH a AS (INSERT INTO identity.account (role, email, phone, password_hash, first_name,
                family_name, language, setup_completed_at) VALUES ('PATIENT', 'o1@example.dz', '+213661000040',
                'x', 'O', 'P', 'en', now()) RETURNING id) INSERT INTO identity.patient_profile (kind,
                account_id, first_name, family_name, phone) SELECT 'OWN', id, 'O', 'P', '+213661000040' FROM a""",
                "23514", "patient_profile_own_ck");
    }

    /** T-2239, spike check 39: profile: a second OWN profile for one account is refused (FR-ACC-12). */
    @Test
    void t2239_secondOwnProfileForOneAccountIsRefused() {
        assertRefused("""
                WITH a AS (INSERT INTO identity.account (role, email, phone, password_hash, first_name,
                family_name, language, setup_completed_at) VALUES ('PATIENT', 'o2@example.dz', '+213661000041',
                'x', 'O', 'Q', 'en', now()) RETURNING id), p AS (INSERT INTO identity.patient_profile (kind,
                account_id, first_name, family_name) SELECT 'OWN', id, 'O', 'Q' FROM a RETURNING account_id)
                INSERT INTO identity.patient_profile (kind, account_id, first_name, family_name) SELECT 'OWN',
                account_id, 'O', 'Q' FROM p""",
                "23505", "patient_profile_own_uq");
    }

    /** T-2240, spike check 40: profile: a guest profile without a language is refused (log 9.4). */
    @Test
    void t2240_guestProfileWithoutALanguageIsRefused() {
        assertRefused("""
                INSERT INTO identity.patient_profile (kind, first_name, family_name, phone) VALUES ('GUEST',
                'G', 'H', '+213661000050')""",
                "23514", "patient_profile_guest_ck");
    }

    /** T-2241, spike check 41: account link: a second live link of one kind is refused (BR-06). */
    @Test
    void t2241_secondLiveLinkOfOneKindIsRefused() {
        assertRefused("""
                WITH a AS (INSERT INTO identity.account (role, email, phone, first_name, family_name, language)
                VALUES ('DOCTOR', 'd9@example.dz', '+213661000060', 'D', 'N', 'fr') RETURNING id) INSERT INTO
                identity.account_link (account_id, kind, issued_at, expires_at) SELECT id, k, now(), now() +
                interval '7 days' FROM a, (VALUES ('ACCOUNT_SETUP'), ('ACCOUNT_SETUP')) v(k)""",
                "23505", "account_link_live_uq");
    }

    // ---- helpers ----

    /** The spike's practitioner fixtures: two doctors, a CABINET and a VIDEO offering, a Monday window 09:00-12:00. */
    private void fixtures() {
        fixture("file", """
                INSERT INTO practitioner.file_record (purpose, owner_id, original_name, content_type,
                size_bytes, checksum_sha256, storage_key) VALUES ('APPLICATION_DOCUMENT', 0, 'diploma.pdf',
                'application/pdf', 1000, sha256('x'), 'k1') RETURNING id""");
        fixture("application", """
                INSERT INTO practitioner.application (first_name, family_name, email, phone, specialty_code,
                licence_number, licence_key, wilaya_code, status, submitted_at, decided_at,
                decided_by_account_id, document_file_id, account_id) VALUES ('Amel', 'Benali',
                'amel@example.dz', '+213661000001', 'GENERAL-MEDICINE', 'LIC-1', 'lic-1', '16', 'APPROVED',
                now(), now(), 1, {file}, 500) RETURNING id""");
        fixture("doctor", """
                INSERT INTO practitioner.doctor_profile (account_id, application_id, slug, specialty_code,
                licence_number, licence_key, verified_at, verified_by_account_id, booking_mode, minimum_level,
                modification_policy, cancellation_window_hours, horizon_weeks, default_slot_length_minutes,
                price_visibility, profile_exposure, allowed_email, allowed_sms) VALUES (500, {application},
                'amel-benali', 'GENERAL-MEDICINE', 'LIC-1', 'lic-1', now(), 1, 'APPOINTMENTS', 'GUEST', 'FREE',
                6, 3, 20, 'HIDDEN', 'FULL_AT_BOOKING', true, false) RETURNING id""");
        fixture("doctor2", """
                INSERT INTO practitioner.doctor_profile (account_id, application_id, slug, specialty_code,
                licence_number, licence_key, verified_at, verified_by_account_id, booking_mode, minimum_level,
                modification_policy, cancellation_window_hours, horizon_weeks, default_slot_length_minutes,
                price_visibility, profile_exposure, allowed_email, allowed_sms) VALUES (501, {application},
                'karim-saidi', 'GENERAL-MEDICINE', 'LIC-2', 'lic-2', now(), 1, 'APPOINTMENTS', 'GUEST', 'FREE',
                6, 3, 20, 'HIDDEN', 'FULL_AT_BOOKING', true, false) RETURNING id""");
        fixture("cabinet", """
                INSERT INTO practitioner.offering (doctor_id, type, address_line, wilaya_code, commune_code,
                lat, lng) VALUES ({doctor}, 'CABINET', '12 rue Didouche', '16', '1621', 36.726, 3.183) RETURNING
                id""");
        fixture("video", """
                INSERT INTO practitioner.offering (doctor_id, type) VALUES ({doctor}, 'VIDEO') RETURNING id""");
        run("""
                INSERT INTO practitioner.availability_window (doctor_id, offering_id, day_of_week, start_time,
                end_time) VALUES ({doctor}, {cabinet}, 1, '09:00', '12:00')""");
    }

    /** After the rollback: none of the spike's rows is left in the shared database. */
    @AfterTransaction
    void nothingStayed() {
        assertThat(jdbc.queryForObject("select (select count(*) from practitioner.doctor_profile"
                + " where account_id in (500, 501)) + (select count(*) from scheduling.appointment"
                + " where doctor_id between 900001 and 900006) + (select count(*) from identity.account"
                + " where email ilike '%@example.dz') + (select count(*) from identity.patient_profile"
                + " where phone = '+213661000050')", Integer.class)).as("rows left by a spike check").isZero();
    }

    private String normalize(String term) {
        return jdbc.queryForObject("select directory.normalize_term(?)", String.class, term);
    }

    private void fixture(String name, String sql) {
        fx.put(name, jdbc.queryForObject(sql(sql), Long.class));
    }

    private void run(String sql) {
        jdbc.execute(sql(sql));
    }

    private void assertAccepted(String sql) {
        run(sql);
    }

    private void assertRefused(String sql, String sqlState, String constraint) {
        DataAccessException refused = catchThrowableOfType(DataAccessException.class, () -> run(sql));
        assertThat(refused).as("refused by the database").isNotNull();
        assertThat(ViolatedConstraint.sqlStateOf(refused)).contains(sqlState);
        assertThat(ViolatedConstraint.nameOf(refused)).contains(constraint);
    }

    /** The statement with {@code {doctor}} and the other placeholders replaced by this test's fixture ids. */
    private String sql(String template) {
        Matcher m = PLACEHOLDER.matcher(template);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            Long id = fx.get(m.group(1));
            if (id == null) {
                throw new IllegalStateException("no fixture " + m.group(1) + ": call fixtures() first");
            }
            m.appendReplacement(out, id.toString());
        }
        return m.appendTail(out).toString();
    }
}

package com.sehatii.practitioner.internal.seed;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sehatii.identity.AccountDirectory;
import com.sehatii.identity.DoctorAccounts;
import com.sehatii.practitioner.DoctorApproved;
import com.sehatii.shared.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * The doctor seed's integration tests (S9-23 A; seed guide 0.3, section 7): T-2242 (runs once, idempotent), T-2244
 * (S9-22 B's adoption and refusal) and T-2245's first part (EV-09 inside a transaction, four times per start). T-2243
 * is {@link DoctorSeedConstraintsTests}; T-2245's second part, the runner's absence without the property, is
 * {@link DoctorSeedAbsenceTests}. The catalog gains the four IDs through CN-9.
 */
@ExtendWith(OutputCaptureExtension.class)
class DoctorSeedTests extends SeedTestBase {

    @Autowired
    PasswordEncoder passwords;

    @Autowired
    DoctorApprovedProbe probe;

    @Autowired
    ApplicationContext context;

    @Autowired
    DoctorAccounts doctorAccounts;

    @Autowired
    AccountDirectory accountDirectory;

    @Autowired
    ApplicationEventPublisher events;

    @Autowired
    Clock clock;

    @Autowired
    PlatformTransactionManager transactions;

    private int count(String sql) {
        Integer n = jdbc.queryForObject(sql, Integer.class);
        return n == null ? -1 : n;
    }

    private String doctorsIn() {
        return "(select id from practitioner.doctor_profile where licence_key in (" + SeededRows.licenceKeys() + "))";
    }

    /** One fingerprint per table of the seeded doctors' rows: every column of every row, in id order. */
    private Map<String, String> fingerprints() {
        String doctors = doctorsIn();
        Map<String, String> queries = new LinkedHashMap<>();
        queries.put("doctor_profile", "select t from practitioner.doctor_profile t where id in " + doctors);
        queries.put("application", "select t from practitioner.application t where licence_key in ("
                + SeededRows.licenceKeys() + ")");
        queries.put("file_record", "select t from practitioner.file_record t where id in (select document_file_id"
                + " from practitioner.application where licence_key in (" + SeededRows.licenceKeys() + "))");
        queries.put("doctor_spoken_language", "select t from practitioner.doctor_spoken_language t where doctor_id in "
                + doctors);
        queries.put("doctor_service", "select t from practitioner.doctor_service t where doctor_id in " + doctors);
        queries.put("offering", "select t from practitioner.offering t where doctor_id in " + doctors);
        queries.put("offering_coverage_area", "select t from practitioner.offering_coverage_area t where offering_id"
                + " in (select id from practitioner.offering where doctor_id in " + doctors + ")");
        queries.put("availability_window", "select t from practitioner.availability_window t where doctor_id in "
                + doctors);
        queries.put("consultation_type", "select t from practitioner.consultation_type t where doctor_id in "
                + doctors);
        queries.put("account", "select t from identity.account t where lower(email) in (" + SeededRows.emails()
                + ")");
        queries.put("channel_preference", "select t from identity.channel_preference t where account_id in"
                + " (select id from identity.account where lower(email) in (" + SeededRows.emails() + "))");
        Map<String, String> result = new LinkedHashMap<>();
        queries.forEach((table, query) -> result.put(table, jdbc.queryForObject(
                "select count(*) || ':' || coalesce(md5(string_agg(x.t::text, '|' order by x.t::text)), '')"
                        + " from (" + query + ") x", String.class)));
        return result;
    }

    @Test
    void t2242_theSeedRunsOnceWithEveryRowAndASecondStartChangesNothing() {
        SeededRows.deleteAll(jdbc);

        // no password: stops before writing anything, with a message that names the key and the variable
        DoctorSeed noPassword = new DoctorSeed(doctorAccounts, accountDirectory, jdbc, events, clock, transactions,
                " ");
        assertThatThrownBy(noPassword::seed).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("sehatii.seed.doctor-password")
                .hasMessageContaining("SEHATII_SEED_DOCTOR_PASSWORD");
        assertThat(count("select count(*) from identity.account where lower(email) in (" + SeededRows.emails() + ")"))
                .isZero();

        DoctorSeed.Run first = seed.seed();
        assertThat(first).isEqualTo(new DoctorSeed.Run(4, 0, 0, 0, 4));

        long adminId = accountDirectory.activeAdminIds().getFirst();
        String doctors = doctorsIn();
        // the profiles: platform defaults, verified by the first admin, SMS allowed for C only
        assertThat(count("select count(*) from practitioner.doctor_profile where id in " + doctors
                + " and booking_mode = 'APPOINTMENTS' and minimum_level = 'GUEST' and modification_policy = 'FREE'"
                + " and cancellation_window_hours = 6 and horizon_weeks = 3 and default_slot_length_minutes = 20"
                + " and price_visibility = 'HIDDEN' and profile_exposure = 'FULL_AT_BOOKING' and allowed_email"
                + " and active and verified_by_account_id = " + adminId)).isEqualTo(4);
        assertThat(jdbc.queryForList("select slug from practitioner.doctor_profile where id in " + doctors
                + " and allowed_sms", String.class)).containsExactly("test-doctor-c");
        assertThat(jdbc.queryForList("select slug from practitioner.doctor_profile where id in " + doctors
                + " order by slug", String.class))
                .containsExactly("test-doctor-a", "test-doctor-b", "test-doctor-c", "test-doctor-d");
        // the applications: APPROVED by the first admin, language fr, each with a removed document it owns
        assertThat(count("select count(*) from practitioner.application a join practitioner.doctor_profile d"
                + " on d.application_id = a.id and d.account_id = a.account_id where d.id in " + doctors
                + " and a.status = 'APPROVED' and a.language = 'fr' and a.decided_by_account_id = " + adminId))
                .isEqualTo(4);
        assertThat(count("select count(*) from practitioner.file_record f join practitioner.application a"
                + " on a.document_file_id = f.id and f.owner_id = a.id where a.licence_key in ("
                + SeededRows.licenceKeys() + ") and f.purpose = 'APPLICATION_DOCUMENT' and f.removed_at is not null"
                + " and f.storage_key is null and f.size_bytes = 1 and f.content_type = 'application/pdf'"
                + " and f.checksum_sha256 = sha256(''::bytea)")).isEqualTo(4);
        // languages, services (each in the catalog, under the doctor's specialty), offerings, coverage, windows, types
        assertThat(count("select count(*) from practitioner.doctor_spoken_language where doctor_id in " + doctors))
                .isEqualTo(8);
        assertThat(count("select count(*) from practitioner.doctor_service s join practitioner.doctor_profile d"
                + " on d.id = s.doctor_id join directory.service c on c.code = s.service_code"
                + " and c.specialty_code = d.specialty_code where d.id in " + doctors)).isEqualTo(10);
        assertThat(jdbc.queryForList("select d.slug || ' ' || o.type from practitioner.offering o"
                + " join practitioner.doctor_profile d on d.id = o.doctor_id where d.id in " + doctors
                + " order by 1", String.class)).containsExactly("test-doctor-a CABINET", "test-doctor-a VIDEO",
                        "test-doctor-b CABINET", "test-doctor-b HOME", "test-doctor-c CABINET",
                        "test-doctor-d CABINET");
        assertThat(count("select count(*) from practitioner.offering_coverage_area c join practitioner.offering o"
                + " on o.id = c.offering_id where o.doctor_id in " + doctors
                + " and o.type = 'HOME' and c.wilaya_code = '35' and c.commune_code is null")).isEqualTo(1);
        assertThat(count("select count(*) from practitioner.availability_window where doctor_id in " + doctors))
                .isEqualTo(30);
        assertThat(jdbc.queryForList("select d.slug || ' ' || t.name || ' ' || t.duration_minutes"
                + " from practitioner.consultation_type t join practitioner.doctor_profile d on d.id = t.doctor_id"
                + " where d.id in " + doctors + " order by 1", String.class))
                .containsExactly("test-doctor-a Consultation 20", "test-doctor-c Consultation 30",
                        "test-doctor-d Consultation 20", "test-doctor-d Consultation longue 40");
        // the accounts: DOCTOR, active, verified, set up, with the configured password and channel choices
        List<Map<String, Object>> accounts = jdbc.queryForList("select a.role, a.status, a.password_hash,"
                + " a.email_verified_at is not null as verified, a.setup_completed_at is not null as set_up,"
                + " c.account_id is not null as channels from identity.account a"
                + " left join identity.channel_preference c on c.account_id = a.id"
                + " where lower(a.email) in (" + SeededRows.emails() + ")");
        assertThat(accounts).hasSize(4).allSatisfy(a -> {
            assertThat(a.get("role")).isEqualTo("DOCTOR");
            assertThat(a.get("status")).isEqualTo("ACTIVE");
            assertThat(a.get("verified")).isEqualTo(true);
            assertThat(a.get("set_up")).isEqualTo(true);
            assertThat(a.get("channels")).isEqualTo(true);
            assertThat(passwords.matches(PASSWORD, (String) a.get("password_hash"))).isTrue();
        });

        // an edit made after the seed survives the next start
        jdbc.update("update practitioner.doctor_profile set horizon_weeks = 2 where slug = 'test-doctor-a'");
        Map<String, String> before = fingerprints();

        DoctorSeed.Run second = seed.seed();
        assertThat(second).isEqualTo(new DoctorSeed.Run(0, 0, 0, 4, 4));
        assertThat(fingerprints()).isEqualTo(before);
        assertThat(count("select horizon_weeks from practitioner.doctor_profile where slug = 'test-doctor-a'"))
                .isEqualTo(2);
    }

    @Test
    void t2244_aProfilelessDoctorAccountIsAdoptedAndAnotherAccountStopsOnlyItsDoctor(CapturedOutput output) {
        SeededRows.deleteAll(jdbc);
        // slice 1's Test Doctor A: a DOCTOR account with no profile (here also unverified, not set up, no password)
        long doctorA = jdbc.queryForObject("insert into identity.account (role, email, phone, first_name, family_name,"
                + " language) values ('DOCTOR', 'doctor.a@test.local', '+213555000201', 'Test', 'Doctor A', 'fr')"
                + " returning id", Long.class);
        // a patient who holds Test Doctor B's email
        long patient = jdbc.queryForObject("insert into identity.account (role, email, phone, first_name, family_name,"
                + " language) values ('PATIENT', 'doctor.b@test.local', '+213555000290', 'Some', 'Patient', 'ar')"
                + " returning id", Long.class);

        DoctorSeed.Run run = seed.seed();

        assertThat(run).isEqualTo(new DoctorSeed.Run(2, 1, 1, 0, 3));
        // A adopted: the same account, now active, verified, set up, with the configured password, and its profile
        Map<String, Object> a = jdbc.queryForMap("select status, password_hash, email_verified_at is not null"
                + " as verified, setup_completed_at is not null as set_up from identity.account where id = ?", doctorA);
        assertThat(a.get("status")).isEqualTo("ACTIVE");
        assertThat(a.get("verified")).isEqualTo(true);
        assertThat(a.get("set_up")).isEqualTo(true);
        assertThat(passwords.matches(PASSWORD, (String) a.get("password_hash"))).isTrue();
        assertThat(count("select count(*) from practitioner.doctor_profile where slug = 'test-doctor-a'"
                + " and account_id = " + doctorA)).isEqualTo(1);
        assertThat(count("select count(*) from identity.account where lower(email) = 'doctor.a@test.local'"))
                .isEqualTo(1);
        // B stopped: no rows at all, the patient untouched, the error logged with the account's id and role
        assertThat(count("select count(*) from practitioner.doctor_profile where slug = 'test-doctor-b'")).isZero();
        assertThat(count("select count(*) from practitioner.application where licence_key = 'seed-lic-02'"))
                .isZero();
        assertThat(jdbc.queryForObject("select role from identity.account where id = ?", String.class, patient))
                .isEqualTo("PATIENT");
        assertThat(output.getAll()).contains("Test Doctor B not seeded")
                .contains("account " + patient + " with role PATIENT").doesNotContain("doctor.b@test.local");
        // the others seeded
        assertThat(jdbc.queryForList("select slug from practitioner.doctor_profile where licence_key in ("
                + SeededRows.licenceKeys() + ") order by slug", String.class))
                .containsExactly("test-doctor-a", "test-doctor-c", "test-doctor-d");
    }

    @Test
    void t2245_ev09IsPublishedInsideATransactionForTheFourAtEachStart() {
        assertThat(context.getBeanNamesForType(DoctorSeedRunner.class)).hasSize(1);
        SeededRows.deleteAll(jdbc);

        probe.reset();
        seed.seed();
        List<DoctorApproved> first = probe.received();
        assertThat(first).hasSize(4);
        List<Map<String, Object>> profiles = jdbc.queryForList("select id, account_id from practitioner.doctor_profile"
                + " where licence_key in (" + SeededRows.licenceKeys() + ")");
        assertThat(first).extracting(DoctorApproved::doctorId).containsExactlyInAnyOrderElementsOf(
                profiles.stream().map(p -> ((Number) p.get("id")).longValue()).toList());
        assertThat(first).extracting(DoctorApproved::accountId).containsExactlyInAnyOrderElementsOf(
                profiles.stream().map(p -> ((Number) p.get("account_id")).longValue()).toList());

        // the next start, with nothing to create: the four again
        probe.reset();
        seed.seed();
        assertThat(probe.received()).containsExactlyInAnyOrderElementsOf(first);
    }
}

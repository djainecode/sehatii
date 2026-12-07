package com.sehatii.practitioner.internal.seed;

import com.sehatii.identity.AccountDirectory;
import com.sehatii.identity.DoctorAccounts;
import com.sehatii.identity.DoctorAccounts.SeedDoctor;
import com.sehatii.identity.DoctorAccounts.SeededDoctorAccount;
import com.sehatii.practitioner.DoctorApproved;
import com.sehatii.practitioner.internal.seed.SeedData.Coverage;
import com.sehatii.practitioner.internal.seed.SeedData.Doctor;
import com.sehatii.practitioner.internal.seed.SeedData.Offering;
import com.sehatii.practitioner.internal.seed.SeedData.Type;
import com.sehatii.practitioner.internal.seed.SeedData.Window;
import com.sehatii.shared.Clock;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The doctor seed (S9-19 C, S9-21 A, S9-22 B; seed guide 0.3, section 6.2). It exists only when
 * {@code sehatii.seed.enabled} is true, which application-dev.yml and application-demo.yml set and nothing else does.
 *
 * <p>For each of {@link SeedData#DOCTORS} whose profile is missing (looked up by licence key), one transaction writes
 * the account through identity (IF-02), the removed file record, the APPROVED application, the record's owner, the
 * profile, the spoken languages, the services, the offerings, the coverage row, the consultation types and the
 * windows. A doctor that exists is never changed, so edits made in the database survive a restart. An account that
 * identity refuses (S9-22 B) stops that doctor only, with an error in the log.
 *
 * <p>Then, at every start, one transaction publishes EV-09 for each seeded doctor that exists. The consumers are
 * {@code @ApplicationModuleListener}s, which are transactional: an event published outside a transaction reaches none
 * of them, silently.
 *
 * <p>The decider and verifier is the first admin, read through IF-01 (the lowest active admin id; AC-07 creates it at
 * startup before this runs). The password is read only when a doctor is missing, as AC-07 reads the first admin's
 * values only when no admin exists, and it's never logged. No email or phone is logged either (NFR-LOG-01), since
 * the seed runs in the demo profile.
 */
@Component
@ConditionalOnProperty(name = "sehatii.seed.enabled", havingValue = "true")
class DoctorSeed {

    private static final Logger log = LoggerFactory.getLogger(DoctorSeed.class);

    /** Log 4.7, as AC-07 checks the first admin's password. */
    static final int MIN_PASSWORD_CHARACTERS = 8;
    static final int MAX_PASSWORD_BYTES = 72;

    /** What one run did. */
    record Run(int created, int adopted, int refused, int existing, int announced) {
    }

    private final DoctorAccounts doctorAccounts;
    private final AccountDirectory accountDirectory;
    private final JdbcTemplate jdbc;
    private final ApplicationEventPublisher events;
    private final Clock clock;
    private final TransactionTemplate transaction;
    private final String password;

    DoctorSeed(DoctorAccounts doctorAccounts, AccountDirectory accountDirectory, JdbcTemplate jdbc,
            ApplicationEventPublisher events, Clock clock, PlatformTransactionManager transactions,
            @Value("${sehatii.seed.doctor-password:}") String password) {
        this.doctorAccounts = doctorAccounts;
        this.accountDirectory = accountDirectory;
        this.jdbc = jdbc;
        this.events = events;
        this.clock = clock;
        this.transaction = new TransactionTemplate(transactions);
        this.password = password == null ? "" : password;
    }

    /** Seeds the missing doctors, then publishes EV-09 for every seeded doctor that exists. */
    Run seed() {
        List<Doctor> missing = SeedData.DOCTORS.stream().filter(d -> profileOf(d).isEmpty()).toList();
        int created = 0;
        int adopted = 0;
        int refused = 0;
        if (!missing.isEmpty()) {
            checkPassword();
            long adminId = deciderId();
            for (Doctor doctor : missing) {
                SeededDoctorAccount.Outcome outcome = transaction.execute(status -> write(doctor, Policies.SEED,
                        adminId));
                switch (outcome) {
                    case CREATED -> created++;
                    case ADOPTED -> adopted++;
                    case REFUSED -> refused++;
                }
            }
        }
        int announced = announce();
        Run run = new Run(created, adopted, refused, SeedData.DOCTORS.size() - missing.size(), announced);
        log.info("Doctor seed: {} created, {} adopted, {} refused, {} already there; EV-09 published for {}",
                run.created(), run.adopted(), run.refused(), run.existing(), run.announced());
        return run;
    }

    /** EV-09 for each seeded doctor that exists, all in one transaction. The number published. */
    private int announce() {
        Integer published = transaction.execute(status -> {
            int n = 0;
            for (Doctor doctor : SeedData.DOCTORS) {
                Optional<long[]> profile = profileOf(doctor);
                if (profile.isPresent()) {
                    events.publishEvent(new DoctorApproved(profile.get()[0], profile.get()[1]));
                    n++;
                }
            }
            return n;
        });
        return published == null ? 0 : published;
    }

    /** The first admin's id, who decides and verifies the seeded applications (AC-07 creates it at startup). */
    long deciderId() {
        return accountDirectory.activeAdminIds().stream().findFirst().orElseThrow(() ->
                new IllegalStateException("The doctor seed needs an active admin to decide the seeded"
                        + " applications, and none exists. The first admin (AC-07) is created at startup from"
                        + " SEHATII_FIRST_ADMIN_EMAIL and SEHATII_FIRST_ADMIN_PASSWORD."));
    }

    /**
     * The policies and spoken languages a seeded doctor is written with. {@link #SEED} is V010's defaults with Arabic
     * and French, the four test doctors' values; the generator varies them (slice 8's D4).
     */
    record Policies(List<String> spokenLanguages, String minimumLevel, String modificationPolicy,
            int cancellationWindowHours, int horizonWeeks, int defaultSlotLengthMinutes) {

        static final Policies SEED = new Policies(SeedData.SPOKEN_LANGUAGES, SeedData.MINIMUM_LEVEL,
                SeedData.MODIFICATION_POLICY, SeedData.CANCELLATION_WINDOW_HOURS, SeedData.HORIZON_WEEKS,
                SeedData.DEFAULT_SLOT_LENGTH_MINUTES);
    }

    /**
     * One doctor, in the caller's transaction: the account through identity (IF-02), then every practitioner row. The
     * doctor seed calls it for the four test doctors, and the seed generator for its doctors (slice 8's D4).
     */
    SeededDoctorAccount.Outcome write(Doctor d, Policies policies, long adminId) {
        SeededDoctorAccount account = doctorAccounts.ensureSeededDoctor(
                new SeedDoctor(d.firstName(), d.familyName(), d.email(), d.phone(), SeedData.LANGUAGE), password,
                accountId -> Boolean.TRUE.equals(jdbc.queryForObject(
                        "select exists (select 1 from practitioner.doctor_profile where account_id = ?)",
                        Boolean.class, accountId)));
        if (account.refused()) {
            // No email or phone in the log (NFR-LOG-01): the doctor's label and the other account's id say enough.
            log.error("Doctor seed: {} not seeded: {}. The other doctors are seeded; free the email or phone and"
                    + " restart to seed it (S9-22 B).", d.label(), account.reason());
            return SeededDoctorAccount.Outcome.REFUSED;
        }
        long accountId = account.accountId();
        OffsetDateTime now = OffsetDateTime.ofInstant(clock.now(), ZoneOffset.UTC);

        // The removed application document (file_record_removed_ck); its owner is set once the application exists.
        long fileId = jdbc.queryForObject("insert into practitioner.file_record (purpose, owner_id, original_name,"
                + " content_type, size_bytes, checksum_sha256, storage_key, removed_at, created_at, updated_at)"
                + " values ('APPLICATION_DOCUMENT', 0, ?, ?, ?, ?, null, ?, ?, ?) returning id", Long.class,
                SeedData.DOCUMENT_NAME, SeedData.DOCUMENT_TYPE, SeedData.DOCUMENT_SIZE,
                HexFormat.of().parseHex(SeedData.DOCUMENT_SHA256_HEX), now, now, now);
        long applicationId = jdbc.queryForObject("insert into practitioner.application (first_name, family_name,"
                + " email, phone, specialty_code, licence_number, licence_key, wilaya_code, status, submitted_at,"
                + " decided_at, decided_by_account_id, document_file_id, account_id, language, created_at,"
                + " updated_at) values (?, ?, ?, ?, ?, ?, ?, ?, 'APPROVED', ?, ?, ?, ?, ?, ?, ?, ?) returning id",
                Long.class, d.firstName(), d.familyName(), d.email(), d.phone(), d.specialtyCode(),
                d.licenceNumber(), d.licenceKey(), d.wilayaCode(), now, now, adminId, fileId, accountId,
                SeedData.LANGUAGE, now, now);
        // Schema choices 1.0: a file record's owner is the application's id or the doctor's id, by purpose.
        jdbc.update("update practitioner.file_record set owner_id = ? where id = ?", applicationId, fileId);

        long doctorId = jdbc.queryForObject("insert into practitioner.doctor_profile (account_id, application_id,"
                + " slug, specialty_code, licence_number, licence_key, verified_at, verified_by_account_id,"
                + " booking_mode, minimum_level, modification_policy, cancellation_window_hours, horizon_weeks,"
                + " default_slot_length_minutes, price_visibility, profile_exposure, allowed_email, allowed_sms,"
                + " created_at, updated_at) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, true, ?, ?, ?)"
                + " returning id", Long.class, accountId, applicationId, d.slug(), d.specialtyCode(),
                d.licenceNumber(), d.licenceKey(), now, adminId, SeedData.BOOKING_MODE, policies.minimumLevel(),
                policies.modificationPolicy(), policies.cancellationWindowHours(), policies.horizonWeeks(),
                policies.defaultSlotLengthMinutes(), SeedData.PRICE_VISIBILITY, SeedData.PROFILE_EXPOSURE,
                d.allowedSms(), now, now);
        for (String language : policies.spokenLanguages()) {
            jdbc.update("insert into practitioner.doctor_spoken_language (doctor_id, language_code, created_at,"
                    + " updated_at) values (?, ?, ?, ?)", doctorId, language, now, now);
        }
        for (String service : d.services()) {
            jdbc.update("insert into practitioner.doctor_service (doctor_id, service_code, created_at, updated_at)"
                    + " values (?, ?, ?, ?)", doctorId, service, now, now);
        }
        for (Offering o : d.offerings()) {
            long offeringId = jdbc.queryForObject("insert into practitioner.offering (doctor_id, type, address_line,"
                    + " wilaya_code, commune_code, lat, lng, slot_length_override, created_at, updated_at)"
                    + " values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?) returning id", Long.class, doctorId, o.type(),
                    o.addressLine(), o.wilayaCode(), o.communeCode(), o.lat(), o.lng(), o.slotLengthOverride(), now,
                    now);
            for (Coverage c : o.coverage()) {
                jdbc.update("insert into practitioner.offering_coverage_area (offering_id, wilaya_code, commune_code,"
                        + " created_at, updated_at) values (?, ?, ?, ?, ?)", offeringId, c.wilayaCode(),
                        c.communeCode(), now, now);
            }
            for (Window w : o.windows()) {
                for (int day : w.days()) {
                    jdbc.update("insert into practitioner.availability_window (doctor_id, offering_id, day_of_week,"
                            + " start_time, end_time, created_at, updated_at) values (?, ?, ?, ?, ?, ?, ?)",
                            doctorId, offeringId, day, w.start(), w.end(), now, now);
                }
            }
        }
        for (Type t : d.types()) {
            jdbc.update("insert into practitioner.consultation_type (doctor_id, name, duration_minutes, created_at,"
                    + " updated_at) values (?, ?, ?, ?, ?)", doctorId, t.name(), t.durationMinutes(), now, now);
        }
        log.info("Doctor seed: {} seeded as doctor {}, account {} {}", d.label(), doctorId, accountId,
                account.outcome() == SeededDoctorAccount.Outcome.ADOPTED ? "adopted (S9-22 B)" : "created");
        return account.outcome();
    }

    /** The profile of a seeded doctor, by licence key: {doctor id, account id}. */
    Optional<long[]> profileOf(Doctor d) {
        return jdbc.query("select id, account_id from practitioner.doctor_profile where licence_key = ?",
                (rs, n) -> new long[] { rs.getLong(1), rs.getLong(2) }, d.licenceKey()).stream().findFirst();
    }

    /** The password, checked before anything is written; the message names the key and the variable, never the value. */
    void checkPassword() {
        if (password.isBlank()) {
            throw new IllegalStateException("The doctor seed (sehatii.seed.enabled) has doctors to create, so"
                    + " sehatii.seed.doctor-password must be set. In the demo, set SEHATII_SEED_DOCTOR_PASSWORD in"
                    + " backend/.env (see .env.example); compose.yaml passes it to the backend.");
        }
        if (password.codePointCount(0, password.length()) < MIN_PASSWORD_CHARACTERS
                || password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
            throw new IllegalStateException("sehatii.seed.doctor-password (SEHATII_SEED_DOCTOR_PASSWORD in the demo)"
                    + " must have at least 8 characters and at most 72 bytes in UTF-8 (log 4.7).");
        }
    }
}

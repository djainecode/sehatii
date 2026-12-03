package com.sehatii;

import com.sehatii.search.internal.readmodel.SearchReadModel;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Doctors for slice 6's search and doctor-page tests (slice 6 guide 0.4, section 2.2), written straight into
 * practitioner's tables as the doctor seed writes them, with the options those tests need: offerings with or without
 * a window, home coverage, languages, services, the coverage label, phone-only mode, the exposure, a bio, published
 * prices and types; since slice 6's D4, the window days of an offering and occupying appointments; since slice 7's
 * D1, the doctor's {@code scheduling.doctor_snapshot} row, written here as EV-09's consumer would write it (unless
 * {@link Builder#noSnapshot}), the minimum level, SMS allowed, and patients with an OWN profile. {@link #index}
 * puts a doctor in search's read model through its real code ({@link SearchReadModel#refresh}), as an event would.
 * {@link #deleteCreated} removes the doctors with their appointments (and their history rows, manage links and
 * guests' profiles), snapshot and search rows; the accounts (with the patients' OWN profiles) go with
 * {@link WebTestSupport.Accounts#deleteCreated}. Tests may write across schemas; the application may not.
 *
 * <p>Fake data only (test plan 1.1, section 6). Every doctor gets the platform defaults of V010 unless a test sets
 * otherwise: appointments, guest level, free modification, a 6-hour window, 3 weeks, 20-minute slots, prices hidden,
 * exposure (b).
 */
public final class PracticeFixtures {

    private static final AtomicInteger SEQUENCE = new AtomicInteger();

    /** A created doctor: ids, slug, and its offerings' ids in the order they were added. */
    public record Doctor(long doctorId, long accountId, String slug, List<Long> offeringIds, List<Long> typeIds) {
    }

    /** {@code days}: the ISO days of its 09:00 to 12:00 windows; null for one window on a day of its own. */
    private record OfferingSpec(String type, String wilaya, String commune, boolean window, Integer priceOverride,
            List<String[]> coverage, int[] days) {
    }

    private record TypeSpec(String name, int duration, Integer price, String description) {
    }

    private final JdbcTemplate jdbc;
    private final WebTestSupport.Accounts accounts;
    private final SearchReadModel readModel;
    private final List<Doctor> created = new ArrayList<>();
    private final List<Long> appointments = new ArrayList<>();
    private final List<Long> profiles = new ArrayList<>();

    public PracticeFixtures(JdbcTemplate jdbc, WebTestSupport.Accounts accounts, SearchReadModel readModel) {
        this.jdbc = jdbc;
        this.accounts = accounts;
        this.readModel = readModel;
    }

    /** Starts a doctor with this family name and specialty. */
    public Builder doctor(String familyName, String specialtyCode) {
        return new Builder(familyName, specialtyCode);
    }

    /** Rewrites the doctor's rows in search's read model, as EV-09, EV-11 or EV-12 would. */
    public void index(Doctor d) {
        readModel.refresh(d.doctorId());
    }

    public final class Builder {

        private final String familyName;
        private final String specialty;
        private String firstName = "Test";
        private final List<OfferingSpec> offerings = new ArrayList<>();
        private final List<TypeSpec> types = new ArrayList<>();
        private List<String> languages = List.of("ar", "fr");
        private List<String> services = List.of();
        private boolean coverageAgreement;
        private String publicPhone;
        private boolean phoneOnly;
        private String exposure = "FULL_AT_BOOKING";
        private String bioText;
        private String bioLanguage;
        private String priceVisibility = "HIDDEN";
        private Integer defaultPrice;
        private boolean active = true;
        private String minimumLevel = "GUEST";
        private boolean allowedSms;
        private boolean snapshot = true;

        private Builder(String familyName, String specialty) {
            this.familyName = familyName;
            this.specialty = specialty;
        }

        public Builder firstName(String name) {
            firstName = name;
            return this;
        }

        /** A CABINET or a CLINIC at this commune, with a window (Sunday to Thursday, 09:00 to 12:00). */
        public Builder inPerson(String type, String communeCode) {
            offerings.add(new OfferingSpec(type, communeCode.substring(0, 2), communeCode, true, null, List.of(),
                    null));
            return this;
        }

        /** A CABINET with no window: not live (FR-OFF-14) unless the doctor is phone-only. */
        public Builder cabinetWithoutWindow(String communeCode) {
            offerings.add(new OfferingSpec("CABINET", communeCode.substring(0, 2), communeCode, false, null,
                    List.of(), null));
            return this;
        }

        /** A VIDEO offering, with a window or not, and an optional price override. */
        public Builder video(boolean window, Integer priceOverride) {
            offerings.add(new OfferingSpec("VIDEO", null, null, window, priceOverride, List.of(), null));
            return this;
        }

        public Builder video() {
            return video(true, null);
        }

        /** A HOME offering with a window, covering these areas: a two-digit wilaya, or a four-digit commune. */
        public Builder home(String... areas) {
            List<String[]> coverage = new ArrayList<>();
            for (String area : areas) {
                coverage.add(area.length() == 2 ? new String[] { area, null }
                        : new String[] { area.substring(0, 2), area });
            }
            offerings.add(new OfferingSpec("HOME", null, null, true, null, coverage, null));
            return this;
        }

        /** The last offering's windows: 09:00 to 12:00 on each of these ISO days (1 Monday to 7 Sunday). */
        public Builder windowDays(int... days) {
            OfferingSpec o = offerings.removeLast();
            offerings.add(new OfferingSpec(o.type(), o.wilaya(), o.commune(), true, o.priceOverride(), o.coverage(),
                    days));
            return this;
        }

        public Builder languages(String... codes) {
            languages = List.of(codes);
            return this;
        }

        public Builder services(String... codes) {
            services = List.of(codes);
            return this;
        }

        public Builder coverageAgreement() {
            coverageAgreement = true;
            return this;
        }

        /** Phone-only mode with this public number (doctor_profile_phone_only_ck). */
        public Builder phoneOnly(String phone) {
            phoneOnly = true;
            publicPhone = phone;
            return this;
        }

        public Builder exposure(String value) {
            exposure = value;
            return this;
        }

        public Builder bio(String text, String language) {
            bioText = text;
            bioLanguage = language;
            return this;
        }

        /** Prices SHOWN, with this doctor default (null for none). */
        public Builder pricesShown(Integer defaultPriceDinars) {
            priceVisibility = "SHOWN";
            defaultPrice = defaultPriceDinars;
            return this;
        }

        public Builder type(String name, int duration, Integer price, String description) {
            types.add(new TypeSpec(name, duration, price, description));
            return this;
        }

        public Builder inactive() {
            active = false;
            return this;
        }

        /** The minimum level (FR-BKG-08), on the profile and in the snapshot: GUEST or REGISTERED. */
        public Builder minimumLevel(String level) {
            minimumLevel = level;
            return this;
        }

        /** SMS allowed by the doctor's notification policy (BR-22's doctor side). */
        public Builder allowedSms() {
            allowedSms = true;
            return this;
        }

        /** No {@code doctor_snapshot} row, as for a doctor EV-09 hasn't reached. */
        public Builder noSnapshot() {
            snapshot = false;
            return this;
        }

        public Doctor create() {
            int n = SEQUENCE.incrementAndGet();
            long account = accounts.create("DOCTOR");
            jdbc.update("update identity.account set first_name = ?, family_name = ? where id = ?", firstName,
                    familyName, account);
            String licence = "FIX-LIC-" + n + "-" + System.nanoTime();
            long file = jdbc.queryForObject("insert into practitioner.file_record (purpose, owner_id, original_name,"
                    + " content_type, size_bytes, checksum_sha256, storage_key, removed_at) values"
                    + " ('APPLICATION_DOCUMENT', 0, 'x.pdf', 'application/pdf', 1, sha256(''::bytea), null, now())"
                    + " returning id", Long.class);
            long application = jdbc.queryForObject("insert into practitioner.application (first_name, family_name,"
                    + " email, phone, specialty_code, licence_number, licence_key, wilaya_code, status, submitted_at,"
                    + " decided_at, decided_by_account_id, document_file_id, account_id, language) values (?, ?, ?, ?,"
                    + " ?, ?, ?, '25', 'APPROVED', now(), now(), ?, ?, ?, 'fr') returning id", Long.class, firstName,
                    familyName, "fixture-doctor-" + n + "@test.local", String.format("+2135596%05d", n % 100_000),
                    specialty, licence, licence.toLowerCase(), account, file, account);
            jdbc.update("update practitioner.file_record set owner_id = ? where id = ?", application, file);
            String slug = "fixture-" + n + "-" + Long.toString(System.nanoTime(), 36);
            long doctor = jdbc.queryForObject("insert into practitioner.doctor_profile (account_id, application_id,"
                    + " slug, specialty_code, licence_number, licence_key, verified_at, verified_by_account_id,"
                    + " bio_text, bio_language, public_phone, coverage_agreement, booking_mode, minimum_level,"
                    + " modification_policy, cancellation_window_hours, horizon_weeks, default_slot_length_minutes,"
                    + " default_price, price_visibility, profile_exposure, allowed_email, allowed_sms, active)"
                    + " values (?, ?, ?, ?, ?, ?, now(), ?, ?, ?, ?, ?, ?, ?, 'FREE', 6, 3, 20, ?, ?, ?, true,"
                    + " ?, ?) returning id", Long.class, account, application, slug, specialty, licence,
                    licence.toLowerCase(), account, bioText, bioLanguage, publicPhone, coverageAgreement,
                    phoneOnly ? "PHONE_ONLY" : "APPOINTMENTS", minimumLevel, defaultPrice, priceVisibility, exposure,
                    allowedSms, active);
            if (snapshot) {
                jdbc.update("insert into scheduling.doctor_snapshot (doctor_id, account_id, suspended, minimum_level,"
                        + " policy_updated_at) values (?, ?, false, ?, now())", doctor, account, minimumLevel);
            }
            for (String language : languages) {
                jdbc.update("insert into practitioner.doctor_spoken_language (doctor_id, language_code) values (?, ?)",
                        doctor, language);
            }
            for (String service : services) {
                jdbc.update("insert into practitioner.doctor_service (doctor_id, service_code) values (?, ?)", doctor,
                        service);
            }
            List<Long> offeringIds = new ArrayList<>();
            for (OfferingSpec o : offerings) {
                boolean inPerson = o.type().equals("CABINET") || o.type().equals("CLINIC");
                long offering = inPerson
                        ? jdbc.queryForObject("insert into practitioner.offering (doctor_id, type, address_line,"
                                + " wilaya_code, commune_code, lat, lng, price_override) values (?, ?, ?, ?, ?,"
                                + " 36.3650, 6.6147, ?) returning id", Long.class, doctor, o.type(),
                                "1 Rue des Tests " + familyName, o.wilaya(), o.commune(), o.priceOverride())
                        : jdbc.queryForObject("insert into practitioner.offering (doctor_id, type, price_override)"
                                + " values (?, ?, ?) returning id", Long.class, doctor, o.type(), o.priceOverride());
                offeringIds.add(offering);
                if (o.window()) {
                    int[] days = o.days() != null ? o.days() : new int[] { 1 + offeringIds.size() % 7 };
                    for (int day : days) {
                        jdbc.update("insert into practitioner.availability_window (doctor_id, offering_id,"
                                + " day_of_week, start_time, end_time) values (?, ?, ?, '09:00', '12:00')", doctor,
                                offering, day);
                    }
                }
                for (String[] area : o.coverage()) {
                    jdbc.update("insert into practitioner.offering_coverage_area (offering_id, wilaya_code,"
                            + " commune_code) values (?, ?, ?)", offering, area[0], area[1]);
                }
            }
            List<Long> typeIds = new ArrayList<>();
            for (TypeSpec t : types) {
                typeIds.add(jdbc.queryForObject("insert into practitioner.consultation_type (doctor_id, name,"
                        + " duration_minutes, price, description) values (?, ?, ?, ?, ?) returning id", Long.class,
                        doctor, t.name(), t.duration(), t.price(), t.description()));
            }
            Doctor d = new Doctor(doctor, account, slug, List.copyOf(offeringIds), List.copyOf(typeIds));
            created.add(d);
            return d;
        }
    }

    /**
     * An appointment of the doctor for this patient account (its OWN profile), written straight into the table with no
     * history row, for the reads (slice 7, D3): any status, on an offering of this type ({@code CABINET}, {@code
     * CLINIC}, {@code VIDEO} or {@code HOME}, which gets an address). A cancelled one carries what V005's cancellation
     * constraints need: by the patient with no reason, or by the doctor with a written one. Its id; deleted by
     * {@link #deleteCreated}.
     */
    public long appointmentFor(Doctor d, long offeringId, String offeringType, long patientAccountId, Instant start,
            int minutes, String status) {
        long profile = jdbc.queryForObject("select id from identity.patient_profile where account_id = ? and kind ="
                + " 'OWN'", Long.class, patientAccountId);
        boolean byPatient = status.equals("CANCELLED_BY_PATIENT");
        boolean byDoctor = status.equals("CANCELLED_BY_DOCTOR");
        OffsetDateTime cancelledAt = byPatient || byDoctor
                ? OffsetDateTime.ofInstant(start.minusSeconds(86_400), ZoneOffset.UTC) : null;
        long id = jdbc.queryForObject("insert into scheduling.appointment (doctor_id, offering_id, offering_type,"
                + " duration_minutes, start_at, end_at, status, origin, patient_profile_id, patient_account_id,"
                + " patient_address, idempotency_key, cancelled_at, cancelled_by, cancel_reason_kind, cancel_reason,"
                + " cancel_late) values (?, ?, ?, ?, ?, ?, ?, 'ACCOUNT', ?, ?, ?, gen_random_uuid(), ?, ?, ?, ?, ?)"
                + " returning id", Long.class, d.doctorId(), offeringId, offeringType, minutes,
                OffsetDateTime.ofInstant(start, ZoneOffset.UTC),
                OffsetDateTime.ofInstant(start.plusSeconds(60L * minutes), ZoneOffset.UTC), status, profile,
                patientAccountId, offeringType.equals("HOME") ? "12 Rue des Lilas" : null, cancelledAt,
                byPatient ? "PATIENT" : byDoctor ? "DOCTOR" : null, byPatient ? "NONE" : byDoctor ? "WRITTEN" : null,
                byDoctor ? "The cabinet is closed that day" : null, byPatient || byDoctor ? Boolean.FALSE : null);
        appointments.add(id);
        return id;
    }

    /**
     * An occupying (CONFIRMED) guest appointment of the doctor from {@code start}, on this offering: a GUEST profile
     * "Test Guest" with its own phone. Its id (since slice 7's D3, for the agenda's tests).
     */
    public long occupy(Doctor d, long offeringId, Instant start, int minutes) {
        int n = SEQUENCE.incrementAndGet();
        String phone = String.format("+2135598%05d", n % 100_000);
        long profile = jdbc.queryForObject("insert into identity.patient_profile (kind, first_name, family_name, phone,"
                + " language) values ('GUEST', 'Test', 'Guest', ?, 'fr') returning id", Long.class, phone);
        profiles.add(profile);
        long id = jdbc.queryForObject("insert into scheduling.appointment (doctor_id, offering_id,"
                + " offering_type, duration_minutes, start_at, end_at, status, origin, patient_profile_id, guest_phone,"
                + " idempotency_key) values (?, ?, 'CABINET', ?, ?, ?, 'CONFIRMED', 'GUEST', ?, ?, gen_random_uuid())"
                + " returning id", Long.class, d.doctorId(), offeringId, minutes,
                OffsetDateTime.ofInstant(start, ZoneOffset.UTC),
                OffsetDateTime.ofInstant(start.plusSeconds(60L * minutes), ZoneOffset.UTC), profile, phone);
        appointments.add(id);
        return id;
    }

    /**
     * A CONFIRMED guest appointment of the doctor from {@code start}, on this offering, for a GUEST profile with this
     * email (or none) and language (since slice 9's D1, for the messages). Its id.
     */
    public long guestAppointment(Doctor d, long offeringId, Instant start, int minutes, String email,
            String language) {
        int n = SEQUENCE.incrementAndGet();
        String phone = String.format("+2135597%05d", n % 100_000);
        long profile = jdbc.queryForObject("insert into identity.patient_profile (kind, first_name, family_name, phone,"
                + " email, language) values ('GUEST', 'Lina', 'Guest', ?, ?, ?) returning id", Long.class, phone, email,
                language);
        profiles.add(profile);
        long id = jdbc.queryForObject("insert into scheduling.appointment (doctor_id, offering_id,"
                + " offering_type, duration_minutes, start_at, end_at, status, origin, patient_profile_id, guest_phone,"
                + " idempotency_key) values (?, ?, 'CABINET', ?, ?, ?, 'CONFIRMED', 'GUEST', ?, ?, gen_random_uuid())"
                + " returning id", Long.class, d.doctorId(), offeringId, minutes,
                OffsetDateTime.ofInstant(start, ZoneOffset.UTC),
                OffsetDateTime.ofInstant(start.plusSeconds(60L * minutes), ZoneOffset.UTC), profile, phone);
        appointments.add(id);
        return id;
    }

    /** The account's email verified (AC-02's column), as after its verification link (since slice 9's D1). */
    public void verifyEmail(long accountId) {
        jdbc.update("update identity.account set email_verified_at = now() where id = ?", accountId);
    }

    /** A patient account (role PATIENT) with its OWN profile, as registration writes it; its id. */
    public long patient() {
        long account = accounts.create("PATIENT");
        jdbc.update("insert into identity.patient_profile (kind, account_id, first_name, family_name, language)"
                + " values ('OWN', ?, 'Test', 'Patient', 'fr')", account);
        return account;
    }

    /**
     * Deletes the doctors this fixture created, their appointments, history, snapshot and search rows first; since
     * slice 9's D1, also notification's rows about them that {@link WebTestSupport.Accounts#deleteCreated} doesn't
     * reach: the deliveries to guests' profiles and the doctors' {@code doctor_channels}. Since slice 8's D2, a
     * reschedule links its two appointments both ways ({@code replaces_appointment_id} and
     * {@code replaced_by_appointment_id}, foreign keys to the same table), so those links are cleared first and each
     * appointment can then be deleted on its own.
     */
    public void deleteCreated() {
        for (Doctor d : created) {
            jdbc.update("update scheduling.appointment set replaces_appointment_id = null, replaced_by_appointment_id"
                    + " = null where doctor_id = ? and (replaces_appointment_id is not null or"
                    + " replaced_by_appointment_id is not null)", d.doctorId());
        }
        for (Long id : profiles) {
            jdbc.update("delete from notification.delivery where recipient_kind = 'PROFILE' and recipient_id = ?", id);
        }
        for (Doctor d : created) {
            jdbc.update("delete from notification.delivery where recipient_kind = 'PROFILE' and recipient_id in (select"
                    + " patient_profile_id from scheduling.appointment where doctor_id = ? and origin = 'GUEST')",
                    d.doctorId());
            jdbc.update("delete from notification.doctor_channels where doctor_id = ?", d.doctorId());
        }
        for (Long id : appointments) {
            retryingForeignKeys(() -> {
                jdbc.update("delete from scheduling.appointment_link where appointment_id = ?", id);
                jdbc.update("delete from scheduling.appointment_status_history where appointment_id = ?", id);
                jdbc.update("delete from scheduling.appointment where id = ?", id);
            });
        }
        appointments.clear();
        for (Long id : profiles) {
            jdbc.update("delete from identity.patient_profile where id = ?", id);
        }
        profiles.clear();
        for (Doctor d : created) {
            deleteAppointmentsOf(d.doctorId());
            jdbc.update("delete from scheduling.doctor_snapshot where doctor_id = ?", d.doctorId());
            jdbc.update("delete from search.doctor_entry where doctor_id = ? or slug = ?", d.doctorId(), d.slug());
            jdbc.update("delete from practitioner.offering_coverage_area where offering_id in (select id from"
                    + " practitioner.offering where doctor_id = ?)", d.doctorId());
            jdbc.update("delete from practitioner.availability_window where doctor_id = ?", d.doctorId());
            jdbc.update("delete from practitioner.consultation_type where doctor_id = ?", d.doctorId());
            jdbc.update("delete from practitioner.day_off where doctor_id = ?", d.doctorId());
            jdbc.update("delete from practitioner.offering where doctor_id = ?", d.doctorId());
            jdbc.update("delete from practitioner.doctor_spoken_language where doctor_id = ?", d.doctorId());
            jdbc.update("delete from practitioner.doctor_service where doctor_id = ?", d.doctorId());
            jdbc.update("delete from practitioner.custom_label where doctor_id = ?", d.doctorId());
            Long application = jdbc.queryForObject("select application_id from practitioner.doctor_profile"
                    + " where id = ?", Long.class, d.doctorId());
            Long file = jdbc.queryForObject("select document_file_id from practitioner.application where id = ?",
                    Long.class, application);
            jdbc.update("delete from practitioner.doctor_profile where id = ?", d.doctorId());
            jdbc.update("delete from practitioner.application where id = ?", application);
            jdbc.update("delete from practitioner.file_record where id = ?", file);
        }
        created.clear();
    }

    /**
     * The doctor's appointments with their history, links and guest profiles. A guest's NT-01 email mints a MANAGE
     * link on another thread after the booking commits (IF-11); when that lands between the links' delete and the
     * appointments', the last delete fails on the link's foreign key. The deletes then run again, a few times at most.
     */
    private void deleteAppointmentsOf(long doctorId) {
        retryingForeignKeys(() -> {
            jdbc.update("delete from scheduling.appointment_status_history where appointment_id in (select id"
                    + " from scheduling.appointment where doctor_id = ?)", doctorId);
            jdbc.update("delete from scheduling.appointment_link where appointment_id in (select id from"
                    + " scheduling.appointment where doctor_id = ?)", doctorId);
            jdbc.update("delete from identity.patient_profile where kind = 'GUEST' and id in (select"
                    + " patient_profile_id from scheduling.appointment where doctor_id = ? and origin = 'GUEST')",
                    doctorId);
            jdbc.update("delete from scheduling.appointment where doctor_id = ?", doctorId);
        });
    }

    /**
     * Runs these deletes, and again on a foreign-key failure, 200 ms apart, 5 times at most. Since slice 9 a message
     * about an appointment (NT-01, and from D2 NT-04 and NT-05 to a guest) mints a MANAGE link on another thread after
     * the test's last request, which can land between a link delete and its appointment's delete. The tracked
     * appointments use it too since D2.
     */
    private void retryingForeignKeys(Runnable deletes) {
        for (int attempt = 1; ; attempt++) {
            try {
                deletes.run();
                return;
            } catch (DataIntegrityViolationException e) {
                if (attempt == 5) {
                    throw e;
                }
                try {
                    Thread.sleep(200);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw e;
                }
            }
        }
    }
}

package com.sehatii.scheduling.internal.seed;

import com.sehatii.identity.SeedPatients;
import com.sehatii.identity.SeedPatients.SeedPatient;
import com.sehatii.identity.SeedPatients.SeededPatient;
import com.sehatii.practitioner.GeneratedDoctors;
import com.sehatii.practitioner.PracticeQuery;
import com.sehatii.practitioner.PracticeQuery.OfferingFacts;
import com.sehatii.practitioner.PracticeQuery.TypeFacts;
import com.sehatii.practitioner.PracticeQuery.WindowFacts;
import com.sehatii.scheduling.internal.domain.AppointmentStatus;
import com.sehatii.scheduling.internal.domain.StatusChange;
import com.sehatii.scheduling.internal.persistence.StatusHistoryStore;
import com.sehatii.shared.Clock;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The seed generator's patients and appointments (FR-SEED-02; S9-37 A; slice 8's D4). It exists where practitioner's
 * {@link GeneratedDoctors} does ({@code sehatii.seed.enabled} and {@code sehatii.seed.generator.enabled} both true).
 *
 * <p><b>Patients:</b> {@link #PATIENTS} fake patients through identity ({@link SeedPatients}), with the seed's password
 * ({@code sehatii.seed.doctor-password}), created once and kept.
 *
 * <p><b>Appointments:</b> for each generated doctor that has no appointment yet, one transaction writes a few weeks of
 * them, from {@link #DAYS_BEFORE} days before today (Algiers) to {@link #DAYS_AFTER} days after, inside the doctor's
 * windows as practitioner gives them (IF-07, days off left out), at most one per window, about three windows in five.
 * Past statuses can't be booked through the engine, so they're written here, each with its history (BR-21): the
 * booking by the patient (AP-01), then the transition that led to its status:
 * <ul>
 *   <li>ended more than 24 hours ago: COMPLETED (by the doctor's mark or by the auto-completion), NO_SHOW (the
 *       doctor), CANCELLED_BY_PATIENT, or CANCELLED_BY_DOCTOR with a written reason;</li>
 *   <li>ended within the last 24 hours: CONFIRMED (not marked yet: JB-03 completes it later), COMPLETED or NO_SHOW by
 *       the doctor;</li>
 *   <li>starting at least two hours from now: CONFIRMED, CANCELLED_BY_PATIENT or CANCELLED_BY_DOCTOR.</li>
 * </ul>
 * An appointment that would be under way, or start within two hours, is left out. Occupying appointments never
 * overlap, since there's at most one per window and one doctor's windows never overlap; the exclusion constraint
 * stays the guarantee. No event and no message: the rows are fake history, not bookings.
 *
 * <p>The same doctor numbers give the same choices on every run (a {@link Random} seeded per doctor), but the dates
 * follow the clock, so the agendas are around the day the generator first ran.
 */
@Component
@ConditionalOnProperty(prefix = "sehatii.seed", name = { "enabled", "generator.enabled" }, havingValue = "true")
public class AppointmentGenerator {

    private static final Logger log = LoggerFactory.getLogger(AppointmentGenerator.class);

    public static final int PATIENTS = 30;
    public static final int DAYS_BEFORE = 21;
    public static final int DAYS_AFTER = 13;
    private static final Duration DAY = Duration.ofHours(24);
    private static final Duration MIN_LEAD = Duration.ofHours(2);
    private static final String DOCTOR_REASON = "Absence imprevue du medecin, merci de reprendre rendez-vous.";

    /** What one run did. */
    public record Run(int patientsCreated, int patientsExisting, int patientsRefused, int doctorsFilled,
            int doctorsAlreadyFilled, int appointments) {
    }

    private record Patient(long accountId, long profileId) {
    }

    private final GeneratedDoctors doctors;
    private final PracticeQuery practice;
    private final SeedPatients seedPatients;
    private final StatusHistoryStore history;
    private final JdbcTemplate jdbc;
    private final Clock clock;
    private final TransactionTemplate transaction;
    private final String password;

    public AppointmentGenerator(GeneratedDoctors doctors, PracticeQuery practice, SeedPatients seedPatients,
            StatusHistoryStore history, JdbcTemplate jdbc, Clock clock, PlatformTransactionManager transactions,
            @Value("${sehatii.seed.doctor-password:}") String password) {
        this.doctors = doctors;
        this.practice = practice;
        this.seedPatients = seedPatients;
        this.history = history;
        this.jdbc = jdbc;
        this.clock = clock;
        this.transaction = new TransactionTemplate(transactions);
        this.password = password == null ? "" : password;
    }

    /** The {@link #PATIENTS} fake patients, the same on every run. */
    public static List<SeedPatient> patients() {
        List<String> first = List.of("Ines", "Mourad", "Asma", "Adel", "Nour", "Hamza", "Selma", "Tarek", "Chahinez",
                "Youcef", "Lina", "Redouane", "Malak", "Zakaria", "Hanane");
        List<String> family = List.of("Bensaid", "Kherbouche", "Mebarki", "Boukhari", "Drif", "Lounis", "Hamdi",
                "Benyahia", "Chabane", "Rezki", "Belaid", "Achour", "Moussaoui", "Ait Ali", "Nedjar");
        List<SeedPatient> list = new ArrayList<>(PATIENTS);
        for (int i = 1; i <= PATIENTS; i++) {
            String nn = String.format(Locale.ROOT, "%02d", i);
            list.add(new SeedPatient(first.get(i % first.size()), family.get((i * 4) % family.size()),
                    "patient" + nn + "@generated.local", "+2135550004" + nn, i % 3 == 0 ? "ar" : "fr"));
        }
        return list;
    }

    /** The patients, then the agendas of the generated doctors that have none. */
    public Run generate() {
        List<SeededPatient> seeded = transaction.execute(status ->
                seedPatients.ensureSeededPatients(patients(), password));
        List<Patient> patients = seeded.stream().filter(p -> !p.refused())
                .map(p -> new Patient(p.accountId(), p.profileId())).toList();
        int created = (int) seeded.stream().filter(p -> p.outcome() == SeededPatient.Outcome.CREATED).count();
        int existing = (int) seeded.stream().filter(p -> p.outcome() == SeededPatient.Outcome.EXISTING).count();
        int refused = seeded.size() - created - existing;
        if (refused > 0) {
            log.error("Seed generator: {} fake patient(s) refused by identity (an email or phone already taken);"
                    + " the others are used", refused);
        }
        int filled = 0;
        int already = 0;
        int written = 0;
        List<Long> doctorIds = doctors.doctorIds();
        for (int n = 0; n < doctorIds.size(); n++) {
            long doctorId = doctorIds.get(n);
            if (patients.isEmpty() || hasAppointments(doctorId)) {
                already++;
                continue;
            }
            int number = n;
            Integer count = transaction.execute(status -> fill(doctorId, number, patients));
            filled++;
            written += count == null ? 0 : count;
        }
        Run run = new Run(created, existing, refused, filled, already, written);
        log.info("Seed generator: {} patients: {} created, {} already there, {} refused; {} doctors: {} filled, {}"
                + " already had appointments; {} appointments written", PATIENTS, run.patientsCreated(),
                run.patientsExisting(), run.patientsRefused(), doctorIds.size(), run.doctorsFilled(),
                run.doctorsAlreadyFilled(), run.appointments());
        return run;
    }

    private boolean hasAppointments(long doctorId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from scheduling.appointment"
                + " where doctor_id = ?)", Boolean.class, doctorId));
    }

    /** One doctor's agenda, in the caller's transaction. The number of appointments written. */
    private int fill(long doctorId, int number, List<Patient> patients) {
        Instant now = clock.now();
        LocalDate today = LocalDate.ofInstant(now, Clock.ZONE);
        Random random = new Random(1000L + number);
        long accountOfDoctor = practice.doctor(doctorId).orElseThrow().accountId();
        Map<Long, OfferingFacts> offerings = practice.offerings(doctorId).stream().filter(OfferingFacts::active)
                .collect(Collectors.toMap(OfferingFacts::offeringId, Function.identity()));
        List<TypeFacts> types = practice.consultationTypes(doctorId);
        List<WindowFacts> windows = practice.windows(doctorId, today.minusDays(DAYS_BEFORE),
                today.plusDays(DAYS_AFTER));
        int count = 0;
        for (WindowFacts w : windows) {
            OfferingFacts offering = offerings.get(w.offeringId());
            if (offering == null || random.nextInt(5) >= 3) {
                continue;
            }
            TypeFacts type = types.isEmpty() ? null : types.get(random.nextInt(types.size()));
            int duration = type == null ? offering.slotLengthMinutes() : type.durationMinutes();
            int windowMinutes = (int) Duration.between(w.start(), w.end()).toMinutes();
            int step = offering.slotLengthMinutes();
            int starts = (windowMinutes - duration) / step + 1;
            if (starts <= 0) {
                continue;
            }
            LocalTime time = w.start().plusMinutes((long) random.nextInt(starts) * step);
            Instant start = w.date().atTime(time).atZone(Clock.ZONE).toInstant();
            Instant end = start.plus(Duration.ofMinutes(duration));
            boolean past = !end.isAfter(now);
            if (!past && start.isBefore(now.plus(MIN_LEAD))) {
                continue;
            }
            Patient patient = patients.get((number * 7 + count) % patients.size());
            write(doctorId, accountOfDoctor, offering, type, duration, start, end, now, patient, random);
            count++;
        }
        return count;
    }

    private void write(long doctorId, long accountOfDoctor, OfferingFacts offering, TypeFacts type, int duration,
            Instant start, Instant end, Instant now, Patient patient, Random random) {
        Instant booked = start.minus(Duration.ofHours(24L + random.nextInt(9 * 24)));
        if (booked.isAfter(now.minus(Duration.ofHours(1)))) {
            booked = now.minus(Duration.ofHours(1 + random.nextInt(48)));
        }
        int roll = random.nextInt(100);
        AppointmentStatus status;
        StatusChange transition = null;
        Instant completedAt = null;
        Instant noShowAt = null;
        Instant cancelledAt = null;
        String cancelledBy = null;
        String reasonKind = null;
        String reason = null;
        Boolean late = null;
        Integer windowHours = null;
        Instant cancelMoment = booked.plus(Duration.between(booked, start.isBefore(now) ? start : now).dividedBy(2));
        if (!end.isAfter(now.minus(DAY))) {
            if (roll < 40) {
                status = AppointmentStatus.COMPLETED;
                completedAt = end.plus(Duration.ofMinutes(10));
            } else if (roll < 65) {
                status = AppointmentStatus.COMPLETED;
                completedAt = end.plus(DAY);
            } else if (roll < 80) {
                status = AppointmentStatus.NO_SHOW;
                noShowAt = end.plus(Duration.ofMinutes(30));
            } else if (roll < 92) {
                status = AppointmentStatus.CANCELLED_BY_PATIENT;
            } else {
                status = AppointmentStatus.CANCELLED_BY_DOCTOR;
            }
        } else if (!end.isAfter(now)) {
            if (roll < 50) {
                status = AppointmentStatus.CONFIRMED;
            } else if (roll < 85) {
                status = AppointmentStatus.COMPLETED;
                completedAt = min(end.plus(Duration.ofMinutes(10)), now);
            } else {
                status = AppointmentStatus.NO_SHOW;
                noShowAt = min(end.plus(Duration.ofMinutes(30)), now);
            }
        } else if (roll < 85) {
            status = AppointmentStatus.CONFIRMED;
        } else if (roll < 95) {
            status = AppointmentStatus.CANCELLED_BY_PATIENT;
        } else {
            status = AppointmentStatus.CANCELLED_BY_DOCTOR;
        }
        if (status == AppointmentStatus.CANCELLED_BY_PATIENT) {
            cancelledAt = cancelMoment;
            cancelledBy = "PATIENT";
            reasonKind = "NONE";
            windowHours = offering.cancellationWindowHours();
            late = Duration.between(cancelledAt, start).compareTo(Duration.ofHours(windowHours)) < 0;
        } else if (status == AppointmentStatus.CANCELLED_BY_DOCTOR) {
            cancelledAt = cancelMoment;
            cancelledBy = "DOCTOR";
            reasonKind = "WRITTEN";
            reason = DOCTOR_REASON;
            late = false;
        }
        Integer price = type != null && type.price() != null ? type.price() : offering.price();
        String address = "HOME".equals(offering.type()) ? "Adresse du patient (fausse), " + (10 + random.nextInt(80))
                + " rue des Oliviers" : null;
        Instant updated = completedAt != null ? completedAt : noShowAt != null ? noShowAt
                : cancelledAt != null ? cancelledAt : booked;
        long id = jdbc.queryForObject("insert into scheduling.appointment (doctor_id, offering_id, offering_type,"
                + " consultation_type_id, consultation_type_name, duration_minutes, booked_price, start_at, end_at,"
                + " status, origin, patient_profile_id, patient_account_id, patient_address, idempotency_key,"
                + " created_by_account_id, confirmed_at, completed_at, no_show_at, cancelled_at, cancelled_by,"
                + " cancel_reason_kind, cancel_reason, cancel_late, cancel_window_hours, created_at, updated_at,"
                + " version) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'ACCOUNT', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?,"
                + " ?, ?, ?, ?) returning id", Long.class, doctorId, offering.offeringId(), offering.type(),
                type == null ? null : type.typeId(), type == null ? null : type.name(), duration, price, ts(start),
                ts(end), status.name(), patient.profileId(), patient.accountId(), address, UUID.randomUUID(),
                patient.accountId(), ts(booked), ts(completedAt), ts(noShowAt), ts(cancelledAt), cancelledBy,
                reasonKind, reason, late, windowHours, ts(booked), ts(updated),
                status == AppointmentStatus.CONFIRMED ? 0 : 1);
        history.append(StatusChange.bookedByPatient(id, patient.accountId(), booked));
        switch (status) {
            case COMPLETED -> transition = completedAt.equals(end.plus(DAY))
                    ? StatusChange.completedBySystem(id, AppointmentStatus.CONFIRMED, completedAt)
                    : StatusChange.attendedByDoctor(id, accountOfDoctor, completedAt);
            case NO_SHOW -> transition = StatusChange.noShowByDoctor(id, accountOfDoctor, noShowAt);
            case CANCELLED_BY_PATIENT -> transition = StatusChange.cancelledByPatientSide(id, patient.accountId(),
                    late, windowHours, cancelledAt);
            case CANCELLED_BY_DOCTOR -> transition = StatusChange.cancelledByDoctor(id, accountOfDoctor, reason,
                    cancelledAt);
            default -> { }
        }
        if (transition != null) {
            history.append(transition);
        }
    }

    private static Instant min(Instant a, Instant b) {
        return a.isBefore(b) ? a : b;
    }

    private static Timestamp ts(Instant instant) {
        return instant == null ? null : Timestamp.from(instant);
    }
}

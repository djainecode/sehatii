package com.sehatii.scheduling.internal.application;

import com.sehatii.directory.PlatformSettings;
import com.sehatii.identity.AccountDirectory;
import com.sehatii.identity.PatientProfiles;
import com.sehatii.practitioner.PracticeQuery;
import com.sehatii.practitioner.PracticeQuery.DoctorFacts;
import com.sehatii.practitioner.PracticeQuery.OfferingFacts;
import com.sehatii.practitioner.PracticeQuery.TypeFacts;
import com.sehatii.scheduling.AppointmentBooked;
import com.sehatii.scheduling.internal.domain.Appointment;
import com.sehatii.scheduling.internal.domain.OfferingType;
import com.sehatii.scheduling.internal.domain.SlotGrid;
import com.sehatii.scheduling.internal.domain.StatusChange;
import com.sehatii.scheduling.internal.persistence.AppointmentRepository;
import com.sehatii.scheduling.internal.persistence.DoctorSnapshotStore;
import com.sehatii.scheduling.internal.persistence.OccupyingAppointments;
import com.sehatii.scheduling.internal.persistence.StatusHistoryStore;
import com.sehatii.shared.Clock;
import com.sehatii.shared.CodedException;
import com.sehatii.shared.ConstraintCodes;
import com.sehatii.shared.ErrorCode;
import com.sehatii.shared.InvalidFieldsException;
import com.sehatii.shared.Problem;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The booking engine (SQ-01; log 6.4; rule L-1 of module map 1.2, section 6; CV-12; slice 7 guide, section 1), in one
 * transaction at READ COMMITTED, PostgreSQL's default:
 * <ol>
 *   <li>the doctor's advisory lock, {@code pg_advisory_xact_lock(1, doctorId)}, before anything guarded is read. The
 *       offering's doctor id is read first: an offering never changes doctors, so that read needs no guard;</li>
 *   <li>the idempotency key: the same caller and content answer the existing appointment (200), anything else
 *       IDEMPOTENCY_KEY_REUSED (409);</li>
 *   <li>IF-01: the patient's account is ACTIVE, else ACCOUNT_SUSPENDED (log 4.6), even with a valid access token;</li>
 *   <li>the reads, after the lock: IF-07's offering, doctor, types and windows; the snapshot; IF-12's lead time;</li>
 *   <li>the rules, in this order: the doctor is bookable (DOCTOR_NOT_BOOKABLE with its reason), the fields (400), the
 *       start is on the grid (SLOT_NOT_AVAILABLE), after the lead time (LEAD_TIME_NOT_MET), its cells free
 *       (SLOT_TAKEN). The order is this service's own: SQ-01 fixes the steps, not which refusal comes first;</li>
 *   <li>the insert (CONFIRMED, origin ACCOUNT, the OWN profile through IF-03), the history row (AP-01, BR-21) and
 *       EV-13.</li>
 * </ol>
 * A loser waits on the lock, then finds the cells occupied: SLOT_TAKEN, never a 500. If a path ever skipped the lock,
 * the exclusion constraint {@code appointment_no_overlap_ex} would refuse the insert with 23P01, answered SLOT_TAKEN
 * from the constraint's name through {@link ConstraintCodes}: the constraint is the guarantee (log 6.4, T-2104). Two
 * bookings with one key for two doctors take two locks; the second meets {@code appointment_idempotency_uq} and
 * answers IDEMPOTENCY_KEY_REUSED the same way.
 */
@Service
public class BookingService {

    /** The advisory lock's first key: the booking lock's class (SQ-01, the spike's concurrency-lock scripts). */
    static final int BOOKING_LOCK_CLASS = 1;

    private final AppointmentRepository appointments;
    private final OccupyingAppointments occupying;
    private final DoctorSnapshotStore snapshots;
    private final StatusHistoryStore history;
    private final PracticeQuery practice;
    private final PlatformSettings settings;
    private final AccountDirectory accounts;
    private final PatientProfiles profiles;
    private final ApplicationEventPublisher events;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    BookingService(AppointmentRepository appointments, OccupyingAppointments occupying, DoctorSnapshotStore snapshots,
            StatusHistoryStore history, PracticeQuery practice, PlatformSettings settings, AccountDirectory accounts,
            PatientProfiles profiles, ApplicationEventPublisher events, JdbcTemplate jdbc, Clock clock) {
        this.appointments = appointments;
        this.occupying = occupying;
        this.snapshots = snapshots;
        this.history = history;
        this.practice = practice;
        this.settings = settings;
        this.accounts = accounts;
        this.profiles = profiles;
        this.events = events;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** The booked appointment's id, and whether this call was a replay of an earlier success (CV-12: 200, not 201). */
    public record Booked(long appointmentId, boolean replay) {
    }

    /** EP-110: a patient with an account books for themself (AP-01). */
    @Transactional
    @PreAuthorize("hasAuthority('APPOINTMENT_BOOK')")
    public Booked bookAsPatient(long accountId, PatientBooking request) {
        // 1. The offering's doctor, then the lock (rule L-1). JpaTransactionManager hands JdbcTemplate the
        //    transaction's own connection, so the lock and the JPA statements run in one transaction, until commit.
        long doctorId = practice.offering(request.offeringId()).map(OfferingFacts::doctorId)
                .orElseThrow(() -> notBookable("NOT_LIVE", "no such offering"));
        jdbc.query("select pg_advisory_xact_lock(?, ?)", (ResultSetExtractor<Void>) rs -> null, BOOKING_LOCK_CLASS,
                Math.toIntExact(doctorId));

        // 2. The idempotency key (CV-12)
        Optional<Appointment> earlier = appointments.findByIdempotencyKey(request.idempotencyKey());
        if (earlier.isPresent()) {
            if (earlier.get().sameAccountBooking(accountId, request.offeringId(), request.consultationTypeId(),
                    request.startAt())) {
                return new Booked(earlier.get().getId(), true);
            }
            throw CodedException.of(ErrorCode.IDEMPOTENCY_KEY_REUSED, "the key belongs to another booking");
        }

        // 3. IF-01: the account is active (log 4.6, FR-ACC-09)
        boolean active = accounts.accounts(List.of(accountId)).stream().anyMatch(a -> "ACTIVE".equals(a.status()));
        if (!active) {
            throw CodedException.of(ErrorCode.ACCOUNT_SUSPENDED, "the account is not active");
        }

        // 4 and 5. The reads and the rules, every guarded read after the lock
        Bookable b = bookable(doctorId, request.offeringId());
        TypeFacts type = typeAndAddress(doctorId, b.offering(), request.consultationTypeId(),
                request.patientAddress());
        int duration = type != null ? type.durationMinutes() : b.offering().slotLengthMinutes();
        Instant now = clock.now();
        checkStart(doctorId, b, duration, request.startAt(), now);

        // 6. The insert, the history row and EV-13
        long profileId = profiles.ownProfileOf(accountId)
                .orElseThrow(() -> new IllegalStateException("account " + accountId + " has no OWN profile"));
        Integer price = "SHOWN".equals(b.doctor().priceVisibility())
                ? (type != null && type.price() != null ? type.price() : b.offering().price()) : null;
        Appointment candidate = Appointment.bookedOnline(doctorId, request.offeringId(),
                OfferingType.valueOf(b.offering().type()), type == null ? null : type.typeId(),
                type == null ? null : type.name(), price, request.startAt(), duration,
                OfferingType.HOME.name().equals(b.offering().type()) ? request.patientAddress().strip() : null,
                profileId, accountId, request.idempotencyKey(), now.truncatedTo(ChronoUnit.SECONDS));
        long id = insert(candidate);
        history.append(StatusChange.bookedByPatient(id, accountId, now));
        events.publishEvent(new AppointmentBooked(id, doctorId, AppointmentBooked.ONLINE, null));
        return new Booked(id, false);
    }

    /** The doctor and the offering as read after the lock, once they're known to be bookable. */
    record Bookable(DoctorFacts doctor, OfferingFacts offering) {
    }

    /**
     * DOCTOR_NOT_BOOKABLE's reasons (error codes 1.7): no snapshot row yet (EV-09 never reached scheduling), an
     * inactive profile or offering: NOT_LIVE; the snapshot's suspended flag: SUSPENDED; an in-person offering of a
     * phone-only doctor: PHONE_ONLY. The minimum level never refuses a patient with an account in v1 (FR-BKG-08:
     * REGISTERED and GUEST both admit one; VERIFIED is ST6).
     */
    Bookable bookable(long doctorId, long offeringId) {
        DoctorSnapshotStore.Snapshot snapshot = snapshots.find(doctorId)
                .orElseThrow(() -> notBookable("NOT_LIVE", "no snapshot for doctor " + doctorId));
        if (snapshot.suspended()) {
            throw notBookable("SUSPENDED", "the doctor is suspended");
        }
        DoctorFacts doctor = practice.doctor(doctorId).filter(DoctorFacts::active)
                .orElseThrow(() -> notBookable("NOT_LIVE", "the doctor's profile is not active"));
        OfferingFacts offering = practice.offering(offeringId).filter(OfferingFacts::active)
                .orElseThrow(() -> notBookable("NOT_LIVE", "the offering is not active"));
        boolean inPerson = "CABINET".equals(offering.type()) || "CLINIC".equals(offering.type());
        if (inPerson && "PHONE_ONLY".equals(doctor.bookingMode())) {
            throw notBookable("PHONE_ONLY", "the doctor books by phone only");
        }
        return new Bookable(doctor, offering);
    }

    /**
     * The fields that depend on the doctor (400 VALIDATION_FAILED, every problem at once): a type is required when the
     * doctor has active types and must be one of them; the address is required for a home visit and not allowed
     * otherwise. Returns the type, or null when the doctor has none.
     */
    TypeFacts typeAndAddress(long doctorId, OfferingFacts offering, Long typeId, String address) {
        List<Problem.FieldProblem> problems = new ArrayList<>();
        List<TypeFacts> types = practice.consultationTypes(doctorId);
        TypeFacts type = null;
        if (typeId == null) {
            if (!types.isEmpty()) {
                problems.add(InvalidFieldsException.field("consultationTypeId", ErrorCode.REQUIRED));
            }
        } else {
            type = types.stream().filter(t -> t.typeId() == typeId).findFirst().orElse(null);
            if (type == null) {
                problems.add(InvalidFieldsException.field("consultationTypeId", ErrorCode.NOT_ALLOWED));
            }
        }
        boolean home = OfferingType.HOME.name().equals(offering.type());
        boolean hasAddress = address != null && !address.isBlank();
        if (home && !hasAddress) {
            problems.add(InvalidFieldsException.field("patientAddress", ErrorCode.REQUIRED));
        } else if (!home && address != null) {
            problems.add(InvalidFieldsException.field("patientAddress", ErrorCode.NOT_ALLOWED));
        }
        if (!problems.isEmpty()) {
            throw new InvalidFieldsException(problems);
        }
        return type;
    }

    /**
     * The start against slice 6's grid (the scheduling note, sections 2 to 4), so a start EP-102 offers is a start
     * this accepts: inside today and the horizon, on the grid of one of the offering's windows that date (days off
     * removed), after now plus the lead time, and with its cells free of every occupying appointment of the doctor.
     */
    void checkStart(long doctorId, Bookable b, int duration, Instant start, Instant now) {
        LocalDate date = LocalDate.ofInstant(start, Clock.ZONE);
        LocalDate today = LocalDate.ofInstant(now, Clock.ZONE);
        if (date.isBefore(today) || date.isAfter(SlotGrid.horizonEnd(today, b.doctor().horizonWeeks()))) {
            throw new SlotNotAvailableException("the date is outside the horizon");
        }
        List<SlotGrid.Window> windows = practice.windows(doctorId, date, date).stream()
                .filter(w -> w.offeringId() == b.offering().offeringId())
                .map(w -> new SlotGrid.Window(w.date(), w.start(), w.end())).toList();
        int lead = settings.leadTimeMinutes();
        List<SlotGrid.Taken> taken = occupying.overlapping(doctorId, start, start.plusSeconds(60L * duration));
        switch (SlotGrid.checkStart(windows, b.offering().slotLengthMinutes(), duration, taken,
                now.plusSeconds(60L * lead), Clock.ZONE, start)) {
            case NOT_ON_GRID -> throw new SlotNotAvailableException("the start is not an offered slot");
            case INSIDE_LEAD_TIME -> throw CodedException.of(ErrorCode.LEAD_TIME_NOT_MET,
                    "the start is before now plus the lead time", Map.of("leadTimeMinutes", lead));
            case TAKEN -> throw new SlotTakenException("the doctor already has an appointment at that time");
            case OFFERED -> {
            }
        }
    }

    private long insert(Appointment candidate) {
        try {
            return appointments.saveAndFlush(candidate).getId();
        } catch (DataIntegrityViolationException e) {
            Optional<ErrorCode> code = ConstraintCodes.codeFor(e);
            if (code.filter(ErrorCode.SLOT_TAKEN::equals).isPresent()) {
                throw new SlotTakenException("refused by appointment_no_overlap_ex", e);
            }
            if (code.filter(ErrorCode.IDEMPOTENCY_KEY_REUSED::equals).isPresent()) {
                throw CodedException.of(ErrorCode.IDEMPOTENCY_KEY_REUSED, "refused by appointment_idempotency_uq");
            }
            throw e;
        }
    }

    private static CodedException notBookable(String reason, String message) {
        return CodedException.of(ErrorCode.DOCTOR_NOT_BOOKABLE, message, Map.of("reason", reason));
    }
}

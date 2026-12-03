package com.sehatii.scheduling.internal.application;

import com.sehatii.directory.PlatformSettings;
import com.sehatii.identity.AccountDirectory;
import com.sehatii.identity.GuestDetails;
import com.sehatii.identity.GuestSession;
import com.sehatii.identity.GuestSessions;
import com.sehatii.identity.OtpService;
import com.sehatii.identity.PatientProfileView;
import com.sehatii.identity.PatientProfiles;
import com.sehatii.practitioner.PracticeQuery;
import com.sehatii.practitioner.PracticeQuery.DoctorFacts;
import com.sehatii.practitioner.PracticeQuery.OfferingFacts;
import com.sehatii.practitioner.PracticeQuery.TypeFacts;
import com.sehatii.scheduling.AppointmentBooked;
import com.sehatii.scheduling.internal.domain.Appointment;
import com.sehatii.scheduling.internal.domain.AppointmentStatus;
import com.sehatii.scheduling.internal.domain.LinkTokens;
import com.sehatii.scheduling.internal.domain.OfferingType;
import com.sehatii.scheduling.internal.domain.Origin;
import com.sehatii.scheduling.internal.domain.SlotGrid;
import com.sehatii.scheduling.internal.domain.StatusChange;
import com.sehatii.scheduling.internal.persistence.AppointmentLinkStore;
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
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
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
 *
 * <p>Slice 7's D2 adds the guest's path, {@link #bookAsGuest} (SQ-02; migrations notes 1.3, section 4), on the same
 * lock, reads and rules. Slice 8's D2 reuses the lock, the rules, the insert and the manage link for the reschedule's
 * new appointment (AP-06, {@link RescheduleService}): {@link #lockDoctor}, {@link #bookable}, {@link #checkStart},
 * {@link #insertReplacement} and {@link #mintManageLink}. Those five are public because another bean calls them: a call
 * through this bean's class-based proxy reaches the target for a public method, which isn't guaranteed for a
 * package-visible one.
 */
@Service
public class BookingService {

    /** The advisory lock's first key: the booking lock's class (SQ-01, the spike's concurrency-lock scripts). */
    static final int BOOKING_LOCK_CLASS = 1;

    /** CV-12 for a guest: a replay is accepted within the proof's lifetime after the booking (CN4-04). */
    static final Duration GUEST_REPLAY_WINDOW = Duration.ofMinutes(10);

    /** Contract 1.1, {@code patientAddress}. */
    static final int MAX_ADDRESS = 200;

    private final AppointmentRepository appointments;
    private final OccupyingAppointments occupying;
    private final DoctorSnapshotStore snapshots;
    private final StatusHistoryStore history;
    private final AppointmentLinkStore links;
    private final PracticeQuery practice;
    private final PlatformSettings settings;
    private final AccountDirectory accounts;
    private final PatientProfiles profiles;
    private final OtpService otp;
    private final GuestSessions guestSessions;
    private final ApplicationEventPublisher events;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    BookingService(AppointmentRepository appointments, OccupyingAppointments occupying, DoctorSnapshotStore snapshots,
            StatusHistoryStore history, AppointmentLinkStore links, PracticeQuery practice, PlatformSettings settings,
            AccountDirectory accounts, PatientProfiles profiles, OtpService otp, GuestSessions guestSessions,
            ApplicationEventPublisher events, JdbcTemplate jdbc, Clock clock) {
        this.appointments = appointments;
        this.occupying = occupying;
        this.snapshots = snapshots;
        this.history = history;
        this.links = links;
        this.practice = practice;
        this.settings = settings;
        this.accounts = accounts;
        this.profiles = profiles;
        this.otp = otp;
        this.guestSessions = guestSessions;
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
        long doctorId = lockDoctorOf(request.offeringId());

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
        Integer price = price(b, type);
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

    /**
     * What EP-111 answers from (contract 1.1, {@code GuestBookingResult}): the appointment, whether this call was a
     * replay (200), the manage token minted by this call (a fresh one on a replay: the first is stored hashed and can't
     * be rebuilt, log 15.4), the email the guest profile holds (for {@code maskedEmail} and the channels), and IF-05's
     * session for the appointment, 30 minutes from now.
     */
    public record GuestBooked(long appointmentId, long doctorId, boolean replay, String manageToken, String email,
            GuestSession session) {
    }

    /**
     * EP-111: a guest books with the OTP proof (SQ-02; CV-11; CV-12; migrations notes 1.3, section 4), in one
     * transaction:
     * <ol>
     *   <li>the body's own fields (400, every problem at once), before the lock: the controller has already taken
     *       the rate limits (permissions 1.8: limits before validation);</li>
     *   <li>the doctor's lock, as {@link #bookAsPatient};</li>
     *   <li>the key: a guest's booking with the same normalized phone, offering, type and start, made less than the
     *       proof's 10 minutes ago, is replayed: a new manage token for it, 200. Any other holder: 409
     *       IDEMPOTENCY_KEY_REUSED. The proof isn't looked at: the first booking consumed it;</li>
     *   <li>a new key: IF-04's proof check (400 OTP_PROOF_INVALID); the reads and rules of {@link #bookAsPatient},
     *       plus the minimum level (403 MINIMUM_LEVEL_NOT_MET when it's REGISTERED, FR-BKG-08); BR-07 (409
     *       GUEST_ACTIVE_APPOINTMENT_EXISTS, checked first, then guaranteed by {@code appointment_guest_active_uq});
     *       IF-03's guest profile; the insert and its history row (actor GUEST); IF-04's consumption (one row, else
     *       OTP_PROOF_INVALID); the manage link; IF-05's session; EV-13. That's SQ-02's order in sequences 1.1.</li>
     * </ol>
     * Identity's calls join this transaction (sequences 1.1, SQ-02), so a refused booking leaves no profile and the
     * proof unconsumed (CV-11). The session is a signed token that nothing stores; a replay gets a new one too, since a
     * retry means the first answer and its cookie were lost.
     */
    @Transactional
    public GuestBooked bookAsGuest(GuestBooking request) {
        GuestDetails details = checkGuestFields(request);
        String phone = details.phoneE164();

        long doctorId = lockDoctorOf(request.offeringId());
        Instant now = clock.now();

        Optional<Appointment> earlier = appointments.findByIdempotencyKey(request.idempotencyKey());
        if (earlier.isPresent()) {
            Appointment a = earlier.get();
            if (a.sameGuestBooking(phone, request.offeringId(), request.consultationTypeId(), request.startAt(), now,
                    GUEST_REPLAY_WINDOW)) {
                String email = profiles.profiles(List.of(a.getPatientProfileId())).stream().findFirst()
                        .map(PatientProfileView::email).orElse(null);
                return new GuestBooked(a.getId(), a.getDoctorId(), true, mintManageLink(a.getId(), now), email,
                        session(a.getId(), now));
            }
            throw CodedException.of(ErrorCode.IDEMPOTENCY_KEY_REUSED, "the key belongs to another booking");
        }

        otp.checkProof(request.otpProof(), phone);

        Bookable b = bookable(doctorId, request.offeringId());
        if ("REGISTERED".equals(b.minimumLevel())) {
            throw CodedException.of(ErrorCode.MINIMUM_LEVEL_NOT_MET, "the doctor takes bookings from accounts only",
                    Map.of("requiredLevel", "REGISTERED"));
        }
        TypeFacts type = typeAndAddress(doctorId, b.offering(), request.consultationTypeId(),
                request.patientAddress());
        int duration = type != null ? type.durationMinutes() : b.offering().slotLengthMinutes();
        checkStart(doctorId, b, duration, request.startAt(), now);
        if (appointments.existsActiveGuest(phone, AppointmentStatus.GUEST_ACTIVE)) {
            throw CodedException.of(ErrorCode.GUEST_ACTIVE_APPOINTMENT_EXISTS,
                    "this phone already has an active guest appointment");
        }

        Instant at = now.truncatedTo(ChronoUnit.SECONDS);
        long profileId = profiles.createGuestProfile(details);
        Appointment candidate = Appointment.bookedByGuest(doctorId, request.offeringId(),
                OfferingType.valueOf(b.offering().type()), type == null ? null : type.typeId(),
                type == null ? null : type.name(), price(b, type), request.startAt(), duration,
                OfferingType.HOME.name().equals(b.offering().type()) ? request.patientAddress().strip() : null,
                profileId, phone, request.idempotencyKey(), at);
        long id = insert(candidate);
        history.append(StatusChange.bookedByGuest(id, now));
        otp.consumeProof(request.otpProof(), id);
        String token = mintManageLink(id, at);
        GuestSession session = session(id, now);
        events.publishEvent(new AppointmentBooked(id, doctorId, AppointmentBooked.ONLINE, null));
        return new GuestBooked(id, doctorId, false, token, details.email(), session);
    }

    /**
     * EP-111's own fields, as contract 1.1's {@code GuestBookingRequest} has them, and the guest's details through
     * identity's rules ({@link GuestDetails}). A proof that's present but not a token's shape is left to IF-04's
     * check, which answers OTP_PROOF_INVALID like any other unusable proof.
     */
    static GuestDetails checkGuestFields(GuestBooking request) {
        List<Problem.FieldProblem> problems = new ArrayList<>();
        if (request.offeringId() == null) {
            problems.add(InvalidFieldsException.field("offeringId", ErrorCode.REQUIRED));
        } else if (request.offeringId() < 1) {
            problems.add(InvalidFieldsException.field("offeringId", ErrorCode.OUT_OF_RANGE));
        }
        if (request.consultationTypeId() != null && request.consultationTypeId() < 1) {
            problems.add(InvalidFieldsException.field("consultationTypeId", ErrorCode.OUT_OF_RANGE));
        }
        if (request.startAt() == null) {
            problems.add(InvalidFieldsException.field("startAt", ErrorCode.REQUIRED));
        }
        if (request.patientAddress() != null && request.patientAddress().isEmpty()) {
            problems.add(InvalidFieldsException.field("patientAddress", ErrorCode.TOO_SHORT, Map.of("min", 1)));
        } else if (request.patientAddress() != null && request.patientAddress().length() > MAX_ADDRESS) {
            problems.add(InvalidFieldsException.field("patientAddress", ErrorCode.TOO_LONG,
                    Map.of("max", MAX_ADDRESS, "unit", "CHARACTERS")));
        }
        if (request.idempotencyKey() == null) {
            problems.add(InvalidFieldsException.field("idempotencyKey", ErrorCode.REQUIRED));
        }
        GuestDetails.Checked checked = GuestDetails.check(request.firstName(), request.familyName(), request.phone(),
                request.email(), request.language());
        problems.addAll(checked.problems());
        if (request.otpProof() == null || request.otpProof().isBlank()) {
            problems.add(InvalidFieldsException.field("otpProof", ErrorCode.REQUIRED));
        }
        if (!problems.isEmpty()) {
            throw new InvalidFieldsException(problems);
        }
        return checked.details();
    }

    /** The offering's doctor, read before the lock (an offering never changes doctors), then the lock (rule L-1). */
    private long lockDoctorOf(long offeringId) {
        long doctorId = practice.offering(offeringId).map(OfferingFacts::doctorId)
                .orElseThrow(() -> notBookable("NOT_LIVE", "no such offering"));
        lockDoctor(doctorId);
        return doctorId;
    }

    /**
     * The doctor's advisory lock, {@code pg_advisory_xact_lock(1, doctorId)}, held until the transaction ends (log 6.4;
     * rule L-1). It must be called inside the caller's transaction.
     */
    public void lockDoctor(long doctorId) {
        // JpaTransactionManager hands JdbcTemplate the transaction's own connection, so the lock and the JPA
        // statements run in one transaction, until commit.
        jdbc.query("select pg_advisory_xact_lock(?, ?)", (ResultSetExtractor<Void>) rs -> null, BOOKING_LOCK_CLASS,
                Math.toIntExact(doctorId));
    }

    /**
     * AP-06's new appointment (as AP-01), replacing {@code old}: the same doctor, offering, consultation type, patient
     * (the account's OWN profile, or the guest's profile and phone) and home address (BR-18), at {@code startAt}, with
     * the type's name and the price as in force now (BR-14), the reschedule's idempotency key and
     * {@code replaces_appointment_id}. The caller holds the doctor's lock, has cancelled the old row in this
     * transaction and has checked the start ({@link #checkStart}). Its id; the exclusion constraint and the key's
     * unique index answer as for a booking ({@link #insert}).
     */
    public long insertReplacement(Appointment old, Bookable b, TypeFacts type, int duration, Instant startAt, UUID key,
            Instant now) {
        Instant at = now.truncatedTo(ChronoUnit.SECONDS);
        OfferingType offeringType = OfferingType.valueOf(b.offering().type());
        Long typeId = type == null ? null : type.typeId();
        String typeName = type == null ? null : type.name();
        Appointment candidate = old.getOrigin() == Origin.GUEST
                ? Appointment.bookedByGuest(old.getDoctorId(), old.getOfferingId(), offeringType, typeId, typeName,
                        price(b, type), startAt, duration, old.getPatientAddress(), old.getPatientProfileId(),
                        old.getGuestPhone(), key, at)
                : Appointment.bookedOnline(old.getDoctorId(), old.getOfferingId(), offeringType, typeId, typeName,
                        price(b, type), startAt, duration, old.getPatientAddress(), old.getPatientProfileId(),
                        old.getPatientAccountId(), key, at);
        return insert(candidate.replacing(old.getId()));
    }

    /** IF-05: a session for the appointment, 30 minutes from now in whole seconds, as the token's exp carries it. */
    private GuestSession session(long appointmentId, Instant now) {
        return guestSessions.issue(Set.of(appointmentId),
                now.truncatedTo(ChronoUnit.SECONDS).plus(GuestSessions.LIFETIME));
    }

    /** A new MANAGE link for the appointment (S5-24: no expiry): the token, shown once; its hash, stored. */
    public String mintManageLink(long appointmentId, Instant now) {
        String token = LinkTokens.newToken();
        links.insertManage(appointmentId, LinkTokens.hashOf(token), now.truncatedTo(ChronoUnit.SECONDS));
        return token;
    }

    /** BR-14: the price is kept only when the doctor shows prices; the type's, else the offering's. */
    private static Integer price(Bookable b, TypeFacts type) {
        return "SHOWN".equals(b.doctor().priceVisibility())
                ? (type != null && type.price() != null ? type.price() : b.offering().price()) : null;
    }

    /** The doctor and the offering as read after the lock, once they're known to be bookable; the snapshot's level. */
    record Bookable(DoctorFacts doctor, OfferingFacts offering, String minimumLevel) {
    }

    /**
     * DOCTOR_NOT_BOOKABLE's reasons (error codes 1.7): no snapshot row yet (EV-09 never reached scheduling), an
     * inactive profile or offering: NOT_LIVE; the snapshot's suspended flag: SUSPENDED; an in-person offering of a
     * phone-only doctor: PHONE_ONLY. The minimum level never refuses a patient with an account in v1 (FR-BKG-08:
     * REGISTERED and GUEST both admit one; VERIFIED is ST6); a REGISTERED level refuses a guest ({@link #bookAsGuest}).
     */
    public Bookable bookable(long doctorId, long offeringId) {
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
        return new Bookable(doctor, offering, snapshot.minimumLevel());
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
    public void checkStart(long doctorId, Bookable b, int duration, Instant start, Instant now) {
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
            if (code.filter(ErrorCode.GUEST_ACTIVE_APPOINTMENT_EXISTS::equals).isPresent()) {
                throw CodedException.of(ErrorCode.GUEST_ACTIVE_APPOINTMENT_EXISTS,
                        "refused by appointment_guest_active_uq");
            }
            throw e;
        }
    }

    private static CodedException notBookable(String reason, String message) {
        return CodedException.of(ErrorCode.DOCTOR_NOT_BOOKABLE, message, Map.of("reason", reason));
    }
}

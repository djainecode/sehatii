package com.sehatii.scheduling.internal.application;

import com.sehatii.identity.GuestSession;
import com.sehatii.identity.GuestSessions;
import com.sehatii.practitioner.PracticeQuery;
import com.sehatii.practitioner.PracticeQuery.OfferingFacts;
import com.sehatii.practitioner.PracticeQuery.TypeFacts;
import com.sehatii.scheduling.AppointmentBooked;
import com.sehatii.scheduling.AppointmentCancelled;
import com.sehatii.scheduling.AppointmentRescheduled;
import com.sehatii.scheduling.internal.domain.Appointment;
import com.sehatii.scheduling.internal.domain.CancelRules;
import com.sehatii.scheduling.internal.domain.Origin;
import com.sehatii.scheduling.internal.domain.RescheduleRules;
import com.sehatii.scheduling.internal.domain.StatusChange;
import com.sehatii.scheduling.internal.persistence.AppointmentRepository;
import com.sehatii.scheduling.internal.persistence.StatusHistoryStore;
import com.sehatii.scheduling.internal.persistence.TransitionStore;
import com.sehatii.shared.Clock;
import com.sehatii.shared.CodedException;
import com.sehatii.shared.ErrorCode;
import com.sehatii.shared.NotFoundException;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The reschedule (AP-06, SQ-05; state diagrams 1.3, section 1; slice 8's D2) and its slot lists.
 * <ul>
 *   <li><b>EP-121</b>, the patient's own appointment (OWN-01, APPOINTMENT_MANAGE_OWN), and <b>EP-123</b>, the one the
 *       guest session covers (OWN-02), in one transaction:
 *       <ol>
 *         <li>whose appointment it is (404 otherwise), then the doctor's lock (rule L-1), then the row read again
 *             under the lock;</li>
 *         <li>the idempotency key (CV-12), before the status: after a reschedule commits, the old row is cancelled, so
 *             a retry has to find its new appointment first. The same caller, old appointment and start answer the
 *             same new appointment (for a guest, within the proof's 10 minutes, as EP-111's replay, with a fresh
 *             manage link and the session issued again); any other use of the key is 409 IDEMPOTENCY_KEY_REUSED;</li>
 *         <li>AP-05's guard, then the modification policy FREE ({@link RescheduleRules}: INVALID_STATE_TRANSITION,
 *             APPOINTMENT_STARTED, MODIFICATION_LOCKED);</li>
 *         <li>AP-01's rules for the new start on the same doctor, offering and consultation type (BR-18): the doctor is
 *             bookable, the start isn't the current one and is on the grid, after the lead time, its cells free;</li>
 *         <li>the old row first ({@link TransitionStore#cancelForPatientSide} with RESCHEDULED, the late flag and the
 *             window in force, BR-17), then the new row (as AP-01, with {@code replaces_appointment_id}), then the old
 *             row's {@code replaced_by_appointment_id} (BR-18: the old row must go first, or the exclusion constraint
 *             would refuse an overlapping new one); a history row for each; EV-13 with
 *             {@code replacesAppointmentId}, EV-14 with RESCHEDULED (notification skips both) and EV-15, which sends
 *             NT-05 and NT-06 after the commit.</li>
 *       </ol>
 *       Any refusal rolls the whole transaction back: the old appointment stays as it was.</li>
 *   <li><b>EP-106 to EP-109</b>, the slot lists for one of these appointments (S9-26 B; S4-13), through
 *       {@link SlotQueries}.</li>
 * </ul>
 * A guest's new session lists the old and the new appointment and keeps the current session's expiry (S5-04 A; S-3;
 * security summary 1.2), so a session never outlives 30 minutes from the code or the booking.
 */
@Service
public class RescheduleService {

    private final AppointmentRepository appointments;
    private final BookingService booking;
    private final SlotQueries slots;
    private final TransitionStore transitions;
    private final StatusHistoryStore history;
    private final PracticeQuery practice;
    private final GuestSessions guestSessions;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    /** The transaction's persistence context, to read the appointment again under the lock. */
    @PersistenceContext
    private EntityManager entities;

    RescheduleService(AppointmentRepository appointments, BookingService booking, SlotQueries slots,
            TransitionStore transitions, StatusHistoryStore history, PracticeQuery practice,
            GuestSessions guestSessions, ApplicationEventPublisher events, Clock clock) {
        this.appointments = appointments;
        this.booking = booking;
        this.slots = slots;
        this.transitions = transitions;
        this.history = history;
        this.practice = practice;
        this.guestSessions = guestSessions;
        this.events = events;
        this.clock = clock;
    }

    /** What EP-121 answers from: the new appointment, and whether this call was a retry of an earlier success. */
    public record Rescheduled(long appointmentId, boolean replay) {
    }

    /**
     * What EP-123 answers from: the new appointment, whether this call was a retry, the manage token minted by this
     * call for the new appointment (a fresh one on a retry, as EP-111's), and the guest session for the old and the new
     * appointment, with the current session's expiry.
     */
    public record GuestRescheduled(long appointmentId, boolean replay, String manageToken, GuestSession session) {
    }

    /** EP-121: AP-06 on one of the patient's appointments. */
    @Transactional
    @PreAuthorize("hasAuthority('APPOINTMENT_MANAGE_OWN')")
    public Rescheduled rescheduleForPatient(long accountId, long appointmentId, Instant startAt, UUID key) {
        Appointment old = ownedByPatient(accountId, appointmentId);
        booking.lockDoctor(old.getDoctorId());
        entities.refresh(old);
        Optional<Appointment> earlier = appointments.findByIdempotencyKey(key);
        if (earlier.isPresent()) {
            if (earlier.get().sameAccountReschedule(accountId, old.getId(), startAt)) {
                return new Rescheduled(earlier.get().getId(), true);
            }
            throw CodedException.of(ErrorCode.IDEMPOTENCY_KEY_REUSED, "the key belongs to another booking");
        }
        return new Rescheduled(reschedule(old, accountId, startAt, key), false);
    }

    /** EP-123: AP-06 on the appointment the guest session covers. */
    @Transactional
    public GuestRescheduled rescheduleForGuest(GuestSession session, long appointmentId, Instant startAt, UUID key) {
        Appointment old = coveredBy(session, appointmentId);
        booking.lockDoctor(old.getDoctorId());
        entities.refresh(old);
        Instant now = clock.now();
        Optional<Appointment> earlier = appointments.findByIdempotencyKey(key);
        if (earlier.isPresent()) {
            Appointment fresh = earlier.get();
            if (fresh.sameGuestReschedule(old.getGuestPhone(), old.getId(), startAt, now,
                    BookingService.GUEST_REPLAY_WINDOW)) {
                return new GuestRescheduled(fresh.getId(), true, booking.mintManageLink(fresh.getId(), now),
                        sessionFor(session, old.getId(), fresh.getId()));
            }
            throw CodedException.of(ErrorCode.IDEMPOTENCY_KEY_REUSED, "the key belongs to another booking");
        }
        long id = reschedule(old, null, startAt, key);
        return new GuestRescheduled(id, false, booking.mintManageLink(id, now), sessionFor(session, old.getId(), id));
    }

    /** EP-106: the free starts on one date to reschedule one of the patient's appointments to. */
    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('APPOINTMENT_MANAGE_OWN')")
    public SlotQueries.DaySlots slotsForPatient(long accountId, long appointmentId, LocalDate date) {
        return slots.rescheduleSlots(target(ownedByPatient(accountId, appointmentId)), date);
    }

    /** EP-107: the number of free starts per date to reschedule one of the patient's appointments to. */
    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('APPOINTMENT_MANAGE_OWN')")
    public SlotQueries.DayCounts availabilityForPatient(long accountId, long appointmentId, LocalDate from,
            LocalDate to) {
        return slots.rescheduleAvailability(target(ownedByPatient(accountId, appointmentId)), from, to);
    }

    /** EP-108: as EP-106, for the appointment the guest session covers. */
    @Transactional(readOnly = true)
    public SlotQueries.DaySlots slotsForGuest(GuestSession session, long appointmentId, LocalDate date) {
        return slots.rescheduleSlots(target(coveredBy(session, appointmentId)), date);
    }

    /** EP-109: as EP-107, for the appointment the guest session covers. */
    @Transactional(readOnly = true)
    public SlotQueries.DayCounts availabilityForGuest(GuestSession session, long appointmentId, LocalDate from,
            LocalDate to) {
        return slots.rescheduleAvailability(target(coveredBy(session, appointmentId)), from, to);
    }

    /**
     * AP-06 on the old appointment, read again under the doctor's lock: the guard, the reads after the lock, the start,
     * then the old row, the new row, the link between them, the history rows and the three events. {@code accountId}
     * null for a guest. The new appointment's id.
     */
    private long reschedule(Appointment old, Long accountId, Instant startAt, UUID key) {
        Instant now = clock.now();
        Optional<OfferingFacts> offering = practice.offering(old.getOfferingId());
        String policy = offering.map(OfferingFacts::modificationPolicy).orElse(null);
        refuseIfNotAllowed(old, policy, now);

        BookingService.Bookable b = booking.bookable(old.getDoctorId(), old.getOfferingId());
        TypeFacts type = null;
        int duration = b.offering().slotLengthMinutes();
        if (old.getConsultationTypeId() != null) {
            type = practice.consultationTypes(old.getDoctorId()).stream()
                    .filter(t -> t.typeId() == old.getConsultationTypeId()).findFirst()
                    .orElseThrow(() -> CodedException.of(ErrorCode.DOCTOR_NOT_BOOKABLE,
                            "the appointment's consultation type is no longer offered", Map.of("reason", "NOT_LIVE")));
            duration = type.durationMinutes();
        }
        if (startAt.equals(old.getStartAt())) {
            throw new SlotNotAvailableException("the start is the appointment's current one");
        }

        // 1. the old row (AP-05's write, reason RESCHEDULED), so its cells and, for a guest, BR-07's index are free
        int window = b.offering().cancellationWindowHours();
        boolean late = CancelRules.late(old.getStartAt(), window, now);
        if (!transitions.cancelForPatientSide(old.getId(), AppointmentCancelled.RESCHEDULED, late, window, now)) {
            entities.refresh(old);
            refuseIfNotAllowed(old, policy, now);
            throw new IllegalStateException("appointment " + old.getId()
                    + " allows AP-06 but the update touched nothing");
        }
        // 2. the new start against the grid, the lead time and the occupancy as they are now (the old row no longer
        //    occupies anything), then the new row (AP-01) and the link back from the old one
        booking.checkStart(old.getDoctorId(), b, duration, startAt, now);
        long id = booking.insertReplacement(old, b, type, duration, startAt, key, now);
        if (!transitions.markReplacedBy(old.getId(), id, now)) {
            throw new IllegalStateException("appointment " + old.getId() + " could not point to " + id);
        }
        history.append(StatusChange.rescheduledByPatientSide(old.getId(), accountId, late, window, now));
        history.append(accountId == null ? StatusChange.bookedByGuest(id, now)
                : StatusChange.bookedByPatient(id, accountId, now));
        String by = accountId == null ? AppointmentCancelled.GUEST : AppointmentCancelled.PATIENT;
        events.publishEvent(new AppointmentBooked(id, old.getDoctorId(), AppointmentBooked.ONLINE, old.getId()));
        events.publishEvent(new AppointmentCancelled(old.getId(), old.getDoctorId(), by,
                AppointmentCancelled.RESCHEDULED));
        events.publishEvent(new AppointmentRescheduled(old.getId(), id, by));
        return id;
    }

    /** IF-05: the guest's new session lists the old and the new appointment, with the current session's expiry. */
    private GuestSession sessionFor(GuestSession current, long oldId, long newId) {
        return guestSessions.issue(Set.of(oldId, newId), current.expiresAt());
    }

    private Appointment ownedByPatient(long accountId, long appointmentId) {
        return appointments.findById(appointmentId)
                .filter(x -> x.getOrigin() == Origin.ACCOUNT && x.getPatientAccountId() != null
                        && x.getPatientAccountId() == accountId)
                .orElseThrow(() -> new NotFoundException("no such appointment for this patient"));
    }

    private Appointment coveredBy(GuestSession session, long appointmentId) {
        if (!session.covers(appointmentId)) {
            throw new NotFoundException("the guest session doesn't cover this appointment");
        }
        return appointments.findById(appointmentId).orElseThrow(() -> new NotFoundException("no such appointment"));
    }

    private static SlotQueries.RescheduleTarget target(Appointment a) {
        return new SlotQueries.RescheduleTarget(a.getId(), a.getDoctorId(), a.getOfferingId(),
                a.getConsultationTypeId(), a.getDurationMinutes(), a.getStartAt());
    }

    private static void refuseIfNotAllowed(Appointment a, String policy, Instant now) {
        switch (RescheduleRules.forPatientSide(a.getStatus(), a.getStartAt(), policy, now)) {
            case NOT_CONFIRMED -> throw CodedException.of(ErrorCode.INVALID_STATE_TRANSITION,
                    "Appointment " + a.getId() + " is " + a.getStatus().name(),
                    Map.of("currentStatus", a.getStatus().name()));
            case STARTED -> throw CodedException.of(ErrorCode.APPOINTMENT_STARTED,
                    "Appointment " + a.getId() + " has started");
            case LOCKED -> throw CodedException.of(ErrorCode.MODIFICATION_LOCKED,
                    "The doctor's modification policy is LOCKED");
            case ALLOWED -> {
            }
        }
    }
}

package com.sehatii.scheduling.internal.application;

import com.sehatii.audit.Actor;
import com.sehatii.audit.AuditCodes;
import com.sehatii.audit.AuditLog;
import com.sehatii.identity.AccountDirectory;
import com.sehatii.identity.AccountView;
import com.sehatii.practitioner.PracticeQuery;
import com.sehatii.scheduling.AppointmentCancelled;
import com.sehatii.scheduling.internal.domain.Appointment;
import com.sehatii.scheduling.internal.domain.CancelRules;
import com.sehatii.scheduling.internal.domain.Origin;
import com.sehatii.scheduling.internal.domain.StatusChange;
import com.sehatii.scheduling.internal.persistence.AppointmentRepository;
import com.sehatii.scheduling.internal.persistence.StatusHistoryStore;
import com.sehatii.scheduling.internal.persistence.TransitionStore;
import com.sehatii.shared.Clock;
import com.sehatii.shared.CodedException;
import com.sehatii.shared.ErrorCode;
import com.sehatii.shared.InvalidFieldsException;
import com.sehatii.shared.NotFoundException;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The cancellations (state diagrams 1.3, section 1; SQ-04; slice 8's D1), each in one transaction: the guard, the
 * conditional update ({@link TransitionStore}, S5-37 A), the history row (BR-21), EV-14 for notification's NT-03 or
 * NT-04 after the commit, and for the doctor the audit row (FR-AUD-01).
 * <ul>
 *   <li><b>EP-120</b>, the patient's own appointment (OWN-01, APPOINTMENT_MANAGE_OWN), and <b>EP-122</b>, the one the
 *       guest session covers (OWN-02): AP-05, with the late flag and the offering's window read through IF-07 at that
 *       moment (module map 6.2; FR-CAN-06). EV-14's {@code by} is PATIENT or GUEST; the row's {@code cancelled_by} is
 *       PATIENT for both (log 9.2).</li>
 *   <li><b>EP-124</b>, one of the doctor's appointments (OWN-03, AGENDA_MANAGE: log 3's "add, move or cancel
 *       appointments for patients"): AP-07, with the trimmed reason (BR-38: shown on the patient's page, never in a
 *       message), never late; the audit row {@code APPOINTMENT_CANCELLED_BY_DOCTOR} carries the reason.</li>
 * </ul>
 * Another's appointment is 404; a status that isn't CONFIRMED is 409 INVALID_STATE_TRANSITION with
 * {@code currentStatus}; the patient's side from the start on is 409 APPOINTMENT_STARTED (BR-17). When the conditional
 * update touches nothing, another actor won since the read (T-3101): the row is read again and refused with what it is
 * now. The callers answer the appointment as it is after the commit, read in a transaction of its own.
 */
@Service
public class CancellationService {

    private final AppointmentRepository appointments;
    private final TransitionStore transitions;
    private final StatusHistoryStore history;
    private final PracticeQuery practice;
    private final AccountDirectory accounts;
    private final AuditLog audit;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    /** The transaction's persistence context, to read an appointment again after a conditional update lost. */
    @PersistenceContext
    private EntityManager entities;

    CancellationService(AppointmentRepository appointments, TransitionStore transitions, StatusHistoryStore history,
            PracticeQuery practice, AccountDirectory accounts, AuditLog audit, ApplicationEventPublisher events,
            Clock clock) {
        this.appointments = appointments;
        this.transitions = transitions;
        this.history = history;
        this.practice = practice;
        this.accounts = accounts;
        this.audit = audit;
        this.events = events;
        this.clock = clock;
    }

    /** EP-120: AP-05 on one of the patient's appointments. */
    @Transactional
    @PreAuthorize("hasAuthority('APPOINTMENT_MANAGE_OWN')")
    public void cancelForPatient(long accountId, long appointmentId) {
        Appointment a = appointments.findById(appointmentId)
                .filter(x -> x.getOrigin() == Origin.ACCOUNT && x.getPatientAccountId() != null
                        && x.getPatientAccountId() == accountId)
                .orElseThrow(() -> new NotFoundException("no such appointment for this patient"));
        cancelForPatientSide(a, accountId);
    }

    /** EP-122: AP-05 on the appointment the guest session covers. */
    @Transactional
    public void cancelForGuest(Set<Long> sessionAppointmentIds, long appointmentId) {
        if (!sessionAppointmentIds.contains(appointmentId)) {
            throw new NotFoundException("the guest session doesn't cover this appointment");
        }
        Appointment a = appointments.findById(appointmentId)
                .orElseThrow(() -> new NotFoundException("no such appointment"));
        cancelForPatientSide(a, null);
    }

    /**
     * EP-124: AP-07 on one of the doctor's appointments. The reason first (VALIDATION_FAILED: REQUIRED when missing or
     * empty after trimming, TOO_LONG past 300 characters), then the ownership, then the status.
     */
    @Transactional
    @PreAuthorize("hasAuthority('AGENDA_MANAGE')")
    public void cancelForDoctor(long accountId, long appointmentId, String reason, String ip) {
        String trimmed = checkedReason(reason);
        long doctorId = practice.doctorIdOfAccount(accountId)
                .orElseThrow(() -> CodedException.of(ErrorCode.FORBIDDEN, "no doctor profile for this account"));
        Appointment a = appointments.findById(appointmentId).filter(x -> x.getDoctorId() == doctorId)
                .orElseThrow(() -> new NotFoundException("no such appointment for this doctor"));
        if (!CancelRules.doctorMayCancel(a.getStatus())) {
            throw notConfirmed(a);
        }
        Instant now = clock.now();
        if (!transitions.cancelForDoctorSide(a.getId(), AppointmentCancelled.DOCTOR, trimmed, now)) {
            entities.refresh(a);
            throw notConfirmed(a);
        }
        history.append(StatusChange.cancelledByDoctor(a.getId(), accountId, trimmed, now));
        String email = accounts.accounts(List.of(accountId)).stream().findFirst().map(AccountView::email)
                .orElse(null);
        audit.record(Actor.account(accountId, email, "DOCTOR"), AuditCodes.APPOINTMENT_CANCELLED_BY_DOCTOR,
                AuditCodes.APPOINTMENT, String.valueOf(a.getId()),
                "Appointment " + a.getId() + " cancelled by the doctor. Reason: " + trimmed, ip);
        events.publishEvent(new AppointmentCancelled(a.getId(), doctorId, AppointmentCancelled.DOCTOR,
                AppointmentCancelled.WRITTEN));
    }

    /** AP-05 on a loaded appointment; {@code accountId} null for a guest. */
    private void cancelForPatientSide(Appointment a, Long accountId) {
        Instant now = clock.now();
        refuseIfNotAllowed(a, now);
        int window = practice.offering(a.getOfferingId())
                .orElseThrow(() -> new IllegalStateException("no offering " + a.getOfferingId()))
                .cancellationWindowHours();
        boolean late = CancelRules.late(a.getStartAt(), window, now);
        if (!transitions.cancelForPatientSide(a.getId(), AppointmentCancelled.NONE, late, window, now)) {
            entities.refresh(a);
            refuseIfNotAllowed(a, now);
            throw new IllegalStateException("appointment " + a.getId()
                    + " allows AP-05 but the update touched nothing");
        }
        history.append(StatusChange.cancelledByPatientSide(a.getId(), accountId, late, window, now));
        events.publishEvent(new AppointmentCancelled(a.getId(), a.getDoctorId(),
                accountId == null ? AppointmentCancelled.GUEST : AppointmentCancelled.PATIENT,
                AppointmentCancelled.NONE));
    }

    private static void refuseIfNotAllowed(Appointment a, Instant now) {
        switch (CancelRules.forPatientSide(a.getStatus(), a.getStartAt(), now)) {
            case NOT_CONFIRMED -> throw notConfirmed(a);
            case STARTED -> throw CodedException.of(ErrorCode.APPOINTMENT_STARTED,
                    "Appointment " + a.getId() + " has started");
            case ALLOWED -> {
            }
        }
    }

    private static CodedException notConfirmed(Appointment a) {
        return CodedException.of(ErrorCode.INVALID_STATE_TRANSITION,
                "Appointment " + a.getId() + " is " + a.getStatus().name(),
                Map.of("currentStatus", a.getStatus().name()));
    }

    private static String checkedReason(String reason) {
        String trimmed = CancelRules.trimmedReason(reason);
        if (trimmed == null) {
            throw new InvalidFieldsException(List.of(InvalidFieldsException.field("reason", ErrorCode.REQUIRED)));
        }
        if (trimmed.length() > CancelRules.MAX_REASON) {
            throw new InvalidFieldsException(List.of(InvalidFieldsException.field("reason", ErrorCode.TOO_LONG,
                    Map.of("max", CancelRules.MAX_REASON, "unit", "CHARACTERS"))));
        }
        return trimmed;
    }
}

package com.sehatii.scheduling.internal.application;

import com.sehatii.practitioner.PracticeQuery;
import com.sehatii.scheduling.AppointmentCompleted;
import com.sehatii.scheduling.NoShowRecorded;
import com.sehatii.scheduling.internal.domain.Appointment;
import com.sehatii.scheduling.internal.domain.MarkRules;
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
import java.util.Map;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The doctor's two marks (state diagrams 1.3, section 1; slice 8's D3), each in one transaction: the ownership, the
 * guard ({@link MarkRules}), the conditional update ({@link TransitionStore}, S5-37 A), the history row with the doctor
 * as actor (BR-21), and the event, which has no consumer in v1.
 * <ul>
 *   <li><b>EP-126</b>, mark attended: AP-02, to COMPLETED with {@code completed_at}, then EV-16.</li>
 *   <li><b>EP-127</b>, mark no-show: AP-04, to NO_SHOW with {@code no_show_at}, then EV-17. No notice to the patient
 *       in v1.</li>
 * </ul>
 * Both check APPOINTMENT_MARK (log 3's "mark attended or no-show" line). Another doctor's appointment is 404 (OWN-03);
 * a status or a time the guard refuses is 409 INVALID_STATE_TRANSITION with {@code currentStatus}. When the
 * conditional update touches nothing, another actor won since the read (JB-03, a cancel, the other mark): the row is
 * read again and refused with what it is now. Neither mark is in log 11.3's audit list. The caller answers the
 * appointment as it is after the commit, read in a transaction of its own.
 */
@Service
public class MarkService {

    private final AppointmentRepository appointments;
    private final TransitionStore transitions;
    private final StatusHistoryStore history;
    private final PracticeQuery practice;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    /** The transaction's persistence context, to read an appointment again after a conditional update lost. */
    @PersistenceContext
    private EntityManager entities;

    MarkService(AppointmentRepository appointments, TransitionStore transitions, StatusHistoryStore history,
            PracticeQuery practice, ApplicationEventPublisher events, Clock clock) {
        this.appointments = appointments;
        this.transitions = transitions;
        this.history = history;
        this.practice = practice;
        this.events = events;
        this.clock = clock;
    }

    /** EP-126: AP-02 on one of the doctor's appointments. */
    @Transactional
    @PreAuthorize("hasAuthority('APPOINTMENT_MARK')")
    public void markAttended(long accountId, long appointmentId) {
        Appointment a = doctorsAppointment(accountId, appointmentId);
        Instant now = clock.now();
        if (!MarkRules.mayMarkAttended(a.getStatus(), a.getStartAt(), now)) {
            throw refused(a);
        }
        if (!transitions.markAttended(a.getId(), now)) {
            entities.refresh(a);
            throw refused(a);
        }
        history.append(StatusChange.attendedByDoctor(a.getId(), accountId, now));
        events.publishEvent(new AppointmentCompleted(a.getId()));
    }

    /** EP-127: AP-04 on one of the doctor's appointments. */
    @Transactional
    @PreAuthorize("hasAuthority('APPOINTMENT_MARK')")
    public void markNoShow(long accountId, long appointmentId) {
        Appointment a = doctorsAppointment(accountId, appointmentId);
        Instant now = clock.now();
        if (!MarkRules.mayMarkNoShow(a.getStatus(), a.getStartAt(), a.getEndAt(), now)) {
            throw refused(a);
        }
        if (!transitions.markNoShow(a.getId(), now)) {
            entities.refresh(a);
            throw refused(a);
        }
        history.append(StatusChange.noShowByDoctor(a.getId(), accountId, now));
        events.publishEvent(new NoShowRecorded(a.getId()));
    }

    private Appointment doctorsAppointment(long accountId, long appointmentId) {
        long doctorId = practice.doctorIdOfAccount(accountId)
                .orElseThrow(() -> CodedException.of(ErrorCode.FORBIDDEN, "no doctor profile for this account"));
        return appointments.findById(appointmentId).filter(x -> x.getDoctorId() == doctorId)
                .orElseThrow(() -> new NotFoundException("no such appointment for this doctor"));
    }

    private static CodedException refused(Appointment a) {
        return CodedException.of(ErrorCode.INVALID_STATE_TRANSITION,
                "Appointment " + a.getId() + " is " + a.getStatus().name(),
                Map.of("currentStatus", a.getStatus().name()));
    }
}

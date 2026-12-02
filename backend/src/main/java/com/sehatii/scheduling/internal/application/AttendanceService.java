package com.sehatii.scheduling.internal.application;

import com.sehatii.directory.ReferenceData;
import com.sehatii.directory.ReferenceKind;
import com.sehatii.practitioner.PracticeQuery;
import com.sehatii.practitioner.PracticeQuery.CardOffering;
import com.sehatii.practitioner.PracticeQuery.DoctorCard;
import com.sehatii.practitioner.PracticeQuery.OfferingFacts;
import com.sehatii.scheduling.internal.domain.Appointment;
import com.sehatii.scheduling.internal.domain.Attendance;
import com.sehatii.scheduling.internal.domain.LinkTokens;
import com.sehatii.scheduling.internal.domain.Origin;
import com.sehatii.scheduling.internal.persistence.AppointmentLinkStore;
import com.sehatii.scheduling.internal.persistence.AppointmentRepository;
import com.sehatii.scheduling.internal.persistence.AttendanceStore;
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
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * AP-10, confirm attendance (state diagrams 1.3; FR-BKG-11, FR-NTF-09; slice 9's D3), from its three doors, and the
 * attendance link's inspect:
 * <ul>
 *   <li><b>EP-135 and EP-136</b>, the token alone (OWN-08; no login, no OTP): its ATTENDANCE link must exist, not be
 *       revoked and not have expired (it expires at the start), and its appointment must allow AP-10, otherwise 404
 *       LINK_INVALID with {@code params.kind} (null for a token that matches nothing, the link's kind otherwise,
 *       as on EP-019). EP-135 changes nothing (S4-57). The link is reusable until it expires: a repeat is a
 *       success.</li>
 *   <li><b>EP-137</b>, the patient's own appointment (OWN-01), and <b>EP-138</b>, the appointment the guest session
 *       covers (OWN-02): anything else is 404; an appointment that isn't CONFIRMED or has started is 409
 *       INVALID_STATE_TRANSITION with {@code currentStatus}; a repeat is 200 and changes nothing (S4-19).</li>
 * </ul>
 * The write is {@link AttendanceStore#confirm}, a conditional update; when it touches nothing (something changed the
 * row since it was read), the row is read again and decided again. No history row and no event (AP-10).
 */
@Service
public class AttendanceService {

    /** What EP-135 answers besides the kind (contract 1.1, {@code AttendanceLinkInfo}). */
    public record LinkInfo(boolean alreadyConfirmed) {
    }

    /**
     * What EP-136 answers (contract 1.1, {@code AttendanceResult}): the doctor's name, the start, the offering's type,
     * its place line ({@code StructuredLabel}), and the appointment's id for a registered patient's booking, null
     * otherwise (W-95: the page never shows anything about another appointment or account).
     */
    public record LinkResult(String doctorName, Instant startAt, String offeringType, String placeKind,
            String placeLabel, Long appointmentId) {
    }

    private final AppointmentLinkStore links;
    private final AppointmentRepository appointments;
    private final AttendanceStore attendance;
    private final AppointmentViews views;
    private final PracticeQuery practice;
    private final ReferenceData reference;
    private final Clock clock;

    /** The transaction's persistence context, to read an appointment again after AP-10's SQL update. */
    @PersistenceContext
    private EntityManager entities;

    AttendanceService(AppointmentLinkStore links, AppointmentRepository appointments, AttendanceStore attendance,
            AppointmentViews views, PracticeQuery practice, ReferenceData reference, Clock clock) {
        this.links = links;
        this.appointments = appointments;
        this.attendance = attendance;
        this.views = views;
        this.practice = practice;
        this.reference = reference;
        this.clock = clock;
    }

    /** EP-135: whether the link's appointment is already confirmed; consumes nothing. */
    @Transactional(readOnly = true)
    public LinkInfo inspect(String token) {
        Appointment a = fromLink(token, clock.now());
        return new LinkInfo(a.getAttendanceConfirmedAt() != null);
    }

    /** EP-136: AP-10 by the link's token; a repeat succeeds and changes nothing. */
    @Transactional
    public LinkResult confirmFromLink(String token, String language) {
        Instant now = clock.now();
        Appointment a = fromLink(token, now);
        if (confirm(a, now) == Attendance.Outcome.NOT_ALLOWED) {
            throw ManageGateService.linkInvalid("ATTENDANCE");
        }
        return result(a, language);
    }

    /** EP-137: AP-10 on one of the patient's appointments; the appointment as it is after it. */
    @Transactional
    @PreAuthorize("hasAuthority('APPOINTMENT_MANAGE_OWN')")
    public AppointmentView confirmForPatient(long accountId, long appointmentId, String language) {
        Appointment a = appointments.findById(appointmentId)
                .filter(x -> x.getOrigin() == Origin.ACCOUNT && x.getPatientAccountId() != null
                        && x.getPatientAccountId() == accountId)
                .orElseThrow(() -> new NotFoundException("no such appointment for this patient"));
        return confirmOrRefuse(a, language);
    }

    /** EP-138: AP-10 on the appointment the guest session covers; the appointment as it is after it. */
    @Transactional
    public AppointmentView confirmForGuest(Set<Long> sessionAppointmentIds, long appointmentId, String language) {
        if (!sessionAppointmentIds.contains(appointmentId)) {
            throw new NotFoundException("the guest session doesn't cover this appointment");
        }
        Appointment a = appointments.findById(appointmentId)
                .orElseThrow(() -> new NotFoundException("no such appointment"));
        return confirmOrRefuse(a, language);
    }

    private AppointmentView confirmOrRefuse(Appointment a, String language) {
        if (confirm(a, clock.now()) == Attendance.Outcome.NOT_ALLOWED) {
            throw CodedException.of(ErrorCode.INVALID_STATE_TRANSITION,
                    "attendance can be confirmed only on a confirmed appointment before its start",
                    Map.of("currentStatus", a.getStatus().name()));
        }
        return views.view(a, language);
    }

    /**
     * AP-10 on a loaded appointment: decided, written if it's a first confirmation, and the entity read again after
     * the write so what follows sees the timestamp. When the conditional update touched nothing, the row changed since
     * it was read: it's read again and decided again (a repeat, or now not allowed).
     */
    private Attendance.Outcome confirm(Appointment a, Instant now) {
        Attendance.Outcome outcome = Attendance.decide(a.getStatus(), a.getStartAt(), a.getAttendanceConfirmedAt(),
                now);
        if (outcome != Attendance.Outcome.CONFIRM) {
            return outcome;
        }
        boolean written = attendance.confirm(a.getId(), now);
        entities.refresh(a);
        return written ? Attendance.Outcome.CONFIRM
                : Attendance.decide(a.getStatus(), a.getStartAt(), a.getAttendanceConfirmedAt(), now);
    }

    /** The appointment of a live ATTENDANCE link that allows AP-10 now, or LINK_INVALID (OWN-08). */
    private Appointment fromLink(String token, Instant now) {
        if (token == null || token.isBlank()) {
            throw new InvalidFieldsException(List.of(InvalidFieldsException.field("token", ErrorCode.REQUIRED)));
        }
        AppointmentLinkStore.Link link = links.findByHash(LinkTokens.hashOf(token))
                .orElseThrow(() -> ManageGateService.linkInvalid(null));
        if (!"ATTENDANCE".equals(link.kind())) {
            throw ManageGateService.linkInvalid(link.kind());
        }
        if (link.revokedAt() != null || link.expiresAt() == null || !now.isBefore(link.expiresAt())) {
            throw ManageGateService.linkInvalid("ATTENDANCE");
        }
        Appointment a = appointments.findById(link.appointmentId())
                .orElseThrow(() -> ManageGateService.linkInvalid("ATTENDANCE"));
        if (Attendance.decide(a.getStatus(), a.getStartAt(), a.getAttendanceConfirmedAt(), now)
                == Attendance.Outcome.NOT_ALLOWED) {
            throw ManageGateService.linkInvalid("ATTENDANCE");
        }
        return a;
    }

    /**
     * EP-136's answer. The place line follows the patient's list (contract 1.1, {@code StructuredLabel}): COMMUNE with
     * the commune's label for a cabinet or a clinic, VIDEO with no label, HOME_AREA with the wilaya of the home
     * offering's first coverage area.
     */
    private LinkResult result(Appointment a, String language) {
        DoctorCard card = practice.doctorCards(List.of(a.getDoctorId())).stream().findFirst()
                .orElseThrow(() -> new IllegalStateException("no doctor " + a.getDoctorId()));
        String name = ((card.firstName() == null ? "" : card.firstName().strip()) + " "
                + (card.familyName() == null ? "" : card.familyName().strip())).strip();
        String kind;
        String label = null;
        switch (a.getOfferingType()) {
            case CABINET, CLINIC -> {
                kind = "COMMUNE";
                OfferingFacts offering = practice.offering(a.getOfferingId()).orElse(null);
                String commune = offering == null ? null : offering.communeCode();
                if (commune != null) {
                    label = reference.labels(ReferenceKind.COMMUNE, List.of(commune), language)
                            .getOrDefault(commune, commune);
                }
            }
            case HOME -> {
                kind = "HOME_AREA";
                String wilaya = card.offerings().stream().filter(o -> o.offeringId() == a.getOfferingId())
                        .map(CardOffering::coverage).filter(c -> !c.isEmpty()).map(c -> c.getFirst().wilayaCode())
                        .findFirst().orElse(null);
                if (wilaya != null) {
                    label = reference.labels(ReferenceKind.WILAYA, List.of(wilaya), language)
                            .getOrDefault(wilaya, wilaya);
                }
            }
            default -> kind = "VIDEO";
        }
        Long appointmentId = a.getOrigin() == Origin.ACCOUNT ? a.getId() : null;
        return new LinkResult(name, a.getStartAt(), a.getOfferingType().name(), kind, label, appointmentId);
    }
}

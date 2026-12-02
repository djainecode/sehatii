package com.sehatii.scheduling.internal.web;

import com.sehatii.identity.GuestRequests;
import com.sehatii.identity.GuestSession;
import com.sehatii.scheduling.internal.application.AppointmentView;
import com.sehatii.scheduling.internal.application.AttendanceService;
import com.sehatii.shared.Caller;
import com.sehatii.shared.RequestLanguage;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.constraints.Min;
import java.time.Instant;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Confirm attendance (AP-10; contract 1.1; slice 9's D3), from the reminder's link and from the appointment's page:
 * <ul>
 *   <li>EP-135 {@code POST /links/attendance/inspect} and EP-136 {@code POST /links/confirm-attendance} (SHR-09): open
 *       to anyone, a logged-in user included; the token in the body is the only authorization (OWN-08, CV-15). PM-P4:
 *       scheduling inspects its own token, as identity inspects the account links (EP-009).</li>
 *   <li>EP-137 (PAT-03): {@code /patient/**} is PATIENT only, and the service checks APPOINTMENT_MANAGE_OWN and the
 *       ownership (OWN-01).</li>
 *   <li>EP-138 (GST-02): the guest session, as EP-114 (permissions 1.8, check 3: no session, or an expired one, is 401
 *       GUEST_SESSION_EXPIRED; an account session doesn't count), then OWN-02.</li>
 * </ul>
 * All four answer 200, a repeat included; CSRF is checked first, as on every POST.
 */
@RestController
class AttendanceController {

    /** EP-135's answer (contract 1.1, {@code AttendanceLinkInfo}). */
    record AttendanceLinkInfo(String kind, boolean alreadyConfirmed) {
    }

    /** The place line (contract 1.1, {@code StructuredLabel}): COMMUNE, VIDEO (no label) or HOME_AREA. */
    record StructuredLabel(String kind, String label) {
    }

    /** EP-136's answer (contract 1.1, {@code AttendanceResult}); {@code appointmentId} is null for a guest. */
    record AttendanceResult(String doctorName, Instant startAt, String offeringType, StructuredLabel placeLine,
            Long appointmentId) {
    }

    private final AttendanceService attendance;
    private final GuestRequests guestRequests;

    AttendanceController(AttendanceService attendance, GuestRequests guestRequests) {
        this.attendance = attendance;
        this.guestRequests = guestRequests;
    }

    /** EP-135: the link's kind and whether attendance is already confirmed; consumes nothing (S4-57). */
    @PostMapping("/api/v1/links/attendance/inspect")
    AttendanceLinkInfo inspectAttendanceLink(@RequestBody TokenRequest body) {
        return new AttendanceLinkInfo("ATTENDANCE", attendance.inspect(body.token()).alreadyConfirmed());
    }

    /** EP-136: confirms by the token alone (FR-NTF-09); the place line's label in the request's language. */
    @PostMapping("/api/v1/links/confirm-attendance")
    AttendanceResult confirmAttendanceFromLink(@RequestBody TokenRequest body, HttpServletRequest request) {
        String language = RequestLanguage.of(request.getHeader(HttpHeaders.ACCEPT_LANGUAGE));
        AttendanceService.LinkResult r = attendance.confirmFromLink(body.token(), language);
        return new AttendanceResult(r.doctorName(), r.startAt(), r.offeringType(),
                new StructuredLabel(r.placeKind(), r.placeLabel()), r.appointmentId());
    }

    /** EP-137: confirms one of the caller's appointments; the appointment, as EP-113 shows it. */
    @PostMapping("/api/v1/patient/appointments/{appointmentId}/confirm-attendance")
    AppointmentView confirmMyAttendance(@PathVariable("appointmentId") @Min(1) Long appointmentId,
            HttpServletRequest request) {
        Caller caller = Caller.require();
        String language = RequestLanguage.of(request.getHeader(HttpHeaders.ACCEPT_LANGUAGE));
        return attendance.confirmForPatient(caller.accountId(), appointmentId, language);
    }

    /** EP-138: confirms the appointment the guest session covers; the appointment, as EP-114 shows it. */
    @PostMapping("/api/v1/guest/appointments/{appointmentId}/confirm-attendance")
    AppointmentView confirmGuestAttendance(@PathVariable("appointmentId") @Min(1) Long appointmentId,
            HttpServletRequest request) {
        GuestSession session = guestRequests.requireSession(request);
        String language = RequestLanguage.of(request.getHeader(HttpHeaders.ACCEPT_LANGUAGE));
        return attendance.confirmForGuest(session.appointmentIds(), appointmentId, language);
    }
}

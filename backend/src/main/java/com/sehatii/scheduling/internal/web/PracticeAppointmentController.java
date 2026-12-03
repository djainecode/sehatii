package com.sehatii.scheduling.internal.web;

import com.sehatii.scheduling.internal.application.Agenda;
import com.sehatii.scheduling.internal.application.AppointmentReads;
import com.sehatii.scheduling.internal.application.CancellationService;
import com.sehatii.scheduling.internal.application.MarkService;
import com.sehatii.scheduling.internal.application.PracticeAppointment;
import com.sehatii.shared.Caller;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.constraints.Min;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The doctor's agenda (contract 1.1, tag Practice; DOC-02): slice 7's D3, EP-115 and EP-116. {@code /practice/**} is
 * DOCTOR only, the reads check AGENDA_VIEW, and every id belongs to the caller's doctor (OWN-03: 404 otherwise). Slice
 * 8's D1: the cancel with a reason (EP-124, AP-07), which checks AGENDA_MANAGE. D3: marking attended (EP-126, AP-02)
 * and no-show (EP-127, AP-04), which check APPOINTMENT_MARK. The move is the depth (S9-35 A).
 */
@RestController
class PracticeAppointmentController {

    /**
     * EP-124's body (contract 1.1, {@code DoctorCancelRequest}). No Bean Validation: the service trims the reason first
     * (BR-38), then checks it (REQUIRED, TOO_LONG).
     */
    record DoctorCancelRequest(String reason) {
    }

    private final AppointmentReads reads;
    private final CancellationService cancellations;
    private final MarkService marks;

    PracticeAppointmentController(AppointmentReads reads, CancellationService cancellations, MarkService marks) {
        this.reads = reads;
        this.cancellations = cancellations;
        this.marks = marks;
    }

    /**
     * EP-115: from {@code from} to {@code to}, both included, at most 7 days (S4-34; OUT_OF_RANGE on {@code to}
     * otherwise); cancelled appointments only with {@code includeCancelled} (W-50).
     */
    @GetMapping("/api/v1/practice/agenda")
    Agenda getAgenda(
            @Parameter(schema = @Schema(ref = "#/components/schemas/LocalDate"))
            @RequestParam(name = "from") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @Parameter(schema = @Schema(ref = "#/components/schemas/LocalDate"))
            @RequestParam(name = "to") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(name = "includeCancelled", required = false, defaultValue = "false")
            boolean includeCancelled) {
        Caller caller = Caller.require();
        AppointmentReads.checkParameters(null, null, from, to);
        return reads.agenda(caller.accountId(), from, to, includeCancelled);
    }

    /** EP-116: one of the doctor's appointments, exactly the FR-AGD-07 fields; another doctor's answers 404. */
    @GetMapping("/api/v1/practice/appointments/{appointmentId}")
    PracticeAppointment getPracticeAppointment(@PathVariable("appointmentId") @Min(1) Long appointmentId) {
        Caller caller = Caller.require();
        return reads.forDoctor(caller.accountId(), appointmentId);
    }

    /**
     * EP-124: cancels one of the doctor's appointments with a reason (AP-07), before or after the start until it's
     * marked (BR-T2), never late; the {@code PracticeAppointment} after the commit, as EP-116 shows it.
     */
    @PostMapping("/api/v1/practice/appointments/{appointmentId}/cancel")
    PracticeAppointment cancelPracticeAppointment(@PathVariable("appointmentId") @Min(1) Long appointmentId,
            @RequestBody DoctorCancelRequest body, HttpServletRequest request) {
        Caller caller = Caller.require();
        cancellations.cancelForDoctor(caller.accountId(), appointmentId, body.reason(), request.getRemoteAddr());
        return reads.forDoctor(caller.accountId(), appointmentId);
    }

    /**
     * EP-126: marks one of the doctor's appointments attended (AP-02), from the start on until JB-03 has completed it;
     * the {@code PracticeAppointment} after the commit, COMPLETED.
     */
    @PostMapping("/api/v1/practice/appointments/{appointmentId}/mark-attended")
    PracticeAppointment markAttended(@PathVariable("appointmentId") @Min(1) Long appointmentId) {
        Caller caller = Caller.require();
        marks.markAttended(caller.accountId(), appointmentId);
        return reads.forDoctor(caller.accountId(), appointmentId);
    }

    /**
     * EP-127: marks one of the doctor's appointments as a no-show (AP-04), from the start until 24 hours after the end
     * (BR-20); the {@code PracticeAppointment} after the commit, NO_SHOW.
     */
    @PostMapping("/api/v1/practice/appointments/{appointmentId}/mark-no-show")
    PracticeAppointment markNoShow(@PathVariable("appointmentId") @Min(1) Long appointmentId) {
        Caller caller = Caller.require();
        marks.markNoShow(caller.accountId(), appointmentId);
        return reads.forDoctor(caller.accountId(), appointmentId);
    }
}

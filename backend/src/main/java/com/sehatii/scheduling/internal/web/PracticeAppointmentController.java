package com.sehatii.scheduling.internal.web;

import com.sehatii.scheduling.internal.application.Agenda;
import com.sehatii.scheduling.internal.application.AppointmentReads;
import com.sehatii.scheduling.internal.application.PracticeAppointment;
import com.sehatii.shared.Caller;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The doctor's agenda (contract 1.1, tag Practice; DOC-02): slice 7's D3, EP-115 and EP-116. {@code /practice/**} is
 * DOCTOR only, the reads check AGENDA_VIEW, and every id belongs to the caller's doctor (OWN-03: 404 otherwise). The
 * actions on DOC-02 (mark attended, no-show, cancel, move) come with slices 9 and 8.
 */
@RestController
class PracticeAppointmentController {

    private final AppointmentReads reads;

    PracticeAppointmentController(AppointmentReads reads) {
        this.reads = reads;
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
}

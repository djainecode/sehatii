package com.sehatii.scheduling.internal.web;

import com.sehatii.scheduling.internal.application.AppointmentPage;
import com.sehatii.scheduling.internal.application.AppointmentReads;
import com.sehatii.scheduling.internal.application.AppointmentView;
import com.sehatii.scheduling.internal.application.AppointmentViews;
import com.sehatii.scheduling.internal.application.BookingService;
import com.sehatii.scheduling.internal.application.CancellationService;
import com.sehatii.scheduling.internal.application.PatientBooking;
import com.sehatii.scheduling.internal.application.RescheduleService;
import com.sehatii.shared.Caller;
import com.sehatii.shared.RequestLanguage;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The patient's appointments (contract 1.1, tag Appointments). Slice 7's D1: EP-110, booking for oneself (PAT-01,
 * SQ-01, AP-01); D3: the upcoming list and one appointment (EP-112, EP-113; PAT-02, PAT-03). Slice 8's D1: the cancel
 * (EP-120; PAT-03, SQ-04, AP-05). Slice 8's D2: the reschedule (EP-121; SHR-10, SQ-05, AP-06) and its slot lists
 * (EP-106, EP-107; S9-26 B). {@code /patient/**} is PATIENT only; the engine checks APPOINTMENT_BOOK, the reads, the
 * cancel, the reschedule and its lists APPOINTMENT_MANAGE_OWN (permissions 1.8).
 */
@RestController
class PatientAppointmentController {

    /** EP-110's body (contract 1.1, {@code PatientBookingRequest}). */
    record PatientBookingRequest(
            @NotNull @Min(1) Long offeringId,
            @Min(1) Long consultationTypeId,
            @NotNull Instant startAt,
            @Size(min = 1, max = 200) String patientAddress,
            @NotNull UUID idempotencyKey) {
    }

    /** EP-110's answer (contract 1.1, {@code BookingResult}). */
    record BookingResult(AppointmentView appointment, List<String> channelsUsed) {
    }

    /** EP-121's and EP-123's body (contract 1.1, {@code RescheduleRequest}). */
    record RescheduleRequest(@NotNull Instant startAt, @NotNull UUID idempotencyKey) {
    }

    /** EP-121's answer (contract 1.1, {@code RescheduleResult}). */
    record RescheduleResult(AppointmentView appointment, long previousAppointmentId) {
    }

    private final BookingService booking;
    private final AppointmentViews views;
    private final AppointmentReads reads;
    private final CancellationService cancellations;
    private final RescheduleService reschedules;

    PatientAppointmentController(BookingService booking, AppointmentViews views, AppointmentReads reads,
            CancellationService cancellations, RescheduleService reschedules) {
        this.booking = booking;
        this.views = views;
        this.reads = reads;
        this.cancellations = cancellations;
        this.reschedules = reschedules;
    }

    /** EP-112: the caller's upcoming appointments, a page at a time (from page 1; 10 a page, 50 at most). */
    @GetMapping("/api/v1/patient/appointments")
    AppointmentPage listMyUpcomingAppointments(
            @Parameter(schema = @Schema(type = "integer")) @RequestParam(name = "page", required = false) Integer page,
            @Parameter(schema = @Schema(type = "integer")) @RequestParam(name = "size", required = false) Integer size,
            HttpServletRequest request) {
        Caller caller = Caller.require();
        AppointmentReads.checkParameters(page, size, null, null);
        String language = RequestLanguage.of(request.getHeader(HttpHeaders.ACCEPT_LANGUAGE));
        return reads.upcomingForPatient(caller.accountId(), page == null ? 1 : page,
                size == null ? AppointmentReads.DEFAULT_SIZE : size, language);
    }

    /** EP-113: one of the caller's appointments, in every status; another patient's answers 404 (OWN-01). */
    @GetMapping("/api/v1/patient/appointments/{appointmentId}")
    AppointmentView getMyAppointment(@PathVariable("appointmentId") @Min(1) Long appointmentId,
            HttpServletRequest request) {
        Caller caller = Caller.require();
        String language = RequestLanguage.of(request.getHeader(HttpHeaders.ACCEPT_LANGUAGE));
        return reads.forPatient(caller.accountId(), appointmentId, language);
    }

    /**
     * EP-120: cancels one of the caller's appointments (AP-05), until the start, late inside the window (FR-CAN-06);
     * the appointment as EP-113 shows it after the commit. No body.
     */
    @PostMapping("/api/v1/patient/appointments/{appointmentId}/cancel")
    AppointmentView cancelMyAppointment(@PathVariable("appointmentId") @Min(1) Long appointmentId,
            HttpServletRequest request) {
        Caller caller = Caller.require();
        cancellations.cancelForPatient(caller.accountId(), appointmentId);
        String language = RequestLanguage.of(request.getHeader(HttpHeaders.ACCEPT_LANGUAGE));
        return reads.forPatient(caller.accountId(), appointmentId, language);
    }

    /**
     * EP-121: reschedules one of the caller's appointments (AP-06) to {@code startAt}, on the same doctor, offering
     * and type; the new appointment as EP-113 shows it after the commit, and the old one's id. A retry with the same
     * key and start answers the same new appointment (200, CV-12).
     */
    @PostMapping("/api/v1/patient/appointments/{appointmentId}/reschedule")
    RescheduleResult rescheduleMyAppointment(@PathVariable("appointmentId") @Min(1) Long appointmentId,
            @Valid @RequestBody RescheduleRequest body, HttpServletRequest request) {
        Caller caller = Caller.require();
        RescheduleService.Rescheduled done = reschedules.rescheduleForPatient(caller.accountId(), appointmentId,
                body.startAt(), body.idempotencyKey());
        String language = RequestLanguage.of(request.getHeader(HttpHeaders.ACCEPT_LANGUAGE));
        return new RescheduleResult(reads.forPatient(caller.accountId(), done.appointmentId(), language),
                appointmentId);
    }

    /** EP-106: the free starts on one date to reschedule one of the caller's appointments to (S4-13). */
    @GetMapping("/api/v1/patient/appointments/{appointmentId}/reschedule-slots")
    PublicSlotsController.SlotList listMyRescheduleSlots(@PathVariable("appointmentId") @Min(1) Long appointmentId,
            @Parameter(schema = @Schema(ref = "#/components/schemas/LocalDate"))
            @RequestParam("date") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        Caller caller = Caller.require();
        return PublicSlotsController.slotList(reschedules.slotsForPatient(caller.accountId(), appointmentId, date));
    }

    /** EP-107: the number of free starts per date to reschedule one of the caller's appointments to. */
    @GetMapping("/api/v1/patient/appointments/{appointmentId}/reschedule-availability")
    PublicSlotsController.Availability getMyRescheduleAvailability(
            @PathVariable("appointmentId") @Min(1) Long appointmentId,
            @Parameter(schema = @Schema(ref = "#/components/schemas/LocalDate"))
            @RequestParam("from") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @Parameter(schema = @Schema(ref = "#/components/schemas/LocalDate"))
            @RequestParam("to") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        Caller caller = Caller.require();
        return PublicSlotsController.availability(
                reschedules.availabilityForPatient(caller.accountId(), appointmentId, from, to));
    }

    /**
     * EP-110. 201 for a new booking; 200 for a retry with the same key and content (CV-12), with the appointment as it
     * is now. The view is built after the booking commits, outside the doctor's lock.
     */
    @PostMapping("/api/v1/patient/appointments")
    @ApiResponse(responseCode = "201", description = "Booked",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = BookingResult.class)))
    @ApiResponse(responseCode = "200", description = "A retry of an earlier success (CV-12)",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = BookingResult.class)))
    ResponseEntity<BookingResult> bookAsPatient(@Valid @RequestBody PatientBookingRequest body,
            HttpServletRequest request) {
        Caller caller = Caller.require();
        BookingService.Booked booked = booking.bookAsPatient(caller.accountId(),
                new PatientBooking(body.offeringId(), body.consultationTypeId(), body.startAt(),
                        body.patientAddress(), body.idempotencyKey()));
        String language = RequestLanguage.of(request.getHeader(HttpHeaders.ACCEPT_LANGUAGE));
        AppointmentView view = views.forPatient(booked.appointmentId(), language);
        List<String> channels = views.channelsForAccount(views.doctorOf(booked.appointmentId()), caller.accountId());
        return ResponseEntity.status(booked.replay() ? HttpStatus.OK : HttpStatus.CREATED)
                .body(new BookingResult(view, channels));
    }
}

package com.sehatii.scheduling.internal.web;

import com.sehatii.scheduling.internal.application.AppointmentView;
import com.sehatii.scheduling.internal.application.AppointmentViews;
import com.sehatii.scheduling.internal.application.BookingService;
import com.sehatii.scheduling.internal.application.PatientBooking;
import com.sehatii.shared.Caller;
import com.sehatii.shared.RequestLanguage;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * The patient's appointments (contract 1.1, tag Appointments). Slice 7's D1: EP-110, booking for oneself (PAT-01,
 * SQ-01, AP-01). The list and the detail (EP-112, EP-113) come with D3. {@code /patient/**} is PATIENT only, and the
 * engine checks APPOINTMENT_BOOK (permissions 1.8).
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

    private final BookingService booking;
    private final AppointmentViews views;

    PatientAppointmentController(BookingService booking, AppointmentViews views) {
        this.booking = booking;
        this.views = views;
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

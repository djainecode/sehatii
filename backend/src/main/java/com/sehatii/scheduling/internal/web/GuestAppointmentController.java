package com.sehatii.scheduling.internal.web;

import com.sehatii.identity.GuestDetails;
import com.sehatii.identity.GuestRequests;
import com.sehatii.identity.GuestSession;
import com.sehatii.identity.GuestSessions;
import com.sehatii.scheduling.internal.application.AppointmentReads;
import com.sehatii.scheduling.internal.application.AppointmentView;
import com.sehatii.scheduling.internal.application.AppointmentViews;
import com.sehatii.scheduling.internal.application.BookingService;
import com.sehatii.scheduling.internal.application.CancellationService;
import com.sehatii.scheduling.internal.application.GuestBooking;
import com.sehatii.scheduling.internal.application.RescheduleService;
import com.sehatii.shared.Clock;
import com.sehatii.shared.RateLimit;
import com.sehatii.shared.RateLimiter;
import com.sehatii.shared.RequestLanguage;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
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
 * The guest's appointment (contract 1.1, tag Guest). Slice 7's D2: EP-111, the booking (GST-01, SQ-02, AP-01).
 * Permissions 1.8: no account session (a live one is 403 FORBIDDEN, as on EP-017), CSRF as on every POST, then the
 * limits (3 an hour per phone, 10 per IP) before any field is read, then the engine. D3: EP-114, the appointment under
 * the guest session (GST-02, SHR-04; with slice 1's EP-019 and EP-020 it completes SQ-03). Slice 8's D1: EP-122, the
 * cancel under the guest session (GST-02, AP-05). D2: EP-123, the reschedule (SHR-10, AP-06), and its slot lists
 * (EP-108, EP-109; S9-26 B), under the guest session.
 */
@RestController
class GuestAppointmentController {

    /**
     * EP-111's body (contract 1.1, {@code GuestBookingRequest}). No Bean Validation: the limits come before the fields
     * (permissions 1.8), so the engine checks them, as EP-006's registration does.
     */
    record GuestBookingRequest(Long offeringId, Long consultationTypeId, Instant startAt, String patientAddress,
            UUID idempotencyKey, String firstName, String familyName, String phone, String email, String otpProof) {
    }

    /** EP-111's answer (contract 1.1, {@code GuestBookingResult}). */
    record GuestBookingResult(AppointmentView appointment, List<String> channelsUsed, String manageUrl,
            String maskedEmail, Instant sessionExpiresAt) {
    }

    /** EP-123's answer (contract 1.1, {@code GuestRescheduleResult}). */
    record GuestRescheduleResult(AppointmentView appointment, long previousAppointmentId, String manageUrl,
            Instant sessionExpiresAt) {
    }

    private final BookingService booking;
    private final AppointmentViews views;
    private final AppointmentReads reads;
    private final GuestRequests guestRequests;
    private final RateLimiter limiter;
    private final CancellationService cancellations;
    private final RescheduleService reschedules;
    private final Clock clock;
    private final String linksBaseUrl;

    GuestAppointmentController(BookingService booking, AppointmentViews views, AppointmentReads reads,
            GuestRequests guestRequests, RateLimiter limiter, CancellationService cancellations,
            RescheduleService reschedules, Clock clock, @Value("${sehatii.links.base-url}") String linksBaseUrl) {
        this.booking = booking;
        this.views = views;
        this.reads = reads;
        this.guestRequests = guestRequests;
        this.limiter = limiter;
        this.cancellations = cancellations;
        this.reschedules = reschedules;
        this.clock = clock;
        this.linksBaseUrl = linksBaseUrl;
    }

    /**
     * EP-114: the appointment the guest session covers (OWN-02), the same shape as EP-113. No session, or an expired
     * one, is 401 GUEST_SESSION_EXPIRED (check 3; an account session doesn't count); another id is 404.
     */
    @GetMapping("/api/v1/guest/appointments/{appointmentId}")
    AppointmentView getGuestAppointment(@PathVariable("appointmentId") @Min(1) Long appointmentId,
            HttpServletRequest request) {
        GuestSession session = guestRequests.requireSession(request);
        String language = RequestLanguage.of(request.getHeader(HttpHeaders.ACCEPT_LANGUAGE));
        return reads.forGuest(session.appointmentIds(), appointmentId, language);
    }

    /**
     * EP-122: cancels the appointment the guest session covers (AP-05), as EP-120; the appointment as EP-114 shows it
     * after the commit. No session, or an expired one, is 401 GUEST_SESSION_EXPIRED; another id is 404. The session
     * stays as it is: GST-02 shows the cancelled status.
     */
    @PostMapping("/api/v1/guest/appointments/{appointmentId}/cancel")
    AppointmentView cancelGuestAppointment(@PathVariable("appointmentId") @Min(1) Long appointmentId,
            HttpServletRequest request) {
        GuestSession session = guestRequests.requireSession(request);
        cancellations.cancelForGuest(session.appointmentIds(), appointmentId);
        String language = RequestLanguage.of(request.getHeader(HttpHeaders.ACCEPT_LANGUAGE));
        return reads.forGuest(session.appointmentIds(), appointmentId, language);
    }

    /**
     * EP-123: reschedules the appointment the guest session covers (AP-06), as EP-121. The answer adds the new
     * appointment's own manage link (a fresh MANAGE token, S4-14) and sets {@code SEHATII_GS} again for the old and the
     * new appointment, with the current session's expiry (S5-04 A, S-3: no refresh), which {@code sessionExpiresAt}
     * repeats; the cookie's Max-Age is what's left of it. A retry with the same key, phone and start within 10 minutes
     * answers the same new appointment with a fresh manage link and sets the cookie again (CV-12, as EP-111). No
     * session, or an expired one, is 401 GUEST_SESSION_EXPIRED; another id is 404.
     */
    @PostMapping("/api/v1/guest/appointments/{appointmentId}/reschedule")
    GuestRescheduleResult rescheduleGuestAppointment(@PathVariable("appointmentId") @Min(1) Long appointmentId,
            @Valid @RequestBody PatientAppointmentController.RescheduleRequest body, HttpServletRequest request,
            HttpServletResponse response) {
        GuestSession current = guestRequests.requireSession(request);
        RescheduleService.GuestRescheduled done = reschedules.rescheduleForGuest(current, appointmentId,
                body.startAt(), body.idempotencyKey());
        GuestSession session = done.session();
        guestRequests.setSession(request, response, session, left(session.expiresAt()));
        String language = RequestLanguage.of(request.getHeader(HttpHeaders.ACCEPT_LANGUAGE));
        return new GuestRescheduleResult(reads.forGuest(session.appointmentIds(), done.appointmentId(), language),
                appointmentId, manageUrl(linksBaseUrl, done.manageToken()), session.expiresAt());
    }

    /** EP-108: as EP-106, for the appointment the guest session covers. */
    @GetMapping("/api/v1/guest/appointments/{appointmentId}/reschedule-slots")
    PublicSlotsController.SlotList listGuestRescheduleSlots(
            @PathVariable("appointmentId") @Min(1) Long appointmentId,
            @Parameter(schema = @Schema(ref = "#/components/schemas/LocalDate"))
            @RequestParam("date") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            HttpServletRequest request) {
        GuestSession session = guestRequests.requireSession(request);
        return PublicSlotsController.slotList(reschedules.slotsForGuest(session, appointmentId, date));
    }

    /** EP-109: as EP-107, for the appointment the guest session covers. */
    @GetMapping("/api/v1/guest/appointments/{appointmentId}/reschedule-availability")
    PublicSlotsController.Availability getGuestRescheduleAvailability(
            @PathVariable("appointmentId") @Min(1) Long appointmentId,
            @Parameter(schema = @Schema(ref = "#/components/schemas/LocalDate"))
            @RequestParam("from") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @Parameter(schema = @Schema(ref = "#/components/schemas/LocalDate"))
            @RequestParam("to") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            HttpServletRequest request) {
        GuestSession session = guestRequests.requireSession(request);
        return PublicSlotsController.availability(reschedules.availabilityForGuest(session, appointmentId, from, to));
    }

    /** The cookie's Max-Age: the whole seconds left until the session's expiry, at least one. */
    private Duration left(Instant expiresAt) {
        long millis = Duration.between(clock.now(), expiresAt).toMillis();
        return Duration.ofSeconds(Math.max(1, (millis + 999) / 1000));
    }

    /**
     * EP-111. 201 for a new booking; 200 for a retry with the same key and phone within 10 minutes (CV-12), with the
     * same appointment and a fresh manage link. Both set {@code SEHATII_GS} to the engine's session for the
     * appointment, 30 minutes from now (S-3; a retry means the first answer and its cookie were lost). The view is
     * built after the booking commits.
     */
    @PostMapping("/api/v1/guest/appointments")
    @ApiResponse(responseCode = "201", description = "Booked", content = @Content(mediaType = "application/json",
            schema = @Schema(implementation = GuestBookingResult.class)))
    @ApiResponse(responseCode = "200", description = "A retry of an earlier success (CV-12)",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = GuestBookingResult.class)))
    ResponseEntity<GuestBookingResult> bookAsGuest(@RequestBody GuestBookingRequest body,
            HttpServletRequest request, HttpServletResponse response) {
        guestRequests.refuseAccountSession(request);
        limiter.consume(RateLimit.GUEST_BOOKING_PER_IP, request.getRemoteAddr());
        GuestDetails.normalizePhone(body.phone())
                .ifPresent(phone -> limiter.consume(RateLimit.GUEST_BOOKING_PER_PHONE, phone));

        String language = RequestLanguage.of(request.getHeader(HttpHeaders.ACCEPT_LANGUAGE));
        BookingService.GuestBooked booked = booking.bookAsGuest(new GuestBooking(body.offeringId(),
                body.consultationTypeId(), body.startAt(), body.patientAddress(), body.idempotencyKey(),
                body.firstName(), body.familyName(), body.phone(), body.email(), body.otpProof(), language));

        // whole seconds, as the token's exp and EP-020's answer carry them
        GuestSession session = booked.session();
        guestRequests.setSession(request, response, session, GuestSessions.LIFETIME);

        AppointmentView view = views.forPatient(booked.appointmentId(), language);
        List<String> channels = views.channelsForGuest(booked.doctorId(), booked.email() != null);
        return ResponseEntity.status(booked.replay() ? HttpStatus.OK : HttpStatus.CREATED)
                .body(new GuestBookingResult(view, channels, manageUrl(linksBaseUrl, booked.manageToken()),
                        GuestDetails.maskEmail(booked.email()), session.expiresAt()));
    }

    /** CV-15: {@code <base>/m#t=<token>}; the token after the fragment mark never reaches a server log. */
    static String manageUrl(String baseUrl, String token) {
        String base = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        return base + "/m#t=" + token;
    }
}

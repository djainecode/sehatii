package com.sehatii.identity.internal.web;

import com.sehatii.identity.GuestSession;
import com.sehatii.identity.internal.application.GuestOtpService;
import com.sehatii.identity.internal.security.AccountSessions;
import com.sehatii.identity.internal.security.SessionCookies;
import com.sehatii.shared.RequestLanguage;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * EP-017, EP-018 and EP-020 (contract 1.1; CV-11). EP-017 and EP-018 are for visitors and guest sessions only ("no
 * account session"): a live account session is 403 FORBIDDEN, and an expired or invalid access token counts as no
 * session, as on EP-006. EP-020 is open to anyone, a logged-in user included (GST-02).
 */
@RestController
@RequestMapping("/api/v1/guest")
class GuestOtpController {

    private final GuestOtpService guests;
    private final AccountSessions accountSessions;
    private final SessionCookies cookies;

    GuestOtpController(GuestOtpService guests, AccountSessions accountSessions, SessionCookies cookies) {
        this.guests = guests;
        this.accountSessions = accountSessions;
        this.cookies = cookies;
    }

    /** EP-017: 201 with the challenge; the code goes out as NT-16 in the request's language (CV-13). */
    @PostMapping("/otp/start")
    @ResponseStatus(HttpStatus.CREATED)
    OtpChallenge startGuestBookingOtp(@RequestBody GuestOtpStartRequest body, HttpServletRequest request) {
        accountSessions.refuseAccountSession(request);
        String language = RequestLanguage.of(request.getHeader(HttpHeaders.ACCEPT_LANGUAGE));
        return OtpChallenge.of(guests.startBooking(body.phone(), language));
    }

    /** EP-018: 200 with the proof. */
    @PostMapping("/otp/verify")
    OtpProof verifyGuestBookingOtp(@RequestBody OtpVerifyRequest body, HttpServletRequest request) {
        accountSessions.refuseAccountSession(request);
        GuestOtpService.Proof proof = guests.verifyBooking(body.challengeId(), body.code());
        return new OtpProof(proof.otpProof(), proof.proofExpiresAt());
    }

    /** EP-020: 200 with the appointment's id, and {@code SEHATII_GS} for 30 minutes (FR-GST-08). */
    @PostMapping("/manage/verify")
    GuestManageVerified verifyGuestManageOtp(@RequestBody OtpVerifyRequest body, HttpServletRequest request,
            HttpServletResponse response) {
        GuestSession session = guests.verifyManage(body.challengeId(), body.code());
        // issued just now for the whole lifetime: the cookie lives as long (Max-Age 1800, CV-10.1)
        cookies.setGuest(request, response, session.token(), GuestOtpService.SESSION_LIFETIME);
        long appointmentId = session.appointmentIds().iterator().next();
        return new GuestManageVerified(appointmentId, session.expiresAt());
    }
}

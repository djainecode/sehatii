package com.sehatii.identity;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;

/**
 * The web side of the guest session (IF-05; CV-10.1; S-3) and of permissions 1.8's "no account session" (section 1,
 * check 4), for the guest endpoints other modules serve: scheduling's EP-111 in slice 7's D2, EP-114 in D3, then
 * EP-123.
 * The cookie's name, path and attributes stay identity's, as for EP-020.
 */
public interface GuestRequests {

    /** 403 FORBIDDEN when the request carries a live account session in {@code SEHATII_AT}, as on EP-017. */
    void refuseAccountSession(HttpServletRequest request);

    /**
     * Check 3 of permissions 1.8 for {@code /guest/appointments/{appointmentId}/**}: the guest session the request's
     * {@code SEHATII_GS} carries, if it verifies and hasn't expired; with no cookie, or one that doesn't verify or has
     * expired, 401 GUEST_SESSION_EXPIRED (never a refresh, CV-10.2). Whether it covers the id is the caller's check
     * (OWN-02: 404).
     */
    GuestSession requireSession(HttpServletRequest request);

    /** Sets {@code SEHATII_GS} to this session, living {@code maxAge} (CV-10.1: path /api/v1/guest, httpOnly, Lax). */
    void setSession(HttpServletRequest request, HttpServletResponse response, GuestSession session, Duration maxAge);
}

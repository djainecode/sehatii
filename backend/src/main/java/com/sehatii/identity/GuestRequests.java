package com.sehatii.identity;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;

/**
 * The web side of the guest session (IF-05; CV-10.1; S-3) and of permissions 1.8's "no account session" (section 1,
 * check 4), for the guest endpoints other modules serve: scheduling's EP-111 in slice 7's D2, then EP-114 and EP-123.
 * The cookie's name, path and attributes stay identity's, as for EP-020.
 */
public interface GuestRequests {

    /** 403 FORBIDDEN when the request carries a live account session in {@code SEHATII_AT}, as on EP-017. */
    void refuseAccountSession(HttpServletRequest request);

    /** Sets {@code SEHATII_GS} to this session, living {@code maxAge} (CV-10.1: path /api/v1/guest, httpOnly, Lax). */
    void setSession(HttpServletRequest request, HttpServletResponse response, GuestSession session, Duration maxAge);
}

package com.sehatii.identity;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;

/**
 * IF-05 (module map 1.2, section 3; S-3; S5-04 A; security summary 1.2, section 2): the guest session, a signed JWT
 * that nothing stores, carried in the {@code SEHATII_GS} cookie (CV-10.1). It lists the appointment ids it covers and
 * expires 30 minutes after the code or the booking, with no refresh; after a reschedule the new token lists both ids
 * and keeps the original expiry (EP-123). Issued by EP-020 in slice 1, then by EP-111 and EP-123; verified on every
 * {@code /guest/appointments/**} call from slice 6.
 */
public interface GuestSessions {

    /** S-3, log 4.6: a guest session lives 30 minutes from the code or the booking, with no refresh. */
    Duration LIFETIME = Duration.ofMinutes(30);

    /** A signed guest session for these appointments, expiring at {@code expiresAt}. */
    GuestSession issue(Set<Long> appointmentIds, Instant expiresAt);

    /**
     * The session a {@code SEHATII_GS} value carries, if it verifies (signature, issuer, the guest kind) and hasn't
     * expired on IF-19's clock (the {@code exp} second still counts, as for the access token; one second later it has
     * expired); empty otherwise, for any reason.
     */
    Optional<GuestSession> verify(String token);
}

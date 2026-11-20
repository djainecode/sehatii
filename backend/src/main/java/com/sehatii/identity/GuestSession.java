package com.sehatii.identity;

import java.time.Instant;
import java.util.Set;

/** A guest session (IF-05): its token, the appointment ids it covers, and its expiry (whole seconds). */
public record GuestSession(String token, Set<Long> appointmentIds, Instant expiresAt) {

    /** Whether this session covers the appointment (OWN-02). */
    public boolean covers(long appointmentId) {
        return appointmentIds.contains(appointmentId);
    }
}

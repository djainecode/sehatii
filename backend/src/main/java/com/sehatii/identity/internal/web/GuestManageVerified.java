package com.sehatii.identity.internal.web;

import java.time.Instant;

/**
 * Contract 1.1, {@code GuestManageVerified} (EP-020): the appointment the guest session covers, where the page goes
 * next ({@code /m/appointments/{appointmentId}}, RV-01), and when the session expires.
 */
public record GuestManageVerified(long appointmentId, Instant sessionExpiresAt) {
}

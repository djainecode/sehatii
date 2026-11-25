package com.sehatii.scheduling.internal.domain;

import java.time.Instant;

/**
 * One row of an appointment's status history (BR-21, T-2114): every transition appends exactly one, written in the
 * transaction that changes the status. {@code from} is null for the first row. {@code actorAccountId} is null only for
 * a guest or the system (history_actor_account_ck); {@code windowHours} only matters for a late cancellation.
 */
public record StatusChange(long appointmentId, AppointmentStatus from, AppointmentStatus to, String actorKind,
        Long actorAccountId, String reasonKind, String reason, boolean late, Integer windowHours, Instant at) {

    /** AP-01's row: a patient with an account books online, straight to CONFIRMED. */
    public static StatusChange bookedByPatient(long appointmentId, long accountId, Instant at) {
        return new StatusChange(appointmentId, null, AppointmentStatus.CONFIRMED, "PATIENT", accountId, null, null,
                false, null, at);
    }

    /** AP-01's row for a guest: no account (history_actor_account_ck allows none for GUEST). */
    public static StatusChange bookedByGuest(long appointmentId, Instant at) {
        return new StatusChange(appointmentId, null, AppointmentStatus.CONFIRMED, "GUEST", null, null, null, false,
                null, at);
    }
}

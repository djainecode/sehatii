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

    /**
     * AP-05's row (DR-10): the patient (with the account) or the guest ({@code accountId} null) cancelled, reason kind
     * NONE, with the late flag and the window in force at that moment.
     */
    public static StatusChange cancelledByPatientSide(long appointmentId, Long accountId, boolean late,
            int windowHours, Instant at) {
        return new StatusChange(appointmentId, AppointmentStatus.CONFIRMED, AppointmentStatus.CANCELLED_BY_PATIENT,
                accountId == null ? "GUEST" : "PATIENT", accountId, "NONE", null, late, windowHours, at);
    }

    /**
     * AP-06's row for the old appointment (DR-10): the patient (with the account) or the guest ({@code accountId}
     * null) rescheduled it, reason kind RESCHEDULED, with the late flag and the window in force at that moment, as a
     * cancel stores them (BR-17: "Rescheduling inside the window is recorded as late"). The new appointment's row is
     * AP-01's ({@link #bookedByPatient}, {@link #bookedByGuest}).
     */
    public static StatusChange rescheduledByPatientSide(long appointmentId, Long accountId, boolean late,
            int windowHours, Instant at) {
        return new StatusChange(appointmentId, AppointmentStatus.CONFIRMED, AppointmentStatus.CANCELLED_BY_PATIENT,
                accountId == null ? "GUEST" : "PATIENT", accountId, "RESCHEDULED", null, late, windowHours, at);
    }

    /** AP-07's row: the doctor cancelled with a written reason; never late (BR-17). */
    public static StatusChange cancelledByDoctor(long appointmentId, long accountId, String reason, Instant at) {
        return new StatusChange(appointmentId, AppointmentStatus.CONFIRMED, AppointmentStatus.CANCELLED_BY_DOCTOR,
                "DOCTOR", accountId, "WRITTEN", reason, false, null, at);
    }
}

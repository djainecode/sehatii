package com.sehatii.scheduling.internal.domain;

import java.time.Duration;
import java.time.Instant;

/**
 * The cancellations' rules (state diagrams 1.3, section 1; slice 8's D1):
 * <ul>
 *   <li><b>AP-05</b>, the patient's side (EP-120, EP-122): CONFIRMED, and before the start (BR-17). A cancellation is
 *       late when the time left to the start is shorter than the offering's window in force at that moment: exactly
 *       the window's hours before the start isn't late (BR-17, "inside the window"; FR-CAN-06).</li>
 *   <li><b>AP-07</b>, the doctor's (EP-124): CONFIRMED, before or after the start, until it's marked (BR-T2); never
 *       late (BR-17), with a written reason of 1 to 300 characters after trimming (BR-38).</li>
 * </ul>
 * The same rules as the views' actions in {@link AppointmentActions} (S9-31 A): {@link Outcome#ALLOWED} for the
 * patient's side is exactly {@code cancel} allowed there, and {@link #late} is {@code lateIfCancelledNow}. The order of
 * the refusals is the contract's: a status that isn't CONFIRMED first (409 INVALID_STATE_TRANSITION with the current
 * status), then the start (409 APPOINTMENT_STARTED).
 */
public final class CancelRules {

    /** The doctor's reason, after trimming (contract 1.1, {@code DoctorCancelRequest}). */
    public static final int MAX_REASON = 300;

    private CancelRules() {
    }

    /** What the patient's side may do now. */
    public enum Outcome {
        /** CONFIRMED and before the start. */
        ALLOWED,
        /** Any other status: 409 INVALID_STATE_TRANSITION with {@code currentStatus}. */
        NOT_CONFIRMED,
        /** CONFIRMED, from the start on: 409 APPOINTMENT_STARTED. */
        STARTED
    }

    /** AP-05's guard. */
    public static Outcome forPatientSide(AppointmentStatus status, Instant start, Instant now) {
        if (status != AppointmentStatus.CONFIRMED) {
            return Outcome.NOT_CONFIRMED;
        }
        return now.isBefore(start) ? Outcome.ALLOWED : Outcome.STARTED;
    }

    /** BR-17's lateness, measured at {@code now} with the window in force: less than the window's hours left. */
    public static boolean late(Instant start, int windowHours, Instant now) {
        return Duration.between(now, start).compareTo(Duration.ofHours(windowHours)) < 0;
    }

    /** AP-07's guard: CONFIRMED, before or after the start (BR-T2). */
    public static boolean doctorMayCancel(AppointmentStatus status) {
        return status == AppointmentStatus.CONFIRMED;
    }

    /**
     * The doctor's reason trimmed, or null when it's missing or empty after trimming (REQUIRED). A trimmed reason
     * longer than {@link #MAX_REASON} is the caller's TOO_LONG.
     */
    public static String trimmedReason(String reason) {
        if (reason == null) {
            return null;
        }
        String trimmed = reason.strip();
        return trimmed.isEmpty() ? null : trimmed;
    }
}

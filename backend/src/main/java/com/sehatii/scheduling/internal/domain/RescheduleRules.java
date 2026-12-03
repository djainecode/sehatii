package com.sehatii.scheduling.internal.domain;

import java.time.Instant;

/**
 * AP-06's guard, the patient's or the guest's reschedule (state diagrams 1.3, section 1; slice 8's D2): as AP-05
 * ({@link CancelRules#forPatientSide}), then the modification policy, which must be FREE (BR-19: LOCKED refuses, 409
 * MODIFICATION_LOCKED). The new start's rules are AP-01's, checked by the booking engine after this guard.
 *
 * <p>The same rule as the views' {@code reschedule} action in {@link AppointmentActions} (S9-31 A): {@link
 * Outcome#ALLOWED} is exactly that action allowed. The order of the refusals is the contract's, as for the cancel: a
 * status that isn't CONFIRMED first (409 INVALID_STATE_TRANSITION with the current status), then the start (409
 * APPOINTMENT_STARTED), then the policy.
 */
public final class RescheduleRules {

    /** The modification policy that refuses a reschedule (contract 1.1, {@code ModificationPolicy}). */
    public static final String LOCKED = "LOCKED";

    private RescheduleRules() {
    }

    /** What the patient's side may do now. */
    public enum Outcome {
        /** CONFIRMED, before the start, and the policy isn't LOCKED. */
        ALLOWED,
        /** Any other status: 409 INVALID_STATE_TRANSITION with {@code currentStatus}. */
        NOT_CONFIRMED,
        /** CONFIRMED, from the start on: 409 APPOINTMENT_STARTED. */
        STARTED,
        /** CONFIRMED, before the start, under LOCKED: 409 MODIFICATION_LOCKED. */
        LOCKED
    }

    /** AP-06's guard: AP-05's, then the modification policy in force. */
    public static Outcome forPatientSide(AppointmentStatus status, Instant start, String modificationPolicy,
            Instant now) {
        return switch (CancelRules.forPatientSide(status, start, now)) {
            case NOT_CONFIRMED -> Outcome.NOT_CONFIRMED;
            case STARTED -> Outcome.STARTED;
            case ALLOWED -> LOCKED.equals(modificationPolicy) ? Outcome.LOCKED : Outcome.ALLOWED;
        };
    }
}

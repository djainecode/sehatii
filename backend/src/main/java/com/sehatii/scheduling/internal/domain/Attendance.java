package com.sehatii.scheduling.internal.domain;

import java.time.Instant;

/**
 * AP-10, confirm attendance (state diagrams 1.3, section 1; FR-BKG-11, FR-NTF-09): CONFIRMED to CONFIRMED, allowed
 * while the appointment is CONFIRMED and before its start. It sets {@code attendance_confirmed_at} once; a repeat
 * changes nothing and succeeds (S4-19). No history row (the status doesn't change) and no event.
 *
 * <p>The same rules as the patient's {@code confirmAttendance} action in {@link AppointmentActions} (S9-31 A): allowed
 * there is {@link Outcome#CONFIRM} here, ALREADY_CONFIRMED is {@link Outcome#REPEAT}, and every other reason
 * (TERMINAL, STARTED, NOT_CONFIRMED) is {@link Outcome#NOT_ALLOWED}.
 */
public final class Attendance {

    private Attendance() {
    }

    /** What a confirmation does now. */
    public enum Outcome {
        /** CONFIRMED, before the start, not yet confirmed: the timestamp is set. */
        CONFIRM,
        /** Already confirmed, still CONFIRMED and before the start: nothing changes, and the call succeeds. */
        REPEAT,
        /** Not CONFIRMED, or started: refused (EP-137, EP-138: 409; the link: LINK_INVALID). */
        NOT_ALLOWED
    }

    public static Outcome decide(AppointmentStatus status, Instant start, Instant confirmedAt, Instant now) {
        if (status != AppointmentStatus.CONFIRMED || !now.isBefore(start)) {
            return Outcome.NOT_ALLOWED;
        }
        return confirmedAt == null ? Outcome.CONFIRM : Outcome.REPEAT;
    }
}

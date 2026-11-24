package com.sehatii.practitioner.internal.query;

/**
 * What EP-101 shows under the doctor's profile exposure (FR-DOC-15, BR-24; screens inventory 1.4, A-3; contract fit
 * 1.0, PublicDoctor), as two pure rules. T-1518 tests them.
 * <ul>
 *   <li>(a) MINIMAL: the minimal card and the booking panel; no bio.</li>
 *   <li>(b) FULL_AT_BOOKING: the full profile on the doctor page, because opening it is starting a booking (A-3).
 *       Every v1 doctor is fixed at (b) (CN-7). Search shows the minimal card under every exposure.</li>
 *   <li>(c) FULL: the full profile, and the only exposure search engines may index (S4-9).</li>
 * </ul>
 * Doctors, assistants and admins always get the full profile (log 3; contract 1.1, EP-101).
 */
public final class ProfileExposure {

    private ProfileExposure() {
    }

    /** Whether this caller gets the full profile; {@code callerRole} is null for a caller with no session. */
    public static boolean fullProfile(String exposure, String callerRole) {
        if ("DOCTOR".equals(callerRole) || "ASSISTANT".equals(callerRole) || "ADMIN".equals(callerRole)) {
            return true;
        }
        return !"MINIMAL".equals(exposure);
    }

    /** Robots meta "index" under exposure (c) only (S4-9). */
    public static boolean indexable(String exposure) {
        return "FULL".equals(exposure);
    }
}

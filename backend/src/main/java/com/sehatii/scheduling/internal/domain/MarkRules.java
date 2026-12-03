package com.sehatii.scheduling.internal.domain;

import java.time.Duration;
import java.time.Instant;

/**
 * The marks' rules and the auto-completion's (state diagrams 1.3, section 1; slice 8's D3):
 * <ul>
 *   <li><b>AP-02</b>, the doctor marks it attended (EP-126): CONFIRMED, from the start on. Once JB-03 has run the
 *       status is COMPLETED, so "until AP-03 has run" is the status condition itself.</li>
 *   <li><b>AP-03</b>, the auto-completion (JB-03): 24 hours after the end, still CONFIRMED (BR-20). CHECKED_IN, which
 *       only ST2 reaches, completes the same way (job catalog 1.2).</li>
 *   <li><b>AP-04</b>, the doctor marks a no-show (EP-127): CONFIRMED, from the start until 24 hours after the end
 *       (BR-20). Never after a check-in: CHECKED_IN isn't CONFIRMED.</li>
 * </ul>
 * The 24 hours meet without a gap or an overlap: at exactly 24 hours after the end, the no-show is closed and the
 * auto-completion is due. The doctor's two marks are the same rules as the views' actions in
 * {@link AppointmentActions#forDoctor} (S9-31 A). A refusal is 409 INVALID_STATE_TRANSITION with the current status,
 * the time included ("the action isn't allowed in the current status or time").
 */
public final class MarkRules {

    /** How long after the end the auto-completion waits (BR-20); also the no-show's limit. */
    public static final Duration AUTO_COMPLETE_AFTER = AppointmentActions.NO_SHOW_GRACE;

    private MarkRules() {
    }

    /** AP-02's guard. */
    public static boolean mayMarkAttended(AppointmentStatus status, Instant start, Instant now) {
        return status == AppointmentStatus.CONFIRMED && !now.isBefore(start);
    }

    /** AP-04's guard. */
    public static boolean mayMarkNoShow(AppointmentStatus status, Instant start, Instant end, Instant now) {
        return status == AppointmentStatus.CONFIRMED && !now.isBefore(start)
                && now.isBefore(end.plus(AUTO_COMPLETE_AFTER));
    }

    /** AP-03's condition, the one JB-03's query and update repeat. */
    public static boolean dueForAutoCompletion(AppointmentStatus status, Instant end, Instant now) {
        return (status == AppointmentStatus.CONFIRMED || status == AppointmentStatus.CHECKED_IN)
                && !now.isBefore(end.plus(AUTO_COMPLETE_AFTER));
    }
}

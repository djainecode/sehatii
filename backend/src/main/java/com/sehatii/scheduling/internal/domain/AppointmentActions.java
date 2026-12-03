package com.sehatii.scheduling.internal.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import java.util.Set;

/**
 * The actions an appointment allows now, for its patient and for its doctor (S9-31 A): computed from the status, the
 * clock and the offering's policies as in force, so the views tell the truth from slice 7 on, while the calls that
 * perform the actions come with slice 9 (confirm attendance) and slice 8 (the rest), which follow the same rules:
 * {@link Attendance} and {@link CancelRules} are tested against this class.
 *
 * <p>The patient's ({@code PatientActions}, {@code PatientBlockedReasons}, contract 1.1):
 * <ul>
 *   <li>a terminal status (COMPLETED, CANCELLED_BY_PATIENT, CANCELLED_BY_DOCTOR, REJECTED, EXPIRED) blocks all three
 *       with TERMINAL;</li>
 *   <li>from the start on, cancel, reschedule and confirm attendance are blocked with STARTED (BR-17: until the
 *       start; the attendance link expires at the start);</li>
 *   <li>before the start, a CONFIRMED appointment can be cancelled (late inside the window, BR-17) and rescheduled,
 *       unless the modification policy is LOCKED (FR-CAN-03: LOCKED);</li>
 *   <li>confirm attendance needs CONFIRMED (NOT_CONFIRMED otherwise) and no earlier confirmation
 *       (ALREADY_CONFIRMED);</li>
 *   <li>any other status before the start (REQUESTED, HELD, CHECKED_IN: none of them happen in v1) blocks cancel and
 *       reschedule with NOT_CONFIRMED too.</li>
 * </ul>
 * {@code lateIfCancelledNow}: CONFIRMED, before the start, and less than the window's hours before it (BR-17,
 * "inside the window": exactly the window's hours before the start isn't late).
 *
 * <p>The doctor's ({@code PracticeActions}, W-51): attended from the start; no-show from the start until 24 hours
 * after the end; cancel while CONFIRMED, before or after the start; move only before the start. Every one needs
 * CONFIRMED.
 */
public final class AppointmentActions {

    /** The terminal statuses (contract 1.1, {@code AppointmentStatus}). NO_SHOW isn't one: ST6 can reverse it. */
    public static final Set<AppointmentStatus> TERMINAL = EnumSet.of(AppointmentStatus.COMPLETED,
            AppointmentStatus.CANCELLED_BY_PATIENT, AppointmentStatus.CANCELLED_BY_DOCTOR, AppointmentStatus.REJECTED,
            AppointmentStatus.EXPIRED);

    /** How long after the end a no-show can still be marked (contract 1.1, {@code PracticeActions}). */
    public static final Duration NO_SHOW_GRACE = Duration.ofHours(24);

    private AppointmentActions() {
    }

    /** The patient's three actions, each with its reason when blocked (null when allowed), and the lateness. */
    public record ForPatient(boolean cancel, boolean reschedule, boolean confirmAttendance, String cancelBlocked,
            String rescheduleBlocked, String confirmAttendanceBlocked, boolean lateIfCancelledNow) {
    }

    /** The doctor's four actions. */
    public record ForDoctor(boolean markAttended, boolean markNoShow, boolean cancel, boolean move) {
    }

    public static ForPatient forPatient(AppointmentStatus status, Instant start, Instant attendanceConfirmedAt,
            int cancellationWindowHours, String modificationPolicy, Instant now) {
        String cancel;
        String reschedule;
        String confirm;
        if (TERMINAL.contains(status)) {
            cancel = reschedule = confirm = "TERMINAL";
        } else if (!now.isBefore(start)) {
            cancel = reschedule = confirm = "STARTED";
        } else if (status != AppointmentStatus.CONFIRMED) {
            cancel = reschedule = confirm = "NOT_CONFIRMED";
        } else {
            cancel = null;
            reschedule = "LOCKED".equals(modificationPolicy) ? "LOCKED" : null;
            confirm = attendanceConfirmedAt != null ? "ALREADY_CONFIRMED" : null;
        }
        boolean late = cancel == null
                && Duration.between(now, start).compareTo(Duration.ofHours(cancellationWindowHours)) < 0;
        return new ForPatient(cancel == null, reschedule == null, confirm == null, cancel, reschedule, confirm, late);
    }

    public static ForDoctor forDoctor(AppointmentStatus status, Instant start, Instant end, Instant now) {
        if (status != AppointmentStatus.CONFIRMED) {
            return new ForDoctor(false, false, false, false);
        }
        boolean started = !now.isBefore(start);
        boolean noShowOpen = started && now.isBefore(end.plus(NO_SHOW_GRACE));
        return new ForDoctor(started, noShowOpen, true, !started);
    }
}

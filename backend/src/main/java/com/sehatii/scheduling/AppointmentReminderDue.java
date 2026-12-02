package com.sehatii.scheduling;

/**
 * EV-18 AppointmentReminderDue (module map 1.2, section 4; S5-07, S5-08): a reminder of a confirmed appointment is due.
 * JB-02 publishes it, in the transaction that sets the appointment's {@code reminder_24h_at} or {@code reminder_2h_at}
 * (job catalog 1.2), so each kind is published once per appointment. Its consumer is notification: NT-07 to the
 * patient side, with the confirm-attendance link and a cancel link (notification catalog 1.1, section 2).
 *
 * @param appointmentId the appointment's id
 * @param kind {@link #DAY_BEFORE} or {@link #TWO_HOURS_BEFORE}
 */
public record AppointmentReminderDue(long appointmentId, String kind) {

    /** The 24-hour reminder. */
    public static final String DAY_BEFORE = "24h";

    /** The 2-hour reminder. */
    public static final String TWO_HOURS_BEFORE = "2h";
}

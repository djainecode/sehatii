package com.sehatii.scheduling;

/**
 * EV-13 AppointmentBooked (module map 1.2, section 4; log 17.1): an appointment was booked. The payload carries ids
 * and the channel only (log 17.2). Its consumer is notification (slice 9: the booking's message, FR-NTF-01), which
 * skips an event with {@code replacesAppointmentId} set, because a reschedule sends only EV-15's message (finding 3).
 *
 * <p>Published inside the booking's transaction (slice 7). With Spring Modulith's registry, a publication with no
 * listener isn't stored, so bookings made before notification's consumer exists get no message.
 *
 * @param appointmentId the appointment's id ({@code scheduling.appointment.id})
 * @param doctorId the doctor's profile id
 * @param channel {@code ONLINE} for a patient's or a guest's booking, {@code DOCTOR_ENTERED} for a manual entry
 *     (FR-NTF-07; EP-117, V1-D)
 * @param replacesAppointmentId the appointment this one replaces in a reschedule or a doctor's move; null otherwise
 */
public record AppointmentBooked(long appointmentId, long doctorId, String channel, Long replacesAppointmentId) {

    public static final String ONLINE = "ONLINE";
    public static final String DOCTOR_ENTERED = "DOCTOR_ENTERED";
}

package com.sehatii.scheduling;

/**
 * EV-16 AppointmentCompleted (module map 1.2, section 4): an appointment became COMPLETED, in the transaction that
 * changed its status. Slice 8's D3 publishes it from EP-126, the doctor marking it attended (AP-02), and from JB-03,
 * the auto-completion 24 hours after the end (AP-03, BR-20). It has no consumer in v1.
 *
 * @param appointmentId the appointment's id
 */
public record AppointmentCompleted(long appointmentId) {
}

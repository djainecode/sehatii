package com.sehatii.scheduling;

/**
 * EV-17 NoShowRecorded (module map 1.2, section 4): the doctor marked an appointment as a no-show (AP-04, EP-127), in
 * the transaction that changed its status. It has no consumer in v1: there's no notice to the patient (the contest is
 * ST6).
 *
 * @param appointmentId the appointment's id
 */
public record NoShowRecorded(long appointmentId) {
}

package com.sehatii.scheduling;

import java.time.Instant;

/**
 * One appointment as IF-10 gives it to notification: ids and times only, no names and no contact data (those are
 * identity's and practitioner's, read through their own interfaces).
 *
 * @param offeringType CABINET, CLINIC, VIDEO or HOME
 * @param status the appointment's status (contract 1.1, {@code AppointmentStatus})
 * @param origin ACCOUNT, GUEST or DOCTOR_ENTERED (V005)
 * @param patientAccountId the patient's account for an ACCOUNT booking; null otherwise
 * @param attendanceConfirmedAt when attendance was confirmed (AP-10), or null
 */
public record AppointmentMessageFacts(long appointmentId, long doctorId, long offeringId, String offeringType,
        Instant startAt, Instant endAt, String status, String origin, long patientProfileId, Long patientAccountId,
        Instant attendanceConfirmedAt) {
}

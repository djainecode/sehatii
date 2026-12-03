package com.sehatii.scheduling;

/**
 * EV-15 AppointmentRescheduled (module map 1.2, section 4; log 9.2, 17.1): an appointment was moved to a new one, its
 * old one cancelled with reasonKind RESCHEDULED, in one transaction. It carries the reschedule's only messages
 * (FR-NTF-06): NT-05 to the patient's side, and NT-06 to the doctor when the patient's side moved it (log 7.3: when
 * the doctor moved it, the patient receives the one message).
 *
 * <p>Slice 9's D2 defines it, with the payload module map 1.2 gives it (S9-33 A). Slice 8's D2 publishes it from
 * EP-121 and EP-123, the patient's and the guest's reschedule, inside the reschedule's transaction; EP-125, the
 * doctor's move, is in the depth (S9-35 A).
 *
 * @param oldAppointmentId the appointment that was moved (now cancelled, reasonKind RESCHEDULED)
 * @param newAppointmentId the appointment that replaces it
 * @param by who moved it, as the history's actor: PATIENT, GUEST or DOCTOR
 */
public record AppointmentRescheduled(long oldAppointmentId, long newAppointmentId, String by) {
}

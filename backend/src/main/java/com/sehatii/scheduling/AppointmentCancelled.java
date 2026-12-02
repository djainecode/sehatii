package com.sehatii.scheduling;

/**
 * EV-14 AppointmentCancelled (module map 1.2, section 4; log 9.2, 17.1): an appointment was cancelled. The payload
 * carries ids and two kinds only (log 17.2). Its consumer is notification: NT-03 to the doctor when the patient's side
 * cancelled, NT-04 to the patient's side when the doctor's side did (BR-38: the reason is in no message), and nothing
 * for the cancellation inside a reschedule (reasonKind RESCHEDULED), because EV-15 carries that one message (log 9.2,
 * FR-NTF-06, finding 3).
 *
 * <p>Slice 9's D2 defines it, with the payload module map 1.2 gives it (S9-33 A); slice 8 publishes it, inside the
 * cancellation's transaction (EP-120, EP-122, EP-124, and an admin's cancel-all, AP-09). Until then nothing
 * publishes it.
 *
 * @param appointmentId the cancelled appointment's id
 * @param doctorId the doctor's profile id
 * @param by who cancelled, as the history's actor ({@code history_actor_ck}): PATIENT, GUEST, DOCTOR, ADMIN or SYSTEM
 * @param reasonKind WRITTEN, RESCHEDULED or NONE ({@code appointment_reason_kind_ck})
 */
public record AppointmentCancelled(long appointmentId, long doctorId, String by, String reasonKind) {

    public static final String PATIENT = "PATIENT";
    public static final String GUEST = "GUEST";
    public static final String DOCTOR = "DOCTOR";
    public static final String ADMIN = "ADMIN";
    public static final String SYSTEM = "SYSTEM";

    public static final String WRITTEN = "WRITTEN";
    public static final String RESCHEDULED = "RESCHEDULED";
    public static final String NONE = "NONE";
}

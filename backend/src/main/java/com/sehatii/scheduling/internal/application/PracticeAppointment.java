package com.sehatii.scheduling.internal.application;

import com.sehatii.scheduling.internal.application.AppointmentView.Cancellation;
import java.time.Instant;

/**
 * The doctor's view of an appointment (contract 1.1, {@code PracticeAppointment}; DOC-02; FR-AGD-07): no history with
 * other doctors, no strikes, no account data (log 4.3).
 */
public record PracticeAppointment(long id, String status, Instant startAt, Instant endAt, PracticeOffering offering,
        PracticeType consultationType, PracticePatient patient, String patientAddress, Instant attendanceConfirmedAt,
        Cancellation cancellation, PracticeActions allowedActions) {

    public record PracticeOffering(long id, String type) {
    }

    /** The type as booked; null when the doctor had none. */
    public record PracticeType(long id, String name, int durationMinutes) {
    }

    /**
     * Exactly what the doctor sees about the patient (contract 1.1, {@code PracticePatient}; contract fit 1.0): the
     * profile's names (an OWN profile keeps a copy of the account's), the profile's phone or the account's for an OWN
     * profile, the email only on a video appointment or a manual entry where it was typed, and the origin.
     */
    public record PracticePatient(String firstName, String familyName, String phone, String email, String origin) {
    }

    /** Computed from the status and IF-19's clock (S4-35; S9-31 A's {@code AppointmentActions.forDoctor}). */
    public record PracticeActions(boolean markAttended, boolean markNoShow, boolean cancel, boolean move) {
    }
}

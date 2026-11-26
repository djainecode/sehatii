package com.sehatii.scheduling.internal.application;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/**
 * The patient's view of one appointment (contract 1.1, {@code Appointment}): what EP-110 answers, and what EP-113 and
 * EP-114 will answer (slice 7, D3). Every field is present; the nullable ones are null when they don't apply.
 */
@Schema(name = "Appointment")
public record AppointmentView(long id, String status, Instant startAt, Instant endAt, AppointmentDoctor doctor,
        AppointmentOffering offering, AppointmentType consultationType, String patientAddress,
        Instant attendanceConfirmedAt, PatientActions allowedActions, PatientBlockedReasons blockedReasons,
        boolean lateIfCancelledNow, int cancellationWindowHours, String modificationPolicy, Cancellation cancellation,
        Instant createdAt) {

    /** The doctor, as the appointment page shows them. */
    public record AppointmentDoctor(String slug, String firstName, String familyName, String specialtyLabel,
            String photoUrl, String publicPhone) {
    }

    /** The offering: no address for a video or a home visit (the patient's address is {@code patientAddress}). */
    public record AppointmentOffering(long id, String type, PublicAddress address) {
    }

    /** A cabinet's or a clinic's public address (contract 1.1, {@code PublicAddress}). */
    public record PublicAddress(String line, CodeLabel wilaya, CodeLabel commune, GeoPoint point) {
    }

    public record CodeLabel(String code, String label) {
    }

    public record GeoPoint(double lat, double lng) {
    }

    /** The type as booked: its name and the price copied at booking (null when hidden or unset). */
    public record AppointmentType(long id, String name, int durationMinutes, Integer price) {
    }

    public record PatientActions(boolean cancel, boolean reschedule, boolean confirmAttendance) {
    }

    /** Why each blocked action is blocked; null for an allowed action. */
    public record PatientBlockedReasons(String cancel, String reschedule, String confirmAttendance) {
    }

    /** Who cancelled and why (BR-38: the reason shown only when it's the doctor's written one). */
    public record Cancellation(String by, String reasonKind, String reason, boolean late, MovedTo movedTo) {
    }

    /** The appointment that replaced this one after a reschedule or a doctor's move. */
    public record MovedTo(long id, Instant startAt, Instant endAt) {
    }
}

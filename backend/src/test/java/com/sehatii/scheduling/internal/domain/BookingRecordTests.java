package com.sehatii.scheduling.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * T-1001 (AP-01: an online booking creates a CONFIRMED appointment with a history row), the patient's half: the
 * appointment and its first history row as the booking writes them, with no database. The guest's half comes with
 * slice 7's D2; T-2114 checks the row in the database.
 */
class BookingRecordTests {

    private static final Instant NOW = Instant.parse("2031-01-05T10:00:00Z");
    private static final Instant START = Instant.parse("2031-01-06T09:00:00Z");

    @Test
    void t1001_anOnlineBookingIsConfirmed_withItsFirstHistoryRow() {
        UUID key = UUID.randomUUID();
        Appointment a = Appointment.bookedOnline(7L, 70L, OfferingType.CABINET, 700L, "First visit", 2500, START, 30,
                null, 77L, 777L, key, NOW);
        assertThat(a.getStatus()).isEqualTo(AppointmentStatus.CONFIRMED);
        assertThat(a.getOrigin()).isEqualTo(Origin.ACCOUNT);
        assertThat(a.getEndAt()).isEqualTo(START.plusSeconds(30 * 60));
        assertThat(a.getConsultationTypeName()).isEqualTo("First visit");
        assertThat(a.getBookedPrice()).isEqualTo(2500);
        assertThat(a.getPatientAccountId()).isEqualTo(777L);
        assertThat(a.getCreatedAt()).isEqualTo(NOW);
        assertThat(a.sameAccountBooking(777L, 70L, 700L, START)).isTrue();
        assertThat(a.sameAccountBooking(778L, 70L, 700L, START)).isFalse();
        assertThat(a.sameAccountBooking(777L, 70L, null, START)).isFalse();
        assertThat(a.sameAccountBooking(777L, 70L, 700L, START.plusSeconds(1200))).isFalse();

        StatusChange row = StatusChange.bookedByPatient(42L, 777L, NOW);
        assertThat(row.from()).isNull();
        assertThat(row.to()).isEqualTo(AppointmentStatus.CONFIRMED);
        assertThat(row.actorKind()).isEqualTo("PATIENT");
        assertThat(row.actorAccountId()).isEqualTo(777L);
        assertThat(row.late()).isFalse();
        assertThat(row.reasonKind()).isNull();

        // a home visit carries the patient's address, and only a home visit does (appointment_address_ck)
        assertThatThrownBy(() -> Appointment.bookedOnline(7L, 71L, OfferingType.HOME, null, null, null, START, 20,
                null, 77L, 777L, UUID.randomUUID(), NOW)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Appointment.bookedOnline(7L, 70L, OfferingType.CABINET, null, null, null, START, 20,
                "12 Rue X", 77L, 777L, UUID.randomUUID(), NOW)).isInstanceOf(IllegalArgumentException.class);
        assertThat(Appointment.bookedOnline(7L, 71L, OfferingType.HOME, null, null, null, START, 20, "12 Rue X", 77L,
                777L, UUID.randomUUID(), NOW).getPatientAddress()).isEqualTo("12 Rue X");
    }
}

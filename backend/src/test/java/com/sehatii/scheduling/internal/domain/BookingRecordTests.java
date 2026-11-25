package com.sehatii.scheduling.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * T-1001 (AP-01: an online booking creates a CONFIRMED appointment with a history row), both halves: the patient's
 * (slice 7, D1) and the guest's (D2), the appointment and its first history row as the booking writes them, with no
 * database; and the guest's manage token (D2). T-2114 checks the rows in the database.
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

    @Test
    void t1001_aGuestBookingIsConfirmed_withItsFirstHistoryRow_andReplaysOnlyForTheSameGuestWithinTenMinutes() {
        UUID key = UUID.randomUUID();
        Duration window = Duration.ofMinutes(10);
        Appointment a = Appointment.bookedByGuest(7L, 70L, OfferingType.CABINET, 700L, "First visit", null, START, 30,
                null, 88L, "+213667712345", key, NOW);
        assertThat(a.getStatus()).isEqualTo(AppointmentStatus.CONFIRMED);
        assertThat(a.getOrigin()).isEqualTo(Origin.GUEST);
        assertThat(a.getPatientAccountId()).as("no account (appointment_origin_patient_ck)").isNull();
        assertThat(a.getGuestPhone()).isEqualTo("+213667712345");
        assertThat(a.getPatientProfileId()).isEqualTo(88L);
        assertThat(a.getEndAt()).isEqualTo(START.plusSeconds(30 * 60));
        assertThat(a.getBookedPrice()).isNull();
        assertThat(a.getIdempotencyKey()).isEqualTo(key);
        assertThat(a.getCreatedAt()).isEqualTo(NOW);

        // CV-12 for a guest: same phone, offering, type and start, less than the proof's 10 minutes after the booking
        assertThat(a.sameGuestBooking("+213667712345", 70L, 700L, START, NOW.plusSeconds(599), window)).isTrue();
        assertThat(a.sameGuestBooking("+213667712345", 70L, 700L, START, NOW.plusSeconds(600), window)).isFalse();
        assertThat(a.sameGuestBooking("+213667712346", 70L, 700L, START, NOW, window)).isFalse();
        assertThat(a.sameGuestBooking("+213667712345", 71L, 700L, START, NOW, window)).isFalse();
        assertThat(a.sameGuestBooking("+213667712345", 70L, null, START, NOW, window)).isFalse();
        assertThat(a.sameGuestBooking("+213667712345", 70L, 700L, START.plusSeconds(1200), NOW, window)).isFalse();
        // an account's booking is never a guest's replay, and the reverse
        assertThat(a.sameAccountBooking(777L, 70L, 700L, START)).isFalse();
        assertThat(Appointment.bookedOnline(7L, 70L, OfferingType.CABINET, 700L, "First visit", null, START, 30, null,
                77L, 777L, key, NOW).sameGuestBooking("+213667712345", 70L, 700L, START, NOW, window)).isFalse();

        StatusChange row = StatusChange.bookedByGuest(42L, NOW);
        assertThat(row.from()).isNull();
        assertThat(row.to()).isEqualTo(AppointmentStatus.CONFIRMED);
        assertThat(row.actorKind()).isEqualTo("GUEST");
        assertThat(row.actorAccountId()).as("history_actor_account_ck allows none for GUEST").isNull();
        assertThat(row.late()).isFalse();

        assertThatThrownBy(() -> Appointment.bookedByGuest(7L, 70L, OfferingType.CABINET, null, null, null, START, 20,
                null, 88L, null, UUID.randomUUID(), NOW)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Appointment.bookedByGuest(7L, 71L, OfferingType.HOME, null, null, null, START, 20,
                null, 88L, "+213667712345", UUID.randomUUID(), NOW)).isInstanceOf(IllegalArgumentException.class);
        assertThat(Appointment.bookedByGuest(7L, 71L, OfferingType.HOME, null, null, null, START, 20, "12 Rue X", 88L,
                "+213667712345", UUID.randomUUID(), NOW).getPatientAddress()).isEqualTo("12 Rue X");
    }

    @Test
    void aManageTokenIs43Base64urlCharacters_storedAsTheSha256OfItsBytes() throws Exception {
        String token = LinkTokens.newToken();
        assertThat(token).matches("^[A-Za-z0-9_-]{43}$");
        assertThat(LinkTokens.newToken()).isNotEqualTo(token);
        byte[] hash = LinkTokens.hashOf(token);
        assertThat(hash).hasSize(32)
                .isEqualTo(MessageDigest.getInstance("SHA-256").digest(Base64.getUrlDecoder().decode(token)));
    }
}

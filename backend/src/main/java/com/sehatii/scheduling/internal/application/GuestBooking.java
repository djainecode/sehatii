package com.sehatii.scheduling.internal.application;

import java.time.Instant;
import java.util.UUID;

/**
 * EP-111's request, as read (contract 1.1, {@code GuestBookingRequest}): the patient body, the guest's details and the
 * OTP proof (CV-11), untrimmed and unchecked, plus the request's language for the guest profile (CV-13). Every check
 * is the engine's, after the controller's limits (permissions 1.8's order: limits before validation).
 */
public record GuestBooking(Long offeringId, Long consultationTypeId, Instant startAt, String patientAddress,
        UUID idempotencyKey, String firstName, String familyName, String phone, String email, String otpProof,
        String language) {
}

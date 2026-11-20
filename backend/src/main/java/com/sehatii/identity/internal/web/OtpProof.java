package com.sehatii.identity.internal.web;

import java.time.Instant;

/**
 * Contract 1.1, {@code OtpProof} (EP-018): the proof the guest booking (EP-111) carries, valid 10 minutes, tied to the
 * phone, consumed only by a successful booking (CV-11, CN4-04).
 */
public record OtpProof(String otpProof, Instant proofExpiresAt) {
}

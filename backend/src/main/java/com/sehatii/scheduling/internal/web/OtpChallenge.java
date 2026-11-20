package com.sehatii.scheduling.internal.web;

import com.sehatii.identity.OtpChallengeStarted;
import java.time.Instant;

/**
 * Contract 1.1, {@code OtpChallenge} (EP-019): the handle to verify with (EP-020), the masked phone, and the code's
 * expiry and resend time (CV-11). The same shape as identity's record of the same name.
 */
public record OtpChallenge(String challengeId, String maskedPhone, Instant expiresAt, Instant resendAvailableAt) {

    static OtpChallenge of(OtpChallengeStarted started) {
        return new OtpChallenge(started.challengeId(), started.maskedPhone(), started.expiresAt(),
                started.resendAvailableAt());
    }
}

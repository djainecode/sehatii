package com.sehatii.identity.internal.web;

import com.sehatii.identity.internal.application.OtpChallengeService;
import java.time.Instant;

/**
 * Contract 1.1, {@code OtpChallenge} (EP-006; EP-017 and EP-019 from D4): the handle to verify with, the masked phone
 * the code went to, when the code expires, and when a new one may be asked for (CV-11). Instants are whole seconds.
 */
public record OtpChallenge(String challengeId, String maskedPhone, Instant expiresAt,
        Instant resendAvailableAt) {

    public static OtpChallenge of(OtpChallengeService.Started started) {
        return new OtpChallenge(started.challengeId(), started.maskedPhone(), started.expiresAt(),
                started.resendAvailableAt());
    }
}

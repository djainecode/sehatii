package com.sehatii.identity;

import java.time.Instant;

/**
 * A started OTP challenge, as IF-04 gives it and contract 1.1's {@code OtpChallenge} answers it: the handle to verify
 * with, the masked phone the code went to, when the code expires and when a new one may be asked for (CV-11).
 */
public record OtpChallengeStarted(String challengeId, String maskedPhone, Instant expiresAt,
        Instant resendAvailableAt) {
}

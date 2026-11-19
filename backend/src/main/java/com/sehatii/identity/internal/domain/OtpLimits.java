package com.sehatii.identity.internal.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * The OTP's two sending limits (BR-04; log 4.7, 16.4; CV-11; OT-01's guard), read from the challenges themselves on
 * IF-19's clock, never from the in-memory limiter, which runs on the system clock and answers RATE_LIMITED:
 * <ul>
 *   <li><b>resend after 60 seconds</b>: the latest challenge for the same phone and purpose must have passed its
 *       {@code resend_available_at}, otherwise OTP_RESEND_TOO_SOON;</li>
 *   <li><b>at most 5 per hour per number</b>: fewer than 5 challenges for the phone, whatever their purpose,
 *       created in the hour before now ({@code otp_challenge_phone_ix}), otherwise OTP_RATE_LIMITED.</li>
 * </ul>
 * Both answer 429 with {@code Retry-After}. The caller holds the phone's lock while it checks and inserts, so two
 * starts for one phone can't both pass (identity's OtpChallengeService).
 */
public final class OtpLimits {

    /** BR-04: at most 5 codes per hour per number. */
    public static final int PER_HOUR = 5;
    public static final Duration WINDOW = Duration.ofHours(1);

    /** Which limit refused, and when a new code can go. */
    public record Refusal(Kind kind, Instant availableAt, long retryAfterSeconds) {
    }

    public enum Kind {
        /** OTP_RESEND_TOO_SOON. */
        RESEND_TOO_SOON,
        /** OTP_RATE_LIMITED. */
        RATE_LIMITED
    }

    private OtpLimits() {
    }

    /**
     * @param now IF-19's now
     * @param latestResendAvailableAt the latest challenge's {@code resend_available_at} for this phone and purpose
     * @param createdInWindow the {@code created_at} of the phone's challenges, any purpose, after {@code now - 1h},
     *     oldest first
     */
    public static Optional<Refusal> check(Instant now, Optional<Instant> latestResendAvailableAt,
            List<Instant> createdInWindow) {
        if (latestResendAvailableAt.isPresent() && now.isBefore(latestResendAvailableAt.get())) {
            Instant at = latestResendAvailableAt.get();
            return Optional.of(new Refusal(Kind.RESEND_TOO_SOON, at, secondsUntil(now, at)));
        }
        if (createdInWindow.size() >= PER_HOUR) {
            Instant at = createdInWindow.get(createdInWindow.size() - PER_HOUR).plus(WINDOW);
            return Optional.of(new Refusal(Kind.RATE_LIMITED, at, secondsUntil(now, at)));
        }
        return Optional.empty();
    }

    /** Whole seconds from now to then, rounded up, at least 1. */
    static long secondsUntil(Instant now, Instant then) {
        long millis = Duration.between(now, then).toMillis();
        return Math.max(1, (millis + 999) / 1000);
    }
}

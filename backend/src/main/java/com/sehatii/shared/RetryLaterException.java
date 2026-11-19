package com.sehatii.shared;

import java.util.Map;

/**
 * A refusal that answers 429 with {@code Retry-After} (S-5; NFR-SEC-04; CV-11): the in-memory limits of log 16.4
 * ({@link RateLimitedException}, RATE_LIMITED) and the limits an endpoint reads from its own rows, such as the OTP's
 * OTP_RESEND_TOO_SOON and OTP_RATE_LIMITED (slice 1, read from {@code identity.otp_challenge} on IF-19's clock). The
 * global error handler adds the header for every subclass (T-9004; slice 1's T-4006 and T-6015).
 */
public class RetryLaterException extends CodedException {

    private final long retryAfterSeconds;

    /**
     * @param errorCode a top-level 429 code of error codes 1.7
     * @param message the developer message (English, never shown to users, no contact data)
     * @param params the code's params from error codes 1.7 (for OTP_RESEND_TOO_SOON: maskedPhone, resendAvailableAt)
     * @param retryAfterSeconds whole seconds until a request may succeed; at least 1 is sent
     */
    public RetryLaterException(ErrorCode errorCode, String message, Map<String, Object> params, long retryAfterSeconds) {
        super(errorCode, message, params, null);
        this.retryAfterSeconds = Math.max(1, retryAfterSeconds);
    }

    /** Whole seconds until a request may succeed, at least 1: the {@code Retry-After} header's value. */
    public long retryAfterSeconds() {
        return retryAfterSeconds;
    }
}

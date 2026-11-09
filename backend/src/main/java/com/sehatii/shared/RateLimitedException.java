package com.sehatii.shared;

/** 429 RATE_LIMITED with Retry-After (S-5, NFR-SEC-04, log 16.4). Thrown by {@link RateLimiter}. */
public class RateLimitedException extends CodedException {

    private final long retryAfterSeconds;

    public RateLimitedException(String message, long retryAfterSeconds) {
        super(ErrorCode.RATE_LIMITED, message);
        this.retryAfterSeconds = Math.max(1, retryAfterSeconds);
    }

    /** Whole seconds until a request may succeed, at least 1: the {@code Retry-After} header's value. */
    public long retryAfterSeconds() {
        return retryAfterSeconds;
    }
}

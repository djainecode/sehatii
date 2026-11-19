package com.sehatii.shared;

import java.util.Map;

/**
 * 429 RATE_LIMITED with Retry-After (S-5, NFR-SEC-04, log 16.4). Thrown by {@link RateLimiter}. Since slice 1 it is
 * one kind of {@link RetryLaterException}, which carries the wait for the global handler.
 */
public class RateLimitedException extends RetryLaterException {

    public RateLimitedException(String message, long retryAfterSeconds) {
        super(ErrorCode.RATE_LIMITED, message, Map.of(), retryAfterSeconds);
    }
}

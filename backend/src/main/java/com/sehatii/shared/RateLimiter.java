package com.sehatii.shared;

import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import io.github.bucket4j.local.LocalBucketBuilder;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * The in-memory token buckets of log 16.4 (Bucket4j 8.20.0; S-5; NFR-SEC-04). A controller calls
 * {@link #consume(RateLimit, String)} before it validates the body, because rate limits come before Bean
 * Validation in permissions 1.8's order of checks (step 5 of 7). A refusal is a {@link RateLimitedException}, which
 * the global handler answers with 429 RATE_LIMITED and {@code Retry-After} (T-9004).
 *
 * <p>The buckets live in this process only, which is what log 16.4 decides for the monolith (they move to the
 * gateway at extraction). At most {@value #MAX_BUCKETS} keys are kept; the least recently used one is dropped
 * first, so a flood of new IPs can't grow memory without bound. Bucket4j measures time with the system clock, not
 * IF-19: a test of a limit waits for real or uses a fresh key.
 */
@Component
public class RateLimiter {

    static final int MAX_BUCKETS = 10_000;

    private final Map<String, Bucket> buckets = new LinkedHashMap<>(256, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Bucket> eldest) {
            return size() > MAX_BUCKETS;
        }
    };

    /** Takes one request from the limit's bucket for this key, or throws {@link RateLimitedException}. */
    public void consume(RateLimit limit, String key) {
        Bucket bucket;
        synchronized (buckets) {
            bucket = buckets.computeIfAbsent(limit.name() + ':' + key, k -> newBucket(limit));
        }
        ConsumptionProbe probe = bucket.tryConsumeAndReturnRemaining(1);
        if (!probe.isConsumed()) {
            long seconds = (probe.getNanosToWaitForRefill() + 999_999_999L) / 1_000_000_000L;
            throw new RateLimitedException(limit + " reached for this key", seconds);
        }
    }

    private static Bucket newBucket(RateLimit limit) {
        LocalBucketBuilder builder = Bucket.builder();
        for (RateLimit.Bandwidth b : limit.bandwidths()) {
            builder.addLimit(l -> l.capacity(b.capacity()).refillGreedy(b.capacity(), b.period()));
        }
        return builder.build();
    }
}

package com.sehatii.shared;

import java.time.Duration;
import java.util.List;

/**
 * The rate limits of log 16.4 and security summary 1.2, section 5 (NFR-SEC-04), each as one or more bandwidths
 * of a token bucket. The key a limit is counted per (an IP, an account id, a phone, an email) is the caller's
 * choice, named in each constant. The endpoints that call them come with their slices; step 7 builds the
 * mechanism and proves it on one endpoint (T-9004; CN-8 candidate C8-06).
 */
public enum RateLimit {

    LOGIN_PER_IP(new Bandwidth(5, Duration.ofMinutes(1))),                 // per IP
    LOGIN_PER_ACCOUNT(new Bandwidth(5, Duration.ofMinutes(1))),            // per account (email or phone typed)
    OTP_SEND_PER_PHONE(new Bandwidth(1, Duration.ofSeconds(60)),           // per phone: resend after 60 s,
            new Bandwidth(5, Duration.ofHours(1))),                        //   at most 5 per hour
    GUEST_BOOKING_PER_PHONE(new Bandwidth(3, Duration.ofHours(1))),        // per phone
    GUEST_BOOKING_PER_IP(new Bandwidth(10, Duration.ofHours(1))),          // per IP
    SEARCH_PER_IP(new Bandwidth(60, Duration.ofMinutes(1))),               // per IP
    PASSWORD_RESET_PER_EMAIL(new Bandwidth(3, Duration.ofHours(1))),       // per email
    PASSWORD_CHANGE_PER_ACCOUNT(new Bandwidth(5, Duration.ofMinutes(1))),  // per account (CN5-01)
    APPLICATION_PER_IP(new Bandwidth(3, Duration.ofHours(1))),             // per IP (CN3-03)
    EMAIL_VERIFICATION_PER_ACCOUNT(new Bandwidth(1, Duration.ofSeconds(60)), // per account: after 60 s,
            new Bandwidth(5, Duration.ofHours(1))),                        //   at most 5 per hour (CN4-06)
    ASSISTANT_PER_IP(new Bandwidth(10, Duration.ofMinutes(1)));            // per IP (ST*, CN4-08)

    /** {@code capacity} requests per {@code period}, refilled gradually (Bucket4j's greedy refill). */
    public record Bandwidth(int capacity, Duration period) {
    }

    private final List<Bandwidth> bandwidths;

    RateLimit(Bandwidth... bandwidths) {
        this.bandwidths = List.of(bandwidths);
    }

    public List<Bandwidth> bandwidths() {
        return bandwidths;
    }
}

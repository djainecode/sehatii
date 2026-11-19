package com.sehatii.identity.internal.domain;

import java.time.Duration;
import java.time.Instant;

/**
 * An OTP challenge and its machine, OT-01 to OT-05 (state diagrams 1.3; BR-04; CV-11; table
 * {@code identity.otp_challenge}, V003). Immutable: a transition returns the next value, and the application stores
 * it. The code itself is never here, only whether the code typed matched (HMAC-SHA-256 with the server key, S5-21 b).
 *
 * <ul>
 *   <li>OT-01 none to OPEN: {@link #open}, valid 5 minutes, a new code after 60 seconds.</li>
 *   <li>OT-02 OPEN to VERIFIED: the right code before {@code expiresAt}.</li>
 *   <li>OT-03 OPEN to OPEN: a wrong code with attempts left, {@code attempts} + 1.</li>
 *   <li>OT-04 OPEN to DEAD: the third wrong code.</li>
 *   <li>OT-05 OPEN to SUPERSEDED: a newer challenge for the same phone and purpose ({@link #supersede()}).</li>
 * </ul>
 * A verify on a challenge that isn't OPEN changes nothing (S9-09 A, decided 19 November 2026): DEAD answers
 * OTP_ATTEMPTS_EXCEEDED; SUPERSEDED and VERIFIED answer OTP_EXPIRED, as an unknown id does. An OPEN challenge past
 * its expiry answers OTP_EXPIRED and changes nothing either.
 */
public record Challenge(long id, OtpPurpose purpose, String phone, Instant expiresAt, Instant resendAvailableAt,
        int attempts, State state) {

    /** BR-04: a code is valid 5 minutes. */
    public static final Duration LIFETIME = Duration.ofMinutes(5);
    /** BR-04: a new code after 60 seconds. */
    public static final Duration RESEND_AFTER = Duration.ofSeconds(60);
    /** BR-04: 3 attempts, then the code is dead. */
    public static final int MAX_ATTEMPTS = 3;

    /** {@code otp_challenge_state_ck}. */
    public enum State { OPEN, VERIFIED, DEAD, SUPERSEDED }

    /** What a verify answers. */
    public enum Outcome {
        /** OT-02. */
        VERIFIED,
        /** OT-03: OTP_INVALID with {@code attemptsLeft}. */
        WRONG_CODE,
        /** OT-04 just now, or a challenge already DEAD: OTP_ATTEMPTS_EXCEEDED. */
        ATTEMPTS_EXCEEDED,
        /** Past its expiry, SUPERSEDED or VERIFIED: OTP_EXPIRED. */
        EXPIRED
    }

    /**
     * A verify's result: what to answer, the challenge to store, and whether it changed (nothing is written when it
     * didn't).
     */
    public record Verification(Outcome outcome, Challenge next, boolean changed) {

        /** For OTP_INVALID's {@code params.attemptsLeft}. */
        public int attemptsLeft() {
            return MAX_ATTEMPTS - next.attempts();
        }
    }

    /** OT-01: a new OPEN challenge at {@code now} (not stored yet, so its id is 0). */
    public static Challenge open(OtpPurpose purpose, String phone, Instant now) {
        return new Challenge(0, purpose, phone, now.plus(LIFETIME), now.plus(RESEND_AFTER), 0, State.OPEN);
    }

    /** OT-02 to OT-04, or nothing at all. */
    public Verification verify(boolean codeMatches, Instant now) {
        switch (state) {
            case DEAD:
                return new Verification(Outcome.ATTEMPTS_EXCEEDED, this, false);
            case VERIFIED:
            case SUPERSEDED:
                return new Verification(Outcome.EXPIRED, this, false);
            default:
                break;
        }
        if (!now.isBefore(expiresAt)) {
            return new Verification(Outcome.EXPIRED, this, false);
        }
        if (codeMatches) {
            return new Verification(Outcome.VERIFIED, with(attempts, State.VERIFIED), true);
        }
        int next = attempts + 1;
        if (next >= MAX_ATTEMPTS) {
            return new Verification(Outcome.ATTEMPTS_EXCEEDED, with(MAX_ATTEMPTS, State.DEAD), true);
        }
        return new Verification(Outcome.WRONG_CODE, with(next, State.OPEN), true);
    }

    /** OT-05: only an OPEN challenge is superseded; any other one stays as it is. */
    public Challenge supersede() {
        return state == State.OPEN ? with(attempts, State.SUPERSEDED) : this;
    }

    private Challenge with(int newAttempts, State newState) {
        return new Challenge(id, purpose, phone, expiresAt, resendAvailableAt, newAttempts, newState);
    }
}

package com.sehatii.identity.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/**
 * T-1401 to T-1405 (state diagrams 1.3, OT-01 to OT-05; BR-04; S9-09 A): the OTP challenge's machine, one test per
 * transition, with a fixed instant for "now".
 */
class ChallengeTests {

    private static final Instant T0 = Instant.parse("2026-11-20T09:00:00Z");

    private static Challenge open() {
        return Challenge.open(OtpPurpose.REGISTRATION, "+213667912345", T0);
    }

    @Test
    void t1401_aChallengeOpensValidFiveMinutesWithANewCodeAfterSixtySeconds() {
        Challenge c = open();
        assertThat(c.state()).isEqualTo(Challenge.State.OPEN);
        assertThat(c.attempts()).isZero();
        assertThat(c.expiresAt()).isEqualTo(T0.plus(Duration.ofMinutes(5)));
        assertThat(c.resendAvailableAt()).isEqualTo(T0.plusSeconds(60));
        assertThat(c.purpose()).isEqualTo(OtpPurpose.REGISTRATION);
    }

    @Test
    void t1402_theRightCodeBeforeTheExpiryVerifies() {
        Challenge.Verification v = open().verify(true, T0.plus(Duration.ofMinutes(5)).minusSeconds(1));
        assertThat(v.outcome()).isEqualTo(Challenge.Outcome.VERIFIED);
        assertThat(v.changed()).isTrue();
        assertThat(v.next().state()).isEqualTo(Challenge.State.VERIFIED);
        // at the expiry itself it's too late, and nothing changes
        Challenge.Verification late = open().verify(true, T0.plus(Duration.ofMinutes(5)));
        assertThat(late.outcome()).isEqualTo(Challenge.Outcome.EXPIRED);
        assertThat(late.changed()).isFalse();
        // a verified challenge can't be verified again (S9-09 A: OTP_EXPIRED, nothing written)
        Challenge.Verification again = v.next().verify(true, T0.plusSeconds(10));
        assertThat(again.outcome()).isEqualTo(Challenge.Outcome.EXPIRED);
        assertThat(again.changed()).isFalse();
    }

    @Test
    void t1403_aWrongCodeCountsAnAttemptAndStaysOpen() {
        Challenge.Verification first = open().verify(false, T0.plusSeconds(5));
        assertThat(first.outcome()).isEqualTo(Challenge.Outcome.WRONG_CODE);
        assertThat(first.next().state()).isEqualTo(Challenge.State.OPEN);
        assertThat(first.next().attempts()).isEqualTo(1);
        assertThat(first.attemptsLeft()).isEqualTo(2);
        Challenge.Verification second = first.next().verify(false, T0.plusSeconds(6));
        assertThat(second.outcome()).isEqualTo(Challenge.Outcome.WRONG_CODE);
        assertThat(second.attemptsLeft()).isEqualTo(1);
    }

    @Test
    void t1404_theThirdWrongCodeKillsTheChallenge() {
        Challenge c = open().verify(false, T0).next().verify(false, T0).next();
        Challenge.Verification third = c.verify(false, T0.plusSeconds(1));
        assertThat(third.outcome()).isEqualTo(Challenge.Outcome.ATTEMPTS_EXCEEDED);
        assertThat(third.changed()).isTrue();
        assertThat(third.next().state()).isEqualTo(Challenge.State.DEAD);
        assertThat(third.next().attempts()).isEqualTo(Challenge.MAX_ATTEMPTS);
        // dead stays dead, even with the right code, and nothing more is written (S9-09 A)
        Challenge.Verification after = third.next().verify(true, T0.plusSeconds(2));
        assertThat(after.outcome()).isEqualTo(Challenge.Outcome.ATTEMPTS_EXCEEDED);
        assertThat(after.changed()).isFalse();
    }

    @Test
    void t1405_aNewCodeSupersedesTheOpenChallenge() {
        Challenge superseded = open().supersede();
        assertThat(superseded.state()).isEqualTo(Challenge.State.SUPERSEDED);
        Challenge.Verification v = superseded.verify(true, T0.plusSeconds(1));
        assertThat(v.outcome()).as("S9-09 A: SUPERSEDED answers OTP_EXPIRED").isEqualTo(Challenge.Outcome.EXPIRED);
        assertThat(v.changed()).isFalse();
        // only an OPEN challenge is superseded
        Challenge verified = open().verify(true, T0).next();
        assertThat(verified.supersede().state()).isEqualTo(Challenge.State.VERIFIED);
    }
}

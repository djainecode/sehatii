package com.sehatii.identity.internal.application;

import com.sehatii.identity.internal.domain.Challenge;
import com.sehatii.identity.internal.domain.OtpLimits;
import com.sehatii.identity.internal.domain.OtpPurpose;
import com.sehatii.identity.internal.domain.Phones;
import com.sehatii.identity.internal.persistence.OtpChallengeStore;
import com.sehatii.shared.ErrorCode;
import com.sehatii.shared.RetryLaterException;
import com.sehatii.shared.SmsGateway;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The OTP machine's application side, shared by the three flows of CV-11 (registration in D1; the guest booking and
 * the manage gate in D4): the limits, OT-01 with OT-05 and the SMS (NT-16 through IF-17), and OT-02 to OT-04.
 *
 * <p>Every method runs inside its caller's transaction ({@code MANDATORY}), because what follows a verify (the
 * account, a proof, a session) must commit or roll back with it, and because the phone's lock must last from the
 * limit check to the insert. A refused verify ({@link OtpRefusedException}) doesn't roll back, so the attempt it
 * counted stays counted.
 *
 * <p>D4 turns the part scheduling needs into IF-04 ({@code OtpService} in identity's public package, module map 1.2).
 * Until then this class is internal.
 */
@Service
public class OtpChallengeService {

    /** What EP-006, EP-017 and EP-019 answer (contract 1.1, {@code OtpChallenge}). */
    public record Started(String challengeId, String maskedPhone, Instant expiresAt, Instant resendAvailableAt) {
    }

    private final OtpChallengeStore store;
    private final OtpCodes codes;
    private final SmsGateway sms;

    OtpChallengeService(OtpChallengeStore store, OtpCodes codes, SmsGateway sms) {
        this.store = store;
        this.codes = codes;
        this.sms = sms;
    }

    /**
     * Takes the phone's lock, then applies OT-01's guard (BR-04): 429 OTP_RESEND_TOO_SOON within 60 seconds of the
     * latest challenge for this phone and purpose, with {@code maskedPhone} and {@code resendAvailableAt} (RV-01), or
     * 429 OTP_RATE_LIMITED past 5 per hour for the number, whatever the purpose; both with {@code Retry-After}.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void lockAndCheckLimits(String phoneE164, OtpPurpose purpose, Instant now) {
        store.lockPhone(phoneE164);
        Optional<OtpLimits.Refusal> refusal = OtpLimits.check(now, store.latestResendAvailableAt(phoneE164, purpose),
                store.createdSince(phoneE164, now.minus(OtpLimits.WINDOW)));
        if (refusal.isEmpty()) {
            return;
        }
        OtpLimits.Refusal r = refusal.get();
        if (r.kind() == OtpLimits.Kind.RESEND_TOO_SOON) {
            throw new RetryLaterException(ErrorCode.OTP_RESEND_TOO_SOON, "new code requested within 60 seconds",
                    Map.of("maskedPhone", Phones.mask(phoneE164), "resendAvailableAt", r.availableAt().toString()),
                    r.retryAfterSeconds());
        }
        throw new RetryLaterException(ErrorCode.OTP_RATE_LIMITED, OtpLimits.PER_HOUR + " codes per hour reached for"
                + " this number", Map.of(), r.retryAfterSeconds());
    }

    /**
     * OT-05 then OT-01: older OPEN challenges for this phone and purpose become SUPERSEDED, a new one is stored, and its
     * code goes out as NT-16 through IF-17 in the given language. The code exists only in this method and in the SMS:
     * never in an event, a delivery row or a log line (OP-09; T-2117, T-9003). Call {@link #lockAndCheckLimits}
     * first, in the same transaction.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Started open(OtpPurpose purpose, String phoneE164, Long contextAppointmentId, String registrationPayloadJson,
            String language, Instant now) {
        store.supersedeOpen(phoneE164, purpose, now);
        Challenge challenge = Challenge.open(purpose, phoneE164, now);
        String handle = codes.newHandle();
        byte[] handleHash = codes.handleHash(handle).orElseThrow();
        String code = codes.newCode();
        store.insert(challenge, handleHash, codes.codeHash(handleHash, code), contextAppointmentId,
                registrationPayloadJson, now);
        sms.send(phoneE164, OtpMessages.text(language, code));
        return new Started(handle, Phones.mask(phoneE164), challenge.expiresAt(), challenge.resendAvailableAt());
    }

    /**
     * OT-02 to OT-04 on the challenge with this handle and purpose; the verified row on success. Otherwise it stores
     * what changed and throws {@link OtpRefusedException}: OTP_INVALID with {@code attemptsLeft}, OTP_ATTEMPTS_EXCEEDED,
     * or OTP_EXPIRED, which is also the answer for an unknown handle or a challenge of another purpose (S9-09 A).
     */
    @Transactional(propagation = Propagation.MANDATORY, noRollbackFor = OtpRefusedException.class)
    public OtpChallengeStore.Row verify(OtpPurpose purpose, String challengeId, String code, Instant now) {
        Optional<OtpChallengeStore.Row> found = codes.handleHash(challengeId).flatMap(store::lockByHash)
                .filter(row -> row.challenge().purpose() == purpose);
        if (found.isEmpty()) {
            throw new OtpRefusedException(ErrorCode.OTP_EXPIRED, "no such challenge", Map.of());
        }
        OtpChallengeStore.Row row = found.get();
        Challenge.Verification verification = row.challenge()
                .verify(codes.matches(row.codeHash(), row.challengeHash(), code), now);
        if (verification.changed()) {
            store.update(verification.next(), now);
        }
        switch (verification.outcome()) {
            case VERIFIED:
                return new OtpChallengeStore.Row(verification.next(), row.codeHash(), row.challengeHash(),
                        row.registrationPayload());
            case WRONG_CODE:
                throw new OtpRefusedException(ErrorCode.OTP_INVALID, "wrong code for challenge " + row.challenge().id(),
                        Map.of("attemptsLeft", verification.attemptsLeft()));
            case ATTEMPTS_EXCEEDED:
                throw new OtpRefusedException(ErrorCode.OTP_ATTEMPTS_EXCEEDED, "challenge " + row.challenge().id()
                        + " dead after " + Challenge.MAX_ATTEMPTS + " wrong codes", Map.of());
            default:
                throw new OtpRefusedException(ErrorCode.OTP_EXPIRED, "challenge " + row.challenge().id()
                        + " expired or no longer open", Map.of());
        }
    }
}

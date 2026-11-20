package com.sehatii.identity.internal.application;

import com.sehatii.identity.GuestSession;
import com.sehatii.identity.GuestSessions;
import com.sehatii.identity.internal.domain.OpaqueTokens;
import com.sehatii.identity.internal.domain.OtpPurpose;
import com.sehatii.identity.internal.domain.Phones;
import com.sehatii.identity.internal.persistence.OtpChallengeStore;
import com.sehatii.identity.internal.persistence.OtpProofStore;
import com.sehatii.shared.Clock;
import com.sehatii.shared.ErrorCode;
import com.sehatii.shared.InvalidFieldsException;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The guest OTP calls identity serves (CV-11): EP-017 and EP-018, the guest booking's phone and its proof; and EP-020,
 * the manage gate's verify, which opens the guest session. EP-019, the manage gate's start, is scheduling's: it
 * resolves the manage token and calls IF-04 (OtpChallengeService).
 *
 * <p>The order of checks follows EP-006 and EP-007 (permissions 1.8, section 1): the controller refuses an account
 * session where the matrix does (EP-017, EP-018), then the limits (EP-017, when the phone can be read), then the
 * fields, then the challenge.
 */
@Service
public class GuestOtpService {

    /** CV-11, CN4-04: the guest booking proof lives 10 minutes. */
    public static final Duration PROOF_LIFETIME = Duration.ofMinutes(10);

    /** S-3, log 4.6: the guest session lives 30 minutes from the code, with no refresh. */
    public static final Duration SESSION_LIFETIME = Duration.ofMinutes(30);

    /** What EP-018 answers (contract 1.1, {@code OtpProof}). */
    public record Proof(String otpProof, Instant proofExpiresAt) {
    }

    private static final Logger log = LoggerFactory.getLogger(GuestOtpService.class);

    private final OtpChallengeService otp;
    private final OtpProofStore proofs;
    private final GuestSessions sessions;
    private final Clock clock;

    GuestOtpService(OtpChallengeService otp, OtpProofStore proofs, GuestSessions sessions, Clock clock) {
        this.otp = otp;
        this.proofs = proofs;
        this.sessions = sessions;
        this.clock = clock;
    }

    /** EP-017: the limits when the phone reads, then the field, then OT-01 (with OT-05) and NT-16. */
    @Transactional
    public OtpChallengeService.Started startBooking(String typedPhone, String language) {
        Instant now = clock.now().truncatedTo(ChronoUnit.SECONDS);
        Optional<String> phone = Phones.normalize(typedPhone);
        if (phone.isPresent()) {
            otp.lockAndCheckLimits(phone.get(), OtpPurpose.GUEST_BOOKING, now);
        }
        if (typedPhone == null || typedPhone.isBlank()) {
            throw new InvalidFieldsException(List.of(InvalidFieldsException.field("phone", ErrorCode.REQUIRED)));
        }
        if (phone.isEmpty()) {
            throw new InvalidFieldsException(List.of(
                    InvalidFieldsException.field("phone", ErrorCode.PHONE_NOT_ACCEPTED)));
        }
        return otp.open(OtpPurpose.GUEST_BOOKING, phone.get(), null, null, language, now);
    }

    /**
     * EP-018: OT-02 to OT-04 on a GUEST_BOOKING challenge, then on OT-02 a new proof for its phone, valid 10 minutes.
     * The proof is stored as its hash only; EP-111 consumes it in slice 7.
     */
    @Transactional(noRollbackFor = OtpRefusedException.class)
    public Proof verifyBooking(String challengeId, String code) {
        OtpFields.check(challengeId, code);
        Instant now = clock.now().truncatedTo(ChronoUnit.SECONDS);
        OtpChallengeStore.Row verified = otp.verify(OtpPurpose.GUEST_BOOKING, challengeId, code, now);
        String token = OpaqueTokens.newToken();
        Instant expiresAt = now.plus(PROOF_LIFETIME);
        long proofId = proofs.insert(OpaqueTokens.hashOf(token), verified.challenge().phone(), expiresAt, now);
        log.info("Guest OTP (EP-018): challenge {} verified, proof {} issued", verified.challenge().id(), proofId);
        return new Proof(token, expiresAt);
    }

    /**
     * EP-020: OT-02 to OT-04 on a GUEST_MANAGE challenge, then on OT-02 a guest session for the challenge's context
     * appointment, valid 30 minutes. Identity never reads the appointment: its id comes from the challenge (module map
     * 1.2, section 5; S5-03, S5-04).
     */
    @Transactional(noRollbackFor = OtpRefusedException.class)
    public GuestSession verifyManage(String challengeId, String code) {
        OtpFields.check(challengeId, code);
        Instant now = clock.now().truncatedTo(ChronoUnit.SECONDS);
        OtpChallengeStore.Row verified = otp.verify(OtpPurpose.GUEST_MANAGE, challengeId, code, now);
        long appointmentId = verified.contextAppointmentId();
        GuestSession session = sessions.issue(Set.of(appointmentId), now.plus(SESSION_LIFETIME));
        log.info("Guest manage gate (EP-020): challenge {} verified, guest session for appointment {}",
                verified.challenge().id(), appointmentId);
        return session;
    }
}

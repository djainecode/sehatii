package com.sehatii.identity;

/**
 * IF-04 (module map 1.2, section 3; CV-11; S5-03): the OTP, for scheduling. Slice 1 needs the manage gate's start
 * (EP-019); slice 7's D2 adds checking and consuming a guest booking proof (EP-111; migrations notes 1.3, section 4).
 *
 * <p>Runs inside the caller's transaction, which must exist: the phone's lock lasts from the limit check to the
 * insert, so two starts for one phone can't both pass BR-04's limits.
 */
public interface OtpService {

    /**
     * OT-01 for the manage gate of one appointment: BR-04's limits for the phone (429 OTP_RESEND_TOO_SOON with
     * {@code maskedPhone} and {@code resendAvailableAt}, or 429 OTP_RATE_LIMITED, both with {@code Retry-After}), then
     * OT-05 on the OPEN manage challenges of the same phone and appointment, a new challenge with the appointment as
     * its context, and the code by SMS (NT-16) in the given language.
     *
     * @param phoneE164 the phone of the appointment's patient profile (IF-03)
     * @param language {@code ar}, {@code fr} or {@code en}, the language of the screen that asked (CV-13)
     */
    OtpChallengeStarted startGuestManage(String phoneE164, long appointmentId, String language);

    /**
     * CV-11: the proof exists, was issued for this phone, hasn't expired on IF-19's clock and hasn't been consumed;
     * otherwise 400 OTP_PROOF_INVALID, one answer for every reason. Nothing changes: a booking refused after this check
     * leaves the proof usable (CV-11).
     */
    void checkProof(String otpProof, String phoneE164);

    /**
     * CV-11: consumes the proof for the appointment just inserted, in the booking's transaction, as an update that must
     * touch one row (unconsumed, unexpired). Zero rows means another booking used it first: 400 OTP_PROOF_INVALID, and
     * the booking's transaction rolls back (migrations notes 1.3, section 4). The names and arguments are class
     * diagrams 1.2's.
     */
    void consumeProof(String otpProof, long appointmentId);
}

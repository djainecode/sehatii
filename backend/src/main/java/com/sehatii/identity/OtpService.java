package com.sehatii.identity;

/**
 * IF-04 (module map 1.2, section 3; CV-11; S5-03): the OTP, for scheduling. Slice 1 needs the manage gate's start
 * (EP-019); checking and consuming a guest booking proof come with EP-111 in slice 7.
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
}

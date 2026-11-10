package com.sehatii.shared;

/**
 * IF-17, the outbound SMS (module map 1.2, section 3; log 4.7, 9.7; OP-09): send one SMS, nothing comes back.
 *
 * <p>In the shared kernel so the caller (identity, for the OTP from slice 1) never depends on notification, which
 * implements it (rule N-1: the one call into notification that isn't an event). In v1 the implementation is
 * notification's simulated adapter: the message goes into the in-memory list of the SMS panel (S5-20 A, EP-021)
 * and nowhere else. A real provider replaces that adapter behind the same interface (log 9.7).
 *
 * <p>The text may hold an OTP code, so it never travels in an event or a delivery row (OP-09), and nothing logs it
 * outside the development profile (log 9.7, 16.9; T-9003).
 */
public interface SmsGateway {

    /**
     * Sends one SMS.
     *
     * @param phoneE164 the recipient in E.164, already normalized by BR-03 (for example {@code +213550123456})
     * @param text the message, at most 500 characters (contract 1.1, {@code SimulatedSms.text})
     */
    void send(String phoneE164, String text);
}

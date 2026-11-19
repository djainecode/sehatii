package com.sehatii.identity;

/**
 * EV-04 EmailVerificationRequested (module map 1.2, section 4; S5-02 B, S5-08 a): an account needs NT-14, the
 * email-verification email, because it was just registered (AC-01, EP-007) or asked for a resend (EP-012, at risk).
 * Only the account id travels: the link's row already exists, and notification mints its token through IF-06 when it
 * renders the email, so no token rests in the event publication table (rule N-3).
 *
 * <p>Slice 1's D3 adds notification's listener. Until then nothing listens, so nothing is stored or sent, and an
 * account registered before D3 keeps an unsent EMAIL_VERIFICATION link (dev databases only).
 *
 * @param accountId the account whose email is to be verified
 */
public record EmailVerificationRequested(long accountId) {
}

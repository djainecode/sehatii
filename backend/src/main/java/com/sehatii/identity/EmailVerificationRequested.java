package com.sehatii.identity;

/**
 * EV-04 EmailVerificationRequested (module map 1.2, section 4; S5-02 B, S5-08 a; S9-12): an account needs NT-14, the
 * email-verification email, because it was just registered (AC-01, EP-007) or asked for a resend (EP-012, at risk).
 * Only ids travel. The link's row already exists, and notification mints its token through IF-06
 * ({@link AccountLinks#mint}) when it renders the email, so no token rests in the event publication table (rule N-3).
 * The link id is the one IF-06 needs, as EV-05 and EV-06 carry theirs.
 *
 * @param accountId the account whose email is to be verified
 * @param linkId the EMAIL_VERIFICATION link issued with the event
 */
public record EmailVerificationRequested(long accountId, long linkId) {
}

package com.sehatii.identity;

/**
 * EV-06 AccountSetupLinkIssued (module map 1.2, section 4; S5-02 B, S5-08): a doctor or admin account was given an
 * ACCOUNT_SETUP link, so notification sends its setup email (NT-11 for a doctor, NT-12 for an admin). Only ids and the
 * role travel. The link's row already exists, and notification mints its token through IF-06
 * ({@link AccountLinks#mint}) when it renders the email, so no token rests in the event publication table (rule N-3).
 *
 * <p>Slice 3's approval (EP-054, AC-02) publishes it with role DOCTOR.
 *
 * @param accountId the account to set up
 * @param role the account's role: DOCTOR or ADMIN
 * @param linkId the ACCOUNT_SETUP link issued with the event
 */
public record AccountSetupLinkIssued(long accountId, String role, long linkId) {
}

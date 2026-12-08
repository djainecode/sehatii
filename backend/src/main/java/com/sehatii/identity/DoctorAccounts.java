package com.sehatii.identity;

import java.time.Instant;
import java.util.Collection;
import java.util.Map;
import java.util.function.LongPredicate;

/**
 * IF-02 {@code DoctorAccounts} (module map 1.2; class diagrams 1.2, section 9): doctor accounts, which practitioner
 * asks identity for. The doctor seed builds the interface with one method, {@link #ensureSeededDoctor}, which isn't
 * among class diagrams 1.2's methods (a CN-9 line). Slice 3 adds IF-02's own methods ({@code checkFree},
 * {@code createDoctorAccount}, {@code renameDoctor}, {@code setupLink}); its D1 adds {@link #checkFree}, its D2
 * {@link #setupLinks}, class diagrams 1.2's {@code setupLink} for several accounts at once (a CN-9 line), its D3
 * {@link #createDoctorAccount}.
 */
public interface DoctorAccounts {

    /**
     * IF-02 {@code checkFree} (SQ-06; FR-DOC-03; BR-02): whether no account has this email (compared without case)
     * and none has this phone. EP-050 asks it before an application is stored, EP-052 when an application is read
     * (S4-49), EP-054 again inside the approval (S4-50). Read-only; in the caller's transaction when there is one.
     *
     * @param phoneE164 the phone as {@link AccountPhones#normalize} gives it
     */
    Availability checkFree(String email, String phoneE164);

    /** {@link #checkFree}'s answer. */
    record Availability(boolean emailFree, boolean phoneFree) {
    }

    /**
     * IF-02 {@code createDoctorAccount} (SQ-06; AC-02; FR-DOC-05, FR-DOC-06): the account of an approved doctor, in
     * the caller's transaction, so a refused approval leaves nothing. Role DOCTOR, active, with no password and its
     * setup pending; the email isn't verified yet (the setup link verifies it, AC-04). S5-28 A's channel choices, and
     * an ACCOUNT_SETUP link valid 7 days (BR-06) with no token yet; EV-06 {@link AccountSetupLinkIssued} carries the
     * link's id to notification, which mints the token when it sends NT-11 (S5-02 B).
     *
     * <p>The caller has checked the email and the phone ({@link #checkFree}); if another account takes either in the
     * meantime, the insert fails on {@code account_email_uq} or {@code account_phone_uq}, which answer EMAIL_TAKEN and
     * PHONE_TAKEN.
     *
     * @return the new account's id
     */
    long createDoctorAccount(NewDoctorAccount account);

    /**
     * {@link #createDoctorAccount}'s data, as the application holds it: the names, the email, the phone (E.164) and
     * the language ({@code ar}, {@code fr} or {@code en}) of the account and of its emails.
     */
    record NewDoctorAccount(String firstName, String familyName, String email, String phone, String language) {
    }

    /**
     * IF-02 {@code setupLink} for several accounts (ADM-02's {@code setupLinkSentAt} and {@code setupLinkExpiresAt},
     * ADM-03's {@code setup}; EP-051, EP-052): for each account that exists, whether its setup is still pending
     * (a doctor or admin who hasn't set a password through the setup link yet), and, while it is, when the live
     * ACCOUNT_SETUP link was issued and when it expires (both null when there is no live link). Read-only.
     */
    Map<Long, SetupLinkView> setupLinks(Collection<Long> accountIds);

    /** {@link #setupLinks}'s answer for one account (contract 1.1, {@code SetupLinkStatus}). */
    record SetupLinkView(boolean pending, Instant sentAt, Instant expiresAt) {
    }

    /**
     * The doctor seed only (S9-21 A, S9-22 B): make sure the account of a seeded doctor exists, in the caller's
     * transaction, and say what was done.
     * <ul>
     * <li>No account has the email: one is created with role DOCTOR, active, the email verified and set up, the
     * password hashed from {@code password}, and S5-28 A's channel choices; no link, no event, no message (as AC-07
     * does for the first admin). Refused if another account already has the phone (BR-02).</li>
     * <li>A DOCTOR account has the email and {@code hasProfile} says it has no doctor profile: it's adopted. Its
     * password becomes {@code password}, it's made active, verified and set up; its names and phone are kept.</li>
     * <li>Anything else (another role, or a DOCTOR account that already has a profile): refused, nothing written.</li>
     * </ul>
     *
     * @param hasProfile asked with the existing account's id; true if practitioner already has a profile for it
     */
    SeededDoctorAccount ensureSeededDoctor(SeedDoctor doctor, String password, LongPredicate hasProfile);

    /** A seeded doctor's account data: names, email, phone (E.164) and language ({@code ar}, {@code fr}, {@code en}). */
    record SeedDoctor(String firstName, String familyName, String email, String phone, String language) {
    }

    /** What {@link #ensureSeededDoctor} did. {@code accountId} is null when refused; {@code reason} only then. */
    record SeededDoctorAccount(Outcome outcome, Long accountId, String reason) {

        public enum Outcome {
            CREATED, ADOPTED, REFUSED
        }

        public boolean refused() {
            return outcome == Outcome.REFUSED;
        }
    }
}

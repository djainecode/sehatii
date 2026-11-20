package com.sehatii.identity.internal.domain;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;

/**
 * What a registration waits with between EP-006 and EP-007 (S4-6; CV-11; security summary 1.2, section 7): the
 * checked details and the bcrypt hash of the chosen password, held as {@code otp_challenge.registration_payload}
 * (jsonb) on the REGISTRATION challenge. Never the plain password. On OT-02 the account is created from it (AC-01).
 *
 * <p>The phone is already in E.164 (BR-03), the names are trimmed, the email is trimmed and kept as typed (its
 * uniqueness ignores case, {@code account_email_uq}), and the birth date is ISO {@code yyyy-MM-dd} or null.
 */
public record PatientRegistration(String firstName, String familyName, String phone, String email, String language,
        String birthDate, String passwordHash) {

    /** BR-05: the email-verification link is valid 24 hours ({@link LinkKind#EMAIL_VERIFICATION}). */
    public static final Duration VERIFICATION_LINK_LIFETIME = LinkKind.EMAIL_VERIFICATION.lifetime();

    /** The birth date, or null. */
    public LocalDate birthDateValue() {
        return birthDate == null ? null : LocalDate.parse(birthDate);
    }

    /** When the EMAIL_VERIFICATION link issued at {@code now} expires (BR-05). */
    public static Instant verificationLinkExpiry(Instant now) {
        return now.plus(VERIFICATION_LINK_LIFETIME);
    }
}

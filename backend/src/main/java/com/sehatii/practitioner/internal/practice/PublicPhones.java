package com.sehatii.practitioner.internal.practice;

import com.google.i18n.phonenumbers.NumberParseException;
import com.google.i18n.phonenumbers.PhoneNumberUtil;
import com.google.i18n.phonenumbers.PhoneNumberUtil.PhoneNumberFormat;
import com.google.i18n.phonenumbers.Phonenumber.PhoneNumber;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * The doctor's public contact number (EP-061; FR-DOC-14; contract 1.1, {@code PracticeProfileUpdate.publicPhone}:
 * "Mobile or landline as typed; the phone library decides (BR-03)"). Unlike an account's phone (identity's BR-03
 * check, mobiles only), a landline is accepted. The library (libphonenumber 9.0.42, pinned) must report the number as
 * valid for Algeria; it's stored in E.164, which V004's {@code doctor_profile_public_phone_ck} checks
 * ({@code +213} and 8 or 9 digits). Anything else is PHONE_NOT_ACCEPTED.
 */
public final class PublicPhones {

    private static final PhoneNumberUtil LIBRARY = PhoneNumberUtil.getInstance();
    private static final Pattern STORED = Pattern.compile("^\\+213[0-9]{8,9}$");
    /** The contract's limit for the typed value. */
    static final int MAX_TYPED = 20;

    private PublicPhones() {
    }

    /** The number in E.164 if it's a valid Algerian mobile or landline, else empty. Never throws. */
    public static Optional<String> normalize(String typed) {
        if (typed == null || typed.isBlank() || typed.length() > MAX_TYPED) {
            return Optional.empty();
        }
        try {
            PhoneNumber number = LIBRARY.parse(typed, "DZ");
            if (number.getCountryCode() != 213 || !LIBRARY.isValidNumberForRegion(number, "DZ")) {
                return Optional.empty();
            }
            String e164 = LIBRARY.format(number, PhoneNumberFormat.E164);
            return STORED.matcher(e164).matches() ? Optional.of(e164) : Optional.empty();
        } catch (NumberParseException e) {
            return Optional.empty();
        }
    }
}

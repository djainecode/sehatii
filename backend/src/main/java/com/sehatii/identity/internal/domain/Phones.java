package com.sehatii.identity.internal.domain;

import com.google.i18n.phonenumbers.NumberParseException;
import com.google.i18n.phonenumbers.PhoneNumberUtil;
import com.google.i18n.phonenumbers.PhoneNumberUtil.PhoneNumberFormat;
import com.google.i18n.phonenumbers.PhoneNumberUtil.PhoneNumberType;
import com.google.i18n.phonenumbers.Phonenumber.PhoneNumber;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * BR-03 and log 4.8: the phones Sehatii accepts are Algerian mobiles, stored in E.164 ({@code +213} and 9 digits).
 *
 * <p>Two halves, in this order:
 * <ol>
 *   <li>spaces, dashes and dots are stripped, and the shape is checked: 05, 06 or 07 followed by 8 digits, or the
 *       same number after {@code +213} or {@code 00213} without its leading zero (contract 1.1, {@code PhoneInput});</li>
 *   <li>the phone-number library (libphonenumber 9.0.42, pinned) must report the number as valid for Algeria and of
 *       type MOBILE. A number with the right shape and a prefix the library doesn't know (057 and 075 in 9.0.42's
 *       metadata) is refused.</li>
 * </ol>
 * Every phone used for an OTP or a login goes through {@link #normalize(String)}; anything it refuses is
 * PHONE_NOT_ACCEPTED on a form (error codes 1.7). T-1515.
 */
public final class Phones {

    private static final PhoneNumberUtil LIBRARY = PhoneNumberUtil.getInstance();
    private static final Pattern SEPARATORS = Pattern.compile("[\\s.\\-]");
    private static final Pattern NATIONAL = Pattern.compile("^0[5-7][0-9]{8}$");
    private static final Pattern INTERNATIONAL = Pattern.compile("^\\+213[5-7][0-9]{8}$");
    private static final Pattern IDD = Pattern.compile("^00213[5-7][0-9]{8}$");
    /** Long enough for any accepted form with separators; anything longer is refused before any parsing. */
    static final int MAX_TYPED = 30;

    private Phones() {
    }

    /** The phone in E.164 if BR-03 accepts it, else empty. Never throws. */
    public static Optional<String> normalize(String typed) {
        if (typed == null || typed.length() > MAX_TYPED) {
            return Optional.empty();
        }
        String compact = SEPARATORS.matcher(typed).replaceAll("");
        String international;
        if (NATIONAL.matcher(compact).matches()) {
            international = "+213" + compact.substring(1);
        } else if (INTERNATIONAL.matcher(compact).matches()) {
            international = compact;
        } else if (IDD.matcher(compact).matches()) {
            international = "+" + compact.substring(2);
        } else {
            return Optional.empty();
        }
        try {
            PhoneNumber number = LIBRARY.parse(international, "DZ");
            if (!LIBRARY.isValidNumberForRegion(number, "DZ")
                    || LIBRARY.getNumberType(number) != PhoneNumberType.MOBILE) {
                return Optional.empty();
            }
            String e164 = LIBRARY.format(number, PhoneNumberFormat.E164);
            return INTERNATIONAL.matcher(e164).matches() ? Optional.of(e164) : Optional.empty();
        } catch (NumberParseException e) {
            return Optional.empty();
        }
    }

    /**
     * The masked form the screens show (CV-14 {@code maskedPhone}; CV-11's example {@code +213 5•• •• •• 56}): the
     * country code, the first digit of the national number, then only the last two digits.
     */
    public static String mask(String e164) {
        if (e164 == null || !INTERNATIONAL.matcher(e164).matches()) {
            throw new IllegalArgumentException("not an accepted E.164 phone");
        }
        String national = e164.substring(4);
        return "+213 " + national.charAt(0) + "•• •• •• " + national.substring(7);
    }
}

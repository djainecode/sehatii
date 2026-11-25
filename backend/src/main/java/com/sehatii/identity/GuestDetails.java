package com.sehatii.identity;

import com.sehatii.identity.internal.domain.Emails;
import com.sehatii.identity.internal.domain.Phones;
import com.sehatii.shared.ErrorCode;
import com.sehatii.shared.InvalidFieldsException;
import com.sehatii.shared.Problem;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * A guest's details for IF-03's {@code createGuestProfile} (class diagrams 1.2: names, verified phone, email,
 * language), and how identity reads them for the guest booking (EP-111, slice 7's D2): the phone of BR-03 and log 4.8
 * (PHONE_NOT_ACCEPTED), the names and the email of contract 1.1 ({@code PersonName}, {@code Email}), checked by the same
 * rules as registration (EP-006), and the masked email of the answer (A-5). Scheduling owns EP-111; the rules for a
 * person's details stay identity's.
 */
public record GuestDetails(String firstName, String familyName, String phoneE164, String email, String language) {

    /** Contract 1.1, {@code PersonName} and {@code Email} (as RegistrationService). */
    static final int MAX_NAME = 60;
    static final int MAX_EMAIL = 254;
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    /**
     * The details after the checks (trimmed names, the phone in E.164, the email or null, the language as given; a
     * value is null where it has a problem), and every problem found.
     */
    public record Checked(GuestDetails details, List<Problem.FieldProblem> problems) {
    }

    /** The phone in E.164 if BR-03 accepts it, else empty. Never throws. */
    public static Optional<String> normalizePhone(String typed) {
        return Phones.normalize(typed);
    }

    /** The masked email of the answer (the first character, three bullets, the domain); null stays null. */
    public static String maskEmail(String email) {
        return email == null ? null : Emails.mask(email);
    }

    /**
     * The names (REQUIRED, TOO_LONG), the phone (REQUIRED, PHONE_NOT_ACCEPTED) and the optional email (TOO_LONG,
     * INVALID_FORMAT), under these field names. Names and email are trimmed; a blank email counts as none.
     */
    public static Checked check(String firstName, String familyName, String phone, String email, String language) {
        List<Problem.FieldProblem> problems = new ArrayList<>();
        String first = name("firstName", firstName, problems);
        String family = name("familyName", familyName, problems);
        String e164 = null;
        if (phone == null || phone.isBlank()) {
            problems.add(InvalidFieldsException.field("phone", ErrorCode.REQUIRED));
        } else {
            e164 = Phones.normalize(phone).orElse(null);
            if (e164 == null) {
                problems.add(InvalidFieldsException.field("phone", ErrorCode.PHONE_NOT_ACCEPTED));
            }
        }
        String mail = email == null || email.isBlank() ? null : email.strip();
        if (mail != null && mail.length() > MAX_EMAIL) {
            problems.add(InvalidFieldsException.field("email", ErrorCode.TOO_LONG,
                    Map.of("max", MAX_EMAIL, "unit", "CHARACTERS")));
        } else if (mail != null && !EMAIL.matcher(mail).matches()) {
            problems.add(InvalidFieldsException.field("email", ErrorCode.INVALID_FORMAT));
        }
        return new Checked(new GuestDetails(first, family, e164, mail, language), List.copyOf(problems));
    }

    private static String name(String field, String value, List<Problem.FieldProblem> problems) {
        String trimmed = value == null ? null : value.strip();
        if (trimmed == null || trimmed.isEmpty()) {
            problems.add(InvalidFieldsException.field(field, ErrorCode.REQUIRED));
            return null;
        }
        if (trimmed.length() > MAX_NAME) {
            problems.add(InvalidFieldsException.field(field, ErrorCode.TOO_LONG,
                    Map.of("max", MAX_NAME, "unit", "CHARACTERS")));
        }
        return trimmed;
    }
}

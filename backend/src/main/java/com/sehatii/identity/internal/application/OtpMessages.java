package com.sehatii.identity.internal.application;

import java.util.Map;

/**
 * NT-16, the phone OTP (notification catalog 1.1, sections 3 to 5; template key {@code OTP_CODE.PHONE}, rendered by
 * identity). It isn't an event: identity calls IF-17 itself, and the code never travels in an event or a delivery
 * row (OP-09), so there is no retry: the person asks for a new code.
 *
 * <p>One text per language (log 9.4), the language of the screen that asked for the code: the registration's language
 * (EP-006), and the request's {@code Accept-Language} for the guest flows (EP-017, EP-019; CV-13). Each fits one SMS:
 * at most 160 GSM characters in Latin script, or 70 in Arabic (catalog section 5). The code keeps Latin digits in
 * Arabic so it can be copied as typed.
 */
public final class OtpMessages {

    /** The placeholder each template carries once. */
    static final String CODE = "{code}";

    static final Map<String, String> TEMPLATES = Map.of(
            "en", "Sehatii: your code is {code}. It expires in 5 minutes.",
            "fr", "Sehatii : votre code est {code}. Il expire dans 5 minutes.",
            "ar", "صحتي: رمزك هو {code}."
                    + " ينتهي خلال 5 دقائق.");

    private OtpMessages() {
    }

    /** The SMS text for a code in a language ({@code ar}, {@code fr} or {@code en}; anything else gets English). */
    public static String text(String language, String code) {
        return TEMPLATES.getOrDefault(language, TEMPLATES.get("en")).replace(CODE, code);
    }
}

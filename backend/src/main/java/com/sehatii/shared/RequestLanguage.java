package com.sehatii.shared;

import java.util.List;
import java.util.Locale;

/**
 * The language of a request (CV-13): the app sends {@code Accept-Language} with exactly the interface language, and
 * the guest flows use it for what they send (NT-16 for EP-017 and EP-019; log 9.4). Anything else (no header, another
 * language, a malformed one) gets English, as NT-16's own fallback does.
 */
public final class RequestLanguage {

    /** The three interface languages (log 9.4). */
    public static final List<String> SUPPORTED = List.of("ar", "fr", "en");

    private RequestLanguage() {
    }

    /** {@code ar}, {@code fr} or {@code en} from an {@code Accept-Language} value, or {@code en}. */
    public static String of(String acceptLanguage) {
        if (acceptLanguage == null || acceptLanguage.isBlank()) {
            return "en";
        }
        try {
            String tag = Locale.lookupTag(Locale.LanguageRange.parse(acceptLanguage), SUPPORTED);
            return tag == null ? "en" : tag;
        } catch (IllegalArgumentException e) {
            return "en";
        }
    }
}

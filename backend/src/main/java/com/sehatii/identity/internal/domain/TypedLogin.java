package com.sehatii.identity.internal.domain;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * What a person typed in SHR-05's one field, "Email or phone" (FR-ACC-03; contract 1.1, {@code LoginRequest.login}:
 * "Contains '@': an email; anything else is normalised as a phone").
 *
 * <ul>
 *   <li>{@link #rateKey()}: S9-10 A's key of the per-account login limit, the same whether or not an account exists.
 *       An email is trimmed and lower-cased. A phone is its E.164 form if BR-03 accepts it, otherwise the typed text
 *       without spaces, dashes and dots. Empty when nothing was typed.</li>
 *   <li>{@link #email()} or {@link #phone()}: what the lookup uses. An email is trimmed and compared without case
 *       ({@code account_email_uq}); a phone is looked up only if BR-03 accepts it, and anything else matches no
 *       account (INVALID_CREDENTIALS, never a field code: the field says nothing about which accounts exist).</li>
 * </ul>
 */
public record TypedLogin(Kind kind, String rateKey, Optional<String> email, Optional<String> phone) {

    public enum Kind { EMAIL, PHONE }

    /** Longer than any key worth keeping apart: a longer login fails validation anyway (contract: at most 254). */
    static final int MAX_KEY = 300;
    private static final Pattern SEPARATORS = Pattern.compile("[\\s.\\-]");

    /** Never throws; {@code null} reads as nothing typed. */
    public static TypedLogin of(String typed) {
        String text = typed == null ? "" : typed.strip();
        if (text.indexOf('@') >= 0) {
            String key = text.toLowerCase(Locale.ROOT);
            return new TypedLogin(Kind.EMAIL, cut(key), Optional.of(text), Optional.empty());
        }
        Optional<String> e164 = Phones.normalize(text);
        String key = e164.orElseGet(() -> SEPARATORS.matcher(text).replaceAll(""));
        return new TypedLogin(Kind.PHONE, cut(key), Optional.empty(), e164);
    }

    private static String cut(String key) {
        return key.length() <= MAX_KEY ? key : key.substring(0, MAX_KEY);
    }
}

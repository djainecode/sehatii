package com.sehatii.identity.internal.domain;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Optional;

/**
 * BR-05 and log 4.7 for a new password (contract 1.1, {@code NewPassword}): at least 8 characters, at most 72 bytes in
 * UTF-8, no composition rules, never trimmed. bcrypt ignores everything past 72 bytes, and an Arabic letter takes two,
 * so the upper limit is counted in bytes, which Bean Validation's {@code @Size} can't do (it counts UTF-16 units).
 * The hash is bcrypt 12 (S5-42 b), made by the application's {@code PasswordEncoder}. T-1516.
 */
public final class PasswordRules {

    /** BR-05: the minimum, in characters (code points). */
    public static final int MIN_CHARACTERS = 8;
    /** BR-05: the maximum, in UTF-8 bytes. */
    public static final int MAX_BYTES = 72;

    /** What is wrong with a value: a field code of error codes 1.7, section 3, and its params. */
    public record Violation(String code, Map<String, Object> params) {
    }

    private PasswordRules() {
    }

    /**
     * The first rule a new password breaks, or empty when it's acceptable: REQUIRED (missing or empty), TOO_SHORT
     * {@code {min: 8}}, or TOO_LONG {@code {max: 72, unit: BYTES}}. The value is used exactly as typed.
     */
    public static Optional<Violation> check(String password) {
        if (password == null || password.isEmpty()) {
            return Optional.of(new Violation("REQUIRED", Map.of()));
        }
        if (password.codePointCount(0, password.length()) < MIN_CHARACTERS) {
            return Optional.of(new Violation("TOO_SHORT", Map.of("min", MIN_CHARACTERS)));
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            return Optional.of(new Violation("TOO_LONG", Map.of("max", MAX_BYTES, "unit", "BYTES")));
        }
        return Optional.empty();
    }
}

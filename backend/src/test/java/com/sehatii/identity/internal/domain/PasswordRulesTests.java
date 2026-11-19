package com.sehatii.identity.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * T-1516 (BR-05; log 4.7, 16.1; contract 1.1 {@code NewPassword}): at least 8 characters, at most 72 bytes in UTF-8,
 * no composition rules, never trimmed. The hash's strength, bcrypt 12 (S5-42 b), is the application's encoder bean's,
 * checked where that bean is used: T-9008, and the stored hashes in T-4006 and T-4007.
 */
class PasswordRulesTests {

    @Test
    void t1516_eightCharactersAtLeast() {
        assertThat(PasswordRules.check(null)).map(PasswordRules.Violation::code).contains("REQUIRED");
        assertThat(PasswordRules.check("")).map(PasswordRules.Violation::code).contains("REQUIRED");
        assertThat(PasswordRules.check("Short-7")).contains(new PasswordRules.Violation("TOO_SHORT", Map.of("min", 8)));
        assertThat(PasswordRules.check("abcdefgh")).as("8 characters, no composition rule").isEmpty();
        assertThat(PasswordRules.check("        ")).as("8 spaces: no composition rule, not trimmed").isEmpty();
        assertThat(PasswordRules.check(" TestPass-2026")).as("a leading space is part of the password").isEmpty();
    }

    @Test
    void t1516_seventyTwoBytesAtMostCountedInUtf8() {
        assertThat(PasswordRules.check("a".repeat(72))).isEmpty();
        assertThat(PasswordRules.check("a".repeat(73)))
                .contains(new PasswordRules.Violation("TOO_LONG", Map.of("max", 72, "unit", "BYTES")));
        String alef36 = "ا".repeat(36);
        String alef37 = "ا".repeat(37);
        assertThat(alef37.getBytes(StandardCharsets.UTF_8)).hasSize(74);
        assertThat(PasswordRules.check(alef36)).as("36 Arabic letters are 72 bytes").isEmpty();
        assertThat(PasswordRules.check(alef37)).as("37 Arabic letters: 37 characters but 74 bytes")
                .contains(new PasswordRules.Violation("TOO_LONG", Map.of("max", 72, "unit", "BYTES")));
    }
}

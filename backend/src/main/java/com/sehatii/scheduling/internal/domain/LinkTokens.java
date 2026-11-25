package com.sehatii.scheduling.internal.domain;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.regex.Pattern;

/**
 * Scheduling's link tokens (manage, attendance; CV-03, CV-15; S5-21): 32 random bytes in base64url without padding,
 * 43 characters, stored as the SHA-256 of the decoded bytes in {@code scheduling.appointment_link}. Slice 1 reads
 * them (EP-019); slice 7's D2 mints the manage token of a guest booking (EP-111, shown once in {@code manageUrl}).
 * Minting for the messages (IF-11) comes with slice 9.
 */
public final class LinkTokens {

    private static final Pattern SHAPE = Pattern.compile("^[A-Za-z0-9_-]{43}$");
    private static final SecureRandom RANDOM = new SecureRandom();

    private LinkTokens() {
    }

    /** The stored hash of a token, or null for anything that isn't one: it then matches no link. */
    /** A new token: 32 random bytes, base64url without padding (43 characters). */
    public static String newToken() {
        byte[] raw = new byte[32];
        RANDOM.nextBytes(raw);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
    }

    public static byte[] hashOf(String token) {
        if (token == null || !SHAPE.matcher(token).matches()) {
            return null;
        }
        byte[] raw;
        try {
            raw = Base64.getUrlDecoder().decode(token);
        } catch (IllegalArgumentException e) {
            return null;
        }
        if (raw.length != 32) {
            return null;
        }
        try {
            return MessageDigest.getInstance("SHA-256").digest(raw);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is part of every Java runtime", e);
        }
    }
}

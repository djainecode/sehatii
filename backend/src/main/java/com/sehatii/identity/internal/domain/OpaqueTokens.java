package com.sehatii.identity.internal.domain;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Account-link tokens (contract 1.1 {@code OpaqueToken}; CV-03, CV-15; S5-21 a): 32 random bytes, base64url without
 * padding (43 characters), stored only as the SHA-256 of the 32 bytes, as refresh tokens are. Anything that doesn't
 * decode to exactly 32 bytes can't be a token and matches no row.
 */
public final class OpaqueTokens {

    private static final SecureRandom RANDOM = new SecureRandom();

    private OpaqueTokens() {
    }

    public static String newToken() {
        byte[] bits = new byte[32];
        RANDOM.nextBytes(bits);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bits);
    }

    /** The SHA-256 to look the token up by, or null when it isn't a token's shape. */
    public static byte[] hashOf(String token) {
        if (token == null || token.length() != 43) {
            return null;
        }
        byte[] bits;
        try {
            bits = Base64.getUrlDecoder().decode(token);
        } catch (IllegalArgumentException e) {
            return null;
        }
        if (bits.length != 32) {
            return null;
        }
        try {
            return MessageDigest.getInstance("SHA-256").digest(bits);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}

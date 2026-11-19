package com.sehatii.identity.internal.application;

import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Optional;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * The OTP's secrets (BR-04; S5-21 a and b; security summary 1.2, sections 5 and 6):
 * <ul>
 *   <li>a challenge handle: 256 random bits, base64url on the wire (the {@code challengeId}), stored as SHA-256;</li>
 *   <li>a code: 6 digits from {@link SecureRandom}, stored as HMAC-SHA-256 under the server key, bound to its
 *       challenge's handle hash, so the same code in two challenges never has the same stored value.</li>
 * </ul>
 * The key is {@code SEHATII_OTP_HMAC_KEY}: 32 random bytes or more, base64, from {@code backend/.env} in dev (written by
 * {@code scripts/GenerateDevSecrets.java}) and from the environment in the demo (Compose passes it). Without it the
 * backend refuses to start, except in the test profile, which sets {@code sehatii.otp.ephemeral-key=true} and gets a
 * fresh key in memory for the run, as it does for the JWT keys. Nothing here ever logs a code, a handle or the key.
 */
@Component
public class OtpCodes {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int MIN_KEY_BYTES = 32;

    private final SecretKeySpec key;

    OtpCodes(@Value("${sehatii.otp.hmac-key:}") String base64Key,
            @Value("${sehatii.otp.ephemeral-key:false}") boolean ephemeral) {
        byte[] bytes;
        if (base64Key == null || base64Key.isBlank()) {
            if (!ephemeral) {
                throw new IllegalStateException("SEHATII_OTP_HMAC_KEY must be set (S5-21 b, security summary 1.2"
                        + " section 6). In dev, 'java scripts/GenerateDevSecrets.java' in backend/ writes it to"
                        + " backend/.env; for the demo, Compose passes it from backend/.env to the backend container.");
            }
            bytes = new byte[MIN_KEY_BYTES];
            RANDOM.nextBytes(bytes);
        } else {
            try {
                bytes = Base64.getDecoder().decode(base64Key.trim());
            } catch (IllegalArgumentException e) {
                throw new IllegalStateException("SEHATII_OTP_HMAC_KEY is not base64 (S5-21 b): generate it again with"
                        + " scripts/GenerateDevSecrets.java --force");
            }
            if (bytes.length < MIN_KEY_BYTES) {
                throw new IllegalStateException("SEHATII_OTP_HMAC_KEY must hold at least " + MIN_KEY_BYTES
                        + " bytes (S5-21 b): generate it again with scripts/GenerateDevSecrets.java --force");
            }
        }
        this.key = new SecretKeySpec(bytes, "HmacSHA256");
    }

    /** A new challenge handle: 32 random bytes, base64url without padding (43 characters; CV-03, OpaqueToken). */
    public String newHandle() {
        byte[] bits = new byte[32];
        RANDOM.nextBytes(bits);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bits);
    }

    /** SHA-256 of a handle's 32 bytes, as {@code challenge_hash} stores it; empty if it isn't one of our handles. */
    public Optional<byte[]> handleHash(String handle) {
        if (handle == null) {
            return Optional.empty();
        }
        try {
            byte[] bits = Base64.getUrlDecoder().decode(handle);
            return bits.length == 32 ? Optional.of(sha256(bits)) : Optional.empty();
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    /** A new 6-digit code (BR-04), leading zeros kept. */
    public String newCode() {
        return String.format("%06d", RANDOM.nextInt(1_000_000));
    }

    /** The stored form of a code: HMAC-SHA-256 over the challenge's handle hash and the code's digits. */
    public byte[] codeHash(byte[] challengeHash, String code) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(key);
            mac.update(challengeHash);
            return mac.doFinal(code.getBytes(StandardCharsets.US_ASCII));
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            throw new IllegalStateException("HmacSHA256 unavailable", e);
        }
    }

    /** Whether a typed code matches the stored HMAC, compared in constant time. */
    public boolean matches(byte[] storedCodeHash, byte[] challengeHash, String typedCode) {
        return MessageDigest.isEqual(storedCodeHash, codeHash(challengeHash, typedCode));
    }

    static byte[] sha256(byte[] bits) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(bits);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}

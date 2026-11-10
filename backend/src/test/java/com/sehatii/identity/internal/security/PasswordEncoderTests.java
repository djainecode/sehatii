package com.sehatii.identity.internal.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.sehatii.WebTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * T-9008 (NFR-SEC-01; S5-42 b; log 16.1): passwords are hashed with bcrypt at strength 12. The hash's cost field
 * says 12, and the hash verifies the password and nothing else.
 */
class PasswordEncoderTests extends WebTestBase {

    @Autowired
    PasswordEncoder encoder;

    @Test
    void t9008_bcryptStrength12() {
        assertThat(encoder).isInstanceOf(BCryptPasswordEncoder.class);
        String hash = encoder.encode("test-only-admin-password");
        assertThat(hash).matches("^\\$2[aby]\\$12\\$.{53}$");
        assertThat(encoder.matches("test-only-admin-password", hash)).isTrue();
        assertThat(encoder.matches("test-only-admin-passwore", hash)).isFalse();
    }
}

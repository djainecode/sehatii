package com.sehatii.identity.internal.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.sehatii.TestcontainersConfiguration;
import com.sehatii.WebTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

/**
 * T-9008 (NFR-SEC-01; S5-42 b; log 16.1): passwords are hashed with bcrypt at strength 12. The hash's cost field
 * says 12, and the hash verifies the password and nothing else.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({ TestcontainersConfiguration.class, WebTestSupport.class })
class PasswordEncoderTests {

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

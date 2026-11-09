package com.sehatii.identity.internal.security;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sehatii.TestcontainersConfiguration;
import com.sehatii.WebTestSupport;
import jakarta.servlet.http.Cookie;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/**
 * T-9013 (S5-42 a): an access token with a wrong RS256 signature is refused with 401 NOT_AUTHENTICATED. So are a
 * token whose payload was edited after signing, and a token past its 15 minutes (S-2), measured on IF-19's clock.
 * A good token is accepted, so the refusals aren't refusing everything.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({ TestcontainersConfiguration.class, WebTestSupport.class })
class JwtTests {

    @Autowired
    MockMvc mvc;

    @Autowired
    WebTestSupport.Accounts accounts;

    @Autowired
    WebTestSupport.MutableClock clock;

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    @Test
    void t9013_aJwtWithAWrongRs256SignatureIsRefused() throws Exception {
        long patient = accounts.create("PATIENT");
        Cookie good = accounts.accessOnly(patient);

        // the good token works
        mvc.perform(get("/api/v1/me/t-probe").cookie(good))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountId").value(Math.toIntExact(patient)))
                .andExpect(jsonPath("$.role").value("PATIENT"));

        // the same claims, signed with another RS256 key
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair other = generator.generateKeyPair();
        NimbusJwtEncoder foreign = NimbusJwtEncoder
                .withKeyPair((RSAPublicKey) other.getPublic(), (RSAPrivateKey) other.getPrivate())
                .algorithm(SignatureAlgorithm.RS256).build();
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder().issuer("sehatii").subject(Long.toString(patient))
                .claim("role", "ADMIN").issuedAt(now).expiresAt(now.plus(Duration.ofMinutes(15))).build();
        String forged = foreign.encode(JwtEncoderParameters.from(JwsHeader.with(SignatureAlgorithm.RS256).build(),
                claims)).getTokenValue();
        mvc.perform(get("/api/v1/me/t-probe").cookie(new Cookie(SessionCookies.ACCESS, forged)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("NOT_AUTHENTICATED"));

        // the good token with its payload swapped for the forged one's: the signature no longer matches
        String[] g = good.getValue().split("\\.");
        String[] f = forged.split("\\.");
        String tampered = g[0] + "." + f[1] + "." + g[2];
        mvc.perform(get("/api/v1/me/t-probe").cookie(new Cookie(SessionCookies.ACCESS, tampered)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("NOT_AUTHENTICATED"));

        // garbage
        mvc.perform(get("/api/v1/me/t-probe").cookie(new Cookie(SessionCookies.ACCESS, "not-a-jwt")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("NOT_AUTHENTICATED"));

        // past its 15 minutes on the application's clock
        clock.advance(Duration.ofMinutes(16));
        mvc.perform(get("/api/v1/me/t-probe").cookie(good))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("NOT_AUTHENTICATED"));
    }
}

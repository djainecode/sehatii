package com.sehatii.identity.internal.security;

import com.sehatii.shared.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Component;

/**
 * Issues the access token of S-2 and security summary 1.2, section 1: an RS256 JWT, 15 minutes, carrying the
 * account id ({@code sub}) and the role ({@code role}). Permissions are not in the token: they are resolved from
 * {@code identity.role_permission} at each request (S5-27 A).
 */
@Component
public class AccessTokens {

    /** S-2: the access token lives 15 minutes; the cookie that carries it lives 7 days (CV-10.1). */
    public static final Duration LIFETIME = Duration.ofMinutes(15);

    static final String ROLE_CLAIM = "role";

    private final JwtEncoder encoder;
    private final Clock clock;

    AccessTokens(JwtEncoder encoder, Clock clock) {
        this.encoder = encoder;
        this.clock = clock;
    }

    /** A signed access token for this account and role, valid from IF-19's now for 15 minutes. */
    public String issue(long accountId, String role) {
        Instant now = clock.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(JwtConfiguration.ISSUER)
                .subject(Long.toString(accountId))
                .claim(ROLE_CLAIM, role)
                .issuedAt(now)
                .expiresAt(now.plus(LIFETIME))
                .build();
        JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }
}

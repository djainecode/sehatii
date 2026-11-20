package com.sehatii.identity.internal.security;

import com.sehatii.identity.GuestSession;
import com.sehatii.identity.GuestSessions;
import com.sehatii.shared.Clock;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.stereotype.Component;

/**
 * IF-05 (S5-04 A): the guest session as an RS256 JWT signed with the access token's key (S5-42 a), checked by the same
 * decoder (signature, issuer {@code sehatii}, expiry on IF-19's clock with no skew).
 *
 * <p>Its claims: {@code kind} = {@code GUEST}, {@code appointments} (the ids it covers), {@code iat} and {@code exp}.
 * It has no {@code sub} and no {@code role}, so it can never pass for an access token: the access cookie's filter and
 * AccountSessions both need a numeric {@code sub} and a {@code role}. The other way round, an access token has no
 * {@code kind}, so {@link #verify} refuses it.
 */
@Component
class GuestSessionTokens implements GuestSessions {

    static final String KIND_CLAIM = "kind";
    static final String KIND_GUEST = "GUEST";
    static final String APPOINTMENTS_CLAIM = "appointments";

    private final JwtEncoder encoder;
    private final JwtDecoder decoder;
    private final Clock clock;

    GuestSessionTokens(JwtEncoder encoder, JwtDecoder decoder, Clock clock) {
        this.encoder = encoder;
        this.decoder = decoder;
        this.clock = clock;
    }

    @Override
    public GuestSession issue(Set<Long> appointmentIds, Instant expiresAt) {
        if (appointmentIds.isEmpty()) {
            throw new IllegalArgumentException("a guest session covers at least one appointment");
        }
        Set<Long> ids = new TreeSet<>(appointmentIds);
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(JwtConfiguration.ISSUER)
                .claim(KIND_CLAIM, KIND_GUEST)
                .claim(APPOINTMENTS_CLAIM, List.copyOf(ids))
                .issuedAt(clock.now())
                .expiresAt(expiresAt)
                .build();
        JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256).build();
        String token = encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        return new GuestSession(token, Set.copyOf(ids), expiresAt);
    }

    @Override
    public Optional<GuestSession> verify(String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        try {
            Jwt jwt = decoder.decode(token);
            if (!KIND_GUEST.equals(jwt.getClaimAsString(KIND_CLAIM)) || jwt.getExpiresAt() == null) {
                return Optional.empty();
            }
            List<?> raw = jwt.getClaim(APPOINTMENTS_CLAIM);
            if (raw == null || raw.isEmpty()) {
                return Optional.empty();
            }
            Set<Long> ids = new LinkedHashSet<>();
            for (Object id : raw) {
                if (!(id instanceof Number number)) {
                    return Optional.empty();
                }
                ids.add(number.longValue());
            }
            return Optional.of(new GuestSession(token, Set.copyOf(ids), jwt.getExpiresAt()));
        } catch (JwtException | ClassCastException e) {
            return Optional.empty();
        }
    }
}

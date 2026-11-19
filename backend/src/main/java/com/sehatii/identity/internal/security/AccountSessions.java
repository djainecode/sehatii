package com.sehatii.identity.internal.security;

import com.sehatii.shared.CodedException;
import com.sehatii.shared.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Optional;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.stereotype.Component;

/**
 * "No account session" for the endpoints whose matrix row refuses every account role (permissions 1.8, section 1,
 * check 4: "the visitor-only paths answer FORBIDDEN to the roles the matrix excludes"): EP-006 and EP-007 in D1,
 * EP-017 and EP-018 in D4.
 *
 * <p>{@link AccessCookieFilter} leaves {@code /api/v1/auth/**} alone, so an expired token can't stop the refresh it
 * calls for (S7-17), and no {@code Caller} is set there. So these endpoints read {@code SEHATII_AT} themselves, with
 * the same decoder: a token that verifies (signature, issuer, expiry, a subject and a role) is an account session and
 * answers 403 FORBIDDEN. A missing, expired or invalid token counts as no session, never as 401: the client never
 * refreshes on {@code /auth/**} (CV-10.2), so a 401 there would leave a stale tab stuck.
 */
@Component
public class AccountSessions {

    private final JwtDecoder decoder;

    AccountSessions(JwtDecoder decoder) {
        this.decoder = decoder;
    }

    /** Whether the request carries a live account session in {@code SEHATII_AT}. */
    public boolean hasLiveSession(HttpServletRequest request) {
        Optional<String> token = SessionCookies.read(request, SessionCookies.ACCESS);
        if (token.isEmpty()) {
            return false;
        }
        try {
            Jwt jwt = decoder.decode(token.get());
            return jwt.getSubject() != null && jwt.getClaimAsString(AccessTokens.ROLE_CLAIM) != null;
        } catch (JwtException e) {
            return false;
        }
    }

    /** 403 FORBIDDEN when the request carries a live account session. */
    public void refuseAccountSession(HttpServletRequest request) {
        if (hasLiveSession(request)) {
            throw CodedException.of(ErrorCode.FORBIDDEN, "a visitor-only call with an account session");
        }
    }
}

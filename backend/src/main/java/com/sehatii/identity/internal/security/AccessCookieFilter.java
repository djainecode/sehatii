package com.sehatii.identity.internal.security;

import com.sehatii.shared.Caller;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Reads the access token from the {@code SEHATII_AT} cookie (CV-10.1) and, if it verifies (RS256 signature,
 * issuer, expiry; JwtConfiguration), makes its account the request's {@link Caller}, with the authorities
 * {@code ROLE_<role>} and the role's permission codes (S5-27 A).
 *
 * <p>Why not Spring Security's {@code oauth2ResourceServer()}: in 7.1.1 it exempts from CSRF every request whose
 * bearer token its resolver finds (OAuth2ResourceServerConfigurer.registerDefaultCsrfOverride). With the token in a
 * cookie, every authenticated request would skip CSRF, which is exactly what OP-04 must prevent (S7-17). This
 * filter runs after the CSRF filter, so the order of permissions 1.8, section 1 holds: CSRF, then the session.
 *
 * <p>No cookie: the request goes on anonymous. A token that doesn't verify, or has expired: 401 NOT_AUTHENTICATED,
 * on any path except {@code /api/v1/auth/**}, where an expired token must not stop the refresh it calls for. That's
 * CV-10.3's rule for {@code GET /me}, applied everywhere (S7-17).
 */
class AccessCookieFilter extends OncePerRequestFilter {

    private static final String AUTH_PREFIX = "/api/v1/auth/";

    private final JwtDecoder decoder;
    private final PermissionCatalog permissions;
    private final AuthenticationEntryPoint entryPoint;

    AccessCookieFilter(JwtDecoder decoder, PermissionCatalog permissions, AuthenticationEntryPoint entryPoint) {
        this.decoder = decoder;
        this.permissions = permissions;
        this.entryPoint = entryPoint;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Optional<String> token = SessionCookies.read(request, SessionCookies.ACCESS);
        if (token.isEmpty() || request.getRequestURI().startsWith(AUTH_PREFIX)) {
            chain.doFilter(request, response);
            return;
        }
        Jwt jwt;
        Caller caller;
        try {
            jwt = decoder.decode(token.get());
            caller = new Caller(Long.parseLong(jwt.getSubject()), jwt.getClaimAsString(AccessTokens.ROLE_CLAIM));
            if (caller.role() == null) {
                throw new BadCredentialsException("no role claim");
            }
        } catch (JwtException | NumberFormatException | BadCredentialsException e) {
            SecurityContextHolder.clearContext();
            entryPoint.commence(request, response, new BadCredentialsException("invalid or expired access token", e));
            return;
        }
        List<GrantedAuthority> authorities = new ArrayList<>();
        authorities.add(new SimpleGrantedAuthority("ROLE_" + caller.role()));
        permissions.codesOf(caller.role()).forEach(code -> authorities.add(new SimpleGrantedAuthority(code)));
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(caller, jwt, authorities));
        SecurityContextHolder.setContext(context);
        chain.doFilter(request, response);
    }
}

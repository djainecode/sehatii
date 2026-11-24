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
 * on any path except three, where the filter doesn't read the cookie at all. That's CV-10.3's rule for {@code GET /me},
 * applied everywhere (S7-17), with these exceptions:
 * <ul>
 *   <li>{@code /api/v1/auth/**}, where an expired token must not stop the refresh it calls for (S7-17);</li>
 *   <li>{@code /api/v1/guest/**} (S9-13 A), where the client never refreshes (CV-10.2), so a 401 would leave a
 *       logged-in user whose token expired stuck on the guest pages, above all EP-019 and EP-020, which anyone may
 *       call. No guest call needs the account session; the visitor-only ones (EP-017, EP-018, then EP-111) read it
 *       themselves through AccountSessions, where a live token is 403 and an expired one counts as no session.</li>
 *   <li>the operations of {@link PublicReadOperations} (S9-24 B, which replaces S9-18 B's {@code /api/v1/reference/**}
 *       prefix): the operations the code serves that have no 401 in contract 1.1, such as the reference lists and the
 *       public slot lists. None uses the account session, so a token that expired while the page was open never
 *       stops a wilaya list or a day strip. The list holds operations, not prefixes: {@code /api/v1/doctors/{slug}}
 *       keeps its 401.</li>
 * </ul>
 */
class AccessCookieFilter extends OncePerRequestFilter {

    private static final String AUTH_PREFIX = "/api/v1/auth/";
    private static final String GUEST_PREFIX = "/api/v1/guest/";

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
        String path = request.getRequestURI();
        if (token.isEmpty() || path.startsWith(AUTH_PREFIX) || path.startsWith(GUEST_PREFIX)
                || PublicReadOperations.matches(request)) {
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

package com.sehatii.identity.internal.security;

import com.sehatii.shared.DevTools;
import com.sehatii.shared.ErrorCode;
import com.sehatii.shared.ProblemWriter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.authorization.AuthorityAuthorizationManager;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.security.web.csrf.CsrfFilter;

/**
 * The security foundation of plan 1.8's step 7 and security summary 1.2, section 9, items 1 to 3 (OP-04; CV-10;
 * S-4; S5-27 A; S5-42; S7-17). The order of checks is permissions 1.8, section 1: CSRF, then the session the prefix
 * needs, then the role it needs; rate limits, Bean Validation and ownership come after, in the controllers and
 * services.
 *
 * <p><b>CSRF</b> (OP-04, T-9006): Spring Security's cookie token for a single-page app, {@code csrf.spa()} (7.0 and
 * later). The {@code XSRF-TOKEN} cookie is readable by the app (not httpOnly), path {@code /}, SameSite Lax,
 * Secure under HTTPS; the app sends its raw value in {@code X-XSRF-TOKEN} on every unsafe request (CV-10.3). A
 * missing or wrong token answers 403 CSRF_INVALID. Nothing is exempt, the refresh and the logout included.
 *
 * <p><b>Session</b>: stateless; the access token comes from the {@code SEHATII_AT} cookie through
 * {@link AccessCookieFilter}, placed after the CSRF filter. No HTTP session, no form login, no basic auth, and
 * Spring's own {@code /logout} is off: EP-005 is ours.
 *
 * <p><b>Prefixes</b> (permissions 1.8, sections 1 and 2): {@code /api/v1/me/**} any account, {@code /patient/**}
 * PATIENT, {@code /practice/**} DOCTOR, {@code /admin/**} ADMIN; {@code /auth/**}, {@code GET /me},
 * {@code /guest/**} and {@code /links/**} (OWN-08: the token alone authorizes) are open. EP-020 issues the guest
 * session, {@code SEHATII_GS}, in slice 1; {@code /guest/appointments/{appointmentId}/**} stays under the open
 * {@code /guest/**} pattern, and its endpoints require the session themselves ({@code GuestRequests.requireSession},
 * from EP-114 in slice 7: 401 GUEST_SESSION_EXPIRED, never the account 401). Deny by default (log 16.2): a path no
 * rule names is refused, 401 without a session and 403 with one, so a slice that adds a public endpoint adds its
 * pattern to {@link #PUBLIC_PATHS}.
 *
 * <p><b>Developer tools</b> (log 9.7; EP-021 and EP-022's rows of permissions 1.8; guide section 17.3):
 * {@code /api/v1/dev/**} follows {@link DevTools}, read at each request. OFF: 404 from {@link DevPathsFilter},
 * before CSRF. OPEN (dev): anyone. ADMIN (demo): the SIMULATED_SMS_VIEW code, so 401 without a session and 403 for
 * any other role.
 *
 * <p><b>Permissions</b> (S5-27 A, T-5009): {@code @PreAuthorize("hasAuthority('<CODE>')")} on service entry
 * points, enabled here; the codes come from {@link PermissionCatalog}.
 */
@Configuration(proxyBeanMethods = false)
@EnableMethodSecurity
class SecurityConfiguration {

    /**
     * Paths open to anyone: the auth calls, {@code GET /me} (it answers {@code authenticated: false} without a
     * session, CV-10.3), the guest calls, the token links (OWN-08), and the technical ones (health, API description,
     * Swagger UI, the error page). Each slice that adds a public endpoint adds its pattern here, in the same pull
     * request.
     */
    static final String[] PUBLIC_PATHS = {
            "/api/v1/auth/**", "/api/v1/me", "/api/v1/guest/**", "/api/v1/links/**", "/api/v1/reference/**",
            "/api/v1/doctors/*/slots", "/api/v1/doctors/*/availability", "/api/v1/doctors/*", "/api/v1/search/doctors",
            "/api/v1/applications",
            "/actuator/health", "/actuator/health/**", "/v3/api-docs", "/v3/api-docs/**",
            "/swagger-ui.html", "/swagger-ui/**", "/error"
    };

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, CookieCsrfTokenRepository csrfTokens,
            JwtDecoder jwtDecoder, PermissionCatalog permissions, AuthenticationEntryPoint entryPoint,
            AccessDeniedHandler deniedHandler, DevTools devTools, ProblemWriter problems) throws Exception {
        http
            .csrf(csrf -> csrf.spa().csrfTokenRepository(csrfTokens))
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .httpBasic(AbstractHttpConfigurer::disable)
            .formLogin(AbstractHttpConfigurer::disable)
            .logout(AbstractHttpConfigurer::disable)
            .requestCache(AbstractHttpConfigurer::disable)
            .addFilterBefore(new DevPathsFilter(devTools, problems), CsrfFilter.class)
            .addFilterAfter(new AccessCookieFilter(jwtDecoder, permissions, entryPoint), CsrfFilter.class)
            .exceptionHandling(handling -> handling
                    .authenticationEntryPoint(entryPoint)
                    .accessDeniedHandler(deniedHandler))
            .authorizeHttpRequests(requests -> requests
                    .requestMatchers(PUBLIC_PATHS).permitAll()
                    .requestMatchers(DevTools.PATHS).access(devToolsAccess(devTools))
                    .requestMatchers("/api/v1/me/**").authenticated()
                    .requestMatchers("/api/v1/patient/**").hasRole("PATIENT")
                    .requestMatchers("/api/v1/practice/**").hasRole("DOCTOR")
                    .requestMatchers("/api/v1/admin/**").hasRole("ADMIN")
                    .anyRequest().denyAll());
        return http.build();
    }

    /** Who may use {@code /api/v1/dev/**}: decided per request from {@link DevTools#mode()}. */
    static AuthorizationManager<RequestAuthorizationContext> devToolsAccess(DevTools devTools) {
        AuthorizationManager<RequestAuthorizationContext> admin =
                AuthorityAuthorizationManager.hasAuthority("SIMULATED_SMS_VIEW");
        return (authentication, context) -> switch (devTools.mode()) {
            case OPEN -> new AuthorizationDecision(true);
            case ADMIN -> admin.authorize(authentication, context);
            case OFF -> new AuthorizationDecision(false);
        };
    }

    /**
     * The {@code XSRF-TOKEN} cookie (S-4, CV-10.1). A bean, so EP-005 can replace the token at logout, as CV-10.3
     * says Spring Security does ("replaces the CSRF token at login and logout"): with a stateless session nothing
     * does it automatically, so the endpoints do it.
     */
    @Bean
    CookieCsrfTokenRepository csrfTokenRepository() {
        CookieCsrfTokenRepository repository = CookieCsrfTokenRepository.withHttpOnlyFalse();
        repository.setCookiePath("/");
        repository.setCookieCustomizer(cookie -> cookie.sameSite("Lax"));
        return repository;
    }

    /** 401 NOT_AUTHENTICATED (CV-10.2: the client refreshes once). */
    @Bean
    AuthenticationEntryPoint authenticationEntryPoint(ProblemWriter problems) {
        return (request, response, failure) -> problems.write(response,
                problems.problem(request, ErrorCode.NOT_AUTHENTICATED, failure.getMessage()));
    }

    /** 403 CSRF_INVALID for a CSRF failure (CV-10.3: the client fetches a new token once), else 403 FORBIDDEN. */
    @Bean
    AccessDeniedHandler accessDeniedHandler(ProblemWriter problems) {
        return (request, response, denied) -> problems.write(response, denied instanceof CsrfException
                ? problems.problem(request, ErrorCode.CSRF_INVALID, "missing or wrong X-XSRF-TOKEN")
                : problems.problem(request, ErrorCode.FORBIDDEN, "this role may not call this path"));
    }

    /** bcrypt, strength 12 (S5-42 b; log 16.1; NFR-SEC-01; T-9008). */
    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }
}

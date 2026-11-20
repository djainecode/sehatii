package com.sehatii.identity.internal.web;

import com.sehatii.identity.internal.application.LoginService;
import com.sehatii.identity.internal.application.MeService;
import com.sehatii.identity.internal.application.SessionService;
import com.sehatii.identity.internal.application.SessionService.RefreshResult;
import com.sehatii.identity.internal.domain.TypedLogin;
import com.sehatii.identity.internal.security.SessionCookies;
import com.sehatii.shared.ErrorCode;
import com.sehatii.shared.Problem;
import com.sehatii.shared.ProblemWriter;
import com.sehatii.shared.RateLimit;
import com.sehatii.shared.RateLimiter;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The session operations of contract 1.1 under {@code /api/v1/auth/**}: EP-001 {@code getCsrfToken}, EP-003
 * {@code login} (slice 1), EP-004 {@code refreshSession} and EP-005 {@code logout}. The filter chain leaves the prefix
 * open to anyone (the matrix's row is "yes" for every column of all four); the POSTs still need the CSRF header
 * (contract: {@code csrfHeader}).
 *
 * <p>The code says its success status the way springdoc reads it, so the API description matches the contract
 * (T-9001): {@code @ResponseStatus(NO_CONTENT)} where the answer is always 204, and an
 * {@code @ApiResponse} for EP-004, whose answer is 204 or a 401 problem. The CSRF token parameter is Spring
 * Security's, not the client's, so it's hidden from the description.
 */
@RestController
@RequestMapping("/api/v1/auth")
class AuthController {

    private static final Logger log = LoggerFactory.getLogger(AuthController.class);

    private final SessionService sessions;
    private final SessionCookies cookies;
    private final CookieCsrfTokenRepository csrfTokens;
    private final ProblemWriter problems;
    private final LoginService logins;
    private final RateLimiter limiter;
    private final MeService me;

    AuthController(SessionService sessions, SessionCookies cookies, CookieCsrfTokenRepository csrfTokens,
            ProblemWriter problems, LoginService logins, RateLimiter limiter, MeService me) {
        this.sessions = sessions;
        this.cookies = cookies;
        this.csrfTokens = csrfTokens;
        this.problems = problems;
        this.logins = logins;
        this.limiter = limiter;
        this.me = me;
    }

    /**
     * EP-001: 204, and the {@code XSRF-TOKEN} cookie (CV-10.3: the app calls it at start, and again after a 403
     * CSRF_INVALID). Reading the token is what makes Spring Security write the cookie: the token is deferred.
     */
    @GetMapping("/csrf")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void getCsrfToken(@Parameter(hidden = true) CsrfToken token) {
        token.getToken();
    }

    /**
     * EP-003 (FR-ACC-03; FL-10): 200 with the same body as an authenticated {@code GET /me}, both session cookies, and
     * a new CSRF token (CV-10.3: the token changes at login).
     *
     * <p>Check 5 of permissions 1.8 comes here, on every attempt and before the fields are read (log 16.4: 5 per
     * minute per IP and per account): the IP's bucket first, then the typed login's (S9-10 A, {@link TypedLogin}),
     * the same for an unknown login as for a known one, so the limit can't tell whether an account exists. Over
     * either, 429 RATE_LIMITED with Retry-After. A body that isn't JSON at all is refused before this method (400)
     * and checks no password. Checks 6 and 7 are LoginService's. Login is open to every role: a login with a
     * session already open replaces its cookies, and the refresh token it carried is revoked (S9-11 B).
     */
    @PostMapping("/login")
    MeResponse login(@RequestBody LoginRequest body, HttpServletRequest request, HttpServletResponse response) {
        String ip = request.getRemoteAddr();
        limiter.consume(RateLimit.LOGIN_PER_IP, ip);
        String key = TypedLogin.of(body.login()).rateKey();
        if (!key.isEmpty()) {
            limiter.consume(RateLimit.LOGIN_PER_ACCOUNT, key);
        }
        LoginService.LoggedIn in = logins.login(body.login(), body.password(), ip,
                SessionCookies.read(request, SessionCookies.REFRESH));
        cookies.set(request, response, in.tokens().accessToken(), in.tokens().refreshToken());
        csrfTokens.saveToken(csrfTokens.generateToken(request), request, response);
        return me.summary(in.accountId()).map(MeResponse::of)
                .orElseThrow(() -> new IllegalStateException("account " + in.accountId() + " vanished at login"));
    }

    /**
     * EP-004 (SQ-12; CV-10.2): 204 with both cookies rotated, or 401 NOT_AUTHENTICATED with both cookies cleared.
     * This 401 is plan 1.8's "one sample endpoint returns the standard error format" (S7-06 A).
     */
    @PostMapping("/refresh")
    @ApiResponse(responseCode = "204", description = "Session refreshed: both cookies rotated", content = @Content)
    ResponseEntity<?> refreshSession(HttpServletRequest request, HttpServletResponse response) {
        RefreshResult result = SessionCookies.read(request, SessionCookies.REFRESH)
                .map(sessions::refresh)
                .orElse(new RefreshResult(SessionService.Outcome.REFUSED, java.util.Optional.empty(),
                        "no refresh cookie"));
        if (result.succeeded()) {
            SessionService.Tokens tokens = result.tokens().orElseThrow();
            cookies.set(request, response, tokens.accessToken(), tokens.refreshToken());
            return ResponseEntity.noContent().build();
        }
        if (result.outcome() == SessionService.Outcome.REUSE_FAMILY_REVOKED) {
            log.warn("Refresh token reuse: family revoked ({})", result.reason());
        }
        cookies.clear(request, response);
        Problem body = problems.problem(request, ErrorCode.NOT_AUTHENTICATED, "refresh refused: " + result.reason());
        return problems.entity(body);
    }

    /**
     * EP-005: always 204 (RV-12). Revokes the refresh token if one came, clears both session cookies, and replaces
     * the CSRF token (CV-10.3).
     */
    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(HttpServletRequest request, HttpServletResponse response) {
        sessions.logout(SessionCookies.read(request, SessionCookies.REFRESH));
        cookies.clear(request, response);
        csrfTokens.saveToken(csrfTokens.generateToken(request), request, response);
    }
}

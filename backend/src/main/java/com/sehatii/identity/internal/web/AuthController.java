package com.sehatii.identity.internal.web;

import com.sehatii.identity.internal.application.SessionService;
import com.sehatii.identity.internal.application.SessionService.RefreshResult;
import com.sehatii.identity.internal.security.SessionCookies;
import com.sehatii.shared.ErrorCode;
import com.sehatii.shared.Problem;
import com.sehatii.shared.ProblemWriter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Three of the five contract operations step 7 exposes (S7-06 A; contract 1.1; plan 1.8 P-19): EP-001
 * {@code getCsrfToken}, EP-004 {@code refreshSession} and EP-005 {@code logout}. EP-021 and EP-022 come in D4 with
 * the simulated SMS adapter. All three are under {@code /api/v1/auth/**}, which the filter chain leaves open; the
 * two POSTs still need the CSRF header (contract: {@code csrfHeader}).
 */
@RestController
@RequestMapping("/api/v1/auth")
class AuthController {

    private static final Logger log = LoggerFactory.getLogger(AuthController.class);

    private final SessionService sessions;
    private final SessionCookies cookies;
    private final CookieCsrfTokenRepository csrfTokens;
    private final ProblemWriter problems;

    AuthController(SessionService sessions, SessionCookies cookies, CookieCsrfTokenRepository csrfTokens,
            ProblemWriter problems) {
        this.sessions = sessions;
        this.cookies = cookies;
        this.csrfTokens = csrfTokens;
        this.problems = problems;
    }

    /**
     * EP-001: 204, and the {@code XSRF-TOKEN} cookie (CV-10.3: the app calls it at start, and again after a 403
     * CSRF_INVALID). Reading the token is what makes Spring Security write the cookie: the token is deferred.
     */
    @GetMapping("/csrf")
    ResponseEntity<Void> getCsrfToken(CsrfToken token) {
        token.getToken();
        return ResponseEntity.noContent().build();
    }

    /**
     * EP-004 (SQ-12; CV-10.2): 204 with both cookies rotated, or 401 NOT_AUTHENTICATED with both cookies cleared.
     * This 401 is plan 1.8's "one sample endpoint returns the standard error format" (S7-06 A).
     */
    @PostMapping("/refresh")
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
    ResponseEntity<Void> logout(HttpServletRequest request, HttpServletResponse response) {
        sessions.logout(SessionCookies.read(request, SessionCookies.REFRESH));
        cookies.clear(request, response);
        csrfTokens.saveToken(csrfTokens.generateToken(request), request, response);
        return ResponseEntity.noContent().build();
    }
}

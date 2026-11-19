package com.sehatii.identity.internal.web;

import com.sehatii.identity.internal.application.MeService;
import com.sehatii.identity.internal.application.RegistrationService;
import com.sehatii.identity.internal.application.SessionService;
import com.sehatii.identity.internal.security.AccountSessions;
import com.sehatii.identity.internal.security.SessionCookies;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * EP-006 {@code startRegistration} and EP-007 {@code verifyRegistration} (contract 1.1; SHR-06, CMP-03; FR-ACC-01,
 * FR-ACC-02, FR-ACC-10 to FR-ACC-12; CV-11). Both are POSTs under {@code /api/v1/auth/**}, so the CSRF header is
 * required (check 2 of permissions 1.8, section 1), and both are for visitors only: a live account session answers 403
 * FORBIDDEN (check 4, {@link AccountSessions}), before the OTP limits (check 5) and the fields (check 6), which the
 * service checks in that order.
 *
 * <p>Calling start again is the resend (CV-11): a new code, the previous challenge superseded. A successful verify
 * creates the account (AC-01), logs it in with both session cookies, replaces the CSRF token (CV-10.3: the token
 * changes at login), and answers 201 with the same body as an authenticated {@code GET /me}.
 */
@RestController
@RequestMapping("/api/v1/auth/registration")
class RegistrationController {

    private final RegistrationService registrations;
    private final AccountSessions accountSessions;
    private final SessionService sessions;
    private final SessionCookies cookies;
    private final CookieCsrfTokenRepository csrfTokens;
    private final MeService me;

    RegistrationController(RegistrationService registrations, AccountSessions accountSessions,
            SessionService sessions, SessionCookies cookies, CookieCsrfTokenRepository csrfTokens, MeService me) {
        this.registrations = registrations;
        this.accountSessions = accountSessions;
        this.sessions = sessions;
        this.cookies = cookies;
        this.csrfTokens = csrfTokens;
        this.me = me;
    }

    /** EP-006: 201 with the challenge; the code goes out as NT-16 (simulated SMS). */
    @PostMapping("/start")
    @ResponseStatus(HttpStatus.CREATED)
    OtpChallenge startRegistration(@RequestBody RegistrationStartRequest body, HttpServletRequest request) {
        accountSessions.refuseAccountSession(request);
        return OtpChallenge.of(registrations.start(body.toForm()));
    }

    /** EP-007: 201, logged in. */
    @PostMapping("/verify")
    @ResponseStatus(HttpStatus.CREATED)
    MeResponse verifyRegistration(@RequestBody OtpVerifyRequest body, HttpServletRequest request,
            HttpServletResponse response) {
        accountSessions.refuseAccountSession(request);
        long accountId = registrations.verify(body.challengeId(), body.code());
        SessionService.Tokens tokens = sessions.start(accountId);
        cookies.set(request, response, tokens.accessToken(), tokens.refreshToken());
        csrfTokens.saveToken(csrfTokens.generateToken(request), request, response);
        return me.summary(accountId).map(MeResponse::of)
                .orElseThrow(() -> new IllegalStateException("account " + accountId + " vanished after AC-01"));
    }
}

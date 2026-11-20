package com.sehatii.identity.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sehatii.WebTestBase;
import com.sehatii.WebTestSupport;
import com.sehatii.identity.internal.security.SessionCookies;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

/**
 * T-4004, EP-004 {@code POST /api/v1/auth/refresh} (contract 1.1; SQ-12; CV-10.2; FR-ACC-06): 204 with both cookies
 * rotated, 401 NOT_AUTHENTICATED with both cookies cleared, and the permission per role (anyone holding a refresh
 * cookie: each account role refreshes its own session; a visitor without one gets the 401). The two-tab grace and the
 * reuse rule are T-2012's; the 7-day lifetime is T-6016's. The guest-session column comes with D4 (a guest session
 * has no refresh token, CV-10.2).
 */
class RefreshApiTests extends WebTestBase {

    @Test
    void t4004_eachRoleRefreshesItsSessionFromALogin_bothCookiesRotated() throws Exception {
        for (String role : new String[] { "PATIENT", "DOCTOR", "ADMIN" }) {
            long account = accounts.createWithPassword(role);
            MvcResult login = mvc.perform(LoginFlow.login(accounts.emailOf(account), WebTestSupport.PASSWORD,
                    accounts.newRemoteAddress())).andExpect(status().isOk()).andReturn();
            Cookie[] session = LoginFlow.sessionOf(login);

            // An access token holds the issuer, the account, its role and two times in whole seconds, and RS256 signs
            // the same input the same way: issued in the login's second, the new token would equal the old one. One
            // second later on IF-19's clock, it can't.
            clock.advance(Duration.ofSeconds(1));
            MvcResult refreshed = mvc.perform(LoginFlow.refresh(session[1])).andExpect(status().isNoContent())
                    .andReturn();
            Cookie[] next = LoginFlow.sessionOf(refreshed);
            assertThat(next[0].getValue()).isNotEqualTo(session[0].getValue());
            assertThat(next[1].getValue()).isNotEqualTo(session[1].getValue());
            mvc.perform(RegistrationFlow.me(next[0]))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.account.accountId").value(account))
                    .andExpect(jsonPath("$.account.role").value(role));
        }
    }

    @Test
    void t4004_noCookie_anUnknownOne_aLoggedOutOne_orASuspendedAccount_answerNotAuthenticatedAndClearBoth()
            throws Exception {
        assertRefused(mvc.perform(LoginFlow.refresh()).andReturn());
        assertRefused(mvc.perform(LoginFlow.refresh(new Cookie(SessionCookies.REFRESH, "not-a-refresh-token")))
                .andReturn());

        long patient = accounts.create("PATIENT");
        Cookie[] loggedOut = accounts.session(patient);
        mvc.perform(LoginFlow.logout(loggedOut[1])).andExpect(status().isNoContent());
        assertRefused(mvc.perform(LoginFlow.refresh(loggedOut[1])).andReturn());

        long suspended = accounts.create("PATIENT");
        Cookie[] session = accounts.session(suspended);
        accounts.suspend(suspended);
        assertRefused(mvc.perform(LoginFlow.refresh(session[1])).andReturn());
    }

    @Test
    void t4004_withoutTheCsrfHeader_isRefusedBeforeTheTokenIsRead() throws Exception {
        Cookie[] session = accounts.session(accounts.create("PATIENT"));
        mvc.perform(post("/api/v1/auth/refresh").cookie(session[1], WebTestSupport.csrfCookie()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        mvc.perform(LoginFlow.refresh(session[1])).andExpect(status().isNoContent());
    }

    private static void assertRefused(MvcResult result) throws Exception {
        assertThat(result.getResponse().getStatus()).isEqualTo(401);
        assertThat(result.getResponse().getContentAsString()).contains("\"code\":\"NOT_AUTHENTICATED\"");
        assertThat(LoginFlow.setCookie(result, SessionCookies.ACCESS)).contains("Max-Age=0");
        assertThat(LoginFlow.setCookie(result, SessionCookies.REFRESH)).contains("Max-Age=0");
    }
}

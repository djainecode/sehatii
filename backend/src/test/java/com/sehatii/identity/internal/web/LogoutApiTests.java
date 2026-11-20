package com.sehatii.identity.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sehatii.WebTestBase;
import com.sehatii.WebTestSupport;
import com.sehatii.identity.internal.application.SessionService;
import com.sehatii.identity.internal.security.SessionCookies;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

/**
 * T-4005, EP-005 {@code POST /api/v1/auth/logout} (contract 1.1; RV-12; CV-10.3; FR-ACC-06; FL-10 step 3): always
 * 204; the refresh token that came is revoked, both session cookies are cleared and the CSRF token is replaced; no
 * specific error; and the permission per role (anyone: a visitor with no cookie, and each account role logged in
 * through EP-003). The guest-session column comes with D4.
 */
class LogoutApiTests extends WebTestBase {

    @Test
    void t4005_eachRoleLogsOut_theRefreshTokenRevoked_theCookiesCleared_theCsrfTokenReplaced() throws Exception {
        for (String role : new String[] { "PATIENT", "DOCTOR", "ADMIN" }) {
            long account = accounts.createWithPassword(role);
            MvcResult login = mvc.perform(LoginFlow.login(accounts.emailOf(account), WebTestSupport.PASSWORD,
                    accounts.newRemoteAddress())).andExpect(status().isOk()).andReturn();
            Cookie[] session = LoginFlow.sessionOf(login);

            MvcResult out = mvc.perform(LoginFlow.logout(session)).andExpect(status().isNoContent()).andReturn();
            assertThat(out.getResponse().getContentAsString()).isEmpty();
            assertThat(LoginFlow.setCookie(out, SessionCookies.ACCESS)).contains("Max-Age=0");
            assertThat(LoginFlow.setCookie(out, SessionCookies.REFRESH)).contains("Max-Age=0");
            Cookie xsrf = out.getResponse().getCookie("XSRF-TOKEN");
            assertThat(xsrf).as("a new CSRF token (CV-10.3)").isNotNull();
            assertThat(xsrf.getValue()).isNotBlank().isNotEqualTo(WebTestSupport.CSRF_VALUE);

            byte[] hash = SessionService.hashOf(session[1].getValue());
            assertThat(jdbc.queryForObject("select revoked_at is not null from identity.refresh_token"
                    + " where token_hash = ?", Boolean.class, (Object) hash)).as("revoked").isTrue();
            mvc.perform(LoginFlow.refresh(session[1]))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("NOT_AUTHENTICATED"));
        }
    }

    @Test
    void t4005_aVisitor_orAGarbageToken_stillGets204() throws Exception {
        MvcResult visitor = mvc.perform(LoginFlow.logout()).andExpect(status().isNoContent()).andReturn();
        assertThat(LoginFlow.setCookie(visitor, SessionCookies.ACCESS)).contains("Max-Age=0");
        mvc.perform(LoginFlow.logout(new Cookie(SessionCookies.REFRESH, "not-a-refresh-token")))
                .andExpect(status().isNoContent());
    }

    @Test
    void t4005_withoutTheCsrfHeader_isRefused_andTheSessionStays() throws Exception {
        Cookie[] session = accounts.session(accounts.create("PATIENT"));
        mvc.perform(post("/api/v1/auth/logout").cookie(session[0], session[1], WebTestSupport.csrfCookie()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        mvc.perform(LoginFlow.refresh(session[1])).andExpect(status().isNoContent());
    }
}

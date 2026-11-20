package com.sehatii.identity.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sehatii.WebTestBase;
import com.sehatii.WebTestSupport;
import com.sehatii.identity.AccountLinks;
import com.sehatii.identity.GuestSessions;
import com.sehatii.identity.internal.domain.LinkKind;
import com.sehatii.identity.internal.domain.OpaqueTokens;
import com.sehatii.identity.internal.persistence.AccountRowsStore;
import com.sehatii.identity.internal.security.SessionCookies;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.util.Set;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;

/**
 * The guest-session column of the permissions matrix (permissions 1.8, section 2) for slice 1's calls outside
 * {@code /guest}: T-4001 (EP-001), T-4002 (EP-002), T-4003 (EP-003), T-4004 (EP-004), T-4005 (EP-005), T-4009 to
 * T-4011 (EP-009 to EP-011) and T-4013 (EP-013), which waited for the first guest session (EP-020).
 *
 * <p>The browser never sends {@code SEHATII_GS} outside {@code /api/v1/guest} (its path, CV-10.1), so a guest session
 * is a visitor on these calls: each answers exactly what it answers a visitor, and EP-013, an account's own profile,
 * is 401. The tests send the cookie anyway, a real one from IF-05, to show the server ignores it there. The guest
 * calls' own guest-session column is in T-4017 to T-4020.
 */
class GuestSessionColumnTests extends WebTestBase {

    @Autowired
    GuestSessions sessions;

    @Autowired
    AccountRowsStore rows;

    @Autowired
    AccountLinks links;

    @Test
    void aGuestSessionIsAVisitorOnSessionAndAccountCalls() throws Exception {
        Cookie guest = guestSession();
        // T-4001: the CSRF cookie
        mvc.perform(get("/api/v1/auth/csrf").cookie(guest)).andExpect(status().isNoContent());
        // T-4002: not authenticated, as a visitor
        mvc.perform(RegistrationFlow.me(guest))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.authenticated").value(false));
        // T-4003: a guest session may log in, and it opens an account session like anyone's
        long patient = accounts.createWithPassword("PATIENT");
        mvc.perform(LoginFlow.login(accounts.emailOf(patient), WebTestSupport.PASSWORD, accounts.newRemoteAddress(),
                        guest))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.account.accountId").value(patient));
        // T-4004: no refresh token, so refused as a visitor is (the guest session never refreshes, CV-10.2)
        MvcResult refresh = mvc.perform(LoginFlow.refresh(guest)).andReturn();
        assertThat(refresh.getResponse().getStatus()).isEqualTo(401);
        assertThat(refresh.getResponse().getContentAsString()).contains("\"code\":\"NOT_AUTHENTICATED\"");
        // T-4005: logout is always 204
        mvc.perform(LoginFlow.logout(guest)).andExpect(status().isNoContent());
        // T-4013: an account's own profile; a guest session isn't an account
        mvc.perform(get("/api/v1/me/profile").cookie(guest))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("NOT_AUTHENTICATED"));
    }

    @Test
    void aGuestSessionIsAVisitorOnTheLinks() throws Exception {
        Cookie guest = guestSession();
        // T-4009 to T-4011: the token alone authorizes (OWN-08), so a guest session may use a link, as anyone may
        long patient = accounts.create("PATIENT");
        String verify = LinkFlow.issueAndMint(rows, links, patient, LinkKind.EMAIL_VERIFICATION, clock.instant());
        mvc.perform(LinkFlow.inspect(verify, guest))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.kind").value("EMAIL_VERIFICATION"));
        mvc.perform(LinkFlow.verifyEmail(verify, guest))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.emailVerified").value(true));
        long reset = accounts.createWithPassword("PATIENT");
        String resetToken = LinkFlow.issueAndMint(rows, links, reset, LinkKind.PASSWORD_RESET, clock.instant());
        mvc.perform(LinkFlow.setPassword(resetToken, "NewPass-2026x", accounts.newRemoteAddress(), guest))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.kind").value("PASSWORD_RESET"));
        // and a token that matches nothing is LINK_INVALID with kind null, as for a visitor
        mvc.perform(LinkFlow.inspect(OpaqueTokens.newToken(), guest))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.params.kind").value(Matchers.nullValue()));
    }

    /** A real guest session from IF-05, for an appointment id nothing else uses. */
    private Cookie guestSession() {
        String token = sessions.issue(Set.of(Long.MAX_VALUE - 7), clock.instant().plus(Duration.ofMinutes(30)))
                .token();
        return new Cookie(SessionCookies.GUEST, token);
    }
}

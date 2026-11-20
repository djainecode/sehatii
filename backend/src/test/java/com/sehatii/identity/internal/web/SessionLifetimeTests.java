package com.sehatii.identity.internal.web;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sehatii.WebTestBase;
import com.sehatii.WebTestSupport;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

/**
 * T-6016, "token and link lifetimes: access 15 min, refresh 7 days, guest session 30 min, links" (BR-05, BR-06;
 * security summary 1.2, section 1; CV-10.1), on IF-19's clock. One class that grows over slice 1: this delivery
 * checks the two lifetimes of a session started by a real login (EP-003); the links' lifetimes (24 hours, 7 days,
 * 30 minutes) join with D3's endpoints, and the guest session's 30 minutes with D4's. The catalog line counts as
 * landed when the last of them is in.
 *
 * <p>The clock is stopped on a whole second, because the access token's {@code exp} is in whole seconds. The
 * access token is accepted up to its expiry second included and refused one second later (the decoder allows no clock
 * skew); a refresh token is refused from its expiry instant on ({@code RefreshToken.isExpiredAt}).
 */
class SessionLifetimeTests extends WebTestBase {

    @Test
    void t6016_theAccessTokenOfALoginLasts15Minutes() throws Exception {
        Instant t0 = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        clock.fixAt(t0);
        Cookie access = login()[0];

        clock.fixAt(t0.plus(Duration.ofMinutes(15)));
        mvc.perform(RegistrationFlow.me(access))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.authenticated").value(true));

        clock.fixAt(t0.plus(Duration.ofMinutes(15)).plusSeconds(1));
        mvc.perform(RegistrationFlow.me(access))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("NOT_AUTHENTICATED"));
    }

    @Test
    void t6016_theRefreshTokenOfALoginLasts7Days() throws Exception {
        Instant t0 = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        clock.fixAt(t0);
        Cookie early = login()[1];
        Cookie late = login()[1];

        clock.fixAt(t0.plus(Duration.ofDays(7)).minusSeconds(1));
        mvc.perform(LoginFlow.refresh(early)).andExpect(status().isNoContent());

        clock.fixAt(t0.plus(Duration.ofDays(7)));
        mvc.perform(LoginFlow.refresh(late))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("NOT_AUTHENTICATED"));
    }

    /** A new patient logged in through EP-003 at the clock's time: its two session cookies. */
    private Cookie[] login() throws Exception {
        long patient = accounts.createWithPassword("PATIENT");
        MvcResult result = mvc.perform(LoginFlow.login(accounts.emailOf(patient), WebTestSupport.PASSWORD,
                accounts.newRemoteAddress())).andExpect(status().isOk()).andReturn();
        return LoginFlow.sessionOf(result);
    }
}

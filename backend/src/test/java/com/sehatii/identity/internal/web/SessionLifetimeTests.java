package com.sehatii.identity.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sehatii.GuestFlow;
import com.sehatii.WebTestBase;
import com.sehatii.WebTestSupport;
import com.sehatii.identity.AccountLinks;
import com.sehatii.identity.GuestSessions;
import com.sehatii.identity.internal.domain.LinkKind;
import com.sehatii.identity.internal.persistence.AccountRowsStore;
import com.sehatii.identity.internal.security.SessionCookies;
import com.sehatii.notification.internal.sms.SimulatedSmsGateway;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;

/**
 * T-6016, "token and link lifetimes: access 15 min, refresh 7 days, guest session 30 min, links" (BR-05, BR-06;
 * security summary 1.2, section 1; CV-10.1), on IF-19's clock. One class that grows over slice 1: the two lifetimes of
 * a session started by a real login (EP-003); the links' lifetimes, read through EP-009 (the verification link of a
 * real registration, its token taken from NT-14; reset and setup links issued with their kinds' lifetimes, since
 * their issuers come later); and the guest session's 30 minutes with the guest OTP. The catalog line counts as landed
 * when the last of them is in.
 *
 * <p>A link is refused from its expiry instant on ({@code expires_at} at or before now, S5-31 A).
 *
 * <p>The clock is stopped on a whole second, because the access token's {@code exp} is in whole seconds. The
 * access token is accepted up to its expiry second included and refused one second later (the decoder allows no clock
 * skew); a refresh token is refused from its expiry instant on ({@code RefreshToken.isExpiredAt}). The guest session
 * is a JWT checked by the same decoder, so it ends like the access token: its expiry second counts, the next doesn't.
 */
class SessionLifetimeTests extends WebTestBase {

    @Autowired
    SimulatedSmsGateway sms;

    @Autowired
    AccountRowsStore rows;

    @Autowired
    AccountLinks links;

    @Autowired
    GuestSessions guestSessions;

    @Test
    void t6016_theGuestSessionOfTheManageGateLasts30Minutes() throws Exception {
        Instant t0 = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        clock.fixAt(t0);
        WebTestSupport.GuestBookings.Booking booking = guests.create();
        String token;
        try {
            String challengeId = GuestFlow.challengeId(mvc.perform(GuestFlow.manageStart(booking.manageToken(), "en"))
                    .andExpect(status().isCreated()).andReturn());
            token = mvc.perform(GuestFlow.manageVerify(challengeId, GuestFlow.latestCode(sms, booking.phone())))
                    .andExpect(status().isOk()).andReturn().getResponse().getCookie(SessionCookies.GUEST).getValue();
        } finally {
            sms.clear();
        }
        // no refresh: the session ends 30 minutes after the code (S-3), whatever happens meanwhile
        clock.fixAt(t0.plus(Duration.ofMinutes(30)));
        assertThat(guestSessions.verify(token)).isPresent();
        clock.fixAt(t0.plus(Duration.ofMinutes(30)).plusSeconds(1));
        assertThat(guestSessions.verify(token)).isEmpty();
    }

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

    @Test
    void t6016_theVerificationLinkOfARegistrationLasts24Hours() throws Exception {
        Instant t0 = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        clock.fixAt(t0);
        String phone = RegistrationFlow.newPhone();
        String email = RegistrationFlow.newEmail();
        accounts.track(phone, email);
        try {
            String challengeId = RegistrationFlow.startOk(mvc, phone, email);
            mvc.perform(RegistrationFlow.verify(RegistrationFlow.verifyBody(challengeId,
                    RegistrationFlow.latestCode(sms, phone)))).andExpect(status().isCreated());
        } finally {
            sms.clear();
        }
        await().atMost(Duration.ofSeconds(15)).until(() -> mail.to(email).size() == 1);
        String token = LinkFlow.tokenIn(mail.to(email).get(0).text());

        clock.fixAt(t0.plus(Duration.ofHours(24)).minusSeconds(1));
        mvc.perform(LinkFlow.inspect(token)).andExpect(status().isOk());
        clock.fixAt(t0.plus(Duration.ofHours(24)));
        assertThat(LinkFlow.params(mvc.perform(LinkFlow.inspect(token)).andExpect(status().isNotFound())
                .andReturn())).containsEntry("kind", "EMAIL_VERIFICATION");
    }

    @Test
    void t6016_aResetLinkLasts30Minutes_andASetupLink7Days() throws Exception {
        Instant t0 = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        for (LinkKind kind : new LinkKind[] { LinkKind.PASSWORD_RESET, LinkKind.ACCOUNT_SETUP }) {
            clock.fixAt(t0);
            long account = accounts.create(kind == LinkKind.ACCOUNT_SETUP ? "DOCTOR" : "PATIENT");
            String token = LinkFlow.issueAndMint(rows, links, account, kind, t0);
            Duration lifetime = kind == LinkKind.PASSWORD_RESET ? Duration.ofMinutes(30) : Duration.ofDays(7);

            clock.fixAt(t0.plus(lifetime).minusSeconds(1));
            mvc.perform(LinkFlow.inspect(token)).andExpect(status().isOk());
            clock.fixAt(t0.plus(lifetime));
            assertThat(LinkFlow.params(mvc.perform(LinkFlow.inspect(token)).andExpect(status().isNotFound())
                    .andReturn())).as(kind + " (BR-05, BR-06)").containsEntry("kind", kind.name());
        }
    }

    /** A new patient logged in through EP-003 at the clock's time: its two session cookies. */
    private Cookie[] login() throws Exception {
        long patient = accounts.createWithPassword("PATIENT");
        MvcResult result = mvc.perform(LoginFlow.login(accounts.emailOf(patient), WebTestSupport.PASSWORD,
                accounts.newRemoteAddress())).andExpect(status().isOk()).andReturn();
        return LoginFlow.sessionOf(result);
    }
}

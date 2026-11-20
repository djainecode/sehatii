package com.sehatii.identity.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sehatii.WebTestBase;
import com.sehatii.WebTestSupport.RecordingMailSender.Mail;
import com.sehatii.identity.internal.domain.OpaqueTokens;
import com.sehatii.notification.internal.sms.SimulatedSmsGateway;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;

/**
 * T-2119, "NT-14 email verification sent and the link lands on SHR-09" (notification catalog 1.1, NT-14; AC-01;
 * FR-ACC-02; log 4.7, 9.2, 9.6; S5-02 B; SQ-11; CV-15), end to end: a registration over HTTP publishes EV-04;
 * notification writes one EMAIL delivery to the account with the link's id and no token, address or name, and its first
 * attempt sends NT-14 in the account's language; the email carries CV-15's link with the token in the fragment, whose
 * hash is the link's; EP-009 reads it, EP-011 verifies the email, and {@code GET /me} then says so. The mail server is
 * the web tests' recording sender.
 */
class EmailVerificationFlowTests extends WebTestBase {

    @Autowired
    SimulatedSmsGateway sms;

    @AfterEach
    void emptyThePanel() {
        sms.clear();
    }

    @Test
    void t2119_aRegistrationSendsNt14_andItsLinkLandsOnShr09() throws Exception {
        String phone = RegistrationFlow.newPhone();
        String email = RegistrationFlow.newEmail();
        accounts.track(phone, email);
        String challengeId = RegistrationFlow.startOk(mvc, phone, email);
        MvcResult verified = mvc.perform(RegistrationFlow.verify(RegistrationFlow.verifyBody(challengeId,
                RegistrationFlow.latestCode(sms, phone)))).andExpect(status().isCreated()).andReturn();
        Cookie[] session = LoginFlow.sessionOf(verified);
        long accountId = jdbc.queryForObject("select id from identity.account where phone = ?", Long.class, phone);

        await().atMost(Duration.ofSeconds(15)).until(() -> mail.to(email).size() == 1);
        Mail sent = mail.to(email).get(0);
        assertThat(sent.subject()).isEqualTo("Sehatii: confirm your email address");
        assertThat(sent.text()).startsWith("Hello Test,")
                .contains("http://localhost:5173/verify-email#t=").contains("valid for 24 hours");
        String token = LinkFlow.tokenIn(sent.text());
        assertThat(sent.html()).contains("href=\"http://localhost:5173/verify-email#t=" + token + "\"");

        // the delivery: SENT at the first attempt, ids only (S5-02 B)
        await().atMost(Duration.ofSeconds(15)).until(() -> "SENT".equals(jdbc.queryForObject(
                "select status from notification.delivery where recipient_kind = 'ACCOUNT' and recipient_id = ?",
                String.class, accountId)));
        Map<String, Object> delivery = jdbc.queryForMap("select channel, template_key, language, attempts,"
                + " (params ->> 'linkId')::bigint as link_id, params::text as params, source_key, last_error"
                + " from notification.delivery where recipient_kind = 'ACCOUNT' and recipient_id = ?", accountId);
        long linkId = jdbc.queryForObject("select id from identity.account_link where account_id = ?"
                + " and kind = 'EMAIL_VERIFICATION'", Long.class, accountId);
        assertThat(delivery).containsEntry("channel", "EMAIL").containsEntry("template_key",
                "EMAIL_VERIFICATION.ACCOUNT").containsEntry("language", "en").containsEntry("last_error", null);
        assertThat(((Number) delivery.get("attempts")).intValue()).isEqualTo(1);
        assertThat(((Number) delivery.get("link_id")).longValue()).isEqualTo(linkId);
        assertThat(delivery.get("source_key")).isEqualTo("EV-04:link-" + linkId + ":account-" + accountId + ":NT-14");
        assertThat((String) delivery.get("params")).doesNotContain(token).doesNotContain(email).doesNotContain("Test");

        // the token's hash is the link's, and the event publication is gone once the listener completed
        assertThat(Arrays.equals(jdbc.queryForObject("select token_hash from identity.account_link where id = ?",
                byte[].class, linkId), OpaqueTokens.hashOf(token))).isTrue();
        await().atMost(Duration.ofSeconds(15)).until(() -> jdbc.queryForObject("select count(*) from"
                + " public.event_publication where serialized_event ~ ?", Integer.class,
                "\"accountId\":" + accountId + "[,}]") == 0);

        // SHR-09: the page inspects the token, then verifies the email
        mvc.perform(LinkFlow.inspect(token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.kind").value("EMAIL_VERIFICATION"))
                .andExpect(jsonPath("$.maskedEmail").value("r•••@test.local"));
        mvc.perform(LinkFlow.verifyEmail(token)).andExpect(status().isOk())
                .andExpect(jsonPath("$.emailVerified").value(true));
        mvc.perform(RegistrationFlow.me(session[0])).andExpect(jsonPath("$.account.emailVerified").value(true));
        mvc.perform(LinkFlow.verifyEmail(token)).andExpect(status().isNotFound());
    }

    @Test
    void t2119_nt14IsInTheAccountsLanguage() throws Exception {
        for (String language : List.of("fr", "ar")) {
            String phone = RegistrationFlow.newPhone();
            String email = RegistrationFlow.newEmail();
            accounts.track(phone, email);
            MvcResult started = mvc.perform(RegistrationFlow.start(RegistrationFlow.startBody("Sara", "Haddad",
                    RegistrationFlow.national(phone), email, RegistrationFlow.PASSWORD, language, null)))
                    .andExpect(status().isCreated()).andReturn();
            mvc.perform(RegistrationFlow.verify(RegistrationFlow.verifyBody(RegistrationFlow.challengeId(started),
                    RegistrationFlow.latestCode(sms, phone)))).andExpect(status().isCreated());
            await().atMost(Duration.ofSeconds(15)).until(() -> mail.to(email).size() == 1);
            Mail sent = mail.to(email).get(0);
            if (language.equals("fr")) {
                assertThat(sent.subject()).isEqualTo("Sehatii : confirmez votre adresse e-mail");
                assertThat(sent.text()).startsWith("Bonjour Sara,").contains("valable 24 heures");
            } else {
                assertThat(sent.subject()).startsWith("صحتي");
                assertThat(sent.html()).contains("dir=\"rtl\"");
            }
            assertThat(LinkFlow.tokenIn(sent.text())).hasSize(43);
        }
    }
}

package com.sehatii.identity.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sehatii.WebTestBase;
import com.sehatii.identity.EmailVerificationRequested;
import com.sehatii.notification.internal.sms.SimulatedSmsGateway;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * T-2117 (FR-NTF-10, IF-17; log 4.7, 17.4; OP-09; NT-16; security summary 1.2, sections 5 and 7): the OTP goes through
 * IF-17 only. The code is in the one simulated SMS and nowhere else: not in an event publication, not in a delivery
 * row, not in the challenge row, which keeps only its HMAC, and not in the registration's payload. After the verify,
 * EV-04's publication and NT-14's delivery row are read while they exist (the mail sender holds NT-14's send), and
 * the NT-14 email itself doesn't carry the code either.
 */
class OtpChannelTests extends WebTestBase {

    @Autowired
    SimulatedSmsGateway sms;

    @AfterEach
    void emptyThePanel() {
        sms.clear();
    }

    @Test
    void t2117_theCodeTravelsOnlyThroughTheSmsGateway() throws Exception {
        String phone = RegistrationFlow.newPhone();
        String email = RegistrationFlow.newEmail();
        accounts.track(phone, email);
        String challengeId = RegistrationFlow.startOk(mvc, phone, email);
        String code = RegistrationFlow.latestCode(sms, phone);

        assertThat(sms.newestFirst(null, phone, 10)).as("exactly one SMS: NT-16").hasSize(1);
        assertNowhereButTheSms(code, challengeId);
        Map<String, Object> row = jdbc.queryForMap("select code_hash, registration_payload::text as p"
                + " from identity.otp_challenge where phone = ?", phone);
        byte[] stored = (byte[]) row.get("code_hash");
        assertThat(stored).as("HMAC-SHA-256, 32 bytes (S5-21 b)").hasSize(32);
        assertThat(new String(stored, StandardCharsets.ISO_8859_1)).doesNotContain(code);
        assertThat((String) row.get("p")).doesNotContain(code);

        // after the verify: EV-04 is published and NT-14's delivery is in flight. The mail sender holds the send, so
        // the publication and the claimed delivery row are both there to read; neither holds the code
        mail.hold();
        mvc.perform(RegistrationFlow.verify(RegistrationFlow.verifyBody(challengeId, code)))
                .andExpect(status().isCreated());
        long accountId = jdbc.queryForObject("select id from identity.account where phone = ?", Long.class, phone);
        await().atMost(Duration.ofSeconds(15)).until(() -> mail.waiting() == 1);
        List<String> ev04 = jdbc.queryForList("select serialized_event from public.event_publication"
                + " where event_type like '%EmailVerificationRequested' and serialized_event ~ ?", String.class,
                "\"accountId\":" + accountId + "[,}]");
        assertThat(ev04).as("EV-04's publication, kept until NT-14's listener returns").hasSize(1);
        assertThat(jdbc.queryForObject("select count(*) from notification.delivery where recipient_kind = 'ACCOUNT'"
                + " and recipient_id = ?", Integer.class, accountId)).as("NT-14's delivery row").isEqualTo(1);
        assertThat(EmailVerificationRequested.class.getRecordComponents()).extracting(c -> c.getName())
                .as("ids only (rule N-3)").containsExactly("accountId", "linkId");
        assertNowhereButTheSms(code, challengeId);

        mail.release();
        await().atMost(Duration.ofSeconds(15)).until(() -> mail.to(email).size() == 1);
        assertThat(mail.to(email).get(0).text()).doesNotContain(code).doesNotContain(challengeId);
        assertThat(mail.to(email).get(0).html()).doesNotContain(code);
        assertNowhereButTheSms(code, challengeId);
    }

    /** No event publication and no delivery row carries the code or the challenge's handle. */
    private void assertNowhereButTheSms(String code, String challengeId) {
        List<String> events = jdbc.queryForList("select serialized_event from public.event_publication", String.class);
        assertThat(events).noneMatch(e -> e.contains(code) || e.contains(challengeId));
        List<String> deliveries = jdbc.queryForList("select template_key || ' ' || params::text"
                + " from notification.delivery", String.class);
        assertThat(deliveries).noneMatch(d -> d.contains(code) || d.contains(challengeId));
    }
}

package com.sehatii.identity.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sehatii.WebTestBase;
import com.sehatii.notification.internal.sms.SimulatedSmsGateway;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * T-2117 (FR-NTF-10, IF-17; log 4.7, 17.4; OP-09; NT-16; security summary 1.2, sections 5 and 7): the OTP goes through
 * IF-17 only. The code is in the one simulated SMS and nowhere else: not in an event publication, not in a delivery
 * row, not in the challenge row, which keeps only its HMAC, and not in the registration's payload.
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

        // after the verify (the account and its events), still nowhere
        mvc.perform(RegistrationFlow.verify(RegistrationFlow.verifyBody(challengeId, code)))
                .andExpect(status().isCreated());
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

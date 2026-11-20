package com.sehatii.identity.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.sehatii.GuestFlow;
import com.sehatii.WebTestBase;
import com.sehatii.WebTestSupport;
import com.sehatii.identity.internal.domain.OpaqueTokens;
import com.sehatii.identity.internal.security.SessionCookies;
import com.sehatii.notification.internal.sms.SimulatedSmsGateway;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * T-4018, EP-018 {@code POST /api/v1/guest/otp/verify} (contract 1.1; CV-11; CN4-04; FR-GST-03; BR-04): the success
 * status, with a proof valid 10 minutes stored as its hash for the phone, and no session of any kind; OTP_INVALID with
 * {@code attemptsLeft}, OTP_ATTEMPTS_EXCEEDED (then for any code, S9-09 A), OTP_EXPIRED (expired, unknown, or another
 * flow's challenge, S9-09 A); VALIDATION_FAILED; and the permission per role ("no account session", as T-4017).
 */
class GuestOtpVerifyApiTests extends WebTestBase {

    @Autowired
    SimulatedSmsGateway sms;

    @AfterEach
    void emptyThePanel() {
        sms.clear();
    }

    @Test
    void t4018_theRightCodeAnswersAProofForThePhone() throws Exception {
        Instant t0 = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        clock.fixAt(t0);
        String phone = guests.newPhone();
        accounts.track(phone, null);
        String challengeId = start(phone);
        clock.advance(Duration.ofSeconds(20));

        MvcResult result = mvc.perform(GuestFlow.otpVerify(challengeId, GuestFlow.latestCode(sms, phone)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.otpProof").value(Matchers.matchesPattern("^[A-Za-z0-9_-]{43}$")))
                .andExpect(jsonPath("$.proofExpiresAt").value(t0.plusSeconds(20).plus(Duration.ofMinutes(10))
                        .toString()))
                .andReturn();
        String proof = JsonPath.read(result.getResponse().getContentAsString(), "$.otpProof");
        // no session: neither an account nor a guest one (the proof is what EP-111 carries, CV-11)
        assertThat(result.getResponse().getHeaders("Set-Cookie")).noneMatch(c -> c.startsWith("SEHATII_"));

        Map<String, Object> row = jdbc.queryForMap("select proof_hash, consumed_at, consumed_by_appointment_id"
                + " from identity.otp_proof where phone = ?", phone);
        assertThat((byte[]) row.get("proof_hash")).as("stored as its hash only").isEqualTo(OpaqueTokens.hashOf(proof));
        assertThat(row.get("consumed_at")).isNull();
        assertThat(row.get("consumed_by_appointment_id")).isNull();
        assertThat(jdbc.queryForObject("select expires_at from identity.otp_proof where phone = ?",
                OffsetDateTime.class, phone).toInstant()).isEqualTo(t0.plusSeconds(20).plus(Duration.ofMinutes(10)));
        assertThat(jdbc.queryForObject("select state from identity.otp_challenge where phone = ?", String.class,
                phone)).isEqualTo("VERIFIED");
        // the verified challenge can't be used again
        mvc.perform(GuestFlow.otpVerify(challengeId, GuestFlow.latestCode(sms, phone)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("OTP_EXPIRED"));
        assertThat(jdbc.queryForObject("select count(*) from identity.otp_proof where phone = ?", Integer.class,
                phone)).isEqualTo(1);
    }

    @Test
    void t4018_wrongCodesCountDownThenTheChallengeIsDead() throws Exception {
        String phone = guests.newPhone();
        accounts.track(phone, null);
        String challengeId = start(phone);
        String right = GuestFlow.latestCode(sms, phone);
        String wrong = right.equals("000000") ? "111111" : "000000";
        mvc.perform(GuestFlow.otpVerify(challengeId, wrong))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("OTP_INVALID"))
                .andExpect(jsonPath("$.params.attemptsLeft").value(2));
        mvc.perform(GuestFlow.otpVerify(challengeId, wrong))
                .andExpect(jsonPath("$.code").value("OTP_INVALID"))
                .andExpect(jsonPath("$.params.attemptsLeft").value(1));
        mvc.perform(GuestFlow.otpVerify(challengeId, wrong))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("OTP_ATTEMPTS_EXCEEDED"));
        // S9-09 A: dead stays dead, the right code included (OT-04; a new code needs OT-01)
        mvc.perform(GuestFlow.otpVerify(challengeId, right))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("OTP_ATTEMPTS_EXCEEDED"));
        Map<String, Object> dead = jdbc.queryForMap("select state, attempts from identity.otp_challenge"
                + " where phone = ?", phone);
        assertThat(dead.get("state")).isEqualTo("DEAD");
        assertThat(((Number) dead.get("attempts")).intValue()).isEqualTo(3);
        assertThat(jdbc.queryForObject("select count(*) from identity.otp_proof where phone = ?", Integer.class,
                phone)).isZero();
    }

    @Test
    void t4018_anExpiredUnknownOrOtherFlowsChallengeIsExpired() throws Exception {
        Instant t0 = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        clock.fixAt(t0);
        String phone = guests.newPhone();
        accounts.track(phone, null);
        String challengeId = start(phone);
        String code = GuestFlow.latestCode(sms, phone);
        clock.advance(Duration.ofMinutes(6));
        mvc.perform(GuestFlow.otpVerify(challengeId, code))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("OTP_EXPIRED"));
        clock.reset();

        // a handle that matches nothing
        mvc.perform(GuestFlow.otpVerify(OpaqueTokens.newToken(), "123456"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("OTP_EXPIRED"));

        // the manage gate's challenge, with its right code: another flow, so OTP_EXPIRED, and it isn't touched
        var booking = guests.create();
        String manage = GuestFlow.challengeId(mvc.perform(GuestFlow.manageStart(booking.manageToken(), "en"))
                .andExpect(status().isCreated()).andReturn());
        mvc.perform(GuestFlow.otpVerify(manage, GuestFlow.latestCode(sms, booking.phone())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("OTP_EXPIRED"));
        Map<String, Object> untouched = jdbc.queryForMap("select state, attempts from identity.otp_challenge"
                + " where phone = ?", booking.phone());
        assertThat(untouched.get("state")).isEqualTo("OPEN");
        assertThat(((Number) untouched.get("attempts")).intValue()).isZero();
        assertThat(jdbc.queryForObject("select count(*) from identity.otp_proof where phone = ?", Integer.class,
                booking.phone())).isZero();
    }

    @Test
    void t4018_everyFieldCauseComesAtOnce() throws Exception {
        mvc.perform(GuestFlow.postJson("/api/v1/guest/otp/verify", "{\"challengeId\":null,\"code\":\"12a\"}", "en"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors.length()").value(2))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("challengeId"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("REQUIRED"))
                .andExpect(jsonPath("$.fieldErrors[1].field").value("code"))
                .andExpect(jsonPath("$.fieldErrors[1].code").value("INVALID_FORMAT"));
    }

    @Test
    void t4018_visitorsAndGuestSessionsOnly() throws Exception {
        for (String role : new String[] { "PATIENT", "DOCTOR", "ADMIN" }) {
            long id = accounts.create(role);
            mvc.perform(GuestFlow.otpVerify(null, null, accounts.accessOnly(id)))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        }
        // an expired access token is no session (S9-13 A); a guest session is allowed
        long patient = accounts.create("PATIENT");
        Cookie access = accounts.accessOnly(patient);
        clock.advance(Duration.ofMinutes(16));
        String phone = guests.newPhone();
        accounts.track(phone, null);
        String challengeId = start(phone);
        mvc.perform(GuestFlow.otpVerify(challengeId, GuestFlow.latestCode(sms, phone), access,
                        new Cookie(SessionCookies.GUEST, "any-guest-session")))
                .andExpect(status().isOk());
        clock.reset();
        mvc.perform(MockMvcRequestBuilders.post("/api/v1/guest/otp/verify").contentType(MediaType.APPLICATION_JSON)
                        .content(GuestFlow.verifyBody(OpaqueTokens.newToken(), "123456"))
                        .cookie(WebTestSupport.csrfCookie()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
    }

    private String start(String phone) throws Exception {
        return GuestFlow.challengeId(mvc.perform(GuestFlow.otpStart(phone, "en")).andExpect(status().isCreated())
                .andReturn());
    }
}

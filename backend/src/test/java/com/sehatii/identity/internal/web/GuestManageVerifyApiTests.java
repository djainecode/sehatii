package com.sehatii.identity.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sehatii.GuestFlow;
import com.sehatii.WebTestBase;
import com.sehatii.WebTestSupport;
import com.sehatii.WebTestSupport.GuestBookings.Booking;
import com.sehatii.identity.GuestSession;
import com.sehatii.identity.GuestSessions;
import com.sehatii.identity.internal.domain.OpaqueTokens;
import com.sehatii.identity.internal.security.SessionCookies;
import com.sehatii.notification.internal.sms.SimulatedSmsGateway;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * T-4020, EP-020 {@code POST /api/v1/guest/manage/verify} (contract 1.1; SQ-03; S-3; S5-04 A; CV-10.1; FR-GST-08):
 * the success status, with the appointment's id and {@code SEHATII_GS} (path /api/v1/guest, httpOnly, Lax, 30
 * minutes) for that appointment alone, which never passes for an access token; OTP_INVALID with {@code attemptsLeft},
 * OTP_ATTEMPTS_EXCEEDED and OTP_EXPIRED (expired, unknown, or the guest booking's challenge), none of which sets a
 * cookie; VALIDATION_FAILED; and the permission per role ("anyone", an expired access token included, S9-13 A).
 */
class GuestManageVerifyApiTests extends WebTestBase {

    @Autowired
    SimulatedSmsGateway sms;

    @Autowired
    GuestSessions sessions;

    @AfterEach
    void emptyThePanel() {
        sms.clear();
    }

    @Test
    void t4020_theRightCodeOpensAGuestSessionForThatAppointment() throws Exception {
        Instant t0 = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        clock.fixAt(t0);
        Booking booking = guests.create();
        Booking other = guests.create();
        String challengeId = start(booking);
        clock.advance(Duration.ofSeconds(20));

        Instant expiry = t0.plusSeconds(20).plus(Duration.ofMinutes(30));
        MvcResult result = mvc.perform(GuestFlow.manageVerify(challengeId, GuestFlow.latestCode(sms, booking.phone())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.appointmentId").value(booking.appointmentId()))
                .andExpect(jsonPath("$.sessionExpiresAt").value(expiry.toString()))
                .andReturn();

        String line = result.getResponse().getHeaders("Set-Cookie").stream()
                .filter(c -> c.startsWith(SessionCookies.GUEST + "=")).findFirst()
                .orElseThrow(() -> new AssertionError("no SEHATII_GS"));
        assertThat(line).contains("Path=/api/v1/guest").contains("Max-Age=1800").contains("HttpOnly")
                .contains("SameSite=Lax");
        // no account session is opened
        assertThat(result.getResponse().getHeaders("Set-Cookie"))
                .noneMatch(c -> c.startsWith(SessionCookies.ACCESS + "=")
                        || c.startsWith(SessionCookies.REFRESH + "="));
        String token = result.getResponse().getCookie(SessionCookies.GUEST).getValue();

        // IF-05: the session covers this appointment and no other, and expires 30 minutes after the code
        Optional<GuestSession> session = sessions.verify(token);
        assertThat(session).isPresent();
        assertThat(session.get().appointmentIds()).containsExactly(booking.appointmentId());
        assertThat(session.get().covers(other.appointmentId())).isFalse();
        assertThat(session.get().expiresAt()).isEqualTo(expiry);
        assertThat(jdbc.queryForObject("select state from identity.otp_challenge where phone = ?", String.class,
                booking.phone())).isEqualTo("VERIFIED");

        // the guest token is no access token: in SEHATII_AT it's refused like any token that doesn't verify
        mvc.perform(RegistrationFlow.me(new Cookie(SessionCookies.ACCESS, token)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("NOT_AUTHENTICATED"));
        // and an access token is no guest session
        long patient = accounts.create("PATIENT");
        assertThat(sessions.verify(accounts.accessOnly(patient).getValue())).isEmpty();
        assertThat(sessions.verify("not-a-token")).isEmpty();
        assertThat(sessions.verify(null)).isEmpty();
    }

    @Test
    void t4020_wrongCodesCountDown_andNoneSetsACookie() throws Exception {
        Booking booking = guests.create();
        String challengeId = start(booking);
        String right = GuestFlow.latestCode(sms, booking.phone());
        String wrong = right.equals("000000") ? "111111" : "000000";
        for (int left = 2; left >= 1; left--) {
            MvcResult refused = mvc.perform(GuestFlow.manageVerify(challengeId, wrong))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("OTP_INVALID"))
                    .andExpect(jsonPath("$.params.attemptsLeft").value(left))
                    .andReturn();
            assertThat(refused.getResponse().getHeaders("Set-Cookie")).noneMatch(c -> c.startsWith("SEHATII_"));
        }
        mvc.perform(GuestFlow.manageVerify(challengeId, wrong))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("OTP_ATTEMPTS_EXCEEDED"));
        // S9-09 A: dead stays dead, the right code included, and still no cookie
        MvcResult dead = mvc.perform(GuestFlow.manageVerify(challengeId, right))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("OTP_ATTEMPTS_EXCEEDED"))
                .andReturn();
        assertThat(dead.getResponse().getHeaders("Set-Cookie")).noneMatch(c -> c.startsWith("SEHATII_"));
        Map<String, Object> row = jdbc.queryForMap("select state, attempts from identity.otp_challenge where phone = ?",
                booking.phone());
        assertThat(row.get("state")).isEqualTo("DEAD");
        assertThat(((Number) row.get("attempts")).intValue()).isEqualTo(3);
    }

    @Test
    void t4020_anExpiredUnknownOrOtherFlowsChallengeIsExpired() throws Exception {
        Instant t0 = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        clock.fixAt(t0);
        Booking booking = guests.create();
        String challengeId = start(booking);
        String code = GuestFlow.latestCode(sms, booking.phone());
        clock.advance(Duration.ofMinutes(6));
        mvc.perform(GuestFlow.manageVerify(challengeId, code))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("OTP_EXPIRED"));
        clock.reset();
        mvc.perform(GuestFlow.manageVerify(OpaqueTokens.newToken(), "123456"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("OTP_EXPIRED"));
        // the guest booking's challenge, with its right code: another flow (S9-09 A), so no session
        String phone = guests.newPhone();
        accounts.track(phone, null);
        String bookingChallenge = GuestFlow.challengeId(mvc.perform(GuestFlow.otpStart(phone, "en"))
                .andExpect(status().isCreated()).andReturn());
        MvcResult other = mvc.perform(GuestFlow.manageVerify(bookingChallenge, GuestFlow.latestCode(sms, phone)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("OTP_EXPIRED"))
                .andReturn();
        assertThat(other.getResponse().getHeaders("Set-Cookie")).noneMatch(c -> c.startsWith("SEHATII_"));
        assertThat(jdbc.queryForObject("select state from identity.otp_challenge where phone = ?", String.class,
                phone)).isEqualTo("OPEN");
    }

    @Test
    void t4020_everyFieldCauseComesAtOnce() throws Exception {
        mvc.perform(GuestFlow.postJson("/api/v1/guest/manage/verify", "{\"challengeId\":\"short\",\"code\":null}",
                        "en"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors.length()").value(2))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("challengeId"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("INVALID_FORMAT"))
                .andExpect(jsonPath("$.fieldErrors[1].field").value("code"))
                .andExpect(jsonPath("$.fieldErrors[1].code").value("REQUIRED"));
    }

    @Test
    void t4020_anyoneMayVerify_anExpiredTokenIncluded() throws Exception {
        // each account role, with a live session
        for (String role : new String[] { "PATIENT", "DOCTOR", "ADMIN" }) {
            long id = accounts.create(role);
            Booking booking = guests.create();
            String challengeId = start(booking);
            mvc.perform(GuestFlow.manageVerify(challengeId, GuestFlow.latestCode(sms, booking.phone()),
                            accounts.session(id)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.appointmentId").value(booking.appointmentId()));
        }
        // S9-13 A: a logged-in user whose access token expired while reading the SMS still gets in
        long patient = accounts.create("PATIENT");
        Cookie[] session = accounts.session(patient);
        clock.advance(Duration.ofMinutes(16));
        Booking booking = guests.create();
        String challengeId = start(booking);
        mvc.perform(GuestFlow.manageVerify(challengeId, GuestFlow.latestCode(sms, booking.phone()), session))
                .andExpect(status().isOk());
        clock.reset();
        // a guest session already open for another appointment changes nothing: the new one replaces it
        Booking second = guests.create();
        String secondChallenge = start(second);
        MvcResult replaced = mvc.perform(GuestFlow.manageVerify(secondChallenge,
                        GuestFlow.latestCode(sms, second.phone()), new Cookie(SessionCookies.GUEST, "old-session")))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(sessions.verify(replaced.getResponse().getCookie(SessionCookies.GUEST).getValue()))
                .map(GuestSession::appointmentIds).contains(Set.of(second.appointmentId()));
        // CSRF comes first
        mvc.perform(MockMvcRequestBuilders.post("/api/v1/guest/manage/verify").contentType(MediaType.APPLICATION_JSON)
                        .content(GuestFlow.verifyBody(OpaqueTokens.newToken(), "123456"))
                        .cookie(WebTestSupport.csrfCookie()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
    }

    private String start(Booking booking) throws Exception {
        return GuestFlow.challengeId(mvc.perform(GuestFlow.manageStart(booking.manageToken(), "en"))
                .andExpect(status().isCreated()).andReturn());
    }
}

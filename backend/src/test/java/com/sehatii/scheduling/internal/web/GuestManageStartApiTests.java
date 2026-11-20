package com.sehatii.scheduling.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sehatii.GuestFlow;
import com.sehatii.WebTestBase;
import com.sehatii.WebTestSupport.GuestBookings.Booking;
import com.sehatii.identity.internal.domain.OpaqueTokens;
import com.sehatii.identity.internal.domain.Phones;
import com.sehatii.identity.internal.security.SessionCookies;
import com.sehatii.notification.internal.sms.SimulatedSmsGateway;
import jakarta.servlet.http.Cookie;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * T-4019, EP-019 {@code POST /api/v1/guest/manage/start} (contract 1.1; SQ-03; FL-04; S4-16; OWN-08; FR-GST-07,
 * FR-UX-08): the success status, the code going to the phone of the appointment's patient profile (IF-03, never the
 * guest-phone column) in the request's language; LINK_INVALID with {@code params.kind} (null for a token that matches
 * nothing, MANAGE for a revoked link, the link's own kind for another kind); VALIDATION_FAILED for a missing token;
 * OTP_RESEND_TOO_SOON with the masked phone; OT-05 on that appointment's open codes only; OTP_RATE_LIMITED; and the
 * permission per role ("anyone": a visitor, a guest session, each account role, and an expired access token, S9-13 A).
 * The guest bookings are made in the tables (GuestBookings): booking itself is EP-111, in slice 7.
 */
class GuestManageStartApiTests extends WebTestBase {

    private static final SecureRandom RANDOM = new SecureRandom();

    @Autowired
    SimulatedSmsGateway sms;

    @AfterEach
    void emptyThePanel() {
        sms.clear();
    }

    @Test
    void t4019_theCodeGoesToTheProfilesPhoneInTheRequestsLanguage() throws Exception {
        Instant t0 = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        clock.fixAt(t0);
        Booking booking = guests.create();
        // the guest-phone column says something else: EP-019 must read the profile's phone (finding 5)
        String column = guests.newPhone();
        jdbc.update("update scheduling.appointment set guest_phone = ? where id = ?", column, booking.appointmentId());

        mvc.perform(GuestFlow.manageStart(booking.manageToken(), "en"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.challengeId").value(Matchers.matchesPattern("^[A-Za-z0-9_-]{43}$")))
                .andExpect(jsonPath("$.maskedPhone").value(Phones.mask(booking.phone())))
                .andExpect(jsonPath("$.expiresAt").value(t0.plus(Duration.ofMinutes(5)).toString()))
                .andExpect(jsonPath("$.resendAvailableAt").value(t0.plusSeconds(60).toString()));
        assertThat(sms.newestFirst(null, booking.phone(), 10)).hasSize(1);
        assertThat(sms.newestFirst(null, column, 10)).isEmpty();
        // the request's language (CV-13), not the profile's (fr)
        assertThat(GuestFlow.latestSms(sms, booking.phone()).text()).startsWith("Sehatii: your code is ");

        Map<String, Object> row = jdbc.queryForMap("select purpose, state, context_appointment_id"
                + " from identity.otp_challenge where phone = ?", booking.phone());
        assertThat(row).containsEntry("purpose", "GUEST_MANAGE").containsEntry("state", "OPEN");
        assertThat(((Number) row.get("context_appointment_id")).longValue()).isEqualTo(booking.appointmentId());
    }

    @Test
    void t4019_aTokenThatIsntALiveManageLinkIsLinkInvalid() throws Exception {
        Booking booking = guests.create();
        mvc.perform(GuestFlow.manageStart(null, "en"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("token"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("REQUIRED"));
        // a token that matches nothing: kind null, whatever its shape
        for (String token : new String[] { OpaqueTokens.newToken(), "too-short", "a".repeat(200) }) {
            mvc.perform(GuestFlow.manageStart(token, "en"))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("LINK_INVALID"))
                    .andExpect(jsonPath("$.detail").value("Token unknown, used or expired"))
                    .andExpect(jsonPath("$.params.kind").value(Matchers.nullValue()));
        }
        // the appointment's confirm-attendance link isn't a manage link: its own kind
        String attendance = guests.addLink(booking.appointmentId(), "ATTENDANCE",
                Instant.parse("2031-01-01T00:00:00Z"));
        mvc.perform(GuestFlow.manageStart(attendance, "en"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.params.kind").value("ATTENDANCE"));
        // a revoked manage link
        guests.revokeLinks(booking.appointmentId());
        mvc.perform(GuestFlow.manageStart(booking.manageToken(), "en"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("LINK_INVALID"))
                .andExpect(jsonPath("$.params.kind").value("MANAGE"));
        assertThat(sms.newestFirst(null, booking.phone(), 10)).isEmpty();
        assertThat(jdbc.queryForObject("select count(*) from identity.otp_challenge where phone = ?", Integer.class,
                booking.phone())).isZero();
    }

    @Test
    void t4019_aReloadWithinSixtySecondsIsTooSoon_andKeepsTheMaskedPhone() throws Exception {
        Instant t0 = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        clock.fixAt(t0);
        Booking booking = guests.create();
        String first = GuestFlow.challengeId(mvc.perform(GuestFlow.manageStart(booking.manageToken(), "en"))
                .andExpect(status().isCreated()).andReturn());
        clock.advance(Duration.ofSeconds(10));
        // RV-01: the page keeps the challengeId, so the code already sent can still be entered
        mvc.perform(GuestFlow.manageStart(booking.manageToken(), "en"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "50"))
                .andExpect(jsonPath("$.code").value("OTP_RESEND_TOO_SOON"))
                .andExpect(jsonPath("$.params.maskedPhone").value(Phones.mask(booking.phone())))
                .andExpect(jsonPath("$.params.resendAvailableAt").value(t0.plusSeconds(60).toString()));
        clock.advance(Duration.ofSeconds(50));
        String second = GuestFlow.challengeId(mvc.perform(GuestFlow.manageStart(booking.manageToken(), "en"))
                .andExpect(status().isCreated()).andReturn());
        assertThat(second).isNotEqualTo(first);
        assertThat(jdbc.queryForList("select state from identity.otp_challenge where phone = ? order by id",
                String.class, booking.phone())).containsExactly("SUPERSEDED", "OPEN");
    }

    @Test
    void t4019_aNewCodeSupersedesOnlyThatAppointmentsOpenCodes() throws Exception {
        Instant t0 = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        clock.fixAt(t0);
        Booking a = guests.create();
        // the same phone's earlier booking, past (BR-07 allows one active booking per phone), with its own link
        Booking b = guests.create(a.phone(), "COMPLETED");
        // and a guest booking code for the same phone (another purpose)
        mvc.perform(GuestFlow.otpStart(a.phone(), "en")).andExpect(status().isCreated());

        mvc.perform(GuestFlow.manageStart(a.manageToken(), "en")).andExpect(status().isCreated());
        clock.advance(Duration.ofSeconds(61));
        mvc.perform(GuestFlow.manageStart(b.manageToken(), "en")).andExpect(status().isCreated());
        assertThat(states(a)).containsExactly("OPEN");
        assertThat(states(b)).containsExactly("OPEN");

        clock.advance(Duration.ofSeconds(61));
        mvc.perform(GuestFlow.manageStart(a.manageToken(), "en")).andExpect(status().isCreated());
        assertThat(states(a)).containsExactly("SUPERSEDED", "OPEN");
        assertThat(states(b)).as("another appointment's code stays alive (OT-05's scope)").containsExactly("OPEN");
        assertThat(jdbc.queryForList("select state from identity.otp_challenge where phone = ?"
                + " and purpose = 'GUEST_BOOKING'", String.class, a.phone())).containsExactly("OPEN");
    }

    @Test
    void t4019_fiveCodesPerHourPerNumberWhateverThePurpose() throws Exception {
        Instant t0 = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        clock.fixAt(t0);
        Booking booking = guests.create();
        for (int i = 0; i < 5; i++) {
            Instant at = t0.minus(Duration.ofMinutes(40 - i));
            jdbc.update("insert into identity.otp_challenge (challenge_hash, purpose, phone, code_hash, expires_at,"
                    + " resend_available_at, created_at, updated_at) values (?, 'GUEST_BOOKING', ?, ?, ?, ?, ?, ?)",
                    random32(), booking.phone(), random32(), utc(at.plusSeconds(300)), utc(at.plusSeconds(60)),
                    utc(at), utc(at));
        }
        mvc.perform(GuestFlow.manageStart(booking.manageToken(), "en"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("OTP_RATE_LIMITED"))
                .andExpect(header().string("Retry-After", Long.toString(Duration.ofMinutes(20).toSeconds())));
        assertThat(sms.newestFirst(null, booking.phone(), 1)).isEmpty();
    }

    @Test
    void t4019_anyoneMayOpenTheGate_anExpiredTokenIncluded() throws Exception {
        // a visitor, and a guest session
        mvc.perform(GuestFlow.manageStart(guests.create().manageToken(), "en")).andExpect(status().isCreated());
        mvc.perform(GuestFlow.manageStart(guests.create().manageToken(), "en",
                new Cookie(SessionCookies.GUEST, "any-guest-session"))).andExpect(status().isCreated());
        // every account role (GST-02: a logged-in user gets the same guest page)
        for (String role : new String[] { "PATIENT", "DOCTOR", "ADMIN" }) {
            long id = accounts.create(role);
            mvc.perform(GuestFlow.manageStart(guests.create().manageToken(), "en", accounts.session(id)))
                    .andExpect(status().isCreated());
        }
        // S9-13 A: an expired access token isn't 401 here, since the client never refreshes on /guest/**
        long patient = accounts.create("PATIENT");
        Cookie[] session = accounts.session(patient);
        clock.advance(Duration.ofMinutes(16));
        mvc.perform(GuestFlow.manageStart(guests.create().manageToken(), "en", session))
                .andExpect(status().isCreated());
        mvc.perform(GuestFlow.manageStart(guests.create().manageToken(), "en",
                new Cookie(SessionCookies.ACCESS, "not-a-token"))).andExpect(status().isCreated());
        // CSRF comes first
        mvc.perform(MockMvcRequestBuilders.post("/api/v1/guest/manage/start").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + guests.create().manageToken() + "\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
    }

    private java.util.List<String> states(Booking booking) {
        return jdbc.queryForList("select state from identity.otp_challenge where purpose = 'GUEST_MANAGE'"
                + " and context_appointment_id = ? order by id", String.class, booking.appointmentId());
    }

    private static byte[] random32() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return bytes;
    }

    private static OffsetDateTime utc(Instant instant) {
        return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}

package com.sehatii.scheduling.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.sehatii.GuestFlow;
import com.sehatii.PracticeFixtures;
import com.sehatii.WebTestBase;
import com.sehatii.identity.internal.security.SessionCookies;
import com.sehatii.notification.internal.sms.SimulatedSmsGateway;
import com.sehatii.search.internal.readmodel.SearchReadModel;
import jakarta.servlet.http.Cookie;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.UUID;
import java.util.regex.Matcher;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

/**
 * T-4114, EP-114 {@code GET /api/v1/guest/appointments/{id}} (contract 1.1; slice 7 guide, section 3), with T-5002 (a
 * guest session reaches only its appointment: 404 for any other) and T-2003 (SQ-03: the manage link, EP-019 and
 * EP-020's code, then EP-114 under the new session). No session, a session that doesn't verify, an expired one, or an
 * account session alone: 401 GUEST_SESSION_EXPIRED (permissions 1.8, check 3; never the account 401).
 *
 * <p>The guest bookings go through the real EP-111, with proofs written as EP-018 stores them, on the clock fixed on
 * Monday 4 January 2027 at 09:00 in Algiers; the fixture doctors work Tuesdays, 09:00 to 12:00.
 */
class GuestAppointmentReadApiTests extends WebTestBase {

    static final Instant NOW = Instant.parse("2027-01-04T08:00:00Z");
    static final Instant TUESDAY_10 = Instant.parse("2027-01-05T09:00:00Z");

    private static final SecureRandom RANDOM = new SecureRandom();

    @Autowired
    SearchReadModel readModel;

    @Autowired
    SimulatedSmsGateway sms;

    private PracticeFixtures fixtures;

    @BeforeEach
    void fixtures() {
        fixtures = new PracticeFixtures(jdbc, accounts, readModel);
        clock.fixAt(NOW);
    }

    @AfterEach
    void deleteTheDoctors() {
        fixtures.deleteCreated();
        sms.clear();
    }

    /** A guest booking made through EP-111: the appointment, the phone, the session cookie and the manage token. */
    private record Booked(long appointmentId, String phone, Cookie session, String manageToken) {
    }

    private Booked book(PracticeFixtures.Doctor d, Instant start) throws Exception {
        String phone = guests.newPhone();
        accounts.track(phone, null);
        byte[] raw = new byte[32];
        RANDOM.nextBytes(raw);
        String proof = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        jdbc.update("insert into identity.otp_proof (proof_hash, phone, expires_at) values (?, ?, ?)",
                MessageDigest.getInstance("SHA-256").digest(raw), phone,
                OffsetDateTime.ofInstant(clock.instant().plus(Duration.ofMinutes(10)), ZoneOffset.UTC));
        String address = accounts.newRemoteAddress();
        MvcResult result = mvc.perform(GuestFlow.postJson("/api/v1/guest/appointments",
                GuestBookingApiTests.guest(d.offeringIds().getFirst(), null, start, UUID.randomUUID(), phone, null,
                        proof), "fr").with(r -> {
                            r.setRemoteAddr(address);
                            return r;
                        }))
                .andExpect(status().isCreated()).andReturn();
        String body = result.getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(body, "$.appointment.id")).longValue();
        Matcher m = GuestBookingApiTests.MANAGE_URL.matcher(JsonPath.read(body, "$.manageUrl"));
        assertThat(m.matches()).isTrue();
        return new Booked(id, phone, result.getResponse().getCookie(SessionCookies.GUEST), m.group(1));
    }

    private ResultActions read(long appointmentId, Cookie... cookies) throws Exception {
        var request = get("/api/v1/guest/appointments/" + appointmentId).header(HttpHeaders.ACCEPT_LANGUAGE, "fr");
        if (cookies.length > 0) {
            request.cookie(cookies);
        }
        return mvc.perform(request);
    }

    private PracticeFixtures.Doctor doctor() {
        return fixtures.doctor("Guestread", "UROLOGY").inPerson("CABINET", "2501").windowDays(2).create();
    }

    @Test
    void t4114_theAppointmentUnderItsSession_theSameShapeAsEp113() throws Exception {
        PracticeFixtures.Doctor d = doctor();
        Booked b = book(d, TUESDAY_10);
        read(b.appointmentId(), b.session())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(b.appointmentId()))
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.startAt").value("2027-01-05T09:00:00Z"))
                .andExpect(jsonPath("$.doctor.slug").value(d.slug()))
                .andExpect(jsonPath("$.offering.type").value("CABINET"))
                .andExpect(jsonPath("$.offering.address.commune.code").value("2501"))
                .andExpect(jsonPath("$.allowedActions.cancel").value(true))
                .andExpect(jsonPath("$.blockedReasons.cancel").isEmpty())
                .andExpect(jsonPath("$.cancellationWindowHours").value(6))
                .andExpect(jsonPath("$.cancellation").isEmpty())
                .andExpect(jsonPath("$.createdAt").value("2027-01-04T08:00:00Z"));
        // still valid at the session's last second (30 minutes on), expired one second later (S-3)
        clock.fixAt(NOW.plus(Duration.ofMinutes(30)));
        read(b.appointmentId(), b.session()).andExpect(status().isOk());
        clock.fixAt(NOW.plus(Duration.ofMinutes(30)).plusSeconds(1));
        read(b.appointmentId(), b.session())
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("GUEST_SESSION_EXPIRED"));
    }

    @Test
    void t4114_noSession_aForgedOne_orAnAccountSessionAlone_401GuestSessionExpired() throws Exception {
        Booked b = book(doctor(), TUESDAY_10);
        read(b.appointmentId())
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("GUEST_SESSION_EXPIRED"));
        read(b.appointmentId(), new Cookie(SessionCookies.GUEST, "not-a-session"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("GUEST_SESSION_EXPIRED"));
        read(b.appointmentId(), accounts.session(fixtures.patient()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("GUEST_SESSION_EXPIRED"));
        read(0, b.session())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void t5002_aGuestSessionReachesOnlyItsAppointment_404ForAnyOther() throws Exception {
        PracticeFixtures.Doctor d = doctor();
        Booked mine = book(d, TUESDAY_10);
        Booked theirs = book(d, TUESDAY_10.plusSeconds(1200));
        read(theirs.appointmentId(), mine.session())
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        long patient = fixtures.patient();
        long accountsAppointment = fixtures.appointmentFor(d, d.offeringIds().getFirst(), "CABINET", patient,
                TUESDAY_10.plusSeconds(3600), 20, "CONFIRMED");
        read(accountsAppointment, mine.session()).andExpect(status().isNotFound());
        read(999_999_999L, mine.session()).andExpect(status().isNotFound());
        // each session still reads its own
        read(theirs.appointmentId(), theirs.session()).andExpect(status().isOk());
    }

    @Test
    void t2003_sq03_theManageLink_theCode_thenTheAppointmentUnderTheNewSession() throws Exception {
        Booked b = book(doctor(), TUESDAY_10);
        // a new browser: only the link (the manage token), no cookie
        String address = accounts.newRemoteAddress();
        MvcResult started = mvc.perform(GuestFlow.manageStart(b.manageToken(), "fr").with(r -> {
            r.setRemoteAddr(address);
            return r;
        })).andExpect(status().isCreated()).andReturn();
        MvcResult verified = mvc.perform(GuestFlow.manageVerify(GuestFlow.challengeId(started),
                GuestFlow.latestCode(sms, b.phone())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.appointmentId").value(b.appointmentId()))
                .andReturn();
        Cookie session = verified.getResponse().getCookie(SessionCookies.GUEST);
        assertThat(session).isNotNull();
        read(b.appointmentId(), session)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(b.appointmentId()))
                .andExpect(jsonPath("$.status").value("CONFIRMED"));
    }
}

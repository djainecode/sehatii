package com.sehatii.scheduling.internal.web;

import static com.sehatii.scheduling.internal.web.PatientRescheduleApiTests.NOW;
import static com.sehatii.scheduling.internal.web.PatientRescheduleApiTests.TUESDAY_10;
import static com.sehatii.scheduling.internal.web.PatientRescheduleApiTests.WEDNESDAY_10;
import static com.sehatii.scheduling.internal.web.PatientRescheduleApiTests.body;
import static com.sehatii.scheduling.internal.web.PatientRescheduleApiTests.number;
import static com.sehatii.scheduling.internal.web.PatientRescheduleApiTests.replacementOf;
import static com.sehatii.scheduling.internal.web.PatientRescheduleApiTests.waitForReschedule;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.sehatii.PracticeFixtures;
import com.sehatii.WebTestBase;
import com.sehatii.WebTestSupport;
import com.sehatii.identity.GuestSession;
import com.sehatii.identity.GuestSessions;
import com.sehatii.identity.internal.security.SessionCookies;
import com.sehatii.scheduling.AppointmentBooked;
import com.sehatii.scheduling.AppointmentCancelled;
import com.sehatii.scheduling.AppointmentRescheduled;
import com.sehatii.scheduling.internal.domain.LinkTokens;
import com.sehatii.search.internal.readmodel.SearchReadModel;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

/**
 * T-4123, EP-123 {@code POST /api/v1/guest/appointments/{appointmentId}/reschedule} (contract 1.1; slice 8 guide,
 * section 2): AP-06 under the guest session, as EP-121. The answer adds the new appointment's own manage link (a fresh
 * MANAGE token, S4-14) and sets {@code SEHATII_GS} again for the old and the new appointment, keeping the current
 * session's expiry (S9-36 A; S5-04 A; security summary 1.2): {@code sessionExpiresAt} and the new token's expiry are
 * the old session's, not 30 minutes from the reschedule. A retry with the same key, phone and start within 10 minutes
 * answers the same new appointment with a fresh link and the cookie again (CV-12, as EP-111). The row's
 * {@code cancelled_by} is PATIENT (log 9.2), the history's actor GUEST with no account, and EV-14 and EV-15 say GUEST.
 * No session, a forged, expired or account-only one is 401 GUEST_SESSION_EXPIRED; an appointment the session doesn't
 * cover is 404 (OWN-02). CSRF first.
 *
 * <p>The guest sessions are issued through IF-05 as EP-020 issues them, on the clock fixed on Monday 4 January 2027 at
 * 09:00 in Algiers. Each success waits for the reschedule's publications to complete before the clean-up.
 */
@RecordApplicationEvents
class GuestRescheduleApiTests extends WebTestBase {

    @Autowired
    SearchReadModel readModel;

    @Autowired
    GuestSessions guestSessions;

    @Autowired
    ApplicationEvents events;

    private PracticeFixtures fixtures;
    private PracticeFixtures.Doctor doctor;
    private long offering;

    @BeforeEach
    void fixtures() {
        fixtures = new PracticeFixtures(jdbc, accounts, readModel);
        clock.fixAt(NOW);
        doctor = fixtures.doctor("Guestmove", "UROLOGY").inPerson("CABINET", "2501").windowDays(2, 3).create();
        offering = doctor.offeringIds().getFirst();
    }

    @AfterEach
    void deleteTheDoctors() {
        fixtures.deleteCreated();
    }

    private static String path(long id) {
        return "/api/v1/guest/appointments/" + id + "/reschedule";
    }

    private ResultActions reschedule(String path, String json, Cookie... cookies) throws Exception {
        Cookie[] all = new Cookie[cookies.length + 1];
        all[0] = WebTestSupport.csrfCookie();
        System.arraycopy(cookies, 0, all, 1, cookies.length);
        return mvc.perform(post(path).header(WebTestSupport.CSRF_HEADER, WebTestSupport.CSRF_VALUE)
                .header(HttpHeaders.ACCEPT_LANGUAGE, "fr").contentType(MediaType.APPLICATION_JSON).content(json)
                .cookie(all));
    }

    private long guestAppointment(Instant start) {
        return fixtures.guestAppointment(doctor, offering, start, 20, null, "fr");
    }

    /** A guest session for these appointments, expiring at {@code expiresAt}, as EP-020 issues one. */
    private Cookie session(Set<Long> appointments, Instant expiresAt) {
        return new Cookie(SessionCookies.GUEST, guestSessions.issue(appointments, expiresAt).token());
    }

    private Map<String, Object> row(long appointment) {
        return jdbc.queryForMap("select status, origin, guest_phone, patient_profile_id, cancelled_by,"
                + " cancel_reason_kind, cancel_late, replaces_appointment_id, replaced_by_appointment_id, version from"
                + " scheduling.appointment where id = ?", appointment);
    }

    private void assertNothingHappened(long old, Map<String, Object> before) {
        assertThat(row(old)).isEqualTo(before);
        assertThat(jdbc.queryForObject("select count(*) from scheduling.appointment_status_history where"
                + " appointment_id = ?", Integer.class, old)).isZero();
        assertThat(replacementOf(jdbc, old)).isNull();
        assertThat(events.stream(AppointmentRescheduled.class).filter(e -> e.oldAppointmentId() == old)).isEmpty();
    }

    /** The {@code SEHATII_GS} line of the answer's Set-Cookie headers. */
    private static String sessionCookieLine(MvcResult result) {
        return result.getResponse().getHeaders("Set-Cookie").stream()
                .filter(c -> c.startsWith(SessionCookies.GUEST + "=")).findFirst()
                .orElseThrow(() -> new AssertionError("no SEHATII_GS"));
    }

    /** The manage token at the end of the answer's {@code manageUrl} (CV-15: {@code <base>/m#t=<token>}). */
    private static String manageToken(MvcResult result) throws Exception {
        String url = JsonPath.read(result.getResponse().getContentAsString(), "$.manageUrl");
        assertThat(url).matches(".*/m#t=[A-Za-z0-9_-]{43}");
        return url.substring(url.indexOf("#t=") + 3);
    }

    private boolean isManageLinkOf(long appointment, String token) {
        return jdbc.queryForObject("select count(*) from scheduling.appointment_link where appointment_id = ? and"
                + " kind = 'MANAGE' and token_hash = ?", Integer.class, appointment, LinkTokens.hashOf(token)) == 1;
    }

    @Test
    void t4123_reschedules_theNewAppointmentsOwnLink_andTheSessionKeepsItsOriginalExpiry() throws Exception {
        long a = guestAppointment(TUESDAY_10);
        Instant expiry = NOW.plus(Duration.ofMinutes(30));
        Cookie opened = session(Set.of(a), expiry);
        // 20 minutes into the session: the new session must still end at the original expiry (S9-36 A)
        clock.fixAt(NOW.plus(Duration.ofMinutes(20)));
        MvcResult result = reschedule(path(a), body(WEDNESDAY_10, UUID.randomUUID()), opened)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.previousAppointmentId").value(a))
                .andExpect(jsonPath("$.appointment.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.appointment.startAt").value("2027-01-06T09:00:00Z"))
                .andExpect(jsonPath("$.sessionExpiresAt").value(expiry.toString()))
                .andReturn();
        long fresh = replacementOf(jdbc, a);

        // the cookie: the old and the new appointment, the original expiry, Max-Age what's left of it (10 minutes)
        assertThat(sessionCookieLine(result)).contains("Path=/api/v1/guest").contains("HttpOnly")
                .contains("Max-Age=600");
        String token = result.getResponse().getCookie(SessionCookies.GUEST).getValue();
        Optional<GuestSession> session = guestSessions.verify(token);
        assertThat(session).isPresent();
        assertThat(session.get().appointmentIds()).containsExactlyInAnyOrder(a, fresh);
        assertThat(session.get().expiresAt()).as("not 30 minutes from the reschedule").isEqualTo(expiry);

        // the new appointment's own manage link
        assertThat(isManageLinkOf(fresh, manageToken(result))).isTrue();

        // the rows: the old one cancelled by the patient's side and linked; the new one the same guest's
        Map<String, Object> old = row(a);
        Map<String, Object> created = row(fresh);
        assertThat(old).containsEntry("status", "CANCELLED_BY_PATIENT").containsEntry("cancelled_by", "PATIENT")
                .containsEntry("cancel_reason_kind", "RESCHEDULED");
        assertThat(number(old.get("replaced_by_appointment_id"))).isEqualTo(fresh);
        assertThat(created).containsEntry("status", "CONFIRMED").containsEntry("origin", "GUEST")
                .containsEntry("guest_phone", old.get("guest_phone"))
                .containsEntry("patient_profile_id", old.get("patient_profile_id"));
        assertThat(number(created.get("replaces_appointment_id"))).isEqualTo(a);
        Map<String, Object> h = jdbc.queryForMap("select actor_kind, actor_account_id, reason_kind from"
                + " scheduling.appointment_status_history where appointment_id = ?", a);
        assertThat(h).containsEntry("actor_kind", "GUEST").containsEntry("reason_kind", "RESCHEDULED");
        assertThat(h.get("actor_account_id")).isNull();
        assertThat(events.stream(AppointmentCancelled.class))
                .containsExactly(new AppointmentCancelled(a, doctor.doctorId(), "GUEST", "RESCHEDULED"));
        assertThat(events.stream(AppointmentRescheduled.class))
                .containsExactly(new AppointmentRescheduled(a, fresh, "GUEST"));
        assertThat(events.stream(AppointmentBooked.class))
                .containsExactly(new AppointmentBooked(fresh, doctor.doctorId(), "ONLINE", a));

        // the new cookie opens both (GST-02): the new one confirmed, the old one cancelled
        Cookie renewed = new Cookie(SessionCookies.GUEST, token);
        mvc.perform(get("/api/v1/guest/appointments/" + fresh).cookie(renewed))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));
        mvc.perform(get("/api/v1/guest/appointments/" + a).cookie(renewed))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED_BY_PATIENT"));
        waitForReschedule(jdbc, a, fresh);
    }

    @Test
    void t4123_aRetryWithin10Minutes_200_theSameNewAppointment_aFreshLink_andTheCookieAgain() throws Exception {
        long a = guestAppointment(TUESDAY_10);
        Instant expiry = NOW.plus(Duration.ofMinutes(30));
        Cookie opened = session(Set.of(a), expiry);
        UUID key = UUID.randomUUID();
        MvcResult first = reschedule(path(a), body(WEDNESDAY_10, key), opened).andExpect(status().isOk()).andReturn();
        long fresh = replacementOf(jdbc, a);
        String token1 = manageToken(first);

        // the first answer and its cookie were lost: the same request with the session the guest still holds
        clock.fixAt(NOW.plus(Duration.ofMinutes(9)));
        MvcResult retry = reschedule(path(a), body(WEDNESDAY_10, key), opened)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.appointment.id").value(fresh))
                .andExpect(jsonPath("$.previousAppointmentId").value(a))
                .andExpect(jsonPath("$.sessionExpiresAt").value(expiry.toString()))
                .andReturn();
        String token2 = manageToken(retry);
        assertThat(token2).as("a fresh link").isNotEqualTo(token1);
        assertThat(isManageLinkOf(fresh, token1)).as("the first link still opens it (BR-06)").isTrue();
        assertThat(isManageLinkOf(fresh, token2)).isTrue();
        assertThat(sessionCookieLine(retry)).contains("Max-Age=1260");
        assertThat(guestSessions.verify(retry.getResponse().getCookie(SessionCookies.GUEST).getValue()))
                .hasValueSatisfying(s -> assertThat(s.appointmentIds()).containsExactlyInAnyOrder(a, fresh));
        assertThat(replacementOf(jdbc, a)).isEqualTo(fresh);
        assertThat(events.stream(AppointmentRescheduled.class)).as("one reschedule").hasSize(1);

        // past the proof's 10 minutes, or for another start: the key belongs to another booking
        clock.fixAt(NOW.plus(Duration.ofMinutes(11)));
        reschedule(path(a), body(WEDNESDAY_10, key), opened)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
        reschedule(path(a), body(WEDNESDAY_10.plus(Duration.ofMinutes(20)), key), opened)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
        waitForReschedule(jdbc, a, fresh);
    }

    @Test
    void t4123_theGuardAndTheNewStartsRules_409_andTheOldAppointmentStays() throws Exception {
        Instant expiry = NOW.plus(Duration.ofMinutes(30));
        // not confirmed
        long cancelled = guestAppointment(TUESDAY_10);
        jdbc.update("update scheduling.appointment set status = 'CANCELLED_BY_PATIENT', cancelled_at = now(),"
                + " cancelled_by = 'PATIENT', cancel_reason_kind = 'NONE', cancel_late = false,"
                + " cancel_window_hours = 6 where id = ?", cancelled);
        Map<String, Object> before = row(cancelled);
        reschedule(path(cancelled), body(WEDNESDAY_10, UUID.randomUUID()), session(Set.of(cancelled), expiry))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATE_TRANSITION"))
                .andExpect(jsonPath("$.params.currentStatus").value("CANCELLED_BY_PATIENT"));
        assertNothingHappened(cancelled, before);

        // the new start's rules: taken, not offered
        long a = guestAppointment(TUESDAY_10.plus(Duration.ofHours(1)));
        Cookie s = session(Set.of(a), expiry);
        before = row(a);
        fixtures.occupy(doctor, offering, WEDNESDAY_10, 20);
        reschedule(path(a), body(WEDNESDAY_10, UUID.randomUUID()), s)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SLOT_TAKEN"));
        reschedule(path(a), body(WEDNESDAY_10.plusSeconds(300), UUID.randomUUID()), s)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SLOT_NOT_AVAILABLE"));

        // locked
        jdbc.update("update practitioner.offering set modification_policy_override = 'LOCKED' where id = ?", offering);
        reschedule(path(a), body(WEDNESDAY_10.plus(Duration.ofMinutes(20)), UUID.randomUUID()), s)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MODIFICATION_LOCKED"));
        jdbc.update("update practitioner.offering set modification_policy_override = null where id = ?", offering);

        // the doctor suspended since
        jdbc.update("update scheduling.doctor_snapshot set suspended = true where doctor_id = ?", doctor.doctorId());
        reschedule(path(a), body(WEDNESDAY_10.plus(Duration.ofMinutes(20)), UUID.randomUUID()), s)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DOCTOR_NOT_BOOKABLE"))
                .andExpect(jsonPath("$.params.reason").value("SUSPENDED"));
        jdbc.update("update scheduling.doctor_snapshot set suspended = false where doctor_id = ?", doctor.doctorId());

        // inside the lead time, then from the start on (each with a session live at that moment)
        Instant tuesday0930 = Instant.parse("2027-01-05T08:30:00Z");
        clock.fixAt(tuesday0930);
        Cookie later = session(Set.of(a), tuesday0930.plus(Duration.ofMinutes(30)));
        reschedule(path(a), body(Instant.parse("2027-01-05T09:20:00Z"), UUID.randomUUID()), later)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LEAD_TIME_NOT_MET"));
        Instant started = TUESDAY_10.plus(Duration.ofHours(1));
        clock.fixAt(started);
        reschedule(path(a), body(WEDNESDAY_10.plus(Duration.ofMinutes(20)), UUID.randomUUID()),
                session(Set.of(a), started.plus(Duration.ofMinutes(30))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("APPOINTMENT_STARTED"));
        assertNothingHappened(a, before);
    }

    @Test
    void t4123_whoMayReschedule_401GuestSessionExpired_404Uncovered_400TheFields_403Csrf() throws Exception {
        long a = guestAppointment(TUESDAY_10);
        long other = guestAppointment(TUESDAY_10.plus(Duration.ofHours(1)));
        Map<String, Object> before = row(a);
        String json = body(WEDNESDAY_10, UUID.randomUUID());
        Instant expiry = NOW.plus(Duration.ofMinutes(30));
        reschedule(path(a), json)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("GUEST_SESSION_EXPIRED"));
        reschedule(path(a), json, new Cookie(SessionCookies.GUEST, "not-a-jwt"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("GUEST_SESSION_EXPIRED"));
        reschedule(path(a), json, accounts.session(fixtures.patient()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("GUEST_SESSION_EXPIRED"));
        reschedule(path(a), json, session(Set.of(other), expiry))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        reschedule(path(a), body(null, null), session(Set.of(a), expiry))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mvc.perform(post(path(a)).contentType(MediaType.APPLICATION_JSON).content(json)
                        .cookie(session(Set.of(a), expiry)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        // a session one second past its expiry (the exp second still counts)
        Cookie live = session(Set.of(a), expiry);
        clock.fixAt(expiry.plusSeconds(1));
        reschedule(path(a), json, live)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("GUEST_SESSION_EXPIRED"));
        assertNothingHappened(a, before);
    }
}

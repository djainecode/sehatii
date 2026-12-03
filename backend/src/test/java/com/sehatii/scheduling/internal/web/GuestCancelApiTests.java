package com.sehatii.scheduling.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sehatii.PracticeFixtures;
import com.sehatii.WebTestBase;
import com.sehatii.WebTestSupport;
import com.sehatii.identity.GuestSessions;
import com.sehatii.identity.internal.security.SessionCookies;
import com.sehatii.scheduling.AppointmentCancelled;
import com.sehatii.search.internal.readmodel.SearchReadModel;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.ResultActions;

/**
 * T-4122, EP-122 {@code POST /api/v1/guest/appointments/{appointmentId}/cancel} (contract 1.1; slice 8 guide,
 * section 1): AP-05 under the guest session, as EP-120. The row's {@code cancelled_by} is PATIENT (log 9.2), the
 * history's actor GUEST with no account, and EV-14's {@code by} GUEST (slice 8 guide, section 4, item 1), which sends
 * NT-03 to the doctor. No session, an expired one or an account session alone is 401 GUEST_SESSION_EXPIRED (as EP-114);
 * an appointment the session doesn't cover is 404 (OWN-02); not CONFIRMED is 409 INVALID_STATE_TRANSITION; from the
 * start on, 409 APPOINTMENT_STARTED. CSRF first. The session stays as it was: GST-02 shows the cancelled status.
 *
 * <p>The guest sessions are issued through IF-05 as EP-020 issues them; the clock is fixed on Monday 4 January 2027 at
 * 09:00 in Algiers. Each success waits for EV-14's publication to complete before the clean-up.
 */
@RecordApplicationEvents
class GuestCancelApiTests extends WebTestBase {

    static final Instant NOW = Instant.parse("2027-01-04T08:00:00Z");
    static final Instant TUESDAY_10 = Instant.parse("2027-01-05T09:00:00Z");

    @Autowired
    SearchReadModel readModel;

    @Autowired
    GuestSessions guestSessions;

    @Autowired
    ApplicationEvents events;

    private PracticeFixtures fixtures;
    private PracticeFixtures.Doctor doctor;

    @BeforeEach
    void fixtures() {
        fixtures = new PracticeFixtures(jdbc, accounts, readModel);
        clock.fixAt(NOW);
        doctor = fixtures.doctor("Guestcancel", "UROLOGY").inPerson("CABINET", "2501").create();
    }

    @AfterEach
    void deleteTheDoctors() {
        fixtures.deleteCreated();
    }

    private static String path(long id) {
        return "/api/v1/guest/appointments/" + id + "/cancel";
    }

    private ResultActions cancel(String path, Cookie... cookies) throws Exception {
        Cookie[] all = new Cookie[cookies.length + 1];
        all[0] = WebTestSupport.csrfCookie();
        System.arraycopy(cookies, 0, all, 1, cookies.length);
        return mvc.perform(post(path).header(WebTestSupport.CSRF_HEADER, WebTestSupport.CSRF_VALUE)
                .header(HttpHeaders.ACCEPT_LANGUAGE, "fr").cookie(all));
    }

    private long guestAppointment(Instant start) {
        return fixtures.guestAppointment(doctor, doctor.offeringIds().getFirst(), start, 20, null, "fr");
    }

    /** A guest session for these appointments, 30 minutes from the clock's now, as EP-020 issues it. */
    private Cookie session(Set<Long> appointments) {
        return new Cookie(SessionCookies.GUEST,
                guestSessions.issue(appointments, clock.instant().plus(Duration.ofMinutes(30))).token());
    }

    private Map<String, Object> row(long appointment) {
        return jdbc.queryForMap("select status, cancelled_by, cancel_reason_kind, cancel_late, cancel_window_hours"
                + " from scheduling.appointment where id = ?", appointment);
    }

    private Map<String, Object> onlyHistoryRow(long appointment) {
        return jdbc.queryForMap("select from_status, to_status, actor_kind, actor_account_id, reason_kind, late,"
                + " window_hours from scheduling.appointment_status_history where appointment_id = ?", appointment);
    }

    @Test
    void t4122_cancelsTheAppointmentTheSessionCovers_byPatientInTheRow_byGuestInTheHistoryAndEv14() throws Exception {
        long a = guestAppointment(TUESDAY_10);
        Cookie session = session(Set.of(a));
        cancel(path(a), session)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(a))
                .andExpect(jsonPath("$.status").value("CANCELLED_BY_PATIENT"))
                .andExpect(jsonPath("$.cancellation.by").value("PATIENT"))
                .andExpect(jsonPath("$.cancellation.reasonKind").value("NONE"))
                .andExpect(jsonPath("$.cancellation.late").value(false))
                .andExpect(jsonPath("$.allowedActions.cancel").value(false));
        assertThat(row(a)).containsEntry("status", "CANCELLED_BY_PATIENT").containsEntry("cancelled_by", "PATIENT")
                .containsEntry("cancel_reason_kind", "NONE").containsEntry("cancel_late", false);
        assertThat(((Number) row(a).get("cancel_window_hours")).intValue()).isEqualTo(6);
        Map<String, Object> h = onlyHistoryRow(a);
        assertThat(h).containsEntry("from_status", "CONFIRMED").containsEntry("to_status", "CANCELLED_BY_PATIENT")
                .containsEntry("actor_kind", "GUEST").containsEntry("reason_kind", "NONE").containsEntry("late", false);
        assertThat(h.get("actor_account_id")).isNull();
        assertThat(((Number) h.get("window_hours")).intValue()).isEqualTo(6);
        assertThat(events.stream(AppointmentCancelled.class))
                .containsExactly(new AppointmentCancelled(a, doctor.doctorId(), "GUEST", "NONE"));

        // the session still opens it, now cancelled (GST-02)
        mvc.perform(get("/api/v1/guest/appointments/" + a).cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED_BY_PATIENT"))
                .andExpect(jsonPath("$.blockedReasons.cancel").value("TERMINAL"));

        // NT-03 to the doctor
        PatientCancelApiTests.waitForEv14(jdbc, a);
        assertThat(jdbc.queryForList("select source_key from notification.inbox_message where account_id = ?",
                String.class, doctor.accountId())).containsExactly("EV-14:a" + a + ":acc" + doctor.accountId()
                        + ":NT-03");
    }

    @Test
    void t4122_lateInsideTheWindow_andFromTheStartOn_409AppointmentStarted() throws Exception {
        long late = guestAppointment(TUESDAY_10);
        clock.fixAt(TUESDAY_10.minus(Duration.ofHours(2)));
        cancel(path(late), session(Set.of(late)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cancellation.late").value(true));
        assertThat(row(late)).containsEntry("cancel_late", true);
        PatientCancelApiTests.waitForEv14(jdbc, late);

        // a second guest (another phone): its appointment has started
        long started = guestAppointment(TUESDAY_10.plus(Duration.ofHours(1)));
        clock.fixAt(TUESDAY_10.plus(Duration.ofHours(1)));
        Cookie session = new Cookie(SessionCookies.GUEST, guestSessions.issue(Set.of(started),
                TUESDAY_10.plus(Duration.ofHours(1)).plus(Duration.ofMinutes(30))).token());
        cancel(path(started), session)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("APPOINTMENT_STARTED"));
        assertThat(row(started)).containsEntry("status", "CONFIRMED");
    }

    @Test
    void t4122_noSession_anExpiredOne_orAnAccountSessionAlone_401GuestSessionExpired() throws Exception {
        long a = guestAppointment(TUESDAY_10);
        cancel(path(a))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("GUEST_SESSION_EXPIRED"));
        cancel(path(a), new Cookie(SessionCookies.GUEST, "not-a-session"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("GUEST_SESSION_EXPIRED"));
        cancel(path(a), accounts.session(fixtures.patient()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("GUEST_SESSION_EXPIRED"));
        Cookie session = session(Set.of(a));
        clock.fixAt(NOW.plus(Duration.ofMinutes(30)).plusSeconds(1));
        cancel(path(a), session)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("GUEST_SESSION_EXPIRED"));
        mvc.perform(post(path(a)).cookie(session(Set.of(a))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        assertThat(row(a)).containsEntry("status", "CONFIRMED");
        assertThat(events.stream(AppointmentCancelled.class)).isEmpty();
    }

    @Test
    void t4122_anAppointmentTheSessionDoesntCover_404_andNotConfirmed_409() throws Exception {
        long a = guestAppointment(TUESDAY_10);
        long b = guestAppointment(TUESDAY_10.plus(Duration.ofHours(1)));
        cancel(path(b), session(Set.of(a)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        assertThat(row(b)).containsEntry("status", "CONFIRMED");
        jdbc.update("update scheduling.appointment set status = 'CANCELLED_BY_DOCTOR', cancelled_at = now(),"
                + " cancelled_by = 'DOCTOR', cancel_reason_kind = 'WRITTEN', cancel_reason = 'Closed', cancel_late"
                + " = false where id = ?", a);
        cancel(path(a), session(Set.of(a)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATE_TRANSITION"))
                .andExpect(jsonPath("$.params.currentStatus").value("CANCELLED_BY_DOCTOR"));
        assertThat(events.stream(AppointmentCancelled.class)).isEmpty();
    }
}

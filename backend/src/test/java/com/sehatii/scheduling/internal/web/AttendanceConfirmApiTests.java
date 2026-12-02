package com.sehatii.scheduling.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sehatii.PracticeFixtures;
import com.sehatii.WebTestBase;
import com.sehatii.WebTestSupport;
import com.sehatii.identity.GuestSessions;
import com.sehatii.identity.internal.security.SessionCookies;
import com.sehatii.search.internal.readmodel.SearchReadModel;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.ResultActions;

/**
 * T-4137, EP-137 {@code POST /api/v1/patient/appointments/{appointmentId}/confirm-attendance}, and T-4138, EP-138
 * {@code POST /api/v1/guest/appointments/{appointmentId}/confirm-attendance} (contract 1.1; slice 9 guide, section 3):
 * AP-10 from PAT-03 and GST-02, answering the full {@code Appointment}. A first confirmation sets the timestamp, the
 * status and the history unchanged; a repeat is 200, changes nothing, and shows {@code confirmAttendance} false with
 * ALREADY_CONFIRMED (S4-19); not CONFIRMED, or started, is 409 INVALID_STATE_TRANSITION with {@code currentStatus};
 * another's appointment is 404 (OWN-01, OWN-02). EP-137 is PATIENT only; EP-138 needs the guest session (no session,
 * an expired one or an account session alone: 401 GUEST_SESSION_EXPIRED, as EP-114). CSRF first on both.
 *
 * <p>The appointments are written straight into the table, on the clock fixed on Monday 4 January 2027 at 09:00 in
 * Algiers; the guest sessions are issued through IF-05 as EP-020 issues them.
 */
class AttendanceConfirmApiTests extends WebTestBase {

    static final Instant NOW = Instant.parse("2027-01-04T08:00:00Z");
    static final Instant TUESDAY_10 = Instant.parse("2027-01-05T09:00:00Z");

    @Autowired
    SearchReadModel readModel;

    @Autowired
    GuestSessions guestSessions;

    private PracticeFixtures fixtures;
    private PracticeFixtures.Doctor doctor;

    @BeforeEach
    void fixtures() {
        fixtures = new PracticeFixtures(jdbc, accounts, readModel);
        clock.fixAt(NOW);
        doctor = fixtures.doctor("Attend", "UROLOGY").inPerson("CABINET", "2501").create();
    }

    @AfterEach
    void deleteTheDoctors() {
        fixtures.deleteCreated();
    }

    private static String patientPath(long id) {
        return "/api/v1/patient/appointments/" + id + "/confirm-attendance";
    }

    private static String guestPath(long id) {
        return "/api/v1/guest/appointments/" + id + "/confirm-attendance";
    }

    /** A POST with the CSRF pair, in French, with these cookies. */
    private ResultActions confirm(String path, Cookie... cookies) throws Exception {
        Cookie[] all = new Cookie[cookies.length + 1];
        all[0] = WebTestSupport.csrfCookie();
        System.arraycopy(cookies, 0, all, 1, cookies.length);
        return mvc.perform(post(path).header(WebTestSupport.CSRF_HEADER, WebTestSupport.CSRF_VALUE)
                .header(HttpHeaders.ACCEPT_LANGUAGE, "fr").cookie(all));
    }

    private long patientAppointment(long patient, Instant start, String status) {
        return fixtures.appointmentFor(doctor, doctor.offeringIds().getFirst(), "CABINET", patient, start, 20, status);
    }

    private Cookie guestSession(Set<Long> appointments, Instant expiresAt) {
        return new Cookie(SessionCookies.GUEST, guestSessions.issue(appointments, expiresAt).token());
    }

    private Map<String, Object> row(long appointment) {
        return jdbc.queryForMap("select status, attendance_confirmed_at, version, (select count(*) from"
                + " scheduling.appointment_status_history h where h.appointment_id = a.id) as history from"
                + " scheduling.appointment a where id = ?", appointment);
    }

    private static Instant at(Object value) {
        // a timestamptz column read through queryForMap comes back as java.sql.Timestamp
        if (value instanceof java.sql.Timestamp ts) {
            return ts.toInstant();
        }
        return value == null ? null : ((OffsetDateTime) value).toInstant();
    }

    @Test
    void t4137_confirmsTheCallersAppointment_theStatusAndHistoryUnchanged_andARepeatSucceeds() throws Exception {
        long patient = fixtures.patient();
        long a = patientAppointment(patient, TUESDAY_10, "CONFIRMED");
        Map<String, Object> before = row(a);
        confirm(patientPath(a), accounts.session(patient))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(a))
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.attendanceConfirmedAt").value("2027-01-04T08:00:00Z"))
                .andExpect(jsonPath("$.allowedActions.confirmAttendance").value(false))
                .andExpect(jsonPath("$.blockedReasons.confirmAttendance").value("ALREADY_CONFIRMED"))
                .andExpect(jsonPath("$.allowedActions.cancel").value(true))
                .andExpect(jsonPath("$.offering.address.commune.code").value("2501"));
        Map<String, Object> after = row(a);
        assertThat(at(after.get("attendance_confirmed_at"))).isEqualTo(NOW);
        assertThat(after.get("status")).isEqualTo("CONFIRMED");
        assertThat(after.get("history")).as("AP-10 writes no history row").isEqualTo(before.get("history"));

        clock.fixAt(NOW.plus(Duration.ofMinutes(10)));
        confirm(patientPath(a), accounts.session(patient))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.attendanceConfirmedAt").value("2027-01-04T08:00:00Z"))
                .andExpect(jsonPath("$.blockedReasons.confirmAttendance").value("ALREADY_CONFIRMED"));
        assertThat(row(a)).as("a repeat changes nothing (S4-19)").isEqualTo(after);
    }

    @Test
    void t4137_notConfirmed_orStarted_is409InvalidStateTransition_withTheCurrentStatus() throws Exception {
        long patient = fixtures.patient();
        long cancelled = patientAppointment(patient, TUESDAY_10, "CANCELLED_BY_PATIENT");
        confirm(patientPath(cancelled), accounts.session(patient))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATE_TRANSITION"))
                .andExpect(jsonPath("$.params.currentStatus").value("CANCELLED_BY_PATIENT"));
        long a = patientAppointment(patient, TUESDAY_10.plus(Duration.ofHours(1)), "CONFIRMED");
        clock.fixAt(TUESDAY_10.plus(Duration.ofHours(1)));
        confirm(patientPath(a), accounts.session(patient))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATE_TRANSITION"))
                .andExpect(jsonPath("$.params.currentStatus").value("CONFIRMED"));
        assertThat(row(a).get("attendance_confirmed_at")).isNull();
    }

    @Test
    void t4137_anotherPatientsAppointment_404_andWhoMayConfirm() throws Exception {
        long patient = fixtures.patient();
        long a = patientAppointment(patient, TUESDAY_10, "CONFIRMED");
        confirm(patientPath(a), accounts.session(fixtures.patient()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        long guest = fixtures.guestAppointment(doctor, doctor.offeringIds().getFirst(),
                TUESDAY_10.plus(Duration.ofHours(1)), 20, null, "fr");
        confirm(patientPath(guest), accounts.session(patient)).andExpect(status().isNotFound());
        confirm(patientPath(999_999_999L), accounts.session(patient)).andExpect(status().isNotFound());
        confirm(patientPath(0), accounts.session(patient)).andExpect(status().isBadRequest());
        confirm(patientPath(a))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("NOT_AUTHENTICATED"));
        confirm(patientPath(a), accounts.session(doctor.accountId()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mvc.perform(post(patientPath(a)).cookie(accounts.session(patient)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        assertThat(row(a).get("attendance_confirmed_at")).isNull();
    }

    @Test
    void t4138_confirmsTheAppointmentTheGuestSessionCovers_andARepeatSucceeds() throws Exception {
        long a = fixtures.guestAppointment(doctor, doctor.offeringIds().getFirst(), TUESDAY_10, 20, null, "fr");
        Cookie session = guestSession(Set.of(a), NOW.plus(Duration.ofMinutes(30)));
        Map<String, Object> before = row(a);
        confirm(guestPath(a), session)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(a))
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.attendanceConfirmedAt").value("2027-01-04T08:00:00Z"))
                .andExpect(jsonPath("$.allowedActions.confirmAttendance").value(false))
                .andExpect(jsonPath("$.blockedReasons.confirmAttendance").value("ALREADY_CONFIRMED"));
        Map<String, Object> after = row(a);
        assertThat(at(after.get("attendance_confirmed_at"))).isEqualTo(NOW);
        assertThat(after.get("history")).isEqualTo(before.get("history"));
        clock.fixAt(NOW.plus(Duration.ofMinutes(5)));
        confirm(guestPath(a), session).andExpect(status().isOk());
        assertThat(row(a)).isEqualTo(after);
    }

    @Test
    void t4138_noSession_anExpiredOne_orAnAccountSessionAlone_401GuestSessionExpired() throws Exception {
        long a = fixtures.guestAppointment(doctor, doctor.offeringIds().getFirst(), TUESDAY_10, 20, null, "fr");
        confirm(guestPath(a))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("GUEST_SESSION_EXPIRED"));
        confirm(guestPath(a), new Cookie(SessionCookies.GUEST, "not-a-session"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("GUEST_SESSION_EXPIRED"));
        confirm(guestPath(a), accounts.session(fixtures.patient()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("GUEST_SESSION_EXPIRED"));
        Cookie session = guestSession(Set.of(a), NOW.plus(Duration.ofMinutes(30)));
        clock.fixAt(NOW.plus(Duration.ofMinutes(30)).plusSeconds(1));
        confirm(guestPath(a), session)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("GUEST_SESSION_EXPIRED"));
        mvc.perform(post(guestPath(a)).cookie(session))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        assertThat(row(a).get("attendance_confirmed_at")).isNull();
    }

    @Test
    void t4138_anAppointmentTheSessionDoesntCover_404_andNotConfirmed_409() throws Exception {
        long a = fixtures.guestAppointment(doctor, doctor.offeringIds().getFirst(), TUESDAY_10, 20, null, "fr");
        long b = fixtures.guestAppointment(doctor, doctor.offeringIds().getFirst(),
                TUESDAY_10.plus(Duration.ofHours(1)), 20, null, "fr");
        confirm(guestPath(b), guestSession(Set.of(a), NOW.plus(Duration.ofMinutes(30))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        assertThat(row(b).get("attendance_confirmed_at")).isNull();
        jdbc.update("update scheduling.appointment set status = 'CANCELLED_BY_DOCTOR', cancelled_at = now(),"
                + " cancelled_by = 'DOCTOR', cancel_reason_kind = 'WRITTEN', cancel_reason = 'Closed', cancel_late"
                + " = false where id = ?", a);
        confirm(guestPath(a), guestSession(Set.of(a), NOW.plus(Duration.ofMinutes(30))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATE_TRANSITION"))
                .andExpect(jsonPath("$.params.currentStatus").value("CANCELLED_BY_DOCTOR"));
    }
}

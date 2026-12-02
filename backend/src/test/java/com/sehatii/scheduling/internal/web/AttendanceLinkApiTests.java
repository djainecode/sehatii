package com.sehatii.scheduling.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.sehatii.GuestFlow;
import com.sehatii.PracticeFixtures;
import com.sehatii.WebTestBase;
import com.sehatii.WebTestSupport;
import com.sehatii.search.internal.readmodel.SearchReadModel;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

/**
 * T-4135, EP-135 {@code POST /api/v1/links/attendance/inspect}, and T-4136, EP-136
 * {@code POST /api/v1/links/confirm-attendance} (contract 1.1; slice 9 guide, section 3; FR-NTF-09): the token alone,
 * in the body (CV-15, OWN-08), for anyone, a visitor or any role, CSRF first. EP-135 consumes nothing; EP-136 sets
 * {@code attendance_confirmed_at} once (AP-10, the status and the history unchanged) and repeats as a success.
 * LINK_INVALID (404, {@code params.kind}): null for a token that matches nothing, the link's kind for another kind,
 * ATTENDANCE for a revoked or expired link or an appointment that's no longer CONFIRMED or has started.
 *
 * <p>The links are written as IF-11 mints them (an ATTENDANCE row expiring at the start), on appointments written
 * straight into the table, on the clock fixed on Monday 4 January 2027 at 09:00 in Algiers.
 */
class AttendanceLinkApiTests extends WebTestBase {

    static final Instant NOW = Instant.parse("2027-01-04T08:00:00Z");
    static final Instant TUESDAY_10 = Instant.parse("2027-01-05T09:00:00Z");

    static final String INSPECT = "/api/v1/links/attendance/inspect";
    static final String CONFIRM = "/api/v1/links/confirm-attendance";

    @Autowired
    SearchReadModel readModel;

    private PracticeFixtures fixtures;

    @BeforeEach
    void fixtures() {
        fixtures = new PracticeFixtures(jdbc, accounts, readModel);
        clock.fixAt(NOW);
    }

    @AfterEach
    void deleteTheDoctors() {
        fixtures.deleteCreated();
    }

    private PracticeFixtures.Doctor doctor() {
        return fixtures.doctor("Linkdoc", "UROLOGY").firstName("Amel").inPerson("CABINET", "2501").video()
                .home("16").create();
    }

    /** A CONFIRMED guest appointment of the doctor's first offering from {@code start}, for a guest with no email. */
    private long guestAppointment(PracticeFixtures.Doctor d, Instant start) {
        return fixtures.guestAppointment(d, d.offeringIds().getFirst(), start, 20, null, "fr");
    }

    /** An ATTENDANCE link of the appointment, expiring at its start, as IF-11 mints it; its token. */
    private String attendanceLink(long appointment) {
        Instant start = jdbc.queryForObject("select start_at from scheduling.appointment where id = ?",
                OffsetDateTime.class, appointment).toInstant();
        return guests.addLink(appointment, "ATTENDANCE", start);
    }

    private ResultActions call(String path, String token, String language, Cookie... cookies) throws Exception {
        String body = token == null ? "{\"token\":null}" : "{\"token\":\"" + token + "\"}";
        return mvc.perform(GuestFlow.postJson(path, body, language, cookies));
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

    private static void assertLinkInvalid(MvcResult result, String kind) throws Exception {
        assertThat(result.getResponse().getStatus()).isEqualTo(404);
        String body = result.getResponse().getContentAsString();
        assertThat((String) JsonPath.read(body, "$.code")).isEqualTo("LINK_INVALID");
        Map<String, Object> params = JsonPath.read(body, "$.params");
        assertThat(params).containsEntry("kind", kind);
    }

    /** Each way a token can fail on this path: nothing matched, another kind, revoked, expired, cancelled, started. */
    private void assertTheLinkInvalidCases(String path) throws Exception {
        PracticeFixtures.Doctor d = doctor();
        assertLinkInvalid(call(path, "x".repeat(43), null).andReturn(), null);
        assertLinkInvalid(call(path, "not a token", null).andReturn(), null);
        long a = guestAppointment(d, TUESDAY_10);
        assertLinkInvalid(call(path, guests.addLink(a, "MANAGE", null), null).andReturn(), "MANAGE");

        String revoked = attendanceLink(a);
        guests.revokeLinks(a);
        assertLinkInvalid(call(path, revoked, null).andReturn(), "ATTENDANCE");

        long b = guestAppointment(d, TUESDAY_10.plus(Duration.ofHours(1)));
        String expiring = attendanceLink(b);
        clock.fixAt(TUESDAY_10.plus(Duration.ofHours(1)));
        assertLinkInvalid(call(path, expiring, null).andReturn(), "ATTENDANCE");
        clock.fixAt(NOW);

        // a live link whose appointment has started (the expiry moved by hand) or was cancelled
        long c = guestAppointment(d, TUESDAY_10.plus(Duration.ofHours(2)));
        String started = guests.addLink(c, "ATTENDANCE", TUESDAY_10.plus(Duration.ofDays(1)));
        clock.fixAt(TUESDAY_10.plus(Duration.ofHours(2)));
        assertLinkInvalid(call(path, started, null).andReturn(), "ATTENDANCE");
        clock.fixAt(NOW);
        String cancelled = attendanceLink(c);
        jdbc.update("update scheduling.appointment set status = 'CANCELLED_BY_PATIENT', cancelled_at = now(),"
                + " cancelled_by = 'PATIENT', cancel_reason_kind = 'NONE', cancel_late = false where id = ?", c);
        assertLinkInvalid(call(path, cancelled, null).andReturn(), "ATTENDANCE");
        assertThat(row(c).get("attendance_confirmed_at")).isNull();

        call(path, null, null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("token"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("REQUIRED"));
        call(path, "  ", null).andExpect(status().isBadRequest());
    }

    /** Anyone may call it, a visitor and every role; without the CSRF header, 403 CSRF_INVALID first. */
    private void assertAnyoneMayCall(String path) throws Exception {
        long a = guestAppointment(doctor(), TUESDAY_10);
        String token = attendanceLink(a);
        call(path, token, null).andExpect(status().isOk());
        for (String role : new String[] { "PATIENT", "DOCTOR", "ADMIN" }) {
            call(path, token, null, accounts.session(accounts.create(role))).andExpect(status().isOk());
        }
        mvc.perform(post(path).contentType("application/json").content("{\"token\":\"" + token + "\"}")
                        .cookie(WebTestSupport.csrfCookie()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
    }

    @Test
    void t4135_aLiveLinkIsInspected_alreadyConfirmedOrNot_andNothingIsConsumed() throws Exception {
        long a = guestAppointment(doctor(), TUESDAY_10);
        String token = attendanceLink(a);
        for (int i = 0; i < 2; i++) {
            call(INSPECT, token, null)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.kind").value("ATTENDANCE"))
                    .andExpect(jsonPath("$.alreadyConfirmed").value(false));
        }
        assertThat(row(a).get("attendance_confirmed_at")).as("EP-135 changes nothing (S4-57)").isNull();
        jdbc.update("update scheduling.appointment set attendance_confirmed_at = ? where id = ?",
                OffsetDateTime.parse("2027-01-04T07:00:00Z"), a);
        call(INSPECT, token, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.alreadyConfirmed").value(true));
        // the last second before the start still inspects
        clock.fixAt(TUESDAY_10.minusSeconds(1));
        call(INSPECT, token, null).andExpect(status().isOk());
    }

    @Test
    void t4135_linkInvalid_onEp136sConditions_andAMissingTokenIsValidationFailed() throws Exception {
        assertTheLinkInvalidCases(INSPECT);
    }

    @Test
    void t4135_anyoneMayInspect_aVisitorAndEveryRole_butCsrfComesFirst() throws Exception {
        assertAnyoneMayCall(INSPECT);
    }

    @Test
    void t4136_theTokenAloneConfirms_once_theStatusAndHistoryUnchanged_andARepeatSucceeds() throws Exception {
        PracticeFixtures.Doctor d = doctor();
        long a = guestAppointment(d, TUESDAY_10);
        String token = attendanceLink(a);
        Map<String, Object> before = row(a);
        call(CONFIRM, token, "en")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.doctorName").value("Amel Linkdoc"))
                .andExpect(jsonPath("$.startAt").value("2027-01-05T09:00:00Z"))
                .andExpect(jsonPath("$.offeringType").value("CABINET"))
                .andExpect(jsonPath("$.placeLine.kind").value("COMMUNE"))
                .andExpect(jsonPath("$.placeLine.label").value("Constantine"))
                .andExpect(jsonPath("$.appointmentId").isEmpty());
        Map<String, Object> after = row(a);
        assertThat(at(after.get("attendance_confirmed_at"))).isEqualTo(NOW);
        assertThat(after.get("status")).isEqualTo("CONFIRMED");
        assertThat(after.get("history")).as("AP-10 writes no history row").isEqualTo(before.get("history"));
        assertThat(((Number) after.get("version")).intValue()).isEqualTo(((Number) before.get("version")).intValue()
                + 1);

        // a minute later, the same link again: 200, nothing changes (S4-19); the link is reusable until the start
        clock.fixAt(NOW.plus(Duration.ofMinutes(1)));
        call(CONFIRM, token, "ar")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.placeLine.label").value("قسنطينة"));
        assertThat(row(a)).isEqualTo(after);
        call(INSPECT, token, null).andExpect(jsonPath("$.alreadyConfirmed").value(true));
    }

    @Test
    void t4136_aRegisteredPatientsLinkAnswersTheAppointmentId_andEachPlaceLine() throws Exception {
        PracticeFixtures.Doctor d = doctor();
        long patient = fixtures.patient();
        long cabinet = fixtures.appointmentFor(d, d.offeringIds().get(0), "CABINET", patient, TUESDAY_10, 20,
                "CONFIRMED");
        call(CONFIRM, attendanceLink(cabinet), "en")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.appointmentId").value(cabinet));
        long video = fixtures.appointmentFor(d, d.offeringIds().get(1), "VIDEO", patient,
                TUESDAY_10.plus(Duration.ofHours(1)), 20, "CONFIRMED");
        call(CONFIRM, attendanceLink(video), "en")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.offeringType").value("VIDEO"))
                .andExpect(jsonPath("$.placeLine.kind").value("VIDEO"))
                .andExpect(jsonPath("$.placeLine.label").isEmpty());
        long home = fixtures.appointmentFor(d, d.offeringIds().get(2), "HOME", patient,
                TUESDAY_10.plus(Duration.ofHours(2)), 20, "CONFIRMED");
        call(CONFIRM, attendanceLink(home), "en")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.offeringType").value("HOME"))
                .andExpect(jsonPath("$.placeLine.kind").value("HOME_AREA"))
                .andExpect(jsonPath("$.placeLine.label").value("Algiers"));
        assertThat(at(row(home).get("attendance_confirmed_at"))).isEqualTo(NOW);
        // the token stands alone: the patient's own session changes nothing, and so does another account's
        long video2 = fixtures.appointmentFor(d, d.offeringIds().get(1), "VIDEO", patient,
                TUESDAY_10.plus(Duration.ofHours(3)), 20, "CONFIRMED");
        call(CONFIRM, attendanceLink(video2), "en", accounts.session(accounts.create("PATIENT")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.appointmentId").value(video2));
    }

    @Test
    void t4136_linkInvalid_unknownAnotherKindRevokedExpiredCancelledOrStarted() throws Exception {
        assertTheLinkInvalidCases(CONFIRM);
    }

    @Test
    void t4136_anyoneMayConfirm_aVisitorAndEveryRole_butCsrfComesFirst() throws Exception {
        assertAnyoneMayCall(CONFIRM);
    }
}

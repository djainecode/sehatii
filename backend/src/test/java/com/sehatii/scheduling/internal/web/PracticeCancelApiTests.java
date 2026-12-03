package com.sehatii.scheduling.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sehatii.PracticeFixtures;
import com.sehatii.WebTestBase;
import com.sehatii.WebTestSupport;
import com.sehatii.scheduling.AppointmentCancelled;
import com.sehatii.search.internal.readmodel.SearchReadModel;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.ResultActions;

/**
 * T-4124, EP-124 {@code POST /api/v1/practice/appointments/{appointmentId}/cancel} (contract 1.1; slice 8 guide,
 * section 1): AP-07, the doctor's cancel with a reason, before or after the start until it's marked (BR-T2), never late
 * (BR-17). It writes the row ({@code cancelled_by} DOCTOR, reason kind WRITTEN, the trimmed reason), one history row
 * with the doctor as actor, the audit row {@code APPOINTMENT_CANCELLED_BY_DOCTOR} with the reason (FR-AUD-01), and
 * EV-14 by DOCTOR, which sends NT-04 to the patient without the reason (BR-38); the patient's page shows it. The reason
 * missing, empty after trimming or past 300 characters is 400 VALIDATION_FAILED (REQUIRED, TOO_LONG); another doctor's
 * appointment is 404 (OWN-03); not CONFIRMED is 409 INVALID_STATE_TRANSITION. DOCTOR only (AGENDA_MANAGE), CSRF first.
 *
 * <p>The clock is fixed on Monday 4 January 2027 at 09:00 in Algiers. Each success waits for EV-14's publication to
 * complete before the clean-up.
 */
@RecordApplicationEvents
class PracticeCancelApiTests extends WebTestBase {

    static final Instant NOW = Instant.parse("2027-01-04T08:00:00Z");
    static final Instant TUESDAY_10 = Instant.parse("2027-01-05T09:00:00Z");
    static final String REASON = "I am away at a conference that day.";

    @Autowired
    SearchReadModel readModel;

    @Autowired
    ApplicationEvents events;

    private PracticeFixtures fixtures;
    private PracticeFixtures.Doctor doctor;

    @BeforeEach
    void fixtures() {
        fixtures = new PracticeFixtures(jdbc, accounts, readModel);
        clock.fixAt(NOW);
        doctor = fixtures.doctor("Practicecancel", "UROLOGY").firstName("Amel").inPerson("CABINET", "2501").create();
    }

    @AfterEach
    void deleteTheDoctors() {
        fixtures.deleteCreated();
    }

    private static String path(long id) {
        return "/api/v1/practice/appointments/" + id + "/cancel";
    }

    private ResultActions cancel(String path, String body, Cookie... cookies) throws Exception {
        Cookie[] all = new Cookie[cookies.length + 1];
        all[0] = WebTestSupport.csrfCookie();
        System.arraycopy(cookies, 0, all, 1, cookies.length);
        return mvc.perform(post(path).header(WebTestSupport.CSRF_HEADER, WebTestSupport.CSRF_VALUE)
                .header(HttpHeaders.ACCEPT_LANGUAGE, "fr").contentType(MediaType.APPLICATION_JSON).content(body)
                .cookie(all));
    }

    private static String reason(String text) {
        return "{\"reason\":\"" + text + "\"}";
    }

    private long appointment(long patient, Instant start, String status) {
        return fixtures.appointmentFor(doctor, doctor.offeringIds().getFirst(), "CABINET", patient, start, 20, status);
    }

    private Map<String, Object> row(long appointment) {
        return jdbc.queryForMap("select status, cancelled_by, cancel_reason_kind, cancel_reason, cancel_late,"
                + " cancel_window_hours from scheduling.appointment where id = ?", appointment);
    }

    private List<Map<String, Object>> history(long appointment) {
        return jdbc.queryForList("select from_status, to_status, actor_kind, actor_account_id, reason_kind, reason,"
                + " late, window_hours from scheduling.appointment_status_history where appointment_id = ?",
                appointment);
    }

    private List<Map<String, Object>> audit(long appointment) {
        return jdbc.queryForList("select actor_account_id, actor_role, actor_email, action, entity_type, summary, ip"
                + " from audit.audit_entry where entity_type = 'APPOINTMENT' and entity_id = ?",
                String.valueOf(appointment));
    }

    @Test
    void t4124_cancelsBeforeTheStart_theTrimmedReason_neverLate_historyAuditAndEv14_nt04WithoutTheReason()
            throws Exception {
        long patient = fixtures.patient();
        long a = appointment(patient, TUESDAY_10, "CONFIRMED");
        // two hours before the start: inside the window, still never late
        clock.fixAt(TUESDAY_10.minus(Duration.ofHours(2)));
        cancel(path(a), reason("  " + REASON + "  "), accounts.session(doctor.accountId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(a))
                .andExpect(jsonPath("$.status").value("CANCELLED_BY_DOCTOR"))
                .andExpect(jsonPath("$.cancellation.by").value("DOCTOR"))
                .andExpect(jsonPath("$.cancellation.reasonKind").value("WRITTEN"))
                .andExpect(jsonPath("$.cancellation.reason").value(REASON))
                .andExpect(jsonPath("$.cancellation.late").value(false))
                .andExpect(jsonPath("$.allowedActions.cancel").value(false))
                .andExpect(jsonPath("$.allowedActions.markAttended").value(false));
        assertThat(row(a)).containsEntry("status", "CANCELLED_BY_DOCTOR").containsEntry("cancelled_by", "DOCTOR")
                .containsEntry("cancel_reason_kind", "WRITTEN").containsEntry("cancel_reason", REASON)
                .containsEntry("cancel_late", false);
        assertThat(row(a).get("cancel_window_hours")).isNull();
        assertThat(history(a)).singleElement().satisfies(h -> {
            assertThat(h).containsEntry("from_status", "CONFIRMED").containsEntry("to_status", "CANCELLED_BY_DOCTOR")
                    .containsEntry("actor_kind", "DOCTOR").containsEntry("reason_kind", "WRITTEN")
                    .containsEntry("reason", REASON).containsEntry("late", false);
            assertThat(((Number) h.get("actor_account_id")).longValue()).isEqualTo(doctor.accountId());
            assertThat(h.get("window_hours")).isNull();
        });
        assertThat(audit(a)).singleElement().satisfies(e -> {
            assertThat(e).containsEntry("action", "APPOINTMENT_CANCELLED_BY_DOCTOR")
                    .containsEntry("actor_role", "DOCTOR")
                    .containsEntry("actor_email", accounts.emailOf(doctor.accountId()));
            assertThat(((Number) e.get("actor_account_id")).longValue()).isEqualTo(doctor.accountId());
            assertThat((String) e.get("summary")).contains("Appointment " + a).contains(REASON);
            assertThat(e.get("ip")).isNotNull();
        });
        assertThat(events.stream(AppointmentCancelled.class))
                .containsExactly(new AppointmentCancelled(a, doctor.doctorId(), "DOCTOR", "WRITTEN"));

        // the patient's page shows the reason (BR-38); NT-04 doesn't
        mvc.perform(get("/api/v1/patient/appointments/" + a).cookie(accounts.session(patient)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cancellation.reason").value(REASON));
        PatientCancelApiTests.waitForEv14(jdbc, a);
        assertThat(jdbc.queryForList("select source_key, body from notification.inbox_message where account_id = ?",
                patient)).singleElement().satisfies(m -> {
                    assertThat(m).containsEntry("source_key", "EV-14:a" + a + ":acc" + patient + ":NT-04");
                    assertThat((String) m.get("body")).doesNotContain("conference");
                });
        assertThat(jdbc.queryForObject("select count(*) from notification.inbox_message where account_id = ?",
                Integer.class, doctor.accountId())).as("nothing to the doctor who cancelled").isZero();
    }

    @Test
    void t4124_afterTheStart_untilItsMarked_stillAllowed_andNeverLate() throws Exception {
        long patient = fixtures.patient();
        long a = appointment(patient, TUESDAY_10, "CONFIRMED");
        clock.fixAt(TUESDAY_10.plus(Duration.ofHours(30)));
        cancel(path(a), reason(REASON), accounts.session(doctor.accountId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED_BY_DOCTOR"))
                .andExpect(jsonPath("$.cancellation.late").value(false));
        assertThat(row(a)).containsEntry("cancel_late", false);
        PatientCancelApiTests.waitForEv14(jdbc, a);
    }

    @Test
    void t4124_theReasonMissing_empty_orTooLong_400ValidationFailed_andNothingChanges() throws Exception {
        long patient = fixtures.patient();
        long a = appointment(patient, TUESDAY_10, "CONFIRMED");
        Cookie[] session = accounts.session(doctor.accountId());
        for (String body : new String[] { "{}", "{\"reason\":null}", reason(""), reason("   \\t\\n  ") }) {
            cancel(path(a), body, session)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                    .andExpect(jsonPath("$.fieldErrors[0].field").value("reason"))
                    .andExpect(jsonPath("$.fieldErrors[0].code").value("REQUIRED"));
        }
        cancel(path(a), reason("x".repeat(301)), session)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("reason"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("TOO_LONG"))
                .andExpect(jsonPath("$.fieldErrors[0].params.max").value(300));
        assertThat(row(a)).containsEntry("status", "CONFIRMED");
        assertThat(history(a)).isEmpty();
        assertThat(audit(a)).isEmpty();

        // 300 characters after trimming are accepted
        cancel(path(a), reason("  " + "x".repeat(300) + "  "), session)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cancellation.reason").value("x".repeat(300)));
        PatientCancelApiTests.waitForEv14(jdbc, a);
    }

    @Test
    void t4124_notConfirmed_409InvalidStateTransition_anotherDoctors_404_andWhoMayCancel() throws Exception {
        long patient = fixtures.patient();
        long cancelled = appointment(patient, TUESDAY_10, "CANCELLED_BY_PATIENT");
        Cookie[] session = accounts.session(doctor.accountId());
        cancel(path(cancelled), reason(REASON), session)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATE_TRANSITION"))
                .andExpect(jsonPath("$.params.currentStatus").value("CANCELLED_BY_PATIENT"));
        assertThat(audit(cancelled)).isEmpty();

        long a = appointment(patient, TUESDAY_10.plus(Duration.ofHours(1)), "CONFIRMED");
        PracticeFixtures.Doctor other = fixtures.doctor("Otherdoc", "UROLOGY").inPerson("CABINET", "2501").create();
        cancel(path(a), reason(REASON), accounts.session(other.accountId()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        cancel(path(999_999_999L), reason(REASON), session).andExpect(status().isNotFound());
        cancel(path(a), reason(REASON))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("NOT_AUTHENTICATED"));
        cancel(path(a), reason(REASON), accounts.session(patient))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mvc.perform(post(path(a)).contentType(MediaType.APPLICATION_JSON).content(reason(REASON)).cookie(session))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        assertThat(row(a)).containsEntry("status", "CONFIRMED");
        assertThat(row(a).get("cancel_reason")).isNull();
        assertThat(events.stream(AppointmentCancelled.class)).isEmpty();
        // the patient's view of the untouched appointment: no cancellation block
        mvc.perform(get("/api/v1/patient/appointments/" + a).cookie(accounts.session(patient)))
                .andExpect(jsonPath("$.cancellation").value(nullValue()));
    }
}

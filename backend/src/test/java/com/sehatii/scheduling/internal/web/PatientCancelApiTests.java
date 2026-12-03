package com.sehatii.scheduling.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.nullValue;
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
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.ResultActions;

/**
 * T-4120, EP-120 {@code POST /api/v1/patient/appointments/{appointmentId}/cancel} (contract 1.1; slice 8 guide,
 * section 1), with T-2004 (SQ-04: the cancel with the late flag, its history row and EV-14, which now sends NT-03 for
 * real), T-6010 (the window's boundary on a set clock) and T-6013's cancel half (refused from the start time).
 * Another's appointment is 404 (OWN-01); not CONFIRMED is 409 INVALID_STATE_TRANSITION with {@code currentStatus};
 * from the start on, 409 APPOINTMENT_STARTED (BR-17). PATIENT only, CSRF first.
 *
 * <p>The appointments are written straight into the table, on the clock fixed on Monday 4 January 2027 at 09:00 in
 * Algiers; the fixture doctor's window is the platform's 6 hours unless a test sets the offering's. Each success
 * publishes EV-14, whose NT-03 handler runs after the commit on another thread: every test waits for that publication
 * to complete before the clean-up deletes what the handler reads and writes (slice 9 guide 0.6, the clean-up lesson).
 */
@RecordApplicationEvents
class PatientCancelApiTests extends WebTestBase {

    static final Instant NOW = Instant.parse("2027-01-04T08:00:00Z");
    static final Instant TUESDAY_10 = Instant.parse("2027-01-05T09:00:00Z");     // 25 hours after NOW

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
        doctor = fixtures.doctor("Cancel", "UROLOGY").inPerson("CABINET", "2501").create();
    }

    @AfterEach
    void deleteTheDoctors() {
        fixtures.deleteCreated();
    }

    static String path(long id) {
        return "/api/v1/patient/appointments/" + id + "/cancel";
    }

    /** A POST with the CSRF pair, in French, with these cookies. */
    private ResultActions cancel(String path, Cookie... cookies) throws Exception {
        Cookie[] all = new Cookie[cookies.length + 1];
        all[0] = WebTestSupport.csrfCookie();
        System.arraycopy(cookies, 0, all, 1, cookies.length);
        return mvc.perform(post(path).header(WebTestSupport.CSRF_HEADER, WebTestSupport.CSRF_VALUE)
                .header(HttpHeaders.ACCEPT_LANGUAGE, "fr").cookie(all));
    }

    private long appointment(long patient, Instant start, String status) {
        return fixtures.appointmentFor(doctor, doctor.offeringIds().getFirst(), "CABINET", patient, start, 20, status);
    }

    private Map<String, Object> row(long appointment) {
        return jdbc.queryForMap("select status, cancelled_at, cancelled_by, cancel_reason_kind, cancel_reason,"
                + " cancel_late, cancel_window_hours, version from scheduling.appointment where id = ?", appointment);
    }

    private List<Map<String, Object>> history(long appointment) {
        return jdbc.queryForList("select from_status, to_status, actor_kind, actor_account_id, reason_kind, reason,"
                + " late, window_hours, at from scheduling.appointment_status_history where appointment_id = ? order"
                + " by id", appointment);
    }

    private static Instant at(Object value) {
        // a timestamptz column read through queryForMap comes back as java.sql.Timestamp
        if (value instanceof java.sql.Timestamp ts) {
            return ts.toInstant();
        }
        return value == null ? null : ((OffsetDateTime) value).toInstant();
    }

    private static Integer integer(Object value) {
        return value == null ? null : ((Number) value).intValue();
    }

    /** Waits until EV-14's publication for this appointment is completed (S5-19 g deletes completed ones). */
    static void waitForEv14(org.springframework.jdbc.core.JdbcTemplate jdbc, long appointment) {
        await().atMost(Duration.ofSeconds(15)).until(() -> jdbc.queryForObject("select count(*) from"
                + " public.event_publication where event_type like '%AppointmentCancelled' and serialized_event ~ ?",
                Integer.class, "\"appointmentId\":" + appointment + "[,}]") == 0);
    }

    private List<AppointmentCancelled> ev14(long appointment) {
        return events.stream(AppointmentCancelled.class).filter(e -> e.appointmentId() == appointment).toList();
    }

    @Test
    void t4120_cancelsTheCallersAppointment_200_theCancellationBlock_theRowAndTheWindowStored() throws Exception {
        long patient = fixtures.patient();
        long a = appointment(patient, TUESDAY_10, "CONFIRMED");
        int version = integer(row(a).get("version"));
        cancel(path(a), accounts.session(patient))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(a))
                .andExpect(jsonPath("$.status").value("CANCELLED_BY_PATIENT"))
                .andExpect(jsonPath("$.cancellation.by").value("PATIENT"))
                .andExpect(jsonPath("$.cancellation.reasonKind").value("NONE"))
                .andExpect(jsonPath("$.cancellation.reason").value(nullValue()))
                .andExpect(jsonPath("$.cancellation.late").value(false))
                .andExpect(jsonPath("$.allowedActions.cancel").value(false))
                .andExpect(jsonPath("$.blockedReasons.cancel").value("TERMINAL"))
                .andExpect(jsonPath("$.cancellationWindowHours").value(6));
        Map<String, Object> after = row(a);
        assertThat(after).containsEntry("status", "CANCELLED_BY_PATIENT").containsEntry("cancelled_by", "PATIENT")
                .containsEntry("cancel_reason_kind", "NONE").containsEntry("cancel_late", false);
        assertThat(after.get("cancel_reason")).isNull();
        assertThat(at(after.get("cancelled_at"))).isEqualTo(NOW);
        assertThat(integer(after.get("cancel_window_hours"))).as("the window in force, stored").isEqualTo(6);
        assertThat(integer(after.get("version"))).as("the conditional update raises the version")
                .isEqualTo(version + 1);
        assertThat(ev14(a)).containsExactly(new AppointmentCancelled(a, doctor.doctorId(), "PATIENT", "NONE"));
        waitForEv14(jdbc, a);
    }

    @Test
    void t2004_sq04_lateInsideTheWindow_theWindowInForceStored_oneHistoryRow_andNt03ToTheDoctor() throws Exception {
        long patient = fixtures.patient();
        long a = appointment(patient, TUESDAY_10, "CONFIRMED");
        // the offering's own window: 12 hours; the cancel comes 10 hours before the start
        jdbc.update("update practitioner.offering set cancellation_window_override = 12 where id = ?",
                doctor.offeringIds().getFirst());
        Instant cancelAt = TUESDAY_10.minus(Duration.ofHours(10));
        clock.fixAt(cancelAt);
        cancel(path(a), accounts.session(patient))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cancellation.late").value(true))
                .andExpect(jsonPath("$.cancellationWindowHours").value(12));
        assertThat(row(a)).containsEntry("cancel_late", true);
        assertThat(integer(row(a).get("cancel_window_hours"))).isEqualTo(12);
        assertThat(history(a)).singleElement().satisfies(h -> {
            assertThat(h).containsEntry("from_status", "CONFIRMED").containsEntry("to_status", "CANCELLED_BY_PATIENT")
                    .containsEntry("actor_kind", "PATIENT").containsEntry("reason_kind", "NONE")
                    .containsEntry("late", true);
            assertThat(((Number) h.get("actor_account_id")).longValue()).isEqualTo(patient);
            assertThat(h.get("reason")).isNull();
            assertThat(integer(h.get("window_hours"))).isEqualTo(12);
            assertThat(at(h.get("at"))).isEqualTo(cancelAt);
        });

        // a later policy change doesn't rewrite what was stored (DR-10)
        jdbc.update("update practitioner.offering set cancellation_window_override = 2 where id = ?",
                doctor.offeringIds().getFirst());
        assertThat(integer(row(a).get("cancel_window_hours"))).isEqualTo(12);

        // EV-14, by PATIENT, sends NT-03 to the doctor and nothing to the patient (log 9.2)
        assertThat(ev14(a)).containsExactly(new AppointmentCancelled(a, doctor.doctorId(), "PATIENT", "NONE"));
        waitForEv14(jdbc, a);
        assertThat(jdbc.queryForList("select source_key from notification.inbox_message where account_id = ?",
                String.class, doctor.accountId())).containsExactly("EV-14:a" + a + ":acc" + doctor.accountId()
                        + ":NT-03");
        assertThat(jdbc.queryForObject("select count(*) from notification.inbox_message where account_id = ?",
                Integer.class, patient)).isZero();
    }

    @Test
    void t6010_theWindowsBoundary_exactlyTheWindowBeforeIsntLate_aSecondInsideIs() throws Exception {
        long patient = fixtures.patient();
        long edge = appointment(patient, TUESDAY_10, "CONFIRMED");
        clock.fixAt(TUESDAY_10.minus(Duration.ofHours(6)));
        cancel(path(edge), accounts.session(patient))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cancellation.late").value(false));
        assertThat(row(edge)).containsEntry("cancel_late", false);

        long inside = appointment(patient, TUESDAY_10.plus(Duration.ofHours(1)), "CONFIRMED");
        clock.fixAt(TUESDAY_10.plus(Duration.ofHours(1)).minus(Duration.ofHours(6)).plusSeconds(1));
        cancel(path(inside), accounts.session(patient))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cancellation.late").value(true));
        assertThat(row(inside)).containsEntry("cancel_late", true);
        assertThat(integer(row(inside).get("cancel_window_hours"))).isEqualTo(6);
        waitForEv14(jdbc, edge);
        waitForEv14(jdbc, inside);
    }

    @Test
    void t6013_refusedFromTheStartTime_409AppointmentStarted_theLastSecondBeforeIsAccepted() throws Exception {
        long patient = fixtures.patient();
        long started = appointment(patient, TUESDAY_10, "CONFIRMED");
        clock.fixAt(TUESDAY_10);
        cancel(path(started), accounts.session(patient))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("APPOINTMENT_STARTED"));
        clock.fixAt(TUESDAY_10.plus(Duration.ofMinutes(5)));
        cancel(path(started), accounts.session(patient))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("APPOINTMENT_STARTED"));
        assertThat(row(started)).containsEntry("status", "CONFIRMED");
        assertThat(history(started)).isEmpty();
        assertThat(ev14(started)).isEmpty();

        long lastSecond = appointment(patient, TUESDAY_10.plus(Duration.ofHours(1)), "CONFIRMED");
        clock.fixAt(TUESDAY_10.plus(Duration.ofHours(1)).minusSeconds(1));
        cancel(path(lastSecond), accounts.session(patient))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED_BY_PATIENT"))
                .andExpect(jsonPath("$.cancellation.late").value(true));
        waitForEv14(jdbc, lastSecond);
    }

    @Test
    void t4120_notConfirmed_409InvalidStateTransition_withTheCurrentStatus_andNothingChanges() throws Exception {
        long patient = fixtures.patient();
        for (String status : new String[] { "CANCELLED_BY_PATIENT", "CANCELLED_BY_DOCTOR" }) {
            long a = appointment(patient, TUESDAY_10, status);
            Map<String, Object> before = row(a);
            cancel(path(a), accounts.session(patient))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("INVALID_STATE_TRANSITION"))
                    .andExpect(jsonPath("$.params.currentStatus").value(status))
                    .andExpect(jsonPath("$.detail").value("Appointment " + a + " is " + status));
            assertThat(row(a)).isEqualTo(before);
            assertThat(history(a)).isEmpty();
            assertThat(ev14(a)).isEmpty();
        }
    }

    @Test
    void t4120_anotherPatientsAppointment_404_andWhoMayCancel() throws Exception {
        long patient = fixtures.patient();
        long a = appointment(patient, TUESDAY_10, "CONFIRMED");
        cancel(path(a), accounts.session(fixtures.patient()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        long guest = fixtures.guestAppointment(doctor, doctor.offeringIds().getFirst(),
                TUESDAY_10.plus(Duration.ofHours(1)), 20, null, "fr");
        cancel(path(guest), accounts.session(patient)).andExpect(status().isNotFound());
        cancel(path(999_999_999L), accounts.session(patient)).andExpect(status().isNotFound());
        cancel(path(0), accounts.session(patient)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        cancel(path(a))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("NOT_AUTHENTICATED"));
        cancel(path(a), accounts.session(doctor.accountId()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mvc.perform(post(path(a)).cookie(accounts.session(patient)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        assertThat(row(a)).containsEntry("status", "CONFIRMED");
        assertThat(row(guest)).containsEntry("status", "CONFIRMED");
        assertThat(events.stream(AppointmentCancelled.class)).isEmpty();
    }
}

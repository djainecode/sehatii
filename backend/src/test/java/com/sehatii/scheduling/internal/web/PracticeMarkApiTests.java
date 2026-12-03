package com.sehatii.scheduling.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sehatii.PracticeFixtures;
import com.sehatii.WebTestBase;
import com.sehatii.WebTestSupport;
import com.sehatii.scheduling.AppointmentCompleted;
import com.sehatii.scheduling.NoShowRecorded;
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
 * T-4126, EP-126 {@code POST /api/v1/practice/appointments/{appointmentId}/mark-attended}, and T-4127, EP-127
 * {@code .../mark-no-show} (contract 1.1; slice 8 guide, section 3), with T-6014, the no-show's window on a set clock.
 * AP-02: CONFIRMED to COMPLETED from the start on, with {@code completed_at}; AP-04: CONFIRMED to NO_SHOW from the start
 * until 24 hours after the end (BR-20), with {@code no_show_at}. Each writes one history row with the doctor as actor
 * (BR-21), raises the version, publishes its event (EV-16, EV-17; no consumer in v1, so no notice) and no audit row
 * (log 11.3), and answers the {@code PracticeAppointment} with no action left. A status or a time the rule refuses is
 * 409 INVALID_STATE_TRANSITION with {@code currentStatus}; another doctor's appointment is 404 (OWN-03). DOCTOR only
 * (APPOINTMENT_MARK), CSRF first.
 *
 * <p>The appointment is on Tuesday 5 January 2027 at 10:00 in Algiers, 20 minutes; each test sets the clock.
 */
@RecordApplicationEvents
class PracticeMarkApiTests extends WebTestBase {

    static final Instant TUESDAY_10 = Instant.parse("2027-01-05T09:00:00Z");
    static final Instant END = TUESDAY_10.plus(Duration.ofMinutes(20));
    static final Instant DAY_AFTER_END = END.plus(Duration.ofHours(24));
    static final String ATTENDED = "mark-attended";
    static final String NO_SHOW = "mark-no-show";

    @Autowired
    SearchReadModel readModel;

    @Autowired
    ApplicationEvents events;

    private PracticeFixtures fixtures;
    private PracticeFixtures.Doctor doctor;
    private long patient;

    @BeforeEach
    void fixtures() {
        fixtures = new PracticeFixtures(jdbc, accounts, readModel);
        clock.fixAt(TUESDAY_10.minus(Duration.ofDays(1)));
        doctor = fixtures.doctor("Practicemark", "UROLOGY").firstName("Amel").inPerson("CABINET", "2501").create();
        patient = fixtures.patient();
    }

    @AfterEach
    void deleteTheDoctors() {
        fixtures.deleteCreated();
    }

    private static String path(long id, String mark) {
        return "/api/v1/practice/appointments/" + id + "/" + mark;
    }

    private ResultActions mark(long id, String mark, Cookie... cookies) throws Exception {
        Cookie[] all = new Cookie[cookies.length + 1];
        all[0] = WebTestSupport.csrfCookie();
        System.arraycopy(cookies, 0, all, 1, cookies.length);
        return mvc.perform(post(path(id, mark)).header(WebTestSupport.CSRF_HEADER, WebTestSupport.CSRF_VALUE)
                .header(HttpHeaders.ACCEPT_LANGUAGE, "fr").cookie(all));
    }

    private ResultActions asDoctor(long id, String mark) throws Exception {
        return mark(id, mark, accounts.session(doctor.accountId()));
    }

    private long appointment(Instant start, String status) {
        return fixtures.appointmentFor(doctor, doctor.offeringIds().getFirst(), "CABINET", patient, start, 20, status);
    }

    private Map<String, Object> row(long appointment) {
        return jdbc.queryForMap("select status, completed_at, no_show_at, version from scheduling.appointment where"
                + " id = ?", appointment);
    }

    private static Instant at(Object value) {
        // a timestamptz column read through queryForMap comes back as java.sql.Timestamp
        if (value instanceof java.sql.Timestamp ts) {
            return ts.toInstant();
        }
        return value == null ? null : ((OffsetDateTime) value).toInstant();
    }

    private List<Map<String, Object>> history(long appointment) {
        return jdbc.queryForList("select from_status, to_status, actor_kind, actor_account_id, reason_kind, reason,"
                + " late, at from scheduling.appointment_status_history where appointment_id = ?", appointment);
    }

    private int audit(long appointment) {
        return jdbc.queryForObject("select count(*) from audit.audit_entry where entity_type = 'APPOINTMENT' and"
                + " entity_id = ?", Integer.class, String.valueOf(appointment));
    }

    private void assertUnchanged(long appointment, String status) {
        assertThat(row(appointment)).containsEntry("status", status).containsEntry("completed_at", null)
                .containsEntry("no_show_at", null);
        assertThat(history(appointment)).isEmpty();
    }

    @Test
    void t4126_marksAttendedAtTheStart_completedWithCompletedAt_historyByTheDoctor_ev16_noAuditNoNotice()
            throws Exception {
        long a = appointment(TUESDAY_10, "CONFIRMED");
        long version = ((Number) row(a).get("version")).longValue();
        clock.fixAt(TUESDAY_10);
        asDoctor(a, ATTENDED)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(a))
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.cancellation").value(nullValue()))
                .andExpect(jsonPath("$.allowedActions.markAttended").value(false))
                .andExpect(jsonPath("$.allowedActions.markNoShow").value(false))
                .andExpect(jsonPath("$.allowedActions.cancel").value(false))
                .andExpect(jsonPath("$.allowedActions.move").value(false));
        assertThat(row(a)).containsEntry("status", "COMPLETED").containsEntry("no_show_at", null);
        assertThat(at(row(a).get("completed_at"))).isEqualTo(TUESDAY_10);
        assertThat(((Number) row(a).get("version")).longValue()).as("the version moves").isEqualTo(version + 1);
        assertThat(history(a)).singleElement().satisfies(h -> {
            assertThat(h).containsEntry("from_status", "CONFIRMED").containsEntry("to_status", "COMPLETED")
                    .containsEntry("actor_kind", "DOCTOR").containsEntry("reason_kind", null)
                    .containsEntry("reason", null).containsEntry("late", false);
            assertThat(((Number) h.get("actor_account_id")).longValue()).isEqualTo(doctor.accountId());
            assertThat(at(h.get("at"))).isEqualTo(TUESDAY_10);
        });
        assertThat(events.stream(AppointmentCompleted.class)).containsExactly(new AppointmentCompleted(a));
        assertThat(events.stream(NoShowRecorded.class)).isEmpty();
        assertThat(audit(a)).as("not in log 11.3's list").isZero();

        // a second mark finds it COMPLETED, and so does the no-show
        asDoctor(a, ATTENDED)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATE_TRANSITION"))
                .andExpect(jsonPath("$.params.currentStatus").value("COMPLETED"));
        asDoctor(a, NO_SHOW)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.params.currentStatus").value("COMPLETED"));
        assertThat(history(a)).hasSize(1);
        assertThat(events.stream(AppointmentCompleted.class)).hasSize(1);
    }

    @Test
    void t4126_beforeTheStart_409_andLongAfterTheEnd_stillAllowedUntilJb03HasRun() throws Exception {
        long a = appointment(TUESDAY_10, "CONFIRMED");
        clock.fixAt(TUESDAY_10.minusSeconds(1));
        asDoctor(a, ATTENDED)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATE_TRANSITION"))
                .andExpect(jsonPath("$.params.currentStatus").value("CONFIRMED"));
        assertUnchanged(a, "CONFIRMED");

        // 30 hours after the end, JB-03 not run yet: still CONFIRMED, so still allowed
        clock.fixAt(END.plus(Duration.ofHours(30)));
        asDoctor(a, ATTENDED)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));
        assertThat(at(row(a).get("completed_at"))).isEqualTo(END.plus(Duration.ofHours(30)));
    }

    @Test
    void t4127_marksANoShowAtTheEnd_noShowAt_historyByTheDoctor_ev17_noAuditNoNotice() throws Exception {
        long a = appointment(TUESDAY_10, "CONFIRMED");
        long version = ((Number) row(a).get("version")).longValue();
        clock.fixAt(END);
        asDoctor(a, NO_SHOW)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(a))
                .andExpect(jsonPath("$.status").value("NO_SHOW"))
                .andExpect(jsonPath("$.allowedActions.markAttended").value(false))
                .andExpect(jsonPath("$.allowedActions.markNoShow").value(false))
                .andExpect(jsonPath("$.allowedActions.cancel").value(false))
                .andExpect(jsonPath("$.allowedActions.move").value(false));
        assertThat(row(a)).containsEntry("status", "NO_SHOW").containsEntry("completed_at", null);
        assertThat(at(row(a).get("no_show_at"))).isEqualTo(END);
        assertThat(((Number) row(a).get("version")).longValue()).isEqualTo(version + 1);
        assertThat(history(a)).singleElement().satisfies(h -> {
            assertThat(h).containsEntry("from_status", "CONFIRMED").containsEntry("to_status", "NO_SHOW")
                    .containsEntry("actor_kind", "DOCTOR").containsEntry("reason_kind", null);
            assertThat(((Number) h.get("actor_account_id")).longValue()).isEqualTo(doctor.accountId());
        });
        assertThat(events.stream(NoShowRecorded.class)).containsExactly(new NoShowRecorded(a));
        assertThat(events.stream(AppointmentCompleted.class)).isEmpty();
        assertThat(audit(a)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from notification.inbox_message where account_id = ?",
                Integer.class, patient)).as("no notice in v1").isZero();

        // NO_SHOW isn't attended afterwards, nor marked twice
        asDoctor(a, ATTENDED)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.params.currentStatus").value("NO_SHOW"));
        asDoctor(a, NO_SHOW)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.params.currentStatus").value("NO_SHOW"));
        assertThat(history(a)).hasSize(1);
    }

    @Test
    void t6014_theNoShowWindow_fromTheStart_until24HoursAfterTheEnd() throws Exception {
        long before = appointment(TUESDAY_10, "CONFIRMED");
        long atStart = appointment(TUESDAY_10.plus(Duration.ofHours(1)), "CONFIRMED");
        long lastSecond = appointment(TUESDAY_10.plus(Duration.ofHours(2)), "CONFIRMED");
        long closed = appointment(TUESDAY_10.plus(Duration.ofHours(3)), "CONFIRMED");

        clock.fixAt(TUESDAY_10.minusSeconds(1));
        asDoctor(before, NO_SHOW)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATE_TRANSITION"))
                .andExpect(jsonPath("$.params.currentStatus").value("CONFIRMED"));
        assertUnchanged(before, "CONFIRMED");

        clock.fixAt(TUESDAY_10.plus(Duration.ofHours(1)));
        asDoctor(atStart, NO_SHOW).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("NO_SHOW"));

        // 24 hours after its end, less a second; then another's end + 24 h exactly, where JB-03 takes over
        clock.fixAt(DAY_AFTER_END.plus(Duration.ofHours(2)).minusSeconds(1));
        asDoctor(lastSecond, NO_SHOW).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("NO_SHOW"));
        clock.fixAt(DAY_AFTER_END.plus(Duration.ofHours(3)));
        asDoctor(closed, NO_SHOW)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.params.currentStatus").value("CONFIRMED"));
        assertUnchanged(closed, "CONFIRMED");
        assertThat(events.stream(NoShowRecorded.class))
                .containsExactly(new NoShowRecorded(atStart), new NoShowRecorded(lastSecond));
    }

    @Test
    void t4126_t4127_notConfirmed_409_anotherDoctors_404_andWhoMayMark() throws Exception {
        long cancelled = appointment(TUESDAY_10, "CANCELLED_BY_PATIENT");
        long byDoctor = appointment(TUESDAY_10, "CANCELLED_BY_DOCTOR");
        long a = appointment(TUESDAY_10.plus(Duration.ofHours(1)), "CONFIRMED");
        clock.fixAt(TUESDAY_10.plus(Duration.ofHours(2)));
        PracticeFixtures.Doctor other = fixtures.doctor("Otherdoc", "UROLOGY").inPerson("CABINET", "2501").create();
        long admin = accounts.create("ADMIN");
        long noPractice = accounts.create("DOCTOR");
        for (String mark : new String[] { ATTENDED, NO_SHOW }) {
            asDoctor(cancelled, mark)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("INVALID_STATE_TRANSITION"))
                    .andExpect(jsonPath("$.params.currentStatus").value("CANCELLED_BY_PATIENT"));
            asDoctor(byDoctor, mark)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.params.currentStatus").value("CANCELLED_BY_DOCTOR"));
            mark(a, mark, accounts.session(other.accountId()))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("NOT_FOUND"));
            asDoctor(999_999_999L, mark).andExpect(status().isNotFound());
            mark(a, mark)
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("NOT_AUTHENTICATED"));
            mark(a, mark, accounts.session(patient))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("FORBIDDEN"));
            mark(a, mark, accounts.session(admin))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("FORBIDDEN"));
            mark(a, mark, accounts.session(noPractice))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("FORBIDDEN"));
            mvc.perform(post(path(a, mark)).cookie(accounts.session(doctor.accountId())))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        }
        assertUnchanged(cancelled, "CANCELLED_BY_PATIENT");
        assertUnchanged(byDoctor, "CANCELLED_BY_DOCTOR");
        assertUnchanged(a, "CONFIRMED");
        assertThat(events.stream(AppointmentCompleted.class)).isEmpty();
        assertThat(events.stream(NoShowRecorded.class)).isEmpty();
    }
}

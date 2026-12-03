package com.sehatii.scheduling.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sehatii.PracticeFixtures;
import com.sehatii.WebTestBase;
import com.sehatii.WebTestSupport;
import com.sehatii.scheduling.AppointmentCompleted;
import com.sehatii.scheduling.internal.persistence.TransitionStore;
import com.sehatii.search.internal.readmodel.SearchReadModel;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.ResultActions;

/**
 * JB-03, the auto-completion (job catalog 1.2; BR-20; slice 8 guide, section 3), on IF-19's clock set by the test:
 * T-6005, an appointment still CONFIRMED completes at its end + 24 hours, not a second before, once, with
 * {@code completed_at}, a history row with SYSTEM as actor and EV-16; a doctor's mark, or a cancel, committed first
 * leaves the row untouched (S5-37 A: zero rows). And T-2010's auto-completion tick: one tick of SQ-10 on one clock,
 * JB-03 completing what ended a day ago while JB-02 reminds what starts tomorrow. Each run is
 * {@link AutoCompletionJob#completeDue}, as the schedule calls it, on the test's thread, so the recorded events are
 * its own.
 *
 * <p>A run also takes any other appointment due by the set clock; the tests look at their own rows only. EV-16 has no
 * consumer, so nothing runs after the commit; T-2010's reminder does (NT-07, an inbox row for a patient whose email
 * isn't verified), and the test waits for it before the clean-up.
 */
@RecordApplicationEvents
class AutoCompletionJobTests extends WebTestBase {

    static final Instant START = Instant.parse("2027-01-05T09:00:00Z");     // Tuesday 10:00 in Algiers
    static final Instant END = START.plus(Duration.ofMinutes(20));
    static final Instant DUE = END.plus(Duration.ofHours(24));

    @Autowired
    SearchReadModel readModel;

    @Autowired
    AutoCompletionJob jb03;

    @Autowired
    ReminderJob jb02;

    @Autowired
    TransitionStore transitions;

    @Autowired
    ApplicationEvents events;

    private PracticeFixtures fixtures;
    private PracticeFixtures.Doctor doctor;
    private long patient;

    @BeforeEach
    void fixtures() {
        fixtures = new PracticeFixtures(jdbc, accounts, readModel);
        clock.fixAt(START.minus(Duration.ofDays(1)));
        doctor = fixtures.doctor("Autocomplete", "UROLOGY").inPerson("CABINET", "2501").windowDays(1, 2, 3).create();
        patient = fixtures.patient();
    }

    @AfterEach
    void deleteTheDoctors() {
        fixtures.deleteCreated();
    }

    /** One of the doctor's appointments from {@code start}, 20 minutes, in this status. */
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
        return jdbc.queryForList("select from_status, to_status, actor_kind, actor_account_id, at from"
                + " scheduling.appointment_status_history where appointment_id = ? order by id", appointment);
    }

    private ResultActions mark(long id, String mark) throws Exception {
        Cookie[] session = accounts.session(doctor.accountId());
        Cookie[] all = new Cookie[session.length + 1];
        all[0] = WebTestSupport.csrfCookie();
        System.arraycopy(session, 0, all, 1, session.length);
        return mvc.perform(post("/api/v1/practice/appointments/" + id + "/" + mark)
                .header(WebTestSupport.CSRF_HEADER, WebTestSupport.CSRF_VALUE).cookie(all));
    }

    @Test
    void jb03_runsEvery15Minutes_withAFixedDelay_soItNeverOverlapsItself() throws Exception {
        Scheduled schedule = AutoCompletionJob.class.getMethod("run").getAnnotation(Scheduled.class);
        assertThat(schedule.fixedDelayString()).as("job catalog 1.2: every 15 minutes").isEqualTo("PT15M");
        assertThat(schedule.initialDelayString()).isEqualTo("PT1M");
    }

    @Test
    void t6005_completesAtTheEndPlus24Hours_notBefore_once_withCompletedAt_historyBySystem_andEv16() {
        long a = appointment(START, "CONFIRMED");
        long version = ((Number) row(a).get("version")).longValue();

        clock.fixAt(DUE.minusSeconds(1));
        jb03.completeDue();
        assertThat(row(a)).containsEntry("status", "CONFIRMED").containsEntry("completed_at", null);
        assertThat(history(a)).isEmpty();

        clock.fixAt(DUE);
        assertThat(jb03.completeDue()).isGreaterThanOrEqualTo(1);
        assertThat(row(a)).containsEntry("status", "COMPLETED").containsEntry("no_show_at", null);
        assertThat(at(row(a).get("completed_at"))).isEqualTo(DUE);
        assertThat(((Number) row(a).get("version")).longValue()).as("the version still moves").isEqualTo(version + 1);
        assertThat(history(a)).singleElement().satisfies(h -> {
            assertThat(h).containsEntry("from_status", "CONFIRMED").containsEntry("to_status", "COMPLETED")
                    .containsEntry("actor_kind", "SYSTEM").containsEntry("actor_account_id", null);
            assertThat(at(h.get("at"))).isEqualTo(DUE);
        });
        assertThat(events.stream(AppointmentCompleted.class)).containsOnlyOnce(new AppointmentCompleted(a));

        // a second run, and one 15 minutes later: nothing again
        jb03.completeDue();
        clock.fixAt(DUE.plus(Duration.ofMinutes(15)));
        jb03.completeDue();
        assertThat(history(a)).hasSize(1);
        assertThat(at(row(a).get("completed_at"))).isEqualTo(DUE);
        assertThat(events.stream(AppointmentCompleted.class).filter(e -> e.appointmentId() == a)).hasSize(1);
    }

    @Test
    void t6005_aDoctorsMarkOrACancelFirst_leavesTheRowUntouched() throws Exception {
        long noShow = appointment(START, "CONFIRMED");
        long raced = appointment(START.plus(Duration.ofHours(1)), "CONFIRMED");
        long cancelled = appointment(START.plus(Duration.ofHours(2)), "CANCELLED_BY_DOCTOR");

        // the doctor marks a no-show inside its window
        clock.fixAt(END);
        mark(noShow, "mark-no-show").andExpect(status().isOk());

        // JB-03 selects the raced row, the doctor's mark commits first, then the row's update touches nothing
        Instant due = DUE.plus(Duration.ofHours(1));
        clock.fixAt(due);
        assertThat(transitions.dueForAutoCompletion(due, 1000)).contains(raced).doesNotContain(noShow, cancelled);
        mark(raced, "mark-attended").andExpect(status().isOk());
        long version = ((Number) row(raced).get("version")).longValue();
        assertThat(transitions.autoComplete(raced, due)).as("zero rows").isNull();
        assertThat(((Number) row(raced).get("version")).longValue()).isEqualTo(version);

        jb03.completeDue();
        assertThat(row(noShow)).containsEntry("status", "NO_SHOW").containsEntry("completed_at", null);
        assertThat(history(noShow)).extracting(h -> h.get("actor_kind")).containsExactly("DOCTOR");
        assertThat(history(raced)).extracting(h -> h.get("actor_kind")).containsExactly("DOCTOR");
        assertThat(at(row(raced).get("completed_at"))).as("the doctor's mark, not the job's").isEqualTo(due);
        assertThat(row(cancelled)).containsEntry("status", "CANCELLED_BY_DOCTOR").containsEntry("completed_at", null);
        assertThat(events.stream(AppointmentCompleted.class))
                .as("only the doctor's mark published EV-16 for these rows")
                .filteredOn(e -> e.appointmentId() == noShow || e.appointmentId() == raced
                        || e.appointmentId() == cancelled)
                .containsExactly(new AppointmentCompleted(raced));

        // after the job, a mark finds COMPLETED
        long late = appointment(START.plus(Duration.ofHours(3)), "CONFIRMED");
        clock.fixAt(DUE.plus(Duration.ofHours(3)));
        jb03.completeDue();
        mark(late, "mark-attended")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATE_TRANSITION"))
                .andExpect(jsonPath("$.params.currentStatus").value("COMPLETED"));
        assertThat(history(late)).extracting(h -> h.get("actor_kind")).containsExactly("SYSTEM");
    }

    @Test
    void t2010_theAutoCompletionTick_jb03CompletesYesterdays_whileJb02RemindsTomorrows_onOneClock() {
        long yesterdays = appointment(START, "CONFIRMED");
        Instant tick = DUE;
        Instant tomorrow = tick.plus(Duration.ofHours(20));
        long tomorrows = appointment(tomorrow, "CONFIRMED");
        jdbc.update("update scheduling.appointment set created_at = ? where id = ?",
                OffsetDateTime.ofInstant(tick.minus(Duration.ofDays(3)), ZoneOffset.UTC), tomorrows);

        clock.fixAt(tick);
        jb03.completeDue();
        jb02.remindDue();
        assertThat(row(yesterdays)).containsEntry("status", "COMPLETED");
        assertThat(history(yesterdays)).extracting(h -> h.get("actor_kind")).containsExactly("SYSTEM");
        assertThat(row(tomorrows)).containsEntry("status", "CONFIRMED").containsEntry("completed_at", null);
        assertThat(at(jdbc.queryForMap("select reminder_24h_at from scheduling.appointment where id = ?", tomorrows)
                .get("reminder_24h_at"))).isEqualTo(tick);
        assertThat(jdbc.queryForMap("select reminder_24h_at, reminder_2h_at from scheduling.appointment where id = ?",
                yesterdays)).containsEntry("reminder_24h_at", null).containsEntry("reminder_2h_at", null);
        await().atMost(Duration.ofSeconds(15)).until(() -> jdbc.queryForList("select source_key from"
                + " notification.inbox_message where account_id = ? and target_id = ? and event = 'REMINDER'",
                String.class, patient, tomorrows).size() == 1);
        assertThat(jdbc.queryForObject("select count(*) from notification.inbox_message where account_id = ? and"
                + " target_id = ?", Integer.class, patient, yesterdays)).as("nothing about the completed one").isZero();
    }
}

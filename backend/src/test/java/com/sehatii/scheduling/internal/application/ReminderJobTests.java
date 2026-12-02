package com.sehatii.scheduling.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.sehatii.PracticeFixtures;
import com.sehatii.WebTestBase;
import com.sehatii.scheduling.internal.persistence.ReminderStore;
import com.sehatii.search.internal.readmodel.SearchReadModel;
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

/**
 * JB-02, the reminders (job catalog 1.2; S5-07; slice 9 guide, section 3), on IF-19's clock set by the test: T-6003,
 * the 24-hour kind, with its three named assertions, (a) {@code created_inside_interval_is_skipped}, (b)
 * {@code started_appointment_never_reminded} and (c) {@code late_24h_never_doubles_2h}, and the kind recorded once;
 * T-6004, the 2-hour kind. Each run is {@link ReminderJob#remindDue}, as the schedule calls it.
 *
 * <p>The appointments are written straight into the table for an account patient whose email isn't verified, so the
 * reminder (NT-07, after the commit, on another thread) is an inbox row only: the tests read EV-18's arrival from it,
 * by its source key {@code EV-18:a<id>:<kind>:acc<patient>:NT-07}, and wait for it before the clean-up. A run also
 * takes any other appointment due by the set clock; the tests look at their own rows only.
 */
class ReminderJobTests extends WebTestBase {

    static final Instant NOW = Instant.parse("2027-01-04T08:00:00Z");      // Monday 09:00 in Algiers

    @Autowired
    SearchReadModel readModel;

    @Autowired
    ReminderJob jb02;

    @Autowired
    ReminderStore store;

    private PracticeFixtures fixtures;
    private PracticeFixtures.Doctor doctor;
    private PracticeFixtures.Doctor other;
    private long patient;

    @BeforeEach
    void fixtures() {
        fixtures = new PracticeFixtures(jdbc, accounts, readModel);
        clock.fixAt(NOW);
        doctor = fixtures.doctor("Reminder", "UROLOGY").inPerson("CABINET", "2501").windowDays(1, 2, 3).create();
        other = fixtures.doctor("Remindertwo", "UROLOGY").inPerson("CABINET", "2501").windowDays(1, 2, 3).create();
        patient = fixtures.patient();
    }

    @AfterEach
    void deleteTheDoctors() {
        fixtures.deleteCreated();
    }

    /** A CONFIRMED appointment of the first doctor from {@code start}, 20 minutes, booked at {@code createdAt}. */
    private long appointment(Instant start, Instant createdAt) {
        return appointment(doctor, start, createdAt);
    }

    /** The same for this doctor (two appointments of one doctor can't overlap: V005's exclusion constraint). */
    private long appointment(PracticeFixtures.Doctor d, Instant start, Instant createdAt) {
        long id = fixtures.appointmentFor(d, d.offeringIds().getFirst(), "CABINET", patient, start, 20,
                "CONFIRMED");
        jdbc.update("update scheduling.appointment set created_at = ? where id = ?", utc(createdAt), id);
        return id;
    }

    private Map<String, Object> reminders(long id) {
        return jdbc.queryForMap("select reminder_24h_at, reminder_2h_at from scheduling.appointment where id = ?", id);
    }

    private Instant at(Object value) {
        // a timestamptz column read through queryForMap comes back as java.sql.Timestamp
        if (value instanceof java.sql.Timestamp ts) {
            return ts.toInstant();
        }
        return value == null ? null : ((OffsetDateTime) value).toInstant();
    }

    private String key(long appointment, String kind) {
        return "EV-18:a" + appointment + ":" + kind + ":acc" + patient + ":NT-07";
    }

    private List<String> nt07Keys(long appointment) {
        return jdbc.queryForList("select source_key from notification.inbox_message where account_id = ? and"
                + " target_id = ? and event = 'REMINDER' order by id", String.class, patient, appointment);
    }

    private void waitForReminders(long appointment, int count) {
        await().atMost(Duration.ofSeconds(15)).until(() -> nt07Keys(appointment).size() == count);
    }

    private static OffsetDateTime utc(Instant instant) {
        return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }

    @Test
    void jb02_runsEvery5Minutes_withAFixedDelay_soItNeverOverlapsItself() throws Exception {
        Scheduled schedule = ReminderJob.class.getMethod("run").getAnnotation(Scheduled.class);
        assertThat(schedule.fixedDelayString()).as("job catalog 1.2: every 5 minutes").isEqualTo("PT5M");
        assertThat(schedule.initialDelayString()).isEqualTo("PT1M");
    }

    @Test
    void t6003_theDayBeforeReminder_isRecordedOnce_andPublishedOnce() {
        Instant start = NOW.plus(Duration.ofHours(20));
        long a = appointment(start, NOW.minus(Duration.ofDays(3)));
        // 24 hours before to the second is due; a second earlier it isn't
        long edge = appointment(NOW.plus(Duration.ofHours(24)), NOW.minus(Duration.ofDays(3)));
        long early = appointment(other, NOW.plus(Duration.ofHours(24)).plusSeconds(1), NOW.minus(Duration.ofDays(3)));

        assertThat(jb02.remindDue()).isGreaterThanOrEqualTo(2);
        assertThat(at(reminders(a).get("reminder_24h_at"))).isEqualTo(NOW);
        assertThat(reminders(a).get("reminder_2h_at")).as("the 2-hour reminder isn't due yet").isNull();
        assertThat(at(reminders(edge).get("reminder_24h_at"))).isEqualTo(NOW);
        assertThat(reminders(early).get("reminder_24h_at")).isNull();
        waitForReminders(a, 1);
        waitForReminders(edge, 1);
        assertThat(nt07Keys(a)).containsExactly(key(a, "24h"));

        // a second run, and one five minutes later: the timestamp is set once, so nothing again
        jb02.remindDue();
        clock.fixAt(NOW.plus(Duration.ofMinutes(5)));
        jb02.remindDue();
        assertThat(at(reminders(a).get("reminder_24h_at"))).isEqualTo(NOW);
        waitForReminders(early, 1);
        assertThat(nt07Keys(a)).containsExactly(key(a, "24h"));
        assertThat(nt07Keys(early)).containsExactly(key(early, "24h"));
    }

    @Test
    void t6003_created_inside_interval_is_skipped() {
        // booked 3 hours ago for 20 hours from now: inside the 24-hour interval, so no 24-hour reminder (log 9.3)
        Instant start = NOW.plus(Duration.ofHours(20));
        long a = appointment(start, NOW.minus(Duration.ofHours(3)));
        jb02.remindDue();
        assertThat(reminders(a).get("reminder_24h_at")).isNull();
        assertThat(nt07Keys(a)).isEmpty();

        // the 2-hour reminder still comes: the booking was made long before that interval
        clock.fixAt(start.minus(Duration.ofHours(2)));
        jb02.remindDue();
        assertThat(reminders(a).get("reminder_24h_at")).as("never sent late").isNull();
        assertThat(at(reminders(a).get("reminder_2h_at"))).isEqualTo(start.minus(Duration.ofHours(2)));
        waitForReminders(a, 1);
        assertThat(nt07Keys(a)).containsExactly(key(a, "2h"));

        // a booking 90 minutes before its start gets neither
        long late = appointment(NOW.plus(Duration.ofHours(30)), NOW.plus(Duration.ofHours(30)).minusSeconds(5400));
        clock.fixAt(NOW.plus(Duration.ofHours(30)).minus(Duration.ofHours(1)));
        jb02.remindDue();
        assertThat(reminders(late)).containsEntry("reminder_24h_at", null).containsEntry("reminder_2h_at", null);
    }

    @Test
    void t6003_started_appointment_never_reminded() {
        // an outage: both reminders missed, and the appointment has started (or starts this second)
        long started = appointment(NOW.minus(Duration.ofMinutes(30)), NOW.minus(Duration.ofDays(3)));
        long now = appointment(NOW, NOW.minus(Duration.ofDays(3)));
        jb02.remindDue();
        assertThat(reminders(started)).containsEntry("reminder_24h_at", null).containsEntry("reminder_2h_at", null);
        assertThat(reminders(now)).containsEntry("reminder_24h_at", null).containsEntry("reminder_2h_at", null);
        assertThat(nt07Keys(started)).isEmpty();
        assertThat(nt07Keys(now)).isEmpty();

        // nor one that isn't CONFIRMED any more
        long cancelled = fixtures.appointmentFor(doctor, doctor.offeringIds().getFirst(), "CABINET", patient,
                NOW.plus(Duration.ofHours(1)), 20, "CANCELLED_BY_PATIENT");
        jb02.remindDue();
        assertThat(reminders(cancelled)).containsEntry("reminder_24h_at", null).containsEntry("reminder_2h_at", null);
    }

    @Test
    void t6003_late_24h_never_doubles_2h() {
        // the 24-hour reminder was missed (an outage) and the start is 90 minutes away: only the 2-hour one goes
        long a = appointment(NOW.plus(Duration.ofMinutes(90)), NOW.minus(Duration.ofDays(3)));
        jb02.remindDue();
        assertThat(reminders(a).get("reminder_24h_at")).isNull();
        assertThat(at(reminders(a).get("reminder_2h_at"))).isEqualTo(NOW);
        waitForReminders(a, 1);
        assertThat(nt07Keys(a)).containsExactly(key(a, "2h"));
        // exactly 2 hours away the 2-hour reminder is due, and the 24-hour one isn't
        long edge = appointment(NOW.plus(Duration.ofHours(2)), NOW.minus(Duration.ofDays(3)));
        jb02.remindDue();
        assertThat(reminders(edge).get("reminder_24h_at")).isNull();
        assertThat(at(reminders(edge).get("reminder_2h_at"))).isEqualTo(NOW);
        waitForReminders(edge, 1);
    }

    @Test
    void t6004_theTwoHourReminder_afterTheDayBeforeOne_isRecordedOnce() {
        Instant start = NOW.plus(Duration.ofHours(20));
        long a = appointment(start, NOW.minus(Duration.ofDays(3)));
        jb02.remindDue();
        waitForReminders(a, 1);

        // 2 hours and a second before the start: not yet
        clock.fixAt(start.minus(Duration.ofHours(2)).minusSeconds(1));
        jb02.remindDue();
        assertThat(reminders(a).get("reminder_2h_at")).isNull();
        // 2 hours before: due, once
        Instant due = start.minus(Duration.ofHours(2));
        clock.fixAt(due);
        jb02.remindDue();
        assertThat(at(reminders(a).get("reminder_2h_at"))).isEqualTo(due);
        assertThat(at(reminders(a).get("reminder_24h_at"))).as("unchanged").isEqualTo(NOW);
        clock.fixAt(due.plus(Duration.ofMinutes(5)));
        jb02.remindDue();
        assertThat(at(reminders(a).get("reminder_2h_at"))).isEqualTo(due);
        waitForReminders(a, 2);
        assertThat(nt07Keys(a)).containsExactly(key(a, "24h"), key(a, "2h"));
    }

    @Test
    void t6004_aRowChangedSinceTheSelection_isLeftAlone() {
        // the row's update repeats the selection's condition (job catalog rule 2): a cancellation between the two
        // touches zero rows, so nothing is recorded and nothing is published
        long a = appointment(NOW.plus(Duration.ofMinutes(90)), NOW.minus(Duration.ofDays(3)));
        assertThat(store.due(ReminderStore.Kind.TWO_HOURS_BEFORE, NOW, 1000)).contains(a);
        jdbc.update("update scheduling.appointment set status = 'CANCELLED_BY_PATIENT', cancelled_at = now(),"
                + " cancelled_by = 'PATIENT', cancel_reason_kind = 'NONE', cancel_late = false where id = ?", a);
        assertThat(store.record(ReminderStore.Kind.TWO_HOURS_BEFORE, a, NOW)).isFalse();
        assertThat(reminders(a).get("reminder_2h_at")).isNull();
        jb02.remindDue();
        assertThat(nt07Keys(a)).isEmpty();
    }
}

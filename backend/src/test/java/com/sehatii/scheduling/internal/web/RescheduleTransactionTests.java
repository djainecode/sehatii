package com.sehatii.scheduling.internal.web;

import static com.sehatii.scheduling.internal.web.PatientRescheduleApiTests.NOW;
import static com.sehatii.scheduling.internal.web.PatientRescheduleApiTests.TUESDAY_10;
import static com.sehatii.scheduling.internal.web.PatientRescheduleApiTests.WEDNESDAY_10;
import static com.sehatii.scheduling.internal.web.PatientRescheduleApiTests.at;
import static com.sehatii.scheduling.internal.web.PatientRescheduleApiTests.body;
import static com.sehatii.scheduling.internal.web.PatientRescheduleApiTests.number;
import static com.sehatii.scheduling.internal.web.PatientRescheduleApiTests.path;
import static com.sehatii.scheduling.internal.web.PatientRescheduleApiTests.replacementOf;
import static com.sehatii.scheduling.internal.web.PatientRescheduleApiTests.waitForReschedule;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sehatii.PracticeFixtures;
import com.sehatii.WebTestBase;
import com.sehatii.WebTestSupport;
import com.sehatii.scheduling.AppointmentBooked;
import com.sehatii.scheduling.AppointmentCancelled;
import com.sehatii.scheduling.AppointmentRescheduled;
import com.sehatii.search.internal.readmodel.SearchReadModel;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.ResultActions;

/**
 * T-1006's transaction (AP-06: the old appointment cancelled first, the new one confirmed, in one transaction) and
 * T-2005 (SQ-05 end to end), through EP-121 (sequences 1.1, SQ-05; state diagrams 1.3). The guard is T-1006's other
 * half, in {@code RescheduleRulesTests}.
 * <ul>
 *   <li>The old row goes first: a new start that overlaps the old appointment is accepted, which the exclusion
 *       constraint would refuse if the old one were still CONFIRMED at the insert.</li>
 *   <li>A refusal after the old row's update (the new start taken) rolls everything back: the old row, its history
 *       and the events stay as they were.</li>
 *   <li>SQ-05: late inside the offering's window, the window stored, one history row each, EV-13 with
 *       {@code replacesAppointmentId}, EV-14 with RESCHEDULED and EV-15; only NT-05 and NT-06 go out.</li>
 * </ul>
 * Same fixtures and clock as {@link PatientRescheduleApiTests}.
 */
@RecordApplicationEvents
class RescheduleTransactionTests extends WebTestBase {

    @Autowired
    SearchReadModel readModel;

    @Autowired
    ApplicationEvents events;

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

    private ResultActions reschedule(long appointment, Instant start, Cookie... cookies) throws Exception {
        Cookie[] all = new Cookie[cookies.length + 1];
        all[0] = WebTestSupport.csrfCookie();
        System.arraycopy(cookies, 0, all, 1, cookies.length);
        return mvc.perform(post(path(appointment)).header(WebTestSupport.CSRF_HEADER, WebTestSupport.CSRF_VALUE)
                .contentType(MediaType.APPLICATION_JSON).content(body(start, UUID.randomUUID())).cookie(all));
    }

    private Map<String, Object> row(long appointment) {
        return jdbc.queryForMap("select status, start_at, end_at, cancel_reason_kind, cancel_late, cancel_window_hours,"
                + " replaced_by_appointment_id, updated_at, version from scheduling.appointment where id = ?",
                appointment);
    }

    private List<Map<String, Object>> history(long appointment) {
        return jdbc.queryForList("select from_status, to_status, actor_kind, actor_account_id, reason_kind, late,"
                + " window_hours, at from scheduling.appointment_status_history where appointment_id = ? order by id",
                appointment);
    }

    @Test
    void t1006_theOldRowGoesFirst_aNewStartOverlappingTheOldOneIsAccepted() throws Exception {
        // a 40-minute type on a 20-minute grid: 10:00 to 10:40, moved to 10:20 to 11:00 in Algiers
        PracticeFixtures.Doctor d = fixtures.doctor("Overlap", "UROLOGY").inPerson("CABINET", "2501").windowDays(2)
                .type("Long visit", 40, null, null).create();
        long patient = fixtures.patient();
        long a = fixtures.appointmentFor(d, d.offeringIds().getFirst(), "CABINET", patient, TUESDAY_10, 40,
                "CONFIRMED");
        jdbc.update("update scheduling.appointment set consultation_type_id = ?, consultation_type_name = 'Long visit'"
                + " where id = ?", d.typeIds().getFirst(), a);
        Instant overlapping = TUESDAY_10.plus(Duration.ofMinutes(20));
        int version = number(row(a).get("version")).intValue();

        reschedule(a, overlapping, accounts.session(patient))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.appointment.startAt").value("2027-01-05T09:20:00Z"))
                .andExpect(jsonPath("$.appointment.endAt").value("2027-01-05T10:00:00Z"));
        long fresh = replacementOf(jdbc, a);
        assertThat(row(a)).containsEntry("status", "CANCELLED_BY_PATIENT")
                .containsEntry("cancel_reason_kind", "RESCHEDULED");
        assertThat(at(row(a).get("updated_at"))).isEqualTo(NOW);
        assertThat(number(row(a).get("version"))).isEqualTo(version + 2L);
        assertThat(row(fresh)).containsEntry("status", "CONFIRMED");
        assertThat(at(row(fresh).get("start_at"))).isEqualTo(overlapping);
        assertThat(jdbc.queryForObject("select consultation_type_id from scheduling.appointment where id = ?",
                Long.class, fresh)).as("the same type (BR-18)").isEqualTo(d.typeIds().getFirst());
        // the two history rows, written in the same transaction, at the same moment
        assertThat(history(a)).singleElement().satisfies(h -> assertThat(at(h.get("at"))).isEqualTo(NOW));
        assertThat(history(fresh)).singleElement().satisfies(h -> {
            assertThat(h.get("from_status")).isNull();
            assertThat(h).containsEntry("to_status", "CONFIRMED").containsEntry("actor_kind", "PATIENT");
            assertThat(at(h.get("at"))).isEqualTo(NOW);
        });
        waitForReschedule(jdbc, a, fresh);
    }

    @Test
    void t1006_aRefusalAfterTheOldRowsUpdate_rollsEverythingBack() throws Exception {
        PracticeFixtures.Doctor d = fixtures.doctor("Rollback", "UROLOGY").inPerson("CABINET", "2501")
                .windowDays(2, 3).create();
        long patient = fixtures.patient();
        long a = fixtures.appointmentFor(d, d.offeringIds().getFirst(), "CABINET", patient, TUESDAY_10, 20,
                "CONFIRMED");
        fixtures.occupy(d, d.offeringIds().getFirst(), WEDNESDAY_10, 20);
        Map<String, Object> before = row(a);
        // the new start is checked after the old row is cancelled (the old row frees its own cells first)
        reschedule(a, WEDNESDAY_10, accounts.session(patient))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SLOT_TAKEN"));
        assertThat(row(a)).as("the old appointment as it was, version included").isEqualTo(before);
        assertThat(history(a)).isEmpty();
        assertThat(replacementOf(jdbc, a)).isNull();
        assertThat(events.stream(AppointmentCancelled.class)).isEmpty();
        assertThat(events.stream(AppointmentBooked.class)).isEmpty();
        assertThat(events.stream(AppointmentRescheduled.class)).isEmpty();
        assertThat(jdbc.queryForObject("select count(*) from public.event_publication where serialized_event ~ ?",
                Integer.class, "ppointmentId\":" + a + "[,}]")).isZero();
    }

    @Test
    void t2005_sq05_lateInsideTheWindow_oneHistoryRowEach_theThreeEvents_andOnlyNt05AndNt06() throws Exception {
        PracticeFixtures.Doctor d = fixtures.doctor("Sequence", "UROLOGY").inPerson("CABINET", "2501")
                .windowDays(2, 3).create();
        long patient = fixtures.patient();
        long a = fixtures.appointmentFor(d, d.offeringIds().getFirst(), "CABINET", patient, TUESDAY_10, 20,
                "CONFIRMED");
        // the offering's own window: 12 hours; the reschedule comes 10 hours before the old start
        jdbc.update("update practitioner.offering set cancellation_window_override = 12 where id = ?",
                d.offeringIds().getFirst());
        Instant moment = TUESDAY_10.minus(Duration.ofHours(10));
        clock.fixAt(moment);
        reschedule(a, WEDNESDAY_10, accounts.session(patient)).andExpect(status().isOk());
        long fresh = replacementOf(jdbc, a);

        assertThat(row(a)).containsEntry("cancel_late", true);
        assertThat(number(row(a).get("cancel_window_hours"))).isEqualTo(12L);
        assertThat(history(a)).singleElement().satisfies(h -> {
            assertThat(h).containsEntry("from_status", "CONFIRMED").containsEntry("to_status", "CANCELLED_BY_PATIENT")
                    .containsEntry("actor_kind", "PATIENT").containsEntry("reason_kind", "RESCHEDULED")
                    .containsEntry("late", true);
            assertThat(number(h.get("actor_account_id"))).isEqualTo(patient);
            assertThat(number(h.get("window_hours"))).isEqualTo(12L);
            assertThat(at(h.get("at"))).isEqualTo(moment);
        });
        assertThat(history(fresh)).singleElement().satisfies(h -> {
            assertThat(h).containsEntry("to_status", "CONFIRMED").containsEntry("actor_kind", "PATIENT");
            assertThat(number(h.get("actor_account_id"))).isEqualTo(patient);
        });
        assertThat(events.stream(AppointmentBooked.class))
                .containsExactly(new AppointmentBooked(fresh, d.doctorId(), "ONLINE", a));
        assertThat(events.stream(AppointmentCancelled.class))
                .containsExactly(new AppointmentCancelled(a, d.doctorId(), "PATIENT", "RESCHEDULED"));
        assertThat(events.stream(AppointmentRescheduled.class))
                .containsExactly(new AppointmentRescheduled(a, fresh, "PATIENT"));

        // after the commit: NT-05 to the patient and NT-06 to the doctor, about the new appointment; EV-13 and EV-14
        // send nothing (no NT-01, NT-02 or NT-03)
        waitForReschedule(jdbc, a, fresh);
        assertThat(jdbc.queryForList("select source_key from notification.inbox_message where account_id = ?",
                String.class, patient)).containsExactly("EV-15:a" + fresh + ":acc" + patient + ":NT-05");
        assertThat(jdbc.queryForList("select source_key from notification.inbox_message where account_id = ?",
                String.class, d.accountId())).containsExactly("EV-15:a" + fresh + ":acc" + d.accountId() + ":NT-06");
    }
}

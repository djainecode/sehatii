package com.sehatii.scheduling.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.is;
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
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.ResultActions;

/**
 * T-4121, EP-121 {@code POST /api/v1/patient/appointments/{appointmentId}/reschedule} (contract 1.1; slice 8 guide,
 * section 2), with T-6013's reschedule half (refused from the start time). AP-06: another's appointment is 404
 * (OWN-01); not CONFIRMED is 409 INVALID_STATE_TRANSITION with {@code currentStatus}; from the start on, 409
 * APPOINTMENT_STARTED; under LOCKED, 409 MODIFICATION_LOCKED; the new start follows the booking's rules
 * (SLOT_NOT_AVAILABLE, the current start included; SLOT_TAKEN; LEAD_TIME_NOT_MET; DOCTOR_NOT_BOOKABLE); the key is
 * CV-12's (a retry 200 with the same new appointment, any other use 409 IDEMPOTENCY_KEY_REUSED). PATIENT only, CSRF
 * first. Every refusal leaves the old appointment as it was.
 *
 * <p>The appointments are written straight into the table, on the clock fixed on Monday 4 January 2027 at 09:00 in
 * Algiers; the fixture doctor has 09:00 to 12:00 windows on Tuesday and Wednesday, 20-minute slots and the platform's
 * 6-hour window. Each success publishes EV-13, EV-14 and EV-15, whose handlers run after the commit on other threads:
 * the test waits for their publications to complete before the clean-up.
 */
@RecordApplicationEvents
class PatientRescheduleApiTests extends WebTestBase {

    static final Instant NOW = Instant.parse("2027-01-04T08:00:00Z");           // Monday 09:00 in Algiers
    static final Instant TUESDAY_10 = Instant.parse("2027-01-05T09:00:00Z");
    static final Instant WEDNESDAY_10 = Instant.parse("2027-01-06T09:00:00Z");

    @Autowired
    SearchReadModel readModel;

    @Autowired
    ApplicationEvents events;

    private PracticeFixtures fixtures;
    private PracticeFixtures.Doctor doctor;
    private long offering;

    @BeforeEach
    void fixtures() {
        fixtures = new PracticeFixtures(jdbc, accounts, readModel);
        clock.fixAt(NOW);
        doctor = fixtures.doctor("Reschedule", "UROLOGY").inPerson("CABINET", "2501").windowDays(2, 3).create();
        offering = doctor.offeringIds().getFirst();
    }

    @AfterEach
    void deleteTheDoctors() {
        fixtures.deleteCreated();
    }

    static String path(long id) {
        return "/api/v1/patient/appointments/" + id + "/reschedule";
    }

    static String body(Instant start, UUID key) {
        return "{\"startAt\":" + (start == null ? "null" : "\"" + start + "\"") + ",\"idempotencyKey\":"
                + (key == null ? "null" : "\"" + key + "\"") + "}";
    }

    /** A POST with the CSRF pair and a JSON body, in French, with these cookies. */
    private ResultActions reschedule(String path, String json, Cookie... cookies) throws Exception {
        Cookie[] all = new Cookie[cookies.length + 1];
        all[0] = WebTestSupport.csrfCookie();
        System.arraycopy(cookies, 0, all, 1, cookies.length);
        return mvc.perform(post(path).header(WebTestSupport.CSRF_HEADER, WebTestSupport.CSRF_VALUE)
                .header(HttpHeaders.ACCEPT_LANGUAGE, "fr").contentType(MediaType.APPLICATION_JSON).content(json)
                .cookie(all));
    }

    private long appointment(long patient, Instant start, String status) {
        return fixtures.appointmentFor(doctor, offering, "CABINET", patient, start, 20, status);
    }

    private Map<String, Object> row(long appointment) {
        return jdbc.queryForMap("select status, cancelled_at, cancelled_by, cancel_reason_kind, cancel_late,"
                + " cancel_window_hours, replaces_appointment_id, replaced_by_appointment_id, version from"
                + " scheduling.appointment where id = ?", appointment);
    }

    private int historyRows(long appointment) {
        return jdbc.queryForObject("select count(*) from scheduling.appointment_status_history where appointment_id"
                + " = ?", Integer.class, appointment);
    }

    static Instant at(Object value) {
        // a timestamptz column read through queryForMap comes back as java.sql.Timestamp
        if (value instanceof java.sql.Timestamp ts) {
            return ts.toInstant();
        }
        return value == null ? null : ((OffsetDateTime) value).toInstant();
    }

    static Long number(Object value) {
        return value == null ? null : ((Number) value).longValue();
    }

    /** The appointment that replaced this one, or null. */
    static Long replacementOf(JdbcTemplate jdbc, long old) {
        List<Long> ids = jdbc.queryForList("select id from scheduling.appointment where replaces_appointment_id = ?",
                Long.class, old);
        assertThat(ids).as("at most one appointment replaces " + old).hasSizeLessThanOrEqualTo(1);
        return ids.isEmpty() ? null : ids.getFirst();
    }

    /**
     * Waits until the reschedule's three publications are completed (S5-19 g deletes completed ones): EV-14 for the
     * old appointment, EV-13 for the new one, and EV-15, whose payload names them {@code oldAppointmentId} and
     * {@code newAppointmentId}, so its pattern is its own.
     */
    static void waitForReschedule(JdbcTemplate jdbc, long old, long fresh) {
        await().atMost(Duration.ofSeconds(15)).until(() -> jdbc.queryForObject("select count(*) from"
                + " public.event_publication where (event_type like '%AppointmentCancelled' and serialized_event ~ ?)"
                + " or (event_type like '%AppointmentBooked' and serialized_event ~ ?)"
                + " or (event_type like '%AppointmentRescheduled' and serialized_event ~ ?)", Integer.class,
                "\"appointmentId\":" + old + "[,}]", "\"appointmentId\":" + fresh + "[,}]",
                "\"oldAppointmentId\":" + old + "[,}]") == 0);
    }

    private void assertNothingHappened(long old, Map<String, Object> before) {
        assertThat(row(old)).isEqualTo(before);
        assertThat(historyRows(old)).isZero();
        assertThat(replacementOf(jdbc, old)).isNull();
        assertThat(events.stream(AppointmentRescheduled.class).filter(e -> e.oldAppointmentId() == old)).isEmpty();
        assertThat(events.stream(AppointmentCancelled.class).filter(e -> e.appointmentId() == old)).isEmpty();
    }

    @Test
    void t4121_reschedules_200_theNewAppointment_theOldOneCancelledAndLinked_andTheThreeEvents() throws Exception {
        long patient = fixtures.patient();
        long a = appointment(patient, TUESDAY_10, "CONFIRMED");
        int version = number(row(a).get("version")).intValue();
        UUID key = UUID.randomUUID();
        reschedule(path(a), body(WEDNESDAY_10, key), accounts.session(patient))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.previousAppointmentId").value(a))
                .andExpect(jsonPath("$.appointment.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.appointment.startAt").value("2027-01-06T09:00:00Z"))
                .andExpect(jsonPath("$.appointment.allowedActions.reschedule").value(true));
        Long fresh = replacementOf(jdbc, a);
        assertThat(fresh).as("the new appointment").isNotNull();

        Map<String, Object> old = row(a);
        assertThat(old).containsEntry("status", "CANCELLED_BY_PATIENT").containsEntry("cancelled_by", "PATIENT")
                .containsEntry("cancel_reason_kind", "RESCHEDULED").containsEntry("cancel_late", false);
        assertThat(at(old.get("cancelled_at"))).isEqualTo(NOW);
        assertThat(number(old.get("cancel_window_hours"))).as("the window in force, stored").isEqualTo(6L);
        assertThat(number(old.get("replaced_by_appointment_id"))).isEqualTo(fresh);
        assertThat(number(old.get("version"))).as("cancelled, then linked").isEqualTo(version + 2L);

        Map<String, Object> created = jdbc.queryForMap("select status, origin, patient_account_id, offering_id,"
                + " duration_minutes, start_at, idempotency_key, created_at, replaced_by_appointment_id from"
                + " scheduling.appointment where id = ?", fresh);
        assertThat(created).containsEntry("status", "CONFIRMED").containsEntry("origin", "ACCOUNT")
                .containsEntry("idempotency_key", key);
        assertThat(number(created.get("patient_account_id"))).isEqualTo(patient);
        assertThat(number(created.get("offering_id"))).as("the same offering (BR-18)").isEqualTo(offering);
        assertThat(number(created.get("duration_minutes"))).isEqualTo(20L);
        assertThat(at(created.get("start_at"))).isEqualTo(WEDNESDAY_10);
        assertThat(at(created.get("created_at"))).as("the reschedule's moment (log 9.3's reminders)").isEqualTo(NOW);
        assertThat(created.get("replaced_by_appointment_id")).isNull();

        assertThat(events.stream(AppointmentBooked.class).filter(e -> e.appointmentId() == fresh))
                .containsExactly(new AppointmentBooked(fresh, doctor.doctorId(), "ONLINE", a));
        assertThat(events.stream(AppointmentCancelled.class).filter(e -> e.appointmentId() == a))
                .containsExactly(new AppointmentCancelled(a, doctor.doctorId(), "PATIENT", "RESCHEDULED"));
        assertThat(events.stream(AppointmentRescheduled.class))
                .containsExactly(new AppointmentRescheduled(a, fresh, "PATIENT"));
        waitForReschedule(jdbc, a, fresh);
    }

    @Test
    void t4121_aRetryWithTheSameKeyAndStart_200_theSameNewAppointment_anyOtherUseOfTheKey_409() throws Exception {
        long patient = fixtures.patient();
        long a = appointment(patient, TUESDAY_10, "CONFIRMED");
        long b = appointment(patient, TUESDAY_10.plus(Duration.ofHours(1)), "CONFIRMED");
        UUID key = UUID.randomUUID();
        reschedule(path(a), body(WEDNESDAY_10, key), accounts.session(patient)).andExpect(status().isOk());
        long fresh = replacementOf(jdbc, a);

        // the same request again: the old appointment is cancelled now, and the retry still answers the new one
        reschedule(path(a), body(WEDNESDAY_10, key), accounts.session(patient))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.appointment.id").value(fresh))
                .andExpect(jsonPath("$.previousAppointmentId").value(a));
        assertThat(jdbc.queryForObject("select count(*) from scheduling.appointment where doctor_id = ?",
                Integer.class, doctor.doctorId())).as("no third row").isEqualTo(3);
        assertThat(events.stream(AppointmentRescheduled.class)).as("one reschedule").hasSize(1);

        // the key for another start, for another appointment, and the old appointment's own booking key
        reschedule(path(a), body(WEDNESDAY_10.plus(Duration.ofMinutes(20)), key), accounts.session(patient))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
        Map<String, Object> beforeB = row(b);
        reschedule(path(b), body(WEDNESDAY_10.plus(Duration.ofMinutes(20)), key), accounts.session(patient))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
        UUID bookingKey = jdbc.queryForObject("select idempotency_key from scheduling.appointment where id = ?",
                UUID.class, a);
        reschedule(path(b), body(WEDNESDAY_10.plus(Duration.ofMinutes(20)), bookingKey), accounts.session(patient))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
        assertNothingHappened(b, beforeB);
        waitForReschedule(jdbc, a, fresh);
    }

    @Test
    void t4121_theNewStartFollowsTheBookingsRules_409_andTheOldAppointmentStays() throws Exception {
        long patient = fixtures.patient();
        long a = appointment(patient, TUESDAY_10, "CONFIRMED");
        Map<String, Object> before = row(a);
        // its current start, off the grid, a Thursday (no window): not an offered start
        for (Instant start : new Instant[] { TUESDAY_10, TUESDAY_10.plusSeconds(300),
                Instant.parse("2027-01-07T09:00:00Z") }) {
            reschedule(path(a), body(start, UUID.randomUUID()), accounts.session(patient))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("SLOT_NOT_AVAILABLE"));
        }
        // a start another appointment occupies
        fixtures.occupy(doctor, offering, WEDNESDAY_10, 20);
        reschedule(path(a), body(WEDNESDAY_10, UUID.randomUUID()), accounts.session(patient))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SLOT_TAKEN"));
        // the doctor suspended since (the snapshot, as EV-10 would write it)
        jdbc.update("update scheduling.doctor_snapshot set suspended = true where doctor_id = ?", doctor.doctorId());
        reschedule(path(a), body(WEDNESDAY_10.plus(Duration.ofMinutes(20)), UUID.randomUUID()),
                accounts.session(patient))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DOCTOR_NOT_BOOKABLE"))
                .andExpect(jsonPath("$.params.reason").value("SUSPENDED"));
        jdbc.update("update scheduling.doctor_snapshot set suspended = false where doctor_id = ?", doctor.doctorId());
        // inside the lead time: Tuesday at 09:30 in Algiers, a new start 50 minutes later
        clock.fixAt(Instant.parse("2027-01-05T08:30:00Z"));
        reschedule(path(a), body(Instant.parse("2027-01-05T09:20:00Z"), UUID.randomUUID()),
                accounts.session(patient))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LEAD_TIME_NOT_MET"))
                .andExpect(jsonPath("$.params.leadTimeMinutes").value(60));
        assertNothingHappened(a, before);
    }

    @Test
    void t4121_theGuard_409_notConfirmedWithItsStatus_andLockedModificationLocked() throws Exception {
        long patient = fixtures.patient();
        for (String status : new String[] { "CANCELLED_BY_PATIENT", "CANCELLED_BY_DOCTOR" }) {
            long a = appointment(patient, TUESDAY_10, status);
            Map<String, Object> before = row(a);
            reschedule(path(a), body(WEDNESDAY_10, UUID.randomUUID()), accounts.session(patient))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("INVALID_STATE_TRANSITION"))
                    .andExpect(jsonPath("$.params.currentStatus").value(status));
            assertNothingHappened(a, before);
        }
        long locked = appointment(patient, TUESDAY_10.plus(Duration.ofHours(1)), "CONFIRMED");
        jdbc.update("update practitioner.offering set modification_policy_override = 'LOCKED' where id = ?", offering);
        Map<String, Object> before = row(locked);
        reschedule(path(locked), body(WEDNESDAY_10, UUID.randomUUID()), accounts.session(patient))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MODIFICATION_LOCKED"));
        assertNothingHappened(locked, before);
    }

    @Test
    void t6013_rescheduleRefusedFromTheStartTime_409AppointmentStarted_theLastSecondBeforeIsAccepted()
            throws Exception {
        long patient = fixtures.patient();
        long started = appointment(patient, TUESDAY_10, "CONFIRMED");
        Map<String, Object> before = row(started);
        for (Instant now : new Instant[] { TUESDAY_10, TUESDAY_10.plus(Duration.ofMinutes(5)) }) {
            clock.fixAt(now);
            reschedule(path(started), body(WEDNESDAY_10, UUID.randomUUID()), accounts.session(patient))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("APPOINTMENT_STARTED"));
        }
        assertNothingHappened(started, before);

        long lastSecond = appointment(patient, TUESDAY_10.plus(Duration.ofHours(1)), "CONFIRMED");
        clock.fixAt(TUESDAY_10.plus(Duration.ofHours(1)).minusSeconds(1));
        reschedule(path(lastSecond), body(WEDNESDAY_10, UUID.randomUUID()), accounts.session(patient))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.previousAppointmentId").value(lastSecond));
        assertThat(row(lastSecond)).as("rescheduling inside the window is recorded as late (BR-17)")
                .containsEntry("status", "CANCELLED_BY_PATIENT").containsEntry("cancel_late", true);
        waitForReschedule(jdbc, lastSecond, replacementOf(jdbc, lastSecond));
    }

    @Test
    void t4121_anotherPatientsAppointment_404_theFields_400_andWhoMayReschedule() throws Exception {
        long patient = fixtures.patient();
        long a = appointment(patient, TUESDAY_10, "CONFIRMED");
        Map<String, Object> before = row(a);
        String json = body(WEDNESDAY_10, UUID.randomUUID());
        reschedule(path(a), json, accounts.session(fixtures.patient()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        long guest = fixtures.guestAppointment(doctor, offering, TUESDAY_10.plus(Duration.ofHours(1)), 20, null, "fr");
        reschedule(path(guest), json, accounts.session(patient)).andExpect(status().isNotFound());
        reschedule(path(999_999_999L), json, accounts.session(patient)).andExpect(status().isNotFound());
        reschedule(path(0), json, accounts.session(patient))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        reschedule(path(a), body(null, null), accounts.session(patient))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors[*].field", containsInAnyOrder("startAt", "idempotencyKey")))
                .andExpect(jsonPath("$.fieldErrors[*].code", everyItem(is("REQUIRED"))));
        reschedule(path(a), json)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("NOT_AUTHENTICATED"));
        reschedule(path(a), json, accounts.session(doctor.accountId()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mvc.perform(post(path(a)).contentType(MediaType.APPLICATION_JSON).content(json)
                        .cookie(accounts.session(patient)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        assertNothingHappened(a, before);
        assertThat(row(guest)).containsEntry("status", "CONFIRMED");
    }
}

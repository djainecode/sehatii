package com.sehatii.scheduling.internal.web;

import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sehatii.PracticeFixtures;
import com.sehatii.WebTestBase;
import com.sehatii.search.internal.readmodel.SearchReadModel;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

/**
 * T-4115 and T-4116, EP-115 {@code GET /api/v1/practice/agenda} and EP-116 {@code GET
 * /api/v1/practice/appointments/{id}} (contract 1.1; slice 7 guide, section 3), with T-5003 (a doctor reads another
 * doctor's appointment: 404). The agenda: at most 7 days, both ends counted (S4-34); the windows placed on the range's
 * dates with their offering's type and slot length; the days off that overlap it; the appointments of all offerings on
 * one timeline, cancelled ones only with {@code includeCancelled} (W-50), each with exactly the FR-AGD-07 patient
 * fields and the doctor's actions (S4-35). A suspended doctor: 403 ACCOUNT_SUSPENDED.
 *
 * <p>The clock is fixed on Monday 4 January 2027 at 09:00 in Algiers (08:00 UTC). The doctor's cabinet works Tuesdays
 * and its video offering Wednesdays, 09:00 to 12:00 in Algiers, on 20-minute slots.
 */
class PracticeAgendaApiTests extends WebTestBase {

    static final Instant NOW = Instant.parse("2027-01-04T08:00:00Z");
    static final String AGENDA = "/api/v1/practice/agenda";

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

    private ResultActions as(long account, String path) throws Exception {
        return mvc.perform(get(path).cookie(accounts.session(account)));
    }

    private ResultActions as(Cookie[] session, String path) throws Exception {
        return mvc.perform(get(path).cookie(session));
    }

    /** A doctor with a Tuesday cabinet and a Wednesday video offering, and its week's appointments. */
    private record Week(PracticeFixtures.Doctor doctor, long patient, long cabinet, long guest, long video,
            long cancelled, long othersAppointment) {
    }

    private Week week() {
        PracticeFixtures.Doctor d = fixtures.doctor("Agenda", "UROLOGY").inPerson("CABINET", "2501").windowDays(2)
                .video().windowDays(3).type("First visit", 20, null, null).create();
        PracticeFixtures.Doctor other = fixtures.doctor("Other", "UROLOGY").inPerson("CABINET", "2501")
                .windowDays(2).create();
        long cab = d.offeringIds().get(0);
        long vid = d.offeringIds().get(1);
        long patient = fixtures.patient();
        long cabinet = fixtures.appointmentFor(d, cab, "CABINET", patient, Instant.parse("2027-01-05T08:00:00Z"), 20,
                "CONFIRMED");
        long guest = fixtures.occupy(d, cab, Instant.parse("2027-01-05T08:40:00Z"), 20);
        long video = fixtures.appointmentFor(d, vid, "VIDEO", patient, Instant.parse("2027-01-06T08:00:00Z"), 20,
                "CONFIRMED");
        long cancelled = fixtures.appointmentFor(d, cab, "CABINET", patient, Instant.parse("2027-01-05T09:00:00Z"),
                20, "CANCELLED_BY_PATIENT");
        long othersAppointment = fixtures.appointmentFor(other, other.offeringIds().getFirst(), "CABINET", patient,
                Instant.parse("2027-01-05T08:00:00Z"), 20, "CONFIRMED");
        return new Week(d, patient, cabinet, guest, video, cancelled, othersAppointment);
    }

    @Test
    void t4115_theWeek_windowsAndAppointmentsOfAllOfferings_withThePatientFieldsAndTheActions() throws Exception {
        Week w = week();
        long cab = w.doctor().offeringIds().get(0);
        long vid = w.doctor().offeringIds().get(1);
        as(w.doctor().accountId(), AGENDA + "?from=2027-01-04&to=2027-01-10")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.from").value("2027-01-04"))
                .andExpect(jsonPath("$.to").value("2027-01-10"))
                // the windows placed on the range's dates, with their offering's type and slot length
                .andExpect(jsonPath("$.windows[*].date", contains("2027-01-05", "2027-01-06")))
                .andExpect(jsonPath("$.windows[0].offeringId").value(cab))
                .andExpect(jsonPath("$.windows[0].offeringType").value("CABINET"))
                .andExpect(jsonPath("$.windows[0].startTime").value("09:00"))
                .andExpect(jsonPath("$.windows[0].endTime").value("12:00"))
                .andExpect(jsonPath("$.windows[0].slotLengthMinutes").value(20))
                .andExpect(jsonPath("$.windows[0].id").isNumber())
                .andExpect(jsonPath("$.windows[1].offeringType").value("VIDEO"))
                .andExpect(jsonPath("$.daysOff").isEmpty())
                // all offerings on one timeline, no cancelled one, never another doctor's
                .andExpect(jsonPath("$.appointments[*].id", contains((int) w.cabinet(), (int) w.guest(),
                        (int) w.video())))
                // an account's appointment: the profile's names, the account's phone, no email outside video
                .andExpect(jsonPath("$.appointments[0].patient.firstName").value("Test"))
                .andExpect(jsonPath("$.appointments[0].patient.familyName").value("Patient"))
                .andExpect(jsonPath("$.appointments[0].patient.phone").value(accounts.phoneOf(w.patient())))
                .andExpect(jsonPath("$.appointments[0].patient.email").isEmpty())
                .andExpect(jsonPath("$.appointments[0].patient.origin").value("ACCOUNT"))
                .andExpect(jsonPath("$.appointments[0].offering.id").value(cab))
                .andExpect(jsonPath("$.appointments[0].offering.type").value("CABINET"))
                .andExpect(jsonPath("$.appointments[0].consultationType").isEmpty())
                .andExpect(jsonPath("$.appointments[0].patientAddress").isEmpty())
                .andExpect(jsonPath("$.appointments[0].cancellation").isEmpty())
                // confirmed and not started: cancel and move, not attended or no-show yet (S4-35)
                .andExpect(jsonPath("$.appointments[0].allowedActions.markAttended").value(false))
                .andExpect(jsonPath("$.appointments[0].allowedActions.markNoShow").value(false))
                .andExpect(jsonPath("$.appointments[0].allowedActions.cancel").value(true))
                .andExpect(jsonPath("$.appointments[0].allowedActions.move").value(true))
                // a guest's: the profile's names and phone
                .andExpect(jsonPath("$.appointments[1].patient.firstName").value("Test"))
                .andExpect(jsonPath("$.appointments[1].patient.familyName").value("Guest"))
                .andExpect(jsonPath("$.appointments[1].patient.phone").isNotEmpty())
                .andExpect(jsonPath("$.appointments[1].patient.origin").value("GUEST"))
                // a video appointment shows the email (FR-AGD-07)
                .andExpect(jsonPath("$.appointments[2].offering.id").value(vid))
                .andExpect(jsonPath("$.appointments[2].patient.email").value(accounts.emailOf(w.patient())));
        // with includeCancelled, the cancelled one too, with its block
        as(w.doctor().accountId(), AGENDA + "?from=2027-01-04&to=2027-01-10&includeCancelled=true")
                .andExpect(jsonPath("$.appointments[*].id", contains((int) w.cabinet(), (int) w.guest(),
                        (int) w.cancelled(), (int) w.video())))
                .andExpect(jsonPath("$.appointments[2].status").value("CANCELLED_BY_PATIENT"))
                .andExpect(jsonPath("$.appointments[2].cancellation.by").value("PATIENT"))
                .andExpect(jsonPath("$.appointments[2].allowedActions.cancel").value(false));
        // one day: Tuesday only
        as(w.doctor().accountId(), AGENDA + "?from=2027-01-05&to=2027-01-05")
                .andExpect(jsonPath("$.windows[*].date", contains("2027-01-05")))
                .andExpect(jsonPath("$.appointments[*].id", contains((int) w.cabinet(), (int) w.guest())));
        // once started, attended and no-show are open and move isn't
        clock.fixAt(Instant.parse("2027-01-05T08:05:00Z"));
        as(w.doctor().accountId(), AGENDA + "?from=2027-01-05&to=2027-01-05")
                .andExpect(jsonPath("$.appointments[0].allowedActions.markAttended").value(true))
                .andExpect(jsonPath("$.appointments[0].allowedActions.markNoShow").value(true))
                .andExpect(jsonPath("$.appointments[0].allowedActions.move").value(false));
    }

    @Test
    void t4115_aDayOff_isListed_andItsDatesHaveNoWindow() throws Exception {
        Week w = week();
        long dayOff = jdbc.queryForObject("insert into practitioner.day_off (doctor_id, from_date, to_date) values"
                + " (?, date '2027-01-12', date '2027-01-12') returning id", Long.class, w.doctor().doctorId());
        as(w.doctor().accountId(), AGENDA + "?from=2027-01-11&to=2027-01-17")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.daysOff[*].id", contains((int) dayOff)))
                .andExpect(jsonPath("$.daysOff[0].from").value("2027-01-12"))
                .andExpect(jsonPath("$.daysOff[0].to").value("2027-01-12"))
                .andExpect(jsonPath("$.windows[*].date", contains("2027-01-13")))
                .andExpect(jsonPath("$.windows[0].offeringType").value("VIDEO"));
    }

    @Test
    void t4115_sevenDaysAtMost_andTheParameters_400() throws Exception {
        Week w = week();
        long doctor = w.doctor().accountId();
        as(doctor, AGENDA + "?from=2027-01-04&to=2027-01-10").andExpect(status().isOk());
        as(doctor, AGENDA + "?from=2027-01-04&to=2027-01-11")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field=='to')].code").value("OUT_OF_RANGE"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field=='to')].params.max").value("2027-01-10"));
        as(doctor, AGENDA + "?from=2027-01-04&to=2027-01-03")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[?(@.field=='to')].code").value("OUT_OF_RANGE"));
        as(doctor, AGENDA + "?to=2027-01-10")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[?(@.field=='from')].code").value("REQUIRED"));
        as(doctor, AGENDA + "?from=2027-13-01&to=2027-01-10")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[?(@.field=='from')].code").value("INVALID_FORMAT"));
    }

    @Test
    void t4115_whoMayRead_aDoctorWithAPractice_whoseAccountIsActive() throws Exception {
        Week w = week();
        String week = AGENDA + "?from=2027-01-04&to=2027-01-10";
        mvc.perform(get(week))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("NOT_AUTHENTICATED"));
        as(w.patient(), week)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        // a doctor account with no practice yet
        as(accounts.create("DOCTOR"), week)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        // a suspended doctor's access token is still valid for minutes: 403 ACCOUNT_SUSPENDED (log 4.6)
        Cookie[] session = accounts.session(w.doctor().accountId());
        accounts.suspend(w.doctor().accountId());
        as(session, week)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCOUNT_SUSPENDED"));
    }

    @Test
    void t4116_oneAppointment_exactlyTheAgendasFields() throws Exception {
        Week w = week();
        as(w.doctor().accountId(), "/api/v1/practice/appointments/" + w.video())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(w.video()))
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.startAt").value("2027-01-06T08:00:00Z"))
                .andExpect(jsonPath("$.endAt").value("2027-01-06T08:20:00Z"))
                .andExpect(jsonPath("$.offering.type").value("VIDEO"))
                .andExpect(jsonPath("$.patient.familyName").value("Patient"))
                .andExpect(jsonPath("$.patient.email").value(accounts.emailOf(w.patient())))
                .andExpect(jsonPath("$.patient.origin").value("ACCOUNT"))
                .andExpect(jsonPath("$.allowedActions.cancel").value(true))
                .andExpect(jsonPath("$.attendanceConfirmedAt").isEmpty())
                // no account data beyond FR-AGD-07's fields (log 4.3)
                .andExpect(jsonPath("$.patient.accountId").doesNotExist())
                .andExpect(jsonPath("$.allowedActions.reschedule").doesNotExist());
        as(w.doctor().accountId(), "/api/v1/practice/appointments/" + w.cancelled())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cancellation.by").value("PATIENT"))
                .andExpect(jsonPath("$.cancellation.reasonKind").value("NONE"));
    }

    @Test
    void t5003_aDoctorReadsAnotherDoctorsAppointment_404_likeOneThatDoesntExist() throws Exception {
        Week w = week();
        as(w.doctor().accountId(), "/api/v1/practice/appointments/" + w.othersAppointment())
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        as(w.doctor().accountId(), "/api/v1/practice/appointments/999999999")
                .andExpect(status().isNotFound());
        as(w.patient(), "/api/v1/practice/appointments/" + w.cabinet())
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        as(w.doctor().accountId(), "/api/v1/practice/appointments/0")
                .andExpect(status().isBadRequest());
    }
}

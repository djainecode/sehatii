package com.sehatii.scheduling.internal.web;

import static com.sehatii.scheduling.internal.web.PatientRescheduleApiTests.NOW;
import static com.sehatii.scheduling.internal.web.PatientRescheduleApiTests.TUESDAY_10;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sehatii.PracticeFixtures;
import com.sehatii.WebTestBase;
import com.sehatii.identity.GuestSessions;
import com.sehatii.identity.internal.security.SessionCookies;
import com.sehatii.search.internal.readmodel.SearchReadModel;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.time.Instant;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * T-4106 to T-4109, the reschedule slot lists (contract 1.1; S9-26 B; S4-13; slice 8 guide, section 2):
 * <ul>
 *   <li>EP-106 {@code GET /api/v1/patient/appointments/{appointmentId}/reschedule-slots} and EP-107
 *       {@code .../reschedule-availability}, for the patient's own appointment (OWN-01);</li>
 *   <li>EP-108 and EP-109, the same under the guest session (OWN-02).</li>
 * </ul>
 * The same doctor, offering and consultation type as the appointment, through EP-102's steps (grid, horizon, lead
 * time), with the appointment's own occupancy ignored and its current start left out. Another's appointment is 404;
 * a missing date, an id of 0 or a range over 42 days is 400; no session is 401 (GUEST_SESSION_EXPIRED for a guest); a
 * doctor is 403.
 *
 * <p>The fixture doctor has a 40-minute type on a 20-minute grid and a 09:00 to 12:00 window on Tuesdays (Algiers),
 * the appointment runs 10:00 to 10:40 on Tuesday 5 January 2027, and a guest's 20 minutes from 11:20 occupy the rest:
 * EP-102 offers 09:00, 09:20 and 10:40; the reschedule list adds 09:40 and 10:20, which only the appointment itself
 * occupies, and leaves its own 10:00 out. The clock is fixed on Monday 4 January at 09:00.
 */
class RescheduleSlotsApiTests extends WebTestBase {

    private static final String TUESDAY = "2027-01-05";

    @Autowired
    SearchReadModel readModel;

    @Autowired
    GuestSessions guestSessions;

    private PracticeFixtures fixtures;
    private PracticeFixtures.Doctor doctor;
    private long offering;
    private long type;

    @BeforeEach
    void fixtures() {
        fixtures = new PracticeFixtures(jdbc, accounts, readModel);
        clock.fixAt(NOW);
        doctor = fixtures.doctor("Slotmove", "UROLOGY").inPerson("CABINET", "2501").windowDays(2)
                .type("Long visit", 40, null, null).create();
        offering = doctor.offeringIds().getFirst();
        type = doctor.typeIds().getFirst();
        fixtures.occupy(doctor, offering, TUESDAY_10.plus(Duration.ofMinutes(80)), 20);
    }

    @AfterEach
    void deleteTheDoctors() {
        fixtures.deleteCreated();
    }

    /** The appointment written with the doctor's type (the fixtures write none). */
    private long typed(long appointment) {
        jdbc.update("update scheduling.appointment set consultation_type_id = ?, consultation_type_name ="
                + " 'Long visit' where id = ?", type, appointment);
        return appointment;
    }

    private long patientAppointment(long patient) {
        return typed(fixtures.appointmentFor(doctor, offering, "CABINET", patient, TUESDAY_10, 40, "CONFIRMED"));
    }

    private long guestAppointment() {
        return typed(fixtures.guestAppointment(doctor, offering, TUESDAY_10, 40, null, "fr"));
    }

    private Cookie guestSession(long appointment) {
        return new Cookie(SessionCookies.GUEST,
                guestSessions.issue(Set.of(appointment), NOW.plus(Duration.ofMinutes(30))).token());
    }

    private static String slots(String who, long appointment, String query) {
        return "/api/v1/" + who + "/appointments/" + appointment + "/reschedule-slots" + query;
    }

    private static String availability(String who, long appointment, String query) {
        return "/api/v1/" + who + "/appointments/" + appointment + "/reschedule-availability" + query;
    }

    @Test
    void t4106_theStartsForTheAppointment_itsOwnOccupancyIgnored_itsCurrentStartLeftOut() throws Exception {
        long patient = fixtures.patient();
        long a = patientAppointment(patient);
        // EP-102 for the same doctor, offering, type and date: the appointment occupies 09:40, 10:00 and 10:20
        mvc.perform(get("/api/v1/doctors/" + doctor.slug() + "/slots?offeringId=" + offering + "&date=" + TUESDAY
                        + "&consultationTypeId=" + type))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].startAt", contains("2027-01-05T08:00:00Z", "2027-01-05T08:20:00Z",
                        "2027-01-05T09:40:00Z")));
        mvc.perform(get(slots("patient", a, "?date=" + TUESDAY)).cookie(accounts.session(patient)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.offeringId").value(offering))
                .andExpect(jsonPath("$.consultationTypeId").value(type))
                .andExpect(jsonPath("$.date").value(TUESDAY))
                .andExpect(jsonPath("$.durationMinutes").value(40))
                .andExpect(jsonPath("$.horizonEndDate").value("2027-01-24"))
                .andExpect(jsonPath("$.items[*].startAt", contains("2027-01-05T08:00:00Z", "2027-01-05T08:20:00Z",
                        "2027-01-05T08:40:00Z", "2027-01-05T09:20:00Z", "2027-01-05T09:40:00Z")))
                .andExpect(jsonPath("$.items[3].endAt").value("2027-01-05T10:00:00Z"));
        // a date with no window, and a date past the horizon: no start
        mvc.perform(get(slots("patient", a, "?date=2027-01-06")).cookie(accounts.session(patient)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty());
        mvc.perform(get(slots("patient", a, "?date=2027-02-02")).cookie(accounts.session(patient)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty());
    }

    @Test
    void t4106_anotherPatientsAppointment_404_theParameters_400_andWhoMayList() throws Exception {
        long patient = fixtures.patient();
        long a = patientAppointment(patient);
        long guest = fixtures.guestAppointment(doctor, offering, Instant.parse("2027-01-12T09:00:00Z"), 20, null, "fr");
        mvc.perform(get(slots("patient", a, "?date=" + TUESDAY)).cookie(accounts.session(fixtures.patient())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mvc.perform(get(slots("patient", guest, "?date=" + TUESDAY)).cookie(accounts.session(patient)))
                .andExpect(status().isNotFound());
        mvc.perform(get(slots("patient", 999_999_999L, "?date=" + TUESDAY)).cookie(accounts.session(patient)))
                .andExpect(status().isNotFound());
        mvc.perform(get(slots("patient", a, "")).cookie(accounts.session(patient)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("date"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("REQUIRED"));
        mvc.perform(get(slots("patient", 0, "?date=" + TUESDAY)).cookie(accounts.session(patient)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mvc.perform(get(slots("patient", a, "?date=" + TUESDAY)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("NOT_AUTHENTICATED"));
        mvc.perform(get(slots("patient", a, "?date=" + TUESDAY)).cookie(accounts.session(doctor.accountId())))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void t4107_theCountsPerDate_asEp106_andTheRangesLimit() throws Exception {
        long patient = fixtures.patient();
        long a = patientAppointment(patient);
        mvc.perform(get(availability("patient", a, "?from=2027-01-04&to=2027-01-06")).cookie(accounts.session(patient)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.offeringId").value(offering))
                .andExpect(jsonPath("$.consultationTypeId").value(type))
                .andExpect(jsonPath("$.horizonEndDate").value("2027-01-24"))
                .andExpect(jsonPath("$.days[*].date", contains("2027-01-04", "2027-01-05", "2027-01-06")))
                .andExpect(jsonPath("$.days[*].count", contains(0, 5, 0)));
        mvc.perform(get(availability("patient", a, "?from=2027-01-04&to=2027-02-16")).cookie(accounts.session(patient)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("to"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("OUT_OF_RANGE"));
        mvc.perform(get(availability("patient", a, "?from=2027-01-04&to=2027-01-06"))
                        .cookie(accounts.session(fixtures.patient())))
                .andExpect(status().isNotFound());
        mvc.perform(get(availability("patient", a, "?from=2027-01-04&to=2027-01-06")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void t4108_underTheGuestSession_asEp106_401WithoutIt_404ForAnother() throws Exception {
        long g = guestAppointment();
        mvc.perform(get(slots("guest", g, "?date=" + TUESDAY)).cookie(guestSession(g)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.durationMinutes").value(40))
                .andExpect(jsonPath("$.items[*].startAt", contains("2027-01-05T08:00:00Z", "2027-01-05T08:20:00Z",
                        "2027-01-05T08:40:00Z", "2027-01-05T09:20:00Z", "2027-01-05T09:40:00Z")));
        mvc.perform(get(slots("guest", g, "?date=" + TUESDAY)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("GUEST_SESSION_EXPIRED"));
        long patient = fixtures.patient();
        mvc.perform(get(slots("guest", g, "?date=" + TUESDAY)).cookie(accounts.session(patient)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("GUEST_SESSION_EXPIRED"));
        long other = fixtures.guestAppointment(doctor, offering, Instant.parse("2027-01-12T09:00:00Z"), 20, null, "fr");
        mvc.perform(get(slots("guest", g, "?date=" + TUESDAY)).cookie(guestSession(other)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mvc.perform(get(slots("guest", g, "")).cookie(guestSession(g)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void t4109_underTheGuestSession_asEp107_401WithoutIt_404ForAnother() throws Exception {
        long g = guestAppointment();
        mvc.perform(get(availability("guest", g, "?from=2027-01-04&to=2027-01-06")).cookie(guestSession(g)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.days[*].count", contains(0, 5, 0)));
        mvc.perform(get(availability("guest", g, "?from=2027-01-04&to=2027-01-06")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("GUEST_SESSION_EXPIRED"));
        long other = fixtures.guestAppointment(doctor, offering, Instant.parse("2027-01-12T09:00:00Z"), 20, null, "fr");
        mvc.perform(get(availability("guest", g, "?from=2027-01-04&to=2027-01-06")).cookie(guestSession(other)))
                .andExpect(status().isNotFound());
        mvc.perform(get(availability("guest", g, "?from=2027-01-04&to=2027-02-16")).cookie(guestSession(g)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].code").value("OUT_OF_RANGE"));
    }
}

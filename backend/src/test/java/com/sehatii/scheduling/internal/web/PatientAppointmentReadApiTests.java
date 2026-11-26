package com.sehatii.scheduling.internal.web;

import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sehatii.PracticeFixtures;
import com.sehatii.WebTestBase;
import com.sehatii.search.internal.readmodel.SearchReadModel;
import java.time.Instant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.ResultActions;

/**
 * T-4112 and T-4113, EP-112 {@code GET /api/v1/patient/appointments} and EP-113 {@code GET
 * /api/v1/patient/appointments/{id}} (contract 1.1; slice 7 guide, section 3), with T-5001 (a patient reads another
 * patient's appointment: 404). The upcoming list: not terminal with the end still ahead, soonest first, a no-show
 * until its end passes (FR-CAN-07), pages from 1 with the totals, and no actions (S4-17). The detail: every status, no
 * expiry, the actions and the cancellation block (S4-11, S4-12).
 *
 * <p>The clock is fixed on Monday 4 January 2027 at 09:00 in Algiers (08:00 UTC). The appointments are written
 * straight into the table, each on its own doctor or time, so the exclusion constraint never meets two.
 */
class PatientAppointmentReadApiTests extends WebTestBase {

    static final Instant NOW = Instant.parse("2027-01-04T08:00:00Z");
    static final String LIST = "/api/v1/patient/appointments";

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

    private ResultActions read(long patient, String path) throws Exception {
        return mvc.perform(get(path).cookie(accounts.session(patient)).header(HttpHeaders.ACCEPT_LANGUAGE, "fr"));
    }

    /** The upcoming list's appointments for one patient, and one of another patient's. */
    private record Upcoming(long patient, long other, long noShow, long video, long cabinet, long home, long past,
            long cancelled, long othersAppointment, PracticeFixtures.Doctor cabinetDoctor) {
    }

    private Upcoming upcoming() {
        PracticeFixtures.Doctor cab = fixtures.doctor("Listed", "UROLOGY").inPerson("CABINET", "2501").windowDays(2)
                .create();
        PracticeFixtures.Doctor vid = fixtures.doctor("Video", "UROLOGY").video().create();
        PracticeFixtures.Doctor home = fixtures.doctor("Home", "UROLOGY").home("25").windowDays(2).create();
        long patient = fixtures.patient();
        long other = fixtures.patient();
        long c = cab.offeringIds().getFirst();
        // a no-show marked before its end (07:50 to 08:10 UTC, now 08:00): still upcoming until 08:10
        long noShow = fixtures.appointmentFor(cab, c, "CABINET", patient, Instant.parse("2027-01-04T07:50:00Z"), 20,
                "NO_SHOW");
        long video = fixtures.appointmentFor(vid, vid.offeringIds().getFirst(), "VIDEO", patient,
                Instant.parse("2027-01-05T08:00:00Z"), 20, "CONFIRMED");
        long cabinet = fixtures.appointmentFor(cab, c, "CABINET", patient, Instant.parse("2027-01-05T09:00:00Z"), 20,
                "CONFIRMED");
        long homeVisit = fixtures.appointmentFor(home, home.offeringIds().getFirst(), "HOME", patient,
                Instant.parse("2027-01-06T09:00:00Z"), 20, "CONFIRMED");
        // not upcoming: ended yesterday, or cancelled (terminal)
        long past = fixtures.appointmentFor(cab, c, "CABINET", patient, Instant.parse("2027-01-03T09:00:00Z"), 20,
                "COMPLETED");
        long cancelled = fixtures.appointmentFor(cab, c, "CABINET", patient, Instant.parse("2027-01-05T10:00:00Z"),
                20, "CANCELLED_BY_DOCTOR");
        long othersAppointment = fixtures.appointmentFor(cab, c, "CABINET", other,
                Instant.parse("2027-01-05T10:20:00Z"), 20, "CONFIRMED");
        return new Upcoming(patient, other, noShow, video, cabinet, homeVisit, past, cancelled, othersAppointment,
                cab);
    }

    @Test
    void t4112_theUpcomingList_soonestFirst_withoutTheEndedOrTheTerminal_andWithoutActions() throws Exception {
        Upcoming u = upcoming();
        read(u.patient(), LIST)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].id", contains((int) u.noShow(), (int) u.video(), (int) u.cabinet(),
                        (int) u.home())))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(10))
                .andExpect(jsonPath("$.totalItems").value(4))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.items[0].status").value("NO_SHOW"))
                .andExpect(jsonPath("$.items[2].status").value("CONFIRMED"))
                .andExpect(jsonPath("$.items[2].startAt").value("2027-01-05T09:00:00Z"))
                .andExpect(jsonPath("$.items[2].endAt").value("2027-01-05T09:20:00Z"))
                .andExpect(jsonPath("$.items[2].doctor.slug").value(u.cabinetDoctor().slug()))
                .andExpect(jsonPath("$.items[2].doctor.familyName").value("Listed"))
                .andExpect(jsonPath("$.items[2].offering.type").value("CABINET"))
                .andExpect(jsonPath("$.items[2].offering.locationLine.kind").value("COMMUNE"))
                .andExpect(jsonPath("$.items[2].offering.locationLine.label").isNotEmpty())
                .andExpect(jsonPath("$.items[1].offering.locationLine.kind").value("VIDEO"))
                .andExpect(jsonPath("$.items[1].offering.locationLine.label").isEmpty())
                .andExpect(jsonPath("$.items[3].offering.locationLine.kind").value("HOME_AREA"))
                .andExpect(jsonPath("$.items[3].offering.locationLine.label").isNotEmpty())
                .andExpect(jsonPath("$.items[2].attendanceConfirmedAt").isEmpty())
                // PAT-02 carries no actions (S4-17)
                .andExpect(jsonPath("$.items[2].allowedActions").doesNotExist());
        // the other patient sees only their own
        read(u.other(), LIST)
                .andExpect(jsonPath("$.items[*].id", contains((int) u.othersAppointment())))
                .andExpect(jsonPath("$.totalItems").value(1));
        // once the no-show's end has passed, it's gone (FR-CAN-07)
        clock.fixAt(Instant.parse("2027-01-04T08:10:00Z"));
        read(u.patient(), LIST)
                .andExpect(jsonPath("$.items[*].id", contains((int) u.video(), (int) u.cabinet(), (int) u.home())))
                .andExpect(jsonPath("$.totalItems").value(3));
    }

    @Test
    void t4112_pagesFromOne_withTheTotals_andAPagePastTheEndEmpty() throws Exception {
        Upcoming u = upcoming();
        read(u.patient(), LIST + "?size=2")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].id", contains((int) u.noShow(), (int) u.video())))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.totalItems").value(4))
                .andExpect(jsonPath("$.totalPages").value(2));
        read(u.patient(), LIST + "?page=2&size=2")
                .andExpect(jsonPath("$.items[*].id", contains((int) u.cabinet(), (int) u.home())))
                .andExpect(jsonPath("$.page").value(2));
        read(u.patient(), LIST + "?page=3&size=2")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty())
                .andExpect(jsonPath("$.totalItems").value(4))
                .andExpect(jsonPath("$.totalPages").value(2));
        // a patient with nothing upcoming
        read(fixtures.patient(), LIST)
                .andExpect(jsonPath("$.items").isEmpty())
                .andExpect(jsonPath("$.totalItems").value(0))
                .andExpect(jsonPath("$.totalPages").value(0));
    }

    @Test
    void t4112_theParameters_400_andWhoMayRead() throws Exception {
        long patient = fixtures.patient();
        read(patient, LIST + "?page=0&size=51")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field=='page')].code").value("OUT_OF_RANGE"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field=='size')].code").value("OUT_OF_RANGE"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field=='size')].params.max").value(50));
        read(patient, LIST + "?size=ten")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[?(@.field=='size')].code").value("INVALID_FORMAT"));
        mvc.perform(get(LIST))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("NOT_AUTHENTICATED"));
        for (String role : new String[] { "DOCTOR", "ADMIN" }) {
            mvc.perform(get(LIST).cookie(accounts.session(accounts.create(role))))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        }
    }

    @Test
    void t4113_oneAppointment_inEveryStatus_withItsActionsAndItsCancellation() throws Exception {
        Upcoming u = upcoming();
        read(u.patient(), LIST + "/" + u.cabinet())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(u.cabinet()))
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.doctor.slug").value(u.cabinetDoctor().slug()))
                .andExpect(jsonPath("$.doctor.specialtyLabel").isNotEmpty())
                .andExpect(jsonPath("$.offering.type").value("CABINET"))
                .andExpect(jsonPath("$.offering.address.commune.code").value("2501"))
                .andExpect(jsonPath("$.allowedActions.cancel").value(true))
                .andExpect(jsonPath("$.allowedActions.reschedule").value(true))
                .andExpect(jsonPath("$.blockedReasons.cancel").isEmpty())
                .andExpect(jsonPath("$.lateIfCancelledNow").value(false))
                .andExpect(jsonPath("$.cancellationWindowHours").value(6))
                .andExpect(jsonPath("$.modificationPolicy").value("FREE"))
                .andExpect(jsonPath("$.cancellation").isEmpty());
        // the home visit carries the patient's address and no offering address
        read(u.patient(), LIST + "/" + u.home())
                .andExpect(jsonPath("$.offering.type").value("HOME"))
                .andExpect(jsonPath("$.offering.address").isEmpty())
                .andExpect(jsonPath("$.patientAddress").value("12 Rue des Lilas"));
        // a past one, with no expiry: terminal, every action blocked
        read(u.patient(), LIST + "/" + u.past())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.allowedActions.cancel").value(false))
                .andExpect(jsonPath("$.blockedReasons.cancel").value("TERMINAL"));
        // a cancelled one: the doctor's written reason is shown (BR-38)
        read(u.patient(), LIST + "/" + u.cancelled())
                .andExpect(jsonPath("$.status").value("CANCELLED_BY_DOCTOR"))
                .andExpect(jsonPath("$.cancellation.by").value("DOCTOR"))
                .andExpect(jsonPath("$.cancellation.reasonKind").value("WRITTEN"))
                .andExpect(jsonPath("$.cancellation.reason").value("The cabinet is closed that day"))
                .andExpect(jsonPath("$.cancellation.late").value(false))
                .andExpect(jsonPath("$.cancellation.movedTo").isEmpty());
    }

    @Test
    void t5001_aPatientReadsAnotherPatientsAppointment_404_likeOneThatDoesntExist() throws Exception {
        Upcoming u = upcoming();
        read(u.patient(), LIST + "/" + u.othersAppointment())
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        read(u.patient(), LIST + "/999999999")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        // a guest's appointment has no account at all
        long guest = fixtures.occupy(u.cabinetDoctor(), u.cabinetDoctor().offeringIds().getFirst(),
                Instant.parse("2027-01-05T11:00:00Z"), 20);
        read(u.patient(), LIST + "/" + guest).andExpect(status().isNotFound());
        read(u.patient(), LIST + "/0")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mvc.perform(get(LIST + "/" + u.cabinet()).cookie(accounts.session(u.cabinetDoctor().accountId())))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mvc.perform(get(LIST + "/" + u.cabinet()))
                .andExpect(status().isUnauthorized());
    }
}

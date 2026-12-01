package com.sehatii.scheduling.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sehatii.PracticeFixtures;
import com.sehatii.WebTestBase;
import com.sehatii.WebTestSupport;
import com.sehatii.scheduling.AppointmentBooked;
import com.sehatii.search.internal.readmodel.SearchReadModel;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/**
 * T-4110, EP-110 {@code POST /api/v1/patient/appointments} (contract 1.1; slice 7 guide 0.2, section 1): the success
 * and the retry (CV-12), and every refusal the contract lists for a patient: 400 for the fields, 401, 403 for the role,
 * the CSRF token and a suspended account, and 409 for a doctor who can't be booked, a start off the grid, inside the
 * lead time, taken, or a key that belongs to another booking. With T-6011, the lead time's boundary at 60 minutes on a
 * set clock (BR-14). MINIMUM_LEVEL_NOT_MET can't happen to a patient with an account in v1 (FR-BKG-08): T-2113 shows a
 * REGISTERED doctor accepting one.
 *
 * <p>The clock is fixed on a Monday; the fixture doctors work Tuesdays, 09:00 to 12:00 in Algiers (08:00 to 11:00 UTC),
 * on 20-minute slots.
 */
class PatientBookingApiTests extends WebTestBase {

    static final Instant NOW = Instant.parse("2027-01-04T08:00:00Z");      // Monday 09:00 in Algiers
    static final Instant TUESDAY_10 = Instant.parse("2027-01-05T09:00:00Z");

    @Autowired
    SearchReadModel readModel;

    @Autowired
    WebTestSupport.AppointmentBookedProbe booked;

    private PracticeFixtures fixtures;

    @BeforeEach
    void fixtures() {
        fixtures = new PracticeFixtures(jdbc, accounts, readModel);
        booked.reset();
        clock.fixAt(NOW);
    }

    @AfterEach
    void deleteTheDoctors() {
        fixtures.deleteCreated();
        booked.reset();
    }

    static String body(Long offeringId, Long typeId, Instant start, String address, UUID key) {
        return "{\"offeringId\":" + offeringId + ",\"consultationTypeId\":" + typeId + ",\"startAt\":"
                + (start == null ? "null" : "\"" + start + "\"") + ",\"patientAddress\":"
                + (address == null ? "null" : "\"" + address + "\"") + ",\"idempotencyKey\":"
                + (key == null ? "null" : "\"" + key + "\"") + "}";
    }

    private ResultActions book(Cookie[] cookies, String json) throws Exception {
        return mvc.perform(post("/api/v1/patient/appointments").cookie(cookies)
                .header(WebTestSupport.CSRF_HEADER, WebTestSupport.CSRF_VALUE).contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private ResultActions book(long patient, String json) throws Exception {
        return book(accounts.sessionWithCsrf(patient), json);
    }

    private PracticeFixtures.Doctor typedDoctor() {
        return fixtures.doctor("Booking", "UROLOGY").inPerson("CABINET", "2501").windowDays(2)
                .type("First visit", 30, 2500, null).pricesShown(null).allowedSms().create();
    }

    private PracticeFixtures.Doctor plainDoctor() {
        return fixtures.doctor("Plain", "UROLOGY").inPerson("CABINET", "2501").windowDays(2).create();
    }

    @Test
    void t4110_aPatientBooks_201_theAppointmentAsTheyWillSeeIt_andTheChannelsWithoutSms() throws Exception {
        PracticeFixtures.Doctor d = typedDoctor();
        long patient = fixtures.patient();
        fixtures.verifyEmail(patient);
        book(patient, body(d.offeringIds().getFirst(), d.typeIds().getFirst(), TUESDAY_10, null, UUID.randomUUID()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.appointment.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.appointment.startAt").value("2027-01-05T09:00:00Z"))
                .andExpect(jsonPath("$.appointment.endAt").value("2027-01-05T09:30:00Z"))
                .andExpect(jsonPath("$.appointment.doctor.slug").value(d.slug()))
                .andExpect(jsonPath("$.appointment.doctor.familyName").value("Booking"))
                .andExpect(jsonPath("$.appointment.doctor.specialtyLabel").isNotEmpty())
                .andExpect(jsonPath("$.appointment.doctor.photoUrl").isEmpty())
                .andExpect(jsonPath("$.appointment.offering.id").value(d.offeringIds().getFirst()))
                .andExpect(jsonPath("$.appointment.offering.type").value("CABINET"))
                .andExpect(jsonPath("$.appointment.offering.address.line").value("1 Rue des Tests Booking"))
                .andExpect(jsonPath("$.appointment.offering.address.commune.code").value("2501"))
                .andExpect(jsonPath("$.appointment.offering.address.point.lat").value(36.365))
                .andExpect(jsonPath("$.appointment.consultationType.name").value("First visit"))
                .andExpect(jsonPath("$.appointment.consultationType.durationMinutes").value(30))
                .andExpect(jsonPath("$.appointment.consultationType.price").value(2500))
                .andExpect(jsonPath("$.appointment.patientAddress").isEmpty())
                .andExpect(jsonPath("$.appointment.attendanceConfirmedAt").isEmpty())
                .andExpect(jsonPath("$.appointment.allowedActions.cancel").value(true))
                .andExpect(jsonPath("$.appointment.allowedActions.reschedule").value(true))
                .andExpect(jsonPath("$.appointment.allowedActions.confirmAttendance").value(true))
                .andExpect(jsonPath("$.appointment.blockedReasons.cancel").isEmpty())
                .andExpect(jsonPath("$.appointment.lateIfCancelledNow").value(false))
                .andExpect(jsonPath("$.appointment.cancellationWindowHours").value(6))
                .andExpect(jsonPath("$.appointment.modificationPolicy").value("FREE"))
                .andExpect(jsonPath("$.appointment.cancellation").isEmpty())
                .andExpect(jsonPath("$.appointment.createdAt").value("2027-01-04T08:00:00Z"))
                // the doctor allows SMS and the patient's choice is on, but appointment SMS is off (S9-32 B)
                .andExpect(jsonPath("$.channelsUsed", contains("IN_APP", "EMAIL")));
        assertThat(booked.received()).singleElement().satisfies(e -> {
            assertThat(e.doctorId()).isEqualTo(d.doctorId());
            assertThat(e.channel()).isEqualTo(AppointmentBooked.ONLINE);
            assertThat(e.replacesAppointmentId()).isNull();
        });

        // a patient who turned email off gets in-app only
        long quiet = fixtures.patient();
        fixtures.verifyEmail(quiet);
        jdbc.update("insert into identity.channel_preference (account_id, email_enabled, sms_enabled) values (?, false,"
                + " true)", quiet);
        book(quiet, body(d.offeringIds().getFirst(), d.typeIds().getFirst(), TUESDAY_10.plusSeconds(3600), null,
                UUID.randomUUID()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.channelsUsed", contains("IN_APP")));

        // slice 9's D1: a patient whose email isn't verified gets in-app only, since notification sends an unverified
        // email nothing but the verification email (log 4.7; notification catalog 1.1, section 1)
        long unverified = fixtures.patient();
        book(unverified, body(d.offeringIds().getFirst(), d.typeIds().getFirst(), TUESDAY_10.minusSeconds(3600), null,
                UUID.randomUUID()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.channelsUsed", contains("IN_APP")));
    }

    @Test
    void t4110_aRetryWithTheSameKey_200_theSameAppointment_andAnyOtherUseOfTheKey_409() throws Exception {
        PracticeFixtures.Doctor d = plainDoctor();
        long patient = fixtures.patient();
        UUID key = UUID.randomUUID();
        String json = body(d.offeringIds().getFirst(), null, TUESDAY_10, null, key);
        String first = book(patient, json).andExpect(status().isCreated()).andReturn().getResponse()
                .getContentAsString();
        long id = Long.parseLong(first.replaceAll("(?s).*?\"appointment\":\\{\"id\":(\\d+).*", "$1"));
        book(patient, json)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.appointment.id").value(id))
                .andExpect(jsonPath("$.appointment.consultationType").isEmpty())
                .andExpect(jsonPath("$.appointment.endAt").value("2027-01-05T09:20:00Z"));
        assertThat(booked.received()).hasSize(1);
        assertThat(jdbc.queryForObject("select count(*) from scheduling.appointment where doctor_id = ?",
                Integer.class, d.doctorId())).isEqualTo(1);

        book(patient, body(d.offeringIds().getFirst(), null, TUESDAY_10.plusSeconds(1200), null, key))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
        book(fixtures.patient(), json)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
    }

    @Test
    void t4110_theFields_400_everyProblemAtOnce() throws Exception {
        PracticeFixtures.Doctor typed = typedDoctor();
        PracticeFixtures.Doctor other = fixtures.doctor("Other", "UROLOGY").inPerson("CABINET", "2501").windowDays(2)
                .type("Other visit", 20, null, null).create();
        PracticeFixtures.Doctor home = fixtures.doctor("Home", "UROLOGY").home("25").windowDays(2).create();
        long patient = fixtures.patient();
        long cabinet = typed.offeringIds().getFirst();

        book(patient, body(null, null, null, null, null))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field=='offeringId')].code").value("REQUIRED"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field=='startAt')].code").value("REQUIRED"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field=='idempotencyKey')].code").value("REQUIRED"));
        // the doctor has types: one is required, and it must be theirs; no address for a cabinet
        book(patient, body(cabinet, null, TUESDAY_10, "12 Rue X", UUID.randomUUID()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[?(@.field=='consultationTypeId')].code").value("REQUIRED"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field=='patientAddress')].code").value("NOT_ALLOWED"));
        book(patient, body(cabinet, other.typeIds().getFirst(), TUESDAY_10, null, UUID.randomUUID()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[?(@.field=='consultationTypeId')].code").value("NOT_ALLOWED"));
        // a home visit needs the address; with it, it's booked and carries it
        book(patient, body(home.offeringIds().getFirst(), null, TUESDAY_10, null, UUID.randomUUID()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[?(@.field=='patientAddress')].code").value("REQUIRED"));
        book(patient, body(home.offeringIds().getFirst(), null, TUESDAY_10, "12 Rue des Lilas", UUID.randomUUID()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.appointment.offering.type").value("HOME"))
                .andExpect(jsonPath("$.appointment.offering.address").isEmpty())
                .andExpect(jsonPath("$.appointment.patientAddress").value("12 Rue des Lilas"));
        assertThat(jdbc.queryForObject("select count(*) from scheduling.appointment where doctor_id = ?",
                Integer.class, typed.doctorId())).isZero();
    }

    @Test
    void t4110_aStartThatIsNoSlot_409SlotNotAvailable_andATakenOne_409SlotTaken() throws Exception {
        PracticeFixtures.Doctor d = plainDoctor();
        long offering = d.offeringIds().getFirst();
        long patient = fixtures.patient();
        // off the grid, on a Wednesday (no window), past the 3-week horizon, on a day off
        for (Instant start : new Instant[] { TUESDAY_10.plusSeconds(300), Instant.parse("2027-01-06T09:00:00Z"),
                Instant.parse("2027-01-26T09:00:00Z"), Instant.parse("2027-01-12T09:00:00Z") }) {
            if (start.equals(Instant.parse("2027-01-12T09:00:00Z"))) {
                jdbc.update("insert into practitioner.day_off (doctor_id, from_date, to_date) values (?, date"
                        + " '2027-01-12', date '2027-01-12')", d.doctorId());
            }
            book(patient, body(offering, null, start, null, UUID.randomUUID()))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("SLOT_NOT_AVAILABLE"));
        }
        book(patient, body(offering, null, TUESDAY_10, null, UUID.randomUUID())).andExpect(status().isCreated());
        book(fixtures.patient(), body(offering, null, TUESDAY_10, null, UUID.randomUUID()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SLOT_TAKEN"));
        // an appointment already in the table (a guest's) occupies its cells too (scheduling note, step 4)
        fixtures.occupy(d, offering, TUESDAY_10.plusSeconds(3600), 20);
        book(fixtures.patient(), body(offering, null, TUESDAY_10.plusSeconds(3600), null, UUID.randomUUID()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SLOT_TAKEN"));
    }

    @Test
    void t6011_theLeadTimeBoundaryAt60Minutes_onASetClock() throws Exception {
        PracticeFixtures.Doctor d = plainDoctor();
        long offering = d.offeringIds().getFirst();
        // exactly 60 minutes before the start: allowed (BR-14: at least the lead time)
        clock.fixAt(TUESDAY_10.minusSeconds(3600));
        book(fixtures.patient(), body(offering, null, TUESDAY_10, null, UUID.randomUUID()))
                .andExpect(status().isCreated());
        // 59 minutes before the next slot: refused, with the lead time in the params
        Instant next = TUESDAY_10.plusSeconds(1200);
        clock.fixAt(next.minusSeconds(59 * 60));
        book(fixtures.patient(), body(offering, null, next, null, UUID.randomUUID()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LEAD_TIME_NOT_MET"))
                .andExpect(jsonPath("$.params.leadTimeMinutes").value(60));
    }

    @Test
    void t4110_aDoctorWhoCantBeBooked_409DoctorNotBookable_withItsReason() throws Exception {
        long patient = fixtures.patient();
        PracticeFixtures.Doctor unseen = fixtures.doctor("Unseen", "UROLOGY").inPerson("CABINET", "2501")
                .windowDays(2).noSnapshot().create();
        book(patient, body(unseen.offeringIds().getFirst(), null, TUESDAY_10, null, UUID.randomUUID()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DOCTOR_NOT_BOOKABLE"))
                .andExpect(jsonPath("$.params.reason").value("NOT_LIVE"));
        book(patient, body(999_999_999L, null, TUESDAY_10, null, UUID.randomUUID()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.params.reason").value("NOT_LIVE"));
        PracticeFixtures.Doctor closed = plainDoctor();
        jdbc.update("update practitioner.offering set active = false where doctor_id = ?", closed.doctorId());
        book(patient, body(closed.offeringIds().getFirst(), null, TUESDAY_10, null, UUID.randomUUID()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.params.reason").value("NOT_LIVE"));
        PracticeFixtures.Doctor phone = fixtures.doctor("Phone", "UROLOGY").inPerson("CABINET", "2501").windowDays(2)
                .phoneOnly("+21331000001").create();
        book(patient, body(phone.offeringIds().getFirst(), null, TUESDAY_10, null, UUID.randomUUID()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.params.reason").value("PHONE_ONLY"));
    }

    @Test
    void t4110_whoMayBook_aPatient_withTheCsrfToken_andAnActiveAccount() throws Exception {
        PracticeFixtures.Doctor d = plainDoctor();
        String json = body(d.offeringIds().getFirst(), null, TUESDAY_10, null, UUID.randomUUID());
        mvc.perform(post("/api/v1/patient/appointments").cookie(WebTestSupport.csrfCookie())
                .header(WebTestSupport.CSRF_HEADER, WebTestSupport.CSRF_VALUE).contentType(MediaType.APPLICATION_JSON)
                .content(json))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("NOT_AUTHENTICATED"));
        for (String role : new String[] { "DOCTOR", "ADMIN" }) {
            book(accounts.create(role), json)
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        }
        long patient = fixtures.patient();
        mvc.perform(post("/api/v1/patient/appointments").cookie(accounts.session(patient))
                .contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        // a suspended patient's access token is still valid for minutes: IF-01 refuses (log 4.6)
        Cookie[] session = accounts.sessionWithCsrf(patient);
        accounts.suspend(patient);
        book(session, json)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCOUNT_SUSPENDED"));
        assertThat(jdbc.queryForObject("select count(*) from scheduling.appointment where doctor_id = ?",
                Integer.class, d.doctorId())).isZero();
        assertThat(booked.received()).isEmpty();
    }
}

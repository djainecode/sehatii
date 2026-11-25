package com.sehatii.scheduling.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sehatii.PracticeFixtures;
import com.sehatii.WebTestBase;
import com.sehatii.WebTestSupport;
import com.sehatii.search.internal.readmodel.SearchReadModel;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * SQ-01 end to end over HTTP (slice 7 guide 0.2, section 1): T-2001 (two patients race for one slot: one 201, one 409
 * SLOT_TAKEN, one row), T-2113 (the snapshot's values, set directly: a suspended doctor is refused; a REGISTERED
 * minimum level admits a patient with an account) and T-2114 (the booking appends exactly one history row, with its
 * actor and time).
 */
class BookingEngineTests extends WebTestBase {

    static final Instant NOW = Instant.parse("2027-01-04T08:00:00Z");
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

    private MockHttpServletResponse book(long patient, long offering, Instant start) throws Exception {
        return mvc.perform(post("/api/v1/patient/appointments").cookie(accounts.sessionWithCsrf(patient))
                .header(WebTestSupport.CSRF_HEADER, WebTestSupport.CSRF_VALUE).contentType(MediaType.APPLICATION_JSON)
                .content(PatientBookingApiTests.body(offering, null, start, null, UUID.randomUUID())))
                .andReturn().getResponse();
    }

    @Test
    void t2001_twoPatientsRaceForOneSlot_oneIsBooked_theOtherGetsSlotTaken() throws Exception {
        PracticeFixtures.Doctor d = fixtures.doctor("Race", "UROLOGY").inPerson("CABINET", "2501").windowDays(2)
                .create();
        long offering = d.offeringIds().getFirst();
        long[] patients = { fixtures.patient(), fixtures.patient() };
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch go = new CountDownLatch(1);
        try {
            List<Future<MockHttpServletResponse>> answers = new ArrayList<>();
            for (long patient : patients) {
                answers.add(pool.submit(() -> {
                    go.await();
                    return book(patient, offering, TUESDAY_10);
                }));
            }
            go.countDown();
            List<Integer> statuses = new ArrayList<>();
            String loser = null;
            for (Future<MockHttpServletResponse> f : answers) {
                MockHttpServletResponse r = f.get(60, TimeUnit.SECONDS);
                statuses.add(r.getStatus());
                if (r.getStatus() == 409) {
                    loser = r.getContentAsString();
                }
            }
            assertThat(statuses).containsExactlyInAnyOrder(201, 409);
            assertThat(loser).contains("\"code\":\"SLOT_TAKEN\"");
            assertThat(jdbc.queryForObject("select count(*) from scheduling.appointment where doctor_id = ? and"
                    + " status = 'CONFIRMED'", Integer.class, d.doctorId())).isEqualTo(1);
            assertThat(booked.received()).hasSize(1);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void t2113_theSnapshotDecides_aSuspendedDoctorIsRefused_aRegisteredLevelAdmitsAPatient() throws Exception {
        PracticeFixtures.Doctor d = fixtures.doctor("Snapshot", "UROLOGY").inPerson("CABINET", "2501").windowDays(2)
                .create();
        long patient = fixtures.patient();
        // suspended, set directly in the snapshot (EV-02 is slice 11's): refused, whatever the profile says
        jdbc.update("update scheduling.doctor_snapshot set suspended = true where doctor_id = ?", d.doctorId());
        MockHttpServletResponse refused = book(patient, d.offeringIds().getFirst(), TUESDAY_10);
        assertThat(refused.getStatus()).isEqualTo(409);
        assertThat(refused.getContentAsString()).contains("\"code\":\"DOCTOR_NOT_BOOKABLE\"")
                .contains("\"reason\":\"SUSPENDED\"");
        // lifted, and the level raised to REGISTERED: a patient with an account is admitted (FR-BKG-08)
        jdbc.update("update scheduling.doctor_snapshot set suspended = false, minimum_level = 'REGISTERED' where"
                + " doctor_id = ?", d.doctorId());
        assertThat(book(patient, d.offeringIds().getFirst(), TUESDAY_10).getStatus()).isEqualTo(201);
    }

    @Test
    void t2114_theBookingAppendsOneHistoryRow_withItsActorAndTime() throws Exception {
        PracticeFixtures.Doctor d = fixtures.doctor("History", "UROLOGY").inPerson("CABINET", "2501").windowDays(2)
                .create();
        long patient = fixtures.patient();
        assertThat(book(patient, d.offeringIds().getFirst(), TUESDAY_10).getStatus()).isEqualTo(201);
        long id = jdbc.queryForObject("select id from scheduling.appointment where doctor_id = ?", Long.class,
                d.doctorId());
        List<Map<String, Object>> rows = jdbc.queryForList("select from_status, to_status, actor_kind,"
                + " actor_account_id, reason_kind, reason, late, window_hours,"
                + " extract(epoch from at)::bigint as at_epoch from"
                + " scheduling.appointment_status_history where appointment_id = ?", id);
        assertThat(rows).hasSize(1);
        Map<String, Object> row = rows.getFirst();
        assertThat(row.get("from_status")).isNull();
        assertThat(row.get("to_status")).isEqualTo("CONFIRMED");
        assertThat(row.get("actor_kind")).isEqualTo("PATIENT");
        assertThat(((Number) row.get("actor_account_id")).longValue()).isEqualTo(patient);
        assertThat(row.get("reason_kind")).isNull();
        assertThat(row.get("reason")).isNull();
        assertThat(row.get("late")).isEqualTo(false);
        assertThat(row.get("window_hours")).isNull();
        assertThat(((Number) row.get("at_epoch")).longValue()).isEqualTo(NOW.getEpochSecond());
        Map<String, Object> appointment = jdbc.queryForMap("select status, origin, patient_account_id,"
                + " created_by_account_id, confirmed_at from scheduling.appointment where id = ?", id);
        assertThat(appointment.get("status")).isEqualTo("CONFIRMED");
        assertThat(appointment.get("origin")).isEqualTo("ACCOUNT");
        assertThat(((Number) appointment.get("created_by_account_id")).longValue()).isEqualTo(patient);
        assertThat(booked.received()).singleElement().satisfies(e -> assertThat(e.appointmentId()).isEqualTo(id));
    }
}

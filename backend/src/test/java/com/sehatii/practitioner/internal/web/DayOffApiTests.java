package com.sehatii.practitioner.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sehatii.PracticeFixtures;
import com.sehatii.WebTestBase;
import com.sehatii.WebTestSupport;
import com.sehatii.practitioner.AvailabilityChanged;
import com.sehatii.search.internal.readmodel.SearchReadModel;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Slice 5, D3 (slice 5 guide 0.4, section 3.1): T-4095 EP-095 {@code GET /api/v1/practice/days-off}, T-4096 EP-096
 * {@code POST /api/v1/practice/days-off}, T-4097 EP-097 {@code DELETE /api/v1/practice/days-off/{dayOffId}}, T-3015 (a
 * day off over future appointments refused, nothing written) and T-5005's day-off half (another doctor's day off is
 * 404). The racing booking (T-3016) is in scheduling's {@code DayOffGuardTests}. The clock is fixed at {@link #NOW},
 * Monday 4 January 2027, 09:00 in Algiers: today is 2027-01-04, and the last allowed date 2028-01-04.
 */
@RecordApplicationEvents
class DayOffApiTests extends WebTestBase {

    static final String DAYS_OFF = "/api/v1/practice/days-off";
    static final Instant NOW = Instant.parse("2027-01-04T08:00:00Z");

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
        await().atMost(Duration.ofSeconds(15)).until(() -> jdbc.queryForObject("select count(*) from"
                + " public.event_publication where completion_date is null", Integer.class) == 0);
        fixtures.deleteCreated();
    }

    private MockHttpServletRequestBuilder prepare(MockHttpServletRequestBuilder request, boolean csrf,
            Cookie... cookies) {
        request.header(HttpHeaders.ACCEPT_LANGUAGE, "fr");
        if (csrf) {
            Cookie[] all = new Cookie[cookies.length + 1];
            all[0] = WebTestSupport.csrfCookie();
            System.arraycopy(cookies, 0, all, 1, cookies.length);
            return request.header(WebTestSupport.CSRF_HEADER, WebTestSupport.CSRF_VALUE).cookie(all);
        }
        return cookies.length == 0 ? request : request.cookie(cookies);
    }

    private ResultActions list(Cookie... cookies) throws Exception {
        return mvc.perform(prepare(get(DAYS_OFF), false, cookies));
    }

    private ResultActions create(String from, String to, Cookie... cookies) throws Exception {
        return createJson("{\"from\": \"" + from + "\", \"to\": \"" + to + "\"}", cookies);
    }

    private ResultActions createJson(String json, Cookie... cookies) throws Exception {
        return mvc.perform(prepare(post(DAYS_OFF).contentType(MediaType.APPLICATION_JSON).content(json), true,
                cookies));
    }

    private ResultActions remove(Object id, Cookie... cookies) throws Exception {
        return mvc.perform(prepare(delete(DAYS_OFF + "/" + id), true, cookies));
    }

    private long dayOff(long doctorId, String from, String to) {
        return jdbc.queryForObject("insert into practitioner.day_off (doctor_id, from_date, to_date) values (?,"
                + " ?::date, ?::date) returning id", Long.class, doctorId, from, to);
    }

    private int daysOff(long doctorId) {
        return jdbc.queryForObject("select count(*) from practitioner.day_off where doctor_id = ?", Integer.class,
                doctorId);
    }

    private long ev11(long doctorId) {
        return events.stream(AvailabilityChanged.class).filter(e -> e.doctorId() == doctorId).count();
    }

    @Test
    void t4095_theUpcomingDaysOff_soonestFirst_withTheirDayCount() throws Exception {
        PracticeFixtures.Doctor d = fixtures.doctor("Daysofflist", "UROLOGY").inPerson("CABINET", "2501").create();
        dayOff(d.doctorId(), "2026-12-20", "2026-12-24");                 // over: not listed
        long february = dayOff(d.doctorId(), "2027-02-10", "2027-02-12");
        long endsToday = dayOff(d.doctorId(), "2027-01-01", "2027-01-04");
        long oneDay = dayOff(d.doctorId(), "2027-01-20", "2027-01-20");

        list(accounts.session(d.accountId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(3)))
                .andExpect(jsonPath("$.items[0].id").value(endsToday))
                .andExpect(jsonPath("$.items[0].from").value("2027-01-01"))
                .andExpect(jsonPath("$.items[0].to").value("2027-01-04"))
                .andExpect(jsonPath("$.items[0].dayCount").value(4))
                .andExpect(jsonPath("$.items[1].id").value(oneDay))
                .andExpect(jsonPath("$.items[1].dayCount").value(1))
                .andExpect(jsonPath("$.items[2].id").value(february))
                .andExpect(jsonPath("$.items[2].dayCount").value(3));

        PracticeFixtures.Doctor other = fixtures.doctor("Daysofflistother", "UROLOGY").create();
        list(accounts.session(other.accountId())).andExpect(status().isOk()).andExpect(jsonPath("$.items",
                hasSize(0)));
        list(accounts.session(accounts.create("PATIENT"))).andExpect(status().isForbidden());
        list().andExpect(status().isUnauthorized());
    }

    @Test
    void t4096_aDayOff_201_ev11_andEachRefusal() throws Exception {
        PracticeFixtures.Doctor d = fixtures.doctor("Daysoffcreate", "UROLOGY").inPerson("CABINET", "2501").create();
        Cookie[] session = accounts.session(d.accountId());

        long id = create("2027-01-20", "2027-01-22", session)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.from").value("2027-01-20"))
                .andExpect(jsonPath("$.to").value("2027-01-22"))
                .andExpect(jsonPath("$.dayCount").value(3))
                .andReturn().getResponse().getContentAsString().transform(s -> Long.parseLong(s.replaceAll(
                        ".*\"id\":(\\d+).*", "$1")));
        assertThat(ev11(d.doctorId())).isEqualTo(1);

        // touching (the 23rd, the day after) and overlapping are both DAY_OFF_OVERLAP, naming the day off (W-48)
        for (String[] range : new String[][] {{"2027-01-23", "2027-01-25"}, {"2027-01-15", "2027-01-19"},
                {"2027-01-22", "2027-01-22"}, {"2027-01-10", "2027-01-30"}}) {
            create(range[0], range[1], session)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("DAY_OFF_OVERLAP"))
                    .andExpect(jsonPath("$.params.clashingDayOff.id").value(id))
                    .andExpect(jsonPath("$.params.clashingDayOff.from").value("2027-01-20"))
                    .andExpect(jsonPath("$.params.clashingDayOff.to").value("2027-01-22"));
        }
        // a day's gap is allowed; today is allowed, and so is the last date, a year from today
        create("2027-01-24", "2027-01-24", session).andExpect(status().isCreated());
        create("2027-01-04", "2027-01-04", session).andExpect(status().isCreated())
                .andExpect(jsonPath("$.dayCount").value(1));
        create("2028-01-04", "2028-01-04", session).andExpect(status().isCreated());
        assertThat(daysOff(d.doctorId())).isEqualTo(4);

        // the field codes; nothing written
        createJson("{\"from\": \"2027-1-30\", \"to\": \"2027-02-30\", \"reason\": \"x\"}", session)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors", hasSize(3)))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'reason')].code").value("NOT_ALLOWED"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'from')].code").value("INVALID_FORMAT"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'to')].code").value("INVALID_FORMAT"));
        createJson("{}", session)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors", hasSize(2)))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'from')].code").value("REQUIRED"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'to')].code").value("REQUIRED"));
        create("2027-01-03", "2027-01-05", session)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors", hasSize(1)))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("from"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("OUT_OF_RANGE"))
                .andExpect(jsonPath("$.fieldErrors[0].params.min").value("2027-01-04"))
                .andExpect(jsonPath("$.fieldErrors[0].params.max").value("2028-01-04"));
        create("2027-03-10", "2027-03-09", session)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("to"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("OUT_OF_RANGE"))
                .andExpect(jsonPath("$.fieldErrors[0].params.min").value("2027-03-10"));
        create("2027-12-30", "2028-01-05", session)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("to"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("OUT_OF_RANGE"))
                .andExpect(jsonPath("$.fieldErrors[0].params.max").value("2028-01-04"));
        assertThat(daysOff(d.doctorId())).isEqualTo(4);
        assertThat(ev11(d.doctorId())).isEqualTo(4);

        // no CSRF 403; a patient 403; a visitor 401
        mvc.perform(prepare(post(DAYS_OFF).contentType(MediaType.APPLICATION_JSON)
                .content("{\"from\": \"2027-05-01\", \"to\": \"2027-05-02\"}"), false, session))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        create("2027-05-01", "2027-05-02", accounts.session(accounts.create("PATIENT")))
                .andExpect(status().isForbidden());
        create("2027-05-01", "2027-05-02").andExpect(status().isUnauthorized());
        assertThat(daysOff(d.doctorId())).isEqualTo(4);
    }

    @Test
    void t4097_aDayOffRemoved_204_ev11_andAnotherDoctors_404() throws Exception {
        PracticeFixtures.Doctor d = fixtures.doctor("Daysoffdelete", "UROLOGY").inPerson("CABINET", "2501").create();
        long upcoming = dayOff(d.doctorId(), "2027-02-10", "2027-02-12");
        long past = dayOff(d.doctorId(), "2026-12-20", "2026-12-24");
        Cookie[] session = accounts.session(d.accountId());

        remove(upcoming, session).andExpect(status().isNoContent());
        assertThat(daysOff(d.doctorId())).isEqualTo(1);
        assertThat(ev11(d.doctorId())).isEqualTo(1);
        remove(upcoming, session).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
        // a past one isn't listed, but its owner may still remove it
        remove(past, session).andExpect(status().isNoContent());
        remove("abc", session).andExpect(status().isBadRequest());
        remove(0, session).andExpect(status().isBadRequest());

        // T-5005's day-off half: another doctor's day off is 404 and stays
        PracticeFixtures.Doctor other = fixtures.doctor("Daysoffdeleteother", "UROLOGY").create();
        long theirs = dayOff(other.doctorId(), "2027-03-01", "2027-03-02");
        remove(theirs, session).andExpect(status().isNotFound());
        assertThat(daysOff(other.doctorId())).isEqualTo(1);

        mvc.perform(prepare(delete(DAYS_OFF + "/" + theirs), false, accounts.session(other.accountId())))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        remove(theirs, accounts.session(accounts.create("PATIENT"))).andExpect(status().isForbidden());
        remove(theirs).andExpect(status().isUnauthorized());
        assertThat(daysOff(other.doctorId())).isEqualTo(1);
        remove(theirs, accounts.session(other.accountId())).andExpect(status().isNoContent());
        assertThat(ev11(d.doctorId())).isEqualTo(2);
    }

    @Test
    void t3015_aDayOffOverFutureAppointments_isRefused_anyOffering() throws Exception {
        PracticeFixtures.Doctor d = fixtures.doctor("Daysoffbooked", "UROLOGY").inPerson("CABINET", "2501")
                .video(true, null).create();
        long cabinet = d.offeringIds().get(0);
        long video = d.offeringIds().get(1);
        long patient = fixtures.patient();
        // Tuesday 2 February at 10:00 on the cabinet, Wednesday the 3rd at 10:00 on video, Friday the 5th at 23:30
        fixtures.occupy(d, cabinet, Instant.parse("2027-02-02T09:00:00Z"), 20);
        fixtures.appointmentFor(d, video, "VIDEO", patient, Instant.parse("2027-02-03T09:00:00Z"), 20, "CONFIRMED");
        fixtures.occupy(d, cabinet, Instant.parse("2027-02-05T22:30:00Z"), 20);
        // not counted: a cancelled one inside, and one starting on the 31st at 23:50 that ends on the 1st
        fixtures.appointmentFor(d, cabinet, "CABINET", patient, Instant.parse("2027-02-01T09:00:00Z"), 20,
                "CANCELLED_BY_PATIENT");
        fixtures.occupy(d, cabinet, Instant.parse("2027-01-31T22:50:00Z"), 20);
        Cookie[] session = accounts.session(d.accountId());

        create("2027-02-01", "2027-02-05", session)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DAY_OFF_HAS_BOOKINGS"))
                .andExpect(jsonPath("$.params.count").value(3))
                .andExpect(jsonPath("$.params.firstDate").value("2027-02-02"));
        create("2027-02-05", "2027-02-05", session)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.params.count").value(1))
                .andExpect(jsonPath("$.params.firstDate").value("2027-02-05"));
        assertThat(daysOff(d.doctorId())).isZero();
        assertThat(ev11(d.doctorId())).isZero();

        // the 1st alone (the cancelled one and the one from the 31st) and the 7th to the 8th are free
        create("2027-02-01", "2027-02-01", session).andExpect(status().isCreated());
        create("2027-02-07", "2027-02-08", session).andExpect(status().isCreated());
        assertThat(daysOff(d.doctorId())).isEqualTo(2);
    }
}

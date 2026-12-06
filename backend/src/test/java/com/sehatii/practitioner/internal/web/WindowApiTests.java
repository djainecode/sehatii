package com.sehatii.practitioner.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.hasSize;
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
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Slice 5, D1 (slice 5 guide 0.2, section 1.1): T-4090 EP-090 {@code GET /api/v1/practice/windows}, T-4091 EP-091
 * {@code POST /api/v1/practice/windows}, T-3001 (an overlap refused, all or nothing), T-3002 (two overlapping creates
 * race, one is refused) and T-5005's window half (another doctor's offering or windows). The clock is fixed at
 * {@link #NOW}, Monday 4 January 2027, 09:00 in Algiers; the fixtures' windows run 09:00 to 12:00.
 */
@RecordApplicationEvents
class WindowApiTests extends WebTestBase {

    static final String WINDOWS = "/api/v1/practice/windows";
    static final Instant NOW = Instant.parse("2027-01-04T08:00:00Z");
    static final int DOCTORS = 10;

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

    private ResultActions list(Cookie... cookies) throws Exception {
        MockHttpServletRequestBuilder request = get(WINDOWS).header(HttpHeaders.ACCEPT_LANGUAGE, "fr");
        return mvc.perform(cookies.length == 0 ? request : request.cookie(cookies));
    }

    private MockHttpServletRequestBuilder createRequest(String json, boolean csrf, Cookie... cookies) {
        MockHttpServletRequestBuilder request = post(WINDOWS).header(HttpHeaders.ACCEPT_LANGUAGE, "fr")
                .contentType(MediaType.APPLICATION_JSON).content(json);
        if (csrf) {
            Cookie[] all = new Cookie[cookies.length + 1];
            all[0] = WebTestSupport.csrfCookie();
            System.arraycopy(cookies, 0, all, 1, cookies.length);
            return request.header(WebTestSupport.CSRF_HEADER, WebTestSupport.CSRF_VALUE).cookie(all);
        }
        return cookies.length == 0 ? request : request.cookie(cookies);
    }

    private ResultActions create(String json, Cookie... cookies) throws Exception {
        return mvc.perform(createRequest(json, true, cookies));
    }

    private static String body(long offeringId, String days, String start, String end) {
        return "{\"offeringId\": " + offeringId + ", \"days\": [" + days + "], \"startTime\": \"" + start
                + "\", \"endTime\": \"" + end + "\"}";
    }

    private int windows(long doctorId) {
        return jdbc.queryForObject("select count(*) from practitioner.availability_window where doctor_id = ?",
                Integer.class, doctorId);
    }

    private long ev11(long doctorId) {
        return events.stream(AvailabilityChanged.class).filter(e -> e.doctorId() == doctorId).count();
    }

    @Test
    void t4090_everyActiveWindow_fromSaturday_withItsFutureBookings_countedInsideTheWindow() throws Exception {
        PracticeFixtures.Doctor d = fixtures.doctor("Windowslist", "UROLOGY").inPerson("CABINET", "2501")
                .windowDays(2, 1).video(false, null).create();
        long cabinet = d.offeringIds().get(0);
        long video = d.offeringIds().get(1);
        jdbc.update("insert into practitioner.availability_window (doctor_id, offering_id, day_of_week, start_time,"
                + " end_time) values (?, ?, 6, '09:00', '12:00')", d.doctorId(), video);
        // inside the Tuesday window: the 5th at 10:00 and the 12th at 11:40 (to 12:00, the end is exclusive)
        fixtures.occupy(d, cabinet, Instant.parse("2027-01-05T09:00:00Z"), 20);
        fixtures.occupy(d, cabinet, Instant.parse("2027-01-12T10:40:00Z"), 20);
        // not inside it: Tuesday at 12:00 (after the window), and the video offering's at Tuesday 10:00
        fixtures.occupy(d, cabinet, Instant.parse("2027-01-05T11:00:00Z"), 20);
        long patient = fixtures.patient();
        fixtures.appointmentFor(d, video, "VIDEO", patient, Instant.parse("2027-01-19T09:00:00Z"), 20, "CONFIRMED");
        // inside the Monday window, today at 09:50; one in the past (last Monday) doesn't count, nor a cancelled one
        fixtures.occupy(d, cabinet, Instant.parse("2027-01-04T08:50:00Z"), 20);
        fixtures.occupy(d, cabinet, Instant.parse("2026-12-28T08:00:00Z"), 20);
        fixtures.appointmentFor(d, cabinet, "CABINET", patient, Instant.parse("2027-01-11T09:00:00Z"), 20,
                "CANCELLED_BY_PATIENT");
        Cookie[] session = accounts.session(d.accountId());

        list(session)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(3)))
                .andExpect(jsonPath("$.items[0].offeringId").value(video))
                .andExpect(jsonPath("$.items[0].dayOfWeek").value("SATURDAY"))
                .andExpect(jsonPath("$.items[0].futureBookingCount").value(0))
                .andExpect(jsonPath("$.items[0].firstBookingDate").isEmpty())
                .andExpect(jsonPath("$.items[1].offeringId").value(cabinet))
                .andExpect(jsonPath("$.items[1].dayOfWeek").value("MONDAY"))
                .andExpect(jsonPath("$.items[1].startTime").value("09:00"))
                .andExpect(jsonPath("$.items[1].endTime").value("12:00"))
                .andExpect(jsonPath("$.items[1].futureBookingCount").value(1))
                .andExpect(jsonPath("$.items[1].firstBookingDate").value("2027-01-04"))
                .andExpect(jsonPath("$.items[1].version").value(0))
                .andExpect(jsonPath("$.items[2].dayOfWeek").value("TUESDAY"))
                .andExpect(jsonPath("$.items[2].futureBookingCount").value(2))
                .andExpect(jsonPath("$.items[2].firstBookingDate").value("2027-01-05"));

        // an inactive window, or the windows of an inactive offering, aren't listed
        jdbc.update("update practitioner.offering set active = false where id = ?", video);
        jdbc.update("update practitioner.availability_window set active = false where offering_id = ? and"
                + " day_of_week = 1", cabinet);
        list(session).andExpect(jsonPath("$.items", hasSize(1))).andExpect(jsonPath("$.items[0].dayOfWeek")
                .value("TUESDAY"));

        // T-5005's window half: another doctor sees only their own; a patient 403; a visitor 401
        PracticeFixtures.Doctor other = fixtures.doctor("Windowsother", "UROLOGY").create();
        list(accounts.session(other.accountId())).andExpect(status().isOk()).andExpect(jsonPath("$.items",
                hasSize(0)));
        list(accounts.session(accounts.create("PATIENT"))).andExpect(status().isForbidden());
        list().andExpect(status().isUnauthorized());
    }

    @Test
    void t4091_oneWindowPerDay_allOrNothing_ev11_andEachRefusal() throws Exception {
        PracticeFixtures.Doctor d = fixtures.doctor("Windowscreate", "UROLOGY").inPerson("CABINET", "2501")
                .windowDays(1).create();
        long cabinet = d.offeringIds().getFirst();
        Cookie[] session = accounts.session(d.accountId());

        create(body(cabinet, "\"WEDNESDAY\", \"SATURDAY\"", "14:00", "17:30"), session)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andExpect(jsonPath("$.items[0].dayOfWeek").value("SATURDAY"))
                .andExpect(jsonPath("$.items[0].offeringId").value(cabinet))
                .andExpect(jsonPath("$.items[0].startTime").value("14:00"))
                .andExpect(jsonPath("$.items[0].endTime").value("17:30"))
                .andExpect(jsonPath("$.items[0].futureBookingCount").value(0))
                .andExpect(jsonPath("$.items[0].version").value(0))
                .andExpect(jsonPath("$.items[1].dayOfWeek").value("WEDNESDAY"));
        assertThat(jdbc.queryForList("select day_of_week from practitioner.availability_window where doctor_id = ?"
                + " and active order by day_of_week", Integer.class, d.doctorId())).containsExactly(1, 3, 6);
        assertThat(ev11(d.doctorId())).as("EV-11, so search follows").isEqualTo(1);

        // touching the Monday window (09:00 to 12:00) is allowed: the end is exclusive
        create(body(cabinet, "\"MONDAY\"", "12:00", "13:00"), session).andExpect(status().isCreated());
        list(session).andExpect(jsonPath("$.items", hasSize(4)));

        // the field codes; nothing written
        long inactive = jdbc.queryForObject("insert into practitioner.offering (doctor_id, type, active) values (?,"
                + " 'VIDEO', false) returning id", Long.class, d.doctorId());
        create("""
                {"offeringId": %d, "days": ["FUNDAY", "MONDAY", "MONDAY", null], "startTime": "9:00",
                 "endTime": "12:03", "slotLengthMinutes": 20}
                """.formatted(inactive), session)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors", hasSize(7)))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'slotLengthMinutes')].code").value("NOT_ALLOWED"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'offeringId')].code").value("NOT_ALLOWED"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'days[0]')].code").value("NOT_ALLOWED"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'days[2]')].code").value("NOT_ALLOWED"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'days[3]')].code").value("REQUIRED"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'startTime')].code").value("INVALID_FORMAT"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'endTime')].code").value("INVALID_FORMAT"));
        create(body(cabinet, "", "15:00", "15:00"), session)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors", hasSize(2)))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'days')].code").value("REQUIRED"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'endTime')].code").value("OUT_OF_RANGE"));
        create("{}", session)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors", hasSize(4)));

        // T-5005's window half: another doctor's offering is NOT_ALLOWED, as an unknown one
        PracticeFixtures.Doctor other = fixtures.doctor("Windowsstranger", "UROLOGY").inPerson("CABINET", "2501")
                .create();
        create(body(other.offeringIds().getFirst(), "\"FRIDAY\"", "09:00", "10:00"), session)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("offeringId"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("NOT_ALLOWED"));
        assertThat(windows(d.doctorId())).isEqualTo(4);
        assertThat(windows(other.doctorId())).isEqualTo(1);
        assertThat(ev11(d.doctorId())).isEqualTo(2);

        // no CSRF: 403 CSRF_INVALID; a patient: 403; a visitor: 401
        mvc.perform(createRequest(body(cabinet, "\"FRIDAY\"", "09:00", "10:00"), false, session))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        create(body(cabinet, "\"FRIDAY\"", "09:00", "10:00"), accounts.session(accounts.create("PATIENT")))
                .andExpect(status().isForbidden());
        create(body(cabinet, "\"FRIDAY\"", "09:00", "10:00")).andExpect(status().isUnauthorized());
        assertThat(windows(d.doctorId())).isEqualTo(4);
    }

    @Test
    void t3001_anOverlapWithAnyOfferingsWindow_isRefused_allOrNothing() throws Exception {
        PracticeFixtures.Doctor d = fixtures.doctor("Windowsclash", "UROLOGY").inPerson("CABINET", "2501")
                .windowDays(2).video(false, null).create();
        long cabinet = d.offeringIds().get(0);
        long video = d.offeringIds().get(1);
        long tuesday = jdbc.queryForObject("select id from practitioner.availability_window where offering_id = ?",
                Long.class, cabinet);
        Cookie[] session = accounts.session(d.accountId());

        // Friday is free, Tuesday 11:00 to 13:00 overlaps the cabinet's 09:00 to 12:00: neither is created
        create(body(video, "\"FRIDAY\", \"TUESDAY\"", "11:00", "13:00"), session)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("WINDOW_OVERLAP"))
                .andExpect(jsonPath("$.params.clashingWindow.id").value(tuesday))
                .andExpect(jsonPath("$.params.clashingWindow.offeringId").value(cabinet))
                .andExpect(jsonPath("$.params.clashingWindow.dayOfWeek").value("TUESDAY"))
                .andExpect(jsonPath("$.params.clashingWindow.startTime").value("09:00"))
                .andExpect(jsonPath("$.params.clashingWindow.endTime").value("12:00"));
        // the same offering too
        create(body(cabinet, "\"TUESDAY\"", "08:00", "09:05"), session)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("WINDOW_OVERLAP"));
        assertThat(windows(d.doctorId())).isEqualTo(1);
        assertThat(ev11(d.doctorId())).isZero();

        // an inactive window doesn't clash (V004: window_no_overlap_ex is WHERE active)
        jdbc.update("update practitioner.availability_window set active = false where id = ?", tuesday);
        create(body(video, "\"TUESDAY\"", "11:00", "13:00"), session).andExpect(status().isCreated());
    }

    @Test
    void t3002_twoOverlappingCreatesRace_exactlyOneIsRefused() throws Exception {
        List<PracticeFixtures.Doctor> doctors = new ArrayList<>();
        List<Cookie[]> sessions = new ArrayList<>();
        for (int i = 0; i < DOCTORS; i++) {
            PracticeFixtures.Doctor d = fixtures.doctor("Windowsrace" + (char) ('a' + i), "UROLOGY")
                    .cabinetWithoutWindow("2501").video(false, null).create();
            doctors.add(d);
            sessions.add(accounts.session(d.accountId()));
        }
        ExecutorService pool = Executors.newFixedThreadPool(2 * DOCTORS);
        CountDownLatch ready = new CountDownLatch(2 * DOCTORS);
        CountDownLatch go = new CountDownLatch(1);
        try {
            List<Future<MockHttpServletResponse>> first = new ArrayList<>();
            List<Future<MockHttpServletResponse>> second = new ArrayList<>();
            for (int i = 0; i < DOCTORS; i++) {
                PracticeFixtures.Doctor d = doctors.get(i);
                Cookie[] session = sessions.get(i);
                String a = body(d.offeringIds().get(0), "\"SUNDAY\", \"MONDAY\"", "09:00", "12:00");
                String b = body(d.offeringIds().get(1), "\"MONDAY\", \"THURSDAY\"", "11:00", "14:00");
                first.add(pool.submit(() -> {
                    ready.countDown();
                    go.await();
                    return mvc.perform(createRequest(a, true, session)).andReturn().getResponse();
                }));
                second.add(pool.submit(() -> {
                    ready.countDown();
                    go.await();
                    return mvc.perform(createRequest(b, true, session)).andReturn().getResponse();
                }));
            }
            assertThat(ready.await(30, TimeUnit.SECONDS)).isTrue();
            go.countDown();
            for (int i = 0; i < DOCTORS; i++) {
                int a = first.get(i).get(60, TimeUnit.SECONDS).getStatus();
                int b = second.get(i).get(60, TimeUnit.SECONDS).getStatus();
                assertThat(List.of(a, b)).as("doctor %d: one created, one refused", i).containsExactlyInAnyOrder(201,
                        409);
                assertThat(windows(doctors.get(i).doctorId())).as("all or nothing: two windows, never three or four")
                        .isEqualTo(2);
            }
        } finally {
            pool.shutdownNow();
        }
    }
}

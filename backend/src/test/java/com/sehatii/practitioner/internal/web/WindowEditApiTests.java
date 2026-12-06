package com.sehatii.practitioner.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
import java.util.Map;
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
 * Slice 5, D2 (slice 5 guide 0.3, section 2.1): T-4092 EP-092 {@code PUT /api/v1/practice/windows/{windowId}}, T-4093
 * EP-093 {@code POST /api/v1/practice/windows/{windowId}/deactivate}, T-3003 and T-3005 (each refused while the
 * window has a future booking, nothing changed) and T-5005's window half for the two (another doctor's window is 404).
 * The racing bookings (T-3004, T-3006) and SQ-07 (T-2007) are in scheduling's {@code WindowGuardTests}. The clock is
 * fixed at {@link #NOW}, Monday 4 January 2027, 09:00 in Algiers; the fixtures' windows run 09:00 to 12:00.
 */
@RecordApplicationEvents
class WindowEditApiTests extends WebTestBase {

    static final String WINDOWS = "/api/v1/practice/windows/";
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

    private MockHttpServletRequestBuilder withCsrf(MockHttpServletRequestBuilder request, boolean csrf,
            Cookie... cookies) {
        request.header(HttpHeaders.ACCEPT_LANGUAGE, "fr").contentType(MediaType.APPLICATION_JSON);
        if (csrf) {
            Cookie[] all = new Cookie[cookies.length + 1];
            all[0] = WebTestSupport.csrfCookie();
            System.arraycopy(cookies, 0, all, 1, cookies.length);
            return request.header(WebTestSupport.CSRF_HEADER, WebTestSupport.CSRF_VALUE).cookie(all);
        }
        return cookies.length == 0 ? request : request.cookie(cookies);
    }

    private ResultActions edit(long windowId, String json, Cookie... cookies) throws Exception {
        return mvc.perform(withCsrf(put(WINDOWS + windowId).content(json), true, cookies));
    }

    private ResultActions deactivate(long windowId, String json, Cookie... cookies) throws Exception {
        return mvc.perform(withCsrf(post(WINDOWS + windowId + "/deactivate").content(json), true, cookies));
    }

    private static String body(String day, String start, String end, int version) {
        return "{\"dayOfWeek\": \"" + day + "\", \"startTime\": \"" + start + "\", \"endTime\": \"" + end
                + "\", \"version\": " + version + "}";
    }

    private long windowOf(long offeringId, int day) {
        return jdbc.queryForObject("select id from practitioner.availability_window where offering_id = ? and"
                + " day_of_week = ?", Long.class, offeringId, day);
    }

    private Map<String, Object> row(long windowId) {
        return jdbc.queryForMap("select day_of_week, start_time::text as start_time, end_time::text as end_time,"
                + " active, version from practitioner.availability_window where id = ?", windowId);
    }

    private long ev11(long doctorId) {
        return events.stream(AvailabilityChanged.class).filter(e -> e.doctorId() == doctorId).count();
    }

    @Test
    void t4092_anEdit_raisesTheVersion_ev11_andEachRefusal() throws Exception {
        PracticeFixtures.Doctor d = fixtures.doctor("Windowsedit", "UROLOGY").inPerson("CABINET", "2501")
                .windowDays(2, 3).create();
        long cabinet = d.offeringIds().getFirst();
        long tuesday = windowOf(cabinet, 2);
        long wednesday = windowOf(cabinet, 3);
        Cookie[] session = accounts.session(d.accountId());

        // moved to Saturday afternoon: 200, version 1, EV-11
        edit(tuesday, body("SATURDAY", "14:00", "18:00", 0), session)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(tuesday))
                .andExpect(jsonPath("$.offeringId").value(cabinet))
                .andExpect(jsonPath("$.dayOfWeek").value("SATURDAY"))
                .andExpect(jsonPath("$.startTime").value("14:00"))
                .andExpect(jsonPath("$.endTime").value("18:00"))
                .andExpect(jsonPath("$.futureBookingCount").value(0))
                .andExpect(jsonPath("$.firstBookingDate").isEmpty())
                .andExpect(jsonPath("$.version").value(1));
        assertThat(row(tuesday)).containsEntry("day_of_week", 6).containsEntry("start_time", "14:00:00")
                .containsEntry("version", 1);
        assertThat(ev11(d.doctorId())).isEqualTo(1);

        // a stale version: 409 VERSION_CONFLICT
        edit(tuesday, body("SATURDAY", "15:00", "18:00", 0), session)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("VERSION_CONFLICT"));
        // onto the Wednesday window: 409 WINDOW_OVERLAP, naming it; its own old times don't clash with itself
        edit(tuesday, body("WEDNESDAY", "11:00", "13:00", 1), session)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("WINDOW_OVERLAP"))
                .andExpect(jsonPath("$.params.clashingWindow.id").value(wednesday))
                .andExpect(jsonPath("$.params.clashingWindow.dayOfWeek").value("WEDNESDAY"));
        edit(tuesday, body("SATURDAY", "13:00", "19:00", 1), session).andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(2));
        // touching the Wednesday window is allowed
        edit(tuesday, body("WEDNESDAY", "12:00", "14:00", 2), session).andExpect(status().isOk());

        // the field codes; nothing changed
        edit(tuesday, """
                {"dayOfWeek": "FUNDAY", "startTime": "12:01", "endTime": "25:00", "version": -1, "offeringId": 1}
                """, session)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors", hasSize(5)))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'offeringId')].code").value("NOT_ALLOWED"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'dayOfWeek')].code").value("NOT_ALLOWED"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'startTime')].code").value("INVALID_FORMAT"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'endTime')].code").value("INVALID_FORMAT"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'version')].code").value("OUT_OF_RANGE"));
        edit(tuesday, "{\"startTime\": \"14:00\", \"endTime\": \"13:00\"}", session)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors", hasSize(3)))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'dayOfWeek')].code").value("REQUIRED"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'endTime')].code").value("OUT_OF_RANGE"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'version')].code").value("REQUIRED"));
        assertThat(row(tuesday)).containsEntry("day_of_week", 3).containsEntry("version", 3);

        // T-5005's window half: another doctor's window, an unknown one and an inactive one are 404
        PracticeFixtures.Doctor other = fixtures.doctor("Windowseditother", "UROLOGY").inPerson("CABINET", "2501")
                .windowDays(5).create();
        long theirs = windowOf(other.offeringIds().getFirst(), 5);
        edit(theirs, body("FRIDAY", "09:00", "10:00", 0), session)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        edit(999_999_999L, body("FRIDAY", "09:00", "10:00", 0), session).andExpect(status().isNotFound());
        jdbc.update("update practitioner.availability_window set active = false where id = ?", wednesday);
        edit(wednesday, body("WEDNESDAY", "09:00", "10:00", 0), session).andExpect(status().isNotFound());
        assertThat(row(theirs)).containsEntry("start_time", "09:00:00").containsEntry("version", 0);

        // no CSRF 403; a patient 403; a visitor 401
        mvc.perform(withCsrf(put(WINDOWS + tuesday).content(body("FRIDAY", "09:00", "10:00", 3)), false, session))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        edit(tuesday, body("FRIDAY", "09:00", "10:00", 3), accounts.session(accounts.create("PATIENT")))
                .andExpect(status().isForbidden());
        edit(tuesday, body("FRIDAY", "09:00", "10:00", 3)).andExpect(status().isUnauthorized());
        assertThat(row(tuesday)).containsEntry("version", 3);
        assertThat(ev11(d.doctorId())).isEqualTo(3);
    }

    @Test
    void t4093_aDeactivation_takesTheWindowOffTheList_204_andEachRefusal() throws Exception {
        PracticeFixtures.Doctor d = fixtures.doctor("Windowsoff", "UROLOGY").inPerson("CABINET", "2501")
                .windowDays(2, 3).create();
        long cabinet = d.offeringIds().getFirst();
        long tuesday = windowOf(cabinet, 2);
        Cookie[] session = accounts.session(d.accountId());

        deactivate(tuesday, "{\"version\": 1}", session)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("VERSION_CONFLICT"));
        deactivate(tuesday, "{\"reason\": \"x\"}", session)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors", hasSize(2)))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'reason')].code").value("NOT_ALLOWED"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'version')].code").value("REQUIRED"));
        assertThat(ev11(d.doctorId())).isZero();

        deactivate(tuesday, "{\"version\": 0}", session).andExpect(status().isNoContent());
        assertThat(row(tuesday)).containsEntry("active", false).containsEntry("version", 1);
        assertThat(ev11(d.doctorId())).isEqualTo(1);
        mvc.perform(withCsrf(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .get("/api/v1/practice/windows"), false, session))
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].dayOfWeek").value("WEDNESDAY"));
        // again: the window is inactive, so 404
        deactivate(tuesday, "{\"version\": 1}", session).andExpect(status().isNotFound());

        // T-5005's window half: another doctor's window is 404 and stays active
        PracticeFixtures.Doctor other = fixtures.doctor("Windowsoffother", "UROLOGY").inPerson("CABINET", "2501")
                .windowDays(5).create();
        long theirs = windowOf(other.offeringIds().getFirst(), 5);
        deactivate(theirs, "{\"version\": 0}", session)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        assertThat(row(theirs)).containsEntry("active", true);

        long wednesday = windowOf(cabinet, 3);
        mvc.perform(withCsrf(post(WINDOWS + wednesday + "/deactivate").content("{\"version\": 0}"), false, session))
                .andExpect(status().isForbidden());
        deactivate(wednesday, "{\"version\": 0}", accounts.session(accounts.create("PATIENT")))
                .andExpect(status().isForbidden());
        deactivate(wednesday, "{\"version\": 0}").andExpect(status().isUnauthorized());
        assertThat(row(wednesday)).containsEntry("active", true);
    }

    @Test
    void t3003_t3005_aWindowWithAFutureBooking_isNeitherEditedNorDeactivated() throws Exception {
        PracticeFixtures.Doctor d = fixtures.doctor("Windowsbooked", "UROLOGY").inPerson("CABINET", "2501")
                .windowDays(2, 3).create();
        long cabinet = d.offeringIds().getFirst();
        long tuesday = windowOf(cabinet, 2);
        long wednesday = windowOf(cabinet, 3);
        // Tuesday the 12th at 11:00, and the 5th at 10:00: the first date is the 5th
        fixtures.occupy(d, cabinet, Instant.parse("2027-01-12T10:00:00Z"), 20);
        fixtures.occupy(d, cabinet, Instant.parse("2027-01-05T09:00:00Z"), 20);
        // a booking on Wednesday last week is over: it doesn't hold the Wednesday window
        fixtures.occupy(d, cabinet, Instant.parse("2026-12-30T09:00:00Z"), 20);
        Cookie[] session = accounts.session(d.accountId());

        // T-3003: refused with the count and the first date, even with a stale version (SQ-07: bookings first)
        for (int version : new int[] {0, 7}) {
            edit(tuesday, body("TUESDAY", "08:00", "12:00", version), session)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("WINDOW_HAS_BOOKINGS"))
                    .andExpect(jsonPath("$.params.windowId").value(tuesday))
                    .andExpect(jsonPath("$.params.offeringId").value(cabinet))
                    .andExpect(jsonPath("$.params.count").value(2))
                    .andExpect(jsonPath("$.params.firstDate").value("2027-01-05"));
        }
        // T-3005
        deactivate(tuesday, "{\"version\": 0}", session)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("WINDOW_HAS_BOOKINGS"))
                .andExpect(jsonPath("$.params.count").value(2))
                .andExpect(jsonPath("$.params.firstDate").value("2027-01-05"));
        assertThat(row(tuesday)).containsEntry("active", true).containsEntry("start_time", "09:00:00")
                .containsEntry("version", 0);
        assertThat(ev11(d.doctorId())).isZero();

        // the Wednesday window has no future booking: both are allowed
        edit(wednesday, body("WEDNESDAY", "13:00", "16:00", 0), session).andExpect(status().isOk());
        deactivate(wednesday, "{\"version\": 1}", session).andExpect(status().isNoContent());
        assertThat(ev11(d.doctorId())).isEqualTo(2);
    }
}

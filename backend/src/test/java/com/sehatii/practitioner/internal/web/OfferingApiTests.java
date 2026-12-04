package com.sehatii.practitioner.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.sehatii.PracticeFixtures;
import com.sehatii.WebTestBase;
import com.sehatii.WebTestSupport;
import com.sehatii.practitioner.AvailabilityChanged;
import com.sehatii.search.internal.readmodel.SearchReadModel;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Slice 4, D2 (slice 4 guide 0.3, section 2): T-4065 EP-065 {@code GET /api/v1/practice/offerings}, T-4066 EP-066
 * {@code POST /api/v1/practice/offerings}, T-4067 EP-067 {@code GET /api/v1/practice/offerings/{offeringId}}, T-4068
 * EP-068 {@code PUT /api/v1/practice/offerings/{offeringId}} (without its two 409s: the slot-length override waits for
 * the depth, S9-40 A), and T-5004's offering half (another doctor's offering: 404, nothing changed).
 */
@RecordApplicationEvents
class OfferingApiTests extends WebTestBase {

    static final String OFFERINGS = "/api/v1/practice/offerings";

    static final String CABINET = """
            {"type": "CABINET", "location": {"addressLine": " 12 Rue Didouche Mourad ", "wilayaCode": "16",
             "communeCode": "1621", "point": {"lat": 36.7202, "lng": 3.183}}, "coverageAreas": null,
             "slotLengthMinutes": null, "price": null, "cancellationWindowHours": null, "modificationPolicy": null}
            """;

    @Autowired
    SearchReadModel readModel;

    @Autowired
    ApplicationEvents events;

    private PracticeFixtures fixtures;

    @BeforeEach
    void fixtures() {
        fixtures = new PracticeFixtures(jdbc, accounts, readModel);
    }

    @AfterEach
    void deleteTheDoctors() {
        // search's EV-11 consumer runs after the commit; its publications go before the doctors' rows are deleted
        await().atMost(Duration.ofSeconds(15)).until(() -> jdbc.queryForObject("select count(*) from"
                + " public.event_publication where completion_date is null", Integer.class) == 0);
        fixtures.deleteCreated();
    }

    private ResultActions read(String path, Cookie... cookies) throws Exception {
        MockHttpServletRequestBuilder request = get(path).header(HttpHeaders.ACCEPT_LANGUAGE, "fr");
        return mvc.perform(cookies.length == 0 ? request : request.cookie(cookies));
    }

    private ResultActions send(MockHttpServletRequestBuilder request, String json, boolean csrf, Cookie... cookies)
            throws Exception {
        request = request.header(HttpHeaders.ACCEPT_LANGUAGE, "fr").contentType(MediaType.APPLICATION_JSON)
                .content(json);
        if (csrf) {
            Cookie[] all = new Cookie[cookies.length + 1];
            all[0] = WebTestSupport.csrfCookie();
            System.arraycopy(cookies, 0, all, 1, cookies.length);
            return mvc.perform(request.header(WebTestSupport.CSRF_HEADER, WebTestSupport.CSRF_VALUE).cookie(all));
        }
        return mvc.perform(cookies.length == 0 ? request : request.cookie(cookies));
    }

    private ResultActions create(String json, Cookie... cookies) throws Exception {
        return send(post(OFFERINGS), json, true, cookies);
    }

    private ResultActions update(long offeringId, String json, Cookie... cookies) throws Exception {
        return send(put(OFFERINGS + "/" + offeringId), json, true, cookies);
    }

    private long ev11(long doctorId) {
        return events.stream(AvailabilityChanged.class).filter(e -> e.doctorId() == doctorId).count();
    }

    private int offerings(long doctorId) {
        return jdbc.queryForObject("select count(*) from practitioner.offering where doctor_id = ?", Integer.class,
                doctorId);
    }

    private Map<String, Object> row(long offeringId) {
        return jdbc.queryForMap("select type, active, address_line, wilaya_code, commune_code, version from"
                + " practitioner.offering where id = ?", offeringId);
    }

    private List<String> areas(long offeringId) {
        return jdbc.queryForList("select wilaya_code || coalesce(':' || commune_code, '') from"
                + " practitioner.offering_coverage_area where offering_id = ? order by id", String.class, offeringId);
    }

    @Test
    void t4065_everyOffering_liveAndItsReason_windowCount_inheritedValues_andTheBookingMode() throws Exception {
        PracticeFixtures.Doctor d = fixtures.doctor("Offerlist", "UROLOGY").home("16").video(true, 1500)
                .inPerson("CABINET", "2501").create();
        // an inactive clinic (its windows off, CN3-01)
        long clinic = jdbc.queryForObject("insert into practitioner.offering (doctor_id, type, active, address_line,"
                + " wilaya_code, commune_code, lat, lng) values (?, 'CLINIC', false, 'Clinique Test', '25', '2501',"
                + " 36.36, 6.61) returning id", Long.class, d.doctorId());
        read(OFFERINGS, accounts.session(d.accountId()))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_LANGUAGE, "fr"))
                .andExpect(jsonPath("$.bookingMode").value("APPOINTMENTS"))
                .andExpect(jsonPath("$.items[*].type", contains("CABINET", "CLINIC", "VIDEO", "HOME")))
                .andExpect(jsonPath("$.items[0].active").value(true))
                .andExpect(jsonPath("$.items[0].live").value(true))
                .andExpect(jsonPath("$.items[0].notLiveReason").value(nullValue()))
                .andExpect(jsonPath("$.items[0].locationSummary.kind").value("COMMUNE"))
                .andExpect(jsonPath("$.items[0].locationSummary.label").value("Constantine"))
                .andExpect(jsonPath("$.items[0].location.communeCode").value("2501"))
                .andExpect(jsonPath("$.items[0].location.point.lat").value(36.365))
                .andExpect(jsonPath("$.items[0].coverageAreas").value(nullValue()))
                .andExpect(jsonPath("$.items[0].windowCount").value(1))
                .andExpect(jsonPath("$.items[0].slotLength.override").value(nullValue()))
                .andExpect(jsonPath("$.items[0].slotLength.effective").value(20))
                .andExpect(jsonPath("$.items[0].slotLength.source").value("DOCTOR"))
                .andExpect(jsonPath("$.items[0].price.effective").value(nullValue()))
                .andExpect(jsonPath("$.items[0].price.source").value("DOCTOR"))
                .andExpect(jsonPath("$.items[0].cancellationWindow.effective").value(6))
                .andExpect(jsonPath("$.items[0].modificationPolicy.effective").value("FREE"))
                .andExpect(jsonPath("$.items[1].id").value(clinic))
                .andExpect(jsonPath("$.items[1].active").value(false))
                .andExpect(jsonPath("$.items[1].live").value(false))
                .andExpect(jsonPath("$.items[1].notLiveReason").value("INACTIVE"))
                .andExpect(jsonPath("$.items[1].windowCount").value(0))
                .andExpect(jsonPath("$.items[2].locationSummary.kind").value("VIDEO"))
                .andExpect(jsonPath("$.items[2].locationSummary.label").value(nullValue()))
                .andExpect(jsonPath("$.items[2].location").value(nullValue()))
                .andExpect(jsonPath("$.items[2].price.override").value(1500))
                .andExpect(jsonPath("$.items[2].price.effective").value(1500))
                .andExpect(jsonPath("$.items[2].price.source").value("OFFERING"))
                .andExpect(jsonPath("$.items[3].locationSummary.kind").value("HOME_AREA"))
                .andExpect(jsonPath("$.items[3].locationSummary.label").value("Alger"))
                .andExpect(jsonPath("$.items[3].coverageAreas", hasSize(1)))
                .andExpect(jsonPath("$.items[3].coverageAreas[0].wilayaCode").value("16"))
                .andExpect(jsonPath("$.items[3].coverageAreas[0].communeCodes").value(nullValue()));

        // an active offering with no window: NO_WINDOW; a doctor with none: an empty list
        PracticeFixtures.Doctor bare = fixtures.doctor("Offerbare", "UROLOGY").cabinetWithoutWindow("2501").create();
        read(OFFERINGS, accounts.session(bare.accountId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].live").value(false))
                .andExpect(jsonPath("$.items[0].notLiveReason").value("NO_WINDOW"));
        PracticeFixtures.Doctor none = fixtures.doctor("Offernone", "UROLOGY").create();
        read(OFFERINGS, accounts.session(none.accountId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(0)));

        // the roles: no session 401; a patient and an admin 403; a doctor account with no profile 403 FORBIDDEN
        read(OFFERINGS).andExpect(status().isUnauthorized());
        read(OFFERINGS, accounts.session(accounts.create("PATIENT"))).andExpect(status().isForbidden());
        read(OFFERINGS, accounts.session(accounts.create("ADMIN"))).andExpect(status().isForbidden());
        read(OFFERINGS, accounts.session(accounts.create("DOCTOR")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void t4066_createsByType_oneActivePerType_publishesEv11_andRefusesWhatBr34AndV1Forbid() throws Exception {
        PracticeFixtures.Doctor d = fixtures.doctor("Offernew", "UROLOGY").create();
        Cookie[] session = accounts.session(d.accountId());

        String body = create(CABINET, session)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("CABINET"))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.live").value(false))
                .andExpect(jsonPath("$.notLiveReason").value("NO_WINDOW"))
                .andExpect(jsonPath("$.locationSummary.label").value("Bab Ezzouar"))
                .andExpect(jsonPath("$.location.addressLine").value("12 Rue Didouche Mourad"))
                .andExpect(jsonPath("$.location.point.lng").value(3.183))
                .andExpect(jsonPath("$.windowCount").value(0))
                .andExpect(jsonPath("$.slotLength.effective").value(20))
                .andReturn().getResponse().getContentAsString();
        long cabinet = ((Number) JsonPath.read(body, "$.id")).longValue();
        assertThat(row(cabinet)).containsEntry("type", "CABINET").containsEntry("active", true)
                .containsEntry("address_line", "12 Rue Didouche Mourad").containsEntry("commune_code", "1621");
        assertThat(ev11(d.doctorId())).as("EV-11 once, so search follows").isEqualTo(1);

        // a home visit: communes of one wilaya and a whole other wilaya; a video offering with neither
        body = create("""
                {"type": "HOME", "location": null, "coverageAreas": [{"wilayaCode": "16", "communeCodes": ["1621",
                 "1601"]}, {"wilayaCode": "25", "communeCodes": null}], "slotLengthMinutes": null, "price": null,
                 "cancellationWindowHours": null, "modificationPolicy": null}
                """, session)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.locationSummary.kind").value("HOME_AREA"))
                .andExpect(jsonPath("$.locationSummary.label").value("Alger"))
                .andExpect(jsonPath("$.coverageAreas[0].communeCodes", contains("1621", "1601")))
                .andExpect(jsonPath("$.coverageAreas[1].wilayaCode").value("25"))
                .andExpect(jsonPath("$.coverageAreas[1].communeCodes").value(nullValue()))
                .andReturn().getResponse().getContentAsString();
        assertThat(areas(((Number) JsonPath.read(body, "$.id")).longValue())).containsExactly("16:1621", "16:1601",
                "25");
        create("""
                {"type": "VIDEO", "location": null, "coverageAreas": null, "slotLengthMinutes": null, "price": null,
                 "cancellationWindowHours": null, "modificationPolicy": null}
                """, session)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.locationSummary.kind").value("VIDEO"));
        assertThat(ev11(d.doctorId())).isEqualTo(3);

        // a second active cabinet: 409 OFFERING_TYPE_EXISTS with the type
        create(CABINET, session)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("OFFERING_TYPE_EXISTS"))
                .andExpect(jsonPath("$.params.type").value("CABINET"));

        // BR-34 and the deferred fields: every problem at once, nothing written, no event
        create("""
                {"type": "CLINIC", "location": {"addressLine": " ", "wilayaCode": "16", "communeCode": "2501",
                 "point": {"lat": 48.85, "lng": 2.35}}, "coverageAreas": [{"wilayaCode": "16", "communeCodes": null}],
                 "slotLengthMinutes": 30, "price": 2000, "cancellationWindowHours": 24, "modificationPolicy": "LOCKED",
                 "meetingLink": "https://meet.example/x"}
                """, session)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'location.addressLine')].code", contains("REQUIRED")))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'location.communeCode')].code",
                        contains("NOT_ALLOWED")))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'location.point.lat')].code",
                        contains("OUT_OF_RANGE")))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'coverageAreas')].code", contains("NOT_ALLOWED")))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'slotLengthMinutes')].code", contains("NOT_ALLOWED")))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'price')].code", contains("NOT_ALLOWED")))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'cancellationWindowHours')].code",
                        contains("NOT_ALLOWED")))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'modificationPolicy')].code",
                        contains("NOT_ALLOWED")))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'meetingLink')].code", contains("NOT_ALLOWED")));
        create("""
                {"location": null, "coverageAreas": null}
                """, session)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'type')].code", contains("REQUIRED")));
        create("""
                {"type": "QUEUE", "location": null, "coverageAreas": null}
                """, session)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'type')].code", contains("NOT_ALLOWED")));
        create("""
                {"type": "CLINIC", "location": null, "coverageAreas": null}
                """, session)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'location')].code", contains("REQUIRED")));
        create("""
                {"type": "HOME", "location": {"addressLine": "x", "wilayaCode": "16", "communeCode": "1621",
                 "point": {"lat": 36.7, "lng": 3.1}}, "coverageAreas": [{"wilayaCode": "99", "communeCodes": null},
                 {"wilayaCode": "25", "communeCodes": ["2501", "1621", "2501", "25x1"]}]}
                """, session)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'location')].code", contains("NOT_ALLOWED")))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'coverageAreas[0].wilayaCode')].code",
                        contains("NOT_ALLOWED")))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'coverageAreas[1].communeCodes[1]')].code",
                        contains("NOT_ALLOWED")))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'coverageAreas[1].communeCodes[2]')].code",
                        contains("NOT_ALLOWED")))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'coverageAreas[1].communeCodes[3]')].code",
                        contains("INVALID_FORMAT")));
        create("""
                {"type": "VIDEO", "location": null, "coverageAreas": []}
                """, session)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'coverageAreas')].code", contains("NOT_ALLOWED")));

        // no CSRF header: 403 CSRF_INVALID; a patient: 403
        send(post(OFFERINGS), CABINET.replace("CABINET", "CLINIC"), false, session)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        create(CABINET.replace("CABINET", "CLINIC"), accounts.session(accounts.create("PATIENT")))
                .andExpect(status().isForbidden());

        assertThat(offerings(d.doctorId())).as("nothing more written").isEqualTo(3);
        assertThat(ev11(d.doctorId())).isEqualTo(3);
    }

    @Test
    void t4067_oneOffering_andNotFoundForAnotherDoctorsOrAnUnknownOne() throws Exception {
        PracticeFixtures.Doctor d = fixtures.doctor("Offerone", "UROLOGY").inPerson("CABINET", "2501").create();
        PracticeFixtures.Doctor other = fixtures.doctor("Offerother", "UROLOGY").video().create();
        Cookie[] session = accounts.session(d.accountId());
        long cabinet = d.offeringIds().getFirst();
        read(OFFERINGS + "/" + cabinet, session)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(cabinet))
                .andExpect(jsonPath("$.type").value("CABINET"))
                .andExpect(jsonPath("$.live").value(true))
                .andExpect(jsonPath("$.locationSummary.label").value("Constantine"))
                .andExpect(jsonPath("$.cancellationWindow.source").value("DOCTOR"));
        read(OFFERINGS + "/" + other.offeringIds().getFirst(), session)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        read(OFFERINGS + "/999999999", session).andExpect(status().isNotFound());
        read(OFFERINGS + "/abc", session)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        read(OFFERINGS + "/" + cabinet).andExpect(status().isUnauthorized());
        read(OFFERINGS + "/" + cabinet, accounts.session(accounts.create("PATIENT"))).andExpect(status().isForbidden());
    }

    @Test
    void t4068_writesThePlace_raisesTheVersion_publishesEv11_andRefusesTheTypeAndTheOverrides() throws Exception {
        PracticeFixtures.Doctor d = fixtures.doctor("Offeredit", "UROLOGY").inPerson("CABINET", "2501").home("16")
                .create();
        Cookie[] session = accounts.session(d.accountId());
        long cabinet = d.offeringIds().get(0);
        long home = d.offeringIds().get(1);
        int version = ((Number) row(cabinet).get("version")).intValue();

        update(cabinet, """
                {"location": {"addressLine": "3 Rue Larbi Ben M'hidi", "wilayaCode": "16", "communeCode": "1601",
                 "point": {"lat": 36.77, "lng": 3.06}}, "coverageAreas": null, "slotLengthMinutes": null,
                 "price": null, "cancellationWindowHours": null, "modificationPolicy": null}
                """, session)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(cabinet))
                .andExpect(jsonPath("$.type").value("CABINET"))
                .andExpect(jsonPath("$.live").value(true))
                .andExpect(jsonPath("$.location.communeCode").value("1601"))
                .andExpect(jsonPath("$.windowCount").value(1));
        assertThat(row(cabinet)).containsEntry("wilaya_code", "16").containsEntry("commune_code", "1601")
                .containsEntry("address_line", "3 Rue Larbi Ben M'hidi");
        assertThat(((Number) row(cabinet).get("version")).intValue()).isEqualTo(version + 1);

        update(home, """
                {"location": null, "coverageAreas": [{"wilayaCode": "25", "communeCodes": ["2502"]}],
                 "slotLengthMinutes": null, "price": null, "cancellationWindowHours": null, "modificationPolicy": null}
                """, session)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.coverageAreas", hasSize(1)))
                .andExpect(jsonPath("$.coverageAreas[0].communeCodes", contains("2502")))
                .andExpect(jsonPath("$.locationSummary.label").value("Constantine"));
        assertThat(areas(home)).containsExactly("25:2502");
        assertThat(ev11(d.doctorId())).isEqualTo(2);

        // the type is fixed (an unknown field); the slot-length override waits for the depth (S9-40 A)
        update(cabinet, """
                {"type": "CLINIC", "location": {"addressLine": "x", "wilayaCode": "16", "communeCode": "1601",
                 "point": {"lat": 36.77, "lng": 3.06}}, "coverageAreas": null, "slotLengthMinutes": 30,
                 "price": null, "cancellationWindowHours": null, "modificationPolicy": null}
                """, session)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'type')].code", contains("NOT_ALLOWED")))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'slotLengthMinutes')].code", contains("NOT_ALLOWED")))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'slotLengthMinutes')].params.allowed[0]",
                        contains(nullValue())));
        update(home, """
                {"location": null, "coverageAreas": null}
                """, session)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'coverageAreas')].code", contains("REQUIRED")));
        send(put(OFFERINGS + "/" + cabinet), "{\"location\": null}", false, session)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));

        assertThat(((Number) row(cabinet).get("version")).intValue()).as("nothing more written")
                .isEqualTo(version + 1);
        assertThat(areas(home)).containsExactly("25:2502");
        assertThat(ev11(d.doctorId())).isEqualTo(2);
    }

    @Test
    void t5004_anotherDoctorsOffering_isNotFound_andUnchanged() throws Exception {
        PracticeFixtures.Doctor owner = fixtures.doctor("Offerowner", "UROLOGY").inPerson("CABINET", "2501").create();
        PracticeFixtures.Doctor intruder = fixtures.doctor("Offerintruder", "UROLOGY").create();
        long cabinet = owner.offeringIds().getFirst();
        Map<String, Object> before = row(cabinet);
        Cookie[] session = accounts.session(intruder.accountId());
        read(OFFERINGS + "/" + cabinet, session).andExpect(status().isNotFound());
        update(cabinet, """
                {"location": {"addressLine": "Ailleurs", "wilayaCode": "16", "communeCode": "1621",
                 "point": {"lat": 36.7, "lng": 3.1}}, "coverageAreas": null, "slotLengthMinutes": null,
                 "price": null, "cancellationWindowHours": null, "modificationPolicy": null}
                """, session)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        assertThat(row(cabinet)).isEqualTo(before);
        assertThat(ev11(owner.doctorId()) + ev11(intruder.doctorId())).isZero();
    }
}

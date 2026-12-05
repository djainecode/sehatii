package com.sehatii.practitioner.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.sehatii.PracticeFixtures;
import com.sehatii.WebTestBase;
import com.sehatii.WebTestSupport;
import com.sehatii.practitioner.DoctorProfileChanged;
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
 * Slice 4, D4 (slice 4 guide 0.5, section 4): T-4074 EP-074 {@code GET /api/v1/practice/consultation-types}, T-4075
 * EP-075 {@code POST}, T-4076 EP-076 {@code PUT .../{typeId}}, T-4077 EP-077 {@code POST .../{typeId}/deactivate},
 * T-4078 EP-078 {@code POST .../{typeId}/reactivate}, with T-5004's type half (another doctor's type: 404, nothing
 * changed) and T-2111's type half (no hard delete). The fixtures' doctors have a default slot length of 20 minutes.
 */
@RecordApplicationEvents
class ConsultationTypeApiTests extends WebTestBase {

    static final String TYPES = "/api/v1/practice/consultation-types";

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
        await().atMost(Duration.ofSeconds(15)).until(() -> jdbc.queryForObject("select count(*) from"
                + " public.event_publication where completion_date is null", Integer.class) == 0);
        fixtures.deleteCreated();
    }

    private ResultActions list(Cookie... cookies) throws Exception {
        MockHttpServletRequestBuilder request = get(TYPES).header(HttpHeaders.ACCEPT_LANGUAGE, "fr");
        return mvc.perform(cookies.length == 0 ? request : request.cookie(cookies));
    }

    private ResultActions send(MockHttpServletRequestBuilder request, String json, boolean csrf, Cookie... cookies)
            throws Exception {
        request = request.header(HttpHeaders.ACCEPT_LANGUAGE, "fr").contentType(MediaType.APPLICATION_JSON);
        if (json != null) {
            request = request.content(json);
        }
        if (csrf) {
            Cookie[] all = new Cookie[cookies.length + 1];
            all[0] = WebTestSupport.csrfCookie();
            System.arraycopy(cookies, 0, all, 1, cookies.length);
            return mvc.perform(request.header(WebTestSupport.CSRF_HEADER, WebTestSupport.CSRF_VALUE).cookie(all));
        }
        return mvc.perform(cookies.length == 0 ? request : request.cookie(cookies));
    }

    private ResultActions create(String json, Cookie... cookies) throws Exception {
        return send(post(TYPES), json, true, cookies);
    }

    private ResultActions update(long typeId, String json, Cookie... cookies) throws Exception {
        return send(put(TYPES + "/" + typeId), json, true, cookies);
    }

    private ResultActions act(long typeId, String action, Cookie... cookies) throws Exception {
        return send(post(TYPES + "/" + typeId + "/" + action), null, true, cookies);
    }

    private static String body(String name, Object duration, Object price, String description) {
        return "{\"name\": " + (name == null ? "null" : "\"" + name + "\"") + ", \"durationMinutes\": " + duration
                + ", \"price\": " + price + ", \"description\": "
                + (description == null ? "null" : "\"" + description + "\"") + "}";
    }

    private long ev12(long doctorId) {
        return events.stream(DoctorProfileChanged.class).filter(e -> e.doctorId() == doctorId).count();
    }

    private Map<String, Object> row(long typeId) {
        return jdbc.queryForMap("select name, duration_minutes, price, description, active, version from"
                + " practitioner.consultation_type where id = ?", typeId);
    }

    private int types(long doctorId) {
        return jdbc.queryForObject("select count(*) from practitioner.consultation_type where doctor_id = ?",
                Integer.class, doctorId);
    }

    private void slotLength(long offeringId, int minutes) {
        jdbc.update("update practitioner.offering set slot_length_override = ? where id = ?", minutes, offeringId);
    }

    @Test
    void t4074_everyType_withItsEffectivePriceOnEachActiveOffering_andTheDurationStep() throws Exception {
        PracticeFixtures.Doctor d = fixtures.doctor("Typeslist", "UROLOGY").inPerson("CABINET", "2501")
                .video(true, 1500).pricesShown(2000).type("Suivi", 40, 3000, "Contrôle")
                .type("Consultation", 20, null, null).type("Ancien", 60, null, null).create();
        long cabinet = d.offeringIds().get(0);
        long video = d.offeringIds().get(1);
        jdbc.update("update practitioner.consultation_type set active = false where id = ?", d.typeIds().get(2));
        Cookie[] session = accounts.session(d.accountId());

        list(session)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.allowedDurationStepMinutes").value(20))
                .andExpect(jsonPath("$.items", hasSize(3)))
                .andExpect(jsonPath("$.items[0].name").value("Consultation"))
                .andExpect(jsonPath("$.items[0].durationMinutes").value(20))
                .andExpect(jsonPath("$.items[0].price").isEmpty())
                .andExpect(jsonPath("$.items[0].description").isEmpty())
                .andExpect(jsonPath("$.items[0].active").value(true))
                .andExpect(jsonPath("$.items[0].effectivePrices", hasSize(2)))
                .andExpect(jsonPath("$.items[0].effectivePrices[0].offeringId").value(cabinet))
                .andExpect(jsonPath("$.items[0].effectivePrices[0].amount").value(2000))
                .andExpect(jsonPath("$.items[0].effectivePrices[0].source").value("DOCTOR"))
                .andExpect(jsonPath("$.items[0].effectivePrices[1].offeringId").value(video))
                .andExpect(jsonPath("$.items[0].effectivePrices[1].amount").value(1500))
                .andExpect(jsonPath("$.items[0].effectivePrices[1].source").value("OFFERING"))
                .andExpect(jsonPath("$.items[1].name").value("Suivi"))
                .andExpect(jsonPath("$.items[1].price").value(3000))
                .andExpect(jsonPath("$.items[1].description").value("Contrôle"))
                .andExpect(jsonPath("$.items[1].effectivePrices[0].amount").value(3000))
                .andExpect(jsonPath("$.items[1].effectivePrices[0].source").value("TYPE"))
                .andExpect(jsonPath("$.items[1].effectivePrices[1].source").value("TYPE"))
                .andExpect(jsonPath("$.items[2].name").value("Ancien"))
                .andExpect(jsonPath("$.items[2].active").value(false));

        // the step is the least common multiple of the active offerings' slot lengths (S4-41); an inactive offering
        // has no price line and no say
        slotLength(cabinet, 30);
        list(session).andExpect(jsonPath("$.allowedDurationStepMinutes").value(60));
        jdbc.update("update practitioner.offering set active = false where id = ?", cabinet);
        list(session)
                .andExpect(jsonPath("$.allowedDurationStepMinutes").value(20))
                .andExpect(jsonPath("$.items[0].effectivePrices", hasSize(1)));

        // no price anywhere: NONE, with no amount
        PracticeFixtures.Doctor plain = fixtures.doctor("Typesplain", "UROLOGY").video()
                .type("Consultation", 20, null, null).create();
        list(accounts.session(plain.accountId()))
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].effectivePrices[0].amount").isEmpty())
                .andExpect(jsonPath("$.items[0].effectivePrices[0].source").value("NONE"));

        // with no active offering, the step is 5 (the contract's multipleOf)
        PracticeFixtures.Doctor bare = fixtures.doctor("Typesbare", "UROLOGY").create();
        list(accounts.session(bare.accountId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(0)))
                .andExpect(jsonPath("$.allowedDurationStepMinutes").value(5));

        list().andExpect(status().isUnauthorized());
        list(accounts.session(accounts.create("PATIENT"))).andExpect(status().isForbidden());
    }

    @Test
    void t4075_createsAType_ev12_andEachRefusal_TYPE_DURATION_NOT_MULTIPLE_included() throws Exception {
        PracticeFixtures.Doctor d = fixtures.doctor("Typescreate", "UROLOGY").inPerson("CABINET", "2501").video()
                .create();
        long cabinet = d.offeringIds().get(0);
        Cookie[] session = accounts.session(d.accountId());
        slotLength(cabinet, 30);

        String created = create(body(" Bilan complet ", 60, 2500, " "), session)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Bilan complet"))
                .andExpect(jsonPath("$.durationMinutes").value(60))
                .andExpect(jsonPath("$.price").value(2500))
                .andExpect(jsonPath("$.description").isEmpty())
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.effectivePrices", hasSize(2)))
                .andExpect(jsonPath("$.effectivePrices[0].source").value("TYPE"))
                .andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(created, "$.id")).longValue();
        assertThat(row(id)).containsEntry("name", "Bilan complet").containsEntry("active", true);
        assertThat(ev12(d.doctorId())).as("EV-12: the types feed the card's price").isEqualTo(1);

        // not a multiple of the cabinet's 30 minutes (the video's 20 divides 40): the field error, with the offering
        create(body("Court", 40, null, null), session)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors", hasSize(1)))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("durationMinutes"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("TYPE_DURATION_NOT_MULTIPLE"))
                .andExpect(jsonPath("$.fieldErrors[0].params.offeringId").value(cabinet))
                .andExpect(jsonPath("$.fieldErrors[0].params.offeringType").value("CABINET"))
                .andExpect(jsonPath("$.fieldErrors[0].params.slotLengthMinutes").value(30));

        // the field codes
        String tooLong = "x".repeat(61);
        create("""
                {"name": "  ", "durationMinutes": 3, "price": -1, "description": "%s", "videoAllowed": true}
                """.formatted("d".repeat(201)), session)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors", hasSize(5)))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'videoAllowed')].code").value("NOT_ALLOWED"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'name')].code").value("REQUIRED"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'durationMinutes')].code").value("OUT_OF_RANGE"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'durationMinutes')].params.min").value(5))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'durationMinutes')].params.max").value(240))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'price')].code").value("OUT_OF_RANGE"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'description')].code").value("TOO_LONG"));
        create(body(tooLong, 42, 1_000_001, null), session)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors", hasSize(3)))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'name')].code").value("TOO_LONG"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'durationMinutes')].code").value("INVALID_FORMAT"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'price')].code").value("OUT_OF_RANGE"));
        create("{\"name\": \"Sans durée\"}", session)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors", hasSize(1)))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("durationMinutes"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("REQUIRED"));
        assertThat(types(d.doctorId())).isEqualTo(1);
        assertThat(ev12(d.doctorId())).isEqualTo(1);

        // no CSRF: 403 CSRF_INVALID; a patient: 403
        send(post(TYPES), body("Consultation", 60, null, null), false, session)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        create(body("Consultation", 60, null, null), accounts.session(accounts.create("PATIENT")))
                .andExpect(status().isForbidden());
        assertThat(types(d.doctorId())).isEqualTo(1);
    }

    @Test
    void t4076_editsAType_versionRaised_andAnotherDoctorsTypeIs404() throws Exception {
        PracticeFixtures.Doctor d = fixtures.doctor("Typesedit", "UROLOGY").inPerson("CABINET", "2501")
                .type("Consultation", 20, null, null).create();
        long type = d.typeIds().getFirst();
        Cookie[] session = accounts.session(d.accountId());

        update(type, body("Consultation longue", 40, 1800, "Avec bilan"), session)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(type))
                .andExpect(jsonPath("$.name").value("Consultation longue"))
                .andExpect(jsonPath("$.durationMinutes").value(40))
                .andExpect(jsonPath("$.price").value(1800))
                .andExpect(jsonPath("$.description").value("Avec bilan"));
        assertThat(row(type)).containsEntry("duration_minutes", 40).containsEntry("version", 1);
        assertThat(ev12(d.doctorId())).isEqualTo(1);

        slotLength(d.offeringIds().getFirst(), 15);
        update(type, body("Consultation longue", 50, 1800, null), session)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].code").value("TYPE_DURATION_NOT_MULTIPLE"))
                .andExpect(jsonPath("$.fieldErrors[0].params.slotLengthMinutes").value(15));

        // T-5004's type half: another doctor's type, or an unknown one, is 404 NOT_FOUND, and nothing changes
        PracticeFixtures.Doctor other = fixtures.doctor("Typesother", "UROLOGY").inPerson("CABINET", "2501").create();
        Cookie[] otherSession = accounts.session(other.accountId());
        update(type, body("Pris", 20, null, null), otherSession)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        act(type, "deactivate", otherSession).andExpect(status().isNotFound());
        act(type, "reactivate", otherSession).andExpect(status().isNotFound());
        update(Long.MAX_VALUE, body("Personne", 20, null, null), session).andExpect(status().isNotFound());
        assertThat(row(type)).containsEntry("name", "Consultation longue").containsEntry("active", true)
                .containsEntry("version", 1);
        assertThat(ev12(d.doctorId())).isEqualTo(1);
    }

    @Test
    void t4077_deactivates_appointmentsKeepTheType_noHardDelete() throws Exception {
        PracticeFixtures.Doctor d = fixtures.doctor("Typesoff", "UROLOGY").inPerson("CABINET", "2501")
                .type("Consultation", 20, null, null).create();
        long type = d.typeIds().getFirst();
        long cabinet = d.offeringIds().getFirst();
        Cookie[] session = accounts.session(d.accountId());
        long appointment = fixtures.appointmentFor(d, cabinet, "CABINET", fixtures.patient(),
                Instant.now().plus(Duration.ofDays(3)), 20, "CONFIRMED");
        jdbc.update("update scheduling.appointment set consultation_type_id = ?, consultation_type_name ="
                + " 'Consultation' where id = ?", type, appointment);

        act(type, "deactivate", session)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(type))
                .andExpect(jsonPath("$.active").value(false));
        assertThat(row(type)).as("T-2111: switched off, not deleted").containsEntry("active", false)
                .containsEntry("version", 1);
        assertThat(jdbc.queryForMap("select consultation_type_id, consultation_type_name, status from"
                + " scheduling.appointment where id = ?", appointment)).as("FR-SVC-05: the appointment keeps it")
                .containsEntry("consultation_type_id", type).containsEntry("consultation_type_name", "Consultation")
                .containsEntry("status", "CONFIRMED");
        assertThat(ev12(d.doctorId())).isEqualTo(1);

        // again: answered as it is, nothing written
        act(type, "deactivate", session).andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));
        assertThat(row(type)).containsEntry("version", 1);
        assertThat(ev12(d.doctorId())).isEqualTo(1);

        // an inactive type can still be edited
        update(type, body("Consultation", 40, null, null), session).andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));

        send(post(TYPES + "/" + type + "/deactivate"), null, false, session)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        act(type, "deactivate", accounts.session(accounts.create("PATIENT"))).andExpect(status().isForbidden());
        assertThat(types(d.doctorId())).isEqualTo(1);
    }

    @Test
    void t4078_reactivates_afterTheDurationCheckAgainstTodaysSlotLengths() throws Exception {
        PracticeFixtures.Doctor d = fixtures.doctor("Typeson", "UROLOGY").inPerson("CABINET", "2501")
                .type("Consultation", 40, null, null).create();
        long type = d.typeIds().getFirst();
        long cabinet = d.offeringIds().getFirst();
        Cookie[] session = accounts.session(d.accountId());
        jdbc.update("update practitioner.consultation_type set active = false where id = ?", type);

        act(type, "reactivate", session)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true));
        assertThat(row(type)).containsEntry("active", true).containsEntry("version", 1);
        assertThat(ev12(d.doctorId())).isEqualTo(1);

        // again: answered as it is
        act(type, "reactivate", session).andExpect(status().isOk());
        assertThat(ev12(d.doctorId())).isEqualTo(1);

        // the cabinet's slot length is now 30: 40 minutes no longer fits; the top-level 409 (no form to mark)
        act(type, "deactivate", session).andExpect(status().isOk());
        slotLength(cabinet, 30);
        act(type, "reactivate", session)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TYPE_DURATION_NOT_MULTIPLE"))
                .andExpect(jsonPath("$.fieldErrors", hasSize(0)))
                .andExpect(jsonPath("$.params.offeringId").value(cabinet))
                .andExpect(jsonPath("$.params.offeringType").value("CABINET"))
                .andExpect(jsonPath("$.params.slotLengthMinutes").value(30));
        assertThat(row(type)).containsEntry("active", false);
        assertThat(ev12(d.doctorId())).isEqualTo(2);

        send(post(TYPES + "/" + type + "/reactivate"), null, false, session)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
    }
}

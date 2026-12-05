package com.sehatii.practitioner.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sehatii.PracticeFixtures;
import com.sehatii.WebTestBase;
import com.sehatii.WebTestSupport;
import com.sehatii.practitioner.DoctorProfileChanged;
import com.sehatii.search.internal.readmodel.SearchReadModel;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.util.List;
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
 * Slice 4, D4 (slice 4 guide 0.5, section 4): T-4071 EP-071 {@code GET /api/v1/practice/services} and T-4072 EP-072
 * {@code PUT /api/v1/practice/services} (without custom labels, S9-38 A). Urology's catalog (V009) has two services:
 * UROLOGY-KIDNEY-STONES ("Consultation calculs rénaux") and UROLOGY-PROSTATE-CHECK ("Bilan prostatique").
 */
@RecordApplicationEvents
class PracticeServicesApiTests extends WebTestBase {

    static final String SERVICES = "/api/v1/practice/services";
    static final String KIDNEY = "UROLOGY-KIDNEY-STONES";
    static final String PROSTATE = "UROLOGY-PROSTATE-CHECK";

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
        jdbc.update("update directory.service set active = true where code = ?", PROSTATE);
        await().atMost(Duration.ofSeconds(15)).until(() -> jdbc.queryForObject("select count(*) from"
                + " public.event_publication where completion_date is null", Integer.class) == 0);
        fixtures.deleteCreated();
    }

    private ResultActions read(Cookie... cookies) throws Exception {
        MockHttpServletRequestBuilder request = get(SERVICES).header(HttpHeaders.ACCEPT_LANGUAGE, "fr");
        return mvc.perform(cookies.length == 0 ? request : request.cookie(cookies));
    }

    private ResultActions save(String json, boolean csrf, Cookie... cookies) throws Exception {
        MockHttpServletRequestBuilder request = put(SERVICES).header(HttpHeaders.ACCEPT_LANGUAGE, "fr")
                .contentType(MediaType.APPLICATION_JSON).content(json);
        if (csrf) {
            Cookie[] all = new Cookie[cookies.length + 1];
            all[0] = WebTestSupport.csrfCookie();
            System.arraycopy(cookies, 0, all, 1, cookies.length);
            return mvc.perform(request.header(WebTestSupport.CSRF_HEADER, WebTestSupport.CSRF_VALUE).cookie(all));
        }
        return mvc.perform(cookies.length == 0 ? request : request.cookie(cookies));
    }

    private List<String> picked(long doctorId) {
        return jdbc.queryForList("select service_code from practitioner.doctor_service where doctor_id = ? order by"
                + " service_code", String.class, doctorId);
    }

    private long ev12(long doctorId) {
        return events.stream(DoctorProfileChanged.class).filter(e -> e.doctorId() == doctorId).count();
    }

    @Test
    void t4071_theSpecialtysCatalog_byLabel_withTheDoctorsPicks_noCustomLabels_noNotice() throws Exception {
        PracticeFixtures.Doctor d = fixtures.doctor("Servicesread", "UROLOGY").inPerson("CABINET", "2501")
                .services(KIDNEY).create();

        read(accounts.session(d.accountId()))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_LANGUAGE, "fr"))
                .andExpect(jsonPath("$.specialtyCode").value("UROLOGY"))
                .andExpect(jsonPath("$.catalog", hasSize(2)))
                .andExpect(jsonPath("$.catalog[0].code").value(PROSTATE))
                .andExpect(jsonPath("$.catalog[0].label").value("Bilan prostatique"))
                .andExpect(jsonPath("$.catalog[0].selected").value(false))
                .andExpect(jsonPath("$.catalog[1].code").value(KIDNEY))
                .andExpect(jsonPath("$.catalog[1].label").value("Consultation calculs rénaux"))
                .andExpect(jsonPath("$.catalog[1].selected").value(true))
                .andExpect(jsonPath("$.customLabels", hasSize(0)))
                .andExpect(jsonPath("$.specialtyChangeNotice").isEmpty());

        // a visitor: 401; a patient: 403 (permissions 1.8: doctor own)
        read().andExpect(status().isUnauthorized());
        read(accounts.session(accounts.create("PATIENT"))).andExpect(status().isForbidden());
    }

    @Test
    void t4072_thePicksReplacedAsASet_ev12_andEachRefusal() throws Exception {
        PracticeFixtures.Doctor d = fixtures.doctor("Servicessave", "UROLOGY").inPerson("CABINET", "2501")
                .services(KIDNEY).create();
        Cookie[] session = accounts.session(d.accountId());

        save("""
                {"selectedServiceCodes": ["%s"], "customLabels": []}
                """.formatted(PROSTATE), true, session)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.catalog[0].code").value(PROSTATE))
                .andExpect(jsonPath("$.catalog[0].selected").value(true))
                .andExpect(jsonPath("$.catalog[1].selected").value(false));
        assertThat(picked(d.doctorId())).containsExactly(PROSTATE);
        assertThat(ev12(d.doctorId())).as("EV-12: services feed search (FR-SVC-04)").isEqualTo(1);

        // each refusal: 400 VALIDATION_FAILED with its field, nothing changed
        save("""
                {"selectedServiceCodes": ["NEUROLOGY-EEG", "%1$s", "%1$s", "urology", null, "NO-SUCH-SERVICE"],
                 "customLabels": [{"id": null, "text": "Lithotripsie", "catalogCode": null}], "extra": 1}
                """.formatted(KIDNEY), true, session)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors", hasSize(7)))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'extra')].code").value("NOT_ALLOWED"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'customLabels')].code").value("NOT_ALLOWED"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'selectedServiceCodes[0]')].code")
                        .value("NOT_ALLOWED"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'selectedServiceCodes[2]')].code")
                        .value("NOT_ALLOWED"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'selectedServiceCodes[3]')].code")
                        .value("INVALID_FORMAT"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'selectedServiceCodes[4]')].code").value("REQUIRED"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'selectedServiceCodes[5]')].code")
                        .value("NOT_ALLOWED"));
        save("""
                {"selectedServiceCodes": [], "customLabels": [{"id": null, "text": "Lithotripsie",
                 "catalogCode": null}]}
                """, true, session)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors", hasSize(1)))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("customLabels"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("NOT_ALLOWED"));
        save("{}", true, session)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'selectedServiceCodes')].code").value("REQUIRED"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'customLabels')].code").value("REQUIRED"));
        assertThat(picked(d.doctorId())).containsExactly(PROSTATE);
        assertThat(ev12(d.doctorId())).isEqualTo(1);

        // a picked service an admin deactivates stays listed and may be kept (FR-REF-02); once dropped, it can't
        // come back
        jdbc.update("update directory.service set active = false where code = ?", PROSTATE);
        read(session)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.catalog", hasSize(2)))
                .andExpect(jsonPath("$.catalog[?(@.code == '%s')].selected".formatted(PROSTATE)).value(true));
        save("""
                {"selectedServiceCodes": ["%s", "%s"], "customLabels": []}
                """.formatted(PROSTATE, KIDNEY), true, session).andExpect(status().isOk());
        assertThat(picked(d.doctorId())).containsExactly(KIDNEY, PROSTATE);
        save("""
                {"selectedServiceCodes": [], "customLabels": []}
                """, true, session).andExpect(status().isOk()).andExpect(jsonPath("$.catalog", hasSize(1)));
        assertThat(picked(d.doctorId())).isEmpty();
        save("""
                {"selectedServiceCodes": ["%s"], "customLabels": []}
                """.formatted(PROSTATE), true, session)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("selectedServiceCodes[0]"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("NOT_ALLOWED"));

        // no CSRF: 403 CSRF_INVALID; a patient: 403; a visitor: 401
        save("""
                {"selectedServiceCodes": ["%s"], "customLabels": []}
                """.formatted(KIDNEY), false, session)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        save("""
                {"selectedServiceCodes": [], "customLabels": []}
                """, true, accounts.session(accounts.create("PATIENT"))).andExpect(status().isForbidden());
        save("""
                {"selectedServiceCodes": [], "customLabels": []}
                """, true).andExpect(status().isUnauthorized());
        assertThat(picked(d.doctorId())).isEmpty();
    }
}

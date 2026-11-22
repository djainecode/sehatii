package com.sehatii.directory.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * T-4034, EP-034 {@code GET /api/v1/reference/suggestions} (contract 1.1; FR-SRC-01, FR-REF-04; S9-17): 200 with at
 * most 10 specialties and services whose labels (any of the three languages) or synonyms contain the typed text,
 * after V002's normalization (case, accents, Arabic letter forms); labels in the request's language; 400
 * VALIDATION_FAILED when {@code q} is missing, shorter than 2 or longer than 60; and the permission per role
 * (anyone, outside the search rate limit, S4-5).
 */
class SuggestionsApiTests extends ReferenceApiTestBase {

    private static final String PATH = "/api/v1/reference/suggestions";

    /** {@code q} as a request parameter, so MockMvc doesn't encode it a second time. */
    private static MockHttpServletRequestBuilder suggest(String q, String language, Cookie... cookies) {
        return getIn(PATH, language, cookies).param("q", q);
    }

    @Test
    void t4034_specialtiesFirst_thenServices_withTheirSpecialty() throws Exception {
        String body = mvc.perform(suggest("dent", "en"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Language", "en"))
                .andExpect(jsonPath("$.items[0].kind").value("SPECIALTY"))
                .andExpect(jsonPath("$.items[0].code").value("DENTISTRY"))
                .andExpect(jsonPath("$.items[0].label").value("Dentistry"))
                .andExpect(jsonPath("$.items[0].specialtyCode").value("DENTISTRY"))
                .andReturn().getResponse().getContentAsString();
        List<String> kinds = JsonPath.read(body, "$.items[*].kind");
        assertThat(kinds).as("Dentistry and Orthodontics, then dentistry's services, all starting with the text")
                .startsWith("SPECIALTY", "SPECIALTY").contains("SERVICE");
        List<Map<String, Object>> services = JsonPath.read(body, "$.items[?(@.kind == 'SERVICE')]");
        assertThat(services).allSatisfy(s -> assertThat(s.get("specialtyCode")).isEqualTo("DENTISTRY"));
    }

    @Test
    void t4034_synonymsAccentsAndArabicForms_labelsInTheRequestLanguage() throws Exception {
        // A Darija synonym of V009, answered in French
        mvc.perform(suggest("tbib", "fr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].code").value("GENERAL-MEDICINE"))
                .andExpect(jsonPath("$.items[0].label").value(label("SPECIALTY", "GENERAL-MEDICINE", "fr")));
        // Case and accents don't matter
        mvc.perform(suggest("PÉDIATRE", "fr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].code").value("PEDIATRICS"));
        // Arabic without the hamza finds "الأسنان", after the article
        String body = mvc.perform(suggest("اسنان", "ar"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Language", "ar"))
                .andReturn().getResponse().getContentAsString();
        List<String> codes = JsonPath.read(body, "$.items[*].code");
        assertThat(codes).contains("DENTISTRY");
        int dentistry = codes.indexOf("DENTISTRY");
        assertThat((String) JsonPath.read(body, "$.items[" + dentistry + "].label"))
                .isEqualTo(label("SPECIALTY", "DENTISTRY", "ar"));
    }

    @Test
    void t4034_atMostTen_andNothingForNoMatchOrLikeCharacters() throws Exception {
        String body = mvc.perform(suggest("me", "en")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        List<String> codes = JsonPath.read(body, "$.items[*].code");
        assertThat(codes).hasSize(10);
        for (String nothing : new String[] { "zzqx", "%%", "__", "\\\\" }) {
            mvc.perform(suggest(nothing, "en"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.items.length()").value(0));
        }
    }

    @Test
    void t4034_anInactiveSpecialtyAndItsServicesAreLeftOut() throws Exception {
        jdbc.update("update directory.specialty set active = false where code = 'DENTISTRY'");
        try {
            String body = mvc.perform(suggest("dent", "en")).andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            List<String> specialties = JsonPath.read(body, "$.items[*].specialtyCode");
            assertThat(specialties).doesNotContain("DENTISTRY");
        } finally {
            jdbc.update("update directory.specialty set active = true where code = 'DENTISTRY'");
        }
    }

    @Test
    void t4034_qIsRequired_from2To60Characters() throws Exception {
        mvc.perform(getIn(PATH, "en"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("q"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("REQUIRED"));
        mvc.perform(suggest("d", "en"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("q"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("TOO_SHORT"))
                .andExpect(jsonPath("$.fieldErrors[0].params.min").value(2));
        mvc.perform(suggest("d".repeat(61), "en"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].code").value("TOO_LONG"))
                .andExpect(jsonPath("$.fieldErrors[0].params.max").value(60));
        mvc.perform(suggest("d".repeat(60), "en")).andExpect(status().isOk());
    }

    @Test
    void t4034_anyoneMayCall() throws Exception {
        for (Map.Entry<String, Cookie[]> caller : everyCaller().entrySet()) {
            mvc.perform(suggest("dent", "en", caller.getValue()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.items[0].code").value("DENTISTRY"));
        }
    }
}

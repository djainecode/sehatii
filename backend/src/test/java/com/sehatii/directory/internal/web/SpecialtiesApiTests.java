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

/**
 * T-4032, EP-032 {@code GET /api/v1/reference/specialties} (contract 1.1; FR-REF-01, FR-DOC-13): 200 with the active
 * specialties of V009, labels in the request's language, no specific error, and the permission per role (anyone).
 */
class SpecialtiesApiTests extends ReferenceApiTestBase {

    private static final String PATH = "/api/v1/reference/specialties";

    @Test
    void t4032_theActiveSpecialties_withTheirLabelsInTheRequestLanguage() throws Exception {
        int active = jdbc.queryForObject("select count(*) from directory.specialty where active", Integer.class);
        for (String language : new String[] { "ar", "fr", "en" }) {
            String body = mvc.perform(getIn(PATH, language))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Content-Language", language))
                    .andExpect(jsonPath("$.items.length()").value(active))
                    .andReturn().getResponse().getContentAsString();
            List<String> codes = JsonPath.read(body, "$.items[*].code");
            int dentistry = codes.indexOf("DENTISTRY");
            assertThat(dentistry).isNotNegative();
            assertThat((String) JsonPath.read(body, "$.items[" + dentistry + "].label"))
                    .isEqualTo(label("SPECIALTY", "DENTISTRY", language));
        }
    }

    @Test
    void t4032_anInactiveSpecialtyIsLeftOut() throws Exception {
        jdbc.update("update directory.specialty set active = false where code = 'ALLERGOLOGY'");
        try {
            String body = mvc.perform(getIn(PATH, "en")).andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            List<String> codes = JsonPath.read(body, "$.items[*].code");
            assertThat(codes).doesNotContain("ALLERGOLOGY").contains("DENTISTRY");
        } finally {
            jdbc.update("update directory.specialty set active = true where code = 'ALLERGOLOGY'");
        }
    }

    @Test
    void t4032_anyoneMayCall() throws Exception {
        int active = jdbc.queryForObject("select count(*) from directory.specialty where active", Integer.class);
        for (Map.Entry<String, Cookie[]> caller : everyCaller().entrySet()) {
            mvc.perform(getIn(PATH, "fr", caller.getValue()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.items.length()").value(active));
        }
    }
}

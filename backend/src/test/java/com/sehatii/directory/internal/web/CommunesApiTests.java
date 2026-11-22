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
 * T-4031, EP-031 {@code GET /api/v1/reference/wilayas/{wilayaCode}/communes} (contract 1.1; FR-REF-01, FR-REF-02):
 * 200 with the active communes of an active wilaya (V009 has them for five wilayas), by label in the request's
 * language; 404 NOT_FOUND for an unknown or inactive wilaya; 400 VALIDATION_FAILED for a code that isn't two digits;
 * and the permission per role (anyone).
 */
class CommunesApiTests extends ReferenceApiTestBase {

    private static String path(String wilaya) {
        return "/api/v1/reference/wilayas/" + wilaya + "/communes";
    }

    @Test
    void t4031_theActiveCommunesOfAWilaya_byLabel() throws Exception {
        int seeded = jdbc.queryForObject("select count(*) from directory.commune where wilaya_code = '35' and active",
                Integer.class);
        assertThat(seeded).as("V009 seeds Boumerdes' communes").isPositive();
        String body = mvc.perform(getIn(path("35"), "fr"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Language", "fr"))
                .andExpect(jsonPath("$.items.length()").value(seeded))
                .andReturn().getResponse().getContentAsString();
        List<String> wilayas = JsonPath.read(body, "$.items[*].wilayaCode");
        assertThat(wilayas).containsOnly("35");
        List<String> codes = JsonPath.read(body, "$.items[*].code");
        assertThat(codes).allSatisfy(code -> assertThat(code).matches("35\\d{2}"));
        String first = codes.get(0);
        assertThat((String) JsonPath.read(body, "$.items[0].label")).isEqualTo(label("COMMUNE", first, "fr"));
        Map<String, Object> commune = JsonPath.read(body, "$.items[0]");
        assertThat(commune).containsKey("centre");
    }

    @Test
    void t4031_anInactiveCommuneIsLeftOut_andAWilayaWithoutCommunesHasAnEmptyList() throws Exception {
        String commune = jdbc.queryForObject("select min(code) from directory.commune where wilaya_code = '16'",
                String.class);
        jdbc.update("update directory.commune set active = false where code = ?", commune);
        try {
            String body = mvc.perform(getIn(path("16"), "en")).andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            List<String> codes = JsonPath.read(body, "$.items[*].code");
            assertThat(codes).isNotEmpty().doesNotContain(commune);
        } finally {
            jdbc.update("update directory.commune set active = true where code = ?", commune);
        }
        String empty = jdbc.queryForObject("select min(w.code) from directory.wilaya w where w.active and not exists"
                + " (select 1 from directory.commune c where c.wilaya_code = w.code)", String.class);
        mvc.perform(getIn(path(empty), "en"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0));
    }

    @Test
    void t4031_anUnknownOrInactiveWilayaIsNotFound() throws Exception {
        mvc.perform(getIn(path("99"), "en"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        jdbc.update("update directory.wilaya set active = false where code = '25'");
        try {
            mvc.perform(getIn(path("25"), "en"))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        } finally {
            jdbc.update("update directory.wilaya set active = true where code = '25'");
        }
    }

    @Test
    void t4031_aCodeThatIsntTwoDigitsIsAValidationError() throws Exception {
        for (String bad : new String[] { "1", "123", "ab" }) {
            mvc.perform(getIn(path(bad), "en"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                    .andExpect(jsonPath("$.fieldErrors[0].field").value("wilayaCode"))
                    .andExpect(jsonPath("$.fieldErrors[0].code").value("INVALID_FORMAT"));
        }
    }

    @Test
    void t4031_anyoneMayCall() throws Exception {
        int seeded = jdbc.queryForObject("select count(*) from directory.commune where wilaya_code = '16' and active",
                Integer.class);
        for (Map.Entry<String, Cookie[]> caller : everyCaller().entrySet()) {
            mvc.perform(getIn(path("16"), "en", caller.getValue()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.items.length()").value(seeded));
        }
    }
}

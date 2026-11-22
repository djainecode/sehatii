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
 * T-4030, EP-030 {@code GET /api/v1/reference/wilayas} (contract 1.1; FR-REF-01, FR-REF-02): 200 with the active
 * wilayas of V009, by code, labels in the request's language (CV-13), no specific error, and the permission per role
 * (anyone).
 */
class WilayasApiTests extends ReferenceApiTestBase {

    private static final String PATH = "/api/v1/reference/wilayas";

    @Test
    void t4030_theActiveWilayasByCode_withTheirLabelsAndCentres() throws Exception {
        int active = jdbc.queryForObject("select count(*) from directory.wilaya where active", Integer.class);
        String body = mvc.perform(getIn(PATH, "fr"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Language", "fr"))
                .andExpect(jsonPath("$.items.length()").value(active))
                .andExpect(jsonPath("$.items[0].code").value("01"))
                .andExpect(jsonPath("$.items[0].label").value(label("WILAYA", "01", "fr")))
                .andReturn().getResponse().getContentAsString();
        List<String> codes = JsonPath.read(body, "$.items[*].code");
        assertThat(codes).as("by code, the official order").isSorted().hasSize(69);

        // A wilaya with a centre in the seed, and one without: the key is always there (contract 1.1: required,
        // nullable).
        String withCentre = jdbc.queryForObject("select min(code) from directory.wilaya where centre_lat is not null",
                String.class);
        double lat = jdbc.queryForObject("select centre_lat from directory.wilaya where code = ?", Double.class,
                withCentre);
        int at = codes.indexOf(withCentre);
        assertThat(((Number) JsonPath.read(body, "$.items[" + at + "].centre.lat")).doubleValue()).isEqualTo(lat);
        String without = jdbc.queryForObject("select min(code) from directory.wilaya where centre_lat is null",
                String.class);
        Map<String, Object> plain = JsonPath.read(body, "$.items[" + codes.indexOf(without) + "]");
        assertThat(plain).containsKey("centre");
        assertThat(plain.get("centre")).isNull();
    }

    @Test
    void t4030_theLabelsFollowAcceptLanguage_englishWhenMissingOrUnknown() throws Exception {
        mvc.perform(getIn(PATH, "ar"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Language", "ar"))
                .andExpect(jsonPath("$.items[15].code").value("16"))
                .andExpect(jsonPath("$.items[15].label").value(label("WILAYA", "16", "ar")));
        mvc.perform(getIn(PATH, "ar-DZ,fr;q=0.8"))
                .andExpect(header().string("Content-Language", "ar"));
        for (String language : new String[] { null, "de", "xx-not a tag" }) {
            mvc.perform(getIn(PATH, language))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Content-Language", "en"))
                    .andExpect(jsonPath("$.items[15].label").value(label("WILAYA", "16", "en")));
        }
    }

    @Test
    void t4030_anInactiveWilayaIsLeftOut() throws Exception {
        jdbc.update("update directory.wilaya set active = false where code = '69'");
        try {
            String body = mvc.perform(getIn(PATH, "en")).andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            List<String> codes = JsonPath.read(body, "$.items[*].code");
            assertThat(codes).hasSize(68).doesNotContain("69");
        } finally {
            jdbc.update("update directory.wilaya set active = true where code = '69'");
        }
    }

    @Test
    void t4030_anyoneMayCall() throws Exception {
        for (Map.Entry<String, Cookie[]> caller : everyCaller().entrySet()) {
            mvc.perform(getIn(PATH, "en", caller.getValue()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.items.length()").value(69));
        }
    }
}

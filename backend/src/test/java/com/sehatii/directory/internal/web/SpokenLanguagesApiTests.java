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
 * T-4033, EP-033 {@code GET /api/v1/reference/languages} (contract 1.1; FR-REF-01): 200 with the active languages a
 * doctor can declare (V009), labels in the request's language, no specific error, and the permission per role
 * (anyone).
 */
class SpokenLanguagesApiTests extends ReferenceApiTestBase {

    private static final String PATH = "/api/v1/reference/languages";

    @Test
    void t4033_theActiveLanguages_withTheirLabels() throws Exception {
        int active = jdbc.queryForObject("select count(*) from directory.spoken_language where active", Integer.class);
        String body = mvc.perform(getIn(PATH, "ar"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Language", "ar"))
                .andExpect(jsonPath("$.items.length()").value(active))
                .andReturn().getResponse().getContentAsString();
        List<String> codes = JsonPath.read(body, "$.items[*].code");
        assertThat(codes).contains("ar", "fr", "kab");
        int kabyle = codes.indexOf("kab");
        assertThat((String) JsonPath.read(body, "$.items[" + kabyle + "].label"))
                .isEqualTo(label("LANGUAGE", "kab", "ar"));
    }

    @Test
    void t4033_anInactiveLanguageIsLeftOut() throws Exception {
        jdbc.update("update directory.spoken_language set active = false where code = 'tr'");
        try {
            String body = mvc.perform(getIn(PATH, "en")).andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            List<String> codes = JsonPath.read(body, "$.items[*].code");
            assertThat(codes).doesNotContain("tr").contains("en");
        } finally {
            jdbc.update("update directory.spoken_language set active = true where code = 'tr'");
        }
    }

    @Test
    void t4033_anyoneMayCall() throws Exception {
        int active = jdbc.queryForObject("select count(*) from directory.spoken_language where active", Integer.class);
        for (Map.Entry<String, Cookie[]> caller : everyCaller().entrySet()) {
            mvc.perform(getIn(PATH, "en", caller.getValue()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.items.length()").value(active));
        }
    }
}

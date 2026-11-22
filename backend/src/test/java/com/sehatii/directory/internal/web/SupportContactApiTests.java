package com.sehatii.directory.internal.web;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * T-4035, EP-035 {@code GET /api/v1/reference/support-contact} (contract 1.1; FR-POL-02; log 4.5): 200 with the
 * SUPPORT_EMAIL platform setting (V010), no specific error, and the permission per role (anyone).
 */
class SupportContactApiTests extends ReferenceApiTestBase {

    private static final String PATH = "/api/v1/reference/support-contact";

    @Test
    void t4035_theSupportEmailOfThePlatformSettings() throws Exception {
        String seeded = jdbc.queryForObject(
                "select value #>> '{}' from directory.platform_setting where key = 'SUPPORT_EMAIL'", String.class);
        mvc.perform(getIn(PATH, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.supportEmail").value(seeded));
        jdbc.update("update directory.platform_setting set value = '\"help@example.dz\"'::jsonb"
                + " where key = 'SUPPORT_EMAIL'");
        try {
            mvc.perform(getIn(PATH, "ar"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.supportEmail").value("help@example.dz"));
        } finally {
            jdbc.update("update directory.platform_setting set value = to_jsonb(?::text) where key = 'SUPPORT_EMAIL'",
                    seeded);
        }
    }

    @Test
    void t4035_anyoneMayCall() throws Exception {
        for (Map.Entry<String, Cookie[]> caller : everyCaller().entrySet()) {
            mvc.perform(getIn(PATH, "fr", caller.getValue()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.supportEmail").isString());
        }
    }
}

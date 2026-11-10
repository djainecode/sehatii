package com.sehatii.notification.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sehatii.TestcontainersConfiguration;
import com.sehatii.WebTestSupport;
import com.sehatii.notification.internal.sms.SimulatedSmsGateway;
import com.sehatii.shared.DevTools.Mode;
import com.sehatii.shared.SmsGateway;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/**
 * The simulated SMS panel (log 9.7; S5-20 A; FR-NTF-10; contract 1.1's EP-021 and EP-022; permissions 1.8; guide
 * section 17). The catalog's rows for these three are still in slice 1 (CN-8 candidate C8-02 moves them to S7, where
 * S7-06 A put the endpoints):
 * <ul>
 *   <li>T-4021: EP-021's success status and NOT_AUTHENTICATED, permission per role;</li>
 *   <li>T-4022: EP-022's success status, permission per role;</li>
 *   <li>T-5010: the panel only in dev and demo, behind the admin login in the demo.</li>
 * </ul>
 * The three profiles' modes are switched on the shared context through {@code WebTestSupport.MutableDevTools}: OFF
 * (test and any other profile), OPEN (dev), ADMIN (demo).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({ TestcontainersConfiguration.class, WebTestSupport.class })
class SimulatedSmsPanelTests {

    private static final String PATH = "/api/v1/dev/sms-messages";

    @Autowired
    MockMvc mvc;

    @Autowired
    WebTestSupport.Accounts accounts;

    @Autowired
    WebTestSupport.MutableDevTools devTools;

    @Autowired
    SmsGateway sms;

    @Autowired
    SimulatedSmsGateway panel;

    @BeforeEach
    void emptyPanel() {
        panel.clear();
    }

    @AfterEach
    void resetMode() {
        devTools.reset();
        panel.clear();
    }

    @Test
    void t5010_thePanelExistsOnlyInDevAndDemo() throws Exception {
        devTools.set(Mode.OFF);
        // check 1 of permissions 1.8: the path doesn't exist, whoever asks, before CSRF and before the session
        mvc.perform(get(PATH)).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mvc.perform(delete(PATH)).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
        Cookie admin = accounts.accessOnly(accounts.create("ADMIN"));
        mvc.perform(get(PATH).cookie(admin)).andExpect(status().isNotFound());

        devTools.set(Mode.OPEN);
        mvc.perform(get(PATH)).andExpect(status().isOk());

        devTools.set(Mode.ADMIN);
        mvc.perform(get(PATH)).andExpect(status().isUnauthorized());
        mvc.perform(get(PATH).cookie(admin)).andExpect(status().isOk());
    }

    @Test
    void t4021_listNewestFirstWithAfterIdAndPhoneAndItsPermissions() throws Exception {
        devTools.set(Mode.OPEN);
        sms.send("+213550000101", "Sehatii: your code is 111111. It expires in 5 minutes.");
        sms.send("+213661000202", "Sehatii: your code is 222222. It expires in 5 minutes.");
        sms.send("+213550000101", "Sehatii: your code is 333333. It expires in 5 minutes.");
        long newest = panel.newestFirst(null, null, 1).get(0).id();

        // dev: anyone, a visitor included; newest first; the four fields of SimulatedSms
        mvc.perform(get(PATH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(3)))
                .andExpect(jsonPath("$.items[0].id").value(Math.toIntExact(newest)))
                .andExpect(jsonPath("$.items[0].phone").value("+213550000101"))
                .andExpect(jsonPath("$.items[0].text").value("Sehatii: your code is 333333. It expires in 5 minutes."))
                .andExpect(jsonPath("$.items[0].at").value(org.hamcrest.Matchers.matchesPattern(
                        "\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}Z")));
        // afterId: only the newer ones (S4-60's polling); phone: only that number
        mvc.perform(get(PATH).param("afterId", Long.toString(newest - 2)))
                .andExpect(jsonPath("$.items", hasSize(2)));
        mvc.perform(get(PATH).param("afterId", Long.toString(newest))).andExpect(jsonPath("$.items", hasSize(0)));
        mvc.perform(get(PATH).param("phone", "+213661000202"))
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].text").value("Sehatii: your code is 222222. It expires in 5 minutes."));

        // the contract's 400: afterId below its minimum, or not a number
        mvc.perform(get(PATH).param("afterId", "-1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("afterId"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("OUT_OF_RANGE"));
        mvc.perform(get(PATH).param("afterId", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("afterId"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("INVALID_FORMAT"));

        // demo: 401 without a session (NOT_AUTHENTICATED, so SHR-13 sends the visitor to log in), 403 for any role
        // but the admin's
        devTools.set(Mode.ADMIN);
        mvc.perform(get(PATH))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("NOT_AUTHENTICATED"));
        mvc.perform(get(PATH).cookie(accounts.accessOnly(accounts.create("PATIENT"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mvc.perform(get(PATH).cookie(accounts.accessOnly(accounts.create("DOCTOR"))))
                .andExpect(status().isForbidden());
        mvc.perform(get(PATH).cookie(accounts.accessOnly(accounts.create("ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(3)));
    }

    @Test
    void t4021_theListKeeps500AndAnswersAtMost200() throws Exception {
        devTools.set(Mode.OPEN);
        for (int i = 0; i < SimulatedSmsGateway.KEPT + 5; i++) {
            sms.send("+213550000303", "message " + i);
        }
        assertThat(panel.newestFirst(null, null, 10_000)).hasSize(SimulatedSmsGateway.KEPT);
        mvc.perform(get(PATH).accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(SimulatedSmsController.MAX_ITEMS)))
                .andExpect(jsonPath("$.items[0].text").value("message " + (SimulatedSmsGateway.KEPT + 4)));
    }

    @Test
    void t4022_clearAndItsPermissions() throws Exception {
        devTools.set(Mode.OPEN);
        sms.send("+213550000404", "Sehatii: your code is 444444. It expires in 5 minutes.");
        // an unsafe call: the CSRF header is needed even in dev (security summary 1.2, section 3)
        mvc.perform(delete(PATH))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        mvc.perform(delete(PATH).cookie(WebTestSupport.csrfCookie())
                        .header(WebTestSupport.CSRF_HEADER, WebTestSupport.CSRF_VALUE))
                .andExpect(status().isNoContent());
        mvc.perform(get(PATH)).andExpect(jsonPath("$.items", hasSize(0)));

        devTools.set(Mode.ADMIN);
        sms.send("+213550000404", "Sehatii: your code is 555555. It expires in 5 minutes.");
        mvc.perform(delete(PATH).cookie(WebTestSupport.csrfCookie())
                        .header(WebTestSupport.CSRF_HEADER, WebTestSupport.CSRF_VALUE))
                .andExpect(status().isUnauthorized());
        long patient = accounts.create("PATIENT");
        mvc.perform(delete(PATH).cookie(accounts.accessOnly(patient), WebTestSupport.csrfCookie())
                        .header(WebTestSupport.CSRF_HEADER, WebTestSupport.CSRF_VALUE))
                .andExpect(status().isForbidden());
        long admin = accounts.create("ADMIN");
        mvc.perform(delete(PATH).cookie(accounts.accessOnly(admin), WebTestSupport.csrfCookie())
                        .header(WebTestSupport.CSRF_HEADER, WebTestSupport.CSRF_VALUE))
                .andExpect(status().isNoContent());
        assertThat(panel.newestFirst(null, null, 10)).isEmpty();
    }
}

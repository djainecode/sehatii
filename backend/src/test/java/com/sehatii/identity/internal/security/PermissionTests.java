package com.sehatii.identity.internal.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sehatii.TestcontainersConfiguration;
import com.sehatii.WebTestSupport;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/**
 * T-5009 (S5-27 A; DL-10; permissions 1.8, sections 1 to 3; security summary 1.2, section 9, item 3): the permission
 * codes of {@code identity.role_permission} are what {@code @PreAuthorize} checks, and the ownership pattern answers
 * 404 for someone else's record. Each layer refuses on its own:
 * <ul>
 *   <li>no session on a session prefix: 401 NOT_AUTHENTICATED;</li>
 *   <li>the wrong role for the prefix: 403 FORBIDDEN, from the filter chain;</li>
 *   <li>the right prefix but not the permission code: 403 FORBIDDEN, from method security;</li>
 *   <li>someone else's record: 404 NOT_FOUND, exactly like a record that doesn't exist (CV-09.2).</li>
 * </ul>
 * The "someone else's record" tests of each real resource (T-5001 to T-5008) come with their slices.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({ TestcontainersConfiguration.class, WebTestSupport.class })
class PermissionTests {

    @Autowired
    MockMvc mvc;

    @Autowired
    WebTestSupport.Accounts accounts;

    @Autowired
    WebTestSupport.ProbeService probes;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void t5009_permissionCodesFromRolePermissionAreCheckedByPreAuthorize_andOwnershipAnswers404() throws Exception {
        assertThat(jdbc.queryForObject("select count(*) from identity.role_permission", Integer.class))
                .as("V011's 22 rows (S5-27)").isEqualTo(22);

        long owner = accounts.create("PATIENT");
        long otherPatient = accounts.create("PATIENT");
        long doctor = accounts.create("DOCTOR");
        long admin = accounts.create("ADMIN");
        long note = ThreadLocalRandom.current().nextLong(1_000_000, Long.MAX_VALUE);
        probes.putNote(note, owner);
        String path = "/api/v1/patient/t-notes/" + note;

        // the owner reads it (PATIENT holds APPOINTMENT_MANAGE_OWN)
        mvc.perform(get(path).cookie(accounts.accessOnly(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.owner").value(Math.toIntExact(owner)));
        // another patient: 404, the same as a note that doesn't exist
        mvc.perform(get(path).cookie(accounts.accessOnly(otherPatient)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mvc.perform(get("/api/v1/patient/t-notes/1").cookie(accounts.accessOnly(owner)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        // a doctor on the patient prefix: 403 from the filter chain
        mvc.perform(get(path).cookie(accounts.accessOnly(doctor)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        // nobody: 401
        mvc.perform(get(path))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("NOT_AUTHENTICATED"));

        // AGENDA_VIEW: the doctor holds it, on the practice prefix and on /me
        mvc.perform(get("/api/v1/practice/t-agenda").cookie(accounts.accessOnly(doctor)))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/me/t-agenda").cookie(accounts.accessOnly(doctor)))
                .andExpect(status().isOk());
        // an admin on the practice prefix: 403 from the filter chain
        mvc.perform(get("/api/v1/practice/t-agenda").cookie(accounts.accessOnly(admin)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        // a patient on /me passes the prefix, but lacks the code: 403 from @PreAuthorize
        mvc.perform(get("/api/v1/me/t-agenda").cookie(accounts.accessOnly(owner)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }
}

package com.sehatii.identity.internal.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sehatii.WebTestBase;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import org.junit.jupiter.api.Test;

/**
 * T-4013, EP-013 {@code GET /api/v1/me/profile} (contract 1.1 {@code MyProfile}; FR-ACC-11, FR-ACC-14; OOS-57): the
 * success status for each account role, with what each role has (a patient's names, birth date and editable names; a
 * doctor's locked names; an admin with no names and no phone); no specific error; and the permission per role (any
 * account, its own profile; a visitor, an expired token or a gone account get 401 NOT_AUTHENTICATED). The
 * guest-session column comes with D4.
 */
class ProfileApiTests extends WebTestBase {

    @Test
    void t4013_aPatientSeesItsNamesBirthDateAndContact_andMayEditTheNames() throws Exception {
        long patient = accounts.create("PATIENT");
        jdbc.update("update identity.account set birth_date = date '1998-04-12', language = 'ar' where id = ?",
                patient);
        mvc.perform(profile(accounts.session(patient)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountId").value(patient))
                .andExpect(jsonPath("$.role").value("PATIENT"))
                .andExpect(jsonPath("$.email").value(accounts.emailOf(patient)))
                .andExpect(jsonPath("$.emailVerified").value(false))
                .andExpect(jsonPath("$.phone").value(accounts.phoneOf(patient)))
                .andExpect(jsonPath("$.language").value("ar"))
                .andExpect(jsonPath("$.firstName").value("Test"))
                .andExpect(jsonPath("$.familyName").value("Account"))
                .andExpect(jsonPath("$.birthDate").value("1998-04-12"))
                .andExpect(jsonPath("$.namesEditable").value(true));
    }

    @Test
    void t4013_aDoctorsNamesAreLocked_andAnAdminHasNoNamesAndNoPhone() throws Exception {
        long doctor = accounts.createWithPassword("DOCTOR");
        mvc.perform(profile(accounts.session(doctor)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("DOCTOR"))
                .andExpect(jsonPath("$.firstName").value("Test"))
                .andExpect(jsonPath("$.birthDate").isEmpty())
                .andExpect(jsonPath("$.namesEditable").value(false));

        long admin = accounts.createWithPassword("ADMIN");
        mvc.perform(profile(accounts.session(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ADMIN"))
                .andExpect(jsonPath("$.phone").isEmpty())
                .andExpect(jsonPath("$.firstName").isEmpty())
                .andExpect(jsonPath("$.familyName").isEmpty())
                .andExpect(jsonPath("$.namesEditable").value(false));
    }

    @Test
    void t4013_withoutALiveAccountSession_isNotAuthenticated() throws Exception {
        mvc.perform(get("/api/v1/me/profile"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("NOT_AUTHENTICATED"));

        Cookie[] stale = accounts.session(accounts.create("PATIENT"));
        clock.advance(Duration.ofMinutes(16));
        mvc.perform(profile(stale)).andExpect(status().isUnauthorized());
        clock.reset();

        long gone = accounts.create("PATIENT");
        Cookie[] session = accounts.session(gone);
        jdbc.update("delete from identity.refresh_token where account_id = ?", gone);
        jdbc.update("delete from identity.account where id = ?", gone);
        mvc.perform(profile(session))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("NOT_AUTHENTICATED"));
    }

    private static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder profile(
            Cookie... cookies) {
        return get("/api/v1/me/profile").cookie(cookies);
    }
}

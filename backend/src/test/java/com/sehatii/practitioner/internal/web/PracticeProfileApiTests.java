package com.sehatii.practitioner.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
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
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Slice 4, D1 (slice 4 guide 0.1, section 1): T-4060 EP-060 {@code GET /api/v1/practice/profile}, T-4061 EP-061
 * {@code PUT /api/v1/practice/profile}, T-4064 EP-064 {@code GET /api/v1/practice/setup-status}, T-4079 EP-079
 * {@code GET /api/v1/practice/policies}, and T-5008's practice half (practice endpoints as a patient, a patient
 * endpoint as a doctor: FORBIDDEN). {@code /practice/**} is DOCTOR only; the services check PRACTICE_MANAGE on the
 * caller's own profile, and a doctor account with no profile is 403 FORBIDDEN.
 */
@RecordApplicationEvents
class PracticeProfileApiTests extends WebTestBase {

    static final String PROFILE = "/api/v1/practice/profile";
    static final String SETUP = "/api/v1/practice/setup-status";
    static final String POLICIES = "/api/v1/practice/policies";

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
        fixtures.deleteCreated();
    }

    private ResultActions read(String path, Cookie... cookies) throws Exception {
        return cookies.length == 0 ? mvc.perform(get(path).header(HttpHeaders.ACCEPT_LANGUAGE, "fr"))
                : mvc.perform(get(path).header(HttpHeaders.ACCEPT_LANGUAGE, "fr").cookie(cookies));
    }

    private ResultActions write(String json, boolean csrf, Cookie... cookies) throws Exception {
        var request = put(PROFILE).header(HttpHeaders.ACCEPT_LANGUAGE, "fr").contentType(MediaType.APPLICATION_JSON)
                .content(json);
        if (csrf) {
            Cookie[] all = new Cookie[cookies.length + 1];
            all[0] = WebTestSupport.csrfCookie();
            System.arraycopy(cookies, 0, all, 1, cookies.length);
            return mvc.perform(request.header(WebTestSupport.CSRF_HEADER, WebTestSupport.CSRF_VALUE).cookie(all));
        }
        return mvc.perform(cookies.length == 0 ? request : request.cookie(cookies));
    }

    private Map<String, Object> row(long doctorId) {
        return jdbc.queryForMap("select bio_text, bio_language, public_phone, coverage_agreement, version from"
                + " practitioner.doctor_profile where id = ?", doctorId);
    }

    private List<String> languages(long doctorId) {
        return jdbc.queryForList("select language_code from practitioner.doctor_spoken_language where doctor_id = ?"
                + " order by language_code", String.class, doctorId);
    }

    private long ev12(long doctorId) {
        return events.stream(DoctorProfileChanged.class).filter(e -> e.doctorId() == doctorId).count();
    }

    /** Search's consumer runs after the commit; its publication goes before the doctor's rows are deleted. */
    private void waitForEv12(long doctorId) {
        await().atMost(Duration.ofSeconds(15)).until(() -> jdbc.queryForObject("select count(*) from"
                + " public.event_publication where event_type like '%DoctorProfileChanged' and serialized_event ~ ?",
                Integer.class, "\"doctorId\":" + doctorId + "[,}]") == 0);
    }

    @Test
    void t4060_theProfile_lockedFields_storedValues_andThePreviewOnceAnOfferingIsLive() throws Exception {
        PracticeFixtures.Doctor d = fixtures.doctor("Profilread", "UROLOGY").firstName("Amel")
                .inPerson("CABINET", "2501").bio("Urologue à Constantine.", "fr").languages("ar", "kab").create();
        read(PROFILE, accounts.session(d.accountId()))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_LANGUAGE, "fr"))
                .andExpect(jsonPath("$.doctorId").value(d.doctorId()))
                .andExpect(jsonPath("$.slug").value(d.slug()))
                .andExpect(jsonPath("$.locked.firstName").value("Amel"))
                .andExpect(jsonPath("$.locked.familyName").value("Profilread"))
                .andExpect(jsonPath("$.locked.specialty.code").value("UROLOGY"))
                .andExpect(jsonPath("$.locked.specialty.label").value("Urologie"))
                .andExpect(jsonPath("$.locked.licenceNumber").value(org.hamcrest.Matchers.startsWith("FIX-LIC-")))
                .andExpect(jsonPath("$.photoUrl").value(nullValue()))
                .andExpect(jsonPath("$.bio.text").value("Urologue à Constantine."))
                .andExpect(jsonPath("$.bio.language").value("fr"))
                .andExpect(jsonPath("$.spokenLanguageCodes", contains("ar", "kab")))
                .andExpect(jsonPath("$.publicPhone").value(nullValue()))
                .andExpect(jsonPath("$.coverageAgreement").value(false))
                .andExpect(jsonPath("$.bookingMode").value("APPOINTMENTS"))
                .andExpect(jsonPath("$.preview.slug").value(d.slug()))
                .andExpect(jsonPath("$.preview.specialtyLabel").value("Urologie"))
                .andExpect(jsonPath("$.preview.locationLine.kind").value("COMMUNE"))
                .andExpect(jsonPath("$.preview.spokenLanguages[0].code").value("ar"))
                .andExpect(jsonPath("$.preview.spokenLanguages[0].label").value("Arabe"))
                .andExpect(jsonPath("$.preview.phoneOnly").value(false));

        // a doctor whose only offering has no window isn't live: no preview yet
        PracticeFixtures.Doctor none = fixtures.doctor("Profilnone", "UROLOGY").cabinetWithoutWindow("2501").create();
        read(PROFILE, accounts.session(none.accountId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bio").value(nullValue()))
                .andExpect(jsonPath("$.preview").value(nullValue()));

        // the roles: no session 401; a patient and an admin 403 (DOCTOR only); a doctor with no profile 403 FORBIDDEN
        read(PROFILE).andExpect(status().isUnauthorized());
        read(PROFILE, accounts.session(accounts.create("PATIENT"))).andExpect(status().isForbidden());
        read(PROFILE, accounts.session(accounts.create("ADMIN"))).andExpect(status().isForbidden());
        read(PROFILE, accounts.session(accounts.create("DOCTOR")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void t4061_writesBioLanguagesAndPublicPhone_raisesTheVersion_publishesEv12_andRefusesWhatV1DoesNotEdit()
            throws Exception {
        PracticeFixtures.Doctor d = fixtures.doctor("Profilwrite", "UROLOGY").inPerson("CABINET", "2501").create();
        Cookie[] session = accounts.session(d.accountId());
        int version = ((Number) row(d.doctorId()).get("version")).intValue();

        // a landline is accepted, as typed; stored in E.164
        write("""
                {"bio": {"text": "  Consultations en arabe et en français.  ", "language": "fr"},
                 "spokenLanguageCodes": ["fr", "en", "ar"], "publicPhone": "031 92 34 56", "coverageAgreement": false}
                """, true, session)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bio.text").value("Consultations en arabe et en français."))
                .andExpect(jsonPath("$.spokenLanguageCodes", contains("ar", "en", "fr")))
                .andExpect(jsonPath("$.publicPhone").value("+21331923456"))
                .andExpect(jsonPath("$.coverageAgreement").value(false))
                .andExpect(jsonPath("$.preview.publicPhone").value("+21331923456"));
        assertThat(row(d.doctorId())).containsEntry("bio_text", "Consultations en arabe et en français.")
                .containsEntry("bio_language", "fr").containsEntry("public_phone", "+21331923456");
        assertThat(((Number) row(d.doctorId()).get("version")).intValue()).isEqualTo(version + 1);
        assertThat(languages(d.doctorId())).containsExactly("ar", "en", "fr");
        assertThat(ev12(d.doctorId())).as("EV-12 once, so search follows").isEqualTo(1);

        // the bio and the phone cleared, a mobile, one language
        write("""
                {"bio": null, "spokenLanguageCodes": ["kab"], "publicPhone": "0551 23 45 67", "coverageAgreement": false}
                """, true, session)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bio").value(nullValue()))
                .andExpect(jsonPath("$.spokenLanguageCodes", contains("kab")))
                .andExpect(jsonPath("$.publicPhone").value("+213551234567"));
        write("""
                {"bio": null, "spokenLanguageCodes": [], "publicPhone": null, "coverageAgreement": false}
                """, true, session)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.publicPhone").value(nullValue()))
                .andExpect(jsonPath("$.spokenLanguageCodes", hasSize(0)));
        assertThat(ev12(d.doctorId())).isEqualTo(3);
        int after = ((Number) row(d.doctorId()).get("version")).intValue();

        // the refusals: every problem at once, nothing written, no event
        write("""
                {"bio": {"text": "%s", "language": "de"}, "spokenLanguageCodes": ["xx", "fr", "fr", "FR"],
                 "publicPhone": "+33 1 23 45 67 89", "coverageAgreement": true}
                """.formatted("x".repeat(1001)), true, session)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'bio.text')].code", contains("TOO_LONG")))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'bio.language')].code", contains("NOT_ALLOWED")))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'spokenLanguageCodes[0]')].code",
                        contains("NOT_ALLOWED")))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'spokenLanguageCodes[2]')].code",
                        contains("NOT_ALLOWED")))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'spokenLanguageCodes[3]')].code",
                        contains("INVALID_FORMAT")))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'publicPhone')].code", contains("PHONE_NOT_ACCEPTED")))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'coverageAgreement')].code", contains("NOT_ALLOWED")))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'coverageAgreement')].params.allowed[0]")
                        .value(false))
                .andExpect(jsonPath("$.fieldErrors[*].field", not(hasItem("spokenLanguageCodes[1]"))));
        // a missing list and agreement: REQUIRED; a locked field is unknown in the body: VALIDATION_FAILED (CN4-10)
        write("""
                {"bio": null, "publicPhone": null}
                """, true, session)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'spokenLanguageCodes')].code", contains("REQUIRED")))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'coverageAgreement')].code", contains("REQUIRED")));
        write("""
                {"bio": null, "spokenLanguageCodes": [], "publicPhone": null, "coverageAgreement": false,
                 "locked": {"familyName": "Other"}}
                """, true, session)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'locked')].code", contains("NOT_ALLOWED")));
        // no CSRF header: 403 CSRF_INVALID; a patient: 403
        write("""
                {"bio": null, "spokenLanguageCodes": ["fr"], "publicPhone": null, "coverageAgreement": false}
                """, false, session)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        write("""
                {"bio": null, "spokenLanguageCodes": ["fr"], "publicPhone": null, "coverageAgreement": false}
                """, true, accounts.session(accounts.create("PATIENT")))
                .andExpect(status().isForbidden());

        assertThat(((Number) row(d.doctorId()).get("version")).intValue()).as("nothing written").isEqualTo(after);
        assertThat(languages(d.doctorId())).isEmpty();
        assertThat(ev12(d.doctorId())).isEqualTo(3);
        waitForEv12(d.doctorId());
    }

    @Test
    void t4064_theSetupChecklist_listed_theFourSteps_noPoliciesStep() throws Exception {
        PracticeFixtures.Doctor live = fixtures.doctor("Setuplive", "UROLOGY").inPerson("CABINET", "2501")
                .services("UROLOGY-PROSTATE-CHECK").create();
        read(SETUP, accounts.session(live.accountId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.listed").value(true))
                .andExpect(jsonPath("$.steps[*].key", contains("PROFILE", "OFFERING", "WINDOWS", "SERVICES")))
                .andExpect(jsonPath("$.steps[*].importance", contains("RECOMMENDED", "REQUIRED", "REQUIRED",
                        "OPTIONAL")))
                .andExpect(jsonPath("$.steps[*].done", contains(false, true, true, true)));

        PracticeFixtures.Doctor bare = fixtures.doctor("Setupbare", "UROLOGY").cabinetWithoutWindow("2501")
                .bio("Bio.", "fr").create();
        read(SETUP, accounts.session(bare.accountId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.listed").value(false))
                .andExpect(jsonPath("$.steps[*].done", contains(true, true, false, false)));

        PracticeFixtures.Doctor nothing = fixtures.doctor("Setupnone", "UROLOGY").create();
        read(SETUP, accounts.session(nothing.accountId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.listed").value(false))
                .andExpect(jsonPath("$.steps[*].done", contains(false, false, false, false)));

        read(SETUP).andExpect(status().isUnauthorized());
        read(SETUP, accounts.session(accounts.create("DOCTOR")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void t4079_thePolicies_theStoredDefaults_theAllowedValues_andThePlatformDefaults() throws Exception {
        PracticeFixtures.Doctor d = fixtures.doctor("Policyread", "UROLOGY").inPerson("CABINET", "2501").create();
        read(POLICIES, accounts.session(d.accountId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookingMode").value("APPOINTMENTS"))
                .andExpect(jsonPath("$.minimumLevel").value("GUEST"))
                .andExpect(jsonPath("$.modificationPolicy").value("FREE"))
                .andExpect(jsonPath("$.cancellationWindowHours").value(6))
                .andExpect(jsonPath("$.horizonWeeks").value(3))
                .andExpect(jsonPath("$.defaultSlotLengthMinutes").value(20))
                .andExpect(jsonPath("$.defaultPrice").value(nullValue()))
                .andExpect(jsonPath("$.priceVisibility").value("HIDDEN"))
                .andExpect(jsonPath("$.profileExposure").value("FULL_AT_BOOKING"))
                .andExpect(jsonPath("$.allowedChannels", contains("IN_APP", "EMAIL")))
                .andExpect(jsonPath("$.allowed.minimumLevel", contains("GUEST", "REGISTERED")))
                .andExpect(jsonPath("$.allowed.modificationPolicy", contains("FREE", "LOCKED")))
                .andExpect(jsonPath("$.allowed.cancellationWindowHours", contains(2, 6, 12, 24, 48)))
                .andExpect(jsonPath("$.allowed.horizonWeeks", contains(1, 2, 3, 4)))
                .andExpect(jsonPath("$.allowed.defaultSlotLengthMinutes", hasSize(23)))
                .andExpect(jsonPath("$.allowed.defaultSlotLengthMinutes[0]").value(10))
                .andExpect(jsonPath("$.allowed.priceVisibility", contains("SHOWN", "HIDDEN")))
                .andExpect(jsonPath("$.allowed.profileExposure", contains("MINIMAL", "FULL_AT_BOOKING", "FULL")))
                .andExpect(jsonPath("$.allowed.allowedChannels", contains("IN_APP", "EMAIL", "SMS")))
                .andExpect(jsonPath("$.platformDefaults.minimumLevel").value("GUEST"))
                .andExpect(jsonPath("$.platformDefaults.cancellationWindowHours").value(6))
                .andExpect(jsonPath("$.platformDefaults.defaultSlotLengthMinutes").value(20))
                .andExpect(jsonPath("$.platformDefaults.priceVisibility").value("HIDDEN"))
                .andExpect(jsonPath("$.platformDefaults.allowedChannels", contains("IN_APP", "EMAIL")));

        PracticeFixtures.Doctor sms = fixtures.doctor("Policysms", "UROLOGY").allowedSms().create();
        read(POLICIES, accounts.session(sms.accountId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.allowedChannels", contains("IN_APP", "EMAIL", "SMS")));

        read(POLICIES).andExpect(status().isUnauthorized());
        read(POLICIES, accounts.session(accounts.create("DOCTOR")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void t5008_practiceEndpointsAsAPatient_andAPatientEndpointAsADoctor_forbidden() throws Exception {
        PracticeFixtures.Doctor d = fixtures.doctor("Rolecheck", "UROLOGY").inPerson("CABINET", "2501").create();
        Cookie[] patient = accounts.session(fixtures.patient());
        for (String path : List.of(PROFILE, SETUP, POLICIES)) {
            read(path, patient).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
        }
        write("""
                {"bio": null, "spokenLanguageCodes": ["fr"], "publicPhone": null, "coverageAgreement": false}
                """, true, patient)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        read("/api/v1/patient/appointments", accounts.session(d.accountId()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        assertThat(languages(d.doctorId())).containsExactly("ar", "fr");
    }
}

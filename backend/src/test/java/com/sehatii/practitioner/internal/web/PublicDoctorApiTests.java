package com.sehatii.practitioner.internal.web;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sehatii.PracticeFixtures;
import com.sehatii.WebTestBase;
import com.sehatii.search.internal.readmodel.SearchReadModel;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * EP-101 {@code GET /api/v1/doctors/{slug}}, the doctor page (slice 6 guide 0.4, section 2): T-4101, and T-1518's
 * live half (the full profile under exposure (b), staff always). The doctors are written into practitioner's tables
 * by {@link PracticeFixtures}; EP-101 reads practitioner, not search's read model.
 */
class PublicDoctorApiTests extends WebTestBase {

    private static final String SPECIALTY = "NEUROLOGY";

    @Autowired
    private SearchReadModel readModel;

    private PracticeFixtures fixtures;

    @BeforeEach
    void fixtures() {
        fixtures = new PracticeFixtures(jdbc, accounts, readModel);
    }

    @AfterEach
    void deleteTheDoctors() {
        fixtures.deleteCreated();
    }

    @Test
    void t4101_aListedDoctorsPage_withItsCardOfferingsTypesAndPolicies() throws Exception {
        PracticeFixtures.Doctor d = fixtures.doctor("Ziani", SPECIALTY).firstName("Sara")
                .inPerson("CABINET", "2501").video().home("25", "1601").languages("ar", "kab")
                .bio("Neurologist in Constantine.", "en").coverageAgreement()
                .type("First visit", 40, null, "Examination.").type("Follow-up", 20, 3000, null).create();
        long cabinet = d.offeringIds().get(0);
        long video = d.offeringIds().get(1);
        long home = d.offeringIds().get(2);

        mvc.perform(get("/api/v1/doctors/" + d.slug()))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Language", "en"))
                .andExpect(jsonPath("$.card.slug").value(d.slug()))
                .andExpect(jsonPath("$.card.firstName").value("Sara"))
                .andExpect(jsonPath("$.card.familyName").value("Ziani"))
                .andExpect(jsonPath("$.card.specialtyLabel").value("Neurology"))
                .andExpect(jsonPath("$.card.photoUrl").value(nullValue()))
                .andExpect(jsonPath("$.card.verified").value(true))
                .andExpect(jsonPath("$.card.locationLine.kind").value("COMMUNE"))
                .andExpect(jsonPath("$.card.locationLine.label").value("Constantine"))
                .andExpect(jsonPath("$.card.spokenLanguages[1].code").value("kab"))
                .andExpect(jsonPath("$.card.spokenLanguages[1].label").value("Kabyle"))
                .andExpect(jsonPath("$.card.coverageAgreement").value(true))
                .andExpect(jsonPath("$.card.videoAvailable").value(true))
                .andExpect(jsonPath("$.card.phoneOnly").value(false))
                .andExpect(jsonPath("$.card.publicPhone").value(nullValue()))
                // exposure (b), every v1 doctor's: the full profile on the page, not indexable (A-3, S4-9)
                .andExpect(jsonPath("$.fullProfile").value(true))
                .andExpect(jsonPath("$.bio.text").value("Neurologist in Constantine."))
                .andExpect(jsonPath("$.bio.language").value("en"))
                .andExpect(jsonPath("$.indexable").value(false))
                .andExpect(jsonPath("$.offerings", hasSize(3)))
                .andExpect(jsonPath("$.offerings[0].id").value(cabinet))
                .andExpect(jsonPath("$.offerings[0].type").value("CABINET"))
                .andExpect(jsonPath("$.offerings[0].bookable").value(true))
                .andExpect(jsonPath("$.offerings[0].address.line").value("1 Rue des Tests Ziani"))
                .andExpect(jsonPath("$.offerings[0].address.wilaya.code").value("25"))
                .andExpect(jsonPath("$.offerings[0].address.wilaya.label").value("Constantine"))
                .andExpect(jsonPath("$.offerings[0].address.commune.code").value("2501"))
                .andExpect(jsonPath("$.offerings[0].address.point.lat").value(36.365))
                .andExpect(jsonPath("$.offerings[0].coverageAreas").value(nullValue()))
                .andExpect(jsonPath("$.offerings[0].slotLengthMinutes").value(20))
                .andExpect(jsonPath("$.offerings[0].price").value(nullValue()))
                .andExpect(jsonPath("$.offerings[0].cancellationWindowHours").value(6))
                .andExpect(jsonPath("$.offerings[0].modificationPolicy").value("FREE"))
                .andExpect(jsonPath("$.offerings[1].id").value(video))
                .andExpect(jsonPath("$.offerings[1].address").value(nullValue()))
                .andExpect(jsonPath("$.offerings[2].id").value(home))
                .andExpect(jsonPath("$.offerings[2].coverageAreas", hasSize(2)))
                .andExpect(jsonPath("$.offerings[2].coverageAreas[0].wilaya.code").value("16"))
                .andExpect(jsonPath("$.offerings[2].coverageAreas[0].wilaya.label").value("Algiers"))
                .andExpect(jsonPath("$.offerings[2].coverageAreas[0].communes[0].code").value("1601"))
                .andExpect(jsonPath("$.offerings[2].coverageAreas[0].communes[0].label").value("Alger Centre"))
                .andExpect(jsonPath("$.offerings[2].coverageAreas[1].wilaya.code").value("25"))
                .andExpect(jsonPath("$.offerings[2].coverageAreas[1].communes").value(nullValue()))
                // types by duration; prices hidden (BR-26), one entry per live offering
                .andExpect(jsonPath("$.consultationTypes", hasSize(2)))
                .andExpect(jsonPath("$.consultationTypes[0].name").value("Follow-up"))
                .andExpect(jsonPath("$.consultationTypes[0].durationMinutes").value(20))
                .andExpect(jsonPath("$.consultationTypes[0].description").value(nullValue()))
                .andExpect(jsonPath("$.consultationTypes[0].prices", hasSize(3)))
                .andExpect(jsonPath("$.consultationTypes[0].prices[0].offeringId").value(cabinet))
                .andExpect(jsonPath("$.consultationTypes[0].prices[0].amount").value(nullValue()))
                .andExpect(jsonPath("$.consultationTypes[1].description").value("Examination."))
                .andExpect(jsonPath("$.booking.mode").value("APPOINTMENTS"))
                .andExpect(jsonPath("$.booking.minimumLevel").value("GUEST"))
                .andExpect(jsonPath("$.booking.horizonWeeks").value(3));

        mvc.perform(get("/api/v1/doctors/" + d.slug()).header("Accept-Language", "fr"))
                .andExpect(header().string("Content-Language", "fr"))
                .andExpect(jsonPath("$.card.specialtyLabel").value("Neurologie"))
                .andExpect(jsonPath("$.offerings[2].coverageAreas[0].wilaya.label").value("Alger"));
    }

    @Test
    void t4101_publishedPricesShowTheEffectivePricePerOffering() throws Exception {
        PracticeFixtures.Doctor d = fixtures.doctor("Yahi", SPECIALTY).inPerson("CABINET", "2501")
                .video(true, 1500).pricesShown(2000).type("Follow-up", 20, 1200, null).type("First visit", 40, null,
                        null).create();
        mvc.perform(get("/api/v1/doctors/" + d.slug()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.offerings[0].price").value(2000))
                .andExpect(jsonPath("$.offerings[1].price").value(1500))
                // FR-SVC-08: the type's own price, else the offering's
                .andExpect(jsonPath("$.consultationTypes[0].prices[0].amount").value(1200))
                .andExpect(jsonPath("$.consultationTypes[0].prices[1].amount").value(1200))
                .andExpect(jsonPath("$.consultationTypes[1].prices[0].amount").value(2000))
                .andExpect(jsonPath("$.consultationTypes[1].prices[1].amount").value(1500));
    }

    @Test
    void t4101_aPhoneOnlyDoctor_inPersonLiveWithoutAWindowButNotBookable() throws Exception {
        PracticeFixtures.Doctor d = fixtures.doctor("Wahab", SPECIALTY).cabinetWithoutWindow("2501").video()
                .phoneOnly("+21331000002").create();
        mvc.perform(get("/api/v1/doctors/" + d.slug()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.card.phoneOnly").value(true))
                .andExpect(jsonPath("$.card.publicPhone").value("+21331000002"))
                .andExpect(jsonPath("$.offerings[0].type").value("CABINET"))
                .andExpect(jsonPath("$.offerings[0].bookable").value(false))
                .andExpect(jsonPath("$.offerings[1].type").value("VIDEO"))
                .andExpect(jsonPath("$.offerings[1].bookable").value(true))
                .andExpect(jsonPath("$.booking.mode").value("PHONE_ONLY"));
    }

    @Test
    void t4101_unknownSuspendedInactiveOrUnlisted_allAnswer404() throws Exception {
        PracticeFixtures.Doctor suspended = fixtures.doctor("Vali", SPECIALTY).inPerson("CABINET", "2501").create();
        accounts.suspend(suspended.accountId());
        PracticeFixtures.Doctor inactive = fixtures.doctor("Ulla", SPECIALTY).inPerson("CABINET", "2501").inactive()
                .create();
        PracticeFixtures.Doctor unlisted = fixtures.doctor("Tari", SPECIALTY).cabinetWithoutWindow("2501").create();
        for (String slug : new String[] { "no-such-doctor", suspended.slug(), inactive.slug(), unlisted.slug() }) {
            mvc.perform(get("/api/v1/doctors/" + slug))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        }
        mvc.perform(get("/api/v1/doctors/Not_A_Slug"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void t4101_permissionPerRole_underMinimalExposureOnlyStaffGetTheFullProfile() throws Exception {
        PracticeFixtures.Doctor d = fixtures.doctor("Sahli", SPECIALTY).inPerson("CABINET", "2501")
                .bio("Bio.", "fr").exposure("MINIMAL").create();
        String page = "/api/v1/doctors/" + d.slug();
        mvc.perform(get(page))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullProfile").value(false))
                .andExpect(jsonPath("$.bio").value(nullValue()))
                .andExpect(jsonPath("$.offerings", hasSize(1)))
                .andExpect(jsonPath("$.indexable").value(false));
        mvc.perform(get(page).cookie(accounts.session(accounts.create("PATIENT"))))
                .andExpect(jsonPath("$.fullProfile").value(false));
        for (String staff : new String[] { "DOCTOR", "ADMIN" }) {
            mvc.perform(get(page).cookie(accounts.session(accounts.create(staff))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.fullProfile").value(true))
                    .andExpect(jsonPath("$.bio.text").value("Bio."));
        }
        // contract 1.1 gives EP-101 a 401: an access cookie that doesn't verify is refused here (S9-24 B)
        mvc.perform(get(page).cookie(new Cookie("SEHATII_AT", "x.y.z")))
                .andExpect(status().isUnauthorized());
        // exposure (c): the full profile, indexable
        jdbc.update("update practitioner.doctor_profile set profile_exposure = 'FULL' where id = ?", d.doctorId());
        mvc.perform(get(page))
                .andExpect(jsonPath("$.fullProfile").value(true))
                .andExpect(jsonPath("$.indexable").value(true));
    }
}

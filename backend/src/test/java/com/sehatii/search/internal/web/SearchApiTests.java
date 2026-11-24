package com.sehatii.search.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sehatii.PracticeFixtures;
import com.sehatii.WebTestBase;
import com.sehatii.search.internal.readmodel.SearchReadModel;
import com.sehatii.shared.RateLimit;
import com.sehatii.shared.RateLimiter;
import jakarta.servlet.http.Cookie;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * EP-100 {@code GET /api/v1/search/doctors} (slice 6 guide 0.4, section 2): T-4100 and T-9012. Each test's doctors
 * practise Nephrology in Constantine (wilaya 25), which no other test's doctors do, so the filters see only them.
 * Each test sends from its own remote address, because the 60-per-minute bucket per IP outlives a test.
 */
class SearchApiTests extends WebTestBase {

    private static final String SPECIALTY = "NEPHROLOGY";

    @Autowired
    private SearchReadModel readModel;

    @Autowired
    private ApplicationContext context;

    @Autowired
    private RateLimiter limiter;

    private PracticeFixtures fixtures;
    private String ip;

    @BeforeEach
    void fixturesAndAnAddress() {
        fixtures = new PracticeFixtures(jdbc, accounts, readModel);
        ip = accounts.newRemoteAddress();
    }

    @AfterEach
    void deleteTheDoctors() {
        fixtures.deleteCreated();
    }

    private MockHttpServletRequestBuilder search(String... params) {
        MockHttpServletRequestBuilder request = get("/api/v1/search/doctors").with(r -> {
            r.setRemoteAddr(ip);
            return r;
        });
        for (int i = 0; i < params.length; i += 2) {
            request.param(params[i], params[i + 1]);
        }
        return request;
    }

    private PracticeFixtures.Doctor indexed(PracticeFixtures.Builder builder) {
        PracticeFixtures.Doctor d = builder.create();
        fixtures.index(d);
        return d;
    }

    @Test
    void t4100_theFiltersApply_andResultsComeInNameOrder_withTheCardsFacts() throws Exception {
        PracticeFixtures.Doctor amrani = indexed(fixtures.doctor("Amrani", SPECIALTY).firstName("Amel")
                .inPerson("CABINET", "2501").video().languages("ar", "fr").coverageAgreement());
        PracticeFixtures.Doctor benali = indexed(fixtures.doctor("Benali", SPECIALTY).firstName("Karim")
                .inPerson("CLINIC", "2506").languages("fr"));
        PracticeFixtures.Doctor cherif = indexed(fixtures.doctor("Cherif", SPECIALTY).home("25").languages("kab"));
        // Not live (FR-OFF-14): no window and not phone-only, so not listed and never in search.
        indexed(fixtures.doctor("Djebbar", SPECIALTY).cabinetWithoutWindow("2501"));

        mvc.perform(search("specialtyCode", SPECIALTY, "wilayaCode", "25"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Language", "en"))
                .andExpect(jsonPath("$.term.kind").value("SPECIALTY"))
                .andExpect(jsonPath("$.term.code").value(SPECIALTY))
                .andExpect(jsonPath("$.term.label").value("Nephrology"))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(10))
                .andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.items[0].doctor.slug").value(amrani.slug()))
                .andExpect(jsonPath("$.items[1].doctor.slug").value(benali.slug()))
                .andExpect(jsonPath("$.items[0].doctor.firstName").value("Amel"))
                .andExpect(jsonPath("$.items[0].doctor.familyName").value("Amrani"))
                .andExpect(jsonPath("$.items[0].doctor.specialtyLabel").value("Nephrology"))
                .andExpect(jsonPath("$.items[0].doctor.photoUrl").value(nullValue()))
                .andExpect(jsonPath("$.items[0].doctor.verified").value(true))
                .andExpect(jsonPath("$.items[0].doctor.locationLine.kind").value("COMMUNE"))
                .andExpect(jsonPath("$.items[0].doctor.locationLine.label").value("Constantine"))
                .andExpect(jsonPath("$.items[0].doctor.spokenLanguages[0].code").value("ar"))
                .andExpect(jsonPath("$.items[0].doctor.spokenLanguages[0].label").value("Arabic"))
                .andExpect(jsonPath("$.items[0].doctor.spokenLanguages[1].label").value("French"))
                .andExpect(jsonPath("$.items[0].doctor.coverageAgreement").value(true))
                .andExpect(jsonPath("$.items[0].doctor.videoAvailable").value(true))
                .andExpect(jsonPath("$.items[0].doctor.phoneOnly").value(false))
                .andExpect(jsonPath("$.items[0].doctor.publicPhone").value(nullValue()))
                // prices are hidden for every v1 doctor (BR-26, CN-7)
                .andExpect(jsonPath("$.items[0].price").value(nullValue()))
                // only the matching offering: the cabinet, with its pin; not the video
                .andExpect(jsonPath("$.items[0].offerings", hasSize(1)))
                .andExpect(jsonPath("$.items[0].offerings[0].id").value(amrani.offeringIds().get(0)))
                .andExpect(jsonPath("$.items[0].offerings[0].type").value("CABINET"))
                .andExpect(jsonPath("$.items[0].offerings[0].locationLine.label").value("Constantine"))
                .andExpect(jsonPath("$.items[0].offerings[0].point.lat").value(36.365))
                .andExpect(jsonPath("$.items[0].offerings[0].point.lng").value(6.6147))
                // IF-09's value (slice 6's D4; T-2013 checks the values themselves on a fixed clock)
                .andExpect(jsonPath("$.items[0].offerings[0].nextAvailableAt").value(notNullValue()))
                .andExpect(jsonPath("$.items[0].chips.offeringId").value(amrani.offeringIds().get(0)))
                .andExpect(jsonPath("$.items[0].nextAvailableAt").value(notNullValue()))
                .andExpect(jsonPath("$.items[1].doctor.locationLine.label").value("El Khroub"))
                .andExpect(jsonPath("$.items[1].doctor.videoAvailable").value(false));

        // the commune
        mvc.perform(search("specialtyCode", SPECIALTY, "wilayaCode", "25", "communeCode", "2506"))
                .andExpect(jsonPath("$.items[*].doctor.slug", containsInAnyOrder(benali.slug())));
        // home visits in the wilaya: the coverage area, and the home area as the place line
        mvc.perform(search("specialtyCode", SPECIALTY, "visitType", "HOME", "wilayaCode", "25", "communeCode", "2501"))
                .andExpect(jsonPath("$.items[*].doctor.slug", containsInAnyOrder(cherif.slug())))
                .andExpect(jsonPath("$.items[0].doctor.locationLine.kind").value("HOME_AREA"))
                .andExpect(jsonPath("$.items[0].doctor.locationLine.label").value("Constantine"))
                .andExpect(jsonPath("$.items[0].offerings[0].type").value("HOME"))
                .andExpect(jsonPath("$.items[0].offerings[0].locationLine.kind").value("HOME_AREA"))
                .andExpect(jsonPath("$.items[0].offerings[0].locationLine.label").value("Constantine"))
                .andExpect(jsonPath("$.items[0].offerings[0].point").value(nullValue()));
        // video ignores the place
        mvc.perform(search("specialtyCode", SPECIALTY, "visitType", "VIDEO", "wilayaCode", "16"))
                .andExpect(jsonPath("$.items[*].doctor.slug", containsInAnyOrder(amrani.slug())))
                .andExpect(jsonPath("$.items[0].offerings[0].type").value("VIDEO"))
                .andExpect(jsonPath("$.items[0].offerings[0].locationLine.kind").value("VIDEO"))
                .andExpect(jsonPath("$.items[0].offerings[0].locationLine.label").value(nullValue()));
        // a doctor matches if they speak any of the languages
        mvc.perform(search("specialtyCode", SPECIALTY, "wilayaCode", "25", "spokenLanguage", "ar",
                "spokenLanguage", "kab"))
                .andExpect(jsonPath("$.items[*].doctor.slug", containsInAnyOrder(amrani.slug())));
        mvc.perform(search("specialtyCode", SPECIALTY, "visitType", "HOME", "wilayaCode", "25", "spokenLanguage",
                "kab"))
                .andExpect(jsonPath("$.items[*].doctor.slug", containsInAnyOrder(cherif.slug())));
        // the coverage label
        mvc.perform(search("specialtyCode", SPECIALTY, "wilayaCode", "25", "coverageAgreement", "true"))
                .andExpect(jsonPath("$.items[*].doctor.slug", containsInAnyOrder(amrani.slug())));
        mvc.perform(search("specialtyCode", SPECIALTY, "wilayaCode", "25", "coverageAgreement", "false"))
                .andExpect(jsonPath("$.totalItems").value(2));
        // the labels follow Accept-Language
        mvc.perform(search("specialtyCode", SPECIALTY, "wilayaCode", "25", "communeCode", "2501")
                .header("Accept-Language", "fr"))
                .andExpect(header().string("Content-Language", "fr"))
                .andExpect(jsonPath("$.term.label").value("Néphrologie"))
                .andExpect(jsonPath("$.items[0].doctor.spokenLanguages[1].label").value("Français"));
    }

    @Test
    void t4100_theServiceAndPriceFilters_andThePages() throws Exception {
        PracticeFixtures.Doctor ait = indexed(fixtures.doctor("Ait", SPECIALTY).inPerson("CABINET", "2501")
                .services("NEPHROLOGY-KIDNEY-FOLLOW-UP").pricesShown(2000)
                .type("Follow-up", 20, 1200, null).type("First visit", 40, null, null));
        PracticeFixtures.Doctor bouzid = indexed(fixtures.doctor("Bouzid", SPECIALTY).inPerson("CABINET", "2501")
                .pricesShown(1500));
        PracticeFixtures.Doctor chaoui = indexed(fixtures.doctor("Chaoui", SPECIALTY).inPerson("CABINET", "2501"));

        mvc.perform(search("serviceCode", "NEPHROLOGY-KIDNEY-FOLLOW-UP", "wilayaCode", "25"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.term.kind").value("SERVICE"))
                .andExpect(jsonPath("$.term.label").value("Kidney function follow-up"))
                .andExpect(jsonPath("$.items[*].doctor.slug", containsInAnyOrder(ait.slug())))
                // a type's own price is the lowest, so the card names the type (FR-SVC-08)
                .andExpect(jsonPath("$.items[0].price.amount").value(1200))
                .andExpect(jsonPath("$.items[0].price.forType").value("Follow-up"));
        // a fee range keeps only doctors who publish prices (FR-SRC-03)
        mvc.perform(search("specialtyCode", SPECIALTY, "wilayaCode", "25", "minPrice", "1300", "maxPrice", "2000"))
                .andExpect(jsonPath("$.items[*].doctor.slug", containsInAnyOrder(bouzid.slug())))
                .andExpect(jsonPath("$.items[0].price.amount").value(1500))
                .andExpect(jsonPath("$.items[0].price.forType").value(nullValue()));
        mvc.perform(search("specialtyCode", SPECIALTY, "wilayaCode", "25", "maxPrice", "1000000"))
                .andExpect(jsonPath("$.totalItems").value(2));

        // pages: size 2, then the second page, then a page beyond the last
        mvc.perform(search("specialtyCode", SPECIALTY, "wilayaCode", "25", "size", "2"))
                .andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.items[0].doctor.slug").value(ait.slug()))
                .andExpect(jsonPath("$.items[1].doctor.slug").value(bouzid.slug()));
        mvc.perform(search("specialtyCode", SPECIALTY, "wilayaCode", "25", "size", "2", "page", "2"))
                .andExpect(jsonPath("$.page").value(2))
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].doctor.slug").value(chaoui.slug()));
        mvc.perform(search("specialtyCode", SPECIALTY, "wilayaCode", "25", "size", "2", "page", "3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(0)))
                .andExpect(jsonPath("$.totalItems").value(3));
    }

    @Test
    void t4100_bothSortsAnswer_andTheDateRangeIsBoundedToTwentyEightDays() throws Exception {
        PracticeFixtures.Doctor first = indexed(fixtures.doctor("Achour", SPECIALTY).inPerson("CABINET", "2501"));
        PracticeFixtures.Doctor second = indexed(fixtures.doctor("Brahimi", SPECIALTY).inPerson("CABINET", "2501"));
        // both have the same window, so the same value: EARLIEST breaks the tie by name, as NAME orders
        for (String sort : new String[] { "EARLIEST", "NAME" }) {
            mvc.perform(search("specialtyCode", SPECIALTY, "wilayaCode", "25", "sort", sort))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.items[0].doctor.slug").value(first.slug()))
                    .andExpect(jsonPath("$.items[1].doctor.slug").value(second.slug()));
        }
        LocalDate today = LocalDate.now(ZoneId.of("Africa/Algiers"));
        mvc.perform(search("specialtyCode", SPECIALTY, "wilayaCode", "25", "from", today.toString(), "to",
                today.plusDays(28).toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(2));
        mvc.perform(search("from", today.minusDays(1).toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("from"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("OUT_OF_RANGE"));
        mvc.perform(search("to", today.plusDays(29).toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("to"));
    }

    @Test
    void t4100_badParameters_answer400_withOneFieldErrorEach() throws Exception {
        // S9-27 A: the price sort waits for V1-D
        mvc.perform(search("sort", "PRICE"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("sort"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("NOT_ALLOWED"))
                .andExpect(jsonPath("$.fieldErrors[0].params.allowed[0]").value("EARLIEST"))
                .andExpect(jsonPath("$.fieldErrors[0].params.allowed[1]").value("NAME"));
        // both terms; HOME without a wilaya
        mvc.perform(search("specialtyCode", SPECIALTY, "serviceCode", "NEPHROLOGY-KIDNEY-FOLLOW-UP",
                "visitType", "HOME"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors", hasSize(2)))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'serviceCode')].code").value("NOT_ALLOWED"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'wilayaCode')].code").value("REQUIRED"));
        // a commune needs its wilaya
        mvc.perform(search("communeCode", "2501"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("wilayaCode"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("REQUIRED"));
        // formats, lists, ranges
        String[] eleven = new String[22];
        for (int i = 0; i < 11; i++) {
            eleven[2 * i] = "spokenLanguage";
            eleven[2 * i + 1] = "l" + (char) ('a' + i);
        }
        mvc.perform(search(eleven))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("spokenLanguage"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("OUT_OF_RANGE"))
                .andExpect(jsonPath("$.fieldErrors[0].params.max").value(10));
        mvc.perform(search("wilayaCode", "2", "visitType", "BOAT", "spokenLanguage", "FR", "specialtyCode", "x",
                "minPrice", "-1", "page", "0", "size", "51"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors", hasSize(7)))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'wilayaCode')].code").value("INVALID_FORMAT"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'visitType')].code").value("NOT_ALLOWED"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'spokenLanguage')].code").value("INVALID_FORMAT"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'specialtyCode')].code").value("INVALID_FORMAT"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'minPrice')].code").value("OUT_OF_RANGE"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'page')].params.min").value(1))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'size')].params.max").value(50));
    }

    @Test
    void t4100_sixtyPerMinutePerAddress_thenRateLimited() throws Exception {
        // The bucket refills one request per second (Bucket4j's greedy refill), so the first 429 comes after 60
        // answers plus about one per second the loop has run.
        long started = System.nanoTime();
        int answered = 0;
        int answer = 200;
        while (answer == 200 && answered < 200) {
            answer = mvc.perform(search("specialtyCode", SPECIALTY, "wilayaCode", "01")).andReturn().getResponse()
                    .getStatus();
            if (answer == 200) {
                answered++;
            }
        }
        long seconds = (System.nanoTime() - started) / 1_000_000_000L;
        assertThat(answer).as("after " + answered + " answers").isEqualTo(429);
        assertThat(answered).isBetween(60, 60 + (int) seconds + 1);

        // The refusal itself, from a fresh address whose 60 requests are taken at once through the limiter, so no
        // refill can let the next request through: RATE_LIMITED with Retry-After, and before validation
        // (permissions 1.8, section 1).
        ip = accounts.newRemoteAddress();
        for (int i = 0; i < 60; i++) {
            limiter.consume(RateLimit.SEARCH_PER_IP, ip);
        }
        mvc.perform(search("specialtyCode", SPECIALTY, "wilayaCode", "01"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"))
                .andExpect(header().exists("Retry-After"));
        mvc.perform(search("sort", "PRICE")).andExpect(status().isTooManyRequests());
        ip = accounts.newRemoteAddress();
        mvc.perform(search("specialtyCode", SPECIALTY, "wilayaCode", "01")).andExpect(status().isOk());
    }

    @Test
    void t4100_everyRoleGetsTheSameAnswer_andACookieThatDoesNotVerifyIsIgnored() throws Exception {
        PracticeFixtures.Doctor d = indexed(fixtures.doctor("Saadi", SPECIALTY).inPerson("CABINET", "2501"));
        String expected = mvc.perform(search("specialtyCode", SPECIALTY, "wilayaCode", "25"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].doctor.slug").value(d.slug()))
                .andReturn().getResponse().getContentAsString();
        for (String role : new String[] { "PATIENT", "DOCTOR", "ADMIN" }) {
            Cookie[] session = accounts.session(accounts.create(role));
            String answer = mvc.perform(search("specialtyCode", SPECIALTY, "wilayaCode", "25").cookie(session))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            assertThat(answer).as(role).isEqualTo(expected);
        }
        mvc.perform(search("specialtyCode", SPECIALTY, "wilayaCode", "25").cookie(new Cookie("SEHATII_AT", "x.y.z")))
                .andExpect(status().isOk());
    }

    /**
     * T-9012 (FR-SRC-11, NFR-REL-02): classic search works with the assistant absent. v1's code has no assistant (it's
     * ST*), so no bean of it exists, and EP-100 depends on nothing of it.
     */
    @Test
    void t9012_classicSearchWorksWithTheAssistantAbsent() throws Exception {
        assertThat(Arrays.stream(context.getBeanDefinitionNames())
                .filter(name -> name.toLowerCase().contains("assistant"))).as("assistant beans").isEmpty();
        PracticeFixtures.Doctor d = indexed(fixtures.doctor("Hamdi", SPECIALTY).inPerson("CABINET", "2501"));
        mvc.perform(search("specialtyCode", SPECIALTY, "wilayaCode", "25"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].doctor.slug").value(d.slug()));
    }
}

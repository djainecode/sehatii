package com.sehatii.search.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.jayway.jsonpath.JsonPath;
import com.sehatii.PracticeFixtures;
import com.sehatii.WebTestBase;
import com.sehatii.search.internal.readmodel.SearchReadModel;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * T-9009, search's smoke check at demo scale (NFR-PERF-01: about 60 doctors; test plan 1.2, section 5, S6-17): 60
 * Rheumatology doctors in the read model (40 in person across Constantine's 12 communes, 10 by video, 10 home visits
 * in the wilaya), then searches with every kind of filter, each answering 200, with the right total, within 500 ms.
 * The 500 ms is NFR-PERF-02's search target; here there's one user, not 200 (the benchmark, T-9010, is step 10's).
 * It prints one line with the timings for the evidence.
 */
class SearchSmokeTests extends WebTestBase {

    private static final String SPECIALTY = "RHEUMATOLOGY";
    private static final long LIMIT_MS = 500;

    @Autowired
    private SearchReadModel readModel;

    private PracticeFixtures fixtures;

    @AfterEach
    void deleteTheDoctors() {
        if (fixtures != null) {
            fixtures.deleteCreated();
        }
    }

    @Test
    void t9009_searchAtDemoScale_sixtyDoctors() throws Exception {
        fixtures = new PracticeFixtures(jdbc, accounts, readModel);
        int inCommune2501 = 0;
        int speaksKabyle = 0;
        for (int i = 0; i < 60; i++) {
            PracticeFixtures.Builder b = fixtures.doctor(String.format("Smoke%02d", i), SPECIALTY);
            if (i < 40) {
                String commune = String.format("25%02d", 1 + i % 12);
                b.inPerson(i % 2 == 0 ? "CABINET" : "CLINIC", commune);
                inCommune2501 += commune.equals("2501") ? 1 : 0;
            } else if (i < 50) {
                b.video();
            } else {
                b.home("25");
            }
            if (i % 3 == 0) {
                b.languages("ar", "kab");
                speaksKabyle += i < 40 ? 1 : 0;
            }
            fixtures.index(b.create());
        }

        String ip = accounts.newRemoteAddress();
        List<Long> timings = new ArrayList<>();
        call(ip, null, "wilayaCode", "25"); // warm-up, not counted
        record(timings, ip, 40, "wilayaCode", "25");
        for (int page = 1; page <= 4; page++) {
            record(timings, ip, 40, "wilayaCode", "25", "page", String.valueOf(page));
        }
        record(timings, ip, 40, "wilayaCode", "25", "size", "50");
        record(timings, ip, inCommune2501, "wilayaCode", "25", "communeCode", "2501");
        record(timings, ip, 10, "visitType", "VIDEO");
        record(timings, ip, 10, "visitType", "HOME", "wilayaCode", "25");
        record(timings, ip, speaksKabyle, "wilayaCode", "25", "spokenLanguage", "kab");
        record(timings, ip, 40, "wilayaCode", "25", "sort", "NAME");
        record(timings, ip, 0, "wilayaCode", "25", "coverageAgreement", "true");
        for (int i = 0; i < 8; i++) {
            record(timings, ip, 40, "wilayaCode", "25", "page", String.valueOf(1 + i % 4));
        }

        List<Long> sorted = new ArrayList<>(timings);
        Collections.sort(sorted);
        long max = sorted.getLast();
        long median = sorted.get(sorted.size() / 2);
        System.out.println("T-9009: 60 doctors, " + timings.size() + " searches, median " + median + " ms, max " + max
                + " ms (limit " + LIMIT_MS + " ms)");
        assertThat(max).as("the slowest search, in ms").isLessThan(LIMIT_MS);
    }

    private void record(List<Long> timings, String ip, int expectedTotal, String... params) throws Exception {
        long started = System.nanoTime();
        MockHttpServletResponse response = call(ip, expectedTotal, params);
        timings.add((System.nanoTime() - started) / 1_000_000);
        assertThat(response.getStatus()).isEqualTo(200);
    }

    private MockHttpServletResponse call(String ip, Integer expectedTotal, String... params) throws Exception {
        MockHttpServletRequestBuilder request = get("/api/v1/search/doctors").param("specialtyCode", SPECIALTY)
                .with(r -> {
                    r.setRemoteAddr(ip);
                    return r;
                });
        for (int i = 0; i < params.length; i += 2) {
            request.param(params[i], params[i + 1]);
        }
        MockHttpServletResponse response = mvc.perform(request).andReturn().getResponse();
        if (expectedTotal != null) {
            Integer total = JsonPath.read(response.getContentAsString(), "$.totalItems");
            assertThat(total).as(String.join(" ", params)).isEqualTo(expectedTotal);
        }
        return response;
    }
}

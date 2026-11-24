package com.sehatii.search.internal.web;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sehatii.PracticeFixtures;
import com.sehatii.WebTestBase;
import com.sehatii.search.internal.readmodel.SearchReadModel;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * T-2013 (SQ-13): EP-100 sorted by earliest, with each card's next-available value, its chips and each offering's
 * first start, from IF-09 (S5-33 A). The clock is fixed at Monday 6 January 2031, 07:00 in Algiers; the lead time is
 * V010's 60 minutes, so the first bookable start is 08:00. Every doctor practises Nephrology in Constantine
 * (wilaya 25), with 09:00 to 12:00 windows, 20-minute slots and a 3-week horizon (to Sunday 26 January):
 * <ul>
 *   <li>Zeroual: Mondays, so Monday the 6th at 09:00;</li>
 *   <li>Brahimi: Tuesdays, with 40- and 60-minute types, so the 40-minute type, Tuesday the 7th at 09:00;</li>
 *   <li>Cherif: Tuesdays, so the same start as Brahimi, after him by name;</li>
 *   <li>Amrani: Wednesdays, so Wednesday the 8th at 09:00;</li>
 *   <li>Dahmani: Mondays, with the 6th fully booked, so Monday the 13th at 09:00;</li>
 *   <li>Benali: phone-only, with a cabinet and no window: no bookable offering, so no value, last.</li>
 * </ul>
 */
class SearchEarliestTests extends WebTestBase {

    private static final ZoneId ALGIERS = ZoneId.of("Africa/Algiers");
    private static final LocalDate MONDAY = LocalDate.of(2031, 1, 6);
    private static final String SPECIALTY = "NEPHROLOGY";

    @Autowired
    private SearchReadModel readModel;

    private PracticeFixtures fixtures;
    private String ip;
    private PracticeFixtures.Doctor zeroual;
    private PracticeFixtures.Doctor brahimi;
    private PracticeFixtures.Doctor cherif;
    private PracticeFixtures.Doctor amrani;
    private PracticeFixtures.Doctor dahmani;
    private PracticeFixtures.Doctor benali;

    private static String utc(LocalDate date, String localTime) {
        return date.atTime(LocalTime.parse(localTime)).atZone(ALGIERS).toInstant().toString();
    }

    @BeforeEach
    void sixDoctorsAndMondayMorning() {
        fixtures = new PracticeFixtures(jdbc, accounts, readModel);
        ip = accounts.newRemoteAddress();
        zeroual = fixtures.doctor("Zeroual", SPECIALTY).inPerson("CABINET", "2501").windowDays(1).create();
        brahimi = fixtures.doctor("Brahimi", SPECIALTY).inPerson("CABINET", "2501").windowDays(2)
                .type("First visit", 60, null, null).type("Follow-up", 40, null, null).create();
        cherif = fixtures.doctor("Cherif", SPECIALTY).inPerson("CABINET", "2501").windowDays(2).create();
        amrani = fixtures.doctor("Amrani", SPECIALTY).inPerson("CABINET", "2501").windowDays(3).create();
        dahmani = fixtures.doctor("Dahmani", SPECIALTY).inPerson("CABINET", "2501").windowDays(1).create();
        benali = fixtures.doctor("Benali", SPECIALTY).cabinetWithoutWindow("2501").phoneOnly("+21331000003").create();
        fixtures.occupy(dahmani, dahmani.offeringIds().get(0),
                MONDAY.atTime(9, 0).atZone(ALGIERS).toInstant(), 180);
        for (PracticeFixtures.Doctor d : new PracticeFixtures.Doctor[] { zeroual, brahimi, cherif, amrani, dahmani,
                benali }) {
            fixtures.index(d);
        }
        clock.fixAt(MONDAY.atTime(7, 0).atZone(ALGIERS).toInstant());
    }

    @AfterEach
    void deleteTheDoctors() {
        fixtures.deleteCreated();
    }

    private ResultActions search(String... params) throws Exception {
        MockHttpServletRequestBuilder request = get("/api/v1/search/doctors").param("specialtyCode", SPECIALTY)
                .param("wilayaCode", "25").with(r -> {
                    r.setRemoteAddr(ip);
                    return r;
                });
        for (int i = 0; i < params.length; i += 2) {
            request.param(params[i], params[i + 1]);
        }
        return mvc.perform(request);
    }

    @Test
    void t2013_earliestFirst_withTheValueChipsAndOfferingStarts_thenTheDoctorsWithoutAValue() throws Exception {
        search()
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(6))
                .andExpect(jsonPath("$.items[0].doctor.slug").value(zeroual.slug()))
                .andExpect(jsonPath("$.items[1].doctor.slug").value(brahimi.slug()))
                .andExpect(jsonPath("$.items[2].doctor.slug").value(cherif.slug()))
                .andExpect(jsonPath("$.items[3].doctor.slug").value(amrani.slug()))
                .andExpect(jsonPath("$.items[4].doctor.slug").value(dahmani.slug()))
                .andExpect(jsonPath("$.items[5].doctor.slug").value(benali.slug()))
                // Zeroual: no type, so the slot length; nine 20-minute starts from 09:00 to 11:40
                .andExpect(jsonPath("$.items[0].nextAvailableAt").value(utc(MONDAY, "09:00")))
                .andExpect(jsonPath("$.items[0].chips.consultationType").value(nullValue()))
                .andExpect(jsonPath("$.items[0].chips.offeringId").value(zeroual.offeringIds().get(0)))
                .andExpect(jsonPath("$.items[0].chips.firstDay.date").value("2031-01-06"))
                .andExpect(jsonPath("$.items[0].chips.firstDay.startsAt", hasSize(9)))
                .andExpect(jsonPath("$.items[0].chips.firstDay.startsAt[8]").value(utc(MONDAY, "11:40")))
                .andExpect(jsonPath("$.items[0].offerings[0].nextAvailableAt").value(utc(MONDAY, "09:00")))
                // Brahimi: the shortest type, 40 minutes on the 20-minute grid, eight starts to 11:20
                .andExpect(jsonPath("$.items[1].nextAvailableAt").value(utc(MONDAY.plusDays(1), "09:00")))
                .andExpect(jsonPath("$.items[1].chips.consultationType.id").value(brahimi.typeIds().get(1)))
                .andExpect(jsonPath("$.items[1].chips.consultationType.name").value("Follow-up"))
                .andExpect(jsonPath("$.items[1].chips.consultationType.durationMinutes").value(40))
                .andExpect(jsonPath("$.items[1].chips.firstDay.startsAt", hasSize(8)))
                .andExpect(jsonPath("$.items[2].nextAvailableAt").value(utc(MONDAY.plusDays(1), "09:00")))
                .andExpect(jsonPath("$.items[3].nextAvailableAt").value(utc(MONDAY.plusDays(2), "09:00")))
                // Dahmani: the 6th is taken, so the next Monday
                .andExpect(jsonPath("$.items[4].nextAvailableAt").value(utc(MONDAY.plusDays(7), "09:00")))
                .andExpect(jsonPath("$.items[4].chips.firstDay.date").value("2031-01-13"))
                // Benali: phone-only, no value; the cabinet still shows, with no start
                .andExpect(jsonPath("$.items[5].nextAvailableAt").value(nullValue()))
                .andExpect(jsonPath("$.items[5].chips").value(nullValue()))
                .andExpect(jsonPath("$.items[5].offerings[0].type").value("CABINET"))
                .andExpect(jsonPath("$.items[5].offerings[0].nextAvailableAt").value(nullValue()));
        // EARLIEST is the default: the same order when sent
        search("sort", "EARLIEST")
                .andExpect(jsonPath("$.items[0].doctor.slug").value(zeroual.slug()))
                .andExpect(jsonPath("$.items[5].doctor.slug").value(benali.slug()));
    }

    @Test
    void t2013_theDateRangeBoundsTheValue_notTheResults() throws Exception {
        // Wednesday the 8th only: Amrani alone has a value; the others follow by name
        search("from", "2031-01-08", "to", "2031-01-08")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(6))
                .andExpect(jsonPath("$.items[0].doctor.slug").value(amrani.slug()))
                .andExpect(jsonPath("$.items[0].chips.firstDay.date").value("2031-01-08"))
                .andExpect(jsonPath("$.items[1].doctor.slug").value(benali.slug()))
                .andExpect(jsonPath("$.items[1].nextAvailableAt").value(nullValue()))
                .andExpect(jsonPath("$.items[2].doctor.slug").value(brahimi.slug()))
                .andExpect(jsonPath("$.items[3].doctor.slug").value(cherif.slug()))
                .andExpect(jsonPath("$.items[4].doctor.slug").value(dahmani.slug()))
                .andExpect(jsonPath("$.items[5].doctor.slug").value(zeroual.slug()))
                .andExpect(jsonPath("$.items[5].nextAvailableAt").value(nullValue()));
        // from Monday the 13th, with no end: Dahmani and Zeroual tie at 09:00, by name
        search("from", "2031-01-13")
                .andExpect(jsonPath("$.items[0].doctor.slug").value(dahmani.slug()))
                .andExpect(jsonPath("$.items[0].nextAvailableAt").value(utc(MONDAY.plusDays(7), "09:00")))
                .andExpect(jsonPath("$.items[1].doctor.slug").value(zeroual.slug()))
                .andExpect(jsonPath("$.items[1].nextAvailableAt").value(utc(MONDAY.plusDays(7), "09:00")))
                .andExpect(jsonPath("$.items[2].doctor.slug").value(brahimi.slug()))
                .andExpect(jsonPath("$.items[3].doctor.slug").value(cherif.slug()))
                .andExpect(jsonPath("$.items[4].doctor.slug").value(amrani.slug()))
                .andExpect(jsonPath("$.items[5].doctor.slug").value(benali.slug()));
    }

    @Test
    void t2013_theNameSortComputesThePageOnly_earliestPages_andTheRangeIsChecked() throws Exception {
        search("sort", "NAME", "size", "2")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(6))
                .andExpect(jsonPath("$.totalPages").value(3))
                .andExpect(jsonPath("$.items[0].doctor.slug").value(amrani.slug()))
                .andExpect(jsonPath("$.items[0].nextAvailableAt").value(utc(MONDAY.plusDays(2), "09:00")))
                .andExpect(jsonPath("$.items[1].doctor.slug").value(benali.slug()))
                .andExpect(jsonPath("$.items[1].nextAvailableAt").value(nullValue()));
        search("size", "2", "page", "2")
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andExpect(jsonPath("$.items[0].doctor.slug").value(cherif.slug()))
                .andExpect(jsonPath("$.items[1].doctor.slug").value(amrani.slug()));
        search("size", "2", "page", "4")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(0)));
        // today to today + 28 days (contract 1.1), and the end not before the start
        search("from", "2031-01-05")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("from"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("OUT_OF_RANGE"))
                .andExpect(jsonPath("$.fieldErrors[0].params.min").value("2031-01-06"))
                .andExpect(jsonPath("$.fieldErrors[0].params.max").value("2031-02-03"));
        search("to", "2031-02-04")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("to"))
                .andExpect(jsonPath("$.fieldErrors[0].params.max").value("2031-02-03"));
        search("from", "2031-01-10", "to", "2031-01-09")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("to"))
                .andExpect(jsonPath("$.fieldErrors[0].params.min").value("2031-01-10"));
    }
}

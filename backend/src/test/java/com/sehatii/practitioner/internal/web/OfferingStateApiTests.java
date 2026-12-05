package com.sehatii.practitioner.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sehatii.PracticeFixtures;
import com.sehatii.WebTestBase;
import com.sehatii.WebTestSupport;
import com.sehatii.practitioner.AvailabilityChanged;
import com.sehatii.search.internal.readmodel.SearchReadModel;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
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
 * Slice 4, D3 (slice 4 guide 0.4, section 3): T-4069 EP-069 {@code POST /api/v1/practice/offerings/{offeringId}/
 * deactivate}, T-4070 EP-070 {@code POST /api/v1/practice/offerings/{offeringId}/reactivate}, and T-2111's offering
 * half (no hard delete: a deactivated offering and its windows stay, switched off). The guard's own tests, with real
 * bookings and the race, are {@code OfferingGuardTests} (T-3013, T-3014).
 */
@RecordApplicationEvents
class OfferingStateApiTests extends WebTestBase {

    static final String OFFERINGS = "/api/v1/practice/offerings";
    static final Instant NOW = Instant.parse("2027-01-04T08:00:00Z");     // a Monday, 09:00 in Algiers

    @Autowired
    SearchReadModel readModel;

    @Autowired
    ApplicationEvents events;

    private PracticeFixtures fixtures;

    @BeforeEach
    void fixtures() {
        fixtures = new PracticeFixtures(jdbc, accounts, readModel);
        clock.fixAt(NOW);
    }

    @AfterEach
    void deleteTheDoctors() {
        await().atMost(Duration.ofSeconds(15)).until(() -> jdbc.queryForObject("select count(*) from"
                + " public.event_publication where completion_date is null", Integer.class) == 0);
        fixtures.deleteCreated();
    }

    private ResultActions act(long offeringId, String action, boolean csrf, Cookie... cookies) throws Exception {
        var request = post(OFFERINGS + "/" + offeringId + "/" + action).header(HttpHeaders.ACCEPT_LANGUAGE, "fr")
                .contentType(MediaType.APPLICATION_JSON);
        if (csrf) {
            Cookie[] all = new Cookie[cookies.length + 1];
            all[0] = WebTestSupport.csrfCookie();
            System.arraycopy(cookies, 0, all, 1, cookies.length);
            return mvc.perform(request.header(WebTestSupport.CSRF_HEADER, WebTestSupport.CSRF_VALUE).cookie(all));
        }
        return mvc.perform(cookies.length == 0 ? request : request.cookie(cookies));
    }

    private long ev11(long doctorId) {
        return events.stream(AvailabilityChanged.class).filter(e -> e.doctorId() == doctorId).count();
    }

    private List<Boolean> windows(long offeringId) {
        return jdbc.queryForList("select active from practitioner.availability_window where offering_id = ? order by"
                + " id", Boolean.class, offeringId);
    }

    private boolean active(long offeringId) {
        return jdbc.queryForObject("select active from practitioner.offering where id = ?", Boolean.class,
                offeringId);
    }

    @Test
    void t4069_deactivates_switchesItsWindowsOff_publishesEv11_andRefusesWhileFutureAppointmentsExist()
            throws Exception {
        PracticeFixtures.Doctor d = fixtures.doctor("Offeroff", "UROLOGY").inPerson("CABINET", "2501")
                .windowDays(1, 2, 3).create();
        Cookie[] session = accounts.session(d.accountId());
        long cabinet = d.offeringIds().getFirst();
        // a past appointment (ended) and a cancelled future one don't block (FR-OFF-10: future, occupying)
        long patient = fixtures.patient();
        fixtures.appointmentFor(d, cabinet, "CABINET", patient, NOW.minus(Duration.ofDays(2)), 20, "COMPLETED");
        fixtures.appointmentFor(d, cabinet, "CABINET", patient, NOW.plus(Duration.ofDays(1)), 20,
                "CANCELLED_BY_PATIENT");

        act(cabinet, "deactivate", true, session)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(cabinet))
                .andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.live").value(false))
                .andExpect(jsonPath("$.notLiveReason").value("INACTIVE"))
                .andExpect(jsonPath("$.windowCount").value(0))
                .andExpect(jsonPath("$.locationSummary.label").value("Constantine"));
        assertThat(active(cabinet)).isFalse();
        assertThat(windows(cabinet)).as("CN3-01: switched off, not deleted (T-2111)").containsExactly(false, false,
                false);
        assertThat(ev11(d.doctorId())).as("EV-11 once, so search follows").isEqualTo(1);

        // again: answered as it is, nothing written
        act(cabinet, "deactivate", true, session).andExpect(status().isOk()).andExpect(jsonPath("$.active")
                .value(false));
        assertThat(ev11(d.doctorId())).isEqualTo(1);

        // a future occupying appointment: 409 with the count and the first local date (RV-06), nothing changed
        PracticeFixtures.Doctor busy = fixtures.doctor("Offerbusy", "UROLOGY").inPerson("CABINET", "2501").create();
        long busyCabinet = busy.offeringIds().getFirst();
        fixtures.occupy(busy, busyCabinet, Instant.parse("2027-01-12T08:00:00Z"), 20);
        fixtures.occupy(busy, busyCabinet, Instant.parse("2027-01-05T23:30:00Z"), 20);   // 00:30 on the 6th in Algiers
        act(busyCabinet, "deactivate", true, accounts.session(busy.accountId()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("OFFERING_HAS_FUTURE_APPOINTMENTS"))
                .andExpect(jsonPath("$.params.offeringId").value(busyCabinet))
                .andExpect(jsonPath("$.params.count").value(2))
                .andExpect(jsonPath("$.params.firstDate").value("2027-01-06"));
        assertThat(active(busyCabinet)).isTrue();
        assertThat(windows(busyCabinet)).containsExactly(true);
        assertThat(ev11(busy.doctorId())).isZero();

        // another doctor's: 404; no CSRF: 403 CSRF_INVALID; a patient: 403; no session: 401
        act(busyCabinet, "deactivate", true, session)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        act(busyCabinet, "deactivate", false, accounts.session(busy.accountId()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        act(busyCabinet, "deactivate", true, accounts.session(accounts.create("PATIENT")))
                .andExpect(status().isForbidden());
        act(busyCabinet, "deactivate", true).andExpect(status().isUnauthorized());
        assertThat(active(busyCabinet)).isTrue();
    }

    @Test
    void t4070_reactivates_itsWindowsStayOff_andRefusesASecondActiveOfTheType() throws Exception {
        PracticeFixtures.Doctor d = fixtures.doctor("Offeron", "UROLOGY").inPerson("CABINET", "2501")
                .windowDays(1, 2).video().create();
        Cookie[] session = accounts.session(d.accountId());
        long cabinet = d.offeringIds().get(0);
        long video = d.offeringIds().get(1);
        act(cabinet, "deactivate", true, session).andExpect(status().isOk());

        act(cabinet, "reactivate", true, session)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.live").value(false))
                .andExpect(jsonPath("$.notLiveReason").value("NO_WINDOW"))
                .andExpect(jsonPath("$.windowCount").value(0));
        assertThat(active(cabinet)).isTrue();
        assertThat(windows(cabinet)).as("CN3-01: the doctor adds them again").containsExactly(false, false);
        assertThat(ev11(d.doctorId())).isEqualTo(2);

        // an active one: answered as it is
        act(video, "reactivate", true, session).andExpect(status().isOk()).andExpect(jsonPath("$.active")
                .value(true));
        assertThat(ev11(d.doctorId())).isEqualTo(2);

        // another active offering of the type: 409 OFFERING_TYPE_EXISTS, nothing changed
        act(cabinet, "deactivate", true, session).andExpect(status().isOk());
        long other = jdbc.queryForObject("insert into practitioner.offering (doctor_id, type, address_line,"
                + " wilaya_code, commune_code, lat, lng) values (?, 'CABINET', 'Autre cabinet', '25', '2501', 36.36,"
                + " 6.61) returning id", Long.class, d.doctorId());
        act(cabinet, "reactivate", true, session)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("OFFERING_TYPE_EXISTS"))
                .andExpect(jsonPath("$.params.type").value("CABINET"));
        assertThat(active(cabinet)).isFalse();
        assertThat(active(other)).isTrue();
        assertThat(ev11(d.doctorId())).isEqualTo(3);

        // another doctor's: 404; no CSRF: 403
        PracticeFixtures.Doctor stranger = fixtures.doctor("Offerstranger", "UROLOGY").create();
        act(cabinet, "reactivate", true, accounts.session(stranger.accountId()))
                .andExpect(status().isNotFound());
        act(cabinet, "reactivate", false, session)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        assertThat(jdbc.queryForObject("select count(*) from practitioner.offering where doctor_id = ?",
                Integer.class, d.doctorId())).as("no hard delete (T-2111)").isEqualTo(3);
    }
}

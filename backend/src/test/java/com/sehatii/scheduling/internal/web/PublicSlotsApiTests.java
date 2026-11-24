package com.sehatii.scheduling.internal.web;

import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sehatii.WebTestBase;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * EP-102 and EP-103, the public slot lists (slice 6 guide 0.2, section 1): T-4102, T-4103, T-1506 and T-6012. The
 * clock is set to Monday 6 January 2031, 07:00 in Algeria, so the 60-minute lead time (V010) leaves every start
 * from 08:00. The doctor: a 20-minute grid, a one-week horizon (the last bookable date is Sunday the 12th), windows
 * from 09:00 to 12:00 on Mondays and Wednesdays, and types of 20 and 40 minutes.
 */
class PublicSlotsApiTests extends WebTestBase {

    private static final ZoneId ALGIERS = ZoneId.of("Africa/Algiers");
    private static final LocalDate MONDAY = LocalDate.of(2031, 1, 6);

    private SlotDoctors doctors;
    private SlotDoctors.Doctor doctor;

    @BeforeEach
    void aDoctorAndAClock() {
        doctors = new SlotDoctors(jdbc, accounts);
        doctor = doctors.create(20, 1, "09:00", "12:00", List.of(1, 3), 20, 40);
        clock.fixAt(at(MONDAY, "07:00"));
    }

    @AfterEach
    void deleteTheDoctors() {
        doctors.deleteCreated();
    }

    private static Instant at(LocalDate date, String localTime) {
        return date.atTime(LocalTime.parse(localTime)).atZone(ALGIERS).toInstant();
    }

    private static MockHttpServletRequestBuilder slots(SlotDoctors.Doctor d, LocalDate date, Long type,
            Cookie... cookies) {
        MockHttpServletRequestBuilder request = get("/api/v1/doctors/" + d.slug() + "/slots")
                .param("offeringId", String.valueOf(d.offeringId())).param("date", date.toString());
        if (type != null) {
            request.param("consultationTypeId", String.valueOf(type));
        }
        return cookies.length > 0 ? request.cookie(cookies) : request;
    }

    private static MockHttpServletRequestBuilder availability(SlotDoctors.Doctor d, LocalDate from, LocalDate to,
            Long type) {
        MockHttpServletRequestBuilder request = get("/api/v1/doctors/" + d.slug() + "/availability")
                .param("offeringId", String.valueOf(d.offeringId())).param("from", from.toString())
                .param("to", to.toString());
        return type == null ? request : request.param("consultationTypeId", String.valueOf(type));
    }

    @Test
    void t4102_theFreeStartsOfAnOfferingOnADate_forTheChosenType() throws Exception {
        long t20 = doctor.typeIds().get(0);
        long t40 = doctor.typeIds().get(1);
        mvc.perform(slots(doctor, MONDAY, t20))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.offeringId").value(doctor.offeringId()))
                .andExpect(jsonPath("$.consultationTypeId").value(t20))
                .andExpect(jsonPath("$.date").value("2031-01-06"))
                .andExpect(jsonPath("$.durationMinutes").value(20))
                .andExpect(jsonPath("$.horizonEndDate").value("2031-01-12"))
                .andExpect(jsonPath("$.items.length()").value(9))
                .andExpect(jsonPath("$.items[0].startAt").value("2031-01-06T08:00:00Z"))
                .andExpect(jsonPath("$.items[0].endAt").value("2031-01-06T08:20:00Z"))
                .andExpect(jsonPath("$.items[8].startAt").value("2031-01-06T10:40:00Z"));
        // the 40-minute type: starts every 20 minutes up to 11:20 local
        mvc.perform(slots(doctor, MONDAY, t40))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.durationMinutes").value(40))
                .andExpect(jsonPath("$.items.length()").value(8))
                .andExpect(jsonPath("$.items[7].endAt").value("2031-01-06T11:00:00Z"));
        // an occupying appointment from 10:00 to 10:20 local, on another offering id: it takes that cell
        doctors.occupy(doctor, doctor.offeringId() + 1_000_000, at(MONDAY, "10:00"), 20);
        mvc.perform(slots(doctor, MONDAY, t20))
                .andExpect(jsonPath("$.items.length()").value(8))
                .andExpect(jsonPath("$.items[3].startAt").value("2031-01-06T09:20:00Z"))
                .andExpect(jsonPath("$.items[4].startAt").value("2031-01-06T09:40:00Z"));
        // a Tuesday has no window
        mvc.perform(slots(doctor, MONDAY.plusDays(1), t20)).andExpect(jsonPath("$.items.length()").value(0));
    }

    @Test
    void t4102_aDoctorWithNoTypeRunsOnTheSlotLength_andWithNoTypeSentTheShortestTypeIsUsed() throws Exception {
        SlotDoctors.Doctor noType = doctors.create(30, 1, "09:00", "10:00", List.of(1));
        mvc.perform(slots(noType, MONDAY, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.consultationTypeId").value(nullValue()))
                .andExpect(jsonPath("$.durationMinutes").value(30))
                .andExpect(jsonPath("$.items.length()").value(2));
        mvc.perform(slots(noType, MONDAY, 99L))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
        // S9-28 B: no type sent to a doctor with types (20 and 40 minutes): the shortest, named in the answer
        mvc.perform(slots(doctor, MONDAY, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.consultationTypeId").value(doctor.typeIds().get(0)))
                .andExpect(jsonPath("$.durationMinutes").value(20))
                .andExpect(jsonPath("$.items.length()").value(9));
        mvc.perform(availability(doctor, MONDAY, MONDAY.plusDays(6), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.consultationTypeId").value(doctor.typeIds().get(0)))
                .andExpect(jsonPath("$.days[0].count").value(9));
        // the shortest active one: with the 20-minute type inactive, the 40-minute type is used
        jdbc.update("update practitioner.consultation_type set active = false where id = ?", doctor.typeIds().get(0));
        mvc.perform(slots(doctor, MONDAY, null))
                .andExpect(jsonPath("$.consultationTypeId").value(doctor.typeIds().get(1)))
                .andExpect(jsonPath("$.durationMinutes").value(40))
                .andExpect(jsonPath("$.items.length()").value(8));
    }

    @Test
    void t4102_aDateBeforeTodayOrPastTheHorizonAnswersAnEmptyList() throws Exception {
        long t20 = doctor.typeIds().get(0);
        mvc.perform(slots(doctor, MONDAY.plusDays(7), t20))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.horizonEndDate").value("2031-01-12"))
                .andExpect(jsonPath("$.items.length()").value(0));
        mvc.perform(slots(doctor, MONDAY.minusDays(7), t20))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(0));
    }

    @Test
    void t4102_notFound_forAnUnknownSlugAnOfferingNotTheDoctorsOrInactiveAnInactiveProfileOrASuspendedDoctor()
            throws Exception {
        long t20 = doctor.typeIds().get(0);
        mvc.perform(get("/api/v1/doctors/no-such-doctor/slots").param("offeringId", "1").param("date", "2031-01-06"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
        SlotDoctors.Doctor other = doctors.create(20, 1, "09:00", "12:00", List.of(1), 20);
        mvc.perform(get("/api/v1/doctors/" + doctor.slug() + "/slots").param("offeringId",
                String.valueOf(other.offeringId())).param("date", "2031-01-06").param("consultationTypeId",
                String.valueOf(t20))).andExpect(status().isNotFound());
        mvc.perform(slots(doctor, MONDAY, other.typeIds().get(0))).andExpect(status().isNotFound());

        jdbc.update("update practitioner.offering set active = false where id = ?", doctor.offeringId());
        mvc.perform(slots(doctor, MONDAY, t20)).andExpect(status().isNotFound());
        jdbc.update("update practitioner.offering set active = true where id = ?", doctor.offeringId());

        jdbc.update("update practitioner.doctor_profile set active = false where id = ?", doctor.doctorId());
        mvc.perform(slots(doctor, MONDAY, t20)).andExpect(status().isNotFound());
        jdbc.update("update practitioner.doctor_profile set active = true where id = ?", doctor.doctorId());

        // a suspended doctor: 404, as EP-101 answers (slice 6 guide 0.2, section 1.1)
        jdbc.update("update identity.account set status = 'SUSPENDED', suspended_at = now(),"
                + " suspended_by_account_id = id, suspension_reason = 'T-4102' where id = ?", doctor.accountId());
        mvc.perform(slots(doctor, MONDAY, t20))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mvc.perform(availability(doctor, MONDAY, MONDAY.plusDays(6), t20)).andExpect(status().isNotFound());
        jdbc.update("update identity.account set status = 'ACTIVE', suspended_at = null,"
                + " suspended_by_account_id = null, suspension_reason = null where id = ?", doctor.accountId());
        mvc.perform(slots(doctor, MONDAY, t20)).andExpect(status().isOk());
    }

    @Test
    void t4102_validationFailed_forABadSlugAMissingOrMalformedDateOrAnOfferingIdBelowOne() throws Exception {
        mvc.perform(get("/api/v1/doctors/Not_A_Slug/slots").param("offeringId", "1").param("date", "2031-01-06"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("slug"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("INVALID_FORMAT"));
        mvc.perform(get("/api/v1/doctors/" + doctor.slug() + "/slots").param("offeringId", "1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("date"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("REQUIRED"));
        mvc.perform(get("/api/v1/doctors/" + doctor.slug() + "/slots").param("offeringId", "1")
                .param("date", "2031-13-01"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("date"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("INVALID_FORMAT"));
        mvc.perform(get("/api/v1/doctors/" + doctor.slug() + "/slots").param("offeringId", "0")
                .param("date", "2031-01-06"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("offeringId"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("OUT_OF_RANGE"));
    }

    @Test
    void t4102_anyoneMayCall_aCookieThatDoesNotVerifyIncluded() throws Exception {
        long t20 = doctor.typeIds().get(0);
        mvc.perform(slots(doctor, MONDAY, t20)).andExpect(status().isOk());
        mvc.perform(slots(doctor, MONDAY, t20, new Cookie("SEHATII_AT", "not-a-jwt"))).andExpect(status().isOk());
        mvc.perform(slots(doctor, MONDAY, t20, accounts.session(accounts.create("PATIENT"))))
                .andExpect(status().isOk());
    }

    @Test
    void t4103_theCountPerDate_insideTodayToTheHorizon() throws Exception {
        long t20 = doctor.typeIds().get(0);
        // asked from Sunday the 5th to the 20th: answered from today (the 6th) to the horizon's last date (the 12th)
        mvc.perform(availability(doctor, MONDAY.minusDays(1), MONDAY.plusDays(14), t20))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.offeringId").value(doctor.offeringId()))
                .andExpect(jsonPath("$.consultationTypeId").value(t20))
                .andExpect(jsonPath("$.horizonEndDate").value("2031-01-12"))
                .andExpect(jsonPath("$.days.length()").value(7))
                .andExpect(jsonPath("$.days[0].date").value("2031-01-06"))
                .andExpect(jsonPath("$.days[0].count").value(9))
                .andExpect(jsonPath("$.days[1].count").value(0))
                .andExpect(jsonPath("$.days[2].date").value("2031-01-08"))
                .andExpect(jsonPath("$.days[2].count").value(9))
                .andExpect(jsonPath("$.days[6].date").value("2031-01-12"));
        // a range wholly past the horizon: no day
        mvc.perform(availability(doctor, MONDAY.plusDays(10), MONDAY.plusDays(12), t20))
                .andExpect(status().isOk()).andExpect(jsonPath("$.days.length()").value(0));
    }

    @Test
    void t4103_toBeforeFromOrMoreThan42DaysAfterItIsRefused() throws Exception {
        long t20 = doctor.typeIds().get(0);
        mvc.perform(availability(doctor, MONDAY, MONDAY.minusDays(1), t20))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("to"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("OUT_OF_RANGE"));
        mvc.perform(availability(doctor, MONDAY, MONDAY.plusDays(43), t20))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].params.max").value(42));
        mvc.perform(availability(doctor, MONDAY, MONDAY.plusDays(42), t20)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/doctors/" + doctor.slug() + "/availability").param("offeringId",
                String.valueOf(doctor.offeringId())).param("from", "2031-01-06").param("consultationTypeId",
                String.valueOf(t20)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("to"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("REQUIRED"));
    }

    @Test
    void t1506_aDayOffRemovesItsDates() throws Exception {
        long t20 = doctor.typeIds().get(0);
        jdbc.update("insert into practitioner.day_off (doctor_id, from_date, to_date) values (?, ?, ?)",
                doctor.doctorId(), MONDAY.plusDays(2), MONDAY.plusDays(2));
        mvc.perform(slots(doctor, MONDAY.plusDays(2), t20)).andExpect(jsonPath("$.items.length()").value(0));
        mvc.perform(availability(doctor, MONDAY, MONDAY.plusDays(6), t20))
                .andExpect(jsonPath("$.days[0].count").value(9))
                .andExpect(jsonPath("$.days[2].date").value("2031-01-08"))
                .andExpect(jsonPath("$.days[2].count").value(0));
    }

    @Test
    void t6012_theHorizonMovesAtMidnightInAlgeria() throws Exception {
        long t20 = doctor.typeIds().get(0);
        LocalDate nextMonday = MONDAY.plusDays(7);
        // Monday 23:59 in Algeria: the last bookable date is Sunday the 12th, so next Monday is past it
        clock.fixAt(at(MONDAY, "23:59"));
        mvc.perform(slots(doctor, nextMonday, t20))
                .andExpect(jsonPath("$.horizonEndDate").value("2031-01-12"))
                .andExpect(jsonPath("$.items.length()").value(0));
        // one minute later it's Tuesday in Algeria (23:00 UTC on Monday): the horizon reaches the 13th
        clock.fixAt(at(MONDAY.plusDays(1), "00:00"));
        mvc.perform(slots(doctor, nextMonday, t20))
                .andExpect(jsonPath("$.horizonEndDate").value("2031-01-13"))
                .andExpect(jsonPath("$.items.length()").value(9));
    }
}

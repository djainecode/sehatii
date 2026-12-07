package com.sehatii.practitioner.internal.seed;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.sehatii.identity.SeedPatients;
import com.sehatii.practitioner.DoctorApproved;
import com.sehatii.practitioner.PracticeQuery;
import com.sehatii.scheduling.internal.persistence.StatusHistoryStore;
import com.sehatii.scheduling.internal.seed.AppointmentGenerator;
import com.sehatii.shared.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * T-9014, the seed generator (FR-SEED-02; log 15.8; S9-37 A; slice 8's D4): about 60 doctors in the five demo wilayas,
 * fake patients, and appointments in every v1 status, written once.
 *
 * <p>The generator's beans exist only where {@code sehatii.seed.generator.enabled} is true, which no test context
 * sets, so the test builds {@link DoctorGenerator} and {@link AppointmentGenerator} itself from the seed context's beans
 * (the doctor seed's, which already has {@code sehatii.seed.enabled}), with a clock fixed on Wednesday 6 January 2027 at
 * 10:00 in Algiers for the appointments. It waits for the EV-09 consumers before it reads search's entries and before
 * it deletes what it wrote ({@link GeneratedRows}).
 */
class SeedGeneratorTests extends SeedTestBase {

    static final Instant NOW = Instant.parse("2027-01-06T09:00:00Z");
    static final Set<String> V1_STATUSES = Set.of("CONFIRMED", "COMPLETED", "NO_SHOW", "CANCELLED_BY_PATIENT",
            "CANCELLED_BY_DOCTOR");

    @Autowired
    ApplicationContext context;

    @Autowired
    ApplicationEventPublisher events;

    @Autowired
    PlatformTransactionManager transactions;

    @Autowired
    PracticeQuery practice;

    @Autowired
    SeedPatients seedPatients;

    @Autowired
    StatusHistoryStore history;

    @Autowired
    DoctorApprovedProbe probe;

    private final Clock fixed = () -> NOW;

    @AfterEach
    void deleteGeneratedRows() {
        waitForEv09();
        GeneratedRows.deleteAll(jdbc);
    }

    private void waitForEv09() {
        await().atMost(Duration.ofSeconds(60)).until(() -> jdbc.queryForObject("select count(*) from"
                + " public.event_publication where event_type like '%DoctorApproved'", Integer.class) == 0);
    }

    private int count(String sql) {
        Integer n = jdbc.queryForObject(sql, Integer.class);
        return n == null ? -1 : n;
    }

    private Map<String, Integer> grouped(String sql) {
        return jdbc.queryForList(sql).stream().collect(Collectors.toMap(r -> String.valueOf(r.get("k")),
                r -> ((Number) r.get("n")).intValue()));
    }

    private static final String GENERATED = "(select id from practitioner.doctor_profile where licence_key like"
            + " 'gen-lic-%')";
    private static final String APPOINTMENTS = "(select id from scheduling.appointment where doctor_id in "
            + GENERATED + ")";

    /** One fingerprint of everything the generator wrote: every row of its tables, in a stable order. */
    private String fingerprint() {
        List<String> parts = List.of(
                "select t from practitioner.doctor_profile t where id in " + GENERATED,
                "select t from practitioner.offering t where doctor_id in " + GENERATED,
                "select t from practitioner.availability_window t where doctor_id in " + GENERATED,
                "select t from practitioner.consultation_type t where doctor_id in " + GENERATED,
                "select t from identity.account t where lower(email) like '%@generated.local'",
                "select t from identity.patient_profile t where account_id in (select id from identity.account"
                        + " where lower(email) like '%@generated.local')",
                "select t from scheduling.appointment t where id in " + APPOINTMENTS,
                "select t from scheduling.appointment_status_history t where appointment_id in " + APPOINTMENTS);
        return parts.stream().map(q -> jdbc.queryForObject("select count(*) || ':' || coalesce(md5(string_agg("
                + "x.t::text, '|' order by x.t::text)), '') from (" + q + ") x", String.class))
                .collect(Collectors.joining(" "));
    }

    @Test
    void t9014_sixtyDoctorsInTheFiveWilayas_thirtyPatients_appointmentsInEveryV1Status_writtenOnce() {
        GeneratedRows.deleteAll(jdbc);
        assertThat(context.getBeanNamesForType(DoctorGenerator.class)).as("off in every test context").isEmpty();
        assertThat(context.getBeanNamesForType(AppointmentGenerator.class)).isEmpty();
        DoctorGenerator doctors = new DoctorGenerator(seed, jdbc, events, transactions);
        AppointmentGenerator appointments = new AppointmentGenerator(doctors, practice, seedPatients, history, jdbc,
                fixed, transactions, SeedTestBase.PASSWORD);

        // the doctors: 60, 12 in each demo wilaya, every specialty, a mix of offering types, all by appointment
        probe.reset();
        assertThat(doctors.generate()).isEqualTo(new DoctorGenerator.Run(60, 0, 0, 0, 60));
        List<Long> ids = doctors.doctorIds();
        assertThat(ids).hasSize(60);
        assertThat(probe.received()).extracting(DoctorApproved::doctorId).containsAll(ids);
        assertThat(grouped("select wilaya_code k, count(*) n from practitioner.application where licence_key like"
                + " 'gen-lic-%' and status = 'APPROVED' group by wilaya_code"))
                .isEqualTo(Map.of("16", 12, "35", 12, "09", 12, "31", 12, "25", 12));
        assertThat(grouped("select o.wilaya_code k, count(*) n from practitioner.offering o where o.doctor_id in "
                + GENERATED + " and o.type = 'CABINET' group by o.wilaya_code"))
                .isEqualTo(Map.of("16", 12, "35", 12, "09", 12, "31", 12, "25", 12));
        assertThat(count("select count(distinct specialty_code) from practitioner.doctor_profile where id in "
                + GENERATED)).isEqualTo(24);
        assertThat(grouped("select type k, count(*) n from practitioner.offering where doctor_id in " + GENERATED
                + " group by type")).isEqualTo(Map.of("CABINET", 60, "CLINIC", 10, "VIDEO", 20, "HOME", 15));
        assertThat(count("select count(*) from practitioner.doctor_profile where id in " + GENERATED
                + " and booking_mode <> 'APPOINTMENTS'")).as("phone-only is V1-D in the mix").isZero();
        assertThat(count("select count(distinct language_code) from practitioner.doctor_spoken_language where"
                + " doctor_id in " + GENERATED)).isEqualTo(6);
        assertThat(count("select count(distinct duration_minutes) from practitioner.consultation_type where doctor_id"
                + " in " + GENERATED)).isEqualTo(4);
        assertThat(count("select count(*) from practitioner.doctor_profile p where p.id in " + GENERATED + " and not"
                + " exists (select 1 from practitioner.consultation_type t where t.doctor_id = p.id)")).isZero();
        assertThat(count("select count(*) from practitioner.doctor_service s where s.doctor_id in " + GENERATED
                + " and s.service_code not in (select code from directory.service)")).as("V009's catalog").isZero();
        assertThat(count("select count(*) from practitioner.offering o where o.doctor_id in " + GENERATED
                + " and o.commune_code is not null and o.commune_code not in (select code from directory.commune)"))
                .as("V009's communes").isZero();
        assertThat(count("select count(*) from identity.account where role = 'DOCTOR' and lower(email) like"
                + " '%@generated.local' and status = 'ACTIVE' and setup_completed_at is not null")).isEqualTo(60);

        // the patients and the appointments
        AppointmentGenerator.Run run = appointments.generate();
        assertThat(run.patientsCreated()).isEqualTo(30);
        assertThat(run.patientsExisting()).isZero();
        assertThat(run.patientsRefused()).isZero();
        assertThat(run.doctorsFilled()).isEqualTo(60);
        assertThat(run.doctorsAlreadyFilled()).isZero();
        assertThat(run.appointments()).isGreaterThan(300);
        assertThat(count("select count(*) from scheduling.appointment where doctor_id in " + GENERATED))
                .isEqualTo(run.appointments());
        assertThat(count("select count(*) from identity.account a join identity.patient_profile p on"
                + " p.account_id = a.id and p.kind = 'OWN' where a.role = 'PATIENT' and lower(a.email) like"
                + " '%@generated.local' and a.status = 'ACTIVE' and a.email_verified_at is not null")).isEqualTo(30);

        Map<String, Integer> statuses = grouped("select status k, count(*) n from scheduling.appointment where"
                + " doctor_id in " + GENERATED + " group by status");
        assertThat(statuses.keySet()).as("every v1 status, and only those").isEqualTo(V1_STATUSES);
        assertThat(count("select count(*) from scheduling.appointment where doctor_id in " + GENERATED + " and"
                + " status = 'CONFIRMED' and end_at <= timestamptz '2027-01-05 09:00:00+00'"))
                .as("nothing still CONFIRMED a day after its end: JB-03 would have completed it").isZero();
        assertThat(count("select count(*) from scheduling.appointment where doctor_id in " + GENERATED + " and"
                + " status in ('COMPLETED','NO_SHOW') and start_at >= timestamptz '2027-01-06 09:00:00+00'"))
                .as("nothing marked before its start").isZero();
        assertThat(count("select count(*) from scheduling.appointment where doctor_id in " + GENERATED + " and"
                + " start_at < timestamptz '2027-01-06 11:00:00+00' and end_at > timestamptz"
                + " '2027-01-06 09:00:00+00'")).as("nothing under way or within two hours").isZero();
        assertThat(count("select count(*) from scheduling.appointment a where a.doctor_id in " + GENERATED + " and"
                + " a.patient_profile_id <> (select p.id from identity.patient_profile p where p.account_id ="
                + " a.patient_account_id and p.kind = 'OWN')")).as("each for its patient's own profile").isZero();
        assertThat(count("select count(*) from scheduling.appointment a where a.doctor_id in " + GENERATED + " and"
                + " not exists (select 1 from practitioner.availability_window w where w.offering_id = a.offering_id"
                + " and w.day_of_week = extract(isodow from a.start_at at time zone 'Africa/Algiers')"
                + " and (a.start_at at time zone 'Africa/Algiers')::time >= w.start_time"
                + " and (a.end_at at time zone 'Africa/Algiers')::time <= w.end_time)"))
                .as("inside one of its offering's windows").isZero();

        // the history (BR-21): the booking by the patient, then the transition that led to the status
        assertThat(count("select count(*) from scheduling.appointment a where a.id in " + APPOINTMENTS + " and"
                + " (select count(*) from scheduling.appointment_status_history h where h.appointment_id = a.id)"
                + " <> case when a.status = 'CONFIRMED' then 1 else 2 end")).isZero();
        assertThat(count("select count(*) from scheduling.appointment_status_history h where h.appointment_id in "
                + APPOINTMENTS + " and h.from_status is null and (h.to_status <> 'CONFIRMED' or h.actor_kind <>"
                + " 'PATIENT')")).isZero();
        assertThat(count("select count(*) from scheduling.appointment a join scheduling.appointment_status_history h"
                + " on h.appointment_id = a.id and h.from_status = 'CONFIRMED' where a.id in " + APPOINTMENTS
                + " and h.to_status <> a.status")).isZero();
        assertThat(grouped("select h.actor_kind k, count(*) n from scheduling.appointment_status_history h where"
                + " h.appointment_id in " + APPOINTMENTS + " and h.to_status = 'COMPLETED' group by h.actor_kind")
                .keySet()).as("completed by the doctor's mark and by the auto-completion").isEqualTo(
                        Set.of("DOCTOR", "SYSTEM"));

        // search lists the sixty once EV-09's consumers have run
        waitForEv09();
        assertThat(count("select count(*) from search.doctor_entry where slug in (" + GeneratedRows.slugs() + ")"))
                .isEqualTo(60);

        // a second start: nothing created, nothing changed, EV-09 again for the sixty
        String before = fingerprint();
        probe.reset();
        assertThat(doctors.generate()).isEqualTo(new DoctorGenerator.Run(0, 0, 0, 60, 60));
        assertThat(new HashSet<>(probe.received().stream().map(DoctorApproved::doctorId).toList()))
                .containsAll(ids);
        assertThat(appointments.generate()).isEqualTo(new AppointmentGenerator.Run(0, 30, 0, 0, 60, 0));
        assertThat(fingerprint()).isEqualTo(before);
    }
}

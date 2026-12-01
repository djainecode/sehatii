package com.sehatii.notification.internal.delivery;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sehatii.PracticeFixtures;
import com.sehatii.WebTestBase;
import com.sehatii.WebTestSupport;
import com.sehatii.practitioner.DoctorApproved;
import com.sehatii.scheduling.AppointmentBooked;
import com.sehatii.scheduling.internal.domain.LinkTokens;
import com.sehatii.search.internal.readmodel.SearchReadModel;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.MediaType;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * NT-01 and NT-02 on EV-13 (notification catalog 1.1, section 2; SQ-11; slice 9 guide 0.2, section 1): T-1301 (DV-01,
 * the handler writes the row with ids only), T-2120 (NT-01 to a registered patient and to a guest, by BR-22), T-2121
 * (NT-02 to the doctor, by the doctor's own choices), T-2011 (SQ-11 through EP-110: the first attempt fails, JB-01
 * sends it a minute later), and with no catalog id: an EV-13 that replaces an appointment sends nothing (T-2127's
 * EV-13 half), a redelivered EV-13 writes nothing twice (log 9.6), and EV-09's consumer writes {@code doctor_channels}.
 *
 * <p>The events are published in a transaction, as the booking publishes EV-13, except in T-2011, which books through
 * EP-110. The handler runs after the commit on another thread, so the tests wait for its rows. The fixture accounts'
 * language is French; their emails aren't verified unless a test verifies them. Appointment SMS is off (S9-32 B).
 */
class BookingNoticesTests extends WebTestBase {

    static final Instant NOW = Instant.parse("2027-01-04T08:00:00Z");      // Monday 09:00 in Algiers
    static final Instant TUESDAY_10 = Instant.parse("2027-01-05T09:00:00Z");
    static final Pattern MANAGE_LINK = Pattern.compile("http://localhost:5173/m#t=([A-Za-z0-9_-]{43})");

    @Autowired
    SearchReadModel readModel;

    @Autowired
    ApplicationEventPublisher events;

    @Autowired
    TransactionTemplate transactions;

    @Autowired
    DeliveryDispatcher jb01;

    private PracticeFixtures fixtures;

    @BeforeEach
    void fixtures() {
        fixtures = new PracticeFixtures(jdbc, accounts, readModel);
        clock.fixAt(NOW);
        // a run takes at most 100 due rows, the oldest first: rows another test's handler wrote for a recipient its
        // clean-up had already deleted (the handler runs on another thread) mustn't push this test's rows out
        jdbc.update("delete from notification.delivery where status = 'PENDING' and ((recipient_kind = 'ACCOUNT' and"
                + " recipient_id not in (select id from identity.account)) or (recipient_kind = 'PROFILE' and"
                + " recipient_id not in (select id from identity.patient_profile)))");
    }

    @AfterEach
    void deleteTheDoctors() {
        fixtures.deleteCreated();
    }

    private PracticeFixtures.Doctor doctor(String family) {
        return fixtures.doctor(family, "UROLOGY").firstName("Amel").inPerson("CABINET", "2501").windowDays(2)
                .allowedSms().create();
    }

    private long booked(PracticeFixtures.Doctor d, long patient, Instant start) {
        return fixtures.appointmentFor(d, d.offeringIds().getFirst(), "CABINET", patient, start, 20, "CONFIRMED");
    }

    private void publish(long appointmentId, long doctorId, Long replaces) {
        transactions.executeWithoutResult(s -> events.publishEvent(
                new AppointmentBooked(appointmentId, doctorId, AppointmentBooked.ONLINE, replaces)));
    }

    private List<Map<String, Object>> deliveries(String kind, long recipient) {
        return jdbc.queryForList("select id, source_key, channel, template_key, language, status, attempts,"
                + " params::text as params from notification.delivery where recipient_kind = ? and recipient_id = ?"
                + " order by id", kind, recipient);
    }

    private List<Map<String, Object>> inbox(long account) {
        return jdbc.queryForList("select event, title, body, target_kind, target_id, source_key, read_at"
                + " from notification.inbox_message where account_id = ? order by id", account);
    }

    private void waitForSent(String kind, long recipient, int count) {
        await().atMost(Duration.ofSeconds(15)).until(() -> deliveries(kind, recipient).stream()
                .filter(r -> "SENT".equals(r.get("status"))).count() == count);
    }

    @Test
    void t1301_theHandlerWritesTheDeliveryRow_pendingDueNow_withTheAppointmentsIdOnly() {
        PracticeFixtures.Doctor d = doctor("Rowcheck");
        long patient = fixtures.patient();
        fixtures.verifyEmail(patient);
        long appointment = booked(d, patient, TUESDAY_10);
        mail.hold();
        publish(appointment, d.doctorId(), null);
        // the first attempt has claimed the row and waits at the mail server: the row is as DV-01 wrote it
        await().atMost(Duration.ofSeconds(15)).until(() -> mail.waiting() == 1);
        List<Map<String, Object>> rows = deliveries("ACCOUNT", patient);
        assertThat(rows).singleElement().satisfies(r -> {
            assertThat(r).containsEntry("status", "PENDING").containsEntry("channel", "EMAIL")
                    .containsEntry("template_key", "BOOKING_CONFIRMED.PATIENT").containsEntry("language", "fr")
                    .containsEntry("source_key", "EV-13:a" + appointment + ":acc" + patient + ":NT-01");
            assertThat(((Number) r.get("attempts")).intValue()).isZero();
            assertThat((String) r.get("params")).as("ids only, no address, no name, no token (S5-02 B, N-3)")
                    .isEqualTo("{\"appointmentId\": " + appointment + "}");
        });
        mail.release();
        waitForSent("ACCOUNT", patient, 1);
    }

    @Test
    void t2120_nt01_aRegisteredPatient_inApp_andEmailOnlyWhenAllowedEnabledAndVerified_neverSmsWithTheSwitchOff() {
        PracticeFixtures.Doctor d = doctor("Benali");
        long verified = fixtures.patient();
        fixtures.verifyEmail(verified);
        long unverified = fixtures.patient();
        long quiet = fixtures.patient();
        fixtures.verifyEmail(quiet);
        jdbc.update("insert into identity.channel_preference (account_id, email_enabled, sms_enabled) values (?, false,"
                + " true)", quiet);
        long a1 = booked(d, verified, TUESDAY_10);
        long a2 = booked(d, unverified, TUESDAY_10.plusSeconds(1200));
        long a3 = booked(d, quiet, TUESDAY_10.plusSeconds(2400));
        publish(a1, d.doctorId(), null);
        publish(a2, d.doctorId(), null);
        publish(a3, d.doctorId(), null);

        waitForSent("ACCOUNT", verified, 1);
        await().atMost(Duration.ofSeconds(15)).until(() -> inbox(unverified).size() == 1 && inbox(quiet).size() == 1);
        assertThat(inbox(verified)).singleElement().satisfies(m -> {
            assertThat(m).containsEntry("event", "BOOKING_CONFIRMED").containsEntry("title", "Rendez-vous confirmé")
                    .containsEntry("target_kind", "APPOINTMENT").containsEntry("read_at", null);
            assertThat(((Number) m.get("target_id")).longValue()).isEqualTo(a1);
            assertThat((String) m.get("body")).isEqualTo("mardi 05/01/2027 à 10:00 avec le Dr Amel Benali.");
        });
        assertThat(deliveries("ACCOUNT", verified)).extracting(r -> r.get("channel"))
                .as("the doctor allows SMS and the patient's choice is on, but appointment SMS is off (S9-32 B)")
                .containsExactly("EMAIL");
        assertThat(mail.to(accounts.emailOf(verified))).singleElement().satisfies(m -> {
            assertThat(m.subject()).isEqualTo("Sehatii : votre rendez-vous avec le Dr Amel Benali est confirmé");
            assertThat(m.text()).startsWith("Bonjour Test,\n\n")
                    .contains("confirmé pour le mardi 05/01/2027 à 10:00 (heure d'Algérie)")
                    .contains("\nhttp://localhost:5173/appointments/" + a1 + "\n");
            assertThat(m.html()).contains("href=\"http://localhost:5173/appointments/" + a1 + "\"");
        });
        // in-app only: an unverified email (log 4.7), and a patient who turned email off
        assertThat(deliveries("ACCOUNT", unverified)).isEmpty();
        assertThat(deliveries("ACCOUNT", quiet)).isEmpty();
        assertThat(mail.to(accounts.emailOf(unverified))).isEmpty();
    }

    @Test
    void t2120_nt01_aGuest_theEmailWithAFreshManageLink_whenGivenAndAllowed_andNoInbox() {
        PracticeFixtures.Doctor d = doctor("Guestdoc");
        long offering = d.offeringIds().getFirst();
        long withEmail = fixtures.guestAppointment(d, offering, TUESDAY_10, 20, "lina-" + UUID.randomUUID()
                + "@test.local", "ar");
        long withoutEmail = fixtures.guestAppointment(d, offering, TUESDAY_10.plusSeconds(1200), 20, null, "fr");
        long profile = jdbc.queryForObject("select patient_profile_id from scheduling.appointment where id = ?",
                Long.class, withEmail);
        long silentProfile = jdbc.queryForObject("select patient_profile_id from scheduling.appointment where id = ?",
                Long.class, withoutEmail);
        String email = jdbc.queryForObject("select email from identity.patient_profile where id = ?", String.class,
                profile);
        publish(withEmail, d.doctorId(), null);
        publish(withoutEmail, d.doctorId(), null);

        waitForSent("PROFILE", profile, 1);
        assertThat(deliveries("PROFILE", profile)).singleElement().satisfies(r -> assertThat(r)
                .containsEntry("language", "ar").containsEntry("channel", "EMAIL")
                .containsEntry("source_key", "EV-13:a" + withEmail + ":prof" + profile + ":NT-01"));
        WebTestSupport.RecordingMailSender.Mail sent = mail.to(email).getFirst();
        assertThat(sent.subject()).startsWith("صحتي");
        assertThat(sent.html()).contains("dir=\"rtl\"");
        Matcher link = MANAGE_LINK.matcher(sent.text());
        assertThat(link.find()).as("the manage link, minted at the attempt (IF-11)").isTrue();
        assertThat(jdbc.queryForObject("select count(*) from scheduling.appointment_link where appointment_id = ?"
                + " and kind = 'MANAGE' and expires_at is null and token_hash = ?", Integer.class, withEmail,
                LinkTokens.hashOf(link.group(1)))).isEqualTo(1);
        // no email given, and SMS is off: nothing for this guest (FR-NTF-12); a guest never has an inbox
        await().atMost(Duration.ofSeconds(15)).until(() -> jdbc.queryForObject("select count(*) from"
                + " notification.inbox_message where source_key = ?", Integer.class,
                "EV-13:a" + withoutEmail + ":acc" + d.accountId() + ":NT-02") == 1);
        assertThat(deliveries("PROFILE", silentProfile)).isEmpty();
        assertThat(jdbc.queryForObject("select count(*) from notification.inbox_message where source_key like ?",
                Integer.class, "%:prof%")).isZero();

        // a doctor who doesn't allow email: the guest's email isn't written either
        PracticeFixtures.Doctor closed = doctor("Closed");
        jdbc.update("update practitioner.doctor_profile set allowed_email = false where id = ?", closed.doctorId());
        long refused = fixtures.guestAppointment(closed, closed.offeringIds().getFirst(), TUESDAY_10, 20,
                "lina-" + UUID.randomUUID() + "@test.local", "fr");
        long refusedProfile = jdbc.queryForObject("select patient_profile_id from scheduling.appointment where id = ?",
                Long.class, refused);
        publish(refused, closed.doctorId(), null);
        await().atMost(Duration.ofSeconds(15)).until(() -> jdbc.queryForObject("select count(*) from"
                + " notification.inbox_message where source_key = ?", Integer.class,
                "EV-13:a" + refused + ":acc" + closed.accountId() + ":NT-02") == 1);
        assertThat(deliveries("PROFILE", refusedProfile)).isEmpty();
    }

    @Test
    void t2121_nt02_theDoctor_inApp_andEmailByTheirOwnChoice_notByTheAllowedChannels() {
        PracticeFixtures.Doctor d = doctor("Mansouri");
        fixtures.verifyEmail(d.accountId());
        // the allowed-channels policy is for patients (BR-22); the doctor's own choice decides for the doctor
        jdbc.update("update practitioner.doctor_profile set allowed_email = false where id = ?", d.doctorId());
        long patient = fixtures.patient();
        long appointment = booked(d, patient, TUESDAY_10);
        publish(appointment, d.doctorId(), null);

        waitForSent("ACCOUNT", d.accountId(), 1);
        assertThat(inbox(d.accountId())).singleElement().satisfies(m -> {
            assertThat(m).containsEntry("event", "BOOKING_CONFIRMED").containsEntry("title", "Nouveau rendez-vous")
                    .containsEntry("source_key", "EV-13:a" + appointment + ":acc" + d.accountId() + ":NT-02");
            assertThat((String) m.get("body")).isEqualTo("Test Patient a réservé le mardi 05/01/2027 à 10:00.");
        });
        assertThat(mail.to(accounts.emailOf(d.accountId()))).singleElement().satisfies(m -> {
            assertThat(m.subject()).isEqualTo("Sehatii : nouveau rendez-vous le mardi 05/01/2027 à 10:00");
            assertThat(m.text()).startsWith("Bonjour Amel,\n\nTest Patient a pris rendez-vous avec vous")
                    .contains("\nhttp://localhost:5173/doctor/agenda\n");
        });
        // the patient's email isn't verified and the doctor allows no email: the patient's side is in-app only
        assertThat(deliveries("ACCOUNT", patient)).isEmpty();
        assertThat(inbox(patient)).hasSize(1);

        // a doctor who turned email off: in-app only
        PracticeFixtures.Doctor quiet = doctor("Quiet");
        fixtures.verifyEmail(quiet.accountId());
        jdbc.update("insert into identity.channel_preference (account_id, email_enabled, sms_enabled) values (?, false,"
                + " true)", quiet.accountId());
        long second = booked(quiet, fixtures.patient(), TUESDAY_10);
        publish(second, quiet.doctorId(), null);
        await().atMost(Duration.ofSeconds(15)).until(() -> inbox(quiet.accountId()).size() == 1);
        assertThat(deliveries("ACCOUNT", quiet.accountId())).isEmpty();
    }

    @Test
    void aReschedulesBooking_sendsNothing_andARedeliveredEv13_writesAndSendsNothingTwice() throws Exception {
        PracticeFixtures.Doctor d = doctor("Twice");
        fixtures.verifyEmail(d.accountId());
        long patient = fixtures.patient();
        fixtures.verifyEmail(patient);
        long first = booked(d, patient, TUESDAY_10);
        long moved = booked(d, patient, TUESDAY_10.plusSeconds(1200));
        // an EV-13 that replaces an appointment: NT-05 and NT-06 carry the reschedule (FR-NTF-06)
        publish(moved, d.doctorId(), first);
        publish(first, d.doctorId(), null);
        waitForSent("ACCOUNT", patient, 1);
        waitForSent("ACCOUNT", d.accountId(), 1);
        // the same EV-13 again (a redelivery): the source keys are taken, nothing is written or sent
        publish(first, d.doctorId(), null);
        Thread.sleep(1500);
        assertThat(inbox(patient)).hasSize(1);
        assertThat(inbox(d.accountId())).hasSize(1);
        assertThat(deliveries("ACCOUNT", patient)).hasSize(1);
        assertThat(mail.to(accounts.emailOf(patient))).hasSize(1);
        assertThat(mail.to(accounts.emailOf(d.accountId()))).hasSize(1);
        assertThat(jdbc.queryForObject("select count(*) from notification.inbox_message where target_id = ?",
                Integer.class, moved)).isZero();
    }

    @Test
    void ev09_writesTheDoctorsChannels_asAnUpsert_fromIf07() {
        PracticeFixtures.Doctor d = doctor("Channels");
        transactions.executeWithoutResult(s -> events.publishEvent(new DoctorApproved(d.doctorId(), d.accountId())));
        await().atMost(Duration.ofSeconds(15)).until(() -> jdbc.queryForObject("select count(*) from"
                + " notification.doctor_channels where doctor_id = ? and allow_email and allow_sms", Integer.class,
                d.doctorId()) == 1);
        // the seed publishes EV-09 at every start: a second one rewrites the row from IF-07's values now
        jdbc.update("update practitioner.doctor_profile set allowed_sms = false where id = ?", d.doctorId());
        transactions.executeWithoutResult(s -> events.publishEvent(new DoctorApproved(d.doctorId(), d.accountId())));
        await().atMost(Duration.ofSeconds(15)).until(() -> jdbc.queryForObject("select count(*) from"
                + " notification.doctor_channels where doctor_id = ? and allow_email and not allow_sms", Integer.class,
                d.doctorId()) == 1);
    }

    @Test
    void t2011_sq11_aBookingThroughEp110_theFirstAttemptFails_andJb01SendsItAMinuteLater() throws Exception {
        PracticeFixtures.Doctor d = fixtures.doctor("Dispatch", "UROLOGY").inPerson("CABINET", "2501")
                .windowDays(2).type("First visit", 30, 2500, null).create();
        long patient = fixtures.patient();
        fixtures.verifyEmail(patient);
        mail.failNext(1);
        mvc.perform(post("/api/v1/patient/appointments").cookie(accounts.sessionWithCsrf(patient))
                .header(WebTestSupport.CSRF_HEADER, WebTestSupport.CSRF_VALUE).contentType(MediaType.APPLICATION_JSON)
                .content("{\"offeringId\":" + d.offeringIds().getFirst() + ",\"consultationTypeId\":"
                        + d.typeIds().getFirst() + ",\"startAt\":\"" + TUESDAY_10 + "\",\"patientAddress\":null,"
                        + "\"idempotencyKey\":\"" + UUID.randomUUID() + "\"}"))
                .andExpect(status().isCreated());
        long appointment = jdbc.queryForObject("select id from scheduling.appointment where patient_account_id = ?",
                Long.class, patient);

        // the handler wrote the in-app message first, then the email's row; its first attempt failed (DV-03)
        await().atMost(Duration.ofSeconds(15)).until(() -> deliveries("ACCOUNT", patient).stream()
                .anyMatch(r -> ((Number) r.get("attempts")).intValue() == 1));
        assertThat(inbox(patient)).hasSize(1);
        assertThat(deliveries("ACCOUNT", patient)).singleElement().satisfies(r -> assertThat(r)
                .containsEntry("status", "PENDING"));
        assertThat(mail.to(accounts.emailOf(patient))).isEmpty();

        // JB-01 a minute later: due, attempted, sent (DV-02)
        clock.advance(Duration.ofMinutes(1));
        jb01.dispatchDue();
        assertThat(deliveries("ACCOUNT", patient)).singleElement().satisfies(r -> {
            assertThat(r).containsEntry("status", "SENT");
            assertThat(((Number) r.get("attempts")).intValue()).isEqualTo(2);
        });
        assertThat(mail.to(accounts.emailOf(patient))).singleElement()
                .satisfies(m -> assertThat(m.text()).contains("/appointments/" + appointment));
    }
}

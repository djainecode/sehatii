package com.sehatii.notification.internal.delivery;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sehatii.GuestFlow;
import com.sehatii.PracticeFixtures;
import com.sehatii.WebTestBase;
import com.sehatii.WebTestSupport;
import com.sehatii.scheduling.AppointmentReminderDue;
import com.sehatii.scheduling.internal.application.ReminderJob;
import com.sehatii.scheduling.internal.domain.LinkTokens;
import com.sehatii.search.internal.readmodel.SearchReadModel;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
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
import org.springframework.transaction.support.TransactionTemplate;

/**
 * NT-07, the reminder, on EV-18 (notification catalog 1.1, section 2; slice 9 guide, section 3): T-2010 (SQ-10's
 * reminders tick end to end: JB-02 records and publishes, NT-07 reaches the bell and the email, and the email's
 * confirm link works on EP-136; the 2-hour reminder follows, a confirmed attendance not skipping it) and T-2128 (the
 * patient side under BR-22, with the confirm-attendance link and the cancel link: a guest's manage link opens on the
 * cancel step; what sends nothing).
 *
 * <p>T-2128 publishes EV-18 in a transaction, as JB-02 does, on appointments written straight into the table. The
 * handler runs after the commit on another thread, so the tests wait for its rows, and its links, before the clean-up.
 * The fixture accounts' language is French; each guest's is the one the test gives. Appointment SMS is off (S9-32 B).
 */
class ReminderNoticesTests extends WebTestBase {

    static final Instant NOW = Instant.parse("2027-01-04T08:00:00Z");      // Monday 09:00 in Algiers
    static final Pattern CONFIRM_LINK =
            Pattern.compile("http://localhost:5173/confirm-attendance#t=([A-Za-z0-9_-]{43})");
    static final Pattern MANAGE_LINK =
            Pattern.compile("http://localhost:5173/m#t=([A-Za-z0-9_-]{43})&intent=cancel");

    @Autowired
    SearchReadModel readModel;

    @Autowired
    ReminderJob jb02;

    @Autowired
    ApplicationEventPublisher events;

    @Autowired
    TransactionTemplate transactions;

    private PracticeFixtures fixtures;

    @BeforeEach
    void fixtures() {
        fixtures = new PracticeFixtures(jdbc, accounts, readModel);
        clock.fixAt(NOW);
    }

    @AfterEach
    void deleteTheDoctors() {
        fixtures.deleteCreated();
    }

    /** A doctor "Amel <family>" whose email is verified, allowing SMS too. */
    private PracticeFixtures.Doctor doctor(String family) {
        PracticeFixtures.Doctor d = fixtures.doctor(family, "UROLOGY").firstName("Amel").inPerson("CABINET", "2501")
                .windowDays(1, 2, 3).allowedSms().create();
        fixtures.verifyEmail(d.accountId());
        return d;
    }

    private void publish(Object event) {
        transactions.executeWithoutResult(s -> events.publishEvent(event));
    }

    private long profileOf(long appointment) {
        return jdbc.queryForObject("select patient_profile_id from scheduling.appointment where id = ?", Long.class,
                appointment);
    }

    private List<Map<String, Object>> deliveries(String kind, long recipient) {
        return jdbc.queryForList("select source_key, channel, template_key, language, status, params ->> 'kind' as"
                + " kind from notification.delivery where recipient_kind = ? and recipient_id = ? order by id", kind,
                recipient);
    }

    private List<Map<String, Object>> inbox(long account) {
        return jdbc.queryForList("select event, title, body, target_kind, target_id, source_key from"
                + " notification.inbox_message where account_id = ? order by id", account);
    }

    private int rowsAbout(long appointment) {
        return jdbc.queryForObject("select (select count(*) from notification.inbox_message where target_id = ?) +"
                + " (select count(*) from notification.delivery where params ->> 'appointmentId' = ?)", Integer.class,
                appointment, String.valueOf(appointment));
    }

    private void waitForSent(String kind, long recipient, int count) {
        await().atMost(Duration.ofSeconds(15)).until(() -> deliveries(kind, recipient).stream()
                .filter(r -> "SENT".equals(r.get("status"))).count() == count);
    }

    private void waitForInbox(long account, int count) {
        await().atMost(Duration.ofSeconds(15)).until(() -> inbox(account).size() == count);
    }

    /** The token of the first match, which must be one of the appointment's links of this kind and expiry. */
    private String linkOf(long appointment, Pattern pattern, String text, String kind, Instant expiresAt) {
        Matcher link = pattern.matcher(text);
        assertThat(link.find()).as("a " + kind + " link in the text").isTrue();
        OffsetDateTime expiry = jdbc.queryForObject("select expires_at from scheduling.appointment_link where"
                + " appointment_id = ? and kind = ? and token_hash = ?", OffsetDateTime.class, appointment, kind,
                LinkTokens.hashOf(link.group(1)));
        assertThat(expiry == null ? null : expiry.toInstant()).isEqualTo(expiresAt);
        return link.group(1);
    }

    private static String tokenBody(String token) {
        return "{\"token\":\"" + token + "\"}";
    }

    @Test
    void t2010_theRemindersTick_jb02ThenNt07_inTheBellAndByEmail_andTheConfirmLinkWorks() throws Exception {
        PracticeFixtures.Doctor d = doctor("Benali");
        long patient = fixtures.patient();
        fixtures.verifyEmail(patient);
        Instant start = NOW.plus(Duration.ofHours(20));                 // Tuesday 05:00 in Algiers
        long a = fixtures.appointmentFor(d, d.offeringIds().getFirst(), "CABINET", patient, start, 20, "CONFIRMED");
        jdbc.update("update scheduling.appointment set created_at = ? where id = ?",
                OffsetDateTime.ofInstant(NOW.minus(Duration.ofDays(3)), ZoneOffset.UTC), a);

        jb02.remindDue();
        waitForSent("ACCOUNT", patient, 1);
        assertThat(inbox(patient)).singleElement().satisfies(m -> {
            assertThat(m).containsEntry("event", "REMINDER").containsEntry("title", "Rappel de rendez-vous")
                    .containsEntry("target_kind", "APPOINTMENT")
                    .containsEntry("source_key", "EV-18:a" + a + ":24h:acc" + patient + ":NT-07");
            assertThat(((Number) m.get("target_id")).longValue()).isEqualTo(a);
            assertThat((String) m.get("body")).isEqualTo("Votre rendez-vous avec le Dr Amel Benali est le mardi"
                    + " 05/01/2027 à 05:00. Vous pouvez confirmer votre présence sur sa page.");
        });
        assertThat(deliveries("ACCOUNT", patient)).singleElement().satisfies(r -> assertThat(r)
                .containsEntry("template_key", "REMINDER.PATIENT").containsEntry("channel", "EMAIL")
                .containsEntry("kind", "24h"));
        WebTestSupport.RecordingMailSender.Mail sent = mail.to(accounts.emailOf(patient)).getFirst();
        assertThat(sent.subject())
                .isEqualTo("Sehatii : rappel de votre rendez-vous avec le Dr Amel Benali le mardi 05/01/2027 à 05:00");
        assertThat(sent.text()).startsWith("Bonjour Test,\n\nNous vous rappelons votre rendez-vous avec le Dr Amel"
                + " Benali le mardi 05/01/2027 à 05:00 (heure d'Algérie).")
                .contains("\nSi vous ne pouvez pas venir, merci de l'annuler ici :\nhttp://localhost:5173/appointments/"
                        + a + "\n");
        String token = linkOf(a, CONFIRM_LINK, sent.text(), "ATTENDANCE", start);
        assertThat(sent.html()).contains("<a href=\"http://localhost:5173/confirm-attendance#t=" + token + "\">");
        assertThat(inbox(d.accountId())).as("nothing to the doctor").isEmpty();
        assertThat(deliveries("ACCOUNT", d.accountId())).isEmpty();

        // the patient opens the link: EP-136, no login
        mvc.perform(GuestFlow.postJson("/api/v1/links/confirm-attendance", tokenBody(token), "en"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.appointmentId").value(a))
                .andExpect(jsonPath("$.doctorName").value("Amel Benali"));
        assertThat(jdbc.queryForObject("select attendance_confirmed_at from scheduling.appointment where id = ?",
                OffsetDateTime.class, a).toInstant()).isEqualTo(NOW);

        // 2 hours before: the 2-hour reminder still goes (log 9.3: attendance doesn't skip it), with a new link
        clock.fixAt(start.minus(Duration.ofHours(2)));
        jb02.remindDue();
        waitForSent("ACCOUNT", patient, 2);
        assertThat(inbox(patient)).extracting(m -> m.get("source_key")).containsExactly(
                "EV-18:a" + a + ":24h:acc" + patient + ":NT-07", "EV-18:a" + a + ":2h:acc" + patient + ":NT-07");
        String second = linkOf(a, CONFIRM_LINK, mail.to(accounts.emailOf(patient)).get(1).text(), "ATTENDANCE",
                start);
        assertThat(second).isNotEqualTo(token);
        mvc.perform(GuestFlow.postJson("/api/v1/links/attendance/inspect", tokenBody(second), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.alreadyConfirmed").value(true));
    }

    @Test
    void t2128_aGuest_byEmail_withTheConfirmLink_andTheManageLinkOpeningOnTheCancelStep() throws Exception {
        PracticeFixtures.Doctor d = doctor("Benali");
        Instant start = NOW.plus(Duration.ofMinutes(90));               // Monday 10:30 in Algiers
        long guest = fixtures.guestAppointment(d, d.offeringIds().getFirst(), start, 20,
                "lina-" + UUID.randomUUID() + "@test.local", "en");
        long profile = profileOf(guest);
        publish(new AppointmentReminderDue(guest, AppointmentReminderDue.TWO_HOURS_BEFORE));

        waitForSent("PROFILE", profile, 1);
        assertThat(deliveries("PROFILE", profile)).singleElement().satisfies(r -> assertThat(r)
                .containsEntry("source_key", "EV-18:a" + guest + ":2h:prof" + profile + ":NT-07")
                .containsEntry("channel", "EMAIL").containsEntry("language", "en").containsEntry("kind", "2h"));
        String email = jdbc.queryForObject("select email from identity.patient_profile where id = ?", String.class,
                profile);
        WebTestSupport.RecordingMailSender.Mail sent = mail.to(email).getFirst();
        assertThat(sent.subject())
                .isEqualTo("Sehatii: reminder of your appointment with Dr Amel Benali on Monday 04/01/2027 at 10:30");
        assertThat(sent.text()).startsWith("Hello Lina,\n\nA reminder of your appointment with Dr Amel Benali on"
                + " Monday 04/01/2027 at 10:30 (Algeria time).\n\nTo confirm that you're coming, open this link:\n"
                + "http://localhost:5173/confirm-attendance#t=")
                .contains("\n\nIf you can't come, please cancel it here:\nhttp://localhost:5173/m#t=");
        linkOf(guest, CONFIRM_LINK, sent.text(), "ATTENDANCE", start);
        linkOf(guest, MANAGE_LINK, sent.text(), "MANAGE", null);
        assertThat(sent.html()).contains("&amp;intent=cancel\">");
        assertThat(inbox(d.accountId())).as("nothing to the doctor").isEmpty();
        assertThat(jdbc.queryForObject("select count(*) from notification.inbox_message where target_id = ?",
                Integer.class, guest)).as("a guest has no bell (FR-NTF-12)").isZero();
    }

    @Test
    void t2128_theChannelRule_anUnverifiedEmailGetsTheBellOnly_aGuestWithoutAnEmailGetsNothing() throws Exception {
        PracticeFixtures.Doctor d = doctor("Benali");
        long unverified = fixtures.patient();
        long a = fixtures.appointmentFor(d, d.offeringIds().getFirst(), "CABINET", unverified,
                NOW.plus(Duration.ofMinutes(90)), 20, "CONFIRMED");
        publish(new AppointmentReminderDue(a, AppointmentReminderDue.TWO_HOURS_BEFORE));
        waitForInbox(unverified, 1);
        assertThat((String) inbox(unverified).getFirst().get("title")).isEqualTo("Rappel de rendez-vous");
        assertThat(deliveries("ACCOUNT", unverified)).as("log 4.7: no email to an unverified address").isEmpty();

        // a patient who turned email off: the bell only
        long quiet = fixtures.patient();
        fixtures.verifyEmail(quiet);
        jdbc.update("insert into identity.channel_preference (account_id, email_enabled, sms_enabled) values (?, false,"
                + " true)", quiet);
        long b = fixtures.appointmentFor(d, d.offeringIds().getFirst(), "CABINET", quiet,
                NOW.plus(Duration.ofMinutes(150)), 20, "CONFIRMED");
        publish(new AppointmentReminderDue(b, AppointmentReminderDue.DAY_BEFORE));
        waitForInbox(quiet, 1);
        assertThat(deliveries("ACCOUNT", quiet)).isEmpty();

        // a guest who gave no email: no channel at all, so no row and no link (FR-NTF-12)
        long guest = fixtures.guestAppointment(d, d.offeringIds().getFirst(), NOW.plus(Duration.ofMinutes(210)), 20,
                null, "fr");
        publish(new AppointmentReminderDue(guest, AppointmentReminderDue.TWO_HOURS_BEFORE));
        Thread.sleep(1500);
        assertThat(rowsAbout(guest)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from scheduling.appointment_link where appointment_id = ?",
                Integer.class, guest)).isZero();
    }

    @Test
    void t2128_nothingForAnAppointmentCancelledOrStartedSince_andARedeliveredEventIsNone() throws Exception {
        PracticeFixtures.Doctor d = doctor("Benali");
        long patient = fixtures.patient();
        fixtures.verifyEmail(patient);
        long cancelled = fixtures.appointmentFor(d, d.offeringIds().getFirst(), "CABINET", patient,
                NOW.plus(Duration.ofMinutes(90)), 20, "CANCELLED_BY_PATIENT");
        long started = fixtures.appointmentFor(d, d.offeringIds().getFirst(), "CABINET", patient,
                NOW.minus(Duration.ofMinutes(30)), 20, "CONFIRMED");
        publish(new AppointmentReminderDue(cancelled, AppointmentReminderDue.TWO_HOURS_BEFORE));
        publish(new AppointmentReminderDue(started, AppointmentReminderDue.TWO_HOURS_BEFORE));
        publish(new AppointmentReminderDue(cancelled, "1h"));

        // the same event twice (a redelivery, JB-09): one message
        long upcoming = fixtures.appointmentFor(d, d.offeringIds().getFirst(), "CABINET", patient,
                NOW.plus(Duration.ofMinutes(150)), 20, "CONFIRMED");
        publish(new AppointmentReminderDue(upcoming, AppointmentReminderDue.TWO_HOURS_BEFORE));
        waitForSent("ACCOUNT", patient, 1);
        publish(new AppointmentReminderDue(upcoming, AppointmentReminderDue.TWO_HOURS_BEFORE));
        Thread.sleep(1500);
        assertThat(rowsAbout(cancelled)).isZero();
        assertThat(rowsAbout(started)).isZero();
        assertThat(inbox(patient)).extracting(m -> m.get("source_key"))
                .containsExactly("EV-18:a" + upcoming + ":2h:acc" + patient + ":NT-07");
        assertThat(deliveries("ACCOUNT", patient)).hasSize(1);
        assertThat(mail.to(accounts.emailOf(patient))).hasSize(1);
    }
}

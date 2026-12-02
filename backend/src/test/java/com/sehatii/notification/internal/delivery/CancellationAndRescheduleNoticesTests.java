package com.sehatii.notification.internal.delivery;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.sehatii.PracticeFixtures;
import com.sehatii.WebTestBase;
import com.sehatii.WebTestSupport;
import com.sehatii.scheduling.AppointmentBooked;
import com.sehatii.scheduling.AppointmentCancelled;
import com.sehatii.scheduling.AppointmentRescheduled;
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
import org.springframework.transaction.support.TransactionTemplate;

/**
 * NT-03 to NT-06 on EV-14 and EV-15 (notification catalog 1.1, section 2; slice 9 guide 0.3, section 2; S9-33 A):
 * T-2122 (NT-03: cancelled by the patient's side, the doctor only), T-2123 (NT-04: cancelled by the doctor's side, the
 * patient side under BR-22, one neutral wording, the reason in no message, BR-38), T-2125 (NT-05: rescheduled, the
 * patient side, a guest gets the new appointment's manage link), T-2126 (NT-06: rescheduled by the patient's side, the
 * doctor; not when the doctor moved it), and T-2127 (a reschedule's EV-14 and EV-13 send nothing: its only messages
 * are NT-05 and NT-06).
 *
 * <p>Nothing publishes EV-14 or EV-15 before slice 8, so the tests publish them in a transaction, as slice 8's
 * cancellation and reschedule will, on appointments written straight into the table. The handlers run after the commit
 * on another thread, so the tests wait for their rows, and for a guest's manage link before the clean-up. The fixture
 * accounts' language is French; the guests' is the one each test gives. Appointment SMS is off (S9-32 B).
 */
class CancellationAndRescheduleNoticesTests extends WebTestBase {

    static final Instant NOW = Instant.parse("2027-01-04T08:00:00Z");      // Monday 09:00 in Algiers
    static final Instant TUESDAY_10 = Instant.parse("2027-01-05T09:00:00Z");
    static final Instant WEDNESDAY_10 = Instant.parse("2027-01-06T09:00:00Z");
    static final Pattern MANAGE_LINK = Pattern.compile("http://localhost:5173/m#t=([A-Za-z0-9_-]{43})");

    @Autowired
    SearchReadModel readModel;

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

    /** A doctor "Amel Benali" whose email is verified (the doctor's messages need it), allowing SMS too. */
    private PracticeFixtures.Doctor doctor(String family) {
        PracticeFixtures.Doctor d = fixtures.doctor(family, "UROLOGY").firstName("Amel").inPerson("CABINET", "2501")
                .windowDays(3).allowedSms().create();
        fixtures.verifyEmail(d.accountId());
        return d;
    }

    private long verifiedPatient() {
        long patient = fixtures.patient();
        fixtures.verifyEmail(patient);
        return patient;
    }

    private void publish(Object... published) {
        transactions.executeWithoutResult(s -> {
            for (Object event : published) {
                events.publishEvent(event);
            }
        });
    }

    /** The appointment cancelled as a reschedule cancels the old one (reasonKind RESCHEDULED, no reason). */
    private void cancelledForReschedule(long appointment) {
        jdbc.update("update scheduling.appointment set status = 'CANCELLED_BY_PATIENT', cancelled_at = now(),"
                + " cancelled_by = 'PATIENT', cancel_reason_kind = 'RESCHEDULED', cancel_reason = null, cancel_late"
                + " = false where id = ?", appointment);
    }

    /** The appointment cancelled by the doctor's side ({@code DOCTOR} or {@code ADMIN}), with a written reason. */
    private void cancelledByDoctorSide(long appointment, String by, String reason) {
        jdbc.update("update scheduling.appointment set status = 'CANCELLED_BY_DOCTOR', cancelled_at = now(),"
                + " cancelled_by = ?, cancel_reason_kind = 'WRITTEN', cancel_reason = ?, cancel_late = false"
                + " where id = ?", by, reason, appointment);
    }

    private long profileOf(long appointment) {
        return jdbc.queryForObject("select patient_profile_id from scheduling.appointment where id = ?", Long.class,
                appointment);
    }

    private String emailOfProfile(long profile) {
        return jdbc.queryForObject("select email from identity.patient_profile where id = ?", String.class, profile);
    }

    private List<Map<String, Object>> deliveries(String kind, long recipient) {
        return jdbc.queryForList("select source_key, channel, template_key, language, status from"
                + " notification.delivery where recipient_kind = ? and recipient_id = ? order by id", kind, recipient);
    }

    private List<Map<String, Object>> inbox(long account) {
        return jdbc.queryForList("select event, title, body, target_kind, target_id, source_key from"
                + " notification.inbox_message where account_id = ? order by id", account);
    }

    private void waitForSent(String kind, long recipient, int count) {
        await().atMost(Duration.ofSeconds(15)).until(() -> deliveries(kind, recipient).stream()
                .filter(r -> "SENT".equals(r.get("status"))).count() == count);
    }

    private void waitForInbox(long account, int count) {
        await().atMost(Duration.ofSeconds(15)).until(() -> inbox(account).size() == count);
    }

    /** True if the token is one of the appointment's MANAGE links, with no expiry. */
    private boolean isManageLinkOf(long appointment, String text) {
        Matcher link = MANAGE_LINK.matcher(text);
        return link.find() && jdbc.queryForObject("select count(*) from scheduling.appointment_link where"
                + " appointment_id = ? and kind = 'MANAGE' and expires_at is null and token_hash = ?", Integer.class,
                appointment, LinkTokens.hashOf(link.group(1))) == 1;
    }

    @Test
    void t2122_nt03_cancelledByThePatientsSide_theDoctorOnly_inAppAndEmailByTheDoctorsChoice() {
        PracticeFixtures.Doctor d = doctor("Benali");
        long patient = verifiedPatient();
        long cancelled = fixtures.appointmentFor(d, d.offeringIds().getFirst(), "CABINET", patient, TUESDAY_10, 20,
                "CANCELLED_BY_PATIENT");
        publish(new AppointmentCancelled(cancelled, d.doctorId(), AppointmentCancelled.PATIENT,
                AppointmentCancelled.NONE));

        waitForSent("ACCOUNT", d.accountId(), 1);
        assertThat(inbox(d.accountId())).singleElement().satisfies(m -> {
            assertThat(m).containsEntry("event", "CANCELLED_BY_PATIENT").containsEntry("title", "Rendez-vous annulé")
                    .containsEntry("target_kind", "APPOINTMENT")
                    .containsEntry("source_key", "EV-14:a" + cancelled + ":acc" + d.accountId() + ":NT-03");
            assertThat(((Number) m.get("target_id")).longValue()).isEqualTo(cancelled);
            assertThat((String) m.get("body"))
                    .isEqualTo("Test Patient a annulé le rendez-vous du mardi 05/01/2027 à 10:00.");
        });
        assertThat(deliveries("ACCOUNT", d.accountId())).extracting(r -> r.get("template_key"))
                .containsExactly("CANCELLED_BY_PATIENT.DOCTOR");
        assertThat(mail.to(accounts.emailOf(d.accountId()))).singleElement().satisfies(m -> {
            assertThat(m.subject()).isEqualTo("Sehatii : rendez-vous annulé le mardi 05/01/2027 à 10:00");
            assertThat(m.text()).startsWith("Bonjour Amel,\n\nTest Patient a annulé son rendez-vous avec vous")
                    .contains("\nhttp://localhost:5173/doctor/agenda\n");
        });
        // nothing to the patient who cancelled (log 9.2)
        assertThat(inbox(patient)).isEmpty();
        assertThat(deliveries("ACCOUNT", patient)).isEmpty();

        // a guest's cancellation is the patient's side too; a doctor who turned email off gets the bell only
        PracticeFixtures.Doctor quiet = doctor("Quiet");
        jdbc.update("insert into identity.channel_preference (account_id, email_enabled, sms_enabled) values (?, false,"
                + " true)", quiet.accountId());
        long guest = fixtures.guestAppointment(quiet, quiet.offeringIds().getFirst(), TUESDAY_10, 20,
                "lina-" + UUID.randomUUID() + "@test.local", "fr");
        publish(new AppointmentCancelled(guest, quiet.doctorId(), AppointmentCancelled.GUEST,
                AppointmentCancelled.NONE));
        waitForInbox(quiet.accountId(), 1);
        assertThat((String) inbox(quiet.accountId()).getFirst().get("body"))
                .isEqualTo("Lina Guest a annulé le rendez-vous du mardi 05/01/2027 à 10:00.");
        assertThat(deliveries("ACCOUNT", quiet.accountId())).isEmpty();
        assertThat(deliveries("PROFILE", profileOf(guest))).as("nothing to the guest who cancelled").isEmpty();
    }

    @Test
    void t2123_nt04_cancelledByTheDoctorsSide_thePatientSide_oneNeutralWording_andTheReasonInNoMessage() {
        PracticeFixtures.Doctor d = doctor("Benali");
        long patient = verifiedPatient();
        // the fixture writes the doctor's reason "The cabinet is closed that day"
        long cancelled = fixtures.appointmentFor(d, d.offeringIds().getFirst(), "CABINET", patient, TUESDAY_10, 20,
                "CANCELLED_BY_DOCTOR");
        publish(new AppointmentCancelled(cancelled, d.doctorId(), AppointmentCancelled.DOCTOR,
                AppointmentCancelled.WRITTEN));

        waitForSent("ACCOUNT", patient, 1);
        assertThat(inbox(patient)).singleElement().satisfies(m -> {
            assertThat(m).containsEntry("event", "CANCELLED_BY_DOCTOR").containsEntry("title", "Rendez-vous annulé")
                    .containsEntry("source_key", "EV-14:a" + cancelled + ":acc" + patient + ":NT-04");
            assertThat((String) m.get("body"))
                    .isEqualTo("Votre rendez-vous avec le Dr Amel Benali du mardi 05/01/2027 à 10:00 a été annulé.");
        });
        assertThat(deliveries("ACCOUNT", patient)).extracting(r -> r.get("channel"))
                .as("the doctor allows SMS, but appointment SMS is off").containsExactly("EMAIL");
        WebTestSupport.RecordingMailSender.Mail sent = mail.to(accounts.emailOf(patient)).getFirst();
        assertThat(sent.subject()).isEqualTo("Sehatii : votre rendez-vous avec le Dr Amel Benali a été annulé");
        assertThat(sent.text()).contains("\nhttp://localhost:5173/appointments/" + cancelled + "\n");
        assertThat(List.of(sent.subject(), sent.text(), sent.html(), (String) inbox(patient).getFirst().get("body")))
                .as("BR-38: the reason is shown on the page the link opens, never in a message")
                .noneMatch(t -> t.contains("closed") || t.contains("cabinet is"));
        assertThat(inbox(d.accountId())).as("nothing to the doctor who cancelled").isEmpty();

        // an admin's cancellation (a suspended doctor, AP-09) to a guest: the same wording, the manage link
        PracticeFixtures.Doctor suspended = doctor("Suspended");
        long guest = fixtures.guestAppointment(suspended, suspended.offeringIds().getFirst(), TUESDAY_10, 20,
                "lina-" + UUID.randomUUID() + "@test.local", "fr");
        cancelledByDoctorSide(guest, "ADMIN", "Account suspended after a complaint");
        publish(new AppointmentCancelled(guest, suspended.doctorId(), AppointmentCancelled.ADMIN,
                AppointmentCancelled.WRITTEN));
        long profile = profileOf(guest);
        waitForSent("PROFILE", profile, 1);
        WebTestSupport.RecordingMailSender.Mail toGuest = mail.to(emailOfProfile(profile)).getFirst();
        assertThat(toGuest.subject()).isEqualTo("Sehatii : votre rendez-vous avec le Dr Amel Suspended a été annulé");
        assertThat(toGuest.text()).contains("du mardi 05/01/2027 à 10:00 (heure d'Algérie) a été annulé")
                .doesNotContain("suspended after").doesNotContain("complaint");
        assertThat(isManageLinkOf(guest, toGuest.text())).as("the manage link opens the read-only page").isTrue();
        assertThat(inbox(suspended.accountId())).isEmpty();
    }

    @Test
    void t2125_nt05_rescheduled_thePatientSide_aboutTheNewAppointment_aGuestGetsItsNewManageLink() {
        PracticeFixtures.Doctor d = doctor("Benali");
        long patient = verifiedPatient();
        long old = fixtures.appointmentFor(d, d.offeringIds().getFirst(), "CABINET", patient, TUESDAY_10, 20,
                "CONFIRMED");
        long moved = fixtures.appointmentFor(d, d.offeringIds().getFirst(), "CABINET", patient, WEDNESDAY_10, 20,
                "CONFIRMED");
        cancelledForReschedule(old);
        publish(new AppointmentRescheduled(old, moved, AppointmentCancelled.PATIENT));

        waitForSent("ACCOUNT", patient, 1);
        assertThat(inbox(patient)).singleElement().satisfies(m -> {
            assertThat(m).containsEntry("event", "RESCHEDULED").containsEntry("title", "Rendez-vous déplacé")
                    .containsEntry("source_key", "EV-15:a" + moved + ":acc" + patient + ":NT-05");
            assertThat(((Number) m.get("target_id")).longValue()).as("the new appointment").isEqualTo(moved);
            assertThat((String) m.get("body")).isEqualTo(
                    "Votre rendez-vous avec le Dr Amel Benali est désormais le mercredi 06/01/2027 à 10:00.");
        });
        assertThat(mail.to(accounts.emailOf(patient))).singleElement().satisfies(m -> {
            assertThat(m.subject()).isEqualTo("Sehatii : votre rendez-vous avec le Dr Amel Benali a été déplacé");
            assertThat(m.text()).contains("\nhttp://localhost:5173/appointments/" + moved + "\n");
        });

        // a guest: the new appointment's manage link (FL-07), in the guest's language
        PracticeFixtures.Doctor g = doctor("Guestdoc");
        long oldGuest = fixtures.guestAppointment(g, g.offeringIds().getFirst(), TUESDAY_10, 20,
                "lina-" + UUID.randomUUID() + "@test.local", "en");
        long newGuest = fixtures.guestAppointment(g, g.offeringIds().getFirst(), WEDNESDAY_10, 20,
                "lina-" + UUID.randomUUID() + "@test.local", "en");
        cancelledForReschedule(oldGuest);
        publish(new AppointmentRescheduled(oldGuest, newGuest, AppointmentCancelled.GUEST));
        long profile = profileOf(newGuest);
        waitForSent("PROFILE", profile, 1);
        WebTestSupport.RecordingMailSender.Mail sent = mail.to(emailOfProfile(profile)).getFirst();
        assertThat(sent.subject()).isEqualTo("Sehatii: your appointment with Dr Amel Guestdoc has moved");
        assertThat(sent.text()).startsWith("Hello Lina,\n\n")
                .contains("is now on Wednesday 06/01/2027 at 10:00 (Algeria time)");
        assertThat(isManageLinkOf(newGuest, sent.text())).as("the new appointment's manage link").isTrue();
        assertThat(isManageLinkOf(oldGuest, sent.text())).isFalse();
    }

    @Test
    void t2126_nt06_rescheduledByThePatientsSide_theDoctor_butNotWhenTheDoctorMovedIt() {
        PracticeFixtures.Doctor d = doctor("Benali");
        long patient = verifiedPatient();
        long old = fixtures.appointmentFor(d, d.offeringIds().getFirst(), "CABINET", patient, TUESDAY_10, 20,
                "CONFIRMED");
        long moved = fixtures.appointmentFor(d, d.offeringIds().getFirst(), "CABINET", patient, WEDNESDAY_10, 20,
                "CONFIRMED");
        cancelledForReschedule(old);
        publish(new AppointmentRescheduled(old, moved, AppointmentCancelled.PATIENT));

        waitForSent("ACCOUNT", d.accountId(), 1);
        assertThat(inbox(d.accountId())).singleElement().satisfies(m -> {
            assertThat(m).containsEntry("event", "RESCHEDULED")
                    .containsEntry("source_key", "EV-15:a" + moved + ":acc" + d.accountId() + ":NT-06");
            assertThat((String) m.get("body"))
                    .isEqualTo("Test Patient a déplacé son rendez-vous au mercredi 06/01/2027 à 10:00.");
        });
        assertThat(mail.to(accounts.emailOf(d.accountId()))).singleElement().satisfies(m -> {
            assertThat(m.subject()).isEqualTo("Sehatii : un rendez-vous déplacé au mercredi 06/01/2027 à 10:00");
            assertThat(m.text()).contains("\nhttp://localhost:5173/doctor/agenda\n");
        });

        // the doctor moved it: the patient gets NT-05, the doctor nothing (log 7.3)
        PracticeFixtures.Doctor mover = doctor("Mover");
        long second = verifiedPatient();
        long before = fixtures.appointmentFor(mover, mover.offeringIds().getFirst(), "CABINET", second, TUESDAY_10, 20,
                "CONFIRMED");
        long after = fixtures.appointmentFor(mover, mover.offeringIds().getFirst(), "CABINET", second, WEDNESDAY_10,
                20, "CONFIRMED");
        cancelledForReschedule(before);
        publish(new AppointmentRescheduled(before, after, AppointmentCancelled.DOCTOR));
        waitForSent("ACCOUNT", second, 1);
        assertThat(inbox(second)).extracting(m -> m.get("event")).containsExactly("RESCHEDULED");
        assertThat(inbox(mover.accountId())).isEmpty();
        assertThat(deliveries("ACCOUNT", mover.accountId())).isEmpty();
    }

    @Test
    void t2127_aReschedulesEv14AndEv13SendNothing_itsOnlyMessagesAreNt05AndNt06() throws Exception {
        PracticeFixtures.Doctor d = doctor("Benali");
        long patient = verifiedPatient();
        long old = fixtures.appointmentFor(d, d.offeringIds().getFirst(), "CABINET", patient, TUESDAY_10, 20,
                "CONFIRMED");
        long moved = fixtures.appointmentFor(d, d.offeringIds().getFirst(), "CABINET", patient, WEDNESDAY_10, 20,
                "CONFIRMED");
        cancelledForReschedule(old);
        // what slice 8's reschedule publishes, in its one transaction (module map 1.2, section 4: "Rescheduling")
        publish(new AppointmentCancelled(old, d.doctorId(), AppointmentCancelled.PATIENT,
                        AppointmentCancelled.RESCHEDULED),
                new AppointmentBooked(moved, d.doctorId(), AppointmentBooked.ONLINE, old),
                new AppointmentRescheduled(old, moved, AppointmentCancelled.PATIENT));

        waitForSent("ACCOUNT", patient, 1);
        waitForSent("ACCOUNT", d.accountId(), 1);
        Thread.sleep(1500);
        assertThat(inbox(patient)).extracting(m -> m.get("source_key"))
                .containsExactly("EV-15:a" + moved + ":acc" + patient + ":NT-05");
        assertThat(inbox(d.accountId())).extracting(m -> m.get("source_key"))
                .containsExactly("EV-15:a" + moved + ":acc" + d.accountId() + ":NT-06");
        assertThat(deliveries("ACCOUNT", patient)).extracting(r -> r.get("template_key"))
                .containsExactly("RESCHEDULED.PATIENT");
        assertThat(deliveries("ACCOUNT", d.accountId())).extracting(r -> r.get("template_key"))
                .containsExactly("RESCHEDULED.DOCTOR");
        assertThat(mail.to(accounts.emailOf(patient))).hasSize(1);
        assertThat(mail.to(accounts.emailOf(d.accountId()))).hasSize(1);

        // a SYSTEM cancellation isn't one v1 makes: nothing
        long other = fixtures.appointmentFor(d, d.offeringIds().getFirst(), "CABINET", patient,
                TUESDAY_10.plusSeconds(3600), 20, "CANCELLED_BY_PATIENT");
        publish(new AppointmentCancelled(other, d.doctorId(), AppointmentCancelled.SYSTEM, AppointmentCancelled.NONE));
        Thread.sleep(1500);
        assertThat(jdbc.queryForObject("select count(*) from notification.inbox_message where target_id = ?",
                Integer.class, other)).isZero();
    }
}

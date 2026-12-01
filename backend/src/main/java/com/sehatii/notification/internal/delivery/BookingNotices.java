package com.sehatii.notification.internal.delivery;

import com.sehatii.identity.AccountDirectory;
import com.sehatii.identity.AccountView;
import com.sehatii.identity.ChannelChoices;
import com.sehatii.identity.PatientProfileView;
import com.sehatii.identity.PatientProfiles;
import com.sehatii.notification.internal.channels.ChannelRule;
import com.sehatii.notification.internal.channels.ChannelRule.Channel;
import com.sehatii.notification.internal.channels.DoctorChannels;
import com.sehatii.notification.internal.inbox.InboxStore;
import com.sehatii.notification.internal.render.Templates;
import com.sehatii.practitioner.PracticeQuery;
import com.sehatii.scheduling.AppointmentBooked;
import com.sehatii.scheduling.AppointmentFacts;
import com.sehatii.scheduling.AppointmentMessageFacts;
import com.sehatii.shared.AppointmentSms;
import com.sehatii.shared.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * NT-01 and NT-02, booking confirmed (notification catalog 1.1, section 2; FR-NTF-01, FR-NTF-02; log 9.2), on EV-13
 * AppointmentBooked: SQ-11's handler, with the first attempt of each delivery.
 * <ol>
 *   <li>An EV-13 with {@code replacesAppointmentId} set sends nothing: a reschedule's messages are NT-05 and NT-06,
 *       on EV-15 (FR-NTF-06; finding 3). A {@code DOCTOR_ENTERED} one sends nothing either: manual entries are V1-D
 *       (F1, FR-NTF-07).</li>
 *   <li>IF-10's facts; the doctor's allowed channels from notification's own copy ({@link DoctorChannels}).</li>
 *   <li><b>NT-01, the patient side:</b> a registered patient gets the bell's message and the channels BR-22 allows
 *       ({@link ChannelRule#forPatientAccount}, IF-01's choices read now); a guest gets the email if given and allowed
 *       ({@link ChannelRule#forGuest}, IF-03's profile), never in-app.</li>
 *   <li><b>NT-02, the doctor:</b> the bell's message, and the email by the doctor's own choice
 *       ({@link ChannelRule#forDoctor}). EV-13's channel is ONLINE here, so the doctor is always told.</li>
 *   <li>The in-app rows are written first (FR-NTF-08), then a delivery row per channel (DV-01), each with the
 *       appointment's id only (S5-02 B, rule N-3), then each new row's first attempt ({@link DeliveryAttempts}).</li>
 * </ol>
 * Every row's source key is EV-13's appointment, the recipient and the message (log 9.6; slice 9 guide 0.1, section 4,
 * item 3), so a redelivered event writes nothing twice and attempts nothing again: JB-01 takes any row left due.
 *
 * <p>Like NT-14's listener it runs after the booking commits, on another thread, and the event publication registry
 * keeps EV-13 until it returns (S7-04 A); it opens no transaction around itself, so each row commits on its own and no
 * transaction is held while an email goes. An appointment, an account or a doctor that no longer exists gets nothing,
 * and the publication completes. Bookings made before this listener existed got no publication (slice 7 guide 0.1).
 */
@Component
public class BookingNotices {

    private static final Logger log = LoggerFactory.getLogger(BookingNotices.class);

    /** The bell's event of both messages (contract 1.1, {@code NotificationEvent}; V007). */
    static final String EVENT = "BOOKING_CONFIRMED";

    private final AppointmentFacts facts;
    private final DoctorChannels doctorChannels;
    private final AccountDirectory directory;
    private final PatientProfiles profiles;
    private final PracticeQuery practice;
    private final AppointmentMessages messages;
    private final InboxStore inbox;
    private final DeliveryStore deliveries;
    private final DeliveryAttempts attempts;
    private final AppointmentSms appointmentSms;
    private final Clock clock;

    BookingNotices(AppointmentFacts facts, DoctorChannels doctorChannels, AccountDirectory directory,
            PatientProfiles profiles, PracticeQuery practice, AppointmentMessages messages, InboxStore inbox,
            DeliveryStore deliveries, DeliveryAttempts attempts, AppointmentSms appointmentSms, Clock clock) {
        this.facts = facts;
        this.doctorChannels = doctorChannels;
        this.directory = directory;
        this.profiles = profiles;
        this.practice = practice;
        this.messages = messages;
        this.inbox = inbox;
        this.deliveries = deliveries;
        this.attempts = attempts;
        this.appointmentSms = appointmentSms;
        this.clock = clock;
    }

    /** The source key of one message of one EV-13: {@code EV-13:a<appointment>:<recipient>:<message>} (log 9.6). */
    static String sourceKey(long appointmentId, String recipient, String message) {
        return "EV-13:a" + appointmentId + ":" + recipient + ":" + message;
    }

    @Async
    @TransactionalEventListener
    public void on(AppointmentBooked event) {
        if (event.replacesAppointmentId() != null) {
            log.info("EV-13 for appointment {}: a reschedule's booking, sent as NT-05 and NT-06",
                    event.appointmentId());
            return;
        }
        if (!AppointmentBooked.ONLINE.equals(event.channel())) {
            log.info("EV-13 for appointment {}: channel {} sends nothing in v1", event.appointmentId(),
                    event.channel());
            return;
        }
        Optional<AppointmentMessageFacts> found = facts.facts(event.appointmentId());
        if (found.isEmpty()) {
            log.info("EV-13 for appointment {}: no such appointment now; nothing to send", event.appointmentId());
            return;
        }
        AppointmentMessageFacts f = found.get();
        Optional<DoctorChannels.Allowed> allowed = doctorChannels.of(f.doctorId());
        if (allowed.isEmpty()) {
            log.info("EV-13 for appointment {}: doctor {} doesn't exist now; nothing to send", f.appointmentId(),
                    f.doctorId());
            return;
        }
        Instant now = clock.now();
        List<Long> written = new ArrayList<>();
        toPatient(f, allowed.get(), now, written);
        toDoctor(f, now, written);
        for (Long id : written) {
            attempts.attempt(id);
        }
    }

    /** NT-01. */
    private void toPatient(AppointmentMessageFacts f, DoctorChannels.Allowed allowed, Instant now, List<Long> written) {
        String template = AppointmentMessages.BOOKING_CONFIRMED_PATIENT;
        if ("ACCOUNT".equals(f.origin()) && f.patientAccountId() != null) {
            long accountId = f.patientAccountId();
            Optional<AccountView> account = directory.accounts(List.of(accountId)).stream().findFirst();
            if (account.isEmpty()) {
                log.info("NT-01 for appointment {}: the patient's account is gone", f.appointmentId());
                return;
            }
            ChannelChoices choices = directory.channelChoices(List.of(accountId)).stream().findFirst()
                    .orElse(new ChannelChoices(accountId, true, true, false));
            Set<Channel> channels = ChannelRule.forPatientAccount(allowed, choices, appointmentSms.enabled());
            String key = sourceKey(f.appointmentId(), "acc" + accountId, "NT-01");
            write(f, template, account.get().language(), "ACCOUNT", accountId, channels, key, now, written);
        } else if ("GUEST".equals(f.origin())) {
            Optional<PatientProfileView> profile = profiles.profiles(List.of(f.patientProfileId())).stream()
                    .findFirst();
            if (profile.isEmpty()) {
                log.info("NT-01 for appointment {}: the guest's profile is gone", f.appointmentId());
                return;
            }
            boolean gaveEmail = profile.get().email() != null && !profile.get().email().isBlank();
            Set<Channel> channels = ChannelRule.forGuest(allowed, gaveEmail, appointmentSms.enabled());
            String key = sourceKey(f.appointmentId(), "prof" + f.patientProfileId(), "NT-01");
            write(f, template, profile.get().language(), "PROFILE", f.patientProfileId(), channels, key, now,
                    written);
        }
    }

    /** NT-02. */
    private void toDoctor(AppointmentMessageFacts f, Instant now, List<Long> written) {
        Optional<Long> accountId = practice.doctor(f.doctorId()).map(PracticeQuery.DoctorFacts::accountId);
        Optional<AccountView> account = accountId.flatMap(id -> directory.accounts(List.of(id)).stream().findFirst());
        if (account.isEmpty()) {
            log.info("NT-02 for appointment {}: the doctor's account is gone", f.appointmentId());
            return;
        }
        long id = account.get().accountId();
        ChannelChoices choices = directory.channelChoices(List.of(id)).stream().findFirst()
                .orElse(new ChannelChoices(id, true, true, false));
        String key = sourceKey(f.appointmentId(), "acc" + id, "NT-02");
        write(f, AppointmentMessages.BOOKING_CONFIRMED_DOCTOR, account.get().language(), "ACCOUNT", id,
                ChannelRule.forDoctor(choices), key, now, written);
    }

    /** The in-app row first, for an account; then a delivery row per other channel; the new rows' ids collected. */
    private void write(AppointmentMessageFacts f, String template, String language, String recipientKind,
            long recipientId, Set<Channel> channels, String key, Instant now, List<Long> written) {
        String lang = Templates.language(language);
        if (channels.contains(Channel.IN_APP) && "ACCOUNT".equals(recipientKind)) {
            Templates.InApp text = messages.inApp(template, f, lang);
            inbox.insert(recipientId, EVENT, text.title(), text.body(), "APPOINTMENT", f.appointmentId(), key, now);
        }
        for (Channel channel : List.of(Channel.EMAIL, Channel.SMS)) {
            if (channels.contains(channel)) {
                deliveries.insertAppointmentMessage(key, channel.name(), template, lang, recipientKind, recipientId,
                        f.appointmentId(), now).ifPresent(written::add);
            }
        }
    }
}

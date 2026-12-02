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
import org.springframework.stereotype.Component;

/**
 * Writes one appointment message to its recipients (SQ-11's handler, shared by the listeners of EV-13, EV-14 and
 * EV-15 since slice 9's D2, and EV-18 since D3; notification catalog 1.1, section 2):
 * <ol>
 *   <li>IF-10's facts of the appointment the message is about; the doctor's allowed channels from notification's own
 *       copy ({@link DoctorChannels}).</li>
 *   <li><b>The patient side</b>, when the notice has a patient template: a registered patient gets the bell's message
 *       and the channels BR-22 allows ({@link ChannelRule#forPatientAccount}, IF-01's choices read now); a guest gets
 *       what BR-22 allows a guest ({@link ChannelRule#forGuest}, IF-03's profile), never in-app; a doctor-entered
 *       patient gets nothing (V1-D, F1).</li>
 *   <li><b>The doctor</b>, when the notice has a doctor template: the bell's message and the email by the doctor's
 *       own choice ({@link ChannelRule#forDoctor}).</li>
 *   <li>The in-app rows first (FR-NTF-08), then a delivery row per other channel (DV-01), each with the appointment's
 *       id only (S5-02 B, rule N-3), then each new row's first attempt ({@link DeliveryAttempts}).</li>
 * </ol>
 * Every row's source key is {@code <event>:a<appointment>:<recipient>:<message>} (log 9.6), with a reminder's kind
 * after the appointment ({@code EV-18:a1042:24h:prof311:NT-07}, slice 9 guide 0.1, section 4, item 3), so a
 * redelivered event writes and attempts nothing again: JB-01 takes any row left due. The kind is also kept in the
 * delivery row's {@code params}, for the attempts. An appointment, an account or a doctor that no
 * longer exists gets nothing. It opens no transaction: each row commits on its own, and no transaction is held while
 * an email goes.
 */
@Component
public class AppointmentNotices {

    private static final Logger log = LoggerFactory.getLogger(AppointmentNotices.class);

    /**
     * One message about one appointment: the event it comes from ({@code EV-13}...), the bell's event (contract 1.1,
     * {@code NotificationEvent}), and the template key and message id for each side, or null for a side that gets
     * nothing.
     */
    public record Notice(String source, String bellEvent, String patientTemplate, String patientMessage,
            String doctorTemplate, String doctorMessage) {
    }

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

    AppointmentNotices(AppointmentFacts facts, DoctorChannels doctorChannels, AccountDirectory directory,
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

    /** The source key of one message: {@code <event>:a<appointment>:<recipient>:<message>} (log 9.6). */
    static String sourceKey(String source, long appointmentId, String recipient, String message) {
        return sourceKey(source, appointmentId, null, recipient, message);
    }

    /** The same, with a reminder's kind after the appointment when it has one (NT-07). */
    static String sourceKey(String source, long appointmentId, String kind, String recipient, String message) {
        return source + ":a" + appointmentId + (kind == null ? "" : ":" + kind) + ":" + recipient + ":" + message;
    }

    /** The notice about this appointment, to the sides it names. */
    public void send(Notice notice, long appointmentId) {
        send(notice, appointmentId, null);
    }

    /** The same, for a reminder of this kind ({@code 24h} or {@code 2h}; null for any other message). */
    public void send(Notice notice, long appointmentId, String kind) {
        Optional<AppointmentMessageFacts> found = facts.facts(appointmentId);
        if (found.isEmpty()) {
            log.info("{} for appointment {}: no such appointment now; nothing to send", notice.source(),
                    appointmentId);
            return;
        }
        AppointmentMessageFacts f = found.get();
        Optional<DoctorChannels.Allowed> allowed = doctorChannels.of(f.doctorId());
        if (allowed.isEmpty()) {
            log.info("{} for appointment {}: doctor {} doesn't exist now; nothing to send", notice.source(),
                    f.appointmentId(), f.doctorId());
            return;
        }
        Instant now = clock.now();
        List<Long> written = new ArrayList<>();
        if (notice.patientTemplate() != null) {
            toPatient(notice, f, allowed.get(), kind, now, written);
        }
        if (notice.doctorTemplate() != null) {
            toDoctor(notice, f, kind, now, written);
        }
        for (Long id : written) {
            attempts.attempt(id);
        }
    }

    private void toPatient(Notice notice, AppointmentMessageFacts f, DoctorChannels.Allowed allowed, String kind,
            Instant now, List<Long> written) {
        String template = notice.patientTemplate();
        if ("ACCOUNT".equals(f.origin()) && f.patientAccountId() != null) {
            long accountId = f.patientAccountId();
            Optional<AccountView> account = directory.accounts(List.of(accountId)).stream().findFirst();
            if (account.isEmpty()) {
                log.info("{} for appointment {}: the patient's account is gone", notice.patientMessage(),
                        f.appointmentId());
                return;
            }
            ChannelChoices choices = directory.channelChoices(List.of(accountId)).stream().findFirst()
                    .orElse(new ChannelChoices(accountId, true, true, false));
            Set<Channel> channels = ChannelRule.forPatientAccount(allowed, choices, appointmentSms.enabled());
            String key = sourceKey(notice.source(), f.appointmentId(), kind, "acc" + accountId,
                    notice.patientMessage());
            write(notice, f, template, account.get().language(), "ACCOUNT", accountId, channels, key, kind, now,
                    written);
        } else if ("GUEST".equals(f.origin())) {
            Optional<PatientProfileView> profile = profiles.profiles(List.of(f.patientProfileId())).stream()
                    .findFirst();
            if (profile.isEmpty()) {
                log.info("{} for appointment {}: the guest's profile is gone", notice.patientMessage(),
                        f.appointmentId());
                return;
            }
            boolean gaveEmail = profile.get().email() != null && !profile.get().email().isBlank();
            Set<Channel> channels = ChannelRule.forGuest(allowed, gaveEmail, appointmentSms.enabled());
            String key = sourceKey(notice.source(), f.appointmentId(), kind, "prof" + f.patientProfileId(),
                    notice.patientMessage());
            write(notice, f, template, profile.get().language(), "PROFILE", f.patientProfileId(), channels, key, kind,
                    now, written);
        }
    }

    private void toDoctor(Notice notice, AppointmentMessageFacts f, String kind, Instant now, List<Long> written) {
        Optional<Long> accountId = practice.doctor(f.doctorId()).map(PracticeQuery.DoctorFacts::accountId);
        Optional<AccountView> account = accountId.flatMap(id -> directory.accounts(List.of(id)).stream().findFirst());
        if (account.isEmpty()) {
            log.info("{} for appointment {}: the doctor's account is gone", notice.doctorMessage(),
                    f.appointmentId());
            return;
        }
        long id = account.get().accountId();
        ChannelChoices choices = directory.channelChoices(List.of(id)).stream().findFirst()
                .orElse(new ChannelChoices(id, true, true, false));
        String key = sourceKey(notice.source(), f.appointmentId(), kind, "acc" + id, notice.doctorMessage());
        write(notice, f, notice.doctorTemplate(), account.get().language(), "ACCOUNT", id,
                ChannelRule.forDoctor(choices), key, kind, now, written);
    }

    /** The in-app row first, for an account; then a delivery row per other channel; the new rows' ids collected. */
    private void write(Notice notice, AppointmentMessageFacts f, String template, String language,
            String recipientKind, long recipientId, Set<Channel> channels, String key, String kind, Instant now,
            List<Long> written) {
        String lang = Templates.language(language);
        if (channels.contains(Channel.IN_APP) && "ACCOUNT".equals(recipientKind)) {
            Templates.InApp text = messages.inApp(template, f, lang);
            inbox.insert(recipientId, notice.bellEvent(), text.title(), text.body(), "APPOINTMENT", f.appointmentId(),
                    key, now);
        }
        for (Channel channel : List.of(Channel.EMAIL, Channel.SMS)) {
            if (channels.contains(channel)) {
                deliveries.insertAppointmentMessage(key, channel.name(), template, lang, recipientKind, recipientId,
                        f.appointmentId(), kind, now).ifPresent(written::add);
            }
        }
    }
}

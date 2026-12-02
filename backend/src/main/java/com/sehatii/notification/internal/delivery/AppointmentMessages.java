package com.sehatii.notification.internal.delivery;

import com.sehatii.identity.AccountDirectory;
import com.sehatii.identity.AccountView;
import com.sehatii.identity.PatientProfileView;
import com.sehatii.identity.PatientProfiles;
import com.sehatii.notification.internal.render.Templates;
import com.sehatii.practitioner.PracticeQuery;
import com.sehatii.scheduling.AppointmentFacts;
import com.sehatii.scheduling.AppointmentLinks;
import com.sehatii.scheduling.AppointmentMessageFacts;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * The appointment messages' texts (notification catalog 1.1, sections 2 and 5; log 9.5; S5-38 d): who they name,
 * when, and the link. The minimum: the other party's name (the doctor's for the patient side, the patient's for the
 * doctor), the date and the time in Algeria time, and a link; never a reason (BR-38), never someone else's contact.
 * <ul>
 *   <li>{@link #inApp}: the bell's title and body, written once by the handler in the account's language.</li>
 *   <li>{@link #email}: an email delivery, rendered at each attempt (job catalog 1.2, JB-01): the address read now
 *       through IF-01 (an ACCOUNT recipient, whose email must be verified, log 4.7) or IF-03 (a PROFILE recipient), and
 *       a guest's manage link minted now through IF-11 (S5-02 B).</li>
 * </ul>
 * The same rules serve the cancellation and reschedule messages (NT-03 to NT-06, slice 9's D2): the facts are those
 * of the appointment the message is about (the cancelled one; the new one of a reschedule). The reminder (NT-07,
 * D3) carries two links: the confirm-attendance link {@code <host>/confirm-attendance#t=<token>} (CV-15), an
 * ATTENDANCE token minted now that expires at the start, and a cancel link, the manage link with
 * {@code &intent=cancel} for a guest (CN4-05) and the appointment page for a registered patient.
 * The links (slice 9 guide 0.1, section 4, item 5): a guest's manage link {@code <host>/m#t=<token>} (CV-15); a
 * registered patient's appointment page and the doctor's agenda, the frontend's routes, which no document fixes, so
 * they're configuration ({@code sehatii.links.appointment-path}, {@code sehatii.links.agenda-path}).
 */
@Component
public class AppointmentMessages {

    /** NT-01's template key, to the patient side (S5-38 a). */
    public static final String BOOKING_CONFIRMED_PATIENT = "BOOKING_CONFIRMED.PATIENT";
    /** NT-02's template key, to the doctor. */
    public static final String BOOKING_CONFIRMED_DOCTOR = "BOOKING_CONFIRMED.DOCTOR";

    /** NT-03's template key: cancelled by the patient's side, to the doctor (slice 9's D2). */
    public static final String CANCELLED_BY_PATIENT_DOCTOR = "CANCELLED_BY_PATIENT.DOCTOR";
    /** NT-04's template key: cancelled by the doctor's side, to the patient side, one neutral wording (S5-38 c). */
    public static final String CANCELLED_BY_DOCTOR_PATIENT = "CANCELLED_BY_DOCTOR.PATIENT";
    /** NT-05's template key: rescheduled, to the patient side. */
    public static final String RESCHEDULED_PATIENT = "RESCHEDULED.PATIENT";
    /** NT-06's template key: rescheduled by the patient's side, to the doctor. */
    public static final String RESCHEDULED_DOCTOR = "RESCHEDULED.DOCTOR";
    /** NT-07's template key: the reminder, 24 hours or 2 hours before, to the patient side (slice 9's D3). */
    public static final String REMINDER_PATIENT = "REMINDER.PATIENT";

    /** The appointment templates this class renders. */
    static final Set<String> KEYS = Set.of(BOOKING_CONFIRMED_PATIENT, BOOKING_CONFIRMED_DOCTOR,
            CANCELLED_BY_PATIENT_DOCTOR, CANCELLED_BY_DOCTOR_PATIENT, RESCHEDULED_PATIENT, RESCHEDULED_DOCTOR,
            REMINDER_PATIENT);

    /** The address and the email of one attempt. */
    record Prepared(String to, Templates.Email email) {
    }

    private final AppointmentFacts facts;
    private final AppointmentLinks links;
    private final AccountDirectory directory;
    private final PatientProfiles profiles;
    private final PracticeQuery practice;
    private final Templates templates;
    private final String baseUrl;
    private final String appointmentPath;
    private final String agendaPath;

    AppointmentMessages(AppointmentFacts facts, AppointmentLinks links, AccountDirectory directory,
            PatientProfiles profiles, PracticeQuery practice, Templates templates,
            @Value("${sehatii.links.base-url}") String baseUrl,
            @Value("${sehatii.links.appointment-path:/appointments/{id}}") String appointmentPath,
            @Value("${sehatii.links.agenda-path:/doctor/agenda}") String agendaPath) {
        this.facts = facts;
        this.links = links;
        this.directory = directory;
        this.profiles = profiles;
        this.practice = practice;
        this.templates = templates;
        this.baseUrl = baseUrl;
        this.appointmentPath = appointmentPath;
        this.agendaPath = agendaPath;
    }

    /** True for a template key this class renders. */
    static boolean handles(String templateKey) {
        return KEYS.contains(templateKey);
    }

    /** The doctor's side of a template key ends in {@code .DOCTOR}; every other is the patient side's. */
    static boolean toDoctor(String templateKey) {
        return templateKey.endsWith(".DOCTOR");
    }

    /** The in-app title and body of this message about this appointment, in this language, as written now. */
    public Templates.InApp inApp(String templateKey, AppointmentMessageFacts f, String language) {
        String lang = Templates.language(language);
        return templates.inApp(templateKey, lang, otherParty(templateKey, f), templates.date(f.startAt(), lang),
                templates.time(f.startAt()), "", "");
    }

    /**
     * The email of one delivery row, rendered now.
     *
     * @throws RenderException when the appointment, the recipient or the address is gone, the email isn't verified,
     *         the link can't be minted, or a text is missing
     */
    Prepared email(DeliveryStore.Row row) {
        if (row.appointmentId() == null) {
            throw new RenderException("no appointment id in the row");
        }
        AppointmentMessageFacts f = facts.facts(row.appointmentId())
                .orElseThrow(() -> new RenderException("the appointment is gone"));
        Recipient recipient = recipient(row);
        String lang = Templates.language(row.language());
        String greeting = recipient.firstName() == null || recipient.firstName().isBlank()
                ? templates.text("greeting.plain", lang)
                : templates.text("greeting.named", lang, recipient.firstName().strip());
        Templates.Email email;
        try {
            String name = otherParty(row.templateKey(), f);
            String date = templates.date(f.startAt(), lang);
            String time = templates.time(f.startAt());
            email = REMINDER_PATIENT.equals(row.templateKey())
                    ? templates.email(row.templateKey(), lang, name, date, time, confirmLink(f), greeting,
                            cancelLink(f))
                    : templates.email(row.templateKey(), lang, name, date, time, link(row.templateKey(), f),
                            greeting);
        } catch (Templates.MissingTextException e) {
            throw new RenderException(e.getMessage());
        }
        return new Prepared(recipient.email(), email);
    }

    private record Recipient(String email, String firstName) {
    }

    private Recipient recipient(DeliveryStore.Row row) {
        if ("ACCOUNT".equals(row.recipientKind())) {
            AccountView account = directory.accounts(List.of(row.recipientId())).stream().findFirst()
                    .orElseThrow(() -> new RenderException("the recipient account is gone"));
            if (!account.emailVerified()) {
                throw new RenderException("the recipient's email isn't verified");
            }
            return new Recipient(account.email(), account.firstName());
        }
        if ("PROFILE".equals(row.recipientKind())) {
            PatientProfileView profile = profiles.profiles(List.of(row.recipientId())).stream().findFirst()
                    .orElseThrow(() -> new RenderException("the recipient profile is gone"));
            if (profile.email() == null || profile.email().isBlank()) {
                throw new RenderException("the recipient profile has no email");
            }
            return new Recipient(profile.email(), profile.firstName());
        }
        throw new RenderException("no appointment message to a " + row.recipientKind() + " recipient");
    }

    /** The link of the message: the agenda for the doctor; the manage link or the appointment page for the patient. */
    private String link(String templateKey, AppointmentMessageFacts f) {
        String base = Links.base(baseUrl);
        if (toDoctor(templateKey)) {
            return base + agendaPath;
        }
        if ("GUEST".equals(f.origin())) {
            try {
                return base + "/m#t=" + links.mint(f.appointmentId(), AppointmentLinks.LinkKind.MANAGE);
            } catch (IllegalStateException e) {
                throw new RenderException("the manage link can't be minted");
            }
        }
        return base + appointmentPath.replace("{id}", String.valueOf(f.appointmentId()));
    }

    /** NT-07's confirm-attendance link (CV-15): a new ATTENDANCE token, expiring at the start (IF-11). */
    private String confirmLink(AppointmentMessageFacts f) {
        try {
            return Links.base(baseUrl) + "/confirm-attendance#t="
                    + links.mint(f.appointmentId(), AppointmentLinks.LinkKind.ATTENDANCE);
        } catch (IllegalStateException e) {
            throw new RenderException("the attendance link can't be minted");
        }
    }

    /**
     * NT-07's cancel link: a guest's manage link opening on the cancel step ({@code &intent=cancel}, CV-15, CN4-05);
     * the appointment page for a registered patient, where the cancel button is.
     */
    private String cancelLink(AppointmentMessageFacts f) {
        String link = link(REMINDER_PATIENT, f);
        return "GUEST".equals(f.origin()) ? link + "&intent=cancel" : link;
    }

    /** The name a message carries: the doctor's for the patient side, the patient's for the doctor (S5-38 d). */
    private String otherParty(String templateKey, AppointmentMessageFacts f) {
        if (toDoctor(templateKey)) {
            Optional<PatientProfileView> profile = profiles.profiles(List.of(f.patientProfileId())).stream()
                    .findFirst();
            String name = profile.map(p -> fullName(p.firstName(), p.familyName())).orElse("");
            if (name.isEmpty() && f.patientAccountId() != null) {
                name = directory.accounts(List.of(f.patientAccountId())).stream().findFirst()
                        .map(a -> fullName(a.firstName(), a.familyName())).orElse("");
            }
            return name;
        }
        return practice.doctor(f.doctorId())
                .flatMap(d -> directory.accounts(List.of(d.accountId())).stream().findFirst())
                .map(a -> fullName(a.firstName(), a.familyName())).orElse("");
    }

    private static String fullName(String first, String family) {
        return ((first == null ? "" : first.strip()) + " " + (family == null ? "" : family.strip())).strip();
    }
}

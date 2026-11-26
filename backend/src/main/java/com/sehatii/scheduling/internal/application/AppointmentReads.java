package com.sehatii.scheduling.internal.application;

import com.sehatii.directory.ReferenceData;
import com.sehatii.directory.ReferenceKind;
import com.sehatii.identity.AccountDirectory;
import com.sehatii.identity.AccountView;
import com.sehatii.identity.PatientProfileView;
import com.sehatii.identity.PatientProfiles;
import com.sehatii.practitioner.PracticeQuery;
import com.sehatii.practitioner.PracticeQuery.CardOffering;
import com.sehatii.practitioner.PracticeQuery.DoctorCard;
import com.sehatii.practitioner.PracticeQuery.OfferingFacts;
import com.sehatii.scheduling.internal.application.Agenda.AgendaDayOff;
import com.sehatii.scheduling.internal.application.Agenda.AgendaWindow;
import com.sehatii.scheduling.internal.application.AppointmentListItem.ListDoctor;
import com.sehatii.scheduling.internal.application.AppointmentListItem.ListOffering;
import com.sehatii.scheduling.internal.application.AppointmentListItem.LocationLine;
import com.sehatii.scheduling.internal.application.PracticeAppointment.PracticeActions;
import com.sehatii.scheduling.internal.application.PracticeAppointment.PracticeOffering;
import com.sehatii.scheduling.internal.application.PracticeAppointment.PracticePatient;
import com.sehatii.scheduling.internal.application.PracticeAppointment.PracticeType;
import com.sehatii.scheduling.internal.domain.Appointment;
import com.sehatii.scheduling.internal.domain.AppointmentActions;
import com.sehatii.scheduling.internal.domain.AppointmentStatus;
import com.sehatii.scheduling.internal.domain.OfferingType;
import com.sehatii.scheduling.internal.domain.Origin;
import com.sehatii.scheduling.internal.persistence.AppointmentRepository;
import com.sehatii.shared.Clock;
import com.sehatii.shared.CodedException;
import com.sehatii.shared.ErrorCode;
import com.sehatii.shared.InvalidFieldsException;
import com.sehatii.shared.NotFoundException;
import com.sehatii.shared.Problem;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Slice 7's reads (D3): the patient's upcoming list and one appointment (EP-112, EP-113), the guest's appointment
 * (EP-114, which completes SQ-03 with slice 1's manage gate), and the doctor's agenda and one appointment (EP-115,
 * EP-116). Ownership answers 404 exactly like a missing record (permissions 1.8, OWN-01 to OWN-03; CV-09.2). The
 * computed actions are S9-31 A's {@link AppointmentActions}, on IF-19's clock.
 */
@Service
public class AppointmentReads {

    /** Contract 1.1: {@code size} from 1 to 50, 10 by default; {@code page} from 1 (S-10). */
    public static final int MAX_SIZE = 50;
    public static final int DEFAULT_SIZE = 10;

    /** S4-34: the agenda covers at most 7 days, both ends counted. */
    public static final int MAX_AGENDA_DAYS = 7;

    /** Contract 1.1, {@code Agenda.appointments}: at most 500. */
    static final int MAX_AGENDA_APPOINTMENTS = 500;

    /** FR-CAN-07: every status that isn't terminal; NO_SHOW included, it stays until its end passes. */
    static final Set<AppointmentStatus> UPCOMING = EnumSet.complementOf(EnumSet.copyOf(AppointmentActions.TERMINAL));

    /** W-50: the cancelled ones show only with includeCancelled. REJECTED and EXPIRED belong to ST5's requests. */
    static final Set<AppointmentStatus> CANCELLED =
            EnumSet.of(AppointmentStatus.CANCELLED_BY_PATIENT, AppointmentStatus.CANCELLED_BY_DOCTOR);

    private final AppointmentRepository appointments;
    private final AppointmentViews views;
    private final PracticeQuery practice;
    private final ReferenceData reference;
    private final AccountDirectory accounts;
    private final PatientProfiles profiles;
    private final Clock clock;

    AppointmentReads(AppointmentRepository appointments, AppointmentViews views, PracticeQuery practice,
            ReferenceData reference, AccountDirectory accounts, PatientProfiles profiles, Clock clock) {
        this.appointments = appointments;
        this.views = views;
        this.practice = practice;
        this.reference = reference;
        this.accounts = accounts;
        this.profiles = profiles;
        this.clock = clock;
    }

    /**
     * EP-112's and EP-115's parameters (check 6 of permissions 1.8): {@code page} from 1, {@code size} from 1 to 50,
     * {@code to} from {@code from} to {@code from} + 6. A null argument isn't checked. Every problem at once.
     */
    public static void checkParameters(Integer page, Integer size, LocalDate from, LocalDate to) {
        List<Problem.FieldProblem> problems = new ArrayList<>();
        if (page != null && page < 1) {
            problems.add(InvalidFieldsException.field("page", ErrorCode.OUT_OF_RANGE,
                    Map.of("min", 1, "max", Integer.MAX_VALUE)));
        }
        if (size != null && (size < 1 || size > MAX_SIZE)) {
            problems.add(InvalidFieldsException.field("size", ErrorCode.OUT_OF_RANGE,
                    Map.of("min", 1, "max", MAX_SIZE)));
        }
        if (from != null && to != null && (to.isBefore(from) || to.isAfter(from.plusDays(MAX_AGENDA_DAYS - 1)))) {
            problems.add(InvalidFieldsException.field("to", ErrorCode.OUT_OF_RANGE,
                    Map.of("min", from.toString(), "max", from.plusDays(MAX_AGENDA_DAYS - 1).toString())));
        }
        if (!problems.isEmpty()) {
            throw new InvalidFieldsException(problems);
        }
    }

    /** EP-112: the caller's upcoming appointments, soonest first (V005's {@code appointment_patient_upcoming_ix}). */
    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('APPOINTMENT_MANAGE_OWN')")
    public AppointmentPage upcomingForPatient(long accountId, int page, int size, String language) {
        Instant now = clock.now();
        long total = appointments.countByPatientAccountIdAndStatusInAndEndAtAfter(accountId, UPCOMING, now);
        int totalPages = (int) ((total + size - 1) / size);
        long offset = (long) (page - 1) * size;
        if (offset >= total) {
            return new AppointmentPage(List.of(), page, size, total, totalPages);
        }
        List<Appointment> found = appointments.findByPatientAccountIdAndStatusInAndEndAtAfter(accountId, UPCOMING,
                now, PageRequest.of(page - 1, size, Sort.by("startAt", "id")));
        return new AppointmentPage(listItems(found, language), page, size, total, totalPages);
    }

    /** EP-113: one of the caller's appointments, in every status, with no expiry (S4-17); anyone else's is 404. */
    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('APPOINTMENT_MANAGE_OWN')")
    public AppointmentView forPatient(long accountId, long appointmentId, String language) {
        Appointment a = appointments.findById(appointmentId)
                .filter(x -> x.getOrigin() == Origin.ACCOUNT && x.getPatientAccountId() != null
                        && x.getPatientAccountId() == accountId)
                .orElseThrow(() -> new NotFoundException("no such appointment for this patient"));
        return views.view(a, language);
    }

    /** EP-114: the appointment if the guest session covers it (OWN-02); any other id is 404. */
    @Transactional(readOnly = true)
    public AppointmentView forGuest(Set<Long> sessionAppointmentIds, long appointmentId, String language) {
        if (!sessionAppointmentIds.contains(appointmentId)) {
            throw new NotFoundException("the guest session doesn't cover this appointment");
        }
        Appointment a = appointments.findById(appointmentId)
                .orElseThrow(() -> new NotFoundException("no such appointment"));
        return views.view(a, language);
    }

    /**
     * EP-115: the doctor's agenda from {@code from} to {@code to} (already checked: at most 7 days). A suspended
     * doctor's account answers 403 ACCOUNT_SUSPENDED (log 4.6), as EP-110 does for a patient.
     */
    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('AGENDA_VIEW')")
    public Agenda agenda(long accountId, LocalDate from, LocalDate to, boolean includeCancelled) {
        long doctorId = doctorOf(accountId);
        boolean active = accounts.accounts(List.of(accountId)).stream().anyMatch(a -> "ACTIVE".equals(a.status()));
        if (!active) {
            throw CodedException.of(ErrorCode.ACCOUNT_SUSPENDED, "the account is not active");
        }
        Map<Long, OfferingFacts> offerings = practice.offerings(doctorId).stream()
                .collect(Collectors.toMap(OfferingFacts::offeringId, Function.identity()));
        List<AgendaWindow> windows = new ArrayList<>();
        for (PracticeQuery.WindowFacts w : practice.windows(doctorId, from, to)) {
            OfferingFacts o = offerings.get(w.offeringId());
            if (o != null) {
                windows.add(new AgendaWindow(w.windowId(), w.offeringId(), o.type(), w.date(), hhmm(w.start()),
                        hhmm(w.end()), o.slotLengthMinutes()));
            }
        }
        List<AgendaDayOff> daysOff = practice.daysOff(doctorId, from, to).stream()
                .map(d -> new AgendaDayOff(d.dayOffId(), d.from(), d.to())).toList();
        Set<AppointmentStatus> statuses = EnumSet.copyOf(AppointmentStatus.OCCUPYING);
        if (includeCancelled) {
            statuses.addAll(CANCELLED);
        }
        List<Appointment> found = appointments.findAgenda(doctorId, statuses,
                from.atStartOfDay(Clock.ZONE).toInstant(), to.plusDays(1).atStartOfDay(Clock.ZONE).toInstant(),
                PageRequest.of(0, MAX_AGENDA_APPOINTMENTS));
        return new Agenda(from, to, windows, daysOff, practiceViews(found));
    }

    /** EP-116: one of the doctor's appointments (the DOC-02 panel); another doctor's is 404 (OWN-03). */
    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('AGENDA_VIEW')")
    public PracticeAppointment forDoctor(long accountId, long appointmentId) {
        long doctorId = doctorOf(accountId);
        Appointment a = appointments.findById(appointmentId).filter(x -> x.getDoctorId() == doctorId)
                .orElseThrow(() -> new NotFoundException("no such appointment for this doctor"));
        return practiceViews(List.of(a)).getFirst();
    }

    /** The caller's doctor profile (S5-11 c). A doctor account with no profile has no practice: 403 FORBIDDEN. */
    private long doctorOf(long accountId) {
        return practice.doctorIdOfAccount(accountId)
                .orElseThrow(() -> CodedException.of(ErrorCode.FORBIDDEN, "no doctor profile for this account"));
    }

    private List<AppointmentListItem> listItems(List<Appointment> found, String language) {
        Map<Long, DoctorCard> cards = practice.doctorCards(found.stream().map(Appointment::getDoctorId)
                .collect(Collectors.toCollection(LinkedHashSet::new))).stream()
                .collect(Collectors.toMap(DoctorCard::doctorId, Function.identity()));
        Map<Long, OfferingFacts> offerings = new HashMap<>();
        for (Appointment a : found) {
            offerings.computeIfAbsent(a.getOfferingId(), id -> practice.offering(id)
                    .orElseThrow(() -> new IllegalStateException("no offering " + id)));
        }
        Set<String> communes = new LinkedHashSet<>();
        Set<String> wilayas = new LinkedHashSet<>();
        Map<Long, String> homeWilaya = new HashMap<>();
        for (Appointment a : found) {
            OfferingFacts o = offerings.get(a.getOfferingId());
            if (a.getOfferingType() == OfferingType.CABINET || a.getOfferingType() == OfferingType.CLINIC) {
                if (o.communeCode() != null) {
                    communes.add(o.communeCode());
                }
            } else if (a.getOfferingType() == OfferingType.HOME) {
                DoctorCard card = cards.get(a.getDoctorId());
                String wilaya = card == null ? null : card.offerings().stream()
                        .filter(c -> c.offeringId() == a.getOfferingId()).map(CardOffering::coverage)
                        .filter(c -> !c.isEmpty()).map(c -> c.getFirst().wilayaCode()).findFirst().orElse(null);
                if (wilaya != null) {
                    homeWilaya.put(a.getOfferingId(), wilaya);
                    wilayas.add(wilaya);
                }
            }
        }
        Map<String, String> communeLabels = reference.labels(ReferenceKind.COMMUNE, List.copyOf(communes), language);
        Map<String, String> wilayaLabels = reference.labels(ReferenceKind.WILAYA, List.copyOf(wilayas), language);
        List<AppointmentListItem> items = new ArrayList<>();
        for (Appointment a : found) {
            DoctorCard card = cards.get(a.getDoctorId());
            if (card == null) {
                throw new IllegalStateException("no doctor " + a.getDoctorId());
            }
            OfferingFacts o = offerings.get(a.getOfferingId());
            LocationLine line = switch (a.getOfferingType()) {
                case CABINET, CLINIC -> new LocationLine("COMMUNE", o.communeCode() == null ? null
                        : communeLabels.getOrDefault(o.communeCode(), o.communeCode()));
                case VIDEO -> new LocationLine("VIDEO", null);
                case HOME -> {
                    String wilaya = homeWilaya.get(a.getOfferingId());
                    yield new LocationLine("HOME_AREA", wilaya == null ? null
                            : wilayaLabels.getOrDefault(wilaya, wilaya));
                }
            };
            items.add(new AppointmentListItem(a.getId(), a.getStatus().name(), a.getStartAt(), a.getEndAt(),
                    new ListDoctor(card.slug(), card.firstName(), card.familyName()),
                    new ListOffering(a.getOfferingType().name(), line), a.getAttendanceConfirmedAt()));
        }
        return items;
    }

    /**
     * The doctor's views, with the patients read in one IF-03 batch and the OWN profiles' accounts in one IF-01 batch
     * (FR-AGD-07; contract fit 1.0, {@code PracticePatient}).
     */
    private List<PracticeAppointment> practiceViews(List<Appointment> found) {
        Map<Long, PatientProfileView> byProfile = profiles.profiles(found.stream()
                .map(Appointment::getPatientProfileId).collect(Collectors.toCollection(LinkedHashSet::new))).stream()
                .collect(Collectors.toMap(PatientProfileView::profileId, Function.identity()));
        Collection<Long> accountIds = byProfile.values().stream().map(PatientProfileView::accountId)
                .filter(Objects::nonNull).collect(Collectors.toCollection(LinkedHashSet::new));
        Map<Long, AccountView> byAccount = accountIds.isEmpty() ? Map.of() : accounts.accounts(List.copyOf(accountIds))
                .stream().collect(Collectors.toMap(AccountView::accountId, Function.identity()));
        Instant now = clock.now();
        List<PracticeAppointment> result = new ArrayList<>();
        for (Appointment a : found) {
            PatientProfileView p = byProfile.get(a.getPatientProfileId());
            if (p == null) {
                throw new IllegalStateException("no patient profile " + a.getPatientProfileId());
            }
            AccountView account = p.accountId() == null ? null : byAccount.get(p.accountId());
            String phone = "OWN".equals(p.kind()) ? (account == null ? null : account.phone()) : p.phone();
            String email = null;
            if (a.getOfferingType() == OfferingType.VIDEO) {
                email = "OWN".equals(p.kind()) ? (account == null ? null : account.email()) : p.email();
            } else if (a.getOrigin() == Origin.DOCTOR_ENTERED) {
                email = p.email();
            }
            AppointmentActions.ForDoctor actions = AppointmentActions.forDoctor(a.getStatus(), a.getStartAt(),
                    a.getEndAt(), now);
            result.add(new PracticeAppointment(a.getId(), a.getStatus().name(), a.getStartAt(), a.getEndAt(),
                    new PracticeOffering(a.getOfferingId(), a.getOfferingType().name()),
                    a.getConsultationTypeId() == null ? null : new PracticeType(a.getConsultationTypeId(),
                            a.getConsultationTypeName(), a.getDurationMinutes()),
                    new PracticePatient(p.firstName(), p.familyName(), phone, email, a.getOrigin().name()),
                    a.getPatientAddress(), a.getAttendanceConfirmedAt(), views.cancellation(a),
                    new PracticeActions(actions.markAttended(), actions.markNoShow(), actions.cancel(),
                            actions.move())));
        }
        return result;
    }

    /** HH:mm, as contract 1.1's {@code LocalTime5} writes a window's bounds (CV-05). */
    static String hhmm(LocalTime t) {
        return String.format("%02d:%02d", t.getHour(), t.getMinute());
    }
}

package com.sehatii.scheduling.internal.application;

import com.sehatii.directory.PlatformSettings;
import com.sehatii.identity.AccountDirectory;
import com.sehatii.identity.AccountView;
import com.sehatii.practitioner.PracticeQuery;
import com.sehatii.practitioner.PracticeQuery.DoctorFacts;
import com.sehatii.practitioner.PracticeQuery.OfferingFacts;
import com.sehatii.practitioner.PracticeQuery.TypeFacts;
import com.sehatii.practitioner.PracticeQuery.WindowFacts;
import com.sehatii.scheduling.internal.domain.SlotGrid;
import com.sehatii.scheduling.internal.persistence.OccupyingAppointments;
import com.sehatii.shared.Clock;
import com.sehatii.shared.ErrorCode;
import com.sehatii.shared.InvalidFieldsException;
import com.sehatii.shared.NotFoundException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The public slot lists, EP-102 and EP-103 (slice 6 guide 0.2, section 1): the scheduling note's steps 1 to 6 for one
 * offering, read at the moment of the call. The doctor's facts, offering, windows (days off removed) and types come
 * through IF-07; the lead time through IF-12; the occupying appointments are scheduling's own.
 *
 * <p>A suspended account or an inactive profile answers 404 like an unknown slug, as EP-101 does (section 1.1). So do
 * an offering that isn't the doctor's or isn't active, and a type that isn't one of the doctor's active types. With
 * no type sent, a doctor with types gets its shortest active type (S9-28 B), and one with none the slot length.
 *
 * <p>Slice 8's D2 adds the reschedule lists, EP-106 to EP-109 (S9-26 B; S4-13), through the same steps for the
 * appointment's own doctor, offering and type (BR-18), with the appointment's own occupancy ignored and its current
 * start left out. The caller has checked whose appointment it is (OWN-01, OWN-02). A doctor or an offering that isn't
 * live any more, or a type that's no longer one of the doctor's active types, gives no start: the reschedule itself
 * would refuse it (DOCTOR_NOT_BOOKABLE), and contract 1.1 gives these lists no 409.
 */
@Service
public class SlotQueries {

    /** EP-103: {@code to} at most 42 days after {@code from} (contract 1.1). */
    public static final int MAX_RANGE_DAYS = 42;

    /** What EP-102 answers. {@code consultationTypeId} is null for a doctor with no type. */
    public record DaySlots(long offeringId, Long consultationTypeId, LocalDate date, int durationMinutes,
            LocalDate horizonEndDate, List<SlotGrid.Slot> slots) {
    }

    /** What EP-103 answers: one count per date of the range that lies inside today..horizonEndDate. */
    public record DayCounts(long offeringId, Long consultationTypeId, LocalDate horizonEndDate,
            Map<LocalDate, Integer> counts) {
    }

    /**
     * The appointment a reschedule list is for (EP-106 to EP-109): its id, doctor, offering, consultation type (null
     * when it has none), length and current start.
     */
    public record RescheduleTarget(long appointmentId, long doctorId, long offeringId, Long consultationTypeId,
            int durationMinutes, Instant startAt) {
    }

    /**
     * The resolved terms of a list. {@code live} is false when nothing can be offered (the reschedule lists only);
     * {@code leftOut}, the appointment whose occupancy is ignored and whose start is left out, or null.
     */
    private record Resolved(DoctorFacts doctor, OfferingFacts offering, Long typeId, int durationMinutes,
            LocalDate today, LocalDate horizonEnd, Instant earliestStart, boolean live, RescheduleTarget leftOut) {
    }

    private final PracticeQuery practice;
    private final AccountDirectory accounts;
    private final PlatformSettings settings;
    private final OccupyingAppointments appointments;
    private final Clock clock;

    SlotQueries(PracticeQuery practice, AccountDirectory accounts, PlatformSettings settings,
            OccupyingAppointments appointments, Clock clock) {
        this.practice = practice;
        this.accounts = accounts;
        this.settings = settings;
        this.appointments = appointments;
        this.clock = clock;
    }

    /** EP-102: the free starts on one date; empty outside today..horizonEndDate (D5-P2). */
    @Transactional(readOnly = true)
    public DaySlots slots(String slug, long offeringId, LocalDate date, Long consultationTypeId) {
        return daySlots(resolve(slug, offeringId, consultationTypeId), date);
    }

    /** EP-103: the number of free starts per date, for the dates of from..to inside today..horizonEndDate. */
    @Transactional(readOnly = true)
    public DayCounts availability(String slug, long offeringId, Long consultationTypeId, LocalDate from,
            LocalDate to) {
        checkRange(from, to);
        return dayCounts(resolve(slug, offeringId, consultationTypeId), from, to);
    }

    /** EP-106 and EP-108: the free starts on one date to reschedule this appointment to. */
    @Transactional(readOnly = true)
    public DaySlots rescheduleSlots(RescheduleTarget target, LocalDate date) {
        return daySlots(resolveForReschedule(target), date);
    }

    /** EP-107 and EP-109: the number of free starts per date to reschedule this appointment to. */
    @Transactional(readOnly = true)
    public DayCounts rescheduleAvailability(RescheduleTarget target, LocalDate from, LocalDate to) {
        checkRange(from, to);
        return dayCounts(resolveForReschedule(target), from, to);
    }

    private static void checkRange(LocalDate from, LocalDate to) {
        if (to.isBefore(from) || ChronoUnit.DAYS.between(from, to) > MAX_RANGE_DAYS) {
            throw new InvalidFieldsException(List.of(InvalidFieldsException.field("to", ErrorCode.OUT_OF_RANGE,
                    Map.of("max", MAX_RANGE_DAYS))));
        }
    }

    private DaySlots daySlots(Resolved r, LocalDate date) {
        List<SlotGrid.Slot> slots = !r.live() || date.isBefore(r.today()) || date.isAfter(r.horizonEnd()) ? List.of()
                : compute(r, date, date).getOrDefault(date, List.of());
        return new DaySlots(r.offering().offeringId(), r.typeId(), date, r.durationMinutes(), r.horizonEnd(), slots);
    }

    private DayCounts dayCounts(Resolved r, LocalDate from, LocalDate to) {
        LocalDate first = from.isBefore(r.today()) ? r.today() : from;
        LocalDate last = to.isAfter(r.horizonEnd()) ? r.horizonEnd() : to;
        Map<LocalDate, Integer> counts = new LinkedHashMap<>();
        if (!first.isAfter(last)) {
            Map<LocalDate, List<SlotGrid.Slot>> byDate = r.live() ? compute(r, first, last) : Map.of();
            for (LocalDate d = first; !d.isAfter(last); d = d.plusDays(1)) {
                counts.put(d, byDate.getOrDefault(d, List.of()).size());
            }
        }
        return new DayCounts(r.offering().offeringId(), r.typeId(), r.horizonEnd(), counts);
    }

    /**
     * The reschedule list's terms: the appointment's doctor and offering, and its type's length as in force now (the
     * offering's slot length when it has no type), as the reschedule's new booking takes them.
     */
    private Resolved resolveForReschedule(RescheduleTarget t) {
        DoctorFacts doctor = practice.doctor(t.doctorId())
                .orElseThrow(() -> new IllegalStateException("no doctor " + t.doctorId()));
        OfferingFacts offering = practice.offering(t.offeringId())
                .orElseThrow(() -> new IllegalStateException("no offering " + t.offeringId()));
        Optional<AccountView> account = accounts.accounts(List.of(doctor.accountId())).stream().findFirst();
        boolean live = doctor.active() && account.isPresent() && "ACTIVE".equals(account.get().status())
                && offering.active();
        int duration = t.durationMinutes();
        if (t.consultationTypeId() == null) {
            duration = offering.slotLengthMinutes();
        } else {
            Optional<TypeFacts> type = practice.consultationTypes(t.doctorId()).stream()
                    .filter(x -> x.typeId() == t.consultationTypeId()).findFirst();
            if (type.isPresent()) {
                duration = type.get().durationMinutes();
            } else {
                live = false;
            }
        }
        Instant now = clock.now();
        LocalDate today = LocalDate.ofInstant(now, Clock.ZONE);
        return new Resolved(doctor, offering, t.consultationTypeId(), duration, today,
                SlotGrid.horizonEnd(today, doctor.horizonWeeks()), now.plusSeconds(60L * settings.leadTimeMinutes()),
                live, t);
    }

    private Resolved resolve(String slug, long offeringId, Long consultationTypeId) {
        long doctorId = practice.doctorIdOfSlug(slug).orElseThrow(() -> new NotFoundException("no doctor " + slug));
        DoctorFacts doctor = practice.doctor(doctorId).orElseThrow(() -> new NotFoundException("no doctor " + slug));
        Optional<AccountView> account = accounts.accounts(List.of(doctor.accountId())).stream().findFirst();
        if (!doctor.active() || account.isEmpty() || !"ACTIVE".equals(account.get().status())) {
            throw new NotFoundException("no doctor " + slug);
        }
        OfferingFacts offering = practice.offering(offeringId)
                .filter(o -> o.doctorId() == doctorId && o.active())
                .orElseThrow(() -> new NotFoundException("no offering " + offeringId + " for " + slug));
        List<TypeFacts> types = practice.consultationTypes(doctorId);
        Long typeId;
        int duration;
        if (types.isEmpty()) {
            if (consultationTypeId != null) {
                throw new NotFoundException("doctor " + slug + " has no consultation type");
            }
            typeId = null;
            duration = offering.slotLengthMinutes();
        } else {
            // S9-28 B: no type sent -> the doctor's shortest active type (IF-07 orders them by duration, name, id),
            // as next-available uses it (scheduling note, section 6; S5-33); the answer names the type used
            TypeFacts type = consultationTypeId == null ? types.getFirst()
                    : types.stream().filter(t -> t.typeId() == consultationTypeId).findFirst()
                            .orElseThrow(() -> new NotFoundException("no consultation type " + consultationTypeId));
            typeId = type.typeId();
            duration = type.durationMinutes();
        }
        Instant now = clock.now();
        LocalDate today = LocalDate.ofInstant(now, Clock.ZONE);
        return new Resolved(doctor, offering, typeId, duration, today,
                SlotGrid.horizonEnd(today, doctor.horizonWeeks()),
                now.plusSeconds(60L * settings.leadTimeMinutes()), true, null);
    }

    /**
     * The free starts per date from first to last (both inside the horizon), for the resolved offering and type. For a
     * reschedule list, the appointment's own occupancy is ignored and its current start left out (S4-13).
     */
    private Map<LocalDate, List<SlotGrid.Slot>> compute(Resolved r, LocalDate first, LocalDate last) {
        Map<LocalDate, List<SlotGrid.Window>> windows = new LinkedHashMap<>();
        for (WindowFacts w : practice.windows(r.doctor().doctorId(), first, last)) {
            if (w.offeringId() == r.offering().offeringId()) {
                windows.computeIfAbsent(w.date(), d -> new ArrayList<>())
                        .add(new SlotGrid.Window(w.date(), w.start(), w.end()));
            }
        }
        if (windows.isEmpty()) {
            return Map.of();
        }
        Instant rangeStart = first.atStartOfDay(Clock.ZONE).toInstant();
        Instant rangeEnd = last.plusDays(1).atStartOfDay(Clock.ZONE).toInstant();
        RescheduleTarget leftOut = r.leftOut();
        List<SlotGrid.Taken> taken = leftOut == null
                ? appointments.overlapping(r.doctor().doctorId(), rangeStart, rangeEnd)
                : appointments.overlappingExcept(r.doctor().doctorId(), rangeStart, rangeEnd, leftOut.appointmentId());
        Map<LocalDate, List<SlotGrid.Slot>> result = new LinkedHashMap<>();
        windows.forEach((date, ws) -> result.put(date, SlotGrid.freeStarts(ws, r.offering().slotLengthMinutes(),
                r.durationMinutes(), taken, r.earliestStart(), Clock.ZONE).stream()
                .filter(s -> leftOut == null || !s.start().equals(leftOut.startAt())).toList()));
        return result;
    }
}

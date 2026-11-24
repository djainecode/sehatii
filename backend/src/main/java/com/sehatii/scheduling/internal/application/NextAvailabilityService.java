package com.sehatii.scheduling.internal.application;

import com.sehatii.directory.PlatformSettings;
import com.sehatii.practitioner.PracticeQuery;
import com.sehatii.practitioner.PracticeQuery.OfferingWindows;
import com.sehatii.practitioner.PracticeQuery.PracticeFacts;
import com.sehatii.practitioner.PracticeQuery.TypeFacts;
import com.sehatii.practitioner.PracticeQuery.WindowFacts;
import com.sehatii.scheduling.NextAvailability;
import com.sehatii.scheduling.internal.domain.NextSlotFinder;
import com.sehatii.scheduling.internal.domain.SlotGrid;
import com.sehatii.scheduling.internal.persistence.OccupyingAppointments;
import com.sehatii.shared.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * IF-09 {@link NextAvailability} (S5-33 A; scheduling note 1.1, section 6; SQ-13): three reads whatever the number of
 * doctors (IF-07's practice facts in one batch, the lead time from IF-12, the occupying appointments in one query),
 * then {@link NextSlotFinder} per doctor.
 *
 * <ul>
 *   <li><b>The dates:</b> from the window's start (never before today) through the window's end or the doctor's
 *       horizon, whichever comes first (S5-35: today + 7 x weeks - 1).</li>
 *   <li><b>The duration:</b> the doctor's shortest active type, as EP-102 uses with no type sent (S9-28 B); with no
 *       type, each offering's slot length.</li>
 *   <li><b>The offerings:</b> those asked for that are still active; the others are ignored.</li>
 * </ul>
 */
@Service
class NextAvailabilityService implements NextAvailability {

    /** The longest horizon (V004's {@code doctor_profile_horizon_ck}: 1 to 4 weeks; 28 days). */
    static final int MAX_HORIZON_WEEKS = 4;

    private final PracticeQuery practice;
    private final PlatformSettings settings;
    private final OccupyingAppointments appointments;
    private final Clock clock;

    NextAvailabilityService(PracticeQuery practice, PlatformSettings settings, OccupyingAppointments appointments,
            Clock clock) {
        this.practice = practice;
        this.settings = settings;
        this.appointments = appointments;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, NextSlot> next(Map<Long, Set<Long>> offeringIdsByDoctor, SearchWindow window) {
        Map<Long, NextSlot> answer = new LinkedHashMap<>();
        if (offeringIdsByDoctor.isEmpty()) {
            return answer;
        }
        Instant now = clock.now();
        LocalDate today = LocalDate.ofInstant(now, Clock.ZONE);
        LocalDate first = window.from() == null || window.from().isBefore(today) ? today : window.from();
        // read through the window's end, else through the longest horizon a doctor can have; each doctor's own
        // horizon then cuts its dates
        LocalDate readTo = window.to() != null ? window.to() : SlotGrid.horizonEnd(today, MAX_HORIZON_WEEKS);
        if (readTo.isBefore(first)) {
            return answer;
        }
        List<PracticeFacts> facts = practice.practiceFacts(offeringIdsByDoctor.keySet(), first, readTo);
        Instant earliestStart = now.plusSeconds(60L * settings.leadTimeMinutes());
        Map<Long, List<SlotGrid.Taken>> taken = appointments.overlappingByDoctor(offeringIdsByDoctor.keySet(),
                first.atStartOfDay(Clock.ZONE).toInstant(), readTo.plusDays(1).atStartOfDay(Clock.ZONE).toInstant());

        for (PracticeFacts f : facts) {
            Set<Long> asked = offeringIdsByDoctor.getOrDefault(f.doctorId(), Set.of());
            LocalDate horizonEnd = SlotGrid.horizonEnd(today, f.horizonWeeks());
            LocalDate last = readTo.isAfter(horizonEnd) ? horizonEnd : readTo;
            if (last.isBefore(first)) {
                continue;
            }
            TypeFacts type = f.shortestType();
            List<NextSlotFinder.OfferingInput> inputs = new ArrayList<>();
            for (OfferingWindows o : f.offerings()) {
                if (!asked.contains(o.offeringId())) {
                    continue;
                }
                Map<LocalDate, List<SlotGrid.Window>> byDate = new LinkedHashMap<>();
                for (WindowFacts w : o.windows()) {
                    byDate.computeIfAbsent(w.date(), d -> new ArrayList<>())
                            .add(new SlotGrid.Window(w.date(), w.start(), w.end()));
                }
                inputs.add(new NextSlotFinder.OfferingInput(o.offeringId(), o.slotLengthMinutes(),
                        type != null ? type.durationMinutes() : o.slotLengthMinutes(), byDate));
            }
            NextSlotFinder.Found found = NextSlotFinder.find(inputs, taken.getOrDefault(f.doctorId(), List.of()),
                    earliestStart, first, last, Clock.ZONE, MAX_CHIPS);
            if (found != null) {
                answer.put(f.doctorId(), new NextSlot(found.startAt(), found.offeringId(),
                        type == null ? null : new ChipType(type.typeId(), type.name(), type.durationMinutes()),
                        found.firstDay(), found.firstDayStarts(), found.offeringStarts()));
            }
        }
        return answer;
    }
}

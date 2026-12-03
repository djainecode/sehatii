package com.sehatii.scheduling.internal.web;

import com.sehatii.scheduling.internal.application.SlotQueries;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The public slot lists of slice 6's D1 (slice 6 guide 0.2, section 1), for anyone, with no session:
 * <ul>
 *   <li>EP-102 {@code GET /api/v1/doctors/{slug}/slots} ({@code listPublicSlots}), T-4102;</li>
 *   <li>EP-103 {@code GET /api/v1/doctors/{slug}/availability} ({@code getPublicAvailability}), T-4103.</li>
 * </ul>
 * Contract 1.1 gives neither a 401, so both are on the access cookie's list of public read operations (S9-24 B).
 * Dates are Algeria dates (CV-05); starts and ends are instants. Slice 8's D2 answers the reschedule lists (EP-106 to
 * EP-109) with the same two shapes, {@code SlotList} and {@code Availability}, through {@link #slotList} and
 * {@link #availability}.
 */
@RestController
@RequestMapping("/api/v1/doctors/{slug}")
class PublicSlotsController {

    record Slot(Instant startAt, Instant endAt) {
    }

    record SlotList(long offeringId, Long consultationTypeId, LocalDate date, int durationMinutes,
            LocalDate horizonEndDate, List<Slot> items) {
    }

    record AvailabilityDay(LocalDate date, int count) {
    }

    record Availability(long offeringId, Long consultationTypeId, LocalDate horizonEndDate,
            List<AvailabilityDay> days) {
    }

    private final SlotQueries slots;

    PublicSlotsController(SlotQueries slots) {
        this.slots = slots;
    }

    @GetMapping("/slots")
    SlotList listPublicSlots(
            @PathVariable("slug") @Pattern(regexp = "^[a-z0-9]+(-[a-z0-9]+)*$") @Size(max = 80) String slug,
            @RequestParam("offeringId") @Min(1) long offeringId,
            @Parameter(schema = @Schema(ref = "#/components/schemas/LocalDate"))
            @RequestParam("date") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(name = "consultationTypeId", required = false) @Min(1) Long consultationTypeId) {
        return slotList(slots.slots(slug, offeringId, date, consultationTypeId));
    }

    @GetMapping("/availability")
    Availability getPublicAvailability(
            @PathVariable("slug") @Pattern(regexp = "^[a-z0-9]+(-[a-z0-9]+)*$") @Size(max = 80) String slug,
            @RequestParam("offeringId") @Min(1) long offeringId,
            @RequestParam(name = "consultationTypeId", required = false) @Min(1) Long consultationTypeId,
            @Parameter(schema = @Schema(ref = "#/components/schemas/LocalDate"))
            @RequestParam("from") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @Parameter(schema = @Schema(ref = "#/components/schemas/LocalDate"))
            @RequestParam("to") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return availability(slots.availability(slug, offeringId, consultationTypeId, from, to));
    }

    /** Contract 1.1's {@code SlotList} for one date's free starts. */
    static SlotList slotList(SlotQueries.DaySlots day) {
        return new SlotList(day.offeringId(), day.consultationTypeId(), day.date(), day.durationMinutes(),
                day.horizonEndDate(), day.slots().stream().map(s -> new Slot(s.start(), s.end())).toList());
    }

    /** Contract 1.1's {@code Availability} for the per-date counts. */
    static Availability availability(SlotQueries.DayCounts counts) {
        return new Availability(counts.offeringId(), counts.consultationTypeId(), counts.horizonEndDate(),
                counts.counts().entrySet().stream().map(e -> new AvailabilityDay(e.getKey(), e.getValue())).toList());
    }
}

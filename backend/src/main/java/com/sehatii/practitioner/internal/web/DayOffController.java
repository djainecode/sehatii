package com.sehatii.practitioner.internal.web;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.sehatii.practitioner.internal.practice.DayOffService;
import com.sehatii.shared.Caller;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Slice 5, D3: the doctor's days off (DOC-04; contract 1.1): EP-095 {@code GET /api/v1/practice/days-off}, EP-096
 * {@code POST /api/v1/practice/days-off} and EP-097 {@code DELETE /api/v1/practice/days-off/{dayOffId}}.
 * {@code /practice/**} is DOCTOR only (the security filter); {@link DayOffService} checks PRACTICE_MANAGE and the
 * caller's own profile.
 */
@RestController
class DayOffController {

    /** Contract 1.1, {@code DayOff}: inclusive local dates (S4-33). */
    record DayOff(long id, LocalDate from, LocalDate to, long dayCount) {
    }

    /** EP-095's answer (contract 1.1, {@code DayOffList}). */
    record DayOffList(List<DayOff> items) {
    }

    /**
     * EP-096's body (contract 1.1, {@code DayOffCreate}; additionalProperties false). The dates are read as text, so a
     * malformed one is the field code INVALID_FORMAT; unknown fields are collected in {@code unknown} and refused.
     */
    record DayOffCreate(String from, String to, @Schema(hidden = true) @JsonAnySetter Map<String, Object> unknown) {
    }

    private final DayOffService daysOff;

    DayOffController(DayOffService daysOff) {
        this.daysOff = daysOff;
    }

    /** EP-095: the upcoming days off, soonest first. */
    @GetMapping("/api/v1/practice/days-off")
    DayOffList listDaysOff() {
        return new DayOffList(daysOff.list(Caller.require().accountId()).stream().map(DayOffController::view)
                .toList());
    }

    /** EP-096: a day off, refused over another one or over future appointments. */
    @PostMapping("/api/v1/practice/days-off")
    @ResponseStatus(HttpStatus.CREATED)
    DayOff createDayOff(@RequestBody DayOffCreate body) {
        return view(daysOff.create(Caller.require().accountId(), new DayOffService.Create(body.from(), body.to(),
                body.unknown() == null ? List.of() : List.copyOf(body.unknown().keySet()))));
    }

    /** EP-097: removed, not deactivated (PM-P5). */
    @DeleteMapping("/api/v1/practice/days-off/{dayOffId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteDayOff(@PathVariable("dayOffId") @Min(1) Long dayOffId) {
        daysOff.delete(Caller.require().accountId(), dayOffId);
    }

    private static DayOff view(DayOffService.View v) {
        return new DayOff(v.id(), v.from(), v.to(), v.dayCount());
    }
}

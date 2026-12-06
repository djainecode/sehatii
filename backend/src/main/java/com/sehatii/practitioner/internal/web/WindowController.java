package com.sehatii.practitioner.internal.web;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.sehatii.practitioner.internal.practice.WindowService;
import com.sehatii.shared.Caller;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Slice 5, D1: the doctor's weekly windows (DOC-04; contract 1.1): EP-090 {@code GET /api/v1/practice/windows} and
 * EP-091 {@code POST /api/v1/practice/windows}. {@code /practice/**} is DOCTOR only (the security filter);
 * {@link WindowService} checks PRACTICE_MANAGE and the caller's own profile.
 */
@RestController
class WindowController {

    /** Contract 1.1, {@code Window}: the times as HH:mm, the day as {@code java.time.DayOfWeek}'s name (CV-05). */
    record Window(long id, long offeringId, String dayOfWeek, String startTime, String endTime,
            long futureBookingCount, LocalDate firstBookingDate, int version) {
    }

    /** EP-090's and EP-091's answer (contract 1.1, {@code WindowList}). */
    record WindowList(List<Window> items) {
    }

    /**
     * EP-091's body (contract 1.1, {@code WindowCreate}; additionalProperties false). Unknown fields are collected in
     * {@code unknown}, and the service refuses any.
     */
    record WindowCreate(Long offeringId, List<String> days, String startTime, String endTime,
            @Schema(hidden = true) @JsonAnySetter Map<String, Object> unknown) {
    }

    private final WindowService windows;

    WindowController(WindowService windows) {
        this.windows = windows;
    }

    /** EP-090: every active window of every active offering, from Saturday. */
    @GetMapping("/api/v1/practice/windows")
    WindowList listWindows() {
        return list(windows.list(Caller.require().accountId()));
    }

    /** EP-091: one window per day, all or nothing; answers the windows it created. */
    @PostMapping("/api/v1/practice/windows")
    @ResponseStatus(HttpStatus.CREATED)
    WindowList createWindows(@RequestBody WindowCreate body) {
        return list(windows.create(Caller.require().accountId(), new WindowService.Create(body.offeringId(),
                body.days(), body.startTime(), body.endTime(),
                body.unknown() == null ? List.of() : List.copyOf(body.unknown().keySet()))));
    }

    static Window view(WindowService.View v) {
        return new Window(v.id(), v.offeringId(), v.day().name(), hhmm(v.start().getHour(), v.start().getMinute()),
                hhmm(v.end().getHour(), v.end().getMinute()), v.futureBookingCount(), v.firstBookingDate(), v.version());
    }

    private static WindowList list(List<WindowService.View> views) {
        return new WindowList(views.stream().map(WindowController::view).toList());
    }

    private static String hhmm(int hour, int minute) {
        return String.format("%02d:%02d", hour, minute);
    }
}

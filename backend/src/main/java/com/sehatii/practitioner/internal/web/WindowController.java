package com.sehatii.practitioner.internal.web;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.sehatii.practitioner.internal.practice.WindowService;
import com.sehatii.shared.Caller;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Slice 5: the doctor's weekly windows (DOC-04; contract 1.1). D1: EP-090 {@code GET /api/v1/practice/windows} and
 * EP-091 {@code POST /api/v1/practice/windows}. D2: EP-092 {@code PUT /api/v1/practice/windows/{windowId}} and EP-093
 * {@code POST /api/v1/practice/windows/{windowId}/deactivate}. {@code /practice/**} is DOCTOR only (the security filter);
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

    /** EP-092's body (contract 1.1, {@code WindowUpdate}; additionalProperties false). */
    record WindowUpdate(String dayOfWeek, String startTime, String endTime, Integer version,
            @Schema(hidden = true) @JsonAnySetter Map<String, Object> unknown) {
    }

    /** EP-093's body (contract 1.1, {@code VersionRequest}; additionalProperties false). */
    record VersionRequest(Integer version, @Schema(hidden = true) @JsonAnySetter Map<String, Object> unknown) {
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

    /** EP-092: the window edited, with its new version. */
    @PutMapping("/api/v1/practice/windows/{windowId}")
    Window updateWindow(@PathVariable("windowId") @Min(1) Long windowId, @RequestBody WindowUpdate body) {
        return view(windows.update(Caller.require().accountId(), windowId, new WindowService.Update(body.dayOfWeek(),
                body.startTime(), body.endTime(), body.version(), names(body.unknown()))));
    }

    /** EP-093: the screen's delete; 204, and the screen refetches EP-090. */
    @PostMapping("/api/v1/practice/windows/{windowId}/deactivate")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deactivateWindow(@PathVariable("windowId") @Min(1) Long windowId, @RequestBody VersionRequest body) {
        windows.deactivate(Caller.require().accountId(), windowId, new WindowService.Deactivate(body.version(),
                names(body.unknown())));
    }

    private static List<String> names(Map<String, Object> unknown) {
        return unknown == null ? List.of() : List.copyOf(unknown.keySet());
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

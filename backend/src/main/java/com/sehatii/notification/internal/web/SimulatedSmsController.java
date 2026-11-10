package com.sehatii.notification.internal.web;

import com.sehatii.notification.internal.sms.SimulatedSmsGateway;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The simulated SMS panel's two calls, SHR-13 (S7-06 A; FR-NTF-10; log 9.7; contract 1.1):
 * <ul>
 *   <li>EP-021 {@code GET /api/v1/dev/sms-messages} ({@code listSimulatedSms}): newest first, at most 200
 *       ({@code SimulatedSmsList.items maxItems}), {@code afterId} for polling (S4-60), {@code phone} to filter by
 *       the exact E.164 number;</li>
 *   <li>EP-022 {@code DELETE /api/v1/dev/sms-messages} ({@code clearSimulatedSms}): 204.</li>
 * </ul>
 * Who may call them, and whether the path exists at all, is decided before this class, in the filter chain:
 * {@code sehatii.dev-tools} (OFF: 404 NOT_FOUND; OPEN in dev: anyone; ADMIN in the demo: SIMULATED_SMS_VIEW).
 * The controller is registered in every profile, so the API description (and D5's contract check) always lists both
 * operations; where the tools are OFF the chain answers 404 before the controller is reached.
 */
@RestController
@RequestMapping("/api/v1/dev/sms-messages")
class SimulatedSmsController {

    /** Contract 1.1: {@code SimulatedSmsList.items} has at most 200 entries. */
    static final int MAX_ITEMS = 200;

    record SimulatedSms(long id, Instant at, String phone, String text) {
    }

    record SimulatedSmsList(List<SimulatedSms> items) {
    }

    private final SimulatedSmsGateway sms;

    SimulatedSmsController(SimulatedSmsGateway sms) {
        this.sms = sms;
    }

    @GetMapping
    SimulatedSmsList listSimulatedSms(@RequestParam(name = "afterId", required = false) @Min(0) Long afterId,
            @RequestParam(name = "phone", required = false) @Size(max = 20) String phone) {
        String wanted = phone == null || phone.isBlank() ? null : phone.trim();
        return new SimulatedSmsList(sms.newestFirst(afterId, wanted, MAX_ITEMS).stream()
                .map(m -> new SimulatedSms(m.id(), m.at(), m.phone(), m.text()))
                .toList());
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void clearSimulatedSms() {
        sms.clear();
    }
}

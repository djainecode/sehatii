package com.sehatii.notification.internal.web;

import com.sehatii.notification.internal.inbox.Bell;
import com.sehatii.notification.internal.inbox.InboxStore;
import com.sehatii.shared.Caller;
import com.sehatii.shared.ErrorCode;
import com.sehatii.shared.InvalidFieldsException;
import com.sehatii.shared.Problem;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The bell's four operations (contract 1.1, tag notification; CMP-02; FR-NTF-11), slice 9's D2. {@code /api/v1/me/**}
 * is any account (permissions, section 2: the filter chain answers 401 without an account session), with no
 * permission code; every operation acts on the caller (OWN-05), and the only id, a notification's, must be the
 * caller's (404 otherwise). The two POSTs need the CSRF header (CV-10.3).
 */
@RestController
class NotificationController {

    /** EP-130's item (contract 1.1, {@code Notification}). */
    record Notification(long id, String event, String title, String body, Instant createdAt, Instant readAt,
            NotificationTarget target) {

        static Notification of(InboxStore.Message m) {
            return new Notification(m.id(), m.event(), m.title(), m.body(), m.createdAt(), m.readAt(),
                    m.targetKind() == null ? null : new NotificationTarget(m.targetKind(), m.targetId()));
        }
    }

    /** What a tap opens (contract 1.1, {@code NotificationTarget}). */
    record NotificationTarget(String kind, long id) {
    }

    /** EP-130's answer (contract 1.1, {@code NotificationPage}). */
    record NotificationPage(List<Notification> items, int page, int size, long totalItems, int totalPages) {
    }

    /** EP-131's answer (contract 1.1, {@code UnreadCount}). */
    record UnreadCount(long unread) {
    }

    private final Bell bell;

    NotificationController(Bell bell) {
        this.bell = bell;
    }

    /** EP-130: the caller's messages, newest first; pages from 1, 10 a page by default, 50 at most. */
    @GetMapping("/api/v1/me/notifications")
    NotificationPage listMyNotifications(
            @Parameter(schema = @Schema(type = "integer")) @RequestParam(name = "page", required = false) Integer page,
            @Parameter(schema = @Schema(type = "integer")) @RequestParam(name = "size", required = false)
            Integer size) {
        Caller caller = Caller.require();
        checkParameters(page, size);
        Bell.Page found = bell.messages(caller.accountId(), page == null ? 1 : page,
                size == null ? Bell.DEFAULT_SIZE : size);
        return new NotificationPage(found.items().stream().map(Notification::of).toList(), found.page(),
                found.size(), found.totalItems(), found.totalPages());
    }

    /** EP-131: how many of the caller's messages are unread (the bell polls it every 30 seconds). */
    @GetMapping("/api/v1/me/notifications/unread-count")
    UnreadCount getUnreadNotificationCount() {
        return new UnreadCount(bell.unread(Caller.require().accountId()));
    }

    /** EP-132: one of the caller's messages read; 204, a repeat too; another account's or an unknown id: 404. */
    @PostMapping("/api/v1/me/notifications/{notificationId}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void markNotificationRead(@PathVariable("notificationId") @Min(1) Long notificationId) {
        bell.markRead(Caller.require().accountId(), notificationId);
    }

    /** EP-139: every unread message of the caller read; 204. */
    @PostMapping("/api/v1/me/notifications/read-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void markAllNotificationsRead() {
        bell.markAllRead(Caller.require().accountId());
    }

    /** The paging parameters, with the codes EP-112's use (VALIDATION_FAILED, OUT_OF_RANGE with min and max). */
    private static void checkParameters(Integer page, Integer size) {
        List<Problem.FieldProblem> problems = new ArrayList<>();
        if (page != null && page < 1) {
            problems.add(InvalidFieldsException.field("page", ErrorCode.OUT_OF_RANGE,
                    Map.of("min", 1, "max", Integer.MAX_VALUE)));
        }
        if (size != null && (size < 1 || size > Bell.MAX_SIZE)) {
            problems.add(InvalidFieldsException.field("size", ErrorCode.OUT_OF_RANGE,
                    Map.of("min", 1, "max", Bell.MAX_SIZE)));
        }
        if (!problems.isEmpty()) {
            throw new InvalidFieldsException(problems);
        }
    }
}

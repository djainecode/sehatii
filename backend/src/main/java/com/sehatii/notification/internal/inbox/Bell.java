package com.sehatii.notification.internal.inbox;

import com.sehatii.shared.Clock;
import com.sehatii.shared.NotFoundException;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The bell (CMP-02; FR-NTF-11; contract 1.1, EP-130, EP-131, EP-132, EP-139): the caller's in-app messages, read and
 * marked. Any account; every call acts on the caller's own messages only, and another account's message answers 404
 * like one that doesn't exist (OWN-05; T-5006). The titles and bodies are as they were written, in the account's
 * language at the time (log 9.4).
 */
@Service
public class Bell {

    /** The bell's page sizes (contract 1.1, {@code Size}: 1 to 50, 10 when not given; the bell asks 20). */
    public static final int MAX_SIZE = 50;
    public static final int DEFAULT_SIZE = 10;

    /** One page of messages, with the totals (contract 1.1, {@code NotificationPage}). */
    public record Page(List<InboxStore.Message> items, int page, int size, long totalItems, int totalPages) {
    }

    private final InboxStore inbox;
    private final Clock clock;

    Bell(InboxStore inbox, Clock clock) {
        this.inbox = inbox;
        this.clock = clock;
    }

    /** EP-130: the caller's messages, newest first, a page at a time (pages from 1, S-10). */
    @Transactional(readOnly = true)
    public Page messages(long accountId, int page, int size) {
        long total = inbox.count(accountId);
        int totalPages = (int) ((total + size - 1) / size);
        long offset = (long) (page - 1) * size;
        List<InboxStore.Message> items = offset >= total ? List.of() : inbox.page(accountId, size, offset);
        return new Page(items, page, size, total, totalPages);
    }

    /** EP-131: how many of the caller's messages are unread. */
    public long unread(long accountId) {
        return inbox.unread(accountId);
    }

    /** EP-132: one of the caller's messages read; a repeat changes nothing; another account's answers 404. */
    public void markRead(long accountId, long id) {
        if (!inbox.markRead(accountId, id, clock.now())) {
            throw new NotFoundException("no such notification for this caller");
        }
    }

    /** EP-139: every unread message of the caller read. */
    public void markAllRead(long accountId) {
        inbox.markAllRead(accountId, clock.now());
    }
}

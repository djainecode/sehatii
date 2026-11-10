package com.sehatii.shared.internal;

import com.sehatii.shared.Clock;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.modulith.events.IncompleteEventPublications;
import org.springframework.modulith.events.ResubmissionOptions;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * JB-09, the periodic resubmission of failed event publications (S7-14 B; CN-8 candidate C8-10 proposes the job
 * catalog row and its number; guide section 18.3). The restart covers a crash
 * ({@code republish-outstanding-events-on-restart}); this covers a listener that failed while the application kept
 * running: every 10 minutes, with a fixed delay, the {@code FAILED} publications older than 10 minutes are submitted
 * again.
 *
 * <p>Spring Modulith 2.1.1 does the work: {@code resubmitIncompletePublications(ResubmissionOptions)} reads only
 * {@code FAILED} publications ({@code processFailedPublications}), never one still in flight. Each listener runs in
 * its own transaction, as at the restart, so job catalog rule 2 (row by row) is Modulith's.
 *
 * <p><b>The age is applied here too</b> (D4 v1.1, guide 18.3). Modulith 2.1.1's JDBC repository ignores
 * {@code withMinAge} for {@code FAILED} rows: its query is {@code WHERE STATUS = 'FAILED' OR (STATUS IS NULL AND
 * COMPLETION_DATE IS NULL) AND PUBLICATION_DATE < ?}, and since AND binds tighter than OR, the date only limits the
 * second branch. So every failed publication came back, however young (D4's run: T-2103 saw a publication that had
 * failed seconds earlier resubmitted). Modulith fixed it in 2.1.2 (GH-1942, parentheses around the OR). Until the
 * version moves (S7-21), the filter below keeps only publications published before {@code now - 10 minutes} on
 * IF-19's clock, which is the clock Modulith stamps {@code publication_date} with (the same {@code java.time.Clock}
 * bean). The filter runs before a publication is marked resubmitted, so a young one stays FAILED and untouched. With
 * 2.1.2 the filter is redundant and harmless.
 * Notification's handlers are idempotent per event, recipient and channel (FR-NTF-08): a second delivery can't send
 * a message twice.
 *
 * <p>Owner: the shared kernel, which owns V014's table (S7-04 A).
 */
@Component
public class EventResubmissionJob {

    private static final Logger log = LoggerFactory.getLogger(EventResubmissionJob.class);

    /** A publication must have failed at least this long ago (S7-14 B). */
    public static final Duration MIN_AGE = Duration.ofMinutes(10);

    private final IncompleteEventPublications publications;
    private final Clock clock;

    EventResubmissionJob(IncompleteEventPublications publications, Clock clock) {
        this.publications = publications;
        this.clock = clock;
    }

    /** The schedule: every 10 minutes after the previous run ended, the first 10 minutes after startup. */
    @Scheduled(fixedDelayString = "PT10M", initialDelayString = "PT10M")
    public void run() {
        resubmitFailed();
    }

    /** One run; public so T-2103 calls it directly with the clock it set. */
    public void resubmitFailed() {
        Instant publishedBefore = clock.now().minus(MIN_AGE);
        publications.resubmitIncompletePublications(ResubmissionOptions.defaults()
                .withMinAge(MIN_AGE)
                .withFilter(publication -> publication.getPublicationDate().isBefore(publishedBefore)));
        log.debug("JB-09: failed publications published before {} resubmitted", publishedBefore);
    }
}

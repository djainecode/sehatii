package com.sehatii.search.internal.readmodel;

import com.sehatii.practitioner.PracticeQuery;
import com.sehatii.practitioner.PracticeQuery.DoctorCard;
import com.sehatii.shared.Clock;
import com.sehatii.shared.Jobs;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * JB-08, search's full rebuild (job catalog 1.2; S5-11 d; T-2105): every doctor IF-07 lists, read in batches of
 * {@value #BATCH}, each rewritten in its own transaction ({@link Jobs}, rule 4: a doctor that fails keeps its old rows
 * and is logged by id); then one statement deletes the entries nobody rewrote during the run. Running it twice gives
 * the same rows.
 *
 * <p>{@link SearchRebuildAtStartup} runs it once after each start, in the background. In the test profile it doesn't
 * run by itself ({@code sehatii.scheduling.enabled: false}): T-2105 calls {@link #rebuild()}.
 */
@Component
public class SearchRebuild {

    private static final Logger log = LoggerFactory.getLogger(SearchRebuild.class);

    /** Doctors read per IF-07 call (job catalog 1.2, JB-08). */
    static final int BATCH = 50;

    private final PracticeQuery practice;
    private final SearchReadModel readModel;
    private final Jobs jobs;
    private final Clock clock;

    SearchRebuild(PracticeQuery practice, SearchReadModel readModel, Jobs jobs, Clock clock) {
        this.practice = practice;
        this.readModel = readModel;
        this.jobs = jobs;
        this.clock = clock;
    }

    /** What a run did, for the log and T-2105. */
    public record Run(int listed, int written, int failed, int deleted) {
    }

    /** One run. */
    public Run rebuild() {
        Instant start = clock.now();
        List<Long> ids = practice.listedDoctorIds();
        List<Long> failed = new ArrayList<>();
        int written = 0;
        for (int from = 0; from < ids.size(); from += BATCH) {
            List<Long> batch = ids.subList(from, Math.min(from + BATCH, ids.size()));
            Map<Long, DoctorCard> cards;
            try {
                cards = practice.doctorCards(batch).stream()
                        .collect(Collectors.toMap(DoctorCard::doctorId, Function.identity()));
            } catch (RuntimeException e) {
                log.warn("JB-08: the card facts of doctors {} couldn't be read ({}); they keep their rows", batch,
                        e.getClass().getName());
                failed.addAll(batch);
                continue;
            }
            List<Long> present = batch.stream().filter(cards::containsKey).toList();
            int done = jobs.forEachRow("JB-08", present, id -> readModel.write(cards.get(id)));
            written += done;
            if (done < present.size()) {
                // Jobs logged each failed doctor by id; find them, to keep their old rows. A doctor whose rewrite
                // succeeded but left no rows (no longer listed) is found too, and has nothing to keep.
                failed.addAll(present.stream().filter(id -> !readModel.refreshedSince(id, start)).toList());
            }
        }
        int deleted = readModel.deleteNotRefreshedSince(start, failed);
        Run run = new Run(ids.size(), written, failed.size(), deleted);
        log.info("JB-08: {} listed doctor(s), {} written, {} failed, {} stale entr(ies) deleted", run.listed(),
                run.written(), run.failed(), run.deleted());
        return run;
    }
}

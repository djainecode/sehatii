package com.sehatii.shared;

import java.util.Collection;
import java.util.function.LongConsumer;

/**
 * The scheduler foundation's one helper (job catalog 1.1, section 1, rules 2 and 4; S5-41): a job selects the ids
 * of its due rows (at most {@link #BATCH} per run), then handles each row here, in its own transaction. A row that
 * fails rolls back alone and is logged with the job name, the row id and the error's type, never with personal data;
 * the job goes on with the next row, and the row, still due, is tried again on the next run.
 *
 * <p>Each row's own update repeats the selection's condition (rule 2, S5-37 A), so a row someone else changed first
 * touches zero rows: that is what makes every job idempotent. "Now" is a parameter the job read once from IF-19 and
 * passes to its query (rule 3), never the database's {@code now()}.
 */
public interface Jobs {

    /** At most this many rows per run (S5-41). */
    int BATCH = 100;

    /**
     * Handles each id in its own new transaction.
     *
     * @param job the job's name for the log, for example {@code JB-02}
     * @return how many rows were handled without an exception
     */
    int forEachRow(String job, Collection<Long> ids, LongConsumer handler);
}

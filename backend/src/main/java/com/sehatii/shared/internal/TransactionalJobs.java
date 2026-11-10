package com.sehatii.shared.internal;

import com.sehatii.shared.Jobs;
import java.util.Collection;
import java.util.function.LongConsumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * {@link Jobs}: one new transaction per row (job catalog 1.1, section 1, rules 2 and 4). The log line of a failed
 * row names the job, the row id and the exception's type only. The message is left out on purpose: a driver or
 * library message can carry values, and log 16.9 allows none (T-9003). The stack trace is at DEBUG.
 */
@Component
class TransactionalJobs implements Jobs {

    private static final Logger log = LoggerFactory.getLogger(TransactionalJobs.class);

    private final TransactionTemplate perRow;

    TransactionalJobs(PlatformTransactionManager transactions) {
        this.perRow = new TransactionTemplate(transactions);
        this.perRow.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    public int forEachRow(String job, Collection<Long> ids, LongConsumer handler) {
        int handled = 0;
        int failed = 0;
        for (Long id : ids) {
            try {
                perRow.executeWithoutResult(status -> handler.accept(id));
                handled++;
            } catch (RuntimeException e) {
                failed++;
                log.warn("Job {}: row {} failed ({}); it stays due for the next run", job, id, e.getClass().getName());
                log.debug("Job {}: row {} stack trace", job, id, e);
            }
        }
        if (handled + failed > 0) {
            log.info("Job {}: {} row(s) handled, {} failed", job, handled, failed);
        }
        return handled;
    }
}

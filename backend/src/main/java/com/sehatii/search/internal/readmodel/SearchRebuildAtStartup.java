package com.sehatii.search.internal.readmodel;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * JB-08's one run at each start (job catalog 1.2): after the application is ready, in the background on the
 * application task executor, so the API serves at once and search answers from the existing rows meanwhile. Off when
 * jobs are off ({@code sehatii.scheduling.enabled: false}, the test profile), like every job.
 */
@Component
@ConditionalOnProperty(name = "sehatii.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class SearchRebuildAtStartup {

    private final SearchRebuild rebuild;

    SearchRebuildAtStartup(SearchRebuild rebuild) {
        this.rebuild = rebuild;
    }

    @Async
    @EventListener(ApplicationReadyEvent.class)
    public void rebuildOnce() {
        rebuild.rebuild();
    }
}

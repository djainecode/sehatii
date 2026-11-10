package com.sehatii.shared;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.modulith.events.ApplicationModuleListener;

/**
 * A test-only listener for T-2103: it fails the first time it sees an event, and succeeds after that. An
 * {@code @ApplicationModuleListener} is the kind every module uses: asynchronous, after the commit, in its own
 * transaction, and recorded in the event publication registry.
 */
public class FlakyListener {

    private final Map<UUID, AtomicInteger> attempts = new ConcurrentHashMap<>();

    @ApplicationModuleListener
    public void on(SkeletonCheckEvent event) {
        int attempt = attempts.computeIfAbsent(event.id(), id -> new AtomicInteger()).incrementAndGet();
        if (attempt == 1) {
            throw new IllegalStateException("T-2103: first attempt fails on purpose");
        }
    }

    public int attempts(UUID id) {
        AtomicInteger n = attempts.get(id);
        return n == null ? 0 : n.get();
    }
}

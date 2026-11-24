package com.sehatii.practitioner.internal.seed;

import com.sehatii.practitioner.DoctorApproved;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * T-2245's test-only listener (S9-23 A, point 2). A {@code @TransactionalEventListener} receives an event only when
 * it's published inside a transaction (after the commit; {@code fallbackExecution} is false), as EV-09's real
 * consumers, {@code @ApplicationModuleListener}s, will. So receiving EV-09 here proves the seed publishes it inside a
 * transaction.
 */
@TestConfiguration(proxyBeanMethods = false)
public class DoctorApprovedProbe {

    private final List<DoctorApproved> received = new CopyOnWriteArrayList<>();

    @TransactionalEventListener
    public void on(DoctorApproved event) {
        received.add(event);
    }

    List<DoctorApproved> received() {
        return List.copyOf(received);
    }

    void reset() {
        received.clear();
    }
}

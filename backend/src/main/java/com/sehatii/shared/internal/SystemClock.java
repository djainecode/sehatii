package com.sehatii.shared.internal;

import com.sehatii.shared.Clock;
import java.time.Instant;
import org.springframework.stereotype.Component;

/**
 * IF-19's implementation: reads the {@code java.time.Clock} bean of {@link TimeConfiguration}. A test replaces
 * that bean (a fixed or adjustable clock, marked {@code @Primary}) to set the time for the whole application.
 */
@Component
class SystemClock implements Clock {

    private final java.time.Clock source;

    SystemClock(java.time.Clock source) {
        this.source = source;
    }

    @Override
    public Instant now() {
        return source.instant();
    }
}

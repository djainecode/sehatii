package com.sehatii.shared;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * IF-19, the injected clock (module map 1.2; log 15.6; scheduling note 1.1, section 1). "Now" and "today" always
 * come from here, never from {@code Instant.now()}, {@code LocalDate.now()} or the database's {@code now()} in a
 * rule, so tests can set the time.
 *
 * <p>{@link #now()} is IF-19's method (class diagrams 1.2). {@link #ZONE} is scheduling note 1.1's zone constant,
 * kept next to the clock as that note asks, and {@link #today()} is the note's "today, the Algeria date of the
 * clock" in code (S7-16, PROPOSAL until decided). The implementation is {@code shared.internal.SystemClock}.
 */
public interface Clock {

    /** Algeria's named zone: the code converts with it, never with a fixed +01:00 (scheduling note 1.1). */
    ZoneId ZONE = ZoneId.of("Africa/Algiers");

    /** The current instant. Stored and compared as UTC instants (log 15.6, DL-14). */
    Instant now();

    /** Today's date in Algeria, the date that horizons, lead times and "future" are measured in. */
    default LocalDate today() {
        return LocalDate.ofInstant(now(), ZONE);
    }
}

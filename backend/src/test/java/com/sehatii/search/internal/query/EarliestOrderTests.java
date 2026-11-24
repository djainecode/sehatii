package com.sehatii.search.internal.query;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * T-1512 (BR-25, log 8.2): ranking by earliest, doctors without a value last, ties by name and id (the read model's
 * name order, given as ranks).
 */
class EarliestOrderTests {

    @Test
    void t1512_byEarliest_tiesAndDoctorsWithoutAValueInNameOrder_withoutAValueLast() {
        Instant monday = Instant.parse("2031-01-06T08:00:00Z");
        Instant tuesday = Instant.parse("2031-01-07T08:00:00Z");
        List<EarliestOrder.Candidate> candidates = List.of(
                new EarliestOrder.Candidate(1, 3, tuesday),
                new EarliestOrder.Candidate(2, 0, null),
                new EarliestOrder.Candidate(3, 1, monday),
                new EarliestOrder.Candidate(4, 2, tuesday),
                new EarliestOrder.Candidate(5, 4, null));

        assertThat(EarliestOrder.order(candidates)).containsExactly(3L, 4L, 1L, 2L, 5L);
        assertThat(EarliestOrder.order(List.of())).isEmpty();
    }
}

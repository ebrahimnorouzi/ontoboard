package de.fizkarlsruhe.ise.ontoboard;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/**
 * D11 (1.156.0): one way to count in words. "1 row in 01_pizza_nights have content", "1 sheets"
 * and "2 imports record nothing about which upstream release it holds" came from five helpers
 * and a dozen sentences that each counted for themselves.
 */
class CountedTest {

    @Test
    void zeroOneTwoAndAThousand() {
        assertEquals("0 rows", Counted.of(0, "row", "rows"));
        assertEquals("1 row", Counted.of(1, "row", "rows"));
        assertEquals("2 rows", Counted.of(2, "row", "rows"));
        assertEquals("1,000 rows", Counted.of(1000, "row", "rows"));
        assertEquals("1 class", Counted.of(1, "class", "classes"));
    }

    /** The word alone, for the verb that agrees with a count already said. */
    @Test
    void theWordAgreesWithTheCount() {
        assertEquals("has", Counted.word(1, "has", "have"));
        assertEquals("have", Counted.word(2, "has", "have"));
        assertEquals("have", Counted.word(0, "has", "have"));
    }
}

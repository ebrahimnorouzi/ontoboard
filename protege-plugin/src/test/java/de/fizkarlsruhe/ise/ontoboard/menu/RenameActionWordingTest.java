package de.fizkarlsruhe.ise.ontoboard.menu;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/**
 * A10 (1.156.0): Rename IRIs said "Would rename 1 terms renamed across 4 axiom changes" - the
 * number of each, its noun in the plural, and the verb said twice. It counts in words, as D11's
 * sentences do.
 */
class RenameActionWordingTest {

    @Test
    void theSentenceCountsInWords() {
        assertEquals("Would rename 4 terms, in 36 axiom changes",
                "Would rename " + RenameAction.counts(4, 36, 0, 0));
        assertEquals("Would rename 1 term, in 1 axiom change",
                "Would rename " + RenameAction.counts(1, 1, 0, 0));
    }

    /** The cells of the project's sheets the rename changes too (D16), counted the same way. */
    @Test
    void theSheetsAreCountedInWordsToo() {
        assertEquals("2 terms, in 6 axiom changes, and 1 cell in 1 sheet",
                RenameAction.counts(2, 6, 1, 1));
        assertEquals("1,200 terms, in 3,600 axiom changes, and 40 cells in 3 sheets",
                RenameAction.counts(1200, 3600, 40, 3));
    }
}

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

    /**
     * The 1.156.0 review: a sheet that is not UTF-8 is left as it is, and the log says which,
     * from the project's top, and what to do - before the person applies the rename.
     */
    @Test
    void aSheetThatIsNotUtf8IsNamedWithWhatToDo() {
        java.io.File root = new java.io.File("pizza");
        String said = RenameAction.notUtf8Warning(new java.io.File(root, "src/templates/people.tsv"),
                root);

        org.junit.jupiter.api.Assertions.assertTrue(said.startsWith(
                "src/templates/people.tsv names a renamed term but is not saved as UTF-8 text"),
                said);
        org.junit.jupiter.api.Assertions.assertTrue(said.contains("leaves it as it is"), said);
        org.junit.jupiter.api.Assertions.assertTrue(said.contains("CSV UTF-8"), said);
    }
}

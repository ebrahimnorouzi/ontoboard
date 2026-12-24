package de.fizkarlsruhe.ise.ontoboard.assistant.chat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import org.junit.jupiter.api.Test;

/** The model asking for context instead of guessing (spec D7). */
class NeedBlockTest {

    @Test
    void namesComeOutInOrder() {
        String reply = "I cannot tell without the toppings.\n\n```ontoboard-need\nhasTopping\n"
                + "cheese topping\n```\n";

        assertEquals(Arrays.asList("hasTopping", "cheese topping"), NeedBlock.parse(reply));
    }

    @Test
    void twoBlocksAreMergedAndDuplicatesDropped() {
        String reply = "```ontoboard-need\na\nb\n```\nmore\n```ontoboard-need\nb\nc\n```";

        assertEquals(Arrays.asList("a", "b", "c"), NeedBlock.parse(reply));
    }

    @Test
    void bulletsQuotesAndBlankLinesAreTidied() {
        String reply = "```ontoboard-need\n- `hasTopping`\n\n* \"cheese topping\"\n```";

        assertEquals(Arrays.asList("hasTopping", "cheese topping"), NeedBlock.parse(reply));
    }

    @Test
    void anUnclosedBlockAtTheEndStillCounts() {
        assertEquals(Arrays.asList("hasTopping"),
                NeedBlock.parse("Text.\n```ontoboard-need\nhasTopping\n"));
    }

    /**
     * 1.160.0, F2: Claude's answer to "Find terms to reuse" (R7, turn 1) was cut at its length
     * limit inside its need block, which ended "Spici", and the column offered to add "Spici".
     * The reply's end as the person saw it.
     */
    private static final String CUT_INSIDE = "If the ontology's need turns out to be something"
            + " else, look for a term whose definition matches *that* need, rather than one that"
            + " only shares the word \"quality\".\n\nTo confirm the fit, I'd need to see the"
            + " ontology's own terms:\n\n```ontoboard-need\nSpici";

    @Test
    void aNameTheAnswerWasCutInsideIsNotOffered() {
        assertEquals(Collections.emptyList(), NeedBlock.parse(CUT_INSIDE));
    }

    /** A cut block's whole lines still count: only the line the cut fell in is dropped. */
    @Test
    void aCutBlockKeepsItsWholeLines() {
        assertEquals(Arrays.asList("Spiciness"),
                NeedBlock.parse("```ontoboard-need\nSpiciness\nhasSpici"));
        assertEquals(Arrays.asList("Spiciness"),
                NeedBlock.parse("```ontoboard-need\nSpiciness\n"));
        assertEquals(Arrays.asList("Spiciness"),
                NeedBlock.parse("```ontoboard-need\r\nSpiciness\r\nhasSpici"));
    }

    /** A cut block still asked, for the benchmark's "asked": its names may all be cut. */
    @Test
    void asksCountsACutBlock() {
        assertTrue(NeedBlock.asks(CUT_INSIDE));
        assertTrue(NeedBlock.asks("```ontoboard-need\nhasTopping\n```"));
        assertFalse(NeedBlock.asks("No block here."));
        assertFalse(NeedBlock.asks(null));
    }

    @Test
    void otherFencesAreIgnored() {
        assertEquals(Collections.emptyList(),
                NeedBlock.parse("```sparql\nSELECT * WHERE { ?s ?p ?o }\n```"));
    }

    @Test
    void withoutBlocksLeavesTheProse() {
        String prose = NeedBlock.withoutBlocks(
                "I need more.\n\n```ontoboard-need\nhasTopping\n```\n");

        assertEquals("I need more.", prose);
        assertTrue(NeedBlock.withoutBlocks("```sparql\nx\n```").contains("```sparql"));
    }
}

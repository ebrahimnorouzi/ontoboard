package de.fizkarlsruhe.ise.ontoboard.assistant.host;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.assistant.context.ContextItem;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.model.IRI;

/** How the board's right-click menu reaches the assistant column of the same window. */
class AssistantSessionsTest {

    @Test
    void addTermReachesTheRegisteredView() {
        Object kit = new Object();
        List<IRI> added = new ArrayList<IRI>();
        AssistantSessions.register(kit, added::add);

        assertTrue(AssistantSessions.addTerm(kit, IRI.create("http://x#A")));

        assertEquals(1, added.size());
        AssistantSessions.unregister(kit);
    }

    @Test
    void noViewMeansFalse() {
        assertFalse(AssistantSessions.addTerm(new Object(), IRI.create("http://x#A")));
    }

    @Test
    void unregisterForgets() {
        Object kit = new Object();
        AssistantSessions.register(kit, iri -> { });

        AssistantSessions.unregister(kit);

        assertFalse(AssistantSessions.addTerm(kit, IRI.create("http://x#A")));
    }

    @Test
    void canAddIsTrueOnlyWithAView() {
        Object kit = new Object();
        assertFalse(AssistantSessions.canAdd(kit));

        AssistantSessions.register(kit, iri -> { });
        assertTrue(AssistantSessions.canAdd(kit));

        AssistantSessions.unregister(kit);
        assertFalse(AssistantSessions.canAdd(kit));
    }

    @Test
    void anotherWindowsViewIsNotReached() {
        Object mine = new Object();
        Object theirs = new Object();
        List<IRI> added = new ArrayList<IRI>();
        AssistantSessions.register(theirs, added::add);

        assertFalse(AssistantSessions.addTerm(mine, IRI.create("http://x#A")));
        assertTrue(added.isEmpty());
        AssistantSessions.unregister(theirs);
    }

    private static AssistantSessions.Board board() {
        return new AssistantSessions.Board() {
            @Override
            public void preview(BoardProposal proposal) {
            }

            @Override
            public void endPreview() {
            }
        };
    }

    /** N10 (1.158.0): the column finds the window's board to draw an answer's changes on. */
    @Test
    void aBoardIsTheWindowsUntilItGoes() {
        Object kit = new Object();
        AssistantSessions.Board board = board();
        assertNull(AssistantSessions.boardOf(kit));

        AssistantSessions.register(kit, board);
        assertSame(board, AssistantSessions.boardOf(kit));
        assertNull(AssistantSessions.boardOf(new Object()), "another window's");
        AssistantSessions.unregister(kit);
        assertSame(board, AssistantSessions.boardOf(kit), "the column going leaves the board");
        AssistantSessions.unregister(kit, board());
        assertSame(board, AssistantSessions.boardOf(kit), "another board takes nothing away");

        AssistantSessions.unregister(kit, board);
        assertNull(AssistantSessions.boardOf(kit));
    }

    /** A column that writes down what it is asked, as "[chips]|question". */
    private static AssistantSessions.Column column(List<String> asked) {
        return new AssistantSessions.Column() {
            @Override
            public void showSettings() {
            }

            @Override
            public boolean askAboutSelected() {
                return false;
            }

            @Override
            public void explain(List<ContextItem> items, String question) {
                asked.add(items + "|" + question);
            }
        };
    }

    private static final List<ContextItem> CHIPS =
            Arrays.asList(ContextItem.result("Result: Build failed", "OntoBoard: Build"));

    /**
     * N12 (1.158.0): a result is asked about from anywhere. Where the window's column is still
     * being placed, the question waits until the column registers, and is asked there once; a
     * column already there is asked at once.
     */
    @Test
    void aQuestionWaitsForTheColumnAndIsAskedOnce() {
        Object kit = new Object();
        List<String> asked = new ArrayList<String>();
        List<String> shown = new ArrayList<String>();

        AssistantSessions.ask(kit, CHIPS, "Explain this result.", () -> shown.add("shown"));
        assertEquals(1, shown.size(), "the column brought forward, or placed");
        assertTrue(asked.isEmpty(), asked.toString());

        AssistantSessions.register(kit, column(asked));
        assertEquals(Arrays.asList("[RESULT Result: Build failed]|Explain this result."), asked);
        AssistantSessions.register(kit, column(asked));
        assertEquals(1, asked.size(), "asked once: " + asked);

        AssistantSessions.ask(kit, CHIPS, "Explain this row.", () -> shown.add("shown"));
        assertEquals(2, shown.size());
        assertEquals(2, asked.size(), "a column already there is asked at once: " + asked);
        assertEquals("[RESULT Result: Build failed]|Explain this row.", asked.get(1));
        AssistantSessions.unregister(kit);
    }

    /** The tab opened to show it places its column at once: asked there, once. */
    @Test
    void aColumnPlacedWhileItIsShownIsAskedOnce() {
        Object kit = new Object();
        List<String> asked = new ArrayList<String>();

        AssistantSessions.ask(kit, CHIPS, "Explain this result.",
                () -> AssistantSessions.register(kit, column(asked)));

        assertEquals(Arrays.asList("[RESULT Result: Build failed]|Explain this result."), asked);
        AssistantSessions.unregister(kit);
    }

    /**
     * A question whose column was never placed - the placing given up - is not asked when a
     * column opens much later, when the person is doing something else.
     */
    @Test
    void aQuestionWaitsOnlyAWhile() {
        Object kit = new Object();
        List<String> asked = new ArrayList<String>();

        AssistantSessions.ask(kit, CHIPS, "Explain this result.", () -> { }, 1000L);
        AssistantSessions.register(kit, column(asked), 1000L + AssistantSessions.WAITS_FOR + 1);

        assertTrue(asked.isEmpty(), asked.toString());
        AssistantSessions.unregister(kit);
        AssistantSessions.ask(kit, CHIPS, "Explain this result.", () -> { }, 1000L);
        AssistantSessions.register(kit, column(asked), 1000L + AssistantSessions.WAITS_FOR);
        assertEquals(1, asked.size(), "within the while: " + asked);
        AssistantSessions.unregister(kit);
    }
}

package de.fizkarlsruhe.ise.ontoboard.assistant.host;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.assistant.MiniPizza;
import de.fizkarlsruhe.ise.ontoboard.assistant.chat.Turn;
import de.fizkarlsruhe.ise.ontoboard.assistant.context.ContextItem;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.Proposal;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.ProposalBlock;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.ProposalValidator;
import de.fizkarlsruhe.ise.ontoboard.assistant.session.SheetEditing;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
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
    void theSheetEditorOpenedLastIsTheWindowsUntilItGoes() {
        Object kit = new Object();
        SheetEditing first = sheets();
        SheetEditing second = sheets();
        assertNull(AssistantSessions.sheetsOf(kit));
        AssistantSessions.register(kit, first);
        assertSame(first, AssistantSessions.sheetsOf(kit));
        AssistantSessions.register(kit, second);
        assertSame(second, AssistantSessions.sheetsOf(kit));
        assertNull(AssistantSessions.sheetsOf(new Object()), "another window's");
        AssistantSessions.unregister(kit, second);
        assertSame(first, AssistantSessions.sheetsOf(kit), "the one opened before is the window's");
        AssistantSessions.unregister(kit, first);
        assertNull(AssistantSessions.sheetsOf(kit));
    }

    /** A sheet editor that answers nothing but who it is. */
    private static SheetEditing sheets() {
        return (SheetEditing) java.lang.reflect.Proxy.newProxyInstance(
                SheetEditing.class.getClassLoader(), new Class<?>[] {SheetEditing.class},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "equals":
                            return proxy == args[0];
                        case "hashCode":
                            return System.identityHashCode(proxy);
                        case "toString":
                            return "a sheet editor";
                        default:
                            return null;
                    }
                });
    }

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

    /** A board that writes down what it is asked to draw, and how often to take it off. */
    private static final class Drawing implements AssistantSessions.Board {
        final List<BoardProposal> previews = new ArrayList<BoardProposal>();
        int ended;

        @Override
        public void preview(BoardProposal proposal) {
            previews.add(proposal);
        }

        @Override
        public void endPreview() {
            ended++;
        }
    }

    /** The session's decisions, none of which this test makes. */
    private static final BoardPreviews.Decisions NO_DECISIONS = new BoardPreviews.Decisions() {
        @Override
        public void accept(Proposal proposal) {
        }

        @Override
        public String acceptAll(Turn turn) {
            return null;
        }

        @Override
        public void rejectAll(Turn turn) {
        }

        @Override
        public void reject(Proposal proposal) {
        }

        @Override
        public String rename(Proposal proposal, String name) {
            return null;
        }

        @Override
        public boolean revise(Proposal proposal, String request) {
            return false;
        }
    };

    /**
     * Task 15 minor 8 (N6, 1.159.0): a second board opened in the window takes the answer drawn on
     * the first, which is told to take it off; closed again, the first is the window's board and
     * draws it again. The first kept its dashed boxes and bar, no longer updated, and closing the
     * second left the window without a board while the first was open.
     */
    @Test
    void aBoardOpenedOverAnotherTakesTheAnswerFromIt() {
        Object kit = new Object();
        BoardPreviews previews =
                new BoardPreviews(() -> AssistantSessions.boardOf(kit), NO_DECISIONS);
        AssistantSessions.Column column = new AssistantSessions.Column() {
            @Override
            public void showSettings() {
            }

            @Override
            public boolean askAboutSelected() {
                return false;
            }

            @Override
            public void explain(List<ContextItem> items, String question) {
            }

            @Override
            public void boardsChanged() {
                previews.boardsChanged();
            }
        };
        AssistantSessions.register(kit, column);
        Drawing first = new Drawing();
        Drawing second = new Drawing();
        AssistantSessions.register(kit, first);
        Turn turn = new Turn("bases", Collections.<String>emptyList(), "test");
        turn.setProposals(new ProposalValidator(MiniPizza.load()).validateAll(ProposalBlock.parse(
                "```ontoboard-proposal\naction: add-class\nsubject: thin base\nparent: Pizza\n```\n")));
        assertNull(previews.show(turn));
        assertEquals(1, first.previews.size());

        AssistantSessions.register(kit, second);
        assertEquals(1, first.ended, "the first board takes it off");
        assertEquals(1, second.previews.size(), "the second draws it");
        assertSame(first.previews.get(0), second.previews.get(0), "the same answer");

        AssistantSessions.unregister(kit, second);
        assertSame(first, AssistantSessions.boardOf(kit), "the first is the window's board again");
        assertEquals(2, first.previews.size(), "and draws the answer again");
        AssistantSessions.unregister(kit, first);
        AssistantSessions.unregister(kit);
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

    /** As {@link #column(List)}, placed in {@code tab}. */
    private static AssistantSessions.Column column(List<String> asked, Object tab) {
        AssistantSessions.Column writing = column(asked);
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
                writing.explain(items, question);
            }

            @Override
            public boolean isIn(Object container) {
                return container == tab;
            }
        };
    }

    private static final List<ContextItem> CHIPS =
            Arrays.asList(ContextItem.result("Result: Build failed", "OntoBoard: Build"));

    /**
     * F7 (1.159.0, N6): with Assistant views in two tabs, a result's question goes to the column
     * brought forward to show it, not to the one that registered last.
     */
    @Test
    void aQuestionGoesToTheColumnBroughtForward() {
        Object kit = new Object();
        List<String> inFront = new ArrayList<String>();
        List<String> behind = new ArrayList<String>();
        AssistantSessions.Column front = column(inFront);
        AssistantSessions.register(kit, front);
        AssistantSessions.register(kit, column(behind));

        AssistantSessions.ask(kit, CHIPS, "Explain this result.", () -> front);

        assertEquals(Arrays.asList("[RESULT Result: Build failed]|Explain this result."), inFront);
        assertTrue(behind.isEmpty(), behind.toString());
        AssistantSessions.unregister(kit);
    }

    /** A column placed in {@code tab} that writes down the terms added to its context. */
    private static AssistantSessions.Column adding(List<IRI> added, Object tab) {
        AssistantSessions.Column placed = column(new ArrayList<String>(), tab);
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
            }

            @Override
            public boolean isIn(Object container) {
                return placed.isIn(container);
            }

            @Override
            public boolean addTerm(IRI iri) {
                return added.add(iri);
            }
        };
    }

    /**
     * Add to assistant context goes to the column in the board's own tab (1.160.0, M5): it went
     * to the window's column placed last, which may be the Sheets tab's.
     */
    @Test
    void addToContextGoesToTheColumnInTheBoardsTab() {
        Object kit = new Object();
        Object boardsTab = new Object();
        Object sheetsTab = new Object();
        List<IRI> inTheBoardsTab = new ArrayList<IRI>();
        List<IRI> inTheSheetsTab = new ArrayList<IRI>();
        List<IRI> lastAdder = new ArrayList<IRI>();
        AssistantSessions.Column boards = adding(inTheBoardsTab, boardsTab);
        AssistantSessions.Column sheets = adding(inTheSheetsTab, sheetsTab);
        AssistantSessions.register(kit, boards);
        AssistantSessions.register(kit, sheets);
        AssistantSessions.register(kit, (java.util.function.Consumer<IRI>) lastAdder::add);
        IRI margherita = IRI.create("http://example.org/pizza#margherita");

        assertTrue(AssistantSessions.canAdd(kit, boardsTab));
        assertTrue(AssistantSessions.addTerm(kit, boardsTab, margherita));

        assertEquals(Arrays.asList(margherita), inTheBoardsTab);
        assertTrue(inTheSheetsTab.isEmpty(), inTheSheetsTab.toString());
        assertTrue(lastAdder.isEmpty(), lastAdder.toString());

        // From a tab with no column: the window's, as before.
        Object otherTab = new Object();
        assertTrue(AssistantSessions.addTerm(kit, otherTab, margherita));
        assertEquals(Arrays.asList(margherita), lastAdder);
        AssistantSessions.unregister(kit);
        assertFalse(AssistantSessions.canAdd(kit, boardsTab), "no column left");
    }

    /** The Sheets tab's Undo of a card's change reaches the window's columns (1.160.0, M36). */
    @Test
    void aSheetChangeTakenBackReachesTheWindowsColumns() {
        Object kit = new Object();
        final List<String> first = new ArrayList<String>();
        final List<String> second = new ArrayList<String>();
        for (final List<String> heard : Arrays.asList(first, second)) {
            AssistantSessions.register(kit, new AssistantSessions.Column() {
                @Override
                public void showSettings() {
                }

                @Override
                public boolean askAboutSelected() {
                    return false;
                }

                @Override
                public void explain(List<ContextItem> items, String question) {
                }

                @Override
                public void takenBack(String what) {
                    heard.add(what);
                }
            });
        }

        AssistantSessions.takenBack(kit, "the assistant's new row in pizzas");
        AssistantSessions.takenBack(new Object(), "another window's");

        assertEquals(Arrays.asList("the assistant's new row in pizzas"), first);
        assertEquals(Arrays.asList("the assistant's new row in pizzas"), second);
        AssistantSessions.unregister(kit);
    }

    /** F7: the column in the tab shown is the one found, whichever registered last. */
    @Test
    void theColumnInTheTabShownIsTheOneFound() {
        Object kit = new Object();
        Object tab = new Object();
        AssistantSessions.Column inTheTab = column(new ArrayList<String>(), tab);
        AssistantSessions.register(kit, inTheTab);
        AssistantSessions.register(kit, column(new ArrayList<String>()));

        assertSame(inTheTab, AssistantSessions.columnIn(kit, tab));
        AssistantSessions.unregister(kit);
    }

    /**
     * F7: closing one of two columns leaves the other reachable, in either order, from results
     * and from OntoBoard &gt; Assistant. Closing either took both away.
     */
    @Test
    void closingOneOfTwoColumnsLeavesTheOtherReachable() {
        Object kit = new Object();
        AssistantSessions.Column first = column(new ArrayList<String>());
        AssistantSessions.Column second = column(new ArrayList<String>());
        AssistantSessions.register(kit, first);
        AssistantSessions.register(kit, second);

        AssistantSessions.unregister(kit, second);
        assertSame(first, AssistantSessions.columnOf(kit), "the later one closed");
        AssistantSessions.register(kit, second);
        AssistantSessions.unregister(kit, first);
        assertSame(second, AssistantSessions.columnOf(kit), "the earlier one closed");
        AssistantSessions.unregister(kit, second);
        assertNull(AssistantSessions.columnOf(kit), "both closed");
    }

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
    /**
     * A window's prompts are its column's (1.159.0, Phase 2): a result's dialog asks with the
     * project's edited prompts, and with the shipped ones while the window has no column.
     */
    @Test
    void aWindowsPromptsAreItsColumns() {
        Object kit = new Object();
        final de.fizkarlsruhe.ise.ontoboard.assistant.tasks.TaskLibrary edited =
                new de.fizkarlsruhe.ise.ontoboard.assistant.tasks.TaskLibrary(null);
        assertEquals(de.fizkarlsruhe.ise.ontoboard.assistant.tasks.TaskPrompts.shipped(
                "explain-result"), AssistantSessions.prompts(kit).text("explain-result"),
                "no column: the shipped prompts");
        AssistantSessions.Column column = new AssistantSessions.Column() {
            @Override
            public void showSettings() {
            }

            @Override
            public boolean askAboutSelected() {
                return false;
            }

            @Override
            public void explain(List<ContextItem> items, String question) {
            }

            @Override
            public de.fizkarlsruhe.ise.ontoboard.assistant.tasks.TaskLibrary prompts() {
                return edited;
            }
        };
        AssistantSessions.register(kit, column);
        try {
            assertSame(edited, AssistantSessions.prompts(kit), "the column's");
        } finally {
            AssistantSessions.unregister(kit, column);
        }
    }
}


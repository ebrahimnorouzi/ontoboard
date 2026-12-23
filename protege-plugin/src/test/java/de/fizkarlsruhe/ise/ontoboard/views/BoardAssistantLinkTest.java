package de.fizkarlsruhe.ise.ontoboard.views;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.assistant.MiniPizza;
import de.fizkarlsruhe.ise.ontoboard.assistant.host.BoardProposal;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.Proposal;
import de.fizkarlsruhe.ise.ontoboard.canvas.BoardLook;
import de.fizkarlsruhe.ise.ontoboard.canvas.CanvasLayouts;
import de.fizkarlsruhe.ise.ontoboard.canvas.SchemaGraph;
import de.fizkarlsruhe.ise.ontoboard.layout.CanvasLayout;
import de.fizkarlsruhe.ise.ontoboard.model.Projection;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.JMenuItem;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLOntology;

/**
 * F13 (N6, 1.159.0): the board's side of the window's assistant, built as the view builds it,
 * over a board drawn as the view draws one. No test reached the view's wiring of the preview, and
 * five faults found in 1.159.0 were in it.
 */
class BoardAssistantLinkTest {

    private static final String PIZZA = MiniPizza.iri("Pizza").toString();
    private static final String NAMED = MiniPizza.iri("NamedPizza").toString();
    private static final String MARGHERITA = MiniPizza.iri("Margherita").toString();
    private static final String THIN_BASE =
            ProposalPreviewTest.block("action: add-class\nsubject: thin base\nparent: Pizza");
    /** A new class the outline puts before NamedPizza, its labels being in order: "deep" first. */
    private static final String DEEP_BASE =
            ProposalPreviewTest.block("action: add-class\nsubject: deep base\nparent: Pizza");

    /** A board as the view draws one, with the link the view builds, and what the view is told. */
    private static final class Board implements BoardAssistantLink.Host {
        final OWLOntology ontology = MiniPizza.load();
        final SchemaGraph graph = new SchemaGraph();
        final CanvasLayout layout = new CanvasLayout();
        /** What the view was told, in order: its history, its file, its count. */
        final List<String> told = new ArrayList<String>();
        /** What waits for the board to be let go, as CollaborativeGraphComponent keeps it. */
        final List<Runnable> waiting = new ArrayList<Runnable>();
        /** Whether somebody has the board in hand: a drag, a pan, a marquee. */
        boolean held;
        final BoardAssistantLink link;

        /** Pizza, NamedPizza and Margherita; at places of their own, or none yet. */
        Board(boolean placed) {
            layout.onCanvas.addAll(Arrays.asList(PIZZA, NAMED, MARGHERITA));
            if (placed) {
                layout.nodes.put(PIZZA, new CanvasLayout.NodeLayout(300, 40));
                layout.nodes.put(NAMED, new CanvasLayout.NodeLayout(300, 160));
                layout.nodes.put(MARGHERITA, new CanvasLayout.NodeLayout(300, 280));
            }
            link = new BoardAssistantLink(this);
        }

        @Override
        public OWLOntology activeOntology() {
            return ontology;
        }

        @Override
        public SchemaGraph graph() {
            return graph;
        }

        @Override
        public CanvasLayout layout() {
            return layout;
        }

        @Override
        public Collection<String> broughtAlongBy(OWLOntology of) {
            return Collections.emptySet();
        }

        @Override
        public void redrawSoon() {
            draw();
        }

        @Override
        public void whenFree(Runnable then) {
            if (held) {
                waiting.add(then);
            } else {
                then.run();
            }
        }

        @Override
        public void remember(String what, CanvasLayout before) {
            told.add("remember " + what);
        }

        @Override
        public void save() {
            told.add("save");
        }

        @Override
        public Set<String> isolated() {
            return null;
        }

        @Override
        public void membersChanged() {
            told.add("count");
        }

        /** The mouse let go: what waited runs, in order. */
        void release() {
            held = false;
            List<Runnable> waited = new ArrayList<Runnable>(waiting);
            waiting.clear();
            for (Runnable then : waited) {
                then.run();
            }
        }

        Set<String> members() {
            return new HashSet<String>(layout.onCanvas);
        }

        void draw() {
            draw(true);
        }

        /** As the view draws: the answer over the board, except while the board is laid out. */
        void draw(boolean withTheAnswer) {
            Set<String> members = members();
            Projection drawn = SchemaCanvasView.drawBoard(ontology, members, false,
                    ProposalPreviewTest.UML);
            if (withTheAnswer) {
                drawn = link.proposal().over(ontology, members, false, ProposalPreviewTest.UML,
                        drawn);
                graph.placeUnder(link.proposal().anchors());
            }
            graph.render(drawn, layout);
        }

        /** As the view lays out a board with no places: the board's own arrangement, kept. */
        void layOut() {
            BoardLook look = BoardLook.defaults();
            CanvasLayouts.apply(graph,
                    CanvasLayouts.Algorithm.valueOf(look.get(BoardLook.ARRANGEMENT)), look, false);
            SchemaCanvasView.captureFrom(graph, layout, members());
        }

        /** Where these boxes are kept, a line each. */
        Map<String, String> placesOf(String... terms) {
            Map<String, String> places = new LinkedHashMap<String, String>();
            for (String term : terms) {
                CanvasLayout.NodeLayout at = layout.nodes.get(term);
                places.put(term, at == null ? "none" : at.x + "," + at.y);
            }
            return places;
        }
    }

    /** An answer whose decisions do nothing: the board only draws it here. */
    private static BoardProposal answer(List<Proposal> open) {
        return new BoardProposal(() -> open, new BoardProposal.Actions() {
            @Override
            public String acceptAll() {
                return null;
            }

            @Override
            public void rejectAll() {
            }

            @Override
            public String accept(Proposal proposal) {
                return null;
            }

            @Override
            public void reject(Proposal proposal) {
            }

            @Override
            public String rename(Proposal proposal, String name) {
                return "Not renamed here.";
            }

            @Override
            public boolean revise(Proposal proposal, String request) {
                return false;
            }
        });
    }

    private static <T> T onEdt(Callable<T> work) throws Exception {
        AtomicReference<T> result = new AtomicReference<T>();
        AtomicReference<Exception> failed = new AtomicReference<Exception>();
        SwingUtilities.invokeAndWait(() -> {
            try {
                result.set(work.call());
            } catch (Exception e) {
                failed.set(e);
            }
        });
        if (failed.get() != null) {
            throw failed.get();
        }
        return result.get();
    }

    /** Another ontology active: the answer drawn was about the one before, and goes with it. */
    @Test
    void anOntologySwitchTakesThePreviewOff() throws Exception {
        onEdt(() -> {
            Board board = new Board(true);
            board.draw();
            List<Proposal> open = ProposalPreviewTest.open(board.ontology, THIN_BASE);
            String thin = open.get(0).getSubjectIri().toString();
            board.link.board().preview(answer(open));
            assertTrue(board.link.previewing());
            assertNotNull(board.graph.getCellForId(thin), "drawn dashed");
            assertTrue(board.link.proposal().bar().isVisible(), "the bar says what is drawn");

            board.link.ontologySwitched();

            assertFalse(board.link.previewing());
            assertNull(board.graph.getCellForId(thin), "the board as the ontology has it");
            assertFalse(board.link.proposal().bar().isVisible());
            return null;
        });
    }

    /** A right-click on a box of the answer offers its change first; on the board's own, nothing. */
    @Test
    void aRightClickOnAProposedBoxOffersTheAnswersMenu() throws Exception {
        onEdt(() -> {
            Board board = new Board(true);
            board.draw();
            List<Proposal> open = ProposalPreviewTest.open(board.ontology, THIN_BASE);
            String thin = open.get(0).getSubjectIri().toString();
            board.link.board().preview(answer(open));

            List<String> offered = new ArrayList<String>();
            for (JMenuItem item : board.link.menuFor(thin)) {
                offered.add(item.getText());
            }
            assertTrue(offered.containsAll(Arrays.asList("Accept this change",
                    "Reject this change", "Rename…", "Ask the assistant to revise…")),
                    offered.toString());
            assertTrue(board.link.menuFor(MARGHERITA).isEmpty(), "the board's own box");
            return null;
        });
    }

    /** An answer that comes while the board is held is drawn once it is let go, not under a drag. */
    @Test
    void anAnswerWhileTheBoardIsHeldIsDrawnOnRelease() throws Exception {
        onEdt(() -> {
            Board board = new Board(true);
            board.draw();
            List<Proposal> open = ProposalPreviewTest.open(board.ontology, THIN_BASE);
            String thin = open.get(0).getSubjectIri().toString();
            board.held = true;

            board.link.board().preview(answer(open));
            assertFalse(board.link.previewing(), "not while the board is in hand");
            assertNull(board.graph.getCellForId(thin));

            board.release();
            assertTrue(board.link.previewing());
            assertNotNull(board.graph.getCellForId(thin), "drawn once let go");
            return null;
        });
    }

    /**
     * N6 fault 9: an accepted answer's boxes kept on the board change its members, and the view is
     * told, so that "Showing all 85 terms" is said again with 88. Nothing said it.
     */
    @Test
    void theBoardsCountIsSaidAgainAfterAnAccept() throws Exception {
        onEdt(() -> {
            Board board = new Board(true);
            board.draw();
            List<Proposal> open = ProposalPreviewTest.open(board.ontology, THIN_BASE);
            BoardProposal shown = answer(open);
            board.link.board().preview(shown);
            IRI provisional = open.get(0).getSubjectIri();
            OWLDataFactory factory =
                    board.ontology.getOWLOntologyManager().getOWLDataFactory();
            OWLClass made = factory.getOWLClass(MiniPizza.iri("ThinBase"));
            // The session applies it: the class is the ontology's, under the name it was made with.
            board.ontology.getOWLOntologyManager().addAxiom(board.ontology,
                    factory.getOWLSubClassOfAxiom(made, factory.getOWLClass(MiniPizza.iri("Pizza"))));

            shown.onAccepted(open, Collections.singletonMap(provisional, made.getIRI()));

            assertTrue(board.layout.onCanvas.contains(made.getIRI().toString()),
                    "kept where it was drawn: " + board.told);
            assertEquals(Arrays.asList("remember keeping the accepted changes on the board", "save",
                    "count"), board.told);
            return null;
        });
    }

    /**
     * N6 fault 15: a board with no places yet - an old or hand-edited sidecar, a new board of
     * chosen terms - drawn while an answer shows is laid out as without the answer, as Arrange
     * lays one out, and the answer drawn again over it. Laid out with it, the board's own boxes
     * kept places made around the dashed ones, and gaps stayed once it went.
     */
    @Test
    void aBoardWithNoPlacesArrangesWithoutThePreview() throws Exception {
        onEdt(() -> {
            Board alone = new Board(false);
            alone.draw();
            alone.link.layOutUnplaced(() -> alone.draw(false), alone::layOut, alone::draw);
            Map<String, String> expected = alone.placesOf(PIZZA, NAMED, MARGHERITA);
            assertFalse(expected.containsValue("none"), expected.toString());

            Board board = new Board(false);
            board.draw();
            List<Proposal> open = ProposalPreviewTest.open(board.ontology, DEEP_BASE);
            String deep = open.get(0).getSubjectIri().toString();
            board.link.board().preview(answer(open));
            assertNotNull(board.graph.getCellForId(deep), "drawn dashed before the layout");

            boolean again = board.link.layOutUnplaced(() -> board.draw(false), board::layOut,
                    board::draw);

            assertEquals(expected, board.placesOf(PIZZA, NAMED, MARGHERITA),
                    "laid out as the board is without the answer");
            assertTrue(again, "and drawn again");
            assertNotNull(board.graph.getCellForId(deep), "the answer over it");
            return null;
        });
    }

    /**
     * Task 15 minor 8 (N6): a board that stops drawing an answer because another board of the
     * window draws it now does not hide it - hidden, the session stopped drawing it anywhere.
     * Hide is the person's, on the bar.
     */
    @Test
    void anotherBoardTakingTheAnswerLeavesItShown() throws Exception {
        onEdt(() -> {
            Board board = new Board(true);
            board.draw();
            List<Proposal> open = ProposalPreviewTest.open(board.ontology, THIN_BASE);
            BoardProposal shown = answer(open);
            board.link.board().preview(shown);

            board.link.board().endPreview();

            assertFalse(board.link.previewing(), "off this board");
            assertNull(board.graph.getCellForId(open.get(0).getSubjectIri().toString()));
            assertFalse(shown.isHidden(), "not hidden: another board draws it now");
            return null;
        });
    }
}

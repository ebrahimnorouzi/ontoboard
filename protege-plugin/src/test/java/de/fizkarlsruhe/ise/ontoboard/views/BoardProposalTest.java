package de.fizkarlsruhe.ise.ontoboard.views;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mxgraph.model.mxCell;
import com.mxgraph.model.mxGeometry;
import de.fizkarlsruhe.ise.ontoboard.assistant.MiniPizza;
import de.fizkarlsruhe.ise.ontoboard.assistant.host.BoardProposal;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.Proposal;
import de.fizkarlsruhe.ise.ontoboard.canvas.SchemaGraph;
import de.fizkarlsruhe.ise.ontoboard.canvas.SchemaStyles;
import de.fizkarlsruhe.ise.ontoboard.layout.CanvasLayout;
import de.fizkarlsruhe.ise.ontoboard.model.Projection;
import java.awt.Component;
import java.awt.Container;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.AbstractButton;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import javax.swing.text.JTextComponent;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.model.OWLOntology;

/**
 * N10 (1.158.0): the board draws the newest answer's open changes over itself, names them on a
 * bar - Accept all, Reject all, Hide - and is as it was once hidden.
 */
class BoardProposalTest {

    private static final String PIZZA = MiniPizza.iri("Pizza").toString();
    private static final String NAMED = MiniPizza.iri("NamedPizza").toString();
    private static final String MARGHERITA = MiniPizza.iri("Margherita").toString();
    private static final String MEAT = MiniPizza.iri("MeatTopping").toString();

    /** A board as the view draws one: its members, the proposal over them, in a graph. */
    private static final class Board {
        final OWLOntology ontology = MiniPizza.load();
        final Set<String> members = new HashSet<String>(Arrays.asList(PIZZA, NAMED, MARGHERITA));
        final SchemaGraph graph = new SchemaGraph();
        final CanvasLayout layout = new CanvasLayout();
        final ProposalOnTheBoard proposal = new ProposalOnTheBoard(this::draw);
        boolean expressions;

        Board() {
            layout.nodes.put(PIZZA, new CanvasLayout.NodeLayout(300, 40));
            layout.nodes.put(NAMED, new CanvasLayout.NodeLayout(300, 160));
            layout.nodes.put(MARGHERITA, new CanvasLayout.NodeLayout(300, 280));
            layout.onCanvas.addAll(members);
        }

        void draw() {
            Projection shown = SchemaCanvasView.drawBoard(ontology, members, expressions,
                    ProposalPreviewTest.UML);
            Projection drawn = proposal.over(ontology, members, expressions,
                    ProposalPreviewTest.UML, shown);
            graph.placeUnder(proposal.anchors());
            graph.render(drawn, layout);
        }

        mxGeometry at(String id) {
            Object cell = graph.getCellForId(id);
            assertNotNull(cell, id);
            return graph.getModel().getGeometry(cell);
        }

        /** Every cell: its id, words and style, and where a box is. */
        String cells() {
            List<String> lines = new ArrayList<String>();
            for (Object child : graph.getChildCells(graph.getDefaultParent())) {
                mxCell cell = (mxCell) child;
                mxGeometry box = cell.getGeometry();
                lines.add(cell.getId() + " | " + cell.getValue() + " | " + cell.getStyle()
                        + (cell.isVertex() && box != null ? " | " + box.getX() + "," + box.getY()
                                + " " + box.getWidth() + "x" + box.getHeight() : ""));
            }
            Collections.sort(lines);
            return String.join("\n", lines);
        }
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

    static AbstractButton button(Container root, String text) {
        for (Component child : root.getComponents()) {
            if (child instanceof AbstractButton && text.equals(((AbstractButton) child).getText())) {
                return (AbstractButton) child;
            }
            if (child instanceof Container) {
                AbstractButton inside = button((Container) child, text);
                if (inside != null) {
                    return inside;
                }
            }
        }
        return null;
    }

    static String words(Container root) {
        StringBuilder text = new StringBuilder();
        for (Component child : root.getComponents()) {
            if (!child.isVisible()) {
                continue;
            }
            if (child instanceof JLabel) {
                text.append(((JLabel) child).getText()).append('\n');
            } else if (child instanceof JTextComponent) {
                text.append(((JTextComponent) child).getText()).append('\n');
            }
            if (child instanceof Container) {
                text.append(words((Container) child));
            }
        }
        return text.toString();
    }

    private static BoardProposal proposing(List<Proposal> open, int[] accepted, int[] rejected) {
        return new BoardProposal(() -> open, new BoardProposal.Actions() {
            @Override
            public String acceptAll() {
                accepted[0]++;
                return null;
            }

            @Override
            public void rejectAll() {
                rejected[0]++;
            }
        });
    }

    @Test
    void theBarSaysWhatIsProposedAndHideLeavesTheBoardAsItWas() throws Exception {
        onEdt(() -> {
            Board board = new Board();
            board.draw();
            String before = board.cells();
            assertFalse(board.proposal.bar().isVisible(), "no bar without a proposal");

            List<Proposal> open = ProposalPreviewTest.open(board.ontology,
                    ProposalPreviewTest.block("action: add-class\nsubject: thin base\nparent: Pizza")
                    + ProposalPreviewTest.block("action: add-axiom\naxiom: Margherita SubClassOf"
                            + " hasTopping some MeatTopping"));
            int[] accepted = {0};
            int[] rejected = {0};
            board.proposal.show(proposing(open, accepted, rejected));

            assertTrue(board.proposal.bar().isVisible());
            assertTrue(words(board.proposal.bar())
                    .contains("The assistant proposes 1 class and 2 lines, dashed."),
                    words(board.proposal.bar()));
            String thin = open.get(0).getSubjectIri().toString();
            assertTrue(board.graph.getModel().getStyle(board.graph.getCellForId(thin))
                    .contains(SchemaStyles.PROPOSED_INK), board.cells());
            Object meat = board.graph.getCellForId(MEAT);
            assertNotNull(meat, "a class the proposal names comes on while it shows");
            assertFalse(board.graph.getModel().getStyle(meat).contains(SchemaStyles.PROPOSED_INK));

            button(board.proposal.bar(), "Accept all").doClick();
            assertEquals(1, accepted[0]);
            button(board.proposal.bar(), "Reject all").doClick();
            assertEquals(1, rejected[0]);

            BoardProposal hidden = board.proposal.shown();
            button(board.proposal.bar(), "Hide").doClick();
            assertTrue(hidden.isHidden(), "the column hears that it was hidden");
            assertNull(board.proposal.shown());
            assertFalse(board.proposal.bar().isVisible());
            assertNull(board.graph.getCellForId(MEAT), "it goes off with the preview");
            assertEquals(before, board.cells(), "the board as it was");
            return null;
        });
    }

    /** A real-size picture showed the top row, the new class's parent in it, under the bar. */
    @Test
    void theBarTakesAStripAboveTheBoardSoNothingIsUnderIt() throws Exception {
        onEdt(() -> {
            Board board = new Board();
            board.draw();
            assertEquals(0, board.proposal.place(700, 12), "no bar: the board starts at the top");

            List<Proposal> open = ProposalPreviewTest.open(board.ontology,
                    ProposalPreviewTest.block("action: add-class\nsubject: thin base\nparent: Pizza")
                    + ProposalPreviewTest.block("action: add-axiom\naxiom: Margherita SubClassOf"
                            + " hasTopping some MeatTopping"));
            board.proposal.show(proposing(open, new int[1], new int[1]));
            for (int width : new int[] {1000, 700, 320}) {
                int top = board.proposal.place(width, 12);
                java.awt.Rectangle bar = board.proposal.bar().getBounds();
                assertTrue(bar.height > 0 && bar.y >= 0 && bar.y + bar.height <= top,
                        width + ": the bar " + bar + " stands above the board, which starts at "
                                + top);
                assertTrue(bar.x >= 0 && bar.x + bar.width <= width, width + ": " + bar);
                assertEquals(board.proposal.barHeightAt(bar.width), bar.height,
                        width + ": as tall as its words need");
            }
            board.proposal.hide();
            assertEquals(0, board.proposal.place(700, 12), "hidden: the board has its height back");
            return null;
        });
    }

    /** A preview breaking leaves the board drawn: it is drawn over it at every drawing. */
    @Test
    void aProposalThatCannotBeDrawnLeavesTheBoardDrawnAndSaysSo() throws Exception {
        onEdt(() -> {
            Board board = new Board();
            board.draw();
            String before = board.cells();

            board.proposal.show(new BoardProposal(() -> {
                throw new IllegalStateException("a card that no longer reads");
            }, null));

            assertEquals(before, board.cells(), "the board as the ontology has it");
            assertTrue(board.proposal.bar().isVisible(), "the bar says why nothing is dashed");
            assertTrue(words(board.proposal.bar()).contains("could not be drawn"),
                    words(board.proposal.bar()));
            button(board.proposal.bar(), "Hide").doClick();
            assertFalse(board.proposal.bar().isVisible());
            assertEquals(before, board.cells());
            return null;
        });
    }

    /** Every box and label place a layout keeps, and the namespaces' colours, a line each. */
    private static String kept(CanvasLayout layout) {
        List<String> lines = new ArrayList<String>();
        for (java.util.Map.Entry<String, CanvasLayout.NodeLayout> node : layout.nodes.entrySet()) {
            CanvasLayout.NodeLayout at = node.getValue();
            lines.add("box " + node.getKey() + " " + at.x + "," + at.y + " " + at.w + "x" + at.h);
        }
        for (java.util.Map.Entry<String, CanvasLayout.LabelLayout> label
                : layout.labels.entrySet()) {
            lines.add("label " + label.getKey() + " " + label.getValue().x + ","
                    + label.getValue().y + " " + Arrays.toString(label.getValue().ends));
        }
        Collections.sort(lines);
        lines.add("outlines " + new java.util.TreeMap<String, String>(layout.prefixColors));
        lines.add("fills " + new java.util.TreeMap<String, String>(layout.prefixFills));
        return String.join("\n", lines);
    }

    /**
     * What the board keeps while a preview shows - saved at a drag, and as Protégé closes - is the
     * board without it: a box drawn bigger for the row a change gives it keeps its size, the
     * preview's own boxes and namespaces are not kept, and a label somebody put on a line of a box
     * it changes stays where they put it (review: the board was saved with the preview in it).
     */
    @Test
    void whatTheBoardKeepsWhileAPreviewShowsIsTheBoardWithoutIt() throws Exception {
        onEdt(() -> {
            Board board = new Board();
            board.expressions = true;
            board.graph.colourByNamespace(true, true);
            org.semanticweb.owlapi.model.OWLDataFactory factory =
                    board.ontology.getOWLOntologyManager().getOWLDataFactory();
            board.ontology.getOWLOntologyManager().addAxiom(board.ontology,
                    factory.getOWLDeclarationAxiom(
                            factory.getOWLDataProperty(MiniPizza.iri("hasPrice"))));
            board.draw();
            SchemaCanvasView.captureFrom(board.graph, board.layout, board.members);
            String line = "sub|" + NAMED + "|" + PIZZA;
            assertNotNull(board.graph.getCellForId(line), board.cells());
            de.fizkarlsruhe.ise.ontoboard.layout.LabelPlaces.keep(board.layout, line, 420, 120,
                    board.graph.endsOf(board.graph.getCellForId(line)));
            String before = kept(board.layout);

            List<Proposal> open = ProposalPreviewTest.open(board.ontology,
                    ProposalPreviewTest.block(
                            "action: add-axiom\naxiom: Pizza SubClassOf hasPrice some xsd:decimal")
                    + ProposalPreviewTest.block("action: add-class\nsubject: thin base\nparent: Pizza")
                    + ProposalPreviewTest.block("action: add-axiom\naxiom: Margherita SubClassOf"
                            + " hasTopping some (MeatTopping and CheeseTopping)"));
            board.proposal.show(proposing(open, new int[1], new int[1]));
            assertTrue(board.graph.getModel().getStyle(board.graph.getCellForId(PIZZA))
                    .contains(SchemaStyles.PROPOSED_INK), "Pizza's new row is shown: " + board.cells());

            SchemaCanvasView.captureFrom(board.graph, board.layout, board.members);
            assertEquals(before, kept(board.layout), "kept while it shows");

            board.proposal.hide();
            SchemaCanvasView.captureFrom(board.graph, board.layout, board.members);
            assertEquals(before, kept(board.layout), "and once it goes");
            return null;
        });
    }

    @Test
    void aNewClassGoesUnderItsParentOrTheClassItIsRelatedTo() throws Exception {
        onEdt(() -> {
            Board board = new Board();
            board.draw();
            List<Proposal> open = ProposalPreviewTest.open(board.ontology,
                    ProposalPreviewTest.block("action: add-class\nsubject: thin base\nparent: Pizza")
                    + ProposalPreviewTest.block(
                            "action: add-class\nsubject: crispy base\nparent: thin base")
                    + ProposalPreviewTest.block("action: add-class\nsubject: pizza base")
                    + ProposalPreviewTest.block("action: add-axiom\naxiom: Margherita SubClassOf"
                            + " hasTopping some 'pizza base'"));
            board.proposal.show(proposing(open, new int[1], new int[1]));

            mxGeometry pizza = board.at(PIZZA);
            mxGeometry thin = board.at(open.get(0).getSubjectIri().toString());
            mxGeometry crispy = board.at(open.get(1).getSubjectIri().toString());
            mxGeometry base = board.at(open.get(2).getSubjectIri().toString());
            mxGeometry margherita = board.at(MARGHERITA);
            assertTrue(thin.getY() >= pizza.getY() + pizza.getHeight(), board.cells());
            assertTrue(Math.abs(thin.getX() - pizza.getX()) <= 60, board.cells());
            assertTrue(crispy.getY() >= thin.getY() + thin.getHeight(), board.cells());
            assertTrue(Math.abs(crispy.getX() - thin.getX()) <= 60, board.cells());
            assertTrue(base.getY() >= margherita.getY() + margherita.getHeight(), board.cells());
            assertTrue(Math.abs(base.getX() - margherita.getX()) <= 60, board.cells());

            List<mxGeometry> boxes = new ArrayList<mxGeometry>();
            for (Object child : board.graph.getChildCells(board.graph.getDefaultParent(), true,
                    false)) {
                boxes.add(board.graph.getModel().getGeometry(child));
            }
            for (int i = 0; i < boxes.size(); i++) {
                for (int j = i + 1; j < boxes.size(); j++) {
                    assertFalse(boxes.get(i).getRectangle().intersects(boxes.get(j).getRectangle()),
                            "no box on another: " + board.cells());
                }
            }
            return null;
        });
    }
}

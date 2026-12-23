package de.fizkarlsruhe.ise.ontoboard.views;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mxgraph.model.mxCell;
import com.mxgraph.model.mxGeometry;
import de.fizkarlsruhe.ise.ontoboard.assistant.MiniPizza;
import de.fizkarlsruhe.ise.ontoboard.assistant.StandInModel;
import de.fizkarlsruhe.ise.ontoboard.assistant.chat.Turn;
import de.fizkarlsruhe.ise.ontoboard.assistant.connect.Connection;
import de.fizkarlsruhe.ise.ontoboard.assistant.connect.ConnectionKind;
import de.fizkarlsruhe.ise.ontoboard.assistant.context.AssistantRendering;
import de.fizkarlsruhe.ise.ontoboard.assistant.history.DecisionTable;
import de.fizkarlsruhe.ise.ontoboard.assistant.host.AssistantSessions;
import de.fizkarlsruhe.ise.ontoboard.assistant.host.BoardPreviews;
import de.fizkarlsruhe.ise.ontoboard.assistant.host.BoardProposal;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.Proposal;
import de.fizkarlsruhe.ise.ontoboard.assistant.session.AssistantSession;
import de.fizkarlsruhe.ise.ontoboard.assistant.session.OntologyAccess;
import de.fizkarlsruhe.ise.ontoboard.assistant.session.TermMinting;
import de.fizkarlsruhe.ise.ontoboard.canvas.CanvasMembership;
import de.fizkarlsruhe.ise.ontoboard.canvas.CanvasPlacement;
import de.fizkarlsruhe.ise.ontoboard.canvas.SchemaGraph;
import de.fizkarlsruhe.ise.ontoboard.canvas.SchemaStyles;
import de.fizkarlsruhe.ise.ontoboard.layout.CanvasLayout;
import de.fizkarlsruhe.ise.ontoboard.model.Projection;
import java.awt.Component;
import java.awt.Container;
import java.awt.Rectangle;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.AbstractButton;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.SwingUtilities;
import javax.swing.text.JTextComponent;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.model.AddAxiom;
import org.semanticweb.owlapi.model.AddImport;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyChange;
import org.semanticweb.owlapi.model.RemoveAxiom;

/**
 * N10 (1.158.0): the board draws the newest answer's open changes over itself, names them on a
 * bar - Accept all, Reject all, Hide - and is as it was once hidden. N11: a right-click on a box
 * or line of it accepts, rejects, renames or sends back the change behind it, and what is
 * accepted stays on the board where the preview drew it.
 */
class BoardProposalTest {

    private static final String PIZZA = MiniPizza.iri("Pizza").toString();
    private static final String NAMED = MiniPizza.iri("NamedPizza").toString();
    private static final String MARGHERITA = MiniPizza.iri("Margherita").toString();
    private static final String MEAT = MiniPizza.iri("MeatTopping").toString();

    private static final String THIN_BASE =
            ProposalPreviewTest.block("action: add-class\nsubject: thin base\nparent: Pizza");
    private static final String CRISPY_BASE =
            ProposalPreviewTest.block("action: add-class\nsubject: crispy base\nparent: thin base");
    private static final String CHEESE_ON_IT = ProposalPreviewTest.block(
            "action: add-axiom\naxiom: 'thin base' SubClassOf hasTopping some CheeseTopping");
    private static final String HAS_CRUST =
            ProposalPreviewTest.block("action: add-relation\nsubject: has crust");
    private static final String HAS_CRUST_IRI = MiniPizza.iri("HasCrust").toString();
    private static final String MEAT_ON_MARGHERITA = ProposalPreviewTest.block(
            "action: add-axiom\naxiom: Margherita SubClassOf hasTopping some MeatTopping");

    /** A board as the view draws one: its members, the proposal over them, in a graph. */
    private static final class Board {
        final OWLOntology ontology = MiniPizza.load();
        final SchemaGraph graph = new SchemaGraph();
        final CanvasLayout layout = new CanvasLayout();
        /** What the imports hold only for the terms chosen from them, as the view works it out. */
        final Set<String> broughtAlong = new HashSet<String>();
        /** For each time the board was asked to keep something, whether that changed it. */
        final List<Boolean> kept = new ArrayList<Boolean>();
        /** What the view does with the boxes of changes accepted: the same, on this board. */
        final ProposalOnTheBoard proposal = new ProposalOnTheBoard(this::draw,
                places -> kept.add(ProposalOnTheBoard.keepWhereDrawn(ontology, graph, layout,
                        places, () -> broughtAlong)));
        /** Members the board does not draw now - folded away, as the view leaves them out. */
        final Set<String> hidden = new HashSet<String>();
        boolean expressions;

        Board() {
            layout.nodes.put(PIZZA, new CanvasLayout.NodeLayout(300, 40));
            layout.nodes.put(NAMED, new CanvasLayout.NodeLayout(300, 160));
            layout.nodes.put(MARGHERITA, new CanvasLayout.NodeLayout(300, 280));
            layout.onCanvas.addAll(Arrays.asList(PIZZA, NAMED, MARGHERITA));
        }

        /** The board's members, kept in its layout as the view keeps them. */
        Set<String> members() {
            return new HashSet<String>(layout.onCanvas);
        }

        /** Takes on what is new to the board, as the view does before it draws: if any was. */
        boolean gains() {
            return new CanvasMembership(layout).includeNewTerms(ontology, () -> broughtAlong, 1500);
        }

        void draw() {
            Set<String> members = members();
            members.removeAll(hidden);
            Projection shown = SchemaCanvasView.drawBoard(ontology, members, expressions,
                    ProposalPreviewTest.UML);
            Projection drawn = proposal.over(ontology, members, expressions,
                    ProposalPreviewTest.UML, shown);
            graph.placeUnder(proposal.anchors());
            graph.render(drawn, layout);
        }

        mxGeometry at(String id) {
            Object cell = graph.getCellForId(id);
            assertNotNull(cell, id + " is not on the board: " + cells());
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

        /** The line drawn from one box to the other, or null. */
        Object lineBetween(String from, String to) {
            for (Object edge : graph.getChildEdges(graph.getDefaultParent())) {
                if (from.equals(graph.getIdForCell(graph.getModel().getTerminal(edge, true)))
                        && to.equals(graph.getIdForCell(
                                graph.getModel().getTerminal(edge, false)))) {
                    return edge;
                }
            }
            return null;
        }
    }

    /**
     * A board drawing a real session's answers, wired as the window wires them (N11): the column's
     * previews hand the board each answer with the session's decisions, so a box and its card are
     * one proposal. The board's dialogs are answered by the test.
     */
    private static final class Answered {
        final Board board = new Board();
        final List<List<OWLOntologyChange>> applied = new ArrayList<List<OWLOntologyChange>>();
        /** What the board's dialogs asked, in order. */
        final List<String> asked = new ArrayList<String>();
        final AssistantSession session;
        /** Which answer the board draws; its {@code show} is the column's Show on the board. */
        final BoardPreviews previews;
        /** What the person types into the board's next dialog; null cancels it. */
        String typed;

        Answered(final String reply) {
            final OWLOntology ontology = board.ontology;
            session = new AssistantSession(new OntologyAccess() {
                @Override
                public OWLOntology ontology() {
                    return ontology;
                }

                @Override
                public IRI selected() {
                    return MiniPizza.iri("Pizza");
                }

                @Override
                public File ontologyFile() {
                    return null;
                }
            }, Runnable::run, Runnable::run);
            StandInModel model = StandInModel.answering(reply);
            session.setClientFactory((connection, key) -> model);
            session.setConnection(Connection.of("Ollama", ConnectionKind.OLLAMA)
                    .withModel("qwen2.5:7b"), "");
            session.setProposalApplier(changes -> {
                applied.add(changes);
                ontology.getOWLOntologyManager().applyChanges(changes);
            });
            session.setTermMinting(TermMinting.fromNames());
            final AssistantSessions.Board window = new AssistantSessions.Board() {
                @Override
                public void preview(BoardProposal proposal) {
                    board.proposal.show(proposal);
                }

                @Override
                public void endPreview() {
                    board.proposal.end();
                }
            };
            previews = new BoardPreviews(() -> window, new BoardPreviews.Decisions() {
                @Override
                public void accept(Proposal proposal) {
                    session.accept(proposal);
                }

                @Override
                public String acceptAll(Turn turn) {
                    return session.acceptAll(turn);
                }

                @Override
                public void rejectAll(Turn turn) {
                    session.rejectAll(turn);
                }

                @Override
                public void reject(Proposal proposal) {
                    session.reject(proposal);
                }

                @Override
                public String rename(Proposal proposal, String name) {
                    return session.rename(proposal, name);
                }

                @Override
                public boolean revise(Proposal proposal, String request) {
                    return session.revise(proposal, request);
                }
            });
            session.addListener(previews);
            board.proposal.asking((title, question, initial) -> {
                asked.add(question);
                return typed;
            });
            board.draw();
        }

        /** The answer, drawn on the board as it arrives; every change of it open. */
        Turn ask() {
            session.send("Bases, please.");
            List<Turn> turns = session.turns();
            Turn turn = turns.get(turns.size() - 1);
            for (Proposal card : turn.getProposals()) {
                assertEquals(Proposal.Status.OFFERED, card.getStatus(),
                        card + ": " + card.getProblem());
            }
            return turn;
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

    /** The item with these words in the menu, or in one of its submenus; null when none has. */
    static JMenuItem item(List<JMenuItem> menu, String text) {
        for (JMenuItem item : menu) {
            if (text.equals(item.getText())) {
                return item;
            }
            if (item instanceof JMenu) {
                for (Component child : ((JMenu) item).getMenuComponents()) {
                    if (child instanceof JMenuItem && text.equals(((JMenuItem) child).getText())) {
                        return (JMenuItem) child;
                    }
                }
            }
        }
        return null;
    }

    /** The menu's words, a submenu's items after its own, for a failure's message. */
    static List<String> texts(List<JMenuItem> menu) {
        List<String> texts = new ArrayList<String>();
        for (JMenuItem item : menu) {
            texts.add(item.getText() + (item.isEnabled() ? "" : " (disabled)"));
            if (item instanceof JMenu) {
                for (Component child : ((JMenu) item).getMenuComponents()) {
                    if (child instanceof JMenuItem) {
                        texts.add("  " + ((JMenuItem) child).getText());
                    }
                }
            }
        }
        return texts;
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

            @Override
            public String accept(Proposal proposal) {
                accepted[0]++;
                return null;
            }

            @Override
            public void reject(Proposal proposal) {
                rejected[0]++;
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

    /** Edit &gt; Undo of one change list: each change taken back, the last first. */
    private static void undo(OWLOntology ontology, List<OWLOntologyChange> changes) {
        List<OWLOntologyChange> back = new ArrayList<OWLOntologyChange>();
        for (OWLOntologyChange change : changes) {
            assertTrue(change.isAxiomChange(), change.toString());
            back.add(0, change.isAddAxiom() ? new RemoveAxiom(ontology, change.getAxiom())
                    : new AddAxiom(ontology, change.getAxiom()));
        }
        ontology.getOWLOntologyManager().applyChanges(back);
    }

    @Test
    void theBarSaysWhatIsProposedAndHideLeavesTheBoardAsItWas() throws Exception {
        onEdt(() -> {
            Board board = new Board();
            board.draw();
            String before = board.cells();
            assertFalse(board.proposal.bar().isVisible(), "no bar without a proposal");

            List<Proposal> open = ProposalPreviewTest.open(board.ontology,
                    THIN_BASE + MEAT_ON_MARGHERITA);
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
                    THIN_BASE + MEAT_ON_MARGHERITA);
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

    /**
     * N11 (review): a refusal said while the answer is still on the board - drawn or not - leaves
     * the bar as it was, Accept all and Reject all still to be pressed; only an answer gone from
     * the board leaves a bar with nothing to decide on it.
     */
    @Test
    void aRefusalWhileTheAnswerIsShownLeavesItsBarAsItWas() throws Exception {
        onEdt(() -> {
            Board board = new Board();
            board.proposal.show(new BoardProposal(() -> {
                throw new IllegalStateException("a card that no longer reads");
            }, null));

            button(board.proposal.bar(), "Accept all").doClick();

            String said = words(board.proposal.bar());
            assertTrue(said.contains("could not be drawn")
                    && said.contains("Nothing can be applied from here."), said);
            assertTrue(button(board.proposal.bar(), "Accept all").isEnabled(), said);
            assertTrue(button(board.proposal.bar(), "Reject all").isEnabled(), said);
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
            SchemaCanvasView.captureFrom(board.graph, board.layout, board.members());
            String line = "sub|" + NAMED + "|" + PIZZA;
            assertNotNull(board.graph.getCellForId(line), board.cells());
            de.fizkarlsruhe.ise.ontoboard.layout.LabelPlaces.keep(board.layout, line, 420, 120,
                    board.graph.endsOf(board.graph.getCellForId(line)));
            String before = kept(board.layout);

            List<Proposal> open = ProposalPreviewTest.open(board.ontology,
                    ProposalPreviewTest.block(
                            "action: add-axiom\naxiom: Pizza SubClassOf hasPrice some xsd:decimal")
                    + THIN_BASE
                    + ProposalPreviewTest.block("action: add-axiom\naxiom: Margherita SubClassOf"
                            + " hasTopping some (MeatTopping and CheeseTopping)"));
            board.proposal.show(proposing(open, new int[1], new int[1]));
            assertTrue(board.graph.getModel().getStyle(board.graph.getCellForId(PIZZA))
                    .contains(SchemaStyles.PROPOSED_INK), "Pizza's new row is shown: " + board.cells());

            SchemaCanvasView.captureFrom(board.graph, board.layout, board.members());
            assertEquals(before, kept(board.layout), "kept while it shows");

            board.proposal.hide();
            SchemaCanvasView.captureFrom(board.graph, board.layout, board.members());
            assertEquals(before, kept(board.layout), "and once it goes");
            return null;
        });
    }

    /**
     * N6 (1.159.0): a label somebody puts on a line of a box the preview changes - drawn bigger for
     * the row a change gives it - is kept with the box's own size, as the view keeps it, so it
     * stays once the preview goes. Kept with the bigger size, its ends did not match the box drawn
     * again at its own, and the next capture dropped it: the label jumped back.
     *
     * <p>Two new rows, not one (R3): a box's height is rounded up to 20 px, and one row fits the
     * 60 px of a box without rows in DejaVu Sans, Linux's font - the box grew wider only, and the
     * line still met it where it did. Two rows make it taller in every font.
     */
    @Test
    void aLabelKeptDuringThePreviewOnALineOfAChangedBoxStaysAfterIt() throws Exception {
        onEdt(() -> {
            Board board = new Board();
            board.expressions = true;
            OWLDataFactory factory = board.ontology.getOWLOntologyManager().getOWLDataFactory();
            for (String property : new String[] {"hasPrice", "hasCalories"}) {
                board.ontology.getOWLOntologyManager().addAxiom(board.ontology,
                        factory.getOWLDeclarationAxiom(
                                factory.getOWLDataProperty(MiniPizza.iri(property))));
            }
            board.draw();
            SchemaCanvasView.captureFrom(board.graph, board.layout, board.members());
            double pizzaHeight = board.at(PIZZA).getHeight();
            String line = "sub|" + NAMED + "|" + PIZZA;
            List<Proposal> open = ProposalPreviewTest.open(board.ontology, ProposalPreviewTest
                    .block("action: add-axiom\naxiom: Pizza SubClassOf hasPrice some xsd:decimal")
                    + ProposalPreviewTest.block(
                            "action: add-axiom\naxiom: Pizza SubClassOf hasCalories some xsd:integer"));
            board.proposal.show(proposing(open, new int[1], new int[1]));
            assertTrue(board.at(PIZZA).getHeight() > pizzaHeight,
                    "Pizza drawn taller for its two new rows (" + pizzaHeight + " before): "
                            + board.cells());

            double[] ends = SchemaCanvasView.endsToKeep(board.graph, board.layout, line);
            assertNotNull(ends, board.cells());
            de.fizkarlsruhe.ise.ontoboard.layout.LabelPlaces.keep(board.layout, line, 420, 120,
                    ends);
            SchemaCanvasView.captureFrom(board.graph, board.layout, board.members());
            assertTrue(board.layout.labels.containsKey(line), "kept while it shows");

            board.proposal.hide();
            SchemaCanvasView.captureFrom(board.graph, board.layout, board.members());
            assertTrue(board.layout.labels.containsKey(line),
                    "and once it goes: " + kept(board.layout));
            return null;
        });
    }

    @Test
    void aNewClassGoesUnderItsParentOrTheClassItIsRelatedTo() throws Exception {
        onEdt(() -> {
            Board board = new Board();
            board.draw();
            List<Proposal> open = ProposalPreviewTest.open(board.ontology, THIN_BASE
                    + CRISPY_BASE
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

    /**
     * N11 (1.158.0): a class the answer proposes, renamed on the board before anything is written:
     * its card, its box and every change of the answer that uses it show the new name, and Accept
     * makes the class under that name. The record says what the person changed.
     */
    @Test
    void renamingAProposedClassRenamesItEverywhereBeforeAnythingIsWritten() throws Exception {
        onEdt(() -> {
            Answered answered = new Answered(THIN_BASE + CRISPY_BASE + CHEESE_ON_IT);
            Turn turn = answered.ask();
            List<Proposal> before = turn.getProposals();
            String thin = before.get(0).getSubjectIri().toString();
            answered.board.at(thin);

            answered.typed = "crust";
            List<JMenuItem> menu = answered.board.proposal.menuFor(thin);
            JMenuItem rename = item(menu, "Rename…");
            assertNotNull(rename, "a new class can be renamed: " + texts(menu));
            rename.doClick();

            assertEquals(1, answered.asked.size(), "the name is asked for once");
            assertTrue(answered.applied.isEmpty(), "nothing is written before Accept");
            List<Proposal> after = turn.getProposals();
            assertEquals("Add the class crust, under Pizza", after.get(0).describe());
            assertEquals(before.get(0).getShownAxiom().replace("'thin base'", "crust"),
                    after.get(0).getShownAxiom());
            assertEquals("Add the class crispy base, under crust", after.get(1).describe());
            assertEquals(before.get(1).getShownAxiom().replace("'thin base'", "crust"),
                    after.get(1).getShownAxiom());
            assertEquals(before.get(2).getShownAxiom().replace("'thin base'", "crust"),
                    after.get(2).getShownAxiom());
            assertFalse(after.get(2).getShownAxiom().contains("thin base"),
                    after.get(2).getShownAxiom());
            for (Proposal card : after) {
                assertEquals(Proposal.Status.OFFERED, card.getStatus(), card.getProblem());
            }
            String box = String.valueOf(answered.board.graph.getModel().getValue(
                    answered.board.graph.getCellForId(thin)));
            assertTrue(box.contains("crust") && !box.contains("thin base"),
                    "the box says the new name: " + answered.board.cells());

            button(answered.board.proposal.bar(), "Accept all").doClick();

            assertEquals(1, answered.applied.size());
            OWLOntology pizza = answered.board.ontology;
            OWLDataFactory factory = pizza.getOWLOntologyManager().getOWLDataFactory();
            // As the board makes a class from its name with no project around it: one word is
            // kept as typed ("thin base" would be ThinBase).
            IRI crust = MiniPizza.iri("crust");
            assertTrue(pizza.containsAxiomIgnoreAnnotations(factory.getOWLSubClassOfAxiom(
                    factory.getOWLClass(crust), factory.getOWLClass(MiniPizza.iri("Pizza")))),
                    "made under the new name");
            assertTrue(pizza.containsAxiomIgnoreAnnotations(factory.getOWLAnnotationAssertionAxiom(
                    factory.getRDFSLabel(), crust, factory.getOWLLiteral("crust", "en"))));
            List<Map<String, String>> rows = DecisionTable.rows(answered.session.turns(),
                    proposal -> null);
            assertEquals("crust", rows.get(0).get("term"));
            assertEquals("renamed from 'thin base'", rows.get(0).get("edited"));
            assertEquals("", rows.get(1).get("edited"),
                    "shown with the new name; nobody edited it");
            return null;
        });
    }

    /**
     * N11: a box rejected on the board rejects its card; what needs the class cannot be applied, as
     * when the card is rejected in the column, and the board is drawn again without any of it.
     */
    @Test
    void rejectingABoxRejectsItsCardAndWhatNeedsIt() throws Exception {
        onEdt(() -> {
            Answered answered = new Answered(THIN_BASE + CRISPY_BASE + CHEESE_ON_IT
                    + MEAT_ON_MARGHERITA);
            Turn turn = answered.ask();
            String thin = turn.getProposals().get(0).getSubjectIri().toString();
            String crispy = turn.getProposals().get(1).getSubjectIri().toString();
            answered.board.at(thin);
            answered.board.at(crispy);

            List<JMenuItem> menu = answered.board.proposal.menuFor(thin);
            JMenuItem reject = item(menu, "Reject this change");
            assertNotNull(reject, texts(menu).toString());
            reject.doClick();

            List<Proposal> cards = turn.getProposals();
            assertEquals(Proposal.Status.REJECTED, cards.get(0).getStatus());
            for (int i : new int[] {1, 2}) {
                assertEquals(Proposal.Status.INVALID, cards.get(i).getStatus(), cards.get(i) + "");
                assertEquals("It needs 'thin base', which was rejected.",
                        cards.get(i).getProblem());
            }
            assertEquals(Proposal.Status.OFFERED, cards.get(3).getStatus(),
                    "a change that does not need it stays open");
            assertNull(answered.board.graph.getCellForId(thin),
                    "drawn again without it: " + answered.board.cells());
            assertNull(answered.board.graph.getCellForId(crispy));
            assertNotNull(answered.board.graph.getCellForId(MEAT), "the open change is drawn");
            assertTrue(words(answered.board.proposal.bar())
                    .contains("The assistant proposes 1 line, dashed."),
                    words(answered.board.proposal.bar()));
            assertTrue(answered.applied.isEmpty());
            return null;
        });
    }

    /**
     * Task 19's hand check: the answer came, the bar said "3 classes and 4 lines, dashed", and the
     * part of the board in view had none of them. An answer's boxes are brought into view when it
     * comes onto the board or is shown again: once, and never while its changes are decided.
     */
    @Test
    void anAnswerIsBroughtIntoViewOnceEachTimeItIsShown() throws Exception {
        onEdt(() -> {
            Answered answered = new Answered(THIN_BASE + CRISPY_BASE);
            ProposalOnTheBoard proposal = answered.board.proposal;
            List<String> nothing = Collections.emptyList();
            assertEquals(nothing, proposal.toBringIntoView(), "no answer yet");
            Turn turn = answered.ask();
            String thin = turn.getProposals().get(0).getSubjectIri().toString();
            String crispy = turn.getProposals().get(1).getSubjectIri().toString();

            assertEquals(Arrays.asList(thin, crispy), proposal.toBringIntoView(), "as it comes");
            answered.board.draw();
            assertEquals(nothing, proposal.toBringIntoView(), "not at the next drawing");
            answered.session.reject(turn.getProposals().get(1));
            assertEquals(nothing, proposal.toBringIntoView(), "nor when a change is decided");

            assertNull(answered.previews.show(turn));
            assertEquals(Collections.singletonList(thin), proposal.toBringIntoView(),
                    "on Show on the board, though it is shown already");
            proposal.hide();
            assertEquals(nothing, proposal.toBringIntoView(), "hidden");
            return null;
        });
    }

    /** Task 19: an answer that adds no box is looked for at the boxes its lines start at. */
    @Test
    void anAnswerOfLinesAloneIsLookedForWhereTheyStart() throws Exception {
        onEdt(() -> {
            Answered answered = new Answered(MEAT_ON_MARGHERITA + ProposalPreviewTest.block(
                    "action: remove-axiom\naxiom: NamedPizza SubClassOf Pizza"));
            answered.board.layout.nodes.put(MEAT, new CanvasLayout.NodeLayout(1700, 280));
            answered.board.layout.onCanvas.add(MEAT);
            answered.ask();

            assertEquals(Arrays.asList(MARGHERITA, NAMED),
                    answered.board.proposal.toBringIntoView());
            return null;
        });
    }

    /**
     * N11: Accept all from the board's bar is one change - one Edit &gt; Undo takes all of it
     * back - and the boxes it made stay on the board where the preview drew them: the new classes
     * under the IRIs they were made with, and the class the accepted line ends at, whatever the
     * board showed before.
     */
    @Test
    void acceptAllKeepsThePreviewsPlacesAndOneUndo() throws Exception {
        onEdt(() -> {
            Answered answered = new Answered(THIN_BASE + CRISPY_BASE + MEAT_ON_MARGHERITA);
            OWLOntology pizza = answered.board.ontology;
            Set<OWLAxiom> before = new HashSet<OWLAxiom>(pizza.getAxioms());
            Turn turn = answered.ask();
            String thin = turn.getProposals().get(0).getSubjectIri().toString();
            String crispy = turn.getProposals().get(1).getSubjectIri().toString();
            assertFalse(answered.board.members().contains(MEAT), "not on the board before");
            double[][] drawn = {
                {answered.board.at(thin).getX(), answered.board.at(thin).getY()},
                {answered.board.at(crispy).getX(), answered.board.at(crispy).getY()},
                {answered.board.at(MEAT).getX(), answered.board.at(MEAT).getY()}};

            button(answered.board.proposal.bar(), "Accept all").doClick();

            assertEquals(1, answered.applied.size(), "one change: one Edit > Undo");
            assertFalse(answered.board.proposal.bar().isVisible(),
                    "nothing open: the preview ends");
            String[] made = {MiniPizza.iri("ThinBase").toString(),
                MiniPizza.iri("CrispyBase").toString(), MEAT};
            for (int i = 0; i < made.length; i++) {
                assertTrue(answered.board.members().contains(made[i]),
                        made[i] + " stays on the board: " + answered.board.members());
                mxGeometry at = answered.board.at(made[i]);
                assertEquals(drawn[i][0], at.getX(), 0.5, made[i] + ": " + answered.board.cells());
                assertEquals(drawn[i][1], at.getY(), 0.5, made[i] + ": " + answered.board.cells());
                assertFalse(answered.board.graph.isPreview(answered.board.graph.getCellForId(
                        made[i])), "drawn as the board's own now");
            }
            Object line = answered.board.lineBetween(MARGHERITA, MEAT);
            assertNotNull(line, "the line accepted is on the board: " + answered.board.cells());
            assertFalse(answered.board.graph.isPreview(line));

            undo(pizza, answered.applied.get(0));
            assertEquals(before, new HashSet<OWLAxiom>(pizza.getAxioms()),
                    "one Undo and the ontology is as it was");
            return null;
        });
    }

    /**
     * N11: a line of the preview offers the change that draws it - a new class's line its class, an
     * axiom's line the axiom, a struck line the removal - and a line or box of the board's own
     * offers nothing of the assistant's. Only a new term is renamed; Revise sends the request.
     */
    @Test
    void aLineOffersTheChangeThatDrawsItAndTheBoardsOwnNone() throws Exception {
        onEdt(() -> {
            OWLOntology mini = MiniPizza.load();
            OWLDataFactory factory = mini.getOWLOntologyManager().getOWLDataFactory();
            String removal = ProposalPreviewTest.block("action: remove-axiom\naxiom: "
                    + AssistantRendering.render(mini, factory.getOWLSubClassOfAxiom(
                            factory.getOWLClass(IRI.create(NAMED)),
                            factory.getOWLClass(IRI.create(PIZZA)))));
            Answered answered = new Answered(THIN_BASE + MEAT_ON_MARGHERITA + removal);
            Turn turn = answered.ask();
            List<Proposal> cards = turn.getProposals();
            String thin = cards.get(0).getSubjectIri().toString();

            Object classLine = answered.board.lineBetween(thin, PIZZA);
            Object axiomLine = answered.board.lineBetween(MARGHERITA, MEAT);
            Object struck = answered.board.lineBetween(NAMED, PIZZA);
            Object own = answered.board.lineBetween(MARGHERITA, NAMED);
            for (Object line : Arrays.asList(classLine, axiomLine, struck, own)) {
                assertNotNull(line, answered.board.cells());
            }
            String[] lines = {answered.board.graph.getIdForCell(classLine),
                answered.board.graph.getIdForCell(axiomLine),
                answered.board.graph.getIdForCell(struck)};
            // What the change is, said first: an axiom's card, with its axiom.
            String[] says = {"Add the class thin base, under Pizza", "MeatTopping", "NamedPizza"};
            for (int i = 0; i < lines.length; i++) {
                List<JMenuItem> menu = answered.board.proposal.menuFor(lines[i]);
                assertFalse(menu.isEmpty(), lines[i]);
                String first = menu.get(0).getText();
                assertTrue(first.startsWith(cards.get(i).describe()) && first.contains(says[i]),
                        texts(menu) + "");
                assertFalse(menu.get(0).isEnabled(), "the change it is, said first");
                for (String offered : new String[] {"Accept this change", "Reject this change",
                    "Ask the assistant to revise…"}) {
                    assertNotNull(item(menu, offered), offered + ": " + texts(menu));
                }
                assertEquals(i == 0, item(menu, "Rename…") != null,
                        "only a new class or relation is renamed: " + texts(menu));
            }
            assertTrue(answered.board.proposal.menuFor(
                    answered.board.graph.getIdForCell(own)).isEmpty(), "the board's own line");
            assertTrue(answered.board.proposal.menuFor(PIZZA).isEmpty(), "the board's own box");

            item(answered.board.proposal.menuFor(lines[1]), "Reject this change").doClick();
            assertEquals(Proposal.Status.REJECTED, turn.getProposals().get(1).getStatus());
            assertEquals(Proposal.Status.OFFERED, turn.getProposals().get(0).getStatus());
            assertEquals(Proposal.Status.OFFERED, turn.getProposals().get(2).getStatus());

            answered.typed = "keep NamedPizza under Pizza";
            item(answered.board.proposal.menuFor(lines[2]), "Ask the assistant to revise…")
                    .doClick();
            assertEquals(Arrays.asList("What should be different?"), answered.asked);
            assertEquals(Proposal.Status.REVISED, turn.getProposals().get(2).getStatus());
            assertEquals(2, answered.session.turns().size(), "the request went to the assistant");
            assertTrue(answered.applied.isEmpty());
            return null;
        });
    }

    /**
     * N11: a revision that was not sent is kept, as the card keeps it: the bar says so, and the
     * next Ask for that change starts from what was typed.
     */
    @Test
    void aRevisionNotSentIsKeptForTheNextAsk() throws Exception {
        onEdt(() -> {
            Board board = new Board();
            List<Proposal> open = ProposalPreviewTest.open(board.ontology, THIN_BASE);
            board.proposal.show(proposing(open, new int[1], new int[1]));
            List<String> started = new ArrayList<String>();
            board.proposal.asking((title, question, initial) -> {
                started.add(initial);
                return "  a thinner base  ";
            });
            String thin = open.get(0).getSubjectIri().toString();

            item(board.proposal.menuFor(thin), "Ask the assistant to revise…").doClick();
            assertTrue(words(board.proposal.bar()).contains("Not sent"),
                    words(board.proposal.bar()));
            item(board.proposal.menuFor(thin), "Ask the assistant to revise…").doClick();

            assertEquals(Arrays.asList("", "a thinner base"), started);
            return null;
        });
    }

    /**
     * N11 (review): an Accept on the board that applies nothing says why on the bar, also when
     * the answer leaves the board with it - its one open change no longer fitting - until Hide.
     */
    @Test
    void aFailedAcceptFromTheBoardSaysWhyAfterTheAnswerLeavesIt() throws Exception {
        onEdt(() -> {
            OWLOntology mini = MiniPizza.load();
            OWLDataFactory factory = mini.getOWLOntologyManager().getOWLDataFactory();
            OWLAxiom named = factory.getOWLSubClassOfAxiom(factory.getOWLClass(IRI.create(NAMED)),
                    factory.getOWLClass(IRI.create(PIZZA)));
            Answered answered = new Answered(ProposalPreviewTest.block(
                    "action: remove-axiom\naxiom: " + AssistantRendering.render(mini, named)));
            Turn turn = answered.ask();
            Object struck = answered.board.lineBetween(NAMED, PIZZA);
            assertNotNull(struck, answered.board.cells());
            String line = answered.board.graph.getIdForCell(struck);
            // Taken away meanwhile, elsewhere in Protégé: the change no longer fits.
            OWLOntology pizza = answered.board.ontology;
            pizza.getOWLOntologyManager().removeAxiom(pizza, named);

            item(answered.board.proposal.menuFor(line), "Accept this change").doClick();

            assertEquals(Proposal.Status.INVALID, turn.getProposals().get(0).getStatus());
            assertTrue(answered.applied.isEmpty());
            assertTrue(answered.board.proposal.bar().isVisible(), "the bar stays to say why");
            String said = words(answered.board.proposal.bar());
            assertTrue(said.contains("Nothing was applied") && said.contains("no longer fits"),
                    said);
            assertFalse(button(answered.board.proposal.bar(), "Accept all").isEnabled(),
                    "nothing is left to accept");
            button(answered.board.proposal.bar(), "Hide").doClick();
            assertFalse(answered.board.proposal.bar().isVisible());
            return null;
        });
    }

    /**
     * N11 (review): a class accepted under a folded class opens the fold, as New subclass... does,
     * rather than vanish into it.
     */
    @Test
    void whatIsKeptOpensTheFoldOverIt() throws Exception {
        onEdt(() -> {
            Answered answered = new Answered(ProposalPreviewTest.block(
                    "action: add-class\nsubject: thin base\nparent: NamedPizza"));
            answered.board.layout.collapsed.add(PIZZA);
            Turn turn = answered.ask();
            String thin = turn.getProposals().get(0).getSubjectIri().toString();

            item(answered.board.proposal.menuFor(thin), "Accept this change").doClick();

            assertTrue(answered.board.members().contains(MiniPizza.iri("ThinBase").toString()),
                    answered.board.members() + "");
            assertFalse(answered.board.layout.collapsed.contains(PIZZA), "the fold over it opens");
            return null;
        });
    }

    /**
     * Task 19's hand check: a class proposed under a folded class is drawn clear of the boxes the
     * fold hides. Kept where it was drawn, with the fold opened, it stood on one of them - the
     * barbecue sauce over pesto in the pizza example.
     */
    @Test
    void whatIsProposedUnderAFoldIsDrawnClearOfWhatTheFoldHides() throws Exception {
        onEdt(() -> {
            Answered answered = new Answered(ProposalPreviewTest.block(
                    "action: add-class\nsubject: thin base\nparent: NamedPizza"));
            // NamedPizza folded, as the view folds it: Margherita, under it, is not drawn and
            // keeps its place for when the fold opens.
            answered.board.layout.collapsed.add(NAMED);
            answered.board.hidden.add(MARGHERITA);
            Turn turn = answered.ask();
            String thin = turn.getProposals().get(0).getSubjectIri().toString();
            CanvasLayout.NodeLayout margherita = answered.board.layout.nodes.get(MARGHERITA);
            List<Rectangle> itsPlace = Collections.singletonList(
                    new Rectangle((int) margherita.x, (int) margherita.y, 160, 40));
            assertTrue(CanvasPlacement.isFree(itsPlace, answered.board.at(thin).getRectangle()),
                    "drawn where Margherita stands: " + answered.board.cells());

            item(answered.board.proposal.menuFor(thin), "Accept this change").doClick();

            assertFalse(answered.board.layout.collapsed.contains(NAMED), "the fold opens");
            answered.board.hidden.clear();
            answered.board.draw();
            String kept = MiniPizza.iri("ThinBase").toString();
            assertTrue(CanvasPlacement.isFree(
                    Collections.singletonList(answered.board.at(MARGHERITA).getRectangle()),
                    answered.board.at(kept).getRectangle()),
                    "kept on Margherita: " + answered.board.cells());
            return null;
        });
    }

    /**
     * Task 19: a class an accepted line brings onto the board stays where it was drawn, as a new
     * class does, so it is drawn clear of what the board hides as well.
     */
    @Test
    void whatALineBringsOnIsDrawnClearOfWhatTheBoardHides() throws Exception {
        onEdt(() -> {
            Answered answered = new Answered(MEAT_ON_MARGHERITA);
            Board board = answered.board;
            answered.ask();
            mxGeometry free = (mxGeometry) board.at(MEAT).clone();
            board.proposal.hide();
            // A member the board hides stands where MeatTopping was just drawn.
            String cheese = MiniPizza.iri("CheeseTopping").toString();
            board.layout.nodes.put(cheese, new CanvasLayout.NodeLayout(free.getX(), free.getY()));
            board.layout.onCanvas.add(cheese);
            board.hidden.add(cheese);
            answered.ask();

            button(board.proposal.bar(), "Accept all").doClick();

            board.hidden.clear();
            board.draw();
            assertTrue(CanvasPlacement.isFree(
                    Collections.singletonList(board.at(cheese).getRectangle()),
                    board.at(MEAT).getRectangle()), "kept on CheeseTopping: " + board.cells());
            return null;
        });
    }

    /**
     * N11 (review): a term the board already has - drawn by the preview while a fold or a layer
     * switch hides it - keeps where it stood and the size it was given when the board keeps what
     * was accepted; one the board has not placed yet takes the place it was drawn at.
     */
    @Test
    void whatIsKeptThatWasOnTheBoardKeepsItsPlaceAndSize() throws Exception {
        onEdt(() -> {
            Board board = new Board();
            CanvasLayout.NodeLayout named = board.layout.nodes.get(NAMED);
            named.w = 180;
            named.h = 70;
            board.draw();
            // Drawn elsewhere by the preview, as it draws what the board hides.
            Object cell = board.graph.getCellForId(NAMED);
            mxGeometry elsewhere = (mxGeometry) board.graph.getModel().getGeometry(cell).clone();
            elsewhere.setX(520);
            elsewhere.setY(400);
            board.graph.getModel().setGeometry(cell, elsewhere);

            assertFalse(ProposalOnTheBoard.keepWhereDrawn(board.ontology, board.graph,
                    board.layout, Collections.singletonMap(NAMED, NAMED), Collections::emptySet),
                    "the board is as it was");
            CanvasLayout.NodeLayout kept = board.layout.nodes.get(NAMED);
            assertEquals(300, kept.x, 0.5);
            assertEquals(160, kept.y, 0.5);
            assertEquals(180, kept.w, 0.5, "the size it was given by hand");
            assertEquals(70, kept.h, 0.5);

            board.layout.nodes.remove(MARGHERITA);
            assertTrue(ProposalOnTheBoard.keepWhereDrawn(board.ontology, board.graph, board.layout,
                    Collections.singletonMap(MARGHERITA, MARGHERITA), Collections::emptySet));
            CanvasLayout.NodeLayout placed = board.layout.nodes.get(MARGHERITA);
            assertNotNull(placed, "a member not placed yet takes the place it was drawn at");
            assertEquals(300, placed.x, 0.5);
            assertEquals(280, placed.y, 0.5);
            return null;
        });
    }

    /**
     * Task 19: on a board of chosen terms a class taken back with Edit &gt; Undo keeps its place,
     * for Redo, and the next new class can be given its identifier. That is another class: it stays
     * where the preview drew it, as big as its label, not where the one taken back was dragged to.
     */
    @Test
    void aNewClassGivenATakenBackIdentifierStaysWhereItWasDrawn() throws Exception {
        onEdt(() -> {
            Answered answered = new Answered(ProposalPreviewTest.block(
                    "action: add-class\nsubject: thin base\nparent: NamedPizza"));
            Board board = answered.board;
            String first = answered.ask().getProposals().get(0).getSubjectIri().toString();
            item(board.proposal.menuFor(first), "Accept this change").doClick();
            String made = MiniPizza.iri("ThinBase").toString();
            CanvasLayout.NodeLayout dragged = board.layout.nodes.get(made);
            dragged.x = 900;
            dragged.y = 900;
            dragged.w = 320;
            dragged.h = 90;
            undo(board.ontology, answered.applied.get(0));
            board.draw();
            assertNull(board.graph.getCellForId(made), "taken back: " + board.cells());

            String next = answered.ask().getProposals().get(0).getSubjectIri().toString();
            mxGeometry drawn = (mxGeometry) board.at(next).clone();
            item(board.proposal.menuFor(next), "Accept this change").doClick();

            mxGeometry kept = board.at(made);
            assertEquals(drawn.getX(), kept.getX(), 0.5, board.cells());
            assertEquals(drawn.getY(), kept.getY(), 0.5, board.cells());
            assertTrue(kept.getWidth() < 320, "the size the other was given: " + board.cells());
            return null;
        });
    }

    /**
     * Task 19: nothing an accepted answer brought is new to a board that shows everything at its
     * next drawing. A new relation was, which a UML-like board draws no box for, and a board that
     * arranges itself is laid out again for anything new: the sauces just accepted went from where
     * they were drawn, out of sight. The same for a relation that comes alone, and for an imported
     * one the accepted line is the first to use.
     */
    @Test
    void nothingAnAcceptedAnswerBroughtIsNewToTheBoard() throws Exception {
        onEdt(() -> {
            String hasPart = "http://example.org/parts#hasPart";
            String line = ProposalPreviewTest.block(
                    "action: add-axiom\naxiom: 'thin base' SubClassOf hasPart some CheeseTopping");
            assertAll(
                    () -> comesOnWithTheAnswer(THIN_BASE + HAS_CRUST, HAS_CRUST_IRI),
                    () -> comesOnWithTheAnswer(HAS_CRUST, HAS_CRUST_IRI),
                    () -> comesOnWithTheAnswer(THIN_BASE + line, hasPart));
            return null;
        });
    }

    /** The answer accepted on a board of all of an ontology that imports two relations. */
    private static void comesOnWithTheAnswer(String answer, String relation) {
        Answered answered = new Answered(answer);
        Board board = answered.board;
        OWLDataFactory factory = board.ontology.getOWLOntologyManager().getOWLDataFactory();
        IRI parts = IRI.create("http://example.org/parts");
        String other = parts + "#partOf";
        try {
            OWLOntology module = board.ontology.getOWLOntologyManager().createOntology(parts);
            for (String name : Arrays.asList(parts + "#hasPart", other)) {
                board.ontology.getOWLOntologyManager().addAxiom(module,
                        factory.getOWLDeclarationAxiom(
                                factory.getOWLObjectProperty(IRI.create(name))));
                board.broughtAlong.add(name);
            }
        } catch (org.semanticweb.owlapi.model.OWLOntologyCreationException cannot) {
            throw new AssertionError(cannot);
        }
        board.ontology.getOWLOntologyManager().applyChange(new AddImport(board.ontology,
                factory.getOWLImportsDeclaration(parts)));
        board.layout.showsEverything = true;
        assertTrue(board.gains(), "as it is opened, all of the ontology");
        assertFalse(board.members().contains(relation), "not there yet: " + board.members());
        Turn turn = answered.ask();

        for (Proposal card : turn.getProposals()) {
            answered.session.accept(card);
        }

        assertTrue(board.ontology.containsObjectPropertyInSignature(IRI.create(relation)),
                "accepted: " + turn.getProposals());
        assertTrue(board.members().contains(relation), "came on with it: " + board.members());
        assertFalse(board.layout.nodes.containsKey(relation), "no box, so no place");
        assertFalse(board.members().contains(other), "only brought along, as before");
        assertFalse(board.gains(), "nothing is new to the board at its next drawing");
    }

    /** Task 19: a board of chosen terms gets what was drawn on it, and nothing else. */
    @Test
    void aBoardOfChosenTermsGetsOnlyWhatWasDrawn() throws Exception {
        onEdt(() -> {
            Answered answered = new Answered(THIN_BASE + HAS_CRUST);
            Set<String> expected = answered.board.members();
            expected.add(MiniPizza.iri("ThinBase").toString());

            assertNull(answered.session.acceptAll(answered.ask()));

            assertTrue(answered.board.ontology.containsObjectPropertyInSignature(
                    IRI.create(HAS_CRUST_IRI)));
            assertEquals(expected, answered.board.members());
            return null;
        });
    }

    /**
     * Task 19: an answer hidden from the board draws nothing to keep; what it made comes on as the
     * board puts on anything new, in its place if the board arranges itself.
     */
    @Test
    void whatAHiddenAnswerMadeComesOnAsAnythingNewDoes() throws Exception {
        onEdt(() -> {
            Answered answered = new Answered(THIN_BASE + HAS_CRUST);
            answered.board.layout.showsEverything = true;
            assertTrue(answered.board.gains(), "as it is opened, all of the ontology");
            Set<String> before = answered.board.members();
            Turn turn = answered.ask();
            answered.board.proposal.hide();

            assertNull(answered.session.acceptAll(turn));

            assertEquals(before, answered.board.members());
            assertTrue(answered.board.gains(), "new to the board at its next drawing");
            return null;
        });
    }

    /**
     * Task 19: what was accepted is a step of the board's own history, and the board is saved,
     * only when it changed the board: a definition does not, nor a line between two of its boxes.
     */
    @Test
    void whatLeavesTheBoardAsItIsIsNoStepOfIts() throws Exception {
        onEdt(() -> {
            Answered answered = new Answered(ProposalPreviewTest.block("action: set\n"
                    + "subject: Margherita\nproperty: definition\nvalue: A pizza with cheese.")
                    + ProposalPreviewTest.block("action: add-axiom\n"
                            + "axiom: NamedPizza SubClassOf hasTopping some CheeseTopping")
                    + THIN_BASE);
            Board board = answered.board;
            board.layout.showsEverything = true;
            assertTrue(board.gains(), "as it is opened, all of the ontology");
            List<Proposal> cards = answered.ask().getProposals();

            answered.session.accept(cards.get(0));
            answered.session.accept(cards.get(1));
            assertEquals(2, answered.applied.size(), "both applied");
            assertFalse(board.kept.contains(true), "the board is as it was: " + board.kept);

            answered.session.accept(cards.get(2));
            assertTrue(board.kept.contains(true), "a new class on it: " + board.kept);
            return null;
        });
    }

    /**
     * N11 (review): a change that only adds a row to a new class - a value's type, on a UML-like
     * board - draws no line of its own; the class's box offers it beside the class's own change.
     */
    @Test
    void aRowAChangeAddsToANewClassIsOfferedOnItsBox() throws Exception {
        onEdt(() -> {
            Answered answered = new Answered(THIN_BASE + ProposalPreviewTest.block(
                    "action: add-axiom\naxiom: 'thin base' SubClassOf hasPrice some xsd:decimal"));
            OWLOntology pizza = answered.board.ontology;
            OWLDataFactory factory = pizza.getOWLOntologyManager().getOWLDataFactory();
            pizza.getOWLOntologyManager().addAxiom(pizza, factory.getOWLDeclarationAxiom(
                    factory.getOWLDataProperty(MiniPizza.iri("hasPrice"))));
            Turn turn = answered.ask();
            List<Proposal> cards = turn.getProposals();
            String thin = cards.get(0).getSubjectIri().toString();
            assertNotNull(answered.board.graph.getCellForId(thin), answered.board.cells());

            List<JMenuItem> menu = answered.board.proposal.menuFor(thin);
            assertEquals(2, menu.size(), texts(menu) + "");
            assertTrue(menu.get(0).getText().startsWith(cards.get(0).describe()), texts(menu) + "");
            assertTrue(menu.get(1).getText().startsWith(cards.get(1).describe()), texts(menu) + "");
            JMenuItem reject = item(Collections.singletonList(menu.get(1)), "Reject this change");
            assertNotNull(reject, texts(menu) + "");
            reject.doClick();

            assertEquals(Proposal.Status.REJECTED, turn.getProposals().get(1).getStatus());
            assertEquals(Proposal.Status.OFFERED, turn.getProposals().get(0).getStatus());
            return null;
        });
    }

    /**
     * N11 (review): a removal accepted takes its line away, and the class the preview brought on
     * for that line goes with it: nothing on the board joins it any more.
     */
    @Test
    void acceptingARemovalKeepsNothingAtTheEndOfItsStruckLine() throws Exception {
        onEdt(() -> {
            OWLOntology mini = MiniPizza.load();
            OWLDataFactory factory = mini.getOWLOntologyManager().getOWLDataFactory();
            String cheese = MiniPizza.iri("CheeseTopping").toString();
            OWLAxiom some = factory.getOWLSubClassOfAxiom(
                    factory.getOWLClass(IRI.create(MARGHERITA)),
                    factory.getOWLObjectSomeValuesFrom(
                            factory.getOWLObjectProperty(MiniPizza.iri("hasTopping")),
                            factory.getOWLClass(IRI.create(cheese))));
            Answered answered = new Answered(ProposalPreviewTest.block(
                    "action: remove-axiom\naxiom: " + AssistantRendering.render(mini, some)));
            Turn turn = answered.ask();
            Object struck = answered.board.lineBetween(MARGHERITA, cheese);
            assertNotNull(struck, "brought on for the struck line: " + answered.board.cells());

            item(answered.board.proposal.menuFor(answered.board.graph.getIdForCell(struck)),
                    "Accept this change").doClick();

            assertEquals(Proposal.Status.ACCEPTED, turn.getProposals().get(0).getStatus());
            assertFalse(answered.board.members().contains(cheese),
                    answered.board.members() + "");
            return null;
        });
    }
}

package de.fizkarlsruhe.ise.ontoboard.canvas;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mxgraph.model.mxGeometry;
import com.mxgraph.util.mxRectangle;
import de.fizkarlsruhe.ise.ontoboard.layout.CanvasLayout;
import de.fizkarlsruhe.ise.ontoboard.layout.EdgeRouter;
import de.fizkarlsruhe.ise.ontoboard.model.OntologyProjection;
import de.fizkarlsruhe.ise.ontoboard.model.UmlBoard;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Board settings' preview draws the open board (1.157.0, H6): the terms selected, or the boxes in
 * view, at most 40, on a copy - so every setting shows as it would on the board, the arrangement
 * included. It drew a fixed sample of five boxes.
 */
class BoardPreviewTest {

    /** The pizzeria arranged by the Outline, as a new board opens it. */
    static StudyBoards.Board pizzeria() throws Exception {
        StudyBoards.Board board = StudyBoards.pizzeria();
        StudyBoards.arrange(board, CanvasLayouts.Algorithm.SECTIONS);
        board.graph.getView().validate();
        return board;
    }

    /** How the board draws these terms in a look: as boxes, or UML-like, as the view does. */
    static BoardPreview.Drawn drawnFrom(final StudyBoards.Board board) {
        return (look, members) -> "boxes".equals(look.get(BoardLook.PROPERTIES))
                ? OntologyProjection.project(board.ontology, members, false)
                : UmlBoard.draw(board.ontology, members, false, false);
    }

    /** A preview of the pizzeria's boxes in view: the whole board, so 40 of them. */
    static BoardPreview pizzeriaPreview() throws Exception {
        StudyBoards.Board board = pizzeria();
        return BoardPreview.of(board.graph, Collections.<String>emptySet(),
                new mxRectangle(0, 0, 100000, 100000), drawnFrom(board));
    }

    /** Everything a drawing is: each cell's id, style and box, and each line's points. */
    static String drawing(SchemaGraph graph) {
        StringBuilder text = new StringBuilder();
        graph.getView().validate();
        for (Object cell : graph.getChildCells(graph.getDefaultParent())) {
            mxGeometry at = graph.getModel().getGeometry(cell);
            text.append(graph.getIdForCell(cell)).append(' ').append(graph.getModel().getStyle(cell))
                    .append(' ').append(at == null ? "" : at.getX() + "," + at.getY() + ","
                            + at.getWidth() + "," + at.getHeight());
            if (graph.getView().getState(cell) != null
                    && graph.getView().getState(cell).getAbsolutePoints() != null) {
                text.append(' ').append(graph.getView().getState(cell).getAbsolutePoints());
            }
            text.append('\n');
        }
        for (String[] line : BoardLook.LINES) {
            text.append(graph.getStylesheet().getStyles().get(line[0])).append('\n');
        }
        return text.toString();
    }

    @Test
    void withTermsSelectedThePreviewDrawsThem() throws Exception {
        StudyBoards.Board board = pizzeria();
        Set<String> chosen = new LinkedHashSet<String>();
        for (String id : CanvasLayouts.boxesOf(board.graph).keySet()) {
            if (id.startsWith("http") && chosen.size() < 3) {
                chosen.add(id);
            }
        }
        assertEquals(3, chosen.size());

        BoardPreview preview = BoardPreview.of(board.graph, chosen,
                new mxRectangle(0, 0, 10, 10), drawnFrom(board));

        assertEquals(chosen, preview.members());
    }

    @Test
    void withNothingSelectedItDrawsTheBoxesInView() throws Exception {
        StudyBoards.Board board = pizzeria();
        mxRectangle corner = new mxRectangle(0, 0, 700, 500);

        BoardPreview preview = BoardPreview.of(board.graph, Collections.<String>emptySet(), corner,
                drawnFrom(board));

        assertTrue(!preview.members().isEmpty());
        for (String id : preview.members()) {
            double[] box = CanvasLayouts.boxesOf(board.graph).get(id);
            assertTrue(box[0] < 700 && box[1] < 500, id + " is not in view: "
                    + Arrays.toString(box));
        }
    }

    @Test
    void aLargeBoardsPreviewDrawsFortyBoxesAtMost() throws Exception {
        BoardPreview preview = pizzeriaPreview();

        assertEquals(BoardPreview.MOST, preview.members().size());
    }

    @Test
    void anEmptyBoardHasNoPreview() {
        assertNull(BoardPreview.of(new SchemaGraph(), Collections.<String>emptySet(),
                new mxRectangle(0, 0, 1000, 1000), (look, members) -> null));
    }

    /**
     * Drawn, arranged and routed within its deadline: the dialog answers as a setting changes.
     *
     * <p>Given, not timed (1.160.0, T1): the preview hands the router one deadline,
     * {@link BoardPreview#DEADLINE} after it starts drawing, on the router's clock read on the
     * thread that draws. That the router stops at the deadline it is given is the router's own
     * tests' to show.
     */
    @Test
    void thePreviewRoutesWithinItsDeadline() throws Exception {
        BoardPreview preview = pizzeriaPreview();
        Routing drawn = new Routing();
        preview.drawIn(drawn, BoardLook.defaults());
        drawn.calls.clear();

        long[] began = new long[1];
        assertTimeoutPreemptively(Duration.ofSeconds(30), () -> {
            began[0] = EdgeRouter.now();
            preview.drawIn(drawn, BoardLook.defaults().with(BoardLook.SPACING, "roomy"));
        }, "drawing the preview hung");

        assertFalse(drawn.calls.isEmpty(), "the preview was not routed");
        long asked = drawn.calls.get(0)[0];
        assertTrue(drawn.calls.get(0)[1] >= began[0] + BoardPreview.DEADLINE,
                "the router was given less than the preview's deadline");
        for (long[] call : drawn.calls) {
            assertTrue(call[1] <= asked + BoardPreview.DEADLINE, "the router was given "
                    + (call[1] - asked) / 1000000 + " ms, not " + BoardPreview.DEADLINE / 1000000);
        }
        assertTrue(drawn.getChildVertices(drawn.getDefaultParent()).length >= BoardPreview.MOST);
    }

    /** A board that records each deadline it is routed by, with the moment it was asked. */
    private static final class Routing extends SchemaGraph {
        final List<long[]> calls = new ArrayList<long[]>();

        @Override
        public void routeEdges(long deadline) {
            calls.add(new long[] {EdgeRouter.now(), deadline});
            super.routeEdges(deadline);
        }
    }

    @Test
    void theOpenBoardIsNotChangedByThePreview() throws Exception {
        StudyBoards.Board board = pizzeria();
        Map<String, double[]> before = CanvasLayouts.boxesOf(board.graph);
        int nodes = board.layout.nodes.size();
        BoardPreview preview = BoardPreview.of(board.graph, Collections.<String>emptySet(),
                new mxRectangle(0, 0, 100000, 100000), drawnFrom(board));

        preview.drawIn(new SchemaGraph(), BoardLook.defaults().with(BoardLook.ARRANGEMENT,
                "CIRCLE"));

        Map<String, double[]> after = CanvasLayouts.boxesOf(board.graph);
        assertEquals(before.keySet(), after.keySet());
        for (String id : before.keySet()) {
            assertTrue(Arrays.equals(before.get(id), after.get(id)), id);
        }
        assertEquals(nodes, board.layout.nodes.size());
    }

    /**
     * Rows or boxes draws the preview's terms again, as the board would: a class with a data
     * property is drawn with its row, or without it as a box among boxes.
     */
    @Test
    void rowsOrBoxesRedrawsThePreview() throws Exception {
        org.semanticweb.owlapi.model.OWLOntologyManager manager =
                org.semanticweb.owlapi.apibinding.OWLManager.createOWLOntologyManager();
        org.semanticweb.owlapi.model.OWLDataFactory factory = manager.getOWLDataFactory();
        final org.semanticweb.owlapi.model.OWLOntology ontology = manager.createOntology(
                org.semanticweb.owlapi.model.IRI.create("http://example.org/preview"));
        org.semanticweb.owlapi.model.OWLClass pizza = factory.getOWLClass(
                org.semanticweb.owlapi.model.IRI.create("http://example.org/preview#Pizza"));
        org.semanticweb.owlapi.model.OWLDataProperty name = factory.getOWLDataProperty(
                org.semanticweb.owlapi.model.IRI.create("http://example.org/preview#name"));
        manager.addAxiom(ontology, factory.getOWLDeclarationAxiom(pizza));
        manager.addAxiom(ontology, factory.getOWLDataPropertyDomainAxiom(name, pizza));
        manager.addAxiom(ontology, factory.getOWLDataPropertyRangeAxiom(name,
                factory.getOWLDatatype(org.semanticweb.owlapi.vocab.OWL2Datatype.XSD_STRING.getIRI())));
        Set<String> members = new LinkedHashSet<String>(Arrays.asList(
                "http://example.org/preview#Pizza"));
        SchemaGraph board = new SchemaGraph();
        board.render(UmlBoard.draw(ontology, members, false, false), new CanvasLayout());
        BoardPreview preview = BoardPreview.of(board, Collections.<String>emptySet(),
                new mxRectangle(0, 0, 10000, 10000), (look, terms) -> "boxes".equals(
                        look.get(BoardLook.PROPERTIES))
                        ? OntologyProjection.project(ontology, terms, false)
                        : UmlBoard.draw(ontology, terms, false, false));
        SchemaGraph rows = new SchemaGraph();
        SchemaGraph boxes = new SchemaGraph();

        preview.drawIn(rows, BoardLook.defaults());
        preview.drawIn(boxes, BoardLook.defaults().with(BoardLook.PROPERTIES, "boxes"));

        assertTrue(!drawing(rows).equals(drawing(boxes)), "drawn the same either way:\n"
                + drawing(rows));
    }
}

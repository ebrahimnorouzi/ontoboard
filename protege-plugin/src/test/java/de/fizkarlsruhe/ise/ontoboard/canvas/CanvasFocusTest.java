package de.fizkarlsruhe.ise.ontoboard.canvas;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mxgraph.util.mxConstants;
import com.mxgraph.util.mxUtils;
import de.fizkarlsruhe.ise.ontoboard.layout.CanvasLayout;
import de.fizkarlsruhe.ise.ontoboard.model.CanvasEdge;
import de.fizkarlsruhe.ise.ontoboard.model.CanvasNode;
import de.fizkarlsruhe.ise.ontoboard.model.NodeKind;
import de.fizkarlsruhe.ise.ontoboard.model.Projection;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * What the board brings forward and what it holds back.
 *
 * <p>On two published ontologies with every term shown, 528 and 1,139 edges: drawn alike, the
 * relations were a mesh across the whole board and the hierarchy could not be read under it.
 */
class CanvasFocusTest {

    private static final String NS = "http://example.org/o#";

    private static int strength(SchemaGraph graph, String id) {
        return mxUtils.getInt(graph.getCellStyle(graph.getCellForId(id)),
                mxConstants.STYLE_OPACITY, 100);
    }

    @Test
    void focusingATermFadesWhatItIsNotConnectedTo() {
        SchemaGraph graph = new SchemaGraph();
        graph.render(new Projection(
                java.util.Arrays.asList(new CanvasNode(NS + "A", NodeKind.CLASS, "A"),
                        new CanvasNode(NS + "B", NodeKind.CLASS, "B"),
                        new CanvasNode(NS + "C", NodeKind.CLASS, "C")),
                Collections.singletonList(new CanvasEdge("sub|a|b", NS + "A", NS + "B", "",
                        CanvasEdge.Kind.SUBCLASS))), new CanvasLayout());

        graph.setFocus(Collections.singletonList(NS + "A"));
        assertEquals(100, strength(graph, NS + "A"));
        assertEquals(100, strength(graph, NS + "B"), "connected to it");
        assertEquals(SchemaGraph.FADED, strength(graph, NS + "C"));

        graph.setFocus(Collections.<String>emptyList());
        assertEquals(100, strength(graph, NS + "C"), "and nothing is faded without a focus");
    }

    /** A class with more subclasses than a board may have lines and not be dense, and these. */
    private static SchemaGraph denseBoard(CanvasEdge... more) {
        List<CanvasNode> nodes = new ArrayList<CanvasNode>();
        List<CanvasEdge> edges = new ArrayList<CanvasEdge>();
        nodes.add(new CanvasNode(NS + "Root", NodeKind.CLASS, "Root"));
        for (int i = 0; i <= SchemaGraph.DENSE; i++) {
            nodes.add(new CanvasNode(NS + "C" + i, NodeKind.CLASS, "C" + i));
            edges.add(new CanvasEdge("sub|" + i, NS + "C" + i, NS + "Root", "",
                    CanvasEdge.Kind.SUBCLASS));
        }
        Collections.addAll(edges, more);
        SchemaGraph graph = new SchemaGraph();
        graph.render(new Projection(nodes, edges), new CanvasLayout());
        assertTrue(graph.isDense());
        return graph;
    }

    @Test
    void onADenseBoardDisjointnessWaitsForFocusAndRelationsAreQuiet() {
        SchemaGraph graph = denseBoard(
                new CanvasEdge("disj|1", NS + "C1", NS + "C2", "", CanvasEdge.Kind.DISJOINT),
                new CanvasEdge("rest|1", NS + "C3", NS + "C4", "r",
                        CanvasEdge.Kind.OBJECT_PROPERTY));

        assertFalse(graph.isCellVisible(graph.getCellForId("disj|1")));
        assertEquals(SchemaGraph.QUIET, strength(graph, "rest|1"));

        graph.setFocus(Collections.singletonList(NS + "C1"));
        assertTrue(graph.isCellVisible(graph.getCellForId("disj|1")), "shown for its class");
        graph.setFocus(Collections.singletonList(NS + "C3"));
        assertEquals(100, strength(graph, "rest|1"), "full strength for its class");
    }

    /**
     * N10 (1.158.0): a disjointness the assistant proposes, or takes away, is what the preview is
     * there to show; it waited for one of its classes to be selected, as the board's own do, and
     * the bar counted a line nobody could see (review).
     */
    @Test
    void aLineTheAssistantProposesOrTakesAwayDoesNotWaitForASelection() {
        SchemaGraph graph = new SchemaGraph();
        graph.render(new Projection(
                java.util.Arrays.asList(new CanvasNode(NS + "A", NodeKind.CLASS, "A"),
                        new CanvasNode(NS + "B", NodeKind.CLASS, "B"),
                        new CanvasNode(NS + "C", NodeKind.CLASS, "C")),
                java.util.Arrays.asList(
                        new CanvasEdge("disj|own", NS + "A", NS + "C", "", CanvasEdge.Kind.DISJOINT),
                        new CanvasEdge("disj|new", NS + "A", NS + "B", "", CanvasEdge.Kind.DISJOINT)
                                .asProposed(),
                        new CanvasEdge("disj|gone", NS + "B", NS + "C", "",
                                CanvasEdge.Kind.DISJOINT).asRemoved())), new CanvasLayout());

        assertFalse(graph.isCellVisible(graph.getCellForId("disj|own")), "the board's own waits");
        assertTrue(graph.isCellVisible(graph.getCellForId("disj|new")), "proposed: drawn");
        assertTrue(graph.isCellVisible(graph.getCellForId("disj|gone")), "taken away: drawn, struck");
    }

    /**
     * Task 19 (1.158.0): an answer that came while some other box was selected was drawn faded with
     * the rest of the board, under a bar that counted what it proposes. A selection fades what is
     * not about it; what the assistant adds or takes away is there to be looked at.
     */
    @Test
    void aSelectionFadesNothingOfTheAssistantsPreview() {
        SchemaGraph graph = new SchemaGraph();
        graph.render(new Projection(
                java.util.Arrays.asList(new CanvasNode(NS + "Other", NodeKind.CLASS, "Other"),
                        new CanvasNode(NS + "A", NodeKind.CLASS, "A"),
                        new CanvasNode(NS + "B", NodeKind.CLASS, "B"),
                        new CanvasNode(NS + "New", NodeKind.CLASS, "New").asProposed()),
                java.util.Arrays.asList(
                        new CanvasEdge("sub|own", NS + "A", NS + "B", "", CanvasEdge.Kind.SUBCLASS),
                        new CanvasEdge("sub|new", NS + "New", NS + "A", "",
                                CanvasEdge.Kind.SUBCLASS).asProposed(),
                        new CanvasEdge("rest|gone", NS + "B", NS + "A", "r",
                                CanvasEdge.Kind.OBJECT_PROPERTY).asRemoved())), new CanvasLayout());

        graph.setFocus(Collections.singletonList(NS + "Other"));

        assertEquals(java.util.Arrays.asList(SchemaGraph.FADED, SchemaGraph.FADED),
                java.util.Arrays.asList(strength(graph, NS + "A"), strength(graph, "sub|own")),
                "the board's own box and line");
        assertEquals(java.util.Arrays.asList(100, 100, 100),
                java.util.Arrays.asList(strength(graph, NS + "New"), strength(graph, "sub|new"),
                        strength(graph, "rest|gone")),
                "the box and the line proposed, and the line taken away");
    }

    /**
     * Task 19 (1.158.0): the board draws a line out of a frame quietly, and a new class stands
     * outside its parent's. On the pizza example the line that said where a new branch goes, sauce
     * topping under pizza topping, was drawn at 30%.
     */
    @Test
    void aProposedLineOutOfAFrameIsDrawnInFull() {
        CanvasLayout layout = new CanvasLayout();
        CanvasLayout.FrameLayout frame = new CanvasLayout.FrameLayout();
        frame.id = SchemaGraph.FRAME_ID_PREFIX + "toppings";
        frame.label = "toppings";
        frame.x = 60;
        frame.y = 60;
        frame.w = 400;
        frame.h = 200;
        layout.frames.add(frame);
        layout.nodes.put(NS + "Topping", new CanvasLayout.NodeLayout(100, 120));
        layout.nodes.put(NS + "Own", new CanvasLayout.NodeLayout(100, 400));
        layout.nodes.put(NS + "New", new CanvasLayout.NodeLayout(400, 400));
        SchemaGraph graph = new SchemaGraph();
        graph.render(new Projection(
                java.util.Arrays.asList(new CanvasNode(NS + "Topping", NodeKind.CLASS, "Topping"),
                        new CanvasNode(NS + "Own", NodeKind.CLASS, "Own"),
                        new CanvasNode(NS + "New", NodeKind.CLASS, "New").asProposed()),
                java.util.Arrays.asList(
                        new CanvasEdge("sub|own", NS + "Own", NS + "Topping", "",
                                CanvasEdge.Kind.SUBCLASS),
                        new CanvasEdge("sub|new", NS + "New", NS + "Topping", "",
                                CanvasEdge.Kind.SUBCLASS).asProposed())), layout);
        graph.routeEdges();

        assertEquals(SchemaGraph.QUIET, strength(graph, "sub|own"), "the board's own");
        assertEquals(100, strength(graph, "sub|new"), "the one proposed");
    }

    /** Task 19 (1.158.0): nor is a proposed relation one more of a dense board's quiet ones. */
    @Test
    void onADenseBoardAProposedRelationIsDrawnInFull() {
        SchemaGraph graph = denseBoard(
                new CanvasEdge("rest|own", NS + "C1", NS + "C2", "r",
                        CanvasEdge.Kind.OBJECT_PROPERTY),
                new CanvasEdge("rest|new", NS + "C3", NS + "C4", "r",
                        CanvasEdge.Kind.OBJECT_PROPERTY).asProposed());

        assertEquals(SchemaGraph.QUIET, strength(graph, "rest|own"), "the board's own");
        assertEquals(100, strength(graph, "rest|new"), "the one proposed");
    }

    /** "classification:Conce" over "pt" - a 160px box for every label - is not a label. */
    @Test
    void aBoxIsWideEnoughForItsLongestLine() {
        SchemaGraph graph = new SchemaGraph();
        double[] size = graph.fittedSize("classification:Concept", SchemaStyles.CLASS);
        java.awt.FontMetrics metrics = mxUtils.getFontMetrics(mxUtils.getFont(
                graph.getStylesheet().getCellStyle(SchemaStyles.CLASS,
                        graph.getStylesheet().getDefaultVertexStyle())));

        assertTrue(size[0] > metrics.stringWidth("classification:Concept"), size[0] + "");
        assertEquals(160, graph.fittedSize("Pizza", SchemaStyles.CLASS)[0], 0.001,
                "and no wider than before for a short one");
    }

    @Test
    void takingATermOffABoardThatShowsEverythingHidesItUntilItIsPutBack() {
        CanvasLayout layout = new CanvasLayout();
        layout.showsEverything = Boolean.TRUE;
        CanvasMembership membership = new CanvasMembership(layout);
        membership.add(NS + "A");

        membership.remove(NS + "A");
        assertEquals(Collections.singletonList(NS + "A"), layout.hidden);

        membership.add(NS + "A");
        assertTrue(layout.hidden.isEmpty());
    }
}

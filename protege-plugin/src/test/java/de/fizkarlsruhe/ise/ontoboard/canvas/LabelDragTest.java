package de.fizkarlsruhe.ise.ontoboard.canvas;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mxgraph.util.mxPoint;
import com.mxgraph.util.mxRectangle;
import de.fizkarlsruhe.ise.ontoboard.layout.CanvasLayout;
import de.fizkarlsruhe.ise.ontoboard.layout.LabelPlaces;
import de.fizkarlsruhe.ise.ontoboard.model.CanvasEdge;
import de.fizkarlsruhe.ise.ontoboard.model.CanvasNode;
import de.fizkarlsruhe.ise.ontoboard.model.NodeKind;
import de.fizkarlsruhe.ise.ontoboard.model.Projection;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * A line's label can be dragged, and the board keeps where it was put (1.157.0, H6): asked for by
 * the maintainer, whose loop on continuant had a label that could not be moved to give it room.
 * The place holds until a box the line hangs from moves.
 */
class LabelDragTest {

    private static final String E = "http://example.org/drag#";

    /** A board: what it was drawn from, and how. */
    private static final class Board {
        final SchemaGraph graph = new SchemaGraph();
        final CanvasLayout layout = new CanvasLayout();
        Projection projection;

        void draw() {
            graph.render(projection, layout);
            graph.routeEdges();
            graph.getView().validate();
        }

        Object line(String id) {
            return graph.getCellForId(id);
        }
    }

    /** a to b over c to d, each line labelled: two lines one above the other. */
    private static Board twoLines() {
        Board board = new Board();
        double[][] at = {{40, 40}, {440, 40}, {40, 240}, {440, 240}};
        String[] names = {"a", "b", "c", "d"};
        List<CanvasNode> nodes = new ArrayList<CanvasNode>();
        for (int i = 0; i < names.length; i++) {
            nodes.add(new CanvasNode(E + names[i], NodeKind.CLASS, names[i]));
            board.layout.nodes.put(E + names[i], new CanvasLayout.NodeLayout(at[i][0], at[i][1]));
        }
        board.projection = new Projection(nodes, Arrays.asList(
                new CanvasEdge("rel|1", E + "a", E + "b", "\u2203 one", CanvasEdge.Kind.OBJECT_PROPERTY),
                new CanvasEdge("rel|2", E + "c", E + "d", "\u2203 two", CanvasEdge.Kind.OBJECT_PROPERTY)));
        board.draw();
        return board;
    }

    /** The centre of a line's label as drawn, on the board. */
    private static double[] centreOf(SchemaGraph graph, Object line) {
        mxRectangle chip = graph.getView().getState(line).getLabelBounds();
        double scale = graph.getView().getScale();
        mxPoint translate = graph.getView().getTranslate();
        return new double[] {chip.getCenterX() / scale - translate.getX(),
            chip.getCenterY() / scale - translate.getY()};
    }

    private static double[] chipOf(SchemaGraph graph, Object line) {
        mxRectangle chip = graph.getView().getState(line).getLabelBounds();
        return new double[] {chip.getX(), chip.getY(), chip.getWidth(), chip.getHeight()};
    }

    @Test
    void aLabelCanBeDragged() {
        Board board = twoLines();

        assertTrue(board.graph.isLabelMovable(board.line("rel|1")));
        assertFalse(board.graph.isLabelMovable(board.graph.getCellForId(E + "a")));
    }

    @Test
    void aDraggedLabelStaysWhereItWasPut() {
        Board board = twoLines();
        LabelPlaces.keep(board.layout, "rel|1", 240, 140, board.graph.endsOf(board.line("rel|1")));

        board.draw();

        double[] centre = centreOf(board.graph, board.line("rel|1"));
        assertEquals(240, centre[0], 1.0, Arrays.toString(centre));
        assertEquals(140, centre[1], 1.0, Arrays.toString(centre));
    }

    /** A label dropped on the board is handed on where it was dropped, in the board's coordinates. */
    @Test
    void aDroppedLabelIsHandedOnWhereItWasDropped() {
        Board board = twoLines();
        board.graph.getView().scaleAndTranslate(2, 10, 20);
        CollaborativeGraphComponent component = new CollaborativeGraphComponent(board.graph);
        final List<Object> got = new ArrayList<Object>();
        component.whenALabelIsDropped((line, x, y) -> got.addAll(Arrays.asList(line, x, y)));

        component.dropLabel(board.line("rel|1"), 500, 300);

        assertEquals(Arrays.<Object>asList("rel|1", 240.0, 130.0), got);
    }

    @Test
    void anArrangementDropsTheKeptPlaces() {
        Board board = twoLines();
        LabelPlaces.keep(board.layout, "rel|1", 240, 140, board.graph.endsOf(board.line("rel|1")));
        board.draw();

        CanvasLayouts.apply(board.graph, CanvasLayouts.Algorithm.CIRCLE, BoardLook.defaults());
        board.graph.getView().validate();

        double[] centre = centreOf(board.graph, board.line("rel|1"));
        assertTrue(Math.abs(centre[0] - 240) > 1 || Math.abs(centre[1] - 140) > 1,
                "kept where its boxes no longer are: " + Arrays.toString(centre));
        assertEquals(1, LabelPlaces.dropMoved(board.layout, board.graph.lineEnds()));
        assertTrue(board.layout.labels.isEmpty());
    }

    @Test
    void otherLabelsKeepClearOfAKeptOne() {
        Board board = twoLines();
        double[] onTheOther = centreOf(board.graph, board.line("rel|2"));
        LabelPlaces.keep(board.layout, "rel|1", onTheOther[0], onTheOther[1],
                board.graph.endsOf(board.line("rel|1")));

        board.draw();

        double[] kept = chipOf(board.graph, board.line("rel|1"));
        double[] other = chipOf(board.graph, board.line("rel|2"));
        assertFalse(BoardMeasures.overlaps(kept, other), Arrays.toString(kept) + " / "
                + Arrays.toString(other));
    }

    /** A board too busy to route keeps a dragged label just the same. */
    @Test
    void aDenseBoardKeepsADraggedLabel() {
        Board board = new Board();
        List<CanvasNode> nodes = new ArrayList<CanvasNode>();
        for (int i = 0; i < 40; i++) {
            nodes.add(new CanvasNode(E + "c" + i, NodeKind.CLASS, "class " + i));
            board.layout.nodes.put(E + "c" + i, new CanvasLayout.NodeLayout(60 + (i % 8) * 220,
                    60 + (i / 8) * 140));
        }
        List<CanvasEdge> edges = new ArrayList<CanvasEdge>();
        for (int i = 0; i < 160; i++) {
            int to = (i * 7 + 1) % 40 == i % 40 ? (i * 7 + 2) % 40 : (i * 7 + 1) % 40;
            edges.add(new CanvasEdge("rel|" + i, E + "c" + (i % 40), E + "c" + to, "\u2203 r" + i,
                    CanvasEdge.Kind.OBJECT_PROPERTY));
        }
        board.projection = new Projection(nodes, edges);
        board.draw();
        assertTrue(board.graph.isDense());
        LabelPlaces.keep(board.layout, "rel|0", 900, 900, board.graph.endsOf(board.line("rel|0")));

        board.draw();

        double[] centre = centreOf(board.graph, board.line("rel|0"));
        assertEquals(900, centre[0], 1.0, Arrays.toString(centre));
        assertEquals(900, centre[1], 1.0, Arrays.toString(centre));
    }

    /**
     * A loop's label dragged with the mouse is handed on where it was dropped (1.157.0, H6), through
     * JGraphX's own handler. Found in Protégé on the maintainer's case, "\u2200 continuant part of"
     * on continuant: JGraphX gives a loop its elbow handler, which the board had not taken over, so
     * the drop went into the line's geometry and the board drew the label back where it had been.
     */
    @Test
    void aLoopsLabelDraggedWithTheMouseIsHandedOn() {
        Board board = new Board();
        board.layout.nodes.put(E + "continuant", new CanvasLayout.NodeLayout(200, 200));
        board.projection = new Projection(Arrays.asList(
                new CanvasNode(E + "continuant", NodeKind.CLASS, "continuant")),
                Arrays.asList(new CanvasEdge("loop|1", E + "continuant", E + "continuant",
                        "\u2200 continuant part of", CanvasEdge.Kind.OBJECT_PROPERTY)));
        board.draw();
        assertDraggedAndHandedOn(board, "loop|1");
    }

    /** A line's label dragged with the mouse is handed on too: the plain handler's case. */
    @Test
    void aLinesLabelDraggedWithTheMouseIsHandedOn() {
        assertDraggedAndHandedOn(twoLines(), "rel|1");
    }

    /**
     * Selects the line, presses on its label, drags it 80 px right and 60 down and lets go, as a
     * person does: handed on there, give or take the board's 20 px snap.
     */
    private static void assertDraggedAndHandedOn(Board board, String id) {
        CollaborativeGraphComponent component = new CollaborativeGraphComponent(board.graph);
        component.setSize(1000, 800);
        component.doLayout();
        final List<Object> got = new ArrayList<Object>();
        component.whenALabelIsDropped((line, x, y) -> got.addAll(Arrays.asList(line, x, y)));
        Object line = board.line(id);
        board.graph.setSelectionCell(line);
        component.getSelectionCellsHandler().refresh();
        mxRectangle chip = board.graph.getView().getState(line).getLabelBounds();
        int x = (int) Math.round(chip.getCenterX());
        int y = (int) Math.round(chip.getCenterY());
        java.awt.Component control = component.getGraphControl();
        long now = System.currentTimeMillis();
        int down = java.awt.event.InputEvent.BUTTON1_DOWN_MASK;
        control.dispatchEvent(new java.awt.event.MouseEvent(control,
                java.awt.event.MouseEvent.MOUSE_PRESSED, now, down, x, y, 1, false, 1));
        control.dispatchEvent(new java.awt.event.MouseEvent(control,
                java.awt.event.MouseEvent.MOUSE_DRAGGED, now + 10, down, x + 40, y + 30, 1, false, 1));
        control.dispatchEvent(new java.awt.event.MouseEvent(control,
                java.awt.event.MouseEvent.MOUSE_DRAGGED, now + 20, down, x + 80, y + 60, 1, false, 1));
        control.dispatchEvent(new java.awt.event.MouseEvent(control,
                java.awt.event.MouseEvent.MOUSE_RELEASED, now + 30, 0, x + 80, y + 60, 1, false, 1));

        assertEquals(3, got.size(), "the drop was not handed on: " + got);
        assertEquals(id, got.get(0));
        assertEquals(x + 80, (Double) got.get(1), 10.0, got.toString());
        assertEquals(y + 60, (Double) got.get(2), 10.0, got.toString());
    }
}

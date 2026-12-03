package de.fizkarlsruhe.ise.ontoboard.canvas;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mxgraph.util.mxConstants;
import com.mxgraph.util.mxPoint;
import com.mxgraph.util.mxRectangle;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Line labels' size, and room for labels (1.157.0, H6): the maintainer found the properties'
 * labels small and lying on boxes and lines, and asked for settings for their size and the room
 * they get. Measured on the pizzeria, arranged by the Outline.
 */
class LabelSizeAndRoomTest {

    /** The pizzeria in this look, arranged by the Outline as Arrange does, and routed. */
    private static SchemaGraph pizzeria(BoardLook look) throws Exception {
        StudyBoards.Board board = StudyBoards.pizzeria();
        board.graph.useLook(look);
        CanvasLayouts.applySections(board.graph, null, true, look);
        board.graph.getView().validate();
        return board.graph;
    }

    @Test
    void theLabelSizesAreElevenTwelveAndFourteen() {
        for (String[] size : new String[][] {{"small", "11"}, {"normal", "12"}, {"large", "14"}}) {
            SchemaGraph graph = new SchemaGraph();
            graph.useLook(BoardLook.defaults().with(BoardLook.LABEL_SIZE, size[0]));
            for (String[] line : BoardLook.LINES) {
                assertEquals(Integer.valueOf(size[1]), graph.getStylesheet().getStyles().get(line[0])
                        .get(mxConstants.STYLE_FONTSIZE), size[0] + " " + line[0]);
            }
        }
    }

    /** The Outline in the default look places every box where it always did. */
    @Test
    void normalIsTheOutlineAsBefore() throws Exception {
        StudyBoards.Board before = StudyBoards.pizzeria();
        CanvasLayouts.applySections(before.graph);
        SchemaGraph now = pizzeria(BoardLook.defaults());

        Map<String, double[]> was = CanvasLayouts.boxesOf(before.graph);
        Map<String, double[]> is = CanvasLayouts.boxesOf(now);
        for (Map.Entry<String, double[]> box : was.entrySet()) {
            assertTrue(java.util.Arrays.equals(box.getValue(), is.get(box.getKey())), box.getKey()
                    + " " + java.util.Arrays.toString(box.getValue()) + " now "
                    + java.util.Arrays.toString(is.get(box.getKey())));
        }
    }

    /**
     * Large labels are routed at their size: drawn taller than normal ones, each on its own line,
     * none on another - the router measures them in the font they are drawn in.
     */
    @Test
    void largeLabelsAreRoutedAtTheirSize() throws Exception {
        SchemaGraph normal = pizzeria(BoardLook.defaults());
        SchemaGraph large = pizzeria(BoardLook.defaults().with(BoardLook.LABEL_SIZE, "large"));

        assertTrue(tallest(large) > tallest(normal), tallest(large) + " / " + tallest(normal));
        BoardMeasures measured = new BoardMeasures("the pizzeria, large labels", large);
        assertEquals(new ArrayList<String>(), measured.offTheirLine);
        assertEquals(new ArrayList<String>(), measured.onLabels);
    }

    /** Compact draws the Outline in, and keeps every label off every other. */
    @Test
    void compactOutlineKeepsLabelsOffEachOther() throws Exception {
        SchemaGraph compact = pizzeria(BoardLook.defaults().with(BoardLook.SPACING, "compact"));
        BoardMeasures measured = new BoardMeasures("the pizzeria, compact", compact);

        assertEquals(new ArrayList<String>(), measured.offTheirLine);
        assertEquals(new ArrayList<String>(), measured.onLabels);
        assertTrue(CanvasLayouts.boxesOf(compact).size() > 0);
    }

    /** Roomy keeps every other line 6 px from each label, where normal keeps 2. */
    @Test
    void roomyGivesEachLabelSixPixelsOfAir() throws Exception {
        SchemaGraph roomy = pizzeria(BoardLook.defaults().with(BoardLook.SPACING, "roomy"));

        List<String> close = closerThan(roomy, 6);
        assertEquals(new ArrayList<String>(), close);
    }

    /** The tallest label's chip as drawn. */
    private static double tallest(SchemaGraph graph) {
        double tallest = 0;
        for (Object edge : graph.getChildEdges(graph.getDefaultParent())) {
            mxRectangle chip = graph.getView().getState(edge) == null ? null
                    : graph.getView().getState(edge).getLabelBounds();
            String text = graph.getLabel(edge);
            if (chip != null && text != null && !text.trim().isEmpty()) {
                tallest = Math.max(tallest, chip.getHeight());
            }
        }
        return tallest;
    }

    /** Each label with another line closer to its chip than {@code air}, and how close. */
    private static List<String> closerThan(SchemaGraph graph, double air) {
        List<String> close = new ArrayList<String>();
        Map<Object, double[][]> lines = new LinkedHashMap<Object, double[][]>();
        for (Object edge : graph.getChildEdges(graph.getDefaultParent())) {
            if (graph.getView().getState(edge) != null
                    && graph.getView().getState(edge).getAbsolutePoints() != null) {
                List<mxPoint> points = graph.getView().getState(edge).getAbsolutePoints();
                double[][] line = new double[points.size()][];
                for (int i = 0; i < line.length; i++) {
                    line[i] = new double[] {points.get(i).getX(), points.get(i).getY()};
                }
                lines.put(edge, line);
            }
        }
        for (Object edge : lines.keySet()) {
            String text = graph.getLabel(edge);
            mxRectangle bounds = graph.getView().getState(edge).getLabelBounds();
            if (text == null || text.trim().isEmpty() || bounds == null) {
                continue;
            }
            double[] chip = {bounds.getX(), bounds.getY(), bounds.getX() + bounds.getWidth(),
                bounds.getY() + bounds.getHeight()};
            for (Map.Entry<Object, double[][]> other : lines.entrySet()) {
                double gap = other.getKey() == edge ? Double.MAX_VALUE : gap(other.getValue(), chip);
                if (gap < air - 1e-6) {
                    close.add(text.replace('\n', ' ') + " " + Math.round(gap * 10) / 10.0
                            + " px from " + graph.getLabel(other.getKey()));
                }
            }
        }
        return close;
    }

    /** How far the line stays from the chip, x1, y1, x2, y2; 0 or less where it runs into it. */
    private static double gap(double[][] line, double[] chip) {
        double nearest = Double.MAX_VALUE;
        for (int i = 1; i < line.length; i++) {
            double x1 = Math.min(line[i - 1][0], line[i][0]);
            double x2 = Math.max(line[i - 1][0], line[i][0]);
            double y1 = Math.min(line[i - 1][1], line[i][1]);
            double y2 = Math.max(line[i - 1][1], line[i][1]);
            double dx = Math.max(chip[0] - x2, x1 - chip[2]);
            double dy = Math.max(chip[1] - y2, y1 - chip[3]);
            nearest = Math.min(nearest, dx > 0 && dy > 0 ? Math.hypot(dx, dy) : Math.max(dx, dy));
        }
        return nearest;
    }
}

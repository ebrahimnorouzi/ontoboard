package de.fizkarlsruhe.ise.ontoboard.canvas;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mxgraph.model.mxGeometry;
import com.mxgraph.util.mxPoint;
import com.mxgraph.util.mxRectangle;
import com.mxgraph.view.mxCellState;
import org.junit.jupiter.api.Test;

/**
 * The look phase (1.159.0): a style changes how the board is painted, never where anything is.
 * Every arrangement, the router and their tests are measured in Classic and drawn in Cards, so a
 * box, a line or a label one style puts elsewhere would undo what they pin.
 */
class BoardStyleGeometryTest {

    @Test
    void aStyleMovesNothing() throws Exception {
        String classic = arranged("classic");
        String cards = arranged("cards");

        assertTrue(classic.split("\n").length > 40, "a board, not an empty page: " + classic);
        assertEquals(classic, cards, "the pizzeria laid out by the Outline in Classic and in Cards");
    }

    /** The pizzeria laid out by the Outline in this style, as Arrange lays it out. */
    private static String arranged(String style) throws Exception {
        StudyBoards.Board board = StudyBoards.pizzeria();
        board.graph.useLook(BoardLook.defaults().with(BoardLook.STYLE, style));
        StudyBoards.arrange(board, CanvasLayouts.Algorithm.SECTIONS);
        return where(board.graph);
    }

    /**
     * Where everything is: each cell's box, each line's points and each label's bounds, a cell to
     * a line, sorted. Sorted, because two builds of the pizzeria list some of their lines in
     * another order (33 of 220, each in the same place): where a thing is, not when it was added,
     * is what a style must not change.
     */
    static String where(SchemaGraph graph) {
        java.util.List<String> lines = new java.util.ArrayList<String>();
        graph.getView().validate();
        for (Object cell : graph.getChildCells(graph.getDefaultParent())) {
            StringBuilder text = new StringBuilder();
            text.append(graph.getIdForCell(cell));
            mxGeometry at = graph.getModel().getGeometry(cell);
            if (at != null) {
                text.append(' ').append(at.getX()).append(',').append(at.getY()).append(',')
                        .append(at.getWidth()).append(',').append(at.getHeight());
            }
            mxCellState state = graph.getView().getState(cell);
            if (state != null) {
                if (state.getAbsolutePoints() != null) {
                    for (mxPoint point : state.getAbsolutePoints()) {
                        text.append(" (").append(point.getX()).append(',').append(point.getY())
                                .append(')');
                    }
                }
                mxRectangle label = state.getLabelBounds();
                if (label != null) {
                    text.append(" label ").append(label.getX()).append(',').append(label.getY())
                            .append(',').append(label.getWidth()).append(',')
                            .append(label.getHeight());
                }
            }
            lines.add(text.toString());
        }
        java.util.Collections.sort(lines);
        StringBuilder all = new StringBuilder();
        for (String line : lines) {
            all.append(line).append('\n');
        }
        return all.toString();
    }
}

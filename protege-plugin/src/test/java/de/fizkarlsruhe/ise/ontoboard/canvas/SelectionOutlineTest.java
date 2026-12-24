package de.fizkarlsruhe.ise.ontoboard.canvas;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.Locale;
import javax.swing.JComponent;
import org.junit.jupiter.api.Test;

/**
 * 1.160.0, M8: a selected box is outlined in its own shape. JGraphX's vertex handler drew the
 * bounding rectangle, so a rounded box on Cards was selected with square corners.
 */
class SelectionOutlineTest {

    private static final int CANVAS =
            Color.decode(SchemaStyles.CANVAS_BACKGROUND).getRGB() & 0xFFFFFF;

    private static final Color SELECTION = Color.decode(SchemaStyles.SELECTION);

    @Test
    void aRoundedBoxIsSelectedRound() {
        assertAll(() -> selectedAt(1.0), () -> selectedAt(2.0));
    }

    /**
     * A rounded class box on Cards, selected and painted by the board at {@code scale}: the
     * outline runs along its top, and not round the bounding rectangle's corner - a pixel just
     * outside the top edge, beside the corner's handle, where the rounded corner has turned away.
     */
    private static void selectedAt(double scale) {
        SchemaGraph graph = new SchemaGraph();
        graph.useLook(BoardLook.defaults().with(BoardLook.STYLE, "cards"));
        Object box = graph.insertVertex(graph.getDefaultParent(), "http://example.org/a", "",
                100, 100, 160, 60, SchemaStyles.CLASS);
        CollaborativeGraphComponent board = new CollaborativeGraphComponent(graph);
        graph.getView().setScale(scale);
        JComponent control = board.getGraphControl();
        control.setBounds(0, 0, 800, 800);
        graph.setSelectionCell(box);
        board.getSelectionCellsHandler().refresh();
        BufferedImage image = new BufferedImage(800, 800, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setColor(new Color(CANVAS));
        g.fillRect(0, 0, 800, 800);
        control.paint(g);
        g.dispose();
        Rectangle bounds = graph.getView().getState(box).getRectangle();
        Color edge = new Color(image.getRGB(bounds.x + bounds.width / 4, bounds.y));
        Color corner = new Color(image.getRGB(bounds.x + 5, bounds.y - 1));

        assertTrue(near(edge, SELECTION), "at " + scale + ", the outline along the top: "
                + hex(edge));
        assertTrue(!near(corner, SELECTION), "at " + scale + ", not round the square corner: "
                + hex(corner));
    }

    private static boolean near(Color one, Color other) {
        return Math.abs(one.getRed() - other.getRed()) <= 40
                && Math.abs(one.getGreen() - other.getGreen()) <= 40
                && Math.abs(one.getBlue() - other.getBlue()) <= 40;
    }

    private static String hex(Color color) {
        return String.format(Locale.ROOT, "%06X", color.getRGB() & 0xFFFFFF);
    }
}

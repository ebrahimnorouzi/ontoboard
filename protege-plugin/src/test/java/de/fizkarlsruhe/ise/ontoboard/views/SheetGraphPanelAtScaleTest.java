package de.fizkarlsruhe.ise.ontoboard.views;

import static de.fizkarlsruhe.ise.ontoboard.views.SuggestingEditorTest.onTheEventThread;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import de.fizkarlsruhe.ise.ontoboard.sheet.SheetGraph;
import java.awt.Component;
import java.awt.Container;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import javax.swing.AbstractButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * F2 (1.157.0), N25 N28: the sheets' graph beside the sheets - half a 1,280 window - with room
 * for the graph and the rows not drawn, and every control inside: at the display's scale, at a
 * 1080p laptop's 680 px, and again in the surefire run "scaled".
 */
class SheetGraphPanelAtScaleTest {

    private JFrame frame;

    @BeforeEach
    void display() {
        assumeFalse(GraphicsEnvironment.isHeadless(), "the pane needs a display");
    }

    @AfterEach
    void close() throws Exception {
        if (frame != null) {
            onTheEventThread(() -> {
                frame.dispose();
                return null;
            });
        }
    }

    @Test
    void everyPartHasRoomBesideTheSheets() throws Exception {
        hasRoomAt(640, 800);
    }

    @Test
    void everyPartHasRoomOnALaptopAt150Percent() throws Exception {
        hasRoomAt(640, 680);
    }

    private void hasRoomAt(int width, int height) throws Exception {
        SheetGraph graph = SheetGraphPanelTest.built(SheetGraphPanelTest.sheets());
        SheetGraphPanel panel = onTheEventThread(() -> {
            SheetGraphPanel made = new SheetGraphPanel(() -> graph, row -> { }, () -> "pizzas");
            frame = new JFrame("Graph");
            frame.setContentPane(made);
            frame.setSize(width, height);
            frame.setVisible(true);
            return made;
        });
        SheetGraphPanelTest.drawn(panel);
        onTheEventThread(() -> {
            Container content = frame.getContentPane();
            tall(enclosing(panel.board()), "the graph", 120);
            tall(enclosing(panel.notDrawn()), "the rows not drawn", 48);
            // Fitted to its pane as it is drawn, down to 70 %, as Imports graph is: no box
            // starts cut off at the edge of a graph a little wider than the pane.
            double scale = panel.graph().getView().getScale();
            com.mxgraph.util.mxRectangle bounds = panel.graph().getGraphBounds();
            double rightEdge = bounds.getX() + bounds.getWidth();
            int room = panel.board().getViewport().getWidth();
            assertTrue(rightEdge <= room || scale <= 0.7 + 1e-9, "the graph reaches " + rightEdge
                    + " px at " + scale + " in a pane " + room + " px wide");
            Rectangle inside = new Rectangle(0, 0, content.getWidth(), content.getHeight());
            for (JComponent control : controls(content)) {
                if (control.isShowing()) {
                    Rectangle at = SwingUtilities.convertRectangle(control.getParent(),
                            control.getBounds(), content);
                    assertTrue(inside.contains(at), control.getClass().getSimpleName() + " at "
                            + at + " lies outside " + inside);
                }
            }
            painted(content, "sheet-graph-" + width + "x" + height);
            return null;
        });
    }

    private static void tall(JComponent part, String what, int room) {
        assertTrue(part.isShowing(), what + " is on the screen");
        assertTrue(part.getHeight() >= room, what + " is " + part.getHeight() + " px tall");
    }

    private static JComponent enclosing(JComponent part) {
        JComponent scroll = (JComponent) SwingUtilities.getAncestorOfClass(JScrollPane.class,
                part);
        return scroll == null ? part : scroll;
    }

    private static List<JComponent> controls(Container in) {
        List<JComponent> found = new ArrayList<JComponent>();
        for (Component child : in.getComponents()) {
            if (child instanceof AbstractButton || child instanceof JComboBox) {
                found.add((JComponent) child);
            }
            if (child instanceof Container && !(child instanceof JComboBox)) {
                found.addAll(controls((Container) child));
            }
        }
        return found;
    }

    /** Painted at the display's scale; saved to -Dontoboard.pictures=<folder> when given. */
    private static void painted(Component component, String name) throws Exception {
        java.awt.geom.AffineTransform scale = GraphicsEnvironment.getLocalGraphicsEnvironment()
                .getDefaultScreenDevice().getDefaultConfiguration().getDefaultTransform();
        java.awt.image.BufferedImage picture = new java.awt.image.BufferedImage(
                (int) Math.ceil(component.getWidth() * scale.getScaleX()),
                (int) Math.ceil(component.getHeight() * scale.getScaleY()),
                java.awt.image.BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D graphics = picture.createGraphics();
        graphics.transform(scale);
        component.paint(graphics);
        graphics.dispose();
        String folder = System.getProperty("ontoboard.pictures");
        if (folder != null) {
            javax.imageio.ImageIO.write(picture, "png", new File(folder,
                    name + "-" + scale.getScaleX() + ".png"));
        }
    }
}

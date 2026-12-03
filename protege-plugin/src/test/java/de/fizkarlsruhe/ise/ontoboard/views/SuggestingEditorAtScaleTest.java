package de.fizkarlsruhe.ise.ontoboard.views;

import static de.fizkarlsruhe.ise.ontoboard.views.SuggestingEditorTest.onTheEventThread;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import de.fizkarlsruhe.ise.ontoboard.sheet.SheetBook;
import de.fizkarlsruhe.ise.ontoboard.sheet.SheetTableModel;
import java.awt.Component;
import java.awt.GraphicsEnvironment;
import java.awt.Point;
import java.awt.Rectangle;
import java.io.File;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.JFrame;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * F3 (1.157.0), N22: the suggestions sit under their cell - or above it, when there is no room
 * below - inside the screen, each line whole: at the sheet editor's size and at a 1080p
 * laptop's at 150 %, and again in the surefire run "scaled".
 */
class SuggestingEditorAtScaleTest {

    private JFrame frame;
    private SheetTable table;

    @BeforeEach
    void display() {
        assumeFalse(GraphicsEnvironment.isHeadless(), "the editor needs a display");
    }

    @AfterEach
    void close() throws Exception {
        if (frame != null) {
            onTheEventThread(() -> {
                if (table.isEditing()) {
                    table.getCellEditor().cancelCellEditing();
                }
                frame.dispose();
                return null;
            });
        }
    }

    @Test
    void underItsCellAtTheEditorsSize() throws Exception {
        showsWholeAt(1280, 800);
    }

    @Test
    void underItsCellOnALaptopAt150Percent() throws Exception {
        showsWholeAt(1280, 680);
    }

    private void showsWholeAt(int width, int height) throws Exception {
        SheetBook book = SuggestingEditorTest.pizzeria();
        AtomicReference<SuggestingEditor<?>> editing =
                new AtomicReference<SuggestingEditor<?>>();
        onTheEventThread(() -> {
            table = new SheetTable(new SheetTableModel(book, "pizzas"));
            frame = new JFrame("Sheets");
            frame.setContentPane(new JScrollPane(table));
            frame.setSize(width, height);
            frame.setVisible(true);
            return null;
        });
        onTheEventThread(() -> {
            assertTrue(table.editCellAt(2, SuggestingEditorTest.TOPPINGS));
            SuggestingEditor<?> editor = (SuggestingEditor<?>) table.getCellEditor();
            editor.field().setText("ma");
            editing.set(editor);
            return null;
        });
        // Measured once the list has caught up with the typing, as a person first sees it - after
        // a pause in the typing where a search was slow (PR #46: SuggestingEditorTest.settled).
        SuggestingEditorTest.settled(editing.get());
        onTheEventThread(() -> {
            SuggestingEditor<?> editor = editing.get();
            assertTrue(editor.listShowing());
            Rectangle cell = table.getCellRect(2, SuggestingEditorTest.TOPPINGS, true);
            Point top = cell.getLocation();
            SwingUtilities.convertPointToScreen(top, table);
            Rectangle at = editor.popup().getBounds();
            boolean under = Math.abs(at.y - (top.y + cell.height)) <= 2;
            boolean above = Math.abs(at.y + at.height - top.y) <= 2;
            assertTrue(under || above, "the list at " + at + ", its cell at " + top + " "
                    + cell.getSize());
            Rectangle screen = frame.getGraphicsConfiguration().getBounds();
            assertTrue(screen.contains(at), at + " lies outside the screen " + screen);
            JScrollPane scroll = (JScrollPane) SwingUtilities.getAncestorOfClass(
                    JScrollPane.class, editor.list());
            assertTrue(editor.list().getPreferredSize().width
                    <= scroll.getViewport().getWidth(), "a line is cut: "
                            + editor.list().getPreferredSize().width + " wide in "
                            + scroll.getViewport().getWidth());
            painted(editor.popup().getContentPane(), "suggestions-" + width + "x" + height);
            return null;
        });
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

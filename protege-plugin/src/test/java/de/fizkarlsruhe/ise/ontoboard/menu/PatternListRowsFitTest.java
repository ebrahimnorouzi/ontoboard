package de.fizkarlsruhe.ise.ontoboard.menu;

import static de.fizkarlsruhe.ise.ontoboard.menu.FindTermsWindowTest.onTheEventThread;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import de.fizkarlsruhe.ise.ontoboard.pattern.DesignPattern;
import de.fizkarlsruhe.ise.ontoboard.pattern.PatternLibrary;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JScrollPane;
import javax.swing.plaf.basic.BasicHTML;
import javax.swing.text.View;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * M11 (1.160.0): the pattern library's list scrolled sideways in DejaVu Sans, Linux's font - 424
 * px of rows in 284, twelve of the 162 wider, "A manufacturing process with its input and outputs
 * (pmdco-ma..." among them, and a twin's note cut on its grey line. A long row wraps at the list's
 * width, and wraps again when the list is narrowed: no row is wider than the list, none is cut at
 * its foot, and the list never scrolls sideways.
 */
class PatternListRowsFitTest {

    @BeforeEach
    void display() {
        assumeFalse(GraphicsEnvironment.isHeadless(), "the list needs a display");
    }

    @Test
    void everyRowWrapsAtTheListsWidth() throws Exception {
        List<DesignPattern> all = PatternLibrary.all();
        JList<DesignPattern> list = new JList<DesignPattern>(all.toArray(new DesignPattern[0]));
        JScrollPane scroll = new JScrollPane(list);
        JFrame frame = new JFrame();
        try {
            onTheEventThread(() -> {
                list.setCellRenderer(new PatternLibraryAction.Row());
                PatternLibraryAction.rowsWrapIn(list);
                frame.setContentPane(scroll);
                frame.addNotify();
                return null;
            });
            List<String> found = new ArrayList<String>();
            // The dialog's own 300 px, then narrower, as the divider can make it: the rows wrap
            // again. Measured a step later, once the view's resize has been told, as it is in the
            // window. At 200 a grey line's one long word - "ecareathome-ontology.mpi.aass.oru.se"
            // - is wider than the list.
            for (int width : new int[] {300, 240, 200}) {
                onTheEventThread(() -> {
                    frame.setSize(width, 470);
                    frame.validate();
                    return null;
                });
                found.addAll(onTheEventThread(() -> {
                    frame.validate();
                    frame.validate();
                    return cut(list, scroll);
                }));
            }
            assertEquals("", String.join("\n", found));
        } finally {
            onTheEventThread(() -> {
                frame.dispose();
                return null;
            });
        }
    }

    /**
     * Java 11 builds a row's HTML view again when the row joins a shown list - a new screen for
     * the renderer, read as a new scale - and the new view is one line wide. On Linux the list then
     * kept one-line rows, 327 px in 284, and painted its first row cut on one line. A row whose view
     * is built again is measured and painted as the wrapped row it was.
     */
    @Test
    void aRowBuiltAgainIsMeasuredAndPaintedWrapped() throws Exception {
        List<DesignPattern> all = PatternLibrary.all();
        JList<DesignPattern> list = new JList<DesignPattern>(all.toArray(new DesignPattern[0]));
        JScrollPane scroll = new JScrollPane(list);
        JFrame frame = new JFrame();
        try {
            List<String> found = onTheEventThread(() -> {
                PatternLibraryAction.Row renderer = new PatternLibraryAction.Row();
                list.setCellRenderer(renderer);
                frame.setContentPane(scroll);
                frame.addNotify();
                frame.setSize(300, 470);
                frame.validate();
                int width = scroll.getViewport().getExtentSize().width;
                List<String> out = new ArrayList<String>();
                for (int at = 0; at < all.size(); at++) {
                    DesignPattern pattern = all.get(at);
                    JLabel row = (JLabel) renderer.getListCellRendererComponent(list, pattern, at,
                            false, false);
                    Dimension wrapped = row.getPreferredSize();
                    BufferedImage expected = painted(row, width, wrapped.height);
                    row = (JLabel) renderer.getListCellRendererComponent(list, pattern, at, false,
                            false);
                    // What the look does when the row joins the list on a screen.
                    BasicHTML.updateRenderer(row, row.getText());
                    Dimension again = row.getPreferredSize();
                    if (!again.equals(wrapped)) {
                        out.add("\"" + pattern.getName() + "\" built again measures "
                                + again.width + "x" + again.height + ", wrapped "
                                + wrapped.width + "x" + wrapped.height);
                    }
                    row = (JLabel) renderer.getListCellRendererComponent(list, pattern, at, false,
                            false);
                    BasicHTML.updateRenderer(row, row.getText());
                    if (!samePixels(expected, painted(row, width, wrapped.height))) {
                        out.add("\"" + pattern.getName() + "\" built again paints otherwise");
                    }
                }
                return out;
            });
            assertEquals("", String.join("\n", found));
        } finally {
            onTheEventThread(() -> {
                frame.dispose();
                return null;
            });
        }
    }

    /** The row painted in a cell of the given size, as the list's renderer pane paints it. */
    private static BufferedImage painted(JLabel row, int width, int height) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        row.setBounds(0, 0, width, height);
        Graphics2D graphics = image.createGraphics();
        try {
            row.paint(graphics);
        } finally {
            graphics.dispose();
        }
        return image;
    }

    private static boolean samePixels(BufferedImage one, BufferedImage other) {
        for (int y = 0; y < one.getHeight(); y++) {
            for (int x = 0; x < one.getWidth(); x++) {
                if (one.getRGB(x, y) != other.getRGB(x, y)) {
                    return false;
                }
            }
        }
        return true;
    }

    /** The rows wider than the list's view or taller than their cells, and a sideways bar. */
    private static List<String> cut(JList<DesignPattern> list, JScrollPane scroll) {
        List<String> found = new ArrayList<String>();
        int room = scroll.getViewport().getExtentSize().width;
        if (scroll.getHorizontalScrollBar().isVisible()) {
            found.add("the list scrolls sideways: " + list.getWidth() + " px in " + room);
        }
        for (int at = 0; at < list.getModel().getSize(); at++) {
            DesignPattern pattern = list.getModel().getElementAt(at);
            Component row = list.getCellRenderer().getListCellRendererComponent(list, pattern,
                    at, false, false);
            Rectangle cell = list.getCellBounds(at, at);
            // Laid out at a width, an HTML view says that width; what it cannot break is its
            // least width.
            View html = (View) ((JComponent) row).getClientProperty(BasicHTML.propertyKey);
            Insets insets = ((JComponent) row).getInsets();
            int least = html == null ? row.getPreferredSize().width
                    : (int) Math.ceil(html.getMinimumSpan(View.X_AXIS)) + insets.left
                            + insets.right;
            int needed = Math.max(least, row.getPreferredSize().width);
            if (needed > room) {
                found.add("\"" + pattern.getName() + "\" needs " + needed + " px in " + room);
            }
            if (cell.height < row.getPreferredSize().height) {
                found.add("\"" + pattern.getName() + "\" is " + row.getPreferredSize().height
                        + " px high in a cell of " + cell.height + ", at " + room + " px");
            }
        }
        return found;
    }
}

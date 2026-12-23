package de.fizkarlsruhe.ise.ontoboard.views;

import static de.fizkarlsruhe.ise.ontoboard.views.SuggestingEditorTest.onTheEventThread;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import de.fizkarlsruhe.ise.ontoboard.sheet.SheetBook;
import java.awt.Component;
import java.awt.Container;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import javax.swing.AbstractButton;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.JToolBar;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * C5 (1.159.0): the Sheets tab holds the assistant's column beside the editor (0.72 / 0.28), so
 * the editor no longer has the tab's whole width. Every control of its two toolbars must still be
 * inside it - reachable, not just present - at the split the tab opens with, in a window 1,024
 * and 1,280 pixels wide. Runs at the display's scale, and again at 1.5 in the surefire run
 * "scaled".
 */
class SheetsTabAtScaleTest {

    /** The editor's share of the tab, as viewconfig-sheetstab.xml splits it. */
    private static final double EDITOR = 0.72;

    @TempDir
    File folder;

    private JFrame frame;
    private SheetEditorView view;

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
    void everyControlIsInsideTheEditorBesideTheColumnInA1024PixelWindow() throws Exception {
        everyControlInside(1024, 700, "sheets-tab-1024");
    }

    @Test
    void everyControlIsInsideTheEditorBesideTheColumnInA1280PixelWindow() throws Exception {
        everyControlInside(1280, 760, "sheets-tab-1280");
    }

    private void everyControlInside(int windowWidth, int height, String picture)
            throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "the editor needs a display");
        opened(windowWidth, height);
        List<String> outside = new ArrayList<String>();
        onTheEventThread(() -> {
            for (JToolBar bar : all(view, JToolBar.class)) {
                for (Component control : bar.getComponents()) {
                    if (!(control instanceof AbstractButton || control instanceof JTextField)
                            || !control.isVisible()) {
                        continue;
                    }
                    Rectangle at = SwingUtilities.convertRectangle(control.getParent(),
                            control.getBounds(), view);
                    if (at.x + at.width > view.getWidth() || at.width < 8) {
                        outside.add(name(control) + " at " + at.x + ".." + (at.x + at.width)
                                + " in " + view.getWidth());
                    }
                }
            }
            return null;
        });
        painted(picture);
        assertTrue(outside.isEmpty(), "controls past the editor's right edge: " + outside);
    }

    /**
     * The pizzeria's two sheets, one row with a finding, opened in a built editor that has the
     * Sheets tab's share of a window this wide.
     */
    private void opened(int windowWidth, int height) throws Exception {
        write("pizzas.tsv", "ID\tLabel\tKind\tToppings\n"
                + "ID\tLABEL\tTYPE\tI 'has topping'\n"
                + "ex:margherita\tmargherita\tex:Pizza\tex:tomato\n"
                + "ex:odd\todd pizza\tex:Pizza\tnothing called this\n");
        write("toppings.tsv", "ID\tLabel\tKind\n"
                + "ID\tLABEL\tTYPE\n"
                + "ex:tomato\ttomato\tex:Topping\n");
        final SheetBook book = SheetBook.open(folder)
                .against(SheetGraphPanelTest.pizzeria(), "the open ontology");
        onTheEventThread(() -> {
            view = new SheetEditorView();
            java.lang.reflect.Method build = SheetEditorView.class.getDeclaredMethod("buildView");
            build.setAccessible(true);
            build.invoke(view);
            view.open(book);
            JPanel tab = new JPanel(null);
            frame = new JFrame("Sheets tab");
            frame.setContentPane(tab);
            frame.setSize(windowWidth, height);
            frame.setVisible(true);
            int room = tab.getWidth();
            int editor = (int) Math.round(EDITOR * room);
            JPanel column = new JPanel();
            column.setBackground(java.awt.Color.LIGHT_GRAY);
            tab.add(view);
            tab.add(column);
            view.setBounds(0, 0, editor, tab.getHeight());
            column.setBounds(editor, 0, room - editor, tab.getHeight());
            tab.validate();
            return null;
        });
        onTheEventThread(() -> null);
    }

    private void write(String name, String text) throws Exception {
        Files.write(new File(folder, name).toPath(), text.getBytes(StandardCharsets.UTF_8));
    }

    private static String name(Component control) {
        if (control instanceof AbstractButton) {
            String text = ((AbstractButton) control).getText();
            return text == null || text.isEmpty() ? ((AbstractButton) control).getToolTipText()
                    : text;
        }
        return control.getClass().getSimpleName();
    }

    private static <T extends Component> List<T> all(Container in, Class<T> type) {
        List<T> found = new ArrayList<T>();
        for (Component child : in.getComponents()) {
            if (type.isInstance(child)) {
                found.add(type.cast(child));
            }
            if (child instanceof Container) {
                found.addAll(all((Container) child, type));
            }
        }
        return found;
    }

    /**
     * Painted at the display's scale, as a person sees it. Saved to
     * {@code -Dontoboard.pictures=<folder>} when that is given, to be looked at.
     */
    private void painted(String name) throws Exception {
        onTheEventThread(() -> {
            Container tab = frame.getContentPane();
            java.awt.geom.AffineTransform scale = GraphicsEnvironment
                    .getLocalGraphicsEnvironment().getDefaultScreenDevice()
                    .getDefaultConfiguration().getDefaultTransform();
            java.awt.image.BufferedImage picture = new java.awt.image.BufferedImage(
                    (int) Math.ceil(tab.getWidth() * scale.getScaleX()),
                    (int) Math.ceil(tab.getHeight() * scale.getScaleY()),
                    java.awt.image.BufferedImage.TYPE_INT_RGB);
            java.awt.Graphics2D graphics = picture.createGraphics();
            graphics.transform(scale);
            tab.paint(graphics);
            graphics.dispose();
            String pictures = System.getProperty("ontoboard.pictures");
            if (pictures != null) {
                javax.imageio.ImageIO.write(picture, "png", new File(pictures,
                        name + "-" + scale.getScaleX() + ".png"));
            }
            return null;
        });
    }
}

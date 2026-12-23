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
import javax.swing.JLabel;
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
 *
 * <p>Inside means inside the toolbar too, from top to bottom. A row that wraps but still reports
 * one row's height draws its second row where nobody sees it, under the sheet. R3's DejaVu run
 * found both rows 30-40 px longer than the editor at 1,024 px: DejaVu Sans, the font Linux runners
 * draw with, is wider than Windows' own.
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
                Rectangle row = SwingUtilities.convertRectangle(bar.getParent(), bar.getBounds(),
                        view);
                for (Component control : bar.getComponents()) {
                    if (!(control instanceof AbstractButton || control instanceof JTextField)
                            || !control.isVisible()) {
                        continue;
                    }
                    Rectangle at = SwingUtilities.convertRectangle(control.getParent(),
                            control.getBounds(), view);
                    if (at.x + at.width > view.getWidth() || at.width < 8
                            || at.y < row.y || at.y + at.height > row.y + row.height) {
                        outside.add(name(control) + " at " + at.x + ".." + (at.x + at.width)
                                + " in " + view.getWidth() + ", rows " + at.y + ".."
                                + (at.y + at.height) + " in " + row.y + ".."
                                + (row.y + row.height));
                    }
                }
            }
            return null;
        });
        painted(picture);
        assertTrue(outside.isEmpty(), "controls outside the editor or their toolbar: "
                + outside);
    }

    /**
     * When the data row wraps, Find, its box and Next go on to the next line together. Wrapped
     * one by one, the word stayed at the end of the first line and its box began the second.
     */
    @Test
    void theFindBoxStaysOnTheLineOfItsWordAndItsButtonInA1024PixelWindow() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "the editor needs a display");
        opened(1024, 700);
        List<String> apart = new ArrayList<String>();
        onTheEventThread(() -> {
            Rectangle word = null;
            for (JLabel label : all(view, JLabel.class)) {
                if ("Find".equals(String.valueOf(label.getText()).trim())) {
                    word = at(label);
                }
            }
            Rectangle box = null;
            for (JToolBar bar : all(view, JToolBar.class)) {
                for (JTextField field : all(bar, JTextField.class)) {
                    box = at(field);
                }
            }
            Rectangle next = null;
            for (AbstractButton button : all(view, AbstractButton.class)) {
                if ("Next".equals(button.getText())) {
                    next = at(button);
                }
            }
            if (word == null || box == null || next == null) {
                apart.add("missing: word " + word + ", box " + box + ", Next " + next);
            } else {
                if (!sameLine(word, box)) {
                    apart.add("the word at " + word.y + ".." + (word.y + word.height)
                            + ", its box at " + box.y + ".." + (box.y + box.height));
                }
                if (!sameLine(box, next)) {
                    apart.add("the box at " + box.y + ".." + (box.y + box.height)
                            + ", Next at " + next.y + ".." + (next.y + next.height));
                }
            }
            return null;
        });
        assertTrue(apart.isEmpty(), "Find, its box and Next on different lines: " + apart);
    }

    private Rectangle at(Component control) {
        return SwingUtilities.convertRectangle(control.getParent(), control.getBounds(), view);
    }

    private static boolean sameLine(Rectangle one, Rectangle other) {
        double apart = Math.abs(one.getCenterY() - other.getCenterY());
        return apart < Math.min(one.height, other.height) / 2.0;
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

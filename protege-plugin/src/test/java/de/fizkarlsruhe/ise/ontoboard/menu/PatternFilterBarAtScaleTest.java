package de.fizkarlsruhe.ise.ontoboard.menu;

import static de.fizkarlsruhe.ise.ontoboard.menu.FindTermsWindowTest.onTheEventThread;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import de.fizkarlsruhe.ise.ontoboard.pattern.PatternFilters.Facet;
import de.fizkarlsruhe.ise.ontoboard.pattern.PatternLibrary;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * N48 (1.157.0): the pattern library's row of filters, over the real library, on a 1,024 x 768
 * screen and on a laptop's 1080p at 150 %, and again in the surefire run "scaled". Every
 * drop-down and Show all inside; the row no wider than the dialog can be on such a screen, since
 * the dialog packs to it; and the longest publisher, cut in its drop-down, whole in its tooltip.
 */
class PatternFilterBarAtScaleTest {

    private JFrame frame;
    private PatternFilterBar bar;

    @BeforeEach
    void display() {
        assumeFalse(GraphicsEnvironment.isHeadless(), "the row needs a display");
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
    void everyChoiceIsInsideOnA1024Screen() throws Exception {
        opened(1024, 728);
        fits();
    }

    /** 1,920 x 1,080 at 150 % is 1,280 x 720, less the taskbar. */
    @Test
    void everyChoiceIsInsideOnALaptopAt150Percent() throws Exception {
        opened(1280, 680);
        fits();
    }

    private void opened(int width, int height) throws Exception {
        onTheEventThread(() -> {
            bar = new PatternFilterBar(() -> { });
            bar.recount(PatternLibrary.all(), "");
            JPanel content = new JPanel(new BorderLayout());
            content.add(bar.component(), BorderLayout.NORTH);
            content.add(new JPanel(), BorderLayout.CENTER);
            frame = new JFrame("Pattern library");
            frame.setContentPane(content);
            frame.setSize(width, height);
            frame.setVisible(true);
            frame.validate();
            return null;
        });
    }

    private void fits() throws Exception {
        onTheEventThread(() -> {
            Container content = frame.getContentPane();
            assertTrue(bar.component().getPreferredSize().width <= 980, "the row asks for "
                    + bar.component().getPreferredSize().width + " px, and the dialog packs to it");
            Rectangle inside = new Rectangle(0, 0, content.getWidth(), content.getHeight());
            List<JComponent> parts = new ArrayList<JComponent>();
            for (Facet facet : Facet.values()) {
                parts.add(bar.combo(facet));
            }
            parts.add(bar.showAll());
            for (JComponent part : parts) {
                assertTrue(part.isShowing(), part + " is on the screen");
                Rectangle at = SwingUtilities.convertRectangle(part.getParent(), part.getBounds(),
                        content);
                assertTrue(inside.contains(at), part + " at " + at + " lies outside " + inside);
            }

            // The longest publisher: cut in the drop-down, whole in its tooltip and in its row.
            JComboBox<?> publishers = bar.combo(Facet.PUBLISHER);
            int longest = 1;
            for (int at = 2; at < publishers.getItemCount(); at++) {
                if (String.valueOf(publishers.getItemAt(at)).length()
                        > String.valueOf(publishers.getItemAt(longest)).length()) {
                    longest = at;
                }
            }
            String whole = String.valueOf(publishers.getItemAt(longest));
            publishers.setSelectedIndex(longest);
            assertEquals(whole, publishers.getToolTipText());
            @SuppressWarnings("unchecked")
            JComboBox<Object> combo = (JComboBox<Object>) publishers;
            Component row = combo.getRenderer().getListCellRendererComponent(
                    new JList<Object>(), combo.getItemAt(longest), longest, false, false);
            assertEquals(whole, ((JComponent) row).getToolTipText());
            painted(content, "pattern-filters-" + frame.getWidth() + "x" + frame.getHeight());
            return null;
        });
    }

    /** Painted at the display's scale; saved to -Dontoboard.pictures=<folder> when given. */
    private static void painted(Component component, String name) throws Exception {
        java.awt.geom.AffineTransform scale = GraphicsEnvironment.getLocalGraphicsEnvironment()
                .getDefaultScreenDevice().getDefaultConfiguration().getDefaultTransform();
        java.awt.image.BufferedImage picture = new java.awt.image.BufferedImage(
                (int) Math.ceil(component.getWidth() * scale.getScaleX()),
                (int) Math.ceil(Math.min(component.getHeight(), 120) * scale.getScaleY()),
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

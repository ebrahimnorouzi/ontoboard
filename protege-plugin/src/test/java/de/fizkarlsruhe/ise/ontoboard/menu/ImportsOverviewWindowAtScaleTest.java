package de.fizkarlsruhe.ise.ontoboard.menu;

import static de.fizkarlsruhe.ise.ontoboard.menu.FindTermsWindowTest.onTheEventThread;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import de.fizkarlsruhe.ise.ontoboard.odk.ImportsGraph;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.AddImport;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyManager;

/**
 * F6 (1.157.0), N19: Imports graph with its table and a module's terms, each with room, every
 * button inside the window - at the opening size and at a 1080p laptop's at 150 %, and again in
 * the surefire run "scaled".
 */
class ImportsOverviewWindowAtScaleTest {

    private static final int ROOM = 120;

    private JFrame frame;

    @BeforeEach
    void display() {
        assumeFalse(GraphicsEnvironment.isHeadless(), "the window needs a display");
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
    void everyPartHasRoomAtTheOpeningSize() throws Exception {
        hasRoomAt(ImportsGraphAction.OPENING);
    }

    @Test
    void everyPartHasRoomOnALaptopAt150Percent() throws Exception {
        hasRoomAt(new Dimension(1280, 680));
    }

    private void hasRoomAt(Dimension size) throws Exception {
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLOntology edit = manager.createOntology(IRI.create("http://example.org/pizzeria"));
        for (String name : new String[] {"bfo", "bfo_sdi", "ro"}) {
            IRI module = IRI.create("http://example.org/pizzeria/imports/" + name + "_import.owl");
            manager.createOntology(module);
            manager.applyChange(new AddImport(edit,
                    manager.getOWLDataFactory().getOWLImportsDeclaration(module)));
        }
        ImportsGraph imports = ImportsGraph.of(edit, manager);

        java.util.concurrent.atomic.AtomicReference<ImportsGraphAction.Window> shown =
                new java.util.concurrent.atomic.AtomicReference<ImportsGraphAction.Window>();
        onTheEventThread(() -> {
            ImportsGraphAction.Window window = ImportsGraphAction.window(imports,
                    ImportsOverviewPanelTest.sample(), () -> { });
            frame = new JFrame("Imports graph");
            frame.setContentPane(window.content());
            frame.setSize(size);
            frame.setVisible(true);
            frame.validate();
            shown.set(window);
            return null;
        });
        // Measured and painted after the events showing it queued, the graph's fit among them,
        // as a person first sees it.
        onTheEventThread(() -> {
            ImportsGraphAction.Window window = shown.get();
            Container content = frame.getContentPane();
            tall(window.graph(), "the graph");
            tall(enclosing(window.overview().table()), "the table");
            tall(enclosing(window.overview().terms()), "a module's terms");
            Rectangle inside = new Rectangle(0, 0, content.getWidth(), content.getHeight());
            for (JButton button : all(content, JButton.class)) {
                if (button.isShowing()) {
                    Rectangle at = SwingUtilities.convertRectangle(button.getParent(),
                            button.getBounds(), content);
                    assertTrue(inside.contains(at), "'" + button.getText() + "' at " + at
                            + " lies outside " + inside);
                }
            }
            painted(content, "imports-graph-" + size.width + "x" + size.height);
            return null;
        });
    }

    private static void tall(JComponent part, String what) {
        assertTrue(part.isShowing(), what + " is on the screen");
        assertTrue(part.getHeight() >= ROOM, what + " is " + part.getHeight() + " px tall");
    }

    private static JComponent enclosing(JComponent part) {
        JComponent scroll = (JComponent) SwingUtilities.getAncestorOfClass(JScrollPane.class,
                part);
        return scroll == null ? part : scroll;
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

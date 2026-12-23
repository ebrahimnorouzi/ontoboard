package de.fizkarlsruhe.ise.ontoboard.menu;

import static de.fizkarlsruhe.ise.ontoboard.menu.FindTermsWindowTest.onTheEventThread;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import de.fizkarlsruhe.ise.ontoboard.odk.ImportsGraph;
import de.fizkarlsruhe.ise.ontoboard.odk.ImportsOverview;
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

        ImportsGraphAction.Window window = opened(imports, ImportsOverviewPanelTest.sample(), size);
        // Measured and painted after the events showing it queued, the graph's fit among them,
        // as a person first sees it.
        onTheEventThread(() -> {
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

    /**
     * 1.157.0's deferred minor, taken up by 1.159.0 (R7): a project of seven imports opened its
     * picture on 2 1/2 of them, and not on the project's own box - seven boxes side by side are
     * three times as wide as the picture's pane, and it was shrunk to 70 % at most. It opens with
     * the project's own box and every module in sight, at the opening size and on a laptop's.
     */
    @Test
    void sevenImportsOpenWithTheProjectsOwnBoxAndEveryModuleInSight() throws Exception {
        String[][] seven = {{"bfo", "BOT", "12"}, {"bfo_sdi", "pattern library", "40"},
            {"ro", "filter", "7"}, {"iao", "BOT", "300"}, {"obi", "custom", "2000"},
            {"uo", "MIREOT", "25"}, {"pato", "slme TOP", "900"}};
        List<ImportsOverview.Row> rows = new ArrayList<ImportsOverview.Row>();
        for (String[] one : seven) {
            rows.add(new ImportsOverview.Row(one[0], one[1], 3, Integer.parseInt(one[2]) / 4,
                    Integer.parseInt(one[2]), "", "", "not recorded",
                    new java.util.LinkedHashMap<String, Integer>(), 0,
                    new ArrayList<ImportsOverview.TermLine>(), IRI.create(
                            "http://example.org/pizzeria/imports/" + one[0] + "_import.owl")));
        }
        ImportsOverview overview = ImportsOverview.made(rows,
                new ArrayList<ImportsOverview.Overlap>());
        ImportsGraph imports = ImportsOverviewPanelTest.graphOf(overview);
        List<String> notGot = new ArrayList<String>();
        for (Dimension size : new Dimension[] {ImportsGraphAction.OPENING,
                new Dimension(1280, 680)}) {
            ImportsGraphAction.Window window = opened(imports, overview, size);
            onTheEventThread(() -> {
                if (!hasItsSize(size)) {
                    notGot.add(capped(size));
                    frame.dispose();
                    frame = null;
                    return null;
                }
                com.mxgraph.swing.mxGraphComponent component = window.graph();
                com.mxgraph.view.mxGraph graph = component.getGraph();
                Rectangle seen = component.getViewport().getViewRect();
                Object[] boxes = graph.getChildVertices(graph.getDefaultParent());
                assertTrue(boxes.length == 8, boxes.length + " boxes");
                for (Object box : boxes) {
                    Rectangle at = graph.getView().getState(box).getRectangle();
                    assertTrue(seen.contains(at), "at " + size.width + "x" + size.height + ", '"
                            + graph.getLabel(box) + "' at " + at + " is out of sight in " + seen
                            + ", at " + Math.round(graph.getView().getScale() * 100) + " %");
                }
                painted(frame.getContentPane(), "imports-graph-seven-" + size.width + "x"
                        + size.height);
                frame.dispose();
                frame = null;
                return null;
            });
        }
        assumeTrue(notGot.size() < 2, () -> String.join("; ", notGot));
    }

    /** A picture that fits its pane top-down, at its full size, is left as it is laid out. */
    @Test
    void aPictureThatFitsStaysTopDown() throws Exception {
        List<ImportsOverview.Row> rows = new ArrayList<ImportsOverview.Row>();
        for (String name : new String[] {"ro", "uo"}) {
            rows.add(new ImportsOverview.Row(name, "BOT", 1, 1, 10, "", "", "not recorded",
                    new java.util.LinkedHashMap<String, Integer>(), 0,
                    new ArrayList<ImportsOverview.TermLine>(), IRI.create(
                            "http://example.org/pizzeria/imports/" + name + "_import.owl")));
        }
        ImportsOverview overview = ImportsOverview.made(rows,
                new ArrayList<ImportsOverview.Overlap>());
        ImportsGraph imports = ImportsOverviewPanelTest.graphOf(overview);
        ImportsGraphAction.Window window = opened(imports, overview, ImportsGraphAction.OPENING);
        onTheEventThread(() -> {
            assumeTrue(hasItsSize(ImportsGraphAction.OPENING),
                    () -> capped(ImportsGraphAction.OPENING));
            com.mxgraph.view.mxGraph graph = window.graph().getGraph();
            Object own = ImportsGraphAction.ownBox(graph, imports);
            Rectangle top = graph.getView().getState(own).getRectangle();
            for (Object box : graph.getChildVertices(graph.getDefaultParent())) {
                if (box != own) {
                    Rectangle at = graph.getView().getState(box).getRectangle();
                    assertTrue(at.y > top.y + top.height, "'" + graph.getLabel(box) + "' at " + at
                            + " is not under the project's own box at " + top);
                }
            }
            assertTrue(graph.getView().getScale() == 1, "at " + graph.getView().getScale());
            return null;
        });
    }

    /** The window, shown at {@code size}, as Imports graph opens it. */
    private ImportsGraphAction.Window opened(ImportsGraph imports, ImportsOverview overview,
            Dimension size) throws Exception {
        java.util.concurrent.atomic.AtomicReference<ImportsGraphAction.Window> shown =
                new java.util.concurrent.atomic.AtomicReference<ImportsGraphAction.Window>();
        onTheEventThread(() -> {
            ImportsGraphAction.Window window = ImportsGraphAction.window(imports, overview,
                    () -> { });
            frame = new JFrame("Imports graph");
            frame.setContentPane(window.content());
            frame.setSize(size);
            frame.setVisible(true);
            frame.validate();
            shown.set(window);
            return null;
        });
        return shown.get();
    }

    /**
     * Whether the window has the size it was asked for, on the event thread. A screen that cannot
     * hold it caps the window - Windows did at 150 % on GitHub's runner (1.159.0's pull request,
     * 2026-12-23) - and the picture is then fitted to a smaller pane than these tests are about,
     * so a size the window did not get is not tested.
     */
    private boolean hasItsSize(Dimension size) {
        return frame.getWidth() >= size.width && frame.getHeight() >= size.height;
    }

    private String capped(Dimension size) {
        return "a window asked for at " + size.width + " x " + size.height + " is "
                + frame.getWidth() + " x " + frame.getHeight() + " on this screen at this scale";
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

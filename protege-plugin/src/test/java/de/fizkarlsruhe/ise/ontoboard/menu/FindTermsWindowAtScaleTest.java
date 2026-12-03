package de.fizkarlsruhe.ise.ontoboard.menu;

import static de.fizkarlsruhe.ise.ontoboard.menu.FindTermsWindowTest.onTheEventThread;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import de.fizkarlsruhe.ise.ontoboard.robot.SourceHierarchy;
import de.fizkarlsruhe.ise.ontoboard.robot.TermSearch;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.OWLOntology;

/**
 * F4 (1.157.0): Find terms' new parts - the tree, the table, the term pane and the chosen list -
 * each with room to be used, every button inside the window: at the opening size, and at the size
 * a laptop's 1080p screen at 150 % leaves. Runs at the display's scale, and again at 1.5 in the
 * surefire run "scaled".
 */
class FindTermsWindowAtScaleTest {

    /** The least height, in pixels, a part needs to show a few rows: the notes' 120. */
    private static final int ROOM = 120;

    private static OWLOntology nfdicore;
    private static TermSearch index;
    private static Map<SourceHierarchy.Kind, SourceHierarchy> trees;

    private JFrame frame;
    private FindTermsWindow window;
    private JPanel chooser;

    @BeforeAll
    static void load() throws Exception {
        nfdicore = OWLManager.createOWLOntologyManager().loadOntologyFromOntologyDocument(
                new File("../benchmarks/assistant/ontologies/nfdicore.owl"));
        index = TermSearch.ofEveryKind(nfdicore);
        trees = FindTermsWindowTest.treesOf(nfdicore, index);
    }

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
        opened(FindTermsWindow.OPENING);
        hasRoom();
    }

    /** 1,920 x 1,080 at 150 % is 1,280 x 720, less the taskbar. */
    @Test
    void everyPartHasRoomOnALaptopAt150Percent() throws Exception {
        opened(new Dimension(1280, 680));
        hasRoom();
    }

    /** The suggestions are in sight until a source is shown, then fold to give the terms room. */
    @Test
    void theSuggestionsFoldOnceASourceIsShown() throws Exception {
        onTheEventThread(() -> {
            frameAt(FindTermsWindow.OPENING);
            JList<?> list = find(chooser, JList.class);
            assertTrue(list.isShowing(), "before a load, the suggestions are in sight");
            window.show(index, trees, new ChosenTerms().sourceFor(nfdicore,
                    "https://example.org/nfdicore.owl"));
            frame.validate();
            assertFalse(list.isShowing(), "after it, they fold");
            assertTrue(window.suggestionsButton().isShowing(), "and a button opens them again");
            window.suggestionsButton().doClick();
            frame.validate();
            assertTrue(list.isShowing());
            return null;
        });
    }

    // ------------------------------------------------------------------------------------- helpers

    /**
     * Only on a screen that can show a window of {@code size} whole. A larger one is cut to the
     * screen - Windows caps a window near the screen's size, macOS fits it after its first layout
     * - and its parts are then measured at another size: on GitHub's Windows runner at 1.5, the
     * tree was 57 px tall at 1,280 x 800 and at 1,280 x 680 alike, and on its Mac a window opened
     * at 1,280 x 800 gave Project scripts' output 96 px (PR #46).
     */
    static void shownWhole(Dimension size) {
        Rectangle usable = GraphicsEnvironment.getLocalGraphicsEnvironment()
                .getMaximumWindowBounds();
        assumeTrue(size.width <= usable.width && size.height <= usable.height, "this screen "
                + "leaves " + usable.width + " x " + usable.height + " at this scale, too little "
                + "for a window of " + size.width + " x " + size.height);
    }

    private void opened(Dimension size) throws Exception {
        shownWhole(size);
        onTheEventThread(() -> {
            frameAt(size);
            window.show(index, trees, new ChosenTerms().sourceFor(nfdicore,
                    "https://example.org/nfdicore.owl"));
            frame.validate();
            return null;
        });
    }

    private void frameAt(Dimension size) {
        chooser = FindTermsWindowTest.chooser();
        window = new FindTermsWindow("<html><b>Find the terms you need by what they are called."
                + "</b> Load an ontology from its web address or a file, search its labels, tick "
                + "the terms you want and import them.</html>", chooser, () -> "",
                new ChosenTerms(), Collections.<String>emptySet(), null,
                new FindTermsWindowTest.NoActions());
        frame = new JFrame("Find terms in another ontology");
        frame.setContentPane(window.content());
        frame.setSize(size);
        frame.setVisible(true);
        frame.validate();
    }

    private void hasRoom() throws Exception {
        onTheEventThread(() -> {
            Container content = frame.getContentPane();
            for (SourceHierarchy.Kind kind : new SourceHierarchy.Kind[] {
                SourceHierarchy.Kind.CLASSES}) {
                tall(enclosing(window.treeOf(kind)), "the tree");
                tall(enclosing(window.tableOf(kind)), "the table");
            }
            tall(window.termPane(), "the term pane");
            tall(enclosing(window.chosenList()), "the chosen list");
            Rectangle inside = new Rectangle(0, 0, content.getWidth(), content.getHeight());
            for (JButton button : all(content, JButton.class)) {
                if (button.isShowing()) {
                    Rectangle at = SwingUtilities.convertRectangle(button.getParent(),
                            button.getBounds(), content);
                    assertTrue(inside.contains(at), "'" + button.getText() + "' at " + at
                            + " lies outside " + inside);
                }
            }
            // The picture with a term selected, so the term pane is seen with what it holds.
            window.revealInTree(SourceHierarchy.Kind.CLASSES, org.semanticweb.owlapi.model.IRI
                    .create("http://purl.obolibrary.org/obo/BFO_0000040"));
            content.validate();
            painted(content, "find-terms-" + frame.getWidth() + "x" + frame.getHeight());
            return null;
        });
    }

    /**
     * Painted at the display's scale, as a person sees it: it must paint without throwing. Saved
     * to {@code -Dontoboard.pictures=<folder>} when that is given, to be looked at.
     */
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

    private static void tall(JComponent part, String what) {
        assertTrue(part.isShowing(), what + " is on the screen");
        assertTrue(part.getHeight() >= ROOM, what + " is " + part.getHeight() + " px tall");
    }

    private static JComponent enclosing(JComponent part) {
        JComponent scroll = (JComponent) SwingUtilities.getAncestorOfClass(JScrollPane.class,
                part);
        return scroll == null ? part : scroll;
    }

    private static <T extends Component> T find(Container in, Class<T> type) {
        List<T> found = all(in, type);
        if (found.isEmpty()) {
            throw new AssertionError("no " + type.getSimpleName() + " in " + in);
        }
        return found.get(0);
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
}

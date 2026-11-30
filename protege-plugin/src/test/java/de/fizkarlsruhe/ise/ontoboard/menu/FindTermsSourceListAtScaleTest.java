package de.fizkarlsruhe.ise.ontoboard.menu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.event.KeyEvent;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.JFrame;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.JViewport;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * J2: the Ontology suggestions under the box, seen without a click, and nothing chosen until the
 * person chooses (N2). Runs at the display's scale, and again at 1.5 in the surefire run "scaled".
 */
class FindTermsSourceListAtScaleTest {

    private JFrame frame;

    @BeforeEach
    void display() {
        assumeFalse(GraphicsEnvironment.isHeadless(), "the list needs a display");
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

    /** At the dialog's top, at a small window's size: the list shows six rows or more, all whole. */
    @Test
    void theListIsVisibleWithoutAClick() throws Exception {
        JPanel chooser = shown(address -> { });
        JList<?> list = onTheEventThread(() -> find(chooser, JList.class));

        onTheEventThread(() -> {
            assertTrue(list.isShowing(), "the list is on the screen without a click");
            JViewport viewport = (JViewport) list.getParent();
            Rectangle seen = viewport.getViewRect();
            int rows = list.getModel().getSize();
            assertEquals(SourceSuggestionsTest.offered().size(), rows);
            int whole = 0;
            for (int row = 0; row < rows; row++) {
                Rectangle cell = list.getCellBounds(row, row);
                if (seen.contains(cell)) {
                    whole++;
                }
            }
            assertTrue(whole >= 6, "only " + whole + " whole rows in sight of " + seen);
            assertEquals(-1, list.getSelectedIndex(), "nothing is chosen for the person");
            painted(frame.getContentPane());
            return null;
        });
    }

    /** Enter with nothing selected loads what was typed; typing selects nothing. */
    @Test
    void enterWithNothingSelectedLoadsWhatWasTyped() throws Exception {
        List<String> loaded = new ArrayList<String>();
        JPanel chooser = shown(loaded::add);

        onTheEventThread(() -> {
            JTextField field = find(chooser, JTextField.class);
            JList<?> list = find(chooser, JList.class);
            field.setText("my.owl");
            assertEquals(-1, list.getSelectedIndex(), "typing chose nothing");
            field.postActionEvent();
            assertEquals(Collections.singletonList("my.owl"), loaded);
            return null;
        });
    }

    /** A row the person picked is what Enter loads; "bfo" narrows the list to BFO first. */
    @Test
    void enterWithARowPickedLoadsThatRow() throws Exception {
        List<String> loaded = new ArrayList<String>();
        JPanel chooser = shown(loaded::add);

        onTheEventThread(() -> {
            JTextField field = find(chooser, JTextField.class);
            JList<?> list = find(chooser, JList.class);
            field.setText("bfo");
            assertEquals(2, list.getModel().getSize(), "BFO 2020 and the BFO module");
            list.setSelectedIndex(0);
            field.postActionEvent();
            assertEquals(Collections.singletonList("http://purl.obolibrary.org/obo/bfo/2020/bfo.owl"),
                    loaded);
            return null;
        });
    }

    /** Down in the box moves into the list, and Enter then loads the row it reached. */
    @Test
    void downMovesFromTheBoxIntoTheList() throws Exception {
        List<String> loaded = new ArrayList<String>();
        JPanel chooser = shown(loaded::add);

        onTheEventThread(() -> {
            JTextField field = find(chooser, JTextField.class);
            JList<?> list = find(chooser, JList.class);
            field.setText("time");
            field.dispatchEvent(new KeyEvent(field, KeyEvent.KEY_PRESSED, System.currentTimeMillis(),
                    0, KeyEvent.VK_DOWN, KeyEvent.CHAR_UNDEFINED));
            assertEquals(0, list.getSelectedIndex());
            field.postActionEvent();
            assertEquals(Collections.singletonList("http://www.w3.org/2006/time"), loaded);
            return null;
        });
    }

    // ---------- plumbing ----------

    /** The chooser at the top of a 760 x 520 window, as Find terms lays it out. */
    private JPanel shown(java.util.function.Consumer<String> load) throws Exception {
        return onTheEventThread(() -> {
            JPanel chooser = new FindTermsAction().sourceChooser(
                    new SourceSuggestions(SourceSuggestionsTest.offered()), load);
            frame = new JFrame();
            JPanel content = new JPanel(new BorderLayout());
            content.add(chooser, BorderLayout.NORTH);
            content.add(new JPanel(), BorderLayout.CENTER);
            frame.setContentPane(content);
            frame.setSize(760, 520);
            // Off the screen: a test must not steal focus.
            frame.setLocation(-4000, -4000);
            frame.setVisible(true);
            frame.validate();
            return chooser;
        });
    }

    private static <T extends Component> T find(Container in, Class<T> type) {
        for (Component child : in.getComponents()) {
            if (type.isInstance(child)) {
                return type.cast(child);
            }
            if (child instanceof Container) {
                T found = find((Container) child, type);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    /** Painted at the display's scale, as a person sees it: it must paint without throwing. */
    private static BufferedImage painted(Component component) {
        AffineTransform scale = GraphicsEnvironment.getLocalGraphicsEnvironment()
                .getDefaultScreenDevice().getDefaultConfiguration().getDefaultTransform();
        BufferedImage picture = new BufferedImage(
                (int) Math.ceil(component.getWidth() * scale.getScaleX()),
                (int) Math.ceil(component.getHeight() * scale.getScaleY()),
                BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = picture.createGraphics();
        graphics.transform(scale);
        component.paint(graphics);
        graphics.dispose();
        return picture;
    }

    private static <T> T onTheEventThread(Callable<T> work) throws Exception {
        AtomicReference<T> result = new AtomicReference<T>();
        AtomicReference<Throwable> thrown = new AtomicReference<Throwable>();
        SwingUtilities.invokeAndWait(() -> {
            try {
                result.set(work.call());
            } catch (Throwable failed) {
                thrown.set(failed);
            }
        });
        if (thrown.get() instanceof Exception) {
            throw (Exception) thrown.get();
        }
        if (thrown.get() instanceof Error) {
            throw (Error) thrown.get();
        }
        return result.get();
    }
}

package de.fizkarlsruhe.ise.ontoboard.canvas;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import com.mxgraph.view.mxCellState;
import de.fizkarlsruhe.ise.ontoboard.layout.CanvasLayout;
import de.fizkarlsruhe.ise.ontoboard.model.CanvasEdge;
import de.fizkarlsruhe.ise.ontoboard.model.CanvasNode;
import de.fizkarlsruhe.ise.ontoboard.model.NodeKind;
import de.fizkarlsruhe.ise.ontoboard.model.Projection;
import java.awt.Component;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.event.MouseEvent;
import java.awt.event.MouseMotionListener;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.Collections;
import javax.swing.JFrame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * J3's first suspect, kept as a guard: a hover that leaves a box undrawn.
 *
 * <p>The 1.155.0 study's participant saw boxes vanish on hover. With a real pointer on Linux no box
 * lost a pixel to a repaint (ledger, Task 3) - the tooltip was the cause, see
 * {@link BoardTooltipAtScaleTest}. A display scaled by 125 or 150 % could not be tried there: Java
 * on Linux scales a process by whole numbers only. So this sends the board the moves a hand sends,
 * at the display's scale and again at 1.5 in the surefire execution "scaled", and checks that every
 * box is still drawn afterwards. It passed from the start: a guard, not the fix.
 */
class BoardHoverAtScaleTest {

    private static final String A = "http://example.org/hover#A";
    private static final String B = "http://example.org/hover#B";
    private static final String C = "http://example.org/hover#C";

    private SchemaGraph graph;
    private CollaborativeGraphComponent component;
    private JFrame frame;

    @BeforeEach
    void aBoardOfThreeBoxesOneInAFrame() {
        assumeFalse(GraphicsEnvironment.isHeadless(), "the board needs a display");
        CanvasLayout layout = new CanvasLayout();
        place(layout, A, 60, 60);
        place(layout, B, 320, 60);
        place(layout, C, 120, 240);
        CanvasLayout.FrameLayout around = new CanvasLayout.FrameLayout();
        around.id = "frame-1";
        around.label = "Pattern";
        around.x = 90;
        around.y = 200;
        around.w = 240;
        around.h = 140;
        layout.frames.add(around);
        graph = new SchemaGraph();
        graph.render(new Projection(Arrays.asList(new CanvasNode(A, NodeKind.CLASS, "alpha"),
                new CanvasNode(B, NodeKind.CLASS, "beta").asImported(),
                new CanvasNode(C, NodeKind.CLASS, "gamma")),
                Collections.<CanvasEdge>emptyList()), layout);
        component = new CollaborativeGraphComponent(graph);
        frame = new JFrame();
        frame.getContentPane().add(component);
        frame.setSize(720, 520);
        // Off the screen: a test must not steal focus.
        frame.setLocation(-4000, -4000);
        frame.setVisible(true);
        frame.validate();
    }

    @AfterEach
    void close() {
        if (frame != null) {
            frame.dispose();
        }
    }

    @Test
    void hoverOverEveryBoxLeavesEveryBoxDrawn() throws Exception {
        BufferedImage untouched = onTheEventThread(this::paintedBoard);
        for (String hovered : Arrays.asList(A, B, C)) {
            onTheEventThread(() -> {
                moveTo(centreOf(hovered));
                return null;
            });
            BufferedImage after = onTheEventThread(this::paintedBoard);
            for (String box : Arrays.asList(A, B, C)) {
                double same = sameShare(untouched, after, deviceBounds(box));
                assertTrue(same >= 0.9, "after a hover over " + hovered + ", " + box
                        + " kept only " + Math.round(same * 100) + " % of its pixels");
            }
        }
    }

    // ---------- plumbing ----------

    /**
     * On the event thread, as Swing hands a hover and a paint to the board: JGraphX draws every
     * cell through the component's one shared canvas, so a paint from the test thread beside the
     * event thread's own repaint garbles both.
     */
    private static <T> T onTheEventThread(java.util.concurrent.Callable<T> work) throws Exception {
        java.util.concurrent.atomic.AtomicReference<T> result =
                new java.util.concurrent.atomic.AtomicReference<T>();
        java.util.concurrent.atomic.AtomicReference<Exception> thrown =
                new java.util.concurrent.atomic.AtomicReference<Exception>();
        javax.swing.SwingUtilities.invokeAndWait(() -> {
            try {
                result.set(work.call());
            } catch (Exception failed) {
                thrown.set(failed);
            }
        });
        if (thrown.get() != null) {
            throw thrown.get();
        }
        return result.get();
    }

    private static void place(CanvasLayout layout, String id, int x, int y) {
        CanvasLayout.NodeLayout at = new CanvasLayout.NodeLayout();
        at.x = x;
        at.y = y;
        layout.nodes.put(id, at);
        layout.onCanvas.add(id);
    }

    private java.awt.Point centreOf(String id) {
        mxCellState state = graph.getView().getState(graph.getCellForId(id));
        return new java.awt.Point((int) state.getCenterX(), (int) state.getCenterY());
    }

    private static AffineTransform displayScale() {
        return GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice()
                .getDefaultConfiguration().getDefaultTransform();
    }

    /** The box in the picture's pixels, a few pixels inside its edge. */
    private Rectangle deviceBounds(String id) {
        mxCellState state = graph.getView().getState(graph.getCellForId(id));
        AffineTransform scale = displayScale();
        return new Rectangle((int) Math.ceil((state.getX() + 4) * scale.getScaleX()),
                (int) Math.ceil((state.getY() + 4) * scale.getScaleY()),
                (int) Math.floor((state.getWidth() - 8) * scale.getScaleX()),
                (int) Math.floor((state.getHeight() - 8) * scale.getScaleY()));
    }

    /** The graph control painted as the screen would show it, at the display's scale. */
    private BufferedImage paintedBoard() {
        Component control = component.getGraphControl();
        AffineTransform scale = displayScale();
        BufferedImage picture = new BufferedImage(
                (int) Math.ceil(control.getWidth() * scale.getScaleX()),
                (int) Math.ceil(control.getHeight() * scale.getScaleY()), BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = picture.createGraphics();
        graphics.transform(scale);
        control.paint(graphics);
        graphics.dispose();
        return picture;
    }

    /** A pointer moving onto the point, as the event queue hands it to the board's listeners. */
    private void moveTo(java.awt.Point at) {
        Component control = component.getGraphControl();
        MouseEvent move = new MouseEvent(control, MouseEvent.MOUSE_MOVED,
                System.currentTimeMillis(), 0, at.x, at.y, 0, false, MouseEvent.NOBUTTON);
        for (MouseMotionListener listener : control.getMouseMotionListeners()) {
            listener.mouseMoved(move);
        }
    }

    private static double sameShare(BufferedImage before, BufferedImage after, Rectangle area) {
        int same = 0;
        int all = 0;
        for (int y = area.y; y < area.y + area.height && y < before.getHeight(); y++) {
            for (int x = area.x; x < area.x + area.width && x < before.getWidth(); x++) {
                all++;
                if (before.getRGB(x, y) == after.getRGB(x, y)) {
                    same++;
                }
            }
        }
        return all == 0 ? 0 : (double) same / all;
    }
}

package de.fizkarlsruhe.ise.ontoboard.canvas;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import com.mxgraph.model.mxGeometry;
import com.mxgraph.util.mxPoint;
import com.mxgraph.util.mxRectangle;
import com.mxgraph.view.mxCellState;
import de.fizkarlsruhe.ise.ontoboard.layout.CanvasLayout;
import de.fizkarlsruhe.ise.ontoboard.model.CanvasEdge;
import de.fizkarlsruhe.ise.ontoboard.model.CanvasNode;
import de.fizkarlsruhe.ise.ontoboard.model.NodeKind;
import de.fizkarlsruhe.ise.ontoboard.model.Projection;
import java.awt.Dimension;
import java.awt.GraphicsEnvironment;
import java.awt.Point;
import java.awt.event.MouseEvent;
import java.util.Arrays;
import java.util.Collections;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The gestures a reader performs, driven through the real component.
 *
 * <p><b>Why this exists, and why the tests beside it were not enough.</b> 1.123.0 shipped two
 * regressions that {@link CanvasPanTest} could not have caught, because that one checks
 * arithmetic and these were about which events reached which handler:
 *
 * <ul>
 *   <li>The panning handler recorded every press and consumed any release that had travelled, so
 *       it ate the release of a NODE DRAG and of a RUBBERBAND - and
 *       {@code mxGraphHandler.mouseReleased}, which applies both, is guarded by
 *       {@code !isConsumed}. A dragged node snapped back; a dragged selection never took.</li>
 *   <li>The board was pushed into positive space with {@code mxGraphControl.setTranslate}, which
 *       moves the pixels and nothing else. Measured: with the control translated by (340,540), a
 *       cell painted at (520,670) was still found by {@code getCellAt} at (180,130) and not at
 *       all where it was drawn. Every click and drag landed at the wrong place on any board with
 *       content above the origin.</li>
 * </ul>
 *
 * <p>Both were reported by the maintainer as "select is not working" and "I cannot move the
 * items", after the release. One test that presses, drags and releases would have caught either.
 *
 * <p><b>Why it skips.</b> {@code mxGraphHandler} constructs a {@code java.awt.dnd.DragSource},
 * which throws {@code HeadlessException}, so the component cannot be built without a display.
 * The suite runs headless, so this skips there; the build runs it again under a virtual display,
 * which is the only way it covers anything in CI.
 */
class CanvasGestureInteractionTest {

    private static final String A = "http://example.org/gesture#A";
    private static final String B = "http://example.org/gesture#B";

    private SchemaGraph graph;
    private CollaborativeGraphComponent component;
    private JFrame frame;

    @BeforeEach
    void board() {
        assumeFalse(GraphicsEnvironment.isHeadless(),
                "the canvas component needs a display: mxGraphHandler builds a DragSource");

        graph = new SchemaGraph();
        CanvasLayout layout = new CanvasLayout();
        place(layout, A, 100, 100);
        place(layout, B, 400, 300);
        graph.render(new Projection(Arrays.asList(
                new CanvasNode(A, NodeKind.CLASS, "A"),
                new CanvasNode(B, NodeKind.CLASS, "B")),
                Collections.<CanvasEdge>emptyList()), layout);

        component = new CollaborativeGraphComponent(graph);
        component.setGestureMode(CanvasGesture.Mode.PAN);
        frame = new JFrame();
        frame.getContentPane().add(component);
        frame.setSize(820, 620);
        // Off the screen: this is a test, not a demonstration, and it must not steal focus.
        frame.setLocation(-4000, -4000);
        frame.setVisible(true);
        component.setBounds(0, 0, 800, 600);
        frame.validate();
        installSelectionAsTheViewDoes();
        room();
    }

    @AfterEach
    void close() {
        if (frame != null) {
            frame.dispose();
        }
    }

    /** Dragging a term moves it. The release must reach the drag handler. */
    @Test
    void draggingANodeMovesIt() {
        mxGeometry before = graph.getModel().getGeometry(graph.getCellForId(A));
        Point on = centreOf(A);

        drag(on.x, on.y, on.x + 120, on.y + 60, 0);

        mxGeometry after = graph.getModel().getGeometry(graph.getCellForId(A));
        assertNotEquals(before.getX(), after.getX(), "the node did not move: " + after);
        assertEquals(before.getX() + 120, after.getX(), 1.0, "and it moved by what was dragged");
        assertEquals(before.getY() + 60, after.getY(), 1.0, "" + after);
    }

    /** Clicking a term selects it. */
    @Test
    void clickingANodeSelectsIt() {
        graph.clearSelection();
        Point on = centreOf(B);

        click(on.x, on.y);

        assertEquals(B, graph.getIdForCell(graph.getSelectionCell()));
    }

    /** Shift-drag is the additive marquee, and its release must reach the drag handler too. */
    @Test
    void shiftDraggingSelectsARegion() {
        graph.clearSelection();
        Point on = centreOf(B);

        drag(on.x - 140, on.y - 120, on.x + 140, on.y + 120, MouseEvent.SHIFT_DOWN_MASK);

        assertTrue(graph.getSelectionCells().length > 0, "the marquee selected nothing");
    }

    /** A plain drag on empty board moves the view. */
    @Test
    void draggingEmptyBoardPans() {
        component.getViewport().setViewPosition(new Point(200, 200));
        Point before = component.getViewport().getViewPosition();

        drag(700, 500, 600, 420, 0);

        assertNotEquals(before, component.getViewport().getViewPosition(), "the board did not pan");
    }

    /**
     * A node dragged above the origin does not slide the rest of the board.
     *
     * <p>The reported symptom was a drift. The shift that brings negative content back into reach
     * grows when a node goes further up, and without compensating the viewport the whole drawing
     * moves under the reader.
     */
    @Test
    void theBoardDoesNotDriftWhenTheShiftGrows() {
        component.getViewport().setViewPosition(new Point(0, 0));
        room();
        Point before = onScreen(B);
        String was = where();

        graph.getModel().setGeometry(graph.getCellForId(A), new mxGeometry(-300, -500, 160, 60));
        room();

        Point after = onScreen(B);
        // Failed once, on GitHub's Linux runner (PR #46): B 325 and 525 px off, the shift whole,
        // as if the viewport had not followed it. Not reproduced here, under a flood of layouts
        // on the event thread or otherwise: the message says where everything stood.
        String states = "; before " + was + ", after " + where();
        assertEquals(before.x, after.x, 1, "the board slid sideways: " + before + " -> " + after
                + states);
        assertEquals(before.y, after.y, 1, "the board slid up or down: " + before + " -> " + after
                + states);
    }

    /** The view's translate, the viewport's position, and the board's size and preferred size. */
    private String where() {
        return "translate " + graph.getView().getTranslate() + ", viewport at "
                + component.getViewport().getViewPosition() + ", board "
                + component.getGraphControl().getSize() + " of "
                + component.getGraphControl().getPreferredSize();
    }

    /** And after that shift, a click still lands on the term it is over. */
    @Test
    void hitTestingFollowsTheShift() {
        graph.getModel().setGeometry(graph.getCellForId(A), new mxGeometry(-300, -500, 160, 60));
        room();
        graph.clearSelection();

        Point on = centreOf(A);
        click(on.x, on.y);

        assertEquals(A, graph.getIdForCell(graph.getSelectionCell()),
                "a click where the node is drawn must select that node - with the control's "
                        + "translate instead of the view's, this found nothing at all");
    }

    // ---------- the view's own wiring ----------

    private void room() {
        mxRectangle content = graph.getView().getGraphBounds();
        java.awt.Rectangle visible = component.getViewport().getViewRect();
        double scale = graph.getView().getScale();
        mxPoint was = graph.getView().getTranslate();
        Point shift = CanvasPan.shiftFor(content == null ? 0 : content.getX(),
                content == null ? 0 : content.getY());
        if (shift.x != 0 || shift.y != 0) {
            graph.getView().setTranslate(new mxPoint(
                    was.getX() + shift.x / scale, was.getY() + shift.y / scale));
            Point where = component.getViewport().getViewPosition();
            component.getViewport().setViewPosition(new Point(
                    Math.max(0, where.x + shift.x), Math.max(0, where.y + shift.y)));
        }
        Dimension wanted = CanvasPan.room(
                (content == null ? 0 : content.getX() + content.getWidth()) + shift.x,
                (content == null ? 0 : content.getY() + content.getHeight()) + shift.y,
                visible.width, visible.height, scale);
        if (wanted.width > 0) {
            graph.setMinimumGraphSize(new mxRectangle(0, 0, wanted.width, wanted.height));
            component.getGraphControl().updatePreferredSize();
        }
    }

    private void installSelectionAsTheViewDoes() {
        graph.getSelectionModel().setSingleSelection(false);
        new com.mxgraph.swing.handler.mxRubberband(component) {
            @Override
            public void mousePressed(MouseEvent event) {
                if (SwingUtilities.isLeftMouseButton(event)
                        && CanvasGesture.leftDragSelects(component.getGestureMode(),
                                component.isSpaceHeld(),
                                event.isShiftDown() || event.isControlDown(),
                                component.getCellAt(event.getX(), event.getY()) != null)) {
                    super.mousePressed(event);
                }
            }
        };
    }

    // ---------- plumbing ----------

    private static void place(CanvasLayout layout, String id, int x, int y) {
        CanvasLayout.NodeLayout at = new CanvasLayout.NodeLayout();
        at.x = x;
        at.y = y;
        layout.nodes.put(id, at);
        layout.onCanvas.add(id);
    }

    private Point centreOf(String id) {
        mxCellState state = graph.getView().getState(graph.getCellForId(id));
        return new Point((int) state.getCenterX(), (int) state.getCenterY());
    }

    private Point onScreen(String id) {
        mxCellState state = graph.getView().getState(graph.getCellForId(id));
        Point view = component.getViewport().getViewPosition();
        return new Point((int) state.getX() - view.x, (int) state.getY() - view.y);
    }

    private void click(int x, int y) {
        send(MouseEvent.MOUSE_PRESSED, x, y, 0);
        send(MouseEvent.MOUSE_RELEASED, x, y, 0);
        send(MouseEvent.MOUSE_CLICKED, x, y, 0);
    }

    /**
     * Task 19: an answer of the assistant puts a bar above the board and may scroll it. Either
     * moves the board under a drag, which then ends somewhere else: they wait for the release, and
     * run in the order they came. While the button is down the test looks as the timer does,
     * itself, rather than sleep 700 ms and hope the timer had looked meanwhile (1.159.0, Task 2's
     * sweep).
     */
    @Test
    void whatWouldMoveTheBoardWaitsForTheRelease() throws Exception {
        java.util.List<String> ran = Collections.synchronizedList(
                new java.util.ArrayList<String>());
        Point on = centreOf(A);
        SwingUtilities.invokeAndWait(() -> {
            component.whenFree(() -> ran.add("in nobody's hand"));
            assertEquals(Collections.singletonList("in nobody's hand"), ran, "at once");
            ran.clear();
            send(MouseEvent.MOUSE_PRESSED, on.x, on.y, 0);
            component.whenFree(() -> ran.add("the bar"));
            component.whenFree(() -> ran.add("into view"));
            component.runWhatWaited();
        });
        assertEquals(Collections.<String>emptyList(), ran, "a button is down");

        SwingUtilities.invokeAndWait(() -> send(MouseEvent.MOUSE_RELEASED, on.x, on.y, 0));
        long end = System.currentTimeMillis() + 10_000;
        while (ran.size() < 2 && System.currentTimeMillis() < end) {
            Thread.sleep(20);
        }
        assertEquals(Arrays.asList("the bar", "into view"), ran);
    }

    /** A release nobody told the board of - a dialog took it - is known from the next movement. */
    @Test
    void aReleaseTheBoardNeverSawIsKnownFromTheNextMovement() throws Exception {
        Point on = centreOf(A);
        SwingUtilities.invokeAndWait(() -> {
            send(MouseEvent.MOUSE_PRESSED, on.x, on.y, 0);
            assertTrue(component.isInUse(), "a button is down");
            java.awt.Component control = component.getGraphControl();
            MouseEvent moved = new MouseEvent(control, MouseEvent.MOUSE_MOVED,
                    System.currentTimeMillis(), 0, on.x + 5, on.y, 0, false, MouseEvent.NOBUTTON);
            for (java.awt.event.MouseMotionListener listener : control.getMouseMotionListeners()) {
                if (!(listener instanceof java.awt.dnd.DragGestureRecognizer)) {
                    listener.mouseMoved(moved);
                }
            }
            assertFalse(component.isInUse(), "moved without a button: none is down");
        });
    }

    /** A name being typed into a box on the board is in somebody's hand too. */
    @Test
    void aNameBeingTypedOnTheBoardIsNotMovedEither() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            component.startEditingAtCell(graph.getCellForId(A));
            assertTrue(component.isInUse(), "typing");
            component.stopEditing(true);
            assertFalse(component.isInUse(), "typed");
        });
    }

    /**
     * F12 (1.159.0, Task 8): a press that opens a dialog - a double-click's, a menu item's - never
     * has its release told to the board: the modal dialog takes the window's focus, and the release
     * is filtered away before it is dispatched. An answer of the assistant that came meanwhile
     * waited until the mouse happened to pass over the board. The board's window, deactivated, says
     * the press is over. Told as the window manager tells it, on the event thread, rather than by a
     * real dialog: another test's windows may take the focus at any moment.
     */
    @Test
    void aPressADialogTookDoesNotHoldTheAnswerBack() throws Exception {
        java.util.List<String> ran = Collections.synchronizedList(
                new java.util.ArrayList<String>());
        Point on = centreOf(A);
        SwingUtilities.invokeAndWait(() -> {
            send(MouseEvent.MOUSE_PRESSED, on.x, on.y, 0);
            assertTrue(component.isInUse(), "a button is down");
            dialogOpenedOver(frame);
            component.whenFree(() -> ran.add("the answer"));
            assertEquals(Collections.singletonList("the answer"), ran,
                    "drawn at once, with no mouse move: the press went to a dialog");
        });
    }

    /** F12: the same when the focus went from the board to a field in another window. */
    @Test
    void aPressTheBoardLostTheFocusOverDoesNotHoldTheAnswerBack() throws Exception {
        java.util.List<String> ran = Collections.synchronizedList(
                new java.util.ArrayList<String>());
        Point on = centreOf(A);
        javax.swing.JDialog dialog = new javax.swing.JDialog(frame, "Rename");
        javax.swing.JTextField name = new javax.swing.JTextField();
        dialog.getContentPane().add(name);
        try {
            SwingUtilities.invokeAndWait(() -> {
                send(MouseEvent.MOUSE_PRESSED, on.x, on.y, 0);
                focusMoved(component, name);
                component.whenFree(() -> ran.add("the answer"));
                assertEquals(Collections.singletonList("the answer"), ran,
                        "drawn at once: the focus went to another window");
            });
        } finally {
            dialog.dispose();
        }
    }

    /**
     * F12: but the focus moving within the board - to its control, where a box's name is typed too
     * - is no sign that the button went up. Taken for one, an answer would move the board under
     * the drag, and what is dragged would be dropped as far off as the board moved (Task 19).
     */
    @Test
    void theFocusMovingWithinTheBoardDoesNotEndAPress() throws Exception {
        java.util.List<String> ran = Collections.synchronizedList(
                new java.util.ArrayList<String>());
        Point on = centreOf(A);
        SwingUtilities.invokeAndWait(() -> {
            send(MouseEvent.MOUSE_PRESSED, on.x, on.y, 0);
            focusMoved(component, component.getGraphControl());
            component.whenFree(() -> ran.add("the answer"));
            assertEquals(Collections.<String>emptyList(), ran, "the button is still down");
        });
    }

    /**
     * F12: a release another window was given - a popup's, which the press opened - ends the press
     * the board saw: the board hears of every release in the application, not only of its own. The
     * popup's window never takes the focus, as a popup menu's does not, so the board's window says
     * nothing.
     */
    @Test
    void aReleaseAnotherWindowWasGivenEndsThePress() throws Exception {
        java.util.List<String> ran = Collections.synchronizedList(
                new java.util.ArrayList<String>());
        Point on = centreOf(A);
        javax.swing.JWindow popup = new javax.swing.JWindow(frame);
        javax.swing.JLabel item = new javax.swing.JLabel("Show on the board");
        popup.getContentPane().add(item);
        popup.setFocusableWindowState(false);
        popup.setBounds(-3000, -3000, 200, 40);
        try {
            SwingUtilities.invokeAndWait(() -> {
                popup.setVisible(true);
                send(MouseEvent.MOUSE_PRESSED, on.x, on.y, 0);
                item.dispatchEvent(new MouseEvent(item, MouseEvent.MOUSE_RELEASED,
                        System.currentTimeMillis(), 0, 10, 10, 1, false, MouseEvent.BUTTON1));
                component.whenFree(() -> ran.add("the answer"));
                assertEquals(Collections.singletonList("the answer"), ran,
                        "drawn at once: the button went up, over the popup");
            });
        } finally {
            popup.dispose();
        }
    }

    /**
     * F12: a board taken away - its view closed - while something waits stops looking, and what
     * waited never runs: the timer that looked every 150 ms went on polling a dead view.
     */
    @Test
    void aBoardTakenAwayRunsNothingThatWaited() throws Exception {
        java.util.List<String> ran = Collections.synchronizedList(
                new java.util.ArrayList<String>());
        Point on = centreOf(A);
        SwingUtilities.invokeAndWait(() -> {
            send(MouseEvent.MOUSE_PRESSED, on.x, on.y, 0);
            component.whenFree(() -> ran.add("the answer"));
            assertTrue(component.isLooking(), "it waits, and the timer looks");
            frame.getContentPane().remove(component);
            assertFalse(component.isLooking(), "nobody looks at a board taken away");
            component.runWhatWaited();
            component.whenFree(() -> ran.add("the next answer"));
            assertFalse(component.isLooking(), "nor starts to again for what comes next");
            assertEquals(Collections.<String>emptyList(), ran, "and nothing that waited runs");
        });
    }

    /**
     * F12: a board moved - a view docked elsewhere is taken away and put back - looks again, and
     * runs what waited once nobody holds it.
     */
    @Test
    void aBoardPutBackRunsWhatWaitedOnceNobodyHoldsIt() throws Exception {
        java.util.List<String> ran = Collections.synchronizedList(
                new java.util.ArrayList<String>());
        Point on = centreOf(A);
        SwingUtilities.invokeAndWait(() -> {
            send(MouseEvent.MOUSE_PRESSED, on.x, on.y, 0);
            component.whenFree(() -> ran.add("the answer"));
            frame.getContentPane().remove(component);
            frame.getContentPane().add(component);
            frame.validate();
            assertTrue(component.isLooking(), "back on a window, the timer looks again");
            assertFalse(component.isInUse(), "and nobody holds it: its press ended with it");
            send(MouseEvent.MOUSE_PRESSED, on.x, on.y, 0);
            component.runWhatWaited();
            assertEquals(Collections.<String>emptyList(), ran, "held again: it waits");
            send(MouseEvent.MOUSE_RELEASED, on.x, on.y, 0);
            component.runWhatWaited();
            assertEquals(Collections.singletonList("the answer"), ran, "released: it ran, once");
        });
    }

    /**
     * F12: a board taken away lets go of whatever it listened to while it was on a window - or
     * every board closed would be kept, with all it draws, for as long as Prot&eacute;g&eacute; runs.
     */
    @Test
    void aBoardTakenAwayLeavesNothingListeningForIt() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            CollaborativeGraphComponent board = new CollaborativeGraphComponent(new SchemaGraph());
            java.util.Set<Object> window = listeningTo(frame);
            java.util.Set<Object> toolkit = listeningToTheToolkit();
            frame.getContentPane().add(board, java.awt.BorderLayout.SOUTH);
            frame.getContentPane().remove(board);
            assertEquals(window, listeningTo(frame), "the window it was on");
            assertEquals(toolkit, listeningToTheToolkit(), "the application's events");
        });
    }

    /** What a window tells of its being activated, deactivated, focused. */
    private static java.util.Set<Object> listeningTo(java.awt.Window window) {
        java.util.Set<Object> all = new java.util.HashSet<Object>(
                Arrays.asList(window.getWindowListeners()));
        all.addAll(Arrays.asList(window.getWindowFocusListeners()));
        return all;
    }

    /** What the toolkit tells of every event in the application, unwrapped from its proxies. */
    private static java.util.Set<Object> listeningToTheToolkit() {
        java.util.Set<Object> all = new java.util.HashSet<Object>();
        for (java.awt.event.AWTEventListener one
                : java.awt.Toolkit.getDefaultToolkit().getAWTEventListeners()) {
            all.add(one instanceof java.awt.event.AWTEventListenerProxy
                    ? ((java.awt.event.AWTEventListenerProxy) one).getListener() : one);
        }
        return all;
    }

    private void drag(int fromX, int fromY, int toX, int toY, int modifiers) {
        send(MouseEvent.MOUSE_PRESSED, fromX, fromY, modifiers);
        for (int step = 1; step <= 10; step++) {
            send(MouseEvent.MOUSE_DRAGGED, fromX + (toX - fromX) * step / 10,
                    fromY + (toY - fromY) * step / 10, modifiers);
        }
        send(MouseEvent.MOUSE_RELEASED, toX, toY, modifiers);
    }

    private void send(int id, int x, int y, int modifiers) {
        java.awt.Component control = component.getGraphControl();
        MouseEvent event = new MouseEvent(control, id, System.currentTimeMillis(), modifiers,
                x, y, 1, false, MouseEvent.BUTTON1);
        if (id == MouseEvent.MOUSE_DRAGGED) {
            for (java.awt.event.MouseMotionListener listener
                    : control.getMouseMotionListeners()) {
                // AWT's own drag-gesture recognizer is skipped, on every platform. It is a listener
                // like any other, and these events reach it from the test thread rather than the
                // event queue. On Linux it ignores them - they carry no button mask - but macOS's
                // CMouseDragGestureRecognizer does not check, starts JGraphX's DnD export, and that
                // renders the selection through the component's shared canvas off the event
                // thread: NullPointerException in mxBasicShape.configureGraphics, the one test that
                // failed on a Mac (2530 run). What this test is about - that a press, drags and a
                // release reach mxGraphHandler and move the node - is the path Linux CI exercised
                // all along; this makes the Mac exercise the same one.
                if (listener instanceof java.awt.dnd.DragGestureRecognizer) {
                    continue;
                }
                listener.mouseDragged(event);
            }
            return;
        }
        for (java.awt.event.MouseListener listener : control.getMouseListeners()) {
            if (listener instanceof java.awt.dnd.DragGestureRecognizer) {
                continue;
            }
            if (id == MouseEvent.MOUSE_PRESSED) {
                listener.mousePressed(event);
            } else if (id == MouseEvent.MOUSE_RELEASED) {
                listener.mouseReleased(event);
            } else {
                listener.mouseClicked(event);
            }
        }
    }

    /**
     * As the window manager tells a window that a dialog opened over it took over: deactivated, and
     * the focus gone. Told to the window's listeners directly, as {@link #send} tells the board's:
     * the focus manager passes such an event on only for the window it holds active, and which one
     * that is depends on whatever else is on the screen.
     */
    private static void dialogOpenedOver(java.awt.Window window) {
        java.awt.event.WindowEvent deactivated = new java.awt.event.WindowEvent(window,
                java.awt.event.WindowEvent.WINDOW_DEACTIVATED);
        for (java.awt.event.WindowListener listener : window.getWindowListeners()) {
            listener.windowDeactivated(deactivated);
        }
        java.awt.event.WindowEvent lost = new java.awt.event.WindowEvent(window,
                java.awt.event.WindowEvent.WINDOW_LOST_FOCUS);
        for (java.awt.event.WindowFocusListener listener : window.getWindowFocusListeners()) {
            listener.windowLostFocus(lost);
        }
    }

    /** As the focus manager tells a component that the focus went from it to {@code to}. */
    private static void focusMoved(java.awt.Component from, java.awt.Component to) {
        java.awt.event.FocusEvent lost = new java.awt.event.FocusEvent(from,
                java.awt.event.FocusEvent.FOCUS_LOST, false, to);
        for (java.awt.event.FocusListener listener : from.getFocusListeners()) {
            listener.focusLost(lost);
        }
    }
}

package de.fizkarlsruhe.ise.ontoboard.canvas;

import com.mxgraph.swing.mxGraphComponent;
import com.mxgraph.view.mxGraph;
import de.fizkarlsruhe.ise.ontoboard.collab.PeerCursors;
import java.awt.Graphics;
import java.awt.Graphics2D;

/**
 * An {@link mxGraphComponent} that paints peer cursors on top of the diagram.
 *
 * <p>Overriding the graph control's paint rather than adding a Swing overlay is what keeps the
 * cursors out of everything else's way: no extra component means nothing new in the hit-test
 * order, so mxGraph's drag, marquee selection and the palette's TransferHandler are untouched. A
 * transparent overlay component would have swallowed mouse events, which is how drag-and-drop on
 * this canvas broke once already.
 *
 * <p>{@link #createGraphControl()} runs inside the superclass constructor, before this class's own
 * fields are assigned, so it must not read them. The anonymous control reads {@link #cursors} at
 * paint time instead - long after construction - and tolerates null until a session starts.
 */
public final class CollaborativeGraphComponent extends mxGraphComponent {

    private static final long serialVersionUID = 1L;

    private transient PeerCursors cursors;

    public CollaborativeGraphComponent(mxGraph graph) {
        super(graph);
        // The view gives the keyboard to this component; its control holds it at times as well.
        addFocusListener(focusGone);
        getGraphControl().addFocusListener(focusGone);
    }

    /** The board's canvas, which paints the soft shadows of the style Cards (1.159.0). */
    @Override
    public com.mxgraph.swing.view.mxInteractiveCanvas createCanvas() {
        return new BoardCanvas();
    }

    /** Starts drawing {@code cursors}; null stops it. Repainting is the caller's business. */
    public void setPeerCursors(PeerCursors cursors) {
        this.cursors = cursors;
    }

    /** True while the space bar is held, which turns a left-drag into a pan. */
    private transient boolean spaceHeld;

    /** Told by the view's key bindings. */
    public void setSpaceHeld(boolean held) {
        this.spaceHeld = held;
    }

    public boolean isSpaceHeld() {
        return spaceHeld;
    }

    /** What a plain left-drag on empty board does. The view sets it; see {@link CanvasGesture}. */
    private transient CanvasGesture.Mode gesture = CanvasGesture.DEFAULT;

    /** Changes what a plain left-drag does. Repainting the cursor is the caller's business. */
    public void setGestureMode(CanvasGesture.Mode mode) {
        this.gesture = mode == null ? CanvasGesture.DEFAULT : mode;
    }

    public CanvasGesture.Mode getGestureMode() {
        return gesture;
    }

    /** True while a mouse button is down on the board; the panning handler, told of all, says. */
    private transient boolean pressed;

    /**
     * Each ends a press the board saw and whose release it will never see (F12, 1.159.0, Task 8):
     * a release anywhere in the application, the board's window deactivated, the focus gone from
     * the board. A dialog the press opened takes the window's focus, and its modality filters the
     * release away before it is dispatched; a popup's window is given the release. Only a movement
     * over the board said so before, and an answer of the assistant waited until the mouse happened
     * to come back.
     */
    private final transient java.awt.event.AWTEventListener releasedAnywhere = event -> {
        if (event.getID() == java.awt.event.MouseEvent.MOUSE_RELEASED) {
            pressed = false;
        }
    };
    private final transient java.awt.event.WindowAdapter windowLeft =
            new java.awt.event.WindowAdapter() {
                @Override
                public void windowDeactivated(java.awt.event.WindowEvent event) {
                    pressed = false;
                }

                @Override
                public void windowLostFocus(java.awt.event.WindowEvent event) {
                    pressed = false;
                }
            };
    private final transient java.awt.event.FocusListener focusGone =
            new java.awt.event.FocusAdapter() {
                /**
                 * Gone from the board, not within it - to its control, or a box's name being typed
                 * there: that is no sign the button went up, and what is being dragged would be
                 * dropped as far off as an answer moved the board (Task 19).
                 */
                @Override
                public void focusLost(java.awt.event.FocusEvent event) {
                    java.awt.Component to = event.getOppositeComponent();
                    if (to == null || !javax.swing.SwingUtilities.isDescendingFrom(to,
                            CollaborativeGraphComponent.this)) {
                        pressed = false;
                    }
                }
            };

    /** The window {@link #windowLeft} is told by, while the board is on one. */
    private transient java.awt.Window listenedTo;

    /** What waits until nobody has the board in hand, in order; and what looks whether so. */
    private final transient java.util.List<Runnable> waiting = new java.util.ArrayList<Runnable>();
    private transient javax.swing.Timer looking;

    /**
     * Whether somebody has the board in hand: a mouse button down on it - a drag, a pan, a marquee -
     * or a name being typed into one of its boxes.
     */
    public boolean isInUse() {
        return pressed || isEditing();
    }

    /**
     * Runs {@code then} when nobody has the board in hand: at once, or a moment after the release
     * or the end of the typing, in the order asked for (Task 19, 1.158.0). For what moves the board
     * whenever it happens to come - an answer of the assistant, minutes after the question, with
     * its bar above the board: what is being dragged would be dropped as far off as the board had
     * moved. On the event thread. On a board taken off its window, what waits waits until it is put
     * on one again (1.159.0, Task 8).
     */
    public void whenFree(Runnable then) {
        if (waiting.isEmpty() && !isInUse()) {
            then.run();
            return;
        }
        waiting.add(then);
        look();
    }

    /**
     * Looks every 150 ms whether what waits can run - while the board is on a window: taken away,
     * it waits for {@link #addNotify}, and a board closed for good is never put on one again.
     */
    private void look() {
        if (looking == null && isDisplayable()) {
            looking = new javax.swing.Timer(150, event -> runWhatWaited());
            looking.start();
        }
    }

    /**
     * For a test: package-private, so that a test can look while a button is down rather than
     * sleep and hope the timer looked meanwhile (1.159.0, Task 2's sweep). Runs what waited,
     * unless somebody has the board in hand; the timer calls it every 150 ms.
     */
    void runWhatWaited() {
        if (looking == null || isInUse()) {
            return;
        }
        looking.stop();
        looking = null;
        java.util.List<Runnable> waited = new java.util.ArrayList<Runnable>(waiting);
        waiting.clear();
        for (Runnable then : waited) {
            then.run();
        }
    }

    /** For a test: whether the timer looks, every 150 ms, whether what waits can run (Task 8). */
    boolean isLooking() {
        return looking != null;
    }

    /**
     * On a window, the board hears of the end of a press however it ends, and looks again whether
     * what waits can run: a view docked elsewhere is taken away and put back (1.159.0, Task 8).
     */
    @Override
    public void addNotify() {
        super.addNotify();
        stopListening();
        listenedTo = javax.swing.SwingUtilities.getWindowAncestor(this);
        if (listenedTo != null) {
            listenedTo.addWindowListener(windowLeft);
            listenedTo.addWindowFocusListener(windowLeft);
        }
        try {
            java.awt.Toolkit.getDefaultToolkit().addAWTEventListener(releasedAnywhere,
                    java.awt.AWTEvent.MOUSE_EVENT_MASK);
        } catch (SecurityException refused) {
            // Left to the window and the focus to say, under a security manager that refuses it.
        }
        if (!waiting.isEmpty()) {
            look();
        }
    }

    /**
     * Taken away - its view closed, or moved - the board stops looking and listening, and nobody
     * holds it any more; what waits is kept (1.159.0, Task 8). The timer went on polling a dead
     * view every 150 ms.
     */
    @Override
    public void removeNotify() {
        super.removeNotify();
        stopListening();
        if (looking != null) {
            looking.stop();
            looking = null;
        }
        pressed = false;
    }

    private void stopListening() {
        if (listenedTo != null) {
            listenedTo.removeWindowListener(windowLeft);
            listenedTo.removeWindowFocusListener(windowLeft);
            listenedTo = null;
        }
        try {
            java.awt.Toolkit.getDefaultToolkit().removeAWTEventListener(releasedAnywhere);
        } catch (SecurityException refused) {
            // Never added, then.
        }
    }

    /** Which tooltips are kept open. Never null, so the view can pin without checking. */
    private final transient PinnedTooltips pins = new PinnedTooltips();

    public PinnedTooltips getPins() {
        return pins;
    }

    /**
     * Whether this press should pan. The decision itself lives in {@link CanvasGesture}.
     *
     * <p>Shared with the rubberband in the view rather than restated, because the two must be
     * exact complements: a combination both claimed would pan and marquee at once, and one
     * neither claimed would make the drag do nothing at all. A test covers every combination of
     * the four inputs; neither call site can be tested.
     *
     * <p>The middle and right buttons always pan, which is mxGraph's own convention and the one
     * every canvas application shares. Since 1.66.0 the context menu no longer opens at the end
     * of a right-drag.
     *
     * <p>That last paragraph was written in 1.66.0 and was not true until now: the right button
     * fell through to {@code mxGraphComponent.isPanningEvent}, which in 4.2.2 is literally
     * {@code event.isShiftDown() && event.isControlDown()}, so a right-drag panned only with both
     * modifiers held. The context menu had already been taught to stand aside for a right-drag,
     * so the gesture it was standing aside for did nothing. Named explicitly here instead, and
     * the fall-through is kept so Shift+Ctrl still pans whatever the button.
     */
    @Override
    public boolean isPanningEvent(java.awt.event.MouseEvent event) {
        if (event == null) {
            return false;
        }
        if (javax.swing.SwingUtilities.isMiddleMouseButton(event)
                || javax.swing.SwingUtilities.isRightMouseButton(event)) {
            return true;
        }
        if (javax.swing.SwingUtilities.isLeftMouseButton(event)) {
            return CanvasGesture.leftDragPans(gesture, spaceHeld,
                    event.isShiftDown() || event.isControlDown(), isOnSomethingToDrag(event));
        }
        return super.isPanningEvent(event);
    }

    /** How much of a frame's top is its title, which is where a frame is taken to move it. */
    static final double FRAME_TITLE_BAND = 40;

    /**
     * Whether a press here lands on something a drag would move: a term, an edge, a note, or a
     * frame's title - and not the empty inside of a frame.
     *
     * <p>Found by a code review before a user study: an imported pattern's frame fills the
     * window after the import, and the guide's next words are "drag the board to move it". The
     * drag took the frame, every class in it went along, and the board stopped arranging itself
     * from then on, because a move by hand had been made. The inside of a frame is board.
     */
    public boolean isOnSomethingToDrag(java.awt.event.MouseEvent event) {
        Object cell = getCellAt(event.getX(), event.getY());
        if (cell == null) {
            return false;
        }
        return !isInsideAFrameBelowItsTitle(cell, event.getY());
    }

    /**
     * A frame's name is edited from its title only. A double-click on the empty inside of a frame
     * is a double-click on board - a new class there - as a single click and a drag there already
     * are: a tester typed a class name into what turned out to be the frame's title.
     */
    @Override
    public void startEditingAtCell(Object cell, java.util.EventObject event) {
        if (event instanceof java.awt.event.MouseEvent
                && isInsideAFrameBelowItsTitle(cell, ((java.awt.event.MouseEvent) event).getY())) {
            return;
        }
        super.startEditingAtCell(cell, event);
    }

    private boolean isInsideAFrameBelowItsTitle(Object cell, int y) {
        if (!(cell instanceof com.mxgraph.model.mxCell)) {
            return false;
        }
        String id = ((com.mxgraph.model.mxCell) cell).getId();
        if (id == null || !id.startsWith(SchemaGraph.FRAME_ID_PREFIX)) {
            return false;
        }
        com.mxgraph.view.mxCellState state = graph.getView().getState(cell);
        return state != null && y > state.getY() + FRAME_TITLE_BAND * graph.getView().getScale();
    }

    /**
     * The drag handler, with alignment guides.
     *
     * <p>Called from the superclass constructor, so it must not read this class's fields - the
     * same constraint {@link #createGraphControl()} documents.
     */
    @Override
    protected com.mxgraph.swing.handler.mxGraphHandler createGraphHandler() {
        return new GuideGraphHandler(this);
    }

    /**
     * The panning handler, taught not to throw the selection away.
     *
     * <p>The library's own handler consumes a release only when the press and the release are
     * significantly apart <em>in the graph control's coordinates</em>, and a pan ends with the
     * cursor over the control pixel it started on, because the board moved underneath it. So the
     * release was never consumed, {@code mxGraphHandler.mouseReleased} ran next - it is guarded
     * only by {@code !isConsumed} - and cleared the selection. Measured: one cell selected before
     * a 100px pan, none after; and because the view pushes the canvas selection into Protege's
     * {@code OWLSelectionModel}, panning also reset the selected entity, which is the opposite of
     * what the other half of this canvas is for.
     *
     * <p>The fix is to measure the gesture in a frame that does not move while it happens. This
     * component does not move; the control inside it does. {@link CanvasPan#movedFarEnough} is the
     * comparison, so it can be tested - none of this class can be, because
     * {@code mxGraphHandler} builds a {@code java.awt.dnd.DragSource} and that throws
     * {@code HeadlessException}.
     *
     * <p>Called from the superclass constructor, like {@link #createGraphHandler()}, so the
     * handler must not read this class's fields. It reads none: {@code getTolerance()} is the
     * superclass's and {@link CanvasPan} is static.
     */
    @Override
    protected com.mxgraph.swing.handler.mxPanningHandler createPanningHandler() {
        return new com.mxgraph.swing.handler.mxPanningHandler(this) {
            private static final long serialVersionUID = 1L;

            private transient java.awt.Point pressedAt;

            /** Sent only while no button is down: a release a dialog took is known from it. */
            @Override
            public void mouseMoved(java.awt.event.MouseEvent event) {
                pressed = false;
                super.mouseMoved(event);
            }

            @Override
            public void mousePressed(java.awt.event.MouseEvent event) {
                pressed = true;
                // ONLY WHEN THIS PRESS ACTUALLY STARTED A PAN. The first version recorded every
                // press and then consumed any release that had travelled, which ate the release
                // of a NODE DRAG and of a RUBBERBAND - and mxGraphHandler.mouseReleased, which
                // is what applies a move and a marquee selection, is guarded by !isConsumed. So
                // a dragged node snapped back and a dragged selection never took: "I cannot move
                // the items" and "select is not working", both from one missing condition.
                //
                // isPanningEvent is the library's own predicate and already answers false over a
                // cell and false for a marquee, so it is exactly the set of gestures whose
                // release this handler has any business consuming.
                pressedAt = CollaborativeGraphComponent.this.isPanningEvent(event)
                        ? inThisComponent(event)
                        : null;
                super.mousePressed(event);
            }

            @Override
            public void mouseReleased(java.awt.event.MouseEvent event) {
                pressed = false;
                java.awt.Point now = inThisComponent(event);
                if (pressedAt != null && now != null && CanvasPan.movedFarEnough(
                        pressedAt.x, pressedAt.y, now.x, now.y, getTolerance())) {
                    // Before super, which is where the library would have decided the same thing
                    // and got it wrong, and before the drag handler, which is registered after
                    // this one and reads isConsumed.
                    event.consume();
                }
                pressedAt = null;
                super.mouseReleased(event);
            }
        };
    }

    /**
     * A mouse event's point in this component's coordinates, or null if it cannot be converted.
     *
     * <p>Not {@code getLocationOnScreen}: that throws {@code IllegalComponentStateException} for a
     * component that is not showing, which is every synthetic event in a test and every event
     * during construction.
     */
    private java.awt.Point inThisComponent(java.awt.event.MouseEvent event) {
        if (event == null || event.getComponent() == null) {
            return null;
        }
        return javax.swing.SwingUtilities.convertPoint(
                event.getComponent(), event.getPoint(), this);
    }

    /** The guides the drag handler currently wants drawn, or none. */
    /**
     * Draws the pinned cards, if the graph can say what they should contain.
     *
     * <p>Only a {@link SchemaGraph} holds the tooltips, and the component is constructed against
     * a plain {@code mxGraph} in tests, so this asks rather than assumes.
     */
    private void paintPins(Graphics2D graphics) {
        if (pins.isEmpty() || !(getGraph() instanceof SchemaGraph)) {
            return;
        }
        PinnedTooltipLayer.paint(graphics, getGraph(),
                pins.cards(((SchemaGraph) getGraph()).tooltips()), getViewport().getViewRect());
    }

    private java.util.List<AlignmentGuides.Guide> activeGuides() {
        com.mxgraph.swing.handler.mxGraphHandler handler = getGraphHandler();
        return handler instanceof GuideGraphHandler
                ? ((GuideGraphHandler) handler).getGuides()
                : java.util.Collections.<AlignmentGuides.Guide>emptyList();
    }

    /**
     * Alt does not force a marquee here.
     *
     * <p>Alt is the library's "ignore the grid this once" modifier - {@code isGridEnabledEvent} is
     * exactly {@code !isAltDown} - and the library's own default hands the same key to a forced
     * marquee. Both cannot be true. {@code mxGraphHandler.mousePressed} returns before it looks for
     * a cell when a marquee is forced, and this canvas's rubberband only starts on Ctrl or Shift, so
     * Alt+drag reached neither handler and did nothing at all.
     */
    @Override
    public boolean isForceMarqueeEvent(java.awt.event.MouseEvent event) {
        return false;
    }

    /**
     * Shift adds to the selection, as it does on every board.
     *
     * <p>{@code mxGraphComponent.isToggleEvent} knows only Ctrl, so Shift+click and Shift+drag threw
     * away whatever was already selected - while {@code installSelection}'s own comment says Shift
     * starts an additive rubberband. {@code selectCellsForEvent} is the single branch point for both
     * gestures, so this one override fixes both.
     */
    @Override
    public boolean isToggleEvent(java.awt.event.MouseEvent event) {
        return event != null && (event.isShiftDown() || super.isToggleEvent(event));
    }

    @Override
    protected mxGraphComponent.mxGraphControl createGraphControl() {
        // An inner class of mxGraphComponent, so the enclosing instance is implicit - passing
        // `this` explicitly does not compile.
        return new mxGraphControl() {
            private static final long serialVersionUID = 1L;

            /** A card over the board, not the look and feel's pale box that hid boxes (J3). */
            @Override
            public javax.swing.JToolTip createToolTip() {
                return new BoardToolTip(this);
            }

            /**
             * A filled frame first, then the lines, then the boxes (1.159.0): JGraphX draws the
             * lines before every other cell, a frame among them, and Cards' white panel hid the
             * lines inside it. See {@link SchemaGraph#isFilledFrame}.
             */
            @Override
            protected void drawChildren(Object cell, boolean edges, boolean others) {
                if (!(getGraph() instanceof SchemaGraph) || edges == others) {
                    super.drawChildren(cell, edges, others);
                    return;
                }
                SchemaGraph board = (SchemaGraph) getGraph();
                com.mxgraph.model.mxIGraphModel model = board.getModel();
                int count = model.getChildCount(cell);
                if (edges) {
                    for (int i = 0; i < count; i++) {
                        Object child = model.getChildAt(cell, i);
                        if (board.isFilledFrame(child)) {
                            drawCell(canvas, child);
                        }
                    }
                    super.drawChildren(cell, true, false);
                } else {
                    for (int i = 0; i < count; i++) {
                        Object child = model.getChildAt(cell, i);
                        if (!model.isEdge(child) && !board.isFilledFrame(child)) {
                            drawCell(canvas, child);
                        }
                    }
                }
            }

            @Override
            public void paint(Graphics graphics) {
                super.paint(graphics);
                // Badges under the cursors, so a peer's ring and label are never hidden behind one.
                NoteBadgeLayer.paint((Graphics2D) graphics, getGraph());
                // Read here rather than in the enclosing constructor: this runs later, once the
                // field exists.
                PeerCursorLayer.paint((Graphics2D) graphics, getGraph(), cursors,
                        System.currentTimeMillis());
                // Above the badges and cursors: a pinned card is something the reader opened and
                // is reading, so nothing on the board should cover it.
                paintPins((Graphics2D) graphics);
                // Last, so a guide is never hidden behind a node, a badge or a cursor. It is
                // chrome for the duration of a drag and has to be readable over whatever it
                // crosses.
                GuideLayer.paint((Graphics2D) graphics, activeGuides());
            }
        };
    }

    /** Who keeps a label's place when one is dropped on the board (1.157.0, H6). */
    public interface LabelDrop {
        void dropped(String line, double x, double y);
    }

    private LabelDrop labelDrop;

    /** Hands each label dropped on the board, and where, to {@code keeper}. */
    public void whenALabelIsDropped(LabelDrop keeper) {
        labelDrop = keeper;
    }

    /**
     * A line's handler whose label, dragged and dropped, is handed on (1.157.0, H6). JGraphX wrote
     * an offset into the line's geometry, and the board, which draws each label where its router
     * placed it, would have drawn it back there.
     *
     * <p>Both of JGraphX's line handlers: it gives a loop, and a line drawn as an elbow, its elbow
     * handler. Task 31's hand check dragged the label of "\u2200 continuant part of" on continuant,
     * the maintainer's own case, and it went back.
     */
    @Override
    public com.mxgraph.swing.handler.mxCellHandler createHandler(
            com.mxgraph.view.mxCellState state) {
        com.mxgraph.swing.handler.mxCellHandler handler = super.createHandler(state);
        if (handler != null
                && handler.getClass() == com.mxgraph.swing.handler.mxVertexHandler.class) {
            return new RoundSelection(this, state);
        }
        if (handler != null
                && handler.getClass() == com.mxgraph.swing.handler.mxElbowEdgeHandler.class) {
            return new com.mxgraph.swing.handler.mxElbowEdgeHandler(this, state) {
                @Override
                protected void moveLabelTo(com.mxgraph.view.mxCellState line, double x, double y) {
                    dropLabel(line.getCell(), x, y);
                }
            };
        }
        if (handler != null
                && handler.getClass() == com.mxgraph.swing.handler.mxEdgeHandler.class) {
            return new com.mxgraph.swing.handler.mxEdgeHandler(this, state) {
                @Override
                protected void moveLabelTo(com.mxgraph.view.mxCellState line, double x, double y) {
                    dropLabel(line.getCell(), x, y);
                }
            };
        }
        return handler;
    }

    /**
     * A box's handler that outlines it in its own shape (1.160.0, M8): JGraphX's drew the bounding
     * rectangle, so a rounded box on Cards was selected with square corners. A square box is
     * outlined as before; the handles are JGraphX's.
     */
    private static final class RoundSelection extends com.mxgraph.swing.handler.mxVertexHandler {

        private static final java.awt.Color CLEAR = new java.awt.Color(0, 0, 0, 0);

        /** While JGraphX paints the handles: its rectangle then goes in a clear colour. */
        private boolean handlesOnly;

        RoundSelection(com.mxgraph.swing.mxGraphComponent board,
                com.mxgraph.view.mxCellState state) {
            super(board, state);
        }

        @Override
        public java.awt.Color getSelectionColor() {
            return handlesOnly ? CLEAR : super.getSelectionColor();
        }

        @Override
        public void paint(java.awt.Graphics g) {
            com.mxgraph.view.mxCellState state = getState();
            java.awt.Shape outline = getGraphComponent().getCanvas() instanceof BoardCanvas
                    && state != null && state.getStyle() != null
                    ? ((BoardCanvas) getGraphComponent().getCanvas()).outlineOf(state,
                            state.getStyle())
                    : null;
            if (outline == null || outline instanceof java.awt.geom.Rectangle2D) {
                super.paint(g);
                return;
            }
            java.awt.Graphics2D line = (java.awt.Graphics2D) g.create();
            try {
                line.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,
                        java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
                line.setStroke(getSelectionStroke());
                line.setColor(getSelectionColor());
                line.draw(outline);
            } finally {
                line.dispose();
            }
            handlesOnly = true;
            try {
                super.paint(g);
            } finally {
                handlesOnly = false;
            }
        }
    }

    /** A label dropped at ({@code x}, {@code y}) on this component, handed on on the board. */
    void dropLabel(Object line, double x, double y) {
        if (labelDrop == null || !(line instanceof com.mxgraph.model.mxICell)) {
            return;
        }
        double scale = graph.getView().getScale() <= 0 ? 1 : graph.getView().getScale();
        com.mxgraph.util.mxPoint translate = graph.getView().getTranslate();
        labelDrop.dropped(((com.mxgraph.model.mxICell) line).getId(), x / scale - translate.getX(),
                y / scale - translate.getY());
    }
}

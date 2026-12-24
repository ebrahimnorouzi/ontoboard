package de.fizkarlsruhe.ise.ontoboard.canvas;

import de.fizkarlsruhe.ise.ontoboard.layout.EdgeRouter;
import de.fizkarlsruhe.ise.ontoboard.layout.RouterAccess;
import java.awt.AWTEvent;
import java.awt.EventQueue;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import javax.swing.SwingUtilities;

/**
 * A board whose router routes one line a call, with all the time that line needs, and that says
 * how each routing was asked for: when, with what deadline, on which thread and in which event
 * (1.160.0, T1).
 *
 * <p>So a test of the board's timing sees the board's own decisions - how long a click's routing
 * may take, which slice routes what, where an export waits for the lines - and never how fast the
 * machine is. A click always leaves lines waiting, each slice routes one of them, and every line
 * is routed. With the real router a fast machine routed all of a click's lines within the click,
 * and a test of what waits had nothing waiting; a slow one gave lines up and drew them plain.
 */
final class LineByLineBoard extends SchemaGraph {

    /** One routing, as it was asked for. */
    static final class Routing {
        /** The board's own lines, or the lines a selection shows. */
        final boolean wholeBoard;
        /** {@link EdgeRouter#now()} when it was asked for, on the thread that asked. */
        final long asked;
        /** The deadline it was given, on the same clock. */
        final long deadline;
        final boolean onTheEventThread;
        /** The event being dispatched when it was asked for; null off the event thread. */
        final AWTEvent event;
        /** How many lines it was asked to route; 0 for the board's own, not counted. */
        final int lines;

        Routing(boolean wholeBoard, long deadline, int lines) {
            this.wholeBoard = wholeBoard;
            this.asked = EdgeRouter.now();
            this.deadline = deadline;
            this.onTheEventThread = SwingUtilities.isEventDispatchThread();
            this.event = onTheEventThread ? EventQueue.getCurrentEvent() : null;
            this.lines = lines;
        }

        /** How long it was given, in nanoseconds of {@link EdgeRouter#now()}. */
        long given() {
            return deadline - asked;
        }

        @Override
        public String toString() {
            return (wholeBoard ? "the board" : lines + " shown") + ", given "
                    + given() / 1_000_000 + "ms" + (onTheEventThread ? " on the event thread"
                    : " off the event thread");
        }
    }

    private final List<Routing> routings =
            Collections.synchronizedList(new ArrayList<Routing>());

    /** Every routing since the last {@link #forgetRoutings}, in the order they were asked for. */
    List<Routing> routings() {
        synchronized (routings) {
            return new ArrayList<Routing>(routings);
        }
    }

    void forgetRoutings() {
        routings.clear();
    }

    @Override
    void routeEdges(long deadline, long wallCap) {
        routings.add(new Routing(true, deadline, 0));
        super.routeEdges(deadline, wallCap);
    }

    @Override
    Map<String, EdgeRouter.Route> routeAmong(List<EdgeRouter.Box> boxes,
            List<EdgeRouter.Box> frames, List<EdgeRouter.Box> names, List<EdgeRouter.Link> fixed,
            Map<String, EdgeRouter.Route> routed, List<EdgeRouter.Link> links, long deadline,
            Collection<String> noWay) {
        routings.add(new Routing(false, deadline, links.size()));
        return RouterAccess.firstAmong(boxes, frames, names, fixed, routed, links, noWay);
    }
}

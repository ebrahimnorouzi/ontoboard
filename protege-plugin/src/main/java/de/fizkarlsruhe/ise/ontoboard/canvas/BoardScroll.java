package de.fizkarlsruhe.ise.ontoboard.canvas;

import java.awt.Point;

/**
 * Where the board's view goes next, when the wheel's steps come faster than Swing settles them
 * (1.159.0, N11).
 *
 * <p><b>Why.</b> A trackpad sends dozens of wheel events a second, and since 1.159.0 a pinch,
 * Cmd + scroll or Ctrl + scroll zooms by each one's share. A zoom about the pointer can set the
 * view's position only after mxGraph has finished, in an {@code invokeLater}
 * ({@code mxGraphComponent.zoomTo} defers its own scrollbar work the same way). A second step
 * that arrives before the first one's position is set reads the view where it was before the
 * first, so the first step's move is lost and the point under the pointer slides away. So each
 * zoom plans from the last one's plan while that one waits, and every waiting zoom sets the
 * latest plan. A move made meanwhile joins the plan: set at once, it would be overwritten.
 *
 * <p>Moves smaller than a pixel are kept and added to the next, so a slow swipe moves the board
 * as far as the fingers went. At an edge of the board what was left is dropped.
 *
 * <p>No Swing here, as in {@link CanvasPan}: the caller reads and sets the viewport, and says how
 * far the view can go - its position stays within {@code 0..max} on each axis.
 */
public final class BoardScroll {

    private double plannedX;
    private double plannedY;
    /** Zooms whose position is still to be set. */
    private int waiting;
    private double restX;
    private double restY;

    /**
     * Plans a zoom by {@code ratio} that keeps the board's point at {@code inPort} where it is on
     * screen: from {@code current}, the view's position now, or from the plan still waiting. Each
     * zoom is answered by one {@link #settle}.
     */
    public void zoom(Point current, Point inPort, double ratio) {
        double fromX = waiting > 0 ? plannedX : current.x;
        double fromY = waiting > 0 ? plannedY : current.y;
        plannedX = (fromX + inPort.x) * ratio - inPort.x;
        plannedY = (fromY + inPort.y) * ratio - inPort.y;
        waiting++;
    }

    /** Whether a zoom's position is still to be set. */
    public boolean waiting() {
        return waiting > 0;
    }

    /**
     * The position a waiting zoom sets now, inside the board: the latest plan, so that a zoom
     * whose turn comes after a later one has planned does not take the view back. Null when no
     * zoom waits.
     */
    public Point settle(int maxX, int maxY) {
        if (waiting == 0) {
            return null;
        }
        waiting--;
        return inside(plannedX, plannedY, maxX, maxY);
    }

    /**
     * Moves the view by {@code dx}, {@code dy} pixels: the position to set now, or null while a
     * zoom waits - the move is then part of the position that zoom sets.
     */
    public Point move(Point current, double dx, double dy, int maxX, int maxY) {
        if (waiting > 0) {
            plannedX += dx;
            plannedY += dy;
            return null;
        }
        double x = current.x + restX + dx;
        double y = current.y + restY + dy;
        Point to = inside(x, y, maxX, maxY);
        restX = x < 0 || x > maxX ? 0 : x - to.x;
        restY = y < 0 || y > maxY ? 0 : y - to.y;
        return to;
    }

    private static Point inside(double x, double y, int maxX, int maxY) {
        return new Point((int) Math.max(0, Math.min(Math.round(x), Math.max(0, maxX))),
                (int) Math.max(0, Math.min(Math.round(y), Math.max(0, maxY))));
    }
}

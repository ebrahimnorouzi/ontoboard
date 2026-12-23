package de.fizkarlsruhe.ise.ontoboard.canvas;

import java.awt.Rectangle;
import java.util.List;

/**
 * Where to put a node that has no saved position, so it does not land on one that has.
 *
 * <p><b>Why terms were stacking.</b> {@code SchemaGraph.render} laid every unpositioned node in
 * one row from (40,40), stepping right, and that row was computed without looking at the nodes
 * that <em>did</em> have a stored position. On a board anybody had arranged, the first saved node
 * is usually near the top left - so a newly added term, and every derived node the projection
 * mints (a datatype, a class expression, a property chain), was placed exactly on top of it. The
 * row also ran off to the right for ever, so adding thirty terms put them in a line a reader had
 * to pan along.
 *
 * <p>So a slot is searched for instead of counted out: the first one on a lattice that touches
 * nothing already placed. Deterministic - the same board gives the same arrangement every time,
 * which matters because a render happens after every edit anywhere in Prot&eacute;g&eacute; and a
 * board that reshuffled itself each time would be unusable.
 *
 * <p>No Swing and no mxGraph here, for the same reason as {@link CanvasGesture} and
 * {@link CanvasPan}: this is arithmetic, it is wrong in ways a unit test catches, and the class
 * that calls it cannot be built in a headless test.
 */
public final class CanvasPlacement {

    /** Clear space left between two boxes, so they read as separate rather than merely not equal. */
    public static final int GAP = 40;

    /** Where the first slot sits, matching the margin the board has always used. */
    public static final int ORIGIN = 40;

    /**
     * How many slots a row holds before the search moves down.
     *
     * <p>A row rather than a square because a diagram is read left to right, and ten because a
     * board of a hundred new terms then forms a block that fits a screen at a readable zoom
     * instead of a line four thousand pixels long.
     */
    public static final int COLUMNS = 10;

    private CanvasPlacement() {
    }

    /**
     * The first lattice slot of this size that touches nothing in {@code taken}.
     *
     * <p>The caller adds each returned slot to {@code taken} before asking again, so a run of
     * unpositioned nodes fills the board instead of stacking in one place.
     *
     * @param taken  every box already on the board, saved or just placed; may be empty
     * @param width  the width of the box to place
     * @param height its height
     * @return the top-left corner of a free slot
     */
    public static java.awt.Point freeSlot(List<Rectangle> taken, int width, int height) {
        int stepX = Math.max(1, width + GAP);
        int stepY = Math.max(1, height + GAP);
        for (int row = 0; row < 10000; row++) {
            for (int column = 0; column < COLUMNS; column++) {
                int x = ORIGIN + column * stepX;
                int y = ORIGIN + row * stepY;
                if (isFree(taken, new Rectangle(x, y, width, height))) {
                    return new java.awt.Point(x, y);
                }
            }
        }
        // Ten thousand rows is a hundred thousand slots. Reaching the end means something is
        // very wrong upstream, and a position is still better than an exception.
        return new java.awt.Point(ORIGIN, ORIGIN);
    }

    /**
     * Whether a box can go here without touching anything.
     *
     * <p>Grown by the gap on every side before the test, so "free" means visibly clear rather
     * than one pixel apart - two boxes sharing an edge read as one wide box.
     */
    public static boolean isFree(List<Rectangle> taken, Rectangle slot) {
        Rectangle padded = padded(slot);
        for (Rectangle already : taken) {
            if (already.intersects(padded)) {
                return false;
            }
        }
        return true;
    }

    /** A box grown by half the gap on every side, as {@link #isFree} measures it. */
    private static Rectangle padded(Rectangle slot) {
        return new Rectangle(slot.x - GAP / 2, slot.y - GAP / 2, slot.width + GAP,
                slot.height + GAP);
    }

    /**
     * The first free place under a box, as a subclass stands under its parent: indented, below
     * it, and further down while that touches something (N10, 1.158.0). Null when nothing is free
     * within 8,000 px.
     *
     * <p>A frame the anchor stands in - its middle inside the frame, as the view says which frame
     * a term stands in - is where the new box goes (1.159.0, Task 8): every frame counted as taken,
     * so a subclass proposed under a class in a pattern's frame was drawn below the whole frame, far
     * from its parent. It goes wholly in such a frame or, with no room there, wholly out of it,
     * never across its edge, where it would be in the frame for one reader and out of it for
     * another. Every other frame is kept clear of, as a box is.
     *
     * @param taken  the boxes on the board, saved or just placed; not the frames
     * @param frames the frames on the board
     */
    public static java.awt.Point below(List<Rectangle> taken, List<Rectangle> frames,
            Rectangle anchor, int width, int height) {
        List<Rectangle> clearOf = new java.util.ArrayList<Rectangle>(taken);
        List<Rectangle> holding = new java.util.ArrayList<Rectangle>();
        for (Rectangle frame : frames) {
            (frame.contains(anchor.getCenterX(), anchor.getCenterY()) ? holding : clearOf)
                    .add(frame);
        }
        int x = anchor.x + (int) de.fizkarlsruhe.ise.ontoboard.layout.HierarchyColumns.INDENT;
        int y = anchor.y + anchor.height
                + (int) de.fizkarlsruhe.ise.ontoboard.layout.HierarchyColumns.UNDER;
        for (int step = 0; step < 400; step++) {
            Rectangle slot = new Rectangle(x, y + step * 20, width, height);
            if (isFree(clearOf, slot) && whollyInOrOut(holding, slot)) {
                return slot.getLocation();
            }
        }
        return null;
    }

    /** Whether a box, with half a gap round it, is wholly in or wholly out of each frame. */
    private static boolean whollyInOrOut(List<Rectangle> frames, Rectangle slot) {
        Rectangle padded = padded(slot);
        for (Rectangle frame : frames) {
            if (!frame.contains(padded) && frame.intersects(padded)) {
                return false;
            }
        }
        return true;
    }
}

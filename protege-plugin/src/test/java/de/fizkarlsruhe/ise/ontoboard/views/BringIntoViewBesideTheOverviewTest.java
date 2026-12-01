package de.fizkarlsruhe.ise.ontoboard.views;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Dimension;
import java.awt.Point;
import java.awt.Rectangle;
import java.util.Collections;
import org.junit.jupiter.api.Test;

/**
 * A5 (1.156.0): a term the board brought into view was centred in the whole window, and in a
 * small one (1024 x 733 in the 1.155.0 walk) the Overview, which floats over the board's
 * bottom-right corner, covered part of it. The board now brings things into the part of the
 * window nothing floats over: the viewport minus the open Overview and the open properties
 * panel.
 */
class BringIntoViewBesideTheOverviewTest {

    private static final Dimension PORT = new Dimension(1024, 733);
    /** The zoom cluster under the Overview, whose height places the Overview above it. */
    private static final Dimension ZOOM = new Dimension(180, 34);
    private static final Dimension BOARD = new Dimension(6000, 4000);

    private static Rectangle overview() {
        return SchemaCanvasView.overviewBounds(PORT.width, PORT.height, ZOOM,
                SchemaCanvasView.OVERVIEW_SIZE);
    }

    /** Where a box of the board is in the window, with the window's top-left at {@code at}. */
    private static Rectangle shown(Rectangle box, Point at) {
        return new Rectangle(box.x - at.x, box.y - at.y, box.width, box.height);
    }

    @Test
    void aTermBroughtIntoViewIsNotUnderTheOverview() {
        Rectangle overview = overview();
        // Relate brings both ends into view: here 700 x 300 of board.
        Rectangle ends = new Rectangle(2400, 1600, 700, 300);
        assertTrue(shown(ends, SchemaCanvasView.centredIn(ends, new Rectangle(PORT), PORT, BOARD))
                .intersects(overview), "centred in the whole window, the Overview covers an end");

        Point at = SchemaCanvasView.centredIn(ends, SchemaCanvasView.freeArea(new Rectangle(PORT),
                Collections.singletonList(overview), ends.getSize()), PORT, BOARD);

        assertFalse(shown(ends, at).intersects(overview), shown(ends, at) + " under " + overview);
        assertTrue(new Rectangle(PORT).contains(shown(ends, at)), "and wholly in the window");
    }

    /** Too wide for the part beside the Overview, a box goes above it instead. */
    @Test
    void aWideBoxKeepsAboveTheOverview() {
        Rectangle overview = overview();
        Rectangle wide = new Rectangle(2400, 1600, 900, 200);

        Point at = SchemaCanvasView.centredIn(wide, SchemaCanvasView.freeArea(new Rectangle(PORT),
                Collections.singletonList(overview), wide.getSize()), PORT, BOARD);

        assertFalse(shown(wide, at).intersects(overview), shown(wide, at) + " under " + overview);
        assertTrue(new Rectangle(PORT).contains(shown(wide, at)));
    }

    /** The properties panel, open down the right edge, is kept clear of as well. */
    @Test
    void theOpenPropertiesPanelIsKeptClearOfToo() {
        Rectangle panel = new Rectangle(PORT.width - 12 - 260, 12, 260, PORT.height - 12 - 34 - 8 - 12);
        Rectangle term = new Rectangle(3000, 2000, 600, 120);
        assertTrue(shown(term, SchemaCanvasView.centredIn(term, new Rectangle(PORT), PORT, BOARD))
                .intersects(panel), "centred in the whole window, the panel covers its end");

        Point at = SchemaCanvasView.centredIn(term, SchemaCanvasView.freeArea(new Rectangle(PORT),
                Collections.singletonList(panel), term.getSize()), PORT, BOARD);

        assertFalse(shown(term, at).intersects(panel), shown(term, at) + " under " + panel);
    }

    /**
     * The reveal path - a property's arrows, a term chosen in Protégé - moves nothing while one
     * of its cells is in sight, so a reader checking what they look at does not have it slide
     * away. A cell under the Overview is not in sight: it is moved.
     */
    @Test
    void aCellUnderTheOverviewIsMoved() {
        Rectangle overview = overview();
        Point at = new Point(1000, 500);
        Rectangle view = new Rectangle(at, PORT);
        Rectangle free = SchemaCanvasView.freeArea(new Rectangle(PORT),
                Collections.singletonList(overview), null);
        Rectangle under = new Rectangle(at.x + overview.x + 30, at.y + overview.y + 40, 120, 40);
        Rectangle beside = new Rectangle(at.x + 200, at.y + 150, 120, 40);

        assertFalse(SchemaCanvasView.inSight(under, view, free), "under the Overview");
        assertTrue(SchemaCanvasView.inSight(beside, view, free), "in sight: nothing moves");
        assertFalse(SchemaCanvasView.inSight(new Rectangle(at.x - 400, at.y, 120, 40), view, free),
                "off to the left");
    }

    /** A frame brought into view at its corner lands clear of the Overview too. */
    @Test
    void aFrameBroughtToItsCornerKeepsClearOfTheOverview() {
        Rectangle overview = overview();
        Rectangle free = SchemaCanvasView.freeArea(new Rectangle(PORT),
                Collections.singletonList(overview), null);
        Point at = new Point(0, 0);
        Rectangle corner = new Rectangle(1500, 1100, 400, 300);

        Point moved = SchemaCanvasView.shownWithin(corner, free, at, PORT, BOARD);

        assertFalse(shown(corner, moved).intersects(overview), shown(corner, moved) + "");
        assertTrue(free.contains(shown(corner, moved)), shown(corner, moved) + " in " + free);
        Rectangle inView = new Rectangle(100, 100, 200, 100);
        assertEquals(at, SchemaCanvasView.shownWithin(inView, free, at, PORT, BOARD),
                "already clear: nothing moves");
    }
}

package de.fizkarlsruhe.ise.ontoboard.canvas;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Point;

import org.junit.jupiter.api.Test;

/**
 * Where the board's view goes when the wheel's steps come faster than Swing settles them
 * (1.159.0, N11): a trackpad sends dozens of steps a second, and a zoom about the pointer sets
 * the view only after mxGraph has finished.
 */
class BoardScrollTest {

    @Test
    void aZoomAboutThePointerKeepsThatPointStill() {
        BoardScroll scroll = new BoardScroll();
        // The board's point under the pointer is at 300,150 and at 600,300 after a zoom by 2,
        // so the view starts at 400,200 for the pointer to stay on it.
        scroll.zoom(new Point(100, 50), new Point(200, 100), 2.0);
        assertTrue(scroll.waiting());
        assertEquals(new Point(400, 200), scroll.settle(10000, 10000));
        assertFalse(scroll.waiting());
    }

    @Test
    void aSecondZoomBeforeTheFirstIsSetPlansFromTheFirst() {
        BoardScroll scroll = new BoardScroll();
        Point view = new Point(100, 50);
        Point pointer = new Point(200, 100);
        scroll.zoom(view, pointer, 2.0);
        // Swing has not set the first zoom's view yet, so the view still reads where it was.
        scroll.zoom(view, pointer, 2.0);
        // As one zoom by 4: (100 + 200) * 4 - 200 and (50 + 100) * 4 - 100.
        assertEquals(new Point(1000, 500), scroll.settle(10000, 10000));
        assertEquals(new Point(1000, 500), scroll.settle(10000, 10000));
        assertFalse(scroll.waiting());
    }

    @Test
    void aZoomsPositionIsKeptInsideTheBoard() {
        BoardScroll scroll = new BoardScroll();
        scroll.zoom(new Point(0, 0), new Point(200, 100), 0.5);
        assertEquals(new Point(0, 0), scroll.settle(500, 500));
        scroll.zoom(new Point(400, 400), new Point(0, 0), 4.0);
        assertEquals(new Point(500, 500), scroll.settle(500, 500));
    }

    @Test
    void aMoveWhileAZoomWaitsJoinsTheZoom() {
        BoardScroll scroll = new BoardScroll();
        scroll.zoom(new Point(100, 50), new Point(200, 100), 2.0);
        // Set now, it would be overwritten when the zoom's view is set: so it waits with it.
        assertNull(scroll.move(new Point(100, 50), 30, -20, 10000, 10000));
        assertEquals(new Point(430, 180), scroll.settle(10000, 10000));
    }

    @Test
    void movesSmallerThanAPixelAddUp() {
        BoardScroll scroll = new BoardScroll();
        Point view = new Point(10, 10);
        for (int i = 0; i < 10; i++) {
            view = scroll.move(view, 0.3, 0.6, 1000, 1000);
        }
        assertEquals(new Point(13, 16), view);
    }

    @Test
    void aMoveStopsAtTheEdgeAndForgetsWhatWasLeft() {
        BoardScroll scroll = new BoardScroll();
        Point view = scroll.move(new Point(5, 5), -20.4, 0, 1000, 1000);
        assertEquals(new Point(0, 5), view);
        assertEquals(new Point(1, 5), scroll.move(view, 1.0, 0, 1000, 1000));
        assertEquals(new Point(1000, 5), scroll.move(view, 5000, 0, 1000, 1000));
    }
}

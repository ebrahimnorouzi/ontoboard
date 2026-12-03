package de.fizkarlsruhe.ise.ontoboard.layout;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;
import org.junit.jupiter.api.Test;

/** A label's place somebody chose: held while the line's two ends stay, dropped when one moves. */
class LabelPlacesTest {

    private static final double[] ENDS = {40, 40, 160, 60, 440, 40, 160, 60};

    @Test
    void aPlaceHoldsWhileBothEndsStay() {
        CanvasLayout board = new CanvasLayout();
        LabelPlaces.keep(board, "rel|1", 240, 130, ENDS);

        CanvasLayout.LabelLayout kept = LabelPlaces.kept(board.labels, "rel|1", ENDS.clone());

        assertEquals(240, kept.x, 1e-9);
        assertEquals(130, kept.y, 1e-9);
    }

    @Test
    void movingAnEndDropsTheKeptPlace() {
        CanvasLayout board = new CanvasLayout();
        LabelPlaces.keep(board, "rel|1", 240, 130, ENDS);
        double[] moved = ENDS.clone();
        moved[4] = 600;

        assertNull(LabelPlaces.kept(board.labels, "rel|1", moved));
        assertEquals(1, LabelPlaces.dropMoved(board, Collections.singletonMap("rel|1", moved)));
        assertTrue(board.labels.isEmpty());
    }

    @Test
    void aLineGoneDropsItsPlace() {
        CanvasLayout board = new CanvasLayout();
        LabelPlaces.keep(board, "rel|1", 240, 130, ENDS);

        assertEquals(1, LabelPlaces.dropMoved(board, Collections.<String, double[]>emptyMap()));
        assertTrue(board.labels.isEmpty());
    }
}

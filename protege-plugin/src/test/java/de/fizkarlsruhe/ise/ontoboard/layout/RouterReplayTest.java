package de.fizkarlsruhe.ise.ontoboard.layout;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/** A route rebuilt as the board draws it (1.156.0). */
class RouterReplayTest {

    /**
     * The usual ends, as one of basicplan's lines was drawn: on the side each box's nearest bend
     * faces, under that bend, and 3px short of the target.
     */
    @Test
    void aLineEndsOnTheSideOfItsBoxesItsBendsFace() {
        EdgeRouter.Box from = new EdgeRouter.Box("from", 1460, 140, 180, 40);
        EdgeRouter.Box to = new EdgeRouter.Box("to", 460, 140, 220, 60);
        List<double[]> bends = Arrays.asList(new double[] {1470, 120}, new double[] {1470, 110},
                new double[] {670, 110}, new double[] {670, 120});

        double[][] line = RouterReplay.drawn(from, bends, to, 3);

        assertArrayEquals(new double[] {1470, 140}, line[0], 1e-9);
        assertArrayEquals(new double[] {670, 137}, line[line.length - 1], 1e-9);
    }

    /**
     * A subclass line whose last bend is inside its superclass - basicplan's, on a board one test
     * run drew (the imports it fetched decide the board) - ends where JGraphX ends it, at
     * 322.64..., 2.6px under the class. Clamping the bend to the box put it at 316, and the check
     * that every drawn line is rebuilt to the pixel said so.
     */
    @Test
    void aLineWhoseLastBendIsInsideItsTargetEndsWhereJGraphXEndsIt() {
        EdgeRouter.Box from = new EdgeRouter.Box("parameter:Concept", 460, 320, 180, 40);
        EdgeRouter.Box to = new EdgeRouter.Box("Concept (classification)", 100, 260, 220, 60);
        List<double[]> bends = Arrays.asList(new double[] {440, 340}, new double[] {440, 316},
                new double[] {120, 316});

        double[][] line = RouterReplay.drawn(from, bends, to, 3);

        assertArrayEquals(new double[] {460, 340}, line[0]);
        assertArrayEquals(new double[] {120, 322.64444444444445}, line[line.length - 1], 1e-9);
    }
}

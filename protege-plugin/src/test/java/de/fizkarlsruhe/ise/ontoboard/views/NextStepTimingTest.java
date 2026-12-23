package de.fizkarlsruhe.ise.ontoboard.views;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

/**
 * E1 (1.159.0, M2 and M4): the no-model column works out the project's next step only while it
 * shows, and a step worked out for one ontology never lands in another.
 */
class NextStepTimingTest {

    /** Hidden, the step is owed and not worked out; shown, it is worked out once. */
    @Test
    void theStepIsWorkedOutOnlyWhenTheColumnShows() {
        NextStepTiming timing = new NextStepTiming();
        boolean hidden = timing.due(true, false);
        boolean owed = timing.owed();
        boolean shown = timing.due(true, true);
        boolean again = timing.due(true, true);
        timing.again();
        boolean afterASave = timing.due(true, true);
        assertAll(
                () -> assertFalse(hidden, "not while hidden"),
                () -> assertTrue(owed, "but owed"),
                () -> assertTrue(shown, "worked out once it shows"),
                () -> assertFalse(again, "and not at every refresh"),
                () -> assertTrue(afterASave, "again after a save or another ontology"));
    }

    /** With a model set up no step is owed; without one again, it is worked out. */
    @Test
    void aModelSetUpOwesNoStep() {
        NextStepTiming timing = new NextStepTiming();
        boolean withModel = timing.due(false, true);
        boolean owed = timing.owed();
        boolean withoutAgain = timing.due(true, true);
        assertAll(
                () -> assertFalse(withModel),
                () -> assertFalse(owed),
                () -> assertTrue(withoutAgain, "no model again: worked out"));
    }

    /** A state worked out for one ontology is dropped once another is active. */
    @Test
    void aStateForAnotherOntologyIsDropped() {
        Object first = new Object();
        Object second = new Object();
        Object[] active = {first};
        List<String> got = new ArrayList<String>();
        Consumer<String> forFirst = NextStepTiming.onlyFor(() -> active[0], first, got::add);
        active[0] = second;
        forFirst.accept("the first one's step");
        NextStepTiming.<String>onlyFor(() -> active[0], second, got::add)
                .accept("the second one's step");
        assertEquals(Arrays.asList("the second one's step"), got);
    }
}

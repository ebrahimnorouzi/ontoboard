package de.fizkarlsruhe.ise.ontoboard.views;

import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * When the no-model column works out the project's next step (E1, 1.159.0). Working it out asks
 * every test of the project, so it is done once - when the column comes up, another ontology is
 * shown, the ontology is saved - and only while the column shows: hidden, the step is owed until
 * it does (M4). A step worked out for one ontology never lands in another (M2).
 */
final class NextStepTiming {

    /** Whether the step on screen was worked out since it was last out of date. */
    private boolean worked;
    /** Whether a step waits for the column to show. */
    private boolean owed;

    /**
     * Whether to work the step out now.
     *
     * @param setup whether the column asks to set up a model: only then is a step shown
     * @param showing whether the column is on screen
     */
    boolean due(boolean setup, boolean showing) {
        if (!setup) {
            worked = false;
            owed = false;
            return false;
        }
        if (worked) {
            return false;
        }
        if (!showing) {
            owed = true;
            return false;
        }
        worked = true;
        owed = false;
        return true;
    }

    /** Whether a step waits for the column to show. */
    boolean owed() {
        return owed;
    }

    /** The step on screen is out of date: another ontology is shown, or the ontology saved. */
    void again() {
        worked = false;
    }

    /** {@code then}, given a state only while {@code asked} is still what is shown. */
    static <T> Consumer<T> onlyFor(Supplier<?> shownNow, Object asked, Consumer<T> then) {
        return onlyFor(shownNow, asked, then, null);
    }

    /**
     * {@code then}, given a state only while {@code asked} is still what {@code shownNow} gives;
     * otherwise {@code otherwise}, if there is one.
     */
    static <T> Consumer<T> onlyFor(final Supplier<?> shownNow, final Object asked,
            final Consumer<T> then, final Runnable otherwise) {
        return state -> {
            if (shownNow.get() == asked) {
                then.accept(state);
            } else if (otherwise != null) {
                otherwise.run();
            }
        };
    }
}

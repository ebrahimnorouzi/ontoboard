package de.fizkarlsruhe.ise.ontoboard.views;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.canvas.CanvasMembership;
import de.fizkarlsruhe.ise.ontoboard.layout.CanvasLayout;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

/**
 * Finding 13 of the 1.156.0 review (N55, 1.157.0): a class chosen from beyond the board goes on it
 * while the relation is asked, so the arrow has two ends there - and comes off again when no
 * relation is made. It stayed, a box nobody asked for.
 */
class RelateCancelledTest {

    private static final String A = "https://example.org/pizzabfo/Pizza";
    private static final String B = "https://example.org/pizzabfo/Topping";

    private static CanvasLayout boardWith(String... iris) {
        CanvasLayout layout = new CanvasLayout();
        layout.onCanvas.addAll(Arrays.asList(iris));
        return layout;
    }

    @Test
    void aClassFromBeyondTheBoardLeavesWhenRelateIsCancelled() {
        CanvasLayout layout = boardWith(A);
        CanvasMembership membership = new CanvasMembership(layout);

        boolean related = SchemaCanvasView.relateToChosen(membership, B, true, () -> {
            assertTrue(membership.contains(B), "on the board while the relation is asked");
            return false;
        });

        assertFalse(related);
        assertFalse(membership.contains(B), "nothing related, so nothing put on the board");
        assertFalse(layout.hidden.contains(B), "and not hidden either");
        assertFalse(layout.nodes.containsKey(B));
        assertEquals(Arrays.asList(A), layout.onCanvas);
    }

    @Test
    void aClassAlreadyOnTheBoardStays() {
        CanvasLayout layout = boardWith(A, B);
        CanvasMembership membership = new CanvasMembership(layout);

        SchemaCanvasView.relateToChosen(membership, B, false, () -> false);

        assertTrue(membership.contains(B));
    }

    /**
     * On a board that shows everything, a class beyond it is one hidden by hand. Taken off again,
     * it is hidden as before - and one that was not hidden is not marked so, as remove would.
     */
    @Test
    void aBoardThatShowsEverythingDoesNotHideIt() {
        CanvasLayout everything = boardWith(A);
        everything.showsEverything = Boolean.TRUE;
        everything.hidden.add(B);
        CanvasMembership membership = new CanvasMembership(everything);

        SchemaCanvasView.relateToChosen(membership, B, true, () -> false);

        assertFalse(membership.contains(B));
        assertEquals(Arrays.asList(B), everything.hidden, "hidden as it was before");

        CanvasLayout notHidden = boardWith(A);
        notHidden.showsEverything = Boolean.TRUE;
        SchemaCanvasView.relateToChosen(new CanvasMembership(notHidden), B, true, () -> false);
        assertTrue(notHidden.hidden.isEmpty(), "not marked hidden by being taken off");
    }

    @Test
    void anAgreedRelationKeepsTheClass() {
        CanvasLayout layout = boardWith(A);
        CanvasMembership membership = new CanvasMembership(layout);

        assertTrue(SchemaCanvasView.relateToChosen(membership, B, true, () -> true));

        assertTrue(membership.contains(B));
    }
}

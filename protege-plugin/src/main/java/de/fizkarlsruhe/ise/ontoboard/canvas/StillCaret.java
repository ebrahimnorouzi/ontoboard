package de.fizkarlsruhe.ise.ontoboard.canvas;

import java.awt.Rectangle;
import javax.swing.text.DefaultCaret;

/**
 * A caret that never scrolls what holds its text (Task 44, 1.160.0).
 *
 * <p>A text area's caret, put in place after the area was made, scrolls whatever holds the area
 * until the caret shows - later, when the area may already be laid out. A panel of such areas,
 * one a line, was scrolled to each in turn, and the last one won: the assistant's term lines
 * opened at their last line, and the empty board's card at its last sentence. Text that is read,
 * not typed, gets this caret: where its panel stands is the person's.
 */
public final class StillCaret extends DefaultCaret {

    private static final long serialVersionUID = 1L;

    @Override
    protected void adjustVisibility(Rectangle shown) {
        // Left where it is.
    }
}

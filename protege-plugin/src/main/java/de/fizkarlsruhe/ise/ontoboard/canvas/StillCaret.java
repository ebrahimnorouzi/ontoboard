package de.fizkarlsruhe.ise.ontoboard.canvas;

import java.awt.Rectangle;
import java.awt.event.MouseEvent;
import javax.swing.SwingUtilities;
import javax.swing.text.DefaultCaret;

/**
 * A caret that never scrolls what holds its text on its own (Task 44, 1.160.0).
 *
 * <p>A text area's caret, put in place after the area was made, scrolls whatever holds the area
 * until the caret shows - later, when the area may already be laid out. A panel of such areas,
 * one a line, was scrolled to each in turn, and the last one won: the assistant's term lines
 * opened at their last line, and the empty board's card at its last sentence. In the assistant's
 * conversation new words scrolled it to themselves, and a card's buttons under them went out of
 * sight. Text that is read, not typed, gets this caret: where its panel stands is the person's.
 * The person's own drag still scrolls it, while a selection is drawn past the edge of what shows.
 */
public final class StillCaret extends DefaultCaret {

    private static final long serialVersionUID = 1L;

    /** The left button is down in this text: the person is drawing a selection. */
    private boolean drawing;

    @Override
    public void mousePressed(MouseEvent e) {
        drawing = SwingUtilities.isLeftMouseButton(e);
        super.mousePressed(e);
    }

    @Override
    public void mouseReleased(MouseEvent e) {
        super.mouseReleased(e);
        drawing = false;
    }

    @Override
    protected void adjustVisibility(Rectangle shown) {
        if (drawing) {
            super.adjustVisibility(shown);
        }
        // Otherwise left where it is.
    }
}

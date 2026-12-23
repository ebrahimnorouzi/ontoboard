package de.fizkarlsruhe.ise.ontoboard.canvas;

import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Insets;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JTextArea;

/**
 * A status line that is read whole (1.159.0; 1.157.0's minor): a long message takes a second
 * line rather than being cut. After Arrange the board said "... The 61 terms inside frames stay
 * where they are." and showed "... The 61 terms inside frames stay ...", the end only in its
 * tooltip.
 *
 * <p>A text area made to look like a label - a label's font and colour, no border, no caret, no
 * selection, nothing to type into - because a text area wraps at its width and asks for the
 * height its lines need once it knows that width: the bar it stands in grows by a line.
 */
public final class StatusLine extends JTextArea {

    private static final long serialVersionUID = 1L;

    /** The widest it asks to be: it wraps in whatever width it is given rather than widening. */
    static final int WIDEST_ASKED = 200;

    public StatusLine() {
        super(" ");
        setLineWrap(true);
        setWrapStyleWord(true);
        setEditable(false);
        setFocusable(false);
        setOpaque(false);
        setHighlighter(null);
        setMargin(new Insets(0, 0, 0, 0));
        setBorder(BorderFactory.createEmptyBorder());
        setCursor(Cursor.getDefaultCursor());
        JLabel like = new JLabel();
        setFont(like.getFont().deriveFont(Font.PLAIN, like.getFont().getSize() - 1f));
        setForeground(like.getForeground());
    }

    @Override
    public Dimension getPreferredSize() {
        Dimension wanted = super.getPreferredSize();
        return new Dimension(Math.min(wanted.width, WIDEST_ASKED), wanted.height);
    }
}

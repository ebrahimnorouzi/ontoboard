package de.fizkarlsruhe.ise.ontoboard.pattern;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Dimension;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.JEditorPane;
import javax.swing.JScrollPane;
import javax.swing.JViewport;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;

/**
 * 1.157.0's deferred minor, taken up by 1.159.0 (R7): the pattern library's details pane scrolled
 * sideways for a pattern whose ontology IRI or reference address is long, and in DejaVu Sans on
 * Linux cut it off. An address has no space to break at, and Swing breaks text only at spaces.
 * Every shipped pattern's details now fit the pane's width at the size the library gives it,
 * every character inside it.
 */
class PatternDetailsPaneTest {

    /** The size the pattern library gives the details' scroll pane. */
    private static final Dimension PANE = new Dimension(420, 260);

    @Test
    void everyPatternsDetailsFitThePanesWidth() throws Exception {
        List<String> wide = new ArrayList<String>();
        for (DesignPattern pattern : PatternLibrary.all()) {
            String html = PatternSummary.asHtml(pattern, PatternLibrary.contentsOf(pattern));
            String said = measured(html);
            if (said != null) {
                wide.add(pattern.getId() + ": " + said);
            }
        }
        assertTrue(wide.isEmpty(), wide.size() + " patterns' details do not fit "
                + PANE.width + " px:\n" + String.join("\n", wide.subList(0,
                        Math.min(12, wide.size()))));
    }

    /** What does not fit, laid out in the pane at its size; null when everything does. */
    private static String measured(final String html) throws Exception {
        final AtomicReference<String> said = new AtomicReference<String>();
        SwingUtilities.invokeAndWait(() -> {
            JEditorPane pane = PatternSummary.pane();
            pane.setText(html);
            JScrollPane scroll = new JScrollPane(pane);
            scroll.setSize(PANE);
            scroll.doLayout();
            JViewport port = scroll.getViewport();
            port.doLayout();
            int room = port.getWidth();
            if (pane.getWidth() > room) {
                said.set("the pane is " + pane.getWidth() + " px wide in a view of " + room);
                return;
            }
            int right = room - pane.getInsets().right;
            int length = pane.getDocument().getLength();
            for (int at = 0; at <= length; at++) {
                try {
                    @SuppressWarnings("deprecation")
                    Rectangle caret = pane.modelToView(at);
                    if (caret != null && caret.x > right + 1) {
                        said.set("character " + at + " is drawn at x " + caret.x
                                + ", past the pane's text edge at " + right);
                        return;
                    }
                } catch (javax.swing.text.BadLocationException cannot) {
                    throw new IllegalStateException(cannot);
                }
            }
        });
        return said.get();
    }
}

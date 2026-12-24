package de.fizkarlsruhe.ise.ontoboard.canvas;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.plaf.ColorUIResource;
import org.junit.jupiter.api.Test;

/**
 * The empty board is the first thing a participant reads, so every line on it has to be readable.
 *
 * <p>Its quiet lines took the look and feel's {@code Label.disabledForeground}, which in Protégé
 * 5.6.9's look and feel on Windows is near white: (220,220,220) on the white card, 1.37:1. The
 * real-mouse walk of the egg guide on Windows found every help line of the card all but invisible.
 */
class StartPanelTest {

    private static final String HEADING = "Nothing on the board yet";

    @Test
    void everyLineOfTheEmptyBoardCanBeReadWhenTheThemeGreyIsNearWhite() {
        UIManager.put("Label.disabledForeground", new ColorUIResource(220, 220, 220));
        try {
            Runnable nothing = () -> { };
            StartPanel panel = new StartPanel(nothing, nothing, nothing, nothing, nothing, nothing);
            JComponent card = cardOf(panel);
            List<Component> lines = new ArrayList<Component>(Wcag.labelsIn(card));
            lines.addAll(textAreasIn(card));
            assertTrue(lines.size() >= 10,
                    "the card's heading, its sentence, six hints and two notes: " + lines.size());
            for (Component line : lines) {
                Color ink = line.getForeground();
                double ratio = Wcag.contrast(ink, card.getBackground());
                assertTrue(ratio >= Wcag.READABLE, String.format("\"%s\" reads at %.2f:1 on the "
                        + "card, %s on %s", textOf(line), ratio, ink, card.getBackground()));
            }
        } finally {
            UIManager.put("Label.disabledForeground", null);
        }
    }

    /**
     * D15 (1.156.0): the card's sentences were labels, broken into lines by hand for a card about
     * 412 px wide. In a 1024 px window the board is 480 px wide (measured in a probe), so they
     * fitted only just, and the card was squeezed shorter than it needs. A wider font - Linux
     * draws in DejaVu Sans - or a wider left column cut them: 400 px stands for those. They wrap
     * to the card now, and the card scrolls rather than squeezing its lines.
     */
    @Test
    void everySentenceFitsAt1024() {
        Runnable nothing = () -> { };
        for (int width : new int[] {480, 400}) {
            StartPanel panel = new StartPanel(nothing, nothing, nothing, nothing, nothing, nothing);
            panel.setSize(width, 446);
            layOut(panel);
            JComponent card = cardOf(panel);
            List<String> cut = new ArrayList<String>();
            if (card.getWidth() > width) {
                cut.add("the card is " + card.getWidth() + " px wide in " + width);
            }
            if (card.getHeight() < card.getPreferredSize().height) {
                cut.add("the card is squeezed to " + card.getHeight() + " of "
                        + card.getPreferredSize().height + " px at " + width);
            }
            for (Component part : everythingIn(card)) {
                Rectangle inCard = SwingUtilities.convertRectangle(part.getParent(),
                        part.getBounds(), card);
                if (inCard.x < 0 || inCard.x + inCard.width > card.getWidth()) {
                    cut.add("\"" + textOf(part) + "\" runs out of the card at " + width + " px");
                }
                if (part instanceof JLabel && part.getWidth() < part.getPreferredSize().width) {
                    cut.add("\"" + textOf(part) + "\" is " + part.getWidth() + " of "
                            + part.getPreferredSize().width + " px at " + width);
                }
                if (part instanceof JTextArea
                        && part.getHeight() < part.getPreferredSize().height) {
                    cut.add("\"" + textOf(part) + "\" is cut short at " + width);
                }
            }
            assertTrue(cut.isEmpty(), String.join("\n", cut));
        }
        StartPanel panel = new StartPanel(nothing, nothing, nothing, nothing, nothing, nothing);
        boolean whole = false;
        for (Component part : everythingIn(cardOf(panel))) {
            whole |= ("The board shows every class, property and individual of the open ontology "
                    + "- and there are none yet, or all of them are hidden.").equals(textOf(part));
        }
        assertTrue(whole, "the first sentence is one text that wraps, not lines broken by hand");
    }

    /** The card: what holds the heading. */
    private static JComponent cardOf(StartPanel panel) {
        for (Component part : everythingIn(panel)) {
            if (part instanceof JLabel && HEADING.equals(((JLabel) part).getText())) {
                return (JComponent) part.getParent();
            }
        }
        assertNotNull(null, "no heading \"" + HEADING + "\"");
        return null;
    }

    private static List<Component> everythingIn(Container root) {
        List<Component> out = new ArrayList<Component>();
        for (Component child : root.getComponents()) {
            out.add(child);
            if (child instanceof Container) {
                out.addAll(everythingIn((Container) child));
            }
        }
        return out;
    }

    private static List<JTextArea> textAreasIn(Container root) {
        List<JTextArea> out = new ArrayList<JTextArea>();
        for (Component part : everythingIn(root)) {
            if (part instanceof JTextArea) {
                out.add((JTextArea) part);
            }
        }
        return out;
    }

    private static String textOf(Component part) {
        return part instanceof JLabel ? ((JLabel) part).getText().trim()
                : part instanceof JTextArea ? ((JTextArea) part).getText().trim()
                : part.getClass().getSimpleName();
    }

    /** Lays the panel out as a window would, without one: each container, then its children. */
    private static void layOut(Component component) {
        if (component instanceof Container) {
            ((Container) component).doLayout();
            for (Component child : ((Container) component).getComponents()) {
                layOut(child);
            }
        }
    }

    /**
     * Task 44 (1.160.0): in a board shorter than the card, the card opens at its heading. Its
     * sentences are text areas, and the caret of a new one, put in place after the area was
     * made, scrolls what holds it to itself - the assistant's term lines opened at their last
     * line so. Laid out first, as a window that validates at once would.
     */
    @Test
    void theCardOpensAtItsHeading() throws Exception {
        Runnable nothing = () -> { };
        javax.swing.JViewport port = onEdt(() -> {
            StartPanel panel = new StartPanel(nothing, nothing, nothing, nothing, nothing, nothing);
            panel.setSize(400, 220);
            layOut(panel);
            layOut(panel);
            for (Component part : everythingIn(panel)) {
                if (part instanceof javax.swing.JViewport) {
                    return (javax.swing.JViewport) part;
                }
            }
            return null;
        });
        assertNotNull(port, "the card is in a scroll pane");
        for (int round = 0; round < 5; round++) {
            onEdt(() -> null);
        }

        int lacking = onEdt(() -> port.getView().getHeight() - port.getExtentSize().height);
        assertTrue(lacking > 20, "the board is shorter than the card by " + lacking
                + " px, not more than 20");
        int top = onEdt(() -> port.getViewPosition().y);
        assertTrue(top == 0, "the card opens at its heading, not " + top + " px down");
    }

    private static <T> T onEdt(java.util.concurrent.Callable<T> work) throws Exception {
        java.util.concurrent.atomic.AtomicReference<T> result =
                new java.util.concurrent.atomic.AtomicReference<T>();
        java.util.concurrent.atomic.AtomicReference<Exception> failure =
                new java.util.concurrent.atomic.AtomicReference<Exception>();
        SwingUtilities.invokeAndWait(() -> {
            try {
                result.set(work.call());
            } catch (Exception thrown) {
                failure.set(thrown);
            }
        });
        if (failure.get() != null) {
            throw failure.get();
        }
        return result.get();
    }
}

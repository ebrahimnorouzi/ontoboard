package de.fizkarlsruhe.ise.ontoboard.views;

import de.fizkarlsruhe.ise.ontoboard.assistant.host.BoardProposal;
import de.fizkarlsruhe.ise.ontoboard.model.Projection;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import javax.swing.JComponent;
import org.semanticweb.owlapi.model.OWLOntology;

/**
 * The assistant's proposal on a board (N10, 1.158.0): the one answer shown - one at a time -
 * drawn over the board's projection at every drawing, and the bar above the board that names it.
 *
 * <p>Nothing of it is a member of the board: membership is saved with the board and drops what the
 * ontology does not declare, and a self-arranging board arranges itself again when its members
 * change. The preview is added to the projection instead, so Hide - or the answer decided - leaves
 * the board exactly as it was, the classes brought on gone with it. Kept apart from the view so a
 * test can draw a board with it.
 */
final class ProposalOnTheBoard {

    private static final org.slf4j.Logger LOGGER =
            org.slf4j.LoggerFactory.getLogger(ProposalOnTheBoard.class);

    /** What the bar says when the shown answer's changes could not be drawn. */
    static final String CANNOT_DRAW = "The assistant's changes could not be drawn on the board."
            + " They are still in the assistant's column, to accept or reject there.";

    private final Runnable redraw;
    private final ProposalBar bar;
    private BoardProposal shown;
    private ProposalPreview preview;

    /** @param redraw draws the board again, with {@link #over} */
    ProposalOnTheBoard(Runnable redraw) {
        this.redraw = redraw;
        this.bar = new ProposalBar(this::acceptAll, this::rejectAll, this::hide);
        bar.setVisible(false);
    }

    /** Draws this answer's open changes over the board, instead of any other's. */
    void show(BoardProposal proposal) {
        if (proposal != shown) {
            bar.refuse(null);
        }
        shown = proposal;
        redraw.run();
    }

    /**
     * Takes the preview off: the board as the ontology has it. The answer stays off the board while
     * its cards are decided in the column, until it is shown again.
     */
    void hide() {
        if (shown != null) {
            shown.hide();
        }
        shown = null;
        bar.refuse(null);
        redraw.run();
    }

    /** The answer shown, or null. */
    BoardProposal shown() {
        return shown;
    }

    /**
     * The board's projection with the shown answer's open changes over it, and the bar saying
     * what they are; the projection as it is, and no bar, when none is shown or none is open.
     */
    Projection over(OWLOntology ontology, Set<String> members, boolean showExpressions,
            SchemaCanvasView.Drawing drawing, Projection projection) {
        Projection drawn;
        try {
            preview = shown == null ? null
                    : ProposalPreview.of(ontology, members, shown.open(), showExpressions, drawing);
            drawn = preview == null || preview.isEmpty() ? null : preview.over(projection);
        } catch (RuntimeException broke) {
            // Drawn at every drawing: what breaks in a preview must not cost the board.
            LOGGER.warn("OntoBoard: the assistant's changes could not be drawn on the board", broke);
            preview = null;
            bar.say(CANNOT_DRAW);
            bar.setVisible(true);
            return projection;
        }
        if (drawn == null) {
            preview = null;
            bar.setVisible(false);
            return projection;
        }
        bar.say(preview.sentence());
        bar.setVisible(true);
        return drawn;
    }

    /** Where the boxes the preview adds go: see {@link ProposalPreview#anchors}. */
    Map<String, String> anchors() {
        return preview == null ? Collections.<String, String>emptyMap() : preview.anchors();
    }

    /** The bar, for the board to put above itself: see {@link #place}. */
    JComponent bar() {
        return bar;
    }

    /** As tall as the bar needs at this width. */
    int barHeightAt(int width) {
        return bar.heightAt(width);
    }

    /**
     * Lays the bar out along the top of a board this wide, and says how much of the board's height
     * it takes; zero while it is hidden. The board is drawn below it rather than under it: drawn
     * over the board, the bar hid the top row, where a new class's parent often is.
     */
    int place(int width, int margin) {
        if (!bar.isVisible()) {
            return 0;
        }
        int gap = margin / 2;
        int barWidth = Math.max(1, width - 2 * margin);
        int height = bar.heightAt(barWidth);
        bar.setBounds(margin, gap, barWidth, height);
        return gap + height + gap;
    }

    private String acceptAll() {
        return shown == null ? null : shown.acceptAll();
    }

    private void rejectAll() {
        if (shown != null) {
            shown.rejectAll();
        }
    }
}

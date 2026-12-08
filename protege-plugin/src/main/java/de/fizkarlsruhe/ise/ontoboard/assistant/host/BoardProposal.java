package de.fizkarlsruhe.ise.ontoboard.assistant.host;

import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.Proposal;
import java.util.Collections;
import java.util.List;
import java.util.function.Supplier;

/**
 * An answer's open changes as the board shows them (N10, 1.158.0): what is open now - read when
 * asked, so a card decided in the column is gone from the board at its next drawing - and the
 * bar's Accept all and Reject all, which are the answer bar's (N9). The column makes it; the board
 * draws it and presses its buttons, so a card and its box are always the same proposal.
 */
public final class BoardProposal {

    /** What the board's bar does: the column's Accept all and Reject all for the same answer. */
    public interface Actions {
        /** Applies every open change as one; null when applied, else why nothing was. */
        String acceptAll();

        /** Rejects every open change. */
        void rejectAll();
    }

    private final Supplier<List<Proposal>> open;
    private final Actions actions;
    /** Set by the board's Hide; the column reads it when one of the answer's cards is decided. */
    private volatile boolean hidden;

    public BoardProposal(Supplier<List<Proposal>> open, Actions actions) {
        this.open = open;
        this.actions = actions;
    }

    /** The answer's open changes now. Never null. */
    public List<Proposal> open() {
        List<Proposal> now = open == null ? null : open.get();
        return now == null ? Collections.<Proposal>emptyList() : now;
    }

    /** Accept all: null when applied, else why nothing was. */
    public String acceptAll() {
        return actions == null ? "Nothing can be applied from here." : actions.acceptAll();
    }

    /** Reject all. */
    public void rejectAll() {
        if (actions != null) {
            actions.rejectAll();
        }
    }

    /** The person hid it from the board: not drawn again until the answer is shown again. */
    public void hide() {
        hidden = true;
    }

    /** Whether the person hid it from the board. */
    public boolean isHidden() {
        return hidden;
    }
}

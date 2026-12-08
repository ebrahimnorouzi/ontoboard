package de.fizkarlsruhe.ise.ontoboard.assistant.host;

import de.fizkarlsruhe.ise.ontoboard.assistant.chat.Turn;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.Proposal;
import de.fizkarlsruhe.ise.ontoboard.assistant.session.SessionListener;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Which answer the window's board draws (N10, 1.158.0): the newest one with open changes to the
 * logic or new terms, when it arrives; an older one when its bar's "Show on the board" asks; drawn
 * again without a change decided in the column, and taken off once none is open, or once the
 * conversation is cleared. One answer at a time. A listener on the session the answers are in, on
 * its event thread.
 */
public final class BoardPreviews implements SessionListener {

    /** What the board's bar asks of the session the answer is in. */
    public interface Decisions {
        /** Accepts one change, as its card's Accept does. */
        void accept(Proposal proposal);

        /** Accept all: null when applied, else why nothing was. */
        String acceptAll(Turn turn);

        /** Reject all. */
        void rejectAll(Turn turn);
    }

    private final Supplier<AssistantSessions.Board> board;
    private final Decisions decisions;
    private Turn shown;
    private BoardProposal proposal;

    /**
     * @param board the window's board when asked, or null where none is open
     * @param decisions the answers' session
     */
    public BoardPreviews(Supplier<AssistantSessions.Board> board, Decisions decisions) {
        this.board = board;
        this.decisions = decisions;
    }

    /** Draws this answer's open changes on the board instead of any other's: null, or why not. */
    public String show(Turn turn) {
        if (turn == null || open(turn, true).isEmpty()) {
            return "None of this answer's open changes is drawn on a board: they change no class"
                    + " and no line.";
        }
        AssistantSessions.Board on = board.get();
        if (on == null) {
            return "No board is open in this window: open the OntoBoard tab to see the changes on"
                    + " its board.";
        }
        shown = turn;
        proposal = new BoardProposal(() -> open(turn, false), new BoardProposal.Actions() {
            @Override
            public String acceptAll() {
                // Accept all is for two or more; one is accepted as its card accepts it.
                List<Proposal> open = open(turn, false);
                if (open.size() == 1) {
                    Proposal one = open.get(0);
                    decisions.accept(one);
                    return whyNotApplied(turn, one);
                }
                return decisions.acceptAll(turn);
            }

            @Override
            public void rejectAll() {
                decisions.rejectAll(turn);
            }
        });
        on.preview(proposal);
        return null;
    }

    /**
     * Null when the change was applied; else why not, for the board's bar. Its card says why in the
     * column - a change that no longer fits - or the column does, in a notice: no identifier could
     * be minted, say. The bar said nothing, as if it had worked (review).
     */
    private static String whyNotApplied(Turn turn, Proposal card) {
        Proposal now = turn.proposal(card.getId());
        if (now == null || now.getStatus() == Proposal.Status.ACCEPTED) {
            return null;
        }
        if (now.getStatus() == Proposal.Status.INVALID && now.getProblem() != null) {
            return "Nothing was applied: \"" + card.describe() + "\" no longer fits. "
                    + now.getProblem();
        }
        return "Nothing was applied: the assistant's column says why.";
    }

    /**
     * The conversation forgotten (N10 review): its answer goes off the board, and nothing of it is
     * drawn again. An answer the person had hidden is not on the board to take off.
     */
    @Override
    public void onCleared() {
        BoardProposal drawn = proposal;
        shown = null;
        proposal = null;
        AssistantSessions.Board on = board.get();
        if (on != null && drawn != null && !drawn.isHidden()) {
            on.endPreview();
        }
    }

    /** The newest answer, drawn when it has changes the board can draw and a board is open. */
    @Override
    public void onProposals(Turn turn, List<Proposal> proposals) {
        if (board.get() != null && !open(turn, true).isEmpty()) {
            show(turn);
        }
    }

    /**
     * A change of the answer drawn decided: drawn again without it, or taken off - unless the
     * person hid it from the board, where it stays off until shown again.
     */
    @Override
    public void onProposalChanged(Proposal changed) {
        Turn turn = shown;
        if (turn == null || changed == null || turn.proposal(changed.getId()) == null) {
            return;
        }
        BoardProposal drawn = proposal;
        boolean noneOpen = open(turn, true).isEmpty();
        if (noneOpen) {
            shown = null;
            proposal = null;
        }
        AssistantSessions.Board on = board.get();
        if (on == null || drawn.isHidden()) {
            return;
        }
        if (noneOpen) {
            on.endPreview();
        } else {
            on.preview(drawn);
        }
    }

    /**
     * The answer's open changes; with {@code drawn}, only those a board draws: a change to the
     * logic, or a new term.
     */
    static List<Proposal> open(Turn turn, boolean drawn) {
        List<Proposal> open = new ArrayList<Proposal>();
        for (Proposal card : turn.getProposals()) {
            Proposal.Action action = card.getAction();
            if (card.getStatus() == Proposal.Status.OFFERED && action != null
                    && (!drawn || action.isLogic() || action.isNewTerm())) {
                open.add(card);
            }
        }
        return open;
    }
}

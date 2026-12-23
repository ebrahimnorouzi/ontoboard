package de.fizkarlsruhe.ise.ontoboard.assistant.host;

import de.fizkarlsruhe.ise.ontoboard.assistant.chat.Turn;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.Proposal;
import de.fizkarlsruhe.ise.ontoboard.assistant.session.SessionListener;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.semanticweb.owlapi.model.IRI;

/**
 * Which answer the window's board draws (N10, 1.158.0): the newest one with open changes to the
 * logic or new terms, when it arrives; an older one when its bar's "Show on the board" asks; drawn
 * again without a change decided in the column, and taken off once none is open, or once the
 * conversation is cleared. One answer at a time. A listener on the session the answers are in, on
 * its event thread. A box's menu decides one change as its card does, and the board hears which
 * changes of the answer it draws were applied, to keep their boxes where it drew them (N11).
 */
public final class BoardPreviews implements SessionListener {

    /** What the board's bar and menus ask of the session the answer is in. */
    public interface Decisions {
        /** Accepts one change, as its card's Accept does. */
        void accept(Proposal proposal);

        /** Accept all: null when applied, else why nothing was. */
        String acceptAll(Turn turn);

        /** Reject all. */
        void rejectAll(Turn turn);

        /** Rejects one change, as its card's Reject does (N11). */
        void reject(Proposal proposal);

        /** Renames a new term before anything is written: null when renamed, else why not (N11). */
        String rename(Proposal proposal, String name);

        /** Sends one change back, as its card's Revise does: whether it was sent (N11). */
        boolean revise(Proposal proposal, String request);
    }

    private final Supplier<AssistantSessions.Board> board;
    private final Decisions decisions;
    private Turn shown;
    private BoardProposal proposal;
    /** The board the answer shown was last drawn on; null with none (N6, 1.159.0). */
    private AssistantSessions.Board drawnOn;
    /**
     * The newest answer with changes a board draws that came while no board was open (N6,
     * 1.159.0): drawn once one opens. It was drawn only on its bar's Show on the board.
     */
    private Turn waiting;
    /** Whether a change accepted from the board is being applied: what the session says is why. */
    private boolean accepting;
    /** The first notice heard while {@link #accepting}. */
    private String heard;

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
                    return BoardPreviews.this.accept(turn, open.get(0));
                }
                return decisions.acceptAll(turn);
            }

            @Override
            public void rejectAll() {
                decisions.rejectAll(turn);
            }

            @Override
            public String accept(Proposal card) {
                return BoardPreviews.this.accept(turn, card);
            }

            @Override
            public void reject(Proposal card) {
                decisions.reject(card);
            }

            @Override
            public String rename(Proposal card, String name) {
                return decisions.rename(card, name);
            }

            @Override
            public boolean revise(Proposal card, String request) {
                return decisions.revise(card, request);
            }
        });
        waiting = null;
        drawnOn = on;
        on.preview(proposal);
        return null;
    }

    /**
     * One change accepted from the board (N11, 1.158.0): null when applied; else why not, for the
     * board's bar - what the session said meanwhile, such as the change it waits for, when the card
     * is still open; else why its card says it no longer fits.
     */
    private String accept(Turn turn, Proposal card) {
        heard = null;
        accepting = true;
        try {
            decisions.accept(card);
        } finally {
            accepting = false;
        }
        String said = heard;
        heard = null;
        Proposal now = turn.proposal(card.getId());
        if (said != null && now != null && now.getStatus() == Proposal.Status.OFFERED) {
            return said;
        }
        return whyNotApplied(turn, card);
    }

    /** What the session says while the board's change is applied is why it was not. */
    @Override
    public void onNotice(String message) {
        if (accepting && heard == null) {
            heard = message;
        }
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
        waiting = null;
        drawnOn = null;
        AssistantSessions.Board on = board.get();
        if (on != null && drawn != null && !drawn.isHidden()) {
            on.endPreview();
        }
    }

    /**
     * Changes of the answer drawn were applied, from the board or the column (N11, 1.158.0): the
     * board keeps their boxes where it drew them. Another answer's draw nothing on it.
     */
    @Override
    public void onApplied(Turn turn, List<Proposal> applied, Map<IRI, IRI> minted) {
        BoardProposal drawn = proposal;
        if (turn != null && turn == shown && drawn != null) {
            drawn.onAccepted(applied, minted);
        }
    }

    /**
     * The newest answer, drawn when it has changes the board can draw and a board is open; with
     * none open, once one opens (N6, 1.159.0).
     */
    @Override
    public void onProposals(Turn turn, List<Proposal> proposals) {
        if (open(turn, true).isEmpty()) {
            return;
        }
        if (board.get() != null) {
            show(turn);
        } else {
            waiting = turn;
        }
    }

    /**
     * A board of the window opened or closed (N6, 1.159.0): the answer drawn moves to the window's
     * board now - the one opened last, or the one before it once that closes - unless the person
     * hid it; an answer that came while no board was open is drawn on the board that opened.
     */
    public void boardsChanged() {
        AssistantSessions.Board on = board.get();
        if (on == null) {
            drawnOn = null;
            return;
        }
        if (on == drawnOn) {
            return;
        }
        Turn turn = shown;
        BoardProposal drawn = proposal;
        if (turn != null && drawn != null) {
            if (!drawn.isHidden() && !open(turn, true).isEmpty()) {
                drawnOn = on;
                on.preview(drawn);
            }
            return;
        }
        Turn came = waiting;
        waiting = null;
        if (came != null && !open(came, true).isEmpty()) {
            show(came);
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
            drawnOn = null;
            on.endPreview();
        } else {
            drawnOn = on;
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

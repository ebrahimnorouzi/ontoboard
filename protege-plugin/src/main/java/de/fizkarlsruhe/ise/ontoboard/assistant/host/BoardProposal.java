package de.fizkarlsruhe.ise.ontoboard.assistant.host;

import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.Proposal;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import org.semanticweb.owlapi.model.IRI;

/**
 * An answer's open changes as the board shows them (N10, 1.158.0): what is open now - read when
 * asked, so a card decided in the column is gone from the board at its next drawing - and the
 * bar's Accept all and Reject all, which are the answer bar's (N9). The column makes it; the board
 * draws it and presses its buttons, so a card and its box are always the same proposal. A box's
 * menu decides one change as its card does (N11), and the board hears which changes were applied.
 */
public final class BoardProposal {

    /** What the board's bar and menus do: the column's own decisions, for the same answer. */
    public interface Actions {
        /** Applies every open change as one; null when applied, else why nothing was. */
        String acceptAll();

        /** Rejects every open change. */
        void rejectAll();

        /** Accepts one change, as its card's Accept does: null when applied, else why not. */
        String accept(Proposal proposal);

        /** Rejects one change, as its card's Reject does. */
        void reject(Proposal proposal);

        /** Renames a new term before anything is written: null when renamed, else why not. */
        String rename(Proposal proposal, String name);

        /** Asks for another version, as the card's Revise does: whether it was sent. */
        boolean revise(Proposal proposal, String request);
    }

    private final Supplier<List<Proposal>> open;
    private final Actions actions;
    /** Set by the board's Hide; the column reads it when one of the answer's cards is decided. */
    private volatile boolean hidden;
    /** The board drawing it, told which of its changes were applied. */
    private volatile BiConsumer<List<Proposal>, Map<IRI, IRI>> board;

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

    /** One change accepted (N11): null when applied, else why not. */
    public String accept(Proposal proposal) {
        return actions == null ? "Nothing can be applied from here." : actions.accept(proposal);
    }

    /** One change rejected (N11). */
    public void reject(Proposal proposal) {
        if (actions != null) {
            actions.reject(proposal);
        }
    }

    /** A new term renamed before anything is written (N11): null when renamed, else why not. */
    public String rename(Proposal proposal, String name) {
        return actions == null ? "Nothing can be renamed from here."
                : actions.rename(proposal, name);
    }

    /** One change sent back to the assistant (N11): whether the request was sent. */
    public boolean revise(Proposal proposal, String request) {
        return actions != null && actions.revise(proposal, request);
    }

    /**
     * The board drawing it (N11): told which changes were applied and the IRIs new terms were made
     * with, so it keeps their boxes where it drew them.
     */
    public void whenAccepted(BiConsumer<List<Proposal>, Map<IRI, IRI>> board) {
        this.board = board;
    }

    /**
     * Changes of the answer were applied (N11): told to the board drawing it - not while it is
     * hidden, when the board draws nothing of it.
     *
     * @param applied the cards as applied, a new term's under its provisional IRI
     * @param minted by provisional IRI, the IRI each new term was made with
     */
    public void onAccepted(List<Proposal> applied, Map<IRI, IRI> minted) {
        BiConsumer<List<Proposal>, Map<IRI, IRI>> told = board;
        if (!hidden && told != null) {
            told.accept(applied, minted);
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

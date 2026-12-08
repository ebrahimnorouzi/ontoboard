package de.fizkarlsruhe.ise.ontoboard.assistant.session;

import de.fizkarlsruhe.ise.ontoboard.assistant.chat.NameResolver;
import de.fizkarlsruhe.ise.ontoboard.assistant.chat.Turn;
import de.fizkarlsruhe.ise.ontoboard.assistant.context.ContextItem;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.Proposal;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.ProposalCheck;
import java.util.List;
import java.util.Map;
import org.semanticweb.owlapi.model.IRI;

/** What the column hears from a session. Called on the UI executor. */
public interface SessionListener {

    default void onTurnStarted(Turn turn) {
    }

    default void onText(Turn turn, String delta) {
    }

    default void onTurnFinished(Turn turn) {
    }

    default void onContextChanged(List<ContextItem> context) {
    }

    /** The model asked for terms: each found, not found, or ambiguous. */
    default void onNeeds(List<NameResolver.Resolution> resolutions) {
    }

    /** Something the person should read: a refusal, or why a call failed. */
    default void onNotice(String message) {
    }

    /**
     * The answer's proposals, validated, after {@link #onTurnFinished}; the turn already holds
     * them then, so a listener that draws the turn draws its cards.
     */
    default void onProposals(Turn turn, List<Proposal> proposals) {
    }

    /** A proposal was accepted, rejected, revised, or found invalid on accepting. */
    default void onProposalChanged(Proposal proposal) {
    }

    /**
     * Changes of this answer were applied as one, by Accept or Accept all (N11, 1.158.0): heard
     * right after the ontology changed and before their cards say they are accepted.
     *
     * @param applied the cards as they were applied, a new term's under its provisional IRI
     * @param minted by provisional IRI, the IRI each new term was made with
     */
    default void onApplied(Turn turn, List<Proposal> applied, Map<IRI, IRI> minted) {
    }

    /**
     * What is happening now, in words: "Sending ~1,200 tokens to localhost…", "Waiting for
     * qwen2.5:7b…", "Writing… 40 words", "Checking 1 proposal with HermiT…", "Done in 3.2 s",
     * "Stopped." or "Failed: …".
     *
     * @param working whether something is still under way
     */
    default void onStatus(String text, boolean working) {
    }

    /** What the reasoner says about a removal, checked on a copy in the background. */
    default void onProposalChecked(Proposal proposal, ProposalCheck.Check check) {
    }

    /**
     * What the reasoner says about an answer's open changes all together, checked on a copy as
     * each card's are (N9, 1.158.0); also kept on the turn.
     */
    default void onTogetherChecked(Turn turn, ProposalCheck.Check check) {
    }

    /**
     * The conversation was forgotten: its turns, and their cards, are gone (N10, 1.158.0). A board
     * drawing one of its answers takes it off.
     */
    default void onCleared() {
    }
}

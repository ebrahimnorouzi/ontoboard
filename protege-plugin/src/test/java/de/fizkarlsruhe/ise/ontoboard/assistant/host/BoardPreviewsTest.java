package de.fizkarlsruhe.ise.ontoboard.assistant.host;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.assistant.MiniPizza;
import de.fizkarlsruhe.ise.ontoboard.assistant.chat.Turn;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.Proposal;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.ProposalBlock;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.ProposalValidator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.model.OWLOntology;

/**
 * N10 (1.158.0): which answer the window's board draws - the newest with open changes to the
 * logic, when it arrives; an older one when its bar asks - and that it goes once none is open.
 */
class BoardPreviewsTest {

    private static String block(String body) {
        return "```ontoboard-proposal\n" + body + "\n```\n";
    }

    private static final String TWO = block("action: add-class\nsubject: thin base\nparent: Pizza")
            + block("action: add-axiom\naxiom: Margherita SubClassOf hasTopping some MeatTopping");

    private final OWLOntology pizza = MiniPizza.load();

    /** The board as the column sees it: what it was asked to draw. */
    private static final class Board implements AssistantSessions.Board {
        final List<BoardProposal> previews = new ArrayList<BoardProposal>();
        int ended;

        @Override
        public void preview(BoardProposal proposal) {
            previews.add(proposal);
        }

        @Override
        public void endPreview() {
            ended++;
        }

        BoardProposal last() {
            return previews.get(previews.size() - 1);
        }
    }

    /** What the board's bar asked of the session. */
    private static final class Decisions implements BoardPreviews.Decisions {
        final List<String> asked = new ArrayList<String>();
        /** The answer whose changes Accept applies, as the session does; none, nothing applied. */
        Turn applying;

        @Override
        public void accept(Proposal proposal) {
            asked.add("accept " + proposal.getId());
            if (applying != null) {
                applying.replaceProposal(proposal.withStatus(Proposal.Status.ACCEPTED));
            }
        }

        @Override
        public String acceptAll(Turn turn) {
            asked.add("accept all " + turn.getMessage());
            return null;
        }

        @Override
        public void rejectAll(Turn turn) {
            asked.add("reject all " + turn.getMessage());
        }
    }

    private Turn answer(String message, String reply) {
        Turn turn = new Turn(message, Collections.<String>emptyList(), "test");
        turn.setProposals(new ProposalValidator(pizza).validateAll(ProposalBlock.parse(reply)));
        for (Proposal proposal : turn.getProposals()) {
            assertEquals(Proposal.Status.OFFERED, proposal.getStatus(), proposal.getProblem());
        }
        return turn;
    }

    private static Proposal decide(Turn turn, int index, Proposal.Status status) {
        Proposal decided = turn.getProposals().get(index).withStatus(status);
        turn.replaceProposal(decided);
        return decided;
    }

    @Test
    void theNewestAnswerWithChangesToTheLogicIsDrawnAndGoesOnceDecided() {
        Board board = new Board();
        BoardPreviews previews = new BoardPreviews(() -> board, new Decisions());
        Turn turn = answer("bases", TWO);

        previews.onProposals(turn, turn.getProposals());
        assertEquals(1, board.previews.size());
        assertEquals(2, board.last().open().size());

        previews.onProposalChanged(decide(turn, 0, Proposal.Status.REJECTED));
        assertEquals(2, board.previews.size(), "drawn again without the decided one");
        assertEquals(1, board.last().open().size());
        assertEquals(0, board.ended);

        Turn other = answer("other", TWO);
        previews.onProposalChanged(decide(other, 0, Proposal.Status.REJECTED));
        assertEquals(2, board.previews.size(), "another answer's card is not the board's");

        previews.onProposalChanged(decide(turn, 1, Proposal.Status.ACCEPTED));
        assertEquals(1, board.ended, "none open: the board as it was");
    }

    @Test
    void anAnswerThatChangesNoBoxOrLineIsNotDrawn() {
        Board board = new Board();
        BoardPreviews previews = new BoardPreviews(() -> board, new Decisions());
        Turn turn = answer("definition", block("action: set\nsubject: vegetarian pizza\n"
                + "property: definition\nvalue: A pizza whose toppings are all vegetarian."));

        previews.onProposals(turn, turn.getProposals());
        assertTrue(board.previews.isEmpty());
        assertNotNull(previews.show(turn), "says why nothing is drawn");
        assertTrue(board.previews.isEmpty());
    }

    @Test
    void withoutABoardNothingIsDrawnAndShowSaysWhy() {
        BoardPreviews previews = new BoardPreviews(() -> null, new Decisions());
        Turn turn = answer("bases", TWO);

        previews.onProposals(turn, turn.getProposals());
        String why = previews.show(turn);
        assertNotNull(why);
        assertTrue(why.contains("board"), why);
    }

    @Test
    void showBringsBackAnOlderAnswer() {
        Board board = new Board();
        BoardPreviews previews = new BoardPreviews(() -> board, new Decisions());
        Turn older = answer("older", TWO);
        Turn newer = answer("newer", TWO);
        previews.onProposals(older, older.getProposals());
        previews.onProposals(newer, newer.getProposals());

        assertNull(previews.show(older));
        assertEquals(3, board.previews.size());
        assertEquals(older.getProposals().get(0).getId(), board.last().open().get(0).getId(),
                "the older answer's changes");
        previews.onProposalChanged(decide(newer, 0, Proposal.Status.REJECTED));
        assertEquals(3, board.previews.size(), "only the answer shown is drawn again");
    }

    @Test
    void anAnswerHiddenFromTheBoardStaysOffItUntilShownAgain() {
        Board board = new Board();
        BoardPreviews previews = new BoardPreviews(() -> board, new Decisions());
        Turn turn = answer("bases", TWO);
        previews.onProposals(turn, turn.getProposals());

        board.last().hide();
        previews.onProposalChanged(decide(turn, 0, Proposal.Status.REJECTED));
        assertEquals(1, board.previews.size(), "Hide holds while the column decides a card");

        assertNull(previews.show(turn));
        assertEquals(2, board.previews.size(), "Show on the board draws it again");
        assertEquals(1, board.last().open().size());
        assertTrue(!board.last().isHidden());
    }

    @Test
    void theBarsButtonsAreTheAnswersAndOneChangeIsAcceptedOnItsOwn() {
        Board board = new Board();
        Decisions decisions = new Decisions();
        BoardPreviews previews = new BoardPreviews(() -> board, decisions);
        Turn turn = answer("bases", TWO);
        previews.onProposals(turn, turn.getProposals());

        assertNull(board.last().acceptAll());
        board.last().rejectAll();
        assertEquals(java.util.Arrays.asList("accept all bases", "reject all bases"),
                decisions.asked);

        decide(turn, 0, Proposal.Status.REJECTED);
        decisions.applying = turn;
        assertNull(board.last().acceptAll());
        assertEquals("accept " + turn.getProposals().get(1).getId(), decisions.asked.get(2),
                "Accept all is for two or more; one is accepted as its card accepts it");
    }

    /**
     * One change, accepted from the bar as its card accepts it, can apply nothing - no identifier
     * minted, say - and the card says so in the column; the bar said nothing, as if it had worked.
     */
    @Test
    void oneChangeTheBarCouldNotApplySaysSo() {
        Board board = new Board();
        Decisions decisions = new Decisions();
        BoardPreviews previews = new BoardPreviews(() -> board, decisions);
        Turn turn = answer("bases", TWO);
        previews.onProposals(turn, turn.getProposals());
        decide(turn, 0, Proposal.Status.REJECTED);

        String why = board.last().acceptAll();

        assertEquals(1, decisions.asked.size());
        assertNotNull(why, "the card is still open: nothing was applied");
        assertTrue(why.startsWith("Nothing was applied"), why);
    }

    /** Clear forgets the conversation: the board must not go on offering its answer (review). */
    @Test
    void clearingTheConversationTakesItsAnswerOffTheBoard() {
        Board board = new Board();
        BoardPreviews previews = new BoardPreviews(() -> board, new Decisions());
        Turn turn = answer("bases", TWO);
        previews.onProposals(turn, turn.getProposals());

        previews.onCleared();

        assertEquals(1, board.ended, "the board as it was");
        previews.onProposalChanged(decide(turn, 0, Proposal.Status.REJECTED));
        assertEquals(1, board.previews.size(), "and the answer is not drawn again");
        assertEquals(1, board.ended);
    }
}

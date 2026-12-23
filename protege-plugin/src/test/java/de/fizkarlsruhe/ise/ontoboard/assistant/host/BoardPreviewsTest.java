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

    /** What the board's bar and menu asked of the session. */
    private static final class Decisions implements BoardPreviews.Decisions {
        final List<String> asked = new ArrayList<String>();
        /** The answer whose changes Accept applies, as the session does; none, nothing applied. */
        Turn applying;
        /** What the session says while accepting - in a notice, as it does - or nothing. */
        Runnable whileAccepting;

        @Override
        public void accept(Proposal proposal) {
            asked.add("accept " + proposal.getId());
            if (whileAccepting != null) {
                whileAccepting.run();
            }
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

        @Override
        public void reject(Proposal proposal) {
            asked.add("reject " + proposal.getId());
        }

        @Override
        public String rename(Proposal proposal, String name) {
            asked.add("rename " + proposal.getId() + " " + name);
            return "Called so already.";
        }

        @Override
        public boolean revise(Proposal proposal, String request) {
            asked.add("revise " + proposal.getId() + " " + request);
            return true;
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

    /**
     * Task 15 minor 7 (N6, 1.159.0): an answer that came with no board open is drawn once a board
     * opens, not only on its bar's Show on the board; one the person hid stays off a board opened
     * after.
     */
    @Test
    void aBoardOpenedAfterTheAnswerArrivedDrawsIt() {
        List<AssistantSessions.Board> open = new ArrayList<AssistantSessions.Board>();
        BoardPreviews previews = new BoardPreviews(() -> open.isEmpty() ? null : open.get(0),
                new Decisions());
        Turn turn = answer("bases", TWO);
        previews.onProposals(turn, turn.getProposals());

        Board board = new Board();
        open.add(board);
        previews.boardsChanged();

        assertEquals(1, board.previews.size(), "drawn on the board opened");
        assertEquals(2, board.last().open().size(), "both changes open");

        board.last().hide();
        Board another = new Board();
        open.set(0, another);
        previews.boardsChanged();
        assertTrue(another.previews.isEmpty(), "Hide holds on a board opened after");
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

    /** N11 (1.158.0): what the board's menu asks of one change goes to the session, for it. */
    @Test
    void theMenusDecisionsAreTheSessionsForThatChange() {
        Board board = new Board();
        Decisions decisions = new Decisions();
        BoardPreviews previews = new BoardPreviews(() -> board, decisions);
        Turn turn = answer("bases", TWO);
        previews.onProposals(turn, turn.getProposals());
        Proposal thin = turn.getProposals().get(0);
        Proposal meat = turn.getProposals().get(1);

        board.last().reject(meat);
        assertEquals("Called so already.", board.last().rename(thin, "crust"));
        assertTrue(board.last().revise(meat, "fewer"));
        decisions.applying = turn;
        assertNull(board.last().accept(thin));

        assertEquals(java.util.Arrays.asList("reject " + meat.getId(),
                "rename " + thin.getId() + " crust", "revise " + meat.getId() + " fewer",
                "accept " + thin.getId()), decisions.asked);
    }

    /**
     * N11: a change accepted from the board that applies nothing says why there - the session's
     * notice, such as the change it waits for - rather than only in the column.
     */
    @Test
    void aChangeTheBoardCouldNotApplySaysWhyOnTheBoard() {
        Board board = new Board();
        Decisions decisions = new Decisions();
        BoardPreviews previews = new BoardPreviews(() -> board, decisions);
        Turn turn = answer("bases", TWO);
        previews.onProposals(turn, turn.getProposals());
        String first = "Accept \"Add the class thin base, under Pizza\" first: this change needs"
                + " it.";
        decisions.whileAccepting = () -> previews.onNotice(first);

        assertEquals(first, board.last().accept(turn.getProposals().get(1)));

        decisions.whileAccepting = null;
        previews.onNotice("Something else entirely.");
        assertEquals("Nothing was applied: the assistant's column says why.",
                board.last().accept(turn.getProposals().get(1)),
                "a notice heard before is not this change's");
    }

    /**
     * N11: changes of the answer drawn, applied - from the board or the column - are told to the
     * board with what was minted, so it keeps their boxes where it drew them; another answer's are
     * not, nor those of an answer hidden from the board, which draws nothing of it.
     */
    @Test
    void appliedChangesOfTheAnswerDrawnAreToldToTheBoard() {
        Board board = new Board();
        BoardPreviews previews = new BoardPreviews(() -> board, new Decisions());
        Turn turn = answer("bases", TWO);
        previews.onProposals(turn, turn.getProposals());
        List<String> told = new ArrayList<String>();
        board.last().whenAccepted((applied, minted) -> told.add(applied.get(0).getId() + " "
                + minted));
        Proposal thin = turn.getProposals().get(0);
        java.util.Map<org.semanticweb.owlapi.model.IRI, org.semanticweb.owlapi.model.IRI> minted =
                Collections.singletonMap(thin.getSubjectIri(), MiniPizza.iri("ThinBase"));

        previews.onApplied(turn, Collections.singletonList(thin), minted);
        assertEquals(java.util.Arrays.asList(thin.getId() + " " + minted), told);

        Turn other = answer("other", TWO);
        previews.onApplied(other, other.getProposals(),
                Collections.<org.semanticweb.owlapi.model.IRI, org.semanticweb.owlapi.model.IRI>
                        emptyMap());
        assertEquals(1, told.size(), "another answer's");

        board.last().hide();
        previews.onApplied(turn, Collections.singletonList(turn.getProposals().get(1)),
                Collections.<org.semanticweb.owlapi.model.IRI, org.semanticweb.owlapi.model.IRI>
                        emptyMap());
        assertEquals(1, told.size(), "hidden from the board");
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

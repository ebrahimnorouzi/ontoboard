package de.fizkarlsruhe.ise.ontoboard.views;

import de.fizkarlsruhe.ise.ontoboard.assistant.host.AssistantSessions;
import de.fizkarlsruhe.ise.ontoboard.assistant.host.BoardProposal;
import de.fizkarlsruhe.ise.ontoboard.canvas.SchemaGraph;
import de.fizkarlsruhe.ise.ontoboard.layout.CanvasLayout;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.swing.JMenuItem;
import javax.swing.SwingUtilities;
import org.semanticweb.owlapi.model.OWLOntology;

/**
 * The board's side of the window's assistant (F13, N6, 1.159.0): the answer drawn over the board,
 * with its bar; how the assistant reaches the board; and what the board does with what is
 * accepted - kept where the preview drew it, in the board's history and its file. The view's own
 * until 1.159.0, where no test could reach it: the view needs Protégé's workspace, and five faults
 * found in that wiring had passed the suite. Kept apart so that a test builds it over a board of
 * its own.
 */
final class BoardAssistantLink {

    /** What the link needs of the board's view. */
    interface Host {
        /** The ontology the board shows. */
        OWLOntology activeOntology();

        SchemaGraph graph();

        /** The board's layout, which is saved. */
        CanvasLayout layout();

        /**
         * What the imports hold only for terms chosen from them: see
         * {@link de.fizkarlsruhe.ise.ontoboard.canvas.CanvasMembership#includeNewTerms}.
         */
        Collection<String> broughtAlongBy(OWLOntology ontology);

        /** The board drawn again soon, the answer over it: {@link ProposalOnTheBoard#over}. */
        void redrawSoon();

        /**
         * Runs {@code then} once nobody has the board in hand:
         * {@link de.fizkarlsruhe.ise.ontoboard.canvas.CollaborativeGraphComponent#whenFree}.
         */
        void whenFree(Runnable then);

        /** Board history: what the board was before a change, for Ctrl+Z on the board. */
        void remember(String what, CanvasLayout before);

        /** The board kept in its file. */
        void save();

        /** What a board of Show only this shows, or null on a board of its members. */
        Set<String> isolated();

        /** The board's members changed: what the status line says of their count is said again. */
        void membersChanged();
    }

    private final Host host;
    private final ProposalOnTheBoard proposal;
    private final AssistantSessions.Board board;

    BoardAssistantLink(final Host host) {
        this.host = host;
        this.proposal = new ProposalOnTheBoard(host::redrawSoon, this::keep);
        // The window's assistant draws an answer's changes on this board (N10, 1.158.0); its
        // session's listeners may call from elsewhere, so the board changes on its own thread. The
        // bar above the board comes and goes with them, so not under a drag (Task 19).
        this.board = new AssistantSessions.Board() {
            @Override
            public void preview(BoardProposal shown) {
                onTheEventThread(() -> host.whenFree(() -> proposal.show(shown)));
            }

            @Override
            public void endPreview() {
                // Not Hide, the person's: hidden, the answer was drawn on no board after this one
                // (N6, 1.159.0).
                onTheEventThread(() -> host.whenFree(proposal::end));
            }
        };
    }

    /** How the window's assistant reaches this board, registered while the view is open. */
    AssistantSessions.Board board() {
        return board;
    }

    /** The answer drawn over the board, and its bar. */
    ProposalOnTheBoard proposal() {
        return proposal;
    }

    /** Whether an answer is drawn over the board now. */
    boolean previewing() {
        return proposal.shown() != null;
    }

    /** Another ontology is active: an answer drawn was about the one that was (N10, 1.158.0). */
    void ontologySwitched() {
        proposal.hide();
    }

    /**
     * What a right-click on this box or line offers first (N11, 1.158.0): a box or line the
     * answer draws says its change, and decides it as the change's card does.
     */
    List<JMenuItem> menuFor(String cellId) {
        return proposal.menuFor(cellId);
    }

    /**
     * Lays out a board whose members have no places yet, as the view does once it has drawn one:
     * while an answer is drawn, without it, as Arrange lays a board out, and the answer drawn again
     * over what was laid out (N6, 1.159.0). Laid out with it, the board's own boxes kept places
     * made around the dashed ones, and gaps stayed where those had been once the answer went.
     *
     * @param drawWithout draws the board without the answer
     * @param layOut lays out what is drawn, and keeps where each box went
     * @param drawWith draws the board again, the answer over it
     * @return whether the board was drawn again
     */
    boolean layOutUnplaced(Runnable drawWithout, Runnable layOut, Runnable drawWith) {
        if (!previewing()) {
            layOut.run();
            return false;
        }
        drawWithout.run();
        layOut.run();
        drawWith.run();
        return true;
    }

    /**
     * The boxes of the answer's changes accepted stay where it drew them, members of the board,
     * and the board is saved (N11, 1.158.0).
     */
    private void keep(Map<String, String> places) {
        final OWLOntology active = host.activeOntology();
        CanvasLayout layout = host.layout();
        CanvasLayout before = layout.copy();
        boolean changed = ProposalOnTheBoard.keepWhereDrawn(active, host.graph(), layout, places,
                () -> host.broughtAlongBy(active));
        Set<String> isolated = host.isolated();
        if (isolated != null) {
            // Show only this: what was accepted is shown with what it was shown beside.
            isolated.addAll(places.values());
        }
        if (changed) {
            // Board history, as for anything else put on the board: Ctrl+Z here takes the boxes
            // off again, and an older Ctrl+Z does not bring back a board without them. None for a
            // definition accepted, which leaves the board as it was.
            host.remember("keeping the accepted changes on the board", before);
            host.save();
            // Its members changed: "Showing all 85 terms" stayed with 88 on the board (N6).
            host.membersChanged();
        }
    }

    /** Runs this on Swing's thread: now when already on it, else as soon as it is free. */
    private static void onTheEventThread(Runnable work) {
        if (SwingUtilities.isEventDispatchThread()) {
            work.run();
        } else {
            SwingUtilities.invokeLater(work);
        }
    }
}

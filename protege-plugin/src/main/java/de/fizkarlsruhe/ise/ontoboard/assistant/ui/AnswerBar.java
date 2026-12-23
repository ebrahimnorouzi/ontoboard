package de.fizkarlsruhe.ise.ontoboard.assistant.ui;

import de.fizkarlsruhe.ise.ontoboard.assistant.chat.Turn;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.Proposal;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.ProposalCheck;
import de.fizkarlsruhe.ise.ontoboard.canvas.WrapLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;

/**
 * Above an answer's cards when two or more of them are still open (N9, 1.158.0): how many, Accept
 * all and Reject all, and what the reasoner found of all of them together on a copy. Accept all
 * applies them as one change, so one Edit &gt; Undo takes all of it back; when two of them cannot
 * go in together the bar says which, and Accept all waits until one is rejected. Sheet cards are
 * made in the Sheets tab, whose Undo takes them back, and with changes to the ontology each is
 * accepted on its own card (S8, 1.159.0): the bar says which Undo it is.
 */
final class AnswerBar extends JPanel implements StackLayout.Measured {

    private static final long serialVersionUID = 1L;

    static final String ONE_EDIT_UNDO = "One change: one Edit > Undo takes all of it back.";
    static final String ONE_SHEETS_UNDO = "One change in the Sheets tab: its Undo takes all of it"
            + " back; Edit > Undo does not.";
    static final String SHEET_CARDS_APART = "The changes to the ontology go in as one change: one"
            + " Edit > Undo takes all of it back. A sheet card is accepted on its own card.";
    private static final String TIP_EDIT_UNDO = "Apply every open change of this answer as one"
            + " change: one Edit > Undo takes all of it back.";
    private static final String TIP_SHEETS_UNDO = "Make every open change of this answer in the"
            + " Sheets tab as one change: Undo in the Sheets tab takes all of it back. Saving the"
            + " sheet is yours.";

    private final Turn turn;
    private final ProposalCard.Actions actions;
    private final JLabel count = new JLabel();
    private final JButton acceptAll = new JButton("Accept all");
    private final JButton rejectAll = new JButton("Reject all");
    /** Draws the answer's changes on the window's board instead of another's (N10, 1.158.0). */
    private final JButton showOnBoard = new JButton("Show on the board");
    private final JTextArea note = ProposalCard.area();
    private final JTextArea problem = ProposalCard.area();
    private final JTextArea together = ProposalCard.area();
    /** Why the last Accept all applied nothing; shown until the next press. */
    private String refused;
    private int measuredWidth = -1;
    private int measuredHeight;

    AnswerBar(Turn turn, ProposalCard.Actions actions) {
        super(new StackLayout(3));
        this.turn = turn;
        this.actions = actions;
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(6, 12, 6, 10));
        count.setFont(count.getFont().deriveFont(Font.BOLD));
        acceptAll.setToolTipText(TIP_EDIT_UNDO);
        acceptAll.addActionListener(event -> {
            // Cleared first: the cards' changes refresh the bar while it applies.
            refused = null;
            refused = actions.acceptAll(turn);
            refresh();
        });
        rejectAll.setToolTipText("Decline every open change of this answer. Nothing changes.");
        rejectAll.addActionListener(event -> {
            refused = null;
            actions.rejectAll(turn);
            refresh();
        });
        showOnBoard.setToolTipText("Draw this answer's changes on the board, dashed, before"
                + " anything changes.");
        showOnBoard.addActionListener(event -> {
            refused = null;
            refused = actions.showOnBoard(turn);
            refresh();
        });
        JPanel buttons = new JPanel(new WrapLayout(FlowLayout.LEFT, 4, 1));
        buttons.setOpaque(false);
        buttons.add(acceptAll);
        buttons.add(rejectAll);
        buttons.add(showOnBoard);
        note.setText(ONE_EDIT_UNDO);
        note.setForeground(Bubble.muted());
        problem.setForeground(ProposalCard.WARN);
        add(count);
        add(buttons);
        add(note);
        add(problem);
        add(together);
        refresh();
    }

    Turn getTurn() {
        return turn;
    }

    /**
     * Shown while two or more of the answer's changes that Accept all applies are open; says
     * what stands in the way.
     */
    void refresh() {
        int open = 0;
        int sheets = 0;
        boolean drawn = false;
        for (Proposal card : turn.getProposals()) {
            // Only what Accept all applies: a test card writes a file, a reuse card opens
            // Import terms and a step card runs a step, each accepted on its own card (R7, N3,
            // 1.159.0).
            if (card.getStatus() == Proposal.Status.OFFERED && card.getAction() != null
                    && card.getAction() != Proposal.Action.ADD_TEST
                    && card.getAction() != Proposal.Action.REUSE
                    && card.getAction() != Proposal.Action.RUN) {
                open++;
                if (card.getAction().isSheet()) {
                    sheets++;
                }
                drawn |= card.getAction().isLogic() || card.getAction().isNewTerm();
            }
        }
        setVisible(open >= 2);
        // Which Undo takes Accept all back: the Sheets tab's for sheet cards alone; with changes
        // to the ontology, the sheet cards stay on their own cards.
        boolean allSheets = sheets > 0 && sheets == open;
        note.setText(allSheets ? ONE_SHEETS_UNDO : sheets > 0 ? SHEET_CARDS_APART : ONE_EDIT_UNDO);
        acceptAll.setToolTipText(allSheets ? TIP_SHEETS_UNDO : TIP_EDIT_UNDO);
        // Only for changes a board draws - to the logic, or new terms - and while one is open.
        showOnBoard.setVisible(drawn && actions.canShowOnBoard(turn));
        count.setText(open + " changes in this answer");
        String conflict = open >= 2 ? actions.conflicts(turn) : null;
        acceptAll.setEnabled(conflict == null);
        String why = conflict != null ? conflict : refused;
        problem.setText(why == null ? "" : why);
        problem.setVisible(why != null);
        // Of the changes the reasoner had: once one is decided on its own, Accept all would apply
        // others, and the verdict is not theirs.
        ProposalCheck.Check check = turn.getTogetherChanges() == open ? turn.getTogetherCheck()
                : null;
        together.setVisible(check != null);
        if (check != null) {
            together.setText(check.describe());
            together.setForeground(check.getError() != null ? Bubble.muted()
                    : ProposalCard.colorOf(check));
        }
        changed();
    }

    private void changed() {
        measuredWidth = -1;
        revalidate();
        repaint();
    }

    @Override
    public int heightAt(int width) {
        if (width == measuredWidth) {
            return measuredHeight;
        }
        setSize(width, Math.max(getHeight(), 1));
        measuredHeight = getLayout().preferredLayoutSize(this).height;
        measuredWidth = width;
        return measuredHeight;
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Color line = Bubble.blend(Bubble.muted(), Bubble.background(), 0.45);
            g.setColor(line);
            g.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3, 12, 12);
        } finally {
            g.dispose();
        }
    }

    // ------------------------------------------------------------------ for tests

    /** Everything the bar says, in order. */
    String text() {
        StringBuilder out = new StringBuilder(count.getText()).append('\n');
        for (JTextArea area : new JTextArea[] {note, problem, together}) {
            if (area.isVisible()) {
                out.append(area.getText()).append('\n');
            }
        }
        return out.toString();
    }
}

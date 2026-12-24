package de.fizkarlsruhe.ise.ontoboard.assistant.ui;

import de.fizkarlsruhe.ise.ontoboard.assistant.chat.Turn;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.Proposal;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.ProposalCheck;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.ProposedSheetChange;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.ProposedStep;
import de.fizkarlsruhe.ise.ontoboard.assistant.reuse.ReuseCandidates;
import de.fizkarlsruhe.ise.ontoboard.canvas.StillCaret;
import de.fizkarlsruhe.ise.ontoboard.canvas.WrapLayout;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.JTextPane;
import javax.swing.UIManager;
import javax.swing.text.BadLocationException;
import javax.swing.text.SimpleAttributeSet;
import javax.swing.text.StyleConstants;
import javax.swing.text.StyledDocument;

/**
 * One proposal, as the person decides on it: what would change (the old value struck through,
 * the new one under it), why, what the reasoner says about a removal, and Accept, Reject or
 * Revise…. A card that cannot be applied says why and offers Revise…; decided cards stay in the
 * conversation, marked.
 */
final class ProposalCard extends JPanel implements StackLayout.Measured {

    private static final long serialVersionUID = 1L;
    static final Color GOOD = new Color(0x2e, 0x7d, 0x32);
    static final Color WARN = new Color(0x9a, 0x4f, 0x00);

    /** What the buttons do - a card's, and its answer's bar's; the panel passes them on. */
    interface Actions {
        void accept(Proposal proposal);

        void reject(Proposal proposal);

        /** @return whether the request was sent */
        boolean revise(Proposal proposal, String request);

        /** The answer's open changes as one change (N9): null when applied, else why not. */
        String acceptAll(Turn turn);

        void rejectAll(Turn turn);

        /** Why the answer's open changes cannot be accepted together, or null. */
        String conflicts(Turn turn);

        /** Whether a board is open to draw an answer's changes on (N10, 1.158.0). */
        default boolean canShowOnBoard(Turn turn) {
            return false;
        }

        /** Draws the answer's open changes on the board (N10): null when drawn, else why not. */
        default String showOnBoard(Turn turn) {
            return null;
        }

        /** A test card's Undo (1.159.0, C4): whether its file was removed. */
        default boolean undoTest(Proposal proposal) {
            return false;
        }
    }

    private final Actions actions;
    private Proposal proposal;
    private ProposalCheck.Check check;

    private final JLabel title = new JLabel();
    private final JLabel badge = new JLabel();
    private final JTextPane change = new JTextPane();
    private final JTextArea reason = area();
    private final JTextArea notes = area();
    private final JTextArea verdict = area();
    private final JTextArea problem = area();
    private final JButton accept = new JButton("Accept");
    /** A test card's own Undo (1.159.0, C4): Edit > Undo does not take a file back. */
    private final JButton undo = new JButton("Undo");
    private final JButton reject = new JButton("Reject");
    private final JButton revise = new JButton("Revise…");
    private final JPanel buttons = new JPanel(new WrapLayout(FlowLayout.LEFT, 4, 1));
    private final JPanel reviseRow = new JPanel(new BorderLayout(4, 0));
    private final JTextField reviseText = new JTextField();
    private int measuredWidth = -1;
    private int measuredHeight;

    ProposalCard(Proposal proposal, ProposalCheck.Check check, Actions actions) {
        super(new StackLayout(3));
        this.actions = actions;
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 10));
        title.setFont(title.getFont().deriveFont(Font.BOLD));
        change.setCaret(new StillCaret());
        change.setEditable(false);
        change.setOpaque(false);
        change.setBorder(BorderFactory.createEmptyBorder());
        reason.setFont(reason.getFont().deriveFont(Font.ITALIC));
        reason.setForeground(Bubble.muted());
        problem.setForeground(WARN);

        accept.setToolTipText("Apply it to the ontology: one change, undone with Edit > Undo.");
        accept.addActionListener(event -> actions.accept(this.proposal));
        reject.setToolTipText("Decline it. Nothing changes.");
        reject.addActionListener(event -> actions.reject(this.proposal));
        revise.setToolTipText("Ask for a different version, in your words.");
        revise.addActionListener(event -> {
            reviseRow.setVisible(true);
            reviseText.requestFocusInWindow();
            changed();
        });
        buttons.setOpaque(false);
        buttons.add(accept);
        buttons.add(reject);
        buttons.add(revise);
        undo.setToolTipText("Remove the test's file, if it is as this card wrote it. Edit > Undo"
                + " does not take a file back.");
        undo.addActionListener(event -> actions.undoTest(this.proposal));
        buttons.add(undo);

        JButton send = new JButton("Send");
        JButton cancel = new JButton("Cancel");
        send.addActionListener(event -> sendRevision());
        reviseText.addActionListener(event -> sendRevision());
        reviseText.setToolTipText("What should be different? Enter sends it.");
        cancel.addActionListener(event -> {
            reviseRow.setVisible(false);
            changed();
        });
        JPanel reviseButtons = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        reviseButtons.setOpaque(false);
        reviseButtons.add(send);
        reviseButtons.add(cancel);
        reviseRow.setOpaque(false);
        reviseRow.add(reviseText, BorderLayout.CENTER);
        reviseRow.add(reviseButtons, BorderLayout.EAST);
        reviseRow.setVisible(false);

        JPanel head = new JPanel(new BorderLayout(6, 0));
        head.setOpaque(false);
        head.add(title, BorderLayout.CENTER);
        head.add(badge, BorderLayout.EAST);
        add(head);
        add(change);
        add(reason);
        add(notes);
        add(verdict);
        add(problem);
        add(buttons);
        add(reviseRow);
        this.check = check;
        show(proposal);
    }

    static JTextArea area() {
        JTextArea area = new JTextArea();
        // Its caret never scrolls the conversation (Task 44, 1.160.0): a check's verdict,
        // set after the answer, scrolled the column to the verdict's end, and the card's
        // Accept and Reject under it went out of sight.
        area.setCaret(new StillCaret());
        area.setEditable(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setOpaque(false);
        area.setBorder(BorderFactory.createEmptyBorder());
        Font font = UIManager.getFont("Label.font");
        if (font != null) {
            area.setFont(font);
        }
        return area;
    }

    Proposal getProposal() {
        return proposal;
    }

    /** Shows the proposal in its current status. */
    void show(Proposal next) {
        this.proposal = next;
        title.setText(next.describe());
        // A narrow column cuts a long title with "...", a new class's parent first: whole on
        // hover (N6, 1.159.0).
        title.setToolTipText(next.describe());
        Proposal.Status status = next.getStatus();
        // 1.160.0, M27: Accept pressed a step's button, which cannot say whether its form then
        // ran: the card says "Ran", as the decisions' table records it.
        badge.setText(status == Proposal.Status.ACCEPTED && next.getAction() == Proposal.Action.RUN
                ? "Ran" : status == Proposal.Status.ACCEPTED ? "Accepted ✓"
                : status == Proposal.Status.REJECTED ? "Rejected"
                        : status == Proposal.Status.REVISED ? "Revision asked"
                                : status == Proposal.Status.INVALID ? "Cannot be applied" : "");
        badge.setForeground(status == Proposal.Status.ACCEPTED ? GOOD
                : status == Proposal.Status.INVALID ? WARN : Bubble.muted());
        writeChange(next);
        String why = next.getReason() == null ? "" : next.getReason().trim();
        reason.setText(why.isEmpty() ? "" : "Why: " + why);
        reason.setVisible(!why.isEmpty());
        notes.setText(String.join("\n", next.getNotes()));
        notes.setForeground(WARN);
        notes.setVisible(!next.getNotes().isEmpty() && status != Proposal.Status.INVALID);
        problem.setText(next.getProblem() == null ? "" : next.getProblem());
        problem.setVisible(status == Proposal.Status.INVALID);
        boolean open = status == Proposal.Status.OFFERED;
        boolean test = next.getAction() == Proposal.Action.ADD_TEST;
        boolean reuse = next.getAction() == Proposal.Action.REUSE;
        boolean sheet = next.getAction() != null && next.getAction().isSheet();
        boolean run = next.getAction() == Proposal.Action.RUN;
        accept.setToolTipText(run ? "Run " + nonNull(next.getStep().getActionLabel())
                + " for this step, as its menu item does. Edit > Undo does not take a run back."
                : test ? "Write the test into the project, as a file: undone with"
                + " this card's Undo, not Edit > Undo."
                : sheet ? "Make the change in the Sheets tab: one change, undone with Undo there,"
                        + " not Edit > Undo. Saving the sheet is yours."
                : reuse && next.getReuse().isImportedAlready()
                        ? "Use it as it is: the project imports it already."
                : reuse && next.getReuse().getCandidate() != null
                        && next.getReuse().getCandidate().getWhere()
                                == ReuseCandidates.Where.LIBRARY
                        ? "Open the pattern library at this pattern, with the term selected; you"
                                + " press Import terms there. It says what it wrote, and its"
                                + " files stay in the project."
                : reuse ? "Open Import terms with this term, its source and method filled in;"
                        + " you press Import there. It says what it wrote, and its files stay"
                        + " in the project."
                : "Apply it to the ontology: one change, undone with Edit > Undo.");
        undo.setVisible(test && status == Proposal.Status.ACCEPTED);
        accept.setVisible(open);
        reject.setVisible(open || status == Proposal.Status.INVALID);
        reject.setText(open ? "Reject" : "Dismiss");
        revise.setVisible(open || status == Proposal.Status.INVALID);
        buttons.setVisible(accept.isVisible() || reject.isVisible() || revise.isVisible()
                || undo.isVisible());
        if (!revise.isVisible()) {
            reviseRow.setVisible(false);
        }
        showCheck();
        changed();
    }

    void setCheck(ProposalCheck.Check next) {
        this.check = next;
        showCheck();
        changed();
    }

    private void showCheck() {
        boolean logic = proposal.getAction() != null && proposal.getAction().isLogic()
                && proposal.getStatus() != Proposal.Status.INVALID;
        verdict.setVisible(logic);
        if (!logic) {
            return;
        }
        if (check == null) {
            verdict.setText("Checking with the reasoner, on a copy…");
            verdict.setForeground(Bubble.muted());
        } else {
            verdict.setText(check.describe());
            verdict.setForeground(colorOf(check));
        }
    }

    /**
     * Green when the change solves the problem, or changes a sound ontology and breaks nothing;
     * amber otherwise.
     */
    static Color colorOf(ProposalCheck.Check check) {
        boolean soundBefore = check.isConsistentBefore()
                && check.getUnsatisfiableBefore().isEmpty();
        return check.isSolved() || (soundBefore && check.isSafe()) ? GOOD : WARN;
    }

    /** What OntoBoard saw, in the card's own font: muted, never struck through (N6). */
    private static SimpleAttributeSet muted() {
        SimpleAttributeSet words = new SimpleAttributeSet();
        StyleConstants.setForeground(words, Bubble.muted());
        return words;
    }

    /** A test's query: muted, never struck through. */
    private static SimpleAttributeSet old(SimpleAttributeSet struck) {
        SimpleAttributeSet query = new SimpleAttributeSet();
        StyleConstants.setForeground(query, Bubble.muted());
        StyleConstants.setFontFamily(query, java.awt.Font.MONOSPACED);
        return query;
    }

    private static String nonNull(String text) {
        return text == null ? "" : text;
    }

    private void writeChange(Proposal next) {
        StyledDocument document = change.getStyledDocument();
        SimpleAttributeSet old = new SimpleAttributeSet();
        StyleConstants.setStrikeThrough(old, true);
        StyleConstants.setForeground(old, Bubble.muted());
        SimpleAttributeSet added = new SimpleAttributeSet();
        String language = next.getLanguage() == null ? "" : "  @" + next.getLanguage();
        try {
            document.remove(0, document.getLength());
            // As Accept writes them, under the ontology's names (review 1.139.0 I1).
            if (next.getAction() == Proposal.Action.REMOVE_AXIOM) {
                document.insertString(0, nonNull(next.getShownAxiom()), old);
            } else if (next.getAction() == Proposal.Action.ADD_AXIOM
                    || (next.getAction() != null && next.getAction().isNewTerm())) {
                // C1 (1.158.0): a new term as what it adds, under the name the answer gave.
                document.insertString(0, nonNull(next.getShownAxiom()), added);
            } else if (next.getAction() == Proposal.Action.RUN) {
                // C6 (1.159.0): what OntoBoard saw, and what Accept runs.
                ProposedStep step = next.getStep();
                if (step.isOffered()) {
                    document.insertString(0, nonNull(step.getWords()) + "\n", muted());
                    document.insertString(document.getLength(), "Accept runs "
                            + nonNull(step.getActionLabel()) + ", as its menu item does.",
                            added);
                }
            } else if (next.getAction() == Proposal.Action.ADD_TEST) {
                // C4 (1.159.0): the file Accept writes, how Build asks it, and its query.
                String file = next.getTest().getFile();
                if (file != null) {
                    document.insertString(0, file + ", asked by Build of the asserted axioms with"
                            + " the imports:\n", added);
                    document.insertString(document.getLength(),
                            nonNull(next.getTest().getText()).trim(), old(old));
                }
            } else if (next.getAction() == Proposal.Action.REUSE) {
                // C3 (1.159.0): the term, where OntoBoard found it, and how it is brought in.
                ReuseCandidates.Candidate found = next.getReuse().getCandidate();
                if (found != null) {
                    document.insertString(0, found.getLabel() + "  <" + found.getIri() + ">\n",
                            added);
                    document.insertString(document.getLength(), found.getWhere().getWords()
                            + ": " + found.getSource() + (next.getReuse().isImportedAlready()
                                    ? "" : found.getWhere() == ReuseCandidates.Where.LIBRARY
                                    ? "\nThe pattern library brings it: you choose there which"
                                            + " of the pattern's terms come with it"
                                    // 1.160.0, M14: what the method brings, in words.
                                    : "\nImport terms brings it with "
                                            + next.getReuse().getMethod().getLabel() + ": "
                                            + next.getReuse().getMethod().getBrings())
                            + (found.getDefinition() == null ? ""
                                    : "\n" + found.getDefinition()), old(old));
                }
            } else if (next.getAction() != null && next.getAction().isSheet()) {
                // C5 (1.159.0): where in the sheet; what the cell held, struck through, and what
                // it will hold - or the new row's cells.
                ProposedSheetChange sheet = next.getSheetChange();
                document.insertString(0, sheet.where(next.getAction()) + "\n", old(old));
                if (next.getAction() == Proposal.Action.ADD_ROW) {
                    document.insertString(document.getLength(),
                            String.join("\n", sheet.cellLines()), added);
                } else {
                    if (!sheet.getWas().isEmpty()) {
                        document.insertString(document.getLength(), sheet.getWas() + "\n", old);
                    }
                    document.insertString(document.getLength(), next.getValueText(), added);
                }
            } else if (next.getAction() == Proposal.Action.REPLACE_AXIOM) {
                document.insertString(0, nonNull(next.getShownAxiom()) + "\n", old);
                document.insertString(document.getLength(), nonNull(next.getShownWith()),
                        added);
            } else {
                for (String was : next.getReplaced()) {
                    document.insertString(document.getLength(), was + "\n", old);
                }
                document.insertString(document.getLength(), next.getValueText() + language,
                        added);
            }
        } catch (BadLocationException impossible) {
            throw new IllegalStateException(impossible);
        }
        change.setVisible(document.getLength() > 0);
    }

    private void sendRevision() {
        String typed = reviseText.getText().trim();
        if (typed.isEmpty()) {
            return;
        }
        // Kept when not sent - while an answer is still coming - so nothing typed is lost.
        if (actions.revise(proposal, typed)) {
            reviseText.setText("");
            reviseRow.setVisible(false);
            reviseText.setToolTipText("What should be different? Enter sends it.");
        } else {
            // Said on the card, not only in a tooltip (1.138.0 R10); the session's own notice
            // says why when it refused for another reason.
            problem.setText("Not sent - your text is kept. If an answer is still coming, send"
                    + " it again when it has finished.");
            problem.setVisible(true);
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
            Color accent = proposal.getStatus() == Proposal.Status.ACCEPTED ? GOOD
                    : proposal.getStatus() == Proposal.Status.INVALID ? WARN
                            : UIManager.getColor("List.selectionBackground") == null
                                    ? new Color(0x2f, 0x6f, 0xd0)
                                    : UIManager.getColor("List.selectionBackground");
            g.setColor(Bubble.blend(accent, Bubble.background(), 0.08));
            g.fillRoundRect(1, 1, getWidth() - 2, getHeight() - 2, 12, 12);
            g.setColor(Bubble.blend(accent, Bubble.background(), 0.55));
            g.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3, 12, 12);
            g.fillRect(1, 8, 3, getHeight() - 16);
        } finally {
            g.dispose();
        }
    }

    // ------------------------------------------------------------------ for tests

    /** The change as the card shows it. For tests. */
    JTextPane changePane() {
        return change;
    }

    JButton acceptButton() {
        return accept;
    }

    JButton undoButton() {
        return undo;
    }

    JButton reviseButton() {
        return revise;
    }

    JTextField reviseField() {
        return reviseText;
    }

    /** Everything the card says, in order. */
    String text() {
        StringBuilder out = new StringBuilder();
        for (JComponent part : new JComponent[] {title, badge}) {
            out.append(((JLabel) part).getText()).append('\n');
        }
        out.append(change.getText()).append('\n');
        for (JTextArea area : new JTextArea[] {reason, notes, verdict, problem}) {
            if (area.isVisible()) {
                out.append(area.getText()).append('\n');
            }
        }
        return out.toString();
    }
}

package de.fizkarlsruhe.ise.ontoboard.views;

import com.mxgraph.model.mxGeometry;
import de.fizkarlsruhe.ise.ontoboard.assistant.host.BoardProposal;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.Proposal;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.ProposedTerms;
import de.fizkarlsruhe.ise.ontoboard.canvas.CanvasMembership;
import de.fizkarlsruhe.ise.ontoboard.canvas.SchemaGraph;
import de.fizkarlsruhe.ise.ontoboard.layout.CanvasLayout;
import de.fizkarlsruhe.ise.ontoboard.model.OntologyProjection;
import de.fizkarlsruhe.ise.ontoboard.model.Projection;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import javax.swing.JComponent;
import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLOntology;

/**
 * The assistant's proposal on a board (N10, 1.158.0): the one answer shown - one at a time -
 * drawn over the board's projection at every drawing, and the bar above the board that names it.
 *
 * <p>Nothing of it is a member of the board: membership is saved with the board and drops what the
 * ontology does not declare, and a self-arranging board arranges itself again when its members
 * change. The preview is added to the projection instead, so Hide - or the answer decided - leaves
 * the board exactly as it was, the classes brought on gone with it. Kept apart from the view so a
 * test can draw a board with it.
 *
 * <p>A right-click on a box or line of it offers the change behind it (N11): accepted, rejected,
 * renamed - a new class or relation, before anything is written - or sent back to the assistant,
 * as its card in the column would be. The boxes of a change accepted stay on the board where the
 * preview drew them.
 */
final class ProposalOnTheBoard {

    private static final org.slf4j.Logger LOGGER =
            org.slf4j.LoggerFactory.getLogger(ProposalOnTheBoard.class);

    /** What the bar says when the shown answer's changes could not be drawn. */
    static final String CANNOT_DRAW = "The assistant's changes could not be drawn on the board."
            + " They are still in the assistant's column, to accept or reject there.";

    /**
     * What the bar says once nothing of the answer is drawn, while it still says why a decision
     * made on the board did nothing (N11 review): the answer's last open change no longer fitting
     * takes the answer off the board with it.
     */
    static final String ENDED = "Nothing of the assistant's answer is drawn on the board now.";

    /** A menu's first line is cut to this many characters, the whole of it in its tooltip. */
    private static final int SAID_AT_MOST = 90;

    /**
     * What the board does with the boxes of changes accepted (N11): keeps each where it is drawn,
     * a member under the term it stays as - and the view saves the board. Asked also when they
     * drew no box: a new relation is one only where properties are drawn as boxes (Task 19).
     */
    interface Keeping {
        /** @param places by the id a box is drawn with, the term it stays on the board as */
        void keep(Map<String, String> places);
    }

    /** Asks the person for a line of words: what they typed, or null when they cancelled. */
    interface Asking {
        String ask(String title, String question, String initial);
    }

    private final Runnable redraw;
    private final Keeping keeping;
    private final ProposalBar bar;
    private Asking asking;
    private BoardProposal shown;
    /** Of the answer shown, also one that draws nothing; null with none, or when it broke. */
    private ProposalPreview preview;
    /** Whether the answer shown has yet to be brought into view: {@link #toBringIntoView}. */
    private boolean unseen;
    /** What was typed for a revision the session did not send, and for which change (N11). */
    private String unsent;
    private int unsentFor;
    /** Why the last decision made on the board did nothing, while the bar says so; else null. */
    private String told;

    /**
     * @param redraw draws the board again, with {@link #over}
     * @param keeping what the board does with the boxes of changes accepted
     */
    ProposalOnTheBoard(Runnable redraw, Keeping keeping) {
        this.redraw = redraw;
        this.keeping = keeping;
        this.bar = new ProposalBar(this::acceptAll, this::rejectAll, this::hide);
        this.asking = (title, question, initial) -> (String) JOptionPane.showInputDialog(bar,
                question, title, JOptionPane.PLAIN_MESSAGE, null, null, initial);
        bar.setVisible(false);
    }

    /** How the board's dialogs ask the person; a test answers them itself. */
    void asking(Asking asking) {
        this.asking = asking;
    }

    /** Draws this answer's open changes over the board, instead of any other's. */
    void show(BoardProposal proposal) {
        if (proposal != shown) {
            tell(null);
            unseen = proposal != null;
        }
        shown = proposal;
        if (proposal != null) {
            proposal.whenAccepted(this::accepted);
        }
        redraw.run();
    }

    /**
     * Takes the preview off: the board as the ontology has it. The answer stays off the board while
     * its cards are decided in the column, until it is shown again. Hide on a bar that only says
     * why a decision did nothing takes the bar away.
     */
    void hide() {
        if (shown != null) {
            shown.hide();
        }
        shown = null;
        tell(null);
        redraw.run();
    }

    /**
     * Takes the preview off without saying the person hid it (N6, 1.159.0): the session ends it -
     * none of its changes open, the conversation cleared, the column closed - or another board of
     * the window draws it now. Taken off as Hide takes it, it was marked hidden, and the session
     * drew it on no board after that.
     */
    void end() {
        shown = null;
        tell(null);
        redraw.run();
    }

    /**
     * Says on the bar why a decision made on the board did nothing; null clears it (N11). Said also
     * when the answer left the board with that decision - its last open change no longer fitting:
     * the bar stays, with nothing left to decide on it, until Hide (review).
     */
    private void tell(String why) {
        told = why;
        bar.refuse(why);
        if (why != null && shown == null) {
            ended();
        }
    }

    /** The bar with nothing of the answer drawn, saying why the last decision did nothing. */
    private void ended() {
        bar.say(ENDED);
        bar.deciding(false);
        bar.setVisible(true);
    }

    /** The answer shown, or null. */
    BoardProposal shown() {
        return shown;
    }

    /**
     * The board's projection with the shown answer's open changes over it, and the bar saying
     * what they are; the projection as it is, and no bar, when none is shown or none is open -
     * unless the answer left the board with a decision made on it that did nothing, which the bar
     * still says.
     */
    Projection over(OWLOntology ontology, Set<String> members, boolean showExpressions,
            SchemaCanvasView.Drawing drawing, Projection projection) {
        Projection drawn;
        try {
            preview = shown == null ? null
                    : ProposalPreview.of(ontology, members, shown.open(), showExpressions, drawing);
            drawn = preview == null || preview.isEmpty() ? null : preview.over(projection);
        } catch (RuntimeException broke) {
            // Drawn at every drawing: what breaks in a preview must not cost the board.
            LOGGER.warn("OntoBoard: the assistant's changes could not be drawn on the board", broke);
            preview = null;
            bar.say(CANNOT_DRAW);
            bar.deciding(true);
            bar.setVisible(true);
            return projection;
        }
        if (drawn == null) {
            if (told != null && shown == null) {
                ended();
            } else {
                bar.setVisible(false);
            }
            return projection;
        }
        bar.say(preview.sentence());
        bar.deciding(true);
        bar.setVisible(true);
        return drawn;
    }

    /**
     * The boxes to bring into view now that the board has drawn the answer (Task 19): where to look
     * for one just shown - as it comes, or on Show on the board - and none at any drawing after
     * that, so the board stays where it is while its changes are decided. The bar said "3 classes
     * and 4 lines, dashed" above a part of the board that had none of them.
     */
    List<String> toBringIntoView() {
        if (!unseen || preview == null || preview.isEmpty()) {
            return Collections.emptyList();
        }
        unseen = false;
        return preview.whereToLook();
    }

    /** Where the boxes the preview adds go: see {@link ProposalPreview#anchors}. */
    Map<String, String> anchors() {
        return preview == null ? Collections.<String, String>emptyMap() : preview.anchors();
    }

    /** The bar, for the board to put above itself: see {@link #place}. */
    JComponent bar() {
        return bar;
    }

    /** As tall as the bar needs at this width. */
    int barHeightAt(int width) {
        return bar.heightAt(width);
    }

    /**
     * Lays the bar out along the top of a board this wide, and says how much of the board's height
     * it takes; zero while it is hidden. The board is drawn below it rather than under it: drawn
     * over the board, the bar hid the top row, where a new class's parent often is.
     */
    int place(int width, int margin) {
        if (!bar.isVisible()) {
            return 0;
        }
        int gap = margin / 2;
        int barWidth = Math.max(1, width - 2 * margin);
        int height = bar.heightAt(barWidth);
        bar.setBounds(margin, gap, barWidth, height);
        return gap + height + gap;
    }

    /** Accept all: null when applied, else why nothing was - said also once the answer has gone. */
    private String acceptAll() {
        tell(null);
        String why = shown == null ? null : shown.acceptAll();
        tell(why);
        return why;
    }

    private void rejectAll() {
        tell(null);
        if (shown != null) {
            shown.rejectAll();
        }
    }

    /**
     * What a right-click on this box or line offers (N11, 1.158.0): the change behind it, said
     * first, then "Accept this change", "Reject this change", "Rename..." for a new class or
     * relation, and "Ask the assistant to revise..."; a submenu each when several changes draw it.
     * Empty for what is the board's own, and while no answer is shown.
     */
    List<JMenuItem> menuFor(String cellId) {
        BoardProposal on = shown;
        ProposalPreview drawn = preview;
        if (on == null || drawn == null || cellId == null) {
            return Collections.emptyList();
        }
        List<Proposal> cards;
        try {
            cards = drawn.cardsAt(cellId);
        } catch (RuntimeException broke) {
            // Which change draws it could not be told: the column's cards still decide it.
            LOGGER.warn("OntoBoard: which of the assistant's changes draws {} could not be told",
                    cellId, broke);
            return Collections.emptyList();
        }
        List<JMenuItem> menu = new ArrayList<JMenuItem>();
        if (cards.size() == 1) {
            Proposal card = cards.get(0);
            JMenuItem said = new JMenuItem(shortened(said(card)));
            said.setToolTipText(said(card));
            said.setEnabled(false);
            menu.add(said);
            menu.addAll(decisions(on, card));
            return menu;
        }
        for (Proposal card : cards) {
            JMenu one = new JMenu(shortened(said(card)));
            one.setToolTipText(said(card));
            for (JMenuItem item : decisions(on, card)) {
                one.add(item);
            }
            menu.add(one);
        }
        return menu;
    }

    /** What a change is, as its card says it: an axiom's card with its axiom. */
    static String said(Proposal card) {
        String text = card.describe();
        Proposal.Action action = card.getAction();
        if (action == Proposal.Action.ADD_AXIOM || action == Proposal.Action.REMOVE_AXIOM) {
            return text + ": " + card.getShownAxiom();
        }
        if (action == Proposal.Action.REPLACE_AXIOM) {
            return text + ": " + card.getShownAxiom() + " → " + card.getShownWith();
        }
        return text;
    }

    private static String shortened(String text) {
        return text.length() <= SAID_AT_MOST ? text
                : text.substring(0, SAID_AT_MOST - 1) + "…";
    }

    /** The decisions on one change, as its card offers them. */
    private List<JMenuItem> decisions(final BoardProposal on, final Proposal card) {
        List<JMenuItem> items = new ArrayList<JMenuItem>();
        JMenuItem accept = new JMenuItem("Accept this change");
        accept.setToolTipText("Apply it, as its card's Accept does: one Edit > Undo takes it"
                + " back.");
        accept.addActionListener(event -> {
            tell(null);
            tell(on.accept(card));
        });
        items.add(accept);
        JMenuItem reject = new JMenuItem("Reject this change");
        reject.setToolTipText("Decline it, as its card's Reject does. Nothing changes.");
        reject.addActionListener(event -> {
            tell(null);
            on.reject(card);
        });
        items.add(reject);
        if (card.getAction() != null && card.getAction().isNewTerm()) {
            final String kind = card.getAction() == Proposal.Action.ADD_RELATION ? "relation"
                    : "class";
            JMenuItem rename = new JMenuItem("Rename…");
            rename.setToolTipText("Give the new " + kind + " another name before anything is"
                    + " written: its card, its box and every change using it take the new name.");
            rename.addActionListener(event -> rename(on, card, kind));
            items.add(rename);
        }
        JMenuItem revise = new JMenuItem("Ask the assistant to revise…");
        revise.setToolTipText("Say what should be different, as the card's Revise does: the"
                + " assistant answers with a new version.");
        revise.addActionListener(event -> revise(on, card));
        items.add(revise);
        return items;
    }

    private void rename(BoardProposal on, Proposal card, String kind) {
        String name = ProposedTerms.spaced(card.getSubject());
        String typed = asking.ask("Rename the new " + kind, "A new name for '" + name + "':",
                name);
        if (typed == null) {
            return;
        }
        tell(null);
        tell(on.rename(card, typed));
    }

    private void revise(BoardProposal on, Proposal card) {
        String kept = unsent != null && unsentFor == card.getId() ? unsent : "";
        String typed = asking.ask("Ask the assistant to revise", "What should be different?",
                kept);
        if (typed == null || typed.trim().isEmpty()) {
            return;
        }
        tell(null);
        if (on.revise(card, typed.trim())) {
            unsent = null;
            return;
        }
        // Kept, as the card keeps it (1.138.0 R10): the next Ask for this change starts from it.
        unsent = typed.trim();
        unsentFor = card.getId();
        tell("Not sent - what you typed is kept for the next Ask. If an answer is still coming,"
                + " ask again when it has finished.");
    }

    /** Changes of the answer shown were applied: their boxes stay where they are drawn. */
    private void accepted(List<Proposal> applied, Map<IRI, IRI> minted) {
        ProposalPreview drawn = preview;
        if (drawn == null || keeping == null) {
            return;
        }
        Map<String, String> places;
        try {
            places = drawn.keptFor(applied, minted);
        } catch (RuntimeException broke) {
            // Applied all the same: their boxes come on as the board places what is new.
            LOGGER.warn("OntoBoard: where the assistant's accepted changes were drawn could not"
                    + " be told", broke);
            return;
        }
        try {
            keeping.keep(places);
        } catch (RuntimeException broke) {
            // Applied all the same, as above: the board places what is new as it always does.
            LOGGER.warn("OntoBoard: the boxes of the assistant's accepted changes could not be"
                    + " kept where they were drawn", broke);
        }
    }

    /**
     * Keeps boxes where the board draws them now (N11, 1.158.0): each a member of the board under
     * the term it stays as, at the place its box is drawn, as big as its label once it is made. A
     * term already a member - drawn by the preview while a fold or a layer switch hid it - keeps
     * the place and size the board has for it, if it has one; one no longer drawn is passed over.
     * A term the changes made is new, whatever the board has under its identifier: a class taken
     * back with Edit &gt; Undo keeps its place on a board of chosen terms, and the next new class
     * can be given the same identifier (Task 19). A fold over a term kept opens, as it does for a
     * class made under it: what was accepted is not folded out of sight the moment it exists
     * (review).
     *
     * <p>On a board that shows everything, all else the changes brought comes on with them (Task
     * 19): a new relation, no box on a UML-like board, or an imported one they are the first to
     * use. Left to the next drawing it was new to the board, and a board that arranges itself is
     * laid out again for anything new: the classes just accepted went from where they were drawn.
     *
     * @param ontology the ontology with the changes applied, which says what is under a fold
     * @param places by the id a box is drawn with, the term it stays on the board as
     * @param broughtAlong as {@link CanvasMembership#includeNewTerms} takes it
     * @return whether the board is another one now: an accepted definition leaves it as it was
     */
    static boolean keepWhereDrawn(OWLOntology ontology, SchemaGraph graph, CanvasLayout layout,
            Map<String, String> places, Supplier<? extends Collection<String>> broughtAlong) {
        CanvasMembership membership = new CanvasMembership(layout);
        boolean changed = false;
        Set<String> kept = new LinkedHashSet<String>();
        for (Map.Entry<String, String> place : places.entrySet()) {
            Object cell = graph.getCellForId(place.getKey());
            mxGeometry box = cell == null ? null : graph.getModel().getGeometry(cell);
            if (box == null) {
                continue;
            }
            String term = place.getValue();
            // Drawn under an identifier of the preview's own, not its own: made by the changes.
            boolean isNew = !term.equals(place.getKey());
            if (isNew || !membership.contains(term) || !layout.nodes.containsKey(term)) {
                CanvasLayout.NodeLayout at = new CanvasLayout.NodeLayout(box.getX(), box.getY());
                at.w = 0;
                at.h = 0;
                layout.nodes.put(term, at);
                changed = true;
            }
            changed |= membership.add(term);
            kept.add(term);
        }
        if (!kept.isEmpty()) {
            for (String root : new ArrayList<String>(layout.collapsed)) {
                Set<String> under = OntologyProjection.everythingUnder(ontology, root);
                for (String term : kept) {
                    if (!term.equals(root) && under.contains(term)) {
                        changed |= layout.collapsed.remove(root);
                        break;
                    }
                }
            }
        }
        return membership.includeNewTerms(ontology, broughtAlong, SchemaCanvasView.EVERYTHING_LIMIT)
                || changed;
    }
}

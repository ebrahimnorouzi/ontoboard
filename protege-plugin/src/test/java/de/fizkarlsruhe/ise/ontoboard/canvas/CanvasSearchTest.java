package de.fizkarlsruhe.ise.ontoboard.canvas;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.model.CanvasNode;
import de.fizkarlsruhe.ise.ontoboard.model.NodeKind;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import javax.swing.JTextField;
import java.awt.event.FocusEvent;
import org.junit.jupiter.api.Test;

/**
 * Finding a term on the board.
 *
 * <p>The ordering is what is tested, not whether a substring search can find a substring. On a
 * hundred-term board the feature is only as good as its first answer: somebody types {@code marg},
 * looks at what was centred, and either carries on or goes back to the class hierarchy. A search that
 * returns the right set in the wrong order is a search people use once.
 *
 * <p>The ontology here is a trimmed pizza, because that is the ontology the project's own reports use
 * and because it happens to contain the two cases that break naive matching: a term whose name
 * contains another term's name in full ({@code Margherita} inside
 * {@code VegetarianMargheritaBase}), and labels that separate words where the identifier does not
 * ("American Hot" against {@code AmericanHot}).
 */
class CanvasSearchTest {

    private static final String NS = "http://www.co-ode.org/ontologies/pizza/pizza.owl#";

    private static CanvasNode term(String localName, String label) {
        return new CanvasNode(NS + localName, NodeKind.CLASS, label);
    }

    /** A handful of pizza terms, in an order chosen to be unhelpful. */
    private static List<CanvasNode> pizza() {
        return new ArrayList<CanvasNode>(Arrays.asList(
                term("VegetarianMargheritaBase", "Vegetarian Margherita Base"),
                term("AmericanHot", "American Hot"),
                term("Margherita", "Margherita"),
                term("MargheritaTopping", "Margherita Topping"),
                term("Pizza", "pizza"),
                term("NamedPizza", "named pizza")));
    }

    private static List<String> namesOf(List<CanvasNode> nodes) {
        List<String> names = new ArrayList<String>();
        for (CanvasNode node : nodes) {
            names.add(CanvasSearch.localNameOf(node.getId()));
        }
        return names;
    }

    @Test
    void theExactTermComesFirstEvenWhenAnotherNameContainsIt() {
        List<String> found = namesOf(CanvasSearch.matches("margherita", pizza()));

        // The point of the whole class. VegetarianMargheritaBase contains "margherita" too, and is
        // deliberately listed first in the collection - a filter would centre it.
        assertEquals("Margherita", found.get(0));
        assertTrue(found.contains("VegetarianMargheritaBase"), found.toString());
    }

    @Test
    void aPrefixOutranksAMatchInTheMiddle() {
        List<String> found = namesOf(CanvasSearch.matches("marg", pizza()));

        assertEquals(Arrays.asList("Margherita", "MargheritaTopping", "VegetarianMargheritaBase"),
                found);
    }

    @Test
    void searchIsCaseInsensitiveAndIgnoresSurroundingSpace() {
        assertEquals("AmericanHot",
                namesOf(CanvasSearch.matches("  AMERICAN hot ", pizza())).get(0));
    }

    @Test
    void aFullIriFindsItsTerm() {
        // What happens when somebody pastes an identifier out of a ticket or a diff.
        List<String> found = namesOf(CanvasSearch.matches(NS + "AmericanHot", pizza()));

        assertEquals("AmericanHot", found.get(0));
    }

    @Test
    void separatorsInTheQueryDoNotStopAnUnlabelledTermMatching() {
        // The case this exists for: a term added five minutes ago with no rdfs:label yet. Typing the
        // name the way a person says it has to still find it, or the box is only useful on the parts
        // of the ontology that are already finished.
        List<CanvasNode> unlabelled = Collections.singletonList(
                new CanvasNode(NS + "AmericanHot", NodeKind.CLASS, ""));

        assertEquals(1, CanvasSearch.matches("american hot", unlabelled).size());
    }

    @Test
    void aLabelMatchOutranksAnIdentifierMatch() {
        // Two terms, each matching by exactly one of the two routes. The labelled one wins, because
        // the box is meant to speak the ontology's own vocabulary first.
        CanvasNode byLabel = new CanvasNode(NS + "Q0001", NodeKind.CLASS, "Mozzarella");
        CanvasNode byIri = new CanvasNode(NS + "MozzarellaTopping", NodeKind.CLASS, "cheese");

        List<CanvasNode> found = CanvasSearch.matches("mozzarella", Arrays.asList(byIri, byLabel));

        assertSame(byLabel, found.get(0));
    }

    @Test
    void aBlankQueryMatchesNothingRatherThanEverything() {
        assertTrue(CanvasSearch.matches("", pizza()).isEmpty());
        assertTrue(CanvasSearch.matches("   ", pizza()).isEmpty());
        assertTrue(CanvasSearch.matches(null, pizza()).isEmpty());
    }

    @Test
    void theNumberOfMatchesIsCapped() {
        assertEquals(2, CanvasSearch.matches("pizza", pizza(), 2).size());
        assertTrue(CanvasSearch.matches("pizza", pizza(), 0).isEmpty());
    }

    @Test
    void tiesBreakOnTheNameSoTheOrderDoesNotMoveWithTheOntology() {
        // Same rank for both - each matches its label from the start - so only the tie-break
        // decides. Asked twice with the collection reversed: an order that depends on the ontology's
        // axiom order is an order that changes when an unrelated edit happens.
        List<CanvasNode> nodes = new ArrayList<CanvasNode>(Arrays.asList(
                term("Zzz", "spicy zucchini"), term("Aaa", "spicy anchovy")));
        List<String> forwards = namesOf(CanvasSearch.matches("spicy", nodes));
        Collections.reverse(nodes);
        List<String> backwards = namesOf(CanvasSearch.matches("spicy", nodes));

        assertEquals(forwards, backwards);
        assertEquals(Arrays.asList("Aaa", "Zzz"), forwards);
    }

    @Test
    void nullsInTheProjectionAreSkippedRatherThanThrown() {
        List<CanvasNode> withHole = new ArrayList<CanvasNode>(pizza());
        withHole.add(null);

        assertEquals("Margherita", namesOf(CanvasSearch.matches("margherita", withHole)).get(0));
    }

    @Test
    void theShortNameIsWhatAPersonReads() {
        assertEquals("Pizza", CanvasSearch.localNameOf(NS + "Pizza"));
        assertEquals("continuant", CanvasSearch.localNameOf("http://purl.obolibrary.org/obo/continuant"));
        assertEquals("", CanvasSearch.localNameOf(null));
        // A namespace with nothing after its separator falls back to the segment before it. The
        // answer matters less than that it is never the empty string, which would match every query
        // typed and put every unlabelled term at the top of every search.
        assertEquals("pizza.owl#", CanvasSearch.localNameOf(NS));
    }

    @Test
    void anUnlabelledTermIsNamedByItsShortName() {
        assertEquals("AmericanHot",
                CanvasSearch.nameOf(new CanvasNode(NS + "AmericanHot", NodeKind.CLASS, "  ")));
        assertEquals("American Hot", CanvasSearch.nameOf(term("AmericanHot", "American Hot")));
    }

    /**
     * The first Enter after typing stays on the match typing went to (1.135.1, Windows study
     * rehearsal). Typing "egg boiling" showed "(1 of 3) egg boiling"; Enter, which the trouble
     * table and every user expects to confirm it, jumped to "(2 of 3) egg boiling dataset".
     */
    @Test
    void enterRightAfterTypingStaysOnTheMatchTypingWentTo() {
        assertEquals(0, CanvasSearch.step(0, 3, +1, false));
        assertEquals(1, CanvasSearch.step(0, 3, +1, true));
        assertEquals(0, CanvasSearch.step(2, 3, +1, true));
    }

    @Test
    void shiftEnterStillGoesBackAndNothingToStepThroughIsHarmless() {
        assertEquals(2, CanvasSearch.step(0, 3, -1, false));
        assertEquals(1, CanvasSearch.step(2, 3, -1, true));
        assertEquals(0, CanvasSearch.step(0, 0, +1, false));
        assertEquals(0, CanvasSearch.step(7, 1, +1, true));
    }

    /** After the board is drawn again the Find box stays on the term it was on. */
    @Test
    void aBoardDrawnAgainKeepsTheMatchTheFindBoxWasOn() {
        CanvasNode boiling = term("Boiling", "egg boiling");
        CanvasNode report = term("Report", "egg boiling report");
        CanvasNode dataset = term("Dataset", "egg boiling dataset");
        List<CanvasNode> after = CanvasSearch.matches("egg boiling",
                Arrays.asList(boiling, report, dataset));
        assertEquals(Arrays.asList(boiling, dataset, report), after);
        assertEquals(2, CanvasSearch.indexOf(after, report.getId()));
        assertEquals(-1, CanvasSearch.indexOf(after, NS + "Gone"));
        assertEquals(-1, CanvasSearch.indexOf(after, null));
    }

    /**
     * A click into the Find box selects what it still says, so typing replaces it (1.135.1,
     * Windows study rehearsal): a participant who had used Find in T3 typed `report` after
     * `egg boiling` in T4 and got "egg boilingreport" and no match.
     */
    @Test
    void comingBackToTheFindBoxSelectsWhatItStillSays() throws Exception {
        JTextField find = new JTextField("egg boiling");
        javax.swing.JPanel board = new javax.swing.JPanel();
        javax.swing.JPanel view = new javax.swing.JPanel();
        view.add(board);
        view.add(find);
        find.setCaretPosition(find.getText().length());
        CanvasSearch.selectAllOnFocus(find);
        // A click into the box from the board beside it, in the same window.
        focusArrives(find, board);
        assertEquals(0, find.getSelectionStart());
        assertEquals(find.getText().length(), find.getSelectionEnd());
        find.replaceSelection("report");
        assertEquals("report", find.getText());
    }

    /**
     * Coming back to Protégé from another window leaves the text and the caret as they were
     * (1.135.1 review). A participant reads the guide in another window: "egg bo", Alt+Tab to the
     * guide, back, "iling" - and the box held "iling", because the focus the box gets back with its
     * window selected everything in it.
     */
    @Test
    void comingBackFromAnotherWindowKeepsWhatWasTyped() throws Exception {
        comesBackAsItWas(new JTextField("egg bo"));
    }

    /**
     * And on a Mac (1.156.0's first macOS run): there the box's own caret, macOS's look and feel's,
     * selects everything in it whenever the focus arrives without a click - the window coming back
     * included - so "iling" replaced "egg bo" there although this view's listener left the box
     * alone. What the caret selected on the way in is undone.
     */
    @Test
    void comingBackFromAnotherWindowKeepsWhatWasTypedOnAMac() throws Exception {
        JTextField find = new JTextField("egg bo");
        find.setCaret(new SelectsAllWhenTheFocusArrives());
        comesBackAsItWas(find);
    }

    /** A click into the box on a Mac still selects what it says, as anywhere else. */
    @Test
    void aClickIntoTheFindBoxOnAMacSelectsWhatItSays() throws Exception {
        JTextField find = new JTextField("egg boiling");
        find.setCaret(new SelectsAllWhenTheFocusArrives());
        javax.swing.JPanel board = new javax.swing.JPanel();
        javax.swing.JPanel view = new javax.swing.JPanel();
        view.add(board);
        view.add(find);
        find.setCaretPosition(3);
        CanvasSearch.selectAllOnFocus(find);
        focusLeaves(find, board);
        focusArrives(find, board);
        find.replaceSelection("report");
        assertEquals("report", find.getText());
    }

    /** "egg bo", away to another application and back, "iling"; then a dialog and back. */
    private static void comesBackAsItWas(JTextField find) throws Exception {
        javax.swing.JPanel view = new javax.swing.JPanel();
        view.add(find);
        find.setCaretPosition(find.getText().length());
        CanvasSearch.selectAllOnFocus(find);
        // Another application's window: Java names no component the focus went to or came from.
        focusLeaves(find, null);
        focusArrives(find, null);
        find.replaceSelection("iling");
        assertEquals("egg boiling", find.getText());

        // Another window of this one, a dialog say: not a click within the view either. The caret
        // after what was typed, where typing leaves it (off the event thread it does not move).
        find.setCaretPosition(find.getText().length());
        javax.swing.JPanel elsewhere = new javax.swing.JPanel();
        elsewhere.add(new JTextField());
        focusLeaves(find, elsewhere.getComponent(0));
        focusArrives(find, elsewhere.getComponent(0));
        find.replaceSelection(" dataset");
        assertEquals("egg boiling dataset", find.getText());
    }

    /**
     * The caret of macOS's look and feel as far as these tests go: when the focus arrives with the
     * caret at either end and nothing selected, it selects everything. (It does not when a click
     * brought the focus; these tests make none.)
     */
    private static final class SelectsAllWhenTheFocusArrives extends javax.swing.text.DefaultCaret {
        @Override
        public void focusGained(FocusEvent event) {
            javax.swing.text.JTextComponent box = getComponent();
            int end = box.getDocument().getLength();
            int dot = getDot();
            if (dot == getMark() && dot == 0) {
                box.setCaretPosition(end);
                box.moveCaretPosition(0);
            } else if (dot == getMark() && dot == end) {
                box.setCaretPosition(0);
                box.moveCaretPosition(end);
            }
            super.focusGained(event);
        }
    }

    /** The focus leaving {@code field} for {@code to}, as it does before it can come back. */
    private static void focusLeaves(JTextField field, java.awt.Component to) {
        for (java.awt.event.FocusListener listener : field.getFocusListeners()) {
            listener.focusLost(new FocusEvent(field, FocusEvent.FOCUS_LOST, to == null, to));
        }
    }

    /** The focus arriving in {@code field} from {@code from}, and whatever that queued run. */
    private static void focusArrives(JTextField field, java.awt.Component from) throws Exception {
        for (java.awt.event.FocusListener listener : field.getFocusListeners()) {
            listener.focusGained(new FocusEvent(field, FocusEvent.FOCUS_GAINED, false, from));
        }
        javax.swing.SwingUtilities.invokeAndWait(() -> { });
    }
}

package de.fizkarlsruhe.ise.ontoboard.canvas;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class PrefixColoursTest {

    @Test
    void namespaceIsEverythingUpToTheFinalHash() {
        assertEquals("http://example.org/o#",
                PrefixColours.namespaceOf("http://example.org/o#Person"));
    }

    @Test
    void namespaceFallsBackToTheFinalSlashWhenThereIsNoHash() {
        assertEquals("http://example.org/o/",
                PrefixColours.namespaceOf("http://example.org/o/Person"));
    }

    @Test
    void namespaceOfADelimiterlessIriIsTheWholeString() {
        assertEquals("urn:abc", PrefixColours.namespaceOf("urn:abc"));
    }

    /**
     * The same vocabulary gets the same colour on every board.
     *
     * <p>This is the property the old implementation did not have and the reason it changed. It took
     * {@code PALETTE[assignments.size() % PALETTE.length]}, so the colour depended on how many
     * namespaces had been seen before this one - which meant a board that dropped one namespace and
     * added another handed out a duplicate, and that BFO was blue on one board and green on the next.
     * Persisting the assignment hid it within a session and could not fix it across boards.
     */
    @Test
    void aNamespaceGetsTheSameColourOnEveryBoard() {
        String bfo = "http://purl.obolibrary.org/obo/BFO_0000002";

        String onOneBoard = new PrefixColours(new java.util.LinkedHashMap<String, String>())
                .colourFor(bfo);

        // A second, empty board - and one where two other vocabularies were seen first, which under
        // the old size-keyed scheme was enough to change the answer.
        java.util.Map<String, String> busier = new java.util.LinkedHashMap<String, String>();
        PrefixColours third = new PrefixColours(busier);
        third.colourFor("http://example.org/a#X");
        third.colourFor("http://example.org/b#Y");

        assertEquals(onOneBoard,
                new PrefixColours(new java.util.LinkedHashMap<String, String>()).colourFor(bfo));
        assertEquals(onOneBoard, third.colourFor(bfo));
    }

    /**
     * Two namespaces do not collide until every colour is spoken for.
     *
     * <p>Hashing alone would collide at two namespaces roughly one time in five, which on a board
     * with exactly two vocabularies - the commonest case there is, an edit file and its import - is
     * far too often. The probe forward is what prevents it.
     */
    @Test
    void namespacesDoNotShareAColourWhileOneIsFree() {
        java.util.Map<String, String> board = new java.util.LinkedHashMap<String, String>();
        PrefixColours colours = new PrefixColours(board);
        java.util.Set<String> used = new java.util.HashSet<String>();

        for (int i = 0; i < 5; i++) {
            used.add(colours.colourFor("http://example.org/ns" + i + "#Term"));
        }

        assertEquals(5, used.size(), "five namespaces must get five different colours: " + board);
    }

    @Test
    void theSameNamespaceAlwaysGetsTheSameColour() {
        PrefixColours colours = new PrefixColours(new LinkedHashMap<String, String>());
        String first = colours.colourFor("http://example.org/o#Person");
        String again = colours.colourFor("http://example.org/o#Organization");
        assertEquals(first, again, "two entities in one namespace must share a colour");
    }

    @Test
    void differentNamespacesGetDifferentColours() {
        PrefixColours colours = new PrefixColours(new LinkedHashMap<String, String>());
        String a = colours.colourFor("http://example.org/a#Thing");
        String b = colours.colourFor("http://example.org/b#Thing");
        assertNotEquals(a, b, "distinguishing vocabularies is the whole point");
    }

    /**
     * The assignment must be written back to the caller's map, because that map is the
     * sidecar's {@code prefixColors}. Without persistence the palette would be handed out
     * in projection order and the same ontology would change colour between sessions.
     */
    @Test
    void assignmentsArePersistedIntoTheCallersMap() {
        Map<String, String> store = new LinkedHashMap<String, String>();
        String colour = new PrefixColours(store).colourFor("http://example.org/o#Person");

        assertEquals(1, store.size());
        assertEquals(colour, store.get("http://example.org/o#"));
    }

    @Test
    void aPreviouslyStoredColourIsReusedRatherThanReassigned() {
        Map<String, String> store = new LinkedHashMap<String, String>();
        store.put("http://example.org/o#", "#123456");

        assertEquals("#123456",
                new PrefixColours(store).colourFor("http://example.org/o#Person"),
                "a colour restored from the sidecar must survive, or diagrams would "
                        + "recolour themselves on every restart");
    }

    @Test
    void colourIsAlwaysAHexValueTheStylesheetCanUse() {
        PrefixColours colours = new PrefixColours(new LinkedHashMap<String, String>());
        for (int i = 0; i < 12; i++) {
            String colour = colours.colourFor("http://example.org/ns" + i + "#Thing");
            assertTrue(colour.matches("#[0-9A-Fa-f]{6}"), "not a hex colour: " + colour);
        }
    }

    /**
     * Each outline has its light tint, for a box filled by its namespace (1.157.0, H6): the outline
     * mixed with 88 % white, so the five stay as far apart as their outlines are.
     */
    @Test
    void eachOutlineHasItsTint() {
        assertEquals("#E6F0FA", PrefixColours.tintOf("#2B7FD4"));
        Set<String> tints = new HashSet<String>();
        for (String outline : PrefixColours.palette()) {
            tints.add(PrefixColours.tintOf(outline));
        }
        assertEquals(5, tints.size(), tints.toString());
    }

    /** The board's 13 px bold text, #1A1D21, keeps a contrast of 4.5:1 or more on every tint. */
    @Test
    void everyTintKeepsDarkTextReadable() {
        for (String outline : PrefixColours.palette()) {
            double contrast = contrast(PrefixColours.tintOf(outline), "#1A1D21");
            assertTrue(contrast >= 4.5, outline + "'s tint gives " + contrast);
        }
    }

    /** A fill somebody chose for a namespace wins over its tint; the others keep theirs. */
    @Test
    void aKeptFillWins() {
        Map<String, String> fills = new HashMap<String, String>();
        fills.put("http://example.org/a#", "#FFEEDD");
        PrefixColours colours = new PrefixColours(new HashMap<String, String>(), fills);

        assertEquals("#FFEEDD", colours.fillFor("http://example.org/a#Pizza"));
        assertEquals(PrefixColours.tintOf(colours.colourFor("http://example.org/b#Base")),
                colours.fillFor("http://example.org/b#Base"));
    }

    /**
     * A namespace's fill is the same on every board, as its outline is, and is not written down:
     * only one somebody chose is kept.
     */
    @Test
    void aNamespacesFillIsStable() {
        Map<String, String> fills = new HashMap<String, String>();
        String one = new PrefixColours(new HashMap<String, String>(), fills)
                .fillFor("http://purl.obolibrary.org/obo/BFO_0000001");
        String two = new PrefixColours(new HashMap<String, String>(),
                new HashMap<String, String>()).fillFor("http://purl.obolibrary.org/obo/BFO_0000040");

        assertEquals(one, two);
        assertTrue(fills.isEmpty(), "nothing chosen, nothing kept: " + fills);
    }

    /**
     * A box that names no term - a class expression's, a literal's - has no namespace, so no
     * namespace's outline or fill, and nothing is kept for it (1.159.0, N3). Its id has no # or /
     * and was taken whole as a namespace: each such box took one of the five colours, and the
     * board's file kept one for every expression ever drawn. A datatype's box, keyed by its IRI,
     * takes XSD's namespace.
     */
    @Test
    void aBoxThatNamesNoTermHasNoNamespace() {
        Map<String, String> store = new LinkedHashMap<String, String>();
        PrefixColours colours = new PrefixColours(store);

        for (String derived : new String[] {"exp|5f845e39cdaa", "lit|0c9d2a7e41b3"}) {
            assertNull(PrefixColours.namespaceOf(derived), derived);
            assertNull(colours.colourFor(derived), derived);
            assertNull(colours.fillFor(derived), derived);
        }
        assertTrue(store.isEmpty(), "nothing kept for a box that names no term: " + store);

        String decimal = colours.colourFor("http://www.w3.org/2001/XMLSchema#decimal");
        assertEquals(decimal, store.get("http://www.w3.org/2001/XMLSchema#"));
    }

    /** WCAG's contrast ratio of two colours. */
    private static double contrast(String one, String other) {
        double a = luminance(one);
        double b = luminance(other);
        return (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05);
    }

    private static double luminance(String hex) {
        java.awt.Color colour = java.awt.Color.decode(hex);
        double[] channels = {colour.getRed() / 255.0, colour.getGreen() / 255.0,
            colour.getBlue() / 255.0};
        for (int i = 0; i < 3; i++) {
            channels[i] = channels[i] <= 0.03928 ? channels[i] / 12.92
                    : Math.pow((channels[i] + 0.055) / 1.055, 2.4);
        }
        return 0.2126 * channels[0] + 0.7152 * channels[1] + 0.0722 * channels[2];
    }
}

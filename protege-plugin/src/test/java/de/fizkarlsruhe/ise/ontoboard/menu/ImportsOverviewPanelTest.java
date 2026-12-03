package de.fizkarlsruhe.ise.ontoboard.menu;

import static de.fizkarlsruhe.ise.ontoboard.menu.FindTermsWindowTest.onTheEventThread;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import de.fizkarlsruhe.ise.ontoboard.odk.ImportsOverview;
import java.awt.GraphicsEnvironment;
import java.awt.datatransfer.DataFlavor;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.swing.JTable;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.model.IRI;

/**
 * F6 (1.157.0), N19: Imports graph's table of what each import brings - sortable, copied as text -
 * and a click on an import listing its terms; its nodes sized by their axioms, and the overlaps
 * between imports drawn, orange where they word a shared term differently.
 */
class ImportsOverviewPanelTest {

    /** Three imports as the pizzeria after T5 has them. */
    static ImportsOverview sample() {
        Map<String, Integer> bfoShares = new LinkedHashMap<String, Integer>();
        bfoShares.put("bfo_sdi", 3);
        bfoShares.put("ro", 1);
        Map<String, Integer> sdiShares = new LinkedHashMap<String, Integer>();
        sdiShares.put("bfo", 3);
        sdiShares.put("ro", 1);
        Map<String, Integer> roShares = new LinkedHashMap<String, Integer>();
        roShares.put("bfo", 1);
        roShares.put("bfo_sdi", 1);
        List<ImportsOverview.Row> rows = Arrays.asList(
                new ImportsOverview.Row("bfo", "BOT", 1, 4, 12, "http://example.org/upper", "",
                        "http://example.org/upper/2024-01-01/upper.owl", bfoShares, 1,
                        Arrays.asList(new ImportsOverview.TermLine("object",
                                "http://example.org/upper#object", "chosen", ""),
                                new ImportsOverview.TermLine("continuant",
                                        "http://example.org/upper#continuant", "brought along",
                                        "bfo_sdi")),
                        IRI.create("http://example.org/pizzeria/imports/bfo_import.owl")),
                new ImportsOverview.Row("bfo_sdi", "pattern library", 1, 3, 40, "", "",
                        "not recorded", sdiShares, 1,
                        new ArrayList<ImportsOverview.TermLine>(),
                        IRI.create("http://example.org/pizzeria/imports/bfo_sdi_import.owl")),
                new ImportsOverview.Row("ro", "filter", 1, 1, 7, "http://example.org/ro", "",
                        "not recorded", roShares, 0,
                        new ArrayList<ImportsOverview.TermLine>(),
                        IRI.create("http://example.org/pizzeria/imports/ro_import.owl")));
        List<ImportsOverview.Overlap> overlaps = Arrays.asList(
                new ImportsOverview.Overlap("bfo", "bfo_sdi", 3, 1),
                new ImportsOverview.Overlap("bfo", "ro", 1, 0),
                new ImportsOverview.Overlap("bfo_sdi", "ro", 1, 0));
        return ImportsOverview.made(rows, overlaps);
    }

    /** Sorted by Axioms, the largest first on the second click; numbers as numbers. */
    @Test
    void theTableSortsByEachColumn() throws Exception {
        onTheEventThread(() -> {
            ImportsOverviewPanel panel = new ImportsOverviewPanel(sample(), name -> { });
            JTable table = panel.table();
            int axioms = Arrays.asList(ImportsOverview.COLUMNS).indexOf("Axioms");
            table.getRowSorter().toggleSortOrder(axioms);
            assertEquals("ro", table.getValueAt(0, 0), "7 is the fewest");
            table.getRowSorter().toggleSortOrder(axioms);
            assertEquals("bfo_sdi", table.getValueAt(0, 0), "40 is the most");
            return null;
        });
    }

    /** Copy as text copies the overview's text: the column names, then a line for each. */
    @Test
    void copyAsTextIsTheOverviewsText() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "the clipboard needs a display");
        ImportsOverview overview = sample();
        onTheEventThread(() -> {
            new ImportsOverviewPanel(overview, name -> { }).copyAsText();
            assertEquals(overview.asText(), java.awt.Toolkit.getDefaultToolkit()
                    .getSystemClipboard().getData(DataFlavor.stringFlavor));
            return null;
        });
    }

    /** Choosing an import lists its terms, each with how it came and where else it comes from. */
    @Test
    void aClickListsTheModulesTerms() throws Exception {
        List<String> told = new ArrayList<String>();
        onTheEventThread(() -> {
            ImportsOverviewPanel panel = new ImportsOverviewPanel(sample(), told::add);
            panel.select("bfo");
            assertEquals(2, panel.terms().getRowCount());
            assertEquals("object", panel.terms().getValueAt(0, 0));
            assertEquals("chosen", panel.terms().getValueAt(0, 2));
            assertEquals("bfo_sdi", panel.terms().getValueAt(1, 3));
            assertEquals(Arrays.asList("bfo"), told, "the graph is told which, to show it");
            return null;
        });
    }

    /** A node's height follows its axioms, on a square-root scale, from the base to three times. */
    @Test
    void nodesGrowWithTheirAxioms() {
        int base = ImportsGraphAction.NODE_HEIGHT;
        assertEquals(base, ImportsGraphAction.nodeSize(7, 7, 40));
        assertEquals(3 * base, ImportsGraphAction.nodeSize(40, 7, 40));
        int middle = ImportsGraphAction.nodeSize(12, 7, 40);
        assertTrue(middle > base && middle < 3 * base, String.valueOf(middle));
        assertTrue(ImportsGraphAction.nodeSize(20, 7, 40) > middle, "monotone");
        assertEquals(base, ImportsGraphAction.nodeSize(5, 5, 5), "all alike: the base size");
        assertEquals(base, ImportsGraphAction.nodeSize(-1, 7, 40), "not built: the base size");
    }

    /** Overlaps are dashed; orange where the two imports word a shared term differently. */
    @Test
    void anOverlapWithDifferentWordingIsOrange() {
        String worded = ImportsGraphAction.overlapStyle(new ImportsOverview.Overlap("a", "b", 3,
                1));
        String plain = ImportsGraphAction.overlapStyle(new ImportsOverview.Overlap("a", "b", 3,
                0));
        assertTrue(worded.contains("dashed=1") && plain.contains("dashed=1"));
        assertTrue(worded.contains("strokeColor=" + ImportsGraphAction.WORDED_DIFFERENTLY),
                worded);
        assertFalse(plain.contains(ImportsGraphAction.WORDED_DIFFERENTLY), plain);
    }
}

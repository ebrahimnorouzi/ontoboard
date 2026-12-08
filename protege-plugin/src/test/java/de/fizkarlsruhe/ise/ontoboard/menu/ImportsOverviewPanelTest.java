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

    // ---------- N1 (1.158.0): overlaps one import at a time, and what the number is ----------

    /**
     * A dozen imports that all share terms: 66 dashed curves fanned under the picture of PMDco's
     * size, crossing everything. Now only the imports are drawn - before an import is chosen, and
     * after.
     */
    @Test
    void noOverlapIsDrawnUntilAnImportIsChosen() throws Exception {
        ImportsOverview dozen = dozen();
        onTheEventThread(() -> {
            ImportsGraphAction.Window window = ImportsGraphAction.window(graphOf(dozen), dozen,
                    () -> { });
            assertEquals(12, linesIn(window), "the twelve imports, and no overlap");
            window.overview().select("m01");
            assertEquals(12, linesIn(window), "still none once one is chosen");
            return null;
        });
    }

    /**
     * Choosing an import badges each import that shares terms with it, on its own box - "3
     * shared", orange with "1 worded differently" - and outlines the chosen box. Choosing another
     * puts them back first.
     */
    @Test
    void choosingAnImportBadgesThoseSharingWithIt() throws Exception {
        ImportsOverview sample = sample();
        onTheEventThread(() -> {
            ImportsGraphAction.Window window = ImportsGraphAction.window(graphOf(sample), sample,
                    () -> { });
            assertFalse(label(window, "bfo_sdi").contains("\n"), "no badge before a choice");

            window.overview().select("bfo");
            assertTrue(label(window, "bfo_sdi").endsWith("\n3 shared · 1 worded differently"),
                    label(window, "bfo_sdi"));
            assertTrue(style(window, "bfo_sdi").contains(
                    "strokeColor=" + ImportsGraphAction.WORDED_DIFFERENTLY), style(window, "bfo_sdi"));
            assertTrue(label(window, "ro").endsWith("\n1 shared"), label(window, "ro"));
            assertFalse(style(window, "ro").contains(ImportsGraphAction.WORDED_DIFFERENTLY));
            assertFalse(label(window, "bfo").contains("\n"), "the chosen one has no badge");
            assertTrue(style(window, "bfo").contains("strokeWidth=3"), "it is outlined");

            window.overview().select("ro");
            assertTrue(label(window, "bfo").endsWith("\n1 shared"), label(window, "bfo"));
            assertFalse(style(window, "bfo").contains("strokeWidth=3"), "no longer outlined");
            assertTrue(label(window, "bfo_sdi").endsWith("\n1 shared"), label(window, "bfo_sdi"));
            assertFalse(style(window, "bfo_sdi").contains(ImportsGraphAction.WORDED_DIFFERENTLY),
                    "bfo_sdi and ro word nothing differently");
            assertFalse(label(window, "ro").contains("\n"));
            return null;
        });
    }

    /** The line under the picture says what the number is, then lists the chosen one's sharers. */
    @Test
    void theWindowSaysWhatTheNumberIs() throws Exception {
        ImportsOverview sample = sample();
        onTheEventThread(() -> {
            ImportsGraphAction.Window window = ImportsGraphAction.window(graphOf(sample), sample,
                    () -> { });
            assertEquals("3 pairs of imports share terms. Choose an import to see which others"
                    + " bring the same terms, and how many.", window.line().getText());
            window.overview().select("bfo");
            assertEquals("bfo shares terms with 2 other imports: bfo_sdi 3 (1 worded"
                    + " differently), ro 1.", window.line().getText());
            return null;
        });
    }

    /**
     * The project's own component is said apart - in the summary, and when chosen - and badges
     * nothing: the overlaps are between imports from elsewhere (N1.3).
     */
    @Test
    void theProjectsOwnComponentIsSaidApartAndBadgesNothing() throws Exception {
        List<ImportsOverview.Row> rows = new ArrayList<ImportsOverview.Row>(sample().rows());
        rows.add(new ImportsOverview.Row("qualities.owl", "component", 0, 30, 90, "", "",
                "not recorded", new LinkedHashMap<String, Integer>(), 0,
                new ArrayList<ImportsOverview.TermLine>(),
                IRI.create("http://example.org/pizzeria/components/qualities.owl"), true));
        ImportsOverview withComponent = ImportsOverview.made(rows, sample().overlaps());
        onTheEventThread(() -> {
            de.fizkarlsruhe.ise.ontoboard.odk.ImportsGraph imports = graphOf(withComponent);
            assertTrue(ImportsGraphAction.summarise(imports, withComponent)
                    .endsWith(" · 1 is this project's own component"),
                    ImportsGraphAction.summarise(imports, withComponent));
            ImportsGraphAction.Window window = ImportsGraphAction.window(imports, withComponent,
                    () -> { });
            assertTrue(window.line().getText().startsWith(
                    "3 pairs of imports from elsewhere share terms."), window.line().getText());
            window.overview().select("qualities.owl");
            for (String name : new String[] {"bfo", "bfo_sdi", "ro", "qualities.owl"}) {
                assertFalse(label(window, name).contains("\n"), name + " has no badge");
            }
            assertEquals("qualities.owl is one of this project's own components. What it uses of"
                    + " the imports is not counted as shared: the overlaps are between imports"
                    + " from elsewhere.", window.line().getText());
            return null;
        });
    }

    /**
     * Review Focus 2 (1.158.0): an ontology importing sixty, each sharing terms with its three
     * neighbours either side. The window opens, and choosing one badges exactly those six, within
     * seconds; no line joins two imports.
     */
    @Test
    void sixtyImportsOpenAndBadgeOnlyThoseSharing() throws Exception {
        List<ImportsOverview.Row> rows = new ArrayList<ImportsOverview.Row>();
        List<ImportsOverview.Overlap> overlaps = new ArrayList<ImportsOverview.Overlap>();
        for (int one = 1; one <= 60; one++) {
            Map<String, Integer> shares = new LinkedHashMap<String, Integer>();
            for (int other = Math.max(1, one - 3); other <= Math.min(60, one + 3); other++) {
                if (other != one) {
                    shares.put(String.format("m%02d", other), 2);
                }
                if (other > one) {
                    overlaps.add(new ImportsOverview.Overlap(String.format("m%02d", one),
                            String.format("m%02d", other), 2, 0));
                }
            }
            rows.add(new ImportsOverview.Row(String.format("m%02d", one), "BOT", 1, 1, 10, "", "",
                    "not recorded", shares, 0, new ArrayList<ImportsOverview.TermLine>(),
                    IRI.create(String.format("http://example.org/p/imports/m%02d_import.owl",
                            one))));
        }
        ImportsOverview sixty = ImportsOverview.made(rows, overlaps);
        de.fizkarlsruhe.ise.ontoboard.odk.ImportsGraph imports = graphOf(sixty);
        long started = System.nanoTime();
        onTheEventThread(() -> {
            ImportsGraphAction.Window window = ImportsGraphAction.window(imports, sixty,
                    () -> { });
            window.overview().select("m10");
            assertEquals(60, linesIn(window), "the sixty imports, and no overlap");
            List<String> badged = new ArrayList<String>();
            for (ImportsOverview.Row row : sixty.rows()) {
                if (label(window, row.name()).contains("\n")) {
                    badged.add(row.name());
                }
            }
            assertEquals(Arrays.asList("m07", "m08", "m09", "m11", "m12", "m13"), badged);
            return null;
        });
        long millis = (System.nanoTime() - started) / 1_000_000;
        assertTrue(millis < 10_000, "opened and chosen in " + millis + " ms");
    }

    /** Copy as DOT keeps the overlaps, as dashed lines, for a layout engine of one's own (N1.4). */
    @Test
    void copyAsDotKeepsTheOverlapsAsDashedLines() throws Exception {
        ImportsOverview sample = sample();
        String dot = ImportsGraphAction.withOverlaps(graphOf(sample), sample);
        assertEquals(3, dot.split("style=dashed", -1).length - 1, dot);
        assertTrue(dot.contains("label=\"3\", color=\"" + ImportsGraphAction.WORDED_DIFFERENTLY),
                dot);
    }

    /** Twelve imports, every two sharing terms, now and then worded differently. */
    private static ImportsOverview dozen() {
        List<ImportsOverview.Row> rows = new ArrayList<ImportsOverview.Row>();
        List<ImportsOverview.Overlap> overlaps = new ArrayList<ImportsOverview.Overlap>();
        for (int one = 1; one <= 12; one++) {
            Map<String, Integer> shares = new LinkedHashMap<String, Integer>();
            for (int other = 1; other <= 12; other++) {
                if (other != one) {
                    shares.put(String.format("m%02d", other), one + other);
                }
                if (other > one) {
                    overlaps.add(new ImportsOverview.Overlap(String.format("m%02d", one),
                            String.format("m%02d", other), one + other,
                            (one + other) % 5 == 0 ? 1 : 0));
                }
            }
            rows.add(new ImportsOverview.Row(String.format("m%02d", one), "BOT", 1, one, 10 * one,
                    "", "", "not recorded", shares, 0, new ArrayList<ImportsOverview.TermLine>(),
                    IRI.create(String.format("http://example.org/p/imports/m%02d_import.owl",
                            one))));
        }
        return ImportsOverview.made(rows, overlaps);
    }

    /** The edit file importing each row's ontology, as Imports graph reads it. */
    static de.fizkarlsruhe.ise.ontoboard.odk.ImportsGraph graphOf(ImportsOverview overview)
            throws Exception {
        org.semanticweb.owlapi.model.OWLOntologyManager manager =
                org.semanticweb.owlapi.apibinding.OWLManager.createOWLOntologyManager();
        org.semanticweb.owlapi.model.OWLOntology edit = manager.createOntology(
                IRI.create("http://example.org/edit"));
        for (ImportsOverview.Row row : overview.rows()) {
            manager.createOntology(row.ontologyIri());
            manager.applyChange(new org.semanticweb.owlapi.model.AddImport(edit,
                    manager.getOWLDataFactory().getOWLImportsDeclaration(row.ontologyIri())));
        }
        return de.fizkarlsruhe.ise.ontoboard.odk.ImportsGraph.of(edit, manager);
    }

    /** The lines in the picture. */
    private static int linesIn(ImportsGraphAction.Window window) {
        com.mxgraph.view.mxGraph graph = window.graph().getGraph();
        int lines = 0;
        for (Object edge : graph.getChildEdges(graph.getDefaultParent())) {
            lines++;
            String style = graph.getModel().getStyle(edge);
            assertFalse(style != null && style.contains("dashed=1"), "a dashed line: " + style);
        }
        return lines;
    }

    private static Object cell(ImportsGraphAction.Window window, String name) {
        com.mxgraph.model.mxGraphModel model =
                (com.mxgraph.model.mxGraphModel) window.graph().getGraph().getModel();
        for (Object cell : model.getCells().values()) {
            String id = ((com.mxgraph.model.mxCell) cell).getId();
            if (id != null && (id.endsWith("/" + name + "_import.owl")
                    || id.endsWith("/" + name))) {
                return cell;
            }
        }
        throw new AssertionError("no box for " + name);
    }

    private static String label(ImportsGraphAction.Window window, String name) {
        return String.valueOf(window.graph().getGraph().getModel().getValue(
                cell(window, name)));
    }

    private static String style(ImportsGraphAction.Window window, String name) {
        return window.graph().getGraph().getModel().getStyle(cell(window, name));
    }
}

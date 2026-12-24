package de.fizkarlsruhe.ise.ontoboard.menu;

import static de.fizkarlsruhe.ise.ontoboard.menu.FindTermsWindowTest.onTheEventThread;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import de.fizkarlsruhe.ise.ontoboard.odk.ImportsOverview;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.GraphicsEnvironment;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.swing.JFrame;
import javax.swing.JTable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.model.IRI;

/**
 * M11 (1.160.0): Imports graph's two tables cut their cells. In the pizza project the probe of
 * Task 14 found every one of the 135 terms of its largest import cut in the Term column - 156 px
 * for "https://nfdi.fiz-karlsruhe.de/ontology/..." and the like, the part that tells them apart
 * lost - eight labels cut beside them, and the table of imports cutting "Shared with", "Source",
 * "Repository" and "Version", while How and Also in kept room to spare. Every cell is whole,
 * sideways scrolling allowed, at the opening size and on a 1,280 x 720 screen less its taskbar.
 */
class ImportsGraphCellsFitTest {

    @BeforeEach
    void display() {
        assumeFalse(GraphicsEnvironment.isHeadless(), "the window needs a display");
    }

    @Test
    void everyCellIsWholeAtTheOpeningSize() throws Exception {
        assertEquals("", cut(ImportsGraphAction.OPENING));
    }

    @Test
    void everyCellIsWholeOnA1280By720Screen() throws Exception {
        assertEquals("", cut(new Dimension(1280, 672)));
    }

    /**
     * The cells of both tables wider than their column, with the largest import chosen, in a
     * window of {@code size} laid out but not shown; "" when none is.
     */
    private static String cut(Dimension size) throws Exception {
        ImportsOverview overview = pizza();
        de.fizkarlsruhe.ise.ontoboard.odk.ImportsGraph imports =
                ImportsOverviewPanelTest.graphOf(overview);
        return onTheEventThread(() -> {
            ImportsGraphAction.Window window = ImportsGraphAction.window(imports, overview,
                    () -> { });
            JFrame frame = new JFrame("Imports graph");
            try {
                frame.setContentPane(window.content());
                frame.addNotify();
                frame.setSize(size);
                // A Windows runner at 150 % holds a window near its small screen's size.
                assumeTrue(frame.getSize().equals(size),
                        "the screen holds the window at " + frame.getSize() + " only");
                frame.validate();
                window.overview().select("ontology");
                frame.validate();
                frame.validate();
                List<String> cut = new ArrayList<String>();
                cutIn(window.overview().table(), cut);
                cutIn(window.overview().terms(), cut);
                return cut.isEmpty() ? "" : "in a window of " + size.width + " x " + size.height
                        + ":\n" + String.join("\n", cut);
            } finally {
                frame.dispose();
            }
        });
    }

    private static void cutIn(JTable table, List<String> cut) {
        for (int column = 0; column < table.getColumnCount(); column++) {
            // A cell is its column less the column margin.
            int width = table.getColumnModel().getColumn(column).getWidth()
                    - table.getColumnModel().getColumnMargin();
            for (int row = 0; row < table.getRowCount(); row++) {
                Component cell = table.prepareRenderer(table.getCellRenderer(row, column), row,
                        column);
                if (cell.getPreferredSize().width > width) {
                    cut.add("\"" + table.getValueAt(row, column) + "\" needs "
                            + cell.getPreferredSize().width + " px of the "
                            + table.getColumnName(column) + " column's cells' " + width);
                }
            }
        }
    }

    /** The pizza project's four imports, as the probe saw them; the largest with its terms. */
    private static ImportsOverview pizza() {
        String odp = "http://www.ontologydesignpatterns.org/cp/owl/";
        String nfdi = "https://nfdi.fiz-karlsruhe.de/ontology/";
        List<ImportsOverview.TermLine> terms = Arrays.asList(
                new ImportsOverview.TermLine("quality", "http://purl.obolibrary.org/obo/BFO_0000019",
                        "chosen", ""),
                new ImportsOverview.TermLine("academic discipline", nfdi + "NFDI_0000208",
                        "brought along", ""),
                new ImportsOverview.TermLine("to be replaced with external ontology term",
                        "http://purl.obolibrary.org/obo/IAO_0000589", "brought along", ""),
                new ImportsOverview.TermLine("has narrower transitive",
                        "http://www.w3.org/2004/02/skos/core#narrowerTransitive", "brought along",
                        "classification, componency, price"),
                new ImportsOverview.TermLine("alternative label",
                        "http://www.w3.org/2004/02/skos/core#altLabel", "brought along", ""));
        List<ImportsOverview.Row> rows = new ArrayList<ImportsOverview.Row>();
        String[] patterns = {"classification", "componency", "price"};
        for (String name : patterns) {
            rows.add(new ImportsOverview.Row(name, "pattern library", 4, 2, 14,
                    odp + name + ".owl", "", odp + name + ".owl",
                    sharing(name, patterns), 0, new ArrayList<ImportsOverview.TermLine>(),
                    IRI.create("http://example.org/pizza/imports/" + name + "_import.owl")));
        }
        rows.add(new ImportsOverview.Row("ontology", "custom", 1, 134, 751,
                nfdi + "nfdicore.owl", "https://github.com/ISE-FIZKarlsruhe/nfdicore",
                nfdi + "3.0.4/nfdicore.owl", sharing("ontology", patterns), 0, terms,
                IRI.create("http://example.org/pizza/imports/ontology_import.owl")));
        return ImportsOverview.made(rows, new ArrayList<ImportsOverview.Overlap>());
    }

    /** "Shared with" as the probe showed it: two terms with each of the others. */
    private static Map<String, Integer> sharing(String name, String[] patterns) {
        Map<String, Integer> shares = new LinkedHashMap<String, Integer>();
        for (String other : new String[] {patterns[0], patterns[1], "ontology", patterns[2]}) {
            if (!other.equals(name)) {
                shares.put(other, 2);
            }
        }
        return shares;
    }
}

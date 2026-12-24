package de.fizkarlsruhe.ise.ontoboard.menu;

import static de.fizkarlsruhe.ise.ontoboard.menu.FindTermsWindowTest.onTheEventThread;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import de.fizkarlsruhe.ise.ontoboard.robot.SourceHierarchy;
import de.fizkarlsruhe.ise.ontoboard.robot.TermSearch;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.GraphicsEnvironment;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import javax.swing.JFrame;
import javax.swing.JTable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLObjectProperty;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyManager;

/**
 * M10 (1.160.0): Find terms' Label column, 220 of the table's 780 preferred pixels, cut BFO
 * 2020's long property labels at the window's opening size - "has proper continuant part ..." for
 * both "... at all times" and "... at some time", two rows that then read alike - while the Term
 * column kept 230 for an identifier of 11 characters. Every label shown fits its column, and every
 * identifier its own, in the window at its opening size and on a 1,280 x 720 screen less its
 * taskbar. The definition is cut with dots, as it was meant to be.
 */
class FindTermsLabelsFitTest {

    /** BFO 2020's longest object property labels, with their identifiers. */
    private static final String[][] PROPERTIES = {
        {"BFO_0000111", "has proper continuant part at all times"},
        {"BFO_0000174", "has proper continuant part at some time"},
        {"BFO_0000137", "proper continuant part of at all times"},
        {"BFO_0000173", "proper continuant part of at some time"},
        {"BFO_0000113", "has material basis at all times"},
        {"BFO_0000172", "has member part at all times"},
        {"BFO_0000167", "has participant at all times"},
        {"BFO_0000108", "exists at"},
    };

    @BeforeEach
    void display() {
        assumeFalse(GraphicsEnvironment.isHeadless(), "the window needs a display");
    }

    @Test
    void everyLabelFitsItsColumnAtTheOpeningSize() throws Exception {
        assertEquals("", cut(FindTermsWindow.OPENING));
    }

    /** 1,920 x 1,080 at 150 %, or 2,560 x 1,440 at 200 %: 1,280 x 720, less a 48 px taskbar. */
    @Test
    void everyLabelFitsItsColumnOnA1280By720Screen() throws Exception {
        assertEquals("", cut(new Dimension(1280, 672)));
    }

    /**
     * The Label and Term cells wider than their column, in a window of {@code size} laid out but
     * not shown - so a screen smaller than the size does not cut it first; "" when none is.
     */
    private static String cut(Dimension size) throws Exception {
        OWLOntology bfo = properties();
        TermSearch index = TermSearch.ofEveryKind(bfo);
        Map<SourceHierarchy.Kind, SourceHierarchy> trees = FindTermsWindowTest.treesOf(bfo, index);
        return onTheEventThread(() -> {
            FindTermsWindow window = new FindTermsWindow("<html><b>Find the terms you need by what"
                    + " they are called.</b></html>", FindTermsWindowTest.chooser(), () -> "",
                    new ChosenTerms(), Collections.<String>emptySet(), null,
                    new FindTermsWindowTest.NoActions());
            JFrame frame = new JFrame("Find terms in another ontology");
            try {
                frame.setContentPane(window.content());
                frame.addNotify();
                frame.setSize(size);
                // A Windows runner at 150 % holds a window near its small screen's size.
                assumeTrue(frame.getSize().equals(size),
                        "the screen holds the window at " + frame.getSize() + " only");
                frame.validate();
                window.show(index, trees, new ChosenTerms().sourceFor(bfo,
                        "https://example.org/bfo.owl"));
                frame.validate();
                frame.validate();
                JTable table = window.tableOf(SourceHierarchy.Kind.OBJECT_PROPERTIES);
                List<String> cut = new ArrayList<String>();
                for (int column = 1; column <= 2; column++) {
                    // A cell is its column less the column margin: a label as wide as the
                    // column was cut with dots (the Linux look of Task 14).
                    int width = table.getColumnModel().getColumn(column).getWidth()
                            - table.getColumnModel().getColumnMargin();
                    for (int row = 0; row < table.getRowCount(); row++) {
                        Component cell = table.prepareRenderer(table.getCellRenderer(row, column),
                                row, column);
                        if (cell.getPreferredSize().width > width) {
                            cut.add("\"" + table.getValueAt(row, column) + "\" needs "
                                    + cell.getPreferredSize().width + " px of the "
                                    + table.getColumnName(column) + " column's cells' " + width);
                        }
                    }
                }
                return cut.isEmpty() ? "" : table.getRowCount() + " rows in a window of "
                        + size.width + " x " + size.height + ":\n" + String.join("\n", cut);
            } finally {
                frame.dispose();
            }
        });
    }

    /** An ontology of BFO 2020's long object properties, each with its label. */
    private static OWLOntology properties() throws Exception {
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLDataFactory factory = manager.getOWLDataFactory();
        OWLOntology ontology = manager.createOntology(IRI.create("http://purl.obolibrary.org/obo/bfo.owl"));
        for (String[] property : PROPERTIES) {
            OWLObjectProperty term = factory.getOWLObjectProperty(
                    IRI.create("http://purl.obolibrary.org/obo/" + property[0]));
            manager.addAxiom(ontology, factory.getOWLDeclarationAxiom(term));
            manager.addAxiom(ontology, factory.getOWLAnnotationAssertionAxiom(
                    factory.getRDFSLabel(), term.getIRI(), factory.getOWLLiteral(property[1])));
        }
        return ontology;
    }
}

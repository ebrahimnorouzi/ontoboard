package de.fizkarlsruhe.ise.ontoboard.menu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLDeclarationAxiom;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyManager;

/**
 * I2 (1.156.0): Imported terms' last column, "Used by you", did not say what it counted, and a 0
 * read as a term nobody needs - when it was brought along for one that is used, or chosen and not
 * used yet. It says what it counts, explains a 0, and lists the axioms it counted.
 */
class ImportedTermsUsedTest {

    /**
     * The release's hand check: at the dialog's opening size the last column was 80 px, and its
     * heading read "Used in y..." on Linux and "Used in yo..." on Windows - the words I2 gave it
     * to say what it counts. The column is never narrower than its heading.
     */
    @Test
    void theLastColumnsHeadingReadsWholeAtTheDialogsSize() {
        javax.swing.JTable table = new javax.swing.JTable(new ImportedTermsAction.TermsModel());
        ImportedTermsAction.sizeColumns(table);
        // The table's width in the 1,120 px dialog, beside the list of imports.
        table.setSize(930, 400);
        table.doLayout();

        int column = table.getColumnModel().getColumn(ImportedTermsAction.USED).getWidth();
        java.awt.FontMetrics metrics =
                table.getTableHeader().getFontMetrics(table.getTableHeader().getFont());
        int heading = metrics.stringWidth(ImportedTermsAction.USED_COLUMN);
        assertTrue(column >= heading + 8, column + " px for a heading of " + heading + " px");
    }

    @Test
    void theColumnSaysWhatItCounts() {
        assertEquals("Used in your axioms", ImportedTermsAction.USED_COLUMN);
        assertEquals(ImportedTermsAction.USED_COLUMN,
                new ImportedTermsAction.TermsModel().getColumnName(5));
        assertTrue(ImportedTermsAction.usedColumnTip().contains("declarations aside"),
                ImportedTermsAction.usedColumnTip());
    }

    @Test
    void aZeroIsExplained() {
        assertTrue(ImportedTermsAction.usedCellTip(0).contains(
                "brought along, or chosen and not used yet"), ImportedTermsAction.usedCellTip(0));
        String three = ImportedTermsAction.usedCellTip(3);
        assertTrue(three.contains("3 of your axioms") && three.contains("Double-click"), three);
        assertTrue(ImportedTermsAction.usedCellTip(1).contains("1 of your axioms mentions"),
                ImportedTermsAction.usedCellTip(1));
    }

    /** The axioms the count counted: the ontology's own, that mention the term, no declaration. */
    @Test
    void theAxiomsAreListed() throws Exception {
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLDataFactory factory = manager.getOWLDataFactory();
        OWLOntology egg = manager.createOntology(IRI.create("https://example.org/egg.owl"));
        OWLClass object = factory.getOWLClass(
                IRI.create("http://purl.obolibrary.org/obo/BFO_0000030"));
        OWLClass raw = factory.getOWLClass(IRI.create("https://example.org/EGG_0000001"));
        OWLClass boiled = factory.getOWLClass(IRI.create("https://example.org/EGG_0000002"));
        manager.addAxiom(egg, factory.getOWLDeclarationAxiom(object));
        manager.addAxiom(egg, factory.getOWLSubClassOfAxiom(raw, object));
        manager.addAxiom(egg, factory.getOWLSubClassOfAxiom(boiled, object));
        manager.addAxiom(egg, factory.getOWLSubClassOfAxiom(boiled, raw));

        List<OWLAxiom> listed = ImportedTermsAction.axiomsUsing(egg, object.getIRI());

        assertEquals(2, listed.size(), listed.toString());
        for (OWLAxiom axiom : listed) {
            assertFalse(axiom instanceof OWLDeclarationAxiom, axiom.toString());
            assertTrue(axiom.getSignature().contains(object), axiom.toString());
        }
        assertEquals(listed.size(),
                de.fizkarlsruhe.ise.ontoboard.odk.ImportedTerms.axiomsUsing(egg, object.getIRI())
                        .size(), "what the column counts");
    }
}

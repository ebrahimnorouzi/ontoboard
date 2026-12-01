package de.fizkarlsruhe.ise.ontoboard.sheet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.util.Collections;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.formats.TurtleDocumentFormat;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyManager;

/**
 * E2 (1.156.0): a knowledge graph's sheets write their rows' identifiers as {@code kg:PB_0000101},
 * and until the graph declares {@code kg:} every one of them is a name that means two things -
 * the sheet editor counted 49 findings in guide A (A-K2), and 3 once the prefix was declared in
 * Protégé's Ontology Prefixes by hand. The editor declares it, at the address the graph gives.
 */
class PrefixDeclarationTest {

    /**
     * Guide A's pizza-bfo graph as the example publishes it, without its {@code kg:} prefix,
     * its release by the catalog, as Protégé opens it.
     */
    private static OWLOntology pizzaBfoGraph() throws Exception {
        File kg = new File("src/test/resources/kg-pizzabfo/kg");
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        manager.getIRIMappers().add(new org.obolibrary.robot.CatalogXmlIRIMapper(
                new File(kg, "catalog-v001.xml")));
        return manager.loadOntologyFromOntologyDocument(new File(kg, "pizzabfo-kg.ttl"));
    }

    private static File templates() {
        return new File("src/test/resources/kg-pizzabfo/kg/templates");
    }

    @Test
    void theAddressComesFromTheGraph() throws Exception {
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLOntology graph = manager.createOntology(
                IRI.create("https://example.org/kg/pizzabfo-kg"));

        assertEquals("https://example.org/kg/", PrefixDeclaration.likelyAddress("kg", graph));

        // A declared prefix whose address ends in the name is the address meant: in guide A's
        // graph, ":" stands for .../pizza-bfo/kg/, under an ontology IRI one level up.
        TurtleDocumentFormat format = new TurtleDocumentFormat();
        format.setPrefix(":", "https://ebrahimnorouzi.github.io/pizza-bfo/kg/");
        manager.setOntologyFormat(graph, format);
        assertEquals("https://ebrahimnorouzi.github.io/pizza-bfo/kg/",
                PrefixDeclaration.likelyAddress("kg", graph));
    }

    /**
     * Guide A-K2's shape: 9 sheets and 136 names, and 49 findings while {@code kg:} is
     * undeclared. Declared, the 49 go - every one was a row's name twice. (A-K2's own sheets
     * then still had 3 findings of their own, which the published example no longer has.)
     */
    @Test
    void declaringThePrefixMakesItsFindingsGo() throws Exception {
        OWLOntology graph = pizzaBfoGraph();
        SheetBook book = SheetBook.open(templates()).against(graph, "the open ontology");
        assertEquals(9, book.size());
        assertEquals(136, book.index().size());
        assertEquals(49, book.auditAll().size(), "guide A-K2, before kg: is declared");
        assertEquals(Collections.singleton("kg"), PrefixDeclaration.undeclared(book, graph));

        PrefixDeclaration.declare(graph, "kg", PrefixDeclaration.likelyAddress("kg", graph));
        book.against(graph, "the open ontology");

        assertEquals(0, book.auditAll().size(), book.auditAll().toString());
        assertTrue(PrefixDeclaration.undeclared(book, graph).isEmpty());
    }

    @Test
    void nothingIsDeclaredWithoutAgreement() throws Exception {
        OWLOntology graph = pizzaBfoGraph();
        java.util.List<String> asked = new java.util.ArrayList<String>();

        assertFalse(PrefixDeclaration.offer(graph, "kg", question -> {
            asked.add(question);
            return false;
        }));

        assertNull(declared(graph, "kg"));
        String question = asked.get(0);
        assertTrue(question.contains("kg:") && question.contains(
                "https://ebrahimnorouzi.github.io/pizza-bfo/kg/") && question.contains("Save"),
                question);
        assertTrue(PrefixDeclaration.offer(graph, "kg", said -> true));
        assertEquals("https://ebrahimnorouzi.github.io/pizza-bfo/kg/", declared(graph, "kg"));
    }

    private static String declared(OWLOntology graph, String prefix) {
        return graph.getOWLOntologyManager().getOntologyFormat(graph).asPrefixOWLOntologyFormat()
                .getPrefixName2PrefixMap().get(prefix + ":");
    }
}

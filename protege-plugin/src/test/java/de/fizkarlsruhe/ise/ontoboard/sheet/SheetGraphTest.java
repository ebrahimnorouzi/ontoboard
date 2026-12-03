package de.fizkarlsruhe.ise.ontoboard.sheet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.model.DisplayLabels;
import de.fizkarlsruhe.ise.ontoboard.robot.TemplateSheet;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.formats.RDFXMLDocumentFormat;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLEntity;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyManager;

/**
 * F2 (1.157.0), N26 N27: the sheets built into a scratch ontology for their graph - by the
 * build's own code, unsaved edits included, nothing written - and what is drawn: "only the
 * sheets", or with the ontology's classes above them.
 */
class SheetGraphTest {

    private static final String EX = "http://example.org/pizzeria#";

    private OWLOntology context;
    private Map<String, String> prefixes;
    private Map<String, List<List<String>>> sheets;

    /**
     * Food above Pizza and Topping; "has topping" and "price". Sheets: pizzas - margherita with
     * tomato and a price, and an odd pizza whose topping names nothing - and toppings: tomato,
     * basil and olive.
     */
    @BeforeEach
    void aPizzeria() throws Exception {
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLDataFactory df = manager.getOWLDataFactory();
        context = manager.createOntology(IRI.create("http://example.org/pizzeria"));
        RDFXMLDocumentFormat format = new RDFXMLDocumentFormat();
        format.setPrefix("ex:", EX);
        manager.setOntologyFormat(context, format);
        OWLClass food = declare(df.getOWLClass(IRI.create(EX + "Food")), "food");
        OWLClass pizza = declare(df.getOWLClass(IRI.create(EX + "Pizza")), "pizza");
        OWLClass topping = declare(df.getOWLClass(IRI.create(EX + "Topping")), "topping");
        manager.addAxiom(context, df.getOWLSubClassOfAxiom(pizza, food));
        manager.addAxiom(context, df.getOWLSubClassOfAxiom(topping, food));
        declare(df.getOWLObjectProperty(IRI.create(EX + "hasTopping")), "has topping");
        declare(df.getOWLDataProperty(IRI.create(EX + "price")), "price");
        prefixes = TemplateSheet.prefixesOf(context);
        sheets = new LinkedHashMap<String, List<List<String>>>();
        sheets.put("pizzas", rows(
                new String[] {"ID", "Label", "Kind", "Toppings", "Price"},
                new String[] {"ID", "LABEL", "TYPE", "I 'has topping'", "I 'price'"},
                new String[] {"ex:margherita", "margherita", "ex:Pizza", "ex:tomato", "8"},
                new String[] {"ex:odd", "odd pizza", "ex:Pizza", "nothing called this", ""}));
        sheets.put("toppings", rows(
                new String[] {"ID", "Label", "Kind"},
                new String[] {"ID", "LABEL", "TYPE"},
                new String[] {"ex:tomato", "tomato", "ex:Topping"},
                new String[] {"ex:basil", "basil", "ex:Topping"},
                new String[] {"ex:olive", "olive", "ex:Topping"}));
    }

    private <T extends OWLEntity> T declare(T entity, String label) {
        OWLDataFactory df = context.getOWLOntologyManager().getOWLDataFactory();
        context.getOWLOntologyManager().addAxiom(context, df.getOWLDeclarationAxiom(entity));
        context.getOWLOntologyManager().addAxiom(context, df.getOWLAnnotationAssertionAxiom(
                df.getRDFSLabel(), entity.getIRI(), df.getOWLLiteral(label)));
        return entity;
    }

    private static List<List<String>> rows(String[]... rows) {
        List<List<String>> table = new ArrayList<List<String>>();
        for (String[] row : rows) {
            table.add(new ArrayList<String>(Arrays.asList(row)));
        }
        return table;
    }

    @Test
    void theScratchBuildAddsNothingToTheOpenOntology() {
        int ontologies = context.getOWLOntologyManager().getOntologies().size();
        int axioms = context.getAxiomCount();

        SheetGraph graph = SheetGraph.build(sheets, context, prefixes);

        assertEquals(ontologies, context.getOWLOntologyManager().getOntologies().size(),
                "no ontology added to the open one's manager");
        assertEquals(axioms, context.getAxiomCount(), "no axiom added to the open ontology");
        assertFalse(graph.ontology(false).getOWLOntologyManager()
                == context.getOWLOntologyManager(), "a manager of its own");
    }

    @Test
    void anUnsavedEditIsDrawn() {
        sheets.get("toppings").add(new ArrayList<String>(Arrays.asList("ex:pepper", "pepper",
                "ex:Topping")));

        SheetGraph graph = SheetGraph.build(sheets, context, prefixes);

        assertTrue(graph.onCanvas(false, null).contains(EX + "pepper"),
                "the rows as the editor holds them, saved or not");
    }

    @Test
    void onlyTheSheetsDrawsTheirTermsTypesAndValues() {
        Set<String> drawn = SheetGraph.build(sheets, context, prefixes).onCanvas(false, null);

        for (String term : new String[] {"margherita", "tomato", "basil", "olive", "Pizza",
            "Topping"}) {
            assertTrue(drawn.contains(EX + term), term + " in " + drawn);
        }
        assertFalse(drawn.contains(EX + "Food"), "the ontology's classes above them wait for "
                + "Show the ontology");
    }

    @Test
    void showTheOntologyAddsTheParents() {
        SheetGraph graph = SheetGraph.build(sheets, context, prefixes);

        assertTrue(graph.onCanvas(true, null).contains(EX + "Food"));
        OWLDataFactory df = context.getOWLOntologyManager().getOWLDataFactory();
        assertTrue(graph.ontology(true).containsAxiom(df.getOWLSubClassOfAxiom(
                df.getOWLClass(IRI.create(EX + "Pizza")), df.getOWLClass(IRI.create(EX + "Food")))),
                "the edge to draw comes with it");
        assertFalse(graph.ontology(false).containsAxiom(df.getOWLSubClassOfAxiom(
                df.getOWLClass(IRI.create(EX + "Pizza")), df.getOWLClass(IRI.create(EX + "Food")))),
                "only the sheets: no edge of the ontology's own");
    }

    @Test
    void aRowThatDoesNotBuildIsListedNotDrawn() {
        SheetGraph graph = SheetGraph.build(sheets, context, prefixes);

        boolean listed = false;
        for (SheetGraph.NotDrawn row : graph.notDrawn()) {
            listed |= row.sheet().equals("pizzas") && row.row() == 4;
        }
        assertTrue(listed, "pizzas row 4: " + graph.notDrawn());
        assertFalse(graph.onCanvas(false, null).contains(EX + "odd"));
    }

    @Test
    void theOntologysLabelsAreCopied() {
        SheetGraph graph = SheetGraph.build(sheets, context, prefixes);

        OWLDataFactory df = context.getOWLOntologyManager().getOWLDataFactory();
        assertEquals("pizza", DisplayLabels.forEntity(graph.ontology(false),
                df.getOWLClass(IRI.create(EX + "Pizza"))));
        assertEquals("food", DisplayLabels.forEntity(graph.ontology(true),
                df.getOWLClass(IRI.create(EX + "Food"))));
    }

    @Test
    void oneSheetDrawsItsOwnTerms() {
        Set<String> drawn = SheetGraph.build(sheets, context, prefixes).onCanvas(false, "pizzas");

        assertTrue(drawn.contains(EX + "margherita"));
        assertTrue(drawn.contains(EX + "tomato"), "what its rows point at");
        assertFalse(drawn.contains(EX + "basil"), "another sheet's row nothing here points at");
    }

    @Test
    void aBoxLeadsBackToItsRow() {
        SheetGraph graph = SheetGraph.build(sheets, context, prefixes);

        SheetGraph.SheetRow basil = graph.rowOf(EX + "basil");
        assertEquals("toppings", basil.sheet());
        assertEquals(4, basil.row());
        assertNull(graph.rowOf(EX + "Pizza"), "a class of the ontology has no row");
    }

    @Test
    void annotationColumnsAreKnown() {
        assertFalse(SheetGraph.build(sheets, context, prefixes).hasAnnotationColumns());
        sheets.get("toppings").get(0).add("Note");
        sheets.get("toppings").get(1).add("A rdfs:comment");

        assertTrue(SheetGraph.build(sheets, context, prefixes).hasAnnotationColumns(),
                "a comment is not drawn, and the pane will say so");
    }
}

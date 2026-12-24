package de.fizkarlsruhe.ise.ontoboard.sheet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.axiom.TermChoices;
import de.fizkarlsruhe.ise.ontoboard.robot.TemplateColumns;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLEntity;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyManager;

/**
 * F3 (1.157.0), N21: what a sheet's cell offers, by what each term is and what the column wants -
 * from the ontology, its imports and the sheets.
 */
class SheetSuggestionsTest {

    private static final String EX = "http://example.org/pizzeria#";
    private static final String OBO = "http://purl.obolibrary.org/obo/";

    private OWLOntology ontology;
    private Map<String, String> prefixes;
    private Map<String, List<List<String>>> sheets;

    /**
     * Pizza and Topping, vegetable topping under Topping; "has topping" ranging over Topping; basil,
     * a vegetable topping; a data property "pizza size" and the annotation property "definition".
     * Sheets: pizzas, whose fourth column is {@code I 'has topping'}, and toppings.
     */
    @BeforeEach
    void aPizzeria() throws Exception {
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLDataFactory df = manager.getOWLDataFactory();
        ontology = manager.createOntology(IRI.create("http://example.org/pizzeria"));
        OWLClass pizza = declare(df.getOWLClass(IRI.create(EX + "Pizza")), "pizza");
        OWLClass topping = declare(df.getOWLClass(IRI.create(EX + "Topping")), "topping");
        OWLClass vegetable = declare(df.getOWLClass(IRI.create(EX + "VegetableTopping")),
                "vegetable topping");
        add(df.getOWLSubClassOfAxiom(vegetable, topping));
        add(df.getOWLObjectPropertyRangeAxiom(declare(df.getOWLObjectProperty(
                IRI.create(EX + "hasTopping")), "has topping"), topping));
        declare(df.getOWLDataProperty(IRI.create(EX + "hasPrice")), "has price");
        declare(df.getOWLDataProperty(IRI.create(EX + "pizzaSize")), "pizza size");
        declare(df.getOWLAnnotationProperty(IRI.create(OBO + "IAO_0000115")), "definition");
        add(df.getOWLClassAssertionAxiom(vegetable, declare(df.getOWLNamedIndividual(
                IRI.create(EX + "basil")), "basil")));
        assertTrue(pizza != null);
        prefixes = new LinkedHashMap<String, String>();
        prefixes.put("ex:", EX);
        prefixes.put("obo:", OBO);
        sheets = new LinkedHashMap<String, List<List<String>>>();
        sheets.put("pizzas", rows(
                new String[] {"ID", "Label", "Kind", "Toppings"},
                new String[] {"ID", "LABEL", "TYPE", "I 'has topping'"},
                new String[] {"ex:margherita", "margherita", "ex:Pizza", ""},
                new String[] {"ex:marinara", "marinara", "ex:Pizza", ""},
                new String[] {"ex:pizzaSpecial", "pizza special", "ex:Pizza", ""}));
        sheets.put("toppings", rows(
                new String[] {"ID", "Label", "Kind"},
                new String[] {"ID", "LABEL", "TYPE"},
                new String[] {"ex:tomato", "tomato", "ex:Topping"},
                new String[] {"ex:mozzarella", "mozzarella", "ex:Topping"}));
    }

    private <T extends OWLEntity> T declare(T entity, String label) {
        OWLDataFactory df = ontology.getOWLOntologyManager().getOWLDataFactory();
        add(df.getOWLDeclarationAxiom(entity));
        add(df.getOWLAnnotationAssertionAxiom(df.getRDFSLabel(), entity.getIRI(),
                df.getOWLLiteral(label)));
        return entity;
    }

    private void add(OWLAxiom axiom) {
        ontology.getOWLOntologyManager().addAxiom(ontology, axiom);
    }

    private static List<List<String>> rows(String[]... rows) {
        List<List<String>> table = new ArrayList<List<String>>();
        for (String[] row : rows) {
            table.add(new ArrayList<String>(Arrays.asList(row)));
        }
        return table;
    }

    private TemplateColumns.Column column(String sheet, int number) {
        return TemplateColumns.of(sheets.get(sheet)).at(number);
    }

    private static List<String> labels(List<SheetSuggestions.Suggestion> found) {
        List<String> labels = new ArrayList<String>();
        for (SheetSuggestions.Suggestion each : found) {
            labels.add(each.label());
        }
        return labels;
    }

    @Test
    void aTypeColumnOffersClassesOnly() {
        List<SheetSuggestions.Suggestion> found = SheetSuggestions.of(ontology, sheets, prefixes)
                .forColumn(column("pizzas", 3), "pizz", 20);

        assertEquals(Collections.singletonList("pizza"), labels(found),
                "not the individual 'pizza special', nor the data property 'pizza size'");
        assertEquals(SheetSuggestions.Kind.CLASS, found.get(0).kind());
        assertEquals("yours", found.get(0).source());
        assertEquals("pizza - class - yours", found.get(0).toString());
    }

    @Test
    void anIColumnOffersTheRangeFirst() {
        List<SheetSuggestions.Suggestion> found = SheetSuggestions.of(ontology, sheets, prefixes)
                .forColumn(column("pizzas", 4), "ma", 20);

        assertEquals("tomato", found.get(0).label(), "a topping fits 'has topping': "
                + labels(found));
        assertTrue(found.get(0).fits());
        assertEquals(new HashSet<String>(Arrays.asList("tomato", "margherita", "marinara")),
                new HashSet<String>(labels(found)));
        for (SheetSuggestions.Suggestion other : found.subList(1, found.size())) {
            assertFalse(other.fits(), other.toString());
        }
    }

    @Test
    void anIndividualOfASubclassOfTheRangeFits() {
        List<SheetSuggestions.Suggestion> found = SheetSuggestions.of(ontology, sheets, prefixes)
                .forColumn(column("pizzas", 4), "basil", 20);

        assertEquals(Collections.singletonList("basil"), labels(found));
        assertTrue(found.get(0).fits(), "a vegetable topping is a topping");
    }

    @Test
    void aSheetRowIsOfferedWithItsSheetAndRow() {
        List<SheetSuggestions.Suggestion> found = SheetSuggestions.of(ontology, sheets, prefixes)
                .forColumn(column("pizzas", 4), "mozz", 20);

        assertEquals(Collections.singletonList("mozzarella"), labels(found));
        assertEquals("sheet toppings, row 4", found.get(0).source());
        assertEquals(IRI.create(EX + "mozzarella"), found.get(0).iri());
        assertEquals(SheetSuggestions.Kind.INDIVIDUAL, found.get(0).kind());
    }

    @Test
    void aSheetOfClassesOffersClasses() {
        sheets.put("kinds", rows(
                new String[] {"ID", "Label", "Parent"},
                new String[] {"ID", "LABEL", "SC %"},
                new String[] {"ex:Calzone", "calzone", "ex:Pizza"}));

        List<SheetSuggestions.Suggestion> found = SheetSuggestions.of(ontology, sheets, prefixes)
                .forColumn(column("pizzas", 3), "calz", 20);

        assertEquals(Collections.singletonList("calzone"), labels(found),
                "a row with no TYPE is a class, as ROBOT makes it");
        assertEquals(SheetSuggestions.Kind.CLASS, found.get(0).kind());
        assertEquals("sheet kinds, row 3", found.get(0).source());
    }

    @Test
    void aSharedLabelIsWrittenAsItsCurie() {
        sheets.get("toppings").add(new ArrayList<String>(Arrays.asList("ex:b1", "b", "ex:Topping")));
        sheets.get("toppings").add(new ArrayList<String>(Arrays.asList("ex:b2", "b", "ex:Topping")));
        SheetSuggestions suggestions = SheetSuggestions.of(ontology, sheets, prefixes);

        List<SheetSuggestions.Suggestion> shared = suggestions.forColumn(column("pizzas", 4),
                "b", 20);
        List<String> written = new ArrayList<String>();
        for (SheetSuggestions.Suggestion each : shared) {
            if (each.label().equals("b")) {
                written.add(each.written());
                assertTrue(each.why().contains("another individual is called 'b'"), each.why());
            }
        }
        assertEquals(new HashSet<String>(Arrays.asList("ex:b1", "ex:b2")),
                new HashSet<String>(written));

        SheetSuggestions.Suggestion tomato = suggestions.forColumn(column("pizzas", 4), "tomato",
                20).get(0);
        assertEquals("tomato", tomato.written());
        assertNull(tomato.why());
    }

    /** ROBOT reads a class-expression cell as Manchester syntax, where a label with a space is quoted. */
    @Test
    void aClassExpressionCellQuotesALabelWithASpace() {
        sheets.put("kinds", rows(
                new String[] {"ID", "Label", "Parent"},
                new String[] {"ID", "LABEL", "SC %"},
                new String[] {"ex:Calzone", "calzone", "ex:Pizza"}));
        SheetSuggestions suggestions = SheetSuggestions.of(ontology, sheets, prefixes);

        assertEquals("'vegetable topping'", suggestions.forColumn(column("kinds", 3),
                "vegetable", 20).get(0).written());
        assertEquals("pizza", suggestions.forColumn(column("kinds", 3), "pizza", 20).get(0)
                .written(), "one word needs no quotes");
        assertEquals("vegetable topping", suggestions.forColumn(column("pizzas", 3),
                "vegetable", 20).get(0).written(), "a TYPE cell is a name, not an expression");
    }

    @Test
    void anUnsavedRowIsOffered() {
        SheetSuggestions before = SheetSuggestions.of(ontology, sheets, prefixes);
        sheets.get("toppings").add(new ArrayList<String>(
                Arrays.asList("ex:olive", "olive", "ex:Topping")));

        SheetSuggestions after = before.withSheets(sheets);

        assertTrue(before.forColumn(column("pizzas", 4), "oliv", 20).isEmpty());
        assertEquals(Collections.singletonList("olive"),
                labels(after.forColumn(column("pizzas", 4), "oliv", 20)));
    }

    @Test
    void nothingTypedOffersNothing() {
        SheetSuggestions suggestions = SheetSuggestions.of(ontology, sheets, prefixes);

        assertTrue(suggestions.forColumn(column("pizzas", 3), "", 20).isEmpty());
        assertTrue(suggestions.forColumn(column("pizzas", 3), "  ", 20).isEmpty());
        assertTrue(suggestions.forColumn(column("pizzas", 2), "pizz", 20).isEmpty(),
                "a LABEL column names no term");
    }

    @Test
    void theTemplateRowsPropertiesByKeyword() {
        SheetSuggestions suggestions = SheetSuggestions.of(ontology, sheets, prefixes);

        assertEquals(new HashSet<String>(Arrays.asList("has topping", "has price")),
                new HashSet<String>(labels(suggestions.properties("I", "has", 20))));
        List<SheetSuggestions.Suggestion> annotations = suggestions.properties("A", "def", 20);
        assertEquals(Collections.singletonList("definition"), labels(annotations));
        assertEquals(SheetSuggestions.Kind.ANNOTATION_PROPERTY, annotations.get(0).kind());
        assertTrue(suggestions.properties("A", "has", 20).isEmpty(),
                "an annotation column takes no object property");
        assertTrue(suggestions.properties("TYPE", "has", 20).isEmpty());
    }

    @Test
    void matchingIsF1s() {
        SheetSuggestions suggestions = SheetSuggestions.of(ontology,
                Collections.<String, List<List<String>>>emptyMap(), prefixes);

        for (String typed : new String[] {"t", "top", "ping", "a"}) {
            List<IRI> f1 = new ArrayList<IRI>();
            for (TermChoices.Entry entry
                    : TermChoices.classes(ontology, null, true).filter(typed)) {
                f1.add(entry.iri());
            }
            List<IRI> ours = new ArrayList<IRI>();
            for (SheetSuggestions.Suggestion each
                    : suggestions.forColumn(column("pizzas", 3), typed, 100)) {
                ours.add(each.iri());
            }
            assertEquals(f1, ours, "typed '" + typed + "'");
        }
    }

    /**
     * 50,000 classes: built within a budget, and asked with one look at each class's names. The
     * ask is counted, not timed (1.160.0, T1: it was under 100 ms). The build is still timed,
     * because no count tells a linear build from a slow machine: the fastest of three under 2 s,
     * twice the one run under 1 s it was (536 to 752 ms here in nine builds, 2026-12-22).
     */
    @Test
    void fiftyThousandTermsWithinABudget() throws Exception {
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLDataFactory df = manager.getOWLDataFactory();
        OWLOntology large = manager.createOntology(IRI.create("http://example.org/large"));
        List<OWLAxiom> axioms = new ArrayList<OWLAxiom>();
        for (int i = 0; i < 50000; i++) {
            OWLClass made = df.getOWLClass(IRI.create("http://example.org/large#C" + i));
            axioms.add(df.getOWLDeclarationAxiom(made));
            axioms.add(df.getOWLAnnotationAssertionAxiom(df.getRDFSLabel(), made.getIRI(),
                    df.getOWLLiteral("made class " + i)));
        }
        manager.addAxioms(large, new HashSet<OWLAxiom>(axioms));
        // A fresh ontology's first reads build OWL API's own indexes - about 0.6 s here, measured
        // 2026-12-02 - which Protege has long since built for the open ontology. So the build is
        // timed as the editor meets it: on an ontology that has been read before.
        SheetSuggestions.of(large, sheets, prefixes);

        SheetSuggestions suggestions = null;
        List<Long> builds = new ArrayList<Long>();
        for (int run = 0; run < 3; run++) {
            long started = System.nanoTime();
            suggestions = SheetSuggestions.of(large, sheets, prefixes);
            builds.add((System.nanoTime() - started) / 1000000);
        }
        long built = Collections.min(builds);
        long before = FoldedName.rankedOnThisThread();
        List<SheetSuggestions.Suggestion> found = suggestions.forColumn(column("pizzas", 3),
                "made class 4999", 20);
        long looked = FoldedName.rankedOnThisThread() - before;
        System.out.println("SheetSuggestions, 50,000 classes: built in " + builds
                + " ms; asked, " + looked + " names looked at");

        assertEquals("made class 4999", found.get(0).label());
        assertTrue(looked > 0, "an ask ranks each term by its FoldedName, which counts it");
        assertTrue(looked <= 50000, "one ask looked " + looked
                + " times at the names of 50,000 classes");
        assertTrue(built < 2000, "built in " + builds + " ms: the fastest over the limit");
    }
}

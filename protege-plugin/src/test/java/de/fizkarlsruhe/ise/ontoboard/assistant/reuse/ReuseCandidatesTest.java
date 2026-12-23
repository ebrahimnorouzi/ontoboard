package de.fizkarlsruhe.ise.ontoboard.assistant.reuse;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.robot.TermSearch;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyCreationException;
import org.semanticweb.owlapi.model.OWLOntologyManager;

/**
 * Candidates to reuse (1.159.0, C3): found by OntoBoard in the places it knows - the terms the
 * project imports already, the sources loaded in Find terms, the pattern library - never named by
 * a model. Small ontologies made here stand in for the sources; nothing is read from the network.
 */
class ReuseCandidatesTest {

    private static final String DEFINITION = "http://purl.obolibrary.org/obo/IAO_0000115";

    /** An ontology of classes, each {label, definition} under {@code base}. */
    private static OWLOntology source(String base, String[]... classes)
            throws OWLOntologyCreationException {
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLDataFactory factory = manager.getOWLDataFactory();
        OWLOntology ontology = manager.createOntology(IRI.create(base));
        for (String[] named : classes) {
            OWLClass cls = factory.getOWLClass(IRI.create(base + "#"
                    + named[0].replace(' ', '_')));
            manager.addAxiom(ontology, factory.getOWLDeclarationAxiom(cls));
            manager.addAxiom(ontology, factory.getOWLAnnotationAssertionAxiom(cls.getIRI(),
                    factory.getOWLAnnotation(factory.getRDFSLabel(),
                            factory.getOWLLiteral(named[0], "en"))));
            manager.addAxiom(ontology, factory.getOWLAnnotationAssertionAxiom(cls.getIRI(),
                    factory.getOWLAnnotation(factory.getOWLAnnotationProperty(
                            IRI.create(DEFINITION)), factory.getOWLLiteral(named[1]))));
        }
        return ontology;
    }

    private List<ReuseCandidates.Place> places() throws OWLOntologyCreationException {
        OWLOntology imported = source("http://example.org/foods",
                new String[] {"cheese topping", "A topping made of cheese."});
        OWLOntology loaded = source("http://example.org/kitchen",
                new String[] {"pizza topping", "A food put on a pizza base."},
                new String[] {"cheese topping", "Another source's cheese topping."},
                new String[] {"deep pan base", "A thick pizza base."});
        return Arrays.asList(
                new ReuseCandidates.Place(ReuseCandidates.Where.IMPORTED,
                        "imports/foods_import.owl", TermSearch.of(imported)),
                new ReuseCandidates.Place(ReuseCandidates.Where.LOADED,
                        "https://example.org/kitchen.owl", TermSearch.of(loaded)));
    }

    /** Each place's terms that match, with what the assistant is shown and where they are from. */
    @Test
    void candidatesComeFromEachPlace() throws OWLOntologyCreationException {
        List<ReuseCandidates.Candidate> found = ReuseCandidates.of(
                Arrays.asList("topping"), places(), 5);
        ReuseCandidates.Candidate pizza = null;
        ReuseCandidates.Candidate cheese = null;
        for (ReuseCandidates.Candidate candidate : found) {
            if (candidate.getLabel().equals("pizza topping")) {
                pizza = candidate;
            } else if (candidate.getIri().equals("http://example.org/foods#cheese_topping")) {
                cheese = candidate;
            }
        }
        ReuseCandidates.Candidate fromLoaded = pizza;
        ReuseCandidates.Candidate fromImports = cheese;
        assertAll(
                () -> assertTrue(fromLoaded != null, "from the loaded source: " + found),
                () -> assertEquals(ReuseCandidates.Where.LOADED,
                        fromLoaded == null ? null : fromLoaded.getWhere()),
                () -> assertEquals("https://example.org/kitchen.owl",
                        fromLoaded == null ? null : fromLoaded.getSource()),
                () -> assertEquals("http://example.org/kitchen#pizza_topping",
                        fromLoaded == null ? null : fromLoaded.getIri()),
                () -> assertEquals("A food put on a pizza base.",
                        fromLoaded == null ? null : fromLoaded.getDefinition()),
                () -> assertTrue(fromImports != null
                        && fromImports.getWhere() == ReuseCandidates.Where.IMPORTED,
                        "from the imports: " + fromImports));
    }

    /** So many from each place at most: one each here, from the imports and the loaded source. */
    @Test
    void eachPlaceGivesSoManyAtMost() throws OWLOntologyCreationException {
        List<ReuseCandidates.Candidate> found = ReuseCandidates.of(Arrays.asList("topping"),
                places(), 1);
        assertAll(
                () -> assertEquals(2, found.size(), "one a place: " + found),
                () -> assertEquals(ReuseCandidates.Where.IMPORTED,
                        found.isEmpty() ? null : found.get(0).getWhere()),
                () -> assertEquals(ReuseCandidates.Where.LOADED,
                        found.size() < 2 ? null : found.get(1).getWhere()));
    }

    /**
     * A term found again under another source's IRI is a candidate of its own; the very same IRI
     * twice is listed once, where the project has it already first.
     */
    @Test
    void anIriIsListedOnce() throws OWLOntologyCreationException {
        List<ReuseCandidates.Candidate> found = ReuseCandidates.of(
                Arrays.asList("cheese topping", "topping"), places(), 5);
        int foods = 0;
        for (ReuseCandidates.Candidate candidate : found) {
            if (candidate.getIri().equals("http://example.org/foods#cheese_topping")) {
                foods++;
            }
        }
        assertEquals(1, foods, "once: " + found);
    }

    /**
     * The chip "Terms to reuse" (1.159.0, C3): each candidate with its IRI, where it was found
     * and its definition, and the rule that the assistant chooses among them only. It carries
     * the candidates themselves: the terms the turn's reuse cards may name.
     */
    @Test
    void theChipListsEachCandidateWithItsIri() throws OWLOntologyCreationException {
        List<ReuseCandidates.Candidate> found = ReuseCandidates.of(Arrays.asList("topping"),
                places(), 5);
        de.fizkarlsruhe.ise.ontoboard.assistant.context.ContextItem chip =
                de.fizkarlsruhe.ise.ontoboard.assistant.context.ContextItem.candidates(found);
        String text = chip.getText();
        assertAll(
                () -> assertEquals("Terms to reuse", chip.getTitle()),
                () -> assertEquals(found, chip.getCandidates()),
                () -> assertTrue(text.contains("<http://example.org/kitchen#pizza_topping>"),
                        text),
                () -> assertTrue(text.contains("A food put on a pizza base."), text),
                () -> assertTrue(text.contains("imported already"), text),
                () -> assertTrue(text.contains("never name another"), text));
    }

    /**
     * A place of given terms - a pattern's - gives those whose label holds the words; an empty
     * word gives them all, as many as a place gives (1.159.0, C3).
     */
    @Test
    void aPlaceOfGivenTermsGivesThoseForTheWords() {
        List<ReuseCandidates.Candidate> given = Arrays.asList(
                new ReuseCandidates.Candidate("agent", "http://example.org/role#Agent", "Class",
                        null, "agentrole", ReuseCandidates.Where.LIBRARY),
                new ReuseCandidates.Candidate("role", "http://example.org/role#Role", "Class",
                        null, "agentrole", ReuseCandidates.Where.LIBRARY),
                new ReuseCandidates.Candidate("plays role", "http://example.org/role#playsRole",
                        "Object property", null, "agentrole", ReuseCandidates.Where.LIBRARY));
        List<ReuseCandidates.Place> place = Arrays.asList(
                new ReuseCandidates.Place(ReuseCandidates.Where.LIBRARY, given));
        List<ReuseCandidates.Candidate> role = ReuseCandidates.of(Arrays.asList("Role"), place,
                5);
        List<ReuseCandidates.Candidate> all = ReuseCandidates.of(Arrays.asList(""), place, 2);
        assertAll(
                () -> assertEquals(Arrays.asList(given.get(1), given.get(2)), role),
                () -> assertEquals(Arrays.asList(given.get(0), given.get(1)), all));
    }

    /**
     * The terms the project imports already (1.159.0, C3): each ontology of its imports closure
     * a place, under its IRI; the project's own terms are not among them.
     */
    @Test
    void eachImportIsAPlace() throws OWLOntologyCreationException {
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLDataFactory factory = manager.getOWLDataFactory();
        OWLOntology foods = manager.createOntology(IRI.create("http://example.org/foods"));
        manager.addAxiom(foods, factory.getOWLDeclarationAxiom(
                factory.getOWLClass(IRI.create("http://example.org/foods#cheese_topping"))));
        OWLOntology pizza = manager.createOntology(IRI.create("http://example.org/pizza"));
        manager.addAxiom(pizza, factory.getOWLDeclarationAxiom(
                factory.getOWLClass(IRI.create("http://example.org/pizza#cheese_topping_pizza"))));
        manager.applyChange(new org.semanticweb.owlapi.model.AddImport(pizza,
                factory.getOWLImportsDeclaration(IRI.create("http://example.org/foods"))));
        List<ReuseCandidates.Place> places = ReuseCandidates.importedPlaces(pizza);
        List<ReuseCandidates.Candidate> found = ReuseCandidates.of(Arrays.asList("cheese"),
                places, 5);
        assertAll(
                () -> assertEquals(1, places.size(), "the one import: " + places.size()),
                () -> assertEquals(ReuseCandidates.Where.IMPORTED,
                        places.isEmpty() ? null : places.get(0).getWhere()),
                () -> assertEquals("http://example.org/foods",
                        places.isEmpty() ? null : places.get(0).getSource()),
                () -> assertEquals(1, found.size(), "the imported term only: " + found),
                () -> assertEquals("http://example.org/foods#cheese_topping",
                        found.isEmpty() ? null : found.get(0).getIri()));
    }

    /**
     * A pattern's terms as candidates (1.159.0, C3): each with its label, its kind and the
     * pattern's id as its source; one the project imports already is used as it is.
     */
    @Test
    void aPatternsTermsAreCandidates() throws Exception {
        de.fizkarlsruhe.ise.ontoboard.pattern.DesignPattern price =
                de.fizkarlsruhe.ise.ontoboard.pattern.PatternLibrary.find("price");
        de.fizkarlsruhe.ise.ontoboard.pattern.PatternLibrary.Contents contents =
                de.fizkarlsruhe.ise.ontoboard.pattern.PatternLibrary.contentsOf(price);
        IRI first = contents.getTerms().get(0);
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLDataFactory factory = manager.getOWLDataFactory();
        OWLOntology module = manager.createOntology(IRI.create("http://example.org/module"));
        manager.addAxiom(module, factory.getOWLDeclarationAxiom(factory.getOWLClass(first)));
        OWLOntology yours = manager.createOntology(IRI.create("http://example.org/yours"));
        manager.applyChange(new org.semanticweb.owlapi.model.AddImport(yours,
                factory.getOWLImportsDeclaration(IRI.create("http://example.org/module"))));
        List<ReuseCandidates.Candidate> found = ReuseCandidates.ofPattern(price, contents, null);
        List<ReuseCandidates.Candidate> withYours = ReuseCandidates.ofPattern(price, contents,
                yours);
        String label = contents.labelOf(first) != null ? contents.labelOf(first)
                : TermSearch.localName(first.toString());
        assertAll(
                () -> assertEquals(contents.getTerms().size(), found.size()),
                () -> assertEquals(first.toString(), found.isEmpty() ? null : found.get(0).getIri()),
                () -> assertEquals(label, found.isEmpty() ? null : found.get(0).getLabel()),
                () -> assertEquals("price", found.isEmpty() ? null : found.get(0).getSource()),
                () -> assertEquals(ReuseCandidates.Where.LIBRARY,
                        found.isEmpty() ? null : found.get(0).getWhere()),
                () -> {
                    for (ReuseCandidates.Candidate one : found) {
                        assertEquals(contents.isClass(IRI.create(one.getIri())),
                                "Class".equals(one.getKind()), one + " " + one.getKind());
                        assertTrue(one.getKind().equals("Class")
                                || one.getKind().endsWith("property"), one.getKind());
                    }
                },
                () -> assertEquals(ReuseCandidates.Where.IMPORTED,
                        withYours.isEmpty() ? null : withYours.get(0).getWhere()),
                () -> assertTrue(withYours.size() < 2
                        || withYours.get(1).getWhere() == ReuseCandidates.Where.LIBRARY,
                        "only what the imports have: " + withYours));
    }

    /**
     * The pattern library as a place (1.159.0, C3): the patterns that have a term called by the
     * words, their terms the candidates.
     */
    @Test
    void theLibraryPlaceHoldsThePatternsWhoseTermsMatch() {
        de.fizkarlsruhe.ise.ontoboard.pattern.DesignPattern price =
                de.fizkarlsruhe.ise.ontoboard.pattern.PatternLibrary.find("price");
        String words = price.getTermLabels().get(0);
        List<String> queries = Arrays.asList(words);
        int every = de.fizkarlsruhe.ise.ontoboard.pattern.PatternLibrary.all().size();
        List<ReuseCandidates.Candidate> found = ReuseCandidates.of(queries,
                Arrays.asList(ReuseCandidates.libraryPlace(queries, every)), 10000);
        boolean fromPrice = false;
        for (ReuseCandidates.Candidate one : found) {
            fromPrice |= "price".equals(one.getSource());
        }
        boolean priceToo = fromPrice;
        assertAll(
                () -> assertTrue(!found.isEmpty(), "found for " + words),
                () -> assertTrue(priceToo, "the price pattern's term: " + found),
                () -> {
                    for (ReuseCandidates.Candidate one : found) {
                        assertEquals(ReuseCandidates.Where.LIBRARY, one.getWhere());
                        assertTrue(one.getLabel().toLowerCase(java.util.Locale.ROOT).contains(
                                words.toLowerCase(java.util.Locale.ROOT)), one.toString());
                        assertTrue(de.fizkarlsruhe.ise.ontoboard.pattern.PatternLibrary.find(
                                one.getSource()) != null, one.getSource());
                    }
                });
    }

    /**
     * R7 (1.159.0), from the Claude probe: a pattern's terms carry their definitions, read as
     * Find terms reads a source's - the IAO definition, SKOS's, then a comment - so the model
     * judges a pattern's term from what it means, as it does a loaded source's.
     */
    @Test
    void aPatternsTermsCarryTheirDefinitions() throws Exception {
        de.fizkarlsruhe.ise.ontoboard.pattern.DesignPattern price =
                de.fizkarlsruhe.ise.ontoboard.pattern.PatternLibrary.find("price");
        de.fizkarlsruhe.ise.ontoboard.pattern.DesignPattern bfo =
                de.fizkarlsruhe.ise.ontoboard.pattern.PatternLibrary.find(
                        "bfo-specific-dependence-and-inherence");
        List<ReuseCandidates.Candidate> prices = ReuseCandidates.ofPattern(price,
                de.fizkarlsruhe.ise.ontoboard.pattern.PatternLibrary.contentsOf(price), null);
        List<ReuseCandidates.Candidate> bfos = ReuseCandidates.ofPattern(bfo,
                de.fizkarlsruhe.ise.ontoboard.pattern.PatternLibrary.contentsOf(bfo), null);
        String realizes = definitionOf(bfos, "http://purl.obolibrary.org/obo/BFO_0000055");
        assertAll(
                () -> assertEquals("The amount of money expected, required, or given in payment"
                        + " for something.", definitionOf(prices,
                                "http://www.ontologydesignpatterns.org/cp/owl/price.owl#Price")),
                () -> assertTrue(String.valueOf(realizes).startsWith(
                        "(Elucidation) realizes is a relation"), String.valueOf(realizes)));
    }

    private static String definitionOf(List<ReuseCandidates.Candidate> found, String iri) {
        for (ReuseCandidates.Candidate one : found) {
            if (one.getIri().equals(iri)) {
                return one.getDefinition();
            }
        }
        return "not found: " + iri;
    }

    /**
     * R7 (1.159.0), from the Claude probe: a reuse ask carries the ontology's class hierarchy
     * beside the terms to reuse. Asked with the terms alone, the model said each time that it
     * could not see what they would replace.
     */
    @Test
    void aReuseAskCarriesTheClassHierarchyWithTheTerms() throws OWLOntologyCreationException {
        List<ReuseCandidates.Candidate> found = ReuseCandidates.of(Arrays.asList("topping"),
                places(), 5);
        List<de.fizkarlsruhe.ise.ontoboard.assistant.context.ContextItem> chips =
                de.fizkarlsruhe.ise.ontoboard.assistant.context.ContextItem.forReuse(found);
        assertAll(
                () -> assertEquals(2, chips.size(), chips.toString()),
                () -> assertEquals(de.fizkarlsruhe.ise.ontoboard.assistant.context.ContextItem
                        .hierarchy(), chips.isEmpty() ? null : chips.get(0)),
                () -> assertEquals(found, chips.size() < 2 ? null
                        : chips.get(1).getCandidates()));
    }
}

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
}

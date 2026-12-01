package de.fizkarlsruhe.ise.ontoboard.menu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyManager;

/**
 * D4 (1.156.0): a module ODK built with nothing in it - its filter recipe without base IRIs - was
 * "resolved" to Check imports ("All 7 imports resolved") while Update project files said Protégé
 * "could not load" it. Both now call it what it is: empty.
 */
class ImportsEmptyModuleTest {

    private static final String MODULES = "https://example.org/eggboil/eggboil/imports/";

    @Test
    void aModuleWithNoAxiomIsEmpty() throws Exception {
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLDataFactory factory = manager.getOWLDataFactory();
        OWLOntology empty = manager.createOntology(IRI.create(MODULES + "iao_import.owl"));
        OWLOntology full = manager.createOntology(IRI.create(MODULES + "ro_import.owl"));
        manager.addAxiom(full, factory.getOWLDeclarationAxiom(factory.getOWLClass(
                IRI.create("http://purl.obolibrary.org/obo/BFO_0000002"))));

        assertEquals("empty: no axioms", ImportsAction.stateOf(empty));
        assertEquals("", ImportsAction.stateOf(full));
        assertEquals("", ImportsAction.stateOf(null), "not loaded is said elsewhere: NOT RESOLVED");
    }

    @Test
    void anEmptyModuleIsSaidEmptyByCheckImports() {
        String summary = ImportsAction.resolvedSummary(7, 120, 0,
                Collections.singletonList("iao_import.owl"), "");

        assertFalse(summary.startsWith("All 7 imports resolved"), summary);
        assertTrue(summary.contains("iao_import.owl is empty: no axioms"), summary);

        String two = ImportsAction.resolvedSummary(7, 120, 0,
                Arrays.asList("iao_import.owl", "pato_import.owl"), "");
        assertTrue(two.contains("2 of them are empty, with no axioms: iao_import.owl and "
                + "pato_import.owl"), two);

        assertEquals("All 7 imports resolved, bringing in 120 axioms.",
                ImportsAction.resolvedSummary(7, 120, 0, Collections.<String>emptyList(), ""));
    }

    /** D11 (1.156.0): "2 imports record nothing about which upstream release it holds". */
    @Test
    void twoImportsRecordNothingAboutTheReleaseTheyHold() {
        assertTrue(ImportsAction.untraceableNote(2).startsWith("2 imports record nothing about "
                + "which upstream release they hold."), ImportsAction.untraceableNote(2));
        assertTrue(ImportsAction.untraceableNote(1).startsWith("1 import records nothing about "
                + "which upstream release it holds."), ImportsAction.untraceableNote(1));
    }
}

package de.fizkarlsruhe.ise.ontoboard.menu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.robot.Explanations;
import de.fizkarlsruhe.ise.ontoboard.robot.TermSearch;
import java.io.File;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.AxiomType;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLObjectProperty;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.parameters.Imports;

/**
 * F4 (1.157.0): Find terms shows the term selected - what it means, how the source defines it,
 * and where the source uses it - before anything is imported. On NFDIcore, which holds BFO 2020's.
 */
class TermPaneTest {

    private static final String OBO = "http://purl.obolibrary.org/obo/";

    private static OWLOntology nfdicore;
    private static TermSearch index;
    private static OWLDataFactory df;

    @BeforeAll
    static void load() throws Exception {
        nfdicore = OWLManager.createOWLOntologyManager().loadOntologyFromOntologyDocument(
                new File("../benchmarks/assistant/ontologies/nfdicore.owl"));
        index = TermSearch.ofEveryKind(nfdicore);
        df = nfdicore.getOWLOntologyManager().getOWLDataFactory();
    }

    /** Object: its parent in Manchester syntax with labels, and BFO's own definition. */
    @Test
    void objectsPaneHasItsParentAndDefinition() {
        OWLClass object = df.getOWLClass(IRI.create(OBO + "BFO_0000030"));
        TermPane.Content content = TermPane.contentFor(nfdicore, object,
                index.termFor(object.getIRI()));

        assertEquals("object", content.label());
        assertEquals("purl.obolibrary.org/obo/BFO_0000030", content.shortIri(),
                "NFDIcore's own terms are NFDI's, so BFO's say where they are from");
        assertTrue(content.definition().startsWith("(Elucidation) An object is a material entity"),
                content.definition());
        String parent = Explanations.render(nfdicore, df.getOWLSubClassOfAxiom(object,
                df.getOWLClass(IRI.create(OBO + "BFO_0000040"))));
        assertTrue(content.defining().contains(parent), parent + " in " + content.defining());
        assertEquals(parent, content.defining().get(0), "its parents first");
    }

    /** A property: its domain and its range, by what they are called. */
    @Test
    void aPropertysPaneHasItsDomainAndRange() {
        OWLObjectProperty realizes = df.getOWLObjectProperty(IRI.create(OBO + "BFO_0000055"));
        TermPane.Content content = TermPane.contentFor(nfdicore, realizes,
                index.termFor(realizes.getIRI()));

        assertEquals("realizes", content.label());
        String all = String.join("\n", content.defining());
        assertTrue(all.contains("realizes Domain process"), all);
        assertTrue(all.contains("realizes Range realizable entity"), all);
    }

    /** Where the source uses a term: counted whole, the first twenty listed. */
    @Test
    void usesAreCountedAndTheFirstTwentyListed() {
        OWLClass materialEntity = df.getOWLClass(IRI.create(OBO + "BFO_0000040"));
        TermPane.Content content = TermPane.contentFor(nfdicore, materialEntity,
                index.termFor(materialEntity.getIRI()));

        Set<OWLAxiom> uses = new HashSet<OWLAxiom>(nfdicore.getReferencingAxioms(materialEntity,
                Imports.INCLUDED));
        uses.removeAll(nfdicore.getAxioms(materialEntity, Imports.INCLUDED));
        uses.removeAll(nfdicore.getAnnotationAssertionAxioms(materialEntity.getIRI()));
        uses.removeIf(axiom -> axiom.isOfType(AxiomType.DECLARATION));
        assertEquals(uses.size(), content.usedIn());
        assertTrue(content.usedIn() > 0, "its subclasses, at least, use it");
        assertTrue(content.firstUses().size() <= TermPane.FIRST_USES);
        assertEquals(Math.min(uses.size(), TermPane.FIRST_USES), content.firstUses().size());
    }
}

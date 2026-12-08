package de.fizkarlsruhe.ise.ontoboard.views;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.Proposal;
import de.fizkarlsruhe.ise.ontoboard.model.Projection;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLDataProperty;
import org.semanticweb.owlapi.model.OWLObjectProperty;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyManager;

/**
 * N10 (1.158.0): on a board of 300 classes the preview is drawn within a second, and a proposal
 * with nothing to change draws nothing there either.
 */
class ProposalPreviewAtScaleTest {

    private static final String NS = "http://example.org/scale#";

    private static OWLClass part(OWLDataFactory factory, int number) {
        return factory.getOWLClass(IRI.create(NS + "Part" + number));
    }

    /**
     * 300 labelled classes in a tree of three under each, every fifth related to the next, and a
     * data property with ten of them as its domain.
     */
    static OWLOntology board() throws Exception {
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLDataFactory factory = manager.getOWLDataFactory();
        OWLOntology ontology = manager.createOntology(IRI.create("http://example.org/scale"));
        OWLObjectProperty partOf = factory.getOWLObjectProperty(IRI.create(NS + "partOf"));
        OWLDataProperty weight = factory.getOWLDataProperty(IRI.create(NS + "weight"));
        Set<OWLAxiom> axioms = new HashSet<OWLAxiom>();
        axioms.add(factory.getOWLDeclarationAxiom(partOf));
        axioms.add(factory.getOWLDeclarationAxiom(weight));
        for (int i = 0; i < 300; i++) {
            OWLClass part = part(factory, i);
            axioms.add(factory.getOWLDeclarationAxiom(part));
            axioms.add(factory.getOWLAnnotationAssertionAxiom(factory.getRDFSLabel(), part.getIRI(),
                    factory.getOWLLiteral("part " + i, "en")));
            if (i > 0) {
                axioms.add(factory.getOWLSubClassOfAxiom(part, part(factory, (i - 1) / 3)));
            }
            if (i % 5 == 0 && i + 1 < 300) {
                axioms.add(factory.getOWLSubClassOfAxiom(part,
                        factory.getOWLObjectSomeValuesFrom(partOf, part(factory, i + 1))));
            }
            if (i % 30 == 0) {
                axioms.add(factory.getOWLDataPropertyDomainAxiom(weight, part));
            }
        }
        manager.addAxioms(ontology, axioms);
        return ontology;
    }

    @Test
    void threeHundredMembersWithinASecond() throws Exception {
        OWLOntology ontology = board();
        Set<String> members = ProposalPreviewTest.every(ontology);
        List<Proposal> open = ProposalPreviewTest.open(ontology,
                ProposalPreviewTest.block("action: add-class\nsubject: new part\nparent: 'part 10'")
                + ProposalPreviewTest.block(
                        "action: add-axiom\naxiom: 'part 20' SubClassOf partOf some 'new part'"));
        for (SchemaCanvasView.Drawing drawing
                : Arrays.asList(ProposalPreviewTest.UML, ProposalPreviewTest.BOXES)) {
            Projection shown = SchemaCanvasView.drawBoard(ontology, members, false, drawing);
            // Once before the clock starts: on an open board the classes are loaded already.
            ProposalPreview.of(ontology, members, open, false, drawing).over(shown);

            long start = System.nanoTime();
            ProposalPreview preview = ProposalPreview.of(ontology, members, open, false, drawing);
            Projection drawn = preview.over(shown);
            long millis = (System.nanoTime() - start) / 1000000L;

            assertTrue(millis < 1000, millis + " ms, drawn as boxes: " + drawing.asBoxes);
            assertEquals(1, ProposalPreviewTest.proposedNodes(drawn).size(),
                    ProposalPreviewTest.describe(drawn));
            assertEquals(2, ProposalPreviewTest.proposedEdges(drawn).size(),
                    ProposalPreviewTest.describe(drawn));
            assertEquals(shown.getNodes().size() + 1, drawn.getNodes().size());
            assertEquals(shown.getEdges().size() + 2, drawn.getEdges().size());
        }
    }

    @Test
    void anEmptyProposalOnThreeHundredMembersMakesNoDifference() throws Exception {
        OWLOntology ontology = board();
        Set<String> members = ProposalPreviewTest.every(ontology);
        for (SchemaCanvasView.Drawing drawing
                : Arrays.asList(ProposalPreviewTest.UML, ProposalPreviewTest.BOXES)) {
            Projection shown = SchemaCanvasView.drawBoard(ontology, members, true, drawing);
            ProposalPreview preview = ProposalPreview.of(ontology, members,
                    Collections.<Proposal>emptyList(), true, drawing);
            assertTrue(preview.isEmpty());
            assertEquals(ProposalPreviewTest.describe(shown),
                    ProposalPreviewTest.describe(preview.over(shown)));
        }
    }
}

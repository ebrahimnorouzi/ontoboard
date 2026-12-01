package de.fizkarlsruhe.ise.ontoboard.menu;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.AddAxiom;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyManager;

/** The "Show labels instead of IRIs" box, which had stopped doing anything. */
class QualityReportSubjectTest {

    private static final String LABELLED = "http://example.org/mine/MINE_0001000";
    private static final String UNLABELLED = "http://example.org/mine/MINE_0001001";

    private OWLOntology ontology;

    @BeforeEach
    void anOntology() throws Exception {
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLDataFactory factory = manager.getOWLDataFactory();
        ontology = manager.createOntology(IRI.create("http://example.org/mine"));
        OWLClass labelled = factory.getOWLClass(IRI.create(LABELLED));
        manager.applyChange(new AddAxiom(ontology, factory.getOWLDeclarationAxiom(labelled)));
        manager.applyChange(new AddAxiom(ontology, factory.getOWLAnnotationAssertionAxiom(
                factory.getRDFSLabel(), labelled.getIRI(),
                factory.getOWLLiteral("hardness test", "en"))));
        manager.applyChange(new AddAxiom(ontology, factory.getOWLDeclarationAxiom(
                factory.getOWLClass(IRI.create(UNLABELLED)))));
    }

    @Test
    void aLabelledTermShowsItsLabelAndItsName() {
        assertEquals("hardness test (MINE_0001000)",
                QualityReportAction.subjectShown(ontology, LABELLED, true));
    }

    @Test
    void theIriStaysWhenTheBoxIsUnticked() {
        assertEquals(LABELLED, QualityReportAction.subjectShown(ontology, LABELLED, false));
    }

    @Test
    void aTermWithNoLabelKeepsItsIri() {
        assertEquals(UNLABELLED, QualityReportAction.subjectShown(ontology, UNLABELLED, true));
    }

    /** A finding about the ontology as a whole has no subject. */
    @Test
    void noSubjectIsLeftAlone() {
        assertEquals("", QualityReportAction.subjectShown(ontology, "", true));
    }

    @Test
    void anIriNotInTheOntologyIsLeftAlone() {
        assertEquals("http://example.org/elsewhere#X",
                QualityReportAction.subjectShown(ontology, "http://example.org/elsewhere#X", true));
    }

    // ---------- the message, which went on showing IRIs ----------

    private static final String DEFINITION = "http://purl.obolibrary.org/obo/IAO_0000115";

    private void aLabelledDefinitionProperty() {
        OWLOntologyManager manager = ontology.getOWLOntologyManager();
        OWLDataFactory factory = manager.getOWLDataFactory();
        manager.applyChange(new AddAxiom(ontology, factory.getOWLDeclarationAxiom(
                factory.getOWLAnnotationProperty(IRI.create(DEFINITION)))));
        manager.applyChange(new AddAxiom(ontology, factory.getOWLAnnotationAssertionAxiom(
                factory.getRDFSLabel(), IRI.create(DEFINITION),
                factory.getOWLLiteral("definition", "en"))));
    }

    /**
     * A tester saw the IRI of IAO_0000115 in the Message column with the box ticked, beside a
     * Subject column that showed labels.
     */
    @Test
    void anIriInTheMessageIsShownAsTheSubjectIs() {
        aLabelledDefinitionProperty();

        assertEquals("definition (IAO_0000115)",
                QualityReportAction.messageShown(ontology, DEFINITION, true));
        assertEquals("definition (IAO_0000115): hardness test (MINE_0001000)",
                QualityReportAction.messageShown(ontology, DEFINITION + ": " + LABELLED, true));
    }

    @Test
    void theMessageIsLeftAsItIsWhenTheBoxIsUnticked() {
        aLabelledDefinitionProperty();

        assertEquals(DEFINITION + ": " + LABELLED,
                QualityReportAction.messageShown(ontology, DEFINITION + ": " + LABELLED, false));
    }

    /** A web address inside a definition is text, not a term. */
    @Test
    void anAddressThatIsNotATermIsLeftInTheMessage() {
        aLabelledDefinitionProperty();

        assertEquals("definition (IAO_0000115): as defined at https://example.org/glossary.",
                QualityReportAction.messageShown(ontology,
                        DEFINITION + ": as defined at https://example.org/glossary.", true));
        assertEquals(UNLABELLED + ": x",
                QualityReportAction.messageShown(ontology, UNLABELLED + ": x", true));
    }

    // ---------- a release product's window (A3, 1.156.0) ----------

    private static void write(java.io.File file, String text) throws Exception {
        file.getParentFile().mkdirs();
        java.nio.file.Files.write(file.toPath(),
                text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    /**
     * A release product's findings showed IRIs for what an import brings: a base product holds
     * no label for it. Labels come from the edit file with its imports - Protégé's own when it
     * has it open, else read from disk through the project's catalog.
     */
    @Test
    void findingsOnAReleaseProductShowLabelsFromTheEditFileWithItsImports(
            @org.junit.jupiter.api.io.TempDir java.io.File root) throws Exception {
        java.io.File folder = new java.io.File(root, "src/ontology");
        write(new java.io.File(folder, "imports/bfo_import.owl"),
                "Prefix(obo:=<http://purl.obolibrary.org/obo/>)\n"
                + "Prefix(rdfs:=<http://www.w3.org/2000/01/rdf-schema#>)\n"
                + "Ontology(<https://example.org/pizza/imports/bfo_import.owl>\n"
                + "Declaration(Class(obo:BFO_0000030))\n"
                + "AnnotationAssertion(rdfs:label obo:BFO_0000030 \"object\"))\n");
        write(new java.io.File(folder, "catalog-v001.xml"), "<?xml version=\"1.0\" "
                + "encoding=\"UTF-8\" standalone=\"no\"?>\n<catalog prefer=\"public\" "
                + "xmlns=\"urn:oasis:names:tc:entity:xmlns:xml:catalog\">\n  <uri name=\""
                + "https://example.org/pizza/imports/bfo_import.owl\" uri=\"imports/"
                + "bfo_import.owl\"/>\n</catalog>\n");
        java.io.File edit = new java.io.File(folder, "pizza-edit.owl");
        write(edit, "Ontology(<https://example.org/pizza.owl>\n"
                + "Import(<https://example.org/pizza/imports/bfo_import.owl>)\n)\n");
        write(new java.io.File(folder, "pizza-odk.yaml"), "id: pizza\nuribase: https://example.org\n");
        java.io.File release = new java.io.File(root, "pizza-base.owl");
        write(release, "Prefix(obo:=<http://purl.obolibrary.org/obo/>)\n"
                + "Ontology(<https://example.org/pizza/pizza-base.owl>\n"
                + "Declaration(Class(obo:BFO_0000030)))\n");
        OWLOntology base = OWLManager.createOWLOntologyManager()
                .loadOntologyFromOntologyDocument(release);
        String object = "http://purl.obolibrary.org/obo/BFO_0000030";
        assertEquals(object, QualityReportAction.subjectShown(base, object, true),
                "the base product has no label for it");

        OWLOntology fromDisk = QualityReportAction.labelSource(base, release,
                java.util.Collections.<OWLOntology>emptyList());

        assertEquals("object (BFO_0000030)",
                QualityReportAction.subjectShown(fromDisk, object, true));
        OWLOntologyManager protege = OWLManager.createOWLOntologyManager();
        OWLOntology open = protege.createOntology(IRI.create("https://example.org/pizza.owl"));
        protege.setOntologyDocumentIRI(open, IRI.create(edit.toURI()));
        org.junit.jupiter.api.Assertions.assertSame(open, QualityReportAction.labelSource(base,
                release, java.util.Collections.singletonList(open)), "Protégé's own, when open");
        org.junit.jupiter.api.Assertions.assertSame(ontology, QualityReportAction.labelSource(
                ontology, edit, java.util.Collections.<OWLOntology>emptyList()),
                "an edit file is its own label source");
    }

    private static OWLOntology labelling(String ontologyIri, String... iriAndLabel)
            throws Exception {
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLDataFactory factory = manager.getOWLDataFactory();
        OWLOntology made = manager.createOntology(IRI.create(ontologyIri));
        for (int i = 0; i < iriAndLabel.length; i += 2) {
            manager.addAxiom(made, factory.getOWLDeclarationAxiom(
                    factory.getOWLClass(IRI.create(iriAndLabel[i]))));
            if (iriAndLabel[i + 1] != null) {
                manager.addAxiom(made, factory.getOWLAnnotationAssertionAxiom(
                        factory.getRDFSLabel(), IRI.create(iriAndLabel[i]),
                        factory.getOWLLiteral(iriAndLabel[i + 1])));
            }
        }
        return made;
    }

    /**
     * A release file's own label comes first - an old release under releases/1.0.0/ names a term
     * as it was then, and the edit file may no longer have it - and the edit file with its
     * imports gives what the release file has no label for.
     */
    @Test
    void aReleaseFilesOwnLabelsComeFirstAndTheEditFileFillsIn() throws Exception {
        String pizza = "https://example.org/PIZZA_0000001";
        String object = "http://purl.obolibrary.org/obo/BFO_0000030";
        OWLOntology release = labelling("https://example.org/pizza/releases/1.0.0/pizza.owl",
                pizza, "margherita", object, null);
        OWLOntology edit = labelling("https://example.org/pizza.owl",
                pizza, "pizza margherita", object, "object");
        java.util.List<OWLOntology> sources = java.util.Arrays.asList(release, edit);

        assertEquals("margherita (PIZZA_0000001)",
                QualityReportAction.subjectShown(sources, pizza, true));
        assertEquals("object (BFO_0000030)",
                QualityReportAction.subjectShown(sources, object, true));
        assertEquals("margherita (PIZZA_0000001): object (BFO_0000030)",
                QualityReportAction.messageShown(sources, pizza + ": " + object, true));
        assertEquals(object, QualityReportAction.subjectShown(sources, object, false));
    }

    /** The window says where a release file's options, labels and own terms come from. */
    @Test
    void aReleaseFilesWindowSaysWhereItsOptionsComeFrom(
            @org.junit.jupiter.api.io.TempDir java.io.File root) throws Exception {
        java.io.File edit = new java.io.File(root, "src/ontology/pizza-edit.owl");
        write(edit, "Ontology(<https://example.org/pizza.owl>)\n");
        write(new java.io.File(root, "src/ontology/pizza-odk.yaml"), "id: pizza\n");
        java.io.File release = new java.io.File(root, "pizza.owl");
        write(release, "Ontology(<https://example.org/pizza.owl>)\n");

        assertEquals("A release file: the project's options, labels and own terms come from "
                + "src/ontology/pizza-edit.owl.", QualityReportAction.releaseFileNote(release));
        assertEquals(null, QualityReportAction.releaseFileNote(edit), "an edit file");
        assertEquals(null, QualityReportAction.releaseFileNote(null), "a file never saved");
    }
}

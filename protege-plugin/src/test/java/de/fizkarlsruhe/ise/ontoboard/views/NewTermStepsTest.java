package de.fizkarlsruhe.ise.ontoboard.views;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.assistant.session.TermMinting;
import de.fizkarlsruhe.ise.ontoboard.odk.IdRanges;
import de.fizkarlsruhe.ise.ontoboard.odk.TermMinter;
import de.fizkarlsruhe.ise.ontoboard.prov.ProvenanceSettings;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.EntityType;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAnnotationAssertionAxiom;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyManager;

/**
 * C1 (1.158.0): the board's steps for making a term - the name, the ID range, the provenance -
 * moved out of SchemaCanvasView unchanged, so New subclass... and Create relation write what they
 * wrote before, and the assistant's Accept makes a term the same way.
 */
class NewTermStepsTest {

    private static final String ORCID = "https://orcid.org/0000-0002-1825-0097";

    private OWLOntologyManager manager;
    private OWLOntology ontology;

    @BeforeEach
    void anOntology() throws Exception {
        manager = OWLManager.createOWLOntologyManager();
        ontology = manager.createOntology(IRI.create("http://purl.obolibrary.org/obo/mwo.owl"));
    }

    /** As TermMinterTest's: an edit file, and beside it the ranges giving alice 1000 to 1009. */
    private static File odkProject(Path dir) throws Exception {
        File edit = new File(dir.toFile(), "mwo-edit.owl");
        Files.write(edit.toPath(), "<rdf:RDF/>".getBytes(StandardCharsets.UTF_8));
        Files.write(new File(dir.toFile(), "mwo-idranges.owl").toPath(), IdRanges
                .create("http://purl.obolibrary.org/obo/mwo/mwo-idranges.owl", "MWO",
                        "http://purl.obolibrary.org/obo/MWO_", 7)
                .withRange("alice", 1000, 1009)
                .toManchester().getBytes(StandardCharsets.UTF_8));
        return edit;
    }

    /** A name no term has goes as typed, trimmed; nothing is asked. */
    @Test
    void aFreeNameGoesAsTyped() {
        assertEquals("thin base", NewTermSteps.checkName(null, ontology, "  thin base ", "class"));
    }

    /** A project whose range is the person's already asks nothing before minting. */
    @Test
    void aRangeThatIsTheEditorsAsksNothing(@TempDir Path dir) throws Exception {
        TermMinter minter = TermMinter.forOntologyFile(odkProject(dir), "alice");

        assertSame(minter, NewTermSteps.afterClaimingARange(null, "alice", minter, "class"));
    }

    /**
     * What New subclass... stamps on a new term in a project that keeps provenance - an ODK
     * project: who made it and when. An ontology that keeps none gets none.
     */
    @Test
    void anOdkProjectStampsWhoMadeTheTermAndWhen() throws Exception {
        IRI iri = IRI.create("http://purl.obolibrary.org/obo/MWO_0001000");
        ProvenanceSettings settings = new ProvenanceSettings(ORCID,
                ProvenanceSettings.Mode.FOLLOW_THE_ONTOLOGY);
        OWLOntology plain = manager.createOntology(IRI.create("http://example.org/plain"));

        manager.applyChanges(NewTermSteps.provenanceFor(ontology, iri, true, settings));

        Set<String> stamped = new TreeSet<String>();
        for (OWLAnnotationAssertionAxiom axiom : ontology.getAnnotationAssertionAxioms(iri)) {
            stamped.add(axiom.getProperty().getIRI().toString());
        }
        assertEquals(new TreeSet<String>(Arrays.asList("http://purl.org/dc/terms/contributor",
                "http://purl.org/dc/terms/created")), stamped);
        assertTrue(NewTermSteps.provenanceFor(plain, iri, false, settings).isEmpty(),
                "an ontology that records no provenance does not start here");
    }

    /**
     * The assistant's Accept mints through the same steps: numbered identifiers from the
     * person's range in an ODK project, several at once each new.
     */
    @Test
    void theAssistantMintsAsTheBoardDoes(@TempDir Path dir) throws Exception {
        File edit = odkProject(dir);
        TermMinting minting = NewTermSteps.minting(null, null, () -> edit, file -> "alice");

        List<IRI> minted = minting.mint(ontology, Arrays.asList("thin base", "has base"),
                Arrays.<EntityType<?>>asList(EntityType.CLASS, EntityType.OBJECT_PROPERTY));

        assertEquals(Arrays.asList(IRI.create("http://purl.obolibrary.org/obo/MWO_0001000"),
                IRI.create("http://purl.obolibrary.org/obo/MWO_0001001")), minted);
    }
}

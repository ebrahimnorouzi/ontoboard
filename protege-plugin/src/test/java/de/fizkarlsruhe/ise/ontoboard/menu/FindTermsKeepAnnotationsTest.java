package de.fizkarlsruhe.ise.ontoboard.menu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.robot.TermSearch;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import javax.swing.JCheckBox;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLOntology;

/**
 * H3 (1.157.0), N11: "Add them" offers to keep the annotations the chosen terms carry that ODK
 * would strip, each ticked (the user's decision 3), with how many of the terms carry it.
 */
class FindTermsKeepAnnotationsTest {

    private static final String OBO = "http://purl.obolibrary.org/obo/";
    private static final File SEED = new File("src/test/resources/odk/v1.6.1/seed/"
            + "evidence-eggboil/src/ontology/eggboil-odk.yaml");

    private static OWLOntology nfdicore;

    @BeforeAll
    static void load() throws Exception {
        nfdicore = OWLManager.createOWLOntologyManager().loadOntologyFromOntologyDocument(
                new File("../benchmarks/assistant/ontologies/nfdicore.owl"));
    }

    /** BFO's skos:definition, ticked, on every chosen term; ODK's own list is not offered. */
    @Test
    void whatTheTermsCarryIsOfferedTicked() throws Exception {
        FindTermsAction.KeepAnnotations ticks = FindTermsAction.KeepAnnotations.offeredFor(
                read(SEED), Collections.singletonList(chosenBfo()));

        JCheckBox definition = ticks.boxFor("skos:definition");
        assertTrue(definition.isSelected(), "ticked, as the user decided (decision 3)");
        assertEquals("skos:definition - on 2 of 2 terms", definition.getText());
        assertNull(ticks.boxFor("rdfs:label"), "ODK keeps it already");
        assertTrue(ticks.ticked().contains("skos:definition"));
        assertTrue(ticks.ticked().contains("http://purl.org/dc/elements/1.1/identifier"),
                "written as ROBOT reads it: " + ticks.ticked());
    }

    /** What is unticked is not kept. */
    @Test
    void anUntickedOneIsNotKept() throws Exception {
        FindTermsAction.KeepAnnotations ticks = FindTermsAction.KeepAnnotations.offeredFor(
                read(SEED), Collections.singletonList(chosenBfo()));

        ticks.boxFor("skos:definition").setSelected(false);

        assertTrue(!ticks.ticked().contains("skos:definition"), ticks.ticked().toString());
    }

    /** No ODK configuration, or one that strips nothing: nothing to offer. */
    @Test
    void nothingToOfferWithoutStripping() throws Exception {
        List<ChosenTerms.Source> chosen = Collections.singletonList(chosenBfo());
        assertNull(FindTermsAction.KeepAnnotations.offeredFor(null, chosen));
        assertNull(FindTermsAction.KeepAnnotations.offeredFor(read(SEED).replace(
                "import_group:\n", "import_group:\n  strip_annotation_properties: false\n"),
                chosen));
    }

    private static ChosenTerms.Source chosenBfo() {
        ChosenTerms chosen = new ChosenTerms();
        ChosenTerms.Source source = chosen.sourceFor(nfdicore, "https://example.org/nfdicore.owl");
        TermSearch index = TermSearch.of(nfdicore);
        for (String id : Arrays.asList("BFO_0000030", "BFO_0000040")) {
            chosen.add(source, index.termFor(IRI.create(OBO + id)));
        }
        return source;
    }

    private static String read(File file) throws Exception {
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8)
                .replace("\r\n", "\n");
    }
}

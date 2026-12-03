package de.fizkarlsruhe.ise.ontoboard.menu;

import static org.junit.jupiter.api.Assertions.assertEquals;

import de.fizkarlsruhe.ise.ontoboard.odk.ImportModules;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyManager;

/**
 * A source built on another - IAO declares BFO's terms - gets a module of its own (1.157.0's hand
 * check on Windows, Task 51). BFO 2020's branch and IAO's document chosen in one run: the
 * confirmation offered IAO's term to NFDIcore's module, whose list ODK wrote without its source, and
 * the run put it into BFO's list, its repository line made IAO's. ODK then built that module from
 * BFO, so the document was imported nowhere. A list was judged a source's by terms the source
 * declares, and IAO declares most of BFO's. It is the source's when most of its terms are the
 * source's own: under its own prefix.
 */
class AModuleOfASourceBuiltOnAnotherTest {

    private static final String OBO = "http://purl.obolibrary.org/obo/";
    private static final String NFDI = "https://nfdi.fiz-karlsruhe.de/ontology/";

    @TempDir
    File root;

    private static OWLOntology ontology(String iri, String... terms) throws Exception {
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLDataFactory df = manager.getOWLDataFactory();
        OWLOntology made = manager.createOntology(IRI.create(iri));
        for (String term : terms) {
            manager.addAxiom(made, df.getOWLDeclarationAxiom(df.getOWLClass(IRI.create(term))));
        }
        return made;
    }

    private void projectWithBfoAndNfdicore() throws Exception {
        ImportModules.writeTerms(root, "bfo",
                Arrays.asList(IRI.create(OBO + "BFO_0000001"), IRI.create(OBO + "BFO_0000040")),
                "http://purl.obolibrary.org/obo/bfo/2020/bfo.owl");
        // NFDIcore's list as ODK writes it: no source line; the BFO and IAO terms the project took.
        File nfdicore = ImportModules.termsFileFor(root, "ontology");
        nfdicore.getParentFile().mkdirs();
        Files.write(nfdicore.toPath(), (OBO + "BFO_0000001\n" + OBO + "IAO_0000030\n" + OBO
                + "BFO_0000040\n").getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void aSourceThatDeclaresAnothersTermsGetsAModuleOfItsOwn() throws Exception {
        projectWithBfoAndNfdicore();
        OWLOntology iao = ontology(OBO + "iao.owl", OBO + "IAO_0000310", OBO + "IAO_0000030",
                OBO + "BFO_0000001", OBO + "BFO_0000040");

        assertEquals("iao", ImportTermsAction.moduleNameFor(root, iao, OBO + "iao.owl"));
    }

    /**
     * The source a list records keeps it; and NFDIcore keeps the list ODK wrote for it, named for
     * it, though most of its terms are BFO's and IAO's, which NFDIcore declares.
     */
    @Test
    void aSourcesOwnListsStayItsOwn() throws Exception {
        projectWithBfoAndNfdicore();
        OWLOntology bfo = ontology(OBO + "bfo.owl", OBO + "BFO_0000001", OBO + "BFO_0000040");
        OWLOntology nfdicore = ontology("https://nfdi.fiz-karlsruhe.de/ontology",
                NFDI + "NFDI_0000001", OBO + "BFO_0000001", OBO + "BFO_0000040", OBO + "IAO_0000030");

        assertEquals("bfo", ImportTermsAction.moduleNameFor(root, bfo,
                "http://purl.obolibrary.org/obo/bfo/2020/bfo.owl"));
        assertEquals("ontology", ImportTermsAction.moduleNameFor(root, nfdicore,
                "https://nfdi.fiz-karlsruhe.de/ontology/"));
    }
}

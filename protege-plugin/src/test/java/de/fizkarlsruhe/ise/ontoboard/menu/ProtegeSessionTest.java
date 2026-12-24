package de.fizkarlsruhe.ise.ontoboard.menu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.File;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.protege.editor.owl.model.OWLModelManager;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.io.FileDocumentSource;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.MissingImportHandlingStrategy;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyIRIMapper;
import org.semanticweb.owlapi.model.OWLOntologyLoaderConfiguration;
import org.semanticweb.owlapi.model.OWLOntologyManager;
import org.semanticweb.owlapi.util.SimpleIRIMapper;

/**
 * M4 (1.160.0): with DOSDP patterns turned on, ODK's placeholder for the patterns' definitions
 * calls itself {@code http://purl.obolibary.org/obo/<id>/definitions.owl} while the edit file
 * imports {@code <uribase>/<id>/patterns/definitions.owl}, and Protégé's reload after the update
 * could not load it: "Could not load imported ontology". In a probe Protégé 5.6.9 the same reload
 * found it once a mapper from the imported IRI to the served file was in Protégé's manager, and
 * failed without one. The mapper is there before the reload, and once.
 */
class ProtegeSessionTest {

    private static final String IMPORTED = "https://example.org/x/patterns/definitions.owl";

    @TempDir
    File project;

    private OWLOntologyManager owl;

    /** For each reload Protégé was asked for, where the imported IRI led then. */
    private final List<IRI> ledAtTheReload = new ArrayList<IRI>();

    @Test
    void aMisnamedModuleGetsAMapperBeforeTheReload() throws Exception {
        File editFile = projectWithDosdpOn();
        File served = new File(project, "src/patterns/definitions.owl");

        String failure = session().readAgain(editFile,
                Collections.singletonMap(IMPORTED, served));

        assertNull(failure);
        assertEquals(Collections.singletonList(IRI.create(served.getAbsoluteFile())),
                ledAtTheReload);
    }

    @Test
    void aSecondUpdateAddsNoSecondMapper() throws Exception {
        File editFile = projectWithDosdpOn();
        Map<String, File> imports = Collections.singletonMap(IMPORTED,
                new File(project, "src/patterns/definitions.owl"));

        session().readAgain(editFile, imports);
        session().readAgain(editFile, imports);

        int ours = 0;
        for (OWLOntologyIRIMapper mapper : owl.getIRIMappers()) {
            if (mapper instanceof SimpleIRIMapper
                    && mapper.getDocumentIRI(IRI.create(IMPORTED)) != null) {
                ours++;
            }
        }
        assertEquals(1, ours);
    }

    /**
     * A project as ODK's update leaves it with DOSDP patterns turned on: the edit file imports the
     * patterns' definitions, and the placeholder served for them calls itself by ODK's IRI. The
     * edit file is open in Protégé's manager, as it was before the update.
     */
    private File projectWithDosdpOn() throws Exception {
        File patterns = new File(project, "src/patterns/definitions.owl");
        patterns.getParentFile().mkdirs();
        Files.write(patterns.toPath(), ("Prefix(:=<http://purl.obolibary.org/obo/x/>)\n"
                + "Ontology(<http://purl.obolibary.org/obo/x/definitions.owl>\n)\n")
                .getBytes(StandardCharsets.UTF_8));
        File editFile = new File(project, "src/ontology/x-edit.owl");
        editFile.getParentFile().mkdirs();
        Files.write(editFile.toPath(), ("Ontology(<https://example.org/x.owl>\n"
                + "Import(<" + IMPORTED + ">)\n)\n").getBytes(StandardCharsets.UTF_8));
        owl = OWLManager.createOWLOntologyManager();
        owl.loadOntologyFromOntologyDocument(new FileDocumentSource(editFile),
                new OWLOntologyLoaderConfiguration().setMissingImportHandlingStrategy(
                        MissingImportHandlingStrategy.SILENT));
        return editFile;
    }

    private ProtegeSession session() {
        return new ProtegeSession(null, models(), project);
    }

    /** Protégé's model manager as the session uses it; its reload records where the import led. */
    private OWLModelManager models() {
        return (OWLModelManager) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] {OWLModelManager.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "getOntologies":
                            return owl.getOntologies();
                        case "getOWLOntologyManager":
                            return owl;
                        case "reload":
                            IRI led = null;
                            for (OWLOntologyIRIMapper mapper : owl.getIRIMappers()) {
                                IRI document = mapper.getDocumentIRI(IRI.create(IMPORTED));
                                if (document != null) {
                                    led = document;
                                }
                            }
                            ledAtTheReload.add(led);
                            return null;
                        case "get":
                            return null;
                        case "hashCode":
                            return System.identityHashCode(proxy);
                        case "equals":
                            return proxy == args[0];
                        case "toString":
                            return "models";
                        default:
                            throw new UnsupportedOperationException(method.getName());
                    }
                });
    }
}

package de.fizkarlsruhe.ise.ontoboard.menu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.odk.ImportModules;
import de.fizkarlsruhe.ise.ontoboard.odk.ImportedTerms;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.formats.RDFXMLDocumentFormat;
import org.semanticweb.owlapi.model.AddImport;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyManager;

/**
 * Outside an ODK project, an import is one folder and one row (1.160.0, F2).
 *
 * <p>E4's Finding 2 in 1.159.0: for a plain {@code pizza.owl}, Import terms wrote the module
 * beside the edit file, {@code imports/bfo_import.owl}, and its term list under the project root's
 * {@code src/ontology/imports} - ODK's folder, which a plain file does not have. Every reader
 * looked in the second, so Imported terms... listed the import twice: once as imported whole,
 * once as a list with nothing imported. The folder is now worked out from the edit file, which in
 * ODK's own layout is ODK's folder, and a list 1.159.0 wrote in the old place is still read.
 */
class ImportsOutsideAnOdkProjectTest {

    private static final String BFO = "http://purl.obolibrary.org/obo/BFO_0000001";
    private static final String BFO_SOURCE = "http://purl.obolibrary.org/obo/bfo.owl";

    @TempDir
    File folder;

    @Test
    void oneImportIsListedOnce() throws Exception {
        OWLOntology pizza = pizzaImportingItsBfoModule();
        // Where 1.159.0's Import terms wrote the list for a plain file.
        ImportModules.writeTerms(folder, "bfo", Arrays.asList(IRI.create(BFO)), BFO_SOURCE);

        List<ImportedTerms.Source> sources = ImportedTerms.of(pizza, folder, folder);

        assertEquals(1, sources.size(), "one import, one row: " + names(sources));
        ImportedTerms.Source bfo = sources.get(0);
        assertEquals("bfo", bfo.getName());
        assertNotNull(bfo.getModule(), "the module was found");
        assertEquals(new File(folder, "imports/bfo_import.owl").getAbsoluteFile(),
                bfo.getModule().getModuleFile().getAbsoluteFile());
        assertTrue(bfo.getModule().getTermsFile().isFile(), "and its list with it");
        assertNotNull(bfo.getOntology(), "and it is the one imported now");
    }

    @Test
    void theNewFolderWinsOverTheOld() throws Exception {
        ImportModules.writeTerms(folder, "bfo", Arrays.asList(IRI.create(BFO)), BFO_SOURCE);
        File imports = new File(folder, "imports");
        ImportModules.writeTermsIn(imports, "bfo", Arrays.asList(IRI.create(BFO)), BFO_SOURCE,
                null, Collections.<IRI, String>emptyMap(), null);

        List<ImportModules.Module> modules = ImportModules.modulesAcross(
                ImportModules.importsDirectoriesFor(folder, folder));

        assertEquals(1, modules.size(), modules.toString());
        assertEquals(new File(imports, "bfo_terms.txt").getAbsoluteFile(),
                modules.get(0).getTermsFile().getAbsoluteFile());
    }

    @Test
    void anOdkProjectKeepsItsFolder() {
        File editFile = new File(folder, "src/ontology/pizza-edit.owl");

        assertEquals(ImportModules.importsDirectoryIn(folder).getAbsoluteFile(),
                ImportModules.importsDirectoryFor(editFile).getAbsoluteFile());
        assertEquals(1, ImportModules.importsDirectoriesFor(editFile.getParentFile(), folder)
                .size(), "one folder, ODK's");
    }

    @Test
    void importTermsWritesTheListBesideTheModule() {
        File pizza = new File(folder, "pizza.owl");

        assertEquals(new File(folder, "imports").getAbsoluteFile(),
                ImportModules.importsDirectoryFor(pizza).getAbsoluteFile());
        assertEquals(ImportModules.importsDirectoryFor(pizza).getAbsoluteFile(),
                ImportTermsAction.defaultModuleFileFor(pizza, "bfo").getParentFile()
                        .getAbsoluteFile(), "the module goes where its list goes");
    }

    @Test
    void aModuleNamedInTheNewFolderKeepsItsName() throws Exception {
        ImportModules.writeTermsIn(new File(folder, "imports"), "bfo-core",
                Arrays.asList(IRI.create(BFO)), BFO_SOURCE, null,
                Collections.<IRI, String>emptyMap(), null);
        OWLOntology bfo = OWLManager.createOWLOntologyManager().createOntology(
                IRI.create(BFO_SOURCE));

        assertEquals("bfo-core", ImportTermsAction.moduleNameFor(
                ImportTermsAction.importsFoldersOf(new File(folder, "pizza.owl")), bfo,
                BFO_SOURCE), "the project's own name for the source, found where the list is");
    }

    @Test
    void refreshImportsFindsTheImportBesideAPlainFile() throws Exception {
        // The final review's finding 2: Refresh imports read only the root's src/ontology/imports,
        // so for a plain file whose module and list are beside it it said "No imports".
        OWLOntology pizza = pizzaImportingItsBfoModule();
        ImportModules.writeTermsIn(new File(folder, "imports"), "bfo",
                Arrays.asList(IRI.create(BFO)), BFO_SOURCE, null,
                Collections.<IRI, String>emptyMap(), null);

        OperationResult report = refreshImports().run(pizza);

        assertEquals(1, report.getRows().size(), report.getSummary() + " " + report.getRows());
        List<String> bfo = report.getRows().get(0);
        assertEquals("bfo", bfo.get(0), bfo.toString());
        assertEquals("present", bfo.get(2), "its module, beside the file: " + bfo);
        assertEquals("present", bfo.get(3), "its list, beside the module: " + bfo);
        for (String line : report.getLog()) {
            assertFalse(line.contains(ImportModules.IMPORTS_DIRECTORY), "another folder: " + line);
        }
    }

    @Test
    void refreshImportsNamesTheFolderItLookedIn() throws Exception {
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        File pizzaFile = new File(folder, "pizza.owl");
        OWLOntology pizza = manager.createOntology(IRI.create("http://example.org/pizza"));
        manager.saveOntology(pizza, new RDFXMLDocumentFormat(), IRI.create(pizzaFile));
        manager.setOntologyDocumentIRI(pizza, IRI.create(pizzaFile));

        OperationResult report = refreshImports().run(pizza);

        assertTrue(report.getSummary().startsWith("No imports."), report.getSummary());
        assertTrue(report.getSummary().contains("nothing under imports in "
                + folder.getAbsolutePath()), report.getSummary());
    }

    /**
     * Refresh imports without Protégé: the file an ontology is in, from its own manager, as
     * Protégé's model manager would give it.
     */
    private static RefreshImportsAction refreshImports() {
        return new RefreshImportsAction() {
            private static final long serialVersionUID = 1L;

            @Override
            protected File fileOf(OWLOntology ontology) {
                return OntoBoardAction.fileOf(null, ontology);
            }
        };
    }

    /** pizza.owl in the folder, importing imports/bfo_import.owl, both open in one manager. */
    private OWLOntology pizzaImportingItsBfoModule() throws Exception {
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLDataFactory df = manager.getOWLDataFactory();
        File moduleFile = new File(folder, "imports/bfo_import.owl");
        assertTrue(moduleFile.getParentFile().mkdirs());
        IRI moduleIri = IRI.create("http://example.org/pizza/imports/bfo_import.owl");
        OWLOntology module = manager.createOntology(moduleIri);
        manager.addAxiom(module, df.getOWLDeclarationAxiom(df.getOWLClass(IRI.create(BFO))));
        manager.saveOntology(module, new RDFXMLDocumentFormat(), IRI.create(moduleFile));
        manager.setOntologyDocumentIRI(module, IRI.create(moduleFile));
        File pizzaFile = new File(folder, "pizza.owl");
        OWLOntology pizza = manager.createOntology(IRI.create("http://example.org/pizza"));
        manager.applyChange(new AddImport(pizza, df.getOWLImportsDeclaration(moduleIri)));
        manager.saveOntology(pizza, new RDFXMLDocumentFormat(), IRI.create(pizzaFile));
        manager.setOntologyDocumentIRI(pizza, IRI.create(pizzaFile));
        return pizza;
    }

    private static List<String> names(List<ImportedTerms.Source> sources) {
        List<String> names = new ArrayList<String>();
        for (ImportedTerms.Source source : sources) {
            names.add(source.getName() + (source.getModule() == null ? " (whole)" : ""));
        }
        return names;
    }
}

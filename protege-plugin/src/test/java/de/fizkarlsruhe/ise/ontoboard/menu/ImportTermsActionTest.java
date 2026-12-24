package de.fizkarlsruhe.ise.ontoboard.menu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import org.junit.jupiter.api.Test;

/**
 * The part of importing terms that is not Swing: what path goes into the catalog.
 *
 * <p>It matters more than it looks. The catalog is committed and read on somebody else's machine
 * and on CI, so an absolute path from the machine that wrote it resolves to nothing everywhere
 * else - and the person who wrote it has the file locally and never sees the failure.
 */
class ImportTermsActionTest {

    /**
     * D4 (1.156.0): ODK's filter and minimal recipes remove every axiom about a term outside the
     * source's own addresses ({@code remove --axioms external}, then {@code --base-iri} for each
     * of its base IRIs); with none given the module comes out empty. The form says so before
     * anything is written.
     */
    @Test
    void aReuseCardsMethodIsTheFormsFirstChoice() {
        // In an ODK project the form offers ODK's kinds (1.159.0, C3): the nearest, and for
        // MIREOT, which ODK has no kind for, the module kept as it is extracted here (R7).
        org.junit.jupiter.api.Assertions.assertAll(
                () -> assertEquals(de.fizkarlsruhe.ise.ontoboard.odk.ImportProducts.Kind.MODULE,
                        ImportTermsAction.kindFor(
                                de.fizkarlsruhe.ise.ontoboard.robot.TermExtract.Method.BOT)),
                () -> assertEquals(de.fizkarlsruhe.ise.ontoboard.odk.ImportProducts.Kind.SLME_TOP,
                        ImportTermsAction.kindFor(
                                de.fizkarlsruhe.ise.ontoboard.robot.TermExtract.Method.TOP)),
                () -> assertEquals(de.fizkarlsruhe.ise.ontoboard.odk.ImportProducts.Kind.SLME_STAR,
                        ImportTermsAction.kindFor(
                                de.fizkarlsruhe.ise.ontoboard.robot.TermExtract.Method.STAR)),
                () -> assertEquals(
                        de.fizkarlsruhe.ise.ontoboard.odk.ImportProducts.Kind.ONLY_THESE,
                        ImportTermsAction.kindFor(
                                de.fizkarlsruhe.ise.ontoboard.robot.TermExtract.Method.SUBSET)),
                () -> assertEquals(de.fizkarlsruhe.ise.ontoboard.odk.ImportProducts.Kind.CUSTOM,
                        ImportTermsAction.kindFor(
                                de.fizkarlsruhe.ise.ontoboard.robot.TermExtract.Method.MIREOT)));
    }

    /**
     * R7 (1.159.0): a MIREOT card in an ODK project is extracted by MIREOT and kept as it is
     * (custom), as the card says, and the form says so. A kind the person chooses there is
     * theirs, with its own extraction. Found in the Claude probe: the card said MIREOT and the
     * form ran BOT, which brings the very domain the model chose MIREOT to leave out.
     */
    @Test
    void aMireotCardIsExtractedByMireotAndKeptAsItIs() {
        de.fizkarlsruhe.ise.ontoboard.robot.TermExtract.Method mireot =
                de.fizkarlsruhe.ise.ontoboard.robot.TermExtract.Method.MIREOT;
        de.fizkarlsruhe.ise.ontoboard.robot.TermExtract.Method bot =
                de.fizkarlsruhe.ise.ontoboard.robot.TermExtract.Method.BOT;
        org.junit.jupiter.api.Assertions.assertAll(
                () -> assertEquals(mireot, ImportTermsAction.extractionFor(
                        de.fizkarlsruhe.ise.ontoboard.odk.ImportProducts.Kind.CUSTOM, mireot)),
                () -> assertEquals(bot, ImportTermsAction.extractionFor(
                        de.fizkarlsruhe.ise.ontoboard.odk.ImportProducts.Kind.CUSTOM, bot),
                        "custom chosen by hand is extracted as before"),
                () -> assertEquals(bot, ImportTermsAction.extractionFor(
                        de.fizkarlsruhe.ise.ontoboard.odk.ImportProducts.Kind.MODULE, mireot),
                        "another kind chosen in the form is the person's"),
                () -> assertEquals(de.fizkarlsruhe.ise.ontoboard.robot.TermExtract.Method.TOP,
                        ImportTermsAction.extractionFor(
                                de.fizkarlsruhe.ise.ontoboard.odk.ImportProducts.Kind.SLME_TOP,
                                mireot)),
                () -> assertTrue(ImportTermsAction.formText(true, mireot).contains("MIREOT"),
                        ImportTermsAction.formText(true, mireot)),
                () -> assertFalse(ImportTermsAction.formText(true, bot).contains("MIREOT"),
                        ImportTermsAction.formText(true, bot)),
                () -> assertFalse(ImportTermsAction.formText(false, mireot).contains("custom"),
                        "ROBOT's form has its own Method choice"));
    }

    @Test
    void filterWithoutBaseIrisIsRefusedWithOdksReason() {
        for (de.fizkarlsruhe.ise.ontoboard.odk.ImportProducts.Kind kind : new de.fizkarlsruhe.ise
                .ontoboard.odk.ImportProducts.Kind[] {
                    de.fizkarlsruhe.ise.ontoboard.odk.ImportProducts.Kind.ONLY_THESE,
                    de.fizkarlsruhe.ise.ontoboard.odk.ImportProducts.Kind.WITH_RELATIONS}) {
            java.util.Map<String, String> values = new java.util.LinkedHashMap<String, String>();
            values.put("source", "http://purl.obolibrary.org/obo/iao.owl");
            values.put("terms", "IAO:0000030");
            values.put("kind", ImportTermsAction.kindLabel(kind));
            values.put("baseIris", "");

            java.util.List<String> problems = ImportTermsAction.crossFieldProblems(values);

            assertEquals(1, problems.size(), kind + ": " + problems);
            assertTrue(problems.get(0).contains("remove --axioms external")
                    && problems.get(0).contains("comes out empty"), problems.get(0));
            assertTrue(problems.get(0).contains(kind.odkName()), problems.get(0));

            values.put("baseIris", "http://purl.obolibrary.org/obo/IAO_");
            assertTrue(ImportTermsAction.crossFieldProblems(values).isEmpty(), kind.toString());
        }
        java.util.Map<String, String> module = new java.util.LinkedHashMap<String, String>();
        module.put("source", "http://purl.obolibrary.org/obo/iao.owl");
        module.put("terms", "IAO:0000030");
        module.put("kind", ImportTermsAction.kindLabel(
                de.fizkarlsruhe.ise.ontoboard.odk.ImportProducts.Kind.MODULE));
        module.put("baseIris", "");
        assertTrue(ImportTermsAction.crossFieldProblems(module).isEmpty(),
                "a module of the default kind needs no base IRIs");
    }

    /**
     * A7 (1.156.0): ODK's template reads some fields only when others are absent. A source given
     * as mirror_from - any source but its OBO PURL - wins over use_base and use_gzipped, and
     * use_base without use_gzipped takes the base as it is, without make_base. Each field's help
     * says so, rather than naming each field alone.
     */
    @Test
    void odkHelpSaysWhichFieldsIgnoreEachOther() {
        java.util.Map<String, String> help = new java.util.HashMap<String, String>();
        for (Parameter field : ImportTermsAction.odkFieldsFrom(
                new java.util.LinkedHashMap<String, String>())) {
            help.put(field.getKey(), field.getHelp());
        }
        for (String field : new String[] {"useBase", "gzipped"}) {
            assertTrue(help.get(field).contains("mirror_from")
                    && help.get(field).contains("wins"), field + ": " + help.get(field));
        }
        assertTrue(help.get("useBase").contains("make_base"), help.get("useBase"));
        assertTrue(help.get("makeBase").contains("use_base"), help.get("makeBase"));

        String source = ImportTermsAction.sourceParameter("", true).getHelp();
        assertTrue(source.contains("mirror_from") && source.contains("wins")
                && source.contains("use_base") && source.contains("use_gzipped"), source);
        assertFalse(ImportTermsAction.sourceParameter("", false).getHelp().contains("mirror_from"),
                "ROBOT's form writes no mirror_from");
    }

    /**
     * A7 (1.156.0): use_base, use_gzipped and make_base together reach the branch of ODK
     * v1.6.1's template that reads the download from $(MIRROR_DIR), which nothing defines - the
     * download is saved in $(MIRRORDIR) - so the import cannot be built. The form refuses the
     * combination with that reason, and allows it where mirror_from wins.
     */
    @Test
    void useBaseGzippedWithMakeBaseIsRefusedWithOdksReason() {
        java.util.Map<String, String> values = new java.util.LinkedHashMap<String, String>();
        values.put("source", "http://purl.obolibrary.org/obo/iao.owl");
        values.put("terms", "IAO:0000030");
        values.put("kind", ImportTermsAction.kindLabel(
                de.fizkarlsruhe.ise.ontoboard.odk.ImportProducts.Kind.MODULE));
        values.put("baseIris", "");
        values.put("useBase", "true");
        values.put("gzipped", "true");
        values.put("makeBase", "true");

        java.util.List<String> problems = ImportTermsAction.crossFieldProblems(values);

        assertEquals(1, problems.size(), problems.toString());
        assertTrue(problems.get(0).contains("$(MIRROR_DIR)")
                && problems.get(0).contains("v1.6.1"), problems.get(0));

        values.put("makeBase", "false");
        assertTrue(ImportTermsAction.crossFieldProblems(values).isEmpty(),
                "use_base with use_gzipped alone is ODK's working branch");
        values.put("makeBase", "true");
        values.put("gzipped", "false");
        assertTrue(ImportTermsAction.crossFieldProblems(values).isEmpty(),
                "without use_gzipped the base is taken as it is");
        values.put("gzipped", "true");
        values.put("source", "https://example.org/other.owl");
        assertTrue(ImportTermsAction.crossFieldProblems(values).isEmpty(),
                "a source written as mirror_from wins, and the branch is never reached");
    }

    private static final String IMPORTED = "https://nfdi.example.org/ontology/nfdicore/imports/iao_import.owl";
    private static final String DECLARED = "https://nfdi.example.org/ontology/imports/iao_import.owl";
    private static final String CATALOG = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"no\"?>\n"
            + "<catalog prefer=\"public\" xmlns=\"urn:oasis:names:tc:entity:xmlns:xml:catalog\">\n"
            + "    <uri name=\"" + IMPORTED + "\" uri=\"imports/iao_import.owl\" />\n</catalog>\n";

    /**
     * nfdicore's modules call themselves by another IRI than the edit file imports them by (the
     * shape of Task 14c): importing a term into one was refused as "two imports resolving to one
     * file" (Phase 7, probe host, 2026-11-20). The file is that very module, imported under the
     * catalog's name: it is written in place and wired under that name - no second import.
     */
    @Test
    void aModuleImportedUnderAnotherNameIsTheSameModule() {
        java.util.Set<String> imports = java.util.Collections.singleton(IMPORTED);
        org.semanticweb.owlapi.model.IRI declared = org.semanticweb.owlapi.model.IRI.create(DECLARED);

        assertEquals(IMPORTED, ImportTermsAction.importedAs(CATALOG, "imports/iao_import.owl", imports));
        assertEquals(null, ImportTermsAction.clashAt(CATALOG, "imports/iao_import.owl", declared,
                declared, imports, "iao_import.owl"));
    }

    /** A file the catalog gives to an import the edit file does not have is another module's. */
    @Test
    void aFileAnotherImportClaimsIsStillRefused() {
        org.semanticweb.owlapi.model.IRI declared = org.semanticweb.owlapi.model.IRI.create(DECLARED);

        assertEquals(null, ImportTermsAction.importedAs(CATALOG, "imports/iao_import.owl",
                java.util.Collections.<String>emptySet()));
        assertTrue(ImportTermsAction.clashAt(CATALOG, "imports/iao_import.owl", declared, declared,
                java.util.Collections.<String>emptySet(), "iao_import.owl")
                .contains("two imports resolving to one file"));
        assertTrue(ImportTermsAction.clashAt(CATALOG, "imports/iao_import.owl",
                org.semanticweb.owlapi.model.IRI.create("https://example.org/other_import.owl"),
                declared, java.util.Collections.singleton(IMPORTED), "iao_import.owl")
                .contains("two imports resolving to one file"), "a module the file does not declare");
    }

    @Test
    void aModuleBesideTheOntologyGetsARelativePath() {
        String path = ImportTermsAction.relativePath(
                new File("/project/src/ontology"),
                new File("/project/src/ontology/imports/iao_import.owl"));

        assertEquals("imports/iao_import.owl", path);
    }

    /**
     * The catalog is read on Linux CI. A backslash in it resolves nowhere there, and nothing on
     * the machine that wrote it will ever say so.
     */
    @Test
    void thePathIsWrittenWithForwardSlashesWhateverThePlatform() {
        String path = ImportTermsAction.relativePath(
                new File("/project/src/ontology"),
                new File("/project/src/ontology/imports/iao_import.owl"));

        assertFalse(path.contains("\\"), path);
    }

    @Test
    void aModuleAboveTheOntologyStillGetsARelativePath() {
        String path = ImportTermsAction.relativePath(
                new File("/project/src/ontology"),
                new File("/project/imports/iao_import.owl"));

        assertEquals("../../imports/iao_import.owl", path);
        assertFalse(path.contains("\\"), path);
    }

    @Test
    void aModuleInTheSameDirectoryIsJustItsName() {
        assertEquals("iao_import.owl", ImportTermsAction.relativePath(
                new File("/project/src/ontology"),
                new File("/project/src/ontology/iao_import.owl")));
    }

    /**
     * Different drives on Windows have no relative path between them. An absolute one at least
     * works on this machine, which beats a path that resolves nowhere at all.
     */
    @Test
    void somewhereWithNoRelativePathFallsBackToAnAbsoluteOne() {
        String path = ImportTermsAction.relativePath(new File("C:\\project\\src\\ontology"),
                new File("D:\\elsewhere\\iao_import.owl"));

        assertTrue(path.contains("iao_import.owl"), path);
        assertFalse(path.contains("\\"), path);
    }

    /**
     * A pattern import records the pattern's own IRI, not the working copy the library made.
     *
     * <p>The copy is what the module is cut from, and its {@code file:} path is this machine's:
     * recorded, it went into two committed files and resolved on no other.
     */
    @Test
    void aPatternRecordsItsOwnIriRatherThanTheLocalCopy() throws Exception {
        org.semanticweb.owlapi.model.IRI own = org.semanticweb.owlapi.model.IRI.create(
                "http://www.ontologydesignpatterns.org/cp/owl/componency.owl");
        org.semanticweb.owlapi.model.IRI copy = org.semanticweb.owlapi.model.IRI.create(
                "file:/Users/someone/project/src/ontology/mirror/componency.owl");
        org.semanticweb.owlapi.model.OWLOntologyManager manager =
                org.semanticweb.owlapi.apibinding.OWLManager.createOWLOntologyManager();
        org.semanticweb.owlapi.model.OWLOntology pattern = manager.createOntology(own);

        assertEquals(own.toString(), ImportTermsAction.recordedSource(pattern, copy, "componency"));
        assertEquals(own.toString(), ImportTermsAction.recordedSource(pattern, copy, null),
                "a file of this machine records the ontology's own IRI");
        org.junit.jupiter.api.Assertions.assertNull(ImportTermsAction.recordedSource(
                manager.createOntology(), copy, "anonymous"),
                "a pattern with no IRI records none; its # Pattern: line says where it came from");
    }

    /**
     * F4: a file of this machine is an address on no other. Taken from one, the term list - a
     * committed file - records the ontology's own IRI, as the module's provenance does, and
     * none for an ontology without one: never the path.
     */
    @Test
    void aLocalFileWithoutAnIriRecordsNoSource() throws Exception {
        org.semanticweb.owlapi.model.OWLOntology anonymous =
                org.semanticweb.owlapi.apibinding.OWLManager.createOWLOntologyManager()
                        .createOntology();

        org.junit.jupiter.api.Assertions.assertNull(ImportTermsAction.recordedSource(anonymous,
                org.semanticweb.owlapi.model.IRI.create(
                        "file:/C:/Users/someone/Downloads/mini.owl"), null));
    }

    /** A source on the web is recorded as given: it is where the terms were taken from. */
    @Test
    void aSourceOnTheWebIsRecordedAsGiven() throws Exception {
        org.semanticweb.owlapi.model.OWLOntology mini =
                org.semanticweb.owlapi.apibinding.OWLManager.createOWLOntologyManager()
                        .createOntology(org.semanticweb.owlapi.model.IRI.create(
                                "https://example.org/mini.owl"));

        assertEquals("https://w3id.org/mini/1.0/mini.owl", ImportTermsAction.recordedSource(mini,
                org.semanticweb.owlapi.model.IRI.create("https://w3id.org/mini/1.0/mini.owl"),
                null));
    }

    private static final org.semanticweb.owlapi.model.IRI MODULE =
            org.semanticweb.owlapi.model.IRI.create(
                    "https://example.org/myont/imports/x_import.owl");

    /** A module holding one subclass axiom per name given, saved to {@code file}. */
    private static org.semanticweb.owlapi.model.OWLOntology moduleOf(File file, String... names)
            throws Exception {
        org.semanticweb.owlapi.model.OWLOntologyManager manager =
                org.semanticweb.owlapi.apibinding.OWLManager.createOWLOntologyManager();
        org.semanticweb.owlapi.model.OWLDataFactory factory = manager.getOWLDataFactory();
        org.semanticweb.owlapi.model.OWLOntology module = manager.createOntology(MODULE);
        for (String name : names) {
            manager.addAxiom(module, factory.getOWLSubClassOfAxiom(
                    factory.getOWLClass(org.semanticweb.owlapi.model.IRI.create(
                            "https://example.org/x#" + name)),
                    factory.getOWLClass(org.semanticweb.owlapi.model.IRI.create(
                            "https://example.org/x#Thing"))));
        }
        manager.saveOntology(module, org.semanticweb.owlapi.model.IRI.create(file.toURI()));
        return module;
    }

    /** What a file says, read by a manager of its own, as Protege reads it on reopening. */
    private static java.util.Set<org.semanticweb.owlapi.model.OWLAxiom> readBack(File file)
            throws Exception {
        return org.semanticweb.owlapi.apibinding.OWLManager.createOWLOntologyManager()
                .loadOntologyFromOntologyDocument(file).getAxioms();
    }

    /**
     * Importing again from a source already imported changes the module the manager has; it does
     * not swap it for another.
     *
     * <p>Protege's model manager keeps the ontologies in view in a list of its own, so an ontology
     * removed from the OWL API manager behind its back stays in that list - detached, its manager
     * gone - and every view asking it anything threw IllegalStateException until a restart. Found
     * by importing the same pattern twice in a rehearsal of the study.
     */
    @Test
    void importingAgainChangesTheModuleTheManagerHasInPlace(
            @org.junit.jupiter.api.io.TempDir File folder) throws Exception {
        File file = new File(folder, "x_import.owl");
        moduleOf(file, "A");
        org.semanticweb.owlapi.model.OWLOntologyManager protege =
                org.semanticweb.owlapi.apibinding.OWLManager.createOWLOntologyManager();
        org.semanticweb.owlapi.model.OWLOntology held =
                protege.loadOntologyFromOntologyDocument(file);

        moduleOf(file, "A", "B");
        org.semanticweb.owlapi.model.OWLOntology now = ImportTermsAction.intoManager(protege,
                MODULE, file, changes -> protege.applyChanges(changes));

        assertTrue(now == held, "the ontology everything else holds is the one that changed");
        assertTrue(held.getOWLOntologyManager() == protege, "and it is still the manager's");
        assertEquals(readBack(file), held.getAxioms(), "it says what the file says now");
        assertEquals(1, protege.getOntologies().size());
    }

    /** A module the manager does not have yet is loaded from the file just written. */
    @Test
    void aModuleNotOpenYetIsLoaded(@org.junit.jupiter.api.io.TempDir File folder)
            throws Exception {
        File file = new File(folder, "x_import.owl");
        moduleOf(file, "A");
        org.semanticweb.owlapi.model.OWLOntologyManager protege =
                org.semanticweb.owlapi.apibinding.OWLManager.createOWLOntologyManager();

        org.semanticweb.owlapi.model.OWLOntology now = ImportTermsAction.intoManager(protege,
                MODULE, file, changes -> {
                    throw new AssertionError("nothing to change in place");
                });

        assertTrue(protege.getOntologies().contains(now));
        assertEquals(readBack(file), now.getAxioms());
    }

    /** After ODK built a module: the terms asked for that it does not hold are named. */
    @Test
    void theTermsAModuleDoesNotHoldAreNamedInTheOrderAsked() throws Exception {
        org.semanticweb.owlapi.model.OWLOntologyManager manager =
                org.semanticweb.owlapi.apibinding.OWLManager.createOWLOntologyManager();
        org.semanticweb.owlapi.model.OWLOntology module = manager.createOntology(
                org.semanticweb.owlapi.model.IRI.create("http://example.org/module"));
        org.semanticweb.owlapi.model.OWLDataFactory factory = manager.getOWLDataFactory();
        manager.addAxiom(module, factory.getOWLDeclarationAxiom(factory.getOWLClass(
                org.semanticweb.owlapi.model.IRI.create("http://example.org/A"))));
        manager.addAxiom(module, factory.getOWLDeclarationAxiom(factory.getOWLObjectProperty(
                org.semanticweb.owlapi.model.IRI.create("http://example.org/p"))));

        assertEquals(java.util.Arrays.asList(
                org.semanticweb.owlapi.model.IRI.create("http://example.org/C"),
                org.semanticweb.owlapi.model.IRI.create("http://example.org/B")),
                ImportTermsAction.notIn(module, java.util.Arrays.asList(
                        org.semanticweb.owlapi.model.IRI.create("http://example.org/C"),
                        org.semanticweb.owlapi.model.IRI.create("http://example.org/A"),
                        org.semanticweb.owlapi.model.IRI.create("http://example.org/p"),
                        org.semanticweb.owlapi.model.IRI.create("http://example.org/B"))));
    }

    /**
     * In an ODK project the catalog is ODK's own, as its update writes it: one that serves
     * the module from its place already is not written again in OntoBoard's form.
     */
    @Test
    void aCatalogThatServesTheModuleFromItsPlaceIsKnown(
            @org.junit.jupiter.api.io.TempDir File folder) throws Exception {
        File catalog = new File(folder, "catalog-v001.xml");
        java.nio.file.Files.write(catalog.toPath(), ("<?xml version=\"1.0\" encoding=\"UTF-8\" "
                + "standalone=\"no\"?>\n"
                + "<catalog prefer=\"public\" "
                + "xmlns=\"urn:oasis:names:tc:entity:xmlns:xml:catalog\">\n"
                + "    <group id=\"Folder Repository, directory=, recursive=false, "
                + "Auto-Update=false, version=2\" prefer=\"public\" xml:base=\"\">\n"
                + "        <uri name=\"http://example.org/x/imports/a_import.owl\" "
                + "uri=\"imports/a_import.owl\"/>\n"
                + "    </group>\n</catalog>\n")
                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
        org.semanticweb.owlapi.model.IRI module = org.semanticweb.owlapi.model.IRI.create(
                "http://example.org/x/imports/a_import.owl");

        assertTrue(ImportTermsAction.serves(catalog, module, "imports/a_import.owl"));
        assertTrue(ImportTermsAction.serves(catalog, module, "imports\\a_import.owl"),
                "however the path is written");
        assertFalse(ImportTermsAction.serves(catalog, module, "elsewhere/a_import.owl"),
                "served from another place");
        assertFalse(ImportTermsAction.serves(catalog, org.semanticweb.owlapi.model.IRI.create(
                "http://example.org/x/imports/b_import.owl"), "imports/b_import.owl"));
        assertFalse(ImportTermsAction.serves(new File(folder, "none.xml"), module,
                "imports/a_import.owl"), "no catalog");
    }

    /** "604 axioms for 1 terms" was the first sentence a participant read after importing one. */
    @Test
    void oneTermIsOneTerm() {
        assertEquals("Wrote a module of 604 axioms for 1 term, and imported it.",
                ImportTermsAction.moduleSummary(604, 1));
        assertEquals("Wrote a module of 1 axiom for 2 terms, and imported it.",
                ImportTermsAction.moduleSummary(1, 2));
    }

    /**
     * The 1.154.0 review's M4: an import already declared keeps its kind (Task 18's ruling), so
     * a kind chosen for it is not taken - and the result says so, with where an import's kind is
     * changed; the form's help says it before. The same kind as declared needs no word.
     */
    @Test
    void anImportAlreadyDeclaredSaysTheKindChosenIsNotTaken() {
        de.fizkarlsruhe.ise.ontoboard.odk.ImportProducts.Product ro =
                de.fizkarlsruhe.ise.ontoboard.odk.ImportProducts.named(
                        de.fizkarlsruhe.ise.ontoboard.odk.ImportProducts.declaredIn(
                                "id: egg\nimport_group:\n  products:\n    - id: ro\n"), "ro");

        String note = ImportTermsAction.alreadyDeclared("ro", ro,
                de.fizkarlsruhe.ise.ontoboard.odk.ImportProducts.Kind.WHOLE);

        assertTrue(note.contains("not taken"), note);
        assertTrue(note.contains(
                de.fizkarlsruhe.ise.ontoboard.odk.ImportProducts.Kind.WHOLE.words()), note);
        assertTrue(note.contains("OntoBoard > Project > Project configuration..."), note);
        assertFalse(ImportTermsAction.alreadyDeclared("ro", ro,
                de.fizkarlsruhe.ise.ontoboard.odk.ImportProducts.Kind.MODULE)
                .contains("not taken"));
        assertTrue(ImportTermsAction.kindParameter(null).getHelp().contains("already declared"),
                ImportTermsAction.kindParameter(null).getHelp());
    }

    private static final String NS = "http://example.org/source#";

    /** Beta under Alpha, and Alpha and Gamma each under the other: equal, though nothing says so. */
    private static org.semanticweb.owlapi.model.OWLOntology cycleAboveBeta() throws Exception {
        org.semanticweb.owlapi.model.OWLOntologyManager manager =
                org.semanticweb.owlapi.apibinding.OWLManager.createOWLOntologyManager();
        org.semanticweb.owlapi.model.OWLDataFactory df = manager.getOWLDataFactory();
        org.semanticweb.owlapi.model.OWLOntology source =
                manager.createOntology(org.semanticweb.owlapi.model.IRI.create(
                        "http://example.org/source.owl"));
        java.util.Map<String, org.semanticweb.owlapi.model.OWLClass> classes =
                new java.util.LinkedHashMap<String, org.semanticweb.owlapi.model.OWLClass>();
        for (String name : new String[] {"Alpha", "Beta", "Gamma"}) {
            org.semanticweb.owlapi.model.OWLClass cls =
                    df.getOWLClass(org.semanticweb.owlapi.model.IRI.create(NS + name));
            classes.put(name, cls);
            manager.addAxiom(source, df.getOWLDeclarationAxiom(cls));
            manager.addAxiom(source, df.getOWLAnnotationAssertionAxiom(df.getRDFSLabel(),
                    cls.getIRI(), df.getOWLLiteral(name.toLowerCase(java.util.Locale.ROOT))));
        }
        manager.addAxiom(source, df.getOWLSubClassOfAxiom(classes.get("Beta"),
                classes.get("Alpha")));
        manager.addAxiom(source, df.getOWLSubClassOfAxiom(classes.get("Alpha"),
                classes.get("Gamma")));
        manager.addAxiom(source, df.getOWLSubClassOfAxiom(classes.get("Gamma"),
                classes.get("Alpha")));
        return source;
    }

    private static ImportTermsAction.ModuleAdvice adviceForBeta(boolean odk) throws Exception {
        org.semanticweb.owlapi.model.OWLOntology source = cycleAboveBeta();
        org.semanticweb.owlapi.model.IRI moduleIri = org.semanticweb.owlapi.model.IRI.create(
                "http://example.org/edit/imports/source_import.owl");
        java.util.List<org.semanticweb.owlapi.model.IRI> terms = java.util.Collections
                .singletonList(org.semanticweb.owlapi.model.IRI.create(NS + "Beta"));
        org.semanticweb.owlapi.model.OWLOntology module = de.fizkarlsruhe.ise.ontoboard.robot
                .TermExtract.run(source, terms,
                        de.fizkarlsruhe.ise.ontoboard.robot.TermExtract.Method.BOT, moduleIri)
                .getModule();
        org.semanticweb.owlapi.model.OWLOntology edit =
                org.semanticweb.owlapi.apibinding.OWLManager.createOWLOntologyManager()
                        .createOntology(org.semanticweb.owlapi.model.IRI.create(
                                "http://example.org/edit.owl"));
        return ImportTermsAction.equivalenceAdvice(edit, source, module, moduleIri, terms,
                de.fizkarlsruhe.ise.ontoboard.robot.TermExtract.Method.BOT,
                de.fizkarlsruhe.ise.ontoboard.robot.TermExtract.Options.defaults(), odk,
                new org.semanticweb.HermiT.ReasonerFactory(),
                de.fizkarlsruhe.ise.ontoboard.odk.ModuleCheck.DEFAULT_MILLIS);
    }

    /**
     * D10, E4 (1.156.0): the BOT module of Beta brings its ancestors, among which Alpha and Gamma
     * are each under the other, so HermiT finds them equal - which ODK's release refuses, nobody
     * having said so. The import names the equal classes and the first smaller method that adds no
     * such equality: STAR, whose module of a plain hierarchy is empty.
     */
    @Test
    void theSmallerMethodIsNamed() throws Exception {
        ImportTermsAction.ModuleAdvice advice = adviceForBeta(false);

        String warning = advice.warning();
        assertTrue(warning != null, "the module makes Alpha and Gamma equal; nothing was said");
        String lower = warning.toLowerCase(java.util.Locale.ROOT);
        assertTrue(lower.contains("alpha") && lower.contains("gamma"), warning);
        assertTrue(warning.contains(de.fizkarlsruhe.ise.ontoboard.robot.TermExtract.Method.STAR
                .getDisplayName()), warning);
        assertFalse(warning.contains(de.fizkarlsruhe.ise.ontoboard.robot.TermExtract.Method.TOP
                .getDisplayName()), "only the first method that adds none is named: " + warning);
        assertTrue(warning.contains("asserted-only"), "says why it matters: " + warning);
    }

    /**
     * UO's own shape (D10's real case, 2026-11-27: the BOT module of gram makes 35 pairs equal,
     * base pair and giga base pair among them, and neither STAR nor TOP avoids it). Each unit
     * is a class with one member, so locality keeps every axiom about it in STAR and TOP alike.
     * Outside an ODK project the last way out is ROBOT's subset, the plain form's counterpart of
     * ODK's minimal module.
     */
    @Test
    void outsideOdkSubsetIsTheLastWayOut() throws Exception {
        org.semanticweb.owlapi.model.OWLOntologyManager manager =
                org.semanticweb.owlapi.apibinding.OWLManager.createOWLOntologyManager();
        org.semanticweb.owlapi.model.OWLDataFactory df = manager.getOWLDataFactory();
        org.semanticweb.owlapi.model.OWLOntology source = manager.createOntology(
                org.semanticweb.owlapi.model.IRI.create("http://example.org/units.owl"));
        org.semanticweb.owlapi.model.OWLClass basePair =
                df.getOWLClass(org.semanticweb.owlapi.model.IRI.create(NS + "base_pair"));
        org.semanticweb.owlapi.model.OWLClass gigaBasePair =
                df.getOWLClass(org.semanticweb.owlapi.model.IRI.create(NS + "giga_base_pair"));
        manager.addAxiom(source, df.getOWLEquivalentClassesAxiom(basePair,
                df.getOWLObjectOneOf(df.getOWLNamedIndividual(basePair.getIRI()))));
        manager.addAxiom(source, df.getOWLEquivalentClassesAxiom(gigaBasePair,
                df.getOWLObjectOneOf(df.getOWLNamedIndividual(gigaBasePair.getIRI()))));
        manager.addAxiom(source, df.getOWLSubClassOfAxiom(gigaBasePair, basePair));
        org.semanticweb.owlapi.model.IRI moduleIri = org.semanticweb.owlapi.model.IRI.create(
                "http://example.org/edit/imports/units_import.owl");
        java.util.List<org.semanticweb.owlapi.model.IRI> terms =
                java.util.Collections.singletonList(gigaBasePair.getIRI());
        org.semanticweb.owlapi.model.OWLOntology module = de.fizkarlsruhe.ise.ontoboard.robot
                .TermExtract.run(source, terms,
                        de.fizkarlsruhe.ise.ontoboard.robot.TermExtract.Method.BOT, moduleIri)
                .getModule();
        org.semanticweb.owlapi.model.OWLOntology edit =
                org.semanticweb.owlapi.apibinding.OWLManager.createOWLOntologyManager()
                        .createOntology(org.semanticweb.owlapi.model.IRI.create(
                                "http://example.org/edit.owl"));

        String warning = ImportTermsAction.equivalenceAdvice(edit, source, module, moduleIri,
                terms, de.fizkarlsruhe.ise.ontoboard.robot.TermExtract.Method.BOT,
                de.fizkarlsruhe.ise.ontoboard.robot.TermExtract.Options.defaults(), false,
                new org.semanticweb.HermiT.ReasonerFactory(),
                de.fizkarlsruhe.ise.ontoboard.odk.ModuleCheck.DEFAULT_MILLIS).warning();

        assertTrue(warning != null, "the module makes base pair and giga base pair equal");
        assertTrue(warning.contains(de.fizkarlsruhe.ise.ontoboard.robot.TermExtract.Method.SUBSET
                .getDisplayName()), warning);
    }

    /** In an ODK project the order is ODK's: its minimal module first, then STAR, then TOP. */
    @Test
    void inAnOdkProjectTheMinimalModuleComesFirst() throws Exception {
        ImportTermsAction.ModuleAdvice advice = adviceForBeta(true);

        String warning = advice.warning();
        assertTrue(warning != null, "the module makes Alpha and Gamma equal; nothing was said");
        assertTrue(warning.contains(ImportTermsAction.kindLabel(
                de.fizkarlsruhe.ise.ontoboard.odk.ImportProducts.Kind.WITH_RELATIONS)), warning);
        assertFalse(warning.contains(ImportTermsAction.kindLabel(
                de.fizkarlsruhe.ise.ontoboard.odk.ImportProducts.Kind.SLME_STAR)), warning);
    }

    /**
     * S7 (1.160.0): an annotation kept for every import changes the group's list, which ODK's
     * Makefile carries; an import refreshed before the Makefile follows is built by the old one.
     * So when the list changed, every import's refresh waits for a Makefile in line - the import
     * declared before as well as the one declared now.
     */
    @Test
    void refreshWaitsForAMakefileInLineWhenTheListChanged() {
        assertFalse(ImportTermsAction.refreshMayRun(false, true, false),
                "an import declared before waits when the list changed");
        assertFalse(ImportTermsAction.refreshMayRun(true, true, false));
        assertTrue(ImportTermsAction.refreshMayRun(false, true, true));
        assertTrue(ImportTermsAction.refreshMayRun(true, true, true));
        // Today's rule where the list did not change: the import declared now waits for its
        // Makefile, one declared before finds its own as it was.
        assertTrue(ImportTermsAction.refreshMayRun(false, false, false));
        assertFalse(ImportTermsAction.refreshMayRun(true, false, false));
        assertTrue(ImportTermsAction.refreshMayRun(true, false, true));
    }

    /**
     * S7: the note on the kept annotations is written once the files were brought in line, or
     * could not be: it said "from their next refresh" while the refresh ran with the old
     * Makefile.
     */
    @Test
    void theKeptNoteSaysWhenTheRefreshWaits() {
        java.util.List<String> added = java.util.Arrays.asList("IAO:0000115", "rdfs:comment");

        String inLine = ImportTermsAction.keptNote(added, "p-odk.yaml", true);
        assertEquals("Kept for every import: IAO:0000115, rdfs:comment - added to p-odk.yaml's "
                + "import_group.annotation_properties, the one list ODK keeps annotations by for "
                + "all imports. The other imports keep them from their next refresh "
                + "(OntoBoard > Reuse > Refresh imports...).", inLine);

        String waiting = ImportTermsAction.keptNote(added, "p-odk.yaml", false);
        assertTrue(waiting.startsWith("Kept for every import: IAO:0000115, rdfs:comment - added "
                + "to p-odk.yaml's import_group.annotation_properties"), waiting);
        assertTrue(waiting.contains("ODK's Makefile does not have them yet, so no import was "
                + "refreshed with them now"), waiting);
        assertTrue(waiting.contains("OntoBoard > Project > Update project files..."), waiting);
        assertFalse(waiting.contains("The other imports keep them from their next refresh"),
                waiting);
    }
}

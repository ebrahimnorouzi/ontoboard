package de.fizkarlsruhe.ise.ontoboard.odk;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLOntology;

/**
 * H3 (1.157.0): "I added object but the annotations are not there." ODK strips every annotation
 * property its list does not name, and BFO 2020 writes its definitions as skos:definition. The
 * import offers to keep what the chosen terms carry - in ODK's one list for all imports, the
 * group's: ODK v1.6.1 reads an import's own list only for a special product (ODK fact 1).
 */
class ImportAnnotationsTest {

    private static final String OBO = "http://purl.obolibrary.org/obo/";
    private static final String SKOS = "http://www.w3.org/2004/02/skos/core#";
    private static final IRI OBJECT = IRI.create(OBO + "BFO_0000030");
    private static final IRI MATERIAL_ENTITY = IRI.create(OBO + "BFO_0000040");
    private static final IRI PROCESS = IRI.create(OBO + "BFO_0000015");
    private static final File SEED = new File("src/test/resources/odk/v1.6.1/seed/"
            + "evidence-eggboil/src/ontology/eggboil-odk.yaml");
    private static final File CORPUS = new File("src/test/resources/odk/v1.6.1/corpus");

    private static OWLOntology nfdicore;

    @BeforeAll
    static void load() throws Exception {
        nfdicore = OWLManager.createOWLOntologyManager().loadOntologyFromOntologyDocument(
                new File("../benchmarks/assistant/ontologies/nfdicore.owl"));
    }

    /** BFO 2020's terms carry skos:definition, skos:example and dc's identifier. */
    @Test
    void bfosTermsCarrySkosDefinitions() {
        Map<IRI, Integer> carried = ImportAnnotations.carriedBy(nfdicore,
                Arrays.asList(OBJECT, MATERIAL_ENTITY, PROCESS));

        assertEquals(Integer.valueOf(3), carried.get(IRI.create(SKOS + "definition")));
        assertTrue(carried.containsKey(IRI.create(SKOS + "example")), carried.toString());
        assertTrue(carried.containsKey(IRI.create("http://purl.org/dc/elements/1.1/identifier")),
                carried.toString());
        assertEquals(Integer.valueOf(3), carried.get(IRI.create(
                "http://www.w3.org/2000/01/rdf-schema#label")));
    }

    /** What ODK keeps already - rdfs:label, IAO:0000115 - is not offered. */
    @Test
    void whatOdkKeepsIsNotOffered() throws Exception {
        Map<IRI, Integer> offered = ImportAnnotations.offered(read(SEED), nfdicore,
                Arrays.asList(OBJECT, MATERIAL_ENTITY, PROCESS));

        assertFalse(offered.containsKey(IRI.create("http://www.w3.org/2000/01/rdf-schema#label")));
        assertFalse(offered.containsKey(IRI.create(OBO + "IAO_0000115")));
        assertEquals(Integer.valueOf(3), offered.get(IRI.create(SKOS + "definition")));
    }

    /** A project that strips nothing keeps every annotation: nothing to offer. */
    @Test
    void nothingIsOfferedWhenTheProjectStripsNothing() throws Exception {
        String keepsAll = read(SEED).replace("import_group:\n",
                "import_group:\n  strip_annotation_properties: false\n");
        assertFalse(ImportAnnotations.strips(keepsAll));
        assertTrue(ImportAnnotations.offered(keepsAll, nfdicore,
                Arrays.asList(OBJECT, MATERIAL_ENTITY)).isEmpty());
        assertTrue(ImportAnnotations.strips(read(SEED)), "ODK's default strips");
    }

    /**
     * Of what a module left out, what ODK keeps from its next refresh (Phase 1's hand check):
     * what the group's list names, by what it means - a full IRI counts as its CURIE - ODK's
     * defaults where there is no list, and everything where the project strips nothing.
     */
    @Test
    void whatTheListNamesIsKeptFromTheNextRefresh() throws Exception {
        IRI definition = IRI.create(SKOS + "definition");
        IRI prefLabel = IRI.create(SKOS + "prefLabel");
        IRI iao = IRI.create(OBO + "IAO_0000115");
        List<IRI> leftOut = Arrays.asList(definition, prefLabel, iao);
        String listed = read(SEED).replace("import_group:\n", "import_group:\n"
                + "  annotation_properties: [\"rdfs:label\", \"" + SKOS + "definition\"]\n");

        assertEquals(Collections.singleton(definition),
                ImportAnnotations.onTheList(listed, leftOut));
        assertEquals(Collections.singleton(iao), ImportAnnotations.onTheList(read(SEED), leftOut),
                "ODK's defaults, where the project gives no list");
        assertEquals(new java.util.HashSet<IRI>(leftOut), ImportAnnotations.onTheList(
                read(SEED).replace("import_group:\n",
                        "import_group:\n  strip_annotation_properties: false\n"), leftOut));
    }

    /**
     * OntoBoard's own seed has no list, so ODK's defaults stand: written in full with the new one,
     * or the defaults would be lost the moment one property is added.
     */
    @Test
    void aConfigWithoutTheListKeepsOdksDefaultsAndAddsTheNew() throws Exception {
        String before = read(SEED);
        assertEquals(Arrays.asList("rdfs:label", "IAO:0000115", "OMO:0002000"),
                ImportAnnotations.keptBy(before));

        String after = ImportAnnotations.withKept(before,
                Collections.singletonList("skos:definition"));

        assertEquals(Arrays.asList("rdfs:label", "IAO:0000115", "OMO:0002000", "skos:definition"),
                ImportAnnotations.keptBy(after));
        assertEquals(Collections.singletonList("  annotation_properties: [\"rdfs:label\", "
                + "\"IAO:0000115\", \"OMO:0002000\", \"skos:definition\"]"), added(before, after));
    }

    /** A block list gains an item at its own indent, whichever of ODK's two indents it uses. */
    @Test
    void aBlockListGainsItemsWithItsOwnIndent() throws Exception {
        String dron = read(new File(CORPUS, "configs/configs__dron-odk.yaml"));
        String after = ImportAnnotations.withKept(dron, Collections.singletonList(
                "skos:definition"));
        assertEquals(Collections.singletonList("    - skos:definition"), added(dron, after));
        assertTrue(ImportAnnotations.keptBy(after).contains("skos:definition"));

        String atism = read(new File(CORPUS, "model/configs__atism-odk.yaml"));
        String flush = ImportAnnotations.withKept(atism, Collections.singletonList(
                "skos:definition"));
        assertEquals(Collections.singletonList("  - skos:definition"), added(atism, flush));
    }

    /** A flow list stays one, written again with the new item at its end. */
    @Test
    void aFlowListStaysAFlowList() throws Exception {
        // Quoted: in a flow list, YAML takes a colon for a key, so CURIEs are always quoted there.
        String flow = read(SEED).replace("import_group:\n",
                "import_group:\n  annotation_properties: [\"rdfs:label\", \"IAO:0000115\"]\n");
        String after = ImportAnnotations.withKept(flow, Arrays.asList("skos:definition",
                "rdfs:label"));

        assertEquals(Arrays.asList("rdfs:label", "IAO:0000115", "skos:definition"),
                ImportAnnotations.keptBy(after), "a property kept already is not added twice");
        assertTrue(after.contains("  annotation_properties: [\"rdfs:label\", \"IAO:0000115\", "
                + "\"skos:definition\"]\n"), after);
    }

    /**
     * S6 (1.160.0): a key with nothing after it was refused as "not a list", while keptBy read it
     * as an empty one. ODK v1.6.1's loader refuses it as well (it wants a list there), so the key
     * takes a flow list - ODK's defaults first, as for a missing key, so that labels and
     * definitions are not stripped from every import - and ODK reads the configuration again.
     */
    @Test
    void anEmptyKeyTakesTheItems() throws Exception {
        String before = read(SEED).replace("import_group:\n",
                "import_group:\n  annotation_properties:\n");

        String after = ImportAnnotations.withKept(before,
                Collections.singletonList("skos:definition"));

        List<String> written = Arrays.asList("rdfs:label", "IAO:0000115", "OMO:0002000",
                "skos:definition");
        assertEquals(written, ImportAnnotations.keptBy(after));
        assertEquals(Collections.singletonList("  annotation_properties: [\"rdfs:label\", "
                + "\"IAO:0000115\", \"OMO:0002000\", \"skos:definition\"]"), added(before, after));
    }

    /** S6: the key's line keeps a comment written after it. */
    @Test
    void anEmptyKeyKeepsItsComment() throws Exception {
        String before = read(SEED).replace("import_group:\n",
                "import_group:\n  annotation_properties:  # to fill in\n");

        String after = ImportAnnotations.withKept(before,
                Collections.singletonList("skos:definition"));

        assertTrue(after.contains("\n  annotation_properties: [\"rdfs:label\", \"IAO:0000115\", "
                + "\"OMO:0002000\", \"skos:definition\"]  # to fill in\n"), after);
        assertEquals(Arrays.asList("rdfs:label", "IAO:0000115", "OMO:0002000", "skos:definition"),
                ImportAnnotations.keptBy(after));
    }

    /** As ROBOT reads them: skos is a prefix it knows; dc elements is not (its dc is dcterms). */
    @Test
    void skosIsACurieAndDcElementsAFullIri() {
        assertEquals("skos:definition", ImportAnnotations.written(IRI.create(SKOS + "definition")));
        assertEquals("rdfs:comment", ImportAnnotations.written(IRI.create(
                "http://www.w3.org/2000/01/rdf-schema#comment")));
        assertEquals("IAO:0000116", ImportAnnotations.written(IRI.create(OBO + "IAO_0000116")));
        assertEquals("oboInOwl:hasExactSynonym", ImportAnnotations.written(IRI.create(
                "http://www.geneontology.org/formats/oboInOwl#hasExactSynonym")));
        assertEquals("http://purl.org/dc/elements/1.1/identifier", ImportAnnotations.written(
                IRI.create("http://purl.org/dc/elements/1.1/identifier")));
        assertEquals("http://purl.org/dc/terms/source", ImportAnnotations.written(
                IRI.create("http://purl.org/dc/terms/source")));
    }

    /** ODK fact 1: a product's own list counts only when it has a Makefile rule of its own. */
    @Test
    void onlyASpecialProductsOwnListCounts() throws Exception {
        String seed = read(SEED);
        assertFalse(ImportAnnotations.ownListCounts(seed, "iao"),
                "slme BOT, as the group: ODK's pattern rule, the group's list alone");
        assertTrue(ImportAnnotations.ownListCounts(seed.replace(
                "      module_type_slme: BOT\n", "      module_type_slme: BOT\n"
                        + "      is_large: true\n"), "iao"));
        assertTrue(ImportAnnotations.ownListCounts(seed.replace("      module_type: slme\n",
                "      module_type: filter\n"), "iao"));
        assertTrue(ImportAnnotations.ownListCounts(seed.replace("      module_type_slme: BOT\n",
                "      module_type_slme: STAR\n"), "iao"));
        assertFalse(ImportAnnotations.ownListCounts(seed, "no-such-import"));
    }

    /** Nothing else in the file moves: only the list's line or lines differ. */
    @Test
    void theRestOfTheConfigurationIsUntouched() throws Exception {
        for (File config : new File[] {SEED, new File(CORPUS, "configs/configs__dron-odk.yaml"),
            new File(CORPUS, "model/configs__atism-odk.yaml")}) {
            String before = read(config);
            String after = ImportAnnotations.withKept(before, Arrays.asList("skos:definition",
                    "skos:example"));
            List<String> was = lines(before);
            List<String> now = lines(after);
            List<String> kept = new ArrayList<String>(now);
            kept.removeAll(added(before, after));
            assertEquals(was.size(), kept.size() + removedCount(before, after), config.getName());
            for (String line : was) {
                assertTrue(now.contains(line) || line.contains("annotation_properties"),
                        config.getName() + " lost: " + line);
            }
        }
    }

    /** N13: a module holding object with its label alone left out what BFO says of it. */
    @Test
    void whatTheModuleLacksIsLeftOut() throws Exception {
        OWLOntology module = moduleWith(OBJECT, "object", null);

        Map<IRI, Integer> leftOut = ImportAnnotations.leftOut(nfdicore, module,
                Collections.singletonList(OBJECT));

        assertEquals(Integer.valueOf(1), leftOut.get(IRI.create(SKOS + "definition")));
        assertEquals(Integer.valueOf(1), leftOut.get(IRI.create(SKOS + "example")));
        assertFalse(leftOut.containsKey(IRI.create("http://www.w3.org/2000/01/rdf-schema#label")),
                "the module has the label");
    }

    /** What the module kept is not said to be left out. */
    @Test
    void nothingLeftOutWhenTheModuleHasIt() throws Exception {
        OWLOntology module = moduleWith(OBJECT, "object", "An object is a material entity.");

        Map<IRI, Integer> leftOut = ImportAnnotations.leftOut(nfdicore, module,
                Collections.singletonList(OBJECT));

        assertFalse(leftOut.containsKey(IRI.create(SKOS + "definition")), leftOut.toString());
    }

    /** ODK keeps a source's download as src/ontology/mirror/<id>.owl after a refresh. */
    @Test
    void theMirrorIsFoundWhereOdkKeepsIt() throws Exception {
        File project = Files.createTempDirectory("ob-mirror").toFile();
        File mirror = new File(project, "src/ontology/mirror/bfo.owl");
        assertTrue(mirror.getParentFile().mkdirs());
        Files.write(mirror.toPath(), "<rdf:RDF/>".getBytes(StandardCharsets.UTF_8));

        assertEquals(mirror.getCanonicalFile(),
                ImportAnnotations.mirrorOf(project, "bfo").getCanonicalFile());
        assertEquals(null, ImportAnnotations.mirrorOf(project, "ro"));
    }

    // ------------------------------------------------------------------------------------- helpers

    /** A module of one term: its label, and a skos:definition when one is given. */
    private static OWLOntology moduleWith(IRI term, String label, String definition)
            throws Exception {
        org.semanticweb.owlapi.model.OWLOntologyManager manager =
                OWLManager.createOWLOntologyManager();
        org.semanticweb.owlapi.model.OWLDataFactory df = manager.getOWLDataFactory();
        OWLOntology module = manager.createOntology(IRI.create("http://example.org/bfo_import"));
        manager.addAxiom(module, df.getOWLDeclarationAxiom(df.getOWLClass(term)));
        manager.addAxiom(module, df.getOWLAnnotationAssertionAxiom(df.getRDFSLabel(), term,
                df.getOWLLiteral(label, "en")));
        if (definition != null) {
            manager.addAxiom(module, df.getOWLAnnotationAssertionAxiom(
                    df.getOWLAnnotationProperty(IRI.create(SKOS + "definition")), term,
                    df.getOWLLiteral(definition, "en")));
        }
        return module;
    }

    private static String read(File file) throws Exception {
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8)
                .replace("\r\n", "\n");
    }

    private static List<String> lines(String text) {
        return Arrays.asList(text.split("\n", -1));
    }

    /** The lines of {@code after} that {@code before} does not have, in order. */
    private static List<String> added(String before, String after) {
        List<String> left = new ArrayList<String>(lines(before));
        List<String> extra = new ArrayList<String>();
        for (String line : lines(after)) {
            if (!left.remove(line)) {
                extra.add(line);
            }
        }
        return extra;
    }

    private static int removedCount(String before, String after) {
        List<String> left = new ArrayList<String>(lines(after));
        int removed = 0;
        for (String line : lines(before)) {
            if (!left.remove(line)) {
                removed++;
            }
        }
        return removed;
    }
}

package de.fizkarlsruhe.ise.ontoboard.odk;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.robot.OntologySource;
import de.fizkarlsruhe.ise.ontoboard.robot.TermExtract;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.AddImport;
import org.semanticweb.owlapi.model.AddOntologyAnnotation;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyManager;
import org.semanticweb.owlapi.util.SimpleIRIMapper;

/**
 * F6 (1.157.0): "import graph, should have more features that just showing the graph of imports,
 * maybe some statistics of what was imported, how (method of import), what is the overlap of the
 * imports". One model of the numbers, under the graph and its table.
 *
 * <p>The fixture is the pizzeria's shape after T5: bfo, declared and built by ODK's default; a
 * library pattern's module that brings some of the same BFO classes, one of them worded
 * differently; and ro, declared as ODK's filter.
 */
class ImportsOverviewTest {

    private static final String UPPER = "http://example.org/upper#";
    private static final String CONFIG = "id: pizzeria\n"
            + "import_group:\n"
            + "  products:\n"
            + "    - id: bfo\n"
            + "      mirror_from: http://example.org/upper\n"
            + "    - id: ro\n"
            + "      module_type: filter\n";

    @TempDir
    File root;

    private OWLOntology edit;

    @BeforeEach
    void project() throws Exception {
        File imports = new File(root, "src/ontology/imports");
        assertTrue(imports.mkdirs());
        OWLOntologyManager protege = OWLManager.createOWLOntologyManager();
        OWLDataFactory df = protege.getOWLDataFactory();
        edit = protege.createOntology(IRI.create("http://example.org/pizzeria"));

        // bfo: object, with what it needs; its header records the source's version, as ODK's
        // normalize --add-source does.
        module(protege, imports, "bfo", upper("material entity"), "object",
                "# Source: http://example.org/upper\n", "http://example.org/upper/2024-01-01/upper.owl");
        // bfo_sdi: a pattern's module, cut for material entity from a copy that words it
        // "material thing": continuant, entity and material entity are bfo's too.
        module(protege, imports, "bfo_sdi", upper("material thing"), "material_entity",
                "# Pattern: bfo-specific-dependence-and-inherence\n", null);
        // ro: process alone, declared as ODK's filter.
        module(protege, imports, "ro", upper("material entity"), "process",
                "# Source: http://example.org/ro\n", null);
        Files.write(new File(root, "src/ontology/pizzeria-odk.yaml").toPath(),
                CONFIG.getBytes(StandardCharsets.UTF_8));
        protege.addAxiom(edit, df.getOWLDeclarationAxiom(df.getOWLClass(
                IRI.create("http://example.org/pizzeria#Pizza"))));
    }

    /** ODK's module type and method; a pattern's module; ODK's filter. */
    @Test
    void eachModuleSaysItsMethod() {
        ImportsOverview overview = overview();

        assertEquals("BOT", row(overview, "bfo").method());
        assertEquals("pattern library", row(overview, "bfo_sdi").method());
        assertEquals("filter", row(overview, "ro").method());
    }

    /** Chosen and brought along, as Imported terms counts them; axioms as the module has them. */
    @Test
    void termsAreCountedAsImportedTermsCountsThem() {
        List<ImportedTerms.Source> sources = ImportedTerms.of(edit, root,
                new File(root, "src/ontology"));
        ImportsOverview overview = ImportsOverview.of(sources, ImportProducts.declaredIn(CONFIG),
                CONFIG);

        for (ImportedTerms.Source source : sources) {
            ImportsOverview.Row row = row(overview, source.getName());
            assertEquals(source.countChosen(), row.chosen(), source.getName());
            assertEquals(source.getTerms().size() - source.countChosen(), row.broughtAlong(),
                    source.getName());
            assertEquals(source.getOntology().getAxiomCount(), row.axioms(), source.getName());
        }
        assertEquals(1, row(overview, "bfo").chosen());
        assertTrue(row(overview, "bfo").broughtAlong() >= 3, "continuant, material entity...");
    }

    /**
     * bfo and bfo_sdi bring three of the same classes, one of them worded differently; ro's BOT
     * module brings entity, process's parent, so it shares that one with each.
     */
    @Test
    void sharedTermsAreAnOverlapWithTheirCount() {
        ImportsOverview overview = overview();

        assertEquals(3, overview.overlaps().size(), overview.overlaps().toString());
        ImportsOverview.Overlap overlap = overview.overlaps().get(0);
        assertEquals("bfo", overlap.a());
        assertEquals("bfo_sdi", overlap.b());
        assertEquals(3, overlap.shared(), "entity, continuant, material entity");
        assertEquals(1, overlap.wordedDifferently(), "material entity / material thing");
        assertEquals("bfo - ro: 1", overview.overlaps().get(1).toString());
        assertEquals(0, overview.overlaps().get(1).wordedDifferently());
        assertEquals("bfo_sdi - ro: 1", overview.overlaps().get(2).toString());
        assertEquals(Integer.valueOf(3), row(overview, "bfo").sharedWith().get("bfo_sdi"));
        assertEquals(Integer.valueOf(3), row(overview, "bfo_sdi").sharedWith().get("bfo"));
        assertEquals(Integer.valueOf(1), row(overview, "ro").sharedWith().get("bfo"));
        assertEquals(Integer.valueOf(1), row(overview, "ro").sharedWith().get("bfo_sdi"));
    }

    /** The source's version, as the module records it; or said not to be. */
    @Test
    void theSourcesVersionIsRead() {
        ImportsOverview overview = overview();

        assertEquals("http://example.org/upper/2024-01-01/upper.owl",
                row(overview, "bfo").version());
        assertEquals("not recorded", row(overview, "ro").version());
        assertEquals("http://example.org/upper", row(overview, "bfo").source());
    }

    /** The table as text: the column names, then a line for each module, tab-separated. */
    @Test
    void asTextIsTabSeparatedWithAHeader() {
        String[] lines = overview().asText().split("\n");

        assertEquals("Module\tMethod\tChosen\tBrought along\tAxioms\tShared with\t"
                + "Worded differently\tSource\tRepository\tVersion", lines[0]);
        assertEquals(4, lines.length, "the header and three modules");
        assertTrue(lines[1].startsWith("bfo\tBOT\t1\t"), lines[1]);
        assertTrue(lines[1].contains("\tbfo_sdi 3; ro 1\t1\thttp://example.org/upper\t"),
                lines[1]);
    }

    /**
     * N1.3 (1.158.0): the project's own component - a file under src/ontology/components/ - that
     * uses what the modules bring is no overlap between imports. PMDco's 206 pairs were mostly its
     * components using its modules' terms. The component's row says what it is and shares
     * nothing; the overlaps and the modules' Shared with are between the imports from elsewhere;
     * and the module's term list still names the component.
     */
    @Test
    void overlapsAreBetweenImportsFromElsewhere() throws Exception {
        OWLDataFactory df = edit.getOWLOntologyManager().getOWLDataFactory();
        component("qualities",
                df.getOWLSubClassOfAxiom(df.getOWLClass(IRI.create(PIZZERIA + "Crust")),
                        df.getOWLClass(IRI.create(UPPER + "object"))),
                df.getOWLSubClassOfAxiom(df.getOWLClass(IRI.create(PIZZERIA + "Baking")),
                        df.getOWLClass(IRI.create(UPPER + "process"))),
                df.getOWLDeclarationAxiom(df.getOWLClass(IRI.create(UPPER + "entity"))));

        ImportsOverview overview = overview();

        assertEquals("[bfo - bfo_sdi: 3, bfo - ro: 1, bfo_sdi - ro: 1]",
                overview.overlaps().toString());
        ImportsOverview.Row qualities = row(overview, "qualities.owl");
        assertTrue(qualities.isOwnComponent());
        assertEquals("component", qualities.method());
        assertTrue(qualities.sharedWith().isEmpty(), qualities.sharedWith().toString());
        assertEquals(0, qualities.wordedDifferently());
        assertFalse(row(overview, "bfo").isOwnComponent());
        assertEquals("{bfo_sdi=3, ro=1}", row(overview, "bfo").sharedWith().toString());
        assertEquals("{bfo=1, bfo_sdi=1}", row(overview, "ro").sharedWith().toString());
        assertTrue(line(row(overview, "bfo"), "object").alsoIn().contains("qualities.owl"),
                "what a component uses is still named in the module's terms");
    }

    /**
     * Two imports word a shared term differently where their own two copies disagree - not where
     * some third copy does. The component calls entity "thing": that colours no pair of imports,
     * whose copies all say "entity". Only bfo and bfo_sdi disagree, on material entity.
     */
    @Test
    void anOverlapIsWordedDifferentlyOnlyWhereItsTwoImportsDisagree() throws Exception {
        OWLDataFactory df = edit.getOWLOntologyManager().getOWLDataFactory();
        component("qualities",
                df.getOWLDeclarationAxiom(df.getOWLClass(IRI.create(UPPER + "entity"))),
                df.getOWLAnnotationAssertionAxiom(df.getRDFSLabel(), IRI.create(UPPER + "entity"),
                        df.getOWLLiteral("thing")));

        ImportsOverview overview = overview();

        assertEquals(1, overview.overlaps().get(0).wordedDifferently(),
                "bfo - bfo_sdi: material entity / material thing, and no more");
        assertEquals(0, overview.overlaps().get(1).wordedDifferently(), "bfo - ro");
        assertEquals(0, overview.overlaps().get(2).wordedDifferently(), "bfo_sdi - ro");
        assertEquals(1, row(overview, "bfo").wordedDifferently());
        assertEquals(0, row(overview, "ro").wordedDifferently());
    }

    // ------------------------------------------------------------------------------------- helpers

    private static final String PIZZERIA = "http://example.org/pizzeria#";

    /** The project's own component: a file under src/ontology/components/, imported whole. */
    private void component(String name, OWLAxiom... axioms) throws Exception {
        File components = new File(root, "src/ontology/components");
        assertTrue(components.isDirectory() || components.mkdirs());
        IRI iri = IRI.create("http://example.org/pizzeria/components/" + name + ".owl");
        File file = new File(components, name + ".owl");
        OWLOntologyManager own = OWLManager.createOWLOntologyManager();
        OWLOntology component = own.createOntology(iri);
        own.addAxioms(component, new HashSet<OWLAxiom>(Arrays.asList(axioms)));
        own.saveOntology(component, IRI.create(file.toURI()));
        OWLOntologyManager protege = edit.getOWLOntologyManager();
        protege.getIRIMappers().add(new SimpleIRIMapper(iri, IRI.create(file)));
        protege.applyChange(new AddImport(edit, protege.getOWLDataFactory()
                .getOWLImportsDeclaration(iri)));
        OntologySource.load(protege, iri);
    }

    private static ImportsOverview.TermLine line(ImportsOverview.Row row, String label) {
        for (ImportsOverview.TermLine line : row.terms()) {
            if (line.label().equals(label)) {
                return line;
            }
        }
        throw new AssertionError("no " + label + " in " + row.name());
    }

    private ImportsOverview overview() {
        return ImportsOverview.of(ImportedTerms.of(edit, root, new File(root, "src/ontology")),
                ImportProducts.declaredIn(CONFIG), CONFIG);
    }

    private static ImportsOverview.Row row(ImportsOverview overview, String name) {
        for (ImportsOverview.Row row : overview.rows()) {
            if (row.name().equals(name)) {
                return row;
            }
        }
        throw new AssertionError("no " + name + " in " + overview.rows());
    }

    /** entity > continuant > material entity > object, and process; one label given. */
    private static OWLOntology upper(String materialEntity) throws Exception {
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLDataFactory df = manager.getOWLDataFactory();
        OWLOntology upper = manager.createOntology(IRI.create("http://example.org/upper"));
        String[][] tree = {{"continuant", "entity"}, {"material_entity", "continuant"},
            {"object", "material_entity"}, {"process", "entity"}};
        for (String[] pair : tree) {
            manager.addAxiom(upper, df.getOWLSubClassOfAxiom(
                    df.getOWLClass(IRI.create(UPPER + pair[0])),
                    df.getOWLClass(IRI.create(UPPER + pair[1]))));
        }
        for (String name : new String[] {"entity", "continuant", "material_entity", "object",
            "process"}) {
            String label = name.equals("material_entity") ? materialEntity
                    : name.replace('_', ' ');
            manager.addAxiom(upper, df.getOWLAnnotationAssertionAxiom(df.getRDFSLabel(),
                    IRI.create(UPPER + name), df.getOWLLiteral(label)));
        }
        return upper;
    }

    /** A module of {@code term}, its list with {@code header}, imported by the edit file. */
    private void module(OWLOntologyManager protege, File imports, String name,
            OWLOntology source, String term, String header, String version) throws Exception {
        IRI moduleIri = IRI.create("http://example.org/pizzeria/imports/" + name + "_import.owl");
        File moduleFile = new File(imports, name + "_import.owl");
        Files.write(new File(imports, name + "_terms.txt").toPath(), ("# Terms extracted into "
                + name + "_import.owl\n" + header + UPPER + term + "\n")
                .getBytes(StandardCharsets.UTF_8));
        TermExtract.Result cut = TermExtract.run(source,
                Collections.singletonList(IRI.create(UPPER + term)), TermExtract.Method.BOT,
                moduleIri);
        OWLOntology module = cut.getModule();
        if (version != null) {
            module.getOWLOntologyManager().applyChange(new AddOntologyAnnotation(module,
                    module.getOWLOntologyManager().getOWLDataFactory().getOWLAnnotation(
                            module.getOWLOntologyManager().getOWLDataFactory()
                                    .getOWLAnnotationProperty(IRI.create(
                                            "http://purl.org/dc/terms/source")),
                            IRI.create(version))));
        }
        module.getOWLOntologyManager().saveOntology(module, IRI.create(moduleFile.toURI()));
        protege.getIRIMappers().add(new SimpleIRIMapper(moduleIri, IRI.create(moduleFile)));
        protege.applyChange(new AddImport(edit, protege.getOWLDataFactory()
                .getOWLImportsDeclaration(moduleIri)));
        OntologySource.load(protege, moduleIri);
    }
}

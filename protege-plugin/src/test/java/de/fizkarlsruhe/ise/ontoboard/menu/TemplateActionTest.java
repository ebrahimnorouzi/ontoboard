package de.fizkarlsruhe.ise.ontoboard.menu;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.prov.Provenance;
import de.fizkarlsruhe.ise.ontoboard.prov.ProvenanceSettings;
import de.fizkarlsruhe.ise.ontoboard.robot.TemplateSheet;
import de.fizkarlsruhe.ise.ontoboard.sheet.BuildRecord;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAnnotationAssertionAxiom;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLNamedIndividual;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyManager;

/**
 * What <i>Build from sheets...</i> records of a build (E6, 1.156.0): each sheet's additions, in the
 * record beside the graph that a later build reads to replace what the sheet no longer says.
 *
 * <p>A build only ever added. A label corrected in the sheet gave the individual a second label,
 * with nothing to tell which of the two the sheet had built (guide B, B-S6).
 */
class TemplateActionTest {

    private static final String KG = "https://example.org/pizza/kg/";
    private static final String PIZZA = "https://example.org/pizza/";
    private static final String CITIES = "templates/01_cities.tsv";
    private static final String PIZZERIAS = "templates/02_pizzerias.tsv";
    private static final ProvenanceSettings ALWAYS =
            new ProvenanceSettings("Test Editor", ProvenanceSettings.Mode.ALWAYS);
    private static final ProvenanceSettings NEVER =
            new ProvenanceSettings("Test Editor", ProvenanceSettings.Mode.NEVER);

    private final OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
    private final OWLDataFactory factory = manager.getOWLDataFactory();

    private OWLNamedIndividual individual(String id) {
        return factory.getOWLNamedIndividual(IRI.create(KG + id));
    }

    private OWLAxiom label(OWLNamedIndividual individual, String label) {
        return factory.getOWLAnnotationAssertionAxiom(factory.getRDFSLabel(),
                individual.getIRI(), factory.getOWLLiteral(label, "en"));
    }

    private OWLOntology output(OWLAxiom... axioms) throws Exception {
        OWLOntology built = manager.createOntology();
        manager.addAxioms(built, new HashSet<OWLAxiom>(Arrays.asList(axioms)));
        return built;
    }

    /** The terms whose provenance stamps a set of axioms holds: who added them, and when. */
    private static Set<IRI> stampedIn(Set<OWLAxiom> axioms, IRI property) {
        Set<IRI> stamped = new LinkedHashSet<IRI>();
        for (OWLAxiom axiom : axioms) {
            if (axiom instanceof OWLAnnotationAssertionAxiom) {
                OWLAnnotationAssertionAxiom assertion = (OWLAnnotationAssertionAxiom) axiom;
                if (assertion.getProperty().getIRI().equals(property)
                        && assertion.getSubject() instanceof IRI) {
                    stamped.add((IRI) assertion.getSubject());
                }
            }
        }
        return stamped;
    }

    private static String logOf(OperationResult.Builder result) {
        return String.join("\n", result.build().getLog());
    }

    /**
     * Builds as Build from sheets... does (Task 41), without rows. A graph without a record keeps
     * what it had - the adoption question's No, as before 1.156.0 - and a preview is agreed to.
     */
    private TemplateAction.Plan build(OWLOntology graph, File graphFile,
            Map<String, OWLOntology> bySheet, ProvenanceSettings settings,
            OperationResult.Builder result) {
        TemplateAction.Questions keepWhatItHad = new TemplateAction.Questions() {
            @Override
            public boolean takeAsTheirs(int axioms) {
                return false;
            }

            @Override
            public boolean apply(TemplateAction.Plan plan) {
                return true;
            }
        };
        return TemplateAction.buildInto(graph, graphFile, bySheet,
                Collections.<String, TemplateAction.SheetRows>emptyMap(), settings, keepWhatItHad,
                changes -> manager.applyChanges(changes), result);
    }

    @Test
    void aBuildRecordsWhatItAdded(@TempDir File folder) throws Exception {
        OWLClass city = factory.getOWLClass(IRI.create(PIZZA + "City"));
        OWLNamedIndividual berlin = individual("PB_0000101");
        OWLOntology graph = manager.createOntology(IRI.create(KG + "pizza-kg.ttl"));
        OWLAxiom cityDeclared = factory.getOWLDeclarationAxiom(city);
        manager.addAxiom(graph, cityDeclared);
        OWLAxiom declared = factory.getOWLDeclarationAxiom(berlin);
        OWLAxiom typed = factory.getOWLClassAssertionAxiom(city, berlin);
        OWLAxiom labelled = label(berlin, "Berlin");
        OWLOntology built = output(cityDeclared, declared, typed, labelled);
        File graphFile = new File(folder, "pizza-kg.ttl");
        OperationResult.Builder result = OperationResult.of("Build from sheets");

        build(graph, graphFile, Collections.singletonMap(CITIES, built), ALWAYS, result);

        Set<OWLAxiom> kept = BuildRecord.read(BuildRecord.fileFor(graphFile)).addedBy(CITIES);
        assertTrue(kept.containsAll(Arrays.asList(declared, typed, labelled)),
                "what the sheet added: " + kept);
        assertFalse(kept.contains(cityDeclared), "the graph declared City before the build: "
                + kept);
        assertEquals(Collections.singleton(berlin.getIRI()),
                stampedIn(kept, Provenance.CONTRIBUTOR), "who added Berlin: " + kept);
        assertEquals(Collections.singleton(berlin.getIRI()), stampedIn(kept, Provenance.CREATED),
                "when Berlin was added: " + kept);
        assertFalse(kept.contains(factory.getOWLDeclarationAxiom(
                factory.getOWLAnnotationProperty(Provenance.CONTRIBUTOR))),
                "the provenance properties serve every stamp, a hand edit's too: " + kept);
        assertEquals(5, kept.size(), kept.toString());
        assertTrue(logOf(result).contains("pizza-kg.ttl.ontoboard-built.json"), logOf(result));
    }

    /** Built by ROBOT, as the folder's build builds them: Berlin is named by its label. */
    @Test
    void eachSheetRecordsWhatItAdded(@TempDir File folder) throws Exception {
        OWLOntology graph = manager.createOntology(IRI.create(KG + "pizza-kg.ttl"));
        for (String type : new String[] {"City", "Pizzeria"}) {
            manager.addAxiom(graph, factory.getOWLDeclarationAxiom(
                    factory.getOWLClass(IRI.create(PIZZA + type))));
        }
        manager.addAxiom(graph, factory.getOWLDeclarationAxiom(
                factory.getOWLObjectProperty(IRI.create(PIZZA + "located_in"))));
        Map<String, String> prefixes = new LinkedHashMap<String, String>();
        prefixes.put("pz:", PIZZA);
        prefixes.put("kg:", KG);
        Map<String, List<List<String>>> sheets = new LinkedHashMap<String, List<List<String>>>();
        sheets.put("01_cities.tsv", rows(
                "ID\tType\tName",
                "ID\tTYPE\tA rdfs:label",
                "kg:PB_0000101\tpz:City\tBerlin"));
        sheets.put("02_pizzerias.tsv", rows(
                "ID\tType\tName\tLocated in",
                "ID\tTYPE\tA rdfs:label\tI pz:located_in",
                "kg:PB_0000201\tpz:Pizzeria\tDa Michele\tBerlin"));
        Map<String, TemplateSheet.Result> built =
                TemplateSheet.runAll(sheets, graph, prefixes, null);
        OWLOntology cities = built.get("01_cities.tsv").getOntology();
        OWLOntology pizzerias = built.get("02_pizzerias.tsv").getOntology();
        assertTrue(built.get("02_pizzerias.tsv").getProblems().isEmpty(),
                built.get("02_pizzerias.tsv").getProblems().toString());
        File graphFile = new File(folder, "pizza-kg.ttl");
        Map<String, OWLOntology> bySheet = new LinkedHashMap<String, OWLOntology>();
        bySheet.put(CITIES, cities);
        bySheet.put(PIZZERIAS, pizzerias);

        build(graph, graphFile, bySheet, ALWAYS, OperationResult.of("Build from sheets"));

        BuildRecord record = BuildRecord.read(BuildRecord.fileFor(graphFile));
        OWLNamedIndividual berlin = individual("PB_0000101");
        OWLNamedIndividual daMichele = individual("PB_0000201");
        assertTrue(record.addedBy(CITIES).containsAll(cities.getAxioms()),
                "every axiom the cities' sheet built: " + record.addedBy(CITIES));
        assertTrue(record.addedBy(PIZZERIAS).containsAll(pizzerias.getAxioms()),
                "every axiom the pizzerias' sheet built: " + record.addedBy(PIZZERIAS));
        assertTrue(record.addedBy(PIZZERIAS).contains(factory.getOWLObjectPropertyAssertionAxiom(
                factory.getOWLObjectProperty(IRI.create(PIZZA + "located_in")), daMichele,
                berlin)), record.addedBy(PIZZERIAS).toString());
        assertEquals(Collections.singleton(berlin.getIRI()),
                stampedIn(record.addedBy(CITIES), Provenance.CONTRIBUTOR),
                "Berlin is the cities' sheet's term");
        assertEquals(Collections.singleton(daMichele.getIRI()),
                stampedIn(record.addedBy(PIZZERIAS), Provenance.CONTRIBUTOR),
                "the pizzerias' sheet only names Berlin; its stamps are not that sheet's");
        assertFalse(record.addedBy(PIZZERIAS).contains(label(berlin, "Berlin")),
                record.addedBy(PIZZERIAS).toString());
    }

    @Test
    void anAxiomTwoSheetsAddIsEachOnes(@TempDir File folder) throws Exception {
        OWLOntology graph = manager.createOntology(IRI.create(KG + "pizza-kg.ttl"));
        OWLNamedIndividual alice = individual("PB_0000301");
        OWLAxiom shared = label(alice, "Alice");
        OWLAxiom baker = factory.getOWLClassAssertionAxiom(
                factory.getOWLClass(IRI.create(PIZZA + "Baker")), alice);
        OWLAxiom person = factory.getOWLClassAssertionAxiom(
                factory.getOWLClass(IRI.create(PIZZA + "Person")), alice);
        OWLOntology bakers = output(shared, baker);
        OWLOntology people = output(shared, person);
        File graphFile = new File(folder, "pizza-kg.ttl");
        Map<String, OWLOntology> bySheet = new LinkedHashMap<String, OWLOntology>();
        bySheet.put("templates/03_bakers.tsv", bakers);
        bySheet.put("templates/10_people.tsv", people);

        build(graph, graphFile, bySheet, NEVER, OperationResult.of("Build from sheets"));

        BuildRecord record = BuildRecord.read(BuildRecord.fileFor(graphFile));
        assertEquals(new HashSet<OWLAxiom>(Arrays.asList(shared, baker)),
                record.addedBy("templates/03_bakers.tsv"));
        assertEquals(new HashSet<OWLAxiom>(Arrays.asList(shared, person)),
                record.addedBy("templates/10_people.tsv"),
                "added once, and each sheet's: one of them dropping it must not take it away");
    }

    @Test
    void aSecondBuildAddsToWhatTheFirstRecorded(@TempDir File folder) throws Exception {
        OWLOntology graph = manager.createOntology(IRI.create(KG + "pizza-kg.ttl"));
        OWLNamedIndividual berlin = individual("PB_0000101");
        OWLAxiom first = label(berlin, "Berlin");
        OWLOntology once = output(first);
        File graphFile = new File(folder, "pizza-kg.ttl");
        build(graph, graphFile, Collections.singletonMap(CITIES, once), NEVER,
                OperationResult.of("Build from sheets"));
        OWLAxiom second = factory.getOWLClassAssertionAxiom(
                factory.getOWLClass(IRI.create(PIZZA + "City")), berlin);
        OWLOntology again = output(first, second);

        build(graph, graphFile, Collections.singletonMap(CITIES, again), NEVER,
                OperationResult.of("Build from sheets"));

        assertEquals(new HashSet<OWLAxiom>(Arrays.asList(first, second)),
                BuildRecord.read(BuildRecord.fileFor(graphFile)).addedBy(CITIES),
                "the first build's label is still the sheet's, though the second did not add it");
    }

    @Test
    void aRecordThatCannotBeReadIsLeftAsItIs(@TempDir File folder) throws Exception {
        OWLOntology graph = manager.createOntology(IRI.create(KG + "pizza-kg.ttl"));
        OWLOntology built = output(label(individual("PB_0000101"), "Berlin"));
        File graphFile = new File(folder, "pizza-kg.ttl");
        File recordFile = new File(folder, "pizza-kg.ttl.ontoboard-built.json");
        byte[] conflicted = "{\n<<<<<<< HEAD\n}\n".getBytes(StandardCharsets.UTF_8);
        Files.write(recordFile.toPath(), conflicted);
        OperationResult.Builder result = OperationResult.of("Build from sheets");

        build(graph, graphFile, Collections.singletonMap(CITIES, built), NEVER, result);

        assertTrue(graph.containsAxiom(label(individual("PB_0000101"), "Berlin")),
                "the build still adds what the sheet says");
        assertArrayEquals(conflicted, Files.readAllBytes(recordFile.toPath()),
                "what is in it is the person's to put right");
        OperationResult done = result.build();
        assertEquals(OperationResult.Status.SUCCEEDED_WITH_WARNINGS, done.getStatus());
        assertTrue(logOf(result).contains(recordFile.getName()), logOf(result));
    }

    @Test
    void anUnsavedGraphKeepsNoRecordAndSaysSo() throws Exception {
        OWLOntology graph = manager.createOntology(IRI.create(KG + "pizza-kg.ttl"));
        OWLOntology built = output(label(individual("PB_0000101"), "Berlin"));
        OperationResult.Builder result = OperationResult.of("Build from sheets");

        build(graph, null, Collections.singletonMap(CITIES, built), NEVER, result);

        assertTrue(logOf(result).contains("not been saved"), logOf(result));
    }

    @Test
    void aSheetIsKnownByItsPathFromTheGraphsFolder(@TempDir File folder) {
        File graph = new File(folder, "kg/pizzabfo-kg.ttl");

        assertEquals("templates/01_cities.tsv",
                TemplateAction.sheetKey(graph, new File(folder, "kg/templates/01_cities.tsv")),
                "the same on every machine the project is checked out on");
        assertEquals("../sheets/02_pizzerias.tsv",
                TemplateAction.sheetKey(graph, new File(folder, "sheets/02_pizzerias.tsv")));
    }

    private static List<List<String>> rows(String... lines) {
        List<List<String>> rows = new ArrayList<List<String>>();
        for (String line : lines) {
            rows.add(new ArrayList<String>(Arrays.asList(line.split("\t", -1))));
        }
        return rows;
    }

    /**
     * The 1.156.0 review: the preview of a build that takes axioms away started on Build, so Enter
     * took them away. The other questions that undo or publish something start on the safe
     * answer; this one starts on Cancel.
     */
    @Test
    void thePreviewOfWhatABuildTakesAwayStartsOnCancel() {
        assertEquals("Build", TemplateAction.PREVIEW_CHOICES[0], "the first button applies it");
        assertEquals("Cancel", TemplateAction.PREVIEW_CHOICES[TemplateAction.PREVIEW_STARTS_ON]);
    }
}

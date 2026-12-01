package de.fizkarlsruhe.ise.ontoboard.menu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.prov.Provenance;
import de.fizkarlsruhe.ise.ontoboard.prov.ProvenanceSettings;
import de.fizkarlsruhe.ise.ontoboard.robot.TemplateSheet;
import de.fizkarlsruhe.ise.ontoboard.sheet.BuildRecord;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.AddAxiom;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAnnotationAssertionAxiom;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLEntity;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyChange;
import org.semanticweb.owlapi.model.OWLOntologyManager;
import org.semanticweb.owlapi.model.RemoveAxiom;

/**
 * Building a sheet again replaces what it built before (E6, 1.156.0).
 *
 * <p>Guide B's B-S6 has the participant correct a label in a sheet and build again; the graph had
 * both labels, and nothing told which of them the sheet had built. With the record beside the
 * graph of what each sheet's builds added, the next build of the sheet takes away what it no
 * longer says - in the same change as what it adds, so one Undo takes the build back - and
 * leaves alone what another sheet still says, what somebody changed by hand, and what a row ROBOT
 * could not read in full had built.
 *
 * <p>The sheets are built by ROBOT, as <i>Build from sheets...</i> builds them.
 */
class TemplateRoundTripTest {

    private static final String KG = "https://example.org/pizza/kg/";
    private static final String PIZZA = "https://example.org/pizza/";
    private static final String CITIES = "templates/01_cities.tsv";
    private static final String PIZZERIAS = "templates/02_pizzerias.tsv";
    private static final String BAKERS = "templates/03_bakers.tsv";
    private static final String PEOPLE = "templates/10_people.tsv";
    private static final String CITY_HEADINGS = "ID\tType\tName";
    private static final String CITY_TEMPLATE = "ID\tTYPE\tA rdfs:label";
    private static final ProvenanceSettings ALWAYS =
            new ProvenanceSettings("Test Editor", ProvenanceSettings.Mode.ALWAYS);
    private static final ProvenanceSettings NEVER =
            new ProvenanceSettings("Test Editor", ProvenanceSettings.Mode.NEVER);

    @TempDir
    File folder;

    private final OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
    private final OWLDataFactory factory = manager.getOWLDataFactory();
    private final Map<String, String> prefixes = new LinkedHashMap<String, String>();
    private final List<List<OWLOntologyChange>> applied = new ArrayList<List<OWLOntologyChange>>();
    private OWLOntology graph;
    private File graphFile;
    private ProvenanceSettings settings = NEVER;
    private OperationResult.Builder result;
    private int adoptionAsked;
    private boolean adoptionAnswer;
    private int previewsShown;
    private boolean previewAnswer = true;

    private final TemplateAction.Questions questions = new TemplateAction.Questions() {
        @Override
        public boolean takeAsTheirs(int axioms) {
            adoptionAsked++;
            return adoptionAnswer;
        }

        @Override
        public boolean apply(TemplateAction.Plan plan) {
            previewsShown++;
            return previewAnswer;
        }
    };

    @BeforeEach
    void aGraphOfPizzerias() throws Exception {
        prefixes.put("pz:", PIZZA);
        prefixes.put("kg:", KG);
        aGraphCalled("pizza-kg.ttl");
    }

    /** A graph file of that name, which declares the classes and the property the sheets use. */
    private void aGraphCalled(String name) throws Exception {
        graph = manager.createOntology(IRI.create(KG + name));
        for (String type : new String[] {"City", "Pizzeria", "Baker", "Person"}) {
            manager.addAxiom(graph, factory.getOWLDeclarationAxiom(
                    factory.getOWLClass(IRI.create(PIZZA + type))));
        }
        manager.addAxiom(graph, factory.getOWLDeclarationAxiom(
                factory.getOWLObjectProperty(IRI.create(PIZZA + "located_in"))));
        graphFile = new File(folder, name);
    }

    // ---------------------------------------------------------------- building, as the action does

    private static Map<String, List<List<String>>> sheets(Object... keysAndRows) {
        Map<String, List<List<String>>> sheets = new LinkedHashMap<String, List<List<String>>>();
        for (int at = 0; at < keysAndRows.length; at += 2) {
            @SuppressWarnings("unchecked")
            List<List<String>> rows = (List<List<String>>) keysAndRows[at + 1];
            sheets.put((String) keysAndRows[at], rows);
        }
        return sheets;
    }

    private static List<List<String>> rows(String... lines) {
        List<List<String>> rows = new ArrayList<List<String>>();
        for (String line : lines) {
            rows.add(new ArrayList<String>(Arrays.asList(line.split("\t", -1))));
        }
        return rows;
    }

    /** Builds the sheets into the graph as Build from sheets... does: ROBOT, then the plan. */
    private TemplateAction.Plan build(Map<String, List<List<String>>> sheets) {
        Map<String, TemplateSheet.Result> built =
                TemplateSheet.runAll(sheets, graph, prefixes, null);
        Map<String, OWLOntology> bySheet = new LinkedHashMap<String, OWLOntology>();
        Map<String, TemplateAction.SheetRows> rowsBySheet =
                new LinkedHashMap<String, TemplateAction.SheetRows>();
        for (Map.Entry<String, TemplateSheet.Result> sheet : built.entrySet()) {
            bySheet.put(sheet.getKey(), sheet.getValue().getOntology());
            rowsBySheet.put(sheet.getKey(), TemplateAction.SheetRows.of(
                    sheets.get(sheet.getKey()), prefixes, sheet.getValue()));
        }
        result = OperationResult.of("Build from sheets");
        return TemplateAction.buildInto(graph, graphFile, bySheet, rowsBySheet, settings,
                questions, changes -> {
                    applied.add(changes);
                    manager.applyChanges(changes);
                }, result);
    }

    private TemplateAction.Plan buildCities(String... dataRows) {
        List<String> lines = new ArrayList<String>(Arrays.asList(CITY_HEADINGS, CITY_TEMPLATE));
        lines.addAll(Arrays.asList(dataRows));
        return build(sheets(CITIES, rows(lines.toArray(new String[0]))));
    }

    private Set<String> labelsOf(String id) {
        Set<String> labels = new HashSet<String>();
        for (OWLAnnotationAssertionAxiom assertion
                : graph.getAnnotationAssertionAxioms(IRI.create(KG + id))) {
            if (assertion.getProperty().isLabel() && assertion.getValue().asLiteral().isPresent()) {
                labels.add(assertion.getValue().asLiteral().get().getLiteral());
            }
        }
        return labels;
    }

    /** Whether any axiom of the graph is about the term or names it. */
    private boolean mentions(String id) {
        IRI iri = IRI.create(KG + id);
        for (OWLAxiom axiom : graph.getAxioms()) {
            if (axiom instanceof OWLAnnotationAssertionAxiom
                    && iri.equals(((OWLAnnotationAssertionAxiom) axiom).getSubject())) {
                return true;
            }
            for (OWLEntity entity : axiom.getSignature()) {
                if (entity.getIRI().equals(iri)) {
                    return true;
                }
            }
        }
        return false;
    }

    private OWLAxiom label(String id, String label) {
        return factory.getOWLAnnotationAssertionAxiom(factory.getRDFSLabel(),
                IRI.create(KG + id), factory.getOWLLiteral(label));
    }

    private String logOf() {
        return String.join("\n", result.build().getLog());
    }

    // ------------------------------------------------------------------------------------ tests

    @Test
    void aCorrectedLabelLeavesOneLabel() throws Exception {
        buildCities("kg:PB_0000101\tpz:City\tBerlim");

        TemplateAction.Plan plan = buildCities("kg:PB_0000101\tpz:City\tBerlin");

        assertEquals(Collections.singleton("Berlin"), labelsOf("PB_0000101"),
                "B-S6: the corrected label, and only it");
        assertEquals(1, plan.removals().size(), plan.removals().toString());
        assertEquals(label("PB_0000101", "Berlim"), plan.removals().get(0).getAxiom());
        assertEquals(CITIES + ", row 3", plan.removals().get(0).where(),
                "the row the label is on");
        assertTrue(logOf().contains("- " + CITIES + ", row 3: Berlin label \"Berlim\""),
                "the log names the term as the preview does, not by its IRI: " + logOf());
        assertTrue(plan.additions().size() == 1
                && plan.additions().get(0).getAxiom().equals(label("PB_0000101", "Berlin"))
                && plan.additions().get(0).getRow() == 3, plan.additions().toString());
        Set<OWLAxiom> recorded = BuildRecord.read(BuildRecord.fileFor(graphFile)).addedBy(CITIES);
        assertTrue(recorded.contains(label("PB_0000101", "Berlin")), recorded.toString());
        assertFalse(recorded.contains(label("PB_0000101", "Berlim")), recorded.toString());
    }

    @Test
    void aDeletedRowTakesItsAxiomsAway() throws Exception {
        settings = ALWAYS;
        buildCities("kg:PB_0000101\tpz:City\tBerlin", "kg:PB_0000102\tpz:City\tNapoli");
        assertTrue(mentions("PB_0000102"), "built, and stamped");

        TemplateAction.Plan plan = buildCities("kg:PB_0000101\tpz:City\tBerlin");

        assertFalse(mentions("PB_0000102"),
                "Napoli's row is gone: its declaration, type, label and stamps with it");
        assertTrue(mentions("PB_0000101"));
        assertEquals(Collections.singleton("Berlin"), labelsOf("PB_0000101"));
        for (TemplateAction.Change removal : plan.removals()) {
            assertEquals(CITIES, removal.where(), "a row no longer in the sheet has no number");
        }
        assertTrue(graph.containsAxiom(factory.getOWLDeclarationAxiom(
                factory.getOWLAnnotationProperty(Provenance.CONTRIBUTOR))),
                "the provenance properties stay for every other stamp");
    }

    @Test
    void anAxiomTwoSheetsShareStaysWhileOneStillSaysIt() throws Exception {
        String headings = "ID\tType\tName";
        String template = "ID\tTYPE\tA rdfs:label";
        build(sheets(
                BAKERS, rows(headings, template, "kg:PB_0000301\tpz:Baker\tAlice",
                        "kg:PB_0000302\tpz:Baker\tBob"),
                PEOPLE, rows(headings, template, "kg:PB_0000301\tpz:Person\tAlice")));
        OWLAxiom aBaker = factory.getOWLClassAssertionAxiom(
                factory.getOWLClass(IRI.create(PIZZA + "Baker")),
                factory.getOWLNamedIndividual(IRI.create(KG + "PB_0000301")));

        // The bakers' sheet drops Alice, and is built alone: the people's sheet still says her name.
        build(sheets(BAKERS, rows(headings, template, "kg:PB_0000302\tpz:Baker\tBob")));

        assertEquals(Collections.singleton("Alice"), labelsOf("PB_0000301"),
                "the people's sheet's record holds the label");
        assertFalse(graph.containsAxiom(aBaker), "only the bakers' sheet said she was a baker");

        // Built together, the people's sheet still says it.
        build(sheets(
                BAKERS, rows(headings, template, "kg:PB_0000302\tpz:Baker\tBob"),
                PEOPLE, rows(headings, template, "kg:PB_0000301\tpz:Person\tAlice")));
        assertEquals(Collections.singleton("Alice"), labelsOf("PB_0000301"));

        // And when neither says it any more, it goes.
        build(sheets(
                BAKERS, rows(headings, template, "kg:PB_0000302\tpz:Baker\tBob"),
                PEOPLE, rows(headings, template)));
        assertFalse(mentions("PB_0000301"), "no sheet says Alice now");
        assertEquals(Collections.singleton("Bob"), labelsOf("PB_0000302"));
    }

    @Test
    void anAxiomChangedByHandIsReportedNotTouched() throws Exception {
        buildCities("kg:PB_0000101\tpz:City\tBerlin");
        manager.removeAxiom(graph, label("PB_0000101", "Berlin"));
        manager.addAxiom(graph, label("PB_0000101", "Berlin (DE)"));

        TemplateAction.Plan plan = buildCities("kg:PB_0000101\tpz:City\tBerlin, Germany");

        assertEquals(new HashSet<String>(Arrays.asList("Berlin (DE)", "Berlin, Germany")),
                labelsOf("PB_0000101"), "the hand's label is not the sheet's to take away");
        assertTrue(plan.removals().isEmpty(), plan.removals().toString());
        assertEquals(1, plan.changedByHand().size(), plan.changedByHand().toString());
        assertEquals(label("PB_0000101", "Berlin"), plan.changedByHand().get(0).getAxiom());
        assertTrue(logOf().contains("changed by hand"), logOf());
        assertFalse(BuildRecord.read(BuildRecord.fileFor(graphFile)).addedBy(CITIES)
                .contains(label("PB_0000101", "Berlin")), "gone from the record too");
    }

    @Test
    void oneUndoTakesBackAdditionsAndRemovalsTogether() throws Exception {
        buildCities("kg:PB_0000101\tpz:City\tBerlim");
        Set<OWLAxiom> before = new HashSet<OWLAxiom>(graph.getAxioms());
        applied.clear();

        buildCities("kg:PB_0000101\tpz:City\tBerlin");

        assertEquals(1, applied.size(), "one list of changes: one Undo");
        List<OWLOntologyChange> changes = applied.get(0);
        boolean adds = false;
        boolean removes = false;
        for (OWLOntologyChange change : changes) {
            adds |= change instanceof AddAxiom;
            removes |= change instanceof RemoveAxiom;
        }
        assertTrue(adds && removes, changes.toString());
        // What Edit > Undo does with that list: each change reversed, the last first.
        List<OWLOntologyChange> undo = new ArrayList<OWLOntologyChange>();
        for (int at = changes.size() - 1; at >= 0; at--) {
            OWLOntologyChange change = changes.get(at);
            undo.add(change instanceof AddAxiom ? new RemoveAxiom(graph, change.getAxiom())
                    : new AddAxiom(graph, change.getAxiom()));
        }
        manager.applyChanges(undo);
        assertEquals(before, new HashSet<OWLAxiom>(graph.getAxioms()));
    }

    /** What Edit > Undo does with a build's list of changes: each reversed, the last first. */
    private void undo(List<OWLOntologyChange> changes) {
        List<OWLOntologyChange> undo = new ArrayList<OWLOntologyChange>();
        for (int at = changes.size() - 1; at >= 0; at--) {
            OWLOntologyChange change = changes.get(at);
            undo.add(change instanceof AddAxiom ? new RemoveAxiom(graph, change.getAxiom())
                    : new AddAxiom(graph, change.getAxiom()));
        }
        manager.applyChanges(undo);
    }

    /**
     * The 1.156.0 review's first finding. A build that took a label away was undone - the build's
     * own note invites it - or the graph was closed unsaved: the graph had the old label again,
     * and the record no longer held it, so the next build added the sheet's label and left the
     * old one for good, the defect the round trip exists to end. What a build took away stays in
     * the sheet's record until a later build finds it gone, and goes again, after the preview.
     */
    @Test
    void aCorrectionUndoneIsTakenAwayAgainAtTheNextBuild() throws Exception {
        buildCities("kg:PB_0000101\tpz:City\tBerlim");
        applied.clear();
        buildCities("kg:PB_0000101\tpz:City\tBerlin");
        undo(applied.get(0));
        assertEquals(Collections.singleton("Berlim"), labelsOf("PB_0000101"), "undone");

        TemplateAction.Plan plan = buildCities("kg:PB_0000101\tpz:City\tBerlin");

        assertEquals(Collections.singleton("Berlin"), labelsOf("PB_0000101"),
                "the label the sheet took away goes again");
        assertEquals(1, plan.removals().size(), plan.removals().toString());
        assertEquals(label("PB_0000101", "Berlim"), plan.removals().get(0).getAxiom());
        assertEquals(CITIES + ", row 3", plan.removals().get(0).where());
        assertEquals(2, previewsShown, "asked first, as every build that takes something away");
    }

    /**
     * Undone, and the sheet put back as it was: the old label is the sheet's again, so that the
     * next correction takes it away as the first one did.
     */
    @Test
    void aLabelTakenAwayThatTheSheetSaysAgainIsTheSheetsAgain() throws Exception {
        buildCities("kg:PB_0000101\tpz:City\tBerlim");
        applied.clear();
        buildCities("kg:PB_0000101\tpz:City\tBerlin");
        undo(applied.get(0));

        buildCities("kg:PB_0000101\tpz:City\tBerlim");
        assertEquals(Collections.singleton("Berlim"), labelsOf("PB_0000101"));
        assertTrue(BuildRecord.read(BuildRecord.fileFor(graphFile)).addedBy(CITIES)
                .contains(label("PB_0000101", "Berlim")), "the sheet's again");

        buildCities("kg:PB_0000101\tpz:City\tBerlin");
        assertEquals(Collections.singleton("Berlin"), labelsOf("PB_0000101"));
    }

    /**
     * What a build took away is let go once a later build finds it gone: a label added by hand
     * after that is the hand's, and no build takes it away.
     */
    @Test
    void aLabelTakenAwayAndLaterAddedByHandIsTheHands() throws Exception {
        buildCities("kg:PB_0000101\tpz:City\tBerlim");
        buildCities("kg:PB_0000101\tpz:City\tBerlin");
        buildCities("kg:PB_0000101\tpz:City\tBerlin");
        assertTrue(BuildRecord.read(BuildRecord.fileFor(graphFile)).takenAwayBy(CITIES).isEmpty(),
                "found gone, and let go");
        manager.addAxiom(graph, label("PB_0000101", "Berlim"));

        TemplateAction.Plan plan = buildCities("kg:PB_0000101\tpz:City\tBerlin");

        assertTrue(plan.removals().isEmpty(), plan.removals().toString());
        assertEquals(new HashSet<String>(Arrays.asList("Berlin", "Berlim")),
                labelsOf("PB_0000101"));
    }

    @Test
    void aGraphWithoutARecordIsAskedOnce() throws Exception {
        // Built before 1.156.0: the graph holds what the sheet produced, and there is no record.
        manager.addAxioms(graph, new HashSet<OWLAxiom>(Arrays.asList(
                factory.getOWLDeclarationAxiom(
                        factory.getOWLNamedIndividual(IRI.create(KG + "PB_0000101"))),
                factory.getOWLClassAssertionAxiom(factory.getOWLClass(IRI.create(PIZZA + "City")),
                        factory.getOWLNamedIndividual(IRI.create(KG + "PB_0000101"))),
                label("PB_0000101", "Berlim"))));
        adoptionAnswer = true;

        buildCities("kg:PB_0000101\tpz:City\tBerlim");

        assertEquals(1, adoptionAsked);
        assertTrue(BuildRecord.read(BuildRecord.fileFor(graphFile)).addedBy(CITIES)
                .contains(label("PB_0000101", "Berlim")), "Yes: the graph's label is the sheet's");
        buildCities("kg:PB_0000101\tpz:City\tBerlin");
        assertEquals(1, adoptionAsked, "asked once: the graph has a record now");
        assertEquals(Collections.singleton("Berlin"), labelsOf("PB_0000101"));

        // No: what the graph had stays as it was, and only what the build adds is recorded.
        aGraphCalled("other-kg.ttl");
        manager.addAxiom(graph, label("PB_0000101", "Berlim"));
        manager.addAxiom(graph, factory.getOWLDeclarationAxiom(
                factory.getOWLNamedIndividual(IRI.create(KG + "PB_0000101"))));
        adoptionAnswer = false;

        buildCities("kg:PB_0000101\tpz:City\tBerlim");

        assertEquals(2, adoptionAsked);
        Set<OWLAxiom> recorded = BuildRecord.read(BuildRecord.fileFor(graphFile)).addedBy(CITIES);
        assertEquals(Collections.singleton(factory.getOWLClassAssertionAxiom(
                factory.getOWLClass(IRI.create(PIZZA + "City")),
                factory.getOWLNamedIndividual(IRI.create(KG + "PB_0000101")))), recorded,
                "only the type, which this build added");
        buildCities("kg:PB_0000101\tpz:City\tBerlin");
        assertEquals(2, adoptionAsked);
        assertEquals(new HashSet<String>(Arrays.asList("Berlim", "Berlin")),
                labelsOf("PB_0000101"), "No keeps what the graph had: as before 1.156.0");
    }

    @Test
    void aRowThatCouldNotBeReadKeepsWhatItBuilt() throws Exception {
        Map<String, List<List<String>>> before = sheets(
                CITIES, rows(CITY_HEADINGS, CITY_TEMPLATE, "kg:PB_0000101\tpz:City\tBerlin"),
                PIZZERIAS, rows("ID\tType\tName\tLocated in",
                        "ID\tTYPE\tA rdfs:label\tI pz:located_in",
                        "kg:PB_0000201\tpz:Pizzeria\tDa Michele\tBerlin",
                        "kg:PB_0000202\tpz:Pizzeria\tSorbilo\tBerlin"));
        build(before);
        OWLAxiom locatedIn = factory.getOWLObjectPropertyAssertionAxiom(
                factory.getOWLObjectProperty(IRI.create(PIZZA + "located_in")),
                factory.getOWLNamedIndividual(IRI.create(KG + "PB_0000201")),
                factory.getOWLNamedIndividual(IRI.create(KG + "PB_0000101")));
        assertTrue(graph.containsAxiom(locatedIn));

        TemplateAction.Plan plan = build(sheets(
                CITIES, rows(CITY_HEADINGS, CITY_TEMPLATE, "kg:PB_0000101\tpz:City\tBerlin"),
                PIZZERIAS, rows("ID\tType\tName\tLocated in",
                        "ID\tTYPE\tA rdfs:label\tI pz:located_in",
                        "kg:PB_0000201\tpz:Pizzeria\tDa Michele\tBerlinn",
                        "kg:PB_0000202\tpz:Pizzeria\tSorbillo\tBerlin")));

        assertTrue(graph.containsAxiom(locatedIn),
                "a typo in the cell is not a change anybody meant: " + plan.removals());
        assertEquals(Collections.singleton("Sorbillo"), labelsOf("PB_0000202"),
                "the row read in full is built again as it now says");
        assertTrue(BuildRecord.read(BuildRecord.fileFor(graphFile)).addedBy(PIZZERIAS)
                .contains(locatedIn), "and it is still the sheet's");
    }

    @Test
    void thePreviewListsRemovalsFirstWithTheirRows() throws Exception {
        buildCities("kg:PB_0000101\tpz:City\tBerlim", "kg:PB_0000102\tpz:City\tNapoli");

        TemplateAction.Plan plan = buildCities("kg:PB_0000101\tpz:City\tBerlin");

        assertEquals(1, previewsShown, "something is taken away, so the person is asked first");
        List<String[]> preview = TemplateAction.previewRows(plan, Object::toString);
        int removals = plan.removals().size();
        assertTrue(removals >= 2, plan.removals().toString());
        for (int at = 0; at < preview.size(); at++) {
            assertEquals(at < removals ? "Takes away" : "Adds", preview.get(at)[0],
                    Arrays.toString(preview.get(at)));
        }
        boolean berlimOnItsRow = false;
        for (String[] row : preview) {
            berlimOnItsRow |= row[0].equals("Takes away") && row[1].equals(CITIES + ", row 3")
                    && row[2].contains("Berlim");
        }
        assertTrue(berlimOnItsRow, "the corrected label, with its row");
    }

    @Test
    void nothingIsChangedWhenThePersonSaysNo() throws Exception {
        buildCities("kg:PB_0000101\tpz:City\tBerlim");
        Set<OWLAxiom> before = new HashSet<OWLAxiom>(graph.getAxioms());
        Set<OWLAxiom> recordedBefore =
                BuildRecord.read(BuildRecord.fileFor(graphFile)).addedBy(CITIES);
        applied.clear();
        previewAnswer = false;

        TemplateAction.Plan plan = buildCities("kg:PB_0000101\tpz:City\tBerlin");

        assertNull(plan, "nothing was applied");
        assertTrue(applied.isEmpty(), applied.toString());
        assertEquals(before, new HashSet<OWLAxiom>(graph.getAxioms()));
        assertEquals(recordedBefore,
                BuildRecord.read(BuildRecord.fileFor(graphFile)).addedBy(CITIES));
        assertEquals("Nothing was changed.", result.build().getSummary());
    }

    @Test
    void aRowWhoseIdChangedIsTakenOutAndAddedAgain() throws Exception {
        buildCities("kg:PB_0000101\tpz:City\tBerlin");

        buildCities("kg:PB_0000109\tpz:City\tBerlin");

        assertFalse(mentions("PB_0000101"), "the old identifier's row is gone");
        assertEquals(Collections.singleton("Berlin"), labelsOf("PB_0000109"));
    }
}

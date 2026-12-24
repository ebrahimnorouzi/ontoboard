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
    /** The count the adoption question was last asked with. */
    private int adoptionCount;
    private boolean adoptionAnswer;
    private int previewsShown;
    private boolean previewAnswer = true;

    private final TemplateAction.Questions questions = new TemplateAction.Questions() {
        @Override
        public boolean takeAsTheirs(int axioms) {
            adoptionAsked++;
            adoptionCount = axioms;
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

    /**
     * Builds as the action does, with what it knows of the folder (N56, N57): which recorded
     * sheets are gone, whether the whole folder is built, and the sheets beside the graph that
     * are not built now.
     */
    private TemplateAction.Plan build(Map<String, List<List<String>>> sheets,
            java.util.function.Predicate<String> gone, boolean wholeFolder,
            Map<String, List<List<String>>> beside) {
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
                }, result, gone, wholeFolder, () -> outputsOf(beside));
    }

    /** What each sheet produces, read and not built into the graph. */
    private Map<String, OWLOntology> outputsOf(Map<String, List<List<String>>> sheets) {
        Map<String, OWLOntology> outputs = new LinkedHashMap<String, OWLOntology>();
        for (Map.Entry<String, TemplateSheet.Result> sheet
                : TemplateSheet.runAll(sheets, graph, prefixes, null).entrySet()) {
            outputs.put(sheet.getKey(), sheet.getValue().getOntology());
        }
        return outputs;
    }

    private OWLAxiom isA(String type, String id) {
        return factory.getOWLClassAssertionAxiom(factory.getOWLClass(IRI.create(PIZZA + type)),
                factory.getOWLNamedIndividual(IRI.create(KG + id)));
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

    // ---------- 1.157.0: a deleted sheet (finding 8, N56); a graph's first record (finding 9, N57)

    private static final String HEADINGS = "ID\tType\tName";
    private static final String TEMPLATE = "ID\tTYPE\tA rdfs:label";

    /** The folder's build takes away what only a sheet that is gone built, and lets it go. */
    @Test
    void aDeletedSheetsAxiomsAreOfferedToGoWhenTheFolderIsBuilt() throws Exception {
        build(sheets(BAKERS, rows(HEADINGS, TEMPLATE, "kg:PB_0000301\tpz:Baker\tAlice"),
                PEOPLE, rows(HEADINGS, TEMPLATE, "kg:PB_0000401\tpz:Person\tCarol")));
        assertTrue(graph.containsAxiom(isA("Baker", "PB_0000301")));

        // The bakers' sheet is deleted, and the folder - the people's sheet now - is built.
        TemplateAction.Plan plan = build(sheets(PEOPLE, rows(HEADINGS, TEMPLATE,
                "kg:PB_0000401\tpz:Person\tCarol")), BAKERS::equals, true, sheets());

        assertFalse(graph.containsAxiom(isA("Baker", "PB_0000301")),
                "what only the deleted sheet built is gone");
        assertFalse(mentions("PB_0000301"));
        assertTrue(mentions("PB_0000401"), "the people's sheet's is not");
        assertEquals(Collections.singleton(BAKERS), plan.goneSheets());
        boolean headed = false;
        for (String[] row : TemplateAction.previewRows(plan, Object::toString)) {
            headed |= TemplateAction.TAKES_AWAY_GONE.equals(row[0]) && BAKERS.equals(row[1]);
        }
        assertTrue(headed, "under its own heading in the preview");
        assertFalse(BuildRecord.read(BuildRecord.fileFor(graphFile)).sheets().contains(BAKERS),
                "and the record lets the sheet go");
    }

    /**
     * What a sheet built now no longer says is its own to take away, on its row: a sheet that is
     * gone has no claim that would keep it back for its own heading.
     */
    @Test
    void aDeletedSheetsClaimDoesNotKeepWhatAnotherSheetDrops() throws Exception {
        build(sheets(BAKERS, rows(HEADINGS, TEMPLATE, "kg:PB_0000301\tpz:Baker\tAlice"),
                PEOPLE, rows(HEADINGS, TEMPLATE, "kg:PB_0000301\tpz:Person\tAlice")));

        // The bakers' sheet is deleted, and the people's now calls her Alicia.
        TemplateAction.Plan plan = build(sheets(PEOPLE, rows(HEADINGS, TEMPLATE,
                "kg:PB_0000301\tpz:Person\tAlicia")), BAKERS::equals, true, sheets());

        assertEquals(Collections.singleton("Alicia"), labelsOf("PB_0000301"));
        boolean onItsRow = false;
        for (TemplateAction.Change removal : plan.removals()) {
            onItsRow |= PEOPLE.equals(removal.getSheet()) && removal.getRow() == 3
                    && removal.getAxiom().toString().contains("\"Alice\"");
        }
        assertTrue(onItsRow, "the people's sheet no longer says it: " + plan.removals());
    }

    /** A build of one sheet leaves what a sheet that is gone built, and says so. */
    @Test
    void aSheetBuiltAloneLeavesADeletedSheetsAxiomsAndSaysSo() throws Exception {
        build(sheets(BAKERS, rows(HEADINGS, TEMPLATE, "kg:PB_0000301\tpz:Baker\tAlice"),
                PEOPLE, rows(HEADINGS, TEMPLATE, "kg:PB_0000401\tpz:Person\tCarol")));

        build(sheets(PEOPLE, rows(HEADINGS, TEMPLATE, "kg:PB_0000401\tpz:Person\tCarol")),
                BAKERS::equals, false, sheets());

        assertTrue(graph.containsAxiom(isA("Baker", "PB_0000301")),
                "not the sheet asked for, so not this build's to take away");
        assertTrue(logOf().contains(BAKERS) && logOf().contains("whose file is gone"), logOf());
        assertTrue(BuildRecord.read(BuildRecord.fileFor(graphFile)).sheets().contains(BAKERS),
                "kept for the folder's build");
    }

    /** A sheet moved to another folder keeps what it still says, under its new path (T40-R1). */
    @Test
    void aMovedSheetKeepsWhatItStillSays() throws Exception {
        String moved = "elsewhere/03_bakers.tsv";
        build(sheets(BAKERS, rows(HEADINGS, TEMPLATE, "kg:PB_0000301\tpz:Baker\tAlice")));

        TemplateAction.Plan plan = build(sheets(moved, rows(HEADINGS, TEMPLATE,
                "kg:PB_0000301\tpz:Baker\tAlice")), BAKERS::equals, true, sheets());

        assertTrue(graph.containsAxiom(isA("Baker", "PB_0000301")), "the moved sheet says it");
        assertTrue(plan.removals().isEmpty(), plan.removals().toString());
        BuildRecord record = BuildRecord.read(BuildRecord.fileFor(graphFile));
        assertTrue(record.addedBy(moved).contains(isA("Baker", "PB_0000301")),
                "its now, under its new path");
        assertFalse(record.sheets().contains(BAKERS));
    }

    /** On Windows, a sheet's name typed in another case is the same sheet: one entry. */
    @Test
    @org.junit.jupiter.api.condition.EnabledOnOs(org.junit.jupiter.api.condition.OS.WINDOWS)
    void aNameTypedInAnotherCaseIsTheSameSheet() throws Exception {
        File templates = new File(folder, "templates");
        assertTrue(templates.mkdirs());
        java.nio.file.Files.write(new File(templates, "bakers.tsv").toPath(), new byte[0]);
        build(sheets("templates/Bakers.tsv", rows(HEADINGS, TEMPLATE,
                "kg:PB_0000301\tpz:Baker\tAlice")));

        build(sheets("templates/bakers.tsv", rows(HEADINGS, TEMPLATE,
                "kg:PB_0000302\tpz:Baker\tBob")));

        BuildRecord record = BuildRecord.read(BuildRecord.fileFor(graphFile));
        assertEquals(Collections.singleton("templates/bakers.tsv"),
                new HashSet<String>(record.sheets()), "one sheet, one entry");
        assertFalse(graph.containsAxiom(isA("Baker", "PB_0000301")),
                "and Alice, whom the sheet no longer has, went with its first entry");
    }

    /**
     * An old graph's first recorded build reads every sheet of its folder, so a sheet not built
     * then still has its claim; and it builds only the sheet asked for into the graph.
     */
    @Test
    void theFirstRecordedBuildClaimsForEverySheetInTheFolder() throws Exception {
        build(sheets(BAKERS, rows(HEADINGS, TEMPLATE, "kg:PB_0000301\tpz:Baker\tAlice"),
                PEOPLE, rows(HEADINGS, TEMPLATE, "kg:PB_0000301\tpz:Person\tAlice")));
        // As a graph built before 1.156.0 is: no record.
        java.nio.file.Files.delete(BuildRecord.fileFor(graphFile).toPath());
        adoptionAnswer = true;

        build(sheets(BAKERS, rows(HEADINGS, TEMPLATE, "kg:PB_0000301\tpz:Baker\tAlice")),
                key -> false, false, sheets(PEOPLE, rows(HEADINGS, TEMPLATE,
                        "kg:PB_0000301\tpz:Person\tAlice", "kg:PB_0000402\tpz:Person\tDora")));

        assertEquals(1, adoptionAsked);
        assertTrue(BuildRecord.read(BuildRecord.fileFor(graphFile)).sheets().contains(PEOPLE),
                "the sheet beside it is recorded too");
        assertFalse(mentions("PB_0000402"), "read for the record, not built into the graph");

        // Later the bakers' sheet drops Alice, built alone: her name, the people's, stays.
        build(sheets(BAKERS, rows(HEADINGS, TEMPLATE, "kg:PB_0000302\tpz:Baker\tBob")));

        assertEquals(Collections.singleton("Alice"), labelsOf("PB_0000301"));
        assertFalse(graph.containsAxiom(isA("Baker", "PB_0000301")));
    }

    /**
     * S8 (1.160.0): a new sheet built first into a graph without a record. The graph has none of
     * its terms, so the count over its own output was 0 and nothing was asked; the record then
     * held the new sheet alone, and the sheets beside it lost their claim to what they built.
     * The count runs over the sheets beside as well.
     */
    @Test
    void aFirstBuildOfANewSheetStillAsksAboutTheSheetsBeside() throws Exception {
        Map<String, List<List<String>>> beside = sheets(
                BAKERS, rows(HEADINGS, TEMPLATE, "kg:PB_0000301\tpz:Baker\tAlice"),
                PEOPLE, rows(HEADINGS, TEMPLATE, "kg:PB_0000401\tpz:Person\tCarol"));
        build(beside);
        // As a graph built before 1.156.0 is: no record.
        java.nio.file.Files.delete(BuildRecord.fileFor(graphFile).toPath());
        int theirs = TemplateAction.alreadyInTheGraph(graph, outputsOf(beside));
        assertTrue(theirs > 0, "the graph has what the two sheets built");
        adoptionAnswer = true;
        String ovens = "templates/20_ovens.tsv";

        build(sheets(ovens, rows(HEADINGS, TEMPLATE, "kg:PB_0000501\tpz:Baker\tEve")),
                key -> false, false, beside);

        assertEquals(1, adoptionAsked, "asked about the sheets beside");
        assertEquals(theirs, adoptionCount, "with what the sheets beside built");
        assertEquals(new HashSet<String>(Arrays.asList(BAKERS, PEOPLE, ovens)),
                new HashSet<String>(BuildRecord.read(BuildRecord.fileFor(graphFile)).sheets()));
    }

    /** A recorded sheet is gone when its file is not at its path from the graph's folder (N56). */
    @Test
    void aSheetIsGoneWhenItsFileIsNotAtItsPath() throws Exception {
        File templates = new File(folder, "templates");
        assertTrue(templates.mkdirs());
        File bakers = new File(templates, "03_bakers.tsv");
        java.nio.file.Files.write(bakers.toPath(), new byte[0]);
        java.util.function.Predicate<String> gone = TemplateAction.goneFrom(graphFile);

        assertFalse(gone.test(BAKERS), "there");
        assertTrue(gone.test(PEOPLE), "not there");
        assertFalse(gone.test(bakers.getAbsolutePath().replace(File.separatorChar, '/')),
                "a sheet on another drive is known by its whole path");
        assertEquals(!new File(templates, "03_BAKERS.tsv").exists(),
                gone.test("templates/03_BAKERS.tsv"),
                "a name in another case is the same file where the file system says so");
        assertFalse(TemplateAction.goneFrom(null).test(BAKERS), "no graph file, no record");
    }

    /** The sheets beside the one built are read as the record knows them: by path (N57). */
    @Test
    void theSheetsBesideAreKeyedAsTheRecordKeysThem() throws Exception {
        File templates = new File(folder, "templates");
        assertTrue(templates.mkdirs());
        File bakers = new File(templates, "03_bakers.tsv");
        java.nio.file.Files.write(bakers.toPath(), (HEADINGS + "\n" + TEMPLATE
                + "\nkg:PB_0000301\tpz:Baker\tAlice\n").getBytes(
                        java.nio.charset.StandardCharsets.UTF_8));
        java.nio.file.Files.write(new File(templates, "10_people.tsv").toPath(), (HEADINGS + "\n"
                + TEMPLATE + "\nkg:PB_0000401\tpz:Person\tCarol\n").getBytes(
                        java.nio.charset.StandardCharsets.UTF_8));

        Map<String, OWLOntology> others = TemplateAction.unbuiltBeside(graph, prefixes, graphFile,
                TemplateAction.sheetsBeside(bakers, OperationResult.of("Build from sheets")),
                bakers);

        assertEquals(Collections.singleton(PEOPLE), others.keySet(), "not the one built");
        assertTrue(others.get(PEOPLE).containsAxiom(isA("Person", "PB_0000401")));
        assertFalse(mentions("PB_0000401"), "read, not built into the graph");
    }

    /**
     * S8 (1.159.0; 1.157.0's minor): a deleted sheet's axioms were previewed as its record kept
     * them - 1,560 rows of 10_many_pizzas, each term's axioms apart. They come term by term, the
     * identifiers' numbers in order, and within a term as each reads.
     */
    @Test
    void aDeletedSheetsAxiomsArePreviewedTermByTerm() {
        List<TemplateAction.Change> removals = new ArrayList<TemplateAction.Change>();
        String[][] kept = {{"PB_10", "Zed"}, {"PB_2", "Alice"}, {"PB_10", null}, {"PB_9", "Mia"},
            {"PB_2", null}, {"PB_9", null}};
        for (String[] each : kept) {
            removals.add(new TemplateAction.Change(BAKERS, 0,
                    each[1] == null ? isA("Baker", each[0]) : label(each[0], each[1])));
        }
        TemplateAction.Plan plan = new TemplateAction.Plan(new ArrayList<TemplateAction.Change>(),
                removals, new ArrayList<TemplateAction.Change>(),
                new ArrayList<OWLOntologyChange>(), BuildRecord.none(),
                Collections.singleton(BAKERS));

        List<String> previewed = new ArrayList<String>();
        for (String[] row : TemplateAction.previewRows(plan, Object::toString)) {
            assertEquals(TemplateAction.TAKES_AWAY_GONE, row[0]);
            previewed.add(row[2]);
        }

        assertEquals(Arrays.asList(label("PB_2", "Alice").toString(),
                isA("Baker", "PB_2").toString(), label("PB_9", "Mia").toString(),
                isA("Baker", "PB_9").toString(), label("PB_10", "Zed").toString(),
                isA("Baker", "PB_10").toString()), previewed);
    }

    /** The preview's first column is as wide as its longest heading, the gone sheet's (N56). */
    @Test
    void thePreviewsFirstColumnFitsItsLongestHeading() {
        List<String[]> rows = new ArrayList<String[]>();
        rows.add(new String[] {TemplateAction.TAKES_AWAY_GONE, BAKERS, "Alice Type Baker"});
        rows.add(new String[] {TemplateAction.ADDS, PEOPLE, "Carol Type Person"});
        javax.swing.JTable table = TemplateAction.previewTable(rows);
        table.setSize(700, 200);
        table.doLayout();

        int needed = table.getFontMetrics(table.getFont())
                .stringWidth(TemplateAction.TAKES_AWAY_GONE);
        int width = table.getColumnModel().getColumn(0).getWidth();
        assertTrue(width > needed, width + " px for a heading " + needed + " px wide");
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

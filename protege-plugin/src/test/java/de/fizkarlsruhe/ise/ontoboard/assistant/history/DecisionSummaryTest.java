package de.fizkarlsruhe.ise.ontoboard.assistant.history;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.assistant.MiniPizza;
import de.fizkarlsruhe.ise.ontoboard.assistant.chat.Turn;
import de.fizkarlsruhe.ise.ontoboard.assistant.context.AssistantRendering;
import de.fizkarlsruhe.ise.ontoboard.assistant.project.ProjectFolder;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.Proposal;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.ProposalBlock;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.ProposalChanges;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.ProposalValidator;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.AddAxiom;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAnnotationAssertionAxiom;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLLiteral;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyChange;
import org.semanticweb.owlapi.model.OWLOntologyCreationException;
import org.semanticweb.owlapi.model.OWLOntologyManager;
import org.semanticweb.owlapi.model.RemoveAxiom;
import uk.ac.manchester.cs.owl.owlapi.OWLLiteralImplPlain;

/**
 * C7 (1.158.0): History sums up the decisions of a project's saved conversations - how many
 * accepted, of what kind, by which model - from the tables beside them, the person's own kept
 * private and everyone's released, read when asked.
 */
class DecisionSummaryTest {

    @TempDir
    File dir;

    private ProjectFolder project;

    private static final String QWEN = "ollama qwen2.5:7b";
    private static final String CLAUDE = "anthropic claude-sonnet-5-5";

    @BeforeEach
    void open() {
        project = ProjectFolder.of(new File(dir, "pizza-edit.owl"));
    }

    private static Map<String, String> row(String model, String kind, String decision) {
        Map<String, String> row = new LinkedHashMap<String, String>();
        row.put("turn", "1");
        row.put("model", model);
        row.put("question", "Help.");
        row.put("kind", kind);
        row.put("decision", decision);
        return row;
    }

    /** A saved conversation and its table, in the folder of this choice. */
    private File saved(ProjectFolder.ConversationSharing where, String stem,
            List<Map<String, String>> rows) throws IOException {
        File folder = project.conversationsDirectory(where);
        folder.mkdirs();
        Files.write(new File(folder, stem + ".md").toPath(),
                "# OntoBoard assistant conversation\n".getBytes(StandardCharsets.UTF_8));
        File table = new File(folder, stem + ".tsv");
        Files.write(table.toPath(), DecisionTable.text(rows).getBytes(StandardCharsets.UTF_8));
        return table;
    }

    private static Map<String, Integer> counts(int accepted, int rejected, int revised,
            int cannot, int undecided) {
        Map<String, Integer> counts = new LinkedHashMap<String, Integer>();
        counts.put("accepted", accepted);
        counts.put("rejected", rejected);
        counts.put("revision asked", revised);
        counts.put("cannot be applied", cannot);
        counts.put("not decided", undecided);
        return counts;
    }

    @Test
    void countsByDecisionKindAndModel() throws IOException {
        saved(ProjectFolder.ConversationSharing.PRIVATE, "2026-12-01-100000-ollama", Arrays.asList(
                row(QWEN, "Set the definition", "accepted"),
                row(QWEN, "Set the definition", "rejected"),
                row(QWEN, "Add an axiom", "accepted")));
        saved(ProjectFolder.ConversationSharing.PRIVATE, "2026-12-02-100000-claude", Arrays.asList(
                row(CLAUDE, "Add a synonym", "revision asked"),
                row(CLAUDE, "Set the definition", "not decided")));
        saved(ProjectFolder.ConversationSharing.RELEASED, "2026-12-03-100000-ollama",
                Arrays.asList(row(QWEN, "Add an axiom", "cannot be applied"),
                        row(QWEN, "Set the definition", "accepted")));

        DecisionSummary summary = DecisionSummary.of(project);

        assertEquals(3, summary.counted().size());
        assertEquals(7, summary.proposals());
        assertEquals(counts(3, 1, 1, 1, 1), summary.decisions());
        assertEquals(counts(2, 1, 0, 0, 1), summary.byKind().get("Set the definition"));
        assertEquals(counts(1, 0, 0, 1, 0), summary.byKind().get("Add an axiom"));
        assertEquals(counts(0, 0, 1, 0, 0), summary.byKind().get("Add a synonym"));
        assertEquals(Arrays.asList("Set the definition", "Add an axiom", "Add a synonym"),
                new ArrayList<String>(summary.byKind().keySet()), "the most first");
        assertEquals(counts(3, 1, 0, 1, 0), summary.byModel().get("qwen2.5:7b (ollama)"));
        assertEquals(counts(0, 0, 1, 0, 1),
                summary.byModel().get("claude-sonnet-5-5 (anthropic)"));
        String text = summary.text();
        assertTrue(text.startsWith(DecisionSummary.TITLE), text);
        assertTrue(text.contains("3 conversations counted: 2 kept private and 1 released with"
                + " the project."), text);
        assertTrue(text.contains("7 proposals: 3 accepted, 1 rejected, 1 revision asked,"
                + " 1 cannot be applied, 1 not decided."), text);
        assertTrue(text.contains("By kind"), text);
        assertTrue(text.contains("By model"), text);
    }

    @Test
    void conversationsWithoutATableAreNamedNotCounted() throws IOException {
        File conversations = project.conversationsDirectory();
        conversations.mkdirs();
        File older = new File(conversations, "2026-11-01-100000-ollama.md");
        Files.write(older.toPath(), "# before 1.158.0\n".getBytes(StandardCharsets.UTF_8));
        File cut = saved(ProjectFolder.ConversationSharing.PRIVATE, "2026-12-01-100000-ollama",
                Arrays.asList(row(QWEN, "Set the definition", "accepted"),
                        row(QWEN, "Add an axiom", "rejected")));
        Files.write(cut.toPath(), (new String(Files.readAllBytes(cut.toPath()),
                StandardCharsets.UTF_8) + "1\t\"never closed\n").getBytes(StandardCharsets.UTF_8));
        File latin = new File(conversations, "2026-12-02-100000-ollama.tsv");
        Files.write(latin.toPath(), "turn\tkind\tdecision\n1\tSet the label ü\taccepted\n"
                .getBytes(StandardCharsets.ISO_8859_1));

        DecisionSummary summary = DecisionSummary.of(project);

        assertEquals(Arrays.asList(older), summary.older());
        assertEquals(3, summary.proposals(), "two rows before the open quote, one in Latin-1");
        assertEquals(2, summary.unreadable().size(), summary.unreadable().toString());
        assertTrue(summary.unreadable().get(cut).contains("line 4"),
                summary.unreadable().get(cut));
        assertTrue(summary.unreadable().get(latin).contains("not UTF-8"),
                summary.unreadable().get(latin));
        String text = summary.text();
        assertTrue(text.contains(older.getName()), text);
        assertTrue(text.contains(cut.getName()), text);
        assertTrue(text.contains(latin.getName()), text);
    }

    @Test
    void nothingSavedSaysHowDecisionsComeToBeKept() {
        DecisionSummary summary = DecisionSummary.of(project);

        assertEquals(0, summary.proposals());
        assertTrue(summary.text().contains("Save conversations in this project"),
                summary.text());
    }

    @Test
    void copyAsTsvHasEveryRowWithItsFileAndWhetherItIsReleased() throws IOException {
        saved(ProjectFolder.ConversationSharing.PRIVATE, "a", Arrays.asList(
                row(QWEN, "Set the definition", "accepted")));
        saved(ProjectFolder.ConversationSharing.RELEASED, "b", Arrays.asList(
                row(CLAUDE, "Add an axiom", "rejected")));

        List<Map<String, String>> copied = DecisionTable.read(DecisionSummary.of(project).tsv());

        assertEquals(2, copied.size());
        Map<String, String> released = copied.get(0).get("file").equals("b.tsv") ? copied.get(0)
                : copied.get(1);
        Map<String, String> kept = released == copied.get(0) ? copied.get(1) : copied.get(0);
        assertEquals("yes", released.get("released"));
        assertEquals("Add an axiom", released.get("kind"));
        assertEquals("a.tsv", kept.get("file"));
        assertEquals("no", kept.get("released"));
        assertEquals("accepted", kept.get("decision"));
    }

    /**
     * Review Focus 3: a team's folder of 500 released conversations. Timed from the second read:
     * the first open of a file just written waits for a virus scanner's look at it - 3 s for these
     * 500 on the machine 1.158.0 was made on, 39 ms the second time - which is the machine's, once
     * per new file, not this code's. With that machine busy the second read took 2.1 s too, so the
     * fastest of up to five is what the code takes.
     */
    @Test
    void fiveHundredReleasedConversationsWithinTwoSeconds() throws IOException {
        for (int i = 0; i < 500; i++) {
            saved(ProjectFolder.ConversationSharing.RELEASED, String.format("c-%03d", i),
                    Arrays.asList(row(QWEN, "Set the definition", "accepted"),
                            row(QWEN, "Add an axiom", "rejected"),
                            row(CLAUDE, "Add a synonym", "not decided")));
        }
        assertEquals(1500, DecisionSummary.of(project).proposals(), "the first read");

        long fastest = Long.MAX_VALUE;
        for (int read = 0; read < 5 && fastest >= 2000; read++) {
            long start = System.nanoTime();
            DecisionSummary summary = DecisionSummary.of(project);
            String text = summary.text();
            fastest = Math.min(fastest, (System.nanoTime() - start) / 1_000_000);

            assertEquals(1500, summary.proposals());
            assertTrue(text.contains("500 conversations counted"), text);
        }
        assertTrue(fastest < 2000, "the fastest of five read and summed in " + fastest + " ms");
    }

    // ------------------------------------------------- N7: still in effect in the ontology

    private static final String DEFINITION = "action: set\nsubject: vegetarian pizza\n"
            + "property: definition\nvalue: A pizza whose toppings are all vegetarian.";

    private final OWLOntology pizza = MiniPizza.load();
    private final OWLDataFactory factory = pizza.getOWLOntologyManager().getOWLDataFactory();

    /**
     * As Accept does it: validated, written with the model's name on it, and saved as accepted in
     * a conversation's table.
     */
    private List<OWLOntologyChange> accepted(String stem, String block) throws IOException {
        Proposal offered = ProposalValidator.validate(pizza, ProposalBlock.parse(
                "```ontoboard-proposal\n" + block + "\n```").get(0));
        assertEquals(Proposal.Status.OFFERED, offered.getStatus(), offered.getProblem());
        List<OWLOntologyChange> changes = ProposalChanges.build(pizza, offered,
                "OntoBoard assistant (ollama qwen2.5:7b)");
        pizza.getOWLOntologyManager().applyChanges(changes);
        Turn turn = new Turn("Help.", Collections.<String>emptyList(), "Ollama", QWEN);
        turn.setProposals(Arrays.asList(offered.withStatus(Proposal.Status.ACCEPTED)));
        saved(ProjectFolder.ConversationSharing.PRIVATE, stem,
                DecisionTable.rows(Arrays.asList(turn), proposal -> null));
        return changes;
    }

    /** As Edit > Undo does it: each change reversed, the last first. */
    private void undo(OWLOntology ontology, List<OWLOntologyChange> changes) {
        List<OWLOntologyChange> reversed = new ArrayList<OWLOntologyChange>();
        for (int i = changes.size() - 1; i >= 0; i--) {
            OWLOntologyChange change = changes.get(i);
            reversed.add(change.isAddAxiom() ? new RemoveAxiom(ontology, change.getAxiom())
                    : new AddAxiom(ontology, change.getAxiom()));
        }
        ontology.getOWLOntologyManager().applyChanges(reversed);
    }

    /** The one row Copy as TSV gives. */
    private static Map<String, String> only(DecisionSummary summary) throws IOException {
        List<Map<String, String>> rows = DecisionTable.read(summary.tsv());
        assertEquals(1, rows.size(), summary.tsv());
        return rows.get(0);
    }

    @Test
    void anAcceptedChangeTakenBackIsSaid() throws IOException {
        List<OWLOntologyChange> changes = accepted("2026-12-05-100000-ollama", DEFINITION);

        DecisionSummary kept = DecisionSummary.of(project).checkedAgainst(pizza, "pizza-edit.owl");
        undo(pizza, changes);
        DecisionSummary undone = DecisionSummary.of(project).checkedAgainst(pizza,
                "pizza-edit.owl");

        assertTrue(kept.text().contains("Checked against the ontology open now (pizza-edit.owl)"),
                kept.text());
        assertTrue(kept.text().contains("of 1 accepted, 1 still in effect."), kept.text());
        assertEquals("yes", only(kept).get(DecisionSummary.IN_EFFECT));
        assertTrue(undone.text().contains("of 1 accepted, 0 still in effect and 1 undone or"
                + " changed since."), undone.text());
        assertEquals("no", only(undone).get(DecisionSummary.IN_EFFECT));
    }

    /**
     * C1 (1.158.0): an accepted new class is recorded under the IRI it was minted, with what was
     * written for it - its declaration, label and parent - and is in effect until taken back.
     */
    @Test
    void anAcceptedNewClassIsInEffectUntilTakenBack() throws IOException {
        Proposal offered = ProposalValidator.validate(pizza, ProposalBlock.parse(
                "```ontoboard-proposal\naction: add-class\nsubject: thin base\nparent: Pizza\n```")
                .get(0));
        assertEquals(Proposal.Status.OFFERED, offered.getStatus(), offered.getProblem());
        Map<IRI, IRI> minted = Collections.singletonMap(offered.getSubjectIri(),
                MiniPizza.iri("ThinBase"));
        List<OWLOntologyChange> changes = ProposalChanges.build(pizza, offered,
                "OntoBoard assistant (ollama qwen2.5:7b)", minted);
        pizza.getOWLOntologyManager().applyChanges(changes);
        Turn turn = new Turn("Help.", Collections.<String>emptyList(), "Ollama", QWEN);
        turn.setProposals(Arrays.asList(offered.mintedAs(minted, factory)
                .withStatus(Proposal.Status.ACCEPTED)));
        saved(ProjectFolder.ConversationSharing.PRIVATE, "2026-12-05-100000-ollama",
                DecisionTable.rows(Arrays.asList(turn), proposal -> null));

        Map<String, String> kept = only(DecisionSummary.of(project).checkedAgainst(pizza,
                "pizza-edit.owl"));
        undo(pizza, changes);
        Map<String, String> undone = only(DecisionSummary.of(project).checkedAgainst(pizza,
                "pizza-edit.owl"));

        assertEquals(MiniPizza.NS + "ThinBase", kept.get("iri"));
        assertEquals(3, kept.get("adds").split("\n").length, kept.get("adds"));
        assertFalse(kept.get("adds").contains("urn:ontoboard:proposed:"), kept.get("adds"));
        assertEquals("yes", kept.get(DecisionSummary.IN_EFFECT),
                "the declaration, the label and the parent are all there");
        assertEquals("no", undone.get(DecisionSummary.IN_EFFECT));
    }

    /** What the person writes on the axiom later, or the model's name on it, changes nothing. */
    @Test
    void annotationsOnTheAxiomDoNotMatter() throws IOException {
        List<OWLOntologyChange> changes = accepted("2026-12-05-100000-ollama", DEFINITION);
        OWLAxiom written = changes.get(changes.size() - 1).getAxiom();
        assertEquals(1, written.getAnnotations().size(), "dcterms:contributor names the model");
        OWLAxiom annotatedLater = written.getAnnotatedAxiom(Collections.singleton(
                factory.getOWLAnnotation(factory.getRDFSComment(),
                        factory.getOWLLiteral("Checked by the curator."))));
        pizza.getOWLOntologyManager().removeAxiom(pizza, written);
        pizza.getOWLOntologyManager().addAxiom(pizza, annotatedLater);

        DecisionSummary summary = DecisionSummary.of(project).checkedAgainst(pizza,
                "pizza-edit.owl");

        assertEquals(2, annotatedLater.getAnnotations().size());
        assertEquals("yes", only(summary).get(DecisionSummary.IN_EFFECT));
        assertTrue(summary.text().contains("of 1 accepted, 1 still in effect."), summary.text());
    }

    /**
     * Task 19's hand check: a definition the assistant wrote, saved and opened again. Its text was
     * an xsd:string; the file has it without the datatype, and Protégé 5.6.9's OWL API (4.5.29)
     * reads that back as a plain literal with no language - the same value in OWL 2, written
     * differently. History said it was undone. Made here as 4.5.29 reads it, since the OWL API
     * the tests run on (4.5.9) reads it back as an xsd:string.
     */
    @Test
    void aDefinitionOpenedAgainAsAPlainLiteralIsStillInEffect() throws IOException {
        List<OWLOntologyChange> changes = accepted("2026-12-05-100000-ollama", DEFINITION);
        OWLAnnotationAssertionAxiom written =
                (OWLAnnotationAssertionAxiom) changes.get(changes.size() - 1).getAxiom();
        OWLLiteral text = written.getValue().asLiteral().get();
        assertTrue(text.getDatatype().isString(), "written as an xsd:string: " + written);
        OWLLiteral readBack = new OWLLiteralImplPlain(text.getLiteral(), "");
        assertTrue(readBack.isRDFPlainLiteral());
        pizza.getOWLOntologyManager().removeAxiom(pizza, written);
        pizza.getOWLOntologyManager().addAxiom(pizza, factory.getOWLAnnotationAssertionAxiom(
                written.getProperty(), written.getSubject(), readBack, written.getAnnotations()));

        DecisionSummary summary = DecisionSummary.of(project).checkedAgainst(pizza,
                "pizza-edit.owl");

        assertEquals("yes", only(summary).get(DecisionSummary.IN_EFFECT),
                only(summary).get("adds"));
        assertTrue(summary.text().contains("of 1 accepted, 1 still in effect."), summary.text());
    }

    /** A removal is in effect while the axiom stays gone. */
    @Test
    void aRemovalPutBackIsNoLongerInEffect() throws IOException {
        OWLAxiom disjoint = factory.getOWLDisjointClassesAxiom(
                factory.getOWLClass(MiniPizza.iri("VegetarianTopping")),
                factory.getOWLClass(MiniPizza.iri("MeatTopping")));
        accepted("2026-12-05-100000-ollama", "action: remove-axiom\naxiom: "
                + AssistantRendering.render(pizza, disjoint));
        assertFalse(pizza.containsAxiom(disjoint));

        DecisionSummary removed = DecisionSummary.of(project).checkedAgainst(pizza,
                "pizza-edit.owl");
        pizza.getOWLOntologyManager().addAxiom(pizza, disjoint);
        DecisionSummary putBack = DecisionSummary.of(project).checkedAgainst(pizza,
                "pizza-edit.owl");

        assertEquals("yes", only(removed).get(DecisionSummary.IN_EFFECT));
        assertEquals("no", only(putBack).get(DecisionSummary.IN_EFFECT));
        assertTrue(putBack.text().contains("0 still in effect and 1 undone or changed since."),
                putBack.text());
    }

    /** An ontology without an IRI: named by its file, or said to have neither. */
    @Test
    void anAnonymousOntologyIsCheckedAndNamed() throws IOException, OWLOntologyCreationException {
        accepted("2026-12-05-100000-ollama", DEFINITION);
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLOntology anonymous = manager.createOntology();
        manager.addAxioms(anonymous, pizza.getAxioms());
        assertFalse(anonymous.getOntologyID().getOntologyIRI().isPresent());
        String unsaved = DecisionSummary.nameOf(anonymous);
        manager.setOntologyDocumentIRI(anonymous, IRI.create(new File(dir, "pizza-edit.owl")));

        DecisionSummary summary = DecisionSummary.of(project).checkedAgainst(anonymous,
                DecisionSummary.nameOf(anonymous));

        assertEquals("no IRI, not saved", unsaved);
        assertEquals("pizza-edit.owl", DecisionSummary.nameOf(anonymous));
        assertEquals("http://example.org/mini-pizza", DecisionSummary.nameOf(pizza),
                "read from a stream, not a file: its IRI");
        assertEquals("yes", only(summary).get(DecisionSummary.IN_EFFECT));
        assertTrue(summary.text().contains("the ontology open now (pizza-edit.owl)"),
                summary.text());
    }

    /** Only what was accepted is checked; a hand-edited row that records no axioms is said. */
    @Test
    void onlyAcceptedRowsWithAxiomsAreChecked() throws IOException {
        Map<String, String> noAxioms = row(QWEN, "Set the definition", "accepted");
        Map<String, String> rejected = row(QWEN, "Add a synonym", "rejected");
        rejected.put("adds", "AnnotationAssertion(<" + MiniPizza.iri("VegetarianPizza") + ">)");
        saved(ProjectFolder.ConversationSharing.PRIVATE, "a", Arrays.asList(noAxioms, rejected));

        DecisionSummary summary = DecisionSummary.of(project).checkedAgainst(pizza, "x.owl");
        List<Map<String, String>> copied = DecisionTable.read(summary.tsv());

        assertEquals("", copied.get(0).get(DecisionSummary.IN_EFFECT));
        assertEquals("", copied.get(1).get(DecisionSummary.IN_EFFECT));
        assertTrue(summary.text().contains("of 1 accepted, 0 still in effect; 1 records no"
                + " axioms to check."), summary.text());
    }

    /** Not checked - no ontology open - the column is there and empty, for a script's sake. */
    @Test
    void uncheckedTheColumnIsThereAndEmpty() throws IOException {
        accepted("2026-12-05-100000-ollama", DEFINITION);

        DecisionSummary summary = DecisionSummary.of(project);

        assertEquals("", only(summary).get(DecisionSummary.IN_EFFECT));
        assertTrue(DecisionTable.read(summary.tsv()).get(0).containsKey(DecisionSummary.IN_EFFECT));
        assertFalse(summary.text().contains("still in effect"), summary.text());
    }

    /**
     * M9 (1.160.0): an accepted test changes no axiom - its file is what it wrote. In effect while
     * the project's src/sparql holds that file, removed since once it does not; never "no axioms
     * to check".
     */
    @Test
    void anAcceptedTestIsCheckedByItsFile() throws IOException {
        File root = new File(dir, "project");
        File sparql = new File(new File(root, "src"), "sparql");
        assertTrue(sparql.mkdirs());
        Files.write(new File(sparql, "cities.rq").toPath(),
                "SELECT ?c WHERE { ?c a ?t }\n".getBytes(StandardCharsets.UTF_8));
        Map<String, String> kept = row(CLAUDE, "Write a test", "accepted");
        kept.put("term", "Which cities are in Italy?");
        kept.put("now", "src/sparql/cities.rq");
        Map<String, String> gone = row(CLAUDE, "Write a test", "accepted");
        gone.put("term", "Which pizzas have no topping?");
        gone.put("now", "src/sparql/no-topping.rq");
        saved(ProjectFolder.ConversationSharing.PRIVATE, "a", Arrays.asList(kept, gone));

        DecisionSummary summary = DecisionSummary.of(project).checkedAgainst(pizza, "x.owl", root,
                null);
        List<Map<String, String>> copied = DecisionTable.read(summary.tsv());

        assertEquals("yes", copied.get(0).get(DecisionSummary.IN_EFFECT));
        assertEquals("no", copied.get(1).get(DecisionSummary.IN_EFFECT));
        assertTrue(summary.text().contains("of 2 accepted, 1 still in effect and 1 test file"
                + " removed since."), summary.text());
        assertFalse(summary.text().contains("no axioms to check"), summary.text());
    }

    /**
     * M15 (1.160.0): an accepted sheet change is in the sheet, not the ontology - a cell in effect
     * while it holds what the card wrote, a new row while a row of the sheet holds its cells.
     */
    @Test
    void anAcceptedSheetChangeIsCheckedInTheSheet() throws IOException {
        File sheets = new File(dir, "templates");
        assertTrue(sheets.mkdirs());
        Files.write(new File(sheets, "pizzas.tsv").toPath(), ("ID\tLabel\tToppings\n"
                + "ID\tLABEL\tA ex:topping\n"
                + "ex:p1\tmargherita\tmozzarella\n"
                + "ex:p2\thawaii\tpineapple\n").getBytes(StandardCharsets.UTF_8));
        saved(ProjectFolder.ConversationSharing.PRIVATE, "a", Arrays.asList(
                sheetRow("row 3 of pizzas, Toppings", "mozzarella"),
                sheetRow("row 4 of pizzas, Toppings", "mushroom"),
                sheetRow("the new row \"hawaii\" of pizzas", "Label: hawaii | Toppings: pineapple"),
                sheetRow("the new row \"funghi\" of pizzas", "Label: funghi | Toppings: mushroom")));

        DecisionSummary summary = DecisionSummary.of(project).checkedAgainst(pizza, "x.owl", null,
                sheets);
        List<String> inEffect = new ArrayList<String>();
        for (Map<String, String> copied : DecisionTable.read(summary.tsv())) {
            inEffect.add(copied.get(DecisionSummary.IN_EFFECT));
        }

        assertEquals(Arrays.asList("yes", "no", "yes", "no"), inEffect);
        assertTrue(summary.text().contains("of 4 accepted, 2 still in effect and 2 sheet changes"
                + " not in the saved sheets."), summary.text());
        assertFalse(summary.text().contains("no axioms to check"), summary.text());
    }

    /** An accepted sheet card's row as the table records it: where, and what it wrote. */
    private static Map<String, String> sheetRow(String where, String now) {
        Map<String, String> row = row(CLAUDE, "Change a sheet", "accepted");
        row.put("term", where);
        row.put("now", now);
        return row;
    }
}

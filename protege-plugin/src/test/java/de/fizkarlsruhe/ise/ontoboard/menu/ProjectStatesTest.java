package de.fizkarlsruhe.ise.ontoboard.menu;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.assistant.MiniPizza;
import de.fizkarlsruhe.ise.ontoboard.proc.ProcessRunner;
import de.fizkarlsruhe.ise.ontoboard.robot.QuestionTests;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyManager;

/**
 * C6 (1.159.0), N1: the facts of a project's state, each worked out cheaply - git asked once for
 * what differs from the newest release, the own terms read for a definition, the competency
 * questions asked as C4 asks them.
 */
class ProjectStatesTest {

    @TempDir
    File root;

    private static final String NS = "http://example.org/state#";

    /** A git that answers one command with these lines, and keeps what it was asked. */
    private static final class Git implements ProcessRunner.Runner {
        final List<List<String>> asked = new ArrayList<List<String>>();
        final List<String> answer;
        final int exit;

        Git(int exit, String... answer) {
            this.exit = exit;
            this.answer = Arrays.asList(answer);
        }

        @Override
        public ProcessRunner.Outcome run(File workingDirectory, List<String> command,
                long timeoutMinutes, ProcessRunner.Sink sink) {
            asked.add(command);
            return new ProcessRunner.Outcome(exit, answer, false);
        }
    }

    private File write(String path, String text) throws IOException {
        File file = new File(root, path);
        file.getParentFile().mkdirs();
        Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
        return file;
    }

    @Test
    void whatDiffersFromTheNewestReleasesTagIsUnreleased() throws IOException {
        File edit = write("src/ontology/pizza-edit.owl", "x");
        Git git = new Git(0, "src/ontology/pizza-edit.owl", "src/ontology/imports/x.owl");

        List<String> changed = ProjectStates.unreleased(root, edit, "v1.0.0", null, git);

        assertEquals(Arrays.asList("src/ontology/pizza-edit.owl",
                "src/ontology/imports/x.owl"), changed);
        assertEquals(Arrays.asList("git", "diff", "--name-only", "v1.0.0", "--",
                "src/ontology"), git.asked.get(0));
    }

    @Test
    void aGitThatCannotAnswerClaimsNothing() throws IOException {
        File edit = write("src/ontology/pizza-edit.owl", "x");

        assertEquals(Collections.<String>emptyList(), ProjectStates.unreleased(root, edit,
                "v1.0.0", null, new Git(128, "fatal: bad revision")));
    }

    @Test
    void anEditFileNewerThanAReleaseFolderIsUnreleased() throws IOException {
        File folder = new File(root, "releases/1.0.0");
        folder.mkdirs();
        File edit = write("src/ontology/pizza-edit.owl", "x");
        assertTrue(folder.setLastModified(edit.lastModified() - 60000L));
        Git git = new Git(0);

        List<String> newer = ProjectStates.unreleased(root, edit, null, folder, git);
        assertTrue(edit.setLastModified(folder.lastModified() - 60000L));
        List<String> older = ProjectStates.unreleased(root, edit, null, folder, git);

        assertEquals(Arrays.asList("src/ontology/pizza-edit.owl"), newer);
        assertEquals(Collections.<String>emptyList(), older);
        assertTrue(git.asked.isEmpty(), "no tag, no git: " + git.asked);
    }

    /**
     * Own terms only, and a definition in either property counts: IAO_0000115 or
     * skos:definition; a term declared in an import, or deprecated, is not asked for one.
     */
    @Test
    void ownTermsWithoutADefinitionAreFound() throws Exception {
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLDataFactory factory = manager.getOWLDataFactory();
        OWLOntology imported = manager.createOntology(IRI.create("http://example.org/imported"));
        OWLOntology ontology = manager.createOntology(IRI.create("http://example.org/state"));
        manager.applyChange(new org.semanticweb.owlapi.model.AddImport(ontology,
                factory.getOWLImportsDeclaration(imported.getOntologyID().getOntologyIRI().get())));
        OWLClass iao = declare(ontology, "Iao", "with IAO");
        OWLClass skos = declare(ontology, "Skos", "with skos");
        declare(ontology, "Zebra", "zebra pizza");
        declare(ontology, "Apple", "apple pizza");
        OWLClass old = declare(ontology, "Old", "old pizza");
        manager.addAxiom(imported, factory.getOWLDeclarationAxiom(
                factory.getOWLClass(IRI.create("http://example.org/imported#Theirs"))));
        manager.addAxiom(ontology, factory.getOWLDeclarationAxiom(
                factory.getOWLClass(IRI.create("http://example.org/imported#Theirs"))));
        manager.addAxiom(ontology, factory.getOWLAnnotationAssertionAxiom(
                factory.getOWLAnnotationProperty(IRI.create(
                        "http://purl.obolibrary.org/obo/IAO_0000115")),
                iao.getIRI(), factory.getOWLLiteral("A definition.")));
        manager.addAxiom(ontology, factory.getOWLAnnotationAssertionAxiom(
                factory.getOWLAnnotationProperty(IRI.create(
                        "http://www.w3.org/2004/02/skos/core#definition")),
                skos.getIRI(), factory.getOWLLiteral("Another.")));
        manager.addAxiom(ontology, factory.getOWLAnnotationAssertionAxiom(
                factory.getOWLDeprecated(), old.getIRI(), factory.getOWLLiteral(true)));

        List<String> labels = new ArrayList<String>();
        List<String> iris = new ArrayList<String>();
        ProjectStates.withoutDefinition(ontology, labels, iris);

        assertEquals(Arrays.asList("apple pizza", "zebra pizza"), labels);
        assertEquals(Arrays.asList(NS + "Apple", NS + "Zebra"), iris);
    }

    private static OWLClass declare(OWLOntology ontology, String name, String label) {
        OWLDataFactory factory = ontology.getOWLOntologyManager().getOWLDataFactory();
        OWLClass owlClass = factory.getOWLClass(IRI.create(NS + name));
        ontology.getOWLOntologyManager().addAxiom(ontology,
                factory.getOWLDeclarationAxiom(owlClass));
        ontology.getOWLOntologyManager().addAxiom(ontology,
                factory.getOWLAnnotationAssertionAxiom(factory.getRDFSLabel(), owlClass.getIRI(),
                        factory.getOWLLiteral(label)));
        return owlClass;
    }

    /** The questions as C4 asks them: one failing, one without a test; one answered is neither. */
    @Test
    void theQuestionsThatFailAndTheOnesWithoutATest() throws IOException {
        String answered = "Every kind of margherita has some topping";
        String failing = "Every kind of named pizza has some topping";
        write("docs/requirements.md", "# Requirements\n\n## Competency questions\n\n"
                + "| CQ | Question | Story | Test |\n|---|---|---|---|\n"
                + "| CQ1 | " + answered + " | S1 | `src/sparql/"
                + QuestionTests.fileNameFor(answered) + "` |\n"
                + "| CQ2 | " + failing + " | S1 | `src/sparql/"
                + QuestionTests.fileNameFor(failing) + "` |\n"
                + "| CQ3 | Which cities are in Italy? | S2 | `src/sparql/cq1_....rq` |\n");
        test(answered, "Margherita");
        test(failing, "NamedPizza");

        List<String> notAnswered = new ArrayList<String>();
        List<String> noTest = new ArrayList<String>();
        ProjectStates.questions(root, MiniPizza.load(), notAnswered, noTest);

        assertAll(
                () -> assertEquals(Arrays.asList(failing), notAnswered),
                () -> assertEquals(Arrays.asList("Which cities are in Italy?"), noTest));
    }

    private void test(String question, String localClass) throws IOException {
        write("src/sparql/" + QuestionTests.fileNameFor(question), QuestionTests.query(
                QuestionTests.Template.EVERY_SUBCLASS_HAS_SOME, question,
                MiniPizza.iri(localClass), MiniPizza.iri("hasTopping"), null, 0));
    }

    /**
     * 1.160.0, M21: a save without edits re-reads git and the files' times, not every test - the
     * questions' answers are kept until the ontology or the tests change.
     */
    @Test
    void aSaveWithoutEditsAsksNoTestAgain() throws IOException {
        String question = "Every kind of margherita has some topping";
        write("docs/requirements.md", "# Requirements\n\n## Competency questions\n\n"
                + "| CQ | Question | Story | Test |\n|---|---|---|---|\n"
                + "| CQ1 | " + question + " | S1 | `src/sparql/"
                + QuestionTests.fileNameFor(question) + "` |\n");
        test(question, "Margherita");
        File edit = write("src/ontology/pizza-edit.owl", "x");
        OWLOntology pizza = MiniPizza.load();
        ProjectStates.Answers answers = new ProjectStates.Answers();
        final int[] runs = {0};
        de.fizkarlsruhe.ise.ontoboard.assistant.questions.ProjectQuestions.QueryRunner counting =
                (data, sparql, limit) -> {
                    runs[0]++;
                    return de.fizkarlsruhe.ise.ontoboard.assistant.questions.ProjectQuestions.JENA
                            .run(data, sparql, limit);
                };

        ProjectStates.of(inputs(edit, pizza, 7L, answers, counting));
        assertTrue(edit.setLastModified(edit.lastModified() + 5000L));
        ProjectState saved = ProjectStates.of(inputs(edit, pizza, 7L, answers, counting));
        int afterTheSave = runs[0];
        ProjectStates.of(inputs(edit, pizza, 8L, answers, counting));

        assertAll(
                () -> assertEquals(1, afterTheSave, "one run for the ask and the save"),
                () -> assertTrue(saved.getFailing().isEmpty() && saved.getWithoutTest().isEmpty(),
                        "the kept answers: " + saved.getFailing() + saved.getWithoutTest()),
                () -> assertEquals(2, runs[0], "an edit asks again"));
    }

    private ProjectStates.Inputs inputs(File edit, OWLOntology ontology, long changes,
            ProjectStates.Answers answers,
            de.fizkarlsruhe.ise.ontoboard.assistant.questions.ProjectQuestions.QueryRunner runner) {
        ProjectStates.Inputs inputs = new ProjectStates.Inputs(edit, ontology);
        inputs.git = new Git(0);
        inputs.runner = runner;
        inputs.answers = answers;
        inputs.questionsKey = ProjectStateCache.questionsKeyOf(edit, ontology, changes);
        return inputs;
    }

    /** The whole state, from the inputs: an ontology in no project is the guide's first step. */
    @Test
    void anOntologyInNoProjectStartsWithTheGuidesFirstStep() {
        ProjectStates.Inputs inputs = new ProjectStates.Inputs(null, MiniPizza.load());
        inputs.git = new Git(0);

        ProjectState state = ProjectStates.of(inputs);

        assertEquals(ProjectState.Kind.GUIDE, state.next().getKind());
        assertEquals("project", state.next().getId());
        assertFalse(state.withoutDefinitionLabels().isEmpty(),
                "MiniPizza has classes with no definition");
    }

    /** A project at the end of the guide's path: every step of it done. */
    private static Guide.Facts finished() {
        Guide.Facts facts = new Guide.Facts();
        facts.inProject = true;
        facts.hasRequirements = true;
        facts.patterns = 1;
        facts.importModules = 2;
        facts.ownClasses = 10;
        facts.ownTests = 3;
        facts.releases = 2;
        facts.gitRepository = true;
        return facts;
    }

    /**
     * A git that does not answer is not "nothing waits" (1.160.0, M25): what could not be read
     * is said, in the step and in the chip; a diff git did not answer is said too.
     */
    @Test
    void aGitFailureIsNotNothingWaits() throws Exception {
        File edit = write("src/ontology/pizza-edit.owl", "x");
        write(".git/HEAD", "ref: refs/heads/main\n");
        ProjectState.Builder state = ProjectState.builder(finished());
        ProjectStates.sinceTheNewestRelease(state, root, edit,
                new Git(128, "fatal: unsafe repository"));
        List<String> unread = new ArrayList<String>();
        List<String> changed = ProjectStates.unreleased(root, edit, "v1.0.0", null,
                new Git(128, "fatal: bad revision 'v1.0.0'"), unread);
        ProjectState made = state.make();
        ProjectState.Step step = made.next();
        String chip = WhatNext.describe(made, step);

        assertAll(
                () -> assertEquals(ProjectState.Kind.NONE, step.getKind()),
                () -> assertTrue(step.getWords().contains("could not read"), step.getWords()),
                () -> assertTrue(step.getWords().contains("git"), step.getWords()),
                () -> assertTrue(chip.contains("could not read"), chip),
                () -> assertTrue(changed.isEmpty(), "no claim on a guess"),
                () -> assertTrue(unread.toString().contains("bad revision"), "said: " + unread));
    }

    /** Nothing that reads the ontology is left to the event thread's next edit to break. */
    @Test
    void anUnreadableOntologyIsTheGuidesFactsAlone() {
        ProjectStates.Inputs inputs = new ProjectStates.Inputs(null, MiniPizza.load());
        inputs.git = new Git(0);
        inputs.definitions = (ontology, labels, iris) -> {
            throw new java.util.ConcurrentModificationException("edited meanwhile");
        };

        ProjectState state = ProjectStates.of(inputs);

        assertTrue(state.withoutDefinitionLabels().isEmpty());
        assertEquals("project", state.next().getId());
    }

    /** A doubled space and a placeholder: findings the check marks with or without an ontology. */
    private static final String MENU = "ID\tLabel\tComment\nID\tLABEL\tA rdfs:comment\n"
            + "ex:a\tAnchovy  pizza\tSalty.\nex:b\tBianca\tTODO\n";

    /**
     * 1.160.0, F3 (Claude in a probe): asked What next? before the Sheets tab had been shown, the
     * chip said "The open sheets' findings: none" while the sheets had 180, and Claude said to
     * release. With no editor, the findings are read from the sheet files, as the editor counts.
     */
    @Test
    void sheetFindingsAreReadFromTheFilesWhenNoEditorHasThem() throws IOException {
        File edit = write("src/ontology/pizza-edit.owl", "x");
        File sheets = write("src/templates/menu.tsv", MENU).getParentFile();
        OWLOntology pizza = MiniPizza.load();
        ProjectStates.Inputs inputs = new ProjectStates.Inputs(edit, pizza);
        inputs.git = new Git(0);
        inputs.sheetFolder = sheets;

        ProjectState state = ProjectStates.of(inputs);
        int editors = de.fizkarlsruhe.ise.ontoboard.sheet.SheetBook.open(sheets)
                .against(pizza, "the open ontology").audit("menu").size();
        String chip = WhatNext.describe(state, state.next());

        assertAll(
                () -> assertTrue(editors > 0, "the sheet has findings"),
                () -> assertEquals(Collections.singletonMap("menu", editors),
                        state.getSheetFindings()),
                () -> assertTrue(chip.contains("- The sheets' findings: menu " + editors), chip));
    }

    /**
     * A sheet folder that cannot be read is said, never counted as no findings (1.160.0, F3 with
     * M25's rule): the chip's "none" would otherwise be a claim.
     */
    @Test
    void anUnreadableSheetFolderIsSaidNotCountedAsNone() throws IOException {
        File edit = write("src/ontology/pizza-edit.owl", "x");
        File sheets = write("src/templates/menu.tsv", MENU).getParentFile();
        ProjectStates.Inputs inputs = new ProjectStates.Inputs(edit, MiniPizza.load());
        inputs.git = new Git(0);
        inputs.sheetFolder = sheets;
        inputs.sheetReader = (folder, ontology) -> {
            throw new java.util.ConcurrentModificationException("edited meanwhile");
        };

        ProjectState state = ProjectStates.of(inputs);

        assertTrue(state.getSheetFindings().isEmpty());
        assertTrue(state.getUnread().toString().contains("the sheets' findings (edited meanwhile)"),
                "unread: " + state.getUnread());
    }
}

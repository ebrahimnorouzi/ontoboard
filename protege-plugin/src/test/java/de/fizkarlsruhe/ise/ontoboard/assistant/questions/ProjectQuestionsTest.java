package de.fizkarlsruhe.ise.ontoboard.assistant.questions;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.assistant.MiniPizza;
import de.fizkarlsruhe.ise.ontoboard.robot.QuestionTests;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.semanticweb.owlapi.model.OWLOntology;

/**
 * A project's competency questions (1.159.0, Phase 3, C4): from its tests in {@code src/sparql}
 * and its requirements table, each with a state OntoBoard computes - never one a model guesses.
 */
class ProjectQuestionsTest {

    @TempDir
    File root;

    private final OWLOntology pizza = MiniPizza.load();

    private static final String MARGHERITA = "Every kind of margherita has some topping";
    private static final String NAMED = "Every kind of named pizza has some topping";

    private void write(String path, String text) throws IOException {
        File file = new File(root, path);
        file.getParentFile().mkdirs();
        Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
    }

    private void test(String question, String localClass) throws IOException {
        write("src/sparql/" + QuestionTests.fileNameFor(question), QuestionTests.query(
                QuestionTests.Template.EVERY_SUBCLASS_HAS_SOME, question,
                MiniPizza.iri(localClass), MiniPizza.iri("hasTopping"), null, 0));
    }

    /** The guide's table, its Test column naming one file and holding the placeholder in two. */
    private void requirements() throws IOException {
        write("docs/requirements.md", "# Requirements\n\n## Competency questions\n\n"
                + "| CQ | Question | Story | Test |\n|---|---|---|---|\n"
                + "| CQ1 | " + MARGHERITA + " | S1 | `src/sparql/"
                + QuestionTests.fileNameFor(MARGHERITA) + "` |\n"
                + "| CQ2 | " + NAMED.toLowerCase(java.util.Locale.ROOT) + " | S1 |"
                + " `src/sparql/cq1_....rq` |\n"
                + "| CQ3 | Which cities are in Italy? | S2 | `src/sparql/cq1_....rq` |\n\n"
                + "## Contextual statements\n\n- \n");
    }

    private static Question find(List<Question> all, String words) {
        for (Question question : all) {
            if (question.getWords().equalsIgnoreCase(words)) {
                return question;
            }
        }
        return null;
    }

    /**
     * A row is joined to its test by the Test column's path, or by the test's first line read as
     * the question, spaces and case aside; a row with neither has no test; a test with no row is
     * a question of its own.
     */
    @Test
    void bothPlacesAreJoined() throws IOException {
        requirements();
        test(MARGHERITA, "Margherita");
        test(NAMED, "NamedPizza");
        test("Every kind of pizza has some topping", "Pizza");
        List<Question> all = ProjectQuestions.of(root, pizza);
        Question cq1 = find(all, MARGHERITA);
        Question cq2 = find(all, NAMED);
        Question cq3 = find(all, "Which cities are in Italy?");
        Question own = find(all, "Every kind of pizza has some topping");
        assertAll(
                () -> assertEquals(4, all.size(), "four questions: " + all),
                () -> assertTrue(cq1 != null && "CQ1".equals(cq1.getId()) && cq1.getFile() != null,
                        "CQ1 by its path: " + cq1),
                () -> assertTrue(cq2 != null && "CQ2".equals(cq2.getId()) && cq2.getFile() != null,
                        "CQ2 by its first line: " + cq2),
                () -> assertTrue(cq3 != null && cq3.getFile() == null
                        && cq3.getState() == Question.State.NO_TEST, "CQ3 has no test: " + cq3),
                () -> assertTrue(own != null && own.getId() == null && own.getFile() != null,
                        "a test with no row: " + own));
    }

    private static Question.State stateOf(List<Question> all, String words) {
        Question found = find(all, words);
        return found == null ? null : found.getState();
    }

    /** Each state, computed: passing, failing, no test, a class gone, a query that cannot run. */
    @Test
    void eachStateIsComputed() throws IOException {
        requirements();
        test(MARGHERITA, "Margherita");
        test(NAMED, "NamedPizza");
        test("Every kind of calzone has some topping", "Calzone");
        write("src/sparql/broken.rq", "# Nothing is broken\nSELEC ?term WHERE { }\n");
        List<Question> all = ProjectQuestions.of(root, pizza);
        Question named = find(all, NAMED);
        String breaking = named == null ? "(no such question)" : named.getBreaking().toString();
        assertAll(
                () -> assertEquals(Question.State.ANSWERED, stateOf(all, MARGHERITA)),
                () -> assertEquals(Question.State.NOT_ANSWERED, stateOf(all, NAMED)),
                () -> assertTrue(breaking.toLowerCase(java.util.Locale.ROOT).contains("named"),
                        "what breaks it: " + breaking),
                () -> assertEquals(Question.State.NO_TEST,
                        stateOf(all, "Which cities are in Italy?")),
                () -> assertEquals(Question.State.TERMS_MISSING,
                        stateOf(all, "Every kind of calzone has some topping")),
                () -> assertEquals(Question.State.CANNOT_RUN, stateOf(all, "Nothing is broken")));
    }

    /**
     * A test on a class that is gone passes - nothing is left to break it - but the question is
     * not answered: its state says which term is missing.
     */
    @Test
    void aGoneClassIsNeverAnswered() throws IOException {
        test("Every kind of calzone has some topping", "Calzone");
        List<Question> all = ProjectQuestions.of(root, pizza);
        assertEquals(1, all.size(), "one question: " + all);
        Question calzone = all.get(0);
        assertAll(
                () -> assertEquals(Question.State.TERMS_MISSING, calzone.getState()),
                () -> assertTrue(calzone.getMissing().toString().contains("Calzone"),
                        "the term named: " + calzone.getMissing()));
    }

    /**
     * A full IRI that is no term of the ontology's own kind - here the ontology's IRI, used as a
     * value - is not a missing term: the test is asked (1.160.0, M24). A term in the ontology's
     * namespace that is gone still is ({@link #aGoneClassIsNeverAnswered}).
     */
    @Test
    void anIriOutsideTheOntologysNamespacesIsNotAMissingTerm() throws IOException {
        write("src/sparql/defined_here.rq", "# Every term is defined in this ontology\n"
                + "SELECT ?term WHERE { ?term <http://www.w3.org/2000/01/rdf-schema#isDefinedBy>"
                + " ?where . FILTER (?where != <http://example.org/mini-pizza>) }\n");
        List<Question> all = ProjectQuestions.of(root, pizza);
        Question.State state = stateOf(all, "Every term is defined in this ontology");
        assertTrue(state == Question.State.ANSWERED || state == Question.State.NOT_ANSWERED,
                "asked, not missing a term: " + state + " " + all);
    }

    /**
     * A test written by hand that asks another endpoint is not run (1.160.0, M29): a project
     * test asks the ontology. 127.0.0.1:9 would refuse at once, so no network is reached either.
     */
    @Test
    void aTestWithServiceIsNotRun() throws IOException {
        write("src/sparql/remote.rq", "# Nothing is asked elsewhere\n"
                + "SELECT ?term WHERE { SERVICE <http://127.0.0.1:9/sparql> { ?term a ?kind } }\n");
        List<Question> all = ProjectQuestions.of(root, pizza);
        Question remote = find(all, "Nothing is asked elsewhere");
        assertAll(
                () -> assertEquals(Question.State.CANNOT_RUN, remote == null ? null
                        : remote.getState(), String.valueOf(all)),
                () -> assertTrue(remote != null && String.valueOf(remote.getWhy())
                        .contains("remote endpoint"), "why: " + remote));
    }

    /**
     * The same when the endpoint is named under a prefix (the final review's finding 9): Jena
     * writes it back as a prefixed name, which a reading of the text did not see.
     */
    @Test
    void aTestWithServiceUnderAPrefixIsNotRun() throws IOException {
        write("src/sparql/remote.rq", "# Nothing is asked elsewhere\n"
                + "PREFIX : <http://127.0.0.1:9/>\n"
                + "SELECT ?term WHERE { SERVICE :sparql { ?term a ?kind } }\n");
        List<Question> all = ProjectQuestions.of(root, pizza);
        Question remote = find(all, "Nothing is asked elsewhere");
        assertAll(
                () -> assertEquals(Question.State.CANNOT_RUN, remote == null ? null
                        : remote.getState(), String.valueOf(all)),
                () -> assertTrue(remote != null && String.valueOf(remote.getWhy())
                        .contains("remote endpoint"), "why: " + remote));
    }

    /**
     * Whatever the check before it misses, the runner a project test is asked with sends nothing
     * to another endpoint (the final review's finding 9): Jena is told SERVICE is not allowed,
     * and refuses it before any HTTP code runs. The endpoint is a socket listening on this
     * computer, so a request would be seen, not only an error. (Here, as in the plugin's jar,
     * Jena's HTTP code cannot run anyway: httpclient 4.3.6 lacks a method Jena 3.17 calls.)
     */
    @Test
    void theRunnerSendsNothingToAnotherEndpoint() throws Exception {
        try (java.net.ServerSocket endpoint = new java.net.ServerSocket(0, 1,
                java.net.InetAddress.getByName("127.0.0.1"))) {
            String sparql = "SELECT ?t WHERE { SERVICE <http://127.0.0.1:"
                    + endpoint.getLocalPort() + "/sparql> { ?t ?p ?o } }";
            java.util.concurrent.atomic.AtomicReference<Throwable> said =
                    new java.util.concurrent.atomic.AtomicReference<Throwable>();
            Thread asking = new Thread(() -> {
                try {
                    ProjectQuestions.JENA.run(
                            () -> org.apache.jena.query.DatasetFactory.create(), sparql, 5000L);
                } catch (Throwable stopped) {
                    said.set(stopped);
                }
            }, "asks-a-test");
            asking.setDaemon(true);
            asking.start();
            endpoint.setSoTimeout(200);
            boolean reached = false;
            // Watched while the runner runs, and once more after it has finished.
            for (int look = 0; look < 50 && !reached; look++) {
                boolean finished = !asking.isAlive();
                try (java.net.Socket request = endpoint.accept()) {
                    reached = true;
                } catch (java.net.SocketTimeoutException nothing) {
                    if (finished) {
                        break;
                    }
                }
            }
            asking.join(10000L);
            assertFalse(reached, "a request reached the endpoint the test names");
            assertTrue(said.get() != null && String.valueOf(said.get().getMessage())
                    .contains("SERVICE not allowed"), "the runner refused it itself: " + said.get());
        }
    }

    /**
     * A test that cannot finish does not hold What next?: it is stopped at its limit and is one
     * that cannot be asked, saying it took too long (1.160.0, M20). The stand-in runner blocks
     * until it is cancelled - no real slow query, no small limit given to a real one.
     */
    @Test
    void aTestThatCannotFinishIsCannotRun() throws Exception {
        test(MARGHERITA, "Margherita");
        java.util.concurrent.CountDownLatch never = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch cancelled =
                new java.util.concurrent.CountDownLatch(1);
        ProjectQuestions.QueryRunner blocks = (data, sparql, limit) -> {
            try {
                never.await();
            } catch (InterruptedException stopped) {
                cancelled.countDown();
                Thread.currentThread().interrupt();
            }
            throw new IllegalStateException("stopped");
        };
        long start = System.nanoTime();
        List<Question> all = ProjectQuestions.of(root, pizza,
                de.fizkarlsruhe.ise.ontoboard.robot.OntologyDataset::modelOf, blocks, 200L);
        long took = (System.nanoTime() - start) / 1000000L;
        Question margherita = find(all, MARGHERITA);
        boolean stopped = cancelled.await(5, java.util.concurrent.TimeUnit.SECONDS);
        assertAll(
                () -> assertEquals(Question.State.CANNOT_RUN, margherita == null ? null
                        : margherita.getState(), String.valueOf(all)),
                () -> assertTrue(margherita != null && String.valueOf(margherita.getWhy())
                        .contains("took longer than"), "why: " + margherita),
                () -> assertTrue(took < 10000L, "not held: " + took + " ms"),
                () -> assertTrue(stopped, "the run is cancelled, not left running"));
    }

    /** The guide's starter test and the label check are not questions. */
    @Test
    void theStarterTestIsNoQuestion() throws IOException {
        write("src/sparql/cq1_your_first_test.rq",
                "# CQ1: <the rule>\nSELECT ?term WHERE { ?term a :ReplaceThisWithYourRule }\n");
        write("src/sparql/check_labels.rq", "# Every class has a label\nSELECT ?term WHERE { }\n");
        assertEquals(0, ProjectQuestions.of(root, pizza).size());
    }

    /**
     * The chip the assistant is given says each question's state as computed, and how: asked of
     * the asserted axioms with the imports, no reasoner run. The model words the states; it never
     * decides them.
     */
    @Test
    void theChipSaysEachState() throws IOException {
        requirements();
        test(MARGHERITA, "Margherita");
        test(NAMED, "NamedPizza");
        test("Every kind of calzone has some topping", "Calzone");
        write("src/sparql/broken.rq", "# Nothing is broken\nSELEC ?term WHERE { }\n");
        de.fizkarlsruhe.ise.ontoboard.assistant.context.ContextItem chip =
                ProjectQuestions.chip(ProjectQuestions.of(root, pizza));
        String text = chip.getText();
        assertAll(
                () -> assertEquals("Competency questions", chip.getTitle()),
                () -> assertTrue(text.contains("asserted axioms with the imports"), text),
                () -> assertTrue(text.contains("CQ1 \"" + MARGHERITA + "\": answered"), text),
                () -> assertTrue(text.contains("not answered yet") && text.contains("named pizza")
                        || text.contains("NamedPizza"), text),
                () -> assertTrue(text.contains("CQ3 \"Which cities are in Italy?\": no test yet"),
                        text),
                () -> assertTrue(text.contains("Calzone"), "the missing term: " + text),
                () -> assertTrue(text.contains("cannot be asked"), text));
    }

    /**
     * A table with more columns is read by its headings (L5's probe on the pizza example:
     * {@code | CQ | Question | Story | Answered by | Test |}): the Test column is the one named
     * so, and a cell that names no .rq file ("reasoned release", "-") is no test.
     */
    @Test
    void aTableWithMoreColumnsIsReadByItsHeadings() throws IOException {
        write("docs/xd/requirements.md", "## Competency questions\n\n"
                + "| CQ | Question | Story | Answered by | Test |\n|---|---|---|---|---|\n"
                + "| CQ1 | What are the base and the toppings of a pizza? | S1 |"
                + " `docs/cq/cq1-components.rq` | `src/sparql/"
                + QuestionTests.fileNameFor(MARGHERITA) + "` |\n"
                + "| CQ3 | Which pizzas are spicy? | S1 | `docs/cq/cq3.rq` | reasoned release |\n"
                + "| CQ7 | Which pizzas cost less than 10 euros? | S3 | `docs/cq/cq7.rq` | - |\n");
        test(MARGHERITA, "Margherita");
        List<Question> all = ProjectQuestions.of(root, pizza);
        Question cq1 = find(all, "What are the base and the toppings of a pizza?");
        assertAll(
                () -> assertEquals(3, all.size(), "the three rows, the test joined: " + all),
                () -> assertTrue(cq1 != null && cq1.getFile() != null
                        && cq1.getFile().endsWith(QuestionTests.fileNameFor(MARGHERITA)),
                        "CQ1 by the Test column: " + cq1),
                () -> assertEquals(Question.State.ANSWERED, stateOf(all,
                        "What are the base and the toppings of a pizza?")),
                () -> assertEquals(Question.State.NO_TEST, stateOf(all, "Which pizzas are spicy?")),
                () -> assertEquals(Question.State.NO_TEST,
                        stateOf(all, "Which pizzas cost less than 10 euros?")));
    }

    /**
     * E1 (M4): the ontology is made RDF once for all of a project's tests - with no model set up
     * this runs at every save - not once per test.
     */
    @Test
    void theOntologyIsMadeRdfOnceForAllItsTests() throws IOException {
        test(MARGHERITA, "Margherita");
        test(NAMED, "NamedPizza");
        test("Every kind of pizza has some topping", "Pizza");
        int[] made = {0};
        List<Question> all = ProjectQuestions.of(root, pizza, ontology -> {
            made[0]++;
            return de.fizkarlsruhe.ise.ontoboard.robot.OntologyDataset.modelOf(ontology);
        });
        List<Question> before = ProjectQuestions.of(root, pizza);
        assertAll(
                () -> assertEquals(3, all.size(), all.toString()),
                () -> assertEquals(1, made[0], "made once"),
                () -> assertEquals(stateOf(before, MARGHERITA), stateOf(all, MARGHERITA)),
                () -> assertEquals(stateOf(before, NAMED), stateOf(all, NAMED)));
    }
}

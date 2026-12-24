package de.fizkarlsruhe.ise.ontoboard.assistant.questions;

import de.fizkarlsruhe.ise.ontoboard.model.DisplayLabels;
import de.fizkarlsruhe.ise.ontoboard.robot.OntologyDataset;
import de.fizkarlsruhe.ise.ontoboard.robot.QuestionTests;
import de.fizkarlsruhe.ise.ontoboard.robot.SparqlQuery;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.jena.query.Dataset;
import org.apache.jena.query.DatasetFactory;
import org.apache.jena.rdf.model.Model;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLEntity;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.parameters.Imports;

/**
 * A project's competency questions (1.159.0, Phase 3, C4), from both places they are kept: its
 * tests, {@code src/sparql/*.rq}, whose first line is the question; and the requirements table the
 * guide writes, {@code | CQ | Question | Story | Test |}. A row is joined to its test by the Test
 * column's path, or by the test's first line read as the question.
 *
 * <p>Each question's state is computed here, never guessed by a model: its test asked of the
 * asserted axioms with the imports, as Build's {@code question_test} asks it. A test that names a
 * term the ontology does not have is not answered, though it passes: nothing is left to break it.
 * No Swing; it runs the queries, so its caller runs it off the event thread.
 */
public final class ProjectQuestions {

    /** How many of the terms that break a rule are named. */
    static final int NAMED = 10;

    /** A row of the requirements table: {@code | CQ2 | question | ... |}. */
    private static final Pattern ROW = Pattern.compile("^\\s*\\|\\s*(CQ\\d+)\\s*\\|.*$");

    /** The table's heading row: {@code | CQ | Question | Story | Test |}, or with more columns. */
    private static final Pattern HEADING = Pattern.compile("^\\s*\\|\\s*CQ\\s*\\|.*$",
            Pattern.CASE_INSENSITIVE);

    /** An IRI written in full in a query, outside its PREFIX lines. */
    private static final Pattern IRI_IN = Pattern.compile("<([^<>\\s]+)>");

    /** Namespaces a query uses that are no term of the ontology's. */
    private static final List<String> VOCABULARY = Arrays.asList(
            "http://www.w3.org/1999/02/22-rdf-syntax-ns#", "http://www.w3.org/2000/01/rdf-schema#",
            "http://www.w3.org/2002/07/owl#", "http://www.w3.org/2001/XMLSchema#");

    private ProjectQuestions() {
    }

    /**
     * How a project's test is asked (1.160.0, M20): of the ontology as RDF, stopped once it has
     * run {@code limitMillis}.
     */
    public interface QueryRunner {
        SparqlQuery.Answer run(Supplier<Dataset> data, String sparql, long limitMillis);
    }

    /**
     * Asked by Jena, which stops a query at its limit and, told so, refuses SERVICE (the final
     * review's finding 9).
     */
    public static final QueryRunner JENA = SparqlQuery::runAsATest;

    /**
     * How long What next? and the questions' chip wait for one test (1.160.0, M20); Build asks
     * every test with no limit.
     */
    static final long LIMIT_MILLIS = 30000L;

    /** How much longer than its limit a runner is given to stop itself before it is stopped. */
    private static final long GRACE_MILLIS = 2000L;

    /** Where tests are asked, so one that cannot finish is left behind, not waited for. */
    private static final java.util.concurrent.ExecutorService ASKING =
            java.util.concurrent.Executors.newCachedThreadPool(runnable -> {
                Thread thread = new Thread(runnable, "OntoBoard project test");
                thread.setDaemon(true);
                return thread;
            });

    /** Every question of the project in {@code root}, each with its state in {@code ontology}. */
    public static List<Question> of(File root, OWLOntology ontology) {
        return of(root, ontology, OntologyDataset::modelOf);
    }

    /**
     * The same, each test asked by {@code runner} with What next?'s limit (1.160.0, M21): Jena,
     * or a stand-in that counts the runs.
     */
    public static List<Question> of(File root, OWLOntology ontology, QueryRunner runner) {
        return of(root, ontology, OntologyDataset::modelOf, runner, LIMIT_MILLIS);
    }

    /**
     * The same, the ontology made RDF by {@code toModel} (E1, 1.159.0, M4): once for all of the
     * project's tests, and only when one of them is asked.
     */
    public static List<Question> of(File root, final OWLOntology ontology,
            final Function<OWLOntology, Model> toModel) {
        return of(root, ontology, toModel, JENA, LIMIT_MILLIS);
    }

    /**
     * The same, each test asked by {@code runner} and given {@code limitMillis} (1.160.0, M20):
     * one that takes longer is stopped and cannot be asked, and the next is asked.
     */
    static List<Question> of(File root, final OWLOntology ontology,
            final Function<OWLOntology, Model> toModel, QueryRunner runner, long limitMillis) {
        // Made once, when the first test is asked: every test reads the same ontology. One at a
        // time: a test stopped while it was being made leaves it to the next.
        final Dataset[] made = new Dataset[1];
        Supplier<Dataset> data = () -> {
            synchronized (made) {
                if (made[0] == null) {
                    made[0] = DatasetFactory.create(toModel.apply(ontology));
                }
                return made[0];
            }
        };
        List<String[]> rows = rows(root);
        List<File> tests = tests(root);
        Set<File> joined = new LinkedHashSet<File>();
        List<Question> questions = new ArrayList<Question>();
        for (String[] row : rows) {
            File file = null;
            if (row[2] != null) {
                File named = new File(root, row[2]);
                for (File test : tests) {
                    if (!joined.contains(test) && sameFile(test, named)) {
                        file = test;
                    }
                }
            }
            if (file == null) {
                for (File test : tests) {
                    if (file == null && !joined.contains(test)
                            && sameQuestion(questionOf(test), row[1])) {
                        file = test;
                    }
                }
            }
            if (file != null) {
                joined.add(file);
            }
            questions.add(ask(root, ontology, row[0], row[1], file, data, runner, limitMillis));
        }
        for (File test : tests) {
            if (!joined.contains(test)) {
                String words = questionOf(test);
                questions.add(ask(root, ontology, null, words.isEmpty() ? test.getName() : words,
                        test, data, runner, limitMillis));
            }
        }
        return questions;
    }

    /**
     * The chip the assistant is given: the questions and their states, as computed here
     * (1.159.0, C4).
     */
    public static de.fizkarlsruhe.ise.ontoboard.assistant.context.ContextItem chip(
            List<Question> questions) {
        return de.fizkarlsruhe.ise.ontoboard.assistant.context.ContextItem.result(
                "Competency questions", describe(questions));
    }

    /** The questions and their states, one line each, and how the states were found. */
    public static String describe(List<Question> questions) {
        if (questions.isEmpty()) {
            return "This project has no competency questions yet: no test in src/sparql, and no"
                    + " question in its requirements table.";
        }
        StringBuilder out = new StringBuilder("The project's competency questions, each with its"
                + " state as OntoBoard computed it: its test asked of the asserted axioms with the"
                + " imports, as Build's question_test asks it. No reasoner was run.\n");
        for (Question question : questions) {
            out.append("- ").append(question.getId() == null ? "" : question.getId() + " ")
                    .append('"').append(question.getWords()).append("\": ")
                    .append(question.getState().getWords());
            switch (question.getState()) {
                case NOT_ANSWERED:
                    int count = question.getBreakingCount();
                    out.append(": ").append(count)
                            .append(count == 1 ? " term breaks" : " terms break")
                            .append(" its rule: ").append(String.join(", ", question.getBreaking()))
                            .append(count > question.getBreaking().size() ? ", ..." : "");
                    break;
                case TERMS_MISSING:
                    out.append(": ").append(String.join(", ", question.getMissing()));
                    break;
                case CANNOT_RUN:
                    out.append(": ").append(question.getWhy());
                    break;
                default:
                    break;
            }
            if (question.getFile() != null) {
                out.append(" (").append(question.getFile()).append(')');
            }
            out.append('\n');
        }
        return out.toString().trim();
    }

    /** The requirements table's rows with a question: id, question, test path or null. */
    static List<String[]> rows(File root) {
        File xd = new File(root, "docs/xd/requirements.md");
        File document = xd.isFile() ? xd : new File(root, "docs/requirements.md");
        List<String[]> rows = new ArrayList<String[]>();
        if (!document.isFile()) {
            return rows;
        }
        // The guide's columns, unless a heading row says otherwise: the pizza example's table has
        // an "Answered by" column before its Test (1.159.0, L5's probe).
        int question = 1;
        int test = 3;
        try {
            for (String line : Files.readAllLines(document.toPath(), StandardCharsets.UTF_8)) {
                List<String> cells = cells(line);
                if (HEADING.matcher(line).matches()) {
                    for (int i = 0; i < cells.size(); i++) {
                        String heading = cells.get(i).toLowerCase(Locale.ROOT);
                        if (heading.equals("question")) {
                            question = i;
                        } else if (heading.equals("test")) {
                            test = i;
                        }
                    }
                    continue;
                }
                Matcher row = ROW.matcher(line);
                if (!row.matches() || cells.size() <= question || cells.get(question).isEmpty()) {
                    continue;
                }
                String path = cells.size() > test ? cells.get(test).replace("`", "").trim() : "";
                rows.add(new String[] {row.group(1), cells.get(question),
                    !path.endsWith(".rq") || path.contains("....") ? null : path});
            }
        } catch (IOException | RuntimeException unreadable) {
            return rows;
        }
        return rows;
    }

    /** A table row's cells, trimmed, without the empty ones outside its first and last bar. */
    private static List<String> cells(String line) {
        List<String> cells = new ArrayList<String>();
        String row = line.trim();
        if (!row.startsWith("|")) {
            return cells;
        }
        String[] parts = row.substring(1, row.endsWith("|") ? row.length() - 1 : row.length())
                .split("\\|", -1);
        for (String part : parts) {
            cells.add(part.trim());
        }
        return cells;
    }

    /**
     * The project's tests, by name: every {@code .rq} but the label check and the guide's
     * starter.
     */
    static List<File> tests(File root) {
        List<File> tests = new ArrayList<File>();
        File[] files = new File(root, "src/sparql").listFiles();
        if (files == null) {
            return tests;
        }
        Arrays.sort(files);
        for (File file : files) {
            if (file.isFile() && file.getName().endsWith(".rq")
                    && !file.getName().equals("check_labels.rq")
                    && !read(file).contains(":ReplaceThisWithYourRule")) {
                tests.add(file);
            }
        }
        return tests;
    }

    /** A test's question: its first line without the {@code #}. */
    static String questionOf(File test) {
        String text = read(test);
        int end = text.indexOf('\n');
        String first = (end < 0 ? text : text.substring(0, end)).trim();
        return first.startsWith("#") ? first.substring(1).trim() : "";
    }

    private static boolean sameFile(File one, File other) {
        try {
            return one.getCanonicalFile().equals(other.getCanonicalFile());
        } catch (IOException unknown) {
            return one.getAbsoluteFile().equals(other.getAbsoluteFile());
        }
    }

    /** One question in other spaces or case, with or without its "CQ2:" or its question mark. */
    static boolean sameQuestion(String one, String other) {
        return !normal(one).isEmpty() && normal(one).equals(normal(other));
    }

    private static String normal(String words) {
        return words == null ? "" : words.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").trim()
                .replaceFirst("^cq\\d+\\s*:\\s*", "").replaceAll("[\\s?.!]+$", "");
    }

    private static Question ask(File root, OWLOntology ontology, String id, String words,
            File file, Supplier<Dataset> data, QueryRunner runner, long limitMillis) {
        if (file == null) {
            return new Question(id, words, null, null, Question.State.NO_TEST, null, 0, null,
                    null);
        }
        return asked(id, words, root.toPath().relativize(file.toPath()).toString()
                .replace('\\', '/'), read(file), ontology, data, runner, limitMillis);
    }

    /**
     * One question, its test given as text: its state in {@code ontology}, as {@link #of} works
     * it out for a file (1.159.0, C4: Write a test from a question... asks about its result).
     *
     * @param path the test's file, or null when it is not saved
     */
    public static Question asked(String id, String words, String path, String sparql,
            final OWLOntology ontology) {
        return asked(id, words, path, sparql, ontology,
                () -> DatasetFactory.create(OntologyDataset.modelOf(ontology)), JENA,
                LIMIT_MILLIS);
    }

    private static Question asked(String id, String words, String path, String sparql,
            OWLOntology ontology, Supplier<Dataset> data, QueryRunner runner,
            long limitMillis) {
        QuestionTests.Template template = QuestionTests.templateOf(sparql);
        org.apache.jena.query.Query parsed = null;
        try {
            parsed = org.apache.jena.query.QueryFactory.create(sparql);
        } catch (RuntimeException cannotParse) {
            // Said below, where it is run.
        }
        if (parsed != null && SparqlQuery.asksAnotherEndpoint(parsed)) {
            // 1.160.0, M29: never run - it would reach out to the address it names.
            return new Question(id, words, path, template, Question.State.CANNOT_RUN, null, 0,
                    null, "It asks a remote endpoint (SERVICE); a project test asks the"
                            + " ontology, so OntoBoard does not run it.");
        }
        List<String> missing = new ArrayList<String>();
        Set<String> namespaces = null;
        Set<String> names = null;
        for (IRI term : termsIn(sparql)) {
            if (!ontology.containsEntityInSignature(term, Imports.INCLUDED)) {
                if (namespaces == null) {
                    namespaces = namespacesOf(ontology);
                    names = ontologyIrisOf(ontology);
                }
                // 1.160.0, M24: only a term of the ontology's own kind can be missing; the
                // ontology's IRI, or any other resource, used as a value is none.
                if (namespaces.contains(namespaceOf(term.toString()))
                        && !names.contains(term.toString())) {
                    missing.add(term.getShortForm().isEmpty() ? term.toString()
                            : term.getShortForm());
                }
            }
        }
        if (!missing.isEmpty()) {
            return new Question(id, words, path, template, Question.State.TERMS_MISSING, null, 0,
                    missing, null);
        }
        try {
            org.apache.jena.query.Query query = org.apache.jena.query.QueryFactory.create(sparql);
            if (!query.isSelectType()) {
                return new Question(id, words, path, template, Question.State.CANNOT_RUN, null, 0,
                        null, "Build asks a question's test as a SELECT query, and this one is"
                                + " not one.");
            }
            List<List<String>> rows = within(runner, data, sparql, limitMillis).getRows();
            if (rows.isEmpty()) {
                return new Question(id, words, path, template, Question.State.ANSWERED, null, 0,
                        null, null);
            }
            List<String> breaking = new ArrayList<String>();
            for (List<String> row : rows) {
                if (breaking.size() < NAMED && !row.isEmpty()) {
                    breaking.add(labelOf(ontology, row.get(0)));
                }
            }
            return new Question(id, words, path, template, Question.State.NOT_ANSWERED, breaking,
                    rows.size(), null, null);
        } catch (SparqlQuery.TookTooLong stopped) {
            return new Question(id, words, path, template, Question.State.CANNOT_RUN, null, 0,
                    null, stopped.getMessage() + " Build asks it with no limit.");
        } catch (RuntimeException cannotRun) {
            String why = cannotRun.getMessage() == null ? cannotRun.getClass().getSimpleName()
                    : cannotRun.getMessage();
            return new Question(id, words, path, template, Question.State.CANNOT_RUN, null, 0,
                    null, why);
        }
    }

    /**
     * {@code runner}'s answer, asked apart and waited for at most its limit and a little more
     * (1.160.0, M20): a runner that stops itself - Jena does - says so; one that does not is
     * stopped here, and left behind.
     */
    static SparqlQuery.Answer within(final QueryRunner runner, final Supplier<Dataset> data,
            final String sparql, final long limitMillis) {
        java.util.concurrent.Future<SparqlQuery.Answer> asked =
                ASKING.submit(() -> runner.run(data, sparql, limitMillis));
        try {
            return asked.get(limitMillis + GRACE_MILLIS,
                    java.util.concurrent.TimeUnit.MILLISECONDS);
        } catch (java.util.concurrent.TimeoutException tooLong) {
            asked.cancel(true);
            throw new SparqlQuery.TookTooLong(limitMillis, tooLong);
        } catch (InterruptedException interrupted) {
            asked.cancel(true);
            Thread.currentThread().interrupt();
            throw new de.fizkarlsruhe.ise.ontoboard.robot.RobotException(
                    "Asking it was interrupted.", interrupted);
        } catch (java.util.concurrent.ExecutionException failed) {
            Throwable cause = failed.getCause();
            if (cause instanceof RuntimeException) {
                throw (RuntimeException) cause;
            }
            if (cause instanceof Error) {
                throw (Error) cause;
            }
            throw new de.fizkarlsruhe.ise.ontoboard.robot.RobotException(
                    String.valueOf(cause), cause);
        }
    }

    /**
     * The namespaces of the ontology's terms, its imports' included (1.160.0, M24): where a term
     * a test names, and the ontology lacks, is a missing one.
     */
    static Set<String> namespacesOf(OWLOntology ontology) {
        Set<String> namespaces = new java.util.HashSet<String>();
        for (OWLEntity entity : ontology.getSignature(Imports.INCLUDED)) {
            if (!entity.isBuiltIn()) {
                namespaces.add(namespaceOf(entity.getIRI().toString()));
            }
        }
        return namespaces;
    }

    /** The IRIs and version IRIs of the ontology and its imports: names, never terms (M24). */
    static Set<String> ontologyIrisOf(OWLOntology ontology) {
        Set<String> iris = new java.util.HashSet<String>();
        for (OWLOntology one : ontology.getImportsClosure()) {
            if (one.getOntologyID().getOntologyIRI().isPresent()) {
                iris.add(one.getOntologyID().getOntologyIRI().get().toString());
            }
            if (one.getOntologyID().getVersionIRI().isPresent()) {
                iris.add(one.getOntologyID().getVersionIRI().get().toString());
            }
        }
        return iris;
    }

    /** An IRI up to its last '#' or '/', or its last ':' where it has neither. */
    static String namespaceOf(String iri) {
        int end = Math.max(iri.lastIndexOf('#'), iri.lastIndexOf('/'));
        if (end < 0) {
            end = iri.lastIndexOf(':');
        }
        return end < 0 ? iri : iri.substring(0, end + 1);
    }

    /**
     * The terms a query names in full, outside its PREFIX lines and the RDF and OWL
     * vocabularies.
     */
    static List<IRI> termsIn(String sparql) {
        Set<IRI> terms = new LinkedHashSet<IRI>();
        for (String line : sparql.split("\n")) {
            if (line.trim().toUpperCase(Locale.ROOT).startsWith("PREFIX")) {
                continue;
            }
            Matcher iri = IRI_IN.matcher(line);
            while (iri.find()) {
                String text = iri.group(1);
                boolean vocabulary = false;
                for (String namespace : VOCABULARY) {
                    vocabulary |= text.startsWith(namespace);
                }
                if (!vocabulary && text.contains(":")) {
                    terms.add(IRI.create(text));
                }
            }
        }
        return new ArrayList<IRI>(terms);
    }

    private static String labelOf(OWLOntology ontology, String value) {
        if (value == null || !value.contains(":")) {
            return value;
        }
        for (OWLEntity entity : ontology.getEntitiesInSignature(IRI.create(value),
                Imports.INCLUDED)) {
            return DisplayLabels.forEntity(ontology, entity);
        }
        return value;
    }

    private static String read(File file) {
        try {
            return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8)
                    .replace("\r\n", "\n");
        } catch (IOException unreadable) {
            return "";
        }
    }
}

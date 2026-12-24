package de.fizkarlsruhe.ise.ontoboard.menu;

import de.fizkarlsruhe.ise.ontoboard.assistant.questions.ProjectQuestions;
import de.fizkarlsruhe.ise.ontoboard.assistant.questions.Question;
import de.fizkarlsruhe.ise.ontoboard.model.DisplayLabels;
import de.fizkarlsruhe.ise.ontoboard.odk.Release;
import de.fizkarlsruhe.ise.ontoboard.odk.ReleaseHistory;
import de.fizkarlsruhe.ise.ontoboard.proc.ProcessRunner;
import de.fizkarlsruhe.ise.ontoboard.sheet.SheetFolderFindings;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAnnotationAssertionAxiom;
import org.semanticweb.owlapi.model.OWLEntity;
import org.semanticweb.owlapi.model.OWLLiteral;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.parameters.Imports;

/**
 * Works out a {@link ProjectState} (C6, 1.159.0), off the event thread: the guide's facts, what
 * differs from the newest release, the questions as C4 asks them, and the own terms without a
 * definition. What the event thread already knows - the last runs, the open sheets' findings, the
 * reuse cards - comes in as values.
 *
 * <p>Each fact is cheap. "Unreleased" is one git process - the working tree against the newest
 * release's tag, so a change committed since the release counts as one not committed - or, for a
 * release that is a folder only, the edit file's time against the folder's; the reasoned
 * difference stays History's, asked for.
 */
public final class ProjectStates {

    static final IRI IAO_DEFINITION = IRI.create("http://purl.obolibrary.org/obo/IAO_0000115");
    static final IRI SKOS_DEFINITION = IRI.create(
            "http://www.w3.org/2004/02/skos/core#definition");

    /** Reads the own terms without a definition into the two lists; replaced in tests. */
    public interface Definitions {
        void read(OWLOntology ontology, List<String> labels, List<String> iris);
    }

    /** Reads a sheet folder's findings against the ontology (1.160.0, F3); replaced in tests. */
    public interface SheetReader {
        SheetFolderFindings read(File folder, OWLOntology ontology);
    }

    /** What a state is worked out from. */
    public static final class Inputs {
        final File editFile;
        final OWLOntology ontology;
        public Guide.Start start = Guide.Start.FILE;
        public ProcessRunner.Runner git = ProcessRunner.real();
        public ProjectState.LastRun lastBuild;
        public ProjectState.LastRun lastRelease;
        public List<String> importsNotMade = Collections.emptyList();
        public Map<String, Integer> sheetFindings = Collections.emptyMap();
        /**
         * The sheet folder whose findings are read from its files, when no Sheets editor holds
         * them (1.160.0, F3); null reads none, and {@link #sheetFindings} stands.
         */
        public File sheetFolder;
        public SheetReader sheetReader = SheetFolderFindings::read;
        public Definitions definitions = ProjectStates::withoutDefinition;
        /** How each test is asked: Jena with What next?'s limit, or a stand-in (1.160.0, M21). */
        public ProjectQuestions.QueryRunner runner = ProjectQuestions.JENA;
        /**
         * What the questions read, as {@link ProjectStateCache#questionsKeyOf} gives it; null
         * asks them every time (1.160.0, M21).
         */
        public Object questionsKey;
        /** Where the questions' answers are kept for {@link #questionsKey}; null keeps none. */
        public Answers answers;

        /** @param editFile the ontology's file, or null for one never saved */
        public Inputs(File editFile, OWLOntology ontology) {
            this.editFile = editFile;
            this.ontology = ontology;
        }
    }

    /**
     * The questions' answers kept from one state to the next (1.160.0, M21): asked again only
     * when what they read changes, so a save without edits re-reads git and the files' times,
     * not every test. The last answers only; answers that could not be read are not kept.
     */
    public static final class Answers {
        private Object keptFor;
        private List<String> notAnswered = Collections.emptyList();
        private List<String> noTest = Collections.emptyList();

        /** Fills the two lists with the answers kept for {@code key}: false for none. */
        synchronized boolean read(Object key, List<String> intoNotAnswered,
                List<String> intoNoTest) {
            if (key == null || !key.equals(keptFor)) {
                return false;
            }
            intoNotAnswered.addAll(notAnswered);
            intoNoTest.addAll(noTest);
            return true;
        }

        synchronized void keep(Object key, List<String> answeredNot, List<String> withoutTest) {
            keptFor = key;
            notAnswered = new ArrayList<String>(answeredNot);
            noTest = new ArrayList<String>(withoutTest);
        }
    }

    private ProjectStates() {
    }

    /**
     * The state, every fact read now. An ontology edited while this reads it reads as it could:
     * the facts that failed are left out, and the next edit changes the cache's key anyway.
     */
    public static ProjectState of(Inputs in) {
        Guide.Facts facts;
        try {
            facts = Guide.factsOf(in.editFile, in.ontology);
        } catch (RuntimeException editedMeanwhile) {
            facts = Guide.factsOf(in.editFile, null);
        }
        ProjectState.Builder state = ProjectState.builder(facts).start(in.start)
                .lastBuild(in.lastBuild).lastRelease(in.lastRelease)
                .importsNotMade(in.importsNotMade).sheetFindings(in.sheetFindings);
        if (in.sheetFolder != null) {
            sheetsFromFiles(state, in);
        }
        File root = in.editFile == null || !facts.inProject ? null
                : ReleaseAction.projectRootOf(in.editFile);
        if (root != null && facts.releases > 0) {
            sinceTheNewestRelease(state, root, in.editFile, in.git);
        }
        if (root != null && in.ontology != null) {
            List<String> notAnswered = new ArrayList<String>();
            List<String> noTest = new ArrayList<String>();
            try {
                // 1.160.0, M21: kept while the ontology and the tests are as they were.
                if (in.answers == null
                        || !in.answers.read(in.questionsKey, notAnswered, noTest)) {
                    questions(root, in.ontology, in.runner, notAnswered, noTest);
                    if (in.answers != null && in.questionsKey != null) {
                        in.answers.keep(in.questionsKey, notAnswered, noTest);
                    }
                }
                state.failing(notAnswered).withoutTest(noTest);
            } catch (RuntimeException editedMeanwhile) {
                // Asked again after the next edit; said meanwhile (1.160.0, M25).
                state.unread("the competency questions' tests (" + why(editedMeanwhile) + ")");
            }
        }
        if (in.ontology != null) {
            List<String> labels = new ArrayList<String>();
            List<String> iris = new ArrayList<String>();
            try {
                in.definitions.read(in.ontology, labels, iris);
                state.withoutDefinition(labels, iris);
            } catch (RuntimeException editedMeanwhile) {
                // Read again after the next edit; said meanwhile (1.160.0, M25).
                state.unread("the terms' definitions (" + why(editedMeanwhile) + ")");
            }
        }
        return state.make();
    }

    /**
     * The sheets' findings read from their files, into {@code state} (1.160.0, F3); a folder or a
     * sheet that could not be read said there instead (M25's rule), never counted as none.
     */
    static void sheetsFromFiles(ProjectState.Builder state, Inputs in) {
        try {
            SheetFolderFindings read = in.sheetReader.read(in.sheetFolder, in.ontology);
            state.sheetFindings(read.getBySheet());
            for (String file : read.getUnreadable()) {
                state.unread("the sheet " + file);
            }
        } catch (RuntimeException editedMeanwhile) {
            state.unread("the sheets' findings (" + why(editedMeanwhile) + ")");
        }
    }

    /**
     * The files changed since the newest release, into {@code state}; what git did not answer, or
     * what could not be read, said there instead (1.160.0, M25) - never "release" on a guess, and
     * never "nothing waits" over a git that did not answer.
     */
    static void sinceTheNewestRelease(ProjectState.Builder state, File root, File editFile,
            ProcessRunner.Runner git) {
        try {
            ReleaseHistory.Listing listing = ReleaseHistory.listing(root,
                    Release.ontologyIdFrom(editFile), git);
            if (listing.isGitUnanswered()) {
                state.unread("the releases kept as git tags (git did not answer"
                        + (listing.gitSaid().isEmpty() ? "" : ": " + listing.gitSaid().get(0))
                        + ")");
            }
            List<ReleaseHistory.Entry> releases = listing.releases();
            if (!releases.isEmpty()) {
                ReleaseHistory.Entry newest = releases.get(0);
                List<String> unread = new ArrayList<String>();
                state.unreleased(unreleased(root, editFile, newest.tag(), newest.folder(), git,
                        unread));
                for (String what : unread) {
                    state.unread(what);
                }
            }
        } catch (RuntimeException unreadable) {
            state.unread("the comparison with the newest release (" + why(unreadable) + ")");
        }
    }

    private static String why(Throwable failed) {
        return failed.getMessage() == null ? failed.getClass().getSimpleName()
                : failed.getMessage();
    }

    /**
     * The files under the edit file's folder that differ from the newest release: by git, the
     * working tree against the release's tag; for a release that is a folder only, the edit file
     * when it is newer than the folder. Empty when neither can say.
     */
    static List<String> unreleased(File root, File editFile, String tag, File folder,
            ProcessRunner.Runner git) {
        return unreleased(root, editFile, tag, folder, git, new ArrayList<String>());
    }

    /**
     * The same, what git did not answer added to {@code unread} (1.160.0, M25): empty is then no
     * claim that nothing changed.
     */
    static List<String> unreleased(File root, File editFile, String tag, File folder,
            ProcessRunner.Runner git, List<String> unread) {
        String ontologyFolder = relative(root, editFile.getParentFile());
        if (tag != null && ontologyFolder != null) {
            try {
                ProcessRunner.Outcome said = git.run(root, Arrays.asList("git", "diff",
                        "--name-only", tag, "--", ontologyFolder), 1, null);
                if (!said.isSuccess()) {
                    unread.add("the files changed since " + tag + " (git diff did not answer"
                            + (said.getOutput().isEmpty() ? "" : ": "
                                    + said.getOutput().get(0).trim()) + ")");
                    return Collections.emptyList();
                }
                List<String> files = new ArrayList<String>();
                for (String line : said.getOutput()) {
                    if (!line.trim().isEmpty()) {
                        files.add(line.trim());
                    }
                }
                return files;
            } catch (IOException cannotRun) {
                unread.add("the files changed since " + tag + " (git could not be run: "
                        + why(cannotRun) + ")");
                return Collections.emptyList();
            }
        }
        if (folder != null && folder.isDirectory()
                && editFile.lastModified() > folder.lastModified()) {
            String path = relative(root, editFile);
            return Collections.singletonList(path == null ? editFile.getName() : path);
        }
        return Collections.emptyList();
    }

    /** A path inside {@code root}, with forward slashes; null for one outside it. */
    private static String relative(File root, File inside) {
        if (inside == null) {
            return null;
        }
        String base = root.getAbsoluteFile().toURI().getPath();
        String path = inside.getAbsoluteFile().toURI().getPath();
        if (!path.startsWith(base)) {
            return null;
        }
        String rest = path.substring(base.length());
        return rest.endsWith("/") ? rest.substring(0, rest.length() - 1) : rest;
    }

    /**
     * The competency questions as C4 asks them: those not answered - a test that lists terms,
     * names terms gone, or cannot be asked - and those with no test.
     */
    static void questions(File root, OWLOntology ontology, List<String> notAnswered,
            List<String> noTest) {
        questions(root, ontology, ProjectQuestions.JENA, notAnswered, noTest);
    }

    /** The same, each test asked by {@code runner} (1.160.0, M21). */
    static void questions(File root, OWLOntology ontology, ProjectQuestions.QueryRunner runner,
            List<String> notAnswered, List<String> noTest) {
        for (Question question : ProjectQuestions.of(root, ontology, runner)) {
            switch (question.getState()) {
                case NOT_ANSWERED:
                case TERMS_MISSING:
                case CANNOT_RUN:
                    notAnswered.add(question.getWords());
                    break;
                case NO_TEST:
                    noTest.add(question.getWords());
                    break;
                default:
                    break;
            }
        }
    }

    /**
     * The ontology's own classes and properties without a definition anywhere in its imports:
     * declared here and in no import, not deprecated, with neither IAO_0000115 nor
     * skos:definition. By label, as a person reads them; their IRIs in the same order.
     */
    public static void withoutDefinition(OWLOntology ontology, List<String> labels,
            List<String> iris) {
        List<OWLEntity> found = new ArrayList<OWLEntity>();
        for (OWLEntity entity : ontology.getSignature(Imports.EXCLUDED)) {
            if (entity.isBuiltIn() || !(entity.isOWLClass() || entity.isOWLObjectProperty()
                    || entity.isOWLDataProperty())) {
                continue;
            }
            if (ontology.getDeclarationAxioms(entity).isEmpty() || declaredElsewhere(ontology,
                    entity) || deprecatedOrDefined(ontology, entity.getIRI())) {
                continue;
            }
            found.add(entity);
        }
        final java.util.Map<OWLEntity, String> named = new java.util.HashMap<OWLEntity, String>();
        for (OWLEntity entity : found) {
            named.put(entity, DisplayLabels.forEntity(ontology, entity));
        }
        Collections.sort(found, new Comparator<OWLEntity>() {
            @Override
            public int compare(OWLEntity one, OWLEntity other) {
                int byLabel = named.get(one).toLowerCase(Locale.ROOT).compareTo(
                        named.get(other).toLowerCase(Locale.ROOT));
                return byLabel != 0 ? byLabel : one.getIRI().compareTo(other.getIRI());
            }
        });
        for (OWLEntity entity : found) {
            labels.add(named.get(entity));
            iris.add(entity.getIRI().toString());
        }
    }

    private static boolean declaredElsewhere(OWLOntology ontology, OWLEntity entity) {
        for (OWLOntology imported : ontology.getImports()) {
            if (!imported.getDeclarationAxioms(entity).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    private static boolean deprecatedOrDefined(OWLOntology ontology, IRI term) {
        for (OWLOntology each : ontology.getImportsClosure()) {
            for (OWLAnnotationAssertionAxiom said : each.getAnnotationAssertionAxioms(term)) {
                IRI property = said.getProperty().getIRI();
                if (property.equals(IAO_DEFINITION) || property.equals(SKOS_DEFINITION)) {
                    return true;
                }
                if (said.getProperty().isDeprecated() && said.getValue() instanceof OWLLiteral
                        && ((OWLLiteral) said.getValue()).isBoolean()
                        && ((OWLLiteral) said.getValue()).parseBoolean()) {
                    return true;
                }
            }
        }
        return false;
    }
}

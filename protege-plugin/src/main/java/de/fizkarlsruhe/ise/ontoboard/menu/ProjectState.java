package de.fizkarlsruhe.ise.ontoboard.menu;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Where a project stands, and the one step it calls for next (C6, 1.159.0).
 *
 * <p>The guide's facts - its path from a project to sharing it - and the ones after that path:
 * the ontology's files that differ from the newest release, the last Build's and Release's result
 * on this machine, the competency questions that are not answered or have no test, the own terms
 * without a definition, a term a card proposed to reuse that nobody imported, and the open sheets'
 * findings. Pure: {@link ProjectStates} works the facts out, off the event thread, and
 * {@link ProjectStateCache} keeps them until something they read changes.
 *
 * <p>{@link #next()} is one step, never a list: the guide's next step first; then, in this order,
 * a failed Build, a failed Release, a question not answered, a question without a test, terms
 * without a definition, an import not made, a sheet's findings and changes not released. A model,
 * when one is connected, words the step and offers its own cards; the step and its button are
 * OntoBoard's, with a model or without one.
 */
public final class ProjectState {

    /** What a step is about. */
    public enum Kind {
        /** The guide's next step on its path. */
        GUIDE("guide"),
        FAILED_BUILD("failed-build"),
        FAILED_RELEASE("failed-release"),
        FAILING_QUESTION("failing-question"),
        NO_TEST("no-test"),
        NO_DEFINITION("no-definition"),
        IMPORT_NOT_MADE("import-not-made"),
        SHEET_FINDINGS("sheet-findings"),
        UNRELEASED("unreleased"),
        /** Nothing waits that OntoBoard can see. */
        NONE("none");

        private final String id;

        Kind(String id) {
            this.id = id;
        }

        /** The kind as a model reads it, and a step without a guide id is called. */
        public String getId() {
            return id;
        }
    }

    /** The last Build or Release on this machine: whether it succeeded, what failed, and when. */
    public static final class LastRun {
        private final boolean succeeded;
        private final List<String> failed;
        private final long time;

        /**
         * @param failed the targets or steps that failed, in their order; empty when unknown
         * @param time when it ended, in milliseconds since 1970
         */
        public LastRun(boolean succeeded, List<String> failed, long time) {
            this.succeeded = succeeded;
            this.failed = failed == null ? Collections.<String>emptyList()
                    : Collections.unmodifiableList(new ArrayList<String>(failed));
            this.time = time;
        }

        public boolean isSucceeded() {
            return succeeded;
        }

        public List<String> getFailed() {
            return failed;
        }

        public long getTime() {
            return time;
        }
    }

    /** The one step: what it is about, its words, and what its button does. */
    public static final class Step {
        private final Kind kind;
        private final String id;
        private final String title;
        private final String words;
        private final String action;
        private final String actionLabel;
        private final String term;
        private final String question;

        Step(Kind kind, String id, String title, String words, String action, String actionLabel,
                String term) {
            this(kind, id, title, words, action, actionLabel, term, null);
        }

        Step(Kind kind, String id, String title, String words, String action, String actionLabel,
                String term, String question) {
            this.kind = kind;
            this.id = id;
            this.title = title;
            this.words = words;
            this.action = action;
            this.actionLabel = actionLabel;
            this.term = term;
            this.question = question;
        }

        public Kind getKind() {
            return kind;
        }

        /** The guide step's id for a guide step; else the kind's. */
        public String getId() {
            return id;
        }

        public String getTitle() {
            return title;
        }

        /** What stands, and what the button does about it. */
        public String getWords() {
            return words;
        }

        /**
         * What the button runs, as a guide step names it - an action's class name, or the
         * guide's own "requirements", "board" or "tests" - or {@link #SELECT} and a term's IRI,
         * or {@link #TEST} and a question's words;
         * null when there is nothing to run.
         */
        public String getAction() {
            return action;
        }

        public String getActionLabel() {
            return actionLabel;
        }

        /** The term a definition step is about first, as an IRI; else null. */
        public String getTerm() {
            return term;
        }

        /**
         * The competency question a step without a test is about first, in its words (1.160.0,
         * M18); else null.
         */
        public String getQuestion() {
            return question;
        }

        @Override
        public String toString() {
            return title + ": " + words + (action == null ? "" : " [" + actionLabel + "]");
        }
    }

    /** An action that selects a term in Protégé: this, then the term's IRI. */
    public static final String SELECT = "select ";

    /**
     * An action that opens Write a test from a question... on a competency question: this, then
     * its words (1.160.0, M18). The guide's own "tests" opens it on no question.
     */
    public static final String TEST = "tests ";

    private static final String MENU = "de.fizkarlsruhe.ise.ontoboard.menu.";
    /** How many of a list a step names before "and N more". */
    private static final int FIRST_FEW = 3;

    private final Guide.Facts guide;
    private final Guide.Start start;
    private final List<String> unreleased;
    private final LastRun lastBuild;
    private final LastRun lastRelease;
    private final List<String> failing;
    private final List<String> withoutTest;
    private final List<String> withoutDefinitionLabels;
    private final List<String> withoutDefinitionIris;
    private final List<String> importsNotMade;
    private final Map<String, Integer> sheetFindings;
    private final List<String> unread;

    private ProjectState(Builder made) {
        guide = made.guide;
        start = made.start;
        unreleased = copy(made.unreleased);
        lastBuild = made.lastBuild;
        lastRelease = made.lastRelease;
        failing = copy(made.failing);
        withoutTest = copy(made.withoutTest);
        withoutDefinitionLabels = copy(made.withoutDefinitionLabels);
        withoutDefinitionIris = copy(made.withoutDefinitionIris);
        importsNotMade = copy(made.importsNotMade);
        sheetFindings = Collections.unmodifiableMap(new LinkedHashMap<String, Integer>(
                made.sheetFindings));
        unread = copy(made.unread);
    }

    private static List<String> copy(List<String> list) {
        return Collections.unmodifiableList(new ArrayList<String>(list));
    }

    /** A state to fill in, on the guide's facts. */
    public static Builder builder(Guide.Facts guide) {
        return new Builder(guide);
    }

    /** The facts, set one by one; each list empty and each run null until set. */
    public static final class Builder {
        private final Guide.Facts guide;
        private Guide.Start start = Guide.Start.FILE;
        private List<String> unreleased = Collections.emptyList();
        private LastRun lastBuild;
        private LastRun lastRelease;
        private List<String> failing = Collections.emptyList();
        private List<String> withoutTest = Collections.emptyList();
        private List<String> withoutDefinitionLabels = Collections.emptyList();
        private List<String> withoutDefinitionIris = Collections.emptyList();
        private List<String> importsNotMade = Collections.emptyList();
        private Map<String, Integer> sheetFindings = Collections.emptyMap();
        private final List<String> unread = new ArrayList<String>();

        private Builder(Guide.Facts guide) {
            this.guide = guide == null ? new Guide.Facts() : guide;
        }

        /** How the person began, which the guide's first step depends on. */
        public Builder start(Guide.Start how) {
            start = how == null ? Guide.Start.FILE : how;
            return this;
        }

        /** The files that differ from the newest release, as git or a folder's time says. */
        public Builder unreleased(List<String> files) {
            unreleased = files;
            return this;
        }

        public Builder lastBuild(LastRun run) {
            lastBuild = run;
            return this;
        }

        public Builder lastRelease(LastRun run) {
            lastRelease = run;
            return this;
        }

        /** The competency questions whose tests fail, or name terms gone, or cannot be asked. */
        public Builder failing(List<String> questions) {
            failing = questions;
            return this;
        }

        public Builder withoutTest(List<String> questions) {
            withoutTest = questions;
            return this;
        }

        /** The own terms without a definition: their labels, and their IRIs in the same order. */
        public Builder withoutDefinition(List<String> labels, List<String> iris) {
            withoutDefinitionLabels = labels;
            withoutDefinitionIris = iris;
            return this;
        }

        /** Each term a card proposed to reuse and nobody imported, as "label, from source". */
        public Builder importsNotMade(List<String> terms) {
            importsNotMade = terms;
            return this;
        }

        /** The open sheets' findings: how many in each sheet, in the editor's order. */
        public Builder sheetFindings(Map<String, Integer> bySheet) {
            sheetFindings = bySheet;
            return this;
        }

        /**
         * Something OntoBoard could not read, and why, in words a person can act on (1.160.0,
         * M25): the state never says nothing waits over it.
         */
        public Builder unread(String what) {
            if (what != null && !what.trim().isEmpty()) {
                unread.add(what.trim());
            }
            return this;
        }

        public ProjectState make() {
            return new ProjectState(this);
        }
    }

    public Guide.Facts getGuide() {
        return guide;
    }

    public List<String> getUnreleased() {
        return unreleased;
    }

    public LastRun getLastBuild() {
        return lastBuild;
    }

    public LastRun getLastRelease() {
        return lastRelease;
    }

    public List<String> getFailing() {
        return failing;
    }

    public List<String> getWithoutTest() {
        return withoutTest;
    }

    public List<String> withoutDefinitionLabels() {
        return withoutDefinitionLabels;
    }

    public List<String> withoutDefinitionIris() {
        return withoutDefinitionIris;
    }

    public List<String> getImportsNotMade() {
        return importsNotMade;
    }

    public Map<String, Integer> getSheetFindings() {
        return sheetFindings;
    }

    /** What could not be read, and why (1.160.0, M25); empty when everything was. */
    public List<String> getUnread() {
        return unread;
    }

    /** The one step this state calls for. */
    public Step next() {
        List<Guide.Step> steps = Guide.steps(start, guide);
        Map<String, Guide.State> progress = Guide.progress(steps, guide);
        for (Guide.Step step : steps) {
            if (progress.get(step.getId()) == Guide.State.NEXT) {
                return new Step(Kind.GUIDE, step.getId(), step.getTitle(), step.getWhat(),
                        step.getAction(), step.getActionLabel(), null);
            }
        }
        if (lastBuild != null && !lastBuild.isSucceeded()) {
            return new Step(Kind.FAILED_BUILD, Kind.FAILED_BUILD.getId(), "Make the build pass",
                    "The last Build here failed" + failedOf(lastBuild) + ". Its transcript says"
                            + " why; once it is fixed, Build again.",
                    MENU + "BuildAction", "Build...", null);
        }
        if (lastRelease != null && !lastRelease.isSucceeded()) {
            return new Step(Kind.FAILED_RELEASE, Kind.FAILED_RELEASE.getId(),
                    "Finish the release", "The last Release here failed" + failedOf(lastRelease)
                            + ". Its transcript says why; once it is fixed, Release again.",
                    MENU + "ReleaseAction", "Release...", null);
        }
        if (!failing.isEmpty()) {
            boolean one = failing.size() == 1;
            return new Step(Kind.FAILING_QUESTION, Kind.FAILING_QUESTION.getId(),
                    "Answer the questions", failing.size() + " competency question"
                            + (one ? " is" : "s are") + " not answered: " + quoted(failing)
                            + ". Each test lists the terms that break its rule; Build's test"
                            + " target runs them, and the model is what changes.",
                    MENU + "BuildAction", "Build...", null);
        }
        if (!withoutTest.isEmpty()) {
            boolean one = withoutTest.size() == 1;
            return new Step(Kind.NO_TEST, Kind.NO_TEST.getId(), "Turn your questions into tests",
                    withoutTest.size() + " competency question" + (one ? " has" : "s have")
                            + " no test yet: " + quoted(withoutTest) + ". Write a test from a"
                            + " question... turns one into a test, its terms picked by their"
                            + " labels.",
                    TEST + withoutTest.get(0), "Write a test from a question...", null,
                    withoutTest.get(0));
        }
        if (!withoutDefinitionLabels.isEmpty()) {
            boolean one = withoutDefinitionLabels.size() == 1;
            String first = withoutDefinitionIris.isEmpty() ? null : withoutDefinitionIris.get(0);
            return new Step(Kind.NO_DEFINITION, Kind.NO_DEFINITION.getId(), "Define your terms",
                    withoutDefinitionLabels.size() + " of the ontology's own terms"
                            + (one ? " has" : " have") + " no definition: "
                            + named(withoutDefinitionLabels) + ". A definition says in a sentence"
                            + " what a term means (IAO_0000115, or skos:definition), and ODK's"
                            + " checks ask for one.",
                    first == null ? null : SELECT + first,
                    first == null ? null : "Show " + withoutDefinitionLabels.get(0), first);
        }
        if (!importsNotMade.isEmpty()) {
            return new Step(Kind.IMPORT_NOT_MADE, Kind.IMPORT_NOT_MADE.getId(),
                    "Import the terms you chose", "A card proposed reusing "
                            + named(importsNotMade) + ", and the import was not made. Import"
                            + " terms brings a term in with what it depends on.",
                    MENU + "ImportTermsAction", "Import terms from a list...", null);
        }
        int findings = 0;
        for (Integer count : sheetFindings.values()) {
            findings += count == null ? 0 : count;
        }
        if (findings > 0) {
            String where;
            if (sheetFindings.size() == 1) {
                Map.Entry<String, Integer> only = sheetFindings.entrySet().iterator().next();
                where = only.getKey() + " has " + findings + (findings == 1 ? " finding"
                        : " findings");
            } else {
                List<String> each = new ArrayList<String>();
                for (Map.Entry<String, Integer> sheet : sheetFindings.entrySet()) {
                    each.add(sheet.getKey() + " " + sheet.getValue());
                }
                where = sheetFindings.size() + " sheets have " + findings + " findings: "
                        + String.join(", ", each);
            }
            return new Step(Kind.SHEET_FINDINGS, Kind.SHEET_FINDINGS.getId(), "Clean the sheets",
                    where + ". The Sheets tab marks each cell, and its right-click says why.",
                    MENU + "SheetEditorAction", "Edit sheets", null);
        }
        if (!unreleased.isEmpty()) {
            boolean one = unreleased.size() == 1;
            return new Step(Kind.UNRELEASED, Kind.UNRELEASED.getId(), "Release the changes",
                    unreleased.size() + (one ? " file" : " files") + " changed since the newest"
                            + " release: " + named(unreleased) + ". Release makes them a version"
                            + " others can cite.",
                    MENU + "ReleaseAction", "Release...", null);
        }
        if (!unread.isEmpty()) {
            // 1.160.0, M25: never "nothing waits" over something that could not be read.
            return new Step(Kind.NONE, Kind.NONE.getId(), "Nothing waits that OntoBoard could"
                    + " read", "Nothing waits that OntoBoard could read, but it could not read "
                            + String.join("; ", unread) + ". Once that can be read, What next?"
                            + " says more.",
                    null, null, null);
        }
        return new Step(Kind.NONE, Kind.NONE.getId(), "Nothing waits",
                "Nothing waits that OntoBoard can see: no Build or Release here has failed,"
                        + " every question has a test that passes, every own term has a"
                        + " definition, and nothing changed since the newest release.",
                null, null, null);
    }

    private static String failedOf(LastRun run) {
        return run.getFailed().isEmpty() ? "" : ": " + named(run.getFailed());
    }

    /** "a, b and c", the first few of a list and how many more. */
    static String named(List<String> items) {
        List<String> shown = items.size() > FIRST_FEW ? items.subList(0, FIRST_FEW) : items;
        int more = items.size() - shown.size();
        if (more > 0) {
            return String.join(", ", shown) + " and " + more + " more";
        }
        if (shown.size() == 1) {
            return shown.get(0);
        }
        return String.join(", ", shown.subList(0, shown.size() - 1)) + " and "
                + shown.get(shown.size() - 1);
    }

    private static String quoted(List<String> questions) {
        List<String> each = new ArrayList<String>();
        for (String question : questions) {
            each.add("\"" + question + "\"");
        }
        return named(each);
    }
}

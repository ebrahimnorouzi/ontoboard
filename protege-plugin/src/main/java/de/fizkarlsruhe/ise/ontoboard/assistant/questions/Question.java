package de.fizkarlsruhe.ise.ontoboard.assistant.questions;

import de.fizkarlsruhe.ise.ontoboard.robot.QuestionTests;
import java.util.Collections;
import java.util.List;

/**
 * One competency question of a project (1.159.0, Phase 3, C4): its words, its CQ id from the
 * requirements table, its test file and template, and its state as OntoBoard computed it.
 */
public final class Question {

    /** What OntoBoard found, asking the question's test of the asserted axioms with the imports. */
    public enum State {
        /** Its test passes: nothing breaks the rule. */
        ANSWERED("answered: its test passes"),
        /** Its test lists terms that break the rule. */
        NOT_ANSWERED("not answered yet"),
        /** No test asks it. */
        NO_TEST("no test yet"),
        /** Its test names a term the ontology, imports included, does not have. */
        TERMS_MISSING("not answered: its test names terms the ontology does not have"),
        /** Its test cannot be asked. */
        CANNOT_RUN("its test cannot be asked");

        private final String words;

        State(String words) {
            this.words = words;
        }

        public String getWords() {
            return words;
        }
    }

    private final String id;
    private final String words;
    private final String file;
    private final QuestionTests.Template template;
    private final State state;
    private final List<String> breaking;
    private final int breakingCount;
    private final List<String> missing;
    private final String why;

    Question(String id, String words, String file, QuestionTests.Template template, State state,
            List<String> breaking, int breakingCount, List<String> missing, String why) {
        this.id = id;
        this.words = words;
        this.file = file;
        this.template = template;
        this.state = state;
        this.breaking = breaking == null ? Collections.<String>emptyList()
                : Collections.unmodifiableList(breaking);
        this.breakingCount = breakingCount;
        this.missing = missing == null ? Collections.<String>emptyList()
                : Collections.unmodifiableList(missing);
        this.why = why;
    }

    /** Its id in the requirements table, "CQ2", or null for a test with no row. */
    public String getId() {
        return id;
    }

    public String getWords() {
        return words;
    }

    /** Its test, as a path from the project's folder ("src/sparql/....rq"), or null. */
    public String getFile() {
        return file;
    }

    /** The template its test was written from, or null for SPARQL written by hand or none. */
    public QuestionTests.Template getTemplate() {
        return template;
    }

    public State getState() {
        return state;
    }

    /** What breaks the rule, by label, at most ten. */
    public List<String> getBreaking() {
        return breaking;
    }

    /** How many terms break the rule. */
    public int getBreakingCount() {
        return breakingCount;
    }

    /** The terms its test names that the ontology does not have. */
    public List<String> getMissing() {
        return missing;
    }

    /** Why its test cannot be asked, or null. */
    public String getWhy() {
        return why;
    }

    @Override
    public String toString() {
        return (id == null ? "" : id + " ") + words + " [" + state
                + (file == null ? "" : ", " + file) + "]";
    }
}

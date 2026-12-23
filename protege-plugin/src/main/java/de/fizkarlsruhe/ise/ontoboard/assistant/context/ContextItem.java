package de.fizkarlsruhe.ise.ontoboard.assistant.context;

import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.ProposedStep;
import de.fizkarlsruhe.ise.ontoboard.assistant.reuse.ReuseCandidates;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.semanticweb.owlapi.model.IRI;

/**
 * One chip above the chat (spec D3): something the next call will tell the model about.
 *
 * <p>A recipe, not a snapshot - except for a reasoner problem and a result, whose text was
 * computed when the person asked for it. A term is rendered again at every send, so an edit made
 * between two questions is what the second question is about.
 */
public final class ContextItem {

    /** What the chip stands for. */
    public enum Kind {
        /** One term and its neighbourhood. */
        TERM,
        /** The asserted class hierarchy as labels. */
        HIERARCHY,
        /** Every axiom of the ontology, one per line. */
        WHOLE_ONTOLOGY,
        /** A reasoner problem and its justifications, computed when asked for. */
        PROBLEM,
        /**
         * An OntoBoard result as its dialog showed it, made when the person asked about it
         * (N12, 1.158.0): what happened then, so never asked about again.
         */
        RESULT
    }

    private final Kind kind;
    private final IRI iri;
    private final boolean followsSelection;
    private final String title;
    private final String text;
    private final IRI subject;
    /** A "Terms to reuse" chip's candidates (1.159.0, C3); none for every other chip. */
    private final List<ReuseCandidates.Candidate> candidates;
    /** A "Project state" chip's steps (1.159.0, C6); none for every other chip. */
    private final List<ProposedStep> steps;
    /** A "Rows of a sheet" chip's rows, each by what identified it when read (E1); else none. */
    private final Map<String, Object> rowsRead;

    private ContextItem(Kind kind, IRI iri, boolean followsSelection, String title, String text,
            IRI subject) {
        this(kind, iri, followsSelection, title, text, subject,
                Collections.<ReuseCandidates.Candidate>emptyList());
    }

    private ContextItem(Kind kind, IRI iri, boolean followsSelection, String title, String text,
            IRI subject, List<ReuseCandidates.Candidate> candidates) {
        this(kind, iri, followsSelection, title, text, subject, candidates,
                Collections.<ProposedStep>emptyList());
    }

    private ContextItem(Kind kind, IRI iri, boolean followsSelection, String title, String text,
            IRI subject, List<ReuseCandidates.Candidate> candidates, List<ProposedStep> steps) {
        this(kind, iri, followsSelection, title, text, subject, candidates, steps,
                Collections.<String, Object>emptyMap());
    }

    private ContextItem(Kind kind, IRI iri, boolean followsSelection, String title, String text,
            IRI subject, List<ReuseCandidates.Candidate> candidates, List<ProposedStep> steps,
            Map<String, Object> rowsRead) {
        this.rowsRead = rowsRead;
        this.steps = steps;
        this.candidates = candidates;
        this.kind = kind;
        this.iri = iri;
        this.followsSelection = followsSelection;
        this.title = title == null ? "" : title;
        this.text = text == null ? "" : text;
        this.subject = subject;
    }

    private ContextItem(Kind kind, IRI iri, boolean followsSelection, String title, String text) {
        this(kind, iri, followsSelection, title, text, null);
    }

    /** @param followsSelection true for the chip that changes with the selection */
    public static ContextItem term(IRI iri, boolean followsSelection) {
        return new ContextItem(Kind.TERM, Objects.requireNonNull(iri, "iri"), followsSelection,
                "", "");
    }

    /**
     * The chips a reuse ask sends (R7, 1.159.0): the ontology's class hierarchy, then "Terms to
     * reuse". With the terms alone the model cannot see what they would replace.
     */
    public static List<ContextItem> forReuse(List<ReuseCandidates.Candidate> found) {
        return java.util.Arrays.asList(hierarchy(), candidates(found));
    }

    public static ContextItem hierarchy() {
        return new ContextItem(Kind.HIERARCHY, null, false, "", "");
    }

    public static ContextItem wholeOntology() {
        return new ContextItem(Kind.WHOLE_ONTOLOGY, null, false, "", "");
    }

    public static ContextItem problem(String title, String text) {
        return new ContextItem(Kind.PROBLEM, null, false, title, text);
    }

    /**
     * A reasoner problem about one class - why it is unsatisfiable - which the reasoner can be
     * asked about again once the ontology has changed: see {@code Problems.now}.
     */
    public static ContextItem problem(String title, String text, IRI subject) {
        return new ContextItem(Kind.PROBLEM, null, false, title, text, subject);
    }

    /**
     * A result handed to the assistant (N12, 1.158.0): "Result: Build failed" and what its dialog
     * showed, already capped and with keys taken out - see {@code menu.ResultContext}.
     */
    public static ContextItem result(String title, String text) {
        return new ContextItem(Kind.RESULT, null, false, title, text);
    }

    /**
     * A result that read rows of a sheet (E1, 1.159.0): "Rows of a sheet", carrying what
     * identified each row it read, so that a card changes that row wherever it is by then.
     *
     * @param rowsRead by {@code SheetChange.rowKey}
     */
    public static ContextItem result(String title, String text, Map<String, Object> rowsRead) {
        return new ContextItem(Kind.RESULT, null, false, title, text, null,
                Collections.<ReuseCandidates.Candidate>emptyList(),
                Collections.<ProposedStep>emptyList(),
                rowsRead == null ? Collections.<String, Object>emptyMap()
                        : Collections.unmodifiableMap(
                                new java.util.LinkedHashMap<String, Object>(rowsRead)));
    }

    /** The rows a "Rows of a sheet" chip read, by sheet and row; none for any other chip. */
    public Map<String, Object> getRowsRead() {
        return rowsRead;
    }

    /**
     * "Terms to reuse" (1.159.0, C3): the candidates OntoBoard found, as a result the assistant
     * is asked about. It carries them: the terms its reuse cards may name.
     */
    public static ContextItem candidates(List<ReuseCandidates.Candidate> found) {
        List<ReuseCandidates.Candidate> all = found == null
                ? Collections.<ReuseCandidates.Candidate>emptyList()
                : Collections.unmodifiableList(
                        new java.util.ArrayList<ReuseCandidates.Candidate>(found));
        return new ContextItem(Kind.RESULT, null, false, "Terms to reuse",
                ReuseCandidates.describe(all), null, all);
    }

    /** A "Project state" chip's title (1.159.0, C6). */
    public static final String PROJECT_STATE = "Project state";

    /**
     * "Project state" (1.159.0, C6): what OntoBoard saw of the project and its next step, as a
     * result the assistant is asked about. It carries the steps offered: the only ones a step
     * card may run.
     */
    public static ContextItem projectState(String text, List<ProposedStep> offered) {
        List<ProposedStep> all = offered == null ? Collections.<ProposedStep>emptyList()
                : Collections.unmodifiableList(new java.util.ArrayList<ProposedStep>(offered));
        return new ContextItem(Kind.RESULT, null, false, PROJECT_STATE, text, null,
                Collections.<ReuseCandidates.Candidate>emptyList(), all);
    }

    /** The steps of a "Project state" chip; none for any other. */
    public List<ProposedStep> getSteps() {
        return steps;
    }

    /** The candidates of a "Terms to reuse" chip; none for any other. */
    public List<ReuseCandidates.Candidate> getCandidates() {
        return candidates;
    }

    public Kind getKind() {
        return kind;
    }

    /** The term's IRI, or null for the other kinds. */
    public IRI getIri() {
        return iri;
    }

    public boolean isFollowingSelection() {
        return followsSelection;
    }

    /**
     * A problem's or a result's title; empty for the other kinds, whose title depends on the
     * ontology.
     */
    public String getTitle() {
        return title;
    }

    /** A problem's or a result's text; empty for the other kinds. */
    public String getText() {
        return text;
    }

    /**
     * The class a problem is about - the one that is unsatisfiable - or null: for the
     * inconsistency, and for every other kind.
     */
    public IRI getSubject() {
        return subject;
    }

    /**
     * Equal when they would tell the model the same thing, whether or not they follow. Two
     * classes' problems are two, though their labels are alike.
     */
    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof ContextItem)) {
            return false;
        }
        ContextItem that = (ContextItem) other;
        return kind == that.kind && Objects.equals(iri, that.iri) && title.equals(that.title)
                && Objects.equals(subject, that.subject);
    }

    @Override
    public int hashCode() {
        return Objects.hash(kind, iri, title, subject);
    }

    @Override
    public String toString() {
        return kind + (iri == null ? "" : " " + iri) + (title.isEmpty() ? "" : " " + title);
    }
}

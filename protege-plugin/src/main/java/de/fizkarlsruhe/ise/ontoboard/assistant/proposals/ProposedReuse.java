package de.fizkarlsruhe.ise.ontoboard.assistant.proposals;

import de.fizkarlsruhe.ise.ontoboard.assistant.reuse.ReuseCandidates;
import de.fizkarlsruhe.ise.ontoboard.robot.TermExtract;

/**
 * A reuse card's term and method (1.159.0, C3): as the answer wrote them, and once checked, the
 * candidate OntoBoard found that the term names, with its label, source and where it was found.
 */
public final class ProposedReuse {

    static final ProposedReuse NONE = new ProposedReuse(null, null, null, null);

    private final String term;
    private final String methodText;
    private final ReuseCandidates.Candidate candidate;
    private final TermExtract.Method method;

    ProposedReuse(String term, String methodText, ReuseCandidates.Candidate candidate,
            TermExtract.Method method) {
        this.term = term;
        this.methodText = methodText;
        this.candidate = candidate;
        this.method = method;
    }

    /** The term as the answer wrote it: a candidate's IRI. */
    public String getTerm() {
        return term;
    }

    /** The method as the answer wrote it; null when it gave none. */
    public String getMethodText() {
        return methodText;
    }

    /** The candidate the term names, once checked; null before. */
    public ReuseCandidates.Candidate getCandidate() {
        return candidate;
    }

    /** The method Import terms is opened with, once checked: BOT unless the answer named one. */
    public TermExtract.Method getMethod() {
        return method;
    }

    /** Whether the project imports the term already: then it is used as it is. */
    public boolean isImportedAlready() {
        return candidate != null && candidate.getWhere() == ReuseCandidates.Where.IMPORTED;
    }

    ProposedReuse checked(ReuseCandidates.Candidate found, TermExtract.Method chosen) {
        return new ProposedReuse(term, methodText, found, chosen);
    }
}

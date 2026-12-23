package de.fizkarlsruhe.ise.ontoboard.assistant.session;

import de.fizkarlsruhe.ise.ontoboard.assistant.reuse.ReuseCandidates;
import de.fizkarlsruhe.ise.ontoboard.robot.TermExtract;

/**
 * Opens Import terms for an accepted reuse card (1.159.0, C3): the term, its source and the
 * method filled in. The person presses Import there; nothing is imported without it.
 */
public interface ImportRunner {

    /** @return whether the person pressed Import - false when the form was closed */
    boolean open(ReuseCandidates.Candidate candidate, TermExtract.Method method);

    /** Opens a pattern's term in the pattern library, any other in Import terms. */
    static ImportRunner byPlace(ImportRunner fromSource, ImportRunner fromLibrary) {
        return (candidate, method) -> candidate != null
                && candidate.getWhere() == ReuseCandidates.Where.LIBRARY
                        ? fromLibrary.open(candidate, method) : fromSource.open(candidate, method);
    }
}

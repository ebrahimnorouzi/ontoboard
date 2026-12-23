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
}

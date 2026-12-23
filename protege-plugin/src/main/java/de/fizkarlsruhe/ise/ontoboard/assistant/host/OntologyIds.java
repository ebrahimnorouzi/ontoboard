package de.fizkarlsruhe.ise.ontoboard.assistant.host;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyChange;
import org.semanticweb.owlapi.model.OWLOntologyID;
import org.semanticweb.owlapi.model.SetOntologyID;

/**
 * What the assistant column keeps per ontology ID, kept when the ID changes. A new ontology IRI
 * or version IRI - a release's bump - left the conversation on screen under the old ID, and every
 * later "Explain the reasoner problem...", "Why is this unsatisfiable?" and the board's "Add to
 * assistant context" went to a new, empty one the column did not show (review 1.153.0
 * reasoner-01).
 */
public final class OntologyIds {

    private OntologyIds() {
    }

    /** Moves what is kept under an ontology's old ID to its new one, for each ID change. */
    public static <T> void follow(Map<OWLOntologyID, T> byId,
            List<? extends OWLOntologyChange> changes) {
        for (OWLOntologyChange change : changes) {
            if (change instanceof SetOntologyID) {
                OWLOntologyID from = ((SetOntologyID) change).getOriginalOntologyID();
                OWLOntologyID to = ((SetOntologyID) change).getNewOntologyID();
                if (!from.equals(to) && byId.containsKey(from)) {
                    byId.put(to, byId.remove(from));
                }
            }
        }
    }

    /**
     * F11 (N6, 1.159.0): what is kept under {@code ontology}'s ID for another object with that ID -
     * an ontology removed and its file opened again - taken out and answered, to be stopped; null
     * where nothing is kept for it, or what is kept was made for this very object.
     */
    public static <T> T takeStale(Map<OWLOntologyID, T> byId, OWLOntology ontology,
            Function<? super T, OWLOntology> madeFor) {
        OWLOntologyID id = ontology.getOntologyID();
        T kept = byId.get(id);
        if (kept == null || madeFor.apply(kept) == ontology) {
            return null;
        }
        return byId.remove(id);
    }
}

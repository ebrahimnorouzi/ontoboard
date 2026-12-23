package de.fizkarlsruhe.ise.ontoboard.assistant.host;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import com.google.common.base.Optional;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyChange;
import org.semanticweb.owlapi.model.OWLOntologyID;
import org.semanticweb.owlapi.model.OWLOntologyManager;
import org.semanticweb.owlapi.model.SetOntologyID;

/** The column's conversations are kept per ontology ID, and follow a change of that ID. */
class OntologyIdsTest {

    /**
     * Review 1.153.0 reasoner-01: the ontology's version IRI was changed - a release's bump -
     * and every later "Explain the reasoner problem..." went to a new, empty conversation the
     * column did not show, while the one on screen stayed under the old ID.
     */
    @Test
    void aConversationFollowsANewVersionIri() throws Exception {
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        IRI iri = IRI.create("http://example.org/onto");
        OWLOntology ontology = manager.createOntology(new OWLOntologyID(Optional.of(iri),
                Optional.of(IRI.create("http://example.org/onto/1.0"))));
        OWLOntologyID before = ontology.getOntologyID();
        Map<OWLOntologyID, String> sessions = new HashMap<OWLOntologyID, String>();
        sessions.put(before, "the conversation on screen");
        OWLOntologyID after = new OWLOntologyID(Optional.of(iri),
                Optional.of(IRI.create("http://example.org/onto/1.1")));
        List<OWLOntologyChange> changes = java.util.Collections.<OWLOntologyChange>singletonList(
                new SetOntologyID(ontology, after));
        manager.applyChanges(changes);

        OntologyIds.follow(sessions, changes);

        assertEquals("the conversation on screen", sessions.get(ontology.getOntologyID()));
        assertFalse(sessions.containsKey(before), sessions.toString());
    }

    /** Another ontology's conversation, and one whose ID did not change, stay where they are. */
    @Test
    void otherConversationsStay() throws Exception {
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLOntology one = manager.createOntology(IRI.create("http://example.org/one"));
        OWLOntology two = manager.createOntology(IRI.create("http://example.org/two"));
        Map<OWLOntologyID, String> sessions = new HashMap<OWLOntologyID, String>();
        sessions.put(one.getOntologyID(), "one");
        sessions.put(two.getOntologyID(), "two");

        OntologyIds.follow(sessions, java.util.Collections.<OWLOntologyChange>emptyList());

        assertEquals("one", sessions.get(one.getOntologyID()));
        assertEquals("two", sessions.get(two.getOntologyID()));
    }

    /** What the column keeps for an ontology, and the ontology object it was made for. */
    private static final class Made {
        final OWLOntology madeFor;

        Made(OWLOntology madeFor) {
            this.madeFor = madeFor;
        }
    }

    /**
     * F11 (N6, 1.159.0): an ontology removed and its file opened again has the same ID and is a new
     * object. The conversation made for the removed one is not given to it - an Accept built its
     * changes for the removed object, and the open one stayed as it was - it is taken out, to be
     * stopped, and the one opened again gets its own.
     */
    @Test
    void aConversationForARemovedOntologyIsNotGivenToTheOneOpenedAgain() throws Exception {
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        IRI iri = IRI.create("http://example.org/onto");
        OWLOntology removed = manager.createOntology(iri);
        Map<OWLOntologyID, Made> sessions = new HashMap<OWLOntologyID, Made>();
        Made old = new Made(removed);
        sessions.put(removed.getOntologyID(), old);
        manager.removeOntology(removed);
        OWLOntology openedAgain = manager.createOntology(iri);
        assertEquals(removed.getOntologyID(), openedAgain.getOntologyID(), "the same ID");

        Made taken = OntologyIds.takeStale(sessions, openedAgain, made -> made.madeFor);

        assertSame(old, taken, "the old conversation is taken out, to be stopped");
        assertFalse(sessions.containsKey(openedAgain.getOntologyID()), sessions.toString());
    }

    /**
     * The conversation of the ontology still open stays, and so does every other; an ontology with
     * nothing kept for it has nothing taken.
     */
    @Test
    void theConversationOfTheOntologyStillOpenStays() throws Exception {
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLOntology open = manager.createOntology(IRI.create("http://example.org/open"));
        OWLOntology other = manager.createOntology(IRI.create("http://example.org/other"));
        Map<OWLOntologyID, Made> sessions = new HashMap<OWLOntologyID, Made>();
        Made mine = new Made(open);
        sessions.put(open.getOntologyID(), mine);
        sessions.put(other.getOntologyID(), new Made(other));

        assertNull(OntologyIds.takeStale(sessions, open, made -> made.madeFor));
        assertSame(mine, sessions.get(open.getOntologyID()));
        assertEquals(2, sessions.size(), sessions.toString());

        OWLOntology fresh = manager.createOntology(IRI.create("http://example.org/fresh"));
        assertNull(OntologyIds.takeStale(sessions, fresh, made -> made.madeFor));
        assertEquals(2, sessions.size(), sessions.toString());
    }
}

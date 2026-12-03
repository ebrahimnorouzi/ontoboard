package de.fizkarlsruhe.ise.ontoboard.menu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.robot.SourceHierarchy;
import de.fizkarlsruhe.ise.ontoboard.robot.TermSearch;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyManager;

/**
 * I3 (1.157.0): "i load one ontology, choose some terms to import, then select another ontology
 * and load it ... but previous terms gone". The terms chosen stay; the source they come from is
 * kept for the session, and a source nothing is chosen from is let go when another loads (N8).
 */
class FindTermsKeepsSourcesTest {

    private static final String A = "https://example.org/a.owl";
    private static final String B = "https://example.org/b.owl";

    private final AtomicInteger parses = new AtomicInteger();

    /** Stands in for the parse: counts it, and makes a small ontology named after the address. */
    private final SessionSources.Loader loader = address -> {
        parses.incrementAndGet();
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLDataFactory df = manager.getOWLDataFactory();
        OWLOntology made = manager.createOntology(IRI.create(address.replace(".owl", "")));
        IRI term = IRI.create(address.replace(".owl", "#t"));
        manager.addAxiom(made, df.getOWLDeclarationAxiom(df.getOWLClass(term)));
        TermSearch index = TermSearch.ofEveryKind(made);
        return new SessionSources.Loaded(address, made, index,
                Collections.<SourceHierarchy.Kind, SourceHierarchy>emptyMap());
    };

    /** Asked: terms from a second ontology without losing the first's. */
    @Test
    void loadingAnotherSourceKeepsTheChosen() throws Exception {
        SessionSources sessions = new SessionSources();
        ChosenTerms chosen = new ChosenTerms();
        SessionSources.Loaded a = sessions.obtain(A, loader);
        chosen.add(chosen.sourceFor(a.ontology(), A), only(a));

        SessionSources.Loaded b = sessions.obtain(B, loader);
        sessions.keepWhatIsChosenAnd(b, chosen);

        assertEquals(1, chosen.sources().size(), "A's terms are still chosen");
        assertSame(a.ontology(), chosen.sources().get(0).ontology());
        assertNotNull(sessions.get(A), "and A is kept, to be imported from");
        assertNotNull(sessions.get(B));
    }

    /** A source nothing is chosen from is let go when another loads: its memory comes back. */
    @Test
    void aSourceWithNothingChosenIsLetGo() throws Exception {
        SessionSources sessions = new SessionSources();
        ChosenTerms chosen = new ChosenTerms();
        sessions.obtain(A, loader);

        SessionSources.Loaded b = sessions.obtain(B, loader);
        sessions.keepWhatIsChosenAnd(b, chosen);

        assertNull(sessions.get(A));
        assertNotNull(sessions.get(B));
    }

    /** Going back to a source something is chosen from does not parse it again. */
    @Test
    void aSourceWithChosenTermsIsKept() throws Exception {
        SessionSources sessions = new SessionSources();
        ChosenTerms chosen = new ChosenTerms();
        SessionSources.Loaded a = sessions.obtain(A, loader);
        chosen.add(chosen.sourceFor(a.ontology(), A), only(a));
        SessionSources.Loaded b = sessions.obtain(B, loader);
        sessions.keepWhatIsChosenAnd(b, chosen);
        assertEquals(2, parses.get());

        SessionSources.Loaded again = sessions.obtain(A, loader);

        assertSame(a, again, "kept, not parsed again");
        assertEquals(2, parses.get());
    }

    /**
     * 1.157.0's review, finding 7: a source nothing was chosen from was let go here, but the
     * chosen terms still held it, and its ontology, until the window closed - GO, then ChEBI lite,
     * then a third, all in memory - and a source read again came back holding the ontology let
     * go, not the one just read.
     */
    @Test
    void aSourceLetGoIsLetGoByTheChosenTermsToo() throws Exception {
        SessionSources sessions = new SessionSources();
        ChosenTerms chosen = new ChosenTerms();
        SessionSources.Loaded a = shown(sessions, chosen, A);
        shown(sessions, chosen, B);
        assertNull(sessions.get(A), "nothing is chosen from A: let go");

        // A new ontology with A's IRI - A read again - is held by A's source, not the old one.
        SessionSources.Loaded readAgain = loader.load(A);
        assertNotSame(a.ontology(), readAgain.ontology());
        assertSame(readAgain.ontology(), chosen.sourceFor(readAgain.ontology(), A).ontology(),
                "A's source still holds the ontology let go");
    }

    /** Finding 7: a source something is chosen from is kept, with its ontology, as before. */
    @Test
    void aSourceSomethingIsChosenFromOutlastsTheNextLoad() throws Exception {
        SessionSources sessions = new SessionSources();
        ChosenTerms chosen = new ChosenTerms();
        SessionSources.Loaded a = sessions.obtain(A, loader);
        sessions.keepWhatIsChosenAnd(a, chosen);
        ChosenTerms.Source fromA = chosen.sourceFor(a.ontology(), A);
        chosen.add(fromA, only(a));

        SessionSources.Loaded b = shown(sessions, chosen, B);
        ChosenTerms.Source fromB = chosen.sourceFor(b.ontology(), B);
        // B shown again: its source is the one a choice goes into, though nothing is chosen yet.
        sessions.keepWhatIsChosenAnd(sessions.obtain(B, loader), chosen);

        assertSame(fromA, chosen.sourceFor(a.ontology(), A));
        assertSame(a.ontology(), fromA.ontology());
        assertEquals(1, fromA.count());
        assertSame(fromB, chosen.sourceFor(b.ontology(), B), "the source shown is kept");
    }

    /** As Find terms shows a source: read or kept, the rest let go, then its chosen terms. */
    private SessionSources.Loaded shown(SessionSources sessions, ChosenTerms chosen,
            String address) throws Exception {
        SessionSources.Loaded read = sessions.obtain(address, loader);
        sessions.keepWhatIsChosenAnd(read, chosen);
        chosen.sourceFor(read.ontology(), address);
        return read;
    }

    /** A source too large for Protégé's memory is said to be, with how much Protégé has. */
    @Test
    void tooLargeSaysHowMuchProtegeHas() {
        String said = SessionSources.tooLarge(2L << 30);
        assertTrue(said.contains("2 GB"), said);
        assertTrue(said.contains("more memory"), said);
        assertTrue(SessionSources.tooLarge(3L << 29).contains("1.5 GB"));
    }

    private static TermSearch.Term only(SessionSources.Loaded loaded) {
        return loaded.index().find("", 1, true).get(0);
    }
}

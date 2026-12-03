package de.fizkarlsruhe.ise.ontoboard.menu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.robot.TermSearch;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyManager;

/**
 * I3 and F4 (1.157.0): the chosen terms are kept by source, across loading another, and a branch
 * is one entry that says how many terms it holds.
 */
class ChosenTermsTest {

    /** Asked: terms from a second ontology without losing the first's - each still its import. */
    @Test
    void twoSourcesAreKeptApart() throws Exception {
        OWLOntology first = ontology("http://example.org/first", "a", "b");
        OWLOntology second = ontology("http://example.org/second", "c");
        ChosenTerms chosen = new ChosenTerms();

        ChosenTerms.Source one = chosen.sourceFor(first, "https://example.org/first.owl");
        chosen.add(one, term(first, "a"));
        chosen.add(one, term(first, "b"));
        ChosenTerms.Source two = chosen.sourceFor(second, "https://example.org/second.owl");
        chosen.add(two, term(second, "c"));

        assertEquals(Arrays.asList(one, two), chosen.sources());
        assertEquals(set(iri(first, "a"), iri(first, "b")), one.terms());
        assertEquals(set(iri(second, "c")), two.terms());
        assertEquals(3, chosen.count());
        assertEquals("first", one.name());
    }

    /** w3id's address and the github.io file it redirects to are one ontology: one import. */
    @Test
    void oneOntologyByTwoAddressesIsOneSource() throws Exception {
        OWLOntology pmd = ontology("https://w3id.org/x", "a", "b");
        ChosenTerms chosen = new ChosenTerms();

        ChosenTerms.Source byW3id = chosen.sourceFor(pmd, "https://w3id.org/x");
        chosen.add(byW3id, term(pmd, "a"));
        ChosenTerms.Source byFile = chosen.sourceFor(pmd, "https://x.github.io/x/x.ttl");
        chosen.add(byFile, term(pmd, "b"));

        assertSame(byW3id, byFile);
        assertEquals(1, chosen.sources().size());
        assertEquals("https://w3id.org/x", byW3id.address(), "the first address it was loaded by");
        assertEquals(2, byW3id.count());
    }

    /** A branch is one entry, with its count; on import it is its terms (decision 1). */
    @Test
    void aBranchIsOneEntryWithItsCount() throws Exception {
        OWLOntology source = ontology("http://example.org/bfo", "root");
        ChosenTerms chosen = new ChosenTerms();
        ChosenTerms.Source bfo = chosen.sourceFor(source, "https://example.org/bfo.owl");
        Set<IRI> branch = new LinkedHashSet<IRI>();
        for (int i = 0; i < 41; i++) {
            branch.add(IRI.create("http://example.org/bfo#t" + i));
        }

        chosen.addBranch(bfo, IRI.create("http://example.org/bfo#t0"), "material entity", branch,
                0);

        assertEquals(1, bfo.entries().size());
        ChosenTerms.Entry entry = bfo.entries().get(0);
        assertTrue(entry.isBranch());
        assertEquals(41, entry.size());
        assertEquals("material entity, with everything under it (41 terms)", entry.describe());
        assertEquals(41, bfo.terms().size());

        chosen.addBranch(bfo, IRI.create("http://example.org/bfo#t1"), "object",
                set(IRI.create("http://example.org/bfo#t1"), IRI.create("http://example.org/bfo#t2"),
                        IRI.create("http://example.org/bfo#t3")), 2);
        assertEquals("object, with everything under it (3 terms; 2 obsolete left out)",
                bfo.entries().get(1).describe());
    }

    /** A term chosen alone and inside a branch is one term, and the branch is its entry. */
    @Test
    void aTermAlsoInABranchIsCountedOnce() throws Exception {
        OWLOntology source = ontology("http://example.org/s", "a", "b", "c");
        ChosenTerms chosen = new ChosenTerms();
        ChosenTerms.Source s = chosen.sourceFor(source, "https://example.org/s.owl");

        chosen.add(s, term(source, "b"));
        chosen.addBranch(s, iri(source, "a"), "a", set(iri(source, "a"), iri(source, "b")), 0);
        chosen.add(s, term(source, "b"));

        assertEquals(1, s.entries().size(), "b is inside the branch now: " + s.entries());
        assertEquals(2, s.count());
        assertEquals(2, chosen.count());
    }

    /** Taking a group out drops that source; the others stay. */
    @Test
    void removingASourceDropsItsTerms() throws Exception {
        OWLOntology first = ontology("http://example.org/first", "a", "b");
        OWLOntology second = ontology("http://example.org/second", "c");
        ChosenTerms chosen = new ChosenTerms();
        ChosenTerms.Source one = chosen.sourceFor(first, "https://example.org/first.owl");
        chosen.add(one, term(first, "a"));
        chosen.add(one, term(first, "b"));
        ChosenTerms.Source two = chosen.sourceFor(second, "https://example.org/second.owl");
        chosen.add(two, term(second, "c"));

        chosen.removeSource(one);
        assertEquals(Arrays.asList(two), chosen.sources());
        assertEquals(1, chosen.count());

        chosen.remove(two, iri(second, "c"));
        assertTrue(chosen.sources().isEmpty(), "a source with nothing chosen is not listed");
        assertEquals(0, chosen.count());
    }

    /**
     * A source's group taken out while the window shows that source (1.157.0's fix pass, finding
     * 15): the source was dropped, but the window kept it. Its ticks still showed the terms taken
     * out, and terms ticked after went into a source in no list, so Add them left them out without
     * a word. Now what was chosen from it goes, and what is ticked after is chosen.
     */
    @Test
    void aSourceTakenOutStillTakesWhatIsTickedAfter() throws Exception {
        OWLOntology first = ontology("http://example.org/first", "a", "b");
        ChosenTerms chosen = new ChosenTerms();
        ChosenTerms.Source shown = chosen.sourceFor(first, "https://example.org/first.owl");
        chosen.add(shown, term(first, "a"));

        chosen.removeSource(shown);
        assertFalse(shown.holds(iri(first, "a")), "its ticks go with what was chosen");
        chosen.add(shown, term(first, "b"));

        assertEquals(Arrays.asList(shown), chosen.sources(), "what is ticked after is chosen");
        assertEquals(1, chosen.count());
    }

    /**
     * Closing the window lets go of every source (N8), chosen from or not: the next one read is
     * a new source, holding the ontology read then.
     */
    @Test
    void closingLetsGoOfEverySource() throws Exception {
        OWLOntology first = ontology("http://example.org/first", "a");
        ChosenTerms chosen = new ChosenTerms();
        chosen.add(chosen.sourceFor(first, "https://example.org/first.owl"), term(first, "a"));
        chosen.sourceFor(ontology("http://example.org/second", "c"), "https://example.org/second.owl");

        chosen.clear();

        assertTrue(chosen.sources().isEmpty());
        OWLOntology readAgain = ontology("http://example.org/first", "a");
        assertSame(readAgain, chosen.sourceFor(readAgain, "https://example.org/first.owl").ontology(),
                "the ontology read again, not the one let go");
    }

    /** A class's individuals chosen together are one entry, kept apart from the class itself. */
    @Test
    void aClassesIndividualsAreOneEntryApartFromTheClass() throws Exception {
        OWLOntology source = ontology("http://example.org/s", "person");
        ChosenTerms chosen = new ChosenTerms();
        ChosenTerms.Source s = chosen.sourceFor(source, "https://example.org/s.owl");
        IRI person = iri(source, "person");

        chosen.add(s, term(source, "person"));
        chosen.addIndividualsOf(s, person, "person", set(IRI.create("http://example.org/s#ada"),
                IRI.create("http://example.org/s#alan")), 0, 0);

        assertEquals(2, s.entries().size(), "the class and its individuals");
        assertEquals("person: its 2 individuals", s.entries().get(1).describe());
        chosen.remove(s, person);
        assertEquals(1, s.entries().size(), "taking the class out leaves its individuals");
        assertEquals(2, s.count());
        chosen.remove(s, s.entries().get(0));
        assertEquals(0, s.count());
    }

    /** What a branch left out is said: obsolete terms, and terms already the project's (F8). */
    @Test
    void whatABranchLeftOutIsSaid() throws Exception {
        OWLOntology source = ontology("http://example.org/s", "a");
        ChosenTerms chosen = new ChosenTerms();
        ChosenTerms.Source s = chosen.sourceFor(source, "https://example.org/s.owl");

        chosen.addBranch(s, iri(source, "a"), "a", set(iri(source, "a")), 2, 3);

        assertEquals("a, with everything under it (1 term; 2 obsolete and 3 already yours left out)",
                s.entries().get(0).describe());
        assertEquals(3, s.entries().get(0).yoursLeftOut());
    }

    // ------------------------------------------------------------------------------------- helpers

    private static OWLOntology ontology(String iri, String... classes) throws Exception {
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLDataFactory df = manager.getOWLDataFactory();
        OWLOntology made = manager.createOntology(IRI.create(iri));
        for (String name : classes) {
            IRI term = IRI.create(iri + "#" + name);
            manager.addAxiom(made, df.getOWLDeclarationAxiom(df.getOWLClass(term)));
            manager.addAxiom(made, df.getOWLAnnotationAssertionAxiom(df.getRDFSLabel(), term,
                    df.getOWLLiteral(name, "en")));
        }
        return made;
    }

    private static IRI iri(OWLOntology ontology, String name) {
        return IRI.create(ontology.getOntologyID().getOntologyIRI().get() + "#" + name);
    }

    private static TermSearch.Term term(OWLOntology ontology, String name) {
        return TermSearch.of(ontology).termFor(iri(ontology, name));
    }

    private static Set<IRI> set(IRI... iris) {
        return new HashSet<IRI>(Arrays.asList(iris));
    }
}

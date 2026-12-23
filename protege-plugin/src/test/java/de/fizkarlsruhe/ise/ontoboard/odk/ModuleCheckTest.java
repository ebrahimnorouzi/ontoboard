package de.fizkarlsruhe.ise.ontoboard.odk;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.semanticweb.HermiT.ReasonerFactory;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLNamedIndividual;
import org.semanticweb.owlapi.model.OWLObjectProperty;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyManager;

/**
 * D10, E4 (1.156.0): a new import module is reasoned over when it is made.
 *
 * <p>UO's units are classes with one member each. The BOT module of {@code gram} brought
 * {@code giga base pair} with its parent {@code base pair}, so HermiT found the two equal - and
 * ODK's release, which reasons with {@code --equivalent-classes-allowed asserted-only}, stopped
 * on an equivalence nobody had written. The fixture is that shape, in five axioms.
 */
class ModuleCheckTest {

    private static final String UNITS = "http://example.org/units#";
    private static final String MINE = "http://example.org/mine#";

    private static final OWLDataFactory DF = OWLManager.getOWLDataFactory();
    private static final OWLClass BASE_PAIR = DF.getOWLClass(IRI.create(UNITS + "base_pair"));
    private static final OWLClass GIGA_BASE_PAIR =
            DF.getOWLClass(IRI.create(UNITS + "giga_base_pair"));
    private static final OWLNamedIndividual BP =
            DF.getOWLNamedIndividual(IRI.create(UNITS + "bp"));
    private static final OWLNamedIndividual GBP =
            DF.getOWLNamedIndividual(IRI.create(UNITS + "gbp"));

    /** The person's own ontology: a sequence length measured in base pairs. */
    private static Set<OWLAxiom> edit() {
        OWLClass length = DF.getOWLClass(IRI.create(MINE + "sequence_length"));
        OWLObjectProperty hasUnit = DF.getOWLObjectProperty(IRI.create(MINE + "has_unit"));
        return new LinkedHashSet<OWLAxiom>(Arrays.asList(
                DF.getOWLDeclarationAxiom(length),
                DF.getOWLDeclarationAxiom(hasUnit),
                DF.getOWLSubClassOfAxiom(length,
                        DF.getOWLObjectSomeValuesFrom(hasUnit, BASE_PAIR))));
    }

    /** Each unit a class with one member, and giga base pair under base pair, as UO has them. */
    private static Set<OWLAxiom> unitModule(boolean underItsParent) {
        Set<OWLAxiom> axioms = new LinkedHashSet<OWLAxiom>(Arrays.asList(
                DF.getOWLDeclarationAxiom(BASE_PAIR),
                DF.getOWLDeclarationAxiom(GIGA_BASE_PAIR),
                DF.getOWLEquivalentClassesAxiom(BASE_PAIR, DF.getOWLObjectOneOf(BP)),
                DF.getOWLEquivalentClassesAxiom(GIGA_BASE_PAIR, DF.getOWLObjectOneOf(GBP))));
        if (underItsParent) {
            axioms.add(DF.getOWLSubClassOfAxiom(GIGA_BASE_PAIR, BASE_PAIR));
        }
        return axioms;
    }

    private static OWLOntology ontology(String name, Set<OWLAxiom> first, Set<OWLAxiom> second)
            throws Exception {
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        Set<OWLAxiom> axioms = new HashSet<OWLAxiom>(first);
        axioms.addAll(second);
        return manager.createOntology(axioms, IRI.create("http://example.org/" + name + ".owl"));
    }

    private static Set<OWLAxiom> none() {
        return new HashSet<OWLAxiom>();
    }

    private static Set<OWLClass> classesOf(ModuleCheck.Pair pair) {
        return new HashSet<OWLClass>(Arrays.asList(pair.first(), pair.second()));
    }

    @Test
    void equivalencesNobodyAssertedAreFound() throws Exception {
        OWLOntology without = ontology("without", edit(), none());
        OWLOntology with = ontology("with", edit(), unitModule(true));

        ModuleCheck.Result result = ModuleCheck.of(with, without, new ReasonerFactory(),
                ModuleCheck.DEFAULT_MILLIS);

        assertFalse(result.timedOut(), "HermiT needs well under 20 s for seven axioms");
        assertFalse(result.inconsistent());
        assertEquals(1, result.newEquivalences().size(), result.newEquivalences().toString());
        assertEquals(new HashSet<OWLClass>(Arrays.asList(BASE_PAIR, GIGA_BASE_PAIR)),
                classesOf(result.newEquivalences().get(0)));
    }

    @Test
    void noneWithoutTheModule() throws Exception {
        OWLOntology without = ontology("without", edit(), none());

        ModuleCheck.Result same = ModuleCheck.of(without, without, new ReasonerFactory(),
                ModuleCheck.DEFAULT_MILLIS);
        assertFalse(same.timedOut());
        assertTrue(same.newEquivalences().isEmpty(), same.newEquivalences().toString());

        // The same units, each with its one member, but not one under the other: nothing equal.
        ModuleCheck.Result apart = ModuleCheck.of(ontology("apart", edit(), unitModule(false)),
                without, new ReasonerFactory(), ModuleCheck.DEFAULT_MILLIS);
        assertFalse(apart.timedOut());
        assertTrue(apart.newEquivalences().isEmpty(), apart.newEquivalences().toString());
    }

    /** What an axiom says is not news, wherever it is said: ODK's check passes it too. */
    @Test
    void anEquivalenceSomeoneAssertedIsNotReported() throws Exception {
        Set<OWLAxiom> said = unitModule(true);
        said.add(DF.getOWLEquivalentClassesAxiom(BASE_PAIR, GIGA_BASE_PAIR));

        ModuleCheck.Result result = ModuleCheck.of(ontology("said", edit(), said),
                ontology("without", edit(), none()), new ReasonerFactory(),
                ModuleCheck.DEFAULT_MILLIS);

        assertFalse(result.timedOut());
        assertTrue(result.newEquivalences().isEmpty(), result.newEquivalences().toString());
    }

    /** Two classes the ontology made equal before the module came are not the module's doing. */
    @Test
    void anEquivalenceTheOntologyAlreadyHadIsNotNew() throws Exception {
        Set<OWLAxiom> mine = edit();
        mine.addAll(unitModule(true));
        OWLOntology before = ontology("before", mine, none());
        OWLClass length = DF.getOWLClass(IRI.create(MINE + "sequence_length"));
        Set<OWLAxiom> more = new HashSet<OWLAxiom>();
        more.add(DF.getOWLDeclarationAxiom(length));

        ModuleCheck.Result result = ModuleCheck.of(ontology("after", mine, more), before,
                new ReasonerFactory(), ModuleCheck.DEFAULT_MILLIS);

        assertFalse(result.timedOut());
        assertTrue(result.newEquivalences().isEmpty(), result.newEquivalences().toString());
    }

    /**
     * By a reasoner that cannot finish within the limit (1.159.0, N1's sibling, found in Phase
     * A): HermiT with 0 ms - 1 ms a run - lost only if this thread was held up between asking and
     * waiting while HermiT answered; a race all the same, as the release check's was.
     */
    @Test
    void aTimeLimitIsKept() throws Exception {
        ModuleCheck.Result result = ModuleCheck.of(ontology("with", edit(), unitModule(true)),
                ontology("without", edit(), none()), SlowReasoner.factory(), 300);

        assertTrue(result.timedOut());
        assertTrue(result.newEquivalences().isEmpty(), "nothing is claimed without an answer");
        assertFalse(result.inconsistent());
    }
}

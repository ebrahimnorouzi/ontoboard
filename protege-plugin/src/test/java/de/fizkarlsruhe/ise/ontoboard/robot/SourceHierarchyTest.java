package de.fizkarlsruhe.ise.ontoboard.robot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLClassAssertionAxiom;
import org.semanticweb.owlapi.model.OWLNamedIndividual;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.parameters.Imports;

/**
 * F4 (1.157.0): Find terms shows a source's hierarchy beside its search, and a branch can be
 * chosen whole. Read on NFDIcore, which holds BFO 2020's classes; the sizes ChEBI lite has are made
 * up.
 */
class SourceHierarchyTest {

    private static final String OBO = "http://purl.obolibrary.org/obo/";
    private static final IRI ENTITY = IRI.create(OBO + "BFO_0000001");
    private static final IRI MATERIAL_ENTITY = IRI.create(OBO + "BFO_0000040");
    private static final IRI OBJECT = IRI.create(OBO + "BFO_0000030");
    private static final IRI FIAT_OBJECT_PART = IRI.create(OBO + "BFO_0000024");
    private static final IRI OBJECT_AGGREGATE = IRI.create(OBO + "BFO_0000027");

    private static OWLOntology nfdicore;
    private static Function<IRI, String> labels;

    @BeforeAll
    static void load() throws Exception {
        nfdicore = OWLManager.createOWLOntologyManager().loadOntologyFromOntologyDocument(
                new File("../benchmarks/assistant/ontologies/nfdicore.owl"));
        // The labels Find terms shows, from today's search (ruling P1 in the 1.157.0 ledger).
        Map<IRI, String> byIri = new HashMap<IRI, String>();
        for (TermSearch.Term term : TermSearch.of(nfdicore).find("", Integer.MAX_VALUE, true)) {
            byIri.put(IRI.create(term.getIri()), term.getLabel());
        }
        labels = iri -> byIri.containsKey(iri) ? byIri.get(iri) : TermSearch.localName(
                iri.toString());
    }

    /** Material entity sits under independent continuant, with its three children by label. */
    @Test
    void materialEntitySitsUnderItsParentWithItsChildren() {
        SourceHierarchy classes = SourceHierarchy.of(nfdicore, SourceHierarchy.Kind.CLASSES, labels);

        assertEquals(Arrays.asList(IRI.create(OBO + "BFO_0000004")),
                classes.parentsOf(MATERIAL_ENTITY));
        assertEquals(Arrays.asList(FIAT_OBJECT_PART, OBJECT, OBJECT_AGGREGATE),
                classes.childrenOf(MATERIAL_ENTITY), "fiat object part, object, object aggregate");
        assertEquals(Arrays.asList(MATERIAL_ENTITY), classes.parentsOf(OBJECT));
        assertTrue(classes.childrenOf(OBJECT).isEmpty(), "NFDIcore puts nothing under object");
    }

    /**
     * The roots are the classes with no parent that have children; the parentless ones with none
     * are apart, for the tree's last node. Between them and what is under the roots, every class.
     */
    @Test
    void theRootsHaveChildrenAndTheLooseAreApart() {
        SourceHierarchy classes = SourceHierarchy.of(nfdicore, SourceHierarchy.Kind.CLASSES, labels);

        assertTrue(classes.roots().contains(ENTITY));
        Set<IRI> reached = new HashSet<IRI>();
        for (IRI root : classes.roots()) {
            assertTrue(classes.parentsOf(root).isEmpty(), root + " has a parent");
            assertFalse(classes.childrenOf(root).isEmpty(), root + " has no children");
            reached.addAll(classes.branchOf(root));
        }
        for (IRI loose : classes.loose()) {
            assertTrue(classes.parentsOf(loose).isEmpty(), loose + " has a parent");
            assertTrue(classes.childrenOf(loose).isEmpty(), loose + " has children");
            assertTrue(reached.add(loose), loose + " is also under a root");
        }
        assertEquals(classes.size(), reached.size(), "every class is in the tree once at least");
        assertEquals(ownClasses(), classes.size());
    }

    /** A branch is the node and everything under it, each once. */
    @Test
    void aBranchIsTheNodeAndEverythingUnderIt() {
        SourceHierarchy classes = SourceHierarchy.of(nfdicore, SourceHierarchy.Kind.CLASSES, labels);

        Set<IRI> branch = classes.branchOf(MATERIAL_ENTITY);
        assertTrue(branch.containsAll(Arrays.asList(MATERIAL_ENTITY, OBJECT, FIAT_OBJECT_PART,
                OBJECT_AGGREGATE)));
        assertEquals(walked(classes, MATERIAL_ENTITY), branch);
        assertEquals(walked(classes, ENTITY), classes.branchOf(ENTITY));
        assertTrue(classes.branchOf(ENTITY).size() > 100, "BFO's entity holds most of NFDIcore");
    }

    /** A class under two parents shows under each, and a branch holding both has it once. */
    @Test
    void aClassUnderTwoParentsShowsUnderEach() {
        IRI a = iri("A");
        IRI b = iri("B");
        IRI c = iri("C");
        IRI top = iri("Top");
        Map<IRI, List<IRI>> parents = new HashMap<IRI, List<IRI>>();
        parents.put(a, Arrays.asList(top));
        parents.put(b, Arrays.asList(top));
        parents.put(c, Arrays.asList(a, b));
        SourceHierarchy made = SourceHierarchy.fromParents(set(top, a, b, c), parents,
                SourceHierarchyTest::nameOf);

        assertEquals(Arrays.asList(c), made.childrenOf(a));
        assertEquals(Arrays.asList(c), made.childrenOf(b));
        assertEquals(Arrays.asList(a, b), made.parentsOf(c));
        assertEquals(set(top, a, b, c), made.branchOf(top));
        assertEquals(4, made.branchOf(top).size(), "C once");
    }

    /** A cycle - A under B, B under A - ends: its branch holds each once, and it has a root. */
    @Test
    void aBranchThroughACycleEndsAndHoldsEachTermOnce() {
        IRI a = iri("A");
        IRI b = iri("B");
        IRI c = iri("C");
        Map<IRI, List<IRI>> parents = new HashMap<IRI, List<IRI>>();
        parents.put(a, Arrays.asList(b));
        parents.put(b, Arrays.asList(a));
        parents.put(c, Arrays.asList(a));
        SourceHierarchy made = SourceHierarchy.fromParents(set(a, b, c), parents,
                SourceHierarchyTest::nameOf);

        assertEquals(set(a, b, c), made.branchOf(a));
        assertTrue(made.roots().contains(a) || made.roots().contains(b),
                "a cycle nothing leads to is still in the tree: " + made.roots());
        assertTrue(made.loose().isEmpty());
    }

    /** Individuals sit under each named class they are asserted to be; a class's branch is them. */
    @Test
    void individualsSitUnderTheirClasses() {
        SourceHierarchy individuals = SourceHierarchy.of(nfdicore,
                SourceHierarchy.Kind.INDIVIDUALS, labels);

        assertFalse(individuals.roots().isEmpty());
        for (IRI group : individuals.roots()) {
            assertTrue(individuals.isGroup(group), group + " is a class, shown as a group");
        }
        int checked = 0;
        for (OWLClassAssertionAxiom typed : nfdicore.getAxioms(
                org.semanticweb.owlapi.model.AxiomType.CLASS_ASSERTION, Imports.INCLUDED)) {
            if (typed.getClassExpression().isAnonymous() || typed.getIndividual().isAnonymous()) {
                continue;
            }
            OWLClass type = typed.getClassExpression().asOWLClass();
            OWLNamedIndividual individual = typed.getIndividual().asOWLNamedIndividual();
            assertTrue(individuals.childrenOf(type.getIRI()).contains(individual.getIRI()),
                    individual + " under " + type);
            assertFalse(individuals.branchOf(type.getIRI()).contains(type.getIRI()),
                    "a class's branch of individuals is its individuals alone");
            checked++;
        }
        assertTrue(checked > 0, "nfdicore asserts types of its individuals");
        assertEquals(nfdicore.getIndividualsInSignature(Imports.INCLUDED).size(),
                individuals.size());
    }

    /**
     * ChEBI lite's shape, made up: 240,000 classes under three roots, one node with 8,797 children.
     * N6 gives the window 2 s after the parse for the build with its roots; it took 0.73 to 1.92 s
     * here in twelve builds (2026-12-22). So the fastest of three is held to 4 s, twice N6's: a
     * slow runner passes, a build that grows faster than its terms does not. What is asked is
     * counted, not timed (1.160.0, T1; the children were under 200 ms): the names a sort reads,
     * which a children lookup costs. The build reads the roots' names alone, the wide node's
     * children are each named once, and a second look reads none.
     */
    @Test
    void twoHundredFortyThousandClassesWithinABudget() {
        Set<IRI> terms = new LinkedHashSet<IRI>();
        Map<IRI, List<IRI>> parents = new HashMap<IRI, List<IRI>>();
        IRI[] roots = {iri("R0"), iri("R1"), iri("R2")};
        terms.addAll(Arrays.asList(roots));
        IRI wide = iri("Wide");
        terms.add(wide);
        parents.put(wide, Arrays.asList(roots[0]));
        List<IRI> level = new ArrayList<IRI>();
        for (int i = 0; i < 8_797; i++) {
            IRI child = iri("W" + i);
            terms.add(child);
            parents.put(child, Arrays.asList(wide));
            level.add(child);
        }
        for (int i = 0; terms.size() < 240_000; i++) {
            IRI term = iri("C" + i);
            terms.add(term);
            parents.put(term, Arrays.asList(i % 2 == 0 ? level.get(i % level.size())
                    : roots[1 + (i / 2) % 2]));
        }
        long[] named = new long[1];
        Function<IRI, String> counted = iri -> {
            named[0]++;
            return nameOf(iri);
        };

        SourceHierarchy made = null;
        List<IRI> found = null;
        List<Long> builds = new ArrayList<Long>();
        for (int run = 0; run < 3; run++) {
            named[0] = 0;
            long started = System.nanoTime();
            made = SourceHierarchy.fromParents(terms, parents, counted);
            found = made.roots();
            builds.add((System.nanoTime() - started) / 1_000_000);
        }
        long namedToBuild = named[0];
        named[0] = 0;
        List<IRI> children = made.childrenOf(wide);
        long namedForChildren = named[0];
        named[0] = 0;
        made.childrenOf(wide);
        long namedAgain = named[0];
        System.out.println("SourceHierarchy, 240,000 classes: built with its roots in " + builds
                + " ms; names read: " + namedToBuild + " to build, " + namedForChildren
                + " for 8,797 children, " + namedAgain + " for them again");

        assertEquals(Arrays.asList(roots), found);
        assertEquals(8_797, children.size());
        assertTrue(namedForChildren <= 8_797, "8,797 children sorted by reading "
                + namedForChildren + " names: each is read once, not once a comparison");
        assertEquals(0, namedAgain, "the same children asked for again are not sorted again");
        assertTrue(namedToBuild <= roots.length, "built with its roots by reading " + namedToBuild
                + " names: a node's children are sorted when they are first asked for");
        assertTrue(Collections.min(builds) < 4_000, "built with its roots in " + builds
                + " ms: the fastest over the limit");
    }

    // ------------------------------------------------------------------------------------- helpers

    private static IRI iri(String name) {
        return IRI.create("http://example.org/made#" + name);
    }

    private static String nameOf(IRI iri) {
        return TermSearch.localName(iri.toString());
    }

    private static Set<IRI> set(IRI... iris) {
        return new HashSet<IRI>(Arrays.asList(iris));
    }

    /** The classes of the signature but owl:Thing and owl:Nothing, which are no source's terms. */
    private static int ownClasses() {
        int own = 0;
        for (OWLClass type : nfdicore.getClassesInSignature(Imports.INCLUDED)) {
            own += type.isBuiltIn() ? 0 : 1;
        }
        return own;
    }

    /** The branch as a plain breadth-first walk of the children, done here. */
    private static Set<IRI> walked(SourceHierarchy hierarchy, IRI top) {
        Set<IRI> seen = new HashSet<IRI>();
        Deque<IRI> next = new ArrayDeque<IRI>();
        seen.add(top);
        next.add(top);
        while (!next.isEmpty()) {
            for (IRI child : hierarchy.childrenOf(next.poll())) {
                if (seen.add(child)) {
                    next.add(child);
                }
            }
        }
        return seen;
    }
}

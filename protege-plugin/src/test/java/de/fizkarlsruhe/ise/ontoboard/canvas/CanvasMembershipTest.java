package de.fizkarlsruhe.ise.ontoboard.canvas;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.layout.CanvasLayout;
import java.io.File;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.AddImport;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLObjectProperty;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyManager;

class CanvasMembershipTest {

    private static final String NS = "http://example.org/tiny#";
    private OWLOntology ontology;
    private CanvasMembership membership;

    @BeforeEach
    void setUp() throws Exception {
        ontology = OWLManager.createOWLOntologyManager()
                .loadOntologyFromOntologyDocument(new File("src/test/resources/fixture-tiny.ttl"));
        membership = new CanvasMembership(new CanvasLayout());
    }

    @Test
    void startsEmptyBecauseTheCanvasIsOptIn() {
        assertEquals(0, membership.size());
    }

    @Test
    void addIsIdempotent() {
        assertTrue(membership.add(NS + "Person"));
        assertFalse(membership.add(NS + "Person"));
        assertEquals(1, membership.size());
    }

    @Test
    void removeTakesTheEntityOffTheCanvasButLeavesTheOntologyAlone() {
        membership.add(NS + "Person");
        int axiomsBefore = ontology.getAxiomCount();

        assertTrue(membership.remove(NS + "Person"));
        assertFalse(membership.contains(NS + "Person"));
        assertEquals(axiomsBefore, ontology.getAxiomCount(),
                "removing from the canvas must never delete axioms");
    }

    /**
     * A board that shows the whole ontology takes on each term the ontology has gained, under its
     * parent when that is placed. The view's own until 1.158.0, when what an accepted answer of
     * the assistant made began to come on the same way.
     */
    @Test
    void aBoardThatShowsEverythingTakesOnWhatIsNewToIt() {
        CanvasLayout layout = new CanvasLayout();
        layout.showsEverything = Boolean.TRUE;
        layout.nodes.put(NS + "Agent", new CanvasLayout.NodeLayout(300, 40));
        layout.onCanvas.add(NS + "Agent");
        layout.hidden.add(NS + "Organization");
        CanvasMembership board = new CanvasMembership(layout);

        assertTrue(board.includeNewTerms(ontology, Collections::emptySet, 100));

        assertEquals(new HashSet<String>(Arrays.asList(NS + "Agent", NS + "Person", NS + "alice",
                NS + "worksFor")), board.asSet(), "all but the one somebody hid");
        CanvasLayout.NodeLayout person = layout.nodes.get(NS + "Person");
        assertTrue(person != null && person.x > 300 && person.y > 40, "under Agent");
        assertFalse(layout.nodes.containsKey(NS + "worksFor"), "under nothing: where there is room");
        assertFalse(board.includeNewTerms(ontology, Collections::emptySet, 100),
                "nothing is new to it any more");
    }

    /** No more than such a board shows: the ontology's own terms first, by their identifiers. */
    @Test
    void aBoardThatShowsEverythingTakesOnNoMoreThanItShows() {
        CanvasLayout layout = new CanvasLayout();
        layout.showsEverything = Boolean.TRUE;
        layout.onCanvas.add(NS + "Agent");

        assertTrue(new CanvasMembership(layout).includeNewTerms(ontology, Collections::emptySet, 2));

        assertEquals(Arrays.asList(NS + "Agent", NS + "Organization"), layout.onCanvas);
    }

    /** A board of chosen terms has what was chosen; one not filled yet is filled as a whole. */
    @Test
    void noOtherBoardTakesOnWhatIsNew() {
        CanvasLayout chosen = new CanvasLayout();
        chosen.onCanvas.add(NS + "Agent");
        assertFalse(new CanvasMembership(chosen).includeNewTerms(ontology, () -> {
            throw new AssertionError("read from the project's files, so not asked for here");
        }, 100));
        assertEquals(Collections.singletonList(NS + "Agent"), chosen.onCanvas);

        CanvasLayout empty = new CanvasLayout();
        empty.showsEverything = Boolean.TRUE;
        assertFalse(new CanvasMembership(empty).includeNewTerms(ontology, Collections::emptySet,
                100));
        assertTrue(empty.onCanvas.isEmpty(), empty.onCanvas.toString());
        assertFalse(new CanvasMembership(empty).includeNewTerms(null, Collections::emptySet, 100));
    }

    /**
     * What an import holds only because a term chosen from it needs it stays off such a board
     * until the ontology itself uses it - an accepted line through an imported relation, say.
     */
    @Test
    void whatAnImportBroughtAlongComesOnOnceTheOntologyUsesIt() throws Exception {
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLDataFactory factory = manager.getOWLDataFactory();
        IRI module = IRI.create("http://example.org/module");
        OWLObjectProperty hasPart = factory.getOWLObjectProperty(IRI.create(module + "#hasPart"));
        manager.addAxiom(manager.createOntology(module), factory.getOWLDeclarationAxiom(hasPart));
        OWLOntology edit = manager.createOntology(IRI.create("http://example.org/edit"));
        manager.applyChange(new AddImport(edit, factory.getOWLImportsDeclaration(module)));
        OWLClass pizza = factory.getOWLClass(IRI.create("http://example.org/edit#Pizza"));
        manager.addAxiom(edit, factory.getOWLDeclarationAxiom(pizza));
        String relation = hasPart.getIRI().toString();
        CanvasLayout layout = new CanvasLayout();
        layout.showsEverything = Boolean.TRUE;
        layout.onCanvas.add(pizza.getIRI().toString());
        CanvasMembership board = new CanvasMembership(layout);

        assertFalse(board.includeNewTerms(edit, () -> Collections.singleton(relation), 100));
        assertFalse(board.contains(relation), "only brought along");

        manager.addAxiom(edit, factory.getOWLSubClassOfAxiom(pizza,
                factory.getOWLObjectSomeValuesFrom(hasPart, pizza)));
        assertTrue(board.includeNewTerms(edit, () -> Collections.singleton(relation), 100));
        assertTrue(board.contains(relation), "the ontology's own now");
    }

    /**
     * N6 (1.159.0): Edit &gt; Undo of an accepted answer takes its class off a board that shows
     * everything; Edit &gt; Redo brings it back where it stood - not beside its parent, about 40
     * px off, as if new - and the board does not count it as gained, so a board that arranges
     * itself is not laid out again around it.
     */
    @Test
    void aTermTakenBackAndBroughtBackComesBackToItsPlace() {
        OWLOntologyManager manager = ontology.getOWLOntologyManager();
        OWLDataFactory factory = manager.getOWLDataFactory();
        OWLClass robot = factory.getOWLClass(IRI.create(NS + "Robot"));
        java.util.List<org.semanticweb.owlapi.model.OWLAxiom> made = Arrays.asList(
                factory.getOWLDeclarationAxiom(robot),
                factory.getOWLSubClassOfAxiom(robot, factory.getOWLClass(IRI.create(NS + "Agent"))));
        manager.addAxioms(ontology, new HashSet<org.semanticweb.owlapi.model.OWLAxiom>(made));
        CanvasLayout layout = new CanvasLayout();
        layout.showsEverything = Boolean.TRUE;
        layout.onCanvas.addAll(Arrays.asList(NS + "Agent", NS + "Organization", NS + "Person",
                NS + "alice", NS + "worksFor", NS + "Robot"));
        layout.nodes.put(NS + "Agent", new CanvasLayout.NodeLayout(300, 40));
        layout.nodes.put(NS + "Robot", new CanvasLayout.NodeLayout(300, 420));
        CanvasMembership board = new CanvasMembership(layout);

        manager.removeAxioms(ontology, new HashSet<org.semanticweb.owlapi.model.OWLAxiom>(made));
        assertTrue(board.dropGoneTerms(ontology), "Undo takes it off");
        assertFalse(board.contains(NS + "Robot"));

        manager.addAxioms(ontology, new HashSet<org.semanticweb.owlapi.model.OWLAxiom>(made));
        boolean gained = board.includeNewTerms(ontology, Collections::emptySet, 100);

        assertTrue(board.contains(NS + "Robot"), "Redo brings it back");
        CanvasLayout.NodeLayout at = layout.nodes.get(NS + "Robot");
        assertEquals("300.0,420.0 160.0x60.0",
                at == null ? "no place" : at.x + "," + at.y + " " + at.w + "x" + at.h,
                "where it stood");
        assertFalse(gained, "back, not new: nothing to arrange the board around");
    }

    @Test
    void expandOneHopPullsInDirectlyRelatedEntitiesOnly() {
        membership.add(NS + "Person");
        java.util.List<String> added = membership.expandOneHop(ontology, NS + "Person");

        // Agent via SubClassOf, alice via rdf:type, and worksFor - its domain, drawn from the
        // property's own node since 1.131.0. Organization was the fourth while a domain and range
        // were one arrow between the two classes; it is worksFor's neighbour now, one hop on.
        assertEquals(3, added.size(), added.toString());
        assertTrue(membership.contains(NS + "Agent"));
        assertFalse(membership.contains(NS + "Organization"));
        assertTrue(membership.contains(NS + "alice"));
        assertTrue(membership.contains(NS + "worksFor"),
                "the property the arrow stands for is a neighbour of both its ends. The hop used "
                        + "to keep only entity.isOWLClass(), so a class whose only relation is a "
                        + "restriction had the filler as a neighbour and not the property - 102 "
                        + "of them on MWO 3.0.1");
    }

    /**
     * A hop on a property reaches the terms its arrows join, and its super- and sub-properties.
     *
     * <p>This direction returned <b>nothing at all</b> until 1.122.0, for every property in every
     * ontology: the collector had no branch that started from one. Measured: 85 of 85 object
     * properties on MWO 3.0.1, 112 of 112 on DUL, 60 of 60 on NFDIcore. After the change, 0 of
     * 112 on DUL and 10 of 85 on MWO - those ten being properties the canvas draws no edge for at
     * all, which is the honest answer rather than a borrowed one.
     */
    @Test
    void expandOneHopOnAPropertyReachesWhatItsArrowsJoin() {
        membership.add(NS + "worksFor");

        java.util.List<String> added = membership.expandOneHop(ontology, NS + "worksFor");

        assertTrue(added.contains(NS + "Person"), added.toString());
        assertTrue(added.contains(NS + "Organization"), added.toString());
    }

    /**
     * One hop is adjacency in the graph the canvas draws, which is why it is asked of the
     * projection rather than of the axioms.
     *
     * <p>The rule used to be a second, hand-written reading of the axioms, and it disagreed with
     * the canvas in four measured ways at once: nothing for a property, no property inside a
     * restriction, imports excluded while the canvas includes them, and a domain-to-range jump
     * that is two hops and added 21 non-neighbours on MWO. Pinned here so that a term the board
     * would join to this one cannot stop being a neighbour without a test saying so.
     */
    @Test
    void everyNeighbourIsAnEndOfAnEdgeTheCanvasWouldDraw() {
        java.util.Set<String> hop = CanvasMembership.neighboursOf(ontology, NS + "Person");

        de.fizkarlsruhe.ise.ontoboard.model.Projection whole =
                de.fizkarlsruhe.ise.ontoboard.model.OntologyProjection.project(ontology,
                        de.fizkarlsruhe.ise.ontoboard.model.OntologyProjection.termIdentifiers(
                                ontology, org.semanticweb.owlapi.model.parameters.Imports
                                        .INCLUDED));
        for (String neighbour : hop) {
            boolean joined = false;
            for (de.fizkarlsruhe.ise.ontoboard.model.CanvasEdge edge : whole.getEdges()) {
                boolean ends = (NS + "Person").equals(edge.getSourceId())
                        || (NS + "Person").equals(edge.getTargetId());
                if (!ends) {
                    continue;
                }
                if (neighbour.equals(edge.getSourceId()) || neighbour.equals(edge.getTargetId())
                        || neighbour.equals(de.fizkarlsruhe.ise.ontoboard.model.PropertyEdgeId
                                .propertyIn(edge.getId()))) {
                    joined = true;
                    break;
                }
            }
            assertTrue(joined, neighbour + " is a neighbour of Person but no edge joins them");
        }
    }

    /**
     * The identifiers, not just how many.
     *
     * <p>This is the defect the 1.59.0 expansion work rests on: the method returned a count, so the
     * caller had nothing to place, nothing to save and nothing to collapse. Four symptoms, one missing
     * return value. Named here so a future simplification back to an int has to delete a test that
     * says why.
     */
    @Test
    void expandOneHopSaysWhichTermsItAdded() {
        membership.add(NS + "Person");

        java.util.List<String> added = membership.expandOneHop(ontology, NS + "Person");

        assertTrue(added.contains(NS + "Agent"), added.toString());
        assertTrue(added.contains(NS + "worksFor"), added.toString());
        assertTrue(added.contains(NS + "alice"), added.toString());
        assertFalse(added.contains(NS + "Person"), "the term expanded is not its own neighbour");
    }

    /** A second expansion of the same term adds nothing, and says so by returning nothing. */
    @Test
    void expandingTwiceAddsNothingTheSecondTime() {
        membership.add(NS + "Person");
        membership.expandOneHop(ontology, NS + "Person");

        assertTrue(membership.expandOneHop(ontology, NS + "Person").isEmpty());
    }

    @Test
    void expandOneHopDoesNotCountEntitiesAlreadyPresent() {
        membership.add(NS + "Person");
        membership.add(NS + "Agent");

        // alice and worksFor: the three neighbours less the one already there.
        assertEquals(2, membership.expandOneHop(ontology, NS + "Person").size());
    }
}

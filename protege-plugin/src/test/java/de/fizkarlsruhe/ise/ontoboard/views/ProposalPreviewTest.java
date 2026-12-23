package de.fizkarlsruhe.ise.ontoboard.views;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.assistant.MiniPizza;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.Proposal;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.ProposalBlock;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.ProposalChanges;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.ProposalValidator;
import de.fizkarlsruhe.ise.ontoboard.model.CanvasEdge;
import de.fizkarlsruhe.ise.ontoboard.model.CanvasNode;
import de.fizkarlsruhe.ise.ontoboard.model.OntologyProjection;
import de.fizkarlsruhe.ise.ontoboard.model.Projection;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.AddImport;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLDataProperty;
import org.semanticweb.owlapi.model.OWLNamedIndividual;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyManager;
import org.semanticweb.owlapi.model.parameters.Imports;

/**
 * N10 (1.158.0): an answer's open changes drawn over the board before anything changes - the
 * difference between two projections of a small ontology of the axioms about what is on the board
 * and what the answer names.
 */
class ProposalPreviewTest {

    static final SchemaCanvasView.Drawing UML =
            new SchemaCanvasView.Drawing(false, false, true, true);
    static final SchemaCanvasView.Drawing BOXES =
            new SchemaCanvasView.Drawing(true, false, true, true);

    static String block(String body) {
        return "```ontoboard-proposal\n" + body + "\n```\n";
    }

    /** Three classes, a relation, and the line from Pizza that uses both. */
    static final String HIERARCHY = "Three classes and a relation.\n"
            + block("action: add-class\nsubject: pizza base\nparent: Thing")
            + block("action: add-class\nsubject: thin base\nparent: pizza base")
            + block("action: add-class\nsubject: deep pan base\nparent: pizza base")
            + block("action: add-relation\nsubject: has base")
            + block("action: add-axiom\naxiom: Pizza SubClassOf 'has base' some 'pizza base'");

    private final OWLOntology pizza = MiniPizza.load();

    static List<Proposal> open(OWLOntology ontology, String answer) {
        List<Proposal> checked =
                new ProposalValidator(ontology).validateAll(ProposalBlock.parse(answer));
        for (Proposal proposal : checked) {
            assertEquals(Proposal.Status.OFFERED, proposal.getStatus(),
                    proposal + ": " + proposal.getProblem());
        }
        return checked;
    }

    static Set<String> every(OWLOntology ontology) {
        return OntologyProjection.termIdentifiers(ontology, Imports.INCLUDED);
    }

    static CanvasNode node(Projection projection, String id) {
        for (CanvasNode node : projection.getNodes()) {
            if (node.getId().equals(id)) {
                return node;
            }
        }
        return null;
    }

    static List<CanvasNode> proposedNodes(Projection projection) {
        List<CanvasNode> proposed = new ArrayList<CanvasNode>();
        for (CanvasNode node : projection.getNodes()) {
            if (node.isProposed()) {
                proposed.add(node);
            }
        }
        return proposed;
    }

    static List<CanvasEdge> proposedEdges(Projection projection) {
        List<CanvasEdge> proposed = new ArrayList<CanvasEdge>();
        for (CanvasEdge edge : projection.getEdges()) {
            if (edge.isProposed()) {
                proposed.add(edge);
            }
        }
        return proposed;
    }

    static List<CanvasEdge> removedEdges(Projection projection) {
        List<CanvasEdge> removed = new ArrayList<CanvasEdge>();
        for (CanvasEdge edge : projection.getEdges()) {
            if (edge.isRemoved()) {
                removed.add(edge);
            }
        }
        return removed;
    }

    static Set<String> ids(List<CanvasNode> nodes) {
        Set<String> ids = new HashSet<String>();
        for (CanvasNode node : nodes) {
            ids.add(node.getId());
        }
        return ids;
    }

    /** Everything the board draws of a projection, in order, one line a cell. */
    static String describe(Projection projection) {
        StringBuilder text = new StringBuilder();
        for (CanvasNode node : projection.getNodes()) {
            text.append(node.getKind()).append(' ').append(node.getId()).append(" '")
                    .append(node.getLabel()).append("' ").append(node.getRows())
                    .append(node.getNotes()).append(" curie=").append(node.getCurie())
                    .append(node.isImported() ? " imported" : "")
                    .append(node.isUnsatisfiable() ? " unsatisfiable" : "")
                    .append(node.isProposed() ? " proposed" : "").append('\n');
        }
        for (CanvasEdge edge : projection.getEdges()) {
            text.append(edge.getKind()).append(' ').append(edge.getId()).append(' ')
                    .append(edge.getSourceId()).append(" -> ").append(edge.getTargetId())
                    .append(" '").append(edge.getLabel()).append('\'')
                    .append(edge.isProposed() ? " proposed" : "")
                    .append(edge.isRemoved() ? " removed" : "").append('\n');
        }
        return text.toString();
    }

    @Test
    void threeClassesALineAndARelationAreWhatIsDrawn() {
        List<Proposal> open = open(pizza, HIERARCHY);
        Set<String> members = every(pizza);
        Projection shown = SchemaCanvasView.drawBoard(pizza, members, false, UML);

        ProposalPreview preview = ProposalPreview.of(pizza, members, open, false, UML);
        Projection drawn = preview.over(shown);

        String base = open.get(0).getSubjectIri().toString();
        String thin = open.get(1).getSubjectIri().toString();
        String deep = open.get(2).getSubjectIri().toString();
        assertEquals(new HashSet<String>(Arrays.asList(base, thin, deep)), ids(proposedNodes(drawn)),
                describe(drawn));
        assertEquals("pizza base", node(drawn, base).getLabel(), "read with the name given");

        List<CanvasEdge> lines = proposedEdges(drawn);
        assertEquals(3, lines.size(), describe(drawn));
        Set<String> subclass = new HashSet<String>();
        CanvasEdge relation = null;
        for (CanvasEdge line : lines) {
            if (line.getKind() == CanvasEdge.Kind.SUBCLASS) {
                subclass.add(line.getSourceId() + " -> " + line.getTargetId());
            } else {
                relation = line;
            }
        }
        assertEquals(new HashSet<String>(Arrays.asList(thin + " -> " + base, deep + " -> " + base)),
                subclass);
        assertNotNull(relation);
        assertEquals(CanvasEdge.Kind.OBJECT_PROPERTY, relation.getKind());
        assertEquals(MiniPizza.iri("Pizza").toString(), relation.getSourceId());
        assertEquals(base, relation.getTargetId());
        assertTrue(relation.getLabel().contains("has base"), relation.getLabel());

        assertTrue(removedEdges(drawn).isEmpty(), describe(drawn));
        assertEquals(shown.getNodes().size() + 3, drawn.getNodes().size());
        assertEquals(shown.getEdges().size() + 3, drawn.getEdges().size());
        for (CanvasNode was : shown.getNodes()) {
            CanvasNode now = node(drawn, was.getId());
            assertNotNull(now, was.getId());
            assertFalse(now.isProposed(), was.getId());
        }
        assertTrue(preview.broughtOn().isEmpty(), String.valueOf(preview.broughtOn()));
        assertFalse(preview.isEmpty());
        assertEquals("The assistant proposes 3 classes and 3 lines, dashed.", preview.sentence());
    }

    /** Drawn as boxes, the new relation is a box of its own, as every property on that board is. */
    @Test
    void asBoxesTheNewRelationIsABoxToo() {
        List<Proposal> open = open(pizza, HIERARCHY);
        Set<String> members = every(pizza);
        Projection shown = SchemaCanvasView.drawBoard(pizza, members, false, BOXES);

        ProposalPreview preview = ProposalPreview.of(pizza, members, open, false, BOXES);
        Projection drawn = preview.over(shown);

        assertTrue(ids(proposedNodes(drawn)).contains(open.get(3).getSubjectIri().toString()),
                describe(drawn));
        assertEquals(4, proposedNodes(drawn).size(), describe(drawn));
        assertEquals("The assistant proposes 3 classes, 1 relation and 3 lines, dashed.",
                preview.sentence());
    }

    @Test
    void aRemovedAxiomStrikesItsLine() {
        List<Proposal> open = open(pizza,
                block("action: remove-axiom\naxiom: Margherita SubClassOf NamedPizza"));
        Set<String> members = every(pizza);
        Projection shown = SchemaCanvasView.drawBoard(pizza, members, false, UML);

        ProposalPreview preview = ProposalPreview.of(pizza, members, open, false, UML);
        Projection drawn = preview.over(shown);

        List<CanvasEdge> struck = removedEdges(drawn);
        assertEquals(1, struck.size(), describe(drawn));
        assertEquals("sub|" + MiniPizza.iri("Margherita") + "|" + MiniPizza.iri("NamedPizza"),
                struck.get(0).getId());
        assertTrue(proposedNodes(drawn).isEmpty(), describe(drawn));
        assertTrue(proposedEdges(drawn).isEmpty(), describe(drawn));
        assertEquals(shown.getEdges().size(), drawn.getEdges().size(), "struck, not taken off");
        assertEquals("The assistant takes away 1 line, struck.", preview.sentence());
    }

    /**
     * A term that is both a class and an individual - a unit of measurement, as PMDco's units
     * are - is drawn as two boxes with one id, and each is compared with its own (1.159.0, Task
     * 2a). Defined as the set of its own individual, the class reads "≡ mole fraction" and the
     * individual "mole fraction": compared with each other, both boxes were drawn changed by an
     * answer that touches neither, the class's name on the individual's box.
     */
    @Test
    void aTermThatIsAClassAndAnIndividualIsComparedBoxForBox() throws Exception {
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLDataFactory factory = manager.getOWLDataFactory();
        OWLOntology units = manager.createOntology(IRI.create("http://example.org/units"));
        OWLClass quantity = factory.getOWLClass(IRI.create("http://example.org/units#Quantity"));
        OWLClass unit = factory.getOWLClass(IRI.create("http://example.org/units#MoleFraction"));
        OWLNamedIndividual same = factory.getOWLNamedIndividual(unit.getIRI());
        manager.addAxioms(units, new HashSet<OWLAxiom>(Arrays.asList(
                factory.getOWLDeclarationAxiom(quantity),
                factory.getOWLAnnotationAssertionAxiom(factory.getRDFSLabel(), quantity.getIRI(),
                        factory.getOWLLiteral("quantity")),
                factory.getOWLDeclarationAxiom(unit),
                factory.getOWLDeclarationAxiom(same),
                factory.getOWLAnnotationAssertionAxiom(factory.getRDFSLabel(), unit.getIRI(),
                        factory.getOWLLiteral("mole fraction")),
                factory.getOWLEquivalentClassesAxiom(unit, factory.getOWLObjectOneOf(same)))));
        List<Proposal> open = open(units,
                block("action: add-class\nsubject: amount\nparent: quantity"));
        Set<String> members = every(units);

        for (SchemaCanvasView.Drawing drawing : Arrays.asList(UML, BOXES)) {
            Projection shown = SchemaCanvasView.drawBoard(units, members, false, drawing);
            ProposalPreview preview = ProposalPreview.of(units, members, open, false, drawing);
            Projection drawn = preview.over(shown);

            assertEquals(Collections.singleton(open.get(0).getSubjectIri().toString()),
                    ids(proposedNodes(drawn)), describe(drawn));
            int boxes = 0;
            for (CanvasNode was : shown.getNodes()) {
                if (!was.getId().equals(unit.getIRI().toString())) {
                    continue;
                }
                boxes++;
                for (CanvasNode now : drawn.getNodes()) {
                    if (now.getId().equals(was.getId()) && now.getKind() == was.getKind()) {
                        assertFalse(now.isProposed(), was.getKind() + ": " + describe(drawn));
                        assertEquals(was.getLabel(), now.getLabel(), was.getKind().toString());
                    }
                }
            }
            assertEquals(2, boxes, "the class's box and the individual's: " + describe(shown));
            assertEquals("The assistant proposes 1 class and 1 line, dashed.", preview.sentence());
        }
    }

    /**
     * The guard the N10 ruling asks for: with nothing to change, before and after are the same,
     * and nothing is drawn over the board - in both looks, expressions shown.
     */
    @Test
    void anEmptyProposalMakesNoDifference() {
        Set<String> members = every(pizza);
        List<List<Proposal>> proposals = Arrays.asList(Collections.<Proposal>emptyList(),
                open(pizza, block("action: set\nsubject: vegetarian pizza\nproperty: definition\n"
                        + "value: A pizza whose toppings are all vegetarian.")));
        for (SchemaCanvasView.Drawing drawing : Arrays.asList(UML, BOXES)) {
            Projection shown = SchemaCanvasView.drawBoard(pizza, members, true, drawing);
            for (List<Proposal> open : proposals) {
                ProposalPreview preview = ProposalPreview.of(pizza, members, open, true, drawing);
                assertTrue(preview.isEmpty(), open.toString());
                assertEquals("", preview.sentence());
                assertTrue(preview.broughtOn().isEmpty());
                assertEquals(describe(shown), describe(preview.over(shown)), open.toString());
            }
        }
    }

    @Test
    void aClassNamedButOffTheBoardComesOnWhileShown() {
        Set<String> members = new HashSet<String>(Arrays.asList(MiniPizza.iri("Margherita").toString(),
                MiniPizza.iri("NamedPizza").toString(), MiniPizza.iri("Pizza").toString()));
        List<Proposal> open = open(pizza,
                block("action: add-axiom\naxiom: Margherita SubClassOf hasTopping some MeatTopping"));
        Projection shown = SchemaCanvasView.drawBoard(pizza, members, false, UML);
        String meat = MiniPizza.iri("MeatTopping").toString();
        assertEquals(null, node(shown, meat), "off the board");

        ProposalPreview preview = ProposalPreview.of(pizza, members, open, false, UML);
        Projection drawn = preview.over(shown);

        assertEquals(Collections.singleton(meat), preview.broughtOn());
        CanvasNode brought = node(drawn, meat);
        assertNotNull(brought, describe(drawn));
        assertFalse(brought.isProposed(), "a class the ontology has: brought on, not proposed");
        List<CanvasEdge> lines = proposedEdges(drawn);
        assertEquals(1, lines.size(), describe(drawn));
        assertEquals(MiniPizza.iri("Margherita").toString(), lines.get(0).getSourceId());
        assertEquals(meat, lines.get(0).getTargetId());
        assertEquals(shown.getNodes().size() + 1, drawn.getNodes().size(), describe(drawn));
        assertEquals("The assistant proposes 1 line, dashed.", preview.sentence());
    }

    /**
     * A class a change names comes on only as the end of a line the preview draws. With the
     * expressions off, hasTopping some (MeatTopping and CheeseTopping) draws no line: the two
     * classes stood on the board with nothing said of them, under a bar that said nothing (review).
     */
    @Test
    void aClassComesOnOnlyAtTheEndOfALineThePreviewDraws() {
        Set<String> members = new HashSet<String>(Arrays.asList(MiniPizza.iri("Margherita").toString(),
                MiniPizza.iri("NamedPizza").toString(), MiniPizza.iri("Pizza").toString()));
        List<Proposal> open = open(pizza, block("action: add-axiom\naxiom: Margherita SubClassOf"
                + " hasTopping some (MeatTopping and CheeseTopping)"));
        Projection shown = SchemaCanvasView.drawBoard(pizza, members, false, UML);

        ProposalPreview preview = ProposalPreview.of(pizza, members, open, false, UML);
        Projection drawn = preview.over(shown);

        assertTrue(preview.broughtOn().isEmpty(), describe(drawn));
        assertTrue(preview.isEmpty(), "nothing it can draw, so no bar: " + describe(drawn));
        assertEquals(describe(shown), describe(drawn));

        // With the expressions on, the filler's box has a line to each: both come on.
        ProposalPreview opened = ProposalPreview.of(pizza, members, open, true, UML);
        Projection drawnOpened = opened.over(SchemaCanvasView.drawBoard(pizza, members, true, UML));
        assertEquals(new HashSet<String>(Arrays.asList(MiniPizza.iri("MeatTopping").toString(),
                MiniPizza.iri("CheeseTopping").toString())), opened.broughtOn(),
                describe(drawnOpened));
    }

    @Test
    void umlLikeMarksTheClassWhoseRowsChange() {
        OWLOntology copy = MiniPizza.load();
        OWLDataFactory factory = copy.getOWLOntologyManager().getOWLDataFactory();
        copy.getOWLOntologyManager().addAxiom(copy,
                factory.getOWLDeclarationAxiom(factory.getOWLDataProperty(MiniPizza.iri("hasPrice"))));
        List<Proposal> open = open(copy,
                block("action: add-axiom\naxiom: Pizza SubClassOf hasPrice some xsd:decimal"));
        Set<String> members = every(copy);
        Projection shown = SchemaCanvasView.drawBoard(copy, members, false, UML);
        String pizzaId = MiniPizza.iri("Pizza").toString();
        assertTrue(node(shown, pizzaId).getRows().isEmpty(), "no rows before");

        ProposalPreview preview = ProposalPreview.of(copy, members, open, false, UML);
        Projection drawn = preview.over(shown);

        CanvasNode changed = node(drawn, pizzaId);
        assertTrue(changed.isProposed(), describe(drawn));
        assertFalse(changed.getRows().isEmpty(), describe(drawn));
        assertTrue(changed.getRows().get(0).startsWith("hasPrice"), changed.getRows().toString());
        assertEquals(Collections.singleton(pizzaId), ids(proposedNodes(drawn)),
                "only the class whose rows change");
        assertTrue(proposedEdges(drawn).isEmpty(), "a row, not a line: " + describe(drawn));
        assertEquals(shown.getNodes().size(), drawn.getNodes().size(), describe(drawn));
        assertEquals("The assistant proposes 1 changed class, dashed.", preview.sentence());
    }

    /**
     * The small ontology keeps the edit file apart from what it imports, as the board does. Made
     * one ontology, an imported data property with its domain on the class became a row of it, and
     * the import's label could win over the edit file's (review).
     */
    @Test
    void aChangedClassIsDrawnAsTheBoardWouldDrawItWithItsImportsApart() throws Exception {
        OWLOntology edit = MiniPizza.load();
        OWLOntologyManager manager = edit.getOWLOntologyManager();
        OWLDataFactory factory = manager.getOWLDataFactory();
        IRI libraryIri = IRI.create("http://example.org/library");
        OWLOntology library = manager.createOntology(libraryIri);
        OWLClass pizzaClass = factory.getOWLClass(MiniPizza.iri("Pizza"));
        OWLDataProperty weight = factory.getOWLDataProperty(IRI.create(libraryIri + "#hasWeight"));
        manager.addAxiom(library, factory.getOWLDeclarationAxiom(weight));
        manager.addAxiom(library, factory.getOWLDataPropertyDomainAxiom(weight, pizzaClass));
        manager.addAxiom(library, factory.getOWLAnnotationAssertionAxiom(factory.getRDFSLabel(),
                pizzaClass.getIRI(), factory.getOWLLiteral("pizza (library)", "en")));
        manager.applyChange(new AddImport(edit, factory.getOWLImportsDeclaration(libraryIri)));
        manager.addAxiom(edit, factory.getOWLAnnotationAssertionAxiom(factory.getRDFSLabel(),
                pizzaClass.getIRI(), factory.getOWLLiteral("pizza", "en")));
        manager.addAxiom(edit, factory.getOWLDeclarationAxiom(
                factory.getOWLDataProperty(MiniPizza.iri("hasPrice"))));
        assertTrue(edit.getImportsClosure().contains(library), "the import resolves");
        List<Proposal> open = open(edit,
                block("action: add-axiom\naxiom: Pizza SubClassOf hasPrice some xsd:decimal"));
        Set<String> members = every(edit);
        String pizzaId = pizzaClass.getIRI().toString();
        Projection shown = SchemaCanvasView.drawBoard(edit, members, false, UML);

        Projection drawn = ProposalPreview.of(edit, members, open, false, UML).over(shown);

        // What the board draws once the change is made.
        manager.addAxioms(edit, new HashSet<org.semanticweb.owlapi.model.OWLAxiom>(
                ProposalChanges.added(open.get(0), factory)));
        CanvasNode truth = node(SchemaCanvasView.drawBoard(edit, members, false, UML), pizzaId);
        CanvasNode changed = node(drawn, pizzaId);
        assertTrue(changed.isProposed(), describe(drawn));
        assertEquals(truth.getRows(), changed.getRows(), describe(drawn));
        assertEquals(truth.getLabel(), changed.getLabel(), describe(drawn));
    }
}

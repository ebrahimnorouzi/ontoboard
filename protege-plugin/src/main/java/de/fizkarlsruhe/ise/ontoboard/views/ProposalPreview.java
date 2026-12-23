package de.fizkarlsruhe.ise.ontoboard.views;

import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.Proposal;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.ProposalChanges;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.ProposalCheck;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.ProposedTerms;
import de.fizkarlsruhe.ise.ontoboard.layout.CanvasLayout;
import de.fizkarlsruhe.ise.ontoboard.model.CanvasEdge;
import de.fizkarlsruhe.ise.ontoboard.model.CanvasNode;
import de.fizkarlsruhe.ise.ontoboard.model.Curies;
import de.fizkarlsruhe.ise.ontoboard.model.NodeKind;
import de.fizkarlsruhe.ise.ontoboard.model.Projection;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.AddImport;
import org.semanticweb.owlapi.model.AxiomType;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLEntity;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyCreationException;
import org.semanticweb.owlapi.model.OWLOntologyManager;
import org.semanticweb.owlapi.model.parameters.Imports;

/**
 * What an answer's open changes would draw on the board, drawn over it before anything changes
 * (N10, 1.158.0): new classes and lines dashed, a class whose rows change marked, a line a change
 * takes away struck, and the classes the changes name that are not on the board brought on while
 * the preview shows.
 *
 * <p>The difference between two projections of one small ontology - the axioms about the board's
 * terms and the classes the changes name, the edit file's own importing the rest, as the board's
 * ontology does - before the changes and after them.
 * Not a copy of the whole ontology: a copy of PMDco's closure takes seconds. Not lines drawn by
 * hand per kind of axiom either, which would repeat the board's own rules - boxes or UML-like,
 * expressions, properties beside their classes. The projection names a line by what it draws, so
 * one line has one id in both projections and on the board as it is drawn now.
 *
 * <p>Only the changes to the logic and the new terms are drawn: an annotation changes no box and no
 * line. A box a change takes away - an anonymous expression's - stays as it is, its lines struck.
 *
 * <p>Which change draws a box or a line is told only when asked (N11, 1.158.0), by drawing that
 * change alone over the same board: a box's menu decides the change behind it, and the boxes of a
 * change accepted stay where the preview drew them.
 */
public final class ProposalPreview {

    /** The small ontology's imports: what the board's ontology imports, of what it reads. */
    private static final IRI IMPORTS = IRI.create("urn:ontoboard:preview:imports");

    private static final ProposalPreview NONE = new ProposalPreview(
            Collections.<CanvasNode>emptyList(), Collections.<String, CanvasNode[]>emptyMap(),
            Collections.<CanvasEdge>emptyList(), Collections.<String>emptySet(),
            Collections.<CanvasEdge>emptyList(), Collections.<String>emptySet(),
            Collections.<String, String>emptyMap(), null);

    /** The boxes it adds - new ones, and the ones brought on - in the order they are placed. */
    private final List<CanvasNode> added;
    /**
     * By {@link #box}: a box on the board whose rows or name change, as it was and as it would
     * be.
     */
    private final Map<String, CanvasNode[]> changed;
    private final List<CanvasEdge> proposedEdges;
    private final Set<String> removedEdges;
    /** The lines of the boxes brought on, as the ontology has them now. */
    private final List<CanvasEdge> broughtEdges;
    private final Set<String> broughtOn;
    private final Map<String, String> anchors;
    /** What it was drawn from, to tell which change draws what (N11); null for none. */
    private final Sources sources;
    /** By card id: what each change draws on its own, worked out when first asked (N11). */
    private final Map<Integer, Own> drawnBy = new HashMap<Integer, Own>();

    private ProposalPreview(List<CanvasNode> added, Map<String, CanvasNode[]> changed,
            List<CanvasEdge> proposedEdges, Set<String> removedEdges,
            List<CanvasEdge> broughtEdges, Set<String> broughtOn, Map<String, String> anchors,
            Sources sources) {
        this.added = added;
        this.changed = changed;
        this.proposedEdges = proposedEdges;
        this.removedEdges = removedEdges;
        this.broughtEdges = broughtEdges;
        this.broughtOn = broughtOn;
        this.anchors = anchors;
        this.sources = sources;
    }

    /**
     * The preview of these open changes over a board of these members, drawn as the board is.
     *
     * @param ontology the ontology the board draws, imports included
     * @param members the terms the board draws: its members, through its layer switches
     * @param open the answer's open changes; those that change no box or line are passed over
     */
    public static ProposalPreview of(OWLOntology ontology, Set<String> members, List<Proposal> open,
            boolean showExpressions, SchemaCanvasView.Drawing drawing) {
        if (ontology == null || members == null || open == null) {
            return NONE;
        }
        OWLDataFactory factory = ontology.getOWLOntologyManager().getOWLDataFactory();
        Set<OWLAxiom> removed = new LinkedHashSet<OWLAxiom>();
        Set<OWLAxiom> addedAxioms = new LinkedHashSet<OWLAxiom>();
        Set<String> newTerms = new LinkedHashSet<String>();
        Map<String, String> parents = new HashMap<String, String>();
        List<Proposal> drawn = new ArrayList<Proposal>();
        for (Proposal proposal : open) {
            Proposal.Action action = proposal.getAction();
            if (proposal.getStatus() != Proposal.Status.OFFERED || action == null
                    || !(action.isLogic() || action.isNewTerm())) {
                continue;
            }
            drawn.add(proposal);
            OWLAxiom gone = ProposalCheck.removed(proposal);
            if (gone != null) {
                removed.add(gone);
            }
            addedAxioms.addAll(ProposalChanges.added(proposal, factory));
            if (action.isNewTerm() && proposal.getSubjectIri() != null) {
                // A new relation is a box only where the board draws properties as boxes, and
                // only with its layer on - as the board's own members are.
                if (action == Proposal.Action.ADD_CLASS || drawing.objectLayer) {
                    newTerms.add(proposal.getSubjectIri().toString());
                }
                if (proposal.getParentIri() != null) {
                    parents.put(proposal.getSubjectIri().toString(),
                            proposal.getParentIri().toString());
                }
            }
        }

        // The classes the changes name that are not on the board come on while it shows.
        Set<String> named = new LinkedHashSet<String>();
        for (Set<OWLAxiom> axioms : java.util.Arrays.asList(removed, addedAxioms)) {
            for (OWLAxiom axiom : axioms) {
                for (OWLClass cls : axiom.getClassesInSignature()) {
                    String iri = cls.getIRI().toString();
                    if (!cls.isBuiltIn() && !members.contains(iri) && !newTerms.contains(iri)
                            && ontology.containsClassInSignature(cls.getIRI(), Imports.INCLUDED)) {
                        named.add(iri);
                    }
                }
            }
        }
        Set<String> board = new LinkedHashSet<String>(members);
        board.addAll(named);

        // The edit file's own axioms apart from what it imports, as the board reads them: which
        // data properties are a class's rows, and whose label wins, depend on which is which. Made
        // one ontology, an imported domain gave a changed class a row the board does not draw.
        Set<OWLAxiom> own = new HashSet<OWLAxiom>();
        Set<OWLAxiom> imported = new HashSet<OWLAxiom>();
        for (OWLAxiom axiom : about(ontology, board, addedAxioms)) {
            (ontology.containsAxiom(axiom) ? own : imported).add(axiom);
        }
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLOntology small;
        try {
            small = manager.createOntology(own);
            if (!imported.isEmpty()) {
                manager.createOntology(imported, IMPORTS);
                manager.applyChange(new AddImport(small,
                        manager.getOWLDataFactory().getOWLImportsDeclaration(IMPORTS)));
            }
        } catch (OWLOntologyCreationException cannot) {
            return NONE;
        }
        Projection before = SchemaCanvasView.drawBoard(small, board, showExpressions, drawing);
        Sources sources = new Sources(manager, small, board, drawn, newTerms, showExpressions,
                drawing, before, factory);
        Set<String> boardAfter = new LinkedHashSet<String>(board);
        boardAfter.addAll(newTerms);
        Projection after = sources.with(removed, addedAxioms, boardAfter);

        Map<String, CanvasNode> was = new HashMap<String, CanvasNode>();
        for (CanvasNode node : before.getNodes()) {
            was.put(box(node), node);
        }
        List<CanvasNode> added = new ArrayList<CanvasNode>();
        Map<String, CanvasNode[]> changed = new LinkedHashMap<String, CanvasNode[]>();
        Set<String> drawnAfter = new HashSet<String>();
        for (CanvasNode node : after.getNodes()) {
            drawnAfter.add(node.getId());
            CanvasNode then = was.get(box(node));
            if (then == null) {
                added.add(node.asProposed());
            } else if (!then.getRows().equals(node.getRows())
                    || !then.getLabel().equals(node.getLabel())) {
                changed.put(box(node), new CanvasNode[] {then, node});
            }
        }
        Set<String> edgesBefore = new HashSet<String>();
        for (CanvasEdge edge : before.getEdges()) {
            edgesBefore.add(edge.getId());
        }
        Set<String> edgesAfter = new HashSet<String>();
        List<CanvasEdge> proposedEdges = new ArrayList<CanvasEdge>();
        // The boxes the lines the preview draws - added, or struck - end at.
        Set<String> ends = new HashSet<String>();
        for (CanvasEdge edge : after.getEdges()) {
            edgesAfter.add(edge.getId());
            if (!edgesBefore.contains(edge.getId())) {
                proposedEdges.add(edge.asProposed());
                ends.add(edge.getSourceId());
                ends.add(edge.getTargetId());
            }
        }
        Set<String> removedEdges = new LinkedHashSet<String>();
        for (CanvasEdge edge : before.getEdges()) {
            if (!edgesAfter.contains(edge.getId())) {
                removedEdges.add(edge.getId());
                ends.add(edge.getSourceId());
                ends.add(edge.getTargetId());
            }
        }
        // A class a change names comes on only as the end of one of those lines. With the
        // expressions off, a filler such as (A and B) draws no line, and A and B stood on the
        // board with nothing said of them (review).
        named.retainAll(ends);
        List<CanvasEdge> broughtEdges = new ArrayList<CanvasEdge>();
        for (CanvasEdge edge : before.getEdges()) {
            if (named.contains(edge.getSourceId()) || named.contains(edge.getTargetId())) {
                broughtEdges.add(edge);
            }
        }

        // A class brought on is drawn as the ontology has it, which the small one does not know
        // all of: where it is defined, and its prefixed name.
        for (CanvasNode node : before.getNodes()) {
            if (named.contains(node.getId())) {
                IRI iri = IRI.create(node.getId());
                CanvasNode brought = node.withCurie(Curies.curieFor(ontology, iri));
                added.add(ontology.containsClassInSignature(iri, Imports.EXCLUDED) ? brought
                        : brought.asImported());
            }
        }

        Map<String, String> anchors = anchorsOf(added, parents, drawnAfter, proposedEdges,
                broughtEdges);
        return new ProposalPreview(anchoredFirst(added, anchors), changed, proposedEdges,
                removedEdges, broughtEdges, named, anchors, sources);
    }

    /**
     * The axioms the board's terms' projection reads: every axiom about them, imports included,
     * and of every term those axioms and the changes mention, its declaration, its annotations -
     * labels and notes - and, for a property, what is said of it alone: the datatype of a class's
     * row is its property's range.
     */
    private static Set<OWLAxiom> about(OWLOntology ontology, Set<String> terms,
            Set<OWLAxiom> coming) {
        Set<OWLAxiom> axioms = new HashSet<OWLAxiom>();
        Set<OWLEntity> mentioned = new HashSet<OWLEntity>();
        for (String term : terms) {
            for (OWLEntity entity : ontology.getEntitiesInSignature(IRI.create(term),
                    Imports.INCLUDED)) {
                mentioned.add(entity);
                axioms.addAll(ontology.getReferencingAxioms(entity, Imports.INCLUDED));
            }
        }
        for (OWLAxiom axiom : axioms) {
            mentioned.addAll(axiom.getSignature());
        }
        for (OWLAxiom axiom : coming) {
            mentioned.addAll(axiom.getSignature());
        }
        Set<OWLAxiom> withTheirs = new HashSet<OWLAxiom>(axioms);
        for (OWLEntity entity : mentioned) {
            if (entity.isBuiltIn()) {
                continue;
            }
            for (OWLOntology part : ontology.getImportsClosure()) {
                withTheirs.addAll(part.getDeclarationAxioms(entity));
                withTheirs.addAll(part.getAnnotationAssertionAxioms(entity.getIRI()));
                if (entity.isOWLObjectProperty()) {
                    withTheirs.addAll(part.getAxioms(entity.asOWLObjectProperty(),
                            Imports.EXCLUDED));
                } else if (entity.isOWLDataProperty()) {
                    withTheirs.addAll(part.getAxioms(entity.asOWLDataProperty(),
                            Imports.EXCLUDED));
                }
            }
        }
        return withTheirs;
    }

    /**
     * Where each added box goes: a new class under its parent; any other under the box at the other
     * end of its first proposed line, or of its first line on the board.
     */
    private static Map<String, String> anchorsOf(List<CanvasNode> added,
            Map<String, String> parents, Set<String> drawn, List<CanvasEdge> proposedEdges,
            List<CanvasEdge> broughtEdges) {
        Map<String, String> anchors = new LinkedHashMap<String, String>();
        for (CanvasNode node : added) {
            String id = node.getId();
            String parent = parents.get(id);
            if (parent != null && drawn.contains(parent)) {
                anchors.put(id, parent);
                continue;
            }
            String other = otherEnd(id, proposedEdges);
            if (other == null) {
                other = otherEnd(id, broughtEdges);
            }
            if (other != null) {
                anchors.put(id, other);
            }
        }
        return anchors;
    }

    private static String otherEnd(String id, List<CanvasEdge> edges) {
        for (CanvasEdge edge : edges) {
            if (edge.getSourceId().equals(id) && !edge.getTargetId().equals(id)) {
                return edge.getTargetId();
            }
            if (edge.getTargetId().equals(id) && !edge.getSourceId().equals(id)) {
                return edge.getSourceId();
            }
        }
        return null;
    }

    /** The boxes in an order where each comes after the added box it is placed by. */
    private static List<CanvasNode> anchoredFirst(List<CanvasNode> nodes,
            Map<String, String> anchors) {
        Set<String> waiting = new HashSet<String>();
        for (CanvasNode node : nodes) {
            waiting.add(node.getId());
        }
        List<CanvasNode> ordered = new ArrayList<CanvasNode>();
        boolean moved = true;
        while (moved && !waiting.isEmpty()) {
            moved = false;
            for (CanvasNode node : nodes) {
                String anchor = anchors.get(node.getId());
                if (waiting.contains(node.getId())
                        && (anchor == null || !waiting.contains(anchor))) {
                    ordered.add(node);
                    waiting.remove(node.getId());
                    moved = true;
                }
            }
        }
        // A cycle of new classes, each the other's parent: in the order they came.
        for (CanvasNode node : nodes) {
            if (waiting.contains(node.getId())) {
                ordered.add(node);
            }
        }
        return ordered;
    }

    /**
     * The board as it is drawn now, with the preview over it: its boxes and lines as they are, the
     * lines the changes take away struck, the boxes whose rows or name change as they would be, and
     * after them the boxes and lines the changes add.
     */
    public Projection over(Projection shown) {
        if (isEmpty()) {
            return shown;
        }
        List<CanvasNode> nodes = new ArrayList<CanvasNode>();
        Set<String> present = new HashSet<String>();
        for (CanvasNode node : shown.getNodes()) {
            CanvasNode[] change = changed.get(box(node));
            nodes.add(change == null ? node : changedFrom(node, change[0], change[1]));
            present.add(node.getId());
        }
        for (CanvasNode node : added) {
            if (present.add(node.getId())) {
                CanvasNode[] change = changed.get(box(node));
                nodes.add(change == null ? node : changedFrom(node, change[0], change[1]));
            }
        }
        List<CanvasEdge> edges = new ArrayList<CanvasEdge>();
        Set<String> drawn = new HashSet<String>();
        for (CanvasEdge edge : shown.getEdges()) {
            edges.add(removedEdges.contains(edge.getId()) ? edge.asRemoved() : edge);
            drawn.add(edge.getId());
        }
        for (List<CanvasEdge> more : java.util.Arrays.asList(broughtEdges, proposedEdges)) {
            for (CanvasEdge edge : more) {
                if (present.contains(edge.getSourceId()) && present.contains(edge.getTargetId())
                        && drawn.add(edge.getId())) {
                    edges.add(removedEdges.contains(edge.getId()) ? edge.asRemoved() : edge);
                }
            }
        }
        return new Projection(nodes, edges);
    }

    /**
     * A box as the preview tells it from the others: its kind and its id. A term that is a class
     * and an individual - a unit of measurement in PMDco - is two boxes with one id, each
     * compared with its own (1.159.0, Task 2a): compared by id, the class's "≡ mole fraction"
     * met the individual's "mole fraction", and both were drawn changed by an answer that
     * touched neither.
     */
    private static String box(CanvasNode node) {
        return node.getKind() + " " + node.getId();
    }

    /**
     * The box as drawn now, with the rows and name the change gives it, marked: what the board
     * added to its name - a folded class's count - kept.
     */
    private static CanvasNode changedFrom(CanvasNode shown, CanvasNode then, CanvasNode now) {
        String label = shown.getLabel().startsWith(then.getLabel())
                ? now.getLabel() + shown.getLabel().substring(then.getLabel().length())
                : now.getLabel();
        return shown.withLabel(label).withRows(now.getRows()).asProposed();
    }

    /** The existing classes the changes name that the board does not show, while it shows. */
    public Set<String> broughtOn() {
        return Collections.unmodifiableSet(broughtOn);
    }

    /**
     * By added box: the box it is placed under when it first comes on - a new class's parent, or
     * what it is related to. In the order {@link #over} adds them.
     */
    public Map<String, String> anchors() {
        return Collections.unmodifiableMap(anchors);
    }

    /**
     * The boxes to look for it at (Task 19): those it adds; when it adds none, those it changes and
     * those its lines, added or struck, start at. Not the lines themselves: the rectangle around a
     * long one is most of the board, in sight where nothing of the line is.
     */
    public List<String> whereToLook() {
        Set<String> boxes = new LinkedHashSet<String>();
        for (CanvasNode node : added) {
            boxes.add(node.getId());
        }
        if (boxes.isEmpty()) {
            for (CanvasNode[] change : changed.values()) {
                boxes.add(change[1].getId());
            }
            for (CanvasEdge edge : proposedEdges) {
                boxes.add(edge.getSourceId());
            }
            if (!removedEdges.isEmpty()) {
                for (CanvasEdge edge : sources.before.getEdges()) {
                    if (removedEdges.contains(edge.getId())) {
                        boxes.add(edge.getSourceId());
                    }
                }
            }
        }
        return new ArrayList<String>(boxes);
    }

    /** Whether it draws nothing over the board. */
    public boolean isEmpty() {
        return added.isEmpty() && changed.isEmpty() && proposedEdges.isEmpty()
                && removedEdges.isEmpty();
    }

    /**
     * What the bar on the board says: "The assistant proposes 3 classes and 4 lines, dashed.",
     * with the lines it takes away; empty when it draws nothing. The classes brought on are not
     * counted: they are the ontology's, shown as they are.
     */
    public String sentence() {
        int classes = 0;
        int relations = 0;
        int boxes = 0;
        for (CanvasNode node : added) {
            if (!node.isProposed()) {
                continue;
            }
            if (node.getKind() == NodeKind.CLASS) {
                classes++;
            } else if (node.getKind() == NodeKind.OBJECT_PROPERTY) {
                relations++;
            } else {
                boxes++;
            }
        }
        List<String> parts = new ArrayList<String>();
        counted(parts, classes, "class", "classes");
        counted(parts, relations, "relation", "relations");
        counted(parts, boxes, "box", "boxes");
        counted(parts, proposedEdges.size(), "line", "lines");
        counted(parts, changed.size(), "changed class", "changed classes");
        String struck = removedEdges.size() + (removedEdges.size() == 1 ? " line" : " lines");
        if (parts.isEmpty()) {
            return removedEdges.isEmpty() ? "" : "The assistant takes away " + struck + ", struck.";
        }
        return "The assistant proposes " + joined(parts) + ", dashed"
                + (removedEdges.isEmpty() ? "" : ", and takes away " + struck + ", struck") + ".";
    }

    private static void counted(List<String> parts, int count, String one, String many) {
        if (count > 0) {
            parts.add(count + " " + (count == 1 ? one : many));
        }
    }

    private static String joined(List<String> parts) {
        if (parts.size() == 1) {
            return parts.get(0);
        }
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < parts.size() - 1; i++) {
            text.append(i == 0 ? "" : ", ").append(parts.get(i));
        }
        return text.append(" and ").append(parts.get(parts.size() - 1)).toString();
    }

    /**
     * The open changes behind this box or line of the preview (N11, 1.158.0), each drawn on its
     * own: a new term's box is its change's, and that of each change drawing rows in it; a line a
     * change draws or strikes, a box whose rows it changes, and an expression's box it adds are
     * that change's. Empty for what is the board's own, and for a class brought on, which is the
     * ontology's as it is.
     */
    public List<Proposal> cardsAt(String id) {
        if (sources == null || id == null) {
            return Collections.emptyList();
        }
        for (Proposal card : sources.drawn) {
            if (id.equals(sources.newTerm(card))) {
                return onNewTerm(card, id);
            }
        }
        Set<String> ends = endsOf(id);
        if (ends.isEmpty()) {
            return Collections.emptyList();
        }
        List<Proposal> cards = new ArrayList<Proposal>();
        for (Proposal card : sources.drawn) {
            if (sources.mayDraw(card, ends) && own(card).ids.contains(id)) {
                cards.add(card);
            }
        }
        return cards;
    }

    /**
     * A new term's box: its own change first, then each change of the answer using it that draws
     * rows in it the term's own change does not - a value's type, on a UML-like board - and so
     * draws no line to be offered on (review).
     */
    private List<Proposal> onNewTerm(Proposal newTerm, String id) {
        List<Proposal> cards = new ArrayList<Proposal>();
        cards.add(newTerm);
        List<String> rows = own(newTerm).rows.get(id);
        for (Proposal card : sources.drawn) {
            if (card != newTerm && ProposedTerms.usedBy(card).contains(newTerm.getSubjectIri())
                    && !java.util.Objects.equals(rows, own(card).rows.get(id))) {
                cards.add(card);
            }
        }
        return cards;
    }

    /**
     * Where the boxes of these changes stay once they are applied (N11, 1.158.0): by the id each is
     * drawn with now, the term it stays on the board as - a new term the IRI it was made with, a
     * class brought on at an end of one of their lines itself. Nothing for a change not drawn.
     *
     * @param applied the cards as applied, a new term's under its provisional IRI
     * @param minted by provisional IRI, the IRI each new term was made with
     */
    public Map<String, String> keptFor(List<Proposal> applied, Map<IRI, IRI> minted) {
        Map<String, String> places = new LinkedHashMap<String, String>();
        if (sources == null) {
            return places;
        }
        for (Proposal accepted : applied) {
            Proposal card = sources.card(accepted.getId());
            if (card == null) {
                continue;
            }
            String term = sources.newTerm(card);
            IRI made = term == null ? null : minted.get(IRI.create(term));
            if (made != null) {
                places.put(term, made.toString());
            }
            if (sources.mayDraw(card, broughtOn)) {
                // The ends of the lines it adds: a struck line is gone once it is accepted, and
                // nothing on the board joins the class brought on for it any more (review).
                for (String end : own(card).addedEnds) {
                    if (broughtOn.contains(end)) {
                        places.put(end, end);
                    }
                }
            }
        }
        return places;
    }

    /** The boxes a line of the preview's own joins, or its box itself; none for the board's own. */
    private Set<String> endsOf(String id) {
        for (CanvasNode[] change : changed.values()) {
            if (change[1].getId().equals(id)) {
                return Collections.singleton(id);
            }
        }
        for (CanvasNode node : added) {
            if (node.isProposed() && node.getId().equals(id)) {
                return Collections.singleton(id);
            }
        }
        List<CanvasEdge> lines = new ArrayList<CanvasEdge>(proposedEdges);
        if (removedEdges.contains(id)) {
            lines.addAll(sources.before.getEdges());
        }
        for (CanvasEdge edge : lines) {
            if (edge.getId().equals(id)) {
                return new HashSet<String>(java.util.Arrays.asList(edge.getSourceId(),
                        edge.getTargetId()));
            }
        }
        return Collections.emptySet();
    }

    private Own own(Proposal card) {
        Own found = drawnBy.get(card.getId());
        if (found == null) {
            found = sources.own(card);
            drawnBy.put(card.getId(), found);
        }
        return found;
    }

    /** What one change draws on its own (N11): its boxes and lines. */
    private static final class Own {
        final Set<String> ids = new HashSet<String>();
        /** The boxes the lines it adds join, not those a line it strikes joined (review). */
        final Set<String> addedEnds = new HashSet<String>();
        /** By the box of a new term of the answer, the rows it is drawn with (review). */
        final Map<String, List<String>> rows = new HashMap<String, List<String>>();
    }

    /**
     * What a preview was drawn from (N11, 1.158.0): the small ontology as it is before the
     * changes, the board drawn from it, and the changes drawn - so which of them draws a box or a
     * line is told when a menu or an Accept asks, by drawing each on its own over the same board.
     */
    private static final class Sources {
        final OWLOntologyManager manager;
        final OWLOntology small;
        final Set<String> board;
        final List<Proposal> drawn;
        final Set<String> newTerms;
        final boolean showExpressions;
        final SchemaCanvasView.Drawing drawing;
        final Projection before;
        final OWLDataFactory factory;

        Sources(OWLOntologyManager manager, OWLOntology small, Set<String> board,
                List<Proposal> drawn, Set<String> newTerms, boolean showExpressions,
                SchemaCanvasView.Drawing drawing, Projection before, OWLDataFactory factory) {
            this.manager = manager;
            this.small = small;
            this.board = board;
            this.drawn = drawn;
            this.newTerms = newTerms;
            this.showExpressions = showExpressions;
            this.drawing = drawing;
            this.before = before;
            this.factory = factory;
        }

        /**
         * The board drawn from the small ontology with these axioms taken away and these added;
         * the small ontology as it was again afterwards.
         */
        Projection with(Set<OWLAxiom> removed, Set<OWLAxiom> added, Set<String> on) {
            Set<OWLAxiom> taken = new HashSet<OWLAxiom>();
            for (OWLAxiom axiom : removed) {
                taken.addAll(small.getAxiomsIgnoreAnnotations(axiom, Imports.EXCLUDED));
            }
            Set<OWLAxiom> put = new HashSet<OWLAxiom>();
            for (OWLAxiom axiom : added) {
                if (!small.containsAxiom(axiom)) {
                    put.add(axiom);
                }
            }
            manager.removeAxioms(small, taken);
            manager.addAxioms(small, put);
            try {
                return SchemaCanvasView.drawBoard(small, on, showExpressions, drawing);
            } finally {
                manager.removeAxioms(small, put);
                manager.addAxioms(small, taken);
            }
        }

        /** The change of this id among those drawn, or null. */
        Proposal card(int id) {
            for (Proposal card : drawn) {
                if (card.getId() == id) {
                    return card;
                }
            }
            return null;
        }

        /** A change's new term, when the preview draws it as a box; else null. */
        String newTerm(Proposal card) {
            if (!card.getAction().isNewTerm() || card.getSubjectIri() == null) {
                return null;
            }
            String id = card.getSubjectIri().toString();
            return newTerms.contains(id) ? id : null;
        }

        /**
         * Whether the change could draw what joins these boxes: it names one of them, or it is a
         * change to the logic and one is an expression's or a value's box.
         */
        boolean mayDraw(Proposal card, Set<String> ends) {
            Set<String> named = new HashSet<String>();
            List<OWLAxiom> axioms = new ArrayList<OWLAxiom>(ProposalChanges.added(card, factory));
            axioms.addAll(ProposalChanges.removed(card));
            for (OWLAxiom axiom : axioms) {
                for (OWLEntity entity : axiom.getSignature()) {
                    named.add(entity.getIRI().toString());
                }
            }
            for (String end : ends) {
                if (named.contains(end)
                        || (CanvasLayout.isDerived(end) && card.getAction().isLogic())) {
                    return true;
                }
            }
            return false;
        }

        /**
         * What the change draws by itself over the board: the board drawn with only its axioms,
         * the new terms of the answer it uses named as their own changes name them - their boxes
         * and lines are those changes'.
         */
        Own own(Proposal card) {
            Set<OWLAxiom> removed = new LinkedHashSet<OWLAxiom>();
            OWLAxiom gone = ProposalCheck.removed(card);
            if (gone != null) {
                removed.add(gone);
            }
            Set<OWLAxiom> added = new LinkedHashSet<OWLAxiom>(ProposalChanges.added(card, factory));
            Set<String> on = new LinkedHashSet<String>(board);
            String term = newTerm(card);
            if (term != null) {
                on.add(term);
            }
            Set<IRI> uses = ProposedTerms.usedBy(card);
            for (Proposal other : drawn) {
                if (other.getAction().isNewTerm() && uses.contains(other.getSubjectIri())) {
                    for (OWLAxiom axiom : ProposalChanges.added(other, factory)) {
                        // Named and declared, not under its parent: that line is its own.
                        if (axiom.isOfType(AxiomType.DECLARATION,
                                AxiomType.ANNOTATION_ASSERTION)) {
                            added.add(axiom);
                        }
                    }
                    String used = newTerm(other);
                    if (used != null) {
                        on.add(used);
                    }
                }
            }
            Projection alone = with(removed, added, on);
            Own found = new Own();
            Map<String, CanvasNode> was = new HashMap<String, CanvasNode>();
            for (CanvasNode node : before.getNodes()) {
                was.put(box(node), node);
            }
            for (CanvasNode node : alone.getNodes()) {
                CanvasNode then = was.get(box(node));
                if (then == null) {
                    if (node.getId().equals(term)
                            || !node.getId().startsWith(ProposedTerms.PREFIX)) {
                        found.ids.add(node.getId());
                    }
                    if (node.getId().startsWith(ProposedTerms.PREFIX)) {
                        found.rows.put(node.getId(), node.getRows());
                    }
                } else if (!then.getRows().equals(node.getRows())
                        || !then.getLabel().equals(node.getLabel())) {
                    found.ids.add(node.getId());
                }
            }
            Set<String> edgesBefore = new HashSet<String>();
            for (CanvasEdge edge : before.getEdges()) {
                edgesBefore.add(edge.getId());
            }
            Set<String> edgesAlone = new HashSet<String>();
            List<CanvasEdge> lines = new ArrayList<CanvasEdge>();
            for (CanvasEdge edge : alone.getEdges()) {
                edgesAlone.add(edge.getId());
                if (!edgesBefore.contains(edge.getId())) {
                    lines.add(edge);
                    found.addedEnds.add(edge.getSourceId());
                    found.addedEnds.add(edge.getTargetId());
                }
            }
            for (CanvasEdge edge : before.getEdges()) {
                if (!edgesAlone.contains(edge.getId())) {
                    lines.add(edge);
                }
            }
            for (CanvasEdge line : lines) {
                found.ids.add(line.getId());
            }
            return found;
        }
    }
}

package de.fizkarlsruhe.ise.ontoboard.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/** A node as the canvas sees it. Identity is the id alone. */
public final class CanvasNode {

    private final String id;
    private final NodeKind kind;
    private final String label;
    private final List<String> notes;
    private final boolean unsatisfiable;
    private final boolean imported;

    /**
     * The prefixed identifier, such as {@code obo:BFO_0000023}, or null.
     *
     * <p>Separate from {@link #label} rather than folded into it, because the two are read by
     * different things. The label is what Find matches and ranks on - an exact name beating a
     * longer one that contains it - and prepending an identifier to it would break that ranking
     * for every term. The canvas joins them only when it draws.
     */
    private final String curie;

    /**
     * Superclasses, equivalents and disjoints, for the hover.
     *
     * <p>Not final, and assigned only by {@link #withSummary}. Every other field is part of the
     * node's identity or its drawing; this one is reference material attached afterwards, and
     * threading it through six constructors to make it final would cost more than it is worth.
     */
    private TermSummary summary;

    /**
     * What a class's box holds below its name when the board is drawn UML-like (1.155.0): its data
     * properties, {@code name : datatype [n..m]}, and its keys. Attached afterwards, like the
     * summary, by {@link #withRows}; never null.
     */
    private List<String> rows = Collections.emptyList();

    /**
     * Drawn as the assistant's proposal, not as the ontology says (N10, 1.158.0): a new class, or a
     * class whose rows the proposal changes. Attached afterwards, like the rows.
     */
    private boolean proposed;

    public CanvasNode(String id, NodeKind kind, String label) {
        this(id, kind, label, null, false);
    }

    public CanvasNode(String id, NodeKind kind, String label, List<String> notes) {
        this(id, kind, label, notes, false);
    }

    public CanvasNode(String id, NodeKind kind, String label, List<String> notes,
            boolean unsatisfiable) {
        this(id, kind, label, notes, unsatisfiable, false);
    }

    private CanvasNode(String id, NodeKind kind, String label, List<String> notes,
            boolean unsatisfiable, boolean imported) {
        this(id, kind, label, notes, unsatisfiable, imported, null);
    }

    private CanvasNode(String id, NodeKind kind, String label, List<String> notes,
            boolean unsatisfiable, boolean imported, String curie) {
        this.id = Objects.requireNonNull(id, "id");
        this.kind = Objects.requireNonNull(kind, "kind");
        this.label = Objects.requireNonNull(label, "label");
        this.notes = withoutBlanks(notes);
        this.unsatisfiable = unsatisfiable;
        this.imported = imported;
        this.curie = curie;
    }

    /** The prefixed identifier, or null when no prefix matched the term's IRI. */
    public String getCurie() {
        return curie;
    }

    /**
     * What the ontology says about this term, for the hover. Never null.
     *
     * <p>Carried on the node for the same reason the notes are: the tooltip is built once per
     * render from the projection, and the projection is the only place with an ontology to ask.
     */
    public TermSummary getSummary() {
        return summary == null ? TermSummary.empty() : summary;
    }

    /** The same node, knowing what the ontology says about it. */
    public CanvasNode withSummary(TermSummary about) {
        CanvasNode copy = carrying(new CanvasNode(id, kind, label, notes, unsatisfiable, imported,
                curie));
        copy.summary = about;
        return copy;
    }

    /** The same node, carrying a prefixed identifier to show beside its label. */
    public CanvasNode withCurie(String prefixed) {
        return carrying(new CanvasNode(id, kind, label, notes, unsatisfiable, imported, prefixed));
    }

    /** The rows its box holds below its name - see {@link #rows}. Never null. */
    public List<String> getRows() {
        return rows;
    }

    /** The same node, its box holding these rows below its name. */
    public CanvasNode withRows(List<String> lines) {
        CanvasNode copy = carrying(new CanvasNode(id, kind, label, notes, unsatisfiable, imported,
                curie));
        copy.rows = lines == null || lines.isEmpty() ? Collections.<String>emptyList()
                : Collections.unmodifiableList(new ArrayList<String>(lines));
        return copy;
    }

    /** Blank notes dropped, so {@link #hasNote} cannot be true with nothing to show. */
    private static List<String> withoutBlanks(List<String> candidates) {
        if (candidates == null || candidates.isEmpty()) {
            return Collections.emptyList();
        }
        List<String> kept = new ArrayList<String>(candidates.size());
        for (String candidate : candidates) {
            if (candidate != null && !candidate.trim().isEmpty()) {
                kept.add(candidate);
            }
        }
        return Collections.unmodifiableList(kept);
    }

    /** The same node, marked as one the reasoner found unsatisfiable. */
    /** The same node with another label - a folded class's count of what it holds. */
    public CanvasNode withLabel(String text) {
        return carrying(new CanvasNode(id, kind, text, notes, unsatisfiable, imported, curie));
    }

    public CanvasNode asUnsatisfiable() {
        return carrying(new CanvasNode(id, kind, label, notes, true, imported, curie));
    }

    /**
     * The same node, marked as defined in an imported ontology rather than in the edit file.
     *
     * <p>This dropped the identifier from 1.72.0 until 1.79.0, by calling the constructor that
     * has no {@code curie} parameter. The effect was invisible in the obvious test and total in
     * practice: a node shows its identifier only if it has one, every imported term goes through
     * here, and on a real ODK project most of the board is imported - so the feature that put
     * {@code obo:BFO_0000023} above "role" worked for local terms and silently not for the rest.
     *
     * <p>Every copying method goes through {@link #carrying} now, so a field added later is
     * carried by all of them or by none, rather than by whichever the author remembered.
     */
    public CanvasNode asImported() {
        return carrying(new CanvasNode(id, kind, label, notes, unsatisfiable, true, curie));
    }

    /** Copies across the fields that are attached after construction. */
    private CanvasNode carrying(CanvasNode copy) {
        copy.summary = summary;
        copy.rows = rows;
        copy.proposed = proposed;
        return copy;
    }

    /** The same node, drawn as the assistant's proposal (N10). */
    public CanvasNode asProposed() {
        CanvasNode copy = carrying(new CanvasNode(id, kind, label, notes, unsatisfiable, imported,
                curie));
        copy.proposed = true;
        return copy;
    }

    /** Whether it is drawn as the assistant's proposal: not part of {@link #equals}. */
    public boolean isProposed() {
        return proposed;
    }

    /**
     * Whether this term is defined in an import rather than in the file being edited.
     *
     * <p>The distinction a curator must not get wrong. An imported term belongs to somebody else's
     * ontology: asserting about it locally is normal - that is what an import is for - but editing it
     * as though it were yours produces a change that the next {@code make all_imports} silently
     * discards, or worse, a duplicate definition that survives into a release.
     *
     * <p>Like {@link #hasNote} and {@link #isUnsatisfiable}, not part of {@link #equals}: it is a fact
     * about where the term came from at the moment of drawing, not about which node this is.
     */
    public boolean isImported() {
        return imported;
    }

    /**
     * Whether a reasoner found this class cannot have any instances.
     *
     * <p>The single most useful thing a reasoner has to say, and until now it was computed on
     * every refresh and thrown away. An unsatisfiable class is a modelling error - two axioms that
     * cannot both hold - and it is invisible on a diagram that draws it like everything else.
     *
     * <p>Like {@link #hasNote}, not part of {@link #equals}: it is a fact about what a reasoner
     * concluded at the moment of drawing, not about which node this is.
     */
    public boolean isUnsatisfiable() {
        return unsatisfiable;
    }

    public String getId() {
        return id;
    }

    public NodeKind getKind() {
        return kind;
    }

    public String getLabel() {
        return label;
    }

    /**
     * Whether this term carries an editorial note.
     *
     * <p>Read from the ontology every time the diagram is built, never stored in the sidecar: the
     * note is the fact, and a cached flag would go stale the moment somebody removed one.
     *
     * <p>Deliberately not part of {@link #equals}. Two nodes are the same node when they are the
     * same term drawn the same way; whether a note happens to hang off it is a property of the
     * ontology at the moment of drawing, and folding it into identity would make a node stop
     * equalling itself across an annotation edit.
     */
    public boolean hasNote() {
        return !notes.isEmpty();
    }

    /**
     * The editorial notes on this term, in the order the ontology gave them, never null.
     *
     * <p>The words, not a flag. This was a boolean until 1.59.0, and the boolean was the reason the
     * canvas could draw a term as noted and then refuse to say what the note said: tooltips are built
     * from the projection, and the projection knew only that a note existed. Hovering gave "Has an
     * editorial note", which raises a question and withholds its answer.
     *
     * <p>A list rather than one string because a term can carry several - OBO ontologies routinely do,
     * one per editor - and collapsing them to "the note" would hide everyone's but the first.
     *
     * <p>Kinds are not distinguished here. {@code IAO:0000116} and {@code IAO:0000232} mean different
     * things and the Notes dialog says which is which; on a hover the words are what is wanted, and a
     * tooltip that spent a line on the annotation property before quoting the note would be answering
     * a question nobody hovered to ask.
     */
    public List<String> getNotes() {
        return notes;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof CanvasNode && id.equals(((CanvasNode) other).id);
    }

    @Override
    public int hashCode() {
        return id.hashCode();
    }

    @Override
    public String toString() {
        return kind + "(" + id + ")";
    }
}

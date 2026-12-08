package de.fizkarlsruhe.ise.ontoboard.model;

import java.util.Objects;

/** An edge as the canvas sees it. Identity is the id alone. */
public final class CanvasEdge {

    public enum Kind {
        SUBCLASS, OBJECT_PROPERTY, DATA_PROPERTY, TYPE, SUB_PROPERTY, INFERRED_SUBCLASS,
        INFERRED_TYPE,

        /**
         * {@code DisjointClasses} - these two cannot share an instance.
         *
         * <p>Drawn with no arrowhead at either end, because the relation is symmetric and an
         * arrow would invite a reader to look for a direction that is not there.
         */
        DISJOINT,

        /**
         * {@code InverseObjectProperties} - one property read backwards is the other.
         *
         * <p>Between two PROPERTY nodes, so it appears only on a board where somebody put the
         * properties themselves. Arrowheads at both ends, for the same reason DISJOINT has
         * none: the relation really does run both ways.
         */
        INVERSE,

        /**
         * A property's {@code rdfs:domain} or {@code rdfs:range}, from the property's own node to
         * the class - or, for a data property's range, the datatype. The label says which.
         *
         * <p>Its own kind because neither existing reading fits: it is not a restriction - a
         * domain says nothing about every member of the class having the property - and drawing
         * it as one, which is what the class-to-class arrow did, puts a claim on the board that
         * the ontology does not make.
         */
        DOMAIN_RANGE,

        /**
         * A term's part in a SWRL rule: from a term the rule's body uses to the rule's node
         * ("if"), and from the rule's node to a term its head concludes ("then"). A rule is a
         * pattern over variables, not a relation between two terms, so it has a node of its own
         * and this line says only that the term takes part.
         */
        RULE_PART
    }

    /** How the assistant's proposal draws a line over the board (N10, 1.158.0). */
    private enum Proposed { NOT, ADDED, REMOVED }

    private final String id;
    private final String sourceId;
    private final String targetId;
    private final String label;
    private final Kind kind;

    /**
     * Drawn as a line the assistant proposes, or as one its proposal takes away - not as the
     * ontology says (N10). A flag beside the kind rather than kinds of their own, so the line keeps
     * its kind's arrowheads and reading: a proposed subclass line is still a subclass line.
     */
    private final Proposed proposed;

    public CanvasEdge(String id, String sourceId, String targetId, String label, Kind kind) {
        this(id, sourceId, targetId, label, kind, Proposed.NOT);
    }

    private CanvasEdge(String id, String sourceId, String targetId, String label, Kind kind,
            Proposed proposed) {
        this.id = Objects.requireNonNull(id, "id");
        this.sourceId = Objects.requireNonNull(sourceId, "sourceId");
        this.targetId = Objects.requireNonNull(targetId, "targetId");
        this.label = Objects.requireNonNull(label, "label");
        this.kind = Objects.requireNonNull(kind, "kind");
        this.proposed = proposed;
    }

    public String getId() {
        return id;
    }

    public String getSourceId() {
        return sourceId;
    }

    public String getTargetId() {
        return targetId;
    }

    public String getLabel() {
        return label;
    }

    public Kind getKind() {
        return kind;
    }

    /** The same line, drawn as one the assistant proposes (N10, 1.158.0). */
    public CanvasEdge asProposed() {
        return new CanvasEdge(id, sourceId, targetId, label, kind, Proposed.ADDED);
    }

    /** The same line, drawn as one the assistant's proposal takes away (N10, 1.158.0). */
    public CanvasEdge asRemoved() {
        return new CanvasEdge(id, sourceId, targetId, label, kind, Proposed.REMOVED);
    }

    /** Whether it is drawn as a line the assistant proposes: not part of {@link #equals}. */
    public boolean isProposed() {
        return proposed == Proposed.ADDED;
    }

    /** Whether it is drawn as a line the proposal takes away: not part of {@link #equals}. */
    public boolean isRemoved() {
        return proposed == Proposed.REMOVED;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof CanvasEdge && id.equals(((CanvasEdge) other).id);
    }

    @Override
    public int hashCode() {
        return id.hashCode();
    }
}

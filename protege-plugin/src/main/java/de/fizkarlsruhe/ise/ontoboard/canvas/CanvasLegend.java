package de.fizkarlsruhe.ise.ontoboard.canvas;

import de.fizkarlsruhe.ise.ontoboard.model.CanvasEdge;
import de.fizkarlsruhe.ise.ontoboard.model.NodeKind;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * What the shapes and lines on the canvas mean.
 *
 * <p>A diagram with four node shapes and four line styles and no key is a puzzle. This is the key,
 * expressed as data rather than as a hand-drawn picture, for one reason: {@link #entries()} can then
 * be checked for completeness against {@link NodeKind} and {@link CanvasEdge.Kind}, so a new kind
 * of thing on the canvas cannot be added without the legend gaining a row for it. A legend that
 * silently falls behind what is drawn is worse than none, because it is then actively misleading.
 *
 * <p>Colours and dash patterns are duplicated from {@link SchemaStyles} rather than read back out
 * of the mxGraph stylesheet. That is a deliberate, tested duplication:
 * {@code CanvasLegendTest.legendColoursMatchTheStylesheet} compares the two, so they cannot drift,
 * and reading them back would mean constructing an mxGraph - which cannot be done in a headless
 * test.
 */
import java.util.Map;
import java.util.TreeMap;
public final class CanvasLegend {

    /**
     * What a legend row illustrates.
     *
     * <p>{@link #MODIFIER} is the third kind and the reason this is not a boolean. A note marker
     * is not a kind of thing the canvas draws - it is a change to how an existing kind is drawn -
     * so it must not be counted by the completeness check that pairs every {@code NodeKind} and
     * {@code CanvasEdge.Kind} with exactly one row. Folding it in there would either force an
     * invented kind or force the check to be loosened, and that check has already caught a real
     * omission once.
     */
    public enum Form {
        NODE,
        EDGE,

        /** A marker laid over a kind, such as a term that carries an editorial note. */
        MODIFIER
    }

    /** One row of the key. */
    public static final class Entry {
        private final Form form;
        private final String styleName;
        private final String label;
        private final String meaning;
        private final String fill;
        private final String stroke;
        private final String dashPattern;
        private final int opacity;
        /** The box's shape in a look, or null for the default look's. */
        private final String shape;
        /**
         * What in a box's style shows this marker (H5, 1.156.0), or null when the style's own name
         * does: a defined class is a shape, an imported term a fade, an unsatisfiable class its
         * red outline.
         */
        private final String[] marks;

        Entry(Form form, String styleName, String label, String meaning, String fill,
                String stroke, String dashPattern) {
            this(form, styleName, label, meaning, fill, stroke, dashPattern, 100);
        }

        Entry(Form form, String styleName, String label, String meaning, String fill,
                String stroke, String dashPattern, int opacity) {
            this(form, styleName, label, meaning, fill, stroke, dashPattern, opacity, null, null);
        }

        private Entry(Form form, String styleName, String label, String meaning, String fill,
                String stroke, String dashPattern, int opacity, String shape, String[] marks) {
            this.form = form;
            this.styleName = styleName;
            this.label = label;
            this.meaning = meaning;
            this.fill = fill;
            this.stroke = stroke;
            this.dashPattern = dashPattern;
            this.opacity = opacity;
            this.shape = shape;
            this.marks = marks;
        }

        /** This row, shown where a box's style holds one of {@code fragments}. */
        Entry markedBy(String... fragments) {
            return new Entry(form, styleName, label, meaning, fill, stroke, dashPattern, opacity,
                    shape, fragments);
        }

        /** Whether a cell with this style and id shows what this row explains (H5). */
        boolean shownBy(String style, String id, Set<String> noted) {
            if (form == Form.MODIFIER && SchemaStyles.NOTED.equals(styleName)) {
                return id != null && noted.contains(id);
            }
            if (marks != null) {
                for (String mark : marks) {
                    if (style.contains(mark)) {
                        return true;
                    }
                }
                return false;
            }
            for (String part : style.split(";")) {
                if (part.trim().equals(styleName)) {
                    return true;
                }
            }
            return false;
        }

        /**
         * This row as a board drawn in this look shows it (1.155.0): a box's fill, outline and
         * shape its kind's - a marker's the class's, which is what it marks - a line's colour and
         * dash its kind's, the imported fade the look's. An unsatisfiable class keeps its red.
         */
        Entry in(BoardLook look) {
            if (form == Form.EDGE) {
                String colour = look.get(styleName + ".colour");
                if (colour == null) {
                    return this;
                }
                String dash = look.get(styleName + ".line");
                return new Entry(form, styleName, label, meaning, fill, colour,
                        dash == null || dash.isEmpty() ? null : dash, opacity, null, marks);
            }
            String box = form == Form.NODE ? styleName : SchemaStyles.CLASS;
            if (look.get(box + ".fill") == null) {
                return this;
            }
            boolean red = SchemaStyles.UNSATISFIABLE.equals(styleName);
            // The proposal's colour is the board's own, whatever the look (N10, 1.158.0).
            boolean proposed = SchemaStyles.PROPOSED.equals(styleName);
            int fade = SchemaStyles.IMPORTED.equals(styleName)
                    ? Integer.parseInt(look.get(BoardLook.IMPORTED_OPACITY)) : opacity;
            return new Entry(form, styleName, label, meaning, red ? fill : look.get(box + ".fill"),
                    red || proposed ? stroke : look.get(box + ".stroke"), dashPattern, fade,
                    look.get(box + ".shape"), marks);
        }

        /**
         * How solid the swatch is drawn, as a percentage.
         *
         * <p>Carried so the legend can illustrate a marker whose whole channel is opacity. Without it
         * the imported row would draw a swatch identical to the class row above it - a key entry whose
         * picture does not show the thing it is explaining, which is worse than no row.
         */
        public int getOpacity() {
            return opacity;
        }

        public Form getForm() {
            return form;
        }

        /** The {@link SchemaStyles} style this row illustrates. */
        public String getStyleName() {
            return styleName;
        }

        /** What to write beside the swatch, e.g. {@code Class} or {@code rdfs:subClassOf}. */
        public String getLabel() {
            return label;
        }

        /** One line saying what it means in the ontology, for a tooltip. */
        public String getMeaning() {
            return meaning;
        }

        /** {@code #RRGGBB}, or null for an edge. */
        public String getFill() {
            return fill;
        }

        public String getStroke() {
            return stroke;
        }

        /** mxGraph dash pattern, e.g. {@code "8 4"}, or null when solid. */
        public String getDashPattern() {
            return dashPattern;
        }

        /**
         * The box's shape - rectangle, rounded, ellipse or hexagon - as the board draws it; a
         * marker's is the class's. Null for a line.
         */
        public String getShape() {
            if (shape != null || form == Form.EDGE) {
                return shape;
            }
            return BoardLook.defaults().get((form == Form.NODE ? styleName : SchemaStyles.CLASS)
                    + ".shape");
        }

        @Override
        public String toString() {
            return label;
        }
    }

    /** The key of a board drawn in this look: {@link #entries()}, each row in the look. */
    public static List<Entry> entries(BoardLook look) {
        List<Entry> drawn = new ArrayList<Entry>();
        for (Entry entry : entries()) {
            drawn.add(look == null ? entry : entry.in(look));
        }
        return drawn;
    }

    /**
     * One namespace and the colour this board gave it.
     *
     * <p>Deliberately not an {@link Entry}. An Entry names a style in {@link SchemaStyles} and
     * {@code CanvasLegendTest} asserts that every one of them exists in the stylesheet and that its
     * colours match it. A namespace colour is nothing of the kind: it is assigned per board by
     * {@link PrefixColours} and applied as an inline {@code strokeColor} override, so it has no
     * stylesheet entry to match and putting it in that list would have to weaken the test that keeps
     * the rest honest.
     */
    public static final class Namespace {
        private final String prefix;
        private final String colour;
        private final String fill;

        Namespace(String prefix, String colour) {
            this(prefix, colour, "#FFFFFF");
        }

        Namespace(String prefix, String colour, String fill) {
            this.prefix = prefix;
            this.colour = colour;
            this.fill = fill;
        }

        /**
         * {@code #RRGGBB}: the namespace's fill while the board fills by namespace, else white
         * (1.157.0, H6).
         */
        public String getFill() {
            return fill;
        }

        /** The namespace, as the board knows it - a prefix, or the IRI when there is no prefix. */
        public String getPrefix() {
            return prefix;
        }

        /** {@code #RRGGBB}. */
        public String getColour() {
            return colour;
        }

        @Override
        public String toString() {
            return prefix + " " + colour;
        }
    }

    /**
     * The namespaces on this board and their colours, in a stable order.
     *
     * <p>The reason this exists: the canvas outlines every node in a colour derived from its
     * namespace, and the legend said nothing about it. So a board with two vocabularies showed
     * purple-outlined boxes beside a legend whose only purple swatch was "Individual", and the
     * reasonable reading - that purple meant individual - was wrong. A key that omits the channel
     * carrying the most information is worse than no key, because it invites a confident
     * misreading.
     *
     * <p>Sorted by prefix so the same board produces the same key twice running; a map's iteration
     * order would not.
     */
    public static List<Namespace> namespaces(Map<String, String> prefixColours) {
        return namespaces(prefixColours, null);
    }

    /** A namespace chip's outline while boxes are outlined by their kind (1.157.0, H6). */
    public static final String NO_NAMESPACE_OUTLINE = "#8A939C";

    /**
     * The same, drawn as a board in this look draws its namespaces (1.157.0, H6): each chip
     * outlined in its namespace's colour while outlines go by namespace, else in
     * {@link #NO_NAMESPACE_OUTLINE}; filled with its namespace's fill - one somebody chose, or the
     * outline's tint - while fills go by namespace, else white. None when neither goes by
     * namespace: the board then says nothing by namespace.
     *
     * @param keptFills the fills somebody chose, by namespace; null for none
     */
    public static List<Namespace> namespaces(Map<String, String> outlines,
            Map<String, String> prefixByNamespace, BoardLook look, Map<String, String> keptFills) {
        boolean byOutline = !"kind".equals(look.get(BoardLook.OUTLINE_BY));
        boolean byFill = "namespace".equals(look.get(BoardLook.FILL_BY));
        List<Namespace> rows = new ArrayList<Namespace>();
        if (outlines == null || !byOutline && !byFill) {
            return rows;
        }
        for (Map.Entry<String, String> assigned : new TreeMap<String, String>(outlines).entrySet()) {
            if (assigned.getKey() == null || assigned.getValue() == null
                    || assigned.getKey().trim().isEmpty()) {
                continue;
            }
            String prefix = prefixByNamespace == null ? null : prefixByNamespace.get(assigned.getKey());
            String kept = keptFills == null ? null : keptFills.get(assigned.getKey());
            rows.add(new Namespace(
                    prefix == null || prefix.trim().isEmpty() ? assigned.getKey() : prefix + ":",
                    byOutline ? assigned.getValue() : NO_NAMESPACE_OUTLINE,
                    !byFill ? "#FFFFFF" : kept != null ? kept : PrefixColours.tintOf(assigned.getValue())));
        }
        return rows;
    }

    /**
     * The same, naming each namespace by its prefix where the ontology declares one.
     *
     * <p>The board colours by namespace and keys the colours by the namespace IRI, so the key
     * read "http://purl.obolibrary.org/obo/" five times down the side of an exported diagram -
     * accurate, and three times the width of the thing it is labelling. An ontology that
     * declares {@code obo:} has already said what to call that namespace.
     *
     * @param prefixByNamespace namespace IRI to prefix, or null to use the IRIs
     */
    public static List<Namespace> namespaces(Map<String, String> prefixColours,
            Map<String, String> prefixByNamespace) {
        List<Namespace> rows = new ArrayList<Namespace>();
        if (prefixColours == null) {
            return rows;
        }
        for (Map.Entry<String, String> assigned
                : new TreeMap<String, String>(prefixColours).entrySet()) {
            if (assigned.getKey() != null && assigned.getValue() != null
                    && !assigned.getKey().trim().isEmpty()) {
                String prefix = prefixByNamespace == null
                        ? null : prefixByNamespace.get(assigned.getKey());
                rows.add(new Namespace(
                        prefix == null || prefix.trim().isEmpty()
                                ? assigned.getKey() : prefix + ":",
                        assigned.getValue()));
            }
        }
        return rows;
    }

    private CanvasLegend() {
    }

    /**
     * The rows of {@code entries} for what these cells draw (H5, 1.156.0): a row is kept when its
     * style is one of some cell's styles. A picture of classes and subclass lines carried the
     * whole key - individuals, datatypes, rules - and a reader looked for them in it.
     */
    public static List<Entry> presentIn(List<Entry> entries, SchemaGraph graph, Object[] cells) {
        if (entries == null) {
            return null;
        }
        Set<String> noted = graph.getNotedIds();
        List<Entry> kept = new ArrayList<Entry>();
        for (Entry entry : entries) {
            for (Object cell : cells) {
                String style = graph.getModel().getStyle(cell);
                if (style != null && entry.shownBy(style, graph.getIdForCell(cell), noted)) {
                    kept.add(entry);
                    break;
                }
            }
        }
        return kept;
    }

    /**
     * The namespace colours of these terms (H5): those whose namespace begins one of the ids,
     * in their order.
     *
     * <p>Namespaces only (1.159.0, N3): neither a key a board before 1.159.0 kept under a class
     * expression's id or a literal's, nor a key that only such a box's id begins with.
     */
    public static Map<String, String> coloursIn(Map<String, String> prefixColours,
            java.util.Collection<String> ids) {
        Map<String, String> kept = new java.util.LinkedHashMap<String, String>();
        if (prefixColours == null) {
            return kept;
        }
        for (Map.Entry<String, String> colour : prefixColours.entrySet()) {
            String namespace = colour.getKey();
            if (namespace == null || namespace.isEmpty()
                    || de.fizkarlsruhe.ise.ontoboard.layout.CanvasLayout.namesNoTerm(namespace)) {
                continue;
            }
            for (String id : ids) {
                if (id != null && id.startsWith(namespace)
                        && !de.fizkarlsruhe.ise.ontoboard.layout.CanvasLayout.namesNoTerm(id)) {
                    kept.put(namespace, colour.getValue());
                    break;
                }
            }
        }
        return kept;
    }

    /**
     * Every row of the key, nodes first.
     *
     * <p>Meanings name the OWL construct rather than describing the picture: someone reading a
     * legend wants to know that a dashed grey arrow is {@code rdfs:subClassOf}, not that it is
     * dashed and grey.
     */
    public static List<Entry> entries() {
        List<Entry> entries = new ArrayList<Entry>();

        entries.add(new Entry(Form.NODE, SchemaStyles.CLASS, "Class",
                "An owl:Class. Bold, because it is what a schema is mostly made of.",
                "#FFFFFF", "#2D6FBF", null));
        entries.add(new Entry(Form.NODE, SchemaStyles.INDIVIDUAL, "Individual",
                "An owl:NamedIndividual - a particular thing rather than a kind of thing. Drawn "
                        + "as a card with an underlined name, which is UML's convention for an "
                        + "instance: a rhombus cannot hold an ontology label without spilling it.",
                "#F3EEFB", "#6B4FA0", null));
        entries.add(new Entry(Form.NODE, SchemaStyles.DATATYPE, "Datatype",
                "A datatype such as xsd:string, at the far end of a data property.",
                "#EAF5EF", "#2F7A4C", null));
        entries.add(new Entry(Form.NODE, SchemaStyles.LITERAL, "Literal",
                "A literal value such as a number or a piece of text, at the end of a data "
                        + "property. Not drawn yet - the plugin has no literal nodes.",
                "#FFF6DB", "#8A6A00", null));

        entries.add(new Entry(Form.NODE, SchemaStyles.OBJECT_PROPERTY_NODE, "Object property",
                "An owl:ObjectProperty as a box of its own rather than its arrows: drawn so when "
                        + "properties are drawn as boxes (More > Properties as boxes), which a "
                        + "property hierarchy needs, or when it is one of this ontology's own that "
                        + "no arrow shows (More > Show unused properties).",
                "#FFEFDC", "#B35C00", null));
        entries.add(new Entry(Form.NODE, SchemaStyles.DATA_PROPERTY_NODE, "Data property",
                "An owl:DatatypeProperty as a box of its own rather than a row in its class's "
                        + "box: drawn so when properties are drawn as boxes (More > Properties as "
                        + "boxes), or when it is one of this ontology's own that no row shows "
                        + "(More > Show unused properties).",
                "#E6F2F4", "#0E6E78", null));

        entries.add(new Entry(Form.NODE, SchemaStyles.EXPRESSION, "Class expression",
                "Something the ontology says that is not a term: an anonymous class "
                        + "expression - a restriction, a union, a complement, an enumeration "
                        + "- or a property chain. An arrow needs a box at each end, so these "
                        + "are what let the canvas draw A subClassOf (R some (B or C)) and "
                        + "hasPart o hasPart -> hasPart at all. Not a term: not in the "
                        + "ontology signature, and clicking it selects nothing in Protege.",
                "#F2F2F4", "#6B6B76", null));

        entries.add(new Entry(Form.EDGE, SchemaStyles.SUBCLASS, "rdfs:subClassOf",
                "The child is a kind of the parent. A hollow triangle points at the parent - "
                        + "UML's generalisation head, which is what an ontology reader already "
                        + "expects for is-a. Solid, because a dash now means the reasoner derived "
                        + "it rather than the ontology stating it.",
                null, "#3B4756", null));
        entries.add(new Entry(Form.EDGE, SchemaStyles.OBJECT_PROPERTY, "\u2203 R - some",
                "Existential: A \u2291 \u2203R.B, every A relates by R to some B. Also an "
                        + "assertion between two individuals.",
                null, "#2D6FBF", null));
        entries.add(new Entry(Form.EDGE, SchemaStyles.ONLY, "\u2200 R - only",
                "Universal: A \u2291 \u2200R.B, whatever an A relates to by R is a B - which "
                        + "says nothing about there being one. Dashed, with a diamond head.",
                null, "#8E2D6B", "8 4"));
        entries.add(new Entry(Form.EDGE, SchemaStyles.COUNT, "\u2265 n R, \u2264 n R, = n R",
                "A count: A \u2291 \u2265nR.B - at least, at most or exactly n Bs by R. Dotted, "
                        + "with a round head.",
                null, "#1F7A3A", "2 3"));
        entries.add(new Entry(Form.EDGE, SchemaStyles.NOT, "\u00AC R - not",
                "A negative assertion: this individual is not related by R to that one.",
                null, "#7A7A7A", "3 3"));
        entries.add(new Entry(Form.EDGE, SchemaStyles.DATA_PROPERTY, "Data property",
                "A restriction on a data property, pointing at a datatype.",
                null, "#0E6E78", null));
        entries.add(new Entry(Form.EDGE, SchemaStyles.TYPE, "rdf:type",
                "The individual is an instance of the class. Finely dashed, because it says "
                        + "something about one thing rather than about a kind.",
                null, "#6B4FA0", "2 4"));

        entries.add(new Entry(Form.EDGE, SchemaStyles.SUB_PROPERTY, "rdfs:subPropertyOf",
                "One property is a specialisation of another - if A worksAt B then A employedBy "
                        + "B. Both properties have to be on the board for the arrow to appear.",
                null, "#B35C00", null));
        entries.add(new Entry(Form.EDGE, SchemaStyles.INFERRED_SUBCLASS, "Inferred subclass",
                "A subsumption the reasoner worked out that the ontology does not state "
                        + "directly. Dotted and grey so it is never mistaken for an asserted "
                        + "axiom - it will disappear if the axioms it followed from change.",
                null, "#707B89", "1 5"));
        entries.add(new Entry(Form.EDGE, SchemaStyles.INFERRED_TYPE, "Inferred type",
                "The reasoner worked out that this individual belongs to this class, though "
                        + "nothing says so directly - usually because the class is defined by "
                        + "conditions the individual happens to meet. Grey and dotted like any "
                        + "other conclusion.",
                null, "#707B89", "1 5"));
        entries.add(new Entry(Form.EDGE, SchemaStyles.DISJOINT, "owl:disjointWith",
                "These two classes cannot share an instance. Dashed, red, and with no "
                        + "arrowhead at either end, because the relation is symmetric - "
                        + "it is the one line on this canvas that says two terms do not "
                        + "meet.",
                null, "#B3261E", "4 4"));
        entries.add(new Entry(Form.EDGE, SchemaStyles.INVERSE, "owl:inverseOf",
                "One property read backwards is the other - hasPart and partOf. Between "
                        + "two property nodes, so it appears only once you have put the "
                        + "properties themselves on the board. Arrowheads both ends.",
                null, "#B35C00", "6 3"));
        entries.add(new Entry(Form.EDGE, SchemaStyles.DOMAIN_RANGE, "rdfs:domain / rdfs:range",
                "From a property to the class its subjects or values belong to; the label "
                        + "says which. A union is drawn as its own node, because two domains "
                        + "mean both, and 'either' is a different claim.",
                null, "#C08A4B", "8 4"));
        entries.add(new Entry(Form.EDGE, SchemaStyles.RULE_PART, "SWRL rule",
                "A rule is drawn as a box reading it - rule: a(?x) and b(?x, ?y) then c(?x). A "
                        + "dotted line runs from each term its body uses (if) to the box, and "
                        + "from the box to each term it concludes (then).",
                null, "#5B6B8C", "2 3"));

        // Each marker row with what in a box's style shows it (H5, 1.156.0), so an exported key
        // lists the markers its boxes show: none of them is a style of its own on the board.
        entries.add(new Entry(Form.MODIFIER, SchemaStyles.UNSATISFIABLE, "Cannot have instances",
                "A reasoner has found this class unsatisfiable - two of its axioms cannot both "
                        + "hold, so nothing can ever be one. Shown only while inferences are on.",
                "#FDF0EE", SchemaStyles.UNSATISFIABLE_STROKE, null)
                .markedBy("strokeColor=" + SchemaStyles.UNSATISFIABLE_STROKE));
        entries.add(new Entry(Form.MODIFIER, SchemaStyles.CLASS, "\u2261 badge and \u2261 before a"
                + " name: defined",
                "A defined class: it is equivalent to the expression its arrows draw, so those "
                        + "conditions are sufficient as well as necessary - anything meeting them "
                        + "is one. The badge on the box's left shows three bars, as Prot\u00e9g\u00e9's class "
                        + "tree marks one. Without the mark, a class's arrows are necessary only.",
                "#FFFFFF", "#2D6FBF", null).markedBy("shape=" + DefinedClassShape.NAME,
                        "shape=" + RowsShape.DEFINED));
        entries.add(new Entry(Form.MODIFIER, SchemaStyles.CLASS,
                "name : datatype [n..m] under a rule: a data property",
                "A row in a class's box, as UML draws a class's attributes: a data property whose "
                        + "domain is the class, or that an axiom about the class restricts, with "
                        + "the datatype of its values and how many there are - [1] exactly one, "
                        + "[0..1] at most one, [1..*] at least one. \"name = value\" is a value "
                        + "every member has; \"key: a, b\" is the class's key. More > Properties "
                        + "as boxes draws each property as a box of its own instead.",
                "#FFFFFF", "#2D6FBF", null).markedBy("shape=" + RowsShape.NAME,
                        "shape=" + RowsShape.DEFINED));
        entries.add(new Entry(Form.MODIFIER, SchemaStyles.NOTED, "Has an editorial note",
                "A heavier border. Somebody has written an editor or curator note on this term - "
                        + "read them all with OntoBoard > Terms > All notes.",
                "#FFFFFF", "#2D6FBF", null));
        entries.add(new Entry(Form.MODIFIER, SchemaStyles.IMPORTED, "Imported term",
                "Faded. This term is defined in an ontology your file imports, not in your file - so "
                        + "refer to it freely, but do not edit it here: the next refresh of the "
                        + "imports can discard the change or leave a second definition behind.",
                "#FFFFFF", "#2D6FBF", null, SchemaStyles.IMPORTED_OPACITY)
                .markedBy(";opacity="));
        entries.add(new Entry(Form.MODIFIER, SchemaStyles.PROPOSED, "Proposed by the assistant",
                "Dashed, in this colour, a line heavier than the board's own: a class, a line or a "
                        + "class's rows that an answer of the assistant proposes, drawn over the "
                        + "board until it is accepted or rejected. Nothing is in the ontology "
                        + "until then. A faded line with \"remove\" on it is one the answer would "
                        + "take away. The bar above the board says what is proposed; Hide takes "
                        + "the preview off.",
                "#FFFFFF", SchemaStyles.PROPOSED_INK, SchemaStyles.PROPOSED_DASH)
                .markedBy("dashPattern=" + SchemaStyles.PROPOSED_DASH));

        return entries;
    }

    /**
     * Node kinds the canvas can draw but the legend does not explain, and vice versa.
     *
     * <p>Exposed so a test can insist the set is empty. The alternative - remembering to update a
     * picture - is exactly what leaves a legend lying about the diagram.
     */
    static Set<String> nodeKindsWithoutAnEntry() {
        Set<String> missing = new LinkedHashSet<String>();
        for (NodeKind kind : NodeKind.values()) {
            if (!hasEntryFor(styleFor(kind))) {
                missing.add(kind.name());
            }
        }
        return missing;
    }

    /** Edge kinds the canvas can draw but the legend does not explain. */
    static Set<String> edgeKindsWithoutAnEntry() {
        Set<String> missing = new LinkedHashSet<String>();
        for (CanvasEdge.Kind kind : CanvasEdge.Kind.values()) {
            if (!hasEntryFor(styleFor(kind))) {
                missing.add(kind.name());
            }
        }
        return missing;
    }

    /**
     * The {@link SchemaStyles} name the canvas uses for {@code kind}, or null when this class has
     * no mapping for it.
     *
     * <p><b>No catch-all default.</b> An earlier version ended both switches with
     * {@code default: return SchemaStyles.CLASS} (and {@code SUBCLASS}), which made the
     * completeness checks below vacuous: a brand-new kind fell into the default, landed on a style
     * that does have a legend row, and was reported as covered. Adding OBJECT_PROPERTY,
     * DATA_PROPERTY and SUB_PROPERTY proved it - the guard passed while three new things were
     * undocumented. Returning null instead is what makes {@link #nodeKindsWithoutAnEntry()} able
     * to see a gap at all.
     */
    static String styleFor(NodeKind kind) {
        switch (kind) {
            case CLASS:
                return SchemaStyles.CLASS;
            case INDIVIDUAL:
                return SchemaStyles.INDIVIDUAL;
            case DATATYPE:
                return SchemaStyles.DATATYPE;
            case LITERAL:
                return SchemaStyles.LITERAL;
            case OBJECT_PROPERTY:
                return SchemaStyles.OBJECT_PROPERTY_NODE;
            case DATA_PROPERTY:
                return SchemaStyles.DATA_PROPERTY_NODE;
            case EXPRESSION:
                return SchemaStyles.EXPRESSION;
            default:
                return null;
        }
    }

    /** As {@link #styleFor(NodeKind)}, and deliberately without a catch-all for the same reason. */
    static String styleFor(CanvasEdge.Kind kind) {
        switch (kind) {
            case SUBCLASS:
                return SchemaStyles.SUBCLASS;
            case OBJECT_PROPERTY:
                return SchemaStyles.OBJECT_PROPERTY;
            case DATA_PROPERTY:
                return SchemaStyles.DATA_PROPERTY;
            case TYPE:
                return SchemaStyles.TYPE;
            case SUB_PROPERTY:
                return SchemaStyles.SUB_PROPERTY;
            case DISJOINT:
                return SchemaStyles.DISJOINT;
            case INVERSE:
                return SchemaStyles.INVERSE;
            case DOMAIN_RANGE:
                return SchemaStyles.DOMAIN_RANGE;
            case RULE_PART:
                return SchemaStyles.RULE_PART;
            case INFERRED_SUBCLASS:
                return SchemaStyles.INFERRED_SUBCLASS;
            case INFERRED_TYPE:
                return SchemaStyles.INFERRED_TYPE;
            default:
                return null;
        }
    }

    private static boolean hasEntryFor(String styleName) {
        if (styleName == null) {
            // An unmapped kind. Reported as missing, which is the whole point.
            return false;
        }
        for (Entry entry : entries()) {
            if (entry.getStyleName().equals(styleName)) {
                return true;
            }
        }
        return false;
    }

    /**
     * The styles the legend explains that correspond to a kind the canvas draws.
     *
     * <p>Modifier rows are left out deliberately: they illustrate a change to how a kind is
     * drawn, not a kind, so counting them would break the pairing this set exists to check.
     */
    static Set<String> styleNamesMentioned() {
        Set<String> names = new LinkedHashSet<String>();
        for (Entry entry : entries()) {
            if (entry.getForm() != Form.MODIFIER) {
                names.add(entry.getStyleName());
            }
        }
        return Collections.unmodifiableSet(names);
    }

    /** Every modifier row, so a new marker cannot be added without the legend gaining one. */
    static Set<String> modifierStyleNames() {
        Set<String> names = new LinkedHashSet<String>();
        for (Entry entry : entries()) {
            if (entry.getForm() == Form.MODIFIER) {
                names.add(entry.getStyleName());
            }
        }
        return Collections.unmodifiableSet(names);
    }
}

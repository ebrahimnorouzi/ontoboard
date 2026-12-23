package de.fizkarlsruhe.ise.ontoboard.canvas;

import com.mxgraph.util.mxConstants;
import com.mxgraph.view.mxGraph;
import com.mxgraph.view.mxStyleRegistry;
import com.mxgraph.view.mxStylesheet;
import java.awt.Color;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Visual styles for canvas nodes and edges.
 *
 * <p>Legibility is the goal, not decoration. A schema diagram is read far more often than it
 * is drawn, so the choices here favour telling things apart at a glance: shape carries the
 * entity kind - except that an individual is a card with an underlined name, the UML
 * instance-specification convention, because a rhombus cannot hold an ontology label - stroke colour
 * carries the namespace for classes (see {@link PrefixColours}), and arrowhead, weight and dash
 * distinguish a hierarchy link from a property link without needing the label.
 *
 * <p>Every colour here has been measured against the canvas background and against its own fill.
 * Nothing in the node palette is below 4.4:1, and no edge is below 4:1 - WCAG 1.4.11's floor for a
 * non-text graphic is 3:1, which four of these strokes previously failed.
 */
public final class SchemaStyles {

    public static final String CLASS = "obClass";
    public static final String INDIVIDUAL = "obIndividual";
    public static final String DATATYPE = "obDatatype";
    public static final String LITERAL = "obLiteral";

    /** An anonymous class expression: a restriction, a union, a complement, an enumeration. */
    public static final String EXPRESSION = "obExpression";

    public static final String SUBCLASS = "obSubClass";
    public static final String OBJECT_PROPERTY = "obObjectProperty";

    /** A universal restriction, {@code ∀ R}: dashed, a diamond head, in its own colour. */
    public static final String ONLY = "obOnly";

    /** A cardinality restriction, {@code ≥ n R}, {@code ≤ n R}, {@code = n R}: dotted. */
    public static final String COUNT = "obCount";

    /** A negative assertion, {@code ¬ R}: grey and dashed, it says what is not so. */
    public static final String NOT = "obNot";
    public static final String DATA_PROPERTY = "obDataProperty";
    public static final String TYPE = "obType";
    public static final String SUB_PROPERTY = "obSubProperty";

    /** DisjointClasses: dashed, no arrowheads, because the relation has no direction. */
    public static final String DISJOINT = "obDisjoint";

    /** InverseObjectProperties: arrowheads at both ends, because it runs both ways. */
    public static final String INVERSE = "obInverse";

    /** A property's domain or range, from its node. */
    public static final String DOMAIN_RANGE = "obDomainRange";

    /** A term's part in a SWRL rule. */
    public static final String RULE_PART = "obRulePart";
    public static final String INFERRED_SUBCLASS = "obInferredSubClass";

    /** A type the reasoner worked out for an individual, rather than one that was stated. */
    public static final String INFERRED_TYPE = "obInferredType";

    /**
     * Properties drawn as nodes rather than as edge labels.
     *
     * <p>Needed because a property hierarchy has nowhere to live otherwise - rdfs:subPropertyOf
     * relates two properties, and an edge needs two nodes. Deliberately a different shape from a
     * class so a diagram mixing the two is still readable at a glance.
     */
    public static final String OBJECT_PROPERTY_NODE = "obObjectPropertyNode";
    public static final String DATA_PROPERTY_NODE = "obDataPropertyNode";

    /** A sticky note: annotation on the diagram, not in the ontology. */
    public static final String STICKY_NOTE = "obStickyNote";

    /** A frame: a labelled region grouping nodes, drawn behind them. */
    public static final String FRAME = "obFrame";

    /** The style name the legend uses for the note marker. Not a cell style; a label. */
    public static final String NOTED = "obNoted";

    /** The style name the legend uses for an unsatisfiable class. */
    public static final String UNSATISFIABLE = "obUnsatisfiable";

    /**
     * A term defined in an imported ontology rather than in the file being edited.
     *
     * <p>Drawn faded. Every other channel on a node already says something - the shape says what kind
     * of thing it is, the stroke colour says which namespace it came from, the border weight says
     * there is a note, and a dash would read as "inferred" - so opacity is the one free channel, and
     * it happens to say the right thing: an imported term is context rather than your work.
     *
     * <p>Opacity is a cell style, not an overlay, so it survives a PNG or SVG export. That matters
     * more here than for the note badge: the distinction is which terms a curator must not edit, and
     * a published diagram that draws imported terms exactly like local ones is a diagram that invites
     * the mistake.
     */
    public static final String IMPORTED = "obImported";

    /**
     * The outline of a class a reasoner says can have no instances.
     *
     * <p>Red, and it overrides the namespace colour rather than sharing the channel. That is a
     * deliberate ranking: which vocabulary a term came from stops mattering the moment the term
     * cannot exist, and a modelling error that is only visible if you already know which shade of
     * blue to look for is not visible.
     */
    public static final String UNSATISFIABLE_STROKE = "#C0392B";

    /**
     * The interior of a class a reasoner says can have no instances.
     *
     * <p>Registered in the legend since the marker existed and never actually drawn on the canvas,
     * because {@code styleFor} only ever overrode the stroke - so the board showed a white card with
     * a red outline while the key showed a pink one. A red outline alone is also the single channel
     * colour vision deficiency takes away: {@code #C0392B} simulates to {@code #77771E} under
     * deuteranopia, which is deltaE 12.9 from the brown a namespace can be assigned.
     */
    public static final String UNSATISFIABLE_FILL = "#FDF0EE";

    /**
     * Secondary ink for an imported term.
     *
     * <p>{@code opacity} fades the shape and not the label - {@code mxGraphics2DCanvas.drawLabel}
     * reads a different key - so an imported term was a ghosted box with full-strength bold black
     * text sitting on it. {@code textOpacity} is the wrong fix: at 55% the ink composites to
     * {@code #7D8083}, 3.87:1, below the 4.5:1 floor for text. This is 5.84:1 on the composited fill
     * and still visibly secondary against {@code #1A1D21}'s 16.9:1.
     */
    public static final String IMPORTED_INK = "#5A6472";

    /**
     * What the assistant proposes, drawn over the board before anything changes (N10, 1.158.0).
     *
     * <p>Registered so the key's swatch draws what the board draws. The board appends the colour
     * and the dash as overrides, to whatever kind of box or line is proposed, so a proposed
     * subclass line keeps its arrowhead.
     */
    public static final String PROPOSED = "obProposed";

    /**
     * The proposal's colour: one nothing else on the board uses - no kind, no marker, no
     * namespace. Dashed, because a proposal is not yet stated, which is what the dash says; the
     * colour, the board's bar and its key keep it apart from the dotted grey of inferences.
     * 4.7:1 on the canvas.
     */
    public static final String PROPOSED_INK = "#D81B60";

    /** The proposal's dash: longer than any kind's, which run from 1 to 8 px. */
    public static final String PROPOSED_DASH = "10 4";

    /**
     * A line the proposal takes away: the proposal's colour at 45% on the canvas. A tint rather
     * than an opacity, which the exported key reads as an imported term; its words stay in the
     * proposal's full colour.
     */
    public static final String REMOVED_INK = "#E995B5";

    /**
     * How wide a line the proposal adds or takes away is drawn: heavier than any kind of line,
     * which run from 1 to 1.6 px. The board's own lines are dashed in reds too - "only" in plum,
     * disjointness in red, a domain or range in tan - and beside a board's "only" line a proposed
     * line read as one more of them; the colour alone did not keep it apart (N10, 1.158.0).
     */
    public static final float PROPOSED_LINE_WIDTH = 2.6f;

    /**
     * The border weight of a term carrying an editorial note.
     *
     * <p>Heavy enough to notice while scanning a board, light enough not to read as selection.
     */
    public static final int NOTED_STROKE_WIDTH = 3;

    /**
     * How solid an imported term is drawn, as a percentage.
     *
     * <p>Faded enough to read as background at a glance, solid enough that the label is legible and
     * the namespace colour is still recognisable - the two things the fade must not take away.
     */
    public static final int IMPORTED_OPACITY = 55;

    /** Canvas background - a hair off white so white node fills read as raised. */
    public static final String CANVAS_BACKGROUND = "#F7F8FA";

    /**
     * Cards (1.159.0, the look phase): a box with a soft shadow, painted by the board's canvas
     * outside the box's outline. JGraphX's own shadow - one flat copy, 2 px down - is off where
     * this is on.
     */
    public static final String SOFT_SHADOW = "obSoftShadow";

    /** Cards (1.159.0): a rounded box's corner, in pixels at 100%, the same whatever its size. */
    public static final String CORNER = "obCorner";

    /** The corner every rounded box has in Cards, in pixels at 100%. */
    public static final Integer CARD_CORNER = 10;

    /** Cards (1.159.0): a line label's chip with round ends, painted by the board's canvas. */
    public static final String ROUND_CHIP = "obRoundChip";

    /**
     * The selection's blue (1.159.0, the look phase), in both styles: a selected box's outline, a
     * selected line, the handles' ring and the rubber band. Not the blue of a class's outline
     * ({@code #2D6FBF}), so a selected class is told from the others; 4.83:1 on the canvas.
     */
    public static final String SELECTION = "#3D5AFE";

    private static final String FONT = resolveFont();
    private static final String INK = "#1A1D21";
    private static final String EDGE_INK = "#4A5560";

    /**
     * One installed family, because {@code java.awt.Font} takes a family name and not a CSS chain.
     *
     * <p>This was the string {@code "Segoe UI, Helvetica Neue, Arial, sans-serif"}, which is a CSS
     * fallback list and means nothing to AWT: {@code new Font("Segoe UI, Helvetica Neue, Arial,
     * sans-serif", BOLD, 13).getFamily()} returns {@code "Dialog"}. So no board, screenshot or export
     * has ever been drawn in the typeface this code named - and the SVG writer emits the string
     * verbatim, so the PNG and the SVG of one board were in different fonts.
     *
     * <p>Resolved once at class initialisation, and falling back to the logical family, which always
     * exists. Probed headless on Windows 11: 223 families available including Segoe UI, so a CI
     * render and the design-proof test resolve the same way a desktop does.
     *
     * <p>The family is the look, and it is never skipped for lacking a symbol. Segoe UI has no
     * {@code ∃}, {@code ∀}, {@code ⊔}, {@code ⊓}, {@code ∧} or {@code ▸}; {@link FallbackTextShape}
     * draws those from a font that has them, glyph by glyph (1.135.1). Choosing a family by its
     * symbols would give Windows Arial's shorter lines, or whatever stray font has them all, and
     * move every box.
     */
    private static String resolveFont() {
        try {
            return resolveFont(new HashSet<String>(Arrays.asList(
                    GraphicsEnvironment.getLocalGraphicsEnvironment()
                            .getAvailableFontFamilyNames(Locale.ENGLISH))),
                    System.getProperty("ontoboard.boardFont"));
        } catch (Throwable noFontsAvailable) {
            // A headless or font-less JRE. The logical family always exists.
            return Font.SANS_SERIF;
        }
    }

    /**
     * {@link #resolveFont(Set)}, or {@code forced} where it is installed: so that a check draws the
     * board as another system does - {@code -Dontoboard.boardFont="DejaVu Sans"}, as GitHub's
     * Linux runners have it. 1.155.0's Linux build found a line through an arrowhead that boards
     * drawn in Segoe UI did not have.
     */
    static String resolveFont(Set<String> installed, String forced) {
        return forced != null && installed.contains(forced) ? forced : resolveFont(installed);
    }

    /** The first preferred family that is installed; the logical sans-serif family if none is. */
    static String resolveFont(Set<String> installed) {
        String[] preferred = {"Segoe UI", "Inter", "Helvetica Neue", "Roboto",
                "DejaVu Sans", "Liberation Sans", "Arial"};
        for (String family : preferred) {
            if (installed.contains(family)) {
                return family;
            }
        }
        return Font.SANS_SERIF;
    }

    static {
        mxStyleRegistry.putValue(AroundFrames.NAME, AroundFrames.INSTANCE);
        com.mxgraph.canvas.mxGraphics2DCanvas.putShape(DefinedClassShape.NAME,
                new DefinedClassShape());
        // A class drawn UML-like, its data properties and keys as rows below its name (1.155.0).
        com.mxgraph.canvas.mxGraphics2DCanvas.putShape(RowsShape.NAME, new RowsShape());
        com.mxgraph.canvas.mxGraphics2DCanvas.putShape(RowsShape.DEFINED, new RowsShape.Defined());
        // Every label on the board and in an exported PNG: the family above, with the symbols it
        // has no glyph for drawn from a font that has them - Segoe UI has no ∃ (1.135.1).
        com.mxgraph.canvas.mxGraphics2DCanvas.putTextShape(
                com.mxgraph.canvas.mxGraphics2DCanvas.TEXT_SHAPE_DEFAULT, new FallbackTextShape());
    }

    private SchemaStyles() {
    }

    /** The board in the default look, {@link BoardLook#defaults()}: painted as cards (1.159.0). */
    public static void install(mxGraph graph) {
        install(graph, BoardLook.defaults());
    }

    /**
     * The board's styles, built from this look (1.155.0): each kind's fill, outline and shape,
     * each line's colour and dash, and how faded an imported term is. Everything else about a
     * kind - its font, its shadow, its arrowheads - is the board's and stays as it is.
     */
    public static void install(mxGraph graph, BoardLook look) {
        // JGraphX paints a shadow as a hard offset copy of the same path in one flat colour - there
        // is no blur, spread or gradient anywhere on that path. The default is opaque mid-grey,
        // which reads as a smudge rather than a lift, is 3.72:1 on the canvas (more contrast than
        // four of the six node strokes had), and bleeds through the 55% fill of an imported term:
        // a grey shadow under a translucent white fill composites to #DEDEDF, which is why an
        // imported term rendered as a grey slab.
        //
        // These are non-final public statics. Mutating them is safe in this build specifically,
        // because the pom embeds jgraphx into the plugin's own OSGi bundle, so mxConstants and
        // mxSwingConstants load in the plugin's classloader rather than a shared one. If that embed
        // ever changes, this is the code to revisit.
        com.mxgraph.swing.util.mxSwingConstants.SHADOW_COLOR = new Color(0x0F, 0x17, 0x2A, 0x26);
        mxConstants.SHADOW_OFFSETX = 0;
        mxConstants.SHADOW_OFFSETY = 2;
        // The SVG path takes a colour string with no alpha, so this is the pre-composited equivalent.
        mxConstants.W3C_SHADOWCOLOR = "#D7D8DD";
        // One global corner radius for every orthogonal bend. Read only by the two canvases and by
        // mxConstants itself - never by a vertex shape, which rounds via STYLE_ARCSIZE.
        mxConstants.LINE_ARCSIZE = 20;
        installSelection();

        mxStylesheet sheet = graph.getStylesheet();

        // A class is the thing users read most, so it gets the strongest treatment:
        // rounded, shadowed, bold, and roomy enough for a two-line rdfs:label.
        sheet.putCellStyle(CLASS, shaped(vertex(mxConstants.SHAPE_RECTANGLE, fill(look, CLASS),
                stroke(look, CLASS), true, true, 13, mxConstants.FONT_BOLD), look, CLASS));
        // The same class style with the heavier border, registered so the legend's swatch draws
        // exactly what the canvas draws rather than an approximation of it. The canvas itself
        // appends the width as an override, because the marker applies to every kind of node and
        // a registered style per kind-and-marker combination would be six styles saying one thing.
        Map<String, Object> noted = shaped(vertex(mxConstants.SHAPE_RECTANGLE, fill(look, CLASS),
                stroke(look, CLASS), true, true, 13, mxConstants.FONT_BOLD), look, CLASS);
        noted.put(mxConstants.STYLE_STROKEWIDTH, (float) NOTED_STROKE_WIDTH);
        sheet.putCellStyle(NOTED, noted);

        Map<String, Object> unsatisfiable = shaped(vertex(mxConstants.SHAPE_RECTANGLE,
                UNSATISFIABLE_FILL, UNSATISFIABLE_STROKE, true, true, 13, mxConstants.FONT_BOLD),
                look, CLASS);
        unsatisfiable.put(mxConstants.STYLE_STROKEWIDTH, (float) NOTED_STROKE_WIDTH);
        sheet.putCellStyle(UNSATISFIABLE, unsatisfiable);

        // The key's swatch for what the assistant proposes (N10, 1.158.0): a class box in the
        // proposal's colour and dash, as the board draws a proposed one.
        Map<String, Object> proposed = shaped(vertex(mxConstants.SHAPE_RECTANGLE,
                fill(look, CLASS), PROPOSED_INK, true, true, 13, mxConstants.FONT_BOLD), look,
                CLASS);
        proposed.put(mxConstants.STYLE_DASHED, Boolean.TRUE);
        proposed.put(mxConstants.STYLE_DASH_PATTERN, PROPOSED_DASH);
        sheet.putCellStyle(PROPOSED, proposed);

        // Registered for the same reason as NOTED: so the legend's swatch draws what the canvas
        // draws rather than an approximation. The canvas appends the opacity as an override, because
        // the marker applies to every kind of node - read from here, so the look's fade is the one
        // the board draws.
        Map<String, Object> imported = shaped(vertex(mxConstants.SHAPE_RECTANGLE, fill(look, CLASS),
                stroke(look, CLASS), true, true, 13, mxConstants.FONT_BOLD), look, CLASS);
        imported.put(mxConstants.STYLE_OPACITY, Integer.valueOf(look.get(BoardLook.IMPORTED_OPACITY)));
        imported.put(mxConstants.STYLE_FONTCOLOR, IMPORTED_INK);
        sheet.putCellStyle(IMPORTED, imported);

        // Deliberately unlike every ontology shape: square corners, no shadow, left-aligned text
        // that wraps. A sticky note is not a term, and anything that let somebody mistake one for
        // a class would be worse than not drawing them at all.
        Map<String, Object> sticky = vertex(mxConstants.SHAPE_RECTANGLE, fill(look, STICKY_NOTE),
                stroke(look, STICKY_NOTE), false, false, 12, 0);
        sticky.put(mxConstants.STYLE_ALIGN, mxConstants.ALIGN_LEFT);
        sticky.put(mxConstants.STYLE_VERTICAL_ALIGN, mxConstants.ALIGN_TOP);
        sticky.put(mxConstants.STYLE_SPACING, 6);
        sticky.put(mxConstants.STYLE_WHITE_SPACE, "wrap");
        sheet.putCellStyle(STICKY_NOTE, shaped(sticky, look, STICKY_NOTE));

        // Behind everything, and not fillable enough to hide a node: a frame groups, it does not
        // obscure.
        Map<String, Object> frame = vertex(mxConstants.SHAPE_RECTANGLE, fill(look, FRAME),
                stroke(look, FRAME), true, false, 16, mxConstants.FONT_BOLD);
        frame.put(mxConstants.STYLE_ALIGN, mxConstants.ALIGN_LEFT);
        frame.put(mxConstants.STYLE_VERTICAL_ALIGN, mxConstants.ALIGN_TOP);
        frame.put(mxConstants.STYLE_SPACING, 8);
        frame.put(mxConstants.STYLE_DASHED, true);
        // JGraphX rounds a corner by a share of the box, so a frame's corners swallowed its boxes.
        frame.put(mxConstants.STYLE_ROUNDED, false);
        frame.put(mxConstants.STYLE_FONTCOLOR, stroke(look, FRAME));
        sheet.putCellStyle(FRAME, shaped(frame, look, FRAME));

        // A card with an underlined name, not a rhombus. A 160x60 rhombus offers about 77px of
        // interior where a two-line label needs 128, so every individual with a real ontology label
        // hung out of both slanted edges; padding cannot rescue it, because the padding the geometry
        // demands wraps "Cheesey vegetable topping" onto three lines. The underline is UML's
        // instance-specification convention and is the channel that replaces the shape.
        Map<String, Object> individual = vertex(mxConstants.SHAPE_RECTANGLE, fill(look, INDIVIDUAL),
                stroke(look, INDIVIDUAL), true, false, 13, mxConstants.FONT_UNDERLINE);
        individual.put(mxConstants.STYLE_ARCSIZE, 10);
        sheet.putCellStyle(INDIVIDUAL, shaped(individual, look, INDIVIDUAL));

        sheet.putCellStyle(DATATYPE, shaped(vertex(mxConstants.SHAPE_ELLIPSE, fill(look, DATATYPE),
                stroke(look, DATATYPE), false, false, 12, 0), look, DATATYPE));
        sheet.putCellStyle(LITERAL, shaped(vertex(mxConstants.SHAPE_RECTANGLE, fill(look, LITERAL),
                stroke(look, LITERAL), false, false, 12, 0), look, LITERAL));

        // An anonymous class expression, drawn the way Graffoo draws one: small, rounded and
        // grey, so it reads as scaffolding between two terms rather than as a term. Grey is
        // the one hue left unclaimed - blue is a class, purple an individual, green a
        // datatype, orange and teal the two property kinds - and it is the right meaning as
        // well as the only one free: this node is not in the ontology's signature and cannot
        // be clicked through to anything.
        Map<String, Object> expression = vertex(mxConstants.SHAPE_RECTANGLE, fill(look, EXPRESSION),
                stroke(look, EXPRESSION), false, false, 11, mxConstants.FONT_ITALIC);
        expression.put(mxConstants.STYLE_ARCSIZE, 40);
        sheet.putCellStyle(EXPRESSION, shaped(expression, look, EXPRESSION));

        // A hollow triangle pointing at the parent: UML's generalisation head, which is what an
        // ontology reader already expects for is-a. Solid, because that frees the dash to mean "the
        // reasoner derived this" - previously asserted and inferred differed only by dash length and
        // one step of grey, which is a legend lookup rather than a glance, on the one distinction
        // this canvas must never blur.
        sheet.putCellStyle(SUBCLASS, edge(colour(look, SUBCLASS), dash(look, SUBCLASS),
                mxConstants.ARROW_BLOCK, 1.6f, 13, false));
        sheet.putCellStyle(OBJECT_PROPERTY, edge(colour(look, OBJECT_PROPERTY),
                dash(look, OBJECT_PROPERTY), mxConstants.ARROW_CLASSIC, 1.4f, 10, true));
        // The restriction kinds a reader has to tell apart at a glance - asked for: "some,
        // exactly, only - existential, universal, everything should be distinguished". Each
        // has its own line as well as its own symbol on the label.
        sheet.putCellStyle(ONLY, edge(colour(look, ONLY), dash(look, ONLY),
                mxConstants.ARROW_DIAMOND, 1.4f, 10, true));
        sheet.putCellStyle(COUNT, edge(colour(look, COUNT), dash(look, COUNT),
                mxConstants.ARROW_OVAL, 1.6f, 8, true));
        sheet.putCellStyle(NOT, edge(colour(look, NOT), dash(look, NOT),
                mxConstants.ARROW_CLASSIC, 1.2f, 10, true));
        sheet.putCellStyle(DATA_PROPERTY, edge(colour(look, DATA_PROPERTY), dash(look, DATA_PROPERTY),
                mxConstants.ARROW_OPEN, 1.1f, 10, true));
        sheet.putCellStyle(TYPE, edge(colour(look, TYPE), dash(look, TYPE),
                mxConstants.ARROW_OPEN, 1.1f, 10, true));

        // A property hierarchy read alongside a class hierarchy needs to be distinguishable from
        // it, so subPropertyOf takes the same hollow head as subClassOf in the property colour.
        sheet.putCellStyle(SUB_PROPERTY, edge(colour(look, SUB_PROPERTY), dash(look, SUB_PROPERTY),
                mxConstants.ARROW_BLOCK, 1.6f, 13, false));

        // Disjointness in the one colour nothing else uses, and dashed, because it is the only
        // relation on this canvas that says two terms do NOT meet. No arrowhead at either end:
        // DisjointClasses is symmetric, and an arrow would have a reader looking for a
        // direction. mxGraph needs the start arrow turned off explicitly; the default is none
        // for the start and a classic head for the end, so only the end has to be cleared.
        Map<String, Object> disjoint = edge(colour(look, DISJOINT), dash(look, DISJOINT),
                mxConstants.ARROW_BLOCK, 1.2f, 11, false);
        disjoint.put(mxConstants.STYLE_ENDARROW, mxConstants.NONE);
        disjoint.put(mxConstants.STYLE_STARTARROW, mxConstants.NONE);
        sheet.putCellStyle(DISJOINT, disjoint);

        // An inverse pair, in the object-property orange because both ends ARE properties.
        Map<String, Object> inverse = edge(colour(look, INVERSE), dash(look, INVERSE),
                mxConstants.ARROW_OPEN, 1.2f, 11, true);
        inverse.put(mxConstants.STYLE_STARTARROW, mxConstants.ARROW_OPEN);
        sheet.putCellStyle(INVERSE, inverse);

        // A property's domain or range: thin, grey-orange and long-dashed, so it reads as a
        // property's reach rather than a relation between the two things it connects - which is
        // what a restriction arrow is, and why this is not drawn like one.
        sheet.putCellStyle(DOMAIN_RANGE, edge(colour(look, DOMAIN_RANGE), dash(look, DOMAIN_RANGE),
                mxConstants.ARROW_OPEN, 1.0f, 9, true));

        // A term's part in a rule: dotted slate, an open arrowhead from the "if" side to the
        // "then" side. Not the inferred grey - a rule is asserted, and the reasoner overlay's
        // dotted lines mean something else.
        sheet.putCellStyle(RULE_PART, edge(colour(look, RULE_PART), dash(look, RULE_PART),
                mxConstants.ARROW_OPEN, 1.1f, 9, true));

        // Inferred edges are dotted and grey: present, clearly derived, and never mistaken for
        // something the ontology actually asserts. A reasoner's conclusion drawn identically to an
        // asserted axiom would be the single most misleading thing this canvas could do. The old
        // #8A94A0 was 2.90:1 on the canvas, under WCAG's 3:1 floor for a non-text graphic.
        Map<String, Object> inferredSubclass = edge(colour(look, INFERRED_SUBCLASS),
                dash(look, INFERRED_SUBCLASS), mxConstants.ARROW_BLOCK, 1.4f, 13, false);
        derivedTail(inferredSubclass);
        sheet.putCellStyle(INFERRED_SUBCLASS, inferredSubclass);

        // The same grey and dots, and the open head an asserted type edge uses - so the colour says
        // "the reasoner concluded this" and the head says "this is a type", which are two
        // independent facts a reader needs at once.
        Map<String, Object> inferredType = edge(colour(look, INFERRED_TYPE),
                dash(look, INFERRED_TYPE), mxConstants.ARROW_OPEN, 1.4f, 10, true);
        derivedTail(inferredType);
        sheet.putCellStyle(INFERRED_TYPE, inferredType);

        // Every line's label in the look's size (1.157.0, H6). The router measures them in it too:
        // see SchemaGraph.labelMetrics.
        int labels = BoardLook.labelSize(look);
        for (String[] line : BoardLook.LINES) {
            Map<String, Object> style = sheet.getStyles().get(line[0]);
            if (style != null) {
                style.put(mxConstants.STYLE_FONTSIZE, labels);
            }
        }

        sheet.putCellStyle(OBJECT_PROPERTY_NODE, shaped(hexagon(fill(look, OBJECT_PROPERTY_NODE),
                stroke(look, OBJECT_PROPERTY_NODE)), look, OBJECT_PROPERTY_NODE));
        sheet.putCellStyle(DATA_PROPERTY_NODE, shaped(hexagon(fill(look, DATA_PROPERTY_NODE),
                stroke(look, DATA_PROPERTY_NODE)), look, DATA_PROPERTY_NODE));

        if (BoardLook.cards(look)) {
            paintAsCards(sheet, look);
        }
    }

    /**
     * The selection (1.159.0, the look phase): a solid blue outline round a selected box, a
     * selected line drawn over in blue, white handles ringed in blue and a faint blue rubber band.
     * The same in both styles: they are interaction rather than drawing, and JGraphX keeps them in
     * shared statics (see {@link #install}). JGraphX's own were a dashed green outline, 1.37:1 on
     * white, green handles ringed in black and a band whose edge is 2.94:1.
     *
     * <p>A handle that moves a line's label stays yellow, now ringed in blue: it moves the label,
     * not the line. One for an end that cannot move stays red. {@code mxRubberband} copies its two
     * colours when it is made, which the board does after it has installed its styles.
     */
    private static void installSelection() {
        Color selection = Color.decode(SELECTION);
        com.mxgraph.swing.util.mxSwingConstants.VERTEX_SELECTION_COLOR = selection;
        com.mxgraph.swing.util.mxSwingConstants.EDGE_SELECTION_COLOR = selection;
        com.mxgraph.swing.util.mxSwingConstants.VERTEX_SELECTION_STROKE =
                new java.awt.BasicStroke(2f);
        com.mxgraph.swing.util.mxSwingConstants.EDGE_SELECTION_STROKE = new java.awt.BasicStroke(2f,
                java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND);
        com.mxgraph.swing.util.mxSwingConstants.HANDLE_FILLCOLOR = Color.WHITE;
        com.mxgraph.swing.util.mxSwingConstants.CONNECT_HANDLE_FILLCOLOR = Color.WHITE;
        com.mxgraph.swing.util.mxSwingConstants.HANDLE_BORDERCOLOR = selection;
        com.mxgraph.swing.util.mxSwingConstants.RUBBERBAND_BORDERCOLOR = selection;
        com.mxgraph.swing.util.mxSwingConstants.RUBBERBAND_FILLCOLOR = new Color(selection.getRed(),
                selection.getGreen(), selection.getBlue(), 0x1F);
    }

    /** The hairline round a line's label in Cards: lighter than Classic's {@code #C9D2DC}. */
    static final String CHIP_HAIRLINE = "#DCE2E9";

    /**
     * Cards (1.159.0, the look phase): how the board is painted, never where anything is.
     * <ul>
     * <li>A box gets a soft shadow in place of JGraphX's flat copy, and a rounded box the same
     * corner whatever its size. An expression is scaffolding and stays flat, as a frame does.</li>
     * <li>A frame is a white panel with a solid outline, unless the look fills it.</li>
     * <li>A sticky note has no outline. Its square corners keep it apart from every term.</li>
     * <li>A line's label sits on a round chip with a lighter hairline.</li>
     * </ul>
     * No key a box's size, a line's route or a label's place is measured from changes: fonts,
     * spacing, shapes, arrowheads and routing stay Classic's. The board's canvas and view paint
     * what the new keys say.
     */
    private static void paintAsCards(mxStylesheet sheet, BoardLook look) {
        Map<String, Map<String, Object>> styles = sheet.getStyles();
        for (String kind : new String[] {CLASS, NOTED, UNSATISFIABLE, PROPOSED, IMPORTED,
            INDIVIDUAL, DATATYPE, LITERAL, OBJECT_PROPERTY_NODE, DATA_PROPERTY_NODE, STICKY_NOTE}) {
            Map<String, Object> style = styles.get(kind);
            style.put(mxConstants.STYLE_SHADOW, Boolean.FALSE);
            style.put(SOFT_SHADOW, Boolean.TRUE);
            if (Boolean.TRUE.equals(style.get(mxConstants.STYLE_ROUNDED))) {
                style.put(CORNER, CARD_CORNER);
            }
        }
        Map<String, Object> frame = styles.get(FRAME);
        if ("none".equals(fill(look, FRAME))) {
            frame.put(mxConstants.STYLE_FILLCOLOR, "#FFFFFF");
        }
        frame.put(mxConstants.STYLE_DASHED, Boolean.FALSE);
        styles.get(STICKY_NOTE).put(mxConstants.STYLE_STROKECOLOR, mxConstants.NONE);
        for (String[] line : BoardLook.LINES) {
            Map<String, Object> style = styles.get(line[0]);
            style.put(ROUND_CHIP, Boolean.TRUE);
            style.put(mxConstants.STYLE_LABEL_BORDERCOLOR, CHIP_HAIRLINE);
        }
    }

    private static String fill(BoardLook look, String kind) {
        return look.get(kind + ".fill");
    }

    private static String stroke(BoardLook look, String kind) {
        return look.get(kind + ".stroke");
    }

    private static String colour(BoardLook look, String kind) {
        return look.get(kind + ".colour");
    }

    /** A line's dash pattern, or null for a solid line. */
    private static String dash(BoardLook look, String kind) {
        String dash = look.get(kind + ".line");
        return dash == null || dash.isEmpty() ? null : dash;
    }

    /**
     * A box in the shape the look gives its kind: a rectangle with square or rounded corners, an
     * ellipse, or a hexagon with room for its label inside the taper (see {@link #hexagon}). The
     * kind's own corner radius stays; a rounded box that had none gets a class's.
     */
    private static Map<String, Object> shaped(Map<String, Object> style, BoardLook look, String kind) {
        String shape = look.get(kind + ".shape");
        if ("ellipse".equals(shape)) {
            style.put(mxConstants.STYLE_SHAPE, mxConstants.SHAPE_ELLIPSE);
        } else if ("hexagon".equals(shape)) {
            style.put(mxConstants.STYLE_SHAPE, mxConstants.SHAPE_HEXAGON);
            style.put(mxConstants.STYLE_SPACING_LEFT, 22);
            style.put(mxConstants.STYLE_SPACING_RIGHT, 22);
        } else if (shape != null) {
            boolean rounded = "rounded".equals(shape);
            style.put(mxConstants.STYLE_SHAPE, mxConstants.SHAPE_RECTANGLE);
            style.put(mxConstants.STYLE_ROUNDED, rounded);
            if (rounded && !style.containsKey(mxConstants.STYLE_ARCSIZE)) {
                style.put(mxConstants.STYLE_ARCSIZE, 12);
            }
        }
        if (!"hexagon".equals(shape)) {
            style.remove(mxConstants.STYLE_SPACING_LEFT);
            style.remove(mxConstants.STYLE_SPACING_RIGHT);
        }
        return style;
    }

    /**
     * A property drawn as a node, with room for its label inside the taper.
     *
     * <p>{@code mxGraphView.getWordWrapWidth} subtracts the label insets and spacing from the cell's
     * full width and knows nothing about the shape, so a hexagon whose corners sit at a quarter and
     * three quarters of its width offers about 101px where the wrap width says 127.8 - and any
     * two-line label hangs out of both slanted edges. The extra 22px each side buys the wrap width
     * down to 88.2, which fits.
     */
    private static Map<String, Object> hexagon(String fill, String stroke) {
        Map<String, Object> style = vertex(mxConstants.SHAPE_HEXAGON, fill, stroke,
                false, false, 13, mxConstants.FONT_ITALIC);
        style.put(mxConstants.STYLE_SPACING_LEFT, 22);
        style.put(mxConstants.STYLE_SPACING_RIGHT, 22);
        return style;
    }

    /**
     * A small open circle where an inferred edge leaves its source.
     *
     * <p>The conventional "derived, not stated" tail. With it, the reading is: solid line with a
     * hollow triangle is an asserted is-a; dotted line with an open tail and a hollow triangle is an
     * inferred one. Two independent channels rather than one, which matters because after
     * deuteranopia the closest pair in this edge set is 12.0 deltaE apart - survivable only because
     * the dash is redundant with the hue.
     */
    private static void derivedTail(Map<String, Object> style) {
        style.put(mxConstants.STYLE_STARTARROW, mxConstants.ARROW_OVAL);
        style.put(mxConstants.STYLE_STARTSIZE, 7);
        style.put(mxConstants.STYLE_STARTFILL, Boolean.FALSE);
    }

    private static Map<String, Object> vertex(String shape, String fill, String stroke,
            boolean rounded, boolean shadow, int fontSize, int fontStyle) {
        Map<String, Object> style = new HashMap<String, Object>();
        style.put(mxConstants.STYLE_SHAPE, shape);
        style.put(mxConstants.STYLE_FILLCOLOR, fill);
        style.put(mxConstants.STYLE_STROKECOLOR, stroke);
        style.put(mxConstants.STYLE_STROKEWIDTH, 1.6f);
        style.put(mxConstants.STYLE_FONTCOLOR, INK);
        style.put(mxConstants.STYLE_FONTFAMILY, FONT);
        style.put(mxConstants.STYLE_FONTSIZE, fontSize);
        if (fontStyle != 0) {
            style.put(mxConstants.STYLE_FONTSTYLE, fontStyle);
        }
        style.put(mxConstants.STYLE_ROUNDED, rounded);
        if (rounded) {
            style.put(mxConstants.STYLE_ARCSIZE, 12);
        }
        style.put(mxConstants.STYLE_SHADOW, shadow);
        // Long labels wrap instead of overflowing the shape.
        style.put(mxConstants.STYLE_WHITE_SPACE, "wrap");
        style.put(mxConstants.STYLE_SPACING, 6);
        style.put(mxConstants.STYLE_ALIGN, mxConstants.ALIGN_CENTER);
        style.put(mxConstants.STYLE_VERTICAL_ALIGN, mxConstants.ALIGN_MIDDLE);
        return style;
    }

    private static Map<String, Object> edge(String stroke, String dashPattern, String endArrow,
            float width, int endSize, boolean endFilled) {
        Map<String, Object> style = new HashMap<String, Object>();
        style.put(mxConstants.STYLE_STROKECOLOR, stroke);
        style.put(mxConstants.STYLE_STROKEWIDTH, width);
        style.put(mxConstants.STYLE_FONTCOLOR, EDGE_INK);
        style.put(mxConstants.STYLE_FONTFAMILY, FONT);
        style.put(mxConstants.STYLE_FONTSIZE, 12);
        style.put(mxConstants.STYLE_ENDARROW, endArrow);
        style.put(mxConstants.STYLE_ENDSIZE, endSize);
        if (!endFilled) {
            // JGraphX ships five arrowheads and none of them is a hollow triangle. The block marker
            // reads endFill and skips the fill while still returning the full marker length, so the
            // connector stops at the triangle's base rather than running through it.
            style.put(mxConstants.STYLE_ENDFILL, Boolean.FALSE);
        }
        // Orthogonal routing keeps a dense diagram readable; free-form curves cross more. Asked for
        // since the first version and never actually applied until 1.64.0, because the hierarchical
        // layout stamped noEdgeStyle=1 onto every edge it touched. Since 1.131.0 the orthogonal
        // route goes around a frame neither end is in - see AroundFrames. ORTHOGONAL is said
        // outright because JGraphX otherwise decides it by comparing the function with its own
        // connectors, and an edge it took for a curve would meet its nodes at the wrong points.
        style.put(mxConstants.STYLE_EDGE, AroundFrames.NAME);
        // A line from a term to itself is drawn by whatever this says: left out, by JGraphX's loop,
        // which puts all of them on one spot and never asks for a route.
        style.put(mxConstants.STYLE_LOOP, AroundFrames.NAME);
        style.put(mxConstants.STYLE_ORTHOGONAL, true);
        style.put(mxConstants.STYLE_ROUNDED, true);
        // White, with a hairline. The old #F7F8FA backing was the canvas colour, which meant every
        // exported PNG carried grey chips on a white page; white reads as a raised chip on the
        // canvas and disappears correctly on an export, and the hairline is what stops it looking
        // like a hole punched through the wire.
        style.put(mxConstants.STYLE_LABEL_BACKGROUNDCOLOR, "#FFFFFF");
        style.put(mxConstants.STYLE_LABEL_BORDERCOLOR, "#C9D2DC");
        style.put(mxConstants.STYLE_SPACING, 2);
        // A hair of air, so a 13px hollow triangle does not weld itself to the node's 1.6px outline.
        // Only at the target: a gap at the tail reads as a broken connection.
        style.put(mxConstants.STYLE_TARGET_PERIMETER_SPACING, 3);
        if (dashPattern != null) {
            style.put(mxConstants.STYLE_DASHED, true);
            style.put(mxConstants.STYLE_DASH_PATTERN, dashPattern);
        }
        return style;
    }
}

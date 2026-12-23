package de.fizkarlsruhe.ise.ontoboard.canvas;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mxgraph.util.mxConstants;
import de.fizkarlsruhe.ise.ontoboard.layout.CanvasLayout;
import de.fizkarlsruhe.ise.ontoboard.model.CanvasEdge;
import de.fizkarlsruhe.ise.ontoboard.model.CanvasNode;
import de.fizkarlsruhe.ise.ontoboard.model.NodeKind;
import de.fizkarlsruhe.ise.ontoboard.model.Projection;
import java.util.Arrays;
import java.util.Collections;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Boxes outlined and filled by namespace or by kind (1.157.0, H6). The namespace's outline was
 * drawn over every kind's outline, so the outline Board settings offered for a kind never showed on
 * a box; a namespace could not be a fill at all.
 */
class NamespaceColoursOnTheBoardTest {

    private static final String PIZZA = "http://example.org/pizza#";
    private static final String OBO = "http://purl.obolibrary.org/obo/";

    /** A class from each of two namespaces, and a class that can have no instances. */
    private static SchemaGraph board(BoardLook look, CanvasLayout layout) {
        SchemaGraph graph = new SchemaGraph();
        SchemaStyles.install(graph, look);
        graph.colourByNamespace("namespace".equals(look.get(BoardLook.OUTLINE_BY)),
                "namespace".equals(look.get(BoardLook.FILL_BY)));
        graph.render(new Projection(Arrays.asList(
                new CanvasNode(PIZZA + "Pizza", NodeKind.CLASS, "Pizza"),
                new CanvasNode(OBO + "BFO_0000001", NodeKind.CLASS, "entity"),
                new CanvasNode(PIZZA + "Impossible", NodeKind.CLASS, "Impossible")
                        .asUnsatisfiable()), Collections.<CanvasEdge>emptyList()), layout);
        return graph;
    }

    private static SchemaGraph board(BoardLook look) {
        return board(look, new CanvasLayout());
    }

    /** The style a box is drawn with, the stylesheet's and its own together. */
    private static Map<String, Object> drawn(SchemaGraph graph, String id) {
        return graph.getCellStyle(graph.getCellForId(id));
    }

    @Test
    void todaysBoardIsUnchanged() {
        SchemaGraph graph = board(BoardLook.defaults());
        String style = graph.getModel().getStyle(graph.getCellForId(PIZZA + "Pizza"));

        assertTrue(style.contains(";strokeColor="), style);
        assertFalse(style.contains("fillColor="), style);
        assertEquals(BoardLook.defaults().get(SchemaStyles.CLASS + ".fill"),
                drawn(graph, PIZZA + "Pizza").get(mxConstants.STYLE_FILLCOLOR));
    }

    @Test
    void byKindTheKindsOutlineShows() {
        BoardLook look = BoardLook.defaults().with(BoardLook.OUTLINE_BY, "kind")
                .with(SchemaStyles.CLASS + ".stroke", "#123456");
        SchemaGraph graph = board(look);

        assertEquals("#123456", drawn(graph, PIZZA + "Pizza").get(mxConstants.STYLE_STROKECOLOR));
        assertEquals("#123456", drawn(graph, OBO + "BFO_0000001").get(mxConstants.STYLE_STROKECOLOR));
    }

    @Test
    void byNamespaceEachNamespaceIsFilled() {
        SchemaGraph graph = board(BoardLook.defaults().with(BoardLook.FILL_BY, "namespace"));
        Map<String, Object> pizza = drawn(graph, PIZZA + "Pizza");
        Map<String, Object> entity = drawn(graph, OBO + "BFO_0000001");

        assertEquals(PrefixColours.tintOf((String) pizza.get(mxConstants.STYLE_STROKECOLOR)),
                pizza.get(mxConstants.STYLE_FILLCOLOR));
        assertEquals(PrefixColours.tintOf((String) entity.get(mxConstants.STYLE_STROKECOLOR)),
                entity.get(mxConstants.STYLE_FILLCOLOR));
        assertNotEquals(pizza.get(mxConstants.STYLE_FILLCOLOR), entity.get(mxConstants.STYLE_FILLCOLOR));
    }

    @Test
    void aFillKeptForANamespaceIsDrawn() {
        CanvasLayout layout = new CanvasLayout();
        layout.prefixFills.put(PIZZA, "#FFEEDD");
        SchemaGraph graph = board(BoardLook.defaults().with(BoardLook.FILL_BY, "namespace"), layout);

        assertEquals("#FFEEDD", drawn(graph, PIZZA + "Pizza").get(mxConstants.STYLE_FILLCOLOR));
    }

    private static final String XSD = "http://www.w3.org/2001/XMLSchema#";
    /** As the projection mints them: "exp|" or "lit|" and a digest, with no # or /. */
    private static final String EXPRESSION = "exp|5f845e39cdaa";
    private static final String LITERAL = "lit|0c9d2a7e41b3";

    /** A class, a class expression, the literal 3 and xsd:decimal, in this look. */
    private static SchemaGraph derivedBoxes(BoardLook look, CanvasLayout layout) {
        SchemaGraph graph = new SchemaGraph();
        graph.useLook(look);
        graph.render(new Projection(Arrays.asList(
                new CanvasNode(PIZZA + "Pizza", NodeKind.CLASS, "Pizza"),
                new CanvasNode(EXPRESSION, NodeKind.EXPRESSION, "∃ hasTopping"),
                new CanvasNode(LITERAL, NodeKind.LITERAL, "3"),
                new CanvasNode(XSD + "decimal", NodeKind.DATATYPE, "decimal")),
                Collections.<CanvasEdge>emptyList()), layout);
        return graph;
    }

    /** The box's own style, without the stylesheet's. */
    private static String own(SchemaGraph graph, String id) {
        return graph.getModel().getStyle(graph.getCellForId(id));
    }

    /** The outline the look gives a kind, as installed. */
    private static Object kindsOutline(SchemaGraph graph, String kind) {
        return graph.getStylesheet().getStyles().get(kind).get(mxConstants.STYLE_STROKECOLOR);
    }

    /**
     * Outlined by namespace, as boards are by default, a class expression's box and a literal's
     * take their kind's outline, never a namespace's (1.159.0, N3): their ids have no namespace,
     * and each took one of the five colours, so real namespaces came to share one sooner. A
     * datatype's box takes XSD's namespace's outline.
     */
    @Test
    void aDerivedBoxTakesItsKindsOutlineNotANamespaces() {
        CanvasLayout layout = new CanvasLayout();
        SchemaGraph graph = derivedBoxes(BoardLook.defaults(), layout);

        assertFalse(own(graph, EXPRESSION).contains("strokeColor="), own(graph, EXPRESSION));
        assertFalse(own(graph, LITERAL).contains("strokeColor="), own(graph, LITERAL));
        assertEquals(kindsOutline(graph, SchemaStyles.EXPRESSION),
                drawn(graph, EXPRESSION).get(mxConstants.STYLE_STROKECOLOR));
        assertEquals(kindsOutline(graph, SchemaStyles.LITERAL),
                drawn(graph, LITERAL).get(mxConstants.STYLE_STROKECOLOR));
        assertEquals(layout.prefixColors.get(XSD),
                drawn(graph, XSD + "decimal").get(mxConstants.STYLE_STROKECOLOR));
        assertEquals(new java.util.TreeSet<String>(Arrays.asList(PIZZA, XSD)),
                new java.util.TreeSet<String>(layout.prefixColors.keySet()));
    }

    /**
     * Filled by namespace and outlined by kind, a class expression's box and a literal's take no
     * namespace's tint, and the board keeps no colour for them (1.159.0, N3): the fill asked for
     * the outline's colour, which kept one.
     */
    @Test
    void aDerivedBoxTakesNoNamespaceFill() {
        CanvasLayout layout = new CanvasLayout();
        SchemaGraph graph = derivedBoxes(BoardLook.defaults().with(BoardLook.OUTLINE_BY, "kind")
                .with(BoardLook.FILL_BY, "namespace"), layout);

        for (String derived : new String[] {EXPRESSION, LITERAL}) {
            assertFalse(own(graph, derived).contains("fillColor="), own(graph, derived));
            assertFalse(own(graph, derived).contains("strokeColor="), own(graph, derived));
        }
        assertEquals(PrefixColours.tintOf(layout.prefixColors.get(PIZZA)),
                drawn(graph, PIZZA + "Pizza").get(mxConstants.STYLE_FILLCOLOR),
                "a class is filled as before");
        for (String key : layout.prefixColors.keySet()) {
            assertFalse(key.startsWith("exp|") || key.startsWith("lit|"),
                    layout.prefixColors.toString());
        }
    }

    /**
     * A class that can have no instances is drawn as the key shows it, red outline and pale red
     * fill, however the boxes are coloured: the key drew the fill and the board did not.
     */
    @Test
    void anUnsatisfiableClassIsDrawnAsTheKeyShowsIt() {
        for (BoardLook look : new BoardLook[] {BoardLook.defaults(),
            BoardLook.defaults().with(BoardLook.OUTLINE_BY, "kind"),
            BoardLook.defaults().with(BoardLook.FILL_BY, "namespace")}) {
            Map<String, Object> impossible = drawn(board(look), PIZZA + "Impossible");
            assertEquals(SchemaStyles.UNSATISFIABLE_STROKE,
                    impossible.get(mxConstants.STYLE_STROKECOLOR), look.changes().toString());
            assertEquals(SchemaStyles.UNSATISFIABLE_FILL,
                    impossible.get(mxConstants.STYLE_FILLCOLOR), look.changes().toString());
        }
    }
}

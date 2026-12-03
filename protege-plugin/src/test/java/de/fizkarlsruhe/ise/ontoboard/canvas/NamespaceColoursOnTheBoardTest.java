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

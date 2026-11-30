package de.fizkarlsruhe.ise.ontoboard.canvas;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.layout.CanvasLayout;
import de.fizkarlsruhe.ise.ontoboard.model.CanvasEdge;
import de.fizkarlsruhe.ise.ontoboard.model.CanvasNode;
import de.fizkarlsruhe.ise.ontoboard.model.NodeKind;
import de.fizkarlsruhe.ise.ontoboard.model.Projection;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * H5 (1.156.0): Export image cut the picture at the board's bounds as the view drew them, at its
 * zoom, and drew the board at the export's own scale: at 50 % a board 2,000 px across came out
 * 1097 x 799, half of it missing (Phase A). The picture holds the whole board at any zoom, or the
 * part chosen, with a key of only what it shows. D18: under Show only this, a frame that holds
 * nothing shown is left out, and the picture is the part shown.
 */
class ExportWholeBoardTest {

    private static final String NEAR = "http://example.org/egg#Pan";
    private static final String FAR = "http://example.org/egg#Egg";

    private static CanvasLayout.FrameLayout frame(double x, double y) {
        CanvasLayout.FrameLayout frame = new CanvasLayout.FrameLayout();
        frame.id = SchemaGraph.FRAME_ID_PREFIX + "kitchen";
        frame.label = "Kitchen";
        frame.x = x;
        frame.y = y;
        frame.w = 300;
        frame.h = 200;
        return frame;
    }

    /** Two classes at these places, and a frame at (fx, fy). */
    private static SchemaGraph board(double farX, double farY, double fx, double fy) {
        CanvasLayout layout = new CanvasLayout();
        layout.nodes.put(NEAR, new CanvasLayout.NodeLayout(0, 0));
        layout.nodes.put(FAR, new CanvasLayout.NodeLayout(farX, farY));
        layout.frames.add(frame(fx, fy));
        SchemaGraph graph = new SchemaGraph();
        graph.render(new Projection(Arrays.asList(new CanvasNode(NEAR, NodeKind.CLASS, "Pan"),
                new CanvasNode(FAR, NodeKind.CLASS, "Egg")), Collections.<CanvasEdge>emptyList()),
                layout);
        return graph;
    }

    /** Two boxes at (0,0) and (2000,1500), the far one in a frame. */
    private static SchemaGraph twoBoxes() {
        return board(2000, 1500, 1950, 1450);
    }

    private static BufferedImage png(SchemaGraph graph, CanvasExport.Area area, double view,
            double export, Path dir) throws Exception {
        graph.getView().setScale(view);
        File file = dir.resolve(area + "-" + view + "-" + export + ".png").toFile();
        CanvasExport.writePng(graph, file, export, area, null, true, null, null);
        return ImageIO.read(file);
    }

    /** Whether anything but white is drawn inside this part of the picture. */
    private static boolean drawnIn(BufferedImage picture, Rectangle part) {
        for (int y = Math.max(0, part.y); y < Math.min(picture.getHeight(), part.y + part.height);
                y++) {
            for (int x = Math.max(0, part.x);
                    x < Math.min(picture.getWidth(), part.x + part.width); x++) {
                if ((picture.getRGB(x, y) & 0xFFFFFF) != 0xFFFFFF) {
                    return true;
                }
            }
        }
        return false;
    }

    @Test
    void everyBoxIsInThePictureAtAnyZoom(@TempDir Path dir) throws Exception {
        BufferedImage atOne = png(twoBoxes(), CanvasExport.Area.WHOLE_BOARD, 1, 1, dir);
        for (double view : new double[] {0.25, 0.5, 1, 2}) {
            for (double export : new double[] {1, 2}) {
                BufferedImage picture = png(twoBoxes(), CanvasExport.Area.WHOLE_BOARD, view,
                        export, dir);
                String at = "view " + view + ", export " + export + ": " + picture.getWidth()
                        + " x " + picture.getHeight();
                assertEquals(atOne.getWidth() * export, picture.getWidth(), 2, at);
                assertEquals(atOne.getHeight() * export, picture.getHeight(), 2, at);
                // The far box, 160 x 60 at (2000,1500), its border at least.
                Rectangle far = new Rectangle((int) ((2000 + CanvasExport.MARGIN) * export),
                        (int) ((1500 + CanvasExport.MARGIN) * export), (int) (160 * export),
                        (int) (60 * export));
                assertTrue(drawnIn(picture, far), at + ": the far box is not in it");
            }
        }
    }

    @Test
    void theSvgHoldsTheWholeBoardToo(@TempDir Path dir) throws Exception {
        int[] atOne = svgSize(twoBoxes(), 1, dir);
        assertTrue(atOne[0] > 2160 && atOne[1] > 1560, atOne[0] + " x " + atOne[1]);
        for (double view : new double[] {0.25, 0.5, 2}) {
            int[] size = svgSize(twoBoxes(), view, dir);
            assertEquals(atOne[0], size[0], 2, "width at view " + view);
            assertEquals(atOne[1], size[1], 2, "height at view " + view);
        }
    }

    private static int[] svgSize(SchemaGraph graph, double view, Path dir) throws Exception {
        graph.getView().setScale(view);
        File file = dir.resolve("board-" + view + ".svg").toFile();
        CanvasExport.writeSvg(graph, file, CanvasExport.Area.WHOLE_BOARD, null, true, null, null);
        org.w3c.dom.Element root = javax.xml.parsers.DocumentBuilderFactory.newInstance()
                .newDocumentBuilder().parse(file).getDocumentElement();
        return new int[] {leading(root.getAttribute("width")),
            leading(root.getAttribute("height"))};
    }

    private static int leading(String length) {
        StringBuilder digits = new StringBuilder();
        for (char c : length.toCharArray()) {
            if (!Character.isDigit(c)) {
                break;
            }
            digits.append(c);
        }
        return Integer.parseInt(digits.toString());
    }

    /** The selected box, and the frame that holds it: not the rest of the board. */
    @Test
    void theSelectionExportsItsBoxesAndTheirFrame(@TempDir Path dir) throws Exception {
        SchemaGraph graph = twoBoxes();
        graph.setSelectionCell(graph.getCellForId(FAR));

        BufferedImage picture = png(graph, CanvasExport.Area.SELECTION, 1, 1, dir);

        assertTrue(picture.getWidth() >= 300 && picture.getWidth() < 360,
                "the frame's width, with the margin: " + picture.getWidth());
        assertTrue(picture.getHeight() >= 200 && picture.getHeight() < 260,
                "the frame's height, with the margin: " + picture.getHeight());
    }

    /**
     * D18: the two boxes Show only this kept, beside each other; the frame far off held a term
     * now hidden. It is left out, and the picture is the part shown.
     */
    @Test
    void showOnlyNeighboursLeavesEmptyFramesOut(@TempDir Path dir) throws Exception {
        SchemaGraph graph = board(300, 0, 2000, 1500);
        graph.setShowingPart(true);

        BufferedImage shown = png(graph, CanvasExport.Area.WHOLE_BOARD, 1, 1, dir);

        assertTrue(shown.getWidth() < 700, shown.getWidth() + " x " + shown.getHeight());
        graph.setShowingPart(false);
        BufferedImage whole = png(graph, CanvasExport.Area.WHOLE_BOARD, 1, 1, dir);
        assertTrue(whole.getWidth() > 2300, "on the whole board the frame is drawn, empty or not: "
                + whole.getWidth());
    }

    /** A board of classes and a subclass line: its key has no individual, datatype or rule. */
    @Test
    void theKeyListsOnlyWhatIsDrawn() {
        SchemaGraph graph = new SchemaGraph();
        CanvasNode pizza = new CanvasNode("http://example.org/o#Pizza", NodeKind.CLASS, "Pizza");
        CanvasNode food = new CanvasNode("http://example.org/o#Food", NodeKind.CLASS, "Food");
        graph.render(new Projection(Arrays.asList(pizza, food),
                Arrays.asList(new CanvasEdge("sub|a|b", pizza.getId(), food.getId(), "",
                        CanvasEdge.Kind.SUBCLASS))), new CanvasLayout());

        List<String> labels = new ArrayList<String>();
        for (CanvasLegend.Entry entry : CanvasLegend.presentIn(CanvasLegend.entries(), graph,
                CanvasExport.cellsFor(graph, CanvasExport.Area.WHOLE_BOARD, null, true))) {
            labels.add(entry.getLabel());
        }

        assertTrue(labels.contains("Class") && labels.contains("rdfs:subClassOf"),
                labels.toString());
        for (String absent : new String[] {"Individual", "Datatype", "SWRL rule"}) {
            assertFalse(labels.contains(absent), absent + " in " + labels);
        }
    }

    /** The marker rows of the key a board of this one box gets. */
    private static List<String> markersOf(CanvasNode node) {
        SchemaGraph graph = new SchemaGraph();
        graph.render(new Projection(Collections.singletonList(node),
                Collections.<CanvasEdge>emptyList()), new CanvasLayout());
        List<String> markers = new ArrayList<String>();
        for (CanvasLegend.Entry entry : CanvasLegend.presentIn(CanvasLegend.entries(), graph,
                CanvasExport.cellsFor(graph, CanvasExport.Area.WHOLE_BOARD, null, true))) {
            if (entry.getForm() == CanvasLegend.Form.MODIFIER) {
                markers.add(entry.getLabel());
            }
        }
        return markers;
    }

    private static void assertMarker(String marker, CanvasNode node) {
        List<String> markers = markersOf(node);
        assertEquals(1, markers.size(), node.getLabel() + ": " + markers);
        assertTrue(markers.get(0).startsWith(marker), node.getLabel() + ": " + markers);
    }

    /**
     * A marker row is in the key where a box shows its marker. Seen in the egg board's picture
     * (Task 34's probe): "≡ badge ... defined" was in the key with no defined class drawn - its
     * row and the rows' row share the class's style - while a noted, imported or unsatisfiable
     * class, marked by the box's outline or fade rather than by a style of its own, would never
     * have brought its row.
     */
    @Test
    void theKeysMarkersAreThoseItsBoxesShow() {
        String o = "http://example.org/o#";
        assertEquals(Collections.<String>emptyList(),
                markersOf(new CanvasNode(o + "Pan", NodeKind.CLASS, "Pan")), "a plain class");
        assertMarker("≡ badge",
                new CanvasNode(o + "Boiled", NodeKind.CLASS, "≡ boiled egg"));
        assertMarker("name : datatype", new CanvasNode(o + "Egg", NodeKind.CLASS, "egg")
                .withRows(Arrays.asList("mass : decimal [1]")));
        assertMarker("Has an editorial note", new CanvasNode(o + "Raw", NodeKind.CLASS,
                "raw egg", Arrays.asList("Check the boiling time.")));
        assertMarker("Imported term",
                new CanvasNode(o + "Entity", NodeKind.CLASS, "entity").asImported());
        assertMarker("Cannot have instances",
                new CanvasNode(o + "Odd", NodeKind.CLASS, "odd egg", null, true));
    }

    /** The key's namespaces are those of the terms in the picture. */
    @Test
    void theKeysNamespacesAreThoseInThePicture() {
        java.util.Map<String, String> colours = new java.util.LinkedHashMap<String, String>();
        colours.put("http://example.org/egg#", "#2E7D32");
        colours.put("http://purl.obolibrary.org/obo/", "#7E57C2");

        assertEquals(Collections.singletonMap("http://example.org/egg#", "#2E7D32"),
                CanvasLegend.coloursIn(colours, Arrays.asList(NEAR, FAR,
                        SchemaGraph.FRAME_ID_PREFIX + "kitchen")));
    }

    /**
     * Larger than Java can hold - 16,384 px on a side - is refused, nothing written, with the
     * largest scale that fits.
     */
    @Test
    void anImageTooLargeIsRefusedWithTheScaleThatFits(@TempDir Path dir) throws Exception {
        SchemaGraph graph = board(8840, 0, 4000, 0);
        File file = dir.resolve("huge.png").toFile();

        CanvasExport.TooLarge refused = assertThrows(CanvasExport.TooLarge.class,
                () -> CanvasExport.writePng(graph, file, 3, CanvasExport.Area.WHOLE_BOARD, null,
                        true, null, null));

        assertEquals(1.0, refused.getScaleThatFits(), 0.0);
        assertFalse(file.exists(), "nothing written");
        assertTrue(refused.getMessage().contains("1x"), refused.getMessage());
    }

    /**
     * The 1.156.0 review: a picture was let through when it needed no more than half of the most
     * memory Java may ever have, whatever was in use already, and with a key a second image - the
     * picture and the key - is made while the first is held. A picture of 1,000 x 1,000 px is
     * 1,001 x 1,001 x 4 bytes, 4,008,004.
     */
    @Test
    void aPictureMustFitInTheMemoryFreeNowTwiceWithAKey() {
        assertTrue(CanvasExport.fits(1000, 1000, 1, 5_000_000L));
        assertFalse(CanvasExport.fits(1000, 1000, 1, 3_000_000L), "more than is free now");
        assertFalse(CanvasExport.fits(1000, 1000, 2, 5_000_000L), "with a key it is made twice");
        assertTrue(CanvasExport.fits(1000, 1000, 2, 9_000_000L));
        assertFalse(CanvasExport.fits(20_000, 10, 1, Long.MAX_VALUE),
                "still no more than Java can hold on a side");
    }

    /** Java running out of memory while drawing is the export's refusal, not a silent end. */
    @Test
    void runningOutOfMemoryWhileDrawingIsSaidAsTooLarge() {
        // Caught here, not by assertThrows: JUnit rethrows an OutOfMemoryError as unrecoverable,
        // which ends the whole run rather than failing this test.
        Throwable thrown = null;
        try {
            CanvasExport.drawn(() -> {
                throw new OutOfMemoryError("Java heap space");
            }, 3, new com.mxgraph.util.mxRectangle(0, 0, 6000, 4000));
        } catch (Throwable any) {
            thrown = any;
        }

        assertTrue(thrown instanceof CanvasExport.TooLarge, "said as too large, not: " + thrown);
        CanvasExport.TooLarge refused = (CanvasExport.TooLarge) thrown;
        assertTrue(refused.getMessage().contains("memory"), refused.getMessage());
        assertTrue(refused.getScaleThatFits() < 3, "a lower resolution is offered, or none: "
                + refused.getMessage());
    }

    /**
     * The 1.156.0 review: The selection with only a line selected drew no box, and wrote a
     * picture of one white pixel without a word. Nothing is drawn, and the board says so first.
     */
    @Test
    void aSelectionWithNoBoxInItDrawsNothing() {
        CanvasLayout layout = new CanvasLayout();
        layout.nodes.put(NEAR, new CanvasLayout.NodeLayout(0, 0));
        layout.nodes.put(FAR, new CanvasLayout.NodeLayout(400, 0));
        SchemaGraph graph = new SchemaGraph();
        graph.render(new Projection(Arrays.asList(new CanvasNode(NEAR, NodeKind.CLASS, "Pan"),
                new CanvasNode(FAR, NodeKind.CLASS, "Egg")), Collections.singletonList(
                        new CanvasEdge("pan-egg", NEAR, FAR, "", CanvasEdge.Kind.SUBCLASS))),
                layout);
        Object[] lines = graph.getChildEdges(graph.getDefaultParent());
        assertEquals(1, lines.length, "the board has its line");

        graph.setSelectionCells(lines);
        assertTrue(CanvasExport.drawsNothing(graph, CanvasExport.Area.SELECTION, null, true),
                "a line alone draws nothing");

        graph.setSelectionCell(graph.getCellForId(FAR));
        assertFalse(CanvasExport.drawsNothing(graph, CanvasExport.Area.SELECTION, null, true));
        assertFalse(CanvasExport.drawsNothing(graph, CanvasExport.Area.WHOLE_BOARD, null, true));
    }

    /**
     * The release's hand check on Linux: that message came up as one line 1,302 px wide, past the
     * edge of a 1,280 px screen. It wraps, as the export's other refusal does.
     */
    @Test
    void theMessageForASelectionThatDrawsNothingFitsTheScreen() {
        String said = CanvasExport.nothingToDrawMessage();

        assertTrue(said.contains("The selection holds no box to draw"), said);
        int width = new javax.swing.JLabel(said).getPreferredSize().width;
        assertTrue(width <= 600, width + " px");
    }
}

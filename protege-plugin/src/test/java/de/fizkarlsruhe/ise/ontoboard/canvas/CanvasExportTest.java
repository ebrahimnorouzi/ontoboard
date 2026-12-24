package de.fizkarlsruhe.ise.ontoboard.canvas;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.layout.CanvasLayout;
import de.fizkarlsruhe.ise.ontoboard.model.CanvasNode;
import de.fizkarlsruhe.ise.ontoboard.model.NodeKind;
import de.fizkarlsruhe.ise.ontoboard.model.Projection;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CanvasExportTest {

    private static SchemaGraph oneNodeGraph() {
        SchemaGraph graph = new SchemaGraph();
        graph.render(new Projection(
                Collections.singletonList(new CanvasNode(
                        "http://example.org/tiny#Person", NodeKind.CLASS, "Person")),
                Collections.emptyList()), new CanvasLayout());
        return graph;
    }

    @Test
    void writesANonEmptyPng(@TempDir Path dir) throws Exception {
        File png = dir.resolve("diagram.png").toFile();
        CanvasExport.writePng(oneNodeGraph(), png);
        assertTrue(png.length() > 0, "PNG should not be empty");
    }

    /**
     * A PNG of a board on Cards has the soft shadows the board has (1.159.0, the look phase): it is
     * drawn by the board's own canvas, and its picture takes in the shadow's reach.
     */
    @Test
    void aCardsPngHasTheShadowsTheBoardHas(@TempDir Path dir) throws Exception {
        File png = dir.resolve("cards.png").toFile();
        CanvasExport.writePng(oneNodeGraph(), png);
        BufferedImage image = ImageIO.read(png);
        int x = image.getWidth() / 2;
        // The box's bottom edge: the lowest dark pixel down the middle. Below it, the shadow.
        int bottom = -1;
        for (int y = image.getHeight() - 1; y >= 0 && bottom < 0; y--) {
            java.awt.Color at = new java.awt.Color(image.getRGB(x, y));
            if (at.getRed() * 0.299 + at.getGreen() * 0.587 + at.getBlue() * 0.114 < 150) {
                bottom = y;
            }
        }
        java.util.Set<Integer> below = new java.util.LinkedHashSet<Integer>();
        for (int y = bottom + 2; bottom >= 0 && y < Math.min(image.getHeight(), bottom + 10); y++) {
            int rgb = image.getRGB(x, y) & 0xFFFFFF;
            if (rgb != 0xFFFFFF) {
                below.add(rgb);
            }
        }
        assertTrue(bottom >= 0 && below.size() >= 4, "below the box, " + (image.getHeight() - 1
                - bottom) + " px to the picture's edge, the shadow the board draws: "
                + BoardCanvasTest.hex(below));
    }

    /**
     * A class drawn UML-like (1.155.0) holds its rows in the SVG too, as text a reader can select
     * and search, under a rule, inside its box.
     */
    @Test
    void anSvgCarriesAClassBoxsRowsAsText(@TempDir Path dir) throws Exception {
        SchemaGraph graph = new SchemaGraph();
        graph.render(new Projection(
                Collections.singletonList(new CanvasNode("http://example.org/tiny#Person", NodeKind.CLASS,
                        "Person").withRows(java.util.Arrays.asList("age : integer [0..1]", "key: id"))),
                Collections.emptyList()), new CanvasLayout());
        File svg = dir.resolve("rows.svg").toFile();

        CanvasExport.writeSvg(graph, svg);

        org.w3c.dom.Document document = javax.xml.parsers.DocumentBuilderFactory.newInstance()
                .newDocumentBuilder().parse(svg);
        java.util.List<String> texts = new java.util.ArrayList<String>();
        org.w3c.dom.NodeList elements = document.getElementsByTagName("text");
        for (int i = 0; i < elements.getLength(); i++) {
            texts.add(elements.item(i).getTextContent());
        }
        assertTrue(texts.contains("age : integer [0..1]") && texts.contains("key: id"), texts.toString());
        assertTrue(new String(Files.readAllBytes(svg.toPath()), StandardCharsets.UTF_8)
                .contains("class=\"" + RowsSvgCanvas.RULE + "\""), "a rule under the name");
    }

    /**
     * 1.160.0, M7: in an SVG too, a faded box over a frame is painted on the canvas's colour
     * first, as on the board; one on the canvas is not.
     */
    @Test
    void anSvgPaintsAFadedBoxInAFrameOnTheCanvasColour(@TempDir Path dir) throws Exception {
        SchemaGraph graph = new SchemaGraph();
        graph.useLook(BoardLook.defaults().with(BoardLook.STYLE, "cards"));
        Object parent = graph.getDefaultParent();
        graph.insertVertex(parent, SchemaGraph.FRAME_ID_PREFIX + "f", "", 200, 40, 180, 320,
                SchemaStyles.FRAME);
        graph.insertVertex(parent, "http://example.org/a", "a", 20, 100, 140, 50,
                SchemaStyles.IMPORTED);
        graph.insertVertex(parent, "http://example.org/b", "b", 220, 100, 140, 50,
                SchemaStyles.IMPORTED);
        File svg = dir.resolve("framed.svg").toFile();

        CanvasExport.writeSvg(graph, svg);

        org.w3c.dom.NodeList paths = javax.xml.parsers.DocumentBuilderFactory.newInstance()
                .newDocumentBuilder().parse(svg).getElementsByTagName("path");
        int under = 0;
        for (int i = 0; i < paths.getLength(); i++) {
            org.w3c.dom.Element path = (org.w3c.dom.Element) paths.item(i);
            if (SchemaStyles.CANVAS_BACKGROUND.equalsIgnoreCase(path.getAttribute("fill"))
                    && "none".equals(path.getAttribute("stroke"))) {
                under++;
            }
        }
        assertTrue(under == 1, "one box painted on the canvas's colour, the framed one: " + under);
    }

    @Test
    void writesSvgContainingTheNodeLabel(@TempDir Path dir) throws Exception {
        File svg = dir.resolve("diagram.svg").toFile();
        CanvasExport.writeSvg(oneNodeGraph(), svg);

        String content = new String(Files.readAllBytes(svg.toPath()), StandardCharsets.UTF_8);
        assertTrue(content.contains("<svg"), "expected an SVG root element");
        assertTrue(content.contains("Person"), "expected the node label in the SVG");
    }

    /**
     * {@code mxCellRenderer.createBufferedImage} returns {@code null} for a graph with no
     * cells, since there are no bounds to render - the only case
     * {@link CanvasExport#writePng}'s null check exists to handle. Without a test that
     * actually exercises an empty graph, deleting that check would still pass every other
     * test here while leaving a user who clicks "Export PNG" on an empty canvas with an
     * NPE. Reading the bytes back with {@code ImageIO} (not just checking the file's
     * length) also catches a corrupt-but-non-empty file.
     */
    @Test
    void writesAReadablePngForAnEmptyGraph(@TempDir Path dir) throws Exception {
        File png = dir.resolve("empty.png").toFile();
        CanvasExport.writePng(new SchemaGraph(), png);

        assertTrue(png.length() > 0, "PNG for an empty graph should not be empty");
        BufferedImage image = ImageIO.read(png);
        assertNotNull(image, "PNG bytes for an empty graph must decode as a real image");
    }

    /**
     * Mirrors {@link #writesAReadablePngForAnEmptyGraph} for the SVG side:
     * {@code mxCellRenderer.createSvgDocument} returns {@code null} for an empty graph, and
     * {@link CanvasExport#writeSvg} falls back to a literal {@code <svg/>} document. Only
     * an empty-graph test can exercise that fallback branch.
     */
    @Test
    void writesSvgFallbackRootForAnEmptyGraph(@TempDir Path dir) throws Exception {
        File svg = dir.resolve("empty.svg").toFile();
        CanvasExport.writeSvg(new SchemaGraph(), svg);

        String content = new String(Files.readAllBytes(svg.toPath()), StandardCharsets.UTF_8);
        assertTrue(content.contains("<svg"), "expected an SVG root element even for an empty graph");
    }
}

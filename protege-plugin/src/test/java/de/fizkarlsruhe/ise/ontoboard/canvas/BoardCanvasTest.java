package de.fizkarlsruhe.ise.ontoboard.canvas;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mxgraph.model.mxGraphModel;
import com.mxgraph.swing.handler.mxCellHandler;
import com.mxgraph.swing.handler.mxRubberband;
import com.mxgraph.util.mxCellRenderer;
import com.mxgraph.util.mxConstants;
import com.mxgraph.util.mxEvent;
import com.mxgraph.util.mxRectangle;
import com.mxgraph.view.mxStylesheet;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * The board's own canvas (1.159.0, the look phase), in pixels: a box on Cards lifts off the board
 * with a soft shadow, which never shows through its own fill, with the same corner whatever its
 * size; a frame is a white panel and a sticky note has no outline. Drawn at 100% over a fixed area
 * from 0,0, so a pixel's place is its place on the board.
 */
class BoardCanvasTest {

    private static final int CANVAS =
            Color.decode(SchemaStyles.CANVAS_BACKGROUND).getRGB() & 0xFFFFFF;

    /** A board in {@code style} with one box of {@code kind}, its top left corner at 100,100. */
    private static SchemaGraph board(String style, String kind, double w, double h) {
        return board(style, kind, w, h, sheet -> { });
    }

    private static SchemaGraph board(String style, String kind, double w, double h,
            Consumer<mxStylesheet> change) {
        SchemaGraph graph = new SchemaGraph();
        graph.useLook(BoardLook.defaults().with(BoardLook.STYLE, style));
        change.accept(graph.getStylesheet());
        graph.insertVertex(graph.getDefaultParent(), "http://example.org/a", "a", 100, 100, w, h,
                kind);
        return graph;
    }

    /** The board as its canvas draws it at 100%: 400 x 400 px from 0,0, on the canvas's colour. */
    static BufferedImage drawn(SchemaGraph graph) {
        return mxCellRenderer.createBufferedImage(graph, null, 1,
                Color.decode(SchemaStyles.CANVAS_BACKGROUND), true,
                new mxRectangle(0, 0, 400, 400), new BoardCanvas());
    }

    /** The colours other than the canvas's in the 8 px from {@code y} down, at {@code x}. */
    static Set<Integer> shades(BufferedImage image, int x, int y) {
        Set<Integer> shades = new LinkedHashSet<Integer>();
        for (int i = 0; i < 8; i++) {
            int rgb = image.getRGB(x, y + i) & 0xFFFFFF;
            if (rgb != CANVAS) {
                shades.add(rgb);
            }
        }
        return shades;
    }

    static String hex(int rgb) {
        return String.format(Locale.ROOT, "%06X", rgb & 0xFFFFFF);
    }

    static String hex(Set<Integer> shades) {
        List<String> said = new ArrayList<String>();
        for (int rgb : shades) {
            said.add(hex(rgb));
        }
        return said.toString();
    }

    /** The first pixel from x0,y0 to x1,y1 at which two pictures differ; null where none does. */
    private static String firstDifference(BufferedImage a, BufferedImage b, int x0, int y0,
            int x1, int y1) {
        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x++) {
                if ((a.getRGB(x, y) & 0xFFFFFF) != (b.getRGB(x, y) & 0xFFFFFF)) {
                    return x + "," + y + ": " + hex(a.getRGB(x, y)) + " against "
                            + hex(b.getRGB(x, y));
                }
            }
        }
        return null;
    }

    /** The pixels of row {@code y} from {@code x0} to {@code x1}. */
    private static String row(BufferedImage image, int y, int x0, int x1) {
        List<String> said = new ArrayList<String>();
        for (int x = x0; x <= x1; x++) {
            said.add(hex(image.getRGB(x, y)));
        }
        return said.toString();
    }

    private static boolean contains(mxRectangle outer, mxRectangle inner) {
        return outer.getX() <= inner.getX() && outer.getY() <= inner.getY()
                && outer.getX() + outer.getWidth() >= inner.getX() + inner.getWidth()
                && outer.getY() + outer.getHeight() >= inner.getY() + inner.getHeight();
    }

    /**
     * Below a box on Cards, a shadow that fades over several shades; on Classic, JGraphX's flat copy
     * 2 px down, one shade.
     */
    @Test
    void aCardsBoxHasASoftShadow() {
        Set<Integer> cards = shades(drawn(board("cards", SchemaStyles.CLASS, 160, 60)), 180, 161);
        Set<Integer> classic = shades(drawn(board("classic", SchemaStyles.CLASS, 160, 60)), 180,
                161);
        assertAll(
                () -> assertTrue(cards.size() >= 4,
                        "below a box on Cards, a shadow that fades: " + hex(cards)),
                () -> assertEquals(1, classic.size(),
                        "below a box on Classic, one flat copy: " + hex(classic)));
    }

    /**
     * An imported term's box is drawn faded, and a shadow under it would show through its fill -
     * why 1.135.0 made the shadow pale. The soft shadow is painted outside the outline only: inside,
     * the box is drawn as if it had no shadow at all. Looked at 2 px and more inside the outline,
     * its 10 px corners left out: just outside a corner, the shadow belongs.
     */
    @Test
    void noShadowShowsThroughAFadedBox() {
        BufferedImage shadowed = drawn(board("cards", SchemaStyles.IMPORTED, 160, 60));
        BufferedImage plain = drawn(board("cards", SchemaStyles.IMPORTED, 160, 60,
                sheet -> sheet.getStyles().get(SchemaStyles.IMPORTED)
                        .remove(SchemaStyles.SOFT_SHADOW)));
        assertAll(
                () -> assertNull(firstDifference(shadowed, plain, 102, 112, 258, 148),
                        "inside the imported box, side to side, only its own fill"),
                () -> assertNull(firstDifference(shadowed, plain, 112, 102, 248, 158),
                        "and top to bottom"));
    }

    /**
     * A box 48 px high and one 160 px high have the same corner, where JGraphX rounds a corner by
     * a share of the box: 5 px and 19 px with Classic's 12%.
     */
    @Test
    void everyBoxHasTheSameCorner() {
        BufferedImage low = drawn(board("cards", SchemaStyles.CLASS, 160, 48));
        BufferedImage tall = drawn(board("cards", SchemaStyles.CLASS, 160, 160));
        assertNull(firstDifference(low, tall, 90, 90, 118, 116),
                "the top left corners differ; their top edges: " + row(low, 101, 98, 112)
                        + " and " + row(tall, 101, 98, 112));
    }

    /**
     * Moving a box repaints where its shadow was and where it is now: the board's view counts the
     * shadow in a box's bounds, as JGraphX counts its own shadow only to the right and below.
     */
    @Test
    void aDraggedBoxLeavesNoShadowBehind() {
        SchemaGraph graph = board("cards", SchemaStyles.CLASS, 160, 60);
        Object box = graph.getModel().getChildAt(graph.getDefaultParent(), 0);
        mxRectangle before = BoardCanvas.around(graph.getView().getState(box), 1);
        List<mxRectangle> repainted = new ArrayList<mxRectangle>();
        graph.addListener(mxEvent.REPAINT, (sender, event) -> {
            Object region = event.getProperty("region");
            if (region instanceof mxRectangle) {
                repainted.add(new mxRectangle((mxRectangle) region));
            }
        });

        graph.moveCells(new Object[] {box}, 200, 0);

        mxRectangle after = BoardCanvas.around(graph.getView().getState(box), 1);
        mxRectangle dirty = null;
        for (mxRectangle region : repainted) {
            if (dirty == null) {
                dirty = new mxRectangle(region);
            } else {
                dirty.add(region);
            }
        }
        mxRectangle seen = dirty;
        assertAll(
                () -> assertTrue(seen != null && contains(seen, before),
                        "repainted where the shadow was, " + before + ": " + seen),
                () -> assertTrue(seen != null && contains(seen, after),
                        "and where it is now, " + after + ": " + seen));
    }

    /** A frame on Cards is a white panel with a solid outline, as a whiteboard's frames are. */
    @Test
    void aFrameIsAWhitePanel() {
        SchemaGraph graph = new SchemaGraph();
        graph.useLook(BoardLook.defaults());
        graph.insertVertex(graph.getDefaultParent(), SchemaGraph.FRAME_ID_PREFIX + "f", "A frame",
                50, 50, 300, 300, SchemaStyles.FRAME);
        BufferedImage image = drawn(graph);
        int gap = -1;
        for (int y = 80; y < 330 && gap < 0; y++) {
            int rgb = image.getRGB(50, y) & 0xFFFFFF;
            if (rgb == CANVAS || rgb == 0xFFFFFF) {
                gap = y;
            }
        }
        int gapAt = gap;
        assertAll(
                () -> assertEquals("FFFFFF", hex(image.getRGB(200, 250)), "white inside"),
                () -> assertEquals(-1, gapAt, "a solid outline down its left side"));
    }

    /**
     * 1.160.0, M7: an imported box inside a frame looks as one on the canvas - its fade lands on
     * the canvas's grey, not on the frame's white panel, where it read nearly white.
     */
    @Test
    void anImportedBoxInAFrameLooksAsOnTheCanvas() {
        SchemaGraph graph = new SchemaGraph();
        graph.useLook(BoardLook.defaults().with(BoardLook.STYLE, "cards"));
        Object parent = graph.getDefaultParent();
        graph.insertVertex(parent, SchemaGraph.FRAME_ID_PREFIX + "f", "", 200, 40, 180, 320,
                SchemaStyles.FRAME);
        graph.insertVertex(parent, "http://example.org/a", "", 20, 100, 140, 50,
                SchemaStyles.IMPORTED);
        graph.insertVertex(parent, "http://example.org/b", "", 220, 100, 140, 50,
                SchemaStyles.IMPORTED);
        BufferedImage image = drawn(graph);
        Color outside = new Color(image.getRGB(90, 125));
        Color inside = new Color(image.getRGB(290, 125));
        int apart = Math.max(Math.abs(outside.getRed() - inside.getRed()), Math.max(
                Math.abs(outside.getGreen() - inside.getGreen()),
                Math.abs(outside.getBlue() - inside.getBlue())));

        assertTrue(apart <= 2, "on the canvas " + hex(outside.getRGB()) + ", in the frame "
                + hex(inside.getRGB()));
        assertEquals("FFFFFF", hex(image.getRGB(290, 300)), "the frame is white round it");
    }

    /** A sticky note on Cards has no outline, and lifts off the board as a box does. */
    @Test
    void aStickyNoteHasNoOutlineAndASoftShadow() {
        BufferedImage note = drawn(board("cards", SchemaStyles.STICKY_NOTE, 160, 60));
        Set<Integer> below = shades(note, 180, 161);
        assertAll(
                () -> assertEquals(hex(note.getRGB(104, 150)), hex(note.getRGB(100, 150)),
                        "its edge is its fill: no outline"),
                () -> assertTrue(below.size() >= 4, "and a soft shadow below it: " + hex(below)));
    }

    /** The board in Protégé is painted by this canvas, so it draws what the style asks. */
    @Test
    void theBoardIsPaintedByItsCanvas() {
        assertTrue(new CollaborativeGraphComponent(new SchemaGraph()).getCanvas()
                instanceof BoardCanvas);
    }

    /** A frame in {@code style} with two classes in it, the second below, its subclass line up. */
    private static SchemaGraph framed(String style) {
        SchemaGraph graph = new SchemaGraph();
        graph.useLook(BoardLook.defaults().with(BoardLook.STYLE, style));
        Object parent = graph.getDefaultParent();
        graph.insertVertex(parent, "frame-1", "Toppings", 40, 40, 320, 300, SchemaStyles.FRAME);
        Object a = graph.insertVertex(parent, "http://example.org/a", "a", 80, 100, 160, 40,
                SchemaStyles.CLASS);
        Object b = graph.insertVertex(parent, "http://example.org/b", "b", 80, 240, 160, 40,
                SchemaStyles.CLASS);
        graph.insertEdge(parent, "sub|b|a", "", b, a, SchemaStyles.SUBCLASS);
        return graph;
    }

    /** The darkest pixel's luminance in row {@code y} from {@code x0} to {@code x1}, 0-255. */
    private static int darkest(BufferedImage image, int y, int x0, int x1) {
        int least = 255;
        for (int x = x0; x <= x1; x++) {
            Color c = new Color(image.getRGB(x, y));
            least = Math.min(least, (int) (0.299 * c.getRed() + 0.587 * c.getGreen()
                    + 0.114 * c.getBlue()));
        }
        return least;
    }

    /**
     * A line inside a frame is drawn over it (1.159.0; L5's pictures found it): on Cards a frame
     * is a white panel, and the board draws its lines before its boxes - a frame among them - so
     * the frame's fill hid every line inside it, on the board and in a picture of it alike.
     */
    @Test
    void aLineInsideAFrameIsDrawnOverIt() {
        SchemaGraph graph = framed("cards");
        BufferedImage picture = drawn(graph);
        CollaborativeGraphComponent board = new CollaborativeGraphComponent(graph);
        javax.swing.JComponent control = board.getGraphControl();
        control.setBounds(0, 0, 400, 400);
        BufferedImage onBoard = new BufferedImage(400, 400, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = onBoard.createGraphics();
        g.setColor(new Color(CANVAS));
        g.fillRect(0, 0, 400, 400);
        control.paint(g);
        g.dispose();
        // The line runs up from b's top (y 240) to a's bottom (y 140), at x 160.
        assertAll(
                () -> assertTrue(darkest(picture, 190, 156, 164) < 128,
                        "in a picture, the line over the frame: " + row(picture, 190, 156, 164)),
                () -> assertTrue(darkest(onBoard, 190, 156, 164) < 128,
                        "on the board: " + row(onBoard, 190, 156, 164)));
    }

    /** Two classes side by side in {@code style}, joined by a property line with a label. */
    private static SchemaGraph joined(String style) {
        SchemaGraph graph = new SchemaGraph();
        graph.useLook(BoardLook.defaults().with(BoardLook.STYLE, style));
        Object parent = graph.getDefaultParent();
        Object a = graph.insertVertex(parent, "http://example.org/a", "a", 20, 160, 100, 40,
                SchemaStyles.CLASS);
        Object b = graph.insertVertex(parent, "http://example.org/b", "b", 280, 160, 100, 40,
                SchemaStyles.CLASS);
        graph.insertEdge(parent, "http://example.org/p", "has part", a, b,
                SchemaStyles.OBJECT_PROPERTY);
        return graph;
    }

    /** Where the board draws the chip of the line {@link #joined} draws: its label's bounds. */
    private static Rectangle chipOf(SchemaGraph graph) {
        Object line = ((mxGraphModel) graph.getModel()).getCell("http://example.org/p");
        return graph.getView().getState(line).getLabelBounds().getRectangle();
    }

    /**
     * On Cards a line's label sits on a rounded chip: the corner of its bounds is the canvas,
     * where Classic's square chip covers it. The middle of the chip's top edge is drawn in both,
     * so the corner looked at is the chip's.
     */
    @Test
    void aLineLabelSitsOnARoundChip() {
        SchemaGraph cards = joined("cards");
        SchemaGraph classic = joined("classic");
        BufferedImage round = drawn(cards);
        BufferedImage square = drawn(classic);
        Rectangle chip = chipOf(cards);
        assertAll(
                () -> assertEquals(chip, chipOf(classic), "one chip, in the same place in both"),
                () -> assertTrue(chip.height > 0 && chip.width > chip.height,
                        "a label's chip: " + chip),
                () -> assertTrue((round.getRGB(chip.x + chip.width / 2, chip.y) & 0xFFFFFF)
                        != CANVAS, "the chip's top edge is drawn on Cards"),
                () -> assertEquals(hex(CANVAS), hex(round.getRGB(chip.x, chip.y)),
                        "Cards: the chip's corner is the canvas"),
                () -> assertTrue((square.getRGB(chip.x, chip.y) & 0xFFFFFF) != CANVAS,
                        "Classic: the square chip covers its corner"));
    }

    /**
     * A selected box has a solid blue outline and white handles ringed in blue, in both styles,
     * and the rubber band is that blue, faint. JGraphX's: a dashed green outline, green handles
     * ringed in black, a light blue band.
     */
    @Test
    void theSelectionIsSolidBlue() {
        String blue = hex(Color.decode(SchemaStyles.SELECTION).getRGB());
        int half = mxConstants.HANDLE_SIZE / 2;
        List<Executable> checks = new ArrayList<Executable>();
        for (String style : new String[] {"cards", "classic"}) {
            SchemaGraph graph = board(style, SchemaStyles.CLASS, 160, 60);
            Object box = graph.getModel().getChildAt(graph.getDefaultParent(), 0);
            CollaborativeGraphComponent board = new CollaborativeGraphComponent(graph);
            graph.setSelectionCell(box);
            board.getSelectionCellsHandler().refresh();
            mxCellHandler handler = board.getSelectionCellsHandler().getHandler(box);
            BufferedImage image = new BufferedImage(400, 400, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = image.createGraphics();
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, 400, 400);
            handler.paint(g);
            g.dispose();
            Rectangle at = graph.getView().getState(box).getRectangle();
            // The top edge from the corner's handle to the middle's: every pixel the outline's.
            // On Cards it starts after the rounded corner, which the outline follows (1.160.0,
            // M8).
            int from = at.x + Math.max(half + 2,
                    "cards".equals(style) ? SchemaStyles.CARD_CORNER + 1 : 0);
            Set<String> edge = new LinkedHashSet<String>();
            for (int x = from; x <= at.x + at.width / 2 - half - 2; x++) {
                edge.add(hex(image.getRGB(x, at.y)));
            }
            mxRubberband band = new mxRubberband(board);
            checks.add(() -> assertEquals("[" + blue + "]", edge.toString(),
                    style + ": the outline is solid blue"));
            checks.add(() -> assertEquals("FFFFFF", hex(image.getRGB(at.x, at.y)),
                    style + ": a handle is white"));
            checks.add(() -> assertEquals(blue, hex(image.getRGB(at.x - half, at.y - half)),
                    style + ": ringed in blue"));
            checks.add(() -> assertEquals(blue, hex(band.getBorderColor().getRGB()),
                    style + ": the rubber band's edge"));
            checks.add(() -> assertEquals(blue, hex(band.getFillColor().getRGB()),
                    style + ": and its fill"));
            checks.add(() -> assertTrue(band.getFillColor().getAlpha() > 0
                    && band.getFillColor().getAlpha() <= 0x33,
                    style + ": faint: " + band.getFillColor().getAlpha()));
        }
        assertAll(checks);
    }
}

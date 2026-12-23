package de.fizkarlsruhe.ise.ontoboard.canvas;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mxgraph.util.mxCellRenderer;
import com.mxgraph.util.mxEvent;
import com.mxgraph.util.mxRectangle;
import com.mxgraph.view.mxStylesheet;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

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
}

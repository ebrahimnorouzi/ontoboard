package de.fizkarlsruhe.ise.ontoboard.canvas;

import com.mxgraph.util.mxCellRenderer;
import com.mxgraph.util.mxXmlUtils;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Locale;
import javax.imageio.ImageIO;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/**
 * PNG and SVG export of the current diagram, with its key.
 *
 * <p><b>The key travels with the picture now, and until 1.78.0 it did not.</b> An exported
 * diagram carried no legend and no prefix colours, so the two things a reader needs in order to
 * decode it - what a dashed arrow means, what a term's outline colour says about its namespace -
 * stayed behind in Protégé with the person who made it. The canvas has drawn both since 1.53.0
 * and 1.63.0; the export never saw them, because {@code mxCellRenderer} renders the graph model
 * and neither the legend nor the prefix key is in the graph model.
 *
 * <p>That is the same reason note badges, peer cursors and alignment guides do not appear in an
 * export, and for those it is the right answer - they are transient, or they belong to a
 * session. A key is not transient. It is the part of the diagram that makes the rest of it
 * mean something.
 *
 * <p><b>Every line the board shows is in the picture, routed.</b> A click on a class many lines
 * meet routes what it shows for a moment and the rest a slice at a time, and a line is not drawn
 * until it is routed - so a picture taken in that moment left out the lines still waiting: 14 of
 * the 19 a click showed (1.135.1 review). Both formats finish that routing first, on the calling
 * thread, with {@link SchemaGraph#routeWaitingLinesNow}.
 */
public final class CanvasExport {

    private static final double SCALE = 1.0;
    private static final Color BACKGROUND = Color.WHITE;

    /**
     * Breathing room around the diagram, in graph units.
     *
     * <p>Without it the image is sized to the graph bounds exactly, and a node sitting at the
     * leftmost or topmost position has its border drawn half outside the picture. Measured on
     * the rendered design proof before this existed: column x=0 carried 101 non-background
     * pixels, rising to 331 by x=3 - a node outline running off the edge of the file.
     *
     * <p>Eight units rather than two, because the stroke is not the only thing at the boundary:
     * a selected node is drawn with a wider outline, and a frame's dashed border sits outside
     * the shape it encloses.
     */
    static final double MARGIN = 8;

    /** How wide the key is drawn when the diagram is narrower than it needs. */
    private static final int MINIMUM_KEY_WIDTH = 420;

    private CanvasExport() {
    }

    /** What a picture shows (H5, 1.156.0). */
    public enum Area {
        /** Everything on the board; under Show only this, the part shown. */
        WHOLE_BOARD,
        /** The part of the board in the window now. */
        SHOWN_NOW,
        /** The selected boxes, the lines between them, and the frames that hold them. */
        SELECTION
    }

    /** A picture larger than Java can hold, refused with the largest scale that fits. */
    public static final class TooLarge extends IOException {
        private static final long serialVersionUID = 1L;
        private final double fits;

        TooLarge(String message, double fits) {
            super(message);
            this.fits = fits;
        }

        /** The largest of the export's scales that fits, or 0 when even screen size does not. */
        public double getScaleThatFits() {
            return fits;
        }
    }

    /**
     * Writes a PNG of {@code area} at {@code scale}, with the key of what it draws (H5, 1.156.0).
     *
     * @param shown the window's rectangle on the board as it is drawn now, for
     *              {@link Area#SHOWN_NOW}; null otherwise
     * @param notes whether the board's sticky notes are in the picture
     * @param entries the shape and line key, kept to the rows the picture draws; null for none
     * @param namespaces the prefix colours, or null for none
     * @throws TooLarge when the picture is larger than Java can hold, before anything is written
     */
    public static void writePng(SchemaGraph graph, File target, double scale, Area area,
            java.awt.Rectangle shown, boolean notes, List<CanvasLegend.Entry> entries,
            List<CanvasLegend.Namespace> namespaces) throws IOException {
        if (scale <= 0) {
            throw new IllegalArgumentException("export scale must be positive, got " + scale);
        }
        // Every line shown, routed, and the bounds framed round them: see the class comment.
        graph.routeWaitingLinesNow();
        final Object[] cells = cellsFor(graph, area, shown, notes);
        final com.mxgraph.util.mxRectangle clip = areaAtScale(graph, area, scale, shown, cells);
        // With a key, the picture and the picture with its key are held at once.
        refuseTooLarge(clip, scale, entries != null || namespaces != null ? 2 : 1);
        // Drawn by the board's own canvas (1.159.0), so a picture has the soft shadows the board
        // has on Cards; on Classic it draws what JGraphX's draws.
        BufferedImage drawnDiagram = clip == null ? null : drawn(() -> graph.drawingOnly(
                java.util.Arrays.asList(cells), () -> mxCellRenderer.createBufferedImage(
                        graph, null, scale, BACKGROUND, true, clip, new BoardCanvas())), scale,
                clip);
        if (drawnDiagram == null) {
            // An empty graph has no bounds; emit a 1x1 rather than a corrupt file.
            drawnDiagram = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);
            drawnDiagram.setRGB(0, 0, BACKGROUND.getRGB());
        }
        final BufferedImage diagram = drawnDiagram;

        final LegendLayout.Key key = LegendLayout.of(
                entries == null ? null : CanvasLegend.presentIn(entries, graph, cells),
                namespaces, keyWidthFor(diagram.getWidth(), scale));
        ImageIO.write(key.isEmpty() ? diagram
                : drawn(() -> withKeyBeneath(diagram, key, scale), scale, clip), "PNG", target);
    }

    /** Writes an SVG of {@code area}, with the key of what it draws (H5, 1.156.0). */
    public static void writeSvg(SchemaGraph graph, File target, Area area,
            java.awt.Rectangle shown, boolean notes, List<CanvasLegend.Entry> entries,
            List<CanvasLegend.Namespace> namespaces) throws IOException {
        // Every line shown, routed, and the bounds framed round them: see the class comment.
        graph.routeWaitingLinesNow();
        Object[] cells = cellsFor(graph, area, shown, notes);
        svgOf(graph, target, cells, areaAtScale(graph, area, SCALE, shown, cells),
                entries == null ? null : CanvasLegend.presentIn(entries, graph, cells),
                namespaces);
    }

    /**
     * The cells a picture of {@code area} draws, in the board's order: frames behind (H5, D18).
     *
     * <ul>
     *   <li>The whole board: every box and line, and every frame - but under Show only this, only
     *       the frames that hold a term shown: the rest held terms now hidden (D18).</li>
     *   <li>What is shown now: those of them the window's rectangle touches.</li>
     *   <li>The selection: the selected boxes, the boxes a selected frame holds, the frames that
     *       hold any of them, and the lines between them.</li>
     * </ul>
     * A line is drawn where both of its ends are; sticky notes as {@code notes} says.
     */
    public static Object[] cellsFor(SchemaGraph graph, Area area, java.awt.Rectangle shown,
            boolean notes) {
        com.mxgraph.model.mxIGraphModel model = graph.getModel();
        Object[] all = graph.getChildCells(graph.getDefaultParent());
        List<Object> frames = new java.util.ArrayList<Object>();
        List<Object> boxes = new java.util.ArrayList<Object>();
        for (Object cell : all) {
            if (!model.isVertex(cell)) {
                continue;
            }
            String id = graph.getIdForCell(cell);
            if (id != null && id.startsWith(SchemaGraph.FRAME_ID_PREFIX)) {
                frames.add(cell);
            } else if (notes || id == null || !id.startsWith(SchemaGraph.NOTE_ID_PREFIX)) {
                boxes.add(cell);
            }
        }
        if (area == Area.SELECTION) {
            java.util.Set<Object> selected = new java.util.HashSet<Object>(
                    java.util.Arrays.asList(graph.getSelectionCells()));
            List<Object> chosenFrames = new java.util.ArrayList<Object>();
            for (Object frame : frames) {
                if (selected.contains(frame)) {
                    chosenFrames.add(frame);
                }
            }
            List<Object> picked = new java.util.ArrayList<Object>();
            for (Object box : boxes) {
                if (selected.contains(box) || heldByAny(model, chosenFrames, box)) {
                    picked.add(box);
                }
            }
            boxes = picked;
            frames = framesHolding(model, frames, boxes, chosenFrames);
        } else if (graph.isShowingPart()) {
            List<Object> terms = new java.util.ArrayList<Object>();
            for (Object box : boxes) {
                String id = graph.getIdForCell(box);
                if (id == null || !id.startsWith(SchemaGraph.NOTE_ID_PREFIX)) {
                    terms.add(box);
                }
            }
            frames = framesHolding(model, frames, terms, java.util.Collections.emptyList());
        }
        if (area == Area.SHOWN_NOW && shown != null) {
            boxes = touching(graph, boxes, shown);
            frames = touching(graph, frames, shown);
        }
        java.util.Set<Object> drawn = new java.util.HashSet<Object>(frames);
        drawn.addAll(boxes);
        List<Object> ordered = new java.util.ArrayList<Object>();
        for (Object cell : all) {
            if (drawn.contains(cell) || (model.isEdge(cell)
                    && drawn.contains(graph.getView().getVisibleTerminal(cell, true))
                    && drawn.contains(graph.getView().getVisibleTerminal(cell, false)))) {
                ordered.add(cell);
            }
        }
        return ordered.toArray();
    }

    /** Whether one of these frames holds the box: the box's middle inside the frame. */
    private static boolean heldByAny(com.mxgraph.model.mxIGraphModel model, List<Object> frames,
            Object box) {
        com.mxgraph.model.mxGeometry at = model.getGeometry(box);
        if (at == null) {
            return false;
        }
        for (Object frame : frames) {
            com.mxgraph.model.mxGeometry around = model.getGeometry(frame);
            if (around != null && around.contains(at.getCenterX(), at.getCenterY())) {
                return true;
            }
        }
        return false;
    }

    /** The frames that hold one of the boxes, and those given, in their order. */
    private static List<Object> framesHolding(com.mxgraph.model.mxIGraphModel model,
            List<Object> frames, List<Object> boxes, List<Object> kept) {
        List<Object> holding = new java.util.ArrayList<Object>();
        for (Object frame : frames) {
            if (kept.contains(frame)) {
                holding.add(frame);
                continue;
            }
            for (Object box : boxes) {
                if (heldByAny(model, java.util.Collections.singletonList(frame), box)) {
                    holding.add(frame);
                    break;
                }
            }
        }
        return holding;
    }

    /** The cells whose drawing touches the rectangle, as the board is drawn now. */
    private static List<Object> touching(SchemaGraph graph, List<Object> cells,
            java.awt.Rectangle shown) {
        List<Object> seen = new java.util.ArrayList<Object>();
        for (Object cell : cells) {
            com.mxgraph.view.mxCellState state = graph.getView().getState(cell);
            com.mxgraph.util.mxRectangle box = state == null ? null
                    : graph.getView().getBoundingBox(state, true);
            if (box != null && box.getRectangle().intersects(shown)) {
                seen.add(cell);
            }
        }
        return seen;
    }

    /**
     * The part of the board a picture of {@code area} holds, at the export's scale (H5): the
     * board's bounds at scale 1 - its bounds as drawn now, divided by the view's scale - times
     * the export's scale, widened by {@link #MARGIN}. It was the bounds at the view's scale, so a
     * board at 50 % was cut at half of itself.
     */
    public static com.mxgraph.util.mxRectangle areaAtScale(SchemaGraph graph, Area area,
            double scale, java.awt.Rectangle shown, boolean notes) {
        return areaAtScale(graph, area, scale, shown, cellsFor(graph, area, shown, notes));
    }

    private static com.mxgraph.util.mxRectangle areaAtScale(SchemaGraph graph, Area area,
            double scale, java.awt.Rectangle shown, Object[] cells) {
        double view = graph.getView().getScale() > 0 ? graph.getView().getScale() : 1;
        if (area == Area.SHOWN_NOW && shown != null) {
            return new com.mxgraph.util.mxRectangle(shown.x / view * scale,
                    shown.y / view * scale, shown.width / view * scale,
                    shown.height / view * scale);
        }
        com.mxgraph.util.mxRectangle bounds = cells.length == 0 ? null
                : graph.getView().getBoundingBox(cells);
        if (bounds == null || bounds.getWidth() <= 0 || bounds.getHeight() <= 0) {
            return null;
        }
        return new com.mxgraph.util.mxRectangle(
                (bounds.getX() / view - MARGIN) * scale,
                (bounds.getY() / view - MARGIN) * scale,
                (bounds.getWidth() / view + 2 * MARGIN) * scale,
                (bounds.getHeight() / view + 2 * MARGIN) * scale);
    }

    /** The most pixels on a side a picture is made with: Java's images hold about this many. */
    static final int MOST_PIXELS_A_SIDE = 16_384;

    /**
     * Refuses a picture larger than Java can hold - more than {@link #MOST_PIXELS_A_SIDE} on a
     * side, or more than the memory free now holds {@code pictures} times - with the largest of
     * the smaller scales that fits. Before anything is drawn or written: never half a file.
     */
    private static void refuseTooLarge(com.mxgraph.util.mxRectangle clip, double scale,
            int pictures) throws TooLarge {
        long free = memoryFree();
        if (clip == null || fits(clip.getWidth(), clip.getHeight(), pictures, free)) {
            return;
        }
        double fits = smallerScaleThatFits(clip, scale, pictures, free);
        throw new TooLarge(String.format(Locale.ROOT, "The picture would be %,d x %,d px at %sx,"
                + " more than Java can hold in one image (%,d px on a side, and no more pixels"
                + " than the memory free now allows). ", (long) Math.ceil(clip.getWidth()) + 1,
                (long) Math.ceil(clip.getHeight()) + 1, scaleText(scale), MOST_PIXELS_A_SIDE)
                + (fits > 0 ? "At " + scaleText(fits) + "x it fits: choose that resolution."
                        : "Even at screen size it does not: export the selection or what is "
                                + "shown now, or an SVG."), fits);
    }

    /** The largest whole scale below {@code scale} at which the picture fits; 0 for none. */
    private static double smallerScaleThatFits(com.mxgraph.util.mxRectangle clip, double scale,
            int pictures, long free) {
        for (int smaller = (int) Math.ceil(scale) - 1; smaller >= 1; smaller--) {
            if (fits(clip.getWidth() / scale * smaller, clip.getHeight() / scale * smaller,
                    pictures, free)) {
                return smaller;
            }
        }
        return 0;
    }

    /**
     * Whether {@code pictures} images of this size fit in {@code freeBytes}: the picture, and
     * with a key the picture and the picture with its key, both held at once (the 1.156.0
     * review: the check was half of the most memory Java may ever have, whatever was in use).
     */
    static boolean fits(double width, double height, int pictures, long freeBytes) {
        long wide = (long) Math.ceil(width) + 1;
        long tall = (long) Math.ceil(height) + 1;
        return wide <= MOST_PIXELS_A_SIDE && tall <= MOST_PIXELS_A_SIDE
                && wide * tall * 4 <= freeBytes / Math.max(1, pictures);
    }

    /** The memory Java can still hand out: the most it may have, less what it holds in use. */
    static long memoryFree() {
        Runtime runtime = Runtime.getRuntime();
        return runtime.maxMemory() - (runtime.totalMemory() - runtime.freeMemory());
    }

    /**
     * Draws a picture. Java running out of memory on the way - the memory free can be taken
     * meanwhile - is the refusal a picture too large gets, with the scale that fits now, and
     * not an error nobody hears of: the file is opened only after the drawing.
     */
    static BufferedImage drawn(java.util.function.Supplier<BufferedImage> draw, double scale,
            com.mxgraph.util.mxRectangle clip) throws TooLarge {
        try {
            return draw.get();
        } catch (OutOfMemoryError notEnough) {
            double fits = clip == null ? 0 : smallerScaleThatFits(clip, scale, 2, memoryFree());
            throw new TooLarge(String.format(Locale.ROOT, "Java ran out of memory drawing the "
                    + "picture at %sx%s. ", scaleText(scale), clip == null ? ""
                            : String.format(Locale.ROOT, ", %,d x %,d px",
                                    (long) Math.ceil(clip.getWidth()) + 1,
                                    (long) Math.ceil(clip.getHeight()) + 1))
                    + (fits > 0 ? "At " + scaleText(fits) + "x it fits: choose that resolution."
                            : "Export the selection or what is shown now, or an SVG, or give "
                                    + "Protégé more memory."), fits);
        }
    }

    /**
     * Whether a picture of {@code area} would draw nothing: a selection of lines only, say, or of
     * notes left out, which wrote a picture of one white pixel (the 1.156.0 review). Nothing is
     * then written.
     */
    /**
     * What the board says when the selection would draw nothing ({@link #drawsNothing}), wrapped
     * as the export's other refusal is: on one line it was 1,302 px wide in DejaVu Sans, past the
     * edge of a 1,280 px screen (the release's hand check on Linux).
     */
    public static String nothingToDrawMessage() {
        return "<html><body style='width:420px'>The selection holds no box to draw: a line is "
                + "drawn with the boxes at its ends, and a note only with Include notes. Select "
                + "the boxes to export - a frame brings the boxes it holds - and export again."
                + "</body></html>";
    }

    public static boolean drawsNothing(SchemaGraph graph, Area area, java.awt.Rectangle shown,
            boolean notes) {
        for (Object cell : cellsFor(graph, area, shown, notes)) {
            if (graph.getModel().isVertex(cell)) {
                return false;
            }
        }
        return true;
    }

    private static String scaleText(double scale) {
        return scale == Math.rint(scale) ? String.valueOf((long) scale)
                : String.format(Locale.ROOT, "%.1f", scale);
    }

    /** Writes a PNG at the default scale, with no key. Kept so existing callers are unaffected. */
    public static void writePng(SchemaGraph graph, File target) throws IOException {
        writePng(graph, target, SCALE);
    }

    /** Writes a PNG at {@code scale}, with no key. */
    public static void writePng(SchemaGraph graph, File target, double scale)
            throws IOException {
        writePng(graph, target, scale, null, null);
    }

    /**
     * Writes a PNG at {@code scale}, with the key beneath the diagram.
     *
     * <p>A diagram exported at screen size is too small for a paper or a slide. Scaling at
     * render time rather than resampling afterwards keeps text and strokes sharp, which is the
     * entire point of asking for a higher resolution - and the key is drawn at the same scale,
     * so it stays legible rather than becoming a smudge under a crisp diagram.
     *
     * <p>Beneath rather than beside, because a board is usually wider than it is tall and a key
     * in the margin would stretch the image sideways into whitespace.
     *
     * @param scale must be positive; 1 is screen size
     * @param entries the shape and line key, or null for none
     * @param namespaces the prefix colours, or null for none
     */
    public static void writePng(SchemaGraph graph, File target, double scale,
            List<CanvasLegend.Entry> entries, List<CanvasLegend.Namespace> namespaces)
            throws IOException {
        writePng(graph, target, scale, Area.WHOLE_BOARD, null, true, entries, namespaces);
    }

    /** Writes an SVG with no key. Kept so existing callers are unaffected. */
    public static void writeSvg(SchemaGraph graph, File target) throws IOException {
        writeSvg(graph, target, null, null);
    }

    /**
     * Writes an SVG with the key beneath the diagram, as elements.
     *
     * <p>Elements rather than an embedded bitmap: half the reason to choose SVG is that it does
     * not blur when somebody enlarges it for a poster, and a key pasted in as a PNG would be the
     * one part that did.
     */
    public static void writeSvg(SchemaGraph graph, File target,
            List<CanvasLegend.Entry> entries, List<CanvasLegend.Namespace> namespaces)
            throws IOException {
        writeSvg(graph, target, Area.WHOLE_BOARD, null, true, entries, namespaces);
    }

    /** Writes the SVG of {@code cells} framed by {@code clip}, with the key. */
    private static void svgOf(SchemaGraph graph, File target, final Object[] cells,
            final com.mxgraph.util.mxRectangle clip, List<CanvasLegend.Entry> entries,
            List<CanvasLegend.Namespace> namespaces) throws IOException {
        // mxCellRenderer.createSvgDocument with JGraphX's canvas, which knows nothing of a class
        // box's rows; this one draws them (1.155.0).
        com.mxgraph.canvas.mxSvgCanvas canvas = clip == null ? null
                : graph.drawingOnly(java.util.Arrays.asList(cells),
                        () -> (com.mxgraph.canvas.mxSvgCanvas) mxCellRenderer.drawCells(graph,
                                null, SCALE, clip, new mxCellRenderer.CanvasFactory() {
                                    @Override
                                    public com.mxgraph.canvas.mxICanvas createCanvas(int width,
                                            int height) {
                                        return new RowsSvgCanvas(com.mxgraph.util.mxDomUtils
                                                .createSvgDocument(width, height));
                                    }
                                }));
        Document document = canvas == null ? null : canvas.getDocument();
        if (document == null) {
            Files.write(target.toPath(),
                    "<svg xmlns=\"http://www.w3.org/2000/svg\"/>".getBytes(
                            StandardCharsets.UTF_8));
            return;
        }
        Element root = document.getDocumentElement();
        // Before the key goes in: its text already names a generic family.
        NodeList texts = root.getElementsByTagName("text");
        for (int i = 0; i < texts.getLength(); i++) {
            Element text = (Element) texts.item(i);
            if (text.hasAttribute("font-family")) {
                text.setAttribute("font-family", cssFamily(text.getAttribute("font-family")));
            }
        }
        LegendLayout.Key key = LegendLayout.of(entries, namespaces,
                keyWidthFor(widthOf(root), 1.0));
        if (!key.isEmpty()) {
            int diagramHeight = heightOf(root);
            LegendRender.appendTo(document, root, key, 0, diagramHeight + LegendLayout.PADDING);
            // The viewport has to grow or the key is simply outside it - present in the file and
            // invisible in every viewer, which is the worst of both.
            root.setAttribute("width",
                    String.valueOf(Math.max(widthOf(root), key.getWidth())));
            root.setAttribute("height",
                    String.valueOf(diagramHeight + LegendLayout.PADDING + key.getHeight()));
            root.removeAttribute("viewBox");
        }
        Files.write(target.toPath(),
                mxXmlUtils.getXml(root).getBytes(StandardCharsets.UTF_8));
    }

    /**
     * A font as CSS names it, for an SVG: a family with a generic family after it, and Java's
     * logical families as the generic ones they stand for. JGraphX writes the board's family as it
     * is - {@code font-family="Segoe UI"} - so a viewer without Segoe UI drew the whole diagram in
     * its serif default, and {@code SansSerif} means nothing to CSS (1.135.1).
     */
    static String cssFamily(String javaFamily) {
        String family = javaFamily == null ? "" : javaFamily.trim();
        String lower = family.toLowerCase(Locale.ROOT);
        if (lower.equals("sansserif") || lower.equals("dialog") || lower.equals("sans-serif")) {
            return "sans-serif";
        }
        if (lower.equals("serif")) {
            return "serif";
        }
        if (lower.equals("monospaced") || lower.equals("dialoginput") || lower.equals("monospace")) {
            return "monospace";
        }
        if (family.isEmpty() || family.indexOf(',') >= 0) {
            // Nothing to name, or already a list.
            return family;
        }
        return "'" + family.replace("'", "") + "', sans-serif";
    }

    /** The diagram with the key under it, on one canvas. */
    private static BufferedImage withKeyBeneath(BufferedImage diagram, LegendLayout.Key key,
            double scale) {
        int keyWidth = (int) Math.ceil(key.getWidth() * scale);
        int keyHeight = (int) Math.ceil(key.getHeight() * scale);
        int gap = (int) Math.ceil(LegendLayout.PADDING * scale);

        int width = Math.max(diagram.getWidth(), keyWidth);
        int height = diagram.getHeight() + gap + keyHeight;

        BufferedImage composed = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = composed.createGraphics();
        try {
            graphics.setColor(BACKGROUND);
            graphics.fillRect(0, 0, width, height);
            graphics.drawImage(diagram, 0, 0, null);
            LegendRender.paint(graphics, key, 0, diagram.getHeight() + gap, scale);
        } finally {
            graphics.dispose();
        }
        return composed;
    }

    /** The key is as wide as the diagram, within reason, so the picture stays rectangular. */
    static int keyWidthFor(int diagramWidth, double scale) {
        int atScaleOne = (int) Math.round(diagramWidth / (scale <= 0 ? 1 : scale));
        return Math.max(MINIMUM_KEY_WIDTH, Math.min(atScaleOne, 1400));
    }

    private static int widthOf(Element root) {
        return numberIn(root.getAttribute("width"), 800);
    }

    private static int heightOf(Element root) {
        return numberIn(root.getAttribute("height"), 600);
    }

    /** An SVG length may carry a unit; only the leading number is wanted. */
    private static int numberIn(String value, int fallback) {
        if (value == null) {
            return fallback;
        }
        StringBuilder digits = new StringBuilder();
        for (int at = 0; at < value.length(); at++) {
            char character = value.charAt(at);
            if (Character.isDigit(character)) {
                digits.append(character);
            } else if (digits.length() > 0) {
                break;
            }
        }
        if (digits.length() == 0) {
            return fallback;
        }
        try {
            return Integer.parseInt(digits.toString());
        } catch (NumberFormatException tooLarge) {
            return fallback;
        }
    }
}

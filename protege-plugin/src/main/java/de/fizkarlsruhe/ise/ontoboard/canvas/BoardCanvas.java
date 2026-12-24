package de.fizkarlsruhe.ise.ontoboard.canvas;

import com.mxgraph.shape.mxBasicShape;
import com.mxgraph.shape.mxIShape;
import com.mxgraph.shape.mxRectangleShape;
import com.mxgraph.swing.mxGraphComponent;
import com.mxgraph.swing.view.mxInteractiveCanvas;
import com.mxgraph.util.mxConstants;
import com.mxgraph.util.mxRectangle;
import com.mxgraph.util.mxUtils;
import com.mxgraph.view.mxCellState;
import com.mxgraph.view.mxGraph;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.ImageObserver;
import java.util.HashMap;
import java.util.Map;

/**
 * The board's canvas (1.159.0, the look phase): JGraphX's, with the soft shadow a box casts when
 * its style asks for one ({@link SchemaStyles#SOFT_SHADOW}, the style Cards).
 *
 * <p>The shadow is the box's outline grown step by step, each step a little darker where they
 * overlap, dropped a few pixels and painted outside the outline only: an imported term's box is
 * drawn faded, and a shadow under it would show through its fill - why 1.135.0 made JGraphX's flat
 * shadow pale. Its strength follows the box's opacity. Below half size it is left out: it cannot be
 * seen there, and a board of hundreds of boxes is drawn often while it is panned.
 */
public final class BoardCanvas extends mxInteractiveCanvas {

    /** How far a soft shadow reaches past a box's outline, at 100%. */
    static final double REACH = 8;

    /** How far below the box the shadow is dropped, at 100%. */
    static final double DROP = 3;

    /** Below this zoom, no soft shadow is painted. */
    static final double SMALLEST = 0.5;

    /** The shadow's darkest, next to the box, where every step overlaps. */
    static final double PEAK = 0.2;

    /** The shadow's colour: the ink of JGraphX's own shadow on the board, a deep slate. */
    private static final Color SHADE = new Color(0x0F, 0x17, 0x2A);

    /** What a faded box over a frame is painted on first (1.160.0, M7): the canvas's colour. */
    private static final Color UNDER = Color.decode(SchemaStyles.CANVAS_BACKGROUND);

    /**
     * A rounded chip's corner at 100%, the boxes' own: a label of one line, lower than twice this,
     * gets round ends.
     */
    static final double CHIP_CORNER = 10;

    /** The style of the label being drawn, for {@link #paintRectangle}, which is not given it. */
    private Map<String, Object> labelStyle;

    public BoardCanvas() {
    }

    public BoardCanvas(ImageObserver observer) {
        super(observer);
    }

    /**
     * Notes the label's style while JGraphX draws it: its chip is painted by
     * {@link #paintRectangle}, which is given the chip's bounds and colours only.
     */
    @Override
    public Object drawLabel(String text, mxCellState state, boolean html) {
        Map<String, Object> outer = labelStyle;
        labelStyle = state.getStyle();
        try {
            return super.drawLabel(text, state, html);
        } finally {
            labelStyle = outer;
        }
    }

    /**
     * A label's chip: rounded where the label's style asks ({@link SchemaStyles#ROUND_CHIP}, the
     * style Cards), with round ends for a label of one line and the boxes' corner for a taller one;
     * square, as JGraphX paints it, otherwise.
     */
    @Override
    public void paintRectangle(Rectangle bounds, Color background, Color border) {
        if (g == null || labelStyle == null
                || !mxUtils.isTrue(labelStyle, SchemaStyles.ROUND_CHIP, false)) {
            super.paintRectangle(bounds, background, border);
            return;
        }
        double arc = Math.min(bounds.height, 2 * CHIP_CORNER * scale);
        Shape chip = new RoundRectangle2D.Double(bounds.x, bounds.y, bounds.width, bounds.height,
                arc, arc);
        Object smooth = g.getRenderingHint(RenderingHints.KEY_ANTIALIASING);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        if (background != null) {
            g.setColor(background);
            g.fill(chip);
        }
        if (border != null) {
            g.setColor(border);
            g.draw(chip);
        }
        if (smooth != null) {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, smooth);
        }
    }

    /**
     * A component that paints {@code graph} with this canvas: a preview of the board, or a graph
     * drawn in the board's styles.
     */
    public static mxGraphComponent componentFor(mxGraph graph) {
        return new mxGraphComponent(graph) {
            private static final long serialVersionUID = 1L;

            @Override
            public mxInteractiveCanvas createCanvas() {
                return new BoardCanvas();
            }
        };
    }

    /**
     * Where the soft shadow of a box drawn at {@code box} on the screen, at {@code scale}, is
     * painted: {@link #REACH} past it on every side, dropped by {@link #DROP}.
     */
    static mxRectangle around(mxRectangle box, double scale) {
        double reach = REACH * scale;
        return new mxRectangle(box.getX() - reach, box.getY() + DROP * scale - reach,
                box.getWidth() + 2 * reach, box.getHeight() + 2 * reach);
    }

    /**
     * Gives a rounded box on Cards its corner of {@link SchemaStyles#CORNER} pixels at 100%,
     * whatever its size. JGraphX rounds a corner by a share of the box - arcsize per cent of its
     * shorter side - so the arcsize is the share that makes this corner at the box's size on the
     * screen, set on the box's own copy of its style. Called where the view updates the box, so
     * a box resized or a zoom changed gets its corner again.
     */
    static void giveCorner(mxCellState state, double scale) {
        Map<String, Object> style = state.getStyle();
        if (style == null || !style.containsKey(SchemaStyles.CORNER)
                || !mxUtils.isTrue(style, mxConstants.STYLE_ROUNDED, false)) {
            return;
        }
        Rectangle box = state.getRectangle();
        int least = Math.min(box.width, box.height);
        if (least <= 0) {
            return;
        }
        double corner = mxUtils.getDouble(style, SchemaStyles.CORNER, SchemaStyles.CARD_CORNER)
                * scale;
        // JGraphX's arc is (int) (least x arcsize / 100 x 2): half a pixel more, so the cast
        // keeps the whole corner rather than one pixel less on some sizes.
        Map<String, Object> own = new HashMap<String, Object>(style);
        own.put(mxConstants.STYLE_ARCSIZE, 100 * (2 * corner + 0.5) / (2.0 * least));
        state.setStyle(own);
    }

    @Override
    public Object drawCell(mxCellState state) {
        Map<String, Object> style = state.getStyle();
        if (g != null && scale >= SMALLEST && style != null
                && mxUtils.isTrue(style, SchemaStyles.SOFT_SHADOW, false)
                && state.getView().getGraph().getModel().isVertex(state.getCell())) {
            paintSoftShadow(state, style);
        }
        if (g != null && style != null
                && mxUtils.getFloat(style, mxConstants.STYLE_OPACITY, 100) < 100
                && overAFilledFrame(state)) {
            paintUnder(state, style);
        }
        return super.drawCell(state);
    }

    /**
     * Whether this box is faded over a filled frame - Cards' white panel (1.160.0, M7): its fade
     * would land on the frame's white, where an imported term read nearly white, not on the
     * canvas's grey as everywhere else. A box is over the frame its centre is in.
     */
    static boolean overAFilledFrame(mxCellState state) {
        mxGraph graph = state.getView().getGraph();
        Object cell = state.getCell();
        if (!(graph instanceof SchemaGraph) || !graph.getModel().isVertex(cell)) {
            return false;
        }
        SchemaGraph board = (SchemaGraph) graph;
        if (board.isFilledFrame(cell)) {
            return false;
        }
        Object parent = board.getModel().getParent(cell);
        int count = board.getModel().getChildCount(parent);
        for (int i = 0; i < count; i++) {
            Object child = board.getModel().getChildAt(parent, i);
            if (child == cell || !board.isFilledFrame(child)) {
                continue;
            }
            mxCellState frame = state.getView().getState(child);
            if (frame != null && frame.getRectangle().contains(state.getCenterX(),
                    state.getCenterY())) {
                return true;
            }
        }
        return false;
    }

    /** The box's outline filled with the canvas's colour, opaque, under its faded paint. */
    private void paintUnder(mxCellState state, Map<String, Object> style) {
        Shape outline = outlineOf(state, style);
        if (outline == null) {
            return;
        }
        Graphics2D under = (Graphics2D) g.create();
        try {
            // Where JGraphX paints the shape, as for the soft shadow.
            under.translate(translate.getX(), translate.getY());
            under.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                    RenderingHints.VALUE_ANTIALIAS_ON);
            under.setColor(UNDER);
            under.fill(outline);
        } finally {
            under.dispose();
        }
    }

    private void paintSoftShadow(mxCellState state, Map<String, Object> style) {
        float opacity = mxUtils.getFloat(style, mxConstants.STYLE_OPACITY, 100) / 100f;
        Shape outline = outlineOf(state, style);
        if (outline == null || opacity <= 0) {
            return;
        }
        double reach = REACH * scale;
        double drop = DROP * scale;
        Rectangle2D box = outline.getBounds2D();
        Rectangle extent = new Rectangle2D.Double(box.getX() - reach - 1,
                box.getY() + drop - reach - 1, box.getWidth() + 2 * reach + 2,
                box.getHeight() + 2 * reach + 2).getBounds();
        Graphics2D shadow = (Graphics2D) g.create();
        try {
            // Where JGraphX paints the shape: moved by the canvas's translation, as its
            // createTemporaryGraphics does - a picture framed round the board starts at its frame.
            shadow.translate(translate.getX(), translate.getY());
            if (!shadow.hitClip(extent.x, extent.y, extent.width, extent.height)) {
                return;
            }
            Area outside = new Area(extent);
            outside.subtract(new Area(outline));
            shadow.clip(outside);
            shadow.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                    RenderingHints.VALUE_ANTIALIAS_ON);
            int steps = Math.max(4, Math.min(16, (int) Math.round(reach)));
            // Where every step overlaps, next to the box: PEAK, faded as the box is.
            float step = (float) (1 - Math.pow(1 - PEAK * opacity, 1.0 / steps));
            shadow.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, step));
            shadow.setColor(SHADE);
            for (int i = steps; i >= 1; i--) {
                shadow.fill(grown(outline, reach * i / steps, drop));
            }
        } finally {
            shadow.dispose();
        }
    }

    /**
     * The box's outline as JGraphX paints it: the rounded rectangle its rectangle shape fills, the
     * rectangle, or the shape a basic shape makes - an ellipse, a hexagon.
     */
    Shape outlineOf(mxCellState state, Map<String, Object> style) {
        Rectangle box = state.getRectangle();
        mxIShape painter = getShape(style);
        if (painter instanceof mxRectangleShape || painter == null) {
            if (mxUtils.isTrue(style, mxConstants.STYLE_ROUNDED, false)) {
                double share = mxUtils.getDouble(style, mxConstants.STYLE_ARCSIZE,
                        mxConstants.RECTANGLE_ROUNDING_FACTOR * 100) / 100;
                int arc = (int) (Math.min(box.width, box.height) * share * 2);
                return new RoundRectangle2D.Double(box.x, box.y, box.width, box.height, arc, arc);
            }
            return new Rectangle2D.Double(box.x, box.y, box.width, box.height);
        }
        if (painter instanceof mxBasicShape) {
            return ((mxBasicShape) painter).createShape(this, state);
        }
        return new Rectangle2D.Double(box.x, box.y, box.width, box.height);
    }

    /** The outline grown by {@code by} on every side, and dropped by {@code drop}. */
    private static Shape grown(Shape outline, double by, double drop) {
        if (outline instanceof RoundRectangle2D) {
            RoundRectangle2D round = (RoundRectangle2D) outline;
            return new RoundRectangle2D.Double(round.getX() - by, round.getY() + drop - by,
                    round.getWidth() + 2 * by, round.getHeight() + 2 * by,
                    round.getArcWidth() + 2 * by, round.getArcHeight() + 2 * by);
        }
        if (outline instanceof Rectangle2D) {
            Rectangle2D square = (Rectangle2D) outline;
            return new RoundRectangle2D.Double(square.getX() - by, square.getY() + drop - by,
                    square.getWidth() + 2 * by, square.getHeight() + 2 * by, 2 * by, 2 * by);
        }
        if (outline instanceof Ellipse2D) {
            Ellipse2D round = (Ellipse2D) outline;
            return new Ellipse2D.Double(round.getX() - by, round.getY() + drop - by,
                    round.getWidth() + 2 * by, round.getHeight() + 2 * by);
        }
        Area grown = new Area(outline);
        grown.add(new Area(new BasicStroke((float) (2 * by), BasicStroke.CAP_ROUND,
                BasicStroke.JOIN_ROUND).createStrokedShape(outline)));
        grown.transform(AffineTransform.getTranslateInstance(0, drop));
        return grown;
    }
}

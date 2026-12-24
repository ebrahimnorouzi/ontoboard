package de.fizkarlsruhe.ise.ontoboard.canvas;

import com.mxgraph.model.mxCell;
import com.mxgraph.model.mxGraphModel;
import com.mxgraph.util.mxConstants;
import com.mxgraph.util.mxPoint;
import com.mxgraph.util.mxRectangle;
import com.mxgraph.util.mxUtils;
import com.mxgraph.view.mxCellState;
import com.mxgraph.view.mxGraph;
import com.mxgraph.view.mxGraphView;
import de.fizkarlsruhe.ise.ontoboard.layout.CanvasLayout;
import de.fizkarlsruhe.ise.ontoboard.layout.EdgeRouter;
import de.fizkarlsruhe.ise.ontoboard.model.CanvasEdge;
import de.fizkarlsruhe.ise.ontoboard.model.CanvasNode;
import de.fizkarlsruhe.ise.ontoboard.model.NodeKind;
import de.fizkarlsruhe.ise.ontoboard.model.Projection;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Renders a {@link Projection}. Holds no ontology state of its own. */
public class SchemaGraph extends mxGraph {

    private static final double DEFAULT_W = 160;
    private static final double DEFAULT_H = 40;
    /** A box with its identifier under its name: one stored without a size, when it is not drawn. */
    private static final double WITH_IDENTIFIER_H = 60;

    /** As wide as a box gets to fit its label on one line; past this it wraps and grows down. */
    private static final double WIDEST = 320;

    /**
     * More relations than a board can draw as lines and still be read. Measured on two published
     * ontologies with every term shown: 528 and 1,139 edges, and the relations between classes,
     * drawn at full strength, were a mesh across the whole board.
     *
     * <p>A 1.135.2 candidate raised it to 500, so that a board of a few hundred lines is routed
     * rather than drawn straight through its boxes. But the whole board is routed again, on the
     * Swing thread, whenever a box moves: on a made-up board of 270 lines every drag then held
     * the board for about two seconds. It stays 150 until routing can follow a move without
     * routing the whole board again - see docs/limitations.md. Public so that the status line
     * saying a board is dense names this number, not its own.
     */
    public static final int DENSE = 150;

    /**
     * How strongly what is not in focus is drawn, in percent.
     *
     * <p>50 since 1.135.1, and text at {@link #FADED_TEXT}. At 22 a tester measured faded text at
     * a contrast of 1.58:1, and New subclass selects the class it makes - so the class the guide
     * named next was the hardest thing on the board to read.
     */
    static final int FADED = 50;

    /** The least a label is drawn at while faded, in percent, so that it can still be read. */
    static final int FADED_TEXT = 60;

    /** How strongly a relation on a dense board is drawn until one of its ends is in focus. */
    static final int QUIET = 30;

    /**
     * Longer than this, an edge on a dense board is drawn quietly whatever it is: a second
     * superclass far away, a subtree's way back to the block its parent is in. The structure is
     * in the short ones.
     */
    static final double LONG = 1600;

    /** The terms selected; empty when nothing is. */
    private final Set<String> focused = new HashSet<String>();

    /** The selected terms and everything an edge joins them to. */
    private final Set<String> lit = new HashSet<String>();

    private boolean dense;

    private final Map<String, Object> cellsById = new HashMap<>();

    public SchemaGraph() {
        SchemaStyles.install(this);
        setCellsResizable(true);
        setAllowDanglingEdges(false);
        setAllowLoops(false);
        setCellsDisconnectable(false);
        // A node is a term, and there is exactly one node per IRI. mxGraph starts with
        // cellsCloneable = true and mxGraphComponent with dragEnabled = true, so a Ctrl+drag ran
        // Swing's DnD copy path: mxGraphTransferHandler -> graph.cloneCells -> mxCell.clone, which
        // copies value, style, geometry AND the id. The dropped clone was a second vertex whose id
        // *was* the original IRI - clicking it pushed that term to Protege's selection, and Delete
        // on it reported one term removed while taking the original out of membership. Nothing ever
        // wrote it to the layout, so it vanished at the next refresh. One unheld default, and the
        // projection invariant is gone. Duplicating board furniture is Ctrl+D; duplicating an axiom
        // is not a gesture.
        setCellsCloneable(false);
        // Lines behind boxes: on a board of any size a relation passes other terms on its way,
        // and drawn on top it ran through their labels.
        setKeepEdgesInBackground(true);
        // Snapping has been on since the first version and invisible with it: mxGraph defaults
        // gridSize to 10 and gridEnabled to true, and mxGraphHandler already snaps every drag delta.
        // Ten pixels gives sixteen candidate columns across a 160px node, which is not alignment.
        // This is the snap step as well as the drawn pitch, so a board saved at odd coordinates
        // moves once on its next drag; no stored geometry is rewritten until then.
        setGridSize(20);
        // A line's label can be dragged where somebody wants it (1.157.0, H6), and the board keeps
        // it there: see CollaborativeGraphComponent.createHandler and labelPlace.
        setEdgeLabelsMovable(true);
        setCellsMovable(true);
        // Both default to false in mxGraph. With the hierarchical layout's routing turned on
        // (CanvasLayouts) every edge carries absolute control points, so a dragged node otherwise
        // keeps the channel the layout gave it and its wire doubles back on itself. resetEdge nulls
        // those points and the router runs again.
        //
        // The trade-off, stated rather than hidden: a bend somebody added by hand is lost when
        // either end moves. That is already true across a reload, because CanvasLayout persists node
        // geometry and has never persisted an edge waypoint.
        setResetEdgesOnMove(true);
        setResetEdgesOnResize(true);
        // Label editing arrives in Task 3; enabling it now would let a user rename a
        // cell's visible text without touching the ontology, which would be a lie.
        // Editable, but only for furniture - see isCellEditable. It was false outright, which is
        // the safe answer to the wrong question: double-clicking a sticky note to change its words
        // is the most ordinary gesture on a board, and the reason to refuse was never notes.
        setCellsEditable(true);
        setDropEnabled(false);
        setSplitEnabled(false);
        // Counted so that a line a selection shows is not drawn along a route worked out for boxes
        // that stood elsewhere: see routeOf.
        getModel().addListener(com.mxgraph.util.mxEvent.EXECUTE, (sender, event) -> {
            Object change = event.getProperty("change");
            if (change instanceof mxGraphModel.mxGeometryChange && getModel().isVertex(
                    ((mxGraphModel.mxGeometryChange) change).getCell())
                    || change instanceof mxGraphModel.mxChildChange && getModel().isVertex(
                            ((mxGraphModel.mxChildChange) change).getChild())) {
                boxChanges++;
            }
        });
    }

    /**
     * JGraphX's view, but a routed line's label is drawn where the router placed it and as large
     * as it made room for, on the board, at every zoom - as a box is.
     *
     * <p>Found on the egg-boiling study board (1.135.1): "∃ concretizes" lay on the is-a line
     * from egg boiling at 31%, where Fit put the board, and later "∃ has specified output" on two
     * is-a lines at 49%. At 100% the router had put each 2px clear of them, as it puts every
     * label; JGraphX drew them elsewhere and bigger. Elsewhere: it puts a label at a share of the
     * line it draws, which stops 3px before the target for the arrowhead and whose ends it rounds
     * to whole pixels on the screen, while the router's share is of the line from box to box -
     * "∃ concretizes" stood 1.7px off its place, 0.3px from the is-a line. Bigger: it measures a
     * label at each zoom in the font scaled to it, whose glyph widths are rounded to whole pixels,
     * so on that board a chip was 5px wider at 31% than at 100%, and 26px wider at 21%.
     *
     * <p>The text stays inside the chip measured at 100%: {@link FallbackTextShape} draws it in
     * the whole points below the scaled font. Measured on that board from 10% to 200%, it reached
     * past the chip only at 25% and below, by less than half a pixel on the screen, and at 10% by
     * one.
     */
    @Override
    protected mxGraphView createGraphView() {
        return new mxGraphView(this) {
            /** On Cards, a rounded box's corner is the same whatever its size (1.159.0). */
            @Override
            public void updateVertexState(mxCellState state,
                    com.mxgraph.model.mxGeometry geometry) {
                super.updateVertexState(state, geometry);
                BoardCanvas.giveCorner(state, getScale());
            }

            /**
             * A box's bounds take in its soft shadow (1.159.0), on every side: moving the box
             * repaints them, and a picture of the board is framed round them. JGraphX counts its
             * own shadow only to the right and below.
             */
            @Override
            public mxRectangle updateBoundingBox(mxCellState state) {
                mxRectangle box = super.updateBoundingBox(state);
                if (box != null
                        && mxUtils.isTrue(state.getStyle(), SchemaStyles.SOFT_SHADOW, false)) {
                    box.grow((BoardCanvas.REACH + BoardCanvas.DROP) * getScale());
                    state.setBoundingBox(box);
                }
                return box;
            }

            @Override
            public void updateEdgeState(mxCellState state, com.mxgraph.model.mxGeometry geometry) {
                super.updateEdgeState(state, geometry);
                double[] place = labelPlace(state.getCell());
                if (place != null) {
                    state.setAbsoluteOffset(transformControlPoint(state,
                            new mxPoint(place[0], place[1])));
                }
            }

            @Override
            public void updateLabelBounds(mxCellState state) {
                super.updateLabelBounds(state);
                Map<String, Object> style = state.getStyle();
                String overflow = mxUtils.getString(style, mxConstants.STYLE_OVERFLOW, "");
                if (getScale() == 1 || state.getLabel() == null || state.getLabelBounds() == null
                        || !graph.getModel().isEdge(state.getCell())
                        || graph.isHtmlLabel(state.getCell()) || overflow.equals("fill")
                        || overflow.equals("width")) {
                    return;
                }
                // What JGraphX's getLabelPaintBounds does for a line's label, with the size it
                // measures at 100% in place of the one it measures at this zoom.
                mxRectangle size = mxUtils.getLabelSize(state.getLabel(), style, false, 1, 0);
                mxPoint at = state.getAbsoluteOffset();
                state.setLabelBounds(mxUtils.getScaledLabelBounds(at.getX(), at.getY(), size, 0,
                        0, style, getScale()));
            }
        };
    }

    /**
     * Draws the board in this look (1.157.0): its stylesheet, whether boxes are outlined and filled
     * by namespace, and the room the router keeps round each label - 6 px when the look is roomy,
     * where the router keeps 2.
     */
    public void useLook(BoardLook look) {
        SchemaStyles.install(this, look);
        colourByNamespace(!"kind".equals(look.get(BoardLook.OUTLINE_BY)),
                "namespace".equals(look.get(BoardLook.FILL_BY)));
        labelRoom = "roomy".equals(look.get(BoardLook.SPACING)) ? ROOMY_LABEL_AIR - 2 : 0;
    }

    /** The air a roomy look keeps round each label, in pixels (1.157.0, H6). */
    static final double ROOMY_LABEL_AIR = 6;

    /** How much more room than its chip a label is given, on each side. */
    private double labelRoom;

    /** The labels somebody put where they wanted them: the board's own map, read as it is. */
    private Map<String, CanvasLayout.LabelLayout> keptLabels =
            java.util.Collections.<String, CanvasLayout.LabelLayout>emptyMap();

    /**
     * Where a line's two ends stand: its source's x, y, w and h, then its target's; null for a cell
     * that is not a line between two boxes.
     */
    public double[] endsOf(Object edge) {
        Object source = edge == null ? null : getModel().getTerminal(edge, true);
        Object target = edge == null ? null : getModel().getTerminal(edge, false);
        com.mxgraph.model.mxGeometry from = source == null ? null : getModel().getGeometry(source);
        com.mxgraph.model.mxGeometry to = target == null ? null : getModel().getGeometry(target);
        if (from == null || to == null) {
            return null;
        }
        return new double[] {from.getX(), from.getY(), from.getWidth(), from.getHeight(),
            to.getX(), to.getY(), to.getWidth(), to.getHeight()};
    }

    /** Where every line's ends stand, by line: see {@link #endsOf}. */
    public Map<String, double[]> lineEnds() {
        Map<String, double[]> ends = new HashMap<String, double[]>();
        for (Object cell : mxGraphModel.getChildCells(getModel(), getDefaultParent(), false, true)) {
            String id = getIdForCell(cell);
            double[] at = endsOf(cell);
            if (id != null && at != null) {
                ends.put(id, at);
            }
        }
        return ends;
    }

    /** Whether a box's outline says its namespace, and whether its fill does (1.157.0, H6). */
    private boolean outlineByNamespace = true;
    private boolean fillByNamespace;

    /**
     * Whether boxes are outlined, and filled, in their namespace's colours rather than their kind's
     * (1.157.0, H6). Outlined by namespace and filled by kind is the board as it was: the outline a
     * look gave a kind never showed on a box, because the namespace's was drawn over it.
     */
    public void colourByNamespace(boolean outline, boolean fill) {
        outlineByNamespace = outline;
        fillByNamespace = fill;
    }

    /** By box: the box it goes under when it first comes onto the board unplaced (N10). */
    private Map<String, String> anchors = java.util.Collections.emptyMap();

    /**
     * Where boxes nothing has placed go when they first come onto the board: under the box named
     * beside each, the first free place down from there (N10, 1.158.0) - a proposed class under its
     * parent, a class brought on under the class it is related to. A box with no anchor, or whose
     * anchor is not drawn, goes to the first free slot, as every unplaced box does. Kept for the
     * drawings that follow, so a box placed before its anchor was drawn is placed by it next time.
     */
    public void placeUnder(Map<String, String> anchors) {
        this.anchors = anchors == null ? java.util.Collections.<String, String>emptyMap()
                : new HashMap<String, String>(anchors);
    }

    /** The boxes the assistant's preview changed or added at the last drawing (N10, 1.158.0). */
    private Set<String> previewDrawn = new HashSet<String>();

    /** Whether the projection carries the assistant's preview: a box or line it adds or strikes. */
    private static boolean drawsAPreview(Projection projection) {
        for (CanvasNode node : projection.getNodes()) {
            if (node.isProposed()) {
                return true;
            }
        }
        for (CanvasEdge edge : projection.getEdges()) {
            if (edge.isProposed() || edge.isRemoved()) {
                return true;
            }
        }
        return false;
    }

    /**
     * The room a box is given: its size, but a new term's with one line more, for the identifier
     * under its name once it is made. It stays where the preview drew it then (N11), and two sauces
     * 20 px apart while they were dashed touched the moment they were accepted (Task 19). Whatever
     * the board's own classes are called, as for a class made by hand: the pizza example's have
     * readable names, and its new ones are numbered.
     */
    private java.awt.Dimension roomFor(CanvasNode node, String style, double w, double h) {
        if (!node.isProposed() || (node.getKind() != NodeKind.CLASS
                && node.getKind() != NodeKind.OBJECT_PROPERTY)) {
            return new java.awt.Dimension((int) w, (int) h);
        }
        double[] made = fittedSize(node.getLabel() + "\n ", style, node.getRows());
        return new java.awt.Dimension((int) Math.max(w, made[0]), (int) Math.max(h, made[1]));
    }

    /**
     * A free place for a new box: under its anchor when it has one drawn (N10), in the frames the
     * anchor stands in (1.159.0, Task 8); otherwise the first slot clear of every box and frame.
     */
    private java.awt.Point placeFor(String id, java.util.List<java.awt.Rectangle> taken,
            java.util.List<java.awt.Rectangle> frames, int w, int h) {
        String anchor = anchors.get(id);
        Object at = anchor == null ? null : cellsById.get(anchor);
        com.mxgraph.model.mxGeometry box = at == null ? null : getModel().getGeometry(at);
        if (box != null) {
            java.awt.Point below = CanvasPlacement.below(taken, frames, box.getRectangle(), w, h);
            if (below != null) {
                return below;
            }
        }
        java.util.List<java.awt.Rectangle> clearOf =
                new java.util.ArrayList<java.awt.Rectangle>(frames);
        clearOf.addAll(taken);
        return CanvasPlacement.freeSlot(clearOf, w, h);
    }

    /**
     * Draws the projection, changing only what changed.
     *
     * <p>It used to remove every cell and insert them all again: on a board of 660 terms, 1.2
     * seconds after every edit anywhere in Protege, with every route recomputed and every cell's
     * identity lost. Cells are kept by id now. A term, line, frame or note still wanted keeps its
     * cell and has its label, style and box updated where they differ; only what is new is
     * inserted, only what is gone is removed. A box nothing has placed keeps the place it was
     * given, where it used to be given a new one on every drawing.
     */
    public void render(Projection projection, CanvasLayout layout) {
        keptLabels = layout.labels;
        // While the assistant's preview is drawn, a namespace met for the first time is coloured
        // as it would be and not kept: a new class's provisional IRI is a namespace of its own,
        // and the board was saved with one for each (N10, 1.158.0 review).
        boolean previewing = drawsAPreview(projection);
        PrefixColours colours = new PrefixColours(previewing
                ? new HashMap<String, String>(layout.prefixColors) : layout.prefixColors,
                layout.prefixFills);
        // How faded an imported term is drawn: the look's, as installed (1.155.0).
        int importedOpacity = mxUtils.getInt(getStylesheet().getStyles().get(SchemaStyles.IMPORTED),
                mxConstants.STYLE_OPACITY, SchemaStyles.IMPORTED_OPACITY);
        boolean wasDense = dense;
        int drawn = 0;
        for (CanvasEdge edge : projection.getEdges()) {
            // What is hidden until in focus is not what makes a board a mesh.
            if (edge.getKind() != CanvasEdge.Kind.DISJOINT
                    && edge.getKind() != CanvasEdge.Kind.DOMAIN_RANGE
                    && edge.getKind() != CanvasEdge.Kind.RULE_PART) {
                drawn++;
            }
        }
        dense = drawn > DENSE;
        java.util.List<Object> moved = new java.util.ArrayList<Object>();
        boolean insertedBox = false;
        getModel().beginUpdate();
        try {
            tooltipsById.clear();
            notedIds.clear();
            Map<String, java.util.List<String>> rowsBefore =
                    new HashMap<String, java.util.List<String>>(rowsById);
            rowsById.clear();

            // Node labels, so an edge's tooltip can name its two ends the way they are drawn
            // rather than by IRI.
            Map<String, String> labels = new HashMap<String, String>();
            for (CanvasNode node : projection.getNodes()) {
                labels.put(node.getId(), node.getLabel());
            }

            // WHAT IS WANTED, so that what is not can go first: lines before boxes, because
            // removing a box takes its lines with it and the map would go on pointing at them.
            Set<String> boxes = new HashSet<String>();
            for (CanvasLayout.FrameLayout frame : layout.frames) {
                if (frame != null && frame.id != null) {
                    boxes.add(frame.id);
                }
            }
            for (CanvasNode node : projection.getNodes()) {
                boxes.add(node.getId());
            }
            for (CanvasLayout.NoteLayout note : layout.notes) {
                if (note != null && note.id != null) {
                    boxes.add(note.id);
                }
            }
            Set<String> lines = new HashSet<String>();
            for (CanvasEdge edge : projection.getEdges()) {
                if (boxes.contains(edge.getSourceId()) && boxes.contains(edge.getTargetId())) {
                    lines.add(edge.getId());
                }
            }
            java.util.List<Object> goneLines = new java.util.ArrayList<Object>();
            java.util.List<Object> goneBoxes = new java.util.ArrayList<Object>();
            for (java.util.Iterator<Map.Entry<String, Object>> each =
                    cellsById.entrySet().iterator(); each.hasNext();) {
                Map.Entry<String, Object> entry = each.next();
                Object cell = entry.getValue();
                boolean line = getModel().isEdge(cell);
                if (!getModel().contains(cell)) {
                    each.remove();
                } else if (!(line ? lines : boxes).contains(entry.getKey())) {
                    (line ? goneLines : goneBoxes).add(cell);
                    each.remove();
                }
            }
            removeCells(goneLines.toArray(), false);
            removeCells(goneBoxes.toArray(), true);
            for (java.util.Iterator<Map.Entry<String, Object>> each =
                    cellsById.entrySet().iterator(); each.hasNext();) {
                if (!getModel().contains(each.next().getValue())) {
                    each.remove();
                }
            }

            // Frames behind everything else - mxGraph paints in model order, and a frame drawn
            // after the boxes in it would cover them. In the order the board keeps them, so a
            // frame drawn inside another stays above it and can still be clicked.
            java.util.List<Object> frameCells = new java.util.ArrayList<Object>();
            boolean insertedFrame = false;
            for (CanvasLayout.FrameLayout frame : layout.frames) {
                if (frame == null || frame.id == null) {
                    continue;
                }
                String style = SchemaStyles.FRAME + ";strokeColor="
                        + (frame.stroke == null ? "#2D6FBF" : frame.stroke);
                String label = frame.label == null ? "" : frame.label;
                double w = frame.w <= 0 ? 320 : frame.w;
                double h = frame.h <= 0 ? 220 : frame.h;
                Object cell = cellsById.get(frame.id);
                if (cell == null) {
                    cell = insertVertex(getDefaultParent(), frame.id, label, frame.x, frame.y,
                            w, h, style);
                    cellsById.put(frame.id, cell);
                    insertedFrame = true;
                } else if (update(cell, label, style, frame.x, frame.y, w, h)) {
                    moved.add(cell);
                }
                frameCells.add(cell);
                tooltipsById.put(frame.id, CanvasTooltips.forFrame(frame.label));
            }
            if (insertedFrame) {
                // One call for all of them: sending cells to the back keeps the order they are
                // given in, where one frame at a time reversed it.
                orderCells(true, frameCells.toArray());
            }

            // EVERY BOX ALREADY SPOKEN FOR, so a term with no position goes somewhere free: the
            // frames, the stored positions, and the boxes already on the board. Frames count - a
            // box that is not in a frame has no business inside one, and on Windows a pattern's
            // frame came back with boxes piled on it when frames were free space. Kept apart from
            // the boxes, because a box placed under another goes in the frames that one stands in
            // (1.159.0, Task 8): see placeFor.
            java.util.List<java.awt.Rectangle> frames =
                    new java.util.ArrayList<java.awt.Rectangle>();
            for (CanvasLayout.FrameLayout frame : layout.frames) {
                if (frame != null && frame.id != null) {
                    frames.add(new java.awt.Rectangle((int) frame.x, (int) frame.y,
                            (int) (frame.w <= 0 ? 320 : frame.w),
                            (int) (frame.h <= 0 ? 220 : frame.h)));
                }
            }
            java.util.List<java.awt.Rectangle> taken = new java.util.ArrayList<java.awt.Rectangle>();
            Set<String> drawnNow = new HashSet<String>();
            for (CanvasNode node : projection.getNodes()) {
                drawnNow.add(node.getId());
                CanvasLayout.NodeLayout stored = layout.nodes.get(node.getId());
                Object cell = cellsById.get(node.getId());
                com.mxgraph.model.mxGeometry at =
                        cell == null ? null : getModel().getGeometry(cell);
                if (stored != null) {
                    // One stored without a size, as big as its label, is as big as it is drawn:
                    // counted as 160 x 40, the next box touched it or lay over it (Task 19).
                    double w = stored.w > 0 ? stored.w : at == null ? DEFAULT_W : at.getWidth();
                    double h = stored.h > 0 ? stored.h : at == null ? DEFAULT_H : at.getHeight();
                    taken.add(new java.awt.Rectangle((int) stored.x, (int) stored.y, (int) w,
                            (int) h));
                } else if (at != null) {
                    taken.add(new java.awt.Rectangle(
                            new java.awt.Point((int) at.getX(), (int) at.getY()),
                            roomFor(node, getModel().getStyle(cell), at.getWidth(),
                                    at.getHeight())));
                }
            }
            if (previewing) {
                // What the board hides now - folded away, behind a layer switch, outside Show only
                // this - keeps its place and comes back to it. A box the assistant's preview adds,
                // new or brought on, stays where it is drawn once accepted (N11), so it is placed
                // clear of those places too: Task 19's hand check had a new class kept on top of a
                // box its parent's fold had hidden.
                for (Map.Entry<String, CanvasLayout.NodeLayout> place : layout.nodes.entrySet()) {
                    CanvasLayout.NodeLayout stored = place.getValue();
                    if (stored != null && !drawnNow.contains(place.getKey())) {
                        taken.add(new java.awt.Rectangle((int) stored.x, (int) stored.y,
                                (int) (stored.w <= 0 ? DEFAULT_W : stored.w),
                                (int) (stored.h <= 0 ? WITH_IDENTIFIER_H : stored.h)));
                    }
                }
            }
            Set<String> previewNow = new HashSet<String>();
            for (CanvasNode node : projection.getNodes()) {
                CanvasLayout.NodeLayout stored = layout.nodes.get(node.getId());
                String label = de.fizkarlsruhe.ise.ontoboard.model.Curies.displayLabel(
                        node.getCurie(), node.getLabel(), node.getId());
                String style = styleFor(node, colours, importedOpacity, outlineByNamespace,
                        fillByNamespace);
                java.util.List<String> rows = node.getRows();
                java.util.List<String> rowsWere = rowsBefore.containsKey(node.getId())
                        ? rowsBefore.get(node.getId()) : java.util.Collections.<String>emptyList();
                if (!rows.isEmpty()) {
                    rowsById.put(node.getId(), rows);
                }
                Object cell = cellsById.get(node.getId());
                if (node.isProposed()) {
                    previewNow.add(node.getId());
                }
                // A box the assistant's preview changes, or changed at the last drawing: drawn
                // from its own size, as big as its rows and name need if that is more, and that
                // size not kept - the box is the board's, the rows are not yet (N10 review).
                boolean previewed = stored != null && stored.w > 0 && stored.h > 0
                        && (node.isProposed() || previewDrawn.contains(node.getId()));
                if (cell != null) {
                    com.mxgraph.model.mxGeometry at = getModel().getGeometry(cell);
                    double w = stored != null && stored.w > 0 ? stored.w : at.getWidth();
                    double h = stored != null && stored.h > 0 ? stored.h : at.getHeight();
                    if (previewed) {
                        if (!rows.isEmpty() || !label.equals(getModel().getValue(cell))) {
                            double[] fits = fittedSize(label, style, rows);
                            w = Math.max(w, fits[0]);
                            h = Math.max(h, fits[1]);
                        }
                    } else if (!rows.equals(rowsWere)) {
                        // Rows came or went - a class's data properties drawn in its box, or not
                        // any more: the box takes the size they need, and keeps what it had been
                        // given beyond the size its rows needed before.
                        double[] was = fittedSize(String.valueOf(getModel().getValue(cell)),
                                getModel().getStyle(cell), rowsWere);
                        double[] fits = fittedSize(label, style, rows);
                        w = fits[0] + Math.max(0, w - was[0]);
                        h = fits[1] + Math.max(0, h - was[1]);
                    } else if (!label.equals(getModel().getValue(cell)) || !rows.isEmpty()) {
                        // A new label - renamed, or a folded class's count - gets a box it fits,
                        // never smaller than one somebody sized by hand. So does a box with rows,
                        // at every drawing: a size stored before its rows were drawn in it, as
                        // every board of 1.154.0 was, is never one they spill out of.
                        double[] fits = fittedSize(label, style, rows);
                        w = Math.max(w, fits[0]);
                        h = Math.max(h, fits[1]);
                    }
                    if (!node.isProposed()) {
                        keepTheSize(stored, w, h);
                    }
                    boolean changed = stored == null
                            ? update(cell, label, style, at.getX(), at.getY(), w, h)
                            : update(cell, label, style, stored.x, stored.y, w, h);
                    if (changed) {
                        moved.add(cell);
                    }
                } else {
                    boolean sized = stored != null && stored.w > 0 && stored.h > 0;
                    double[] fitted = sized && rows.isEmpty() ? null
                            : fittedSize(label, style, rows);
                    double w = fitted == null ? stored.w
                            : sized ? Math.max(stored.w, fitted[0]) : fitted[0];
                    double h = fitted == null ? stored.h
                            : sized ? Math.max(stored.h, fitted[1]) : fitted[1];
                    if (sized && !node.isProposed()) {
                        keepTheSize(stored, w, h);
                    }
                    double x;
                    double y;
                    if (stored != null) {
                        x = stored.x;
                        y = stored.y;
                    } else {
                        java.awt.Dimension room = roomFor(node, style, w, h);
                        java.awt.Point free = placeFor(node.getId(), taken, frames, room.width,
                                room.height);
                        x = free.x;
                        y = free.y;
                        // Claimed before the next one is asked for, or they would all be offered
                        // the same slot and stack.
                        taken.add(new java.awt.Rectangle(free, room));
                    }
                    cell = insertVertex(getDefaultParent(), node.getId(), label, x, y, w, h, style);
                    cellsById.put(node.getId(), cell);
                    insertedBox = true;
                }
                tooltipsById.put(node.getId(), CanvasTooltips.forNode(node));
                if (node.hasNote()) {
                    notedIds.add(node.getId());
                }
            }
            previewDrawn = previewNow;

            for (CanvasEdge edge : projection.getEdges()) {
                Object source = cellsById.get(edge.getSourceId());
                Object target = cellsById.get(edge.getTargetId());
                if (source == null || target == null) {
                    continue; // spec section 5.1: both endpoints must be on the canvas
                }
                String style = styleFor(edge);
                Object cell = cellsById.get(edge.getId());
                if (cell != null && (getModel().getTerminal(cell, true) != source
                        || getModel().getTerminal(cell, false) != target)) {
                    removeCells(new Object[] {cell}, false);
                    cellsById.remove(edge.getId());
                    cell = null;
                }
                String words = drawnLabel(edge);
                if (cell == null) {
                    cell = insertEdge(getDefaultParent(), edge.getId(), words, source, target,
                            style);
                    cellsById.put(edge.getId(), cell);
                } else {
                    if (!words.equals(getModel().getValue(cell))) {
                        getModel().setValue(cell, words);
                    }
                    if (!style.equals(getModel().getStyle(cell))) {
                        getModel().setStyle(cell, style);
                    }
                }
                tooltipsById.put(edge.getId(), CanvasTooltips.forEdge(edge, labels));
            }

            // Sticky notes on top, so they are never hidden behind a node - the whole point of
            // one is that somebody reads it.
            java.util.List<Object> notes = new java.util.ArrayList<Object>();
            for (CanvasLayout.NoteLayout note : layout.notes) {
                if (note == null || note.id == null) {
                    continue;
                }
                String style = SchemaStyles.STICKY_NOTE + ";fillColor="
                        + (note.color == null ? "#FFF3B0" : note.color);
                String text = note.text == null ? "" : note.text;
                double w = note.w <= 0 ? 180 : note.w;
                double h = note.h <= 0 ? 120 : note.h;
                Object cell = cellsById.get(note.id);
                if (cell == null) {
                    cell = insertVertex(getDefaultParent(), note.id, text, note.x, note.y, w, h,
                            style);
                    cellsById.put(note.id, cell);
                    insertedBox = true;
                } else {
                    update(cell, text, style, note.x, note.y, w, h);
                }
                notes.add(cell);
                tooltipsById.put(note.id, CanvasTooltips.forNote(note.text));
            }
            if (insertedBox && !notes.isEmpty()) {
                orderCells(false, notes.toArray());
            }
            // Which domain lines are drawn always is read again from the board as drawn now. They
            // are relations on a dense board - see routeEdges and strengthOf - but not counted:
            // short lines beside their class, they would tip pizza-bfo, 145 lines and 18
            // properties beside their class, over DENSE, every relation then drawn straight.
            drawnAlwaysAt = -1;
        } finally {
            getModel().endUpdate();
        }
        if (dense != wasDense) {
            refresh();
            return;
        }
        // A line's strength on a dense board depends on how long it is, and a style is worked
        // out when a cell is first drawn - so the lines of a box that moved are asked again.
        for (Object box : moved) {
            for (Object line : getEdges(box)) {
                com.mxgraph.view.mxCellState state = getView().getState(line);
                if (state != null) {
                    state.setStyle(getCellStyle(line));
                }
            }
        }
    }

    /**
     * Sets a cell's label, style and box, each only where it differs, so an unchanged cell is
     * not touched at all. Returns whether the box moved or changed size.
     */
    private boolean update(Object cell, String value, String style, double x, double y,
            double w, double h) {
        if (!java.util.Objects.equals(value, getModel().getValue(cell))) {
            getModel().setValue(cell, value);
        }
        if (!java.util.Objects.equals(style, getModel().getStyle(cell))) {
            getModel().setStyle(cell, style);
        }
        com.mxgraph.model.mxGeometry geometry = getModel().getGeometry(cell);
        if (geometry != null && geometry.getX() == x && geometry.getY() == y
                && geometry.getWidth() == w && geometry.getHeight() == h) {
            return false;
        }
        com.mxgraph.model.mxGeometry box = geometry == null
                ? new com.mxgraph.model.mxGeometry(x, y, w, h)
                : (com.mxgraph.model.mxGeometry) geometry.clone();
        box.setX(x);
        box.setY(y);
        box.setWidth(w);
        box.setHeight(h);
        getModel().setGeometry(cell, box);
        return true;
    }

    /**
     * Writes a size this drawing gave a box back into its stored place, where it has one. The next
     * drawing reads the stored size again and would undo it: a renamed class's box went back to
     * the width of its old name at the next edit anywhere, its new name wrapped and spilling out,
     * and a box grown for its rows would have shrunk under them. Only the size: where the box
     * stands is the arrangement's, or the hand's.
     */
    private static void keepTheSize(CanvasLayout.NodeLayout stored, double w, double h) {
        if (stored == null) {
            return;
        }
        if (stored.w > 0) {
            stored.w = w;
        }
        if (stored.h > 0) {
            stored.h = h;
        }
    }

    /**
     * A box its label and its rows fit in (1.155.0): the label as {@link #fittedSize(String,
     * String)} fits it, and below it a rule and one line for each row, as {@link RowsShape} paints
     * them. As wide as its longest row, up to {@link #WIDEST}; a longer row is cut short with an
     * ellipsis.
     */
    public double[] fittedSize(String label, String style, java.util.List<String> rows) {
        double[] fits = fittedSize(label, style);
        if (rows == null || rows.isEmpty()) {
            return fits;
        }
        Map<String, Object> resolved = getStylesheet().getCellStyle(style,
                getStylesheet().getDefaultVertexStyle());
        java.awt.Font font = mxUtils.getFont(resolved);
        java.awt.FontMetrics title = mxUtils.getFontMetrics(font);
        java.awt.FontMetrics plain = mxUtils.getFontMetrics(font.deriveFont(java.awt.Font.PLAIN));
        double longest = 0;
        for (String row : rows) {
            longest = Math.max(longest, plain.stringWidth(row) * MEASURED_TO_DRAWN);
        }
        double w = Math.max(fits[0],
                Math.ceil(Math.min(WIDEST, longest + 2 * RowsShape.INSET + 4) / 20) * 20);
        double spacing = mxUtils.getDouble(resolved, mxConstants.STYLE_SPACING, 6);
        double sides = 2 * spacing
                + mxUtils.getDouble(resolved, mxConstants.STYLE_SPACING_LEFT, 0)
                + mxUtils.getDouble(resolved, mxConstants.STYLE_SPACING_RIGHT, 0);
        int lines = 0;
        for (String line : (label == null ? "" : label).split("\n")) {
            lines += Math.max(1, (int) Math.ceil(
                    title.stringWidth(line) * MEASURED_TO_DRAWN / (w - sides - 4)));
        }
        double h = RowsShape.heightOf(
                spacing + mxUtils.getDouble(resolved, mxConstants.STYLE_SPACING_TOP, 0),
                lines * title.getHeight(),
                rows.size() * (plain.getHeight() + mxConstants.LINESPACING));
        return new double[] {w, Math.max(fits[1], Math.ceil(h / 20) * 20)};
    }

    /**
     * A box its label fits in without a word broken across two lines.
     *
     * <p>Every new box was 160 by 60, so {@code classification:Concept} came out as
     * "classification:Conce" over "pt", and a prefixed name over a two-word label ran out of the
     * bottom of its box. Wider up to {@link #WIDEST}, then taller.
     */
    public double[] fittedSize(String label, String style) {
        Map<String, Object> resolved = getStylesheet().getCellStyle(style,
                getStylesheet().getDefaultVertexStyle());
        java.awt.Font font = mxUtils.getFont(resolved);
        java.awt.FontMetrics metrics = mxUtils.getFontMetrics(font);
        // Generous: JGraphX wraps a few pixels inside the box and measures with fractional
        // metrics where these are whole pixels, so a label measured to fit exactly broke its
        // last character onto a line of its own.
        // The hexagon a property is drawn in keeps 22px on either side for its slanted edges,
        // and counting only the plain spacing put obo:BFO_0000050 on two lines in it.
        double sides = 2 * mxUtils.getDouble(resolved, mxConstants.STYLE_SPACING, 6)
                + mxUtils.getDouble(resolved, mxConstants.STYLE_SPACING_LEFT, 0)
                + mxUtils.getDouble(resolved, mxConstants.STYLE_SPACING_RIGHT, 0);
        double padding = sides + 30;
        String[] lines = (label == null ? "" : label).split("\n");
        double longest = 0;
        for (String line : lines) {
            longest = Math.max(longest, metrics.stringWidth(line) * MEASURED_TO_DRAWN);
        }
        double w = Math.ceil(Math.max(DEFAULT_W, Math.min(WIDEST, longest + padding)) / 20) * 20;
        int rows = 0;
        for (String line : lines) {
            rows += Math.max(1, (int) Math.ceil(
                    metrics.stringWidth(line) * MEASURED_TO_DRAWN / (w - sides - 4)));
        }
        // Text height and a little air, on the board's 20px grid: compact enough that a pattern
        // fits on the screen at a size its text can be read at.
        double h = Math.max(DEFAULT_H, rows * metrics.getHeight() + 6);
        return new double[] {w, Math.ceil(h / 20) * 20};
    }

    /**
     * The hierarchy lines from a frame to somewhere else, drawn quietly until an end is selected:
     * two patterns often share BFO's upper classes, each frame's own hierarchy is what a reader has
     * come for, and these otherwise ran across all of it.
     */
    private final Set<String> betweenFrames = new HashSet<String>();

    /**
     * How much wider JGraphX draws text than these whole-pixel metrics say. At 1.08 a label that
     * measured to fit one line wrapped to two, and three lines ran out of a two-line box.
     */
    private static final double MEASURED_TO_DRAWN = 1.15;

    /** The bends of each routed line, by id, in board coordinates. */
    private final Map<String, java.util.List<double[]>> routes =
            new HashMap<String, java.util.List<double[]>>();

    /** Where each routed line's two ends stood when it was routed: x, y, w, h, x, y, w, h. */
    private final Map<String, double[]> routedEnds = new HashMap<String, double[]>();

    /** How many lines the last routing was asked for. */
    private int linesToRoute;

    /**
     * Whether every line drawn has a route. Not on a board with more than {@link #DENSE} relations,
     * whose relations keep the plain connector, nor where a line found no way or the time ran out:
     * those lines keep it too, and may run through boxes. What a status line can say when it is not.
     */
    public boolean isFullyRouted() {
        return !dense && routes.size() >= linesToRoute;
    }

    /** What the routes were worked out for, so a redraw that changed nothing costs nothing. */
    private String routedFor = "";

    /**
     * How long the last routing had, in nanoseconds, when it ran out of time before the end - less
     * than nothing when it was called already late; {@link Long#MIN_VALUE} when it did not run out.
     */
    private long cutShortAfter = Long.MIN_VALUE;

    /** The route each line of the last routing was given, its label's place with it, by id. */
    private final Map<String, EdgeRouter.Route> routedLines =
            new HashMap<String, EdgeRouter.Route>();

    /** Where the boxes stood when the board was last routed, as {@link #boxesOnTheBoard} says it. */
    private String routedBoxes = "";

    /**
     * The route of each line a selection shows, its label's place with it, by id, and where its two
     * ends stood: kept while the line stays shown and the board's own lines stay as they were
     * routed, so that a line on the screen does not move when the selection changes - see
     * {@link #routeShown}.
     */
    private final Map<String, EdgeRouter.Route> shownLines = new HashMap<String, EdgeRouter.Route>();
    private final Map<String, double[]> shownEnds = new HashMap<String, double[]>();

    /** Lines a selection shows that are not routed yet: not drawn until they are, a moment later. */
    private final Set<String> waiting = new java.util.LinkedHashSet<String>();

    /** Lines a selection shows that have no way round the boxes: drawn by the plain connector. */
    private final Set<String> noWay = new HashSet<String>();

    /** How many times the board's own lines have been routed. */
    private int routings;

    /** Which of those routings the shown lines were routed among, and where the boxes stood then. */
    private int shownAmong = -1;
    private String shownBoxes = "";

    /** How many times a box has moved, changed size, come or gone; see {@link #boxesNow}. */
    private long boxChanges;
    private long boxesAskedAt = -1;
    private String boxesAsked = "";

    /** What a selection shows that one moment did not route, routed a slice at a time. */
    private javax.swing.Timer later;

    /**
     * How long the routing a click starts may hold up the board, in nanoseconds; what is left is
     * routed in slices of {@link #SLICE_TIME}, {@link #BETWEEN_SLICES} ms apart, so that whatever
     * a person does meanwhile is answered first. A review of 1.135.1 measured 2 seconds for a click
     * on a class 19 lines met at, with the board held up throughout. Counted, as every routing
     * budget is, on {@link EdgeRouter#now()}: the routing thread's processor time (1.135.2).
     */
    static final long CLICK_TIME = 200_000_000L;
    static final long SLICE_TIME = 150_000_000L;
    private static final int BETWEEN_SLICES = 25;

    /**
     * The route of this line while it still describes where its ends are, or null - a box has moved
     * and the line is drawn by the plain connector until {@link #routeEdges} has run again.
     */
    java.util.List<double[]> routeOf(Object edge) {
        String id = getIdForCell(edge);
        java.util.List<double[]> route = id == null ? null : routes.get(id);
        double[] ends = route == null ? null : routedEnds.get(id);
        if (route == null && id != null && shownLines.containsKey(id)) {
            // A line a selection shows, routed among the others when it was shown - while every box
            // stands where it stood then: a box resized or moved since may stand in its way, and its
            // own two ends are not all it was routed round (1.135.1 review).
            if (!boxesNow().equals(shownBoxes)) {
                return null;
            }
            route = shownLines.get(id).bends;
            ends = shownEnds.get(id);
        }
        if (route == null) {
            return null;
        }
        com.mxgraph.model.mxGeometry from = getModel().getGeometry(getModel().getTerminal(edge, true));
        com.mxgraph.model.mxGeometry to = getModel().getGeometry(getModel().getTerminal(edge, false));
        if (from == null || to == null || ends == null || ends[0] != from.getX()
                || ends[1] != from.getY() || ends[2] != from.getWidth()
                || ends[3] != from.getHeight() || ends[4] != to.getX() || ends[5] != to.getY()
                || ends[6] != to.getWidth() || ends[7] != to.getHeight()) {
            return null;
        }
        return route;
    }

    /**
     * Works out where every line on the board runs - see
     * {@link de.fizkarlsruhe.ise.ontoboard.layout.EdgeRouter}. Worked out for the board as a whole
     * because whether a line can have a lane of its own depends on the others; nothing about it is
     * saved, and a board with too many lines to route keeps the hierarchy's lanes only.
     */
    public void routeEdges() {
        routeEdges(EdgeRouter.now() + EdgeRouter.MOST_TIME);
    }

    /** How much more time a board cut short must be given before it is routed again: 250 ms. */
    private static final long CLEARLY_MORE = 250_000_000L;

    /**
     * The same, with no line looked for after {@code deadline}, a reading of
     * {@link EdgeRouter#now()}: one moment for everything one action does, however often it
     * routes. In 1.135.0 each routing had two seconds of its own, and a single New subclass...
     * routed up to three times on the Swing thread: on a board of 45 classes and 139 lines, 1.3
     * seconds each time.
     *
     * <p>A board routed in full, or as far as the same time took it, is not routed again until
     * something on it changes; one cut short is, when a later call brings more time.
     */
    public void routeEdges(long deadline) {
        routeEdges(deadline, ITS_OWN_WALL_CLOCK);
    }

    /** No wall clock given: the router stops on its own, at three times the budget. */
    static final long ITS_OWN_WALL_CLOCK = Long.MIN_VALUE;

    /**
     * The same, stopped on the wall clock at {@code wallCap}, a reading of
     * {@link System#nanoTime()}, or where the router stops on its own
     * ({@link #ITS_OWN_WALL_CLOCK}): for a test that gives a board all the time it needs on both
     * clocks, so that what is routed never depends on how fast the machine is (1.160.0, T1).
     */
    void routeEdges(long deadline, long wallCap) {
        java.util.List<de.fizkarlsruhe.ise.ontoboard.layout.EdgeRouter.Box> boxes =
                new java.util.ArrayList<de.fizkarlsruhe.ise.ontoboard.layout.EdgeRouter.Box>();
        java.util.List<de.fizkarlsruhe.ise.ontoboard.layout.EdgeRouter.Box> frames =
                new java.util.ArrayList<de.fizkarlsruhe.ise.ontoboard.layout.EdgeRouter.Box>();
        java.util.List<de.fizkarlsruhe.ise.ontoboard.layout.EdgeRouter.Link> links =
                new java.util.ArrayList<de.fizkarlsruhe.ise.ontoboard.layout.EdgeRouter.Link>();
        String placed = boxesOnTheBoard(boxes, frames);
        StringBuilder signature = new StringBuilder(placed);
        java.util.List<double[]> keptChips = new java.util.ArrayList<double[]>();
        Object parent = getDefaultParent();
        java.awt.FontMetrics label = labelMetrics();
        for (int i = 0; i < getModel().getChildCount(parent); i++) {
            Object cell = getModel().getChildAt(parent, i);
            String id = getIdForCell(cell);
            Object from = getModel().getTerminal(cell, true);
            Object to = getModel().getTerminal(cell, false);
            // Not a line that waits for a selection, whether one is made or not: a selection that
            // routed the board again moved the lines already drawn. See routeShown (1.135.1).
            if (id == null || !getModel().isEdge(cell) || from == null || to == null
                    || waitsForFocus(cell)) {
                continue;
            }
            String kind = baseStyleOf(cell);
            boolean hierarchy = isHierarchyLine(kind);
            // Said whatever is routed, so that a label put somewhere draws the board again - on a
            // board too busy to route its relations as well (1.157.0, H6).
            CanvasLayout.LabelLayout kept = de.fizkarlsruhe.ise.ontoboard.layout.LabelPlaces.kept(
                    keptLabels, id, endsOf(cell));
            if (kept != null) {
                signature.append('K').append(id).append(kept.x).append(',').append(kept.y)
                        .append('|');
            }
            if (dense && !hierarchy) {
                continue;
            }
            if (hierarchy && !sameFrame(at(from), at(to), frames)) {
                betweenFrames.add(id);
            } else {
                betweenFrames.remove(id);
            }
            if (kept != null) {
                // Placed by somebody: the router leaves the label where it is, and keeps the other
                // labels, and the lines, off it (1.157.0, H6).
                double[] size = labelSizeOf(cell, label);
                keptChips.add(new double[] {kept.x - size[0] / 2, kept.y - size[1] / 2,
                    kept.x + size[0] / 2, kept.y + size[1] / 2});
                links.add(new EdgeRouter.Link(id, getIdForCell(from), getIdForCell(to), hierarchy,
                        0, 0));
            } else {
                links.add(lineOf(cell, id, hierarchy, label));
            }
            signature.append(id).append('|');
        }
        String now = signature.toString();
        long budget = deadline - EdgeRouter.now();
        // "More time" means clearly more: a review found that every refresh of an unchanged board
        // the router could not finish routed it again for the whole two seconds, because one
        // call's budget came out a few microseconds longer than the last one's.
        if (now.equals(routedFor) && (cutShortAfter == Long.MIN_VALUE
                || budget <= cutShortAfter + CLEARLY_MORE)) {
            if (routeShown(Math.min(deadline, EdgeRouter.now() + firstLook()))) {
                refresh();
            }
            routeTheRest();
            return;
        }
        routedFor = now;
        routedBoxes = placed;
        routings++;
        routes.clear();
        routedEnds.clear();
        routedLines.clear();
        linesToRoute = links.size();
        Map<String, de.fizkarlsruhe.ise.ontoboard.layout.EdgeRouter.Route> found =
                wallCap == ITS_OWN_WALL_CLOCK
                        ? EdgeRouter.routeAround(boxes, frames, links, deadline, keptChips)
                        : EdgeRouter.routeAround(boxes, frames, links, deadline, wallCap,
                                keptChips);
        cutShortAfter = found.size() < links.size() && EdgeRouter.now() > deadline ? budget
                : Long.MIN_VALUE;
        for (Map.Entry<String, de.fizkarlsruhe.ise.ontoboard.layout.EdgeRouter.Route> routed
                : found.entrySet()) {
            Object edge = cellsById.get(routed.getKey());
            if (edge == null) {
                continue;
            }
            com.mxgraph.model.mxGeometry from = getModel().getGeometry(
                    getModel().getTerminal(edge, true));
            com.mxgraph.model.mxGeometry to = getModel().getGeometry(
                    getModel().getTerminal(edge, false));
            routes.put(routed.getKey(), routed.getValue().bends);
            routedLines.put(routed.getKey(), routed.getValue());
            routedEnds.put(routed.getKey(), new double[] {from.getX(), from.getY(), from.getWidth(),
                from.getHeight(), to.getX(), to.getY(), to.getWidth(), to.getHeight()});
            // Where on the line its label sits: -1 at the source to 1 at the target. Directly on
            // the geometry and not through the model, which would be a change to undo.
            com.mxgraph.model.mxGeometry geometry = getModel().getGeometry(edge);
            if (geometry != null) {
                geometry.setX(2 * routed.getValue().labelAt - 1);
                geometry.setY(0);
                geometry.setOffset(null);
            }
        }
        routeShown(Math.min(deadline, EdgeRouter.now() + firstLook()));
        routeTheRest();
        refresh();
    }

    /**
     * Routes the lines a selection shows - a property's domain and range, a class's disjointness,
     * a rule's parts - among the lines already on the board, which keep their routes and their
     * labels' places: see {@link EdgeRouter#routeAmong}. Returns whether a route changed.
     *
     * <p>Found on the egg-boiling study board (1.135.1): these lines were left out of the routing,
     * and selecting a term did not route again, so a line it showed had no route of its own - the
     * dashed "domain" of has specified input ran from the property section straight up through a
     * frame and sideways through three boxes. Routing the board again with them would have moved
     * the lines already drawn on every click, and a board whose arrows jump when a term is
     * selected reads worse than one whose new lines cut across it.
     *
     * <p>Only on a board routed as it stands: while an arrangement moves the boxes there is
     * nothing to route among, and {@link #routeEdges} routes these at its end. Not on a board of
     * more than {@link #DENSE} lines, which routes the hierarchy only: there these keep the plain
     * connector, as its relations do.
     *
     * <p><b>No jumping, for these lines too</b> (1.135.1 review). Every line a selection showed
     * was routed again on every change of it, shortest first, so a line still on the screen gave
     * its lane to a shorter one shown now: click "has specified output" on the study board, then
     * "completely executed planned process", its domain's other end, and the line was drawn
     * elsewhere, its label 850 px away. Now a line keeps its route and its label's place for as
     * long as it stays shown and the board's own lines stay as they are, and only the lines a
     * change shows anew are routed, round both. What is no longer shown gives its route up.
     *
     * <p>Routes what is waiting until {@code deadline}, the first line always, and leaves the rest
     * waiting: see {@link #routeTheRest}. A waiting line is not drawn.
     */
    private boolean routeShown(long deadline) {
        java.util.List<EdgeRouter.Box> boxes = new java.util.ArrayList<EdgeRouter.Box>();
        java.util.List<EdgeRouter.Box> frames = new java.util.ArrayList<EdgeRouter.Box>();
        if (focused.isEmpty() || dense || !boxesOnTheBoard(boxes, frames).equals(routedBoxes)) {
            boolean had = !shownLines.isEmpty() || !waiting.isEmpty() || !noWay.isEmpty();
            forgetShown();
            return had;
        }
        boolean changed = false;
        if (shownAmong != routings) {
            // The board's own lines routed again: what is shown is routed again among them.
            changed = !shownLines.isEmpty() || !noWay.isEmpty();
            forgetShown();
            shownAmong = routings;
            shownBoxes = routedBoxes;
        }
        java.awt.FontMetrics label = labelMetrics();
        java.util.List<EdgeRouter.Link> fixed = new java.util.ArrayList<EdgeRouter.Link>();
        Map<String, EdgeRouter.Route> routed = new HashMap<String, EdgeRouter.Route>();
        Map<String, Object> shown = new java.util.LinkedHashMap<String, Object>();
        Object parent = getDefaultParent();
        for (int i = 0; i < getModel().getChildCount(parent); i++) {
            Object cell = getModel().getChildAt(parent, i);
            String id = getIdForCell(cell);
            if (id == null || !getModel().isEdge(cell)
                    || getModel().getTerminal(cell, true) == null
                    || getModel().getTerminal(cell, false) == null) {
                continue;
            }
            if (waitsForFocus(cell)) {
                if (touchesFocus(cell)) {
                    shown.put(id, cell);
                }
            } else if (routedLines.containsKey(id) && routeOf(cell) != null) {
                fixed.add(lineOf(cell, id, isHierarchyLine(baseStyleOf(cell)), label));
                routed.put(id, routedLines.get(id));
            }
        }
        changed |= shownLines.keySet().retainAll(shown.keySet());
        shownEnds.keySet().retainAll(shown.keySet());
        changed |= noWay.retainAll(shown.keySet());
        waiting.retainAll(shown.keySet());
        for (String id : shown.keySet()) {
            if (!shownLines.containsKey(id) && !noWay.contains(id) && waiting.add(id)) {
                changed = true;
            }
        }
        if (waiting.isEmpty() || EdgeRouter.now() >= deadline) {
            return changed;
        }
        // The lines shown already stay where they are drawn: the new ones go round them as round
        // the board's own.
        for (Map.Entry<String, EdgeRouter.Route> one : shownLines.entrySet()) {
            fixed.add(lineOf(shown.get(one.getKey()), one.getKey(), false, label));
            routed.put(one.getKey(), one.getValue());
        }
        java.util.List<EdgeRouter.Link> links = new java.util.ArrayList<EdgeRouter.Link>();
        for (String id : waiting) {
            links.add(lineOf(shown.get(id), id, false, label));
        }
        Set<String> failed = new HashSet<String>();
        Map<String, EdgeRouter.Route> found = routeAmong(boxes, frames, framesNames(),
                fixed, routed, links, deadline, failed);
        for (Map.Entry<String, EdgeRouter.Route> one : found.entrySet()) {
            Object edge = shown.get(one.getKey());
            if (edge == null || !waiting.remove(one.getKey())) {
                continue;
            }
            com.mxgraph.model.mxGeometry from = getModel().getGeometry(
                    getModel().getTerminal(edge, true));
            com.mxgraph.model.mxGeometry to = getModel().getGeometry(
                    getModel().getTerminal(edge, false));
            shownLines.put(one.getKey(), one.getValue());
            shownEnds.put(one.getKey(), new double[] {from.getX(), from.getY(), from.getWidth(),
                from.getHeight(), to.getX(), to.getY(), to.getWidth(), to.getHeight()});
            labelAt(edge, 2 * one.getValue().labelAt - 1);
        }
        if (found.isEmpty() && failed.isEmpty()) {
            // Not a call that routes the first line it is given, which every call is: a line
            // waiting for ever would never be drawn.
            failed.addAll(waiting);
        }
        for (String id : failed) {
            if (waiting.remove(id)) {
                noWay.add(id);
                labelAt(shown.get(id), 0);
            }
        }
        return true;
    }

    /**
     * Routes the lines a selection shows among the board's: {@link EdgeRouter#routeAmong}, always
     * through this method, so that a test can stand in for the router and see the deadline each
     * routing is given and the event it runs in (1.160.0, T1).
     */
    Map<String, EdgeRouter.Route> routeAmong(java.util.List<EdgeRouter.Box> boxes,
            java.util.List<EdgeRouter.Box> frames, java.util.List<EdgeRouter.Box> names,
            java.util.List<EdgeRouter.Link> fixed, Map<String, EdgeRouter.Route> routed,
            java.util.List<EdgeRouter.Link> links, long deadline, Collection<String> noWay) {
        return EdgeRouter.routeAmong(boxes, frames, names, fixed, routed, links, deadline, noWay);
    }

    /**
     * Where the router put the label of a line drawn along its route, on the board; null for a
     * line drawn otherwise - a box moved since, or bends somebody placed - or without a label.
     * The same test {@link AroundFrames} makes before it draws the route.
     */
    private double[] labelPlace(Object edge) {
        String id = getIdForCell(edge);
        // Where somebody put it, while both its ends stand where they stood (1.157.0, H6): on a
        // board too busy to route as well, and over bends somebody placed.
        CanvasLayout.LabelLayout kept = de.fizkarlsruhe.ise.ontoboard.layout.LabelPlaces.kept(
                keptLabels, id, endsOf(edge));
        if (kept != null) {
            return new double[] {kept.x, kept.y};
        }
        EdgeRouter.Route route = id == null ? null
                : routedLines.containsKey(id) ? routedLines.get(id) : shownLines.get(id);
        com.mxgraph.model.mxGeometry geometry = getModel().getGeometry(edge);
        if (route == null || Double.isNaN(route.labelX) || geometry == null
                || geometry.getPoints() != null && !geometry.getPoints().isEmpty()
                || routeOf(edge) == null) {
            return null;
        }
        return new double[] {route.labelX, route.labelY};
    }

    /** Where on the line its label sits, -1 at the source to 1 at the target. */
    private void labelAt(Object edge, double at) {
        // Directly on the geometry and not through the model, which would be a change to undo.
        com.mxgraph.model.mxGeometry geometry = edge == null ? null : getModel().getGeometry(edge);
        if (geometry != null) {
            geometry.setX(at);
            geometry.setY(0);
            geometry.setOffset(null);
        }
    }

    /** The lines a selection shows given up: none routed, none waiting. */
    private void forgetShown() {
        shownLines.clear();
        shownEnds.clear();
        waiting.clear();
        noWay.clear();
        if (later != null) {
            later.stop();
        }
    }

    /**
     * How long the routing of what a selection shows may take before the board is drawn: a moment
     * on the Swing thread, where somebody is waiting for the board; elsewhere, all the time a
     * routing has.
     */
    private static long firstLook() {
        return javax.swing.SwingUtilities.isEventDispatchThread() ? CLICK_TIME : EdgeRouter.MOST_TIME;
    }

    /**
     * Routes what a selection shows and one moment left waiting: on the Swing thread a slice at a
     * time, each drawn as it is routed, whatever else is to be done going first in between; off
     * it, at once.
     */
    private void routeTheRest() {
        if (waiting.isEmpty()) {
            if (later != null) {
                later.stop();
            }
            return;
        }
        if (!javax.swing.SwingUtilities.isEventDispatchThread()) {
            // Each call routes or gives up the first line waiting, so this ends.
            for (int tries = waiting.size(); tries > 0 && !waiting.isEmpty(); tries--) {
                routeShown(EdgeRouter.now() + EdgeRouter.MOST_TIME);
            }
            return;
        }
        if (later == null) {
            later = new javax.swing.Timer(BETWEEN_SLICES, event -> {
                if (routeShown(EdgeRouter.now() + SLICE_TIME)) {
                    // The lines that came, drawn: those on the board keep what they have.
                    getView().validate();
                    repaint();
                }
                routeTheRest();
            });
            later.setRepeats(false);
        }
        later.restart();
    }

    /**
     * Routes every line a selection shows that still waits for its slice, as the slices would but
     * at once and on the calling thread, and draws them: for a caller that needs every shown line
     * now, as an export does. A picture exported in the moment after a click on a class many lines
     * meet had only the lines that moment routed - 5 of the 19 a click showed on a board of 150
     * boxes (1.135.1 review). Whatever a selection shows after this is routed in slices as before.
     */
    public void routeWaitingLinesNow() {
        if (waiting.isEmpty()) {
            return;
        }
        // Each call routes or gives up the first line waiting, so this ends.
        for (int tries = waiting.size(); tries > 0 && !waiting.isEmpty(); tries--) {
            routeShown(EdgeRouter.now() + EdgeRouter.MOST_TIME);
        }
        // With nothing left, the slices' timer stops.
        routeTheRest();
        // The lines that came, drawn: those on the board keep what they have.
        getView().validate();
        repaint();
    }

    /**
     * Where each frame's name is written, as the board draws it: what the lines a selection shows
     * keep off.
     */
    private java.util.List<EdgeRouter.Box> framesNames() {
        java.util.List<EdgeRouter.Box> names = new java.util.ArrayList<EdgeRouter.Box>();
        Object parent = getDefaultParent();
        for (int i = 0; i < getModel().getChildCount(parent); i++) {
            Object cell = getModel().getChildAt(parent, i);
            com.mxgraph.model.mxGeometry at = getModel().getGeometry(cell);
            if (at == null || !getModel().isVertex(cell)
                    || !SchemaStyles.FRAME.equals(baseStyleOf(cell))) {
                continue;
            }
            String name = getLabel(cell);
            if (name == null || name.trim().isEmpty()) {
                continue;
            }
            com.mxgraph.util.mxRectangle text = mxUtils.getLabelPaintBounds(name,
                    getCellStyle(cell), false, new com.mxgraph.util.mxPoint(),
                    new com.mxgraph.util.mxRectangle(at.getX(), at.getY(), at.getWidth(),
                            at.getHeight()), 1);
            names.add(new EdgeRouter.Box(getIdForCell(cell), text.getX(), text.getY(),
                    text.getWidth(), text.getHeight()));
        }
        return names;
    }

    /**
     * Where the boxes stand, as {@link #boxesOnTheBoard} says it: worked out again only after a
     * box has moved, changed size, come or gone.
     */
    private String boxesNow() {
        if (boxesAskedAt != boxChanges) {
            boxesAsked = boxesOnTheBoard(new java.util.ArrayList<EdgeRouter.Box>(),
                    new java.util.ArrayList<EdgeRouter.Box>());
            boxesAskedAt = boxChanges;
        }
        return boxesAsked;
    }

    /**
     * Every box and frame on the board, as the router takes them, into {@code boxes} and
     * {@code frames}; returns what they are and where they stand, as text.
     */
    private String boxesOnTheBoard(java.util.List<EdgeRouter.Box> boxes,
            java.util.List<EdgeRouter.Box> frames) {
        StringBuilder signature = new StringBuilder();
        Object parent = getDefaultParent();
        for (int i = 0; i < getModel().getChildCount(parent); i++) {
            Object cell = getModel().getChildAt(parent, i);
            String id = getIdForCell(cell);
            com.mxgraph.model.mxGeometry at = getModel().getGeometry(cell);
            if (id == null || !getModel().isVertex(cell) || at == null) {
                continue;
            }
            EdgeRouter.Box box = new EdgeRouter.Box(id, at.getX(), at.getY(), at.getWidth(),
                    at.getHeight());
            (SchemaStyles.FRAME.equals(baseStyleOf(cell)) ? frames : boxes).add(box);
            signature.append(id).append(at.getX()).append(',').append(at.getY()).append(',')
                    .append(at.getWidth()).append(',').append(at.getHeight()).append(';');
        }
        return signature.toString();
    }

    /**
     * The router's input for the board as it stands, gathered as {@link #routeEdges(long)} gathers
     * it: the boxes and frames into the two lists, the lines into {@code links}, in the board's
     * order, each with its label's size (1.156.0). Returns each line's cell, in the same order.
     *
     * <p>A test writes it out, so that a board drawn on another system - in other fonts, so with
     * other boxes and labels - can be routed again here; 1.156.0's first macOS run found two boards
     * that Helvetica Neue's sizes route worse. That test also routes it again and compares, so this
     * and routeEdges cannot drift apart unnoticed.
     */
    java.util.List<Object> routerInput(java.util.List<EdgeRouter.Box> boxes,
            java.util.List<EdgeRouter.Box> frames, java.util.List<EdgeRouter.Link> links) {
        boxesOnTheBoard(boxes, frames);
        java.util.List<Object> cells = new java.util.ArrayList<Object>();
        Object parent = getDefaultParent();
        java.awt.FontMetrics label = labelMetrics();
        for (int i = 0; i < getModel().getChildCount(parent); i++) {
            Object cell = getModel().getChildAt(parent, i);
            String id = getIdForCell(cell);
            if (id == null || !getModel().isEdge(cell) || getModel().getTerminal(cell, true) == null
                    || getModel().getTerminal(cell, false) == null || waitsForFocus(cell)) {
                continue;
            }
            boolean hierarchy = isHierarchyLine(baseStyleOf(cell));
            if (dense && !hierarchy) {
                continue;
            }
            links.add(lineOf(cell, id, hierarchy, label));
            cells.add(cell);
        }
        return cells;
    }

    /** How an arrow's label is measured: in the font an arrow's label is drawn in. */
    private java.awt.FontMetrics labelMetrics() {
        return mxUtils.getFontMetrics(mxUtils.getFont(getStylesheet().getCellStyle(
                SchemaStyles.OBJECT_PROPERTY, getStylesheet().getDefaultEdgeStyle())));
    }

    /** A line as the router takes it: its two ends, whether it is the hierarchy, its label's size. */
    private EdgeRouter.Link lineOf(Object cell, String id, boolean hierarchy,
            java.awt.FontMetrics label) {
        double[] size = labelSizeOf(cell, label);
        return new EdgeRouter.Link(id, getIdForCell(getModel().getTerminal(cell, true)),
                getIdForCell(getModel().getTerminal(cell, false)), hierarchy, size[0], size[1]);
    }

    /**
     * A line's label as the router takes it, width and height: the chip as JGraphX draws it,
     * measured - the text, its 2px spacing and the hairline round it, 6px wider and 5.3px taller
     * than the text (the height was 1.3px short) - and the room a roomy look gives it (1.157.0).
     * No width for a line without a label.
     */
    private double[] labelSizeOf(Object cell, java.awt.FontMetrics label) {
        String[] lines = convertValueToString(cell).split("\n");
        double wide = 0;
        for (String line : lines) {
            wide = Math.max(wide, label.stringWidth(line));
        }
        double high = lines.length * label.getHeight();
        return new double[] {wide <= 0 ? 0 : wide + 6 + 2 * labelRoom, high + 6 + 2 * labelRoom};
    }

    /** Whether a line of this kind is the hierarchy: a subclass, sub-property or type line. */
    private static boolean isHierarchyLine(String kind) {
        return SchemaStyles.SUBCLASS.equals(kind) || SchemaStyles.SUB_PROPERTY.equals(kind)
                || SchemaStyles.TYPE.equals(kind);
    }

    private double[] at(Object box) {
        com.mxgraph.model.mxGeometry geometry = getModel().getGeometry(box);
        return geometry == null ? new double[] {0, 0}
                : new double[] {geometry.getX() + 1, geometry.getY() + 1};
    }

    /** Whether two points are in the same frame, or in none: either way the line is at home. */
    private static boolean sameFrame(double[] one, double[] other,
            java.util.List<de.fizkarlsruhe.ise.ontoboard.layout.EdgeRouter.Box> frames) {
        for (de.fizkarlsruhe.ise.ontoboard.layout.EdgeRouter.Box frame : frames) {
            boolean first = one[0] >= frame.x && one[0] <= frame.x + frame.w && one[1] >= frame.y
                    && one[1] <= frame.y + frame.h;
            boolean second = other[0] >= frame.x && other[0] <= frame.x + frame.w
                    && other[1] >= frame.y && other[1] <= frame.y + frame.h;
            if (first != second) {
                return false;
            }
        }
        return true;
    }

    /**
     * An arrow's label in lines short enough to stand in the gap between two columns. Only what is
     * drawn: the label itself, and the tooltip, stay whole.
     */
    @Override
    public String convertValueToString(Object cell) {
        String text = super.convertValueToString(cell);
        if (!getModel().isEdge(cell)) {
            return text;
        }
        // The arrowhead says it, as a subclass's does; "rdfs:subPropertyOf" on each line of a
        // property hierarchy only sat on the boxes beside it. One the assistant takes away says
        // so, as every struck line does (N10, 1.158.0 review).
        if (SchemaStyles.SUB_PROPERTY.equals(baseStyleOf(cell))) {
            return isStruck(cell) ? "remove" : "";
        }
        return brokenIntoLines(text);
    }

    /** The longest a line of an arrow's label gets, in characters, before it breaks at a space. */
    private static final int LABEL_LINE = 18;

    static String brokenIntoLines(String label) {
        if (label == null || label.length() <= LABEL_LINE) {
            return label;
        }
        StringBuilder lines = new StringBuilder();
        int used = 0;
        for (String word : label.split(" ")) {
            if (used > 0 && used + 1 + word.length() > LABEL_LINE) {
                lines.append('\n');
                used = 0;
            } else if (used > 0) {
                lines.append(' ');
                used++;
            }
            lines.append(word);
            used += word.length();
        }
        return lines.toString();
    }

    /**
     * What is in focus: these terms, and everything an edge joins them to. The rest of the board
     * fades, and on a dense board their quiet relations come forward. Empty for none.
     *
     * <p>Drawing only - nothing in the model changes, so focusing is never an undo step, never
     * saved, and never sent to a collaborator.
     */
    public void setFocus(Collection<String> ids) {
        boolean none = ids == null || ids.isEmpty();
        if (none && focused.isEmpty()) {
            // Nothing in focus before or after: the board is drawn as it is. It used to be
            // reloaded anyway, after every drawing - 180ms each time on a board of 660 terms.
            return;
        }
        Set<String> before = new HashSet<String>(focused);
        focused.clear();
        lit.clear();
        if (ids != null) {
            for (String id : ids) {
                if (id != null && !isAnnotationId(id)) {
                    focused.add(id);
                }
            }
        }
        if (!focused.isEmpty()) {
            lit.addAll(focused);
            for (Object edge : mxGraphModel.getChildCells(getModel(), getDefaultParent(), false,
                    true)) {
                String source = getIdForCell(getModel().getTerminal(edge, true));
                String target = getIdForCell(getModel().getTerminal(edge, false));
                if (focused.contains(source) || focused.contains(target)) {
                    lit.add(source);
                    lit.add(target);
                }
            }
        }
        // What the selection shows, routed round the boxes and the lines already drawn, which
        // stay where they are (1.135.1): for a moment, and what that leaves a moment later, so a
        // click on a class many lines meet does not hold the board up (1.135.1 review). The same
        // selection again, while lines it shows still wait, leaves them to the slices.
        if (!focused.equals(before) || waiting.isEmpty()) {
            routeShown(EdgeRouter.now() + firstLook());
        }
        routeTheRest();
        refresh();
    }

    public boolean isDense() {
        return dense;
    }

    /**
     * Lines behind boxes in a picture too. The board's own component honours
     * {@link #isKeepEdgesInBackground}; the renderer behind Export image draws in model order, and
     * edges are inserted after the nodes they join - so every exported line ran over the labels it
     * passed.
     */
    @Override
    public void drawCell(com.mxgraph.canvas.mxICanvas canvas, Object cell) {
        if (drawnOnly != null && getModel().getParent(cell) == getDefaultParent()
                && !drawnOnly.contains(cell)) {
            // A picture of part of the board (H5, 1.156.0).
            return;
        }
        if (cell != getDefaultParent() || !isKeepEdgesInBackground()) {
            super.drawCell(canvas, cell);
            return;
        }
        drawState(canvas, getView().getState(cell), true);
        int count = getModel().getChildCount(cell);
        // A filled frame, then the lines, then the boxes: see isFilledFrame.
        for (int pass = 0; pass < 3; pass++) {
            for (int i = 0; i < count; i++) {
                Object child = getModel().getChildAt(cell, i);
                boolean frame = isFilledFrame(child);
                boolean edge = getModel().isEdge(child);
                if (pass == 0 ? frame : pass == 1 ? edge : !edge && !frame) {
                    drawCell(canvas, child);
                }
            }
        }
    }

    /**
     * Whether this cell is a frame with a fill, as on Cards, where a frame is a white panel
     * (1.159.0). It is drawn before the lines, so that it stays behind every line and every box:
     * the board draws its lines before its boxes, a frame among them, and the panel hid every
     * line inside it. A frame without a fill, Classic's, is drawn among the boxes, as in 1.158.0.
     */
    public boolean isFilledFrame(Object cell) {
        if (!getModel().isVertex(cell) || !SchemaStyles.FRAME.equals(baseStyleOf(cell))) {
            return false;
        }
        Object fill = getCellStyle(cell).get(mxConstants.STYLE_FILLCOLOR);
        return fill != null && !mxConstants.NONE.equals(fill);
    }

    /**
     * The board's cells a picture draws while it is drawn, or null for all (H5, 1.156.0). The
     * states are worked out for every cell, as for the whole board; only the drawing leaves the
     * rest out, so a line is drawn between its ends as the board draws it.
     */
    private java.util.Set<Object> drawnOnly;

    /** What {@code paint} gives, drawn with only these cells of the board. */
    public <T> T drawingOnly(java.util.Collection<Object> cells,
            java.util.function.Supplier<T> paint) {
        java.util.Set<Object> was = drawnOnly;
        drawnOnly = cells == null ? null : new java.util.HashSet<Object>(cells);
        try {
            return paint.get();
        } finally {
            drawnOnly = was;
        }
    }

    @Override
    public Map<String, Object> getCellStyle(Object cell) {
        Map<String, Object> style = super.getCellStyle(cell);
        int strength = strengthOf(cell);
        if (strength >= 100) {
            return style;
        }
        Map<String, Object> drawn = new HashMap<String, Object>(style);
        drawn.put(mxConstants.STYLE_OPACITY, Math.min(strength,
                mxUtils.getInt(style, mxConstants.STYLE_OPACITY, 100)));
        drawn.put(mxConstants.STYLE_TEXT_OPACITY, getModel().isVertex(cell)
                ? Math.max(strength, FADED_TEXT) : strength);
        return drawn;
    }

    /**
     * Disjointness, domains and ranges wait until one of their ends is in focus: on the larger of
     * the two ontologies measured they were 104 and 112 lines, crossing the board in every
     * direction, and each says something only about the term it touches.
     */
    @Override
    public boolean isCellVisible(Object cell) {
        if (!super.isCellVisible(cell)) {
            return false;
        }
        return !isHiddenUntilInFocus(cell);
    }

    /**
     * Whether this is a line that waits until one of its ends is selected: on any board, since 1.135.1.
     * A property's domain and range run from its box in the property section across the whole board,
     * and on a pattern of forty terms those were most of what the eye met. Each says something only
     * about the term it touches, so that is when it is drawn.
     */
    private boolean isHiddenUntilInFocus(Object cell) {
        if (focused == null || waiting == null || !getModel().isEdge(cell)) {
            return false;
        }
        // Shown by the selection and not routed yet: drawn a moment later, when it is, rather than
        // straight through the boxes meanwhile (1.135.1 review).
        return waitsForFocus(cell) && (!touchesFocus(cell) || waiting.contains(getIdForCell(cell)));
    }

    /**
     * Whether this line is of a kind that waits until one of its ends is selected - see above -
     * but for the domain line of a property beside its class, which is drawn always, and a line
     * between two properties, which waits only when they stand apart (1.135.1).
     */
    private boolean waitsForFocus(Object cell) {
        // What the assistant proposes, or takes away, is what its preview is there to show, and the
        // bar counts it (N10, 1.158.0 review).
        if (isPreview(cell)) {
            return false;
        }
        String kind = baseStyleOf(cell);
        if (SchemaStyles.DOMAIN_RANGE.equals(kind)) {
            return !domainLinesDrawnAlways().contains(getIdForCell(cell));
        }
        if (SchemaStyles.SUB_PROPERTY.equals(kind) || SchemaStyles.INVERSE.equals(kind)) {
            return standApart(getModel().getTerminal(cell, true),
                    getModel().getTerminal(cell, false));
        }
        return SchemaStyles.DISJOINT.equals(kind) || SchemaStyles.RULE_PART.equals(kind);
    }

    /**
     * Whether two properties stand apart: one beside a class, its domain line drawn always, and
     * the other not beside that class - beside another, or in its section (1.135.1). A line
     * between two such would cross the board from the one place to the other, as a range does,
     * and waits for a selection as a range does.
     *
     * <p>Found on the egg-boiling board: has role stood beside independent continuant in a
     * pattern's frame at the top, has characteristic, its super-property, with no domain class on
     * the board, in the Object properties frame at the bottom, and their is-a line ran 1,000 to
     * 1,900 px down the board, the parent below its child. Keeping has role in the section with
     * its super-property instead sent pizza's has base and has topping back there as well, under
     * has component, which has no domain. Two properties beside the same class, or both in their
     * section, stand together, and the line between them is drawn as it always was; so is a
     * chain's line, which ends at the chain's node.
     */
    private boolean standApart(Object one, Object other) {
        if (one == null || other == null || !isPropertyBox(one) || !isPropertyBox(other)) {
            return false;
        }
        domainLinesDrawnAlways();
        String here = standingBeside.get(getIdForCell(one));
        String there = standingBeside.get(getIdForCell(other));
        return here == null ? there != null : !here.equals(there);
    }

    private int strengthOf(Object cell) {
        String id = getIdForCell(cell);
        // Null while mxGraph's constructor builds the view, before this class's fields exist.
        if (focused == null || id == null || isAnnotationId(id)) {
            return 100;
        }
        // The assistant's preview is there to be looked at, whatever is selected: it was faded with
        // the rest, and a new class's line to its parent was as quiet as any out of a frame (Task
        // 19, 1.158.0).
        if (isPreview(cell)) {
            return 100;
        }
        if (getModel().isEdge(cell)) {
            if (!focused.isEmpty()) {
                return touchesFocus(cell) ? 100 : FADED;
            }
            String kind = baseStyleOf(cell);
            if (betweenFrames.contains(id)) {
                return QUIET;
            }
            // A domain line shown without a selection is one drawn always, a relation (1.135.1).
            return dense && (SchemaStyles.OBJECT_PROPERTY.equals(kind)
                    || SchemaStyles.ONLY.equals(kind) || SchemaStyles.COUNT.equals(kind)
                    || SchemaStyles.NOT.equals(kind) || SchemaStyles.DATA_PROPERTY.equals(kind)
                    || SchemaStyles.INVERSE.equals(kind) || SchemaStyles.DOMAIN_RANGE.equals(kind)
                    || lengthOf(cell) > LONG) ? QUIET : 100;
        }
        return focused.isEmpty() || lit.contains(id) ? 100 : FADED;
    }

    private double lengthOf(Object edge) {
        com.mxgraph.model.mxGeometry from = getModel().getGeometry(getModel().getTerminal(edge,
                true));
        com.mxgraph.model.mxGeometry to = getModel().getGeometry(getModel().getTerminal(edge,
                false));
        return from == null || to == null ? 0 : Math.hypot(from.getCenterX() - to.getCenterX(),
                from.getCenterY() - to.getCenterY());
    }

    private boolean touchesFocus(Object edge) {
        return focused.contains(getIdForCell(getModel().getTerminal(edge, true)))
                || focused.contains(getIdForCell(getModel().getTerminal(edge, false)));
    }

    private String baseStyleOf(Object cell) {
        String style = getModel().getStyle(cell);
        return style == null ? "" : style.split(";", 2)[0];
    }

    /**
     * Whether this id belongs to a sticky note or a frame rather than to a term.
     *
     * <p>The canvas keys everything by id, and a note's id is a generated one rather than an IRI.
     * Anything that treats a cell as a term - selection, axiom removal, expanding neighbours -
     * has to be able to tell them apart, and asking the ontology would say "not found" for both a
     * note and a term that has been deleted.
     */
    public static boolean isAnnotationId(String id) {
        return id != null && (id.startsWith(NOTE_ID_PREFIX) || id.startsWith(FRAME_ID_PREFIX));
    }

    /** Prefixes that make a canvas annotation recognisable by its id alone. */
    public static final String NOTE_ID_PREFIX = "ontoboard-note-";
    public static final String FRAME_ID_PREFIX = "ontoboard-frame-";

    /** Cell id to the tooltip {@link #render} worked out for it. Cleared and rebuilt with the
     * cells, so it can never describe a cell that is no longer there. */
    private final Map<String, String> tooltipsById = new HashMap<String, String>();

    /**
     * Cell id to the rows {@link #render} drew in its box below its name (1.155.0): a class's data
     * properties and keys, drawn UML-like. Cleared and rebuilt with the cells, as the tooltips are,
     * and read at paint time by {@link RowsShape}.
     */
    private final Map<String, java.util.List<String>> rowsById =
            new HashMap<String, java.util.List<String>>();

    /** The rows a class's box holds below its name - its data properties and keys - or none. */
    public java.util.List<String> rowsOf(Object cell) {
        java.util.List<String> rows = cell == null ? null : rowsById.get(getIdForCell(cell));
        return rows == null ? java.util.Collections.<String>emptyList() : rows;
    }

    /**
     * Which drawn terms carry an editorial note, for {@link NoteBadgeLayer}.
     *
     * <p>Filled during {@code render} from the projection, like the tooltips, rather than read from the
     * ontology at paint time. Paint runs on every scroll and hover; a lookup per node per repaint would
     * put the OWL API on the paint path, and a badge that disagreed with the tooltip beside it would be
     * worse than either.
     */
    private final java.util.Set<String> notedIds = new java.util.LinkedHashSet<String>();

    /** The terms drawn with a note, in the order they were drawn. */
    public java.util.Set<String> getNotedIds() {
        return java.util.Collections.unmodifiableSet(notedIds);
    }

    /**
     * Whether the board shows a part of itself: Show only this and its neighbours, where the
     * frames stay as the whole board has them and a frame may hold no box shown (D18, 1.156.0).
     */
    private boolean showingPart;

    public void setShowingPart(boolean part) {
        showingPart = part;
    }

    public boolean isShowingPart() {
        return showingPart;
    }

    public Object getCellForId(String id) {
        return id == null ? null : cellsById.get(id);
    }

    /** Takes a frame or a note off the board, its entry in the index with it. */
    void removeAnnotation(String id) {
        Object cell = isAnnotationId(id) ? cellsById.remove(id) : null;
        if (cell != null) {
            removeCells(new Object[] {cell}, false);
        }
    }

    /**
     * Every cell that stands for one entity: a box with that IRI, and each arrow about it.
     *
     * <p><b>Why this is not a second index.</b> Since 1.75.0 a property on the board is usually
     * an arrow rather than a box, and one property owns as many arrows as it has axioms - a
     * {@code hasTopping} is on every pizza. Keyed into a map, the first arrow would win, which
     * arrow that is depends on the order the projection happened to emit its axioms, and
     * selecting the property from Prot&eacute;g&eacute;'s tree would jump the board to an
     * arbitrary one of them - measured 400px away from the one the reader was looking at, and not
     * stable across reloads. So the question is answered by asking every cell, and the answer is
     * all of them.
     *
     * <p>A linear scan because a board is a few hundred cells and this runs on a click, and
     * because an index would be one more thing that can disagree with {@link #render} - which
     * destroys and recreates every cell.
     */
    public java.util.List<Object> getCellsForEntity(String iri) {
        java.util.List<Object> found = new java.util.ArrayList<Object>();
        if (iri == null) {
            return found;
        }
        Object box = cellsById.get(iri);
        if (box != null) {
            // First, so a property that is on the board as a box is what gets centred rather
            // than one of its own arrows.
            found.add(box);
        }
        for (Map.Entry<String, Object> entry : cellsById.entrySet()) {
            if (entry.getValue() == box) {
                continue;
            }
            if (iri.equals(de.fizkarlsruhe.ise.ontoboard.model.PropertyEdgeId
                    .propertyIn(entry.getKey()))) {
                found.add(entry.getValue());
            }
        }
        return found;
    }

    /**
     * Only board furniture can be edited in place.
     *
     * <p>A term node's label is its {@code rdfs:label}. Renaming it is an ontology edit with its own
     * conversation - a dialog, provenance, a shared session to publish to - and not a side effect of
     * a double click. An edge's label is the property it stands for, which is the same argument.
     * Sticky notes and frames belong to the board alone, so they are exactly the cells this allows.
     */
    @Override
    public boolean isCellEditable(Object cell) {
        String id = getIdForCell(cell);
        return id != null && isAnnotationId(id) && getModel().isVertex(cell);
    }

    public String getIdForCell(Object cell) {
        return cell instanceof mxCell ? ((mxCell) cell).getId() : null;
    }

    /**
     * What the cell is, in words, from the tooltip {@link #render} built for it.
     *
     * <p>This used to return the cell's id. For a node that is its IRI, which is true but partial;
     * for everything else it was an internal string, so hovering an arrow gave
     * {@code rest|some|http://…#Pizza|http://…#hasTopping|http://…#PizzaTopping} and hovering a
     * sticky note gave {@code ontoboard-note-3f2a1b9c}. See {@link CanvasTooltips} for what they say
     * now.
     *
     * <p>Falls back to the id, which keeps a cell inserted by something other than {@code render}
     * from having no tooltip at all, and then to mxGraph's own behaviour for a cell with no id.
     */
    /**
     * Every tooltip, by cell id, for something that needs the text without a pointer.
     *
     * <p>A pinned card is built from the same string a hover would show, so the two cannot
     * disagree about what a term is.
     */
    public Map<String, String> tooltips() {
        return java.util.Collections.unmodifiableMap(tooltipsById);
    }

    @Override
    public String getToolTipForCell(Object cell) {
        String id = getIdForCell(cell);
        if (id == null) {
            return super.getToolTipForCell(cell);
        }
        String tooltip = tooltipsById.get(id);
        return tooltip != null ? tooltip : id;
    }

    /**
     * The style a node would be drawn with, for a test.
     *
     * <p>Rendering needs a live mxGraph; the decision about which marker wins does not, and it is
     * the part that can be wrong in a way nobody notices.
     */
    static String styleForTesting(CanvasNode node) {
        return styleFor(node, new PrefixColours(new java.util.HashMap<String, String>()),
                SchemaStyles.IMPORTED_OPACITY, true, false);
    }

    /**
     * Appends an inline {@code strokeColor} override to the named style, so every namespace
     * gets a distinguishable outline while the shape still says what kind of thing it is.
     * mxGraph reads {@code "styleName;key=value"} as style-plus-overrides.
     */
    private static String styleFor(CanvasNode node, PrefixColours colours, int importedOpacity,
            boolean outlineByNamespace, boolean fillByNamespace) {
        // Border WEIGHT for a note, because every other channel is taken and says something
        // else: the shape says what kind of thing it is, the stroke colour says which namespace
        // it came from, and a dash would read as "inferred", which is what dashed edges mean two
        // lines down. Weight is the one free channel, and it reads as emphasis rather than as a
        // different kind of thing - which is right, since a note does not change what the term is.
        // An unsatisfiable class takes the namespace colour's channel. Which vocabulary a term
        // came from stops mattering the moment the reasoner says it can have no instances, and a
        // modelling error visible only to somebody who knows which shade of blue to look for is
        // not visible.
        // Outlined by kind, the stylesheet's outline for the kind shows (1.157.0, H6). So does it
        // on a class expression's box or a literal's, which has no namespace, and so no colour or
        // fill of one (1.159.0, N3).
        // What the assistant proposes takes the outline from everything else, as an unsatisfiable
        // class takes it from the namespace: while the preview shows, that it is not yet stated is
        // what matters about it (N10, 1.158.0).
        String stroke = node.isProposed() ? SchemaStyles.PROPOSED_INK
                : node.isUnsatisfiable() ? SchemaStyles.UNSATISFIABLE_STROKE
                : outlineByNamespace ? colours.colourFor(node.getId()) : null;
        // Filled by namespace, each namespace's fill (1.157.0, H6). An unsatisfiable class is
        // filled as the key shows it, which the board did not do.
        String fill = node.isUnsatisfiable() ? SchemaStyles.UNSATISFIABLE_FILL
                : fillByNamespace ? colours.fillFor(node.getId()) : null;
        boolean cls = node.getKind() == de.fizkarlsruhe.ise.ontoboard.model.NodeKind.CLASS;
        // A defined class has a badge as well as its label's ≡, which reads as = at 13 px.
        boolean defined = cls && node.getLabel() != null && node.getLabel().startsWith("≡ ");
        // A class drawn UML-like holds its rows below its name, so the name goes to the top.
        boolean rows = cls && !node.getRows().isEmpty();
        String shape = rows ? (defined ? RowsShape.DEFINED : RowsShape.NAME)
                : defined ? DefinedClassShape.NAME : null;
        return baseStyleFor(node) + (stroke == null ? "" : ";strokeColor=" + stroke)
                + (fill == null ? "" : ";fillColor=" + fill)
                + (shape == null ? "" : ";shape=" + shape)
                + (rows ? ";" + mxConstants.STYLE_VERTICAL_ALIGN + "=" + mxConstants.ALIGN_TOP : "")
                + (node.hasNote() || node.isUnsatisfiable()
                        ? ";strokeWidth=" + SchemaStyles.NOTED_STROKE_WIDTH : "")
                // Opacity for an imported term - the one channel the four above leave free, and the
                // only one that also survives a PNG or SVG export.
                + (node.isImported() ? ";opacity=" + importedOpacity : "")
                + (node.isProposed() ? PROPOSED_DASH : "");
    }

    /**
     * Whether this cell is the assistant's preview (N10, 1.158.0): a box it adds or changes, a line
     * it adds or strikes - each drawn with the proposal's dash, which nothing else on the board
     * carries in its own style.
     */
    public boolean isPreview(Object cell) {
        String style = cell == null ? null : getModel().getStyle(cell);
        return style != null && style.endsWith(PROPOSED_DASH);
    }

    /** Whether this is a line the assistant's preview strikes (N10, 1.158.0). */
    private boolean isStruck(Object cell) {
        String style = getModel().getStyle(cell);
        return style != null && style.contains(";" + mxConstants.STYLE_STROKECOLOR + "="
                + SchemaStyles.REMOVED_INK);
    }

    /**
     * The lines with an end on a box of the assistant's preview (N10, 1.158.0): such a box is drawn
     * bigger for the rows it would have, and its lines' ends with it, though nothing moved.
     */
    public java.util.Set<String> linesAtPreviewBoxes() {
        Set<String> lines = new HashSet<String>();
        for (Object cell : mxGraphModel.getChildCells(getModel(), getDefaultParent(), false, true)) {
            String id = getIdForCell(cell);
            if (id != null && (isPreview(getModel().getTerminal(cell, true))
                    || isPreview(getModel().getTerminal(cell, false)))) {
                lines.add(id);
            }
        }
        return lines;
    }

    /** The proposal's dash, appended to a proposed box's or line's style (N10, 1.158.0). */
    private static final String PROPOSED_DASH = ";" + mxConstants.STYLE_DASHED + "=1;"
            + mxConstants.STYLE_DASH_PATTERN + "=" + SchemaStyles.PROPOSED_DASH;

    /** A proposed or struck line's width: see {@link SchemaStyles#PROPOSED_LINE_WIDTH}. */
    private static final String PROPOSED_WEIGHT = ";" + mxConstants.STYLE_STROKEWIDTH + "="
            + SchemaStyles.PROPOSED_LINE_WIDTH;

    /**
     * What a line says on the board: a line the proposal takes away says so, before what it is
     * (N10, 1.158.0). Not in the model, whose label decides the line's style - "∀ knows" is drawn
     * as "only".
     */
    private static String drawnLabel(CanvasEdge edge) {
        if (!edge.isRemoved()) {
            return edge.getLabel();
        }
        return edge.getLabel().isEmpty() ? "remove" : "remove: " + edge.getLabel();
    }

    /**
     * Each property on the board whose domain lines reach exactly one class box, with that class,
     * by property: which properties stand beside a class, as the board's lines say it - see
     * {@link de.fizkarlsruhe.ise.ontoboard.layout.PropertiesBeside#classes}. Every line counts,
     * drawn or waiting for a selection.
     */
    public Map<String, String> propertiesBesideTheirClass() {
        java.util.List<String[]> domains = new java.util.ArrayList<String[]>();
        for (Object edge : mxGraphModel.getChildCells(getModel(), getDefaultParent(), false,
                true)) {
            Object from = getModel().getTerminal(edge, true);
            Object to = getModel().getTerminal(edge, false);
            if (from == null || to == null || !de.fizkarlsruhe.ise.ontoboard.layout
                    .PropertiesBeside.isDomainLine(getIdForCell(edge))) {
                continue;
            }
            String property = baseStyleOf(from);
            if ((SchemaStyles.OBJECT_PROPERTY_NODE.equals(property)
                    || SchemaStyles.DATA_PROPERTY_NODE.equals(property))
                    && SchemaStyles.CLASS.equals(baseStyleOf(to))) {
                domains.add(new String[] {getIdForCell(from), getIdForCell(to)});
            }
        }
        return de.fizkarlsruhe.ise.ontoboard.layout.PropertiesBeside.classes(domains);
    }

    private boolean isPropertyBox(Object cell) {
        String style = baseStyleOf(cell);
        return SchemaStyles.OBJECT_PROPERTY_NODE.equals(style)
                || SchemaStyles.DATA_PROPERTY_NODE.equals(style);
    }

    /** The domain lines drawn whatever is selected, and the box changes they were found at. */
    private Set<String> drawnAlways = new HashSet<String>();
    /** The class each property whose domain line is drawn always stands beside, by property. */
    private Map<String, String> standingBeside = new HashMap<String, String>();
    private long drawnAlwaysAt = -1;

    /**
     * The domain lines of the properties standing beside their class: a property's line to the
     * one class it stands beside, while its box stands where the arrangement puts it beside that
     * class - see {@link de.fizkarlsruhe.ise.ontoboard.layout.PropertiesBeside#standsBeside} -
     * and the two stand in the same frame or both in none (1.135.1).
     *
     * <p>Not every such property's line. A board saved by an earlier build keeps its places until
     * it is arranged, and there a property whose domain is one class stands in the Object
     * properties frame, far from its class: its line waits for a selection, as it did, rather than
     * crossing the board for good. So does the line of a property Hierarchical or Circle placed,
     * or a hand moved away. Worked out again when a box has moved, changed size,
     * come or gone, and after every drawing.
     */
    private Set<String> domainLinesDrawnAlways() {
        if (drawnAlways != null && standingBeside != null && drawnAlwaysAt == boxChanges) {
            return drawnAlways;
        }
        Set<String> found = new HashSet<String>();
        Map<String, String> standing = new HashMap<String, String>();
        Map<String, String> beside = propertiesBesideTheirClass();
        if (!beside.isEmpty()) {
            java.util.List<EdgeRouter.Box> frames = new java.util.ArrayList<EdgeRouter.Box>();
            for (Object cell : getChildVertices(getDefaultParent())) {
                com.mxgraph.model.mxGeometry at = getModel().getGeometry(cell);
                if (at != null && SchemaStyles.FRAME.equals(baseStyleOf(cell))) {
                    frames.add(new EdgeRouter.Box(getIdForCell(cell), at.getX(), at.getY(),
                            at.getWidth(), at.getHeight()));
                }
            }
            // How far down each class's properties may reach: one height for each property.
            Map<String, java.util.List<Double>> heights =
                    new HashMap<String, java.util.List<Double>>();
            for (Map.Entry<String, String> property : beside.entrySet()) {
                Object box = getCellForId(property.getKey());
                com.mxgraph.model.mxGeometry at = box == null ? null : getModel().getGeometry(box);
                if (at != null) {
                    java.util.List<Double> of = heights.get(property.getValue());
                    if (of == null) {
                        of = new java.util.ArrayList<Double>();
                        heights.put(property.getValue(), of);
                    }
                    of.add(at.getHeight());
                }
            }
            for (Object edge : mxGraphModel.getChildCells(getModel(), getDefaultParent(), false,
                    true)) {
                String id = getIdForCell(edge);
                Object from = getModel().getTerminal(edge, true);
                Object to = getModel().getTerminal(edge, false);
                String cls = from == null ? null : beside.get(getIdForCell(from));
                if (to != null && cls != null && cls.equals(getIdForCell(to))
                        && de.fizkarlsruhe.ise.ontoboard.layout.PropertiesBeside.isDomainLine(id)
                        && standsBeside(from, to, heights.get(cls))
                        && sameFrame(at(from), at(to), frames)) {
                    found.add(id);
                    standing.put(getIdForCell(from), cls);
                }
            }
        }
        drawnAlways = found;
        standingBeside = standing;
        drawnAlwaysAt = boxChanges;
        return found;
    }

    /** Whether a property's box stands beside a class's box, as the Outline puts it there. */
    private boolean standsBeside(Object property, Object cls, java.util.List<Double> heights) {
        com.mxgraph.model.mxGeometry p = getModel().getGeometry(property);
        com.mxgraph.model.mxGeometry c = getModel().getGeometry(cls);
        return p != null && c != null && heights != null
                && de.fizkarlsruhe.ise.ontoboard.layout.PropertiesBeside.standsBeside(
                        new double[] {p.getX(), p.getY(), p.getWidth(), p.getHeight()},
                        new double[] {c.getX(), c.getY(), c.getWidth(), c.getHeight()}, heights);
    }

    /** The style a node is drawn with, without its colours: what kind of box it is. */
    static String nodeStyle(CanvasNode node) {
        return baseStyleFor(node);
    }

    /** The style a line is drawn with. */
    static String lineStyle(CanvasEdge edge) {
        return styleFor(edge);
    }

    private static String baseStyleFor(CanvasNode node) {
        switch (node.getKind()) {
            case INDIVIDUAL: return SchemaStyles.INDIVIDUAL;
            case DATATYPE:   return SchemaStyles.DATATYPE;
            case LITERAL:    return SchemaStyles.LITERAL;
            case EXPRESSION: return SchemaStyles.EXPRESSION;
            case OBJECT_PROPERTY: return SchemaStyles.OBJECT_PROPERTY_NODE;
            case DATA_PROPERTY:   return SchemaStyles.DATA_PROPERTY_NODE;
            case CLASS:
            default:         return SchemaStyles.CLASS;
        }
    }

    /**
     * A line's kind's style, and over it the proposal's colour and dash when the assistant
     * proposes it - or a faded tint of the colour when its proposal takes the line away, its words
     * in the full colour (N10, 1.158.0).
     */
    private static String styleFor(CanvasEdge edge) {
        // Heavier than any kind of line too: the board's own are dashed in reds as well. The dash
        // stays last, which is how the board tells the preview's cells from its own.
        if (edge.isProposed()) {
            return kindStyleFor(edge) + ";" + mxConstants.STYLE_STROKECOLOR + "="
                    + SchemaStyles.PROPOSED_INK + ";" + mxConstants.STYLE_FONTCOLOR + "="
                    + SchemaStyles.PROPOSED_INK + PROPOSED_WEIGHT + PROPOSED_DASH;
        }
        if (edge.isRemoved()) {
            return kindStyleFor(edge) + ";" + mxConstants.STYLE_STROKECOLOR + "="
                    + SchemaStyles.REMOVED_INK + ";" + mxConstants.STYLE_FONTCOLOR + "="
                    + SchemaStyles.PROPOSED_INK + PROPOSED_WEIGHT + PROPOSED_DASH;
        }
        return kindStyleFor(edge);
    }

    private static String kindStyleFor(CanvasEdge edge) {
        switch (edge.getKind()) {
            case SUBCLASS:        return SchemaStyles.SUBCLASS;
            case DATA_PROPERTY:   return SchemaStyles.DATA_PROPERTY;
            case TYPE:            return SchemaStyles.TYPE;
            case SUB_PROPERTY:    return SchemaStyles.SUB_PROPERTY;
            case DISJOINT:        return SchemaStyles.DISJOINT;
            case INVERSE:         return SchemaStyles.INVERSE;
            case DOMAIN_RANGE:    return SchemaStyles.DOMAIN_RANGE;
            case RULE_PART:       return SchemaStyles.RULE_PART;
            case INFERRED_SUBCLASS: return SchemaStyles.INFERRED_SUBCLASS;
            case INFERRED_TYPE:   return SchemaStyles.INFERRED_TYPE;
            case OBJECT_PROPERTY:
            default:              return restrictionStyle(edge.getLabel());
        }
    }

    /** By the symbol its label starts with: {@code ∀}, a count, {@code ¬}, or existential. */
    static String restrictionStyle(String label) {
        String text = label == null ? "" : label.trim();
        if (text.startsWith("\u2200")) {
            return SchemaStyles.ONLY;
        }
        if (text.startsWith("\u2265") || text.startsWith("\u2264") || text.startsWith("= ")) {
            return SchemaStyles.COUNT;
        }
        if (text.startsWith("\u00AC")) {
            return SchemaStyles.NOT;
        }
        return SchemaStyles.OBJECT_PROPERTY;
    }
}

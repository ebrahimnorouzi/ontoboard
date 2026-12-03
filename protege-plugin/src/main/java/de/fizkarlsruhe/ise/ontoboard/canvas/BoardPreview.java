package de.fizkarlsruhe.ise.ontoboard.canvas;

import com.mxgraph.util.mxRectangle;
import de.fizkarlsruhe.ise.ontoboard.layout.CanvasLayout;
import de.fizkarlsruhe.ise.ontoboard.layout.EdgeRouter;
import de.fizkarlsruhe.ise.ontoboard.model.Projection;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Board settings' preview of the open board (1.157.0, H6): the terms selected, or else the boxes in
 * view, at most {@link #MOST}, drawn on a copy in the look being edited - arranged in its
 * arrangement, routed, its properties as rows or as boxes - so that every setting shows as it would
 * on the board. The preview drew a fixed sample of five boxes, which said little about a board of
 * sixty.
 *
 * <p>The open board is read once, when the preview is made, and never changed.
 */
public final class BoardPreview {

    /** The most boxes a preview draws. */
    public static final int MOST = 40;

    /** How long a preview's routing may take, on the router's clock: 300 ms. */
    static final long DEADLINE = 300_000_000L;

    /** How the board draws these of its terms in a look: UML-like, or each property a box. */
    public interface Drawn {
        Projection draw(BoardLook look, Set<String> members);
    }

    private final Set<String> members;
    private final Map<String, double[]> boxes;
    private final Drawn drawn;

    private BoardPreview(Set<String> members, Map<String, double[]> boxes, Drawn drawn) {
        this.members = members;
        this.boxes = boxes;
        this.drawn = drawn;
    }

    /**
     * A preview of this board: the terms among {@code selected}, or else the boxes that meet
     * {@code inView} - from the top left, as a person reads - or else the board's first boxes;
     * {@link #MOST} at most. Null for a board with no terms.
     *
     * @param inView the part of the board in the window, in the board's coordinates
     */
    public static BoardPreview of(SchemaGraph board, Collection<String> selected, mxRectangle inView,
            Drawn drawn) {
        Map<String, double[]> all = CanvasLayouts.boxesOf(board);
        List<String> terms = new ArrayList<String>();
        for (String id : all.keySet()) {
            if (!SchemaGraph.isAnnotationId(id)) {
                terms.add(id);
            }
        }
        if (terms.isEmpty()) {
            return null;
        }
        Set<String> members = new LinkedHashSet<String>();
        for (String id : terms) {
            if (selected.contains(id) && members.size() < MOST) {
                members.add(id);
            }
        }
        if (members.isEmpty()) {
            List<String> seen = new ArrayList<String>();
            for (String id : terms) {
                double[] box = all.get(id);
                if (inView != null && box[0] < inView.getX() + inView.getWidth()
                        && inView.getX() < box[0] + box[2]
                        && box[1] < inView.getY() + inView.getHeight()
                        && inView.getY() < box[1] + box[3]) {
                    seen.add(id);
                }
            }
            final Map<String, double[]> at = all;
            Collections.sort(seen, (one, other) -> {
                int down = Double.compare(at.get(one)[1], at.get(other)[1]);
                return down != 0 ? down : Double.compare(at.get(one)[0], at.get(other)[0]);
            });
            for (String id : seen.isEmpty() ? terms : seen) {
                if (members.size() < MOST) {
                    members.add(id);
                }
            }
        }
        Map<String, double[]> boxes = new LinkedHashMap<String, double[]>();
        for (String id : members) {
            boxes.put(id, all.get(id).clone());
        }
        return new BoardPreview(members, boxes, drawn);
    }

    /** The terms the preview draws. */
    public Set<String> members() {
        return Collections.unmodifiableSet(members);
    }

    /**
     * Draws the preview in this look: its terms where the board has them, then arranged in the
     * look's arrangement and routed within {@link #DEADLINE}.
     */
    public void drawIn(SchemaGraph preview, BoardLook look) {
        preview.useLook(look);
        Projection projection = drawn.draw(look, members);
        if (projection == null) {
            return;
        }
        CanvasLayout layout = new CanvasLayout();
        for (Map.Entry<String, double[]> box : boxes.entrySet()) {
            CanvasLayout.NodeLayout at = new CanvasLayout.NodeLayout(box.getValue()[0],
                    box.getValue()[1]);
            at.w = box.getValue()[2];
            at.h = box.getValue()[3];
            layout.nodes.put(box.getKey(), at);
        }
        preview.render(projection, layout);
        CanvasLayouts.apply(preview, arrangementOf(look), look, false);
        preview.routeEdges(EdgeRouter.now() + DEADLINE);
    }

    /** The arrangement a look lays a board out in; the Outline for one it does not know. */
    private static CanvasLayouts.Algorithm arrangementOf(BoardLook look) {
        try {
            return CanvasLayouts.Algorithm.valueOf(look.get(BoardLook.ARRANGEMENT));
        } catch (RuntimeException unknown) {
            return CanvasLayouts.Algorithm.SECTIONS;
        }
    }
}

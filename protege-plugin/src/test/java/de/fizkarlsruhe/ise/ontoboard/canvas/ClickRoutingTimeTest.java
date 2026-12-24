package de.fizkarlsruhe.ise.ontoboard.canvas;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.layout.CanvasLayout;
import de.fizkarlsruhe.ise.ontoboard.layout.EdgeRouter;
import de.fizkarlsruhe.ise.ontoboard.layout.FramedGroup;
import de.fizkarlsruhe.ise.ontoboard.layout.RouterAccess;
import de.fizkarlsruhe.ise.ontoboard.model.CanvasEdge;
import de.fizkarlsruhe.ise.ontoboard.model.CanvasNode;
import de.fizkarlsruhe.ise.ontoboard.model.NodeKind;
import de.fizkarlsruhe.ise.ontoboard.model.OntologyProjection;
import de.fizkarlsruhe.ise.ontoboard.model.Projection;
import java.awt.AWTEvent;
import java.awt.EventQueue;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;

/**
 * A click answers at once, and the lines it shows follow a moment later, routed: none is drawn
 * straight through the boxes while it waits.
 *
 * <p>Found by a review of 1.135.1: every selection routed what it showed on the Swing thread, with
 * the two seconds the whole board's routing gets. On a board of 150 boxes whose properties' domains
 * and ranges meet at two upper classes, as in a BFO-based application ontology, a click on one of
 * them held the board for 2 seconds and still left 3 of its 19 lines drawn straight through 8
 * boxes; selecting every term held it for 2.2 seconds.
 *
 * <p>What is held to here is what the board decides (1.160.0, T1): the click's own routing is
 * given at most {@link SchemaGraph#CLICK_TIME}, and what it leaves is routed in slices of at most
 * {@link SchemaGraph#SLICE_TIME}, each an event of its own on the Swing thread, so that whatever a
 * person does meanwhile comes first. The router stands in as {@link LineByLineBoard}: one line a
 * call, with all the time that line needs, so that a click always leaves lines waiting and every
 * line is routed, however fast or busy the machine. Until 1.160.0 this timed the Swing thread on
 * the real router, and failed beside a Maven run on another system for a board that did no more
 * work. How much the router searches for each of these lines is held to its steps by
 * {@code ClickRoutingStepsTest}.
 */
class ClickRoutingTimeTest {

    private static final String NS = "urn:hub#";

    /** 6 frames of 20 classes and a section of 30 properties: see {@link #board(SchemaGraph)}. */
    static SchemaGraph board() {
        return board(new SchemaGraph());
    }

    /**
     * 6 frames of 20 classes, 30 relations, and a section of 30 properties under them, two thirds
     * of whose domains are the first class of the first frame and two thirds of whose ranges are the
     * first class of the second, drawn on {@code graph}.
     */
    static <G extends SchemaGraph> G board(G graph) {
        java.util.Random random = new java.util.Random(1351L);
        int frames = 6;
        int each = 20;
        String[] words = {"process", "quality", "material", "device", "specimen", "data set",
            "report", "role", "function", "value", "unit", "property", "measurement", "setting",
            "sample", "plan", "site", "agent", "event", "document"};
        List<CanvasNode> nodes = new ArrayList<CanvasNode>();
        List<CanvasEdge> edges = new ArrayList<CanvasEdge>();
        CanvasLayout row = new CanvasLayout();
        List<FramedGroup.Placement> planned = new ArrayList<FramedGroup.Placement>();
        for (int f = 0; f < frames; f++) {
            List<String> ids = new ArrayList<String>();
            Map<String, double[]> sizes = new HashMap<String, double[]>();
            Map<String, String> names = new HashMap<String, String>();
            Map<String, String> parents = new HashMap<String, String>();
            for (int t = 0; t < each; t++) {
                String id = NS + "f" + f + "t" + t;
                String label = words[random.nextInt(words.length)] + " "
                        + words[random.nextInt(words.length)] + " " + f + "." + t;
                ids.add(id);
                nodes.add(new CanvasNode(id, NodeKind.CLASS, label));
                sizes.put(id, graph.fittedSize(label, SchemaStyles.CLASS));
                names.put(id, label);
                if (t > 0 && random.nextInt(5) < 3) {
                    String parent = NS + "f" + f + "t" + random.nextInt(t);
                    parents.put(id, parent);
                    edges.add(new CanvasEdge("sub|" + id, id, parent, "", CanvasEdge.Kind.SUBCLASS));
                }
            }
            FramedGroup.Placement placement = FramedGroup.plan("Frame " + f, ids, row, sizes,
                    parents, names);
            FramedGroup.withId(placement.getFrame(), SchemaGraph.FRAME_ID_PREFIX + f);
            row.frames.add(placement.getFrame());
            row.nodes.putAll(placement.getNodes());
            planned.add(placement);
        }
        FramedGroup.wrap(planned);
        String[] verbs = {"has part", "is about", "has input", "has output", "realizes",
            "has quality", "has value", "located in", "participates in", "concretizes"};
        for (int r = 0; r < 30; r++) {
            int from = random.nextInt(frames);
            int to = random.nextInt(10) < 7 ? from : random.nextInt(frames);
            String source = NS + "f" + from + "t" + random.nextInt(each);
            String target = NS + "f" + to + "t" + random.nextInt(each);
            if (!source.equals(target)) {
                edges.add(new CanvasEdge("rel|" + r, source, target,
                        OntologyProjection.SOME + verbs[random.nextInt(verbs.length)],
                        CanvasEdge.Kind.OBJECT_PROPERTY));
            }
        }
        double bottom = 0;
        for (CanvasLayout.FrameLayout frame : row.frames) {
            bottom = Math.max(bottom, frame.y + frame.h);
        }
        double top = bottom + 120;
        int properties = 30;
        int perRow = 6;
        CanvasLayout.FrameLayout section = new CanvasLayout.FrameLayout();
        section.id = CanvasLayouts.SECTION_PREFIX + "object-properties";
        section.label = "Object properties";
        section.x = 40;
        section.y = top;
        section.w = perRow * 300 + 40;
        section.h = (properties + perRow - 1) / perRow * 100 + 80;
        section.stroke = "#B35C00";
        row.frames.add(section);
        for (int p = 0; p < properties; p++) {
            String id = NS + "p" + p;
            nodes.add(new CanvasNode(id, NodeKind.OBJECT_PROPERTY, verbs[p % verbs.length] + " " + p));
            CanvasLayout.NodeLayout at = new CanvasLayout.NodeLayout(80 + (p % perRow) * 300,
                    top + 44 + (p / perRow) * 100);
            at.w = 220;
            at.h = 60;
            row.nodes.put(id, at);
            String domain = random.nextInt(3) < 2 ? NS + "f0t0"
                    : NS + "f" + random.nextInt(frames) + "t" + random.nextInt(each);
            String range = random.nextInt(3) < 2 ? NS + "f1t0"
                    : NS + "f" + random.nextInt(frames) + "t" + random.nextInt(each);
            edges.add(new CanvasEdge("domain|" + id + "|" + domain, id, domain, "domain",
                    CanvasEdge.Kind.DOMAIN_RANGE));
            if (!range.equals(domain)) {
                edges.add(new CanvasEdge("range|" + id + "|" + range, id, range, "range",
                        CanvasEdge.Kind.DOMAIN_RANGE));
            }
        }
        graph.render(new Projection(nodes, edges), row);
        return graph;
    }

    private static boolean waits(SchemaGraph graph, Object edge) {
        String style = graph.getModel().getStyle(edge);
        String kind = style == null ? "" : style.split(";", 2)[0];
        return SchemaStyles.DISJOINT.equals(kind) || SchemaStyles.DOMAIN_RANGE.equals(kind)
                || SchemaStyles.RULE_PART.equals(kind);
    }

    private static List<Object> edges(SchemaGraph graph) {
        List<Object> edges = new ArrayList<Object>();
        Object parent = graph.getDefaultParent();
        for (int i = 0; i < graph.getModel().getChildCount(parent); i++) {
            Object cell = graph.getModel().getChildAt(parent, i);
            if (graph.getModel().isEdge(cell)) {
                edges.add(cell);
            }
        }
        return edges;
    }

    private static boolean touches(SchemaGraph graph, Object edge, Collection<String> focus) {
        return focus.contains(graph.getIdForCell(graph.getModel().getTerminal(edge, true)))
                || focus.contains(graph.getIdForCell(graph.getModel().getTerminal(edge, false)));
    }

    /** The lines the selection shows that are drawn without a route: straight, through boxes. */
    private static Set<String> drawnPlain(SchemaGraph graph) {
        Set<String> plain = new LinkedHashSet<String>();
        for (Object edge : edges(graph)) {
            if (waits(graph, edge) && graph.isCellVisible(edge) && graph.routeOf(edge) == null) {
                plain.add(graph.getIdForCell(edge));
            }
        }
        return plain;
    }

    /** The lines the selection shows that are not yet drawn with a route. */
    private static Set<String> notYetRouted(SchemaGraph graph, Collection<String> focus) {
        Set<String> left = new LinkedHashSet<String>();
        for (Object edge : edges(graph)) {
            if (waits(graph, edge) && touches(graph, edge, focus)
                    && (!graph.isCellVisible(edge) || graph.routeOf(edge) == null)) {
                left.add(graph.getIdForCell(edge));
            }
        }
        return left;
    }

    private static List<String> terms(SchemaGraph graph) {
        List<String> ids = new ArrayList<String>();
        for (Object cell : graph.getChildVertices(graph.getDefaultParent())) {
            String id = graph.getIdForCell(cell);
            if (id != null && !SchemaGraph.isAnnotationId(id)) {
                ids.add(id);
            }
        }
        return ids;
    }

    /** Every line the selection shows that is drawn with a route, and the points it is drawn at. */
    private static Map<String, String> drawnRouted(SchemaGraph graph) {
        Map<String, String> drawn = new HashMap<String, String>();
        for (Object edge : edges(graph)) {
            if (waits(graph, edge) && graph.isCellVisible(edge) && graph.routeOf(edge) != null) {
                StringBuilder points = new StringBuilder();
                for (com.mxgraph.util.mxPoint p : graph.getView().getState(edge).getAbsolutePoints()) {
                    points.append(p.getX()).append(',').append(p.getY()).append(' ');
                }
                drawn.put(graph.getIdForCell(edge), points.toString());
            }
        }
        return drawn;
    }

    /**
     * Selects {@code ids} on the Swing thread, as a click does, and follows what happens after:
     * every routing the click and the slices after it ask for, every line drawn without a route
     * meanwhile, and every line that moved once it was drawn.
     */
    private static void clickAndFollow(LineByLineBoard graph, List<String> ids, String what)
            throws Exception {
        graph.forgetRoutings();
        AWTEvent[] click = new AWTEvent[1];
        int[] waiting = new int[1];
        SwingUtilities.invokeAndWait(() -> {
            click[0] = EventQueue.getCurrentEvent();
            graph.setFocus(ids);
            graph.getView().validate();
            waiting[0] = notYetRouted(graph, ids).size();
        });
        Set<String> plain = new LinkedHashSet<String>();
        Set<String> left = new LinkedHashSet<String>();
        Map<String, String> first = new HashMap<String, String>();
        Set<String> moved = new LinkedHashSet<String>();
        long started = System.nanoTime();
        // Never, for lines given all the time they need: a guard, not a measure.
        long until = started + 120_000_000_000L;
        while (System.nanoTime() < until) {
            SwingUtilities.invokeAndWait(() -> {
                graph.getView().validate();
                plain.addAll(drawnPlain(graph));
                for (Map.Entry<String, String> line : drawnRouted(graph).entrySet()) {
                    String before = first.get(line.getKey());
                    if (before == null) {
                        first.put(line.getKey(), line.getValue());
                    } else if (!before.equals(line.getValue())) {
                        moved.add(line.getKey());
                    }
                }
                left.clear();
                left.addAll(notYetRouted(graph, ids));
            });
            if (left.isEmpty()) {
                break;
            }
            Thread.sleep(15);
        }
        long followed = (System.nanoTime() - started) / 1_000_000;
        List<LineByLineBoard.Routing> routings = graph.routings();
        System.out.println(what + ": the click left " + waiting[0] + " lines waiting, all routed "
                + followed + "ms later; " + routings.size() + " routings, the first "
                + (routings.isEmpty() ? "none" : routings.get(0)) + "; drawn without a route "
                + "meanwhile: " + plain + "; left: " + left);
        List<LineByLineBoard.Routing> inTheClick = new ArrayList<LineByLineBoard.Routing>();
        List<LineByLineBoard.Routing> after = new ArrayList<LineByLineBoard.Routing>();
        for (LineByLineBoard.Routing routing : routings) {
            assertTrue(!routing.wholeBoard,
                    what + ": the board's own lines routed again for a click: " + routing);
            assertTrue(routing.onTheEventThread && routing.event != null,
                    what + ": routed outside the Swing thread's events: " + routing);
            (routing.event == click[0] ? inTheClick : after).add(routing);
        }
        assertEquals(1, inTheClick.size(), what + ": routings in the click's own event");
        assertTrue(inTheClick.get(0).given() <= SchemaGraph.CLICK_TIME, what + ": the click's "
                + "routing was given " + inTheClick.get(0).given() / 1_000_000 + "ms, not "
                + SchemaGraph.CLICK_TIME / 1_000_000);
        assertTrue(waiting[0] > 0,
                what + ": the click left no line waiting, and nothing here shows the slices");
        Set<AWTEvent> slices = Collections.newSetFromMap(new IdentityHashMap<AWTEvent, Boolean>());
        for (LineByLineBoard.Routing routing : after) {
            assertTrue(routing.given() <= SchemaGraph.SLICE_TIME, what + ": a slice was given "
                    + routing.given() / 1_000_000 + "ms, not "
                    + SchemaGraph.SLICE_TIME / 1_000_000);
            assertTrue(slices.add(routing.event),
                    what + ": two routings in one event after the click: " + routing);
        }
        assertEquals(waiting[0], after.size(),
                what + ": slices after the click, one for each line it left waiting");
        assertEquals(Collections.emptySet(), plain,
                what + ": lines drawn straight, through the boxes, before they were routed");
        assertEquals(Collections.emptySet(), left, what + ": lines never routed");
        assertEquals(Collections.emptySet(), moved,
                what + ": lines drawn that moved while the others came");
        BoardMeasures measured = new BoardMeasures(what, graph);
        List<String> through = new ArrayList<String>();
        for (String one : measured.through) {
            if (one.startsWith("domain ") || one.startsWith("range ")) {
                through.add(one);
            }
        }
        assertEquals(new ArrayList<String>(), through, what + ": revealed lines through boxes");
    }

    /** The board, its own lines routed with all the time they need, as a stand-in routes. */
    static LineByLineBoard routedBoard() {
        LineByLineBoard graph = board(new LineByLineBoard());
        graph.routeEdges(EdgeRouter.now() + RouterAccess.ALL_THE_TIME,
                System.nanoTime() + RouterAccess.ALL_THE_TIME);
        graph.getView().validate();
        return graph;
    }

    @Test
    void aClickOnAClassManyLinesMeetAtAnswersAtOnceAndItsLinesFollowRouted() throws Exception {
        LineByLineBoard graph = routedBoard();
        assertTrue(!graph.isDense() && graph.isFullyRouted(), "a board the router routes in full");
        Set<String> base = new HashSet<String>();
        for (Object edge : edges(graph)) {
            if (!waits(graph, edge)) {
                base.add(graph.getIdForCell(edge));
            }
        }
        assertTrue(base.size() > 90 && base.size() < SchemaGraph.DENSE, base.size() + " lines");

        clickAndFollow(graph, Collections.singletonList(NS + "f1t0"), "the range class");
        clickAndFollow(graph, Collections.singletonList(NS + "f0t0"), "the domain class");
    }

    @Test
    void selectingEveryTermAnswersAtOnceAndTheLinesFollowRouted() throws Exception {
        LineByLineBoard graph = routedBoard();
        clickAndFollow(graph, terms(graph), "every term");
    }
}

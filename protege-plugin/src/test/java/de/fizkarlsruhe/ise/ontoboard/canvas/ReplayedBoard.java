package de.fizkarlsruhe.ise.ontoboard.canvas;

import de.fizkarlsruhe.ise.ontoboard.layout.EdgeRouter;
import de.fizkarlsruhe.ise.ontoboard.layout.RouterAccess;
import de.fizkarlsruhe.ise.ontoboard.layout.RouterReplay;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A board PatternBoardsTest wrote out (1.156.0) - here, or on another system, such as the macOS
 * job, where the board is drawn in Helvetica Neue - measured as it was drawn there, and routed
 * again here and measured as this router draws it.
 *
 * <p>The router's input is everything that decides a route, so a board routed again here from what
 * the macOS job wrote has the Mac's routes, line for line, whatever font this system has; what the
 * router does with that board here is what it does with it on a Mac.
 */
final class ReplayedBoard {

    /** How far a line stops before the box it points at: SchemaStyles' target perimeter spacing. */
    static final double SHORT_OF_ITS_TARGET = 3;

    final String board;
    final String system;
    final RouterReplay replay;
    /** The lines as drawn where the board was written: id, hierarchy, source, target, points, chip, name. */
    final List<String[]> drawnLines = new ArrayList<String[]>();
    /** The boxes as drawn there: id, x, y, w, h, name. */
    final List<String[]> drawnBoxes = new ArrayList<String[]>();
    /** The lines this router left unrouted when the board was routed again here. */
    final List<String> unrouted = new ArrayList<String>();
    /** The router's steps when the board was routed again here: see {@link #routedHere}. */
    long steps;

    private ReplayedBoard(List<String> records) {
        String name = "";
        String where = "";
        for (String record : records) {
            String[] f = record.split("\t", -1);
            if ("board".equals(f[0])) {
                name = f[1];
            } else if ("system".equals(f[0])) {
                where = record.substring("system\t".length()).replace('\t', ' ');
            } else if ("drawnline".equals(f[0])) {
                drawnLines.add(java.util.Arrays.copyOfRange(f, 1, f.length));
            } else if ("drawnbox".equals(f[0])) {
                drawnBoxes.add(java.util.Arrays.copyOfRange(f, 1, f.length));
            }
        }
        board = name;
        system = where;
        replay = RouterReplay.read(records);
    }

    static ReplayedBoard read(Path file) throws IOException {
        return new ReplayedBoard(Files.readAllLines(file, StandardCharsets.UTF_8));
    }

    static ReplayedBoard of(List<String> records) {
        return new ReplayedBoard(records);
    }

    /** The lines as the system that wrote the board drew them. */
    BoardMeasures asDrawn() {
        List<BoardMeasures.Line> lines = new ArrayList<BoardMeasures.Line>();
        for (String[] line : drawnLines) {
            lines.add(new BoardMeasures.Line(line[6], Boolean.parseBoolean(line[1]), line[2],
                    line[3], RouterReplay.parsePoints(line[4]).toArray(new double[0][])));
        }
        return new BoardMeasures(board, lines, boxes());
    }

    /**
     * The lines routed again here from what the board's router was given there, drawn as the board
     * draws a routed line. A line this router does not route is left out, and named in
     * {@link #unrouted}. Routed with all the time it needs on both clocks, so that the router's
     * steps alone decide, however slow or busy the machine (1.160.0, T1); {@link #steps} says how
     * many it took.
     */
    BoardMeasures routedHere() {
        long before = EdgeRouter.searchedOnThisThread();
        Map<String, EdgeRouter.Route> routes = EdgeRouter.routeAround(replay.boxes, replay.frames,
                replay.links, EdgeRouter.now() + RouterAccess.ALL_THE_TIME,
                System.nanoTime() + RouterAccess.ALL_THE_TIME,
                java.util.Collections.<double[]>emptyList());
        steps = EdgeRouter.searchedOnThisThread() - before;
        List<BoardMeasures.Line> lines = new ArrayList<BoardMeasures.Line>();
        unrouted.clear();
        for (Map.Entry<String, double[][]> line : rebuilt(routes).entrySet()) {
            String[] drawn = drawnLine(line.getKey());
            if (line.getValue() == null) {
                unrouted.add(drawn[6]);
                continue;
            }
            lines.add(new BoardMeasures.Line(drawn[6], Boolean.parseBoolean(drawn[1]), drawn[2],
                    drawn[3], line.getValue()));
        }
        return new BoardMeasures(board, lines, boxes());
    }

    /**
     * Every line drawn where the board was written, by its id, rebuilt from the routes it had
     * there: what this system draws of that board's routes. Null for a line that had none.
     */
    Map<String, double[][]> rebuiltAsWritten() {
        Map<String, double[][]> rebuilt = new java.util.LinkedHashMap<String, double[][]>();
        Map<String, EdgeRouter.Box> boxes = boxesById();
        Map<String, EdgeRouter.Link> links = linksById();
        for (String[] drawn : drawnLines) {
            List<double[]> bends = replay.routed.get(drawn[0]);
            EdgeRouter.Link link = links.get(drawn[0]);
            rebuilt.put(drawn[0], bends == null || link == null ? null
                    : RouterReplay.drawn(boxes.get(RouterReplay.sourceOf(link)), bends,
                            boxes.get(RouterReplay.targetOf(link)), SHORT_OF_ITS_TARGET));
        }
        return rebuilt;
    }

    private Map<String, double[][]> rebuilt(Map<String, EdgeRouter.Route> routes) {
        Map<String, double[][]> rebuilt = new java.util.LinkedHashMap<String, double[][]>();
        Map<String, EdgeRouter.Box> boxes = boxesById();
        Map<String, EdgeRouter.Link> links = linksById();
        for (String[] drawn : drawnLines) {
            EdgeRouter.Route route = routes.get(drawn[0]);
            EdgeRouter.Link link = links.get(drawn[0]);
            rebuilt.put(drawn[0], route == null || link == null ? null
                    : RouterReplay.drawn(boxes.get(RouterReplay.sourceOf(link)), route.bends,
                            boxes.get(RouterReplay.targetOf(link)), SHORT_OF_ITS_TARGET));
        }
        return rebuilt;
    }

    private String[] drawnLine(String id) {
        for (String[] line : drawnLines) {
            if (line[0].equals(id)) {
                return line;
            }
        }
        throw new IllegalArgumentException(id);
    }

    private List<BoardMeasures.Box> boxes() {
        List<BoardMeasures.Box> boxes = new ArrayList<BoardMeasures.Box>();
        for (String[] box : drawnBoxes) {
            boxes.add(new BoardMeasures.Box(box[5], box[0], new double[] {
                Double.parseDouble(box[1]), Double.parseDouble(box[2]),
                Double.parseDouble(box[3]), Double.parseDouble(box[4])}));
        }
        return boxes;
    }

    private Map<String, EdgeRouter.Box> boxesById() {
        Map<String, EdgeRouter.Box> byId = new HashMap<String, EdgeRouter.Box>();
        for (EdgeRouter.Box box : replay.boxes) {
            byId.put(box.id, box);
        }
        return byId;
    }

    private Map<String, EdgeRouter.Link> linksById() {
        Map<String, EdgeRouter.Link> byId = new HashMap<String, EdgeRouter.Link>();
        for (EdgeRouter.Link link : replay.links) {
            byId.put(RouterReplay.idOf(link), link);
        }
        return byId;
    }
}

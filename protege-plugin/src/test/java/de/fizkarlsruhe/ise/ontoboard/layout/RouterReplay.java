package de.fizkarlsruhe.ise.ontoboard.layout;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A board as the router was given it, and the routes it gave back, as lines of text - written on one
 * system and routed again on another (1.156.0).
 *
 * <p>The router takes boxes, frames and lines with their labels' sizes, and nothing else; the boxes'
 * and labels' sizes are what the system's fonts made of the terms' names. So a board written where
 * the board is drawn in Helvetica Neue, on a Mac, routes here exactly as it did there, whatever font
 * this system has: 1.156.0's first macOS run found two boards Helvetica Neue's sizes route worse,
 * which no font installed here reproduces.
 *
 * <p>One record a line, tab-separated, numbers as Java writes a double: {@code box} and
 * {@code frame} (id, x, y, w, h), {@code link} (id, source, target, hierarchy, label width, label
 * height), in the order the router was given them, and {@code route} (id, the bends as x,y;x,y).
 * Other records are skipped by {@link #read}.
 */
public final class RouterReplay {

    public final List<EdgeRouter.Box> boxes = new ArrayList<EdgeRouter.Box>();
    public final List<EdgeRouter.Box> frames = new ArrayList<EdgeRouter.Box>();
    public final List<EdgeRouter.Link> links = new ArrayList<EdgeRouter.Link>();
    /** The bends each line was given where the board was written, by the line's id. */
    public final Map<String, List<double[]>> routed = new LinkedHashMap<String, List<double[]>>();

    private RouterReplay() {
    }

    /** The router's input, and the bends each line was given, by the line's id, as records. */
    public static String write(List<EdgeRouter.Box> boxes, List<EdgeRouter.Box> frames,
            List<EdgeRouter.Link> links, Map<String, List<double[]>> bends) {
        StringBuilder text = new StringBuilder();
        for (EdgeRouter.Box box : boxes) {
            text.append(box("box", box));
        }
        for (EdgeRouter.Box frame : frames) {
            text.append(box("frame", frame));
        }
        for (EdgeRouter.Link link : links) {
            text.append("link\t").append(link.id).append('\t').append(link.source).append('\t')
                    .append(link.target).append('\t').append(link.hierarchy).append('\t')
                    .append(link.labelW).append('\t').append(link.labelH).append('\n');
        }
        for (EdgeRouter.Link link : links) {
            List<double[]> route = bends.get(link.id);
            if (route != null) {
                text.append("route\t").append(link.id).append('\t').append(points(route))
                        .append('\n');
            }
        }
        return text.toString();
    }

    /** The records written by {@link #write}, read back; records of other kinds are skipped. */
    public static RouterReplay read(List<String> records) {
        RouterReplay replay = new RouterReplay();
        for (String record : records) {
            String[] f = record.split("\t", -1);
            if ("box".equals(f[0]) || "frame".equals(f[0])) {
                EdgeRouter.Box box = new EdgeRouter.Box(f[1], Double.parseDouble(f[2]),
                        Double.parseDouble(f[3]), Double.parseDouble(f[4]),
                        Double.parseDouble(f[5]));
                ("box".equals(f[0]) ? replay.boxes : replay.frames).add(box);
            } else if ("link".equals(f[0])) {
                replay.links.add(new EdgeRouter.Link(f[1], f[2], f[3], Boolean.parseBoolean(f[4]),
                        Double.parseDouble(f[5]), Double.parseDouble(f[6])));
            } else if ("route".equals(f[0])) {
                replay.routed.put(f[1], parsePoints(f[2]));
            }
        }
        return replay;
    }

    /** The id the router knows a line by. */
    public static String idOf(EdgeRouter.Link link) {
        return link.id;
    }

    /** Points as x,y;x,y, each number as Java writes a double. */
    public static String points(List<double[]> points) {
        StringBuilder text = new StringBuilder();
        for (double[] point : points) {
            if (text.length() > 0) {
                text.append(';');
            }
            text.append(point[0]).append(',').append(point[1]);
        }
        return text.toString();
    }

    public static List<double[]> parsePoints(String text) {
        List<double[]> points = new ArrayList<double[]>();
        for (String point : text.isEmpty() ? new String[0] : text.split(";")) {
            String[] xy = point.split(",");
            points.add(new double[] {Double.parseDouble(xy[0]), Double.parseDouble(xy[1])});
        }
        return points;
    }

    private static String box(String kind, EdgeRouter.Box box) {
        return kind + "\t" + box.id + "\t" + box.x + "\t" + box.y + "\t" + box.w + "\t" + box.h
                + "\n";
    }
}

package de.fizkarlsruhe.ise.ontoboard.layout;

import java.util.Arrays;
import java.util.Map;

/**
 * A line's label where somebody put it (1.157.0, H6): kept with the board, and held while the line's
 * two ends stand where they stood when it was put. When either moves - by hand, by an arrangement,
 * by Undo - the place is dropped, and the router places the label again: a label left behind would
 * hang where its line no longer is.
 */
public final class LabelPlaces {

    private LabelPlaces() {
    }

    /**
     * Keeps a label's place: its chip's centre, and where its line's two ends stand now - the
     * source's x, y, w and h, then the target's.
     */
    public static void keep(CanvasLayout layout, String line, double x, double y, double[] ends) {
        if (layout == null || line == null || ends == null) {
            return;
        }
        CanvasLayout.LabelLayout place = new CanvasLayout.LabelLayout();
        place.x = x;
        place.y = y;
        place.ends = ends.clone();
        layout.labels.put(line, place);
    }

    /** The place kept for a line's label while both its ends stand where they stood; else null. */
    public static CanvasLayout.LabelLayout kept(Map<String, CanvasLayout.LabelLayout> labels,
            String line, double[] endsNow) {
        CanvasLayout.LabelLayout place = labels == null || line == null ? null : labels.get(line);
        return place != null && place.ends != null && endsNow != null
                && Arrays.equals(place.ends, endsNow) ? place : null;
    }

    /**
     * Drops the places of lines that are gone, and of lines an end of which has moved; returns how
     * many went.
     *
     * @param endsNow where each line's ends stand, by line
     */
    public static int dropMoved(CanvasLayout layout, Map<String, double[]> endsNow) {
        int before = layout.labels.size();
        layout.labels.entrySet().removeIf(place -> place.getValue() == null
                || !Arrays.equals(place.getValue().ends, endsNow.get(place.getKey())));
        return before - layout.labels.size();
    }
}

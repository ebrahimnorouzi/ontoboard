package de.fizkarlsruhe.ise.ontoboard.layout;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * The router's ways in that only this package has, for the tests of the board in others
 * (1.160.0, T1).
 */
public final class RouterAccess {

    /**
     * A minute: more than any machine takes for a line or for a board, on either clock, so that
     * the router's steps alone decide what it routes (1.159.0, F14; 1.160.0, T1).
     */
    public static final long ALL_THE_TIME = 60_000_000_000L;

    private RouterAccess() {
    }

    /**
     * Routes the first of {@code links} in the router's own order - shortest first, as
     * {@link EdgeRouter#routeAmong} takes them - among {@code fixed}, with all the time that line
     * needs, and leaves the others for a later call, as a call whose time ran out leaves them. The
     * lines that run together are not looked at again: what a test sees is when each line is
     * routed, and that each is, never how fast the machine is.
     *
     * @param noWay receives the id of the line if it was looked for and could not be routed
     */
    public static Map<String, EdgeRouter.Route> firstAmong(List<EdgeRouter.Box> boxes,
            List<EdgeRouter.Box> frames, List<EdgeRouter.Box> names, List<EdgeRouter.Link> fixed,
            Map<String, EdgeRouter.Route> routed, List<EdgeRouter.Link> links,
            Collection<String> noWay) {
        // A deadline already past: the first line is begun all the same, and no other.
        return EdgeRouter.routeAmong(boxes, frames, names, fixed, routed, links, Long.MIN_VALUE,
                Long.MAX_VALUE, ALL_THE_TIME, noWay);
    }
}

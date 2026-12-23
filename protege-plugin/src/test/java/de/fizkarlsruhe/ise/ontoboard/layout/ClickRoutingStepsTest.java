package de.fizkarlsruhe.ise.ontoboard.layout;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The lines a click shows take no more search than they took in 1.157.0, counted in the router's
 * own steps (1.158.0, N3): the same on every machine and under any load, as processor time is not.
 *
 * <p>1.157.0's release measured its router about 30 % slower than 1.156.0's on the lines a click on
 * the busiest classes of {@code ClickRoutingTimeTest}'s board shows, on Java 8. Counted, the two
 * releases search alike: the same board, the same routes, and each of those lines the same number
 * of steps. What a step cost in processor time varied by twice within one run, and measured again
 * on Java 8 it was 1.156.0 that came out slower. A time test cannot tell a router that searches more
 * from a machine that is busier, so it fails only where the machine is slow; this one fails on any
 * machine when the router searches more - shown failing against a router made less sure of its way.
 *
 * <p>The board as the router was given it here, read back from {@code
 * src/test/resources/layout/click-routing-board.tsv} (see {@link RouterReplay}): its boxes and its
 * labels are as wide as this system's fonts made them, so it is routed alike wherever the test
 * runs. The click's lines are routed as a click off the Swing thread routes them, in one go among
 * the board's own, but with all the time they need: the router uses no arithmetic a processor may
 * round its own way, and with no limit of time to meet, nothing the machine does decides what it
 * routes either (1.159.0, F14).
 *
 * <p>A change that makes the router search less lowers these numbers; one that makes it search
 * more is weighed against what it buys, and pinned again.
 */
class ClickRoutingStepsTest {

    private static final File BOARD = new File("src/test/resources/layout/click-routing-board.tsv");

    /**
     * The steps the 19 lines a click on the range class shows took in 1.157.0, as in 1.156.0, each
     * line's own search: the most a line took was 342,456.
     */
    private static final long RANGE_STEPS = 2_013_175;

    /** The same for the domain class. */
    private static final long DOMAIN_STEPS = 1_107_258;

    /**
     * A minute, for the board's own lines, for the click's and for each of those: more than any
     * machine takes, so the steps alone decide (1.159.0, F14). Given the half second of processor
     * time a click gives each line, a machine slow enough cut the heaviest line short and failed
     * the test with nothing wrong.
     */
    private static final long ALL_THE_TIME = 60_000_000_000L;

    @Test
    void theLinesAClickOnTheRangeClassShowsTakeNoMoreSearchThanBefore() throws IOException {
        assertWithinSteps("urn:hub#f1t0", RANGE_STEPS, "the range class");
    }

    @Test
    void theLinesAClickOnTheDomainClassShowsTakeNoMoreSearchThanBefore() throws IOException {
        assertWithinSteps("urn:hub#f0t0", DOMAIN_STEPS, "the domain class");
    }

    private static void assertWithinSteps(String click, long most, String what)
            throws IOException {
        List<String> records = Files.readAllLines(BOARD.toPath(), StandardCharsets.UTF_8);
        RouterReplay board = RouterReplay.read(records);
        List<EdgeRouter.Box> names = new ArrayList<EdgeRouter.Box>();
        List<EdgeRouter.Link> shown = new ArrayList<EdgeRouter.Link>();
        for (String record : records) {
            String[] f = record.split("\t", -1);
            if ("name".equals(f[0])) {
                names.add(new EdgeRouter.Box(f[1], Double.parseDouble(f[2]),
                        Double.parseDouble(f[3]), Double.parseDouble(f[4]),
                        Double.parseDouble(f[5])));
            } else if ("shown".equals(f[0]) && click.equals(f[1])) {
                shown.add(new EdgeRouter.Link(f[2], f[3], f[4], Boolean.parseBoolean(f[5]),
                        Double.parseDouble(f[6]), Double.parseDouble(f[7])));
            }
        }
        assertEquals(19, shown.size(), what + ": the lines the click shows");
        Map<String, EdgeRouter.Route> routed = EdgeRouter.route(board.boxes, board.frames,
                board.links, EdgeRouter.now() + ALL_THE_TIME, System.nanoTime() + ALL_THE_TIME);
        assertEquals(board.links.size(), routed.size(), what + ": the board's own lines routed");
        long before = EdgeRouter.searchedOnThisThread();
        Set<String> noWay = routeAmongTheBoard(board, names, routed, shown);
        long steps = EdgeRouter.searchedOnThisThread() - before;
        System.out.println(what + ": " + shown.size() + " lines routed in " + steps
                + " search steps");
        assertEquals(Collections.emptySet(), noWay, what + ": lines the click shows not routed");
        assertTrue(steps > 0, what + ": the router's searches were counted");
        assertTrue(steps <= most, what + ": " + steps + " search steps, where 1.157.0 took " + most);
    }

    /** The click's lines routed among the board's own, as the board routes them: what is left out. */
    private static Set<String> routeAmongTheBoard(RouterReplay board, List<EdgeRouter.Box> names,
            Map<String, EdgeRouter.Route> routed, List<EdgeRouter.Link> shown) {
        Set<String> noWay = new HashSet<String>();
        Map<String, EdgeRouter.Route> found = EdgeRouter.routeAmong(board.boxes, board.frames,
                names, board.links, routed, shown, EdgeRouter.now() + ALL_THE_TIME,
                System.nanoTime() + ALL_THE_TIME, ALL_THE_TIME, noWay);
        for (EdgeRouter.Link line : shown) {
            if (!found.containsKey(RouterReplay.idOf(line))) {
                noWay.add(RouterReplay.idOf(line));
            }
        }
        return noWay;
    }
}

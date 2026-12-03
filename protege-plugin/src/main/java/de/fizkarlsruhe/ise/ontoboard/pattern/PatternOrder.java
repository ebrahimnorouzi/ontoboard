package de.fizkarlsruhe.ise.ontoboard.pattern;

import de.fizkarlsruhe.ise.ontoboard.Counted;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * The order patterns are listed in, which is the "separated by the source" part of the request.
 *
 * <p>Its own class because the orderings carry a judgement that is worth stating and testing.
 * Publisher first is the default: grouping by the <em>collection</em> would be truthful and
 * useless, since all 123 came from one harvest of the ODP portal and would land in a single
 * bucket. The portal is a catalogue of submissions, and the thirteen publishers behind them are
 * the division that tells a user whose modelling they are about to adopt.
 */
public final class PatternOrder {

    /** The orderings, by the label the chooser shows. */
    public static final String BY_PUBLISHER = "By publisher";
    public static final String BY_CATEGORY = "By category";
    public static final String BY_NAME = "By name";
    /**
     * Which catalogue the pattern came from.
     *
     * <p>Only became worth offering once there was more than one. Until 1.87.0 every pattern was
     * harvested from the ODP portal, so grouping by collection put all 123 in one bucket; there
     * are now four, and "show me the MWO patterns" is a question somebody has.
     */
    public static final String BY_COLLECTION = "By collection";

    private PatternOrder() {
    }

    /**
     * A copy of {@code patterns} in the chosen order. An unknown label sorts by name.
     *
     * <p>Within a group, and for an unknown label, by name - never by id. The ids are directory
     * names and several are run together, so {@code collectionentity} would sort away from
     * {@code Collection Entity Pattern} for a reason the reader cannot see.
     */
    public static List<DesignPattern> sorted(List<DesignPattern> patterns, String ordering) {
        List<DesignPattern> copy = new ArrayList<DesignPattern>(patterns);
        Collections.sort(copy, comparatorFor(ordering));
        return Collections.unmodifiableList(copy);
    }

    /**
     * The group a pattern is listed under in an ordering that groups (1.157.0, N49): its
     * publisher, its collection or its category. Null for an ordering without groups - by name,
     * and Suggested, whose order is how well a pattern fits.
     */
    public static String groupOf(DesignPattern pattern, String ordering) {
        if (BY_PUBLISHER.equals(ordering)) {
            return pattern.getPublisher();
        }
        if (BY_COLLECTION.equals(ordering)) {
            return pattern.getCollection();
        }
        if (BY_CATEGORY.equals(ordering)) {
            return pattern.getCategory();
        }
        return null;
    }

    /**
     * The headers of a list in an ordering that groups: at the index of each group's first
     * pattern, the group's name and how many of the list's patterns it holds. Empty for an
     * ordering without groups.
     */
    public static java.util.SortedMap<Integer, String> headers(List<DesignPattern> listed,
            String ordering) {
        java.util.SortedMap<Integer, String> headers = new java.util.TreeMap<Integer, String>();
        if (listed.isEmpty() || groupOf(listed.get(0), ordering) == null) {
            return headers;
        }
        int start = 0;
        for (int at = 1; at <= listed.size(); at++) {
            String group = groupOf(listed.get(start), ordering);
            if (at == listed.size() || !group.equals(groupOf(listed.get(at), ordering))) {
                headers.put(start, group + " \u00b7 " + Counted.of(at - start, "pattern",
                        "patterns"));
                start = at;
            }
        }
        return headers;
    }

    static Comparator<DesignPattern> comparatorFor(String ordering) {
        if (BY_PUBLISHER.equals(ordering)) {
            return keyThenName(true);
        }
        if (BY_CATEGORY.equals(ordering)) {
            return keyThenName(false);
        }
        if (BY_COLLECTION.equals(ordering)) {
            return new Comparator<DesignPattern>() {
                @Override
                public int compare(DesignPattern left, DesignPattern right) {
                    int byKey = left.getCollection().compareToIgnoreCase(right.getCollection());
                    return byKey != 0 ? byKey : byName().compare(left, right);
                }
            };
        }
        return byName();
    }

    private static Comparator<DesignPattern> keyThenName(final boolean byPublisher) {
        return new Comparator<DesignPattern>() {
            @Override
            public int compare(DesignPattern left, DesignPattern right) {
                String leftKey = byPublisher ? left.getPublisher() : left.getCategory();
                String rightKey = byPublisher ? right.getPublisher() : right.getCategory();
                // "unknown" last. Three patterns have no publisher because their IRI is an
                // absolute path from the machine the harvest ran on, and a bucket named for an
                // absence does not belong among the real ones.
                boolean leftUnknown = PatternIndex.UNKNOWN_PUBLISHER.equals(leftKey);
                boolean rightUnknown = PatternIndex.UNKNOWN_PUBLISHER.equals(rightKey);
                if (leftUnknown != rightUnknown) {
                    return leftUnknown ? 1 : -1;
                }
                int byKey = leftKey.compareToIgnoreCase(rightKey);
                return byKey != 0 ? byKey : byName().compare(left, right);
            }
        };
    }

    private static Comparator<DesignPattern> byName() {
        return new Comparator<DesignPattern>() {
            @Override
            public int compare(DesignPattern left, DesignPattern right) {
                int byName = left.getName().toLowerCase(Locale.ROOT)
                        .compareTo(right.getName().toLowerCase(Locale.ROOT));
                // Ties broken by id, so the order never depends on which came out of the index
                // first. Two patterns do share a name.
                return byName != 0 ? byName : left.getId().compareTo(right.getId());
            }
        };
    }
}

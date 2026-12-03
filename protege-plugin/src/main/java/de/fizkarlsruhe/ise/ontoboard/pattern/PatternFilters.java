package de.fizkarlsruhe.ise.ontoboard.pattern;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The pattern library's filters (1.157.0, N48): publisher, category and domain, beside the search.
 *
 * <p>Each value of a filter is offered with the number of patterns it would show: under the
 * search and the other two filters as they are, so a person sees what a choice gives before making
 * it. A filter's own choice does not narrow its own counts, or every other value would read (0)
 * the moment one is chosen. The values keep the order of the whole library's counts, biggest
 * first, so they do not jump about while the counts change; a value with none under the other
 * choices stays, at (0).
 */
public final class PatternFilters {

    /** What a pattern can be filtered by. */
    public enum Facet {
        PUBLISHER("publishers"), CATEGORY("categories"), DOMAIN("domains");

        private final String plural;

        Facet(String plural) {
            this.plural = plural;
        }

        /** "publishers", "categories", "domains": what "All ..." says. */
        public String plural() {
            return plural;
        }

        /** The pattern's value for this facet. */
        public String of(DesignPattern pattern) {
            switch (this) {
                case PUBLISHER:
                    return pattern.getPublisher();
                case CATEGORY:
                    return pattern.getCategory();
                case DOMAIN:
                default:
                    return pattern.getDomain();
            }
        }
    }

    /** The values chosen, a facet at most one each; none chosen is no filter. */
    public static final class Chosen {
        private final Map<Facet, String> values;

        private Chosen(Map<Facet, String> values) {
            this.values = values;
        }

        /** Nothing chosen: every pattern. */
        public static Chosen none() {
            return new Chosen(new EnumMap<Facet, String>(Facet.class));
        }

        /** These choices, with this facet's value set - or cleared, for null. */
        public Chosen with(Facet facet, String value) {
            Map<Facet, String> copy = new EnumMap<Facet, String>(Facet.class);
            copy.putAll(values);
            if (value == null) {
                copy.remove(facet);
            } else {
                copy.put(facet, value);
            }
            return new Chosen(copy);
        }

        /** The value chosen for the facet, or null for all. */
        public String get(Facet facet) {
            return values.get(facet);
        }

        public boolean isEmpty() {
            return values.isEmpty();
        }

        /** Whether the pattern has every value chosen, the facet left out not asked. */
        boolean admits(DesignPattern pattern, Facet leftOut) {
            for (Map.Entry<Facet, String> chosen : values.entrySet()) {
                if (chosen.getKey() != leftOut
                        && !chosen.getValue().equals(chosen.getKey().of(pattern))) {
                    return false;
                }
            }
            return true;
        }
    }

    /** A value of a facet, with how many patterns it would show. */
    public static final class Value {
        private final String name;
        private final int count;

        Value(String name, int count) {
            this.name = name;
            this.count = count;
        }

        public String getName() {
            return name;
        }

        public int getCount() {
            return count;
        }
    }

    private PatternFilters() {
    }

    /** The patterns the choices admit, in their order. */
    public static List<DesignPattern> apply(List<DesignPattern> patterns, Chosen chosen) {
        List<DesignPattern> kept = new ArrayList<DesignPattern>();
        for (DesignPattern pattern : patterns) {
            if (chosen.admits(pattern, null)) {
                kept.add(pattern);
            }
        }
        return Collections.unmodifiableList(kept);
    }

    /**
     * Every value the library has for the facet, biggest first by its count in the whole library
     * and then by name, each with how many patterns it would show under the search and the other
     * facets' choices.
     *
     * @param all    everything in the library, the person's own patterns included
     * @param search what is typed in the search, or empty
     */
    public static List<Value> values(List<DesignPattern> all, Facet facet, Chosen chosen,
            String search) {
        final Map<String, Integer> library = new LinkedHashMap<String, Integer>();
        for (DesignPattern pattern : all) {
            String value = facet.of(pattern);
            library.put(value, library.containsKey(value) ? library.get(value) + 1 : 1);
        }
        Map<String, Integer> shown = new LinkedHashMap<String, Integer>();
        for (DesignPattern pattern : searched(all, search)) {
            if (chosen.admits(pattern, facet)) {
                String value = facet.of(pattern);
                shown.put(value, shown.containsKey(value) ? shown.get(value) + 1 : 1);
            }
        }
        List<String> names = new ArrayList<String>(library.keySet());
        Collections.sort(names, new Comparator<String>() {
            @Override
            public int compare(String left, String right) {
                int byCount = library.get(right) - library.get(left);
                return byCount != 0 ? byCount : left.compareToIgnoreCase(right);
            }
        });
        List<Value> values = new ArrayList<Value>();
        for (String name : names) {
            values.add(new Value(name, shown.containsKey(name) ? shown.get(name) : 0));
        }
        return Collections.unmodifiableList(values);
    }

    /** How many patterns "All" would show for the facet: the search and the other choices. */
    public static int allCount(List<DesignPattern> all, Facet facet, Chosen chosen,
            String search) {
        int count = 0;
        for (DesignPattern pattern : searched(all, search)) {
            if (chosen.admits(pattern, facet)) {
                count++;
            }
        }
        return count;
    }

    /** What the list shows for the search: found by what they say, then by their terms. */
    private static List<DesignPattern> searched(List<DesignPattern> all, String search) {
        if (search == null || search.trim().isEmpty()) {
            return all;
        }
        List<DesignPattern> found = new ArrayList<DesignPattern>(
                PatternLibrary.matching(all, search));
        found.addAll(PatternLibrary.matchingByTerms(all, search));
        return found;
    }
}

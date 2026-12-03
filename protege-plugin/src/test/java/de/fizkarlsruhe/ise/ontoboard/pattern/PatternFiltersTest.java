package de.fizkarlsruhe.ise.ontoboard.pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.pattern.PatternFilters.Chosen;
import de.fizkarlsruhe.ise.ontoboard.pattern.PatternFilters.Facet;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * N48 (1.157.0): the pattern library's filters - publisher, category and domain - each value with
 * the number of patterns it would show under the search and the other two filters, in the order
 * of the whole library's counts, and a value with none kept at (0).
 */
class PatternFiltersTest {

    /** Five patterns made in the test: an id, a name, a publisher, a category and a domain. */
    static List<DesignPattern> five() throws Exception {
        return PatternIndex.read(new StringReader(
                row("agent", "Agent", "odp.org", "structural", "general")
                        + row("bag", "Bag", "odp.org", "structural", "biology")
                        + row("cycle", "Cycle", "odp.org", "behavioral", "general")
                        + row("dependence", "Dependence", "bfo.org", "structural", "general")
                        + row("experiment", "Experiment", "pmd.org", "observation",
                                "materials")));
    }

    private static String row(String id, String name, String publisher, String category,
            String domain) {
        return id + "\t" + name + "\todp\t" + publisher + "\t" + category + "\t" + domain
                + "\t\t\t\t\n";
    }

    /** The values as "name count", in their order. */
    private static String said(List<PatternFilters.Value> values) {
        List<String> said = new ArrayList<String>();
        for (PatternFilters.Value value : values) {
            said.add(value.getName() + " " + value.getCount());
        }
        return said.toString();
    }

    @Test
    void eachValueIsCountedWithTheOtherFilters() throws Exception {
        Chosen structural = Chosen.none().with(Facet.CATEGORY, "structural");

        assertEquals("[odp.org 2, bfo.org 1, pmd.org 0]",
                said(PatternFilters.values(five(), Facet.PUBLISHER, structural, "")));
        // A facet's own choice does not narrow its own counts: the others stay worth choosing.
        assertEquals("[structural 3, behavioral 1, observation 1]",
                said(PatternFilters.values(five(), Facet.CATEGORY, structural, "")));
        assertEquals(3, PatternFilters.allCount(five(), Facet.PUBLISHER, structural, ""));
    }

    /** Biggest first by the whole library's count, then by name: the order does not jump. */
    @Test
    void theValuesAreInTheLibrarysOrder() throws Exception {
        Chosen materials = Chosen.none().with(Facet.DOMAIN, "materials");

        assertEquals("[odp.org 0, bfo.org 0, pmd.org 1]",
                said(PatternFilters.values(five(), Facet.PUBLISHER, materials, "")));
    }

    @Test
    void aValueWithNoneStaysAtZero() throws Exception {
        Chosen nothing = Chosen.none().with(Facet.DOMAIN, "biology")
                .with(Facet.CATEGORY, "behavioral");

        assertEquals("[odp.org 0, bfo.org 0, pmd.org 0]",
                said(PatternFilters.values(five(), Facet.PUBLISHER, nothing, "")));
        assertTrue(PatternFilters.apply(five(), nothing).isEmpty());
    }

    @Test
    void allIsNoFilter() throws Exception {
        assertEquals(5, PatternFilters.apply(five(), Chosen.none()).size());
        Chosen cleared = Chosen.none().with(Facet.PUBLISHER, "odp.org")
                .with(Facet.PUBLISHER, null);
        assertTrue(cleared.isEmpty());
        assertEquals(5, PatternFilters.apply(five(), cleared).size());
        assertEquals(3, PatternFilters.apply(five(),
                Chosen.none().with(Facet.PUBLISHER, "odp.org")).size());
    }

    @Test
    void theSearchNarrowsTheCounts() throws Exception {
        assertEquals("[odp.org 1, bfo.org 0, pmd.org 0]",
                said(PatternFilters.values(five(), Facet.PUBLISHER, Chosen.none(), "bag")));
        assertEquals(1, PatternFilters.allCount(five(), Facet.PUBLISHER, Chosen.none(), "bag"));
    }
}

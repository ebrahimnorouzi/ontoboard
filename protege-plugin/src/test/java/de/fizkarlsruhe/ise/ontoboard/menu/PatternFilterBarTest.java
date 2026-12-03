package de.fizkarlsruhe.ise.ontoboard.menu;

import static de.fizkarlsruhe.ise.ontoboard.menu.FindTermsWindowTest.onTheEventThread;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.pattern.DesignPattern;
import de.fizkarlsruhe.ise.ontoboard.pattern.PatternFilters.Facet;
import de.fizkarlsruhe.ise.ontoboard.pattern.PatternIndex;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import javax.swing.JComboBox;
import org.junit.jupiter.api.Test;

/**
 * N48 (1.157.0): the row of filters beside the pattern library's search - a drop-down each for
 * publisher, category and domain, each value with its count, and Show all.
 */
class PatternFilterBarTest {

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

    /** What a drop-down offers, as it reads. */
    private static List<String> offered(JComboBox<?> combo) {
        List<String> said = new ArrayList<String>();
        for (int at = 0; at < combo.getItemCount(); at++) {
            said.add(String.valueOf(combo.getItemAt(at)));
        }
        return said;
    }

    private static void choose(JComboBox<?> combo, String startingWith) {
        for (int at = 0; at < combo.getItemCount(); at++) {
            if (String.valueOf(combo.getItemAt(at)).startsWith(startingWith)) {
                combo.setSelectedIndex(at);
                return;
            }
        }
        throw new AssertionError("no " + startingWith + " in " + offered(combo));
    }

    @Test
    void aChoiceIsHandedOn() throws Exception {
        List<DesignPattern> all = five();
        AtomicInteger changes = new AtomicInteger();
        onTheEventThread(() -> {
            PatternFilterBar bar = new PatternFilterBar(changes::incrementAndGet);
            bar.recount(all, "");
            assertEquals("[All publishers (5), odp.org (3), bfo.org (1), pmd.org (1)]",
                    offered(bar.combo(Facet.PUBLISHER)).toString());
            assertEquals(0, changes.get(), "counting is no choice");

            choose(bar.combo(Facet.PUBLISHER), "odp.org");
            assertEquals(1, changes.get());
            assertEquals("odp.org", bar.chosen().get(Facet.PUBLISHER));
            return null;
        });
    }

    /** The counts follow the other choices, and the choice made stays chosen. */
    @Test
    void theCountsFollowTheOtherChoices() throws Exception {
        List<DesignPattern> all = five();
        onTheEventThread(() -> {
            PatternFilterBar bar = new PatternFilterBar(() -> { });
            bar.recount(all, "");
            choose(bar.combo(Facet.CATEGORY), "structural");
            bar.recount(all, "");
            assertEquals("[All publishers (3), odp.org (2), bfo.org (1), pmd.org (0)]",
                    offered(bar.combo(Facet.PUBLISHER)).toString());
            assertEquals("structural (3)",
                    String.valueOf(bar.combo(Facet.CATEGORY).getSelectedItem()));
            bar.recount(all, "bag");
            assertEquals("[All publishers (1), odp.org (1), bfo.org (0), pmd.org (0)]",
                    offered(bar.combo(Facet.PUBLISHER)).toString());
            return null;
        });
    }

    @Test
    void showAllSetsTheThreeBack() throws Exception {
        List<DesignPattern> all = five();
        AtomicInteger changes = new AtomicInteger();
        onTheEventThread(() -> {
            PatternFilterBar bar = new PatternFilterBar(changes::incrementAndGet);
            bar.recount(all, "");
            choose(bar.combo(Facet.PUBLISHER), "odp.org");
            choose(bar.combo(Facet.DOMAIN), "biology");
            changes.set(0);

            bar.showAll().doClick();

            assertTrue(bar.chosen().isEmpty());
            assertEquals(1, changes.get(), "one change, not one for each drop-down");
            assertTrue(String.valueOf(bar.combo(Facet.PUBLISHER).getSelectedItem())
                    .startsWith("All publishers"));
            assertTrue(String.valueOf(bar.combo(Facet.DOMAIN).getSelectedItem())
                    .startsWith("All domains"));
            return null;
        });
    }

    @Test
    void filtersThatLeaveNothingSaySo() throws Exception {
        List<DesignPattern> all = five();
        onTheEventThread(() -> {
            PatternFilterBar bar = new PatternFilterBar(() -> { });
            bar.recount(all, "");
            assertNull(bar.nothingShown(), "no filter, nothing to say");
            choose(bar.combo(Facet.DOMAIN), "biology");
            choose(bar.combo(Facet.CATEGORY), "behavioral");
            assertTrue(bar.nothingShown().contains("Show all"), bar.nothingShown());
            return null;
        });
    }
}

package de.fizkarlsruhe.ise.ontoboard.menu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;

/**
 * I3 (1.157.0): terms from several ontologies are imported in one run, each as its own import:
 * each source's own steps in turn, then what is done once for all of them - ODK's update and its
 * refreshes - and one summary. A source that fails, or Stop between two, leaves the others'.
 */
class SeveralImportsTest {

    private final List<String> calls = new ArrayList<String>();
    private final List<List<String>> once = new ArrayList<List<String>>();

    /** Each source's steps in turn, then the once-only steps with every source waiting for them. */
    @Test
    void eachSourceOnceInOrderThenOnceAfter() {
        OperationResult result = SeveralImports.run("Import terms", Arrays.asList("co", "bfo"),
                writing(), onceRecorded(), () -> false);

        assertEquals(Arrays.asList("co", "bfo"), calls);
        assertEquals(Collections.singletonList(Arrays.asList("co", "bfo")), once);
        assertEquals(OperationResult.Status.SUCCEEDED, result.getStatus());
    }

    /** The first source fails: the second is still written, and the summary says which and why. */
    @Test
    void aSourceThatFailsLeavesTheOthersWritten() {
        OperationResult result = SeveralImports.run("Import terms", Arrays.asList("co", "bfo"),
                failing("co", "The extraction produced nothing."), onceRecorded(), () -> false);

        assertEquals(Arrays.asList("co", "bfo"), calls);
        assertEquals(Collections.singletonList(Collections.singletonList("bfo")), once);
        assertEquals(OperationResult.Status.SUCCEEDED_WITH_WARNINGS, result.getStatus());
        assertTrue(result.getSummary().contains("1 of 2"), result.getSummary());
        assertTrue(String.join("\n", result.getLog()).contains(
                "co: not imported - The extraction produced nothing."),
                String.join("\n", result.getLog()));
    }

    /** Stop between two sources: the second is not started, and the summary says so. */
    @Test
    void stopBetweenSourcesStopsBeforeTheNext() {
        AtomicBoolean stopped = new AtomicBoolean(false);
        SeveralImports.Step<String> stoppingAfterTheFirst = new SeveralImports.Step<String>() {
            @Override
            public SeveralImports.One importOne(String seed) {
                calls.add(seed);
                stopped.set(true);
                return written(seed);
            }

            @Override
            public String nameOf(String seed) {
                return seed;
            }
        };

        OperationResult result = SeveralImports.run("Import terms", Arrays.asList("co", "bfo"),
                stoppingAfterTheFirst, onceRecorded(), stopped::get);

        assertEquals(Collections.singletonList("co"), calls);
        assertEquals(Collections.singletonList(Collections.singletonList("co")), once,
                "what was written is still brought in line");
        String log = String.join("\n", result.getLog());
        assertTrue(log.contains("bfo: not started - you stopped waiting."), log);
        assertTrue(result.getSummary().contains("1 of 2"), result.getSummary());
    }

    /** Every source failed: nothing is done once, and the run failed. */
    @Test
    void nothingWrittenMeansNothingDoneOnce() {
        OperationResult result = SeveralImports.run("Import terms", Arrays.asList("co", "bfo"),
                failing(null, "No terms."), onceRecorded(), () -> false);

        assertTrue(once.isEmpty());
        assertEquals(OperationResult.Status.FAILED, result.getStatus());
        assertTrue(result.getSummary().startsWith("None of the 2 ontologies was imported"),
                result.getSummary());
    }

    /** A line for each source, starting with its module, then what was done once. */
    @Test
    void theSummaryHasALinePerSource() {
        OperationResult result = SeveralImports.run("Import terms", Arrays.asList("co", "bfo"),
                writing(), (waiting, said) -> said.note("ODK's update ran once."), () -> false);

        List<String> log = result.getLog();
        int co = indexStarting(log, "co: ");
        int bfo = indexStarting(log, "bfo: ");
        int onceLine = log.indexOf("ODK's update ran once.");
        assertTrue(co >= 0 && bfo > co && onceLine > bfo, log.toString());
        assertEquals("Imported terms from 2 ontologies, each as its own module: co, bfo.",
                result.getSummary());
    }

    /** One source is reported as an import of one source always was: its own result. */
    @Test
    void oneSourceIsReportedAsToday() {
        OperationResult result = SeveralImports.run("Import terms",
                Collections.singletonList("co"), writing(),
                (waiting, said) -> said.note("ODK's update ran.").summary("Imported 3 terms."),
                () -> false);

        assertEquals("Imported 3 terms.", result.getSummary());
        assertEquals(Arrays.asList("co was extracted.", "ODK's update ran."), result.getLog());
    }

    /** One source that cannot be read throws, as it did, to the action's own report of it. */
    @Test
    void oneSourceThatThrowsThrowsAsBefore() {
        IllegalStateException thrown = org.junit.jupiter.api.Assertions.assertThrows(
                IllegalStateException.class, () -> SeveralImports.run("Import terms",
                        Collections.singletonList("co"), failing("co", "No such file."),
                        onceRecorded(), () -> false));

        assertEquals("No such file.", thrown.getMessage());
        assertTrue(once.isEmpty());
    }

    // ------------------------------------------------------------------------------------- helpers

    private SeveralImports.Step<String> writing() {
        return failing(null, null);
    }

    /** Writes every source but {@code failingOne}, which throws {@code why}; null for every one. */
    private SeveralImports.Step<String> failing(String failingOne, String why) {
        return new SeveralImports.Step<String>() {
            @Override
            public SeveralImports.One importOne(String seed) throws Exception {
                calls.add(seed);
                if (why != null && (failingOne == null || failingOne.equals(seed))) {
                    throw new IllegalStateException(why);
                }
                return written(seed);
            }

            @Override
            public String nameOf(String seed) {
                return seed;
            }
        };
    }

    private static SeveralImports.One written(String seed) {
        return new SeveralImports.One(seed, OperationResult.of("Import terms")
                .note(seed + " was extracted."), true);
    }

    private SeveralImports.Once onceRecorded() {
        return (waiting, said) -> {
            List<String> names = new ArrayList<String>();
            for (SeveralImports.One one : waiting) {
                names.add(one.module());
                one.result().summary("Imported " + one.module() + ".");
            }
            once.add(names);
        };
    }

    private static int indexStarting(List<String> lines, String start) {
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).startsWith(start)) {
                return i;
            }
        }
        return -1;
    }
}

package de.fizkarlsruhe.ise.ontoboard.menu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

/**
 * C6 (1.159.0), N5: the guide opens at once - its steps shown, nothing of the project read on the
 * event thread - and its ticks follow when N1's cache has worked the project's facts out.
 */
class GuideDialogTest {

    /** A project whose facts and key the test sets; it counts how often its facts are read. */
    private static final class TestProject implements GuideAction.Project {
        Guide.Facts facts = new Guide.Facts();
        Object key = "first";
        final AtomicInteger reads = new AtomicInteger();

        @Override
        public Object key() {
            return key;
        }

        @Override
        public Supplier<Guide.Facts> facts() {
            final Guide.Facts now = facts;
            return () -> {
                reads.incrementAndGet();
                return now;
            };
        }
    }

    private final List<Runnable> worker = new ArrayList<Runnable>();
    private final List<Runnable> eventThread = new ArrayList<Runnable>();
    private final TestProject project = new TestProject();
    private final GuideAction guide = new GuideAction(project,
            new ProjectStateCache(worker::add, eventThread::add));

    /** The worker works the facts out, and the event thread takes them. */
    private void factsArrive() {
        while (!worker.isEmpty()) {
            worker.remove(0).run();
        }
        while (!eventThread.isEmpty()) {
            eventThread.remove(0).run();
        }
    }

    private static Guide.Facts underway() {
        Guide.Facts facts = new Guide.Facts();
        facts.inProject = true;
        facts.hasRequirements = true;
        return facts;
    }

    /** The next step's place for {@code facts}, starting as the guide does: a new ontology. */
    private static int nextOf(Guide.Facts facts) {
        List<Guide.Step> steps = Guide.steps(Guide.Start.NEW, facts);
        Map<String, Guide.State> states = Guide.progress(steps, facts);
        for (int at = 0; at < steps.size(); at++) {
            if (states.get(steps.get(at).getId()) == Guide.State.NEXT) {
                return at;
            }
        }
        return -1;
    }

    @Test
    void theGuideShowsItsStepsBeforeTheProjectIsRead() {
        project.facts = underway();

        guide.content();

        assertEquals(0, project.reads.get(), "nothing of the project is read on the event thread");
        assertEquals(Guide.steps(Guide.Start.NEW).size(), guide.path().getModel().getSize());
        assertNull(guide.states(), "no ticks before the facts");
        assertEquals(0, guide.path().getSelectedIndex());
        assertTrue(guide.details().contains("Reading how far the project is"), guide.details());
    }

    @Test
    void theTicksAndTheNextStepFollowWhenTheFactsArrive() {
        project.facts = underway();
        guide.content();

        factsArrive();

        assertEquals(1, project.reads.get());
        assertNotNull(guide.states());
        assertEquals(Guide.State.DONE, guide.states().get("requirements"));
        int next = nextOf(project.facts);
        assertTrue(next > 0, "the next step is past the first");
        assertEquals(next, guide.path().getSelectedIndex());
        assertTrue(guide.details().contains("You are here"), guide.details());
    }

    @Test
    void openingAgainWithNothingChangedTicksAtOnce() {
        project.facts = underway();
        guide.content();
        factsArrive();

        guide.content();

        assertEquals(1, project.reads.get(), "kept, not read again");
        assertNotNull(guide.states(), "ticked at once");
        assertEquals(nextOf(project.facts), guide.path().getSelectedIndex());
    }

    @Test
    void aStepChosenBeforeTheTicksArriveStaysChosen() {
        project.facts = underway();
        guide.content();
        int last = guide.path().getModel().getSize() - 1;
        assertNotEquals(last, nextOf(project.facts));
        guide.path().setSelectedIndex(last);

        factsArrive();

        assertEquals(last, guide.path().getSelectedIndex());
        assertNotNull(guide.states());
    }

    @Test
    void comingBackToAChangedProjectReadsItOffTheEventThreadAndKeepsThePlace() {
        project.facts = underway();
        guide.content();
        factsArrive();
        guide.path().setSelectedIndex(1);
        Guide.Facts released = underway();
        released.releases = 1;
        project.facts = released;
        project.key = "after a release";

        guide.refreshProgress();

        assertEquals(1, project.reads.get(), "read on the worker, not here");
        assertNotEquals(Guide.State.DONE, guide.states().get("release"));
        factsArrive();
        assertEquals(2, project.reads.get());
        assertEquals(Guide.State.DONE, guide.states().get("release"));
        assertEquals(1, guide.path().getSelectedIndex(), "where they stood stays");
    }

    @Test
    void aProjectToCarryOverGetsItsFirstStepWhenTheFactsArrive() {
        Guide.Facts older = new Guide.Facts();
        older.inProject = true;
        older.olderLayout = true;
        project.facts = older;
        guide.content();

        factsArrive();

        assertTrue(guide.path().getModel().getElementAt(0).getAction()
                .endsWith("UpdateProjectAction"), guide.path().getModel().getElementAt(0)
                .getAction());
        assertEquals(Guide.State.NEXT, guide.states().get("project"));
    }
}

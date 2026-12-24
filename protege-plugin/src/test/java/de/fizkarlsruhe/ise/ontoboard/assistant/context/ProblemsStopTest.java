package de.fizkarlsruhe.ise.ontoboard.assistant.context;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.assistant.MiniPizza;
import de.fizkarlsruhe.ise.ontoboard.reason.BlockingReasoners;
import de.fizkarlsruhe.ise.ontoboard.reason.BoundedReasoning;
import de.fizkarlsruhe.ise.ontoboard.robot.Explanations;
import de.fizkarlsruhe.ise.ontoboard.robot.Reasoners;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.reasoner.OWLReasonerFactory;
import org.semanticweb.owlapi.reasoner.ReasonerInterruptedException;

/**
 * M1 (1.160.0): Explain the reasoner problem, Why is this unsatisfiable? and the asking again
 * before a question ran the reasoner with no way to stop it and no limit: Stop dropped the wait,
 * and the reasoning went on for as long as it took. Bounded, Stop and a time limit reach the
 * reasoner itself.
 */
class ProblemsStopTest {

    private final OWLOntology pizza = MiniPizza.load();

    @Test
    void stopInterruptsTheReasoning() throws Exception {
        BlockingReasoners blocking = new BlockingReasoners();
        try (BoundedReasoning bound = new BoundedReasoning(0)) {
            Future<Throwable> ended = inTheBackground(() -> Problems.diagnose(pizza,
                    blocking.factory(), bound));
            assertTrue(blocking.entered.await(10, TimeUnit.SECONDS),
                    "the reasoning never began");

            bound.cancel();

            assertTrue(blocking.interrupted.await(2, TimeUnit.SECONDS),
                    "the reasoner was not interrupted");
            Throwable thrown = ended.get(2, TimeUnit.SECONDS);
            assertTrue(thrown instanceof BoundedReasoning.Ended, String.valueOf(thrown));
            assertEquals("Stopped.", thrown.getMessage());
        }
    }

    @Test
    void deadlineEndsAReasoningThatCannotFinish() throws Exception {
        BlockingReasoners blocking = new BlockingReasoners();
        try (BoundedReasoning bound = new BoundedReasoning(300)) {

            Throwable thrown = inTheBackground(() -> Problems.now(pizza, blocking.factory(),
                    null, "Blocking", bound)).get(5, TimeUnit.SECONDS);

            assertEquals(0, blocking.interrupted.getCount(), "the reasoner was not interrupted");
            assertTrue(thrown instanceof BoundedReasoning.Ended, String.valueOf(thrown));
            assertEquals("It did not finish within 0.3 s.", thrown.getMessage());
            assertTrue(bound.isPastDeadline());
            assertFalse(bound.isCancelled());
        }
    }

    @Test
    void stopAfterTheEndChangesNothing() {
        OWLReasonerFactory hermit = Reasoners.Choice.HERMIT.newFactory();
        try (BoundedReasoning bound = new BoundedReasoning(0)) {
            Explanations.Result result = Problems.diagnose(pizza, hermit, bound);

            bound.cancel();

            assertTrue(result.isConsistent());
            assertTrue(bound.isCancelled());
            assertThrows(ReasonerInterruptedException.class,
                    () -> bound.wrap(hermit).createReasoner(pizza), "a reasoner made after Stop");
        }
    }

    /** The work on a thread of its own: what it threw, or null when it returned. */
    private static Future<Throwable> inTheBackground(Callable<?> work) {
        ExecutorService one = Executors.newSingleThreadExecutor(task -> {
            Thread thread = new Thread(task, "ProblemsStopTest");
            thread.setDaemon(true);
            return thread;
        });
        try {
            return one.submit(() -> {
                try {
                    work.call();
                    return null;
                } catch (Throwable failed) {
                    return failed;
                }
            });
        } finally {
            one.shutdown();
        }
    }
}

package de.fizkarlsruhe.ise.ontoboard.proc;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Stopping a running command.
 *
 * <p>Until this existed the progress dialog's button abandoned the <em>result</em> and left the
 * work running: pressing it on a forty-minute ODK build dismissed the dialog and left the
 * container going to completion. The dialog said so, which made it honest rather than
 * acceptable.
 *
 * <p>These start a real child process, because the thing being tested is whether a real process
 * dies. A stub runner would only prove the flag is passed around.
 */
class CancellationTest {

    /** Something that runs long enough to be stopped, on whatever this is. */
    private static List<String> aLongCommand() {
        return System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT)
                .contains("win")
                ? Arrays.asList("cmd", "/c", "ping", "-n", "60", "127.0.0.1")
                : Arrays.asList("sleep", "60");
    }

    /** Cancelling a running command kills it, and the outcome says who stopped it. */
    @Test
    void cancellingKillsTheProcess() throws Exception {
        final ProcessRunner.Cancellation cancellation = new ProcessRunner.Cancellation();
        final AtomicReference<ProcessRunner.Outcome> outcome =
                new AtomicReference<ProcessRunner.Outcome>();
        final AtomicReference<Exception> failure = new AtomicReference<Exception>();
        final CountDownLatch started = new CountDownLatch(1);
        final CountDownLatch done = new CountDownLatch(1);

        Thread worker = new Thread(new Runnable() {
            @Override
            public void run() {
                ProcessRunner.cancelWith(cancellation);
                try {
                    started.countDown();
                    outcome.set(ProcessRunner.real().run(null, aLongCommand(), 5, null));
                } catch (Exception thrown) {
                    failure.set(thrown);
                } finally {
                    ProcessRunner.stopCancelling();
                    done.countDown();
                }
            }
        }, "cancellation-test");
        worker.setDaemon(true);

        long begun = System.currentTimeMillis();
        worker.start();
        assertTrue(started.await(10, TimeUnit.SECONDS));
        // Long enough for the process to exist, far short of its own minute.
        Thread.sleep(600);
        cancellation.cancel();

        assertTrue(done.await(20, TimeUnit.SECONDS), "the run did not return after cancelling");
        assertNotNull(outcome.get(), "threw instead of returning: " + failure.get());
        assertTrue(outcome.get().wasCancelled(),
                "a killed process must not look like a failed one: " + outcome.get());
        assertFalse(outcome.get().timedOut(), "it was stopped, not timed out");
        assertTrue(System.currentTimeMillis() - begun < 30000,
                "it waited for the command instead of killing it");
    }

    /**
     * Cancelling before the command starts still stops it.
     *
     * <p>The gap between pressing "run" and a container actually launching is seconds, and a
     * press in that window would otherwise cancel nothing while the dialog went away.
     */
    @Test
    void cancellingBeforeItStartsStillStopsIt() throws Exception {
        ProcessRunner.Cancellation cancellation = new ProcessRunner.Cancellation();
        cancellation.cancel();

        ProcessRunner.cancelWith(cancellation);
        try {
            long begun = System.currentTimeMillis();
            ProcessRunner.Outcome outcome = ProcessRunner.real().run(null, aLongCommand(), 5,
                    null);

            assertTrue(outcome.wasCancelled(), outcome.toString());
            assertTrue(System.currentTimeMillis() - begun < 30000, "it ran the full command");
        } finally {
            ProcessRunner.stopCancelling();
        }
    }

    /** With nothing watching, a command runs normally. */
    @Test
    void withoutACancellationNothingChanges() throws Exception {
        ProcessRunner.stopCancelling();

        ProcessRunner.Outcome outcome = ProcessRunner.real().run(null, echo(), 2, null);

        assertTrue(outcome.isSuccess(), outcome.toString());
        assertFalse(outcome.wasCancelled());
    }

    /**
     * A finished command releases its handle.
     *
     * <p>Otherwise a later press would call destroyForcibly on a dead process - harmless in
     * itself, but the next operation on the thread would report itself cancelled when it was
     * not.
     */
    @Test
    void aFinishedCommandIsNoLongerCancellable() throws Exception {
        ProcessRunner.Cancellation cancellation = new ProcessRunner.Cancellation();
        ProcessRunner.cancelWith(cancellation);
        try {
            ProcessRunner.Outcome first = ProcessRunner.real().run(null, echo(), 2, null);
            assertTrue(first.isSuccess());
            assertFalse(first.wasCancelled());

            // The handle is clear, so this is a no-op rather than killing something unrelated.
            cancellation.cancel();
            assertTrue(cancellation.isCancelled());
        } finally {
            ProcessRunner.stopCancelling();
        }
    }

    /** Something that says it has started, then runs long enough to be stopped. */
    private static List<String> aLongCommandThatSaysSo() {
        return System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT)
                .contains("win")
                ? Arrays.asList("cmd", "/c", "ping", "-n", "60", "127.0.0.1")
                : Arrays.asList("sh", "-c", "echo started; sleep 60");
    }

    /**
     * A tree that records each process it was asked to end, and ends it as the system's tree
     * does - with what it started, so that no test leaves a program running.
     */
    private static final class Recording extends ProcessTree {
        private final List<Process> asked =
                new java.util.concurrent.CopyOnWriteArrayList<Process>();
        private final CountDownLatch once = new CountDownLatch(1);

        @Override
        public boolean seesChildren() {
            return true;
        }

        @Override
        public void killAll(Process process) {
            asked.add(process);
            ProcessTree.system().killAll(process);
            once.countDown();
        }
    }

    /**
     * Runs the long command on a thread of its own, through the tree, until it has said that it
     * started; what it came to, when it ends, in {@code outcome}.
     */
    private static Thread runUntilStarted(final Recording tree,
            final ProcessRunner.Cancellation cancellation,
            final AtomicReference<ProcessRunner.Outcome> outcome, final CountDownLatch done)
            throws InterruptedException {
        final CountDownLatch said = new CountDownLatch(1);
        Thread worker = new Thread(() -> {
            ProcessRunner.cancelWith(cancellation);
            try {
                outcome.set(ProcessRunner.real(tree).run(null, aLongCommandThatSaysSo(), 5,
                        line -> said.countDown()));
            } catch (java.io.IOException notStarted) {
                said.countDown();
            } finally {
                ProcessRunner.stopCancelling();
                done.countDown();
            }
        }, "cancellation-tree-test");
        worker.setDaemon(true);
        worker.start();
        assertTrue(said.await(20, TimeUnit.SECONDS), "the command never said it started");
        return worker;
    }

    /**
     * S3 (1.160.0): a stop, a time that ran out and an interrupt each end the command through its
     * process tree - what it started first, then the command - and never the command alone, which
     * left a script's programs running.
     */
    @Test
    void cancelKillsTheChildrenFirst() throws Exception {
        Recording onCancel = new Recording();
        ProcessRunner.Cancellation cancellation = new ProcessRunner.Cancellation(onCancel);
        AtomicReference<ProcessRunner.Outcome> cancelled =
                new AtomicReference<ProcessRunner.Outcome>();
        CountDownLatch cancelDone = new CountDownLatch(1);
        runUntilStarted(onCancel, cancellation, cancelled, cancelDone);
        cancellation.cancel();
        assertTrue(cancelDone.await(20, TimeUnit.SECONDS), "a stop ends the run");
        assertEquals(1, onCancel.asked.size(), "a stop goes through the tree");
        assertTrue(cancelled.get().wasCancelled(), String.valueOf(cancelled.get()));

        // A limit of no minutes on a command that runs for one: past as soon as it is asked.
        Recording onTimeout = new Recording();
        ProcessRunner.Outcome timedOut = ProcessRunner.real(onTimeout).run(null,
                aLongCommandThatSaysSo(), 0, null);
        assertTrue(timedOut.timedOut(), timedOut.toString());
        assertEquals(1, onTimeout.asked.size(), "a time that ran out goes through the tree");

        Recording onInterrupt = new Recording();
        AtomicReference<ProcessRunner.Outcome> interrupted =
                new AtomicReference<ProcessRunner.Outcome>();
        CountDownLatch interruptDone = new CountDownLatch(1);
        Thread worker = runUntilStarted(onInterrupt, null, interrupted, interruptDone);
        worker.interrupt();
        assertTrue(interruptDone.await(20, TimeUnit.SECONDS), "an interrupt ends the run");
        assertEquals(1, onInterrupt.asked.size(), "an interrupt goes through the tree");
        assertTrue(interrupted.get().wasCancelled(), String.valueOf(interrupted.get()));
    }

    /** A stop after the command ended - twice - kills nothing, and throws nothing. */
    @Test
    void stopAfterTheEndKillsNothing() throws Exception {
        Recording tree = new Recording();
        ProcessRunner.Cancellation cancellation = new ProcessRunner.Cancellation(tree);
        ProcessRunner.cancelWith(cancellation);
        try {
            assertTrue(ProcessRunner.real(tree).run(null, echo(), 2, null).isSuccess());
        } finally {
            ProcessRunner.stopCancelling();
        }

        cancellation.cancel();
        cancellation.cancel();

        assertFalse(tree.once.await(500, TimeUnit.MILLISECONDS), "nothing was asked to end");
        assertTrue(tree.asked.isEmpty());
    }

    /** The default outcome constructor still reports not-cancelled, for every existing caller. */
    @Test
    void theOlderConstructorIsUnchanged() {
        ProcessRunner.Outcome outcome =
                new ProcessRunner.Outcome(0, Arrays.asList("hello"), false);

        assertFalse(outcome.wasCancelled());
        assertTrue(outcome.isSuccess());
    }

    private static List<String> echo() {
        return System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT)
                .contains("win")
                ? Arrays.asList("cmd", "/c", "echo", "hello")
                : Arrays.asList("echo", "hello");
    }

    // ------------------------------------------------------------------ containers (review of 1.153.0)

    /**
     * A container is not the program that asked for it. Killing "docker run" leaves the
     * container running to its end - seen on 2026-11-15, the client gone and the container
     * still up - so a container run is given a name, and is taken away by that name.
     */
    @Test
    void aContainerRunIsNamedSoThatItCanBeTakenAway() {
        ProcessRunner.ContainerRun run = ProcessRunner.containerRun(Arrays.asList("docker",
                "run", "--rm", "-v", "C:/p:/work", "obolibrary/odkfull:v1.6.1", "make", "test"),
                "ontoboard-7");

        assertEquals(Arrays.asList("docker", "run", "--name", "ontoboard-7", "--rm", "-v",
                "C:/p:/work", "obolibrary/odkfull:v1.6.1", "make", "test"), run.named());
        assertEquals(Arrays.asList("docker", "rm", "-f", "ontoboard-7"), run.remove());
    }

    @Test
    void aContainerThatHasANameKeepsIt() {
        List<String> asGiven = Arrays.asList("podman", "run", "--rm", "--name", "mine", "image",
                "true");

        ProcessRunner.ContainerRun run = ProcessRunner.containerRun(asGiven, "ontoboard-7");

        assertEquals(asGiven, run.named());
        assertEquals(Arrays.asList("podman", "rm", "-f", "mine"), run.remove());
    }

    @Test
    void whatStartsNoContainerIsLeftAsItIs() {
        assertNull(ProcessRunner.containerRun(Arrays.asList("git", "status"), "ontoboard-7"));
        assertNull(ProcessRunner.containerRun(Arrays.asList("docker", "image", "inspect", "x"),
                "ontoboard-7"));
        assertNull(ProcessRunner.containerRun(Arrays.asList("make", "test"), "ontoboard-7"));
    }
}

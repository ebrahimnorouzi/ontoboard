package de.fizkarlsruhe.ise.ontoboard.proc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledForJreRange;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.JRE;
import org.junit.jupiter.api.condition.OS;

/**
 * S3 (1.160.0): what a process started, ended with it. Stop on a project script killed the shell
 * and left what it had started - make, ROBOT, Java - running under nobody, writing into the
 * project. These start real processes: whether a real grandchild dies is the point.
 *
 * <p>OntoBoard is Java 8 code, so Java 9's process handles are read here by reflection, as the
 * tree itself reads them.
 */
class ProcessTreeTest {

    private static boolean windows() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    }

    private static Class<?> handles() throws ClassNotFoundException {
        return Class.forName("java.lang.ProcessHandle");
    }

    /** The processes this JVM has started, and what they started, now. */
    private static List<Object> descendantsOfThisJvm() throws Exception {
        Object current = handles().getMethod("current").invoke(null);
        @SuppressWarnings("unchecked")
        Stream<Object> below = (Stream<Object>) handles().getMethod("descendants")
                .invoke(current);
        return below.collect(Collectors.toList());
    }

    private static String commandOf(Object handle) throws Exception {
        Object info = handles().getMethod("info").invoke(handle);
        Optional<?> command = (Optional<?>) Class.forName("java.lang.ProcessHandle$Info")
                .getMethod("command").invoke(info);
        return command.isPresent() ? String.valueOf(command.get()) : "";
    }

    private static boolean isAlive(Object handle) throws Exception {
        return (Boolean) handles().getMethod("isAlive").invoke(handle);
    }

    /**
     * The script's own program is a grandchild of Protégé: the shell's child. Stopped, it is
     * gone with the shell - within a guard of 30 s that a wait for its own end would overrun.
     */
    @Test
    @EnabledForJreRange(min = JRE.JAVA_9)
    void aGrandchildIsGoneAfterStop() throws Exception {
        final List<String> command = windows()
                ? Arrays.asList("cmd", "/c", "ping", "-n", "60", "127.0.0.1")
                : Arrays.asList("sh", "-c", "sleep 600 & wait");
        String program = windows() ? "ping" : "sleep";
        final ProcessRunner.Cancellation stop = new ProcessRunner.Cancellation();
        final AtomicReference<ProcessRunner.Outcome> outcome =
                new AtomicReference<ProcessRunner.Outcome>();
        final AtomicReference<IOException> failure = new AtomicReference<IOException>();
        final CountDownLatch done = new CountDownLatch(1);
        Thread worker = new Thread(() -> {
            ProcessRunner.cancelWith(stop);
            try {
                outcome.set(ProcessRunner.real().run(null, command, 5, null));
            } catch (IOException notStarted) {
                failure.set(notStarted);
            } finally {
                ProcessRunner.stopCancelling();
                done.countDown();
            }
        }, "process-tree-test");
        worker.setDaemon(true);
        worker.start();

        Object grandchild = null;
        List<String> seen = new ArrayList<String>();
        long until = System.currentTimeMillis() + 15000;
        while (grandchild == null && System.currentTimeMillis() < until) {
            seen.clear();
            for (Object each : descendantsOfThisJvm()) {
                String named = commandOf(each);
                seen.add(named);
                if (named.toLowerCase(Locale.ROOT).contains(program)) {
                    grandchild = each;
                }
            }
            if (grandchild == null) {
                Thread.sleep(100);
            }
        }
        assertNotNull(grandchild, "the script's program never started: " + seen + " "
                + failure.get());

        stop.cancel();

        long guard = System.currentTimeMillis() + 30000;
        while (isAlive(grandchild) && System.currentTimeMillis() < guard) {
            Thread.sleep(100);
        }
        assertFalse(isAlive(grandchild), "what the script started is stopped with it");
        assertTrue(done.await(30, TimeUnit.SECONDS), "the run returned");
        assertTrue(outcome.get().wasCancelled(), String.valueOf(outcome.get()));
    }

    /** From Java 9 on, the system's tree tells what a process started. */
    @Test
    @EnabledForJreRange(min = JRE.JAVA_9)
    void theSystemsTreeSeesChildrenFromJava9On() {
        assertTrue(ProcessTree.system().seesChildren());
    }

    /** Java 8 on Windows gives no process's id without native code: the tree cannot tell. */
    @Test
    @EnabledForJreRange(max = JRE.JAVA_8)
    @EnabledOnOs(OS.WINDOWS)
    void java8OnWindowsCannotSeeChildren() {
        assertFalse(ProcessTree.system().seesChildren());
    }

    /**
     * Where the tree cannot tell what a script started, Stop's words say so: those programs may
     * still run. Where it can, they say nothing more.
     */
    @Test
    void aTreeThatCannotSeeChildrenIsSaid() {
        ProcessTree blind = new ProcessTree() {
            @Override
            public boolean seesChildren() {
                return false;
            }

            @Override
            public void killAll(Process process) {
                process.destroyForcibly();
            }
        };
        ProcessTree sighted = new ProcessTree() {
            @Override
            public boolean seesChildren() {
                return true;
            }

            @Override
            public void killAll(Process process) {
                process.destroyForcibly();
            }
        };

        assertTrue(blind.whatAStopLeaves().toLowerCase(Locale.ROOT)
                .contains("programs it started may still run"), blind.whatAStopLeaves());
        assertEquals("", sighted.whatAStopLeaves());
    }
}

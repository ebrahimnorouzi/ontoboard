package de.fizkarlsruhe.ise.ontoboard.proc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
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
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledForJreRange;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.JRE;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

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
        assertEquals("", outcome.get().whatAStopLeft(), "and the stop has nothing to add");
    }

    // ------------------------------------------------------------- Git's shell on Windows

    /**
     * Seen in Protégé on Windows, 2026-12-22: Stop said "with the programs it started", and the
     * script's {@code sleep} ran on. Git for Windows' shell - the one OntoBoard tells a Windows
     * machine to install - starts a program through a process of its own that ends at once, so
     * Windows knows no living parent for the program, and Java's descendants, which are
     * Windows' parent links, do not hold it. The shell's own table does.
     */
    @Test
    @EnabledOnOs(OS.WINDOWS)
    @EnabledForJreRange(min = JRE.JAVA_9)
    void aProgramGitsShellStartedIsGoneAfterStop(@TempDir Path folder) throws Exception {
        Stopped stopped = stopThrough(ProcessTree.system(), "sh", folder, "sleep 600 &",
                "sleep", 30000);

        assertTrue(stopped.programGone, "what the script started is stopped with it: "
                + stopped.program);
        assertTrue(stopped.outcome.wasCancelled(), String.valueOf(stopped.outcome));
        assertEquals("", stopped.outcome.whatAStopLeft(), "and the stop has nothing to add");
    }

    /**
     * The same behind a wrapper script that becomes a Windows program, as ROBOT's script ends in
     * {@code exec java}: the program's parent lives, and that one's is gone.
     */
    @Test
    @EnabledOnOs(OS.WINDOWS)
    @EnabledForJreRange(min = JRE.JAVA_9)
    void aWindowsProgramBehindAWrapperScriptIsGoneAfterStop(@TempDir Path folder)
            throws Exception {
        Path inner = folder.resolve("inner.sh");
        Files.write(inner, "#!/bin/sh\nexec ping -n 600 127.0.0.1\n"
                .getBytes(StandardCharsets.UTF_8));

        Stopped stopped = stopThrough(ProcessTree.system(), "sh", folder,
                "sh '" + slashes(inner) + "' &", "ping", 30000);

        assertTrue(stopped.programGone, "what the script started is stopped with it: "
                + stopped.program);
        assertEquals("", stopped.outcome.whatAStopLeft(), "and the stop has nothing to add");
    }

    /**
     * Git for Windows has a second {@code sh.exe}, in its {@code bin}: a Windows program that
     * starts the real shell. Where that one is the PATH's, the shell is what Windows lists
     * under the process, and the shell's table is read from there.
     */
    @Test
    @EnabledOnOs(OS.WINDOWS)
    @EnabledForJreRange(min = JRE.JAVA_9)
    void aProgramStartedBehindGitsOtherShIsGoneAfterStop(@TempDir Path folder)
            throws Exception {
        File other = gitsOtherSh();
        Assumptions.assumeTrue(other != null, "no Git for Windows with a bin/sh.exe here");

        Stopped stopped = stopThrough(ProcessTree.system(), other.getAbsolutePath(), folder,
                "sleep 600 &", "sleep", 30000);

        assertTrue(stopped.programGone, "what the script started is stopped with it: "
                + stopped.program);
        assertEquals("", stopped.outcome.whatAStopLeft(), "and the stop has nothing to add");
    }

    /**
     * Where the shell's own table cannot be read, the stop says so - the script's programs may
     * still run - and names the shell and the {@code ps.exe} that was asked. It said "with the
     * programs it started" whatever it had been able to read.
     */
    @Test
    @EnabledOnOs(OS.WINDOWS)
    @EnabledForJreRange(min = JRE.JAVA_9)
    void whereTheShellsOwnTableCannotBeReadTheStopSaysSo(@TempDir Path folder)
            throws Exception {
        ProcessTree deaf = ProcessTree.handlesAsking(ps -> null);

        Stopped stopped = stopThrough(deaf, "sh", folder, "sleep 600 &", "sleep", 0);

        String left = stopped.outcome.whatAStopLeft();
        assertTrue(left.startsWith(" Programs it started may still run: "), left);
        assertTrue(left.contains("sh.exe keeps its own list of what it starts, and "), left);
        assertTrue(left.contains("ps.exe did not give that list, so only what Windows lists "
                + "under the script was stopped. The Task Manager shows them."), left);
    }

    /**
     * A table is the family's word, not Windows'. A program it names that is older than the
     * script is not the script's - an earlier holder of the table's id left it - and stays.
     */
    @Test
    @EnabledOnOs(OS.WINDOWS)
    @EnabledForJreRange(min = JRE.JAVA_9)
    void aProgramOlderThanTheScriptIsNotTakenOnATablesWord(@TempDir Path folder)
            throws Exception {
        final Process bystander = aBystander();
        try {
            final AtomicReference<String> wrong = new AtomicReference<String>();
            ProcessTree told = ProcessTree.handlesAsking(ps -> withARowUnderTheScriptsShell(
                    CygwinProcesses.ask(ps), folder, idOf(bystander), wrong));

            Stopped stopped = stopThrough(told, "sh", folder, "sleep 600 &", "sleep", 30000);

            assertNull(wrong.get(), wrong.get());
            assertTrue(stopped.programGone, "the script's own program is stopped: "
                    + stopped.program);
            assertTrue(bystander.isAlive(), "a program older than the script stays");
        } finally {
            end(bystander);
        }
    }

    /**
     * And one that started after the table was asked for is not the program the table named:
     * Windows gave it the id of one that ended. It stays.
     */
    @Test
    @EnabledOnOs(OS.WINDOWS)
    @EnabledForJreRange(min = JRE.JAVA_9)
    void aProgramYoungerThanTheTableIsNotTakenOnItsWord(@TempDir Path folder)
            throws Exception {
        final AtomicReference<Process> bystander = new AtomicReference<Process>();
        try {
            final AtomicReference<String> wrong = new AtomicReference<String>();
            ProcessTree told = ProcessTree.handlesAsking(ps -> {
                List<String> table = CygwinProcesses.ask(ps);
                try {
                    bystander.set(aBystander());
                } catch (IOException notStarted) {
                    wrong.set("no bystander: " + notStarted);
                    return null;
                }
                return withARowUnderTheScriptsShell(table, folder, idOf(bystander.get()),
                        wrong);
            });

            Stopped stopped = stopThrough(told, "sh", folder, "sleep 600 &", "sleep", 30000);

            assertNull(wrong.get(), wrong.get());
            assertTrue(stopped.programGone, "the script's own program is stopped: "
                    + stopped.program);
            assertNotNull(bystander.get(), "the table was never asked for");
            assertTrue(bystander.get().isAlive(), "a program younger than the table stays");
        } finally {
            end(bystander.get());
        }
    }

    /**
     * Nor is a program the table calls ended. Its row keeps the Windows id it had, which
     * Windows may have given to another program since - and this bystander started after the
     * script and before the table was asked for, so neither time tells it from the script's
     * own: only the table's word for an ended program does.
     */
    @Test
    @EnabledOnOs(OS.WINDOWS)
    @EnabledForJreRange(min = JRE.JAVA_9)
    void aProgramTheTableCallsEndedIsNotTaken(@TempDir Path folder) throws Exception {
        final AtomicReference<Process> bystander = new AtomicReference<Process>();
        try {
            final AtomicReference<String> wrong = new AtomicReference<String>();
            final ProcessTree told = ProcessTree.handlesAsking(ps -> withARowUnderTheScriptsShell(
                    CygwinProcesses.ask(ps), folder, idOf(bystander.get()), "<defunct>", wrong));
            // The bystander starts as the stop begins: after the script, before the table.
            ProcessTree startingABystander = new ProcessTree() {
                @Override
                public boolean seesChildren() {
                    return told.seesChildren();
                }

                @Override
                public String killAll(Process process) {
                    try {
                        if (bystander.get() == null) {
                            bystander.set(aBystander());
                            Thread.sleep(200);
                        }
                    } catch (IOException | InterruptedException notStarted) {
                        wrong.set("no bystander: " + notStarted);
                    }
                    return told.killAll(process);
                }
            };

            Stopped stopped = stopThrough(startingABystander, "sh", folder, "sleep 600 &",
                    "sleep", 30000);

            assertNull(wrong.get(), wrong.get());
            assertTrue(stopped.programGone, "the script's own program is stopped: "
                    + stopped.program);
            assertNotNull(bystander.get(), "the stop never came");
            assertTrue(bystander.get().isAlive(), "a program the table calls ended stays");
        } finally {
            end(bystander.get());
        }
    }

    /**
     * A Windows program of the test's own that runs for a minute, and starts nothing. What it
     * prints goes nowhere: a file in the test's folder would be held, fresh, when the folder
     * is taken away.
     */
    private static Process aBystander() throws IOException {
        ProcessBuilder builder = new ProcessBuilder("ping", "-n", "60", "127.0.0.1");
        builder.redirectErrorStream(true);
        builder.redirectOutput(new File("NUL"));
        return builder.start();
    }

    /** Ends a bystander, and waits for its end. */
    private static void end(Process bystander) throws InterruptedException {
        if (bystander != null) {
            bystander.destroyForcibly();
            bystander.waitFor(20, TimeUnit.SECONDS);
        }
    }

    private static long idOf(Process process) {
        try {
            return (Long) Process.class.getMethod("pid").invoke(process);
        } catch (ReflectiveOperationException java8) {
            throw new IllegalStateException(java8);
        }
    }

    /**
     * Git's table with one row more: a program that the table says the script's shell started,
     * and that Windows' {@code windowsId} is. Null, with the reason in {@code wrong}, where the
     * script's own program is not in the table.
     */
    private static List<String> withARowUnderTheScriptsShell(List<String> table, Path folder,
            long windowsId, AtomicReference<String> wrong) {
        return withARowUnderTheScriptsShell(table, folder, windowsId, "/usr/bin/told", wrong);
    }

    /** The same, the row's last word - the program's path, as a rule - being {@code command}. */
    private static List<String> withARowUnderTheScriptsShell(List<String> table, Path folder,
            long windowsId, String command, AtomicReference<String> wrong) {
        List<CygwinProcesses.Row> rows = CygwinProcesses.parse(table);
        String program = saidIn(folder.resolve("said.txt"));
        if (rows == null || !program.matches("[0-9]+")) {
            wrong.set("no table, or no program: " + table + " [" + program + "]");
            return null;
        }
        for (CygwinProcesses.Row row : rows) {
            if (row.windowsId() == Long.parseLong(program)) {
                List<String> more = new ArrayList<String>(table);
                more.add("    99999 " + row.parent() + " " + row.group() + " " + windowsId
                        + "  ?        1000 00:00:00 " + command);
                return more;
            }
        }
        wrong.set("the script's program " + program + " is not in the table: " + table);
        return null;
    }

    /** The first file of that name in the PATH's folders; null where there is none. */
    private static File onThePath(String name) {
        String path = System.getenv("PATH");
        for (String folder : (path == null ? "" : path).split(File.pathSeparator)) {
            File there = new File(folder, name);
            if (!folder.isEmpty() && there.isFile()) {
                return there;
            }
        }
        return null;
    }

    /** Git for Windows' {@code bin/sh.exe}, found from the PATH's sh; null where there is none. */
    private static File gitsOtherSh() {
        File sh = onThePath("sh.exe");
        if (sh == null) {
            return null;
        }
        File folder = sh.getParentFile();
        if (CygwinProcesses.familyFolderOf(sh.getAbsolutePath()) == null) {
            // The PATH's sh is not the real shell: Git's other one, where the real one is by.
            File real = new File(folder.getParentFile(), "usr/bin/sh.exe");
            return CygwinProcesses.familyFolderOf(real.getAbsolutePath()) == null ? null : sh;
        }
        File root = folder.getParentFile() == null ? null : folder.getParentFile()
                .getParentFile();
        File other = root == null ? null : new File(root, "bin/sh.exe");
        return other != null && other.isFile()
                && CygwinProcesses.familyFolderOf(other.getAbsolutePath()) == null ? other : null;
    }

    private static String slashes(Path path) {
        return path.toAbsolutePath().toString().replace('\\', '/');
    }

    /** What the script wrote, once it is there whole; empty until then. */
    private static String saidIn(Path said) {
        try {
            return Files.isRegularFile(said)
                    ? new String(Files.readAllBytes(said), StandardCharsets.UTF_8).trim() : "";
        } catch (IOException heldForAMoment) {
            return "";
        }
    }

    /** What a stop through a tree came to. */
    private static final class Stopped {
        private ProcessRunner.Outcome outcome;
        private boolean programGone;
        private String program;
    }

    /**
     * Runs a script in {@code shell} that starts {@code program} with {@code start} and waits
     * for it, as a project script does, and stops the run through {@code tree}. The script says
     * which Windows process its program is - Cygwin's family tells that under {@code /proc} -
     * so that no other session's {@code sleep} is taken for it. Not run where there is no such
     * shell, or it is of another kind. Whatever the stop came to, the program is ended before
     * this returns.
     *
     * @param waitForItsEnd how long the program is given to be gone after the stop, in
     *                      milliseconds
     */
    private static Stopped stopThrough(final ProcessTree tree, String shell, Path folder,
            String start, String program, long waitForItsEnd) throws Exception {
        StringBuilder named = new StringBuilder();
        for (char letter : program.toCharArray()) {
            named.append('[').append(Character.toUpperCase(letter))
                    .append(Character.toLowerCase(letter)).append(']');
        }
        Path script = folder.resolve("script.sh");
        Path said = folder.resolve("said.txt");
        Files.write(script, ("#!/bin/sh\n"
                + "if [ ! -r /proc/$$/winpid ]; then echo other > \"$1\"; exit 0; fi\n"
                + start + "\n"
                + "child=$!\n"
                // The program is the process its exec made, not the shell's own copy before.
                + "while :; do\n"
                + "    [ -d /proc/$child ] || { echo gone > \"$1\"; exit 0; }\n"
                + "    { read -r exe < /proc/$child/exename; } 2>/dev/null\n"
                + "    case \"$exe\" in *" + named + "*) break ;; esac\n"
                + "done\n"
                + "cat /proc/$child/winpid > \"$1.part\" && mv \"$1.part\" \"$1\"\n"
                + "wait\n").getBytes(StandardCharsets.UTF_8));

        final List<String> command = Arrays.asList(shell, slashes(script), slashes(said));
        final ProcessRunner.Cancellation stop = new ProcessRunner.Cancellation(tree);
        final AtomicReference<ProcessRunner.Outcome> outcome =
                new AtomicReference<ProcessRunner.Outcome>();
        final AtomicReference<IOException> failure = new AtomicReference<IOException>();
        final CountDownLatch done = new CountDownLatch(1);
        Thread worker = new Thread(() -> {
            ProcessRunner.cancelWith(stop);
            try {
                outcome.set(ProcessRunner.real(tree).run(null, command, 5, null));
            } catch (IOException notStarted) {
                failure.set(notStarted);
            } finally {
                ProcessRunner.stopCancelling();
                done.countDown();
            }
        }, "process-tree-test");
        worker.setDaemon(true);
        worker.start();

        Object started = null;
        try {
            String word = "";
            long until = System.currentTimeMillis() + 60000;
            while (word.isEmpty() && done.getCount() > 0 && System.currentTimeMillis() < until) {
                word = saidIn(said);
                if (word.isEmpty()) {
                    Thread.sleep(100);
                }
            }
            if (word.isEmpty()) {
                word = saidIn(said);
            }
            Assumptions.assumeTrue(failure.get() == null,
                    "no " + shell + " to run: " + failure.get());
            Assumptions.assumeFalse("other".equals(word),
                    shell + " is not of Cygwin's family: it has no /proc/<id>/winpid");
            assertTrue(word.matches("[0-9]+"), "the script never said which process its "
                    + "program is: [" + word + "] " + outcome.get());
            Optional<?> handle = (Optional<?>) handles().getMethod("of", long.class)
                    .invoke(null, Long.parseLong(word));
            assertTrue(handle.isPresent(), "no process " + word);
            started = handle.get();
            Stopped stopped = new Stopped();
            stopped.program = commandOf(started);
            assertTrue(isAlive(started) && stopped.program.toLowerCase(Locale.ROOT)
                    .contains(program), "the script's program: " + stopped.program);

            stop.cancel();

            long guard = System.currentTimeMillis() + waitForItsEnd;
            while (isAlive(started) && System.currentTimeMillis() < guard) {
                Thread.sleep(100);
            }
            stopped.programGone = !isAlive(started);
            assertTrue(done.await(30, TimeUnit.SECONDS), "the run returned");
            stopped.outcome = outcome.get();
            return stopped;
        } finally {
            // Whatever the test came to, nothing of its own is left running.
            stop.cancel();
            if (started != null) {
                handles().getMethod("destroyForcibly").invoke(started);
            }
        }
    }

    // ------------------------------------------------------------------------ what it can tell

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

    /** A program of the test's own that runs for half a minute, and starts nothing. */
    private static Process aProgramAlone() throws IOException {
        ProcessBuilder builder = new ProcessBuilder(windows()
                ? Arrays.asList("ping", "-n", "30", "127.0.0.1") : Arrays.asList("sleep", "30"));
        builder.redirectErrorStream(true);
        Process process = builder.start();
        process.getOutputStream().close();
        return process;
    }

    /**
     * Where the tree can end the script alone - Java 8 on Windows - its stop says so: the
     * programs the script started may still run.
     */
    @Test
    void aTreeThatEndsTheProcessAloneSaysSo() throws Exception {
        Process process = aProgramAlone();
        try {
            String left = ProcessTree.alone().killAll(process);

            assertEquals(" Programs it started may still run: Java 8 on Windows cannot tell "
                    + "which they are, so only the script itself was stopped. The Task Manager "
                    + "shows them.", left);
            assertTrue(process.waitFor(30, TimeUnit.SECONDS), "and the process is ended");
        } finally {
            process.destroyForcibly();
        }
    }

    /** Where the tree can tell what a process started, its stop has nothing to add. */
    @Test
    void aTreeThatSeesChildrenHasNothingToAdd() throws Exception {
        Assumptions.assumeTrue(ProcessTree.system().seesChildren());
        Process process = aProgramAlone();
        try {
            assertEquals("", ProcessTree.system().killAll(process));
            assertTrue(process.waitFor(30, TimeUnit.SECONDS), "and the process is ended");
        } finally {
            process.destroyForcibly();
        }
    }

    /** No process, nothing to end and nothing to say. */
    @Test
    void noProcessIsNothingToSay() {
        assertEquals("", ProcessTree.system().killAll(null));
        assertEquals("", ProcessTree.alone().killAll(null));
    }
}

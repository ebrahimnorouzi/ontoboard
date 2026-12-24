package de.fizkarlsruhe.ise.ontoboard.proc;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * What a process started, ended with it (1.160.0, S3).
 *
 * <p>Killing a process does not kill what it started. Stop on a project script killed the shell,
 * and make, ROBOT and Java went on under nobody, writing into the project; a time that ran out
 * did the same. A stop now reads what the process started, right before, and ends the process
 * and then those, each before what it started in turn:
 *
 * <ul>
 *   <li>Java 9 and later: the process's handle and its descendants, by reflection, as OntoBoard
 *       is Java 8 code;</li>
 *   <li>Java 8 on Linux and macOS: the process's id, by reflection, {@code pgrep -P} for its
 *       children and theirs, then {@code kill -KILL};</li>
 *   <li>Java 8 on Windows: no process's id without native code - the process alone, as before,
 *       and the stop says so.</li>
 * </ul>
 *
 * <p>On Windows a process's descendants are not all that it started. A program of Cygwin's
 * family - Git for Windows' {@code sh}, the shell a Windows machine has for a script - starts
 * another through a process of its own that ends at once, and Windows knows no living parent
 * for what that one became: seen in Protégé on 2026-12-22, a script's {@code sleep}
 * running on after a Stop that said it had ended the script's programs. So under Java 9 and
 * later on Windows the family's own table is read as well ({@link CygwinProcesses}), and what
 * it names under the process is ended with it. Where that table cannot be read, the stop says
 * that programs may still run: {@link #killAll} returns the words.
 */
public abstract class ProcessTree {

    /** The system's, chosen at its first use. */
    private static volatile ProcessTree system;

    /** The tree of this Java on this system. */
    public static ProcessTree system() {
        ProcessTree chosen = system;
        if (chosen == null) {
            boolean windows = System.getProperty("os.name", "").toLowerCase(Locale.ROOT)
                    .contains("win");
            chosen = Handles.find(windows ? CygwinProcesses::ask : null);
            if (chosen == null) {
                chosen = windows ? new Alone() : new Pgrep();
            }
            system = chosen;
        }
        return chosen;
    }

    /**
     * The tree of Java 9 and later, asking {@code asker} for the tables that programs of
     * Cygwin's family keep - a test's, in place of their {@code ps.exe}; none are read with
     * null. Null under Java 8.
     */
    static ProcessTree handlesAsking(CygwinProcesses.Asker asker) {
        return Handles.find(asker);
    }

    /** The tree that ends the process alone, as Java 8 on Windows has it. */
    static ProcessTree alone() {
        return new Alone();
    }

    /** Whether it can tell what a process started. */
    public abstract boolean seesChildren();

    /**
     * Ends the process and what it started - read right before - forcibly, as a stop means the
     * thing stops. Each before what it started: a shell that still runs starts its next line
     * when the program it waits for is ended, and that one, started after the read, would go
     * on. Never throws. What a process that has already ended started is left: the system may
     * have given its id to another.
     *
     * @return what Stop's words add where it could not tell all that the process had started:
     *         those programs may still run. Empty where it could
     */
    public abstract String killAll(Process process);

    /** What a stop says under Java 8 on Windows, where the script alone can be ended. */
    static final String JAVA_8_ON_WINDOWS = " Programs it started may still run: Java 8 on "
            + "Windows cannot tell which they are, so only the script itself was stopped. The "
            + "Task Manager shows them.";

    /**
     * What a stop says where the table that a program of Cygwin's family keeps of what it
     * starts could not be read.
     *
     * @param program the program Windows held under the script: Git's shell, as a rule
     * @param ps      the {@code ps.exe} that was asked; null where there is none beside it
     */
    static String ownListNotRead(String program, File ps) {
        return " Programs it started may still run: " + program + " keeps its own list of "
                + "what it starts, and "
                + (ps == null ? "there is no ps.exe beside it to read that list with"
                        : ps + " did not give that list")
                + ", so only what Windows lists under the script was stopped. The Task Manager "
                + "shows them.";
    }

    /** Java 9 and later: {@code ProcessHandle}, by reflection. */
    private static final class Handles extends ProcessTree {

        /** How many generations down the family's tables are followed: a script's is a few. */
        private static final int DEPTH = 64;

        private final Method toHandle;
        private final Method descendants;
        private final Method destroyForcibly;
        private final Method of;
        private final Method pid;
        private final Method info;
        private final Method command;
        private final Method startInstant;
        /** Reads the table of a program of Cygwin's family; null where none are read. */
        private final CygwinProcesses.Asker asker;

        private Handles(Method toHandle, Method descendants, Method destroyForcibly, Method of,
                Method pid, Method info, Method command, Method startInstant,
                CygwinProcesses.Asker asker) {
            this.toHandle = toHandle;
            this.descendants = descendants;
            this.destroyForcibly = destroyForcibly;
            this.of = of;
            this.pid = pid;
            this.info = info;
            this.command = command;
            this.startInstant = startInstant;
            this.asker = asker;
        }

        /** Null under Java 8. */
        static Handles find(CygwinProcesses.Asker asker) {
            try {
                Class<?> handle = Class.forName("java.lang.ProcessHandle");
                Class<?> info = Class.forName("java.lang.ProcessHandle$Info");
                return new Handles(Process.class.getMethod("toHandle"),
                        handle.getMethod("descendants"), handle.getMethod("destroyForcibly"),
                        handle.getMethod("of", long.class), handle.getMethod("pid"),
                        handle.getMethod("info"), info.getMethod("command"),
                        info.getMethod("startInstant"), asker);
            } catch (ClassNotFoundException | NoSuchMethodException | RuntimeException java8) {
                return null;
            }
        }

        @Override
        public boolean seesChildren() {
            return true;
        }

        @Override
        public String killAll(Process process) {
            if (process == null) {
                return "";
            }
            List<Object> below = new ArrayList<Object>();
            String unread = "";
            if (process.isAlive()) {
                try {
                    Object handle = toHandle.invoke(process);
                    below.addAll(descendantsOf(handle));
                    if (asker != null) {
                        unread = alsoByTheirOwnTables(handle, below);
                    }
                } catch (ReflectiveOperationException | RuntimeException cannotRead) {
                    // The process, with what was read by then - and the stop says so.
                    Throwable why = cannotRead.getCause() == null ? cannotRead
                            : cannotRead.getCause();
                    unread = " Programs it started may still run: what it started could not "
                            + "be read (" + why + ").";
                }
            }
            process.destroyForcibly();
            // A generation at a time, as the JDK lists them: each before what it started.
            for (Object each : below) {
                try {
                    destroyForcibly.invoke(each);
                } catch (ReflectiveOperationException | RuntimeException gone) {
                    // Ended meanwhile.
                }
            }
            return unread;
        }

        /** A table of Cygwin's family, and the moment right before it was asked for. */
        private static final class Table {
            private final List<CygwinProcesses.Row> rows;
            private final Instant before;

            Table(List<CygwinProcesses.Row> rows, Instant before) {
                this.rows = rows;
                this.before = before;
            }
        }

        /**
         * Adds to {@code below} what the programs of Cygwin's family among the process and
         * its descendants started, as their own tables have it, and what those started in
         * turn - by the tables, and by Windows.
         *
         * <p>A table is the family's word, not Windows': each program it names is looked at
         * before it is taken ({@link #theOneTheTableNamed}).
         *
         * @return what Stop's words add where such a table could not be read; empty where
         *         each was, and where there is no such program
         */
        private String alsoByTheirOwnTables(Object root, List<Object> below)
                throws ReflectiveOperationException {
            Instant rootStarted = startOf(root);
            Set<Long> ours = new LinkedHashSet<Long>();
            List<Object> unseen = new ArrayList<Object>();
            ours.add(idOf(root));
            unseen.add(root);
            for (Object each : below) {
                ours.add(idOf(each));
                unseen.add(each);
            }
            // By the folder of the family's runtime: each installation keeps one table.
            Map<File, Table> tables = new LinkedHashMap<File, Table>();
            String unread = "";
            for (int depth = 0; depth < DEPTH && !unseen.isEmpty(); depth++) {
                for (Object each : unseen) {
                    String program = commandOf(each);
                    File folder = CygwinProcesses.familyFolderOf(program);
                    if (folder == null || tables.containsKey(folder)) {
                        continue;
                    }
                    File ps = new File(folder, "ps.exe");
                    Instant before = Instant.now();
                    List<CygwinProcesses.Row> rows = ps.isFile()
                            ? CygwinProcesses.parse(asker.ask(ps)) : null;
                    tables.put(folder, new Table(rows, before));
                    if (rows == null && unread.isEmpty()) {
                        unread = ownListNotRead(program, ps.isFile() ? ps : null);
                    }
                }
                unseen = new ArrayList<Object>();
                for (Table table : tables.values()) {
                    for (CygwinProcesses.Row row : CygwinProcesses.startedBy(table.rows, ours)) {
                        Object found = theOneTheTableNamed(row.windowsId(), rootStarted,
                                table.before);
                        if (found == null || !ours.add(row.windowsId())) {
                            continue;
                        }
                        below.add(found);
                        unseen.add(found);
                        for (Object under : descendantsOf(found)) {
                            if (ours.add(idOf(under))) {
                                below.add(under);
                                unseen.add(under);
                            }
                        }
                    }
                }
            }
            return unread;
        }

        /**
         * The Windows process a table named, or null where the process that has that id now
         * cannot be told to be it. It is the one where it started before the table was asked
         * for - a later one was given the id of one that ended - and not before the process
         * whose tree this is: what an earlier holder of a table's id left is older than that.
         */
        private Object theOneTheTableNamed(long windowsId, Instant rootStarted, Instant before)
                throws ReflectiveOperationException {
            Optional<?> now = (Optional<?>) of.invoke(null, windowsId);
            if (!now.isPresent()) {
                return null;
            }
            Instant started = startOf(now.get());
            if (started == null || started.isAfter(before)
                    || (rootStarted != null && started.isBefore(rootStarted))) {
                return null;
            }
            return now.get();
        }

        private List<Object> descendantsOf(Object handle) throws ReflectiveOperationException {
            List<Object> below = new ArrayList<Object>();
            ((java.util.stream.Stream<?>) descendants.invoke(handle)).forEach(below::add);
            return below;
        }

        private long idOf(Object handle) throws ReflectiveOperationException {
            return (Long) pid.invoke(handle);
        }

        /** The program's path, or null where the system does not tell it. */
        private String commandOf(Object handle) throws ReflectiveOperationException {
            Optional<?> named = (Optional<?>) command.invoke(info.invoke(handle));
            return named.isPresent() ? String.valueOf(named.get()) : null;
        }

        /** When the process started, or null where the system does not tell it. */
        private Instant startOf(Object handle) throws ReflectiveOperationException {
            Optional<?> started = (Optional<?>) startInstant.invoke(info.invoke(handle));
            return started.isPresent() ? (Instant) started.get() : null;
        }
    }

    /** Java 8 on Linux and macOS: the id from Java's own field, {@code pgrep} and {@code kill}. */
    private static final class Pgrep extends ProcessTree {

        /** How many generations down it looks: a script's tree is a few deep. */
        private static final int DEPTH = 32;

        @Override
        public boolean seesChildren() {
            return true;
        }

        @Override
        public String killAll(Process process) {
            if (process == null) {
                return "";
            }
            long pid = process.isAlive() ? pidOf(process) : -1;
            List<String> below = new ArrayList<String>();
            if (pid > 0) {
                List<String> parents = Collections.singletonList(Long.toString(pid));
                for (int depth = 0; depth < DEPTH && !parents.isEmpty(); depth++) {
                    List<String> children = new ArrayList<String>();
                    for (String parent : parents) {
                        for (String line : lines("pgrep", "-P", parent)) {
                            if (line.trim().matches("[0-9]+")) {
                                children.add(line.trim());
                            }
                        }
                    }
                    below.addAll(children);
                    parents = children;
                }
            }
            process.destroyForcibly();
            if (!below.isEmpty()) {
                // A generation at a time: each before what it started.
                List<String> kill = new ArrayList<String>(Arrays.asList("kill", "-KILL"));
                kill.addAll(below);
                lines(kill.toArray(new String[0]));
            }
            return "";
        }

        /** The process's id: Java 8 keeps it in a private field of its process class. */
        private static long pidOf(Process process) {
            try {
                Field pid = process.getClass().getDeclaredField("pid");
                pid.setAccessible(true);
                return pid.getLong(process);
            } catch (ReflectiveOperationException | RuntimeException hidden) {
                return -1;
            }
        }

        /**
         * What a small command prints; nothing when it cannot run, or takes over 5 s. Waited for
         * before it is read: a few process ids are far below what a pipe holds.
         */
        private static List<String> lines(String... command) {
            List<String> lines = new ArrayList<String>();
            try {
                ProcessBuilder builder = new ProcessBuilder(command);
                builder.redirectErrorStream(true);
                Process process = builder.start();
                process.getOutputStream().close();
                if (!process.waitFor(5, TimeUnit.SECONDS)) {
                    process.destroyForcibly();
                    return lines;
                }
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                        process.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        lines.add(line);
                    }
                }
            } catch (IOException cannotRun) {
                // No pgrep or kill here: the process alone.
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
            return lines;
        }
    }

    /** Java 8 on Windows: the process alone. */
    private static final class Alone extends ProcessTree {
        @Override
        public boolean seesChildren() {
            return false;
        }

        @Override
        public String killAll(Process process) {
            if (process == null) {
                return "";
            }
            process.destroyForcibly();
            return JAVA_8_ON_WINDOWS;
        }
    }
}

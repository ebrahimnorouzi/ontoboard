package de.fizkarlsruhe.ise.ontoboard.proc;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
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
 *       and {@link #whatAStopLeaves} says so.</li>
 * </ul>
 */
public abstract class ProcessTree {

    /** The system's, chosen at its first use. */
    private static volatile ProcessTree system;

    /** The tree of this Java on this system. */
    public static ProcessTree system() {
        ProcessTree chosen = system;
        if (chosen == null) {
            chosen = Handles.find();
            if (chosen == null) {
                chosen = System.getProperty("os.name", "").toLowerCase(Locale.ROOT)
                        .contains("win") ? new Alone() : new Pgrep();
            }
            system = chosen;
        }
        return chosen;
    }

    /** Whether it can tell what a process started. */
    public abstract boolean seesChildren();

    /**
     * Ends the process and what it started - read right before - forcibly, as a stop means the
     * thing stops. Each before what it started: a shell that still runs starts its next line
     * when the program it waits for is ended, and that one, started after the read, would go
     * on. Never throws. What a process that has already ended started is left: the system may
     * have given its id to another.
     */
    public abstract void killAll(Process process);

    /**
     * What Stop's words add where the tree cannot tell what a script started: those programs
     * may still run. Nothing where it can.
     */
    public String whatAStopLeaves() {
        return seesChildren() ? "" : " Programs it started may still run: Java 8 on Windows "
                + "cannot tell which they are, so only the script itself was stopped. The Task "
                + "Manager shows them.";
    }

    /** Java 9 and later: {@code ProcessHandle}, by reflection. */
    private static final class Handles extends ProcessTree {
        private final Method toHandle;
        private final Method descendants;
        private final Method destroyForcibly;

        private Handles(Method toHandle, Method descendants, Method destroyForcibly) {
            this.toHandle = toHandle;
            this.descendants = descendants;
            this.destroyForcibly = destroyForcibly;
        }

        /** Null under Java 8. */
        static Handles find() {
            try {
                Class<?> handle = Class.forName("java.lang.ProcessHandle");
                return new Handles(Process.class.getMethod("toHandle"),
                        handle.getMethod("descendants"), handle.getMethod("destroyForcibly"));
            } catch (ClassNotFoundException | NoSuchMethodException | RuntimeException java8) {
                return null;
            }
        }

        @Override
        public boolean seesChildren() {
            return true;
        }

        @Override
        public void killAll(Process process) {
            if (process == null) {
                return;
            }
            List<Object> below = new ArrayList<Object>();
            if (process.isAlive()) {
                try {
                    Object handle = toHandle.invoke(process);
                    ((java.util.stream.Stream<?>) descendants.invoke(handle)).forEach(below::add);
                } catch (ReflectiveOperationException | RuntimeException cannotRead) {
                    // The process alone, as before.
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
        public void killAll(Process process) {
            if (process == null) {
                return;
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
        public void killAll(Process process) {
            if (process != null) {
                process.destroyForcibly();
            }
        }
    }
}

package de.fizkarlsruhe.ise.ontoboard.proc;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Running an external command without hanging Protege.
 *
 * <p>Extracted from the git integration after a review found the naive version could never time
 * out. The original drained the process's output to end-of-stream and only then called
 * {@code waitFor(timeout)} - so a process that never exits never closes its pipe, the read blocks
 * for ever, and the timeout below it is unreachable. The bound has to cover the read as well as
 * the wait, or it is not a bound. Both {@code git} and {@code make} are launched through here so
 * there is one copy of that lesson rather than two.
 *
 * <p>Nothing can answer a prompt from a background thread inside Protege, so the environment is
 * set to make the common tools fail rather than wait: a private repository that pops the Git
 * Credential Manager, or a {@code make} recipe that asks for confirmation, would otherwise block
 * behind the main window until somebody noticed.
 *
 * <p>No Protege types and no Swing.
 */
public final class ProcessRunner {

    /** What a command did. */
    public static final class Outcome {
        private final int exitCode;
        private final List<String> output;
        private final boolean timedOut;
        private final boolean cancelled;
        private final String left;

        public Outcome(int exitCode, List<String> output, boolean timedOut) {
            this(exitCode, output, timedOut, false);
        }

        public Outcome(int exitCode, List<String> output, boolean timedOut, boolean cancelled) {
            this(exitCode, output, timedOut, cancelled, "");
        }

        private Outcome(int exitCode, List<String> output, boolean timedOut, boolean cancelled,
                String left) {
            this.exitCode = exitCode;
            this.output = Collections.unmodifiableList(
                    new ArrayList<String>(output == null ? Collections.<String>emptyList()
                            : output));
            this.timedOut = timedOut;
            this.cancelled = cancelled;
            this.left = left == null ? "" : left;
        }

        /**
         * The same outcome, of a command whose stop could not tell all that the command had
         * started.
         *
         * @param left what the stop's words add, as {@link ProcessTree#killAll} gave it
         */
        public Outcome leaving(String left) {
            return new Outcome(exitCode, output, timedOut, cancelled, left);
        }

        /**
         * What a stop's words add where the stop - a person's, or a time that ran out - could
         * not tell all that the command had started: those programs may still run (1.160.0,
         * S3). Empty where it could, and for a command that was not stopped.
         */
        public String whatAStopLeft() {
            return left;
        }

        /**
         * True when the user stopped it rather than it failing or running out of time.
         *
         * <p>Worth distinguishing from a nonzero exit. A killed process exits nonzero and prints
         * whatever it had got to, which reads exactly like a build that broke - and telling
         * somebody their build failed when they stopped it themselves is a small lie that costs
         * them a diagnosis.
         */
        public boolean wasCancelled() {
            return cancelled;
        }

        public int getExitCode() {
            return exitCode;
        }

        /** Every line the command printed, in order, stdout and stderr interleaved as it wrote them. */
        public List<String> getOutput() {
            return output;
        }

        public boolean isSuccess() {
            return exitCode == 0;
        }

        /** True when the command was still running when its time ran out and was killed. */
        public boolean timedOut() {
            return timedOut;
        }

        /** The last line with anything on it - where a build tool puts the reason it failed. */
        public String lastMeaningfulLine() {
            for (int i = output.size() - 1; i >= 0; i--) {
                String line = output.get(i).trim();
                if (!line.isEmpty()) {
                    return line;
                }
            }
            return "";
        }

        @Override
        public String toString() {
            return "exit " + exitCode + (timedOut ? " (timed out)" : "")
                    + (cancelled ? " (cancelled)" : "") + ", " + output.size() + " lines";
        }
    }

    /**
     * A handle on whatever external command is running, so somebody can stop it.
     *
     * <p>Until this existed there was no way to stop a running child at all: the progress
     * dialog's button abandoned the <em>result</em> and left {@code make} or a project script
     * running to completion, holding a container and a CPU for however long it had left. The
     * dialog said so, which made it honest rather than acceptable.
     *
     * <p>It is deliberately not an interrupt. Interrupting the worker thread would also land on
     * the in-process ROBOT operations, which have no cancellation hook and would either ignore
     * it or fail somewhere unrelated with an interrupt nobody raised on purpose. This kills a
     * child process, and what it started (1.160.0, S3), and touches nothing else.
     */
    public static final class Cancellation {
        private final java.util.concurrent.atomic.AtomicReference<Process> current =
                new java.util.concurrent.atomic.AtomicReference<Process>();
        private final java.util.concurrent.atomic.AtomicBoolean cancelled =
                new java.util.concurrent.atomic.AtomicBoolean(false);
        /** What else has to stop with the process: the container it started. */
        private final java.util.concurrent.atomic.AtomicReference<Runnable> also =
                new java.util.concurrent.atomic.AtomicReference<Runnable>();
        /**
         * How the process is ended: with what it started. Stop killed a script's shell alone,
         * and make, ROBOT and Java went on writing into the project under nobody.
         */
        private final ProcessTree tree;
        /** What the tree said it could not end: the first such words, as one stop gives them. */
        private final java.util.concurrent.atomic.AtomicReference<String> left =
                new java.util.concurrent.atomic.AtomicReference<String>("");
        /** The threads that end the process on a press of the button. */
        private final List<Thread> stoppers =
                new java.util.concurrent.CopyOnWriteArrayList<Thread>();

        public Cancellation() {
            this(ProcessTree.system());
        }

        /** With a tree of the caller's: a test's, which records what it was asked to end. */
        Cancellation(ProcessTree tree) {
            this.tree = tree;
        }

        /**
         * Kills the running command, now or as soon as one starts.
         *
         * <p>The second half matters: a user who presses the button during the second or two
         * between "run the build" and the container actually starting would otherwise cancel
         * nothing, and the build would run on with the dialog gone.
         */
        public void cancel() {
            cancelled.set(true);
            Process running = current.get();
            if (running != null) {
                // On a thread of its own, as the container's stop: the button is pressed on the
                // event thread, and reading what a process started takes a moment - under Java
                // 8 on Linux and macOS, a pgrep for each generation.
                Thread stopper = new Thread(() -> noted(tree.killAll(running)),
                        "ontoboard-process-stop");
                stopper.setDaemon(true);
                stoppers.add(stopper);
                stopper.start();
            }
            stopAlso(also.get());
        }

        /** Keeps what a stop could not end: the first words, and never none over some. */
        private void noted(String unread) {
            if (unread != null && !unread.isEmpty()) {
                left.compareAndSet("", unread);
            }
        }

        /**
         * What the stop could not end, for the outcome's words: asked by the runner once the
         * process is gone. A press of the button ends the process on a thread of its own, and
         * the process's end comes before that thread has ended what the process started - so
         * this waits for it, a quarter of a minute at most.
         */
        String whatItLeft() {
            long until = System.currentTimeMillis() + 15000;
            for (Thread stopper : stoppers) {
                long still = until - System.currentTimeMillis();
                if (still <= 0 || stopper == Thread.currentThread()) {
                    continue;
                }
                try {
                    stopper.join(still);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
            return left.get();
        }

        public boolean isCancelled() {
            return cancelled.get();
        }

        /** Called by the runner when a process starts. */
        void took(Process process) {
            took(process, null);
        }

        /**
         * @param alsoStop what has to stop with the process and does not die with it - the
         *                 container a client started; null when there is nothing
         */
        void took(Process process, Runnable alsoStop) {
            current.set(process);
            also.set(alsoStop);
            if (cancelled.get()) {
                // Here, on the thread that runs the command and waits for its end anyway.
                noted(tree.killAll(process));
                stopAlso(alsoStop);
            }
        }

        /** Called by the runner when the process is gone. */
        void finished() {
            current.set(null);
            also.set(null);
        }

        /** On a thread of its own: the button is pressed on the event thread. */
        private static void stopAlso(Runnable alsoStop) {
            if (alsoStop != null) {
                Thread stopper = new Thread(alsoStop, "ontoboard-container-stop");
                stopper.setDaemon(true);
                stopper.start();
            }
        }
    }

    /**
     * Set for the duration of a background operation, so the command it launches can be stopped.
     *
     * <p>A thread-local for the same reason {@code BackgroundRun.abandoned()} is one: the work is
     * a {@code Callable} handed in by an action, and threading a handle through every operation
     * to reach the three that launch a process would be worse than asking.
     */
    private static final ThreadLocal<Cancellation> CANCELLATION = new ThreadLocal<Cancellation>();

    /** Makes {@code cancellation} apply to commands launched from this thread. */
    public static void cancelWith(Cancellation cancellation) {
        if (cancellation == null) {
            CANCELLATION.remove();
        } else {
            CANCELLATION.set(cancellation);
        }
    }

    /** Stops this thread's commands being cancellable. Always paired with {@link #cancelWith}. */
    public static void stopCancelling() {
        CANCELLATION.remove();
    }

    /** This thread's cancellation handle, or null when nothing is watching. */
    static Cancellation cancellationHere() {
        return CANCELLATION.get();
    }

    /** A container run with a name, and the command that takes that container away. */
    static final class ContainerRun {
        private final List<String> named;
        private final List<String> remove;

        ContainerRun(List<String> named, List<String> remove) {
            this.named = named;
            this.remove = remove;
        }

        /** The command, with {@code --name} in it. */
        List<String> named() {
            return named;
        }

        /** {@code <program> rm -f <name>}: stops the container and removes it. */
        List<String> remove() {
            return remove;
        }
    }

    /**
     * A command that starts a container - {@code <program> run ... --rm ...}, as OntoBoard
     * starts ODK's - with a name its container can be taken away by; null for any other
     * command.
     *
     * <p>A container is not the program that asked for it. Killing the client, which is
     * all that stopping a command did, leaves the container running to its end: seen on
     * 2026-11-15 with Docker Desktop - the client gone, the container still up, ODK's
     * target going on writing into the project behind a dialog that said it had been
     * stopped. So the run is named, and what stops it removes the container of that name.
     * The name is not in the command a person is shown: it changes nothing of what runs.
     *
     * @param name the name to give a run that has none
     */
    static ContainerRun containerRun(List<String> command, String name) {
        if (command == null || command.size() < 3 || !"run".equals(command.get(1))
                || !command.contains("--rm")) {
            return null;
        }
        int own = command.indexOf("--name");
        if (own >= 0 && own + 1 < command.size()) {
            return new ContainerRun(command, Arrays.asList(command.get(0), "rm", "-f",
                    command.get(own + 1)));
        }
        List<String> named = new ArrayList<String>(command);
        named.add(2, name);
        named.add(2, "--name");
        return new ContainerRun(named, Arrays.asList(command.get(0), "rm", "-f", name));
    }

    private static final java.util.concurrent.atomic.AtomicInteger CONTAINERS =
            new java.util.concurrent.atomic.AtomicInteger();

    /**
     * Takes a container away: stops it if it runs, removes it if it is there. Twice, a
     * moment apart - a client killed while its container was being made leaves one that
     * starts just after the first try. That there is none is no failure.
     */
    private static void takeAway(List<String> remove) {
        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                ProcessBuilder builder = new ProcessBuilder(remove);
                builder.redirectErrorStream(true);
                quieten(builder.environment());
                Process process = builder.start();
                process.getOutputStream().close();
                byte[] unread = new byte[1024];
                while (process.getInputStream().read(unread) >= 0) {
                    // Read, so that it never waits on a full pipe.
                }
                if (!process.waitFor(30, TimeUnit.SECONDS)) {
                    process.destroyForcibly();
                }
                if (attempt == 0) {
                    Thread.sleep(1500);
                }
            } catch (IOException cannotAsk) {
                return;
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    /**
     * How many lines the outcome keeps of a command whose lines all went to a sink (1.157.0):
     * the last ones, enough for {@link Outcome#lastMeaningfulLine()}. A project script printing
     * for minutes was held in memory line by line, while its window showed the last 4,000.
     */
    static final int KEPT_WITH_A_SINK = 1000;

    /** Told about each line as it arrives, so a long build is not a frozen dialog. */
    public interface Sink {
        void line(String text);
    }

    /** How a command gets run. Replaced in tests, so the decisions are checkable without one. */
    public interface Runner {
        Outcome run(File workingDirectory, List<String> command, long timeoutMinutes, Sink sink)
                throws IOException;
    }

    private ProcessRunner() {
    }

    /** Runs commands for real. */
    public static Runner real() {
        return real(ProcessTree.system());
    }

    /**
     * Runs commands for real, ending one whose time ran out, or whose thread was interrupted,
     * through {@code tree}: with what it started.
     */
    static Runner real(final ProcessTree tree) {
        return new Runner() {
            @Override
            public Outcome run(File workingDirectory, List<String> command, long timeoutMinutes,
                    final Sink sink) throws IOException {
                final ContainerRun container = containerRun(command, "ontoboard-"
                        + Long.toHexString(System.nanoTime()) + "-"
                        + CONTAINERS.incrementAndGet());
                final Runnable takeAway = container == null ? null : new Runnable() {
                    @Override
                    public void run() {
                        takeAway(container.remove());
                    }
                };
                ProcessBuilder builder = new ProcessBuilder(
                        container == null ? command : container.named());
                if (workingDirectory != null) {
                    builder.directory(workingDirectory);
                }
                // Interleaved rather than separated: a failure message split across two streams is
                // reassembled in the wrong order as often as not, and what a user needs is the
                // transcript they would have seen in a terminal.
                builder.redirectErrorStream(true);
                quieten(builder.environment());

                Process process = builder.start();
                final Cancellation cancellation = cancellationHere();
                if (cancellation != null) {
                    // Before anything else: if the user already pressed the button while the
                    // process was starting, this kills it rather than letting it run on.
                    cancellation.took(process, takeAway);
                }
                try {
                    // The command reads nothing from us, and an open pipe is one more thing for it
                    // to wait on.
                    process.getOutputStream().close();
                } catch (IOException alreadyClosed) {
                    // Going to be waited on regardless.
                }

                // Every line, or with a sink that has them all, the last of them.
                final java.util.Deque<String> collected = new java.util.ArrayDeque<String>();
                final int keep = sink == null ? Integer.MAX_VALUE : KEPT_WITH_A_SINK;
                final Process running = process;
                Thread drain = new Thread(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            BufferedReader reader = new BufferedReader(
                                    new InputStreamReader(running.getInputStream(), "UTF-8"));
                            try {
                                String line;
                                while ((line = reader.readLine()) != null) {
                                    synchronized (collected) {
                                        if (collected.size() == keep) {
                                            collected.removeFirst();
                                        }
                                        collected.addLast(line);
                                    }
                                    if (sink != null) {
                                        sink.line(line);
                                    }
                                }
                            } finally {
                                reader.close();
                            }
                        } catch (IOException stopped) {
                            // The process was destroyed under us, which is how a timeout ends.
                        }
                    }
                }, "ontoboard-process-output");
                drain.setDaemon(true);
                drain.start();

                boolean finished;
                try {
                    finished = process.waitFor(timeoutMinutes, TimeUnit.MINUTES);
                } catch (InterruptedException interrupted) {
                    // Before the flag is set again: a tree that waits for pgrep would be
                    // interrupted in its turn, and leave what the command started.
                    String left = tree.killAll(process);
                    Thread.currentThread().interrupt();
                    if (takeAway != null) {
                        Thread stopper = new Thread(takeAway, "ontoboard-container-stop");
                        stopper.setDaemon(true);
                        stopper.start();
                    }
                    return done(cancellation, new Outcome(-1, snapshot(collected), false, true)
                            .leaving(left));
                }
                if (!finished) {
                    // The process's end closes the pipe, which unblocks the reader at end of
                    // stream - unless something it started holds the pipe too, which is one more
                    // reason to end those as well.
                    String left = tree.killAll(process);
                    if (takeAway != null) {
                        // The time is up for the container as well, not only for its client.
                        takeAway.run();
                    }
                    join(drain);
                    return done(cancellation, new Outcome(-1, snapshot(collected), true)
                            .leaving(left));
                }
                join(drain);
                // A cancelled process exits nonzero like a failed one, so the flag rather than
                // the exit code is what distinguishes "you stopped it" from "it broke".
                boolean stopped = cancellation != null && cancellation.isCancelled();
                // What the stop could not end (1.160.0, S3 on Windows): the tree's own words,
                // for whoever says that the command was stopped.
                return done(cancellation,
                        new Outcome(process.exitValue(), snapshot(collected), false, stopped)
                                .leaving(stopped ? cancellation.whatItLeft() : ""));
            }
        };
    }

    /**
     * Environment that makes a tool fail rather than wait for input nobody can give it.
     *
     * <p>Package-visible so a test can check the settings are there. Getting this wrong does not
     * fail visibly - it hangs, once, on somebody else's machine, with a credential window behind
     * the main one.
     */
    static void quieten(Map<String, String> environment) {
        environment.put("GIT_TERMINAL_PROMPT", "0");
        environment.put("GCM_INTERACTIVE", "never");
        environment.put("GIT_ASKPASS", "");
        environment.put("SSH_ASKPASS", "");
        // make and the tools it calls: never page output, never colour it for a terminal that is
        // not there.
        environment.put("PAGER", "cat");
        environment.put("GIT_PAGER", "cat");
        environment.put("TERM", "dumb");
        environment.put("NO_COLOR", "1");
    }

    /**
     * Lets go of the finished process and returns the outcome unchanged.
     *
     * <p>Every exit from {@code run} goes through here. Leaving a dead process registered would
     * mean a later press of the button calling {@code destroyForcibly} on it - harmless in
     * itself, but it would report the <em>next</em> operation as cancelled when it was not.
     */
    private static Outcome done(Cancellation cancellation, Outcome outcome) {
        if (cancellation != null) {
            cancellation.finished();
        }
        return outcome;
    }

    private static List<String> snapshot(java.util.Deque<String> collected) {
        synchronized (collected) {
            return new ArrayList<String>(collected);
        }
    }

    /**
     * Waits for the last of the output, but not for ever.
     *
     * <p>The process has exited, so the pipe is at end of stream and this returns at once in
     * practice. The bound is there because "in practice" is exactly what the original code
     * assumed about the read itself.
     */
    private static void join(Thread drain) {
        try {
            drain.join(2000);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    /** Whether a command can be launched at all - {@code <tool> --version} succeeding. */
    public static boolean isAvailable(Runner runner, String tool, String versionFlag) {
        return succeeds(runner, Arrays.asList(tool, versionFlag));
    }

    /**
     * Whether a POSIX shell is on the PATH: {@code sh -c "exit 0"} succeeding (1.159.0, N8). dash,
     * {@code /bin/sh} on Debian and Ubuntu, refuses {@code --version}, so asking that said there
     * was no shell; running a command works in dash, bash and busybox alike.
     */
    public static boolean isShellAvailable(Runner runner) {
        return succeeds(runner, Arrays.asList("sh", "-c", "exit 0"));
    }

    private static boolean succeeds(Runner runner, List<String> command) {
        try {
            return runner.run(null, command, 1, null).isSuccess();
        } catch (IOException notThere) {
            return false;
        } catch (RuntimeException notThere) {
            return false;
        }
    }
}

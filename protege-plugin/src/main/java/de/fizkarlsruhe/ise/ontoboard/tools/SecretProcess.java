package de.fizkarlsruhe.ise.ontoboard.tools;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Runs a store's program with the secret on its standard input, never in its arguments, where
 * anything running as the same person can read them.
 *
 * <p>{@code ProcessRunner} learned that a bound on the wait alone is not a bound: a read that
 * waits for the end of a stream waits as long as the program does. Here the input is written,
 * and each output read, on a thread of its own, so a program that never reads its input, or never
 * ends, cannot hold the caller past the timeout. {@code ProcessRunner.Runner} gives a program no
 * input, which is why this is a runner of its own.
 *
 * <p>No Protégé types and no Swing.
 */
public interface SecretProcess {

    /** What a program did: its exit, and what it wrote to each stream. */
    final class Result {
        private final int exit;
        private final byte[] stdout;
        private final byte[] stderr;
        private final boolean timedOut;

        public Result(int exit, byte[] stdout, byte[] stderr) {
            this(exit, stdout, stderr, false);
        }

        private Result(int exit, byte[] stdout, byte[] stderr, boolean timedOut) {
            this.exit = exit;
            this.stdout = stdout.clone();
            this.stderr = stderr.clone();
            this.timedOut = timedOut;
        }

        /** A program that did not end in time, and was ended. */
        public static Result ranOutOfTime() {
            return new Result(-1, new byte[0], new byte[0], true);
        }

        public int exit() {
            return exit;
        }

        public byte[] stdout() {
            return stdout.clone();
        }

        public byte[] stderr() {
            return stderr.clone();
        }

        public boolean timedOut() {
            return timedOut;
        }
    }

    /**
     * Runs {@code command}, gives it {@code stdin} and then the end of its input, and waits at
     * most {@code timeoutMillis} for it to end; one that does not is ended.
     */
    Result run(List<String> command, byte[] stdin, long timeoutMillis) throws IOException;

    /** Runs programs for real, each started directly: no shell reads the command first. */
    SecretProcess SYSTEM = new SecretProcess() {
        /** How long the streams may stay open after the program ended: a child may hold them. */
        private static final long STREAMS_MILLIS = 2000L;

        @Override
        public Result run(List<String> command, byte[] stdin, long timeoutMillis)
                throws IOException {
            final Process process = new ProcessBuilder(command).start();
            final byte[] input = stdin == null ? new byte[0] : stdin.clone();
            final ByteArrayOutputStream out = new ByteArrayOutputStream();
            final ByteArrayOutputStream err = new ByteArrayOutputStream();
            Thread writer = started("ontoboard-secret-input", new Runnable() {
                @Override
                public void run() {
                    OutputStream to = process.getOutputStream();
                    try {
                        to.write(input);
                    } catch (IOException ended) {
                        // A program that ends without reading all of it has closed the pipe.
                    } finally {
                        try {
                            to.close();
                        } catch (IOException alreadyClosed) {
                            // The end of its input is what it gets either way.
                        }
                    }
                }
            });
            Thread reader = started("ontoboard-secret-output",
                    copying(process.getInputStream(), out));
            Thread errors = started("ontoboard-secret-errors",
                    copying(process.getErrorStream(), err));
            try {
                if (!process.waitFor(timeoutMillis, TimeUnit.MILLISECONDS)) {
                    // Its end closes the pipes, which ends the three threads.
                    process.destroyForcibly();
                    return Result.ranOutOfTime();
                }
                writer.join(STREAMS_MILLIS);
                reader.join(STREAMS_MILLIS);
                errors.join(STREAMS_MILLIS);
            } catch (InterruptedException interrupted) {
                process.destroyForcibly();
                Thread.currentThread().interrupt();
                throw new InterruptedIOException("Stopped while waiting for " + command.get(0));
            }
            return new Result(process.exitValue(), out.toByteArray(), err.toByteArray());
        }

        private Thread started(String name, Runnable work) {
            Thread thread = new Thread(work, name);
            thread.setDaemon(true);
            thread.start();
            return thread;
        }

        private Runnable copying(final InputStream from, final ByteArrayOutputStream to) {
            return new Runnable() {
                @Override
                public void run() {
                    byte[] buffer = new byte[4096];
                    try {
                        try {
                            int read;
                            while ((read = from.read(buffer)) >= 0) {
                                to.write(buffer, 0, read);
                            }
                        } finally {
                            from.close();
                        }
                    } catch (IOException ended) {
                        // The program was ended under us: what came before it is kept.
                    }
                }
            };
        }
    };
}

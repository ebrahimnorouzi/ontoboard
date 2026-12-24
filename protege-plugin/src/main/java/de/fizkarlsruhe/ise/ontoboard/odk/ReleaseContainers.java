package de.fizkarlsruhe.ise.ontoboard.odk;

import de.fizkarlsruhe.ise.ontoboard.proc.ProcessRunner;
import java.io.IOException;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;

/**
 * The containers releases run in this Protégé now, by the names the releases gave them, for
 * Protégé's quit to take away (1.160.0, S2).
 *
 * <p>A container is not the program that asked for it. Protégé closed during a release ended the
 * client, and ODK's container went on writing into the project; the next open offered the files
 * back while it still wrote. A release now names its container, writes the name in its mark, and
 * says here that it runs. A normal quit takes each such container away, after saying that it
 * quits: the release its end wakes then keeps its mark and its copy, for the next open to ask
 * about. A quit that is no normal one - the machine off, Protégé killed - leaves the container;
 * the next open asks the runtime whether it still runs.
 */
public final class ReleaseContainers {

    /** The one form of a release container's name: what a mark is read with. */
    private static final Pattern NAME = Pattern.compile("ontoboard-release-[0-9a-f]+-[0-9a-f]+");

    /** The containers running, by name, each with the program that runs it. */
    private static final Map<String, String> RUNNING = new LinkedHashMap<String, String>();

    private static final AtomicInteger NAMED = new AtomicInteger();

    private static final AtomicBoolean HOOKED = new AtomicBoolean();

    /** Set as Protégé quits, before its release containers are taken away. */
    static final AtomicBoolean QUITTING = new AtomicBoolean();

    private ReleaseContainers() {
    }

    /** A name for a new release's container: {@code ontoboard-release-<hex>-<hex>}. */
    static String newName() {
        return "ontoboard-release-" + Long.toHexString(System.currentTimeMillis()) + "-"
                + Integer.toHexString(NAMED.incrementAndGet());
    }

    /** Whether a name is of the form OntoBoard gives a release's container. */
    public static boolean isAReleaseContainer(String name) {
        return name != null && NAME.matcher(name).matches();
    }

    /**
     * A release's container is about to start: until {@link #finished}, Protégé's quit takes it
     * away.
     *
     * @param runtime the program that runs it
     */
    public static void started(String runtime, String name) {
        synchronized (RUNNING) {
            RUNNING.put(name, runtime);
        }
        hookOnce();
    }

    /** The container's run is over, however it ended. */
    public static void finished(String name) {
        synchronized (RUNNING) {
            RUNNING.remove(name);
        }
    }

    /**
     * Whether Protégé quits: a release that stops now keeps its mark and its copy, and asks
     * nothing - the next open asks about its files.
     */
    public static boolean quitting() {
        return QUITTING.get();
    }

    /**
     * What a quit does: says that it quits, then takes away each container a release still runs,
     * {@code <runtime> rm -f <name>}. One that cannot be taken away keeps none of the others.
     *
     * @param quitting set first
     */
    static Runnable quitHook(final ProcessRunner.Runner runner, final AtomicBoolean quitting) {
        return () -> {
            quitting.set(true);
            Map<String, String> left;
            synchronized (RUNNING) {
                left = new LinkedHashMap<String, String>(RUNNING);
            }
            for (Map.Entry<String, String> each : left.entrySet()) {
                try {
                    runner.run(null, Arrays.asList(each.getValue(), "rm", "-f", each.getKey()), 1,
                            null);
                } catch (IOException | RuntimeException notTakenAway) {
                    // Protégé quits, and there is no one to tell: the next open asks the runtime
                    // whether the container still runs.
                }
            }
        };
    }

    /** Once, with the first release container: a quit takes them away. */
    private static void hookOnce() {
        if (!HOOKED.compareAndSet(false, true)) {
            return;
        }
        try {
            Runtime.getRuntime().addShutdownHook(new Thread(quitHook(ProcessRunner.real(),
                    QUITTING), "OntoBoard: release containers"));
        } catch (IllegalStateException | SecurityException quitsAlready) {
            // Protégé quits already, or may not be told about it: the next open asks the runtime.
        }
    }
}

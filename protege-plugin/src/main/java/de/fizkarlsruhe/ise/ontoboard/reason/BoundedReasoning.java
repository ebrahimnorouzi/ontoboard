package de.fizkarlsruhe.ise.ontoboard.reason;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.reasoner.OWLReasoner;
import org.semanticweb.owlapi.reasoner.OWLReasonerConfiguration;
import org.semanticweb.owlapi.reasoner.OWLReasonerFactory;
import org.semanticweb.owlapi.reasoner.ReasonerInterruptedException;

/**
 * Reasoning that Stop and a time limit reach (1.160.0, M1, M2). Every reasoner made through
 * {@link #wrap} is interrupted when {@link #cancel} is called, and once the limit has passed - and
 * again on every tick after that, since HermiT clears its flag as each tableau test starts, so one
 * interrupt that lands between two tests is lost (review 1.139.0 I4). Once stopped or past the
 * limit no reasoner is made: a justification search, which makes many, ends at its next one.
 *
 * <p>Lifted from the assistant's proposal checks, whose watchdog was the only one: Explain the
 * reasoner problem, Why is this unsatisfiable?, the asking again before a question, and the
 * operations run behind {@code BackgroundRun}'s Stop use it too. A reasoner that does not answer
 * its interrupt finishes alone; the caller stops waiting for it.
 *
 * <p>The reasoners are its callers' to dispose of: they are only held weakly here, and
 * {@link #close} ends the watchdog.
 */
public final class BoundedReasoning implements AutoCloseable {

    /** How often a reasoning past its limit, or stopped, is interrupted again. */
    static final long TICK_MILLIS = 200L;

    private static final ScheduledThreadPoolExecutor WATCHDOG = watchdog();

    private final long limitMillis;
    /** When the limit passes, as {@link System#currentTimeMillis()} counts; none: MAX_VALUE. */
    private final long deadline;
    /** The reasoners made, held weakly; guarded by itself, as are ticking and closed. */
    private final List<WeakReference<OWLReasoner>> made = new ArrayList<WeakReference<OWLReasoner>>();
    private volatile boolean cancelled;
    private ScheduledFuture<?> ticking;
    private boolean closed;

    /** @param limitMillis how long the reasoning may take, from now; 0 for no limit */
    public BoundedReasoning(long limitMillis) {
        this(limitMillis, limitMillis > 0 ? System.currentTimeMillis() + limitMillis
                : Long.MAX_VALUE);
    }

    private BoundedReasoning(long limitMillis, long deadline) {
        this.limitMillis = limitMillis;
        this.deadline = deadline;
    }

    /** Reasoning that must end by {@code deadline}, a time as currentTimeMillis gives it. */
    public static BoundedReasoning until(long deadline) {
        return new BoundedReasoning(Math.max(1L, deadline - System.currentTimeMillis()), deadline);
    }

    private static ScheduledThreadPoolExecutor watchdog() {
        ScheduledThreadPoolExecutor executor = new ScheduledThreadPoolExecutor(1, work -> {
            Thread thread = new Thread(work, "OntoBoard reasoning watchdog");
            thread.setDaemon(true);
            return thread;
        });
        // A cancelled task holds its reasoning: gone from the queue at once, not when its delay
        // would have passed (review 1.139.0 M1).
        executor.setRemoveOnCancelPolicy(true);
        return executor;
    }

    /** The factory's reasoners, made only while this reasoning may go on, and stopped with it. */
    public OWLReasonerFactory wrap(OWLReasonerFactory factory) {
        return new Bounded(factory);
    }

    /** Stops the reasoning: every reasoner made is interrupted, and none is made after. */
    public void cancel() {
        cancelled = true;
        interruptAll();
        tick();
    }

    public boolean isCancelled() {
        return cancelled;
    }

    public boolean isPastDeadline() {
        return System.currentTimeMillis() >= deadline;
    }

    /** "Stopped.", or "It did not finish within 180 s."; null while the reasoning may go on. */
    public String why() {
        if (cancelled) {
            return "Stopped.";
        }
        return isPastDeadline() ? "It did not finish within " + seconds(limitMillis) + "." : null;
    }

    /**
     * What a failure of the work becomes: {@link Ended}, saying why, once this reasoning was
     * stopped or ran out of time - whatever the reasoner, or ROBOT around it, made of its
     * interrupt; otherwise the failure itself.
     */
    public RuntimeException endedOr(RuntimeException failed) {
        String why = why();
        return why == null || failed instanceof Ended ? failed : new Ended(why, failed);
    }

    /** Ends the watchdog and forgets the reasoners; their owners dispose of them. */
    @Override
    public void close() {
        synchronized (made) {
            closed = true;
            if (ticking != null) {
                ticking.cancel(false);
                ticking = null;
            }
            made.clear();
        }
    }

    /** For tests: watchdog tasks still queued. */
    public static int queuedWatchdogTasks() {
        return WATCHDOG.getQueue().size();
    }

    /** "0.3 s", "180 s". */
    static String seconds(long millis) {
        return millis % 1000 == 0 ? millis / 1000 + " s"
                : String.format(Locale.ROOT, "%.1f s", millis / 1000.0);
    }

    /** Refuses a new reasoner once the reasoning is stopped or past its limit. */
    private void mayGoOn() {
        String why = why();
        if (why != null) {
            throw new Ended(why, null);
        }
    }

    private OWLReasoner made(OWLReasoner reasoner) {
        synchronized (made) {
            if (!closed) {
                made.add(new WeakReference<OWLReasoner>(reasoner));
            }
        }
        if (cancelled || isPastDeadline()) {
            // Stopped while it was being made.
            interrupt(reasoner);
        }
        if (deadline != Long.MAX_VALUE) {
            tick();
        }
        return reasoner;
    }

    /**
     * Starts the watchdog's ticks, once, while the reasoning is open. Once it has ended and no
     * reasoner it made is left, the ticks end by themselves: none is made after the end, and a
     * reasoning its caller never closed holds no task in the queue for good.
     */
    private void tick() {
        synchronized (made) {
            if (ticking != null || closed) {
                return;
            }
            ticking = WATCHDOG.scheduleWithFixedDelay(() -> {
                if ((cancelled || isPastDeadline()) && interruptAll() == 0) {
                    synchronized (made) {
                        if (ticking != null) {
                            ticking.cancel(false);
                        }
                    }
                }
            }, TICK_MILLIS, TICK_MILLIS, TimeUnit.MILLISECONDS);
        }
    }

    /** Interrupts every reasoner made that is still about; how many there were. */
    private int interruptAll() {
        List<OWLReasoner> live = new ArrayList<OWLReasoner>();
        synchronized (made) {
            for (java.util.Iterator<WeakReference<OWLReasoner>> each = made.iterator();
                    each.hasNext();) {
                OWLReasoner reasoner = each.next().get();
                if (reasoner == null) {
                    each.remove();
                } else {
                    live.add(reasoner);
                }
            }
        }
        for (OWLReasoner reasoner : live) {
            interrupt(reasoner);
        }
        return live.size();
    }

    private static void interrupt(OWLReasoner reasoner) {
        try {
            reasoner.interrupt();
        } catch (RuntimeException ignored) {
            // A reasoner that cannot be interrupted, or is disposed already, finishes alone.
        }
    }

    /** A reasoning stopped, or past its limit: its message says which. */
    public static final class Ended extends ReasonerInterruptedException {
        private static final long serialVersionUID = 1L;

        Ended(String why, Throwable cause) {
            super(why, cause);
        }
    }

    /** The factory {@link #wrap} gives. */
    private final class Bounded implements OWLReasonerFactory {
        private final OWLReasonerFactory factory;

        Bounded(OWLReasonerFactory factory) {
            this.factory = factory;
        }

        @Override
        public String getReasonerName() {
            return factory.getReasonerName();
        }

        @Override
        public OWLReasoner createNonBufferingReasoner(OWLOntology ontology) {
            mayGoOn();
            return made(factory.createNonBufferingReasoner(ontology));
        }

        @Override
        public OWLReasoner createReasoner(OWLOntology ontology) {
            mayGoOn();
            return made(factory.createReasoner(ontology));
        }

        @Override
        public OWLReasoner createNonBufferingReasoner(OWLOntology ontology,
                OWLReasonerConfiguration configuration) {
            mayGoOn();
            return made(factory.createNonBufferingReasoner(ontology, configuration));
        }

        @Override
        public OWLReasoner createReasoner(OWLOntology ontology,
                OWLReasonerConfiguration configuration) {
            mayGoOn();
            return made(factory.createReasoner(ontology, configuration));
        }
    }
}

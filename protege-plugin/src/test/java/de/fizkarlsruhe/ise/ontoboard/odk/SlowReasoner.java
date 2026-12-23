package de.fizkarlsruhe.ise.ontoboard.odk;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.semanticweb.owlapi.reasoner.OWLReasoner;
import org.semanticweb.owlapi.reasoner.OWLReasonerFactory;
import org.semanticweb.owlapi.reasoner.ReasonerInterruptedException;

/**
 * HermiT, slowed down: ten seconds over {@code isConsistent}, and stopped when interrupted - a check
 * that cannot finish within a limit of a few hundred milliseconds, on any machine. A limit of 1 ms
 * on HermiT itself was a race, and 1.156.0's first macOS run, on a fast machine, saw HermiT win it.
 * Each tells a latch, where a test gives one, as its {@code isConsistent} begins to wait (1.159.0,
 * Task 2's sweep): a test that stops the check once told stops it in that wait - never while HermiT
 * is still being made, which heeds no stop, nor before the check has begun, when cancelling it
 * means it never runs at all.
 */
final class SlowReasoner {

    /** The longest any of them waits, should a test never let it go. */
    private static final long AT_MOST_MILLIS = 30_000;

    private SlowReasoner() {
    }

    static OWLReasonerFactory factory() {
        return factory(null);
    }

    /** {@link #factory()}, telling {@code entered} as {@code isConsistent} begins to wait. */
    static OWLReasonerFactory factory(CountDownLatch entered) {
        return slowedFrom(1, entered, interrupted -> Thread.sleep(10_000));
    }

    /**
     * HermiT, slowed down and deaf (1.158.0's Review Focus 3): over {@code isConsistent} until
     * {@code release} is told, going on when interrupted - a reasoner that does not stop when
     * asked, and ends when the test lets it. It waited three seconds, and a test that looked later
     * than that found it ended by itself (1.159.0, Task 2's sweep).
     */
    static OWLReasonerFactory deafUntil(CountDownLatch entered, final CountDownLatch release) {
        return slowedFrom(1, entered, interrupted -> waitDeaf(release));
    }

    /**
     * HermiT as it is when asked to stop (1.159.0, N2): twenty seconds over {@code isConsistent},
     * deaf to its thread's interrupt - as HermiT is - and stopped only by its own
     * {@link OWLReasoner#interrupt()}, which it answers as HermiT does, with a
     * {@link ReasonerInterruptedException}. {@link #factory()} cannot show what a check leaves
     * working: cancelling the check interrupts its sleep. Nor can {@link #deafUntil}, which never
     * stops when asked.
     */
    static OWLReasonerFactory hermitLike(CountDownLatch entered) {
        return slowAfter(1, entered);
    }

    /**
     * HermiT itself for the first {@code n - 1} reasoners it makes, and {@link #hermitLike} from
     * the n-th on: with {@code n} 2, a check whose verdict comes from HermiT and whose
     * explanation, which makes the reasoners after it, is slow. {@code entered} is told when the
     * n-th begins to wait, and the verdict is in by then.
     */
    static OWLReasonerFactory slowAfter(int n, CountDownLatch entered) {
        return slowedFrom(n, entered,
                interrupted -> waitUnlessInterrupted(20_000, interrupted));
    }

    /** How a slowed reasoner spends {@code isConsistent}; {@code interrupted}: it was asked to. */
    private interface Wait {
        void over(AtomicBoolean interrupted) throws InterruptedException;
    }

    /** HermiT, its n-th reasoner and those after it slowed by {@code wait}. */
    private static OWLReasonerFactory slowedFrom(final int n, final CountDownLatch entered,
            final Wait wait) {
        final OWLReasonerFactory hermit = ReleaseReasoners.factory("HermiT");
        final AtomicInteger made = new AtomicInteger();
        InvocationHandler factory = (proxy, method, args) -> {
            if (!"createReasoner".equals(method.getName())
                    && !"createNonBufferingReasoner".equals(method.getName())) {
                return method.invoke(hermit, args);
            }
            final OWLReasoner real = (OWLReasoner) method.invoke(hermit, args);
            if (made.incrementAndGet() < n) {
                return real;
            }
            final AtomicBoolean interrupted = new AtomicBoolean();
            InvocationHandler reasoner = (inner, call, callArgs) -> {
                if ("interrupt".equals(call.getName())) {
                    interrupted.set(true);
                } else if ("isConsistent".equals(call.getName())) {
                    if (entered != null) {
                        entered.countDown();
                    }
                    wait.over(interrupted);
                }
                return call.invoke(real, callArgs);
            };
            return Proxy.newProxyInstance(OWLReasoner.class.getClassLoader(),
                    new Class<?>[] {OWLReasoner.class}, reasoner);
        };
        return (OWLReasonerFactory) Proxy.newProxyInstance(
                OWLReasonerFactory.class.getClassLoader(),
                new Class<?>[] {OWLReasonerFactory.class}, factory);
    }

    /**
     * Waits {@code millis}, deaf to the thread's interrupt, unless {@code interrupted} is set:
     * then it ends as HermiT does, with a {@link ReasonerInterruptedException}.
     */
    private static void waitUnlessInterrupted(long millis, AtomicBoolean interrupted) {
        long end = System.nanoTime() + millis * 1_000_000L;
        boolean asked = false;
        try {
            while (System.nanoTime() < end) {
                if (interrupted.get()) {
                    throw new ReasonerInterruptedException("interrupted");
                }
                try {
                    Thread.sleep(10);
                } catch (InterruptedException deaf) {
                    asked = true;
                }
            }
        } finally {
            if (asked) {
                Thread.currentThread().interrupt();
            }
        }
    }

    /** Waits until {@code release} is told, whatever else it is told; asked to stop, it says so. */
    private static void waitDeaf(CountDownLatch release) {
        long end = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(AT_MOST_MILLIS);
        boolean asked = false;
        while (release.getCount() > 0 && System.nanoTime() < end) {
            try {
                release.await(20, TimeUnit.MILLISECONDS);
            } catch (InterruptedException interrupted) {
                asked = true;
            }
        }
        if (asked) {
            Thread.currentThread().interrupt();
        }
    }
}

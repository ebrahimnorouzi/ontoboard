package de.fizkarlsruhe.ise.ontoboard.odk;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import org.semanticweb.owlapi.reasoner.OWLReasoner;
import org.semanticweb.owlapi.reasoner.OWLReasonerFactory;

/**
 * HermiT, slowed down: ten seconds over {@code isConsistent}, and stopped when interrupted - a check
 * that cannot finish within a limit of a few hundred milliseconds, on any machine. A limit of 1 ms
 * on HermiT itself was a race, and 1.156.0's first macOS run, on a fast machine, saw HermiT win it.
 */
final class SlowReasoner {

    private SlowReasoner() {
    }

    static OWLReasonerFactory factory() {
        return slowed(10_000, true);
    }

    /**
     * HermiT, slowed down and deaf: {@code millis} over {@code isConsistent}, going on when
     * interrupted - a reasoner that does not stop when asked (1.158.0's Review Focus 3).
     */
    static OWLReasonerFactory deaf(long millis) {
        return slowed(millis, false);
    }

    private static OWLReasonerFactory slowed(final long millis, final boolean hearsInterrupts) {
        final OWLReasonerFactory hermit = ReleaseReasoners.factory("HermiT");
        InvocationHandler factory = (proxy, method, args) -> {
            if ("createReasoner".equals(method.getName())
                    || "createNonBufferingReasoner".equals(method.getName())) {
                final OWLReasoner real = (OWLReasoner) method.invoke(hermit, args);
                InvocationHandler reasoner = (inner, call, callArgs) -> {
                    if ("isConsistent".equals(call.getName())) {
                        if (hearsInterrupts) {
                            Thread.sleep(millis);
                        } else {
                            sleepDeaf(millis);
                        }
                    }
                    return call.invoke(real, callArgs);
                };
                return Proxy.newProxyInstance(OWLReasoner.class.getClassLoader(),
                        new Class<?>[] {OWLReasoner.class}, reasoner);
            }
            return method.invoke(hermit, args);
        };
        return (OWLReasonerFactory) Proxy.newProxyInstance(
                OWLReasonerFactory.class.getClassLoader(),
                new Class<?>[] {OWLReasonerFactory.class}, factory);
    }

    /** Waits {@code millis} whatever it is told; asked to stop, it says so afterwards. */
    private static void sleepDeaf(long millis) {
        long end = System.nanoTime() + millis * 1_000_000L;
        boolean asked = false;
        for (long left = millis; left > 0; left = (end - System.nanoTime()) / 1_000_000L) {
            try {
                Thread.sleep(Math.min(20, left));
            } catch (InterruptedException interrupted) {
                asked = true;
            }
        }
        if (asked) {
            Thread.currentThread().interrupt();
        }
    }
}

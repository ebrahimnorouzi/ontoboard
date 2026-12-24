package de.fizkarlsruhe.ise.ontoboard.reason;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.reasoner.OWLReasoner;
import org.semanticweb.owlapi.reasoner.OWLReasonerFactory;
import org.semanticweb.owlapi.reasoner.ReasonerInterruptedException;

/**
 * Reasoners that cannot finish (1.160.0, M1, M2): {@code isConsistent} waits until the reasoner's
 * own {@link OWLReasoner#interrupt()} is called - as HermiT stops - and then throws a
 * {@link ReasonerInterruptedException}, as HermiT does; or for 30 s, should a test never stop it.
 * {@link #entered} is told as a reasoner begins to wait, {@link #interrupted} when one is
 * interrupted. A test that stops a reasoning stops one of these, never a real reasoner given a
 * limit of a few milliseconds.
 */
public final class BlockingReasoners {

    /** The longest a reasoner waits, should a test never stop it. */
    private static final long AT_MOST_SECONDS = 30;

    /** Told as a reasoner's {@code isConsistent} begins to wait. */
    public final CountDownLatch entered = new CountDownLatch(1);

    /** Told when a reasoner's {@code interrupt()} is called. */
    public final CountDownLatch interrupted = new CountDownLatch(1);

    /** How many reasoners the factory has made. */
    public final AtomicInteger made = new AtomicInteger();

    /** The factory of such reasoners. */
    public OWLReasonerFactory factory() {
        return (OWLReasonerFactory) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] {OWLReasonerFactory.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "getReasonerName":
                            return "Blocking";
                        case "createReasoner":
                        case "createNonBufferingReasoner":
                            made.incrementAndGet();
                            return reasoner((OWLOntology) args[0]);
                        default:
                            return ofObject(proxy, method, args);
                    }
                });
    }

    private OWLReasoner reasoner(final OWLOntology ontology) {
        final CountDownLatch stop = new CountDownLatch(1);
        return (OWLReasoner) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] {OWLReasoner.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "isConsistent":
                            entered.countDown();
                            boolean stopped;
                            try {
                                stopped = stop.await(AT_MOST_SECONDS, TimeUnit.SECONDS);
                            } catch (InterruptedException threadInterrupted) {
                                Thread.currentThread().interrupt();
                                throw new ReasonerInterruptedException(threadInterrupted);
                            }
                            if (stopped) {
                                throw new ReasonerInterruptedException("interrupted");
                            }
                            return Boolean.TRUE;
                        case "interrupt":
                            stop.countDown();
                            interrupted.countDown();
                            return null;
                        case "dispose":
                            return null;
                        case "getRootOntology":
                            return ontology;
                        case "getReasonerName":
                            return "Blocking";
                        default:
                            return ofObject(proxy, method, args);
                    }
                });
    }

    private static Object ofObject(Object proxy, Method method, Object[] args) {
        switch (method.getName()) {
            case "toString":
                return "a reasoner that cannot finish";
            case "hashCode":
                return System.identityHashCode(proxy);
            case "equals":
                return proxy == args[0];
            default:
                throw new UnsupportedOperationException(method.getName());
        }
    }
}

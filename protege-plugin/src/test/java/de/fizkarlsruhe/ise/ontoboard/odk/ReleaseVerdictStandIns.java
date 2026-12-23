package de.fizkarlsruhe.ise.ontoboard.odk;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.reasoner.OWLReasoner;
import org.semanticweb.owlapi.reasoner.OWLReasonerFactory;
import org.semanticweb.owlapi.reasoner.impl.OWLClassNode;

/**
 * Stand-in reasoners for a release's check, for tests outside this package too (1.159.0, N1): a
 * "did not finish" is tested with a reasoner that cannot finish, never with a small limit given
 * to a real one - a 0 ms limit on HermiT was a race the macOS runner won at v1.158.0's tag.
 */
public final class ReleaseVerdictStandIns {

    private ReleaseVerdictStandIns() {
    }

    /**
     * The check of an open ontology, by HermiT slowed so that it cannot finish within a few
     * hundred milliseconds ({@link SlowReasoner}); the reasoner's name is only what is said.
     */
    public static ReleaseVerdict notFinishing(OWLOntology ontology, String reasoner,
            long limitMillis, BooleanSupplier stopped) {
        return ReleaseVerdict.check(ontology, reasoner, SlowReasoner.factory(), limitMillis,
                stopped);
    }

    /**
     * The same check by a reasoner that answers at once - consistent, every class can have
     * members: for the mutation check of a test that must see "did not finish".
     */
    public static ReleaseVerdict answeringAtOnce(OWLOntology ontology, String reasoner,
            long limitMillis, BooleanSupplier stopped) {
        return ReleaseVerdict.check(ontology, reasoner, new AtOnce().factory(), limitMillis,
                stopped);
    }

    /**
     * A reasoner that answers at once - consistent, and every class can have members - and notes
     * the thread it was made on, so that a test can wait until its answer is in.
     */
    static final class AtOnce {
        private final CountDownLatch made = new CountDownLatch(1);
        private volatile Thread worker;

        OWLReasonerFactory factory() {
            InvocationHandler factory = (proxy, method, args) -> {
                String name = method.getName();
                if ("createReasoner".equals(name) || "createNonBufferingReasoner".equals(name)) {
                    worker = Thread.currentThread();
                    made.countDown();
                    return reasoner();
                }
                if ("getReasonerName".equals(name)) {
                    return "At once";
                }
                return defaults(proxy, method, args);
            };
            return (OWLReasonerFactory) Proxy.newProxyInstance(
                    OWLReasonerFactory.class.getClassLoader(),
                    new Class<?>[] {OWLReasonerFactory.class}, factory);
        }

        /**
         * As a Stop polled while the check waits: returns once the answer is in - the worker it
         * was made on has ended - and never stops the check.
         */
        boolean answered() {
            try {
                if (!made.await(30, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("no reasoner was made within 30 seconds");
                }
                worker.join(30_000);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
            return false;
        }

        private static OWLReasoner reasoner() {
            InvocationHandler reasoner = (proxy, method, args) -> {
                String name = method.getName();
                if ("isConsistent".equals(name)) {
                    return true;
                }
                if ("getUnsatisfiableClasses".equals(name)) {
                    return new OWLClassNode(org.semanticweb.owlapi.apibinding.OWLManager
                            .getOWLDataFactory().getOWLNothing());
                }
                if ("dispose".equals(name) || "interrupt".equals(name)) {
                    return null;
                }
                return defaults(proxy, method, args);
            };
            return (OWLReasoner) Proxy.newProxyInstance(OWLReasoner.class.getClassLoader(),
                    new Class<?>[] {OWLReasoner.class}, reasoner);
        }
    }

    private static Object defaults(Object proxy, java.lang.reflect.Method method, Object[] args) {
        switch (method.getName()) {
            case "toString":
                return "a stand-in reasoner";
            case "hashCode":
                return System.identityHashCode(proxy);
            case "equals":
                return proxy == args[0];
            default:
                throw new UnsupportedOperationException(method.getName());
        }
    }
}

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
        final OWLReasonerFactory hermit = ReleaseReasoners.factory("HermiT");
        InvocationHandler factory = (proxy, method, args) -> {
            if ("createReasoner".equals(method.getName())
                    || "createNonBufferingReasoner".equals(method.getName())) {
                final OWLReasoner real = (OWLReasoner) method.invoke(hermit, args);
                InvocationHandler reasoner = (inner, call, callArgs) -> {
                    if ("isConsistent".equals(call.getName())) {
                        Thread.sleep(10_000);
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
}

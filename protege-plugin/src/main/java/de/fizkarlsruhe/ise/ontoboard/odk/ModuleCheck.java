package de.fizkarlsruhe.ise.ontoboard.odk;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLEquivalentClassesAxiom;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyCreationException;
import org.semanticweb.owlapi.model.parameters.Imports;
import org.semanticweb.owlapi.reasoner.InferenceType;
import org.semanticweb.owlapi.reasoner.Node;
import org.semanticweb.owlapi.reasoner.OWLReasoner;
import org.semanticweb.owlapi.reasoner.OWLReasonerFactory;
import org.semanticweb.owlapi.reasoner.SimpleConfiguration;

/**
 * D10, E4 (1.156.0): what a new import module makes a reasoner find that nobody asserted.
 *
 * <p>ODK's release reasons with {@code robot reason --equivalent-classes-allowed asserted-only}
 * and stops on two named classes that the reasoner finds equal when no axiom says they are. A
 * module can bring that about without a word. UO's units are classes with one member each, so
 * the BOT module of {@code gram} (2,326 axioms), which brings {@code giga base pair} with its
 * parent {@code base pair}, made the two equal - found only when Release stopped.
 *
 * <p>This reasons over the ontology with the module and without it, with the reasoner it is
 * given (HermiT) on a thread of its own and within a time limit, and lists the pairs of named
 * classes that are equal only with the module and that no axiom asserts. Without an answer in
 * time it claims nothing.
 */
public final class ModuleCheck {

    /** How long the reasoner is given, by default, before the import goes on without it. */
    public static final long DEFAULT_MILLIS = 20_000;

    /** Two named classes the reasoner finds equal, the one whose IRI sorts first first. */
    public static final class Pair {
        private final OWLClass first;
        private final OWLClass second;

        Pair(OWLClass one, OWLClass other) {
            boolean inOrder = one.getIRI().toString().compareTo(other.getIRI().toString()) <= 0;
            this.first = inOrder ? one : other;
            this.second = inOrder ? other : one;
        }

        public OWLClass first() {
            return first;
        }

        public OWLClass second() {
            return second;
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Pair && first.equals(((Pair) other).first)
                    && second.equals(((Pair) other).second);
        }

        @Override
        public int hashCode() {
            return 31 * first.hashCode() + second.hashCode();
        }

        @Override
        public String toString() {
            return first.getIRI() + " = " + second.getIRI();
        }
    }

    /** What the reasoner found - or that it had no answer, in time or at all. */
    public static final class Result {
        private final List<Pair> newEquivalences;
        private final boolean timedOut;
        private final boolean inconsistent;
        private final String failure;

        Result(List<Pair> newEquivalences, boolean timedOut, boolean inconsistent,
                String failure) {
            this.newEquivalences = Collections.unmodifiableList(newEquivalences);
            this.timedOut = timedOut;
            this.inconsistent = inconsistent;
            this.failure = failure;
        }

        /** The pairs equal with the module and not without it, that no axiom asserts. */
        public List<Pair> newEquivalences() {
            return newEquivalences;
        }

        /** Whether the reasoner had no answer within the time given; then nothing is claimed. */
        public boolean timedOut() {
            return timedOut;
        }

        /** Whether the ontology is consistent without the module and inconsistent with it. */
        public boolean inconsistent() {
            return inconsistent;
        }

        /** Why the reasoner could not answer at all - an unsupported datatype - or null. */
        public String failure() {
            return failure;
        }
    }

    private ModuleCheck() {
    }

    /**
     * What the module adds: the reasoner over {@code editWithModule} and {@code editWithout},
     * each with its imports, within {@code millis} for both.
     */
    public static Result of(final OWLOntology editWithModule, final OWLOntology editWithout,
            final OWLReasonerFactory hermit, long millis) {
        final Started started = new Started();
        final long limit = Math.max(1, millis);
        ExecutorService asking = Executors.newSingleThreadExecutor(work -> {
            Thread thread = new Thread(work, "OntoBoard: reasoning over a new import module");
            thread.setDaemon(true);
            return thread;
        });
        try {
            Future<Result> answer = asking.submit(() -> {
                Equalities before = equalities(editWithout, hermit, limit, started);
                Equalities after = equalities(editWithModule, hermit, limit, started);
                if (!after.consistent) {
                    return new Result(Collections.<Pair>emptyList(), false, before.consistent,
                            null);
                }
                List<Pair> fresh = new ArrayList<Pair>();
                for (Pair pair : after.pairs) {
                    if (!before.pairs.contains(pair) && !asserted(editWithModule, pair)) {
                        fresh.add(pair);
                    }
                }
                return new Result(fresh, false, false, null);
            });
            return answer.get(Math.max(0, millis), TimeUnit.MILLISECONDS);
        } catch (TimeoutException late) {
            started.stop();
            return unanswered(true, null);
        } catch (InterruptedException stopped) {
            started.stop();
            Thread.currentThread().interrupt();
            return unanswered(true, null);
        } catch (ExecutionException failed) {
            Throwable cause = failed.getCause() != null ? failed.getCause() : failed;
            if (cause instanceof org.semanticweb.owlapi.reasoner.TimeOutException
                    || cause instanceof org.semanticweb.owlapi.reasoner.ReasonerInterruptedException) {
                return unanswered(true, null);
            }
            String message = cause.getMessage();
            return unanswered(false, cause.getClass().getSimpleName()
                    + (message == null || message.trim().isEmpty() ? "" : ": " + message.trim()));
        } finally {
            asking.shutdownNow();
        }
    }

    /**
     * The ontology and its imports as one ontology, of a manager of its own, without the imported
     * ontology whose IRI is {@code leftOut} - the module as it was before - and with
     * {@code plus}. Nothing is fetched, and the ontologies given are not changed.
     */
    public static OWLOntology merged(OWLOntology ontology, IRI leftOut,
            Collection<OWLAxiom> plus) {
        Set<OWLAxiom> axioms = new HashSet<OWLAxiom>();
        for (OWLOntology part : ontology.getImportsClosure()) {
            com.google.common.base.Optional<IRI> iri = part.getOntologyID().getOntologyIRI();
            if (leftOut != null && iri.isPresent() && iri.get().equals(leftOut)) {
                continue;
            }
            axioms.addAll(part.getAxioms());
        }
        if (plus != null) {
            axioms.addAll(plus);
        }
        try {
            return OWLManager.createOWLOntologyManager().createOntology(axioms);
        } catch (OWLOntologyCreationException cannot) {
            throw new IllegalStateException("could not hold the ontology to reason over", cannot);
        }
    }

    private static Result unanswered(boolean timedOut, String failure) {
        return new Result(Collections.<Pair>emptyList(), timedOut, false, failure);
    }

    /** The reasoners started, so that a time limit reached stops each one, even a late one. */
    private static final class Started {
        private final List<OWLReasoner> reasoners = new ArrayList<OWLReasoner>();
        private boolean stopped;

        synchronized void add(OWLReasoner reasoner) {
            reasoners.add(reasoner);
            if (stopped) {
                reasoner.interrupt();
            }
        }

        synchronized void stop() {
            stopped = true;
            for (OWLReasoner reasoner : reasoners) {
                reasoner.interrupt();
            }
        }
    }

    /** Whether an ontology is consistent, and which of its named classes are equal. */
    private static final class Equalities {
        final boolean consistent;
        final Set<Pair> pairs;

        Equalities(boolean consistent, Set<Pair> pairs) {
            this.consistent = consistent;
            this.pairs = pairs;
        }
    }

    private static Equalities equalities(OWLOntology ontology, OWLReasonerFactory factory,
            long limit, Started started) {
        OWLReasoner reasoner = factory.createNonBufferingReasoner(ontology,
                new SimpleConfiguration(limit));
        started.add(reasoner);
        try {
            if (!reasoner.isConsistent()) {
                return new Equalities(false, Collections.<Pair>emptySet());
            }
            reasoner.precomputeInferences(InferenceType.CLASS_HIERARCHY);
            Set<Pair> pairs = new LinkedHashSet<Pair>();
            Set<OWLClass> seen = new HashSet<OWLClass>();
            for (OWLClass cls : ontology.getClassesInSignature(Imports.INCLUDED)) {
                if (cls.isBuiltIn() || seen.contains(cls)) {
                    continue;
                }
                Node<OWLClass> node = reasoner.getEquivalentClasses(cls);
                // An unsatisfiable class is equal to owl:Nothing and to every other one: that is
                // a different mistake, and the release says it as one.
                if (node.isBottomNode()) {
                    continue;
                }
                List<OWLClass> named = new ArrayList<OWLClass>();
                for (OWLClass member : node.getEntities()) {
                    if (!member.isBuiltIn()) {
                        named.add(member);
                    }
                }
                seen.addAll(named);
                for (int i = 0; i < named.size(); i++) {
                    for (int j = i + 1; j < named.size(); j++) {
                        pairs.add(new Pair(named.get(i), named.get(j)));
                    }
                }
            }
            return new Equalities(true, pairs);
        } finally {
            reasoner.dispose();
        }
    }

    /** Whether an axiom of the ontology or its imports says the two are equal, as ODK's check asks. */
    private static boolean asserted(OWLOntology ontology, Pair pair) {
        for (OWLOntology part : ontology.getImportsClosure()) {
            for (OWLEquivalentClassesAxiom axiom : part.getEquivalentClassesAxioms(pair.first)) {
                if (axiom.getNamedClasses().contains(pair.second)) {
                    return true;
                }
            }
        }
        return false;
    }
}

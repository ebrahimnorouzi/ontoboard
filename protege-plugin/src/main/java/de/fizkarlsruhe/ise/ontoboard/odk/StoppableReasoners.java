package de.fizkarlsruhe.ise.ontoboard.odk;

import java.util.ArrayList;
import java.util.List;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.reasoner.OWLReasoner;
import org.semanticweb.owlapi.reasoner.OWLReasonerConfiguration;
import org.semanticweb.owlapi.reasoner.OWLReasonerFactory;

/**
 * A reasoner's factory that keeps every reasoner it makes, so that a stop reaches each (1.159.0,
 * N2): Release's check - its verdict's reasoner, its explanation's, and those ROBOT's explanation
 * makes - and History's reasoning of the working copy. HermiT heeds no thread's interrupt, only its
 * own {@link OWLReasoner#interrupt()}. Before, Release's stop reached the verdict's reasoner alone,
 * and only while it answered, and the explanation ran on in the background; History's reached only
 * the reasoners made before it. One made after the stop is stopped as it is made.
 */
final class StoppableReasoners implements OWLReasonerFactory {
    private final OWLReasonerFactory factory;
    private final List<OWLReasoner> made = new ArrayList<OWLReasoner>();
    private boolean stopped;

    StoppableReasoners(OWLReasonerFactory factory) {
        this.factory = factory;
    }

    private OWLReasoner kept(OWLReasoner reasoner) {
        boolean late;
        synchronized (this) {
            made.add(reasoner);
            late = stopped;
        }
        if (late) {
            stop(reasoner);
        }
        return reasoner;
    }

    /** Asks each reasoner made to stop, and disposes of it; any made after this, as it is made. */
    void stop() {
        List<OWLReasoner> each;
        synchronized (this) {
            stopped = true;
            each = new ArrayList<OWLReasoner>(made);
        }
        for (OWLReasoner reasoner : each) {
            stop(reasoner);
        }
    }

    private static void stop(OWLReasoner reasoner) {
        try {
            reasoner.interrupt();
        } catch (RuntimeException | LinkageError cannot) {
            // Not every reasoner can be interrupted: its thread is a daemon, and is said to run on
            // when it does.
        }
        try {
            reasoner.dispose();
        } catch (RuntimeException | LinkageError cannot) {
            // The thread that made it disposes of it too, as it ends.
        }
    }

    @Override
    public String getReasonerName() {
        return factory.getReasonerName();
    }

    @Override
    public OWLReasoner createNonBufferingReasoner(OWLOntology ontology) {
        return kept(factory.createNonBufferingReasoner(ontology));
    }

    @Override
    public OWLReasoner createReasoner(OWLOntology ontology) {
        return kept(factory.createReasoner(ontology));
    }

    @Override
    public OWLReasoner createNonBufferingReasoner(OWLOntology ontology,
            OWLReasonerConfiguration config) {
        return kept(factory.createNonBufferingReasoner(ontology, config));
    }

    @Override
    public OWLReasoner createReasoner(OWLOntology ontology, OWLReasonerConfiguration config) {
        return kept(factory.createReasoner(ontology, config));
    }
}

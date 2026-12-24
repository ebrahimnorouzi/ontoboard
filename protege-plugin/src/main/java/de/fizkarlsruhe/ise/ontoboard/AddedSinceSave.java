package de.fizkarlsruhe.ise.ontoboard;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import org.protege.editor.owl.OWLEditorKit;
import org.protege.editor.owl.model.OWLModelManager;
import org.protege.editor.owl.model.io.IOListener;
import org.protege.editor.owl.model.io.IOListenerEvent;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyChange;
import org.semanticweb.owlapi.model.OWLOntologyChangeListener;
import org.semanticweb.owlapi.model.OWLOntologyID;
import org.semanticweb.owlapi.model.OWLOntologyManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * What was added to each ontology since it was last saved or opened, for a failed build to name
 * first (1.160.0, M3): the change made a moment before is the likeliest slip, and the build named
 * it as one line of several, wherever the order of its words put it.
 *
 * <p>The net change is kept: an addition taken back - by a removal or by Protégé's Undo, which
 * applies the change taken back - drops out, and an axiom the save held, taken out and put back,
 * is not new. Loading adds no axiom here: the OWL API does not tell its listeners what a load
 * adds, and a load or a save starts the record again.
 *
 * <p>Each ontology's record is found by the ontology itself, not by its name: an ontology equals
 * any other of the same name, so the build's copy would have had its record. The ontology is held
 * weakly, so a closed one is let go.
 */
public final class AddedSinceSave extends IOListener implements OWLOntologyChangeListener {

    private static final Logger LOGGER = LoggerFactory.getLogger(AddedSinceSave.class);

    /** One ontology's net change since its last save. */
    private static final class Record {
        final WeakReference<OWLOntology> ontology;
        final Set<OWLAxiom> added = new HashSet<OWLAxiom>();
        final Set<OWLAxiom> removed = new HashSet<OWLAxiom>();

        Record(OWLOntology ontology) {
            this.ontology = new WeakReference<OWLOntology>(ontology);
        }
    }

    /** Every record, guarded by itself; few, as few as the ontologies open. */
    private static final List<Record> RECORDS = new ArrayList<Record>();

    private final OWLOntologyManager manager;

    /** A recorder for the ontologies of {@code manager}: it finds what a save names there. */
    public AddedSinceSave(OWLOntologyManager manager) {
        this.manager = manager;
    }

    /**
     * Puts a recorder on the window's model manager, for its changes and its saves, and gives what
     * takes it off again - run when the window closes.
     */
    static Runnable watch(OWLEditorKit kit) {
        try {
            final OWLModelManager models = kit.getModelManager();
            final AddedSinceSave recorder = new AddedSinceSave(models.getOWLOntologyManager());
            models.addOntologyChangeListener(recorder);
            models.addIOListener(recorder);
            return () -> {
                models.removeOntologyChangeListener(recorder);
                models.removeIOListener(recorder);
            };
        } catch (Throwable notWatched) {
            LOGGER.warn("OntoBoard does not record what was added since the last save",
                    notWatched);
            return () -> { };
        }
    }

    /**
     * The axioms added to {@code ontology} since it was last saved or opened, as they were added;
     * empty when nothing was, or when nothing records its changes.
     */
    public static Set<OWLAxiom> of(OWLOntology ontology) {
        if (ontology == null) {
            return Collections.emptySet();
        }
        synchronized (RECORDS) {
            Record record = find(ontology, false);
            return record == null ? Collections.<OWLAxiom>emptySet()
                    : Collections.unmodifiableSet(new HashSet<OWLAxiom>(record.added));
        }
    }

    /** {@code ontology} was saved, or opened again: nothing in it is new from now on. */
    public void saved(OWLOntology ontology) {
        if (ontology == null) {
            return;
        }
        synchronized (RECORDS) {
            Record record = find(ontology, false);
            if (record != null) {
                RECORDS.remove(record);
            }
        }
    }

    @Override
    public void ontologiesChanged(List<? extends OWLOntologyChange> changes) {
        synchronized (RECORDS) {
            for (OWLOntologyChange change : changes) {
                if (!change.isAxiomChange()) {
                    continue;
                }
                OWLAxiom axiom = change.getAxiom();
                if (change.isAddAxiom()) {
                    Record record = find(change.getOntology(), true);
                    if (!record.removed.remove(axiom)) {
                        record.added.add(axiom);
                    }
                } else if (change.isRemoveAxiom()) {
                    Record record = find(change.getOntology(), true);
                    if (!record.added.remove(axiom)) {
                        record.removed.add(axiom);
                    }
                }
            }
        }
    }

    @Override
    public void afterSave(IOListenerEvent event) {
        saved(named(event));
    }

    @Override
    public void afterLoad(IOListenerEvent event) {
        saved(named(event));
    }

    @Override
    public void beforeSave(IOListenerEvent event) {
    }

    @Override
    public void beforeLoad(IOListenerEvent event) {
    }

    /** The ontology of this recorder's manager that {@code event} is about; null if none. */
    private OWLOntology named(IOListenerEvent event) {
        OWLOntologyID id = event == null ? null : event.getOntologyID();
        if (id == null || manager == null) {
            return null;
        }
        try {
            return manager.getOntology(id);
        } catch (RuntimeException notThere) {
            return null;
        }
    }

    /** {@code ontology}'s record, found by the ontology itself; made when asked to. */
    private static Record find(OWLOntology ontology, boolean make) {
        for (Iterator<Record> each = RECORDS.iterator(); each.hasNext();) {
            Record record = each.next();
            OWLOntology held = record.ontology.get();
            if (held == null) {
                each.remove();
            } else if (held == ontology) {
                return record;
            }
        }
        if (!make) {
            return null;
        }
        Record made = new Record(ontology);
        RECORDS.add(made);
        return made;
    }
}

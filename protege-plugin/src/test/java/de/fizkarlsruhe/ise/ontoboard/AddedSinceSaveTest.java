package de.fizkarlsruhe.ise.ontoboard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.util.Collections;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.protege.editor.owl.model.io.IOListenerEvent;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyManager;
import org.semanticweb.owlapi.model.RemoveAxiom;

/**
 * What was added to an ontology since it was last saved, for a failed build to name first
 * (1.160.0, M3): the change made a moment before is the likeliest slip, and the build named it as
 * one line of several.
 */
class AddedSinceSaveTest {

    private static final String PIZZA = "http://example.org/pizza#";

    private OWLOntologyManager manager;
    private OWLDataFactory df;
    private OWLOntology own;
    private AddedSinceSave recorder;
    private OWLAxiom chiliIsVegetable;
    private OWLAxiom chiliIsMeat;
    private OWLAxiom meatIsNotVegetable;

    /** A pizza ontology as it was opened, then heard by the recorder. */
    @BeforeEach
    void anOpenedOntologyHeardByTheRecorder() throws Exception {
        manager = OWLManager.createOWLOntologyManager();
        df = manager.getOWLDataFactory();
        own = manager.createOntology(IRI.create("http://example.org/pizza"));
        OWLClass chili = df.getOWLClass(IRI.create(PIZZA + "chili"));
        OWLClass vegetable = df.getOWLClass(IRI.create(PIZZA + "vegetable"));
        OWLClass meat = df.getOWLClass(IRI.create(PIZZA + "meat"));
        chiliIsVegetable = df.getOWLSubClassOfAxiom(chili, vegetable);
        chiliIsMeat = df.getOWLSubClassOfAxiom(chili, meat);
        meatIsNotVegetable = df.getOWLDisjointClassesAxiom(meat, vegetable);
        manager.addAxiom(own, chiliIsVegetable);
        recorder = new AddedSinceSave(manager);
        manager.addOntologyChangeListener(recorder);
    }

    @AfterEach
    void recorderOff() {
        manager.removeOntologyChangeListener(recorder);
    }

    private IOListenerEvent eventFor(OWLOntology ontology) {
        return new IOListenerEvent(ontology.getOntologyID(), new File("pizza-edit.owl").toURI());
    }

    @Test
    void anAdditionIsRecorded() {
        manager.addAxiom(own, chiliIsMeat);

        assertEquals(Collections.singleton(chiliIsMeat), AddedSinceSave.of(own));
    }

    /** Protégé's Undo applies the change taken back, as a removal: the addition drops out. */
    @Test
    void anUndoneAdditionDropsOut() {
        manager.addAxiom(own, chiliIsMeat);
        manager.addAxiom(own, meatIsNotVegetable);

        manager.applyChange(new RemoveAxiom(own, chiliIsMeat));

        assertEquals(Collections.singleton(meatIsNotVegetable), AddedSinceSave.of(own));
    }

    /** An axiom the save held, taken out and put back, is not new. */
    @Test
    void anAxiomTakenOutAndPutBackIsNotNew() {
        manager.removeAxiom(own, chiliIsVegetable);
        manager.addAxiom(own, chiliIsVegetable);

        assertTrue(AddedSinceSave.of(own).isEmpty(), String.valueOf(AddedSinceSave.of(own)));
    }

    @Test
    void aSaveClearsTheRecord() {
        manager.addAxiom(own, chiliIsMeat);

        recorder.afterSave(eventFor(own));
        assertTrue(AddedSinceSave.of(own).isEmpty(), String.valueOf(AddedSinceSave.of(own)));

        manager.addAxiom(own, meatIsNotVegetable);
        assertEquals(Collections.singleton(meatIsNotVegetable), AddedSinceSave.of(own));
    }

    /** Opened again, the ontology is what its file holds: nothing in it is new. */
    @Test
    void aReloadClearsTheRecord() {
        manager.addAxiom(own, chiliIsMeat);

        recorder.afterLoad(eventFor(own));

        assertTrue(AddedSinceSave.of(own).isEmpty(), String.valueOf(AddedSinceSave.of(own)));
    }

    /**
     * The build's copy has the ontology's name and none of its record: an ontology is equal to
     * any other of the same name, so a record looked up by name would be the copy's too.
     */
    @Test
    void aCopyByTheSameNameHasNoRecord() throws Exception {
        manager.addAxiom(own, chiliIsMeat);
        OWLOntology copy = OWLManager.createOWLOntologyManager().createOntology(
                IRI.create("http://example.org/pizza"));
        assertEquals(own, copy, "equal by name");

        assertTrue(AddedSinceSave.of(copy).isEmpty(), String.valueOf(AddedSinceSave.of(copy)));
        assertTrue(AddedSinceSave.of(null).isEmpty());
        assertEquals(Collections.singleton(chiliIsMeat), AddedSinceSave.of(own));
    }
}

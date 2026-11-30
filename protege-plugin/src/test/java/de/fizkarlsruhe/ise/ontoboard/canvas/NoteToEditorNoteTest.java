package de.fizkarlsruhe.ise.ontoboard.canvas;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.AddAxiom;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAnnotationAssertionAxiom;
import org.semanticweb.owlapi.model.OWLLiteral;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyChange;
import org.semanticweb.owlapi.model.OWLOntologyManager;

/**
 * H2 (1.156.0): "are notes saved, and should they be?" A sticky note stays in the board's file,
 * and its menu says so; one that belongs to a term becomes the term's editor note (IAO_0000116),
 * which travels with the ontology.
 */
class NoteToEditorNoteTest {

    private static final IRI EGG = IRI.create("https://example.org/eggboil/EGGBOIL_0000001");

    @Test
    void aNoteBecomesAnEditorNoteOnTheTerm() throws Exception {
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLOntology ontology = manager.createOntology(IRI.create("https://example.org/eggboil.owl"));

        List<OWLOntologyChange> changes =
                NoteToEditorNote.changes(ontology, EGG, "  Check the boiling time.  ");

        assertEquals(1, changes.size(), String.valueOf(changes));
        assertTrue(changes.get(0) instanceof AddAxiom, String.valueOf(changes.get(0)));
        OWLAnnotationAssertionAxiom note =
                (OWLAnnotationAssertionAxiom) changes.get(0).getAxiom();
        assertEquals(IRI.create("http://purl.obolibrary.org/obo/IAO_0000116"),
                note.getProperty().getIRI());
        assertEquals(EGG, note.getSubject());
        OWLLiteral text = note.getValue().asLiteral().get();
        assertEquals("Check the boiling time.", text.getLiteral());
        assertFalse(text.hasLang(), "an untagged literal");
    }

    @Test
    void whereKeptNamesTheBoardFile() {
        String said = NoteToEditorNote.whereKept(new File("egg-edit.owl.ontoboard.json"));

        assertTrue(said.contains("egg-edit.owl.ontoboard.json"), said);
        assertTrue(said.contains("git"), said);
        assertTrue(said.contains("not part of the ontology"), said);
    }

    /**
     * The confirmation says what each undo does, and fits a 1024 px screen: the probe of Task 26
     * found it one line 1,012 px wide.
     */
    @Test
    void theConfirmationSaysBothUndosAndFitsTheScreen() {
        String said = NoteToEditorNote.madeMessage("raw egg <the first>");

        assertTrue(said.contains("raw egg &lt;the first&gt;"), said);
        assertTrue(said.contains("Edit &gt; Undo takes the annotation back"), said);
        assertTrue(said.contains("brings the note back"), said);
        int width = new javax.swing.JLabel(said).getPreferredSize().width;
        assertTrue(width <= 600, width + " px");
    }

    @Test
    void blankNotesAreRefused() throws Exception {
        OWLOntology ontology = OWLManager.createOWLOntologyManager()
                .createOntology(IRI.create("https://example.org/eggboil.owl"));

        for (String blank : new String[] {null, "", "   \n "}) {
            assertThrows(IllegalArgumentException.class,
                    () -> NoteToEditorNote.changes(ontology, EGG, blank), String.valueOf(blank));
        }
    }
}

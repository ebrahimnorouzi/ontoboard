package de.fizkarlsruhe.ise.ontoboard.canvas;

import de.fizkarlsruhe.ise.ontoboard.prov.EditorNotes;
import java.io.File;
import java.util.List;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyChange;

/**
 * A sticky note, and the term's editorial note it can become (H2, 1.156.0).
 *
 * <p>"Are notes saved, and should they be?" A note is about the board: it stays in the board's
 * file beside the ontology, which git shares, and is not part of the ontology (N9) - and its menu
 * now says so. A note that is really about a term, "check the boiling time" on the egg, becomes
 * that term's editor note, IAO_0000116, which the ontology carries into its release. The text is
 * written as Editorial note... writes it.
 */
public final class NoteToEditorNote {

    private NoteToEditorNote() {
    }

    /**
     * The changes that make {@code text} the editor note of {@code term}: none when the term has
     * that very note already.
     *
     * @throws IllegalArgumentException for a blank note, which has nothing to keep
     */
    public static List<OWLOntologyChange> changes(OWLOntology ontology, IRI term, String text) {
        if (text == null || text.trim().isEmpty()) {
            throw new IllegalArgumentException("A blank note has nothing to keep.");
        }
        return EditorNotes.addNote(ontology, term, EditorNotes.Kind.EDITOR, text);
    }

    /**
     * What is said once a note is a term's editorial note: what each undo does. Wrapped at
     * 420 px: on one line it made a window 1,012 px wide (Task 26's probe).
     */
    public static String madeMessage(String termLabel) {
        return "<html><body style='width:420px'>The note is now the editorial note of "
                + escape(termLabel) + " (IAO:0000116), and it is off the board.<br><br>Edit &gt; "
                + "Undo takes the annotation back. The board's own Undo (Ctrl+Z on the board) "
                + "brings the note back. Neither knows of the other, so undoing both takes "
                + "both.</body></html>";
    }

    private static String escape(String text) {
        return text == null ? "" : text.replace("&", "&amp;").replace("<", "&lt;")
                .replace(">", "&gt;");
    }

    /** The first line of a note's menu: where the note is kept. */
    public static String whereKept(File boardFile) {
        if (boardFile == null) {
            return "Kept with the board, which is not saved yet - not part of the ontology.";
        }
        return "Kept in the board's file " + boardFile.getName() + ", which git shares - not "
                + "part of the ontology.";
    }
}

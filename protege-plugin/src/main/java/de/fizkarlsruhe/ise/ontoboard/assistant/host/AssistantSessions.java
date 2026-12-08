package de.fizkarlsruhe.ise.ontoboard.assistant.host;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import org.semanticweb.owlapi.model.IRI;

/**
 * How the board and the assistant column of the same Protégé window reach each other: each
 * registers under its editor kit. "Add to assistant context" on the board asks for the column
 * registered under its own kit, OntoBoard &gt; Assistant for the column's Settings and question
 * box (H4, 1.156.0), and the column for the board, to draw an answer's changes on it (N10,
 * 1.158.0). Weak, so a closed window is forgotten.
 */
public final class AssistantSessions {

    private static final Map<Object, Consumer<IRI>> VIEWS =
            Collections.synchronizedMap(new WeakHashMap<Object, Consumer<IRI>>());

    private AssistantSessions() {
    }

    public static void register(Object editorKit, Consumer<IRI> adder) {
        if (editorKit != null && adder != null) {
            VIEWS.put(editorKit, adder);
        }
    }

    public static void unregister(Object editorKit) {
        if (editorKit != null) {
            VIEWS.remove(editorKit);
            COLUMNS.remove(editorKit);
        }
    }

    /** An assistant column, as OntoBoard &gt; Assistant reaches it (H4, 1.156.0). */
    public interface Column {
        /** Its Settings, in front. */
        void showSettings();

        /**
         * Its chat in front, the cursor in the question box, the selected term the question's
         * first chip; false, said in the column, when no term is selected.
         */
        boolean askAboutSelected();
    }

    private static final Map<Object, Column> COLUMNS =
            Collections.synchronizedMap(new WeakHashMap<Object, Column>());

    /** Registers the window's column for the OntoBoard menu, beside the board's adder. */
    public static void register(Object editorKit, Column column) {
        if (editorKit != null && column != null) {
            COLUMNS.put(editorKit, column);
        }
    }

    /** The window's assistant column, or null where it has none open. */
    public static Column columnOf(Object editorKit) {
        return editorKit == null ? null : COLUMNS.get(editorKit);
    }

    /** A board in the window, which draws the assistant's proposal over itself (N10). */
    public interface Board {
        /** Draws this proposal over the board, instead of any other. */
        void preview(BoardProposal proposal);

        /** Draws the board as the ontology has it again. */
        void endPreview();
    }

    private static final Map<Object, Board> BOARDS =
            Collections.synchronizedMap(new WeakHashMap<Object, Board>());

    /**
     * Registers the window's board, for the column to draw an answer's changes on (N10, 1.158.0).
     * The last one opened is the window's board.
     */
    public static void register(Object editorKit, Board board) {
        if (editorKit != null && board != null) {
            BOARDS.put(editorKit, board);
        }
    }

    /** The window's board, or null where none is open (N10). */
    public static Board boardOf(Object editorKit) {
        return editorKit == null ? null : BOARDS.get(editorKit);
    }

    /**
     * Forgets the window's board, if it is still this one: a board closed after another opened
     * leaves that one (N10). The column's going, {@link #unregister(Object)}, leaves the board.
     */
    public static void unregister(Object editorKit, Board board) {
        if (editorKit != null && board != null) {
            synchronized (BOARDS) {
                if (BOARDS.get(editorKit) == board) {
                    BOARDS.remove(editorKit);
                }
            }
        }
    }

    /** Whether this window has an assistant column to add to, for enabling the menu item. */
    public static boolean canAdd(Object editorKit) {
        return editorKit != null && VIEWS.get(editorKit) != null;
    }

    /** Adds the term to that window's assistant context; false when it has no column. */
    public static boolean addTerm(Object editorKit, IRI iri) {
        Consumer<IRI> adder = editorKit == null ? null : VIEWS.get(editorKit);
        if (adder == null || iri == null) {
            return false;
        }
        adder.accept(iri);
        return true;
    }
}

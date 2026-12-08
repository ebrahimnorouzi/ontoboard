package de.fizkarlsruhe.ise.ontoboard.assistant.host;

import de.fizkarlsruhe.ise.ontoboard.assistant.context.ContextItem;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import org.semanticweb.owlapi.model.IRI;

/**
 * How the board and the assistant column of the same Protégé window reach each other: each
 * registers under its editor kit. "Add to assistant context" on the board asks for the column
 * registered under its own kit, OntoBoard &gt; Assistant for the column's Settings and question
 * box (H4, 1.156.0), the column for the board, to draw an answer's changes on it (N10,
 * 1.158.0), and a result for the column, to be explained (N12, 1.158.0). Weak, so a closed window
 * is forgotten.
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

        /**
         * Its chat in front, these chips added and the question asked as Send asks what is
         * typed: with no model set up, or while an answer is coming, the question waits in the
         * box, and the column says why (N12, 1.158.0).
         */
        void explain(List<ContextItem> items, String question);
    }

    /**
     * How long a question waits for its column to be placed (N12): placing one takes seconds. A
     * column placed later, the placing given up, comes when the person is doing something else.
     */
    static final long WAITS_FOR = 2 * 60 * 1000L;

    /** A question waiting for its window's column to register (N12). */
    private static final class Waiting {
        private final List<ContextItem> items;
        private final String question;
        private final long since;

        private Waiting(List<ContextItem> items, String question, long since) {
            this.items = items;
            this.question = question;
            this.since = since;
        }
    }

    private static final Map<Object, Waiting> WAITING =
            Collections.synchronizedMap(new WeakHashMap<Object, Waiting>());

    /**
     * Asks the window's column about these chips, from anywhere - a result's dialog, a refusal, a
     * script's run (N12, 1.158.0). {@code showColumn} brings the OntoBoard tab and its column
     * forward; where the column was closed and is being placed, the question waits until the
     * column registers, and is asked there once.
     */
    public static void ask(Object editorKit, List<ContextItem> items, String question,
            Runnable showColumn) {
        ask(editorKit, items, question, showColumn, System.currentTimeMillis());
    }

    /** As {@link #ask(Object, List, String, Runnable)}, at this time. */
    static void ask(Object editorKit, List<ContextItem> items, String question,
            Runnable showColumn, long now) {
        if (editorKit == null || items == null || question == null) {
            return;
        }
        List<ContextItem> chips = Collections.unmodifiableList(new ArrayList<ContextItem>(items));
        Column column = columnOf(editorKit);
        if (column == null) {
            WAITING.put(editorKit, new Waiting(chips, question, now));
        }
        if (showColumn != null) {
            // Where the tab opens to show it, the column registers in here, and is asked then.
            showColumn.run();
        }
        if (column != null) {
            column.explain(chips, question);
        }
    }

    private static final Map<Object, Column> COLUMNS =
            Collections.synchronizedMap(new WeakHashMap<Object, Column>());

    /**
     * Registers the window's column for the OntoBoard menu, beside the board's adder; a question
     * waiting for it is asked there (N12).
     */
    public static void register(Object editorKit, Column column) {
        register(editorKit, column, System.currentTimeMillis());
    }

    /** As {@link #register(Object, Column)}, at this time. */
    static void register(Object editorKit, Column column, long now) {
        if (editorKit != null && column != null) {
            COLUMNS.put(editorKit, column);
            Waiting waiting = WAITING.remove(editorKit);
            if (waiting != null && now - waiting.since <= WAITS_FOR) {
                column.explain(waiting.items, waiting.question);
            }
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

package de.fizkarlsruhe.ise.ontoboard.assistant.host;

import de.fizkarlsruhe.ise.ontoboard.assistant.context.ContextItem;
import de.fizkarlsruhe.ise.ontoboard.assistant.session.SheetEditing;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.semanticweb.owlapi.model.IRI;

/**
 * How the board and the assistant column of the same Protégé window reach each other: each
 * registers under its editor kit. "Add to assistant context" on the board asks for the column
 * registered under its own kit, OntoBoard &gt; Assistant for the column's Settings and question
 * box (H4, 1.156.0), the column for the board, to draw an answer's changes on it (N10,
 * 1.158.0), and a result for the column, to be explained (N12, 1.158.0). Weak, so a closed window
 * is forgotten.
 *
 * <p>A window can have an Assistant column in two tabs (F7, N6, 1.159.0): each registers, the last
 * placed is the window's, a question goes to the one brought forward to show it, and closing one
 * leaves the other. Closing either took both away, and a result's question went to the one placed
 * last, wherever it was. Boards are kept the same way, the last opened the window's; a board
 * opening or closing is told to the columns, which draw the answer on the window's board (N6).
 */
public final class AssistantSessions {

    /** By window, the columns' adders in the order they were placed: the last is the window's. */
    private static final Map<Object, List<Consumer<IRI>>> VIEWS =
            Collections.synchronizedMap(new WeakHashMap<Object, List<Consumer<IRI>>>());

    private AssistantSessions() {
    }

    public static void register(Object editorKit, Consumer<IRI> adder) {
        if (editorKit != null && adder != null) {
            placed(VIEWS, editorKit, adder);
        }
    }

    /** Forgets this column's adder; another column's stays (F7). */
    public static void unregisterAdder(Object editorKit, Consumer<IRI> adder) {
        if (editorKit != null && adder != null) {
            gone(VIEWS, editorKit, adder);
        }
    }

    /** Forgets every column of the window. */
    public static void unregister(Object editorKit) {
        if (editorKit != null) {
            VIEWS.remove(editorKit);
            COLUMNS.remove(editorKit);
        }
    }

    /** {@code one} placed last in the window's list. */
    private static <T> void placed(Map<Object, List<T>> byWindow, Object editorKit, T one) {
        synchronized (byWindow) {
            List<T> placed = byWindow.get(editorKit);
            if (placed == null) {
                placed = new ArrayList<T>();
                byWindow.put(editorKit, placed);
            }
            placed.remove(one);
            placed.add(one);
        }
    }

    /** {@code one} taken out of the window's list; the window forgotten with its last. */
    private static <T> void gone(Map<Object, List<T>> byWindow, Object editorKit, T one) {
        synchronized (byWindow) {
            List<T> placed = byWindow.get(editorKit);
            if (placed != null) {
                placed.remove(one);
                if (placed.isEmpty()) {
                    byWindow.remove(editorKit);
                }
            }
        }
    }

    /** The one placed last in the window, or null. */
    private static <T> T last(Map<Object, List<T>> byWindow, Object editorKit) {
        if (editorKit == null) {
            return null;
        }
        synchronized (byWindow) {
            List<T> placed = byWindow.get(editorKit);
            return placed == null || placed.isEmpty() ? null : placed.get(placed.size() - 1);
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

        /**
         * As {@link #explain(List, String)}, telling {@code heard} what came of it once the column
         * has decided (1.160.0, M26): sent, or waiting in its box and why. A column that cannot
         * tell leaves {@code heard} unheard.
         */
        default void explain(List<ContextItem> items, String question,
                java.util.function.Consumer<Asked> heard) {
            explain(items, question);
        }

        /**
         * Adds the term to its context (1.160.0, M5); false where it has none to add to, and the
         * window's adder is used.
         */
        default boolean addTerm(IRI iri) {
            return false;
        }

        /**
         * A card's sheet change was taken back by the Sheets tab's Undo (1.160.0, M36): its
         * notice no longer says it is made.
         */
        default void takenBack(String what) {
        }

        /** Whether the column is placed inside {@code container}, a tab of the window. */
        default boolean isIn(Object container) {
            return false;
        }

        /**
         * A board of the window opened or closed (N6, 1.159.0): the window's board may be another
         * one now, or none.
         */
        default void boardsChanged() {
        }

        /**
         * What next? (1.159.0, C6): its chat in front, the project's next step worked out and
         * asked about; with no model set up, the step and its button shown instead.
         */
        default void whatNext() {
        }

        /** The task prompts its questions are asked with (1.159.0, Phase 2). */
        default de.fizkarlsruhe.ise.ontoboard.assistant.tasks.TaskLibrary prompts() {
            return de.fizkarlsruhe.ise.ontoboard.assistant.tasks.TaskLibrary.shipped();
        }
    }

    /**
     * The task prompts a question from anywhere in the window is asked with: its column's, the
     * project's edits among them, or the shipped ones (1.159.0, Phase 2).
     */
    public static de.fizkarlsruhe.ise.ontoboard.assistant.tasks.TaskLibrary prompts(
            Object editorKit) {
        Column column = editorKit == null ? null : columnOf(editorKit);
        return column == null ? de.fizkarlsruhe.ise.ontoboard.assistant.tasks.TaskLibrary.shipped()
                : column.prompts();
    }

    /**
     * The window's column placed in {@code container}, a tab of the window - the one placed last,
     * where two are - else the window's (F7, N6, 1.159.0).
     */
    public static Column columnIn(Object editorKit, Object container) {
        Column inside = columnInside(editorKit, container);
        return inside != null ? inside : columnOf(editorKit);
    }

    /**
     * The window's column inside this container - a tab - or null: unlike {@link #columnIn}, no
     * other column stands in for it. Whether a tab has a column of its own (C5, 1.159.0).
     */
    public static Column columnInside(Object editorKit, Object container) {
        if (editorKit == null || container == null) {
            return null;
        }
        synchronized (COLUMNS) {
            List<Column> placed = COLUMNS.get(editorKit);
            if (placed != null) {
                for (int i = placed.size() - 1; i >= 0; i--) {
                    if (placed.get(i).isIn(container)) {
                        return placed.get(i);
                    }
                }
            }
        }
        return null;
    }

    /** Forgets this column: another column of the window stays its column (F7). */
    public static void unregister(Object editorKit, Column column) {
        if (editorKit != null && column != null) {
            gone(COLUMNS, editorKit, column);
        }
    }

    /**
     * As {@link #ask(Object, List, String, Runnable)}: {@code showColumn} brings a column forward
     * and answers it, and the question goes to that column - with Assistant columns in two tabs,
     * the one shown, not the one placed last (F7, N6, 1.159.0). Null from it, the window's.
     */
    public static void ask(Object editorKit, List<ContextItem> items, String question,
            Supplier<Column> showColumn) {
        ask(editorKit, items, question, showColumn, null, System.currentTimeMillis());
    }

    /**
     * As {@link #ask(Object, List, String, Supplier)}, telling {@code heard} what came of it
     * (1.160.0, M26): waiting for the column while it is placed, then what the column did with
     * it - sent, or waiting in its box and why.
     */
    public static void ask(Object editorKit, List<ContextItem> items, String question,
            Supplier<Column> showColumn, java.util.function.Consumer<Asked> heard) {
        ask(editorKit, items, question, showColumn, heard, System.currentTimeMillis());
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
        private final java.util.function.Consumer<Asked> heard;

        private Waiting(List<ContextItem> items, String question, long since,
                java.util.function.Consumer<Asked> heard) {
            this.items = items;
            this.question = question;
            this.since = since;
            this.heard = heard;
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
            final Runnable showColumn, long now) {
        Supplier<Column> showing = showColumn == null ? null : () -> {
            showColumn.run();
            return null;
        };
        ask(editorKit, items, question, showing, null, now);
    }

    /** As {@link #ask(Object, List, String, Supplier)}, at this time. */
    static void ask(Object editorKit, List<ContextItem> items, String question,
            Supplier<Column> showColumn, long now) {
        ask(editorKit, items, question, showColumn, null, now);
    }

    /** As {@link #ask(Object, List, String, Supplier, java.util.function.Consumer)}, at this time. */
    static void ask(Object editorKit, List<ContextItem> items, String question,
            Supplier<Column> showColumn, java.util.function.Consumer<Asked> heard, long now) {
        if (editorKit == null || items == null || question == null) {
            return;
        }
        List<ContextItem> chips = Collections.unmodifiableList(new ArrayList<ContextItem>(items));
        Column column = columnOf(editorKit);
        Waiting waiting = null;
        if (column == null) {
            waiting = new Waiting(chips, question, now, heard);
            WAITING.put(editorKit, waiting);
        }
        // Where the tab opens to show it, the column registers in here, and is asked then.
        Column shown = showColumn == null ? null : showColumn.get();
        if (column != null) {
            explain(shown != null ? shown : column, chips, question, heard);
        } else if (heard != null && WAITING.get(editorKit) == waiting) {
            heard.accept(Asked.WAITS_FOR_COLUMN);
        }
    }

    /** {@code column} asked, {@code heard} told what came of it where it is given. */
    private static void explain(Column column, List<ContextItem> chips, String question,
            java.util.function.Consumer<Asked> heard) {
        if (heard == null) {
            column.explain(chips, question);
        } else {
            column.explain(chips, question, heard);
        }
    }

    /** By window, its columns in the order they were placed: the last is the window's. */
    private static final Map<Object, List<Column>> COLUMNS =
            Collections.synchronizedMap(new WeakHashMap<Object, List<Column>>());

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
            placed(COLUMNS, editorKit, column);
            Waiting waiting = WAITING.remove(editorKit);
            if (waiting != null && now - waiting.since <= WAITS_FOR) {
                explain(column, waiting.items, waiting.question, waiting.heard);
            }
        }
    }

    /** The window's assistant column - the one placed last - or null where it has none open. */
    public static Column columnOf(Object editorKit) {
        return last(COLUMNS, editorKit);
    }

    /** A board in the window, which draws the assistant's proposal over itself (N10). */
    public interface Board {
        /** Draws this proposal over the board, instead of any other. */
        void preview(BoardProposal proposal);

        /** Draws the board as the ontology has it again. */
        void endPreview();
    }

    /** By window, its boards in the order they were opened: the last is the window's (N6). */
    private static final Map<Object, List<Board>> BOARDS =
            Collections.synchronizedMap(new WeakHashMap<Object, List<Board>>());

    /**
     * Registers a board of the window, for the column to draw an answer's changes on (N10,
     * 1.158.0). The last one opened is the window's board (N6, 1.159.0): the board it replaces is
     * told to take off what it draws, and the window's columns are told, so that this one draws it.
     * The board replaced kept the answer's dashed boxes and bar, no longer updated.
     */
    public static void register(Object editorKit, Board board) {
        if (editorKit == null || board == null) {
            return;
        }
        Board replaced = last(BOARDS, editorKit);
        placed(BOARDS, editorKit, board);
        if (replaced != null && replaced != board) {
            replaced.endPreview();
        }
        boardsChanged(editorKit);
    }

    /** The window's board - the one opened last - or null where none is open (N10). */
    public static Board boardOf(Object editorKit) {
        return last(BOARDS, editorKit);
    }

    /**
     * Forgets a board of the window (N10): the one opened before it is the window's board again,
     * and the window's columns are told (N6, 1.159.0). Closing the board opened last left the
     * window with none while another was open. The column's going, {@link #unregister(Object)},
     * leaves the boards.
     */
    public static void unregister(Object editorKit, Board board) {
        if (editorKit == null || board == null) {
            return;
        }
        boolean registered;
        synchronized (BOARDS) {
            List<Board> placed = BOARDS.get(editorKit);
            registered = placed != null && placed.contains(board);
        }
        if (registered) {
            gone(BOARDS, editorKit, board);
            boardsChanged(editorKit);
        }
    }

    /** By window, its sheet editors in the order they were opened: the last is the window's. */
    private static final Map<Object, List<SheetEditing>> SHEETS =
            Collections.synchronizedMap(new WeakHashMap<Object, List<SheetEditing>>());

    /**
     * Registers a sheet editor of the window (C5, 1.159.0): the only way the assistant changes a
     * sheet, so that every change is in the editor, unsaved and one undo away. The last one
     * opened is the window's, as with boards.
     */
    public static void register(Object editorKit, SheetEditing sheets) {
        if (editorKit == null || sheets == null) {
            return;
        }
        placed(SHEETS, editorKit, sheets);
    }

    /** The window's sheet editor - the one opened last - or null where none is open. */
    public static SheetEditing sheetsOf(Object editorKit) {
        return last(SHEETS, editorKit);
    }

    /** Forgets a sheet editor of the window: the one opened before it is the window's again. */
    public static void unregister(Object editorKit, SheetEditing sheets) {
        if (editorKit == null || sheets == null) {
            return;
        }
        gone(SHEETS, editorKit, sheets);
    }

    /** Tells the window's columns that a board opened or closed (N6, 1.159.0). */
    private static void boardsChanged(Object editorKit) {
        List<Column> told;
        synchronized (COLUMNS) {
            List<Column> placed = COLUMNS.get(editorKit);
            told = placed == null ? Collections.<Column>emptyList() : new ArrayList<Column>(placed);
        }
        for (Column column : told) {
            column.boardsChanged();
        }
    }

    /**
     * Tells the window's columns that the Sheets tab's Undo took back a card's change (1.160.0,
     * M36): {@code what}, as Undo names it.
     */
    public static void takenBack(Object editorKit, String what) {
        if (editorKit == null || what == null) {
            return;
        }
        List<Column> told;
        synchronized (COLUMNS) {
            List<Column> placed = COLUMNS.get(editorKit);
            told = placed == null ? Collections.<Column>emptyList() : new ArrayList<Column>(placed);
        }
        for (Column column : told) {
            column.takenBack(what);
        }
    }

    /**
     * Whether a board in {@code container}, a tab of the window, has an assistant column to add
     * to: the tab's own, or the window's (1.160.0, M5).
     */
    public static boolean canAdd(Object editorKit, Object container) {
        return columnInside(editorKit, container) != null || canAdd(editorKit);
    }

    /**
     * Adds the term to the context of the column in {@code container}, the tab the board is in,
     * else of the window's (1.160.0, M5): Add to assistant context went to the column placed
     * last, which may be another tab's. False when the window has no column.
     */
    public static boolean addTerm(Object editorKit, Object container, IRI iri) {
        if (iri == null) {
            return false;
        }
        Column inside = columnInside(editorKit, container);
        if (inside != null && inside.addTerm(iri)) {
            return true;
        }
        return addTerm(editorKit, iri);
    }

    /** Whether this window has an assistant column to add to, for enabling the menu item. */
    public static boolean canAdd(Object editorKit) {
        return last(VIEWS, editorKit) != null;
    }

    /** Adds the term to that window's assistant context; false when it has no column. */
    public static boolean addTerm(Object editorKit, IRI iri) {
        Consumer<IRI> adder = last(VIEWS, editorKit);
        if (adder == null || iri == null) {
            return false;
        }
        adder.accept(iri);
        return true;
    }
}

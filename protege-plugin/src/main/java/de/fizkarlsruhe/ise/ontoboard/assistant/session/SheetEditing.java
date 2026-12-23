package de.fizkarlsruhe.ise.ontoboard.assistant.session;

import java.util.List;
import java.util.Map;

/**
 * The open sheet editor, as the assistant sees it (C5, 1.159.0): what the folder's sheets hold,
 * what is selected in them, and the only way the assistant changes one.
 *
 * <p>Nothing here writes a file. A change goes into the editor's open book, where the person sees
 * it, can undo it, and saves it or not, as any change of their own. With no editor open there is
 * nothing to change: {@link SheetChange#apply} says to open the Sheets tab first.
 *
 * <p>Rows are numbered as a spreadsheet numbers them: row 1 holds the headings, row 2 the
 * template, the data starts at row 3. Called on the event thread.
 */
public interface SheetEditing {

    /** What Accept says when no sheet editor is open. */
    String NONE_OPEN = "Open the OntoBoard Sheets tab first: the assistant changes a sheet only "
            + "through its editor, where you see the change and can undo it.";

    /** The open folder's sheets, by name, in the editor's order. */
    List<String> sheets();

    /** A sheet's headings, its first row; empty for a sheet that is not open. */
    List<String> headings(String sheet);

    /**
     * A row's cells by column, as wide as the sheet; empty for a row or a sheet that is not
     * there. Row 2 is the template: what each column does.
     */
    List<String> row(String sheet, int row);

    /** The cell under a heading in a row, or empty. */
    String cell(String sheet, int row, String heading);

    /** The sheet the editor shows, or null. */
    String shownSheet();

    /** The rows selected in the sheet the editor shows, as spreadsheet rows. */
    List<Integer> selectedRows();

    /** The check's findings in these rows of a sheet. */
    List<Finding> findings(String sheet, List<Integer> rows);

    /**
     * How many findings the check marks in each open sheet, the sheets with none left out
     * (1.159.0, C6): the next step's "a sheet's findings". None when the editor cannot say.
     */
    default Map<String, Integer> findingsBySheet() {
        return java.util.Collections.<String, Integer>emptyMap();
    }

    /**
     * Sets a cell that still holds {@code was}, as one change to undo.
     *
     * @return null when it was set; otherwise why not, for the person to read
     */
    String set(String sheet, int row, String heading, String was, String value);

    /**
     * A new row at the end of a sheet, with these cells by heading, as one change to undo.
     *
     * @return null when it was added; otherwise why not, for the person to read
     */
    String addRow(String sheet, Map<String, String> cells);

    /** How the person takes the last change back, for a card to say. */
    String undoHint();

    /**
     * Whether a change could be made now, as {@link #applyAll} checks it (S5): the sheet, row and
     * heading there, the cell still holding what the assistant read, no identifier from the
     * assistant, every name it writes naming one thing the sheets or the ontology have.
     *
     * @return null when it could; otherwise why not, for the person to read
     */
    String check(SheetChange change);

    /**
     * Makes these changes as one change to undo, once each is checked; none when one is refused.
     * A new row is given its identifier by OntoBoard, never by the assistant.
     *
     * @return null when they were made; otherwise why none was, for the person to read
     */
    String applyAll(List<SheetChange> changes);

    /** What the last change made did, for the notice after it; empty before the first. */
    String lastChange();

    /**
     * What identifies a row of a sheet while the editor has it open (E1, 1.159.0): a row moved by
     * a row put in or taken out above it is still the same row. Null when the editor cannot say.
     */
    default Object rowToken(String sheet, int row) {
        return null;
    }

    /**
     * Where the row {@link #rowToken} identified is now, as a spreadsheet numbers rows; 0 when it
     * is no longer in the sheet - deleted, or the sheet read again from its file.
     */
    default int rowNow(String sheet, Object token) {
        return 0;
    }

    /** A finding of the check: where it is, what is wrong, and the cell it suggests. */
    final class Finding {

        private final String sheet;
        private final int row;
        private final String heading;
        private final String message;
        private final String suggestion;

        public Finding(String sheet, int row, String heading, String message,
                String suggestion) {
            this.sheet = sheet;
            this.row = row;
            this.heading = heading == null ? "" : heading;
            this.message = message == null ? "" : message;
            this.suggestion = suggestion == null ? "" : suggestion;
        }

        public String getSheet() {
            return sheet;
        }

        public int getRow() {
            return row;
        }

        public String getHeading() {
            return heading;
        }

        public String getMessage() {
            return message;
        }

        /** The suggested cell, or empty when the check has none. */
        public String getSuggestion() {
            return suggestion;
        }

        @Override
        public String toString() {
            return sheet + " row " + row + " " + heading + ": " + message
                    + (suggestion.isEmpty() ? "" : " (" + suggestion + ")");
        }
    }
}

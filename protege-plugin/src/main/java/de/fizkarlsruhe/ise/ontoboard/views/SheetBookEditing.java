package de.fizkarlsruhe.ise.ontoboard.views;

import de.fizkarlsruhe.ise.ontoboard.assistant.session.SheetEditing;
import de.fizkarlsruhe.ise.ontoboard.sheet.SheetAudit;
import de.fizkarlsruhe.ise.ontoboard.sheet.SheetBook;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The sheet editor's book, as the assistant reads and changes it (C5, 1.159.0).
 *
 * <p>A change goes into the book the editor shows, as one change to undo, and the editor is told,
 * so that its table and its check catch up. Nothing is written to a file: the person saves, as
 * after any edit of their own. A cell is set only while it still holds what the assistant read,
 * as {@code SheetFix} applies a finding only while its cell still holds what the check saw; the
 * person may have typed in it since.
 */
final class SheetBookEditing implements SheetEditing {

    /** The editor this answers for. */
    interface Editor {

        SheetBook book();

        String shownSheet();

        /** The rows selected in the shown sheet, as spreadsheet rows. */
        List<Integer> selectedRows();

        /** A sheet changed: its table and the check catch up. */
        void changed(String sheet);
    }

    private final Editor editor;

    SheetBookEditing(Editor editor) {
        this.editor = editor;
    }

    @Override
    public List<String> sheets() {
        List<String> names = new ArrayList<String>();
        for (SheetBook.Sheet sheet : editor.book().getSheets()) {
            names.add(sheet.getName());
        }
        return names;
    }

    @Override
    public List<String> headings(String sheet) {
        return row(sheet, 1);
    }

    @Override
    public List<String> row(String sheet, int row) {
        SheetBook book = editor.book();
        if (sheet == null || book.get(sheet) == null || row < 1
                || row > book.get(sheet).getLastRow()) {
            return Collections.emptyList();
        }
        List<String> cells = new ArrayList<String>();
        for (int column = 1; column <= book.width(sheet); column++) {
            cells.add(book.cell(sheet, row, column));
        }
        return cells;
    }

    @Override
    public String cell(String sheet, int row, String heading) {
        int column = columnOf(sheet, heading);
        return column < 1 ? "" : editor.book().cell(sheet, row, column);
    }

    @Override
    public String shownSheet() {
        return editor.shownSheet();
    }

    @Override
    public List<Integer> selectedRows() {
        return editor.selectedRows();
    }

    @Override
    public List<Finding> findings(String sheet, List<Integer> rows) {
        List<Finding> found = new ArrayList<Finding>();
        SheetBook book = editor.book();
        if (sheet == null || book.get(sheet) == null || rows == null || rows.isEmpty()) {
            return found;
        }
        Set<Integer> asked = new HashSet<Integer>(rows);
        for (SheetAudit.Finding finding : book.audit(sheet)) {
            if (asked.contains(finding.getRow())) {
                found.add(new Finding(sheet, finding.getRow(), finding.getHeading(),
                        finding.getMessage(), finding.getSuggestion()));
            }
        }
        return found;
    }

    @Override
    public String set(final String sheet, final int row, String heading, String was,
            String value) {
        final SheetBook book = editor.book();
        if (sheet == null || book.get(sheet) == null) {
            return noSheet(sheet) + " Nothing was changed.";
        }
        if (row < SheetBook.FIRST_DATA_ROW) {
            return "Row " + row + " of " + sheet + " is one of its two heading rows, and the "
                    + "assistant changes data rows only. Nothing was changed.";
        }
        int last = book.get(sheet).getLastRow();
        if (row > last) {
            return sheet + " has no row " + row + ": its last row is " + last
                    + ". Nothing was changed.";
        }
        final int column = columnOf(sheet, heading);
        if (column < 1) {
            return sheet + " has no column headed \"" + heading + "\". Nothing was changed.";
        }
        String now = book.cell(sheet, row, column);
        String expected = was == null ? "" : was;
        if (!now.equals(expected)) {
            return heading + " in row " + row + " of " + sheet + " now holds \"" + now
                    + "\", not \"" + expected + "\": it changed after the assistant read it. "
                    + "Nothing was changed.";
        }
        final String after = value == null ? "" : value;
        if (now.equals(after)) {
            return heading + " in row " + row + " of " + sheet + " already holds \"" + after
                    + "\". Nothing was changed.";
        }
        book.asOneChange("the assistant's change to row " + row + " of " + sheet,
                () -> book.setCell(sheet, row, column, after) ? 1 : 0);
        editor.changed(sheet);
        return null;
    }

    @Override
    public String addRow(final String sheet, Map<String, String> cells) {
        final SheetBook book = editor.book();
        if (sheet == null || book.get(sheet) == null) {
            return noSheet(sheet) + " Nothing was added.";
        }
        if (cells == null || cells.isEmpty()) {
            return "A new row needs at least one cell. Nothing was added.";
        }
        final Map<Integer, String> byColumn = new LinkedHashMap<Integer, String>();
        List<String> unknown = new ArrayList<String>();
        for (Map.Entry<String, String> cell : cells.entrySet()) {
            int column = columnOf(sheet, cell.getKey());
            if (column < 1) {
                unknown.add("\"" + cell.getKey() + "\"");
            } else {
                byColumn.put(column, cell.getValue() == null ? "" : cell.getValue());
            }
        }
        if (!unknown.isEmpty()) {
            return sheet + " has no column headed " + String.join(" or ", unknown)
                    + ". Nothing was added.";
        }
        int added = book.asOneChange("the assistant's new row in " + sheet, () -> {
            int row = book.addRow(sheet);
            if (row == 0) {
                return 0;
            }
            for (Map.Entry<Integer, String> cell : byColumn.entrySet()) {
                book.setCell(sheet, row, cell.getKey(), cell.getValue());
            }
            return 1;
        });
        if (added == 0) {
            return "No row could be added to " + sheet + ". Nothing was added.";
        }
        editor.changed(sheet);
        return null;
    }

    @Override
    public String undoHint() {
        String next = editor.book().nextUndo();
        return next.isEmpty() ? "Undo in the Sheets tab takes back the last change."
                : "Undo in the Sheets tab takes it back (" + next + ").";
    }

    /** The column headed {@code heading}, the first if two are; 0 for none. */
    private int columnOf(String sheet, String heading) {
        if (heading == null || heading.trim().isEmpty()) {
            return 0;
        }
        List<String> headings = headings(sheet);
        for (int at = 0; at < headings.size(); at++) {
            if (headings.get(at).trim().equals(heading.trim())) {
                return at + 1;
            }
        }
        return 0;
    }

    private static String noSheet(String sheet) {
        return "There is no sheet called \"" + sheet + "\" in the open folder.";
    }
}

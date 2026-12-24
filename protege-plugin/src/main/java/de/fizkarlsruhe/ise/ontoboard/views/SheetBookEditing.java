package de.fizkarlsruhe.ise.ontoboard.views;

import de.fizkarlsruhe.ise.ontoboard.assistant.context.SheetRowsChip;
import de.fizkarlsruhe.ise.ontoboard.assistant.session.SheetChange;
import de.fizkarlsruhe.ise.ontoboard.assistant.session.SheetEditing;
import de.fizkarlsruhe.ise.ontoboard.robot.TemplateColumns;
import de.fizkarlsruhe.ise.ontoboard.sheet.IriGenerator;
import de.fizkarlsruhe.ise.ontoboard.sheet.LabelIndex;
import de.fizkarlsruhe.ise.ontoboard.sheet.SheetAudit;
import de.fizkarlsruhe.ise.ontoboard.sheet.SheetBook;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.semanticweb.owlapi.model.IRI;

/**
 * The sheet editor's book, as the assistant reads and changes it (C5, 1.159.0).
 *
 * <p>A change goes into the book the editor shows, as one change to undo, and the editor is told,
 * so that its table and its check catch up. Nothing is written to a file: the person saves, as
 * after any edit of their own. A cell is set only while it still holds what the assistant read,
 * as {@code SheetFix} applies a finding only while its cell still holds what the check saw; the
 * person may have typed in it since.
 *
 * <p>An identifier never comes from the assistant (S5): a cell in the ID column is refused, and an
 * added row is given its identifier as Generate IRIs... would give it one. A name the change
 * writes must name one thing the sheets or the ontology have, as the check reads the sheet.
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

        /**
         * What gives a new row of the sheet its identifier, as Generate IRIs... would (S5); null
         * when the editor has nothing to mint with.
         */
        default IriGenerator identifiers(String sheet) {
            return null;
        }

        /**
         * Undo took back one of the assistant's changes, {@code what} as Undo names it (1.160.0,
         * M36): the column is told.
         */
        default void takenBack(String what) {
        }
    }

    private final Editor editor;

    /** What the last change made did; empty before the first. */
    private String lastChange = "";

    SheetBookEditing(Editor editor) {
        this.editor = editor;
    }

    /**
     * The changes made here, the assistant's, by the book's undo entry for each, with what Undo
     * calls them (1.160.0, M36). Held weakly: an entry the book's history let go goes too.
     */
    private final Map<Object, String> made = new java.util.WeakHashMap<Object, String>();

    /**
     * The Sheets tab's Undo: the book's last change taken back, and where it was one of the
     * assistant's, the editor told (1.160.0, M36) - the column's notice said it was made.
     *
     * @return the sheet it was in, or empty when there was nothing to undo
     */
    String undo() {
        SheetBook book = editor.book();
        Object next = book.nextUndoToken();
        String where = book.undo();
        String what = next == null || where.isEmpty() ? null : made.remove(next);
        if (what != null) {
            editor.takenBack(what);
        }
        return where;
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
    public Map<String, Integer> findingsBySheet() {
        Map<String, Integer> found = new java.util.LinkedHashMap<String, Integer>();
        SheetBook book = editor.book();
        for (String sheet : sheets()) {
            int count = book.audit(sheet).size();
            if (count > 0) {
                found.put(sheet, count);
            }
        }
        return found;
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
    public Object rowToken(String sheet, int row) {
        return editor.book().rowIdentity(sheet, row);
    }

    @Override
    public int rowNow(String sheet, Object token) {
        return editor.book().rowNumberOf(sheet, token);
    }

    @Override
    public String set(String sheet, int row, String heading, String was, String value) {
        return applyAll(Collections.singletonList(SheetChange.set(sheet, row, heading, was,
                value)));
    }

    @Override
    public String addRow(String sheet, Map<String, String> cells) {
        return applyAll(Collections.singletonList(SheetChange.addRow(sheet, cells)));
    }

    @Override
    public String check(SheetChange change) {
        String refused = change.addsARow() ? rowRefusal(change) : cellRefusal(change);
        return refused != null ? refused : nameRefusal(change);
    }

    @Override
    public String applyAll(final List<SheetChange> changes) {
        if (changes == null || changes.isEmpty()) {
            return "There is no change to make.";
        }
        for (SheetChange change : changes) {
            String refused = check(change);
            if (refused != null) {
                return refused + (changes.size() == 1 && change.addsARow()
                        ? " Nothing was added." : " Nothing was changed.");
            }
        }
        final SheetBook book = editor.book();
        final List<String> said = new ArrayList<String>();
        final String named = what(changes);
        int changed = book.asOneChange(named, () -> {
            int count = 0;
            for (SheetChange change : changes) {
                String done = make(book, change);
                if (done != null) {
                    said.add(done);
                    count++;
                }
            }
            return count;
        });
        if (changed == 0) {
            return "Nothing could be changed in " + changes.get(0).getSheet() + ".";
        }
        Object entry = book.nextUndoToken();
        if (entry != null) {
            made.put(entry, named);
        }
        Set<String> touched = new LinkedHashSet<String>();
        for (SheetChange change : changes) {
            touched.add(change.getSheet());
        }
        for (String sheet : touched) {
            editor.changed(sheet);
        }
        lastChange = String.join(" ", said);
        return null;
    }

    @Override
    public String lastChange() {
        return lastChange;
    }

    /** What Undo calls the change. */
    private String what(List<SheetChange> changes) {
        if (changes.size() > 1) {
            return "the assistant's " + changes.size() + " changes";
        }
        SheetChange change = changes.get(0);
        return change.addsARow() ? "the assistant's new row in " + change.getSheet()
                : "the assistant's change to row " + rowOf(change) + " of " + change.getSheet();
    }

    /**
     * The row a set changes now (E1, 1.159.0): where the row the assistant read is, when its chip
     * identified it; else the row it names. 0 when the row read is no longer there.
     */
    private int rowOf(SheetChange change) {
        return change.getRowRead() == null ? change.getRow()
                : editor.book().rowNumberOf(change.getSheet(), change.getRowRead());
    }

    /** " (row 4 when the assistant read it)" for a row moved since; else nothing. */
    private static String moved(SheetChange change, int row) {
        return row == change.getRow() ? ""
                : " (row " + change.getRow() + " when the assistant read it)";
    }

    /** One checked change, inside the editor's one change: what it did, or null. */
    private String make(SheetBook book, SheetChange change) {
        String sheet = change.getSheet();
        if (!change.addsARow()) {
            int column = columnOf(sheet, change.getHeading());
            int row = rowOf(change);
            return book.setCell(sheet, row, column, change.getValue())
                    ? "Changed " + change.getHeading() + " in row " + row + " of " + sheet
                            + moved(change, row) + " to \"" + change.getValue() + "\"." : null;
        }
        int row = book.addRow(sheet);
        if (row == 0) {
            return null;
        }
        for (Map.Entry<String, String> cell : cellsOf(sheet, change.getCells()).entrySet()) {
            book.setCell(sheet, row, columnOf(sheet, cell.getKey()),
                    cell.getValue() == null ? "" : cell.getValue());
        }
        return "Added row " + row + " to " + sheet + identified(book, sheet, row) + ".";
    }

    /**
     * Gives an added row its identifier, as Generate IRIs... would: ", its identifier
     * ex:pizza_003"; or says why it has none. Inside the same change, so one Undo takes both.
     */
    private String identified(SheetBook book, String sheet, int row) {
        int column = identifierColumn(sheet);
        if (column < 1) {
            return "";
        }
        IriGenerator minting = editor.identifiers(sheet);
        if (minting == null || !minting.canMint()) {
            return ", without an identifier: Generate IRIs... gives it one";
        }
        String minted;
        try {
            minted = minting.mintFor(Collections.singletonList(minting.labelIn(sheet, row)))
                    .get(0);
        } catch (IllegalStateException cannot) {
            return ", without an identifier: " + cannot.getMessage();
        }
        book.setCell(sheet, row, column, minted);
        return ", its identifier " + minted;
    }

    /** Why a cell cannot be set as the change says, or null. */
    private String cellRefusal(SheetChange change) {
        SheetBook book = editor.book();
        String sheet = change.getSheet();
        int row = change.getRow();
        String heading = change.getHeading();
        if (sheet == null || book.get(sheet) == null) {
            return noSheet(sheet);
        }
        if (change.getRowRead() != null) {
            // E1 (I1): the row the assistant read, wherever a row put in or taken out above it
            // has moved it; never the row that took its number.
            int now = rowOf(change);
            if (now == 0) {
                return "Row " + row + " of " + sheet + ", as the assistant read it, is no longer "
                        + "in the sheet: it was deleted, or the sheet was read again from its "
                        + "file.";
            }
            row = now;
        }
        if (row < SheetBook.FIRST_DATA_ROW) {
            return "Row " + row + " of " + sheet + " is one of its two heading rows, and the "
                    + "assistant changes data rows only.";
        }
        int last = book.get(sheet).getLastRow();
        if (row > last) {
            return sheet + " has no row " + row + ": its last row is " + last + ".";
        }
        int column = columnOf(sheet, heading);
        if (column < 1) {
            return sheet + " has no column headed \"" + heading + "\".";
        }
        if (shared(sheet, heading)) {
            return sharedRefusal(sheet, heading);
        }
        if (column == identifierColumn(sheet)) {
            return identifierRefusal(heading);
        }
        String now = book.cell(sheet, row, column);
        String expected = change.getWas();
        // E1 (I2): the assistant read the cell as its chip showed it - on one line, trimmed, a
        // quoted value as a card writes it - and a cell cut there it never read whole.
        if (!SheetRowsChip.shownWhole(now)) {
            return heading + " in row " + row + " of " + sheet + " is longer than the "
                    + SheetRowsChip.CELL + " characters of a cell the assistant is shown, so it "
                    + "never read it whole: change it in the sheet editor.";
        }
        if (!now.equals(expected) && !SheetRowsChip.shownAs(now, expected)) {
            return heading + " in row " + row + " of " + sheet + " now holds \"" + now
                    + "\", not \"" + expected + "\": it changed after the assistant read it.";
        }
        if (now.equals(change.getValue())) {
            return heading + " in row " + row + " of " + sheet + " already holds \"" + now
                    + "\".";
        }
        return labelInUse(sheet, column, change.getValue(), row, identifierOf(sheet, row));
    }

    /** Why a row cannot be added as the change says, or null. */
    private String rowRefusal(SheetChange change) {
        String sheet = change.getSheet();
        if (sheet == null || editor.book().get(sheet) == null) {
            return noSheet(sheet);
        }
        if (change.getCells().isEmpty()) {
            return "A new row needs at least one cell.";
        }
        List<String> unknown = new ArrayList<String>();
        for (Map.Entry<String, String> cell : cellsOf(sheet, change.getCells()).entrySet()) {
            int column = columnOf(sheet, cell.getKey());
            if (column < 1) {
                unknown.add("\"" + cell.getKey() + "\"");
            } else if (shared(sheet, cell.getKey())) {
                return sharedRefusal(sheet, cell.getKey());
            } else if (column == identifierColumn(sheet) && cell.getValue() != null
                    && !cell.getValue().trim().isEmpty()) {
                return identifierRefusal(cell.getKey());
            }
        }
        if (!unknown.isEmpty()) {
            return sheet + " has no column headed " + String.join(" or ", unknown) + ".";
        }
        return labelInUse(sheet, change);
    }

    /**
     * A label the new row would give that already names something, in a sheet or the ontology
     * (1.160.0, F5: Claude proposed a pizza row 5 already was). An added row is given a new
     * identifier, so the label would name two things. Null when every label is the row's own.
     */
    private String labelInUse(String sheet, SheetChange change) {
        for (Map.Entry<String, String> cell : cellsOf(sheet, change.getCells()).entrySet()) {
            String refused = labelInUse(sheet, columnOf(sheet, cell.getKey()), cell.getValue(),
                    0, null);
            if (refused != null) {
                return refused;
            }
        }
        return null;
    }

    /**
     * A label a cell would hold that names something other than its row's own thing, in a sheet
     * or the ontology (1.160.0, F5, and its sibling: a label set on a row that has one). Null
     * when the column holds no label, or the label is the row's own.
     *
     * @param row the row, or 0 for a new row
     * @param own the row's identifier; null for a new row, which is given a new one, so that
     *     every thing the label names is another
     */
    private String labelInUse(String sheet, int column, String value, int row, IRI own) {
        String label = value == null ? "" : value.trim();
        if (label.isEmpty() || !labelColumn(sheet, column)) {
            return null;
        }
        List<LabelIndex.Entry> named = editor.book().index().namingOtherThan(label, own);
        if (named.isEmpty()) {
            return null;
        }
        String where = named.get(0).where()
                + (named.size() > 1 ? " and " + (named.size() - 1) + " more" : "");
        return row == 0
                ? "\"" + label + "\" is already a label in " + where + ": a second row with it"
                        + " would make the name mean two things. Change that row instead, or"
                        + " give the new row another label."
                : "\"" + label + "\" is already a label in " + where + ": row " + row + " with"
                        + " it too would make the name mean two things. If the two are one"
                        + " thing, merge them in the sheet editor; else give row " + row
                        + " another label.";
    }

    /** Whether the column holds a label, as the sheet check reads one. */
    private boolean labelColumn(String sheet, int column) {
        for (TemplateColumns.Column each : editor.book().get(sheet).getColumns().labelColumns()) {
            if (each.getNumber() == column) {
                return true;
            }
        }
        return false;
    }

    /** The row's identifier, as the label index reads it; null for none. */
    private IRI identifierOf(String sheet, int row) {
        int column = identifierColumn(sheet);
        String identifier = column < 1 ? "" : editor.book().cell(sheet, row, column).trim();
        if (identifier.isEmpty()) {
            return null;
        }
        try {
            return IRI.create(identifier);
        } catch (RuntimeException notAnIri) {
            return null;
        }
    }

    /**
     * A new row's cells by the sheet's headings (1.160.0, M22): a heading the sheet does not have,
     * whose value starts with the rest of one it has - "rdfs" holding "label:hawaii", where the
     * sheet has a column headed rdfs:label - is that one, as a card written without the space
     * after the heading's colon splits it.
     */
    private Map<String, String> cellsOf(String sheet, Map<String, String> cells) {
        Map<String, String> found = new java.util.LinkedHashMap<String, String>();
        for (Map.Entry<String, String> cell : cells.entrySet()) {
            String heading = cell.getKey();
            String value = cell.getValue();
            if (columnOf(sheet, heading) < 1 && value != null) {
                for (int colon = value.indexOf(':'); colon >= 0;
                        colon = value.indexOf(':', colon + 1)) {
                    String longer = heading + ":" + value.substring(0, colon);
                    if (columnOf(sheet, longer) > 0) {
                        heading = longer;
                        value = value.substring(colon + 1).trim();
                        break;
                    }
                }
            }
            found.put(heading, value);
        }
        return found;
    }

    /** Whether two or more columns of the sheet have this heading (E1, M6). */
    private boolean shared(String sheet, String heading) {
        int count = 0;
        for (String each : headings(sheet)) {
            if (each.trim().equals(heading.trim()) && ++count > 1) {
                return true;
            }
        }
        return false;
    }

    private static String sharedRefusal(String sheet, String heading) {
        return "Two columns of " + sheet + " are headed \"" + heading.trim() + "\", and a card "
                + "cannot say which it means: change it in the sheet editor.";
    }

    private static String identifierRefusal(String heading) {
        return heading + " holds the row's identifier, and an identifier never comes from the "
                + "assistant: OntoBoard gives an added row its own, and Generate IRIs... fills "
                + "the rest.";
    }

    /**
     * A name the change writes that names nothing, or more than one thing (S7): the sheet checked
     * as it would be after the change, on a copy, in the cells the change writes alone; null for
     * none. A card never writes a cell the editor would mark so.
     */
    private String nameRefusal(SheetChange change) {
        SheetBook book = editor.book();
        String sheet = change.getSheet();
        List<List<String>> copy = new ArrayList<List<String>>();
        for (List<String> cells : book.get(sheet).getRows()) {
            copy.add(new ArrayList<String>(cells));
        }
        int row;
        Set<Integer> columns = new HashSet<Integer>();
        if (change.addsARow()) {
            copy.add(new ArrayList<String>());
            row = copy.size();
            for (Map.Entry<String, String> cell : cellsOf(sheet, change.getCells()).entrySet()) {
                int column = columnOf(sheet, cell.getKey());
                put(copy.get(row - 1), column, cell.getValue());
                columns.add(column);
            }
        } else {
            row = rowOf(change);
            int column = columnOf(sheet, change.getHeading());
            put(copy.get(row - 1), column, change.getValue());
            columns.add(column);
        }
        for (SheetAudit.Finding finding : SheetAudit.of(sheet, copy, book.index())) {
            boolean named = finding.getKind() == SheetAudit.Kind.UNRESOLVED_REFERENCE
                    || finding.getKind() == SheetAudit.Kind.AMBIGUOUS_NAME;
            if (named && finding.getRow() == row && columns.contains(finding.getColumn())) {
                String cell = finding.getCell() == null ? "" : finding.getCell().trim();
                String said = finding.getMessage().contains(cell) ? finding.getMessage()
                        : "\"" + cell + "\": " + finding.getMessage();
                return finding.getHeading() + " in " + (change.addsARow() ? "the new row"
                        : "row " + row) + " of " + sheet + ": " + said;
            }
        }
        return null;
    }

    private static void put(List<String> cells, int column, String value) {
        while (cells.size() < column) {
            cells.add("");
        }
        cells.set(column - 1, value == null ? "" : value);
    }

    /** The sheet's ID column, as its template says; 0 for none. */
    private int identifierColumn(String sheet) {
        SheetBook.Sheet open = editor.book().get(sheet);
        TemplateColumns.Column id = open == null ? null
                : open.getColumns().firstOf(TemplateColumns.Kind.ID);
        return id == null ? 0 : id.getNumber();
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

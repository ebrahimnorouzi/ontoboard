package de.fizkarlsruhe.ise.ontoboard.assistant.session;

import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.Proposal;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.ProposedSheetChange;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A change the assistant proposes to a sheet: one cell set, or one row added (C5, 1.159.0). It is
 * applied when the person accepts it, through the open sheet editor and nothing else; with none
 * open it says so, and the card offers to open the Sheets tab (S5).
 */
public final class SheetChange {

    private final String sheet;
    private final int row;
    private final String heading;
    private final String was;
    private final String value;
    private final Map<String, String> cells;
    /** What identified the row when the assistant read it (E1, 1.159.0); null when nothing did. */
    private final Object rowRead;

    private SheetChange(String sheet, int row, String heading, String was, String value,
            Map<String, String> cells, Object rowRead) {
        this.rowRead = rowRead;
        this.sheet = sheet;
        this.row = row;
        this.heading = heading;
        this.was = was;
        this.value = value;
        this.cells = cells;
    }

    /** The cell under {@code heading} in {@code row}, which held {@code was}, to hold a value. */
    public static SheetChange set(String sheet, int row, String heading, String was,
            String value) {
        return new SheetChange(sheet, row, heading, was == null ? "" : was,
                value == null ? "" : value, null, null);
    }

    /** A new row at the end of a sheet, with these cells by heading. */
    public static SheetChange addRow(String sheet, Map<String, String> cells) {
        return new SheetChange(sheet, 0, null, null, null, Collections.unmodifiableMap(
                new LinkedHashMap<String, String>(cells == null
                        ? Collections.<String, String>emptyMap() : cells)), null);
    }

    /**
     * A sheet card's change (S5): an add-row's cells, or a set-cell's cell - a value one line, as
     * a cell holds it.
     */
    public static SheetChange of(Proposal card) {
        ProposedSheetChange change = card.getSheetChange();
        if (card.getAction() == Proposal.Action.ADD_ROW) {
            Map<String, String> cells = new LinkedHashMap<String, String>();
            for (Map.Entry<String, String> cell : change.getCells().entrySet()) {
                cells.put(cell.getKey(), ProposedSheetChange.oneLine(cell.getValue()));
            }
            return addRow(change.getSheet(), cells);
        }
        return set(change.getSheet(), change.getRow(), change.getHeading(), change.getWas(),
                card.getValueText());
    }

    /** How a chip's rows read are keyed: by sheet and row as the chip numbered it (E1). */
    public static String rowKey(String sheet, int row) {
        return sheet + "\n" + row;
    }

    /**
     * A sheet card's change, its row as the chip the assistant read identified it (E1, 1.159.0):
     * a row put in or taken out above it since moves it, and the card follows it.
     *
     * @param rowsRead the turn's rows read, by {@link #rowKey}; a row not among them is taken
     *     by its number, as before
     */
    public static SheetChange of(Proposal card, Map<String, Object> rowsRead) {
        SheetChange change = of(card);
        if (change.addsARow() || rowsRead == null) {
            return change;
        }
        return change.readAs(rowsRead.get(rowKey(change.getSheet(), change.getRow())));
    }

    /** The same change, made to the row the assistant read wherever it is now (E1). */
    public SheetChange readAs(Object rowRead) {
        return new SheetChange(sheet, row, heading, was, value, cells, rowRead);
    }

    /** What identified the row when the assistant read it; null when nothing did. */
    public Object getRowRead() {
        return rowRead;
    }

    public boolean addsARow() {
        return cells != null;
    }

    public String getSheet() {
        return sheet;
    }

    /** The row a set changes, as the assistant read it; 0 for a new row. */
    public int getRow() {
        return row;
    }

    public String getHeading() {
        return heading;
    }

    public String getWas() {
        return was;
    }

    public String getValue() {
        return value;
    }

    /** A new row's cells by heading; empty for a set. */
    public Map<String, String> getCells() {
        return cells == null ? Collections.<String, String>emptyMap() : cells;
    }

    /**
     * Applies it through the open editor.
     *
     * @param editor the window's sheet editor, or null when none is open
     * @return null when it was applied; otherwise why not, for the person to read
     */
    public String apply(SheetEditing editor) {
        if (editor == null) {
            return SheetEditing.NONE_OPEN;
        }
        if (addsARow()) {
            return editor.addRow(sheet, cells);
        }
        return rowRead == null ? editor.set(sheet, row, heading, was, value)
                : editor.applyAll(Collections.singletonList(this));
    }
}

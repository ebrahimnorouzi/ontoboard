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

    private SheetChange(String sheet, int row, String heading, String was, String value,
            Map<String, String> cells) {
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
                value == null ? "" : value, null);
    }

    /** A new row at the end of a sheet, with these cells by heading. */
    public static SheetChange addRow(String sheet, Map<String, String> cells) {
        return new SheetChange(sheet, 0, null, null, null, Collections.unmodifiableMap(
                new LinkedHashMap<String, String>(cells == null
                        ? Collections.<String, String>emptyMap() : cells)));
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

    public boolean addsARow() {
        return cells != null;
    }

    public String getSheet() {
        return sheet;
    }

    /** The row a set changes; 0 for a new row. */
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
        return addsARow() ? editor.addRow(sheet, cells)
                : editor.set(sheet, row, heading, was, value);
    }
}

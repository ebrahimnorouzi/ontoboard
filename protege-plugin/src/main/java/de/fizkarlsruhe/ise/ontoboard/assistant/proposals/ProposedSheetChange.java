package de.fizkarlsruhe.ise.ontoboard.assistant.proposals;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A sheet card's change as the answer wrote it (1.159.0, C5): the sheet, and either the row, the
 * heading and what the cell held - for {@code set-cell}, whose value is the card's - or a new
 * row's cells by heading, for {@code add-row}. Nothing here is checked: {@link ProposalValidator}
 * asks the open sheet editor.
 */
public final class ProposedSheetChange {

    static final ProposedSheetChange NONE = new ProposedSheetChange(null, null, null, null, null);

    private static final Pattern NUMBER = Pattern.compile("^(\\d{1,9})(?!\\d)");

    private final String sheet;
    private final String rowText;
    private final String heading;
    private final String was;
    private final Map<String, String> cells;

    ProposedSheetChange(String sheet, String rowText, String heading, String was,
            Map<String, String> cells) {
        this.sheet = sheet;
        this.rowText = rowText;
        this.heading = heading;
        this.was = was;
        this.cells = Collections.unmodifiableMap(new LinkedHashMap<String, String>(
                cells == null ? Collections.<String, String>emptyMap() : cells));
    }

    /** The sheet as the answer named it; null for none. */
    public String getSheet() {
        return sheet;
    }

    /** The row a set-cell changes, as a spreadsheet numbers it; 0 for none, or for no number. */
    public int getRow() {
        Matcher number = NUMBER.matcher(rowText == null ? "" : rowText.trim());
        return number.find() ? Integer.parseInt(number.group(1)) : 0;
    }

    /** The column's heading as the answer wrote it; null for none. */
    public String getHeading() {
        return heading;
    }

    /** What the cell held when the assistant read it; empty for an empty cell. */
    public String getWas() {
        return was == null ? "" : was;
    }

    /** A new row's cells, by heading as written, in the answer's order; empty for a set-cell. */
    public Map<String, String> getCells() {
        return cells;
    }

    /**
     * "row 4 of pizzas, Toppings", or "the new row "hawaii" of pizzas" - by its label (1.160.0,
     * M16), and "a new row of pizzas" only without one: where the card changes a sheet.
     */
    public String where(Proposal.Action action) {
        String name = sheet == null || sheet.isEmpty() ? "a sheet" : sheet;
        if (action == Proposal.Action.ADD_ROW) {
            String label = label();
            return label.isEmpty() ? "a new row of " + name
                    : "the new row \"" + label + "\" of " + name;
        }
        String row = rowText == null || rowText.trim().isEmpty() ? "?" : rowText.trim();
        return "row " + row + " of " + name
                + (heading == null || heading.isEmpty() ? "" : ", " + heading);
    }

    /**
     * A new row's label: the cell headed "label", any case, else the first whose heading holds
     * "label"; empty for none. The row's identifier is minted when it is made, so it is not known
     * here.
     */
    private String label() {
        String holding = null;
        for (Map.Entry<String, String> cell : cells.entrySet()) {
            String heading = cell.getKey() == null ? ""
                    : cell.getKey().trim().toLowerCase(Locale.ROOT);
            if (heading.equals("label")) {
                return oneLine(cell.getValue());
            }
            if (holding == null && heading.contains("label")) {
                holding = oneLine(cell.getValue());
            }
        }
        return holding == null ? "" : holding;
    }

    /** A new row's cells on one line: "Label: hawaii | Kind: ex:Pizza". */
    public String cellsText() {
        return String.join(" | ", cellLines());
    }

    /** A new row's cells, "heading: value" each, a value's lines joined by a space. */
    public List<String> cellLines() {
        List<String> lines = new ArrayList<String>();
        for (Map.Entry<String, String> cell : cells.entrySet()) {
            lines.add(cell.getKey() + ": " + oneLine(cell.getValue()));
        }
        return lines;
    }

    /** A value as a cell holds it: one line, a model's wrapping joined by a space. */
    public static String oneLine(String value) {
        return value == null ? "" : value.replaceAll("\\s*\\n\\s*", " ").trim();
    }
}

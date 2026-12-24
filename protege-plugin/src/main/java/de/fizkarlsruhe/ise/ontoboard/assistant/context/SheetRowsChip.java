package de.fizkarlsruhe.ise.ontoboard.assistant.context;

import de.fizkarlsruhe.ise.ontoboard.assistant.history.KeyRedactor;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.ProposalBlock;
import de.fizkarlsruhe.ise.ontoboard.assistant.session.SheetChange;
import de.fizkarlsruhe.ise.ontoboard.assistant.session.SheetEditing;
import de.fizkarlsruhe.ise.ontoboard.robot.TemplateColumns;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * "Rows of a sheet" (C5, 1.159.0): what the assistant is given about rows of the open sheet
 * editor - the sheet's columns, each with its template string and what it means, then the rows
 * asked about, each followed by the check's findings in it.
 *
 * <p>At most {@link #CAP} characters, as a result's chip, saying what it left out: the first rows
 * asked are sent whole, with their findings, and the rest are counted. A finding's own row, asked
 * alone, fits whole even in a folder the size of MatWerk's (26 sheets, 6,000 rows, 8,000
 * findings; measured in SheetRowsChipTest on a generated folder of that shape). Only the rows
 * asked are read: never the whole sheet, never the folder.
 *
 * <p>Every key OntoBoard knows is taken out of the cells and the findings before they are text,
 * as from a result's chip.
 */
public final class SheetRowsChip {

    /** The most the chip holds, as a result's chip does: about 1,500 tokens. */
    public static final int CAP = 6000;

    /** The most of one cell, of one column's line, of one finding. */
    public static final int CELL = 500;

    /** Room kept for the line that says what was left out. */
    private static final int NOTE = 80;

    /**
     * The most the columns' lines take (1.160.0, M23): beyond it only the headings of the rest are
     * named, so the rows asked about always have room. Forty long template strings took it all,
     * and the row was sent as "...".
     */
    static final int COLUMNS = CAP / 2;

    /**
     * The most the labels' chip holds (1.160.0, F5): about 500 tokens - every label of a sheet the
     * size of the pizza menu, and the first few hundred of one of MatWerk's.
     */
    public static final int LABELS = 2000;

    private SheetRowsChip() {
    }

    /**
     * "Labels in a sheet" (1.160.0, F5): the labels the sheet's rows have, in order, for a Fill
     * ask, so that no row is proposed under a label the sheet has already - Claude, shown one row,
     * proposed one that row 5 was. Only the label columns are read, as many labels as fit in
     * {@link #LABELS}, and how many more there are is said; keys are taken out.
     */
    public static ContextItem labels(SheetEditing sheets, String sheet, Collection<String> keys) {
        return ContextItem.result("Labels in " + sheet, labelsText(sheets, sheet, keys));
    }

    static String labelsText(SheetEditing sheets, String sheet, Collection<String> keys) {
        String name = oneLine(sheet);
        List<TemplateColumns.Column> columns = TemplateColumns.of(sheets.headings(sheet),
                sheets.row(sheet, 2)).labelColumns();
        if (columns.isEmpty()) {
            return "Sheet \"" + name + "\" has no label column.\n";
        }
        StringBuilder text = new StringBuilder("The labels the rows of sheet \"" + name
                + "\" have already, in order: propose no row under one of them.\n");
        int start = text.length();
        int left = 0;
        for (int row = 3; ; row++) {
            List<String> cells = sheets.row(sheet, row);
            if (cells.isEmpty()) {
                break;
            }
            for (TemplateColumns.Column column : columns) {
                int at = column.getNumber() - 1;
                String label = at < cells.size() ? oneLine(cells.get(at)) : "";
                if (label.isEmpty()) {
                    continue;
                }
                String piece = (text.length() == start ? "" : "; ")
                        + cut(redacted(label, keys), CELL);
                if (left == 0 && text.length() + piece.length() + NOTE <= LABELS) {
                    text.append(piece);
                } else {
                    left++;
                }
            }
        }
        if (text.length() == start && left == 0) {
            return "Sheet \"" + name + "\" has no labels yet.\n";
        }
        text.append(left == 0 ? "." : "; and " + count(left, "more label") + ", not sent.");
        return text.append('\n').toString();
    }

    /**
     * The chip for these rows of a sheet, with these keys taken out. It carries what identifies
     * each row it reads (E1, 1.159.0), so that a card changes that row wherever it is by then.
     */
    public static ContextItem of(SheetEditing sheets, String sheet, List<Integer> rows,
            Collection<String> keys) {
        Map<String, Object> read = new LinkedHashMap<String, Object>();
        if (rows != null) {
            for (Integer row : rows) {
                Object token = row == null ? null : sheets.rowToken(sheet, row);
                if (token != null) {
                    read.put(SheetChange.rowKey(sheet, row), token);
                }
            }
        }
        return ContextItem.result("Rows of " + sheet, text(sheets, sheet, rows, keys), read);
    }

    /**
     * Whether a cell is what the chip showed as {@code was} (E1, I2): on one line, without the
     * spaces around it, and a value in quotes as a card writes it, without them.
     */
    public static boolean shownAs(String cell, String was) {
        String shown = oneLine(cell);
        String read = was == null ? "" : was.trim();
        return shown.equals(read)
                || ProposalBlock.unquote(shown).equals(ProposalBlock.unquote(read));
    }

    /** Whether the chip shows a cell whole: a longer one is cut at {@link #CELL} (E1, I2). */
    public static boolean shownWhole(String cell) {
        return oneLine(cell).length() <= CELL;
    }

    static String text(SheetEditing sheets, String sheet, List<Integer> rows,
            Collection<String> keys) {
        List<String> headings = sheets.headings(sheet);
        TemplateColumns columns = TemplateColumns.of(headings, sheets.row(sheet, 2));
        StringBuilder text = new StringBuilder();
        text.append("Sheet \"").append(oneLine(sheet)).append("\" of the open folder. Rows are "
                + "numbered as in a spreadsheet: row 1 holds the headings, row 2 the template, "
                + "the data starts at row 3.\n");
        // The card format travels with the sheet, not with every request (1.159.0, C5).
        text.append("To change it, answer with ontoboard-proposal blocks: \"action: set-cell\" "
                + "with sheet:, row:, heading:, was: (the cell as shown here) and value:; or "
                + "\"action: add-row\" with sheet: and one \"cell <heading>: <value>\" line per "
                + "cell. Never write an identifier: OntoBoard gives an added row its own. A cell "
                + "that names a term uses a name the sheets or the ontology have.\n");
        text.append("Columns, each with its template string and what it means:\n");
        int columnsEnd = text.length() + COLUMNS;
        List<TemplateColumns.Column> all = columns.getColumns();
        int listed = 0;
        for (; listed < all.size(); listed++) {
            String line = "- " + cut(redacted(described(all.get(listed)), keys), CELL) + "\n";
            if (text.length() + line.length() > columnsEnd) {
                break;
            }
            text.append(line);
        }
        if (listed < all.size()) {
            List<String> rest = new ArrayList<String>();
            for (TemplateColumns.Column column : all.subList(listed, all.size())) {
                rest.add(oneLine(column.getHeading()));
            }
            text.append(cut(redacted("and " + count(rest.size(), "more column") + ", their "
                    + "template strings not sent: " + String.join(", ", rest) + ".", keys),
                    2 * CELL)).append('\n');
        }
        if (rows == null || rows.isEmpty()) {
            text.append("No rows are selected.\n");
            return text.toString();
        }
        Map<Integer, List<SheetEditing.Finding>> byRow =
                new LinkedHashMap<Integer, List<SheetEditing.Finding>>();
        for (SheetEditing.Finding finding : sheets.findings(sheet, rows)) {
            List<SheetEditing.Finding> here = byRow.get(finding.getRow());
            if (here == null) {
                here = new ArrayList<SheetEditing.Finding>();
                byRow.put(finding.getRow(), here);
            }
            here.add(finding);
        }
        text.append(rows.size() == 1 ? "The row asked about, with the check's findings in it:\n"
                : "The " + rows.size() + " rows asked about, each with the check's findings in "
                        + "it:\n");
        int sent = 0;
        for (int at = 0; at < rows.size(); at++) {
            int row = rows.get(at);
            String line = rowLine(headings, sheets.row(sheet, row), row, keys);
            List<String> found = findingLines(byRow.get(row), keys);
            int reserve = at == rows.size() - 1 ? 0 : NOTE;
            if (text.length() + line.length() + 1 + size(found) + reserve <= CAP) {
                text.append(line).append('\n');
                for (String finding : found) {
                    text.append(finding).append('\n');
                }
                sent++;
                continue;
            }
            if (sent == 0) {
                // The first row asked does not fit with its findings: as much of it as fits.
                text.append(cut(line, Math.max(1, CAP - text.length() - 2 * NOTE))).append('\n');
                int shown = 0;
                for (String finding : found) {
                    if (text.length() + finding.length() + 1 + 2 * NOTE > CAP) {
                        break;
                    }
                    text.append(finding).append('\n');
                    shown++;
                }
                if (shown < found.size()) {
                    text.append("and ").append(count(found.size() - shown, "more finding"))
                            .append(" in row ").append(row).append(", not sent.\n");
                }
                sent = 1;
            }
            break;
        }
        if (sent < rows.size()) {
            text.append("and ").append(count(rows.size() - sent, "more row"))
                    .append(", not sent.\n");
        }
        return text.toString();
    }

    /** "Kind [TYPE]: names a term: what the row is an instance or subclass of". */
    static String described(TemplateColumns.Column column) {
        String heading = column.getHeading().isEmpty() ? "column " + column.getNumber()
                : column.getHeading();
        StringBuilder line = new StringBuilder();
        line.append(oneLine(heading)).append(" [").append(oneLine(column.getSpec()))
                .append("]: ");
        String property = column.getProperty();
        switch (column.getKind()) {
            case ID:
                line.append("the row's identifier");
                break;
            case LABEL:
                line.append("the row's label (rdfs:label)");
                break;
            case TYPE:
                line.append("names a term: what the row is an instance or subclass of");
                break;
            case ANNOTATION:
                line.append("text, the annotation ").append(property);
                break;
            case ANNOTATION_LANGUAGE:
                line.append("text in the language ").append(column.getLanguage())
                        .append(", the annotation ").append(property);
                break;
            case ANNOTATION_TYPED:
                line.append("a value of type ").append(column.getDatatype())
                        .append(", the annotation ").append(property);
                break;
            case ANNOTATION_IRI:
                line.append("an IRI, the annotation ").append(property);
                break;
            case CLASS_EXPRESSION:
                line.append("names a term, put into the class expression ")
                        .append(column.getSpec());
                break;
            case INDIVIDUAL:
                line.append("names a term, or holds a value, for ").append(property);
                break;
            case UNUSED:
                line.append("not used: the build ignores this column");
                break;
            default:
                line.append("read by ROBOT as its template string says");
                break;
        }
        if (!column.getSplit().isEmpty()) {
            line.append("; several values, separated by \"").append(column.getSplit())
                    .append('"');
        }
        if (column.getAnnotationDepth() > 0) {
            line.append("; annotates the axiom the column before it makes");
        }
        return line.toString();
    }

    /** "Row 4: ID: ex:odd | Label: odd pizza | ..." - the empty cells left out. */
    private static String rowLine(List<String> headings, List<String> cells, int row,
            Collection<String> keys) {
        StringBuilder line = new StringBuilder("Row ").append(row).append(':');
        if (cells.isEmpty()) {
            return line.append(" not in the sheet").toString();
        }
        boolean first = true;
        for (int column = 0; column < cells.size(); column++) {
            String cell = cells.get(column);
            if (cell == null || cell.trim().isEmpty()) {
                continue;
            }
            String heading = column < headings.size() && !headings.get(column).trim().isEmpty()
                    ? headings.get(column).trim() : "column " + (column + 1);
            line.append(first ? " " : " | ").append(oneLine(heading)).append(": ")
                    .append(cut(oneLine(redacted(cell, keys)), CELL));
            first = false;
        }
        if (first) {
            line.append(" every cell empty");
        }
        return line.toString();
    }

    private static List<String> findingLines(List<SheetEditing.Finding> found,
            Collection<String> keys) {
        List<String> lines = new ArrayList<String>();
        if (found == null) {
            return lines;
        }
        for (SheetEditing.Finding finding : found) {
            String line = "  finding, " + oneLine(finding.getHeading()) + ": "
                    + oneLine(redacted(finding.getMessage(), keys))
                    + (finding.getSuggestion().isEmpty() ? ""
                            : " Suggested: " + oneLine(redacted(finding.getSuggestion(), keys)));
            lines.add(cut(line, CELL));
        }
        return lines;
    }

    private static String redacted(String text, Collection<String> keys) {
        return KeyRedactor.redact(text == null ? "" : text, keys);
    }

    private static int size(List<String> lines) {
        int size = 0;
        for (String line : lines) {
            size += line.length() + 1;
        }
        return size;
    }

    private static String oneLine(String text) {
        return text == null ? "" : text.replace('\r', ' ').replace('\n', ' ').trim();
    }

    private static String cut(String text, int most) {
        return text.length() <= most ? text : text.substring(0, Math.max(0, most - 3)) + "...";
    }

    private static String count(int n, String what) {
        return n + " " + what + (n == 1 ? "" : "s");
    }
}

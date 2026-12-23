package de.fizkarlsruhe.ise.ontoboard.menu;

import de.fizkarlsruhe.ise.ontoboard.assistant.context.ContextItem;
import de.fizkarlsruhe.ise.ontoboard.assistant.history.KeyRedactor;
import de.fizkarlsruhe.ise.ontoboard.assistant.host.AssistantPreferences;
import de.fizkarlsruhe.ise.ontoboard.assistant.session.SessionKeys;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import org.semanticweb.owlapi.model.IRI;

/**
 * A result handed to the assistant (N12, 1.158.0): what its dialog showed, as the text of one
 * chip - the operation, how it ended and its summary; the table's columns and first rows; the
 * log's last lines - at most {@link #CAP} characters, saying what it left out.
 *
 * <p>Every key OntoBoard knows, and anything shaped like a cloud key, is taken out before the
 * text is a chip (KeyRedactor). What else a log holds - a path, a host - the chip shows before
 * Send, and a cloud host is asked about first, as for every question.
 */
public final class ResultContext {

    /** The most a result's chip holds: about 1,500 tokens. */
    public static final int CAP = 6000;

    /** The most of one line - a row, a log line, a cell with its column - before it is cut. */
    static final int LINE = 500;

    /** The most of the summary. */
    static final int SUMMARY = 1000;

    /** Room kept for the line that says what was left out. */
    private static final int NOTE = 64;

    private static final String LOG = "\nLog:\n";

    private ResultContext() {
    }

    /**
     * The result's chip, its keys taken out: every key OntoBoard knows now, and every one it knew
     * before in this Protégé session.
     */
    public static List<ContextItem> of(OperationResult result) {
        return of(result, knownKeys());
    }

    /**
     * A row's chip - the operation, the summary and that row - and, where the row is about a
     * term, the term's own chip, so the model reads its axioms too. A row the result does not
     * have gives the whole result's chip.
     */
    public static List<ContextItem> ofRow(OperationResult result, int row) {
        return ofRow(result, row, knownKeys());
    }

    /** As {@link #of(OperationResult)}, with these keys taken out. */
    static List<ContextItem> of(OperationResult result, Collection<String> keys) {
        StringBuilder text = head(result, keys);
        String columns = result.hasTable() ? line(result.getColumns(), keys) : null;
        List<String> rows = new ArrayList<String>();
        if (columns != null) {
            for (List<String> row : result.getRows()) {
                rows.add(line(row, keys));
            }
        }
        List<String> log = new ArrayList<String>();
        for (String line : result.getLog()) {
            log.add(cut(oneLine(KeyRedactor.redact(line, keys)), LINE));
        }
        String heading = columns == null ? "" : "\nTable, " + count(rows.size(), "row") + ":\n";
        int room = CAP - text.length();
        int tableFull = columns == null ? 0 : heading.length() + columns.length() + 1 + size(rows);
        int logFull = log.isEmpty() ? 0 : LOG.length() + size(log);
        int forLog = logFull;
        if (tableFull + logFull > room) {
            // Each its share: the log what the table leaves, and half where both are long.
            forLog = Math.min(logFull, Math.max(room / 2, room - tableFull));
        }
        if (columns != null) {
            table(text, heading, columns, rows, room - forLog);
        }
        if (!log.isEmpty()) {
            log(text, log, CAP - text.length());
        }
        List<ContextItem> chips = new ArrayList<ContextItem>();
        chips.add(ContextItem.result(titleOf(result), text.toString()));
        return chips;
    }

    /** As {@link #ofRow(OperationResult, int)}, with these keys taken out. */
    static List<ContextItem> ofRow(OperationResult result, int row, Collection<String> keys) {
        if (row < 0 || row >= result.getRows().size()) {
            return of(result, keys);
        }
        StringBuilder text = head(result, keys);
        text.append("\nRow ").append(row + 1).append(" of ").append(result.getRows().size())
                .append(":\n");
        List<String> cells = result.getRows().get(row);
        List<String> columns = result.getColumns();
        List<String> lines = new ArrayList<String>();
        for (int c = 0; c < cells.size(); c++) {
            String name = c < columns.size() ? columns.get(c) : "column " + (c + 1);
            lines.add(cut(oneLine(KeyRedactor.redact(name, keys)) + ": "
                    + oneLine(KeyRedactor.redact(cells.get(c), keys)), LINE));
        }
        boolean whole = text.length() + size(lines) <= CAP;
        int sent = 0;
        for (String line : lines) {
            if (!whole && text.length() + line.length() + 1 + NOTE > CAP) {
                break;
            }
            text.append(line).append('\n');
            sent++;
        }
        if (sent < lines.size()) {
            text.append("and ").append(count(lines.size() - sent, "more column"))
                    .append(", not sent.\n");
        }
        List<ContextItem> chips = new ArrayList<ContextItem>();
        chips.add(ContextItem.result(titleOf(result) + " - row " + (row + 1), text.toString()));
        String term = row < result.getRowTerms().size() ? result.getRowTerms().get(row) : null;
        if (term != null) {
            chips.add(ContextItem.term(IRI.create(term), false));
        }
        return chips;
    }

    /**
     * A refusal before anything ran (N13, 1.158.0) - a release's, DOSDP-Tools' offer - as a
     * result's chip named after the question that said it ("Result: Cannot release"): what was
     * refused and why, its keys taken out.
     */
    static List<ContextItem> ofRefusal(String title, String refusal, Collection<String> keys) {
        StringBuilder text = new StringBuilder();
        text.append("OntoBoard: ").append(cut(oneLine(title), LINE)).append('\n');
        text.append("Status: refused before anything ran\n");
        String why = KeyRedactor.redact(refusal == null ? "" : refusal, keys).trim();
        text.append(cut(why, Math.max(1, CAP - text.length() - 1))).append('\n');
        List<ContextItem> chips = new ArrayList<ContextItem>();
        chips.add(ContextItem.result("Result: " + oneLine(title), text.toString()));
        return chips;
    }

    /** "Result: Build failed": the chip's title, as the dialog's title and status say it. */
    static String titleOf(OperationResult result) {
        String ended;
        switch (result.getStatus()) {
            case FAILED:
                ended = "failed";
                break;
            case SUCCEEDED_WITH_WARNINGS:
                ended = "finished with warnings";
                break;
            case SUCCEEDED:
            default:
                ended = "finished";
                break;
        }
        return "Result: " + oneLine(result.getOperation()) + " " + ended;
    }

    /** The operation, how it ended, and the summary - as the dialog's top says them. */
    private static StringBuilder head(OperationResult result, Collection<String> keys) {
        StringBuilder text = new StringBuilder();
        text.append("OntoBoard: ").append(cut(oneLine(result.getOperation()), LINE)).append('\n');
        switch (result.getStatus()) {
            case FAILED:
                text.append("Status: did not finish\n");
                break;
            case SUCCEEDED_WITH_WARNINGS:
                text.append("Status: finished, with warnings\n");
                break;
            case SUCCEEDED:
            default:
                text.append("Status: finished\n");
                break;
        }
        text.append("Summary: ").append(cut(KeyRedactor.redact(result.getSummary(), keys).trim(),
                SUMMARY)).append('\n');
        return text;
    }

    /**
     * The table: its columns always, and its rows - every one where they fit, else as many from
     * the first as fit beside the line saying how many were not sent.
     */
    private static void table(StringBuilder text, String heading, String columns,
            List<String> rows, int room) {
        int start = text.length();
        text.append(heading).append(cut(columns, Math.max(1, room - heading.length() - NOTE - 1)))
                .append('\n');
        // Room for "and 3 more rows, not sent." only where rows are left out.
        boolean whole = text.length() - start + size(rows) <= room;
        int sent = 0;
        for (String row : rows) {
            if (!whole && text.length() - start + row.length() + 1 + NOTE > room) {
                break;
            }
            text.append(row).append('\n');
            sent++;
        }
        if (sent < rows.size()) {
            text.append("and ").append(count(rows.size() - sent, "more row"))
                    .append(", not sent.\n");
        }
    }

    /**
     * The log: every line where it fits, else its last lines, as many as fit beside the line
     * saying how many came before.
     */
    private static void log(StringBuilder text, List<String> log, int room) {
        int used = LOG.length();
        int first = log.size();
        boolean whole = used + size(log) <= room;
        while (first > 0) {
            String line = log.get(first - 1);
            if (!whole && used + line.length() + 1 + NOTE > room) {
                break;
            }
            used += line.length() + 1;
            first--;
        }
        if (first > 0 && used + NOTE > room) {
            // Not one line, nor the saying that none was sent: CAP's shares leave this no case.
            return;
        }
        text.append(LOG);
        if (first > 0) {
            text.append("(the first ").append(count(first, "line"))
                    .append(" of the log, not sent)\n");
        }
        for (int i = first; i < log.size(); i++) {
            text.append(log.get(i)).append('\n');
        }
    }

    /** Cells joined as the saved report joins them, on one line, keys taken out. */
    private static String line(List<String> cells, Collection<String> keys) {
        List<String> safe = new ArrayList<String>();
        for (String cell : cells) {
            safe.add(oneLine(KeyRedactor.redact(cell, keys)));
        }
        return cut(String.join(" | ", safe), LINE);
    }

    private static int size(List<String> lines) {
        int size = 0;
        for (String line : lines) {
            size += line.length() + 1;
        }
        return size;
    }

    private static String count(int n, String thing) {
        return n + " " + thing + (n == 1 ? "" : "s");
    }

    private static String oneLine(String text) {
        return text == null ? "" : text.replaceAll("\\s*[\\r\\n]+\\s*", " ").trim();
    }

    /** The text, or its start and "…" where it is longer than {@code most}. */
    private static String cut(String text, int most) {
        if (text.length() <= most) {
            return text;
        }
        int end = Math.max(0, most - 1);
        if (end > 0 && Character.isHighSurrogate(text.charAt(end - 1))) {
            end--;
        }
        return text.substring(0, end) + "…";
    }

    /**
     * Every key OntoBoard knows now or knew before in this session, as the column redacts what it
     * writes; outside Protégé, where there are no preferences, the keys this session has seen.
     */
    public static Collection<String> knownKeys() {
        try {
            AssistantPreferences preferences = AssistantPreferences.load();
            return KeyRedactor.everKnown(preferences.connections(), System.getenv(),
                    preferences::rememberedKey);
        } catch (RuntimeException | LinkageError unavailable) {
            return SessionKeys.seen(Collections.<String>emptyList());
        }
    }
}

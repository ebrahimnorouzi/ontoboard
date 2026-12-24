package de.fizkarlsruhe.ise.ontoboard.assistant.proposals;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the proposals in an answer: fenced blocks of {@code key: value} lines, as the fixed
 * rules ask for them. A line format, because small local models keep to one more reliably than
 * to JSON.
 *
 * <pre>
 * ```ontoboard-proposal
 * action: set
 * subject: Concept
 * property: definition
 * value: A ... that ...
 * reason: ...
 * ```
 * </pre>
 *
 * <p>Keys are case-insensitive; a line that does not start with a known key continues the value
 * before it. Unlike {@code NeedBlock}, a block the answer was cut off inside does not count: a
 * change that may be missing its last line is not offered for applying.
 */
public final class ProposalBlock {

    static final String FENCE = "ontoboard-proposal";

    private static final Pattern BLOCK = Pattern.compile(
            "```" + FENCE + "[ \\t]*\\r?\\n(.*?)```", Pattern.DOTALL);

    private static final Pattern KEY_LINE = Pattern.compile(
            "^\\s*(?:[-*]\\s+)?(action|subject|property|value|language|lang|axiom|with|parent"
                    + "|reason)\\s*:"
                    + "\\s?(.*)$", Pattern.CASE_INSENSITIVE);

    /**
     * A test card's keys besides (1.159.0, C4): read only in a block whose action is add-test, so
     * that a Manchester frame's "Class:" line inside another card's axiom is never cut off. The
     * second class also by the template's own words, "second class" (1.160.0, F7): Claude wrote
     * it so, and it was read as a second line of the property.
     */
    private static final Pattern TEST_KEY_LINE = Pattern.compile(
            "^\\s*(?:[-*]\\s+)?(action|subject|property|value|language|lang|axiom|with|parent"
                    + "|reason|question|template|class|second(?:[ _-]+class)?|most|sparql)\\s*:"
                    + "\\s?(.*)$", Pattern.CASE_INSENSITIVE);

    /** A block's action line, to know which keys it has. */
    private static final Pattern ADD_TEST = Pattern.compile(
            "(?im)^\\s*(?:[-*]\\s+)?action\\s*:\\s*[\"'`]?add[- _]test[\"'`]?\\s*$");

    /** A reuse card's keys besides (1.159.0, C3): read only in a block whose action is reuse. */
    private static final Pattern REUSE_KEY_LINE = Pattern.compile(
            "^\\s*(?:[-*]\\s+)?(action|subject|property|value|language|lang|axiom|with|parent"
                    + "|reason|term|method)\\s*:"
                    + "\\s?(.*)$", Pattern.CASE_INSENSITIVE);

    private static final Pattern REUSE = Pattern.compile(
            "(?im)^\\s*(?:[-*]\\s+)?action\\s*:\\s*[\"'`]?reuse[\"'`]?\\s*$");

    /**
     * A sheet card's keys (1.159.0, C5): read only in a block whose action is set-cell or add-row.
     * A new row's cells come one {@code cell <heading>:} line each, the heading as written.
     */
    private static final Pattern SHEET_KEY_LINE = Pattern.compile(
            "^\\s*(?:[-*]\\s+)?(action|sheet|row|heading|was|value|reason)\\s*:"
                    + "\\s?(.*)$", Pattern.CASE_INSENSITIVE);

    private static final Pattern CELL_LINE = Pattern.compile(
            "^\\s*(?:[-*]\\s+)?cell\\s+([^:]+?)\\s*:\\s?(.*)$", Pattern.CASE_INSENSITIVE);

    /**
     * A cell line whose heading ends at the first colon followed by a space (1.160.0, M22): a
     * heading may hold a colon, as rdfs:label does. {@link #CELL_LINE} where there is none.
     */
    private static final Pattern SPACED_CELL_LINE = Pattern.compile(
            "^\\s*(?:[-*]\\s+)?cell\\s+(.+?):\\s+(.*)$", Pattern.CASE_INSENSITIVE);

    private static final Pattern SHEET = Pattern.compile("(?im)^\\s*(?:[-*]\\s+)?action\\s*:"
            + "\\s*[\"'`]?(?:set[- _]cell|add[- _]row)[\"'`]?\\s*$");

    /** A step card's keys (1.159.0, C6): read only in a block whose action is run. */
    private static final Pattern RUN_KEY_LINE = Pattern.compile(
            "^\\s*(?:[-*]\\s+)?(action|step|reason)\\s*:"
                    + "\\s?(.*)$", Pattern.CASE_INSENSITIVE);

    private static final Pattern RUN = Pattern.compile(
            "(?im)^\\s*(?:[-*]\\s+)?action\\s*:\\s*[\"'`]?run[\"'`]?\\s*$");

    /** A new row's cell, as {@link #read} keeps it: this prefix, then the heading as written. */
    private static final String CELL = "cell:";

    private static final AtomicInteger NEXT_ID = new AtomicInteger(1);

    private ProposalBlock() {
    }

    /** Every complete block, in order. */
    public static List<Proposal> parse(String reply) {
        List<Proposal> found = new ArrayList<Proposal>();
        if (reply == null) {
            return found;
        }
        Matcher matcher = BLOCK.matcher(reply);
        while (matcher.find()) {
            found.add(read(matcher.group(1)));
        }
        return found;
    }

    /** The answer without its complete blocks: they are shown as cards instead. */
    public static String withoutBlocks(String reply) {
        if (reply == null) {
            return "";
        }
        return BLOCK.matcher(reply).replaceAll("").replaceAll("\\n{3,}", "\n\n").trim();
    }

    private static Proposal read(String body) {
        Proposal.Builder b = new Proposal.Builder(NEXT_ID.getAndIncrement());
        String key = null;
        StringBuilder value = new StringBuilder();
        boolean sheet = SHEET.matcher(body).find();
        Pattern keys = ADD_TEST.matcher(body).find() ? TEST_KEY_LINE
                : REUSE.matcher(body).find() ? REUSE_KEY_LINE
                : sheet ? SHEET_KEY_LINE
                : RUN.matcher(body).find() ? RUN_KEY_LINE : KEY_LINE;
        for (String line : body.split("\\r?\\n")) {
            Matcher cell = null;
            if (sheet) {
                cell = SPACED_CELL_LINE.matcher(line);
                if (!cell.matches()) {
                    cell = CELL_LINE.matcher(line);
                }
            }
            Matcher matcher = keys.matcher(line);
            if (cell != null && cell.matches()) {
                put(b, key, value.toString());
                key = CELL + cell.group(1).trim();
                value.setLength(0);
                value.append(cell.group(2).trim());
            } else if (matcher.matches()) {
                put(b, key, value.toString());
                key = matcher.group(1).toLowerCase(Locale.ROOT);
                value.setLength(0);
                value.append(matcher.group(2).trim());
            } else if (key != null && !line.trim().isEmpty()) {
                if (value.length() > 0) {
                    value.append('\n');
                }
                value.append(line.trim());
            }
        }
        put(b, key, value.toString());
        return b.build();
    }

    private static void put(Proposal.Builder b, String key, String raw) {
        if (key == null) {
            return;
        }
        String value = unquote(raw.trim());
        if (key.startsWith(CELL)) {
            b.cells.put(key.substring(CELL.length()), value);
            return;
        }
        if ("action".equals(key)) {
            b.actionText = value;
        } else if ("subject".equals(key)) {
            b.subject = value.isEmpty() ? null : value;
        } else if ("property".equals(key)) {
            b.propertyText = value;
        } else if ("value".equals(key)) {
            b.value = value;
        } else if ("language".equals(key) || "lang".equals(key)) {
            b.language = value.isEmpty() ? null : value.toLowerCase(Locale.ROOT);
        } else if ("axiom".equals(key)) {
            b.axiom = value;
        } else if ("with".equals(key)) {
            b.with = value;
        } else if ("parent".equals(key)) {
            b.parent = value.isEmpty() ? null : value;
        } else if ("reason".equals(key)) {
            b.reason = value;
        } else if ("question".equals(key)) {
            b.question = value.replaceAll("\\s+", " ").trim();
        } else if ("template".equals(key)) {
            b.templateText = value;
        } else if ("class".equals(key)) {
            b.className = value.isEmpty() ? null : value;
        } else if (key.startsWith("second")) {
            // "second", "second class", "second_class" or "second-class" (F7).
            b.second = value.isEmpty() ? null : value;
        } else if ("most".equals(key)) {
            b.most = value;
        } else if ("sparql".equals(key)) {
            b.sparql = raw.trim().isEmpty() ? null : raw.trim();
        } else if ("term".equals(key)) {
            b.term = value.isEmpty() ? null : value;
        } else if ("method".equals(key)) {
            b.method = value.isEmpty() ? null : value;
        } else if ("sheet".equals(key)) {
            b.sheet = value.isEmpty() ? null : value;
        } else if ("row".equals(key)) {
            b.row = value;
        } else if ("heading".equals(key)) {
            b.heading = value.isEmpty() ? null : value;
        } else if ("was".equals(key)) {
            b.was = value;
        } else if ("step".equals(key)) {
            b.stepId = value.isEmpty() ? null : value;
        }
    }

    /** {@code "x"} or {@code `x`} as x, when the marks enclose the whole value and nothing else. */
    public static String unquote(String value) {
        String text = value;
        boolean changed = true;
        while (changed && text.length() >= 2) {
            changed = false;
            for (char mark : new char[] {'"', '`', '\''}) {
                if (text.charAt(0) == mark && text.charAt(text.length() - 1) == mark
                        && text.indexOf(mark, 1) == text.length() - 1) {
                    text = text.substring(1, text.length() - 1).trim();
                    changed = true;
                    break;
                }
            }
        }
        return text;
    }
}

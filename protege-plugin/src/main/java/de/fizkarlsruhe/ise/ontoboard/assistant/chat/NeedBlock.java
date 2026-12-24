package de.fizkarlsruhe.ise.ontoboard.assistant.chat;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The model asking for context instead of guessing (spec D7): a fenced block, as the fixed rules
 * ask for it, naming one term per line.
 *
 * <pre>
 * ```ontoboard-need
 * hasTopping
 * cheese topping
 * ```
 * </pre>
 *
 * <p>Read forgivingly - bullets, quotes and backticks around a name are dropped, and a block the
 * answer was cut off inside still counts - because a model that asked for the right thing in a
 * slightly wrong shape has still asked.
 */
public final class NeedBlock {

    static final String FENCE = "ontoboard-need";

    private static final Pattern BLOCK = Pattern.compile(
            "```" + FENCE + "[ \\t]*\\r?\\n(.*?)(?:```|\\z)", Pattern.DOTALL);

    private NeedBlock() {
    }

    /**
     * The names asked for, in order, without duplicates. In a block the answer was cut off
     * inside, the last line counts only when a line break follows it: the cut may have fallen in
     * the middle of a name (1.160.0, F2: Claude's need block ended "Spici").
     */
    public static List<String> parse(String reply) {
        Set<String> names = new LinkedHashSet<String>();
        if (reply != null) {
            Matcher matcher = BLOCK.matcher(reply);
            while (matcher.find()) {
                String body = matcher.group(1);
                boolean cutInALine = !matcher.group().endsWith("```") && !body.endsWith("\n")
                        && !body.endsWith("\r");
                String[] lines = body.split("\\r?\\n");
                int whole = cutInALine ? lines.length - 1 : lines.length;
                for (int at = 0; at < whole; at++) {
                    String name = tidy(lines[at]);
                    if (!name.isEmpty()) {
                        names.add(name);
                    }
                }
            }
        }
        return new ArrayList<String>(names);
    }

    /**
     * Whether the answer asks for context at all: a need block, closed or cut off, even one whose
     * names were all cut (1.160.0, F2) - the benchmark's "asked".
     */
    public static boolean asks(String reply) {
        return reply != null && BLOCK.matcher(reply).find();
    }

    /** The answer without its need blocks, for showing: the request appears as a button instead. */
    public static String withoutBlocks(String reply) {
        if (reply == null) {
            return "";
        }
        return BLOCK.matcher(reply).replaceAll("").trim();
    }

    private static String tidy(String line) {
        String name = line.trim();
        if (name.startsWith("- ") || name.startsWith("* ")) {
            name = name.substring(2).trim();
        }
        while (name.length() >= 2 && (quoted(name, '`') || quoted(name, '"')
                || quoted(name, '\''))) {
            name = name.substring(1, name.length() - 1).trim();
        }
        return name;
    }

    private static boolean quoted(String name, char mark) {
        return name.charAt(0) == mark && name.charAt(name.length() - 1) == mark;
    }
}

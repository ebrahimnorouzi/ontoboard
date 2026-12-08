package de.fizkarlsruhe.ise.ontoboard.assistant.history;

import de.fizkarlsruhe.ise.ontoboard.assistant.connect.ConnectionKind;
import de.fizkarlsruhe.ise.ontoboard.assistant.project.ProjectFolder;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The decisions of a project's saved conversations summed up (C7, 1.158.0): History's first entry.
 * Read from the tables beside the conversations when asked - the person's own kept private in
 * {@code conversations/}, and everyone's released in {@code conversations/released/} - and nothing
 * kept beside them, so a colleague's conversations that arrive by git, or a file deleted, count at
 * once.
 *
 * <p>A table cut short, edited by hand or not in UTF-8 is counted as far as it reads, and named with
 * why; a conversation saved before 1.158.0 has no table, and is named as not counted.
 */
public final class DecisionSummary {

    public static final String TITLE = "All conversations: the decisions";

    /** The decisions as the tables word them, in the order they are counted and shown. */
    public static final List<String> DECISIONS = Collections.unmodifiableList(Arrays.asList(
            "accepted", "rejected", "revision asked", "cannot be applied", "not decided"));

    static final String NOTHING_SAVED = "Decisions are kept while Settings > \"Save conversations"
            + " in this project\" is on: beside each saved conversation, a table of what became of"
            + " each suggestion - accepted, rejected or revised - which model made it, and when."
            + " This entry sums them up, and Copy as TSV gives every row to a spreadsheet.";

    private static final String NOT_RECORDED = "not recorded";
    private static final int WIDEST_NAME = 60;

    private final List<File> counted = new ArrayList<File>();
    private final List<File> older = new ArrayList<File>();
    private final Map<File, String> unreadable = new LinkedHashMap<File, String>();
    private final List<Map<String, String>> rows = new ArrayList<Map<String, String>>();
    private final List<String> decisionNames = new ArrayList<String>(DECISIONS);
    private File releasedDirectory;
    private int keptPrivate;
    private int releasedCount;

    private DecisionSummary() {
    }

    /** Every table of this project's conversations, read now; an empty summary without a folder. */
    public static DecisionSummary of(ProjectFolder folder) {
        DecisionSummary summary = new DecisionSummary();
        if (folder == null) {
            return summary;
        }
        summary.releasedDirectory =
                folder.conversationsDirectory(ProjectFolder.ConversationSharing.RELEASED);
        List<File> tables = new ArrayList<File>();
        List<File> markdown = new ArrayList<File>();
        for (File directory : new File[] {folder.conversationsDirectory(),
            summary.releasedDirectory}) {
            File[] files = directory.listFiles(File::isFile);
            if (files == null) {
                continue;
            }
            for (File file : files) {
                if (file.getName().endsWith(".tsv")) {
                    tables.add(file);
                } else if (file.getName().endsWith(".md")) {
                    markdown.add(file);
                }
            }
        }
        // Newest first, as History lists the conversations: their names start with when.
        Collections.sort(tables, (a, b) -> b.getName().compareTo(a.getName()));
        Collections.sort(markdown, (a, b) -> b.getName().compareTo(a.getName()));
        for (File conversation : markdown) {
            if (!ConversationLog.tableOf(conversation).isFile()) {
                summary.older.add(conversation);
            }
        }
        for (File table : tables) {
            summary.read(table);
        }
        return summary;
    }

    private void read(File table) {
        byte[] bytes;
        try {
            bytes = Files.readAllBytes(table.toPath());
        } catch (IOException unread) {
            unreadable.put(table, "It could not be read (" + unread.getMessage() + "), so it is"
                    + " not counted.");
            return;
        }
        List<String> problems = new ArrayList<String>();
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException notUtf8) {
            // Saved again by a program that chose another encoding: the counts hold, a word may not.
            text = new String(bytes, StandardCharsets.UTF_8);
            problems.add("It is not UTF-8, so a character in it may read wrong");
        }
        List<Map<String, String>> read = DecisionTable.read(text, problems);
        boolean isReleased = isReleased(table);
        for (Map<String, String> row : read) {
            Map<String, String> withFile = new LinkedHashMap<String, String>();
            withFile.put("file", table.getName());
            withFile.put("released", isReleased ? "yes" : "no");
            withFile.putAll(row);
            rows.add(withFile);
            String decision = decisionOf(withFile);
            if (!decisionNames.contains(decision)) {
                decisionNames.add(decision);
            }
        }
        counted.add(table);
        if (isReleased) {
            releasedCount++;
        } else {
            keptPrivate++;
        }
        if (!problems.isEmpty()) {
            StringBuilder why = new StringBuilder();
            for (String problem : problems) {
                why.append(why.length() == 0 ? problem
                        : "; " + Character.toLowerCase(problem.charAt(0)) + problem.substring(1));
            }
            unreadable.put(table, why + "; " + count(read.size(), "row")
                    + (read.size() == 1 ? " is" : " are") + " counted.");
        }
    }

    /** The tables whose rows are counted, newest first; one read in part among them. */
    public List<File> counted() {
        return Collections.unmodifiableList(counted);
    }

    /** Conversations saved before 1.158.0, which have no table: named, not counted. */
    public List<File> older() {
        return Collections.unmodifiableList(older);
    }

    /** A table read in part, or not at all, and why. */
    public Map<File, String> unreadable() {
        return Collections.unmodifiableMap(unreadable);
    }

    public int proposals() {
        return rows.size();
    }

    /** How many of each decision, in {@link #DECISIONS}' order, then any other a table holds. */
    public Map<String, Integer> decisions() {
        Map<String, Integer> counts = zeros();
        for (Map<String, String> row : rows) {
            counts.merge(decisionOf(row), 1, Integer::sum);
        }
        return counts;
    }

    /** The decisions by the kind of change, the most proposed first. */
    public Map<String, Map<String, Integer>> byKind() {
        return by("kind", false);
    }

    /** The decisions by the model that proposed them, "qwen2.5:7b (ollama)", the most first. */
    public Map<String, Map<String, Integer>> byModel() {
        return by("model", true);
    }

    private Map<String, Map<String, Integer>> by(String column, boolean model) {
        Map<String, Map<String, Integer>> groups = new LinkedHashMap<String, Map<String, Integer>>();
        for (Map<String, String> row : rows) {
            String value = row.get(column) == null ? "" : row.get(column).trim();
            String name = value.isEmpty() ? NOT_RECORDED : model ? modelName(value) : value;
            groups.computeIfAbsent(name, key -> zeros()).merge(decisionOf(row), 1, Integer::sum);
        }
        List<Map.Entry<String, Map<String, Integer>>> entries =
                new ArrayList<Map.Entry<String, Map<String, Integer>>>(groups.entrySet());
        entries.sort((a, b) -> {
            int most = Integer.compare(total(b.getValue()), total(a.getValue()));
            return most != 0 ? most : a.getKey().compareToIgnoreCase(b.getKey());
        });
        Map<String, Map<String, Integer>> sorted =
                new LinkedHashMap<String, Map<String, Integer>>();
        for (Map.Entry<String, Map<String, Integer>> entry : entries) {
            sorted.put(entry.getKey(), entry.getValue());
        }
        return sorted;
    }

    /** "ollama qwen2.5:7b", as a turn names its model, shown as "qwen2.5:7b (ollama)". */
    static String modelName(String model) {
        int space = model.indexOf(' ');
        if (space > 0) {
            String kind = model.substring(0, space);
            for (ConnectionKind known : ConnectionKind.values()) {
                if (known.getId().equalsIgnoreCase(kind)) {
                    return model.substring(space + 1).trim() + " (" + known.getId() + ")";
                }
            }
        }
        // A connection's own name, where the model was not known: as it is.
        return model;
    }

    /** The summary as History shows it, in a monospaced font. */
    public String text() {
        StringBuilder out = new StringBuilder(TITLE).append("\n\n");
        if (counted.isEmpty()) {
            out.append(older.isEmpty() && unreadable.isEmpty() ? NOTHING_SAVED
                    : "No conversation could be counted yet.").append('\n');
        } else {
            out.append(conversations()).append('\n');
            Map<String, Integer> decisions = decisions();
            if (rows.isEmpty()) {
                out.append("No proposals in them yet.\n");
            } else {
                out.append(count(rows.size(), "proposal")).append(": ")
                        .append(words(decisions)).append(".\n\n");
                table(out, "By kind", byKind(), decisions);
                out.append('\n');
                table(out, "By model", byModel(), decisions);
            }
        }
        if (!older.isEmpty()) {
            out.append('\n').append("Not counted: ")
                    .append(count(older.size(), "conversation"))
                    .append(" saved before 1.158.0, without a table of decisions:\n");
            for (File conversation : older) {
                out.append("  ").append(shownPath(conversation)).append('\n');
            }
        }
        if (!unreadable.isEmpty()) {
            out.append('\n').append("Not read in full:\n");
            for (Map.Entry<File, String> entry : unreadable.entrySet()) {
                out.append("  ").append(shownPath(entry.getKey())).append(":\n    ")
                        .append(entry.getValue()).append('\n');
            }
        }
        return out.toString();
    }

    /**
     * Every row counted, newest table first, as a table for a spreadsheet: its {@code file} and
     * whether it is {@code released} first, then {@link DecisionTable#COLUMNS}, then any other
     * column a table has.
     */
    public String tsv() {
        Set<String> columns = new LinkedHashSet<String>(Arrays.asList("file", "released"));
        columns.addAll(DecisionTable.COLUMNS);
        for (Map<String, String> row : rows) {
            columns.addAll(row.keySet());
        }
        return DecisionTable.text(new ArrayList<String>(columns), rows);
    }

    private String conversations() {
        String said = count(counted.size(), "conversation") + " counted";
        if (releasedCount == 0) {
            return said + ", kept private.";
        }
        if (keptPrivate == 0) {
            return said + ", released with the project.";
        }
        return said + ": " + keptPrivate + " kept private and " + releasedCount
                + " released with the project.";
    }

    /** "3 accepted, 1 rejected": the decisions that happened, in their order. */
    private static String words(Map<String, Integer> counts) {
        List<String> words = new ArrayList<String>();
        for (Map.Entry<String, Integer> entry : counts.entrySet()) {
            if (entry.getValue() > 0) {
                words.add(entry.getValue() + " " + entry.getKey());
            }
        }
        return String.join(", ", words);
    }

    /** An aligned table: a column per decision that happened at all, numbers to the right. */
    private static void table(StringBuilder out, String heading,
            Map<String, Map<String, Integer>> groups, Map<String, Integer> decisions) {
        List<String> shown = new ArrayList<String>();
        for (Map.Entry<String, Integer> entry : decisions.entrySet()) {
            if (entry.getValue() > 0) {
                shown.add(entry.getKey());
            }
        }
        int width = heading.length();
        for (String name : groups.keySet()) {
            width = Math.max(width, Math.min(WIDEST_NAME, name.length()));
        }
        List<String> headers = new ArrayList<String>();
        headers.add("Proposals");
        for (String decision : shown) {
            headers.add(Character.toUpperCase(decision.charAt(0)) + decision.substring(1));
        }
        out.append(pad(heading, width));
        for (String header : headers) {
            out.append("  ").append(header);
        }
        out.append('\n');
        for (Map.Entry<String, Map<String, Integer>> group : groups.entrySet()) {
            String name = group.getKey();
            if (name.length() > WIDEST_NAME) {
                name = name.substring(0, WIDEST_NAME - 3) + "...";
            }
            out.append(pad(name, width));
            List<Integer> numbers = new ArrayList<Integer>();
            numbers.add(total(group.getValue()));
            for (String decision : shown) {
                Integer number = group.getValue().get(decision);
                numbers.add(number == null ? 0 : number);
            }
            for (int i = 0; i < headers.size(); i++) {
                String number = Integer.toString(numbers.get(i));
                out.append("  ");
                for (int s = number.length(); s < headers.get(i).length(); s++) {
                    out.append(' ');
                }
                out.append(number);
            }
            out.append('\n');
        }
    }

    private static String pad(String text, int width) {
        StringBuilder padded = new StringBuilder(text);
        while (padded.length() < width) {
            padded.append(' ');
        }
        return padded.toString();
    }

    /** As the conversations folder names it: released ones under "released/". */
    private String shownPath(File file) {
        return isReleased(file) ? releasedDirectory.getName() + "/" + file.getName()
                : file.getName();
    }

    private boolean isReleased(File file) {
        return releasedDirectory != null && releasedDirectory.equals(file.getParentFile());
    }

    private Map<String, Integer> zeros() {
        Map<String, Integer> counts = new LinkedHashMap<String, Integer>();
        for (String decision : decisionNames) {
            counts.put(decision, 0);
        }
        return counts;
    }

    private static String decisionOf(Map<String, String> row) {
        String decision = row.get("decision") == null ? "" : row.get("decision").trim();
        return decision.isEmpty() ? NOT_RECORDED : decision;
    }

    private static int total(Map<String, Integer> counts) {
        int total = 0;
        for (int count : counts.values()) {
            total += count;
        }
        return total;
    }

    private static String count(int number, String noun) {
        return number + " " + noun + (number == 1 ? "" : "s");
    }
}

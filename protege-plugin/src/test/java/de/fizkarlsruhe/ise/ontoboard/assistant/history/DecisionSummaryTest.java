package de.fizkarlsruhe.ise.ontoboard.assistant.history;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.assistant.project.ProjectFolder;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * C7 (1.158.0): History sums up the decisions of a project's saved conversations - how many
 * accepted, of what kind, by which model - from the tables beside them, the person's own kept
 * private and everyone's released, read when asked.
 */
class DecisionSummaryTest {

    @TempDir
    File dir;

    private ProjectFolder project;

    private static final String QWEN = "ollama qwen2.5:7b";
    private static final String CLAUDE = "anthropic claude-sonnet-5-5";

    @BeforeEach
    void open() {
        project = ProjectFolder.of(new File(dir, "pizza-edit.owl"));
    }

    private static Map<String, String> row(String model, String kind, String decision) {
        Map<String, String> row = new LinkedHashMap<String, String>();
        row.put("turn", "1");
        row.put("model", model);
        row.put("question", "Help.");
        row.put("kind", kind);
        row.put("decision", decision);
        return row;
    }

    /** A saved conversation and its table, in the folder of this choice. */
    private File saved(ProjectFolder.ConversationSharing where, String stem,
            List<Map<String, String>> rows) throws IOException {
        File folder = project.conversationsDirectory(where);
        folder.mkdirs();
        Files.write(new File(folder, stem + ".md").toPath(),
                "# OntoBoard assistant conversation\n".getBytes(StandardCharsets.UTF_8));
        File table = new File(folder, stem + ".tsv");
        Files.write(table.toPath(), DecisionTable.text(rows).getBytes(StandardCharsets.UTF_8));
        return table;
    }

    private static Map<String, Integer> counts(int accepted, int rejected, int revised,
            int cannot, int undecided) {
        Map<String, Integer> counts = new LinkedHashMap<String, Integer>();
        counts.put("accepted", accepted);
        counts.put("rejected", rejected);
        counts.put("revision asked", revised);
        counts.put("cannot be applied", cannot);
        counts.put("not decided", undecided);
        return counts;
    }

    @Test
    void countsByDecisionKindAndModel() throws IOException {
        saved(ProjectFolder.ConversationSharing.PRIVATE, "2026-12-01-100000-ollama", Arrays.asList(
                row(QWEN, "Set the definition", "accepted"),
                row(QWEN, "Set the definition", "rejected"),
                row(QWEN, "Add an axiom", "accepted")));
        saved(ProjectFolder.ConversationSharing.PRIVATE, "2026-12-02-100000-claude", Arrays.asList(
                row(CLAUDE, "Add a synonym", "revision asked"),
                row(CLAUDE, "Set the definition", "not decided")));
        saved(ProjectFolder.ConversationSharing.RELEASED, "2026-12-03-100000-ollama",
                Arrays.asList(row(QWEN, "Add an axiom", "cannot be applied"),
                        row(QWEN, "Set the definition", "accepted")));

        DecisionSummary summary = DecisionSummary.of(project);

        assertEquals(3, summary.counted().size());
        assertEquals(7, summary.proposals());
        assertEquals(counts(3, 1, 1, 1, 1), summary.decisions());
        assertEquals(counts(2, 1, 0, 0, 1), summary.byKind().get("Set the definition"));
        assertEquals(counts(1, 0, 0, 1, 0), summary.byKind().get("Add an axiom"));
        assertEquals(counts(0, 0, 1, 0, 0), summary.byKind().get("Add a synonym"));
        assertEquals(Arrays.asList("Set the definition", "Add an axiom", "Add a synonym"),
                new ArrayList<String>(summary.byKind().keySet()), "the most first");
        assertEquals(counts(3, 1, 0, 1, 0), summary.byModel().get("qwen2.5:7b (ollama)"));
        assertEquals(counts(0, 0, 1, 0, 1),
                summary.byModel().get("claude-sonnet-5-5 (anthropic)"));
        String text = summary.text();
        assertTrue(text.startsWith(DecisionSummary.TITLE), text);
        assertTrue(text.contains("3 conversations counted: 2 kept private and 1 released with"
                + " the project."), text);
        assertTrue(text.contains("7 proposals: 3 accepted, 1 rejected, 1 revision asked,"
                + " 1 cannot be applied, 1 not decided."), text);
        assertTrue(text.contains("By kind"), text);
        assertTrue(text.contains("By model"), text);
    }

    @Test
    void conversationsWithoutATableAreNamedNotCounted() throws IOException {
        File conversations = project.conversationsDirectory();
        conversations.mkdirs();
        File older = new File(conversations, "2026-11-01-100000-ollama.md");
        Files.write(older.toPath(), "# before 1.158.0\n".getBytes(StandardCharsets.UTF_8));
        File cut = saved(ProjectFolder.ConversationSharing.PRIVATE, "2026-12-01-100000-ollama",
                Arrays.asList(row(QWEN, "Set the definition", "accepted"),
                        row(QWEN, "Add an axiom", "rejected")));
        Files.write(cut.toPath(), (new String(Files.readAllBytes(cut.toPath()),
                StandardCharsets.UTF_8) + "1\t\"never closed\n").getBytes(StandardCharsets.UTF_8));
        File latin = new File(conversations, "2026-12-02-100000-ollama.tsv");
        Files.write(latin.toPath(), "turn\tkind\tdecision\n1\tSet the label ü\taccepted\n"
                .getBytes(StandardCharsets.ISO_8859_1));

        DecisionSummary summary = DecisionSummary.of(project);

        assertEquals(Arrays.asList(older), summary.older());
        assertEquals(3, summary.proposals(), "two rows before the open quote, one in Latin-1");
        assertEquals(2, summary.unreadable().size(), summary.unreadable().toString());
        assertTrue(summary.unreadable().get(cut).contains("line 4"),
                summary.unreadable().get(cut));
        assertTrue(summary.unreadable().get(latin).contains("not UTF-8"),
                summary.unreadable().get(latin));
        String text = summary.text();
        assertTrue(text.contains(older.getName()), text);
        assertTrue(text.contains(cut.getName()), text);
        assertTrue(text.contains(latin.getName()), text);
    }

    @Test
    void nothingSavedSaysHowDecisionsComeToBeKept() {
        DecisionSummary summary = DecisionSummary.of(project);

        assertEquals(0, summary.proposals());
        assertTrue(summary.text().contains("Save conversations in this project"),
                summary.text());
    }

    @Test
    void copyAsTsvHasEveryRowWithItsFileAndWhetherItIsReleased() throws IOException {
        saved(ProjectFolder.ConversationSharing.PRIVATE, "a", Arrays.asList(
                row(QWEN, "Set the definition", "accepted")));
        saved(ProjectFolder.ConversationSharing.RELEASED, "b", Arrays.asList(
                row(CLAUDE, "Add an axiom", "rejected")));

        List<Map<String, String>> copied = DecisionTable.read(DecisionSummary.of(project).tsv());

        assertEquals(2, copied.size());
        Map<String, String> released = copied.get(0).get("file").equals("b.tsv") ? copied.get(0)
                : copied.get(1);
        Map<String, String> kept = released == copied.get(0) ? copied.get(1) : copied.get(0);
        assertEquals("yes", released.get("released"));
        assertEquals("Add an axiom", released.get("kind"));
        assertEquals("a.tsv", kept.get("file"));
        assertEquals("no", kept.get("released"));
        assertEquals("accepted", kept.get("decision"));
    }

    /**
     * Review Focus 3: a team's folder of 500 released conversations. Timed from the second read:
     * the first open of a file just written waits for a virus scanner's look at it - 3 s for these
     * 500 on the machine 1.158.0 was made on, 39 ms the second time - which is the machine's, once
     * per new file, not this code's.
     */
    @Test
    void fiveHundredReleasedConversationsWithinTwoSeconds() throws IOException {
        for (int i = 0; i < 500; i++) {
            saved(ProjectFolder.ConversationSharing.RELEASED, String.format("c-%03d", i),
                    Arrays.asList(row(QWEN, "Set the definition", "accepted"),
                            row(QWEN, "Add an axiom", "rejected"),
                            row(CLAUDE, "Add a synonym", "not decided")));
        }
        assertEquals(1500, DecisionSummary.of(project).proposals(), "the first read");

        long start = System.nanoTime();
        DecisionSummary summary = DecisionSummary.of(project);
        String text = summary.text();
        long millis = (System.nanoTime() - start) / 1_000_000;

        assertEquals(1500, summary.proposals());
        assertTrue(text.contains("500 conversations counted"), text);
        assertTrue(millis < 2000, "read and summed in " + millis + " ms");
    }
}

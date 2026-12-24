package de.fizkarlsruhe.ise.ontoboard.assistant.tasks;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * The task prompts (1.159.0, Phase 2): each task the assistant does for a button has a prompt of
 * its own, shipped as a file, and moving the wording out of the code changes nothing a model sees.
 */
class TaskPromptsTest {

    /** One request of the golden: the task, the case, the prompt's values and the request. */
    private static final class Golden {
        String task;
        String kase;
        final Map<String, String> values = new LinkedHashMap<String, String>();
        String request;
    }

    private static String unescape(String text) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\\' && i + 1 < text.length()) {
                char next = text.charAt(++i);
                out.append(next == 'n' ? '\n' : next == 't' ? '\t' : next);
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    /** The requests 1.158.0's {@code Questions} made, written once by a generator. */
    private static List<Golden> golden() throws Exception {
        List<Golden> records = new ArrayList<Golden>();
        try (InputStream in = TaskPromptsTest.class.getResourceAsStream(
                "/assistant/tasks/requests-1.158.0.txt")) {
            String text = new String(readAll(in), StandardCharsets.UTF_8).replace("\r\n", "\n");
            for (String line : text.split("\n")) {
                if (line.isEmpty() || line.startsWith("#")) {
                    continue;
                }
                String[] fields = line.split("\t");
                Golden record = new Golden();
                record.task = fields[0];
                record.kase = fields[1];
                for (int i = 2; i < fields.length; i++) {
                    int at = fields[i].indexOf('=');
                    String name = fields[i].substring(0, at);
                    String value = unescape(fields[i].substring(at + 1));
                    if ("made".equals(name)) {
                        record.request = value;
                    } else {
                        record.values.put(name, value);
                    }
                }
                records.add(record);
            }
        }
        return records;
    }

    private static byte[] readAll(InputStream in) throws java.io.IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int read;
        while ((read = in.read(buffer)) != -1) {
            out.write(buffer, 0, read);
        }
        return out.toByteArray();
    }

    /**
     * The shipped prompts give 1.158.0's requests, byte for byte, for every case the golden holds:
     * each task, each choice in a prompt, quotes, a text over two lines, a language and none.
     */
    @Test
    void theShippedPromptsGiveTheRequestsOf1158() throws Exception {
        List<Executable> checks = new ArrayList<Executable>();
        for (Golden record : golden()) {
            String text = TaskPrompts.shipped(record.task);
            String made = text == null ? null : TaskPrompts.render(text, record.values);
            checks.add(() -> assertEquals(record.request, made,
                    record.task + ", " + record.kase));
        }
        assertTrue(checks.size() >= 19, "the golden's requests: " + checks.size());
        assertAll(checks);
    }

    /** Every task has its prompt, the golden asks each one, and each prompt uses its placeholders. */
    @Test
    void everyTaskHasItsPrompt() throws Exception {
        Set<String> asked = new LinkedHashSet<String>();
        for (Golden record : golden()) {
            asked.add(record.task);
        }
        List<Executable> checks = new ArrayList<Executable>();
        for (String id : TaskPrompts.ids()) {
            String text = TaskPrompts.shipped(id);
            checks.add(() -> assertTrue(text != null && !text.trim().isEmpty(),
                    id + " has a prompt"));
            checks.add(() -> assertTrue(asked.contains(id) || SINCE_1158.contains(id),
                    id + " is in the golden, or new since 1.158.0"));
            for (String name : TaskPrompts.placeholders(id)) {
                checks.add(() -> assertTrue(text != null && (text.contains("{" + name + "}")
                        || text.contains("{?" + name + "}") || text.contains("{!" + name + "}")),
                        id + " uses {" + name + "}"));
            }
        }
        assertEquals(15, TaskPrompts.ids().size(), "the fifteen tasks: " + TaskPrompts.ids());
        assertAll(checks);
    }

    /**
     * A placeholder left out of an edited prompt is said: the model will not see what it stood
     * for. The shipped prompts leave none out.
     */
    @Test
    void aMissingPlaceholderIsSaid() {
        List<String> said = TaskPrompts.check("sentence-to-owl", "Write {subject} as OWL.");
        List<Executable> checks = new ArrayList<Executable>();
        checks.add(() -> assertTrue(said.contains(
                "{sentence} is missing: the model will not see the sentence"), said.toString()));
        for (String id : TaskPrompts.ids()) {
            checks.add(() -> assertEquals("[]", TaskPrompts.check(id, TaskPrompts.shipped(id))
                    .toString(), id + "'s shipped prompt"));
        }
        assertAll(checks);
    }

    /** A placeholder the task does not have is marked: it is sent as written. */
    @Test
    void anUnknownOneIsMarked() {
        List<String> said = TaskPrompts.check("sentence-to-owl",
                "Write {subject} as OWL: {sentence}, in {dialect}.");
        assertEquals("[{dialect} is not a placeholder of this task: it is sent as written]",
                said.toString());
    }

    /**
     * A prompt's choices: {@code {?name}...{/name}} is kept when the value is given and not empty,
     * {@code {!name}...{/name}} when it is not; a placeholder no value is given for stays as it is
     * written.
     */
    @Test
    void aChoiceIsKeptOnlyWhenItsValueIsGiven() {
        String text = "A{?x} with {x}{/x}{!x} alone{/x}. {y} stays.";
        Map<String, String> given = new LinkedHashMap<String, String>();
        given.put("x", "B");
        Map<String, String> empty = new LinkedHashMap<String, String>();
        empty.put("x", "");
        assertAll(
                () -> assertEquals("A with B. {y} stays.", TaskPrompts.render(text, given)),
                () -> assertEquals("A alone. {y} stays.", TaskPrompts.render(text, empty)),
                () -> assertEquals("A alone. {y} stays.", TaskPrompts.render(text,
                        Collections.<String, String>emptyMap())));
    }

    /**
     * The tasks 1.158.0 had none of, so its golden has no request of theirs (1.159.0, C4, and S4
     * of C5).
     */
    private static final java.util.Set<String> SINCE_1158 = new java.util.HashSet<String>(
            java.util.Arrays.asList("explain-questions", "suggest-reuse", "explain-findings",
                    "fill-sheet", "clean-sheet", "what-next"));

    /**
     * C6 (1.159.0): What next? asks for the step worded, not decided again: its run block by the
     * id "Project state" gives, and a definition for one term at a time.
     */
    @Test
    void whatNextAsksForTheStepWordedAndRunsOnlyIt() {
        String asked = TaskPrompts.shipped("what-next");

        assertTrue(asked != null && asked.contains("\"Project state\""), asked);
        assertTrue(asked.contains("Do not decide the step again"), asked);
        assertTrue(asked.contains("action: run"), asked);
        assertTrue(asked.contains("first term listed only"), asked);
    }

    /**
     * 1.160.0, F4 (M19, Claude in a probe): asked What next? with a question that had no test,
     * Claude wrote "The price property is not in what I can see, so I won't guess its name" and
     * asked for nothing, so no Add ... and ask again was offered. A test it would write, but
     * whose terms it cannot see, is asked for in a need block.
     */
    @Test
    void whatNextAsksForATestsMissingTermsInANeedBlock() {
        String asked = TaskPrompts.shipped("what-next");

        assertTrue(asked != null && asked.contains("need block"), asked);
        assertTrue(asked.contains("do not guess"), asked);
        assertTrue(asked.contains("ask again"), asked);
    }

    /**
     * N6 (Claude in a probe): asked again after the project changed, the model began "I need to
     * correct my last answer. I misread the project state". The state is worked out at each ask:
     * a different one is a changed project, not an earlier mistake.
     */
    @Test
    void whatNextSaysAChangedStateIsAChangedProjectNotAMistake() {
        String asked = TaskPrompts.shipped("what-next");

        assertTrue(asked != null && asked.contains("worked out again at each ask"), asked);
        assertTrue(asked.contains("the project changed in between"), asked);
        assertTrue(asked.contains("never call an earlier answer a mistake"), asked);
    }

    /**
     * A sheet's findings (1.159.0, S4) are asked about with their own prompt: what is wrong in
     * each marked cell, why the check marks it, and how to fix it in the sheet.
     */
    @Test
    void theFindingsTaskAsksWhatIsWrongWhyAndHowToFixItInTheSheet() {
        String text = TaskPrompts.shipped("explain-findings");
        assertTrue(text != null && text.contains("finding") && text.contains("why the check")
                && text.contains("fix it in the sheet"), String.valueOf(text));
        assertEquals("Explain a sheet's findings", TaskPrompts.name("explain-findings"));
    }

    /**
     * Rows for a sheet (1.159.0, S6): add-row cards, the model's own words in the text cells
     * alone, a term by a name the ontology or the sheets have, and never an identifier.
     */
    @Test
    void theFillTaskWritesOnlyTextCells() {
        String asked = TaskPrompts.shipped("fill-sheet");
        assertAll(
                () -> assertTrue(asked != null && asked.contains("add-row"),
                        String.valueOf(asked)),
                () -> assertTrue(asked != null && asked.contains("text cells"),
                        "its own words in the text cells alone"),
                () -> assertTrue(asked != null
                        && asked.contains("a name the ontology or the sheets have"),
                        "a term by its name"),
                () -> assertTrue(asked != null && asked.contains("Never write an identifier"),
                        "no identifier"));
        assertEquals("Propose rows for a sheet", TaskPrompts.name("fill-sheet"));
    }

    /**
     * Fixes for a sheet's findings (1.159.0, S7): those OntoBoard cannot make itself, as set-cell
     * cards with what the cell holds now, each saying the finding it answers.
     */
    @Test
    void theCleanTaskAnswersFindings() {
        String asked = TaskPrompts.shipped("clean-sheet");
        assertAll(
                () -> assertTrue(asked != null && asked.contains("set-cell"),
                        String.valueOf(asked)),
                () -> assertTrue(asked != null && asked.contains("cannot fix by itself"),
                        "the findings SheetFix leaves"),
                () -> assertTrue(asked != null && asked.contains("\"was:\""), "the cell as it is"),
                () -> assertTrue(asked != null && asked.contains("the finding it answers"),
                        "each says which"),
                () -> assertTrue(asked != null && asked.contains("never change a cell of the ID"),
                        "no identifier"));
        assertEquals("Propose fixes for a sheet's findings", TaskPrompts.name("clean-sheet"));
    }

    /**
     * The questions' task (1.159.0, C4) asks which questions cannot be answered yet, takes their
     * states as computed, and asks for a test card where a question has none.
     */
    @Test
    void theQuestionsTaskTakesTheStatesAsComputed() {
        String asked = TaskPrompts.shipped("explain-questions");
        assertAll(
                () -> assertTrue(asked != null && asked.contains("cannot answer yet"),
                        String.valueOf(asked)),
                () -> assertTrue(asked != null && asked.contains("computed"), "the states are"),
                () -> assertTrue(asked != null && asked.contains("add-test"), "a test card"));
    }

    /**
     * The reuse task (1.159.0, C3) chooses among the terms OntoBoard found, by IRI, and never
     * names another; a term imported already is used as it is.
     */
    @Test
    void theReuseTaskChoosesAmongTheTermsFound() {
        String asked = TaskPrompts.shipped("suggest-reuse");
        assertAll(
                () -> assertTrue(asked != null && asked.contains("Terms to reuse"),
                        String.valueOf(asked)),
                () -> assertTrue(asked != null && asked.contains("never name"), "only those"),
                () -> assertTrue(asked != null && asked.contains("reuse block"), "a reuse card"),
                () -> assertTrue(asked != null && asked.contains("as they are"),
                        "imported already"),
                // R7 (1.159.0), from the Claude probe: the ontology's own classes come with the
                // terms, and a list asked later leaves an earlier answer as it stands.
                () -> assertTrue(asked != null && asked.contains("class hierarchy"),
                        "the ontology's own classes"),
                () -> assertTrue(asked != null && asked.contains("earlier answer"),
                        "an earlier list is not this one"));
    }
}

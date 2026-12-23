package de.fizkarlsruhe.ise.ontoboard.assistant.ui;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.assistant.roles.RoleStore;
import de.fizkarlsruhe.ise.ontoboard.assistant.tasks.TaskLibrary;
import de.fizkarlsruhe.ise.ontoboard.assistant.tasks.TaskPrompts;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Settings' Tasks page (1.159.0, Phase 2): a task's prompt shown, edited and saved, its
 * placeholders checked, Discard and Reset, and a line that says where an edit is kept.
 */
class TaskEditorTest {

    private final Map<String, String> kept = new LinkedHashMap<String, String>();
    private final TaskLibrary library = new TaskLibrary(new RoleStore() {
        @Override
        public Map<String, String> load() {
            return kept;
        }

        @Override
        public void save(String id, String text) {
            kept.put(id, text);
        }

        @Override
        public void remove(String id) {
            kept.remove(id);
        }
    });
    private final List<String> asked = new ArrayList<String>();
    private boolean yes;

    private TaskEditor editor() {
        return new TaskEditor(() -> library,
                () -> "Edits are saved in assistant/tasks/ next to the ontology.",
                question -> {
                    asked.add(question);
                    return yes;
                });
    }

    /**
     * An edit that leaves a placeholder out is saved, and the page says the model will not see
     * what it stood for.
     */
    @Test
    void anEditWithAMissingPlaceholderIsSavedWithAWarning() {
        TaskEditor editor = editor();
        editor.choose("sentence-to-owl");
        editor.text().setText("Write this as OWL about {subject}.");
        String before = editor.warnings();
        editor.save().doClick();
        assertAll(
                () -> assertTrue(before.contains("{sentence} is missing"), before),
                () -> assertEquals("Write this as OWL about {subject}.",
                        library.text("sentence-to-owl"), "saved"),
                () -> assertTrue(editor.warnings().contains("{sentence} is missing"),
                        "and still said: " + editor.warnings()));
    }

    /** The line under the text says where an edit is kept, and whether this prompt is edited. */
    @Test
    void theLineSaysWhereTheEditIsKept() {
        TaskEditor editor = editor();
        editor.choose("explain-row");
        String shipped = editor.where();
        editor.text().setText("One line: why.");
        editor.save().doClick();
        assertAll(
                () -> assertTrue(shipped.contains("Edits are saved in assistant/tasks/"), shipped),
                () -> assertTrue(shipped.contains("OntoBoard's own"), shipped),
                () -> assertTrue(editor.where().contains("edited"), editor.where()));
    }

    /**
     * The placeholders say what each stands for, in words that read (L5's probe: "{hasDefinition}
     * the whether the term has a definition").
     */
    @Test
    void thePlaceholdersSayWhatEachStandsFor() {
        String line = TaskEditor.placeholderLine("suggest-definition");
        assertAll(
                () -> assertTrue(line.contains("{subject} the term's name"), line),
                () -> assertTrue(line.contains("{hasDefinition} whether the term has a definition"),
                        line),
                () -> assertFalse(line.contains("the whether"), line));
    }

    /** Reset asks first, naming the task; answered no it changes nothing, yes the shipped returns. */
    @Test
    void resetAsksFirst() {
        TaskEditor editor = editor();
        editor.choose("better-axiom");
        editor.text().setText("Shorter: {axiom}");
        editor.save().doClick();
        yes = false;
        editor.reset().doClick();
        boolean keptAfterNo = library.isEdited("better-axiom");
        yes = true;
        editor.reset().doClick();
        assertAll(
                () -> assertEquals(2, asked.size(), "asked each time: " + asked),
                () -> assertTrue(!asked.isEmpty() && asked.get(0).contains(
                        TaskPrompts.name("better-axiom")), "naming the task: " + asked),
                () -> assertTrue(keptAfterNo, "no: still edited"),
                () -> assertFalse(library.isEdited("better-axiom"), "yes: not edited"),
                () -> assertEquals(TaskPrompts.shipped("better-axiom"), editor.text().getText(),
                        "the shipped prompt shown"));
    }
}

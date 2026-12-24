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

    /**
     * M35 (1.160.0): Save, Discard and Reset were enabled whatever there was to keep or undo.
     * Save and Discard wait for typed text, Reset for an edited prompt.
     */
    @Test
    void discardAndResetWaitForSomethingToUndo() {
        TaskEditor editor = editor();
        editor.choose("explain-row");
        String shipped = enabled(editor);
        editor.text().setText("One line: why.");
        String typed = enabled(editor);
        editor.save().doClick();
        String saved = enabled(editor);
        editor.text().setText("Another line.");
        editor.discard().doClick();
        String discarded = enabled(editor);
        yes = true;
        editor.reset().doClick();
        String reset = enabled(editor);
        assertAll(
                () -> assertEquals("", shipped, "OntoBoard's own prompt, nothing typed"),
                () -> assertEquals("Save Discard", typed, "typed on OntoBoard's own"),
                () -> assertEquals("Reset", saved, "saved: an edited prompt"),
                () -> assertEquals("Reset", discarded, "discarded: still the edited prompt"),
                () -> assertEquals("", reset, "reset: OntoBoard's own again"));
    }

    /** The page's buttons that are enabled, by name. */
    private static String enabled(TaskEditor editor) {
        StringBuilder names = new StringBuilder();
        for (javax.swing.JButton button : new javax.swing.JButton[] {editor.save(),
                editor.discard(), editor.reset()}) {
            if (button.isEnabled()) {
                names.append(names.length() == 0 ? "" : " ").append(button.getText());
            }
        }
        return names.toString();
    }

    /** E1 (I3): what was typed and not saved stays when the prompts are read again. */
    @Test
    void typedTextStaysWhenThePromptsAreReadAgain() {
        TaskEditor editor = editor();
        editor.choose("explain-row");
        editor.text().setText("Typed, not saved.");
        editor.reload();
        assertAll(
                () -> assertEquals("Typed, not saved.", editor.text().getText()),
                () -> assertFalse(library.isEdited("explain-row"), "and not saved"));
    }

    /** E1 (I3): another task shown keeps the typed text aside; Discard drops it. */
    @Test
    void aDraftWaitsWhileAnotherTaskIsShown() {
        TaskEditor editor = editor();
        editor.choose("explain-row");
        editor.text().setText("My own words.");
        editor.choose("better-axiom");
        String other = editor.text().getText();
        editor.choose("explain-row");
        String back = editor.text().getText();
        editor.discard().doClick();
        assertAll(
                () -> assertEquals(TaskPrompts.shipped("better-axiom"), other,
                        "the other task's own prompt"),
                () -> assertEquals("My own words.", back, "the typed text back"),
                () -> assertEquals(TaskPrompts.shipped("explain-row"), editor.text().getText(),
                        "Discard drops it"),
                () -> assertFalse(library.isEdited("explain-row"), "never saved"));
    }
}

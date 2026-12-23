package de.fizkarlsruhe.ise.ontoboard.assistant.tasks;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.assistant.host.AssistantPreferences;
import de.fizkarlsruhe.ise.ontoboard.assistant.host.FakePreferences;
import de.fizkarlsruhe.ise.ontoboard.assistant.project.ProjectFolder;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A task's prompt edited and reset (1.159.0, Phase 2): kept beside the ontology, in
 * {@code assistant/tasks/}, so a team shares it through git, or in Protégé's preferences while
 * the ontology has no file - the store the roles have.
 */
class TaskLibraryTest {

    @TempDir
    File dir;

    private ProjectFolder project() {
        return ProjectFolder.of(new File(dir, "pizza-edit.owl"));
    }

    /** An edit is used, is kept in the project's folder, and a library made later reads it. */
    @Test
    void anEditedPromptInTheProjectIsUsed() throws IOException {
        TaskLibrary library = new TaskLibrary(project().tasks(Collections::<String>emptyList));
        library.edit("explain-result", "Say only what failed.");
        File kept = new File(new File(new File(dir, "assistant"), "tasks"), "explain-result.md");
        assertAll(
                () -> assertEquals("Say only what failed.", library.text("explain-result")),
                () -> assertTrue(library.isEdited("explain-result"), "edited"),
                () -> assertTrue(kept.isFile(), "kept in " + kept),
                () -> assertEquals("Say only what failed.", kept.isFile() ? new String(
                        Files.readAllBytes(kept.toPath()), StandardCharsets.UTF_8) : null),
                () -> assertEquals("Say only what failed.", new TaskLibrary(project().tasks(
                        Collections::<String>emptyList)).text("explain-result"),
                        "read by a library made later"),
                () -> assertEquals(TaskPrompts.shipped("explain-row"), library.text("explain-row"),
                        "a task not edited keeps its shipped prompt"));
    }

    /** Reset brings the shipped prompt back, and the file goes. */
    @Test
    void resetBringsTheShippedOneBack() throws IOException {
        TaskLibrary library = new TaskLibrary(project().tasks(Collections::<String>emptyList));
        library.edit("better-axiom", "Shorter, please: {axiom}");
        library.reset("better-axiom");
        assertAll(
                () -> assertEquals(TaskPrompts.shipped("better-axiom"),
                        library.text("better-axiom")),
                () -> assertFalse(library.isEdited("better-axiom"), "not edited"),
                () -> assertFalse(new File(new File(new File(dir, "assistant"), "tasks"),
                        "better-axiom.md").exists(), "the file is gone"));
    }

    /** Without a project, the edit is kept in Protégé's preferences, apart from the roles. */
    @Test
    void withoutAFileTheEditIsKeptInThePreferences() throws IOException {
        AssistantPreferences preferences = new AssistantPreferences(new FakePreferences());
        new TaskLibrary(preferences.tasks()).edit("explain-row", "One line: why.");
        assertAll(
                () -> assertEquals("One line: why.", new TaskLibrary(preferences.tasks())
                        .text("explain-row"), "read back"),
                () -> assertTrue(preferences.roles().load().isEmpty(), "no role was written"));
    }
}

package de.fizkarlsruhe.ise.ontoboard.assistant.tasks;

import de.fizkarlsruhe.ise.ontoboard.assistant.roles.RoleStore;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The task prompts a project or a person uses (1.159.0, Phase 2): each one edited, or shipped.
 * Kept in the store roles have: files in the project's {@code assistant/tasks/}, shared through
 * git, or Protégé's preferences while the ontology has no file.
 */
public final class TaskLibrary {

    private final RoleStore store;

    /** Over {@code store}, the store roles have; null for the shipped prompts alone. */
    public TaskLibrary(RoleStore store) {
        this.store = store;
    }

    /** The shipped prompts, edited nowhere. */
    public static TaskLibrary shipped() {
        return new TaskLibrary(null);
    }

    /** Task {@code id}'s prompt: edited, or shipped. */
    public String text(String id) {
        String edited = edited(id);
        return edited != null ? edited : TaskPrompts.shipped(id);
    }

    /** Whether task {@code id}'s prompt is edited. */
    public boolean isEdited(String id) {
        return edited(id) != null;
    }

    /**
     * Keeps {@code text} as task {@code id}'s prompt. The shipped text itself is no edit: kept,
     * the prompt would no longer follow a later OntoBoard's.
     *
     * @throws IOException where it cannot be kept, or there is nowhere to keep it
     */
    public void edit(String id, String text) throws IOException {
        String shipped = TaskPrompts.shipped(id);
        if (shipped == null) {
            throw new IllegalArgumentException("OntoBoard has no task " + id);
        }
        if (store == null) {
            throw new IOException("There is nowhere to keep an edited prompt.");
        }
        String kept = normalised(text == null ? "" : text);
        if (kept.trim().isEmpty() || kept.equals(shipped)) {
            store.remove(id);
        } else {
            store.save(id, kept);
        }
    }

    /** Brings the shipped prompt of task {@code id} back. */
    public void reset(String id) throws IOException {
        if (store != null) {
            store.remove(id);
        }
    }

    /** The edit kept for task {@code id}, or null: none, or one that cannot be read. */
    private String edited(String id) {
        if (store == null || TaskPrompts.shipped(id) == null) {
            return null;
        }
        try {
            String text = store.load().get(id);
            return text == null || text.trim().isEmpty() ? null : normalised(text);
        } catch (IOException unreadable) {
            return null;
        }
    }

    /** Line ends as LF, and no newline at the end: as a shipped prompt is read. */
    static String normalised(String text) {
        String lf = text.replace("\r\n", "\n");
        int end = lf.length();
        while (end > 0 && lf.charAt(end - 1) == '\n') {
            end--;
        }
        return lf.substring(0, end);
    }

    /** Task {@code id}'s prompt, given these names and values in turn. */
    public String ask(String id, String... namesAndValues) {
        Map<String, String> values = new LinkedHashMap<String, String>();
        for (int i = 0; i + 1 < namesAndValues.length; i += 2) {
            values.put(namesAndValues[i], namesAndValues[i + 1]);
        }
        String prompt = text(id);
        String request = TaskPrompts.render(prompt, values);
        TaskUses.remember(request, new TaskUse(id, TaskPrompts.hash(prompt), isEdited(id)));
        return request;
    }
}

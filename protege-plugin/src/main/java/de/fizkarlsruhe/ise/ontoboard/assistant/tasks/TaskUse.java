package de.fizkarlsruhe.ise.ontoboard.assistant.tasks;

/**
 * Which task's prompt made a request (1.159.0, Phase 2): the task, a short hash of the prompt's
 * text, and whether that text was edited. Shown in "What is sent", and recorded with the turn
 * and its decisions, so a row can be traced to the words that asked for it.
 */
public final class TaskUse {

    private final String id;
    private final String hash;
    private final boolean edited;
    private final boolean editedBeforeSending;

    public TaskUse(String id, String hash, boolean edited) {
        this(id, hash, edited, false);
    }

    private TaskUse(String id, String hash, boolean edited, boolean editedBeforeSending) {
        this.id = id;
        this.hash = hash;
        this.edited = edited;
        this.editedBeforeSending = editedBeforeSending;
    }

    /**
     * The same task, its question edited in the box before Send (1.160.0, M31): still the task's,
     * though no longer the prompt's words alone.
     */
    public TaskUse editedBeforeSending() {
        return new TaskUse(id, hash, edited, true);
    }

    /** Whether the question was edited in the box before it was sent (1.160.0, M31). */
    public boolean isEditedBeforeSending() {
        return editedBeforeSending;
    }

    public String getId() {
        return id;
    }

    public String getHash() {
        return hash;
    }

    public boolean isEdited() {
        return edited;
    }

    /**
     * "Suggest a definition, edited (a1b2c3d4)", or "..., OntoBoard's own (...)"; then ", edited
     * before sending" when it was.
     */
    public String describe() {
        return TaskPrompts.name(id) + ", " + (edited ? "edited" : "OntoBoard's own") + " (" + hash
                + ")" + (editedBeforeSending ? ", edited before sending" : "");
    }

    /**
     * As a decision's row records it: "suggest-definition@a1b2c3d4", or "... edited before
     * sending".
     */
    public String record() {
        return id + "@" + hash + (editedBeforeSending ? " edited before sending" : "");
    }

    @Override
    public String toString() {
        return id + "@" + hash + (edited ? " edited" : "")
                + (editedBeforeSending ? ", edited before sending" : "");
    }
}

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

    public TaskUse(String id, String hash, boolean edited) {
        this.id = id;
        this.hash = hash;
        this.edited = edited;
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

    /** "Suggest a definition, edited (a1b2c3d4)", or "..., OntoBoard's own (...)". */
    public String describe() {
        return TaskPrompts.name(id) + ", " + (edited ? "edited" : "OntoBoard's own") + " (" + hash
                + ")";
    }

    /** As a decision's row records it: "suggest-definition@a1b2c3d4". */
    public String record() {
        return id + "@" + hash;
    }

    @Override
    public String toString() {
        return record() + (edited ? " edited" : "");
    }
}

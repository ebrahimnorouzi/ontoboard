package de.fizkarlsruhe.ise.ontoboard.assistant.tasks;

/** The requests the task prompts made lately, known by their text (1.159.0, Phase 2). */
public final class TaskUses {

    /** How many requests are remembered: a question waits in the box at most one at a time. */
    private static final int KEPT = 64;

    private static final java.util.Map<String, TaskUse> MADE =
            new java.util.LinkedHashMap<String, TaskUse>() {
                private static final long serialVersionUID = 1L;

                @Override
                protected boolean removeEldestEntry(java.util.Map.Entry<String, TaskUse> eldest) {
                    return size() > KEPT;
                }
            };

    private TaskUses() {
    }

    /** Remembers that {@code request} was made by {@code use}. */
    static void remember(String request, TaskUse use) {
        if (request == null || use == null) {
            return;
        }
        synchronized (MADE) {
            MADE.remove(request);
            MADE.put(request, use);
        }
    }

    /**
     * The task whose prompt made {@code request}, or null: the person's own words. Known by the
     * text, so a request is told by what is sent, wherever it was made - the column, a result's
     * dialog - and however long it waited in the box.
     */
    public static TaskUse of(String request) {
        if (request == null) {
            return null;
        }
        synchronized (MADE) {
            return MADE.get(request);
        }
    }

    /** {@code described} - what is sent - under a line naming the task's prompt, if a task's. */
    public static String headed(String request, String described) {
        TaskUse use = of(request);
        return use == null ? described : "Task prompt: " + use.describe() + "\n\n" + described;
    }
}

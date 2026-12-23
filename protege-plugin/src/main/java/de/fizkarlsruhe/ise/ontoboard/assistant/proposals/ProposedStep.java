package de.fizkarlsruhe.ise.ontoboard.assistant.proposals;

/**
 * A step card's step (1.159.0, C6): the id the answer wrote and, once checked, the step OntoBoard
 * offered under that id - its title, what OntoBoard saw, and the action its button runs. The
 * assistant chooses among the steps it was sent; a step it names itself is refused.
 */
public final class ProposedStep {

    static final ProposedStep NONE = new ProposedStep(null, null, null, null, null);

    private final String id;
    private final String title;
    private final String words;
    private final String action;
    private final String actionLabel;

    ProposedStep(String id, String title, String words, String action, String actionLabel) {
        this.id = id;
        this.title = title;
        this.words = words;
        this.action = action;
        this.actionLabel = actionLabel;
    }

    /**
     * A step OntoBoard offers the assistant: its id, title and words, and the action its button
     * runs with that button's label; a null action for a step with nothing to run.
     */
    public static ProposedStep offered(String id, String title, String words, String action,
            String actionLabel) {
        return new ProposedStep(id, title, words, action, actionLabel);
    }

    /** The step's id: as the answer wrote it, or as OntoBoard offered it. */
    public String getId() {
        return id;
    }

    /** The step's title, once checked; null before. */
    public String getTitle() {
        return title;
    }

    /** What OntoBoard saw, once checked; null before. */
    public String getWords() {
        return words;
    }

    /**
     * What runs it, once checked: a menu item's class, one of the guide's own, or "select " and a
     * term's IRI; null before, and for a step with nothing to run.
     */
    public String getAction() {
        return action;
    }

    /** The label of the button that runs it, as OntoBoard's menu words it; null before. */
    public String getActionLabel() {
        return actionLabel;
    }

    /** Whether it is one OntoBoard offered: it carries its title and what runs it. */
    public boolean isOffered() {
        return title != null;
    }

    ProposedStep checked(ProposedStep offered) {
        return offered;
    }
}

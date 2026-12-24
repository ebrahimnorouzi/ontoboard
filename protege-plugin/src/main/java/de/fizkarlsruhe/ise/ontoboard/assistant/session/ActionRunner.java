package de.fizkarlsruhe.ise.ontoboard.assistant.session;

/**
 * What runs an accepted step card's action (1.159.0, C6): the view's own menu items, as
 * OntoBoard's guide runs a step. None in a test, where a stand-in records what it was asked.
 */
public interface ActionRunner {

    /**
     * Runs one step's action: a menu item's class name, one of the guide's own ("requirements",
     * "board", "tests"), "select " and a term's IRI, or "tests " and a competency question's
     * words (1.160.0, M18).
     *
     * @return null when it ran; otherwise why not, in words a person can act on
     */
    String run(String action);
}

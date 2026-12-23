package de.fizkarlsruhe.ise.ontoboard.assistant.session;

/**
 * Offers to open the OntoBoard Sheets tab (1.159.0, C5): a sheet card is accepted only in the
 * sheet editor, and none is open.
 */
public interface SheetOpener {

    /**
     * Asks the person whether to open the Sheets tab, saying why, and opens it - selected - if
     * they agree.
     *
     * @return whether it is open now
     */
    boolean offerToOpen(String why);
}

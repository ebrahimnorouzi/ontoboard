package de.fizkarlsruhe.ise.ontoboard.assistant.host;

/**
 * What came of a question handed to the assistant's column from elsewhere - a result's dialog,
 * the Sheets tab (1.160.0, M26): sent, or waiting in the column's question box, and why. The
 * place that asked says it as it is: "Asked the assistant" was said of a question that waited.
 */
public enum Asked {
    /** Sent: the answer comes in the column. */
    SENT,
    /** Waits in the box: no model is set up. */
    WAITS_NO_MODEL,
    /** Waits in the box until the answer still coming has finished. */
    WAITS_ANSWER_COMING,
    /** Waits in the box: it was not sent, and the column says why. */
    WAITS_DECLINED,
    /** Waits for the window's Assistant column, which is being placed. */
    WAITS_FOR_COLUMN
}

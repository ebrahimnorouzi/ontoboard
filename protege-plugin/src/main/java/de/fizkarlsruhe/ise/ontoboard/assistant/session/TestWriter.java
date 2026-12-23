package de.fizkarlsruhe.ise.ontoboard.assistant.session;

import java.io.IOException;

/**
 * Writes a test card's file in the project (1.159.0, C4): a card whose change is a file, not an
 * ontology change, so it has an Undo of its own. Implemented where the project is known.
 */
public interface TestWriter {

    /** What a write did. */
    final class Written {
        private final String path;
        private final String message;

        public Written(String path, String message) {
            this.path = path;
            this.message = message;
        }

        /** The file, from the project's folder: {@code src/sparql/<name>.rq}. */
        public String getPath() {
            return path;
        }

        /** What was done, for the person: the file, and the rule that asks it in ODK. */
        public String getMessage() {
            return message;
        }
    }

    /** Writes {@code text} as the project's test for {@code question}. */
    Written write(String question, String text) throws IOException;

    /** The text of the project's file at {@code path}, or null when there is none. */
    String textAt(String path);

    /** Removes the project's file at {@code path}. */
    void remove(String path) throws IOException;
}

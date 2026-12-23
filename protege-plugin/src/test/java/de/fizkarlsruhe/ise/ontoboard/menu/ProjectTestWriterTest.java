package de.fizkarlsruhe.ise.ontoboard.menu;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.assistant.session.TestWriter;
import java.io.File;
import java.io.IOException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The assistant's test cards write as Write a test from a question... writes (1.159.0, C4): the
 * file in the project's src/sparql, and an Undo that removes it.
 */
class ProjectTestWriterTest {

    @TempDir
    File root;

    private static final String QUESTION = "Every kind of pizza has some topping";
    private static final String TEXT = "# " + QUESTION + "\nSELECT ?term WHERE { }\n";

    /** A project's test written, read back and removed, by its path from the project's folder. */
    @Test
    void aTestIsWrittenReadAndRemoved() throws IOException {
        new File(root, "src/ontology").mkdirs();
        TestWriter writer = new ProjectTestWriter(root, false);
        TestWriter.Written written = writer.write(QUESTION, TEXT);
        String path = written.getPath();
        String read = writer.textAt(path);
        writer.remove(path);
        assertAll(
                () -> assertEquals("src/sparql/every_kind_of_pizza_has_some_topping.rq", path),
                () -> assertTrue(written.getMessage().contains(path), written.getMessage()),
                () -> assertEquals(TEXT, read),
                () -> assertFalse(new File(root, path).exists(), "removed"),
                () -> assertNull(writer.textAt(path), "nothing there now"));
    }

    /** An ontology outside a project has no writer: the card says nothing can be written. */
    @Test
    void anOntologyOutsideAProjectHasNone() {
        assertNull(ProjectTestWriter.forOntologyFile(new File(root, "loose.owl")));
    }
}

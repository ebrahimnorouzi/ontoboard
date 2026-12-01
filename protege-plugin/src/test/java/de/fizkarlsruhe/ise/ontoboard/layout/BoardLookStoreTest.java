package de.fizkarlsruhe.ise.ontoboard.layout;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A2 (1.156.0): a teammate on OntoBoard 1.154.0 drops the project's board look. 1.154.0 reads the
 * board's file, knows no "look" and writes the file again without it. So the look is written into a
 * file of its own as well, {@code <edit>.owl.ontoboard-look.json}, which 1.154.0 never touches, and
 * read from it when the board's file has none (N12).
 */
class BoardLookStoreTest {

    private static Map<String, String> look(String fill) {
        Map<String, String> look = new LinkedHashMap<String, String>();
        look.put("obClass.fill", fill);
        look.put("board.spacing", "roomy");
        return look;
    }

    private static void write(File file, String text) throws Exception {
        Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void theLookFileSitsBesideTheBoardsFile(@TempDir Path dir) {
        File sidecar = CanvasLayoutStore.sidecarFor(dir.resolve("egg-edit.owl").toFile());

        assertEquals("egg-edit.owl.ontoboard-look.json", BoardLookStore.fileFor(sidecar).getName());
        assertEquals(sidecar.getParentFile(), BoardLookStore.fileFor(sidecar).getParentFile());
    }

    @Test
    void aSidecarSavedBy1154GetsItsLookBackFromTheLookFile(@TempDir Path dir) throws Exception {
        File ontology = dir.resolve("egg-edit.owl").toFile();
        File sidecar = CanvasLayoutStore.sidecarFor(ontology);
        // As 1.154.0 writes it: version 1, and no "look".
        write(sidecar, "{\n  \"version\" : 1\n}\n");
        BoardLookStore.write(BoardLookStore.fileFor(sidecar), look("#FFEEDD"));

        assertEquals(look("#FFEEDD"), CanvasLayoutStore.load(ontology).look);
    }

    @Test
    void theSidecarsLookWinsWhenBothHaveOne(@TempDir Path dir) throws Exception {
        File ontology = dir.resolve("egg-edit.owl").toFile();
        File sidecar = CanvasLayoutStore.sidecarFor(ontology);
        write(sidecar, "{\n  \"version\" : 1,\n  \"look\" : {\n    \"obClass.fill\" : \"#AA0000\"\n"
                + "  }\n}\n");
        BoardLookStore.write(BoardLookStore.fileFor(sidecar), look("#00BB00"));

        assertEquals("#AA0000", CanvasLayoutStore.load(ontology).look.get("obClass.fill"));
    }

    @Test
    void boardSettingsWritesBoth(@TempDir Path dir) throws Exception {
        File ontology = dir.resolve("egg-edit.owl").toFile();
        CanvasLayout layout = new CanvasLayout();
        layout.look = look("#FFEEDD");

        CanvasLayoutStore.save(ontology, layout);

        File sidecar = CanvasLayoutStore.sidecarFor(ontology);
        String json = new String(Files.readAllBytes(sidecar.toPath()), StandardCharsets.UTF_8);
        assertTrue(json.contains("\"look\""), "the board's file, for 1.155.0 teammates: " + json);
        assertEquals(look("#FFEEDD"), BoardLookStore.read(BoardLookStore.fileFor(sidecar)));
    }

    /** A look taken back to the defaults leaves no look file, which would bring the old one back. */
    @Test
    void aClearedLookLeavesNoLookFile(@TempDir Path dir) throws Exception {
        File ontology = dir.resolve("egg-edit.owl").toFile();
        CanvasLayout layout = new CanvasLayout();
        layout.look = look("#FFEEDD");
        CanvasLayoutStore.save(ontology, layout);
        layout.look = null;

        CanvasLayoutStore.save(ontology, layout);

        File lookFile = BoardLookStore.fileFor(CanvasLayoutStore.sidecarFor(ontology));
        assertFalse(lookFile.exists(), lookFile + " is still there");
        assertNull(CanvasLayoutStore.load(ontology).look);
        assertTrue(BoardLookStore.read(lookFile).isEmpty(), "no file reads as no look");
    }
}

package de.fizkarlsruhe.ise.ontoboard.layout;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CanvasLayoutStoreTest {

    @Test
    void sidecarNameAppendsToTheFullOntologyFileName(@TempDir Path dir) {
        File ontology = dir.resolve("myont-edit.owl").toFile();
        assertEquals("myont-edit.owl.ontoboard.json",
                CanvasLayoutStore.sidecarFor(ontology).getName());
    }

    @Test
    void missingSidecarYieldsAnEmptyLayoutRatherThanFailing(@TempDir Path dir) {
        CanvasLayout layout = CanvasLayoutStore.load(dir.resolve("absent.owl").toFile());
        assertEquals(CanvasLayout.CURRENT_VERSION, layout.version);
        assertTrue(layout.onCanvas.isEmpty());
        assertTrue(layout.nodes.isEmpty());
    }

    @Test
    void roundTripsAllPresentationState(@TempDir Path dir) {
        File ontology = dir.resolve("round.owl").toFile();

        CanvasLayout original = new CanvasLayout();
        original.ontologyIri = "http://example.org/tiny";
        original.onCanvas.add("http://example.org/tiny#Person");
        original.nodes.put("http://example.org/tiny#Person", new CanvasLayout.NodeLayout(120, 40));
        original.prefixColors.put("ex", "#4A90D9");

        CanvasLayoutStore.save(ontology, original);
        CanvasLayout reloaded = CanvasLayoutStore.load(ontology);

        assertEquals("http://example.org/tiny", reloaded.ontologyIri);
        assertEquals(1, reloaded.onCanvas.size());
        assertEquals("http://example.org/tiny#Person", reloaded.onCanvas.get(0));
        assertEquals(120.0, reloaded.nodes.get("http://example.org/tiny#Person").x);
        assertEquals(40.0, reloaded.nodes.get("http://example.org/tiny#Person").y);
        assertEquals("#4A90D9", reloaded.prefixColors.get("ex"));
    }

    /**
     * A namespace's fill somebody chose is kept with the board (1.157.0, H6); a board with none
     * writes none, so its file stays as 1.156.0 wrote it.
     */
    @Test
    void prefixFillsAreSavedAndRead(@TempDir Path dir) throws Exception {
        File ontology = dir.resolve("fills.owl").toFile();
        CanvasLayout plain = new CanvasLayout();
        CanvasLayoutStore.save(ontology, plain);
        String written = new String(Files.readAllBytes(CanvasLayoutStore.sidecarFor(ontology).toPath()),
                StandardCharsets.UTF_8);
        assertTrue(!written.contains("prefixFills"), written);

        CanvasLayout filled = new CanvasLayout();
        filled.prefixFills.put("http://example.org/pizza#", "#FFEEDD");
        CanvasLayoutStore.save(ontology, filled);

        assertEquals("#FFEEDD", CanvasLayoutStore.load(ontology).prefixFills
                .get("http://example.org/pizza#"));
    }

    /**
     * A board before 1.159.0 kept a namespace colour, and perhaps a fill, under each class
     * expression's id and each literal's (N3). They are dropped when the board's file is read, so
     * they are never written again; a namespace's stay.
     */
    @Test
    void oldDerivedKeysAreDroppedWhenRead(@TempDir Path dir) throws Exception {
        File ontology = dir.resolve("old.owl").toFile();
        Files.write(CanvasLayoutStore.sidecarFor(ontology).toPath(), ("{\"version\":"
                + CanvasLayout.CURRENT_VERSION + ",\"prefixColors\":{"
                + "\"http://example.org/pizza#\":\"#2B7FD4\",\"exp|5f845e39cdaa\":\"#3B4652\","
                + "\"lit|\\\"3\\\"\":\"#7B3FA0\"},\"prefixFills\":{"
                + "\"exp|5f845e39cdaa\":\"#FFEEDD\",\"http://example.org/pizza#\":\"#EEDDCC\"}}")
                .getBytes(StandardCharsets.UTF_8));

        CanvasLayout read = CanvasLayoutStore.load(ontology);
        assertEquals(java.util.Collections.singleton("http://example.org/pizza#"),
                read.prefixColors.keySet());
        assertEquals(java.util.Collections.singleton("http://example.org/pizza#"),
                read.prefixFills.keySet());

        CanvasLayoutStore.save(ontology, read);
        String written = new String(Files.readAllBytes(CanvasLayoutStore.sidecarFor(ontology).toPath()),
                StandardCharsets.UTF_8);
        assertFalse(written.contains("exp|") || written.contains("lit|"), written);
    }

    /** A label's place somebody chose is kept with the board, its ends with it (1.157.0, H6). */
    @Test
    void labelsAreSavedAndRead(@TempDir Path dir) {
        File ontology = dir.resolve("labels.owl").toFile();
        CanvasLayout board = new CanvasLayout();
        CanvasLayout.LabelLayout place = new CanvasLayout.LabelLayout();
        place.x = 240;
        place.y = 130;
        place.ends = new double[] {40, 40, 160, 60, 440, 40, 160, 60};
        board.labels.put("rel|1", place);

        CanvasLayoutStore.save(ontology, board);
        CanvasLayout.LabelLayout read = CanvasLayoutStore.load(ontology).labels.get("rel|1");

        assertEquals(240.0, read.x);
        assertEquals(130.0, read.y);
        assertTrue(java.util.Arrays.equals(place.ends, read.ends));
    }

    /** A board with no label moved writes no labels, and a file without them reads as before. */
    @Test
    void aBoardFileWithoutLabelsReadsAsBefore(@TempDir Path dir) throws Exception {
        File ontology = dir.resolve("plain.owl").toFile();
        CanvasLayoutStore.save(ontology, new CanvasLayout());
        String written = new String(Files.readAllBytes(CanvasLayoutStore.sidecarFor(ontology).toPath()),
                StandardCharsets.UTF_8);

        assertTrue(!written.contains("labels"), written);
        assertTrue(CanvasLayoutStore.load(ontology).labels.isEmpty());
    }

    /**
     * Jackson is embedded via robot-core, not imported from Protege (see Global
     * Constraints). If Embed-Transitive is ever dropped, this fails with
     * NoClassDefFoundError rather than the sidecar silently breaking at runtime.
     */
    @Test
    void jacksonIsActuallyReachableOnTheClasspath() {
        assertEquals("com.fasterxml.jackson.databind.ObjectMapper",
                com.fasterxml.jackson.databind.ObjectMapper.class.getName());
    }

    @Test
    void unknownVersionFailsLoudlyInsteadOfSilentlyLosingLayout(@TempDir Path dir) throws Exception {
        File ontology = dir.resolve("future.owl").toFile();
        Files.write(CanvasLayoutStore.sidecarFor(ontology).toPath(),
                "{\"version\":999}".getBytes(StandardCharsets.UTF_8));

        assertThrows(UnsupportedLayoutVersionException.class,
                () -> CanvasLayoutStore.load(ontology));
    }
}

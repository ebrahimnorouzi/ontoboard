package de.fizkarlsruhe.ise.ontoboard.layout;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;

/** Reads and writes the {@code <ontology-file-name>.ontoboard.json} sidecar. */
public final class CanvasLayoutStore {

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .enable(SerializationFeature.INDENT_OUTPUT)
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);

    private CanvasLayoutStore() {
    }

    /** {@code myont-edit.owl} to {@code myont-edit.owl.ontoboard.json}. */
    public static File sidecarFor(File ontologyFile) {
        return new File(ontologyFile.getParentFile(), ontologyFile.getName() + ".ontoboard.json");
    }

    /** Returns an empty layout when no sidecar exists; that is a normal first run, not an error. */
    public static CanvasLayout load(File ontologyFile) {
        File sidecar = sidecarFor(ontologyFile);
        if (!sidecar.isFile()) {
            return new CanvasLayout();
        }
        CanvasLayout layout;
        try {
            layout = MAPPER.readValue(sidecar, CanvasLayout.class);
        } catch (IOException e) {
            throw new UncheckedIOException("could not read " + sidecar, e);
        }
        if (layout.version != CanvasLayout.CURRENT_VERSION) {
            throw new UnsupportedLayoutVersionException(sidecar, layout.version);
        }
        // N3 (1.159.0): a board before 1.159.0 kept a namespace colour - and a fill, once Board
        // settings had listed one - under each class expression's id and each literal's. Dropped
        // here, they are never written again.
        if (layout.prefixColors != null) {
            layout.prefixColors.keySet().removeIf(CanvasLayout::namesNoTerm);
        }
        if (layout.prefixFills != null) {
            layout.prefixFills.keySet().removeIf(CanvasLayout::namesNoTerm);
        }
        // A2 (1.156.0): a board's file without a look - as OntoBoard 1.154.0 writes it - takes the
        // look from the look file beside it. The board's file wins when it has one.
        if (layout.look == null || layout.look.isEmpty()) {
            java.util.Map<String, String> kept = BoardLookStore.read(BoardLookStore.fileFor(sidecar));
            if (!kept.isEmpty()) {
                layout.look = kept;
            }
        }
        return layout;
    }

    /**
     * Writes the board's file, and the look into a file of its own as well (A2, 1.156.0), so that
     * a teammate on 1.154.0, who writes the board's file without it, does not take it away.
     */
    public static void save(File ontologyFile, CanvasLayout layout) {
        File sidecar = sidecarFor(ontologyFile);
        try {
            MAPPER.writeValue(sidecar, layout);
        } catch (IOException e) {
            throw new UncheckedIOException("could not write " + sidecar, e);
        }
        BoardLookStore.write(BoardLookStore.fileFor(sidecar), layout.look);
    }
}

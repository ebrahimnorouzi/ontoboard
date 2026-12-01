package de.fizkarlsruhe.ise.ontoboard.layout;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The project's board look in a file of its own, {@code <edit>.owl.ontoboard-look.json}, beside the
 * board's file (A2, 1.156.0).
 *
 * <p>A teammate on OntoBoard 1.154.0 reads the board's file, knows no {@code look} - its reader
 * passes over what it does not know - and writes the file again without it: the project's board
 * settings were gone for everybody at the next commit. This file 1.154.0 never touches. The look
 * is written into both, and read from this one only when the board's file has none, which is what
 * 1.154.0 leaves (N12).
 */
public final class BoardLookStore {

    /** As {@link CanvasLayoutStore}'s: indented, and what it does not know is passed over. */
    private static final ObjectMapper MAPPER = new ObjectMapper()
            .enable(SerializationFeature.INDENT_OUTPUT)
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);

    private static final String BOARD = ".ontoboard.json";

    private BoardLookStore() {
    }

    /** {@code egg-edit.owl.ontoboard.json} to {@code egg-edit.owl.ontoboard-look.json}. */
    public static File fileFor(File sidecar) {
        String name = sidecar.getName();
        String base = name.endsWith(BOARD) ? name.substring(0, name.length() - BOARD.length())
                : name;
        return new File(sidecar.getParentFile(), base + ".ontoboard-look.json");
    }

    /**
     * The look the file holds: empty when there is no file, or it cannot be read - the board's
     * own file is the one that counts, and a broken copy beside it must not cost the board.
     */
    public static Map<String, String> read(File lookFile) {
        if (lookFile == null || !lookFile.isFile()) {
            return new LinkedHashMap<String, String>();
        }
        try {
            Map<String, String> read = MAPPER.readValue(lookFile,
                    new TypeReference<LinkedHashMap<String, String>>() { });
            return read == null ? new LinkedHashMap<String, String>() : read;
        } catch (IOException | RuntimeException unreadable) {
            return new LinkedHashMap<String, String>();
        }
    }

    /**
     * Writes the look; an empty one removes the file, so that a look taken back to the defaults
     * does not come back from it.
     */
    public static void write(File lookFile, Map<String, String> look) {
        if (look == null || look.isEmpty()) {
            if (lookFile.exists() && !lookFile.delete()) {
                throw new UncheckedIOException(new IOException("could not remove " + lookFile));
            }
            return;
        }
        try {
            MAPPER.writeValue(lookFile, look);
        } catch (IOException e) {
            throw new UncheckedIOException("could not write " + lookFile, e);
        }
    }
}

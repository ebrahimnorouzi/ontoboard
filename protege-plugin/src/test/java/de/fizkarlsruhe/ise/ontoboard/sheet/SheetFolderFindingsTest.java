package de.fizkarlsruhe.ise.ontoboard.sheet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * 1.160.0, F3 (Claude in a probe): What next? read the sheets' findings only from an open Sheets
 * editor, so before the tab had been shown it told Claude there were none, while the sheets had
 * 180. Read from the files, the counts are the editor's own.
 */
class SheetFolderFindingsTest {

    @TempDir
    File root;

    /** A doubled space and a placeholder: marked with or without an ontology. */
    static final String MENU = "ID\tLabel\tComment\nID\tLABEL\tA rdfs:comment\n"
            + "ex:a\tAnchovy  pizza\tSalty.\nex:b\tBianca\tTODO\n";

    static final String CLEAN = "ID\tLabel\nID\tLABEL\nex:c\tCalzone\n";

    private File write(String path, String text) throws IOException {
        File file = new File(root, path);
        file.getParentFile().mkdirs();
        Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
        return file;
    }

    @Test
    void countsAsTheEditorDoes() throws IOException {
        File folder = write("src/templates/menu.tsv", MENU).getParentFile();
        write("src/templates/clean.tsv", CLEAN);

        SheetFolderFindings read = SheetFolderFindings.read(folder, null);
        int editors = SheetBook.open(folder).against(null, "the open ontology").audit("menu")
                .size();

        assertTrue(editors > 0, "the sheet has findings");
        assertEquals(Collections.singletonMap("menu", editors), read.getBySheet());
        assertTrue(read.getUnreadable().isEmpty(), "unread: " + read.getUnreadable());
    }

    /** The folder the Sheets tab would open for the edit file; none without an edit file. */
    @Test
    void theFolderIsTheOneTheEditorOpens() throws IOException {
        File edit = write("src/ontology/pizza-edit.owl", "x");
        File folder = write("src/templates/menu.tsv", MENU).getParentFile();

        assertEquals(folder.getAbsoluteFile(), SheetFolderFindings.folderOf(edit));
        assertNull(SheetFolderFindings.folderOf(null));
    }
}

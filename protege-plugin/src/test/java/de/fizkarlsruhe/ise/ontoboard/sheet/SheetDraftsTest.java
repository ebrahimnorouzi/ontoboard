package de.fizkarlsruhe.ise.ontoboard.sheet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A sheet's unsaved changes outlive Protégé's Exit (1.160.0, F3).
 *
 * <p>Protégé asks about unsaved ontologies when it quits and gives a plug-in no say, so until
 * 1.160.0 an edit in the Sheets tab that was not saved was simply gone. The editor now keeps a
 * draft of every unsaved sheet outside the project, and the next time the folder is opened it
 * offers the draft back. The sheet's own file is never written by any of this: closing a view is
 * not consent to save.
 */
class SheetDraftsTest {

    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final String ORIGINAL = "ID\tLabel\nID\tLABEL\nex:a\tanchovy\n";

    @TempDir
    File root;

    private File folder;
    private SheetDrafts drafts;

    @BeforeEach
    void aFolderWithOneSheet() throws Exception {
        folder = new File(root, "sheets");
        assertTrue(folder.mkdirs());
        write("pizza-extras.tsv", ORIGINAL);
        drafts = new SheetDrafts(new File(root, "store"));
    }

    @Test
    void anUnsavedEditOutlivesTheView() throws Exception {
        SheetBook book = SheetBook.open(folder);
        book.setCell("pizza-extras", 3, 2, "anchovies");

        drafts.keep(folder, book);

        assertEquals(ORIGINAL, read("pizza-extras.tsv"), "the sheet itself is never written");
        SheetBook again = SheetBook.open(folder);
        SheetDrafts.Draft draft = drafts.draftFor(folder);
        assertNotNull(draft, "the draft is there at the next open");
        assertEquals(Arrays.asList("pizza-extras"), draft.getSheets());
        assertTrue(draft.getChangedSince().isEmpty(), draft.getChangedSince().toString());
        assertTrue(draft.getGone().isEmpty(), draft.getGone().toString());
        assertTrue(draft.describe().contains("pizza-extras"), draft.describe());

        assertEquals(Arrays.asList("pizza-extras"), drafts.restore(draft, again));
        assertEquals("anchovies", again.cell("pizza-extras", 3, 2));
        assertTrue(again.isUnsaved(), "a restored change still has to be saved");
        assertTrue(again.canUndo(), "and taking it back is one Undo");
        again.undo();
        assertEquals("anchovy", again.cell("pizza-extras", 3, 2));
    }

    @Test
    void aDraftWhoseFileChangedSaysSo() throws Exception {
        SheetBook book = SheetBook.open(folder);
        book.setCell("pizza-extras", 3, 2, "anchovies");
        drafts.keep(folder, book);

        write("pizza-extras.tsv", ORIGINAL + "ex:b\tbasil\n");

        SheetDrafts.Draft draft = drafts.draftFor(folder);
        assertEquals(Arrays.asList("pizza-extras"), draft.getChangedSince());
        assertTrue(draft.describe().contains("changed"), draft.describe());
    }

    @Test
    void savingEverySheetRemovesTheDraft() throws Exception {
        SheetBook book = SheetBook.open(folder);
        book.setCell("pizza-extras", 3, 2, "anchovies");
        drafts.keep(folder, book);

        book.save("pizza-extras");
        drafts.keep(folder, book);

        assertNull(drafts.draftFor(folder), "nothing unsaved, nothing kept");
    }

    /**
     * Task 44 (1.160.0): a sheet taken back to its file keeps no draft. Undo leaves a sheet marked
     * unsaved, and the draft held the file's own words: the next open asked to restore changes
     * there were none of - seen in Protege after the Sheets tab's Undo of the assistant's row.
     */
    @Test
    void aSheetUndoneToItsFileKeepsNoDraft() throws Exception {
        SheetBook book = SheetBook.open(folder);
        book.setCell("pizza-extras", 3, 2, "anchovies");
        drafts.keep(folder, book);

        book.undo();
        drafts.keep(folder, book);

        assertNull(drafts.draftFor(folder), "the sheet is as its file is: nothing to keep");
    }

    @Test
    void discardRemovesTheDraft() throws Exception {
        SheetBook book = SheetBook.open(folder);
        book.setCell("pizza-extras", 3, 2, "anchovies");
        drafts.keep(folder, book);

        drafts.discard(folder);

        assertNull(drafts.draftFor(folder));
        assertEquals(ORIGINAL, read("pizza-extras.tsv"));
    }

    @Test
    void aDraftBelongsToItsFolder() throws Exception {
        File other = new File(root, "other");
        assertTrue(other.mkdirs());
        Files.write(new File(other, "pizza-extras.tsv").toPath(), ORIGINAL.getBytes(UTF8));
        SheetBook book = SheetBook.open(folder);
        book.setCell("pizza-extras", 3, 2, "anchovies");

        drafts.keep(folder, book);

        assertNull(drafts.draftFor(other), "a sheet of the same name elsewhere is another sheet");
        assertNotNull(drafts.draftFor(folder));
    }

    @Test
    void twoBooksOnOneFolderKeepOneDraft() throws Exception {
        SheetBook first = SheetBook.open(folder);
        SheetBook second = SheetBook.open(folder);
        first.setCell("pizza-extras", 3, 2, "anchovies");
        second.setCell("pizza-extras", 3, 2, "artichoke");

        drafts.keep(folder, first);
        drafts.keep(folder, second);

        SheetBook again = SheetBook.open(folder);
        drafts.restore(drafts.draftFor(folder), again);
        assertEquals("artichoke", again.cell("pizza-extras", 3, 2), "the latest keep wins");
    }

    @Test
    void aSheetWhoseFileIsGoneIsNamedNotRestored() throws Exception {
        SheetBook book = SheetBook.open(folder);
        book.setCell("pizza-extras", 3, 2, "anchovies");
        drafts.keep(folder, book);
        write("toppings.tsv", "ID\tLabel\nID\tLABEL\nex:t\ttomato\n");

        assertTrue(new File(folder, "pizza-extras.tsv").delete());

        SheetDrafts.Draft draft = drafts.draftFor(folder);
        assertEquals(Arrays.asList("pizza-extras"), draft.getGone());
        assertTrue(draft.describe().contains("no longer"), draft.describe());
        SheetBook again = SheetBook.open(folder);
        assertEquals(Collections.emptyList(), drafts.restore(draft, again));
        assertFalse(again.isUnsaved(), "the sheet added since opens as it is");
    }

    private void write(String name, String text) throws Exception {
        Files.write(new File(folder, name).toPath(), text.getBytes(UTF8));
    }

    private String read(String name) throws Exception {
        return new String(Files.readAllBytes(new File(folder, name).toPath()), UTF8);
    }
}

package de.fizkarlsruhe.ise.ontoboard.views;

import static de.fizkarlsruhe.ise.ontoboard.views.SuggestingEditorTest.onTheEventThread;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import de.fizkarlsruhe.ise.ontoboard.sheet.SheetBook;
import de.fizkarlsruhe.ise.ontoboard.sheet.SheetDrafts;
import java.awt.GraphicsEnvironment;
import java.io.File;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The Sheets tab keeps a draft of unsaved sheets and offers it back (1.160.0, F3).
 *
 * <p>Protégé's Exit asks only about ontologies; until 1.160.0 an unsaved sheet was lost there. The
 * editor now keeps a draft when its view is disposed (and a little after each edit), and the next
 * open of the same folder asks whether to put the changes back.
 */
class SheetEditorDraftsTest {

    private static final String ORIGINAL = "ID\tLabel\nID\tLABEL\nex:a\tanchovy\n";

    @TempDir
    File root;

    private File folder;
    private SheetDrafts drafts;

    @BeforeEach
    void aFolderWithOneSheet() throws Exception {
        folder = new File(root, "sheets");
        assertTrue(folder.mkdirs());
        Files.write(new File(folder, "pizza-extras.tsv").toPath(),
                ORIGINAL.getBytes(StandardCharsets.UTF_8));
        drafts = new SheetDrafts(new File(root, "store"));
    }

    @Test
    void disposingTheViewKeepsTheDraft() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "the editor needs a display");
        SheetBook book = SheetBook.open(folder);
        SheetEditorView view = opened(book, draft -> true);
        book.setCell("pizza-extras", 3, 2, "anchovies");

        onTheEventThread(() -> {
            Method dispose = SheetEditorView.class.getDeclaredMethod("disposeOWLView");
            dispose.setAccessible(true);
            try {
                dispose.invoke(view);
            } catch (InvocationTargetException outsideProtege) {
                // What follows the draft is Protégé's own listeners, which a view built without
                // Protégé does not have. The draft is kept first, so that nothing can stop it.
            }
            return null;
        });

        SheetDrafts.Draft draft = drafts.draftFor(folder);
        assertNotNull(draft, "the view's end keeps the draft");
        SheetBook again = SheetBook.open(folder);
        drafts.restore(draft, again);
        assertEquals("anchovies", again.cell("pizza-extras", 3, 2));
        assertEquals(ORIGINAL, new String(Files.readAllBytes(
                new File(folder, "pizza-extras.tsv").toPath()), StandardCharsets.UTF_8),
                "and the sheet's own file is not written");
    }

    @Test
    void openingAFolderWithADraftOffersIt() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "the editor needs a display");
        keptEdit();
        List<String> offered = new ArrayList<String>();
        SheetBook book = SheetBook.open(folder);

        SheetEditorView view = opened(book, draft -> {
            offered.add(draft.describe());
            return true;
        });

        assertEquals(1, offered.size(), "asked once");
        assertTrue(offered.get(0).contains("pizza-extras"), offered.get(0));
        assertEquals("anchovies", book.cell("pizza-extras", 3, 2));
        assertTrue(book.isUnsaved(), "restored changes are still to be saved");
        String status = onTheEventThread(view::statusText);
        assertTrue(status.contains("Restored"), status);
    }

    @Test
    void discardAtTheOfferRemovesTheDraft() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "the editor needs a display");
        keptEdit();
        SheetBook book = SheetBook.open(folder);

        opened(book, draft -> false);

        assertNull(drafts.draftFor(folder), "Discard means gone");
        assertEquals("anchovy", book.cell("pizza-extras", 3, 2));
        assertFalse(book.isUnsaved());
    }

    @Test
    void aStoreThatCannotBeWrittenIsSaidOnce() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "the editor needs a display");
        File notAFolder = new File(root, "store-file");
        Files.write(notAFolder.toPath(), "a file, not a folder".getBytes(StandardCharsets.UTF_8));
        drafts = new SheetDrafts(notAFolder);
        SheetBook book = SheetBook.open(folder);
        SheetEditorView view = opened(book, draft -> true);

        book.setCell("pizza-extras", 3, 2, "anchovies");
        String first = onTheEventThread(() -> {
            view.keepDraftNow();
            return view.statusText();
        });
        assertTrue(first.contains("cannot be kept"), first);

        String second = onTheEventThread(() -> {
            say(view, "Something else happened.");
            book.setCell("pizza-extras", 3, 2, "artichoke");
            view.keepDraftNow();
            return view.statusText();
        });
        assertFalse(second.contains("cannot be kept"), "said once, not after every edit: " + second);
        assertTrue(book.isUnsaved(), "editing goes on");
    }

    /** A draft kept from an earlier session: pizza-extras' row 3 changed and not saved. */
    private void keptEdit() throws Exception {
        SheetBook earlier = SheetBook.open(folder);
        earlier.setCell("pizza-extras", 3, 2, "anchovies");
        drafts.keep(folder, earlier);
    }

    /** The editor, built as Protégé builds it, told where drafts go, and given a book. */
    private SheetEditorView opened(SheetBook book, SheetEditorView.DraftOffer offer)
            throws Exception {
        return onTheEventThread(() -> {
            SheetEditorView view = new SheetEditorView();
            Method build = SheetEditorView.class.getDeclaredMethod("buildView");
            build.setAccessible(true);
            build.invoke(view);
            view.draftsWith(drafts, offer);
            view.open(book);
            return view;
        });
    }

    private static void say(SheetEditorView view, String text) throws Exception {
        Method say = SheetEditorView.class.getDeclaredMethod("say", String.class);
        say.setAccessible(true);
        say.invoke(view, text);
    }
}

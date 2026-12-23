package de.fizkarlsruhe.ise.ontoboard.views;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.assistant.session.SheetChange;
import de.fizkarlsruhe.ise.ontoboard.assistant.session.SheetEditing;
import de.fizkarlsruhe.ise.ontoboard.sheet.SheetBook;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * C5 (1.159.0): the assistant changes a sheet through the open sheet editor and nothing else. A
 * change goes into the editor's book - unsaved, one undo, shown - and never into the file; a cell
 * that changed after the assistant read it is left alone; and with no editor open, Accept says to
 * open the Sheets tab first.
 */
class SheetEditingTest {

    @TempDir
    File folder;

    private SheetBook book;
    private final List<String> told = new ArrayList<String>();
    private SheetEditing editing;

    @BeforeEach
    void open() throws Exception {
        write("pizzas.tsv", "ID\tLabel\tKind\tToppings\n"
                + "ID\tLABEL\tTYPE\tI 'has topping'\n"
                + "ex:margherita\tmargherita\tex:Pizza\tex:tomato\n"
                + "ex:odd\todd pizza\tex:Pizza\tnothing called this\n");
        write("toppings.tsv", "ID\tLabel\tKind\n"
                + "ID\tLABEL\tTYPE\n"
                + "ex:tomato\ttomato\tex:Topping\n");
        book = SheetBook.open(folder).against(SheetGraphPanelTest.pizzeria(),
                "the open ontology");
        editing = new SheetBookEditing(new SheetBookEditing.Editor() {
            @Override
            public SheetBook book() {
                return book;
            }

            @Override
            public String shownSheet() {
                return "pizzas";
            }

            @Override
            public List<Integer> selectedRows() {
                return Arrays.asList(4);
            }

            @Override
            public void changed(String sheet) {
                told.add(sheet);
            }
        });
    }

    @Test
    void theEditorIsTheOneThatWrites() throws Exception {
        byte[] file = Files.readAllBytes(pizzas());
        assertNull(SheetChange.set("pizzas", 4, "Toppings", "nothing called this", "ex:tomato")
                .apply(editing));
        assertEquals("ex:tomato", book.cell("pizzas", 4, 4));
        assertTrue(book.isUnsaved(), "unsaved, for the person to save or not");
        assertArrayEquals(file, Files.readAllBytes(pizzas()), "the file is not written");
        assertEquals(Arrays.asList("pizzas"), told, "the editor is told, to show it");
        assertTrue(editing.undoHint().contains("Undo"), editing.undoHint());
        book.undo();
        assertEquals("nothing called this", book.cell("pizzas", 4, 4), "one undo takes it back");
    }

    @Test
    void aCellChangedAfterTheAssistantReadItIsLeftAlone() {
        String refused = SheetChange.set("pizzas", 4, "Toppings", "what it held before",
                "ex:tomato").apply(editing);
        assertNotNull(refused, "refused");
        assertTrue(refused.contains("nothing called this"), refused);
        assertEquals("nothing called this", book.cell("pizzas", 4, 4));
        assertFalse(book.isUnsaved());
        assertTrue(told.isEmpty());
    }

    @Test
    void aCellWhereThereIsNoneIsRefused() {
        refused(SheetChange.set("pizzas", 4, "Crust", "", "thin"), "Crust");
        refused(SheetChange.set("salads", 3, "Label", "", "caesar"), "salads");
        refused(SheetChange.set("pizzas", 9, "Label", "", "x"), "9");
        refused(SheetChange.set("pizzas", 2, "Label", "LABEL", "x"), "heading");
        assertFalse(book.isUnsaved());
        assertTrue(told.isEmpty());
    }

    @Test
    void aNewRowIsOneChangeToUndo() {
        Map<String, String> cells = new LinkedHashMap<String, String>();
        cells.put("Label", "hawaii");
        cells.put("Kind", "ex:Pizza");
        assertNull(SheetChange.addRow("pizzas", cells).apply(editing));
        assertEquals(5, book.get("pizzas").getLastRow());
        assertEquals("", book.cell("pizzas", 5, 1),
                "S5: no identifier from the assistant, and this editor has none to give");
        assertEquals("hawaii", book.cell("pizzas", 5, 2));
        assertEquals("ex:Pizza", book.cell("pizzas", 5, 3));
        assertTrue(book.isUnsaved());
        assertEquals(Arrays.asList("pizzas"), told);
        book.undo();
        assertEquals(4, book.get("pizzas").getLastRow(), "one undo takes the whole row back");
    }

    @Test
    void aNewRowWithAColumnTheSheetLacksAddsNothing() {
        Map<String, String> cells = new LinkedHashMap<String, String>();
        cells.put("Label", "hawaii");
        cells.put("Crust", "thin");
        refused(SheetChange.addRow("pizzas", cells), "Crust");
        assertEquals(4, book.get("pizzas").getLastRow());
        assertFalse(book.isUnsaved());
    }

    @Test
    void itReadsTheSheetsAsTheEditorHasThem() {
        assertEquals(new HashSet<String>(Arrays.asList("pizzas", "toppings")),
                new HashSet<String>(editing.sheets()));
        assertEquals(Arrays.asList("ID", "Label", "Kind", "Toppings"),
                editing.headings("pizzas"));
        assertEquals("odd pizza", editing.cell("pizzas", 4, "Label"));
        assertEquals(Arrays.asList("ex:odd", "odd pizza", "ex:Pizza", "nothing called this"),
                editing.row("pizzas", 4));
        assertEquals(Arrays.asList("ID", "LABEL", "TYPE", "I 'has topping'"),
                editing.row("pizzas", 2), "the template");
        assertTrue(editing.row("pizzas", 9).isEmpty());
        assertTrue(editing.row("salads", 3).isEmpty());
        assertEquals("", editing.cell("pizzas", 4, "Crust"));
        assertEquals("pizzas", editing.shownSheet());
        assertEquals(Arrays.asList(4), editing.selectedRows());
    }

    @Test
    void theFindingsAreThoseOfTheRowsAsked() {
        List<SheetEditing.Finding> found = editing.findings("pizzas", Arrays.asList(4));
        assertEquals(1, found.size(), found.toString());
        assertEquals(4, found.get(0).getRow());
        assertEquals("Toppings", found.get(0).getHeading());
        assertFalse(found.get(0).getMessage().isEmpty());
        assertTrue(editing.findings("pizzas", Arrays.asList(3)).isEmpty());
    }

    @Test
    void withNoEditorOpenAcceptSaysToOpenIt() {
        assertEquals(SheetEditing.NONE_OPEN, SheetChange.set("pizzas", 4, "Toppings",
                "nothing called this", "ex:tomato").apply(null));
        assertEquals(SheetEditing.NONE_OPEN, SheetChange.addRow("pizzas",
                Collections.singletonMap("Label", "hawaii")).apply(null));
        assertTrue(SheetEditing.NONE_OPEN.contains("Sheets tab"), SheetEditing.NONE_OPEN);
        assertEquals("nothing called this", book.cell("pizzas", 4, 4));
        assertFalse(book.isUnsaved());
    }

    private void refused(SheetChange change, String naming) {
        String why = change.apply(editing);
        assertNotNull(why, "refused: " + naming);
        assertTrue(why.contains(naming), why);
    }

    private Path pizzas() {
        return new File(folder, "pizzas.tsv").toPath();
    }

    private void write(String name, String text) throws Exception {
        Files.write(new File(folder, name).toPath(), text.getBytes(StandardCharsets.UTF_8));
    }
}

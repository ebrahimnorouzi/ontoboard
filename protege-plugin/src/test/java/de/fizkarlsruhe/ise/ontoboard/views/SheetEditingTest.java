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
    private final List<String> takenBack = new ArrayList<String>();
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

            @Override
            public void takenBack(String what) {
                takenBack.add(what);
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

    /**
     * The Sheets tab's Undo of a card's change tells the assistant's column (1.160.0, M36): its
     * notice still said the change was made, and Undo had taken it back. A person's own change
     * undone tells it nothing.
     */
    @Test
    void undoOfACardsChangeTellsTheColumn() {
        assertNull(SheetChange.set("pizzas", 4, "Toppings", "nothing called this", "ex:tomato")
                .apply(editing));
        book.setCell("pizzas", 3, 2, "margherita classica");

        assertEquals("pizzas", ((SheetBookEditing) editing).undo());
        assertTrue(takenBack.isEmpty(), "the person's own change: " + takenBack);

        assertEquals("pizzas", ((SheetBookEditing) editing).undo());
        assertEquals(Arrays.asList("the assistant's change to row 4 of pizzas"), takenBack);
        assertEquals("nothing called this", book.cell("pizzas", 4, 4));

        assertEquals("", ((SheetBookEditing) editing).undo(), "nothing left to undo");
        assertEquals(1, takenBack.size(), takenBack.toString());
    }

    /**
     * A heading with a colon, split short by a card written without the space after it (1.160.0,
     * M22): "cell rdfs:label:hawaii" reads as "rdfs" holding "label:hawaii"; the sheet has a
     * column headed rdfs:label, so that is the cell meant, and it holds "hawaii".
     */
    @Test
    void aHeadingWithAColonSplitShortIsFound() throws Exception {
        write("labels.tsv", "ID\trdfs:label\tKind\n"
                + "ID\tLABEL\tTYPE\n"
                + "ex:tomato\ttomato\tex:Topping\n");
        book = SheetBook.open(folder).against(SheetGraphPanelTest.pizzeria(),
                "the open ontology");
        Map<String, String> cells = new LinkedHashMap<String, String>();
        cells.put("rdfs", "label:hawaii");
        cells.put("Kind", "ex:Pizza");

        assertNull(SheetChange.addRow("labels", cells).apply(editing));

        assertEquals(4, book.get("labels").getLastRow());
        assertEquals("hawaii", book.cell("labels", 4, 2));
        assertEquals("ex:Pizza", book.cell("labels", 4, 3));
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

    /**
     * 1.160.0, F5 (Claude in a probe): asked to fill menu-wide from row 9, Claude proposed
     * "Capricciosa", which row 5 already is - it was shown row 9 alone, and said so. An added row
     * is given a new identifier, so a label in use would name two things: refused, naming where.
     * The card as Claude wrote it, cell for cell.
     */
    @Test
    void aRowWhoseLabelAnotherRowHasIsRefusedNamingThatRow() throws Exception {
        write("menu-wide.tsv", "ID\tLabel\tKind\tToppings\tBase\tDefinition\tTitle\n"
                + "ID\tLABEL\tTYPE\tI 'has topping' SPLIT=|\tI 'has base'\tA obo:IAO_0000115"
                + "\tA dcterms:title\n"
                + ":Aurora\tAurora\tNamedPizzza\t\t\t\t\n"
                + ":Boscaiola\tBoscaiola\tNamedPizzza\t\t\t\t\n"
                + ":Capricciosa\tCapricciosa\tNamedPizzza\t\t\t\t\n");
        book = SheetBook.open(folder).against(SheetGraphPanelTest.pizzeria(),
                "the open ontology");
        Map<String, String> card = new LinkedHashMap<String, String>();
        card.put("Label", "Capricciosa");
        card.put("Kind", "named pizza");
        card.put("Toppings", "cheese topping|meat topping|vegetable topping");
        card.put("Base", "thin and crispy base");
        card.put("Definition", "A named pizza topped with mozzarella, ham, mushrooms and"
                + " artichokes.");
        card.put("Title", "Capricciosa pizza");

        String why = SheetChange.addRow("menu-wide", card).apply(editing);

        assertNotNull(why, "refused");
        assertTrue(why.contains("Capricciosa") && why.contains("menu-wide row 5"), why);
        assertEquals(5, book.get("menu-wide").getLastRow(), "no row added");
        assertFalse(book.isUnsaved());
    }

    /**
     * The same where every other cell names something, so that nothing else refuses it: before
     * F5's fix this row was added, a second "margherita" beside row 3's.
     */
    @Test
    void aLabelInUseIsRefusedWhenEveryOtherCellResolves() {
        Map<String, String> cells = new LinkedHashMap<String, String>();
        cells.put("Label", "margherita");
        cells.put("Kind", "ex:Pizza");
        cells.put("Toppings", "ex:tomato");

        refused(SheetChange.addRow("pizzas", cells), "pizzas row 3");
        assertEquals(4, book.get("pizzas").getLastRow());
    }

    /**
     * F5's sibling: a label set on a row that has one is checked too. A Fix of a near-duplicate
     * would set "Capriciosa" to "Capricciosa", which another row is: two things, one name.
     */
    @Test
    void aLabelSetToOneAnotherRowHasIsRefused() {
        refused(SheetChange.set("pizzas", 4, "Label", "odd pizza", "margherita"), "pizzas row 3");
        assertEquals("odd pizza", book.cell("pizzas", 4, 2));
    }

    /** A label the row's own thing has already, here in the ontology, is no second thing. */
    @Test
    void aLabelTheRowsOwnThingHasIsNotInUse() throws Exception {
        write("dishes.tsv", "ID\tLabel\nID\tLABEL\nex:Pizza\tpizza dish\n");
        book = SheetBook.open(folder).against(SheetGraphPanelTest.pizzeria(),
                "the open ontology");

        assertNull(SheetChange.set("dishes", 3, "Label", "pizza dish", "pizza").apply(editing));
        assertEquals("pizza", book.cell("dishes", 3, 2));
    }

    /** A label the ontology gives is in use too: the new row would be a second "pizza". */
    @Test
    void aLabelTheOntologyGivesIsRefusedNamingIt() {
        Map<String, String> cells = new LinkedHashMap<String, String>();
        cells.put("Label", "pizza");
        cells.put("Kind", "ex:Pizza");

        refused(SheetChange.addRow("pizzas", cells), "the open ontology");
        assertEquals(4, book.get("pizzas").getLastRow());
    }

    /** A label nothing has yet is the new row's own. */
    @Test
    void aNewLabelIsNotRefused() {
        Map<String, String> cells = new LinkedHashMap<String, String>();
        cells.put("Label", "marinara");
        cells.put("Kind", "ex:Pizza");

        assertNull(SheetChange.addRow("pizzas", cells).apply(editing));
        assertEquals(5, book.get("pizzas").getLastRow());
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

    /** A sheet whose Definition column is text, so that no name in it is checked. */
    private void dishes() throws Exception {
        write("dishes.tsv", "ID\tLabel\tDefinition\n"
                + "ID\tLABEL\tA IAO:0000115\n"
                + "ex:plain\tplain\t\n"
                + "ex:olive\tolive\t\n"
                + "ex:garlic\tgarlic\t\n");
        book = SheetBook.open(folder).against(SheetGraphPanelTest.pizzeria(),
                "the open ontology");
    }

    /**
     * E1 (I1): a row put in above the row the assistant read moves it down. The card changes the
     * row it read, where it is now, never the row that took its number.
     */
    @Test
    void aCardFollowsTheRowTheAssistantReadWhenARowGoesInAboveIt() throws Exception {
        dishes();
        Object olive = editing.rowToken("dishes", 4);
        book.insertRow("dishes", 3);
        book.setCell("dishes", 4, 2, "new one");

        String made = editing.applyAll(Collections.singletonList(SheetChange.set("dishes", 4,
                "Definition", "", "A pizza with olives.").readAs(olive)));

        assertNull(made, made);
        assertEquals("A pizza with olives.", book.cell("dishes", 5, 3),
                "the olive row, row 5 now");
        assertEquals("", book.cell("dishes", 4, 3), "the row put in above it is left alone");
        assertTrue(editing.lastChange().contains("row 5"), editing.lastChange());
    }

    /** E1 (I1): a row deleted since, or a sheet read again from its file, is not guessed at. */
    @Test
    void aCardWhoseRowIsGoneIsRefused() throws Exception {
        dishes();
        Object olive = editing.rowToken("dishes", 4);
        book.deleteRow("dishes", 4);

        String deleted = editing.applyAll(Collections.singletonList(SheetChange.set("dishes", 4,
                "Definition", "", "A pizza with olives.").readAs(olive)));
        Object plain = editing.rowToken("dishes", 3);
        book = SheetBook.open(folder).against(SheetGraphPanelTest.pizzeria(),
                "the open ontology");
        String readAgain = editing.applyAll(Collections.singletonList(SheetChange.set("dishes",
                3, "Definition", "", "A pizza with nothing on it.").readAs(plain)));

        assertNotNull(deleted, "refused");
        assertTrue(deleted.contains("no longer"), deleted);
        assertNotNull(readAgain, "refused");
        assertTrue(readAgain.contains("no longer"), readAgain);
        assertEquals("", book.cell("dishes", 3, 3));
        assertEquals("", book.cell("dishes", 4, 3));
    }

    /**
     * E1 (I2): the assistant read a cell as the chip showed it - on one line, without the spaces
     * around it, a quoted cell as the card writes it - and the card's "was" is compared so.
     */
    @Test
    void aCellIsComparedAsTheChipShowedIt() throws Exception {
        dishes();
        book.setCell("dishes", 3, 3, "  a plain pizza  ");
        book.setCell("dishes", 4, 3, "\"olive\"");
        book.setCell("dishes", 5, 3, "garlic\nand oil");

        String made = editing.applyAll(Arrays.asList(
                SheetChange.set("dishes", 3, "Definition", "a plain pizza",
                        "A pizza with nothing on it."),
                SheetChange.set("dishes", 4, "Definition", "olive", "A pizza with olives."),
                SheetChange.set("dishes", 5, "Definition", "garlic and oil",
                        "A pizza with garlic and oil.")));

        assertNull(made, made);
        assertEquals("A pizza with nothing on it.", book.cell("dishes", 3, 3));
        assertEquals("A pizza with olives.", book.cell("dishes", 4, 3));
        assertEquals("A pizza with garlic and oil.", book.cell("dishes", 5, 3));
    }

    /** E1 (I2): a cell longer than the chip showed was never read whole: a card leaves it. */
    @Test
    void aCellLongerThanTheChipShowedIsNotChanged() throws Exception {
        dishes();
        String full = String.join("", Collections.nCopies(60, "0123456789"));
        book.setCell("dishes", 3, 3, full);

        String asShown = editing.applyAll(Collections.singletonList(SheetChange.set("dishes", 3,
                "Definition", full.substring(0, 497) + "...", "Short.")));
        String whole = editing.applyAll(Collections.singletonList(SheetChange.set("dishes", 3,
                "Definition", full, "Short.")));

        assertNotNull(asShown, "refused");
        assertTrue(asShown.contains("longer"), asShown);
        assertNotNull(whole, "refused");
        assertTrue(whole.contains("longer"), whole);
        assertEquals(full, book.cell("dishes", 3, 3));
    }

    /** E1 (M6): two columns with one heading - the card cannot say which, so neither. */
    @Test
    void aHeadingTwoColumnsShareIsRefused() throws Exception {
        write("kinds.tsv", "ID\tLabel\tParent\tParent\n"
                + "ID\tLABEL\tSC %\tSC %\n"
                + "ex:veggie\tveggie\t\t\n");
        book = SheetBook.open(folder).against(SheetGraphPanelTest.pizzeria(),
                "the open ontology");

        String set = editing.applyAll(Collections.singletonList(SheetChange.set("kinds", 3,
                "Parent", "", "ex:Pizza")));
        String added = editing.applyAll(Collections.singletonList(SheetChange.addRow("kinds",
                Collections.singletonMap("Parent", "ex:Pizza"))));

        assertNotNull(set, "refused");
        assertTrue(set.contains("Two columns"), set);
        assertNotNull(added, "refused");
        assertTrue(added.contains("Two columns"), added);
        assertEquals("", book.cell("kinds", 3, 3));
        assertEquals(3, book.get("kinds").getLastRow());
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

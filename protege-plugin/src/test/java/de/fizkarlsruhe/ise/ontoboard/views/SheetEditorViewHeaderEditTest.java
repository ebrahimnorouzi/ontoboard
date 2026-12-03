package de.fizkarlsruhe.ise.ontoboard.views;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.sheet.SheetBook;
import de.fizkarlsruhe.ise.ontoboard.sheet.SheetTableModel;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;

/**
 * A heading committed in the sheet editor - even unchanged - or a column added, and Protege
 * froze, with nothing in its log (1.155.0, the user's nfdicore): the view answered every change
 * of the header table's own model by changing it again, without end, building every column's
 * editors at each turn on Swing's thread.
 */
class SheetEditorViewHeaderEditTest {

    private static List<List<String>> rows(String[]... lines) {
        List<List<String>> table = new ArrayList<List<String>>();
        for (String[] line : lines) {
            table.add(new ArrayList<String>(Arrays.asList(line)));
        }
        return table;
    }

    /** The starter sheet New sheet... writes. */
    private static SheetBook book() {
        SheetBook book = SheetBook.empty();
        book.add("terms", null, rows(
                new String[] {"ID", "Label", "Parent", "Definition"},
                new String[] {"ID", "LABEL", "SC %", "A IAO:0000115"},
                new String[] {"https://nfdi.fiz-karlsruhe.de/ontology/NFDI_0030000",
                              "an example term", "owl:Thing", "What this term means."}), '\t');
        return book;
    }

    /**
     * The sheet's header table, as the view keeps it. Without Protege the view's tabs are not
     * put into the view, so it is read where the view keeps it.
     */
    @SuppressWarnings("unchecked")
    private static SheetHeaderTable opened(SheetEditorView view, SheetBook book)
            throws Exception {
        SwingUtilities.invokeAndWait(() -> view.open(book));
        java.lang.reflect.Field kept = SheetEditorView.class.getDeclaredField("headers");
        kept.setAccessible(true);
        SheetHeaderTable header = ((java.util.Map<String, SheetHeaderTable>) kept.get(view))
                .get("terms");
        assertNotNull(header, "no header table for the sheet");
        return header;
    }

    @Test
    void aHeadingCommittedReturnsAndIsKept() throws Exception {
        SheetBook book = book();
        SheetHeaderTable header = opened(new SheetEditorView(), book);

        assertTimeoutPreemptively(Duration.ofSeconds(20), () -> SwingUtilities.invokeAndWait(
                () -> header.setValueAt("Name", 0, 1)));

        assertEquals("Name", book.cell("terms", 1, 2));
    }

    @Test
    void aHeadingCommittedUnchangedReturns() throws Exception {
        SheetBook book = book();
        SheetHeaderTable header = opened(new SheetEditorView(), book);

        assertTimeoutPreemptively(Duration.ofSeconds(20), () -> SwingUtilities.invokeAndWait(
                () -> header.setValueAt("Label", 0, 1)));

        assertEquals("Label", book.cell("terms", 1, 2));
    }

    /** What Add column... does to the header once the heading is written. */
    @Test
    void theHeaderRebuiltForANewColumnReturns() throws Exception {
        SheetBook book = book();
        SheetHeaderTable header = opened(new SheetEditorView(), book);
        book.setCell("terms", 1, 5, "Note");

        assertTimeoutPreemptively(Duration.ofSeconds(20), () -> SwingUtilities.invokeAndWait(
                header::refreshStructure));
    }

    /** The grid in front, as the view finds it. */
    private static SheetTable tableOf(SheetEditorView view) throws Exception {
        java.lang.reflect.Method front = SheetEditorView.class.getDeclaredMethod(
                "selectedTableOrNull");
        front.setAccessible(true);
        SheetTable table = (SheetTable) front.invoke(view);
        assertNotNull(table, "no grid in front");
        return table;
    }

    @SuppressWarnings("unchecked")
    private static SheetTableModel modelOf(SheetEditorView view) throws Exception {
        java.lang.reflect.Field kept = SheetEditorView.class.getDeclaredField("models");
        kept.setAccessible(true);
        return ((java.util.Map<String, SheetTableModel>) kept.get(view)).get("terms");
    }

    /**
     * A9 (1.156.0): a column's editor is bound once, from its template string. Undoing a row-2
     * edit put the string back and left the editor the edit had bound: here a list of names in
     * a column that names no term.
     */
    @Test
    void undoingARowTwoCellConfiguresTheColumnsAgain() throws Exception {
        SheetBook book = book();
        SheetEditorView view = new SheetEditorView();
        SheetHeaderTable header = opened(view, book);
        SheetTable table = tableOf(view);
        SwingUtilities.invokeAndWait(() -> header.setValueAt("SC %", 1, 3));
        // 1.157.0 (F3, N22): a column that names terms suggests as you type, in a cell whose
        // component is a text field too, so the two are told apart by their editors.
        assertTrue(table.getColumnModel().getColumn(3).getCellEditor()
                instanceof SuggestingEditor, "a parent: names");

        SwingUtilities.invokeAndWait(view::undo);

        assertEquals("A IAO:0000115", book.cell("terms", 2, 4));
        assertTrue(table.getColumnModel().getColumn(3).getCellEditor()
                instanceof javax.swing.DefaultCellEditor, "a definition again: plain text");
    }

    /**
     * A11 (1.156.0): Add column wrote the heading past the row's end, and its undo emptied the
     * cell and left the padding: the sheet stayed a column wider, and the grid was not told.
     */
    @Test
    void undoAfterAddColumnTakesTheColumnAway() throws Exception {
        SheetBook book = book();
        SheetEditorView view = new SheetEditorView();
        opened(view, book);
        SwingUtilities.invokeAndWait(() -> view.addColumn("terms", "Note"));
        assertEquals(5, book.width("terms"));
        SheetTableModel model = modelOf(view);
        List<javax.swing.event.TableModelEvent> told =
                new ArrayList<javax.swing.event.TableModelEvent>();
        model.addTableModelListener(told::add);

        SwingUtilities.invokeAndWait(view::undo);

        assertEquals(4, book.width("terms"));
        assertEquals(4, model.getColumnCount());
        assertTrue(told.stream().anyMatch(
                event -> event.getFirstRow() == javax.swing.event.TableModelEvent.HEADER_ROW),
                "the grid is told its columns changed");
    }

    /** D11 (1.156.0): "1 row in 01_pizza_nights have content", in the pizzeria rehearsal. */
    @Test
    void oneRowHasContent() {
        assertEquals("1 row in 01_pizza_nights has content but no identifier. Nothing is written "
                + "to the file until you save.",
                SheetEditorView.rowsWithoutIdentifier(1, "01_pizza_nights"));
        assertEquals("2 rows in 01_pizza_nights have content but no identifier. Nothing is "
                + "written to the file until you save.",
                SheetEditorView.rowsWithoutIdentifier(2, "01_pizza_nights"));
    }

    /** D11: the status line counts one sheet as one. */
    @Test
    void oneSheet() {
        assertEquals("1 sheet, 1 name. 1 finding, 0 with an obvious correction.  1 row needs an "
                + "identifier.", SheetEditorView.statusSummary(1, 1, 1, 0, 1, false));
        assertEquals("2 sheets, 1,200 names. 0 findings, 0 with an obvious correction.  Unsaved "
                + "changes.", SheetEditorView.statusSummary(2, 1200, 0, 0, 0, true));
    }
}

package de.fizkarlsruhe.ise.ontoboard.views;

import static de.fizkarlsruhe.ise.ontoboard.views.SuggestingEditorTest.onTheEventThread;
import static de.fizkarlsruhe.ise.ontoboard.views.SuggestingEditorTest.press;
import static de.fizkarlsruhe.ise.ontoboard.views.SuggestingEditorTest.rows;
import static de.fizkarlsruhe.ise.ontoboard.views.SuggestingEditorTest.settled;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import de.fizkarlsruhe.ise.ontoboard.sheet.SheetBook;
import de.fizkarlsruhe.ise.ontoboard.sheet.SheetTableModel;
import java.awt.Component;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import javax.swing.JFrame;
import javax.swing.JTextField;
import javax.swing.table.TableCellEditor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.formats.RDFXMLDocumentFormat;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLEntity;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyManager;

/**
 * F3 (1.157.0), N23: the two heading rows. Row 1 is the author's own text. Row 2 suggests the
 * template forms, and after a keyword that takes a property, the properties of its kind, and
 * choosing one writes the column's spec. A column's heading problem shows on its row-2 cell.
 *
 * <p>Found while planning this: the header shares the data grid's columns, and a column's own
 * editor comes before a table's default, so both header rows were edited with the data's
 * editors - names for a reference column - and the forms list was never shown.
 */
class SheetHeaderTemplateRowTest {

    private static final String EX = "http://example.org/o#";
    private static final String OBO = "http://purl.obolibrary.org/obo/";
    /** Columns from 0: the TYPE column, and the one whose heading is under test. */
    private static final int KIND = 2;
    private static final int VALUE = 3;

    private JFrame frame;
    private SheetHeaderTable header;
    private SheetBook book;

    /** "denoted by" once, "has part" twice, and a heading that names "denotes nothing". */
    @BeforeEach
    void aSheetOnScreen() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "the editor needs a display");
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLDataFactory df = manager.getOWLDataFactory();
        OWLOntology ontology = manager.createOntology(IRI.create("http://example.org/o"));
        RDFXMLDocumentFormat format = new RDFXMLDocumentFormat();
        format.setPrefix("ex:", EX);
        format.setPrefix("obo:", OBO);
        manager.setOntologyFormat(ontology, format);
        declare(ontology, df.getOWLObjectProperty(IRI.create(OBO + "IAO_0000235")), "denoted by");
        declare(ontology, df.getOWLObjectProperty(IRI.create(EX + "p1")), "has part");
        declare(ontology, df.getOWLObjectProperty(IRI.create(EX + "p2")), "has part");
        declare(ontology, df.getOWLClass(IRI.create(EX + "Thing")), "thing");
        book = SheetBook.empty().against(ontology, "the open ontology");
        book.add("things", null, rows(
                new String[] {"ID", "Label", "Kind", "Value"},
                new String[] {"ID", "LABEL", "TYPE", "I 'denotes nothing'"},
                new String[] {"ex:a", "a", "ex:Thing", "ex:b"}), '\t');
        onTheEventThread(() -> {
            SheetTable data = new SheetTable(new SheetTableModel(book, "things"));
            header = new SheetHeaderTable(book, "things", data);
            frame = new JFrame("Sheets");
            // As the view lays them out: the header rows over the grid, in its scroll pane, at the
            // columns' widths. Laid out apart - the header 900 px wide over a grid of 960 - the two
            // tables set their shared columns' widths in turn, and a column's width changing ends
            // a table's edit: on GitHub's Linux runner a layout after the edit began ended it,
            // keeping "I deno" (PR #46, reproduced under Xvfb).
            frame.setContentPane(SheetEditorView.gridFor(data, header));
            frame.setSize(900, 400);
            frame.setVisible(true);
            return null;
        });
    }

    @AfterEach
    void close() throws Exception {
        if (frame != null) {
            onTheEventThread(() -> {
                if (header.isEditing()) {
                    header.getCellEditor().cancelCellEditing();
                }
                frame.dispose();
                return null;
            });
        }
    }

    private static void declare(OWLOntology ontology, OWLEntity entity, String label) {
        OWLDataFactory df = ontology.getOWLOntologyManager().getOWLDataFactory();
        ontology.getOWLOntologyManager().addAxiom(ontology, df.getOWLDeclarationAxiom(entity));
        ontology.getOWLOntologyManager().addAxiom(ontology, df.getOWLAnnotationAssertionAxiom(
                df.getRDFSLabel(), entity.getIRI(), df.getOWLLiteral(label)));
    }

    /**
     * Starts editing a cell of the template row, types into it, and waits until the list has
     * caught up with the typing, as a person sees it (see SuggestingEditorTest.settled).
     */
    private SuggestingEditor<?> typingInRowTwo(int column, String typed) throws Exception {
        SuggestingEditor<?> typedInto = onTheEventThread(() -> {
            assertTrue(header.editCellAt(1, column));
            SuggestingEditor<?> editor = (SuggestingEditor<?>) header.getCellEditor();
            editor.field().setText(typed);
            return editor;
        });
        settled(typedInto);
        return typedInto;
    }

    @Test
    void theHeadingRowIsPlainText() throws Exception {
        onTheEventThread(() -> {
            TableCellEditor editor = header.getCellEditor(0, KIND);
            assertFalse(editor instanceof SuggestingEditor,
                    "a heading is the author's own words: no names, no template strings");
            Component field = editor.getTableCellEditorComponent(header, "Kind", false, 0, KIND);
            assertTrue(field instanceof JTextField, field.getClass().getName());
            return null;
        });
    }

    @Test
    void theTemplateRowOffersFormsThenProperties() throws Exception {
        SuggestingEditor<?> editor = typingInRowTwo(VALUE, "");

        onTheEventThread(() -> {
            press(editor.field(), KeyEvent.VK_DOWN);
            assertTrue(editor.listShowing(), "Down on an empty template cell offers the forms");
            assertTrue(editor.list().getModel().getSize() > 5, "the forms");
            editor.field().setText("I deno");
            return null;
        });
        // The list as a person sees it once it has caught up with the typing (PR #46).
        settled(editor);
        onTheEventThread(() -> {
            assertTrue(editor.listShowing());
            assertEquals(1, editor.list().getModel().getSize());
            assertTrue(editor.lineAt(0).startsWith("denoted by"), editor.lineAt(0));
            return null;
        });
    }

    @Test
    void choosingAPropertyWritesTheSpec() throws Exception {
        SuggestingEditor<?> editor = typingInRowTwo(VALUE, "I deno");
        onTheEventThread(() -> {
            // The only line is taken once a person moves to it (1.157.0's review, finding 6).
            press(editor.field(), KeyEvent.VK_DOWN);
            press(editor.field(), KeyEvent.VK_ENTER);
            return null;
        });
        assertEquals("I 'denoted by'", book.cell("things", 2, VALUE + 1));

        SuggestingEditor<?> again = typingInRowTwo(VALUE, "I has p");
        onTheEventThread(() -> {
            assertEquals(2, again.list().getModel().getSize(), "two properties are called so");
            press(again.field(), KeyEvent.VK_DOWN);
            press(again.field(), KeyEvent.VK_ENTER);
            return null;
        });
        assertEquals("I ex:p1", book.cell("things", 2, VALUE + 1),
                "a label two properties share is written as the CURIE of the one chosen");
    }

    @Test
    void aColumnsHeadingProblemShowsOnItsTemplateCell() throws Exception {
        onTheEventThread(() -> {
            // One renderer paints every cell, so each colour is read as its cell is painted.
            java.awt.Color problem = header.prepareRenderer(header.getCellRenderer(1, VALUE), 1,
                    VALUE).getBackground();
            java.awt.Color clean = header.prepareRenderer(header.getCellRenderer(1, KIND), 1,
                    KIND).getBackground();
            assertNotEquals(clean, problem,
                    "the template cell of a heading that names no property is marked");
            Rectangle cell = header.getCellRect(1, VALUE, true);
            String tip = header.getToolTipText(new MouseEvent(header, MouseEvent.MOUSE_MOVED, 0,
                    0, cell.x + 3, cell.y + 3, 0, false));
            assertTrue(tip.contains("'denotes nothing'") && tip.contains("leaves this column out"),
                    tip);
            return null;
        });
    }
}

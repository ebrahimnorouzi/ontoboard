package de.fizkarlsruhe.ise.ontoboard.views;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import de.fizkarlsruhe.ise.ontoboard.sheet.SheetBook;
import de.fizkarlsruhe.ise.ontoboard.sheet.SheetSuggestions;
import de.fizkarlsruhe.ise.ontoboard.sheet.SheetTableModel;
import java.awt.GraphicsEnvironment;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.Action;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JScrollPane;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.formats.RDFXMLDocumentFormat;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLEntity;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyManager;

/**
 * F3 (1.157.0), N22: a sheet's cell suggests as you type - not on Enter - by what each term is
 * and what the column wants; nothing is chosen until a person moves to a line; the list never
 * takes the keys from the cell.
 */
class SuggestingEditorTest {

    static final String EX = "http://example.org/pizzeria#";

    /** The type column and the {@code I 'has topping'} column of "pizzas", from 0. */
    static final int KIND = 2;
    static final int TOPPINGS = 3;

    private JFrame frame;
    private SheetTable table;
    private SheetBook book;

    @BeforeEach
    void aPizzeriaOnScreen() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "the editor needs a display");
        book = pizzeria();
        onTheEventThread(() -> {
            table = new SheetTable(new SheetTableModel(book, "pizzas"));
            frame = new JFrame("Sheets");
            frame.setContentPane(new JScrollPane(table));
            frame.setSize(900, 500);
            frame.setVisible(true);
            return null;
        });
    }

    @AfterEach
    void close() throws Exception {
        if (frame != null) {
            onTheEventThread(() -> {
                if (table.isEditing()) {
                    table.getCellEditor().cancelCellEditing();
                }
                frame.dispose();
                return null;
            });
        }
    }

    /**
     * Pizza and Topping; "has topping" ranging over Topping; a sheet of pizzas whose fourth column
     * is {@code I 'has topping'}, and one of toppings.
     */
    static SheetBook pizzeria() throws Exception {
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLDataFactory df = manager.getOWLDataFactory();
        OWLOntology ontology = manager.createOntology(IRI.create("http://example.org/pizzeria"));
        RDFXMLDocumentFormat format = new RDFXMLDocumentFormat();
        format.setPrefix("ex:", EX);
        manager.setOntologyFormat(ontology, format);
        declare(ontology, df.getOWLClass(IRI.create(EX + "Pizza")), "pizza");
        OWLClass topping = declare(ontology, df.getOWLClass(IRI.create(EX + "Topping")),
                "topping");
        OWLAxiom range = df.getOWLObjectPropertyRangeAxiom(declare(ontology,
                df.getOWLObjectProperty(IRI.create(EX + "hasTopping")), "has topping"), topping);
        manager.addAxiom(ontology, range);
        SheetBook book = SheetBook.empty().against(ontology, "the open ontology");
        book.add("pizzas", null, rows(
                new String[] {"ID", "Label", "Kind", "Toppings"},
                new String[] {"ID", "LABEL", "TYPE", "I 'has topping'"},
                new String[] {"ex:margherita", "margherita", "ex:Pizza", ""},
                new String[] {"ex:marinara", "marinara", "ex:Pizza", ""},
                new String[] {"ex:special", "special", "ex:Pizza", ""}), '\t');
        book.add("toppings", null, rows(
                new String[] {"ID", "Label", "Kind"},
                new String[] {"ID", "LABEL", "TYPE"},
                new String[] {"ex:tomato", "tomato", "ex:Topping"},
                new String[] {"ex:mozzarella", "mozzarella", "ex:Topping"},
                new String[] {"ex:b1", "b", "ex:Topping"},
                new String[] {"ex:b2", "b", "ex:Topping"}), '\t');
        return book;
    }

    private static <T extends OWLEntity> T declare(OWLOntology ontology, T entity, String label) {
        OWLDataFactory df = ontology.getOWLOntologyManager().getOWLDataFactory();
        ontology.getOWLOntologyManager().addAxiom(ontology, df.getOWLDeclarationAxiom(entity));
        ontology.getOWLOntologyManager().addAxiom(ontology, df.getOWLAnnotationAssertionAxiom(
                df.getRDFSLabel(), entity.getIRI(), df.getOWLLiteral(label)));
        return entity;
    }

    static List<List<String>> rows(String[]... lines) {
        List<List<String>> table = new ArrayList<List<String>>();
        for (String[] line : lines) {
            table.add(new ArrayList<String>(Arrays.asList(line)));
        }
        return table;
    }

    /** Starts editing a cell and types into it, as a person does, and waits for the list. */
    @SuppressWarnings("unchecked")
    private SuggestingEditor<SheetSuggestions.Suggestion> typing(int row, int column,
            String typed) throws Exception {
        SuggestingEditor<SheetSuggestions.Suggestion> typedInto = onTheEventThread(() -> {
            assertTrue(table.editCellAt(row, column));
            SuggestingEditor<SheetSuggestions.Suggestion> editor =
                    (SuggestingEditor<SheetSuggestions.Suggestion>) table.getCellEditor();
            editor.field().setText(typed);
            return editor;
        });
        settled(typedInto);
        return typedInto;
    }

    /**
     * Waits until the list has caught up with the typing, as a person sees it before moving to a
     * line. A search slower than the editor's 20 ms makes the next one wait for a pause in the
     * typing, and a Down pressed before it only opens the list: with every search made to wait,
     * 13 of the 16 tests that type into this editor failed without this. Read from the editor's
     * own pause timer; the refresh it posts as it ends runs before the last call here.
     */
    static void settled(SuggestingEditor<?> editor) throws Exception {
        java.lang.reflect.Field field = SuggestingEditor.class.getDeclaredField("pause");
        field.setAccessible(true);
        javax.swing.Timer pause = (javax.swing.Timer) field.get(editor);
        long until = System.nanoTime() + 5_000_000_000L;
        while (onTheEventThread(pause::isRunning)) {
            assertTrue(System.nanoTime() < until, "the list never caught up with the typing");
            Thread.sleep(10);
        }
        onTheEventThread(() -> null);
    }

    /** What the key does in the cell: its own binding, as a keystroke reaches it. */
    static void press(JComponent field, int key) {
        Object name = field.getInputMap(JComponent.WHEN_FOCUSED).get(KeyStroke.getKeyStroke(key,
                0));
        assertTrue(name != null, "the cell binds key " + KeyEvent.getKeyText(key));
        Action action = field.getActionMap().get(name);
        assertTrue(action != null, "the cell has an action for " + name);
        action.actionPerformed(new ActionEvent(field, ActionEvent.ACTION_PERFORMED, ""));
    }

    private String cell(String sheet, int sheetRow, int column) {
        return book.cell(sheet, sheetRow, column);
    }

    @Test
    void typingShowsSuggestionsWithoutEnter() throws Exception {
        SuggestingEditor<SheetSuggestions.Suggestion> editor = typing(0, KIND, "piz");

        onTheEventThread(() -> {
            assertTrue(editor.listShowing(), "the list follows the typing");
            assertEquals("pizza - class - yours", String.valueOf(editor.list().getModel()
                    .getElementAt(0)));
            assertEquals(1, editor.list().getModel().getSize(), "a TYPE cell offers classes");
            return null;
        });
    }

    @Test
    void nothingIsSelectedUntilAPersonMoves() throws Exception {
        SuggestingEditor<SheetSuggestions.Suggestion> editor = typing(0, TOPPINGS, "ma");

        onTheEventThread(() -> {
            assertEquals(-1, editor.list().getSelectedIndex());
            press(editor.field(), KeyEvent.VK_DOWN);
            assertEquals(0, editor.list().getSelectedIndex());
            return null;
        });
    }

    @Test
    void enterTakesTheSelectedLine() throws Exception {
        SuggestingEditor<SheetSuggestions.Suggestion> editor = typing(0, TOPPINGS, "ma");

        onTheEventThread(() -> {
            assertEquals("tomato", editor.list().getModel().getElementAt(0).label(),
                    "a topping fits 'has topping', so it comes first");
            press(editor.field(), KeyEvent.VK_DOWN);
            press(editor.field(), KeyEvent.VK_ENTER);
            assertFalse(table.isEditing());
            assertFalse(editor.listShowing());
            return null;
        });
        assertEquals("tomato", cell("pizzas", 3, TOPPINGS + 1));
    }

    /** The only line shown is taken once a person moves to it (1.157.0's review, finding 6). */
    @Test
    void downThenEnterTakesTheOnlyLine() throws Exception {
        SuggestingEditor<SheetSuggestions.Suggestion> editor = typing(1, TOPPINGS, "mozz");

        onTheEventThread(() -> {
            press(editor.field(), KeyEvent.VK_DOWN);
            press(editor.field(), KeyEvent.VK_ENTER);
            return null;
        });
        assertEquals("mozzarella", cell("pizzas", 4, TOPPINGS + 1));
    }

    /**
     * 1.157.0's review, finding 6: Enter took the only line shown, though nobody chose it. A
     * person types "Rome", a new individual; the one name like it, "Romeo's", is shown and not
     * selected; Enter wrote "Romeo's", and the build linked the wrong individual without a word.
     */
    @Test
    void enterKeepsTheTextThoughOneLineIsShown() throws Exception {
        SuggestingEditor<SheetSuggestions.Suggestion> editor = typing(1, TOPPINGS, "mozz");

        onTheEventThread(() -> {
            assertEquals(1, editor.list().getModel().getSize(), "one line is shown");
            assertEquals(-1, editor.list().getSelectedIndex(), "and nobody chose it");
            press(editor.field(), KeyEvent.VK_ENTER);
            assertFalse(table.isEditing());
            return null;
        });
        assertEquals("mozz", cell("pizzas", 4, TOPPINGS + 1));
    }

    /** Finding 6: Tab, as Enter, keeps the text as typed, and moves on. */
    @Test
    void tabKeepsTheTextThoughOneLineIsShown() throws Exception {
        SuggestingEditor<SheetSuggestions.Suggestion> editor = typing(1, TOPPINGS, "mozz");

        onTheEventThread(() -> {
            assertEquals(1, editor.list().getModel().getSize(), "one line is shown");
            press(editor.field(), KeyEvent.VK_TAB);
            assertFalse(table.isEditing(), "moved on");
            assertFalse(editor.listShowing());
            return null;
        });
        assertEquals("mozz", cell("pizzas", 4, TOPPINGS + 1));
    }

    @Test
    void enterWithSeveralKeepsTheText() throws Exception {
        SuggestingEditor<SheetSuggestions.Suggestion> editor = typing(2, TOPPINGS, "ma");

        onTheEventThread(() -> {
            press(editor.field(), KeyEvent.VK_ENTER);
            return null;
        });
        assertEquals("ma", cell("pizzas", 5, TOPPINGS + 1));
    }

    @Test
    void escapeClosesTheListThenCancels() throws Exception {
        SuggestingEditor<SheetSuggestions.Suggestion> editor = typing(0, KIND, "piz");

        onTheEventThread(() -> {
            press(editor.field(), KeyEvent.VK_ESCAPE);
            assertFalse(editor.listShowing());
            assertTrue(table.isEditing(), "the first Escape only closes the list");
            press(editor.field(), KeyEvent.VK_ESCAPE);
            assertFalse(table.isEditing());
            return null;
        });
        assertEquals("ex:Pizza", cell("pizzas", 3, KIND + 1), "a cancelled edit changes nothing");
    }

    @Test
    void aSharedLabelIsWrittenAsItsCurie() throws Exception {
        SuggestingEditor<SheetSuggestions.Suggestion> editor = typing(0, TOPPINGS, "b");

        onTheEventThread(() -> {
            press(editor.field(), KeyEvent.VK_DOWN);
            press(editor.field(), KeyEvent.VK_ENTER);
            return null;
        });
        assertEquals("ex:b1", cell("pizzas", 3, TOPPINGS + 1),
                "two toppings are called 'b': the CURIE names one");
    }

    /**
     * S8 (1.159.0; 1.157.0's minor): a line wider than the list's window - the heading row's
     * forms on Linux, 607 px in a window of 560 - scrolls across, and the bar that takes covered
     * the list's last line. The window is taller by the bar: every line it offers is in view.
     */
    @Test
    void aLineWiderThanTheWindowLeavesEveryLineInView() throws Exception {
        final StringBuilder wide = new StringBuilder("tomato");
        while (wide.length() < 200) {
            wide.append(" with basil");
        }
        onTheEventThread(() -> {
            book.add("more toppings", null, rows(new String[] {"ID", "Label", "Kind"},
                    new String[] {"ID", "LABEL", "TYPE"},
                    new String[] {"ex:wide", wide.toString(), "ex:Topping"}), '\t');
            return null;
        });
        SuggestingEditor<SheetSuggestions.Suggestion> editor = typing(0, TOPPINGS, "tomato");

        onTheEventThread(() -> {
            assertTrue(editor.listShowing(), "the list follows the typing");
            JScrollPane scroll = (JScrollPane) javax.swing.SwingUtilities.getAncestorOfClass(
                    JScrollPane.class, editor.list());
            int lines = editor.list().getPreferredScrollableViewportSize().height;
            assertTrue(editor.list().getPreferredSize().width > scroll.getViewport().getWidth(),
                    "a line wider than the window: " + editor.list().getPreferredSize().width
                            + " px in " + scroll.getViewport().getWidth());
            assertTrue(scroll.getViewport().getHeight() >= lines, "every line in view: "
                    + scroll.getViewport().getHeight() + " px for " + lines + " px of lines");
            return null;
        });
    }

    @Test
    void theListNeverTakesTheFocus() throws Exception {
        SuggestingEditor<SheetSuggestions.Suggestion> editor = typing(0, KIND, "piz");

        onTheEventThread(() -> {
            assertFalse(editor.popup().getFocusableWindowState(),
                    "a window that cannot take the focus leaves every key to the cell");
            assertFalse(editor.list().isFocusable());
            return null;
        });
    }

    static <T> T onTheEventThread(Callable<T> work) throws Exception {
        AtomicReference<T> result = new AtomicReference<T>();
        AtomicReference<Exception> failed = new AtomicReference<Exception>();
        AtomicReference<Error> broke = new AtomicReference<Error>();
        SwingUtilities.invokeAndWait(() -> {
            try {
                result.set(work.call());
            } catch (Exception e) {
                failed.set(e);
            } catch (Error e) {
                broke.set(e);
            }
        });
        if (broke.get() != null) {
            throw broke.get();
        }
        if (failed.get() != null) {
            throw failed.get();
        }
        return result.get();
    }
}

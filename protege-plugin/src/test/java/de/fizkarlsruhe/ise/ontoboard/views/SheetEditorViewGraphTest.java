package de.fizkarlsruhe.ise.ontoboard.views;

import static de.fizkarlsruhe.ise.ontoboard.views.SuggestingEditorTest.onTheEventThread;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import de.fizkarlsruhe.ise.ontoboard.sheet.SheetBook;
import java.awt.Component;
import java.awt.Container;
import java.awt.GraphicsEnvironment;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javax.swing.AbstractButton;
import javax.swing.JFrame;
import javax.swing.JTabbedPane;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.semanticweb.owlapi.model.OWLOntology;

/**
 * F2 (1.157.0), N25 N28 N29: the sheets' graph inside the sheet editor - a toggle shows it beside
 * the sheets, a save or a check draws it again, and a click on it goes to the row.
 */
class SheetEditorViewGraphTest {

    private static final String EX = SheetGraphPanelTest.EX;

    @TempDir
    File folder;

    private JFrame frame;
    private SheetEditorView view;
    private SheetBook book;

    /** The pizzeria's two sheets, as files, opened against its ontology in a built view. */
    @BeforeEach
    void anEditorOnScreen() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "the editor needs a display");
        write("pizzas.tsv", "ID\tLabel\tKind\tToppings\n"
                + "ID\tLABEL\tTYPE\tI 'has topping'\n"
                + "ex:margherita\tmargherita\tex:Pizza\tex:tomato\n"
                + "ex:odd\todd pizza\tex:Pizza\tnothing called this\n");
        write("toppings.tsv", "ID\tLabel\tKind\n"
                + "ID\tLABEL\tTYPE\n"
                + "ex:tomato\ttomato\tex:Topping\n"
                + "ex:basil\tbasil\tex:Topping\n");
        OWLOntology ontology = SheetGraphPanelTest.pizzeria();
        book = SheetBook.open(folder).against(ontology, "the open ontology");
        onTheEventThread(() -> {
            view = new SheetEditorView();
            // As Protege builds it, without Protege: its toolbar, the tabs and the status line.
            java.lang.reflect.Method build = SheetEditorView.class.getDeclaredMethod("buildView");
            build.setAccessible(true);
            build.invoke(view);
            view.open(book);
            frame = new JFrame("Edit sheets");
            frame.setContentPane(view);
            frame.setSize(1280, 800);
            frame.setVisible(true);
            return null;
        });
    }

    @AfterEach
    void close() throws Exception {
        if (frame != null) {
            onTheEventThread(() -> {
                frame.dispose();
                return null;
            });
        }
    }

    private void write(String name, String text) throws Exception {
        Files.write(new File(folder, name).toPath(), text.getBytes(StandardCharsets.UTF_8));
    }

    private AbstractButton button(String text) {
        AbstractButton found = find(view, text);
        assertNotNull(found, "a button called " + text);
        return found;
    }

    private static AbstractButton find(Container in, String text) {
        for (Component child : in.getComponents()) {
            if (child instanceof AbstractButton && text.equals(((AbstractButton) child).getText())) {
                return (AbstractButton) child;
            }
            if (child instanceof Container) {
                AbstractButton deeper = find((Container) child, text);
                if (deeper != null) {
                    return deeper;
                }
            }
        }
        return null;
    }

    /** Runs {@code act} on the event thread, then waits for the graph to be drawn. */
    private void drawnAfter(Runnable act) throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        onTheEventThread(() -> {
            view.graphPane().whenDrawn(done::countDown);
            act.run();
            return null;
        });
        assertTrue(done.await(60, TimeUnit.SECONDS), "drawn within a minute");
    }

    private void graphShown() throws Exception {
        drawnAfter(() -> button("Graph").doClick());
    }

    @Test
    void theGraphToggleShowsAndHidesThePane() throws Exception {
        graphShown();

        onTheEventThread(() -> {
            assertTrue(view.graphPane().isShowing(), "beside the sheets");
            assertNotNull(view.graphPane().graph().getCellForId(EX + "margherita"));
            button("Graph").doClick();
            assertFalse(view.graphPane().isShowing());
            return null;
        });
    }

    @Test
    void savingRedrawsTheGraph() throws Exception {
        graphShown();
        onTheEventThread(() -> {
            int olive = book.addRow("toppings");
            book.setCell("toppings", olive, 1, "ex:olive");
            book.setCell("toppings", olive, 2, "olive");
            book.setCell("toppings", olive, 3, "ex:Topping");
            selectTab("toppings");
            return null;
        });

        drawnAfter(() -> button("Save").doClick());

        onTheEventThread(() -> {
            assertNotNull(view.graphPane().graph().getCellForId(EX + "olive"),
                    "saved, and drawn again");
            return null;
        });
    }

    @Test
    void checkingRedrawsTheGraph() throws Exception {
        graphShown();
        onTheEventThread(() -> {
            int olive = book.addRow("toppings");
            book.setCell("toppings", olive, 1, "ex:olive");
            book.setCell("toppings", olive, 2, "olive");
            book.setCell("toppings", olive, 3, "ex:Topping");
            return null;
        });

        drawnAfter(() -> button("Check").doClick());

        onTheEventThread(() -> {
            assertNotNull(view.graphPane().graph().getCellForId(EX + "olive"),
                    "checked, and drawn again - unsaved edits included");
            return null;
        });
    }

    @Test
    void aClickOnABoxGoesToItsRow() throws Exception {
        graphShown();

        onTheEventThread(() -> {
            view.graphPane().goToBox(view.graphPane().graph().getCellForId(EX + "basil"));
            JTabbedPane tabs = tabs();
            assertEquals("toppings", tabs.getTitleAt(tabs.getSelectedIndex()));
            SheetTable table = view.shownTable();
            assertEquals(1, table.getSelectedRow(), "basil, on row 4 of the sheet");
            return null;
        });
    }

    @Test
    void aClickOnARowNotDrawnGoesToItsRow() throws Exception {
        graphShown();
        onTheEventThread(() -> {
            selectTab("toppings");
            view.graphPane().goToNotDrawn(0);
            JTabbedPane tabs = tabs();
            assertEquals("pizzas", tabs.getTitleAt(tabs.getSelectedIndex()));
            assertEquals(1, view.shownTable().getSelectedRow(), "the odd pizza, on row 4");
            return null;
        });
    }

    /**
     * S8 (1.159.0; 1.157.0's minor): above 500 boxes the pane draws the sheet in front, and
     * showing another sheet's tab left the one before drawn. The tab shown is drawn; a box
     * clicked, which shows its own sheet's tab, leaves the drawing it was clicked in.
     */
    @Test
    void anotherTabShownIsDrawnWhenTheSheetsAreTooManyBoxes() throws Exception {
        StringBuilder pizzas = new StringBuilder("ID\tLabel\tKind\tToppings\n"
                + "ID\tLABEL\tTYPE\tI 'has topping'\n");
        StringBuilder toppings = new StringBuilder("ID\tLabel\tKind\nID\tLABEL\tTYPE\n");
        for (int i = 0; i < 300; i++) {
            pizzas.append("ex:pizza").append(i).append("\tpizza ").append(i)
                    .append("\tex:Pizza\t").append(i == 0 ? "ex:topping1" : "").append('\n');
            toppings.append("ex:topping").append(i).append("\ttopping ").append(i)
                    .append("\tex:Topping\n");
        }
        write("pizzas.tsv", pizzas.toString());
        write("toppings.tsv", toppings.toString());
        final SheetBook large = SheetBook.open(folder).against(SheetGraphPanelTest.pizzeria(),
                "the open ontology");
        onTheEventThread(() -> {
            view.open(large);
            selectTab("pizzas");
            return null;
        });
        graphShown();

        onTheEventThread(() -> {
            SheetGraphPanel pane = view.graphPane();
            assertNotNull(pane.graph().getCellForId(EX + "pizza1"), pane.said());
            pane.goToBox(pane.graph().getCellForId(EX + "topping1"));
            JTabbedPane tabs = tabs();
            assertEquals("toppings", tabs.getTitleAt(tabs.getSelectedIndex()));
            assertNotNull(pane.graph().getCellForId(EX + "pizza1"),
                    "the drawing the box was clicked in stays: " + pane.said());

            selectTab("pizzas");
            selectTab("toppings");
            assertNotNull(pane.graph().getCellForId(EX + "topping2"),
                    "the tab shown: " + pane.said());
            assertTrue(pane.graph().getCellForId(EX + "pizza1") == null, pane.said());
            return null;
        });
    }

    private JTabbedPane tabs() throws Exception {
        java.lang.reflect.Field field = SheetEditorView.class.getDeclaredField("sheets");
        field.setAccessible(true);
        return (JTabbedPane) field.get(view);
    }

    private void selectTab(String name) {
        try {
            JTabbedPane tabs = tabs();
            for (int at = 0; at < tabs.getTabCount(); at++) {
                if (tabs.getTitleAt(at).equals(name)) {
                    tabs.setSelectedIndex(at);
                }
            }
        } catch (Exception cannot) {
            throw new IllegalStateException(cannot);
        }
    }
}

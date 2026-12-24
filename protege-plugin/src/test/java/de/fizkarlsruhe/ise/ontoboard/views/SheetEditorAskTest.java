package de.fizkarlsruhe.ise.ontoboard.views;

import static de.fizkarlsruhe.ise.ontoboard.views.SuggestingEditorTest.onTheEventThread;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import de.fizkarlsruhe.ise.ontoboard.assistant.context.ContextItem;
import de.fizkarlsruhe.ise.ontoboard.assistant.session.Questions;
import de.fizkarlsruhe.ise.ontoboard.menu.ResultDialog;
import de.fizkarlsruhe.ise.ontoboard.sheet.SheetAudit;
import de.fizkarlsruhe.ise.ontoboard.sheet.SheetBook;
import de.fizkarlsruhe.ise.ontoboard.sheet.SheetTableModel;
import java.awt.Component;
import java.awt.Container;
import java.awt.GraphicsEnvironment;
import java.awt.event.MouseListener;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import javax.swing.AbstractButton;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.JTabbedPane;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * S4 (1.159.0, C5): the sheet editor asks the assistant about its findings - a row's from the
 * right-click menu, right after "Why is this marked?"; the findings shown from the fixes bar - the
 * rows a chip, asked with the question about findings. With no assistant to ask, nothing offers to.
 */
class SheetEditorAskTest {

    private static final String WHY = "Why is this marked?";
    private static final String ASK_ROW = "Ask the assistant about this finding";
    private static final String ASK = "Ask the assistant";
    private static final String ASK_ROWS = "Ask the assistant for rows like this";
    private static final String ASK_FIX = "Ask the assistant for a fix";

    @TempDir
    File folder;

    /** What the assistant was asked: each question, and the chips it came with. */
    static final class Asked implements ResultDialog.Asking {
        final List<List<ContextItem>> chips =
                Collections.synchronizedList(new ArrayList<List<ContextItem>>());
        final List<String> questions = Collections.synchronizedList(new ArrayList<String>());

        @Override
        public void ask(List<ContextItem> with, String question) {
            chips.add(with);
            questions.add(question);
        }
    }

    @Test
    void askIsBesideWhyIsThisMarked() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "the editor needs a display");
        Asked asked = new Asked();
        final SheetEditorView view = opened(asked, true);
        List<String> items = onTheEventThread(() -> texts(menuAtTheFinding(view)));
        int why = items.indexOf(WHY);
        assertTrue(why >= 0 && why + 1 < items.size(), "the marked cell's menu: " + items);
        assertEquals(ASK_ROW, items.get(why + 1), "right after " + WHY + ": " + items);

        onTheEventThread(() -> {
            item(menuAtTheFinding(view), ASK_ROW).doClick();
            return null;
        });
        assertEquals(Collections.singletonList(Questions.explainFindings()), asked.questions);
        assertEquals(1, asked.chips.get(0).size(), "one chip: " + asked.chips);
        ContextItem chip = asked.chips.get(0).get(0);
        assertEquals("Rows of pizzas", chip.getTitle());
        assertTrue(chip.getText().contains("Row 4: ")
                && chip.getText().contains("nothing called this"), chip.getText());
        assertFalse(chip.getText().contains("Row 3: ") || chip.getText().contains("Row 5: "),
                "its row alone: " + chip.getText());
    }

    @Test
    void theFixesBarAsksAboutTheFindingsShown() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "the editor needs a display");
        Asked asked = new Asked();
        final SheetEditorView view = opened(asked, true);
        onTheEventThread(() -> {
            AbstractButton ask = button(view, ASK);
            assertNotNull(ask, "the fixes bar offers to ask: " + buttons(view));
            ask.doClick();
            return null;
        });
        assertEquals(Collections.singletonList(Questions.explainFindings()), asked.questions);
        ContextItem chip = asked.chips.get(0).get(0);
        assertEquals("Rows of pizzas", chip.getTitle());
        assertTrue(chip.getText().contains("Row 4: ") && chip.getText().contains("Row 5: "),
                chip.getText());
        assertFalse(chip.getText().contains("Row 3: "),
                "the rows with a finding, nothing chosen: " + chip.getText());

        onTheEventThread(() -> {
            SheetTable table = table(view, "pizzas");
            JTabbedPane tabs = (JTabbedPane) SwingUtilities.getAncestorOfClass(JTabbedPane.class,
                    table);
            for (int tab = 0; tab < tabs.getTabCount(); tab++) {
                if (SwingUtilities.isDescendingFrom(table, tabs.getComponentAt(tab))) {
                    tabs.setSelectedIndex(tab);
                }
            }
            SheetTableModel model = (SheetTableModel) table.getModel();
            for (int row = 0; row < model.getRowCount(); row++) {
                if (model.sheetRowOf(row) == 5) {
                    table.setRowSelectionInterval(row, row);
                }
            }
            button(view, ASK).doClick();
            return null;
        });
        String chosen = asked.chips.get(1).get(0).getText();
        assertTrue(chosen.contains("Row 5: ") && !chosen.contains("Row 4: "),
                "the row chosen, with its finding: " + chosen);
    }

    /**
     * S6 (1.159.0, C5): a data row's right-click asks the assistant for rows like it - the row, or
     * the rows chosen when it is among them - asked with the fill prompt.
     */
    @Test
    void aRowsMenuAsksForRowsLikeIt() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "the editor needs a display");
        Asked asked = new Asked();
        final SheetEditorView view = opened(asked, true);
        List<String> items = onTheEventThread(() -> texts(menuAt(view, 3)));
        assertTrue(items.contains(ASK_ROWS), "an unmarked row's menu: " + items);

        onTheEventThread(() -> {
            item(menuAt(view, 3), ASK_ROWS).doClick();
            return null;
        });
        assertEquals(Collections.singletonList(Questions.fillSheet()), asked.questions);
        ContextItem chip = asked.chips.get(0).get(0);
        assertEquals("Rows of pizzas", chip.getTitle());
        assertTrue(chip.getText().contains("Row 3: ") && !chip.getText().contains("Row 4: "),
                "its row alone: " + chip.getText());

        onTheEventThread(() -> {
            choose(view, 3, 4);
            item(menuAt(view, 4), ASK_ROWS).doClick();
            return null;
        });
        String chosen = asked.chips.get(1).get(0).getText();
        assertTrue(chosen.contains("Row 3: ") && chosen.contains("Row 4: ")
                && !chosen.contains("Row 5: "), "the rows chosen: " + chosen);

        onTheEventThread(() -> {
            item(menuAt(view, 5), ASK_ROWS).doClick();
            return null;
        });
        String clicked = asked.chips.get(2).get(0).getText();
        assertTrue(clicked.contains("Row 5: ") && !clicked.contains("Row 3: "),
                "a row not among those chosen goes alone: " + clicked);
    }

    /**
     * 1.160.0, F5: rows like a row are asked with the sheet's labels beside the row, so that the
     * model can propose no row the sheet has already.
     */
    @Test
    void fillSendsTheRowsAndTheLabels() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "the editor needs a display");
        Asked asked = new Asked();
        final SheetEditorView view = opened(asked, true);

        onTheEventThread(() -> {
            item(menuAt(view, 3), ASK_ROWS).doClick();
            return null;
        });

        List<ContextItem> chips = asked.chips.get(0);
        assertEquals(2, chips.size(), "the row and the labels: " + chips);
        assertEquals("Rows of pizzas", chips.get(0).getTitle());
        assertEquals("Labels in pizzas", chips.get(1).getTitle());
        assertTrue(chips.get(1).getText().contains("margherita")
                && chips.get(1).getText().contains("odder pizza"), chips.get(1).getText());
    }

    /**
     * S7 (1.159.0, C5): a finding OntoBoard cannot fix itself is asked for a fix, right after it is
     * asked about - its row a chip, asked with the clean prompt. One OntoBoard fixes offers its own
     * change instead.
     */
    @Test
    void aFindingOntoBoardCannotFixAsksForAFix() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "the editor needs a display");
        Asked asked = new Asked();
        final SheetEditorView view = opened(asked, true);
        assertFalse(onTheEventThread(() -> findingOf(view, 4)).isFixable(),
                "row 4's finding is one OntoBoard cannot fix");
        List<String> items = onTheEventThread(() -> texts(menuAtTheFinding(view)));
        int about = items.indexOf(ASK_ROW);
        assertTrue(about >= 0 && about + 1 < items.size(), items.toString());
        assertEquals(ASK_FIX, items.get(about + 1), "right after " + ASK_ROW + ": " + items);

        onTheEventThread(() -> {
            item(menuAtTheFinding(view), ASK_FIX).doClick();
            return null;
        });
        assertEquals(Collections.singletonList(Questions.cleanSheet()), asked.questions);
        ContextItem chip = asked.chips.get(0).get(0);
        assertEquals("Rows of pizzas", chip.getTitle());
        assertTrue(chip.getText().contains("Row 4: ") && !chip.getText().contains("Row 5: "),
                "its row alone: " + chip.getText());

        assertTrue(onTheEventThread(() -> findingOf(view, 6)).isFixable(),
                "row 6's doubled space is one OntoBoard fixes");
        List<String> fixable = onTheEventThread(() -> texts(menuAtTheFindingOf(view, 6)));
        assertTrue(fixable.get(0).startsWith("Change to"), "its own fix: " + fixable);
        assertTrue(fixable.contains(ASK_ROW), "still asked about: " + fixable);
        assertFalse(fixable.contains(ASK_FIX), "no fix asked for: " + fixable);
    }

    /**
     * No assistant: told so, or outside Protégé, where there is no workspace - the finding is
     * still marked and explained, and nothing offers to ask.
     */
    @Test
    void withNoAssistantNothingOffersToAsk() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "the editor needs a display");
        for (boolean told : new boolean[] {true, false}) {
            final SheetEditorView view = opened(null, told);
            List<String> items = onTheEventThread(() -> texts(menuAtTheFinding(view)));
            assertTrue(items.contains(WHY), "still marked: " + items);
            assertFalse(items.contains(ASK_ROW), "told " + told + ": " + items);
            assertFalse(items.contains(ASK_FIX), "told " + told + ": " + items);
            assertFalse(onTheEventThread(() -> texts(menuAt(view, 3))).contains(ASK_ROWS),
                    "told " + told + ": no rows asked for");
            assertNull(onTheEventThread(() -> button(view, ASK)),
                    "told " + told + ": no Ask in the fixes bar");
        }
    }

    /** An assistant with no model set up: the question waits in its box, and it says so. */
    static final class NoModel implements ResultDialog.Asking {
        final List<String> questions = Collections.synchronizedList(new ArrayList<String>());

        @Override
        public void ask(List<ContextItem> with, String question) {
            questions.add(question);
        }

        @Override
        public void ask(List<ContextItem> with, String question,
                java.util.function.Consumer<de.fizkarlsruhe.ise.ontoboard.assistant.host.Asked>
                        heard) {
            ask(with, question);
            heard.accept(de.fizkarlsruhe.ise.ontoboard.assistant.host.Asked.WAITS_NO_MODEL);
        }
    }

    /**
     * A question that waits in the assistant's box is not called asked (1.160.0, M26): with no
     * model set up the Sheets tab said "Asked the assistant about 2 rows of pizzas: the answer
     * comes in its column", and no answer came.
     */
    @Test
    void aQuestionThatWaitsIsNotCalledAsked() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "the editor needs a display");
        NoModel asking = new NoModel();
        final SheetEditorView view = opened(asking, true);

        String said = onTheEventThread(() -> {
            button(view, ASK).doClick();
            return view.statusText();
        });

        assertEquals(1, asking.questions.size(), "asked once");
        assertFalse(said.contains("Asked"), said);
        assertTrue(said.contains("waits") && said.contains("no model"), said);
    }

    /** The editor, built as Protégé builds it, on two sheets: rows 4 and 5 of pizzas marked. */
    private SheetEditorView opened(final ResultDialog.Asking asking, final boolean told)
            throws Exception {
        write("pizzas.tsv", "ID\tLabel\tKind\tToppings\n"
                + "ID\tLABEL\tTYPE\tI 'has topping'\n"
                + "ex:margherita\tmargherita\tex:Pizza\tex:tomato\n"
                + "ex:odd\todd pizza\tex:Pizza\tnothing called this\n"
                + "ex:odder\todder pizza\tex:Pizza\tnothing called that\n"
                + "ex:spaced\ttwo  spaces\tex:Pizza\tex:tomato\n");
        write("toppings.tsv", "ID\tLabel\tKind\n"
                + "ID\tLABEL\tTYPE\n"
                + "ex:tomato\ttomato\tex:Topping\n");
        final SheetBook book = SheetBook.open(folder)
                .against(SheetGraphPanelTest.pizzeria(), "the open ontology");
        return onTheEventThread(() -> {
            SheetEditorView view = new SheetEditorView();
            java.lang.reflect.Method build = SheetEditorView.class.getDeclaredMethod("buildView");
            build.setAccessible(true);
            build.invoke(view);
            if (told) {
                view.askWith(asking);
            }
            view.open(book);
            return view;
        });
    }

    /** The menu a right-click shows on the marked cell of row 4 of pizzas. */
    private static JPopupMenu menuAtTheFinding(SheetEditorView view) {
        return menuAtTheFindingOf(view, 4);
    }

    /** The menu a right-click shows on the first marked cell of a row of pizzas. */
    private static JPopupMenu menuAtTheFindingOf(SheetEditorView view, int sheetRow) {
        SheetTable table = table(view, "pizzas");
        SheetTableModel model = (SheetTableModel) table.getModel();
        for (int row = 0; row < model.getRowCount(); row++) {
            if (model.sheetRowOf(row) != sheetRow) {
                continue;
            }
            for (int column = 0; column < model.getColumnCount(); column++) {
                if (model.findingAt(row, column) != null) {
                    return rightClick(table).menu(row, table.convertColumnIndexToView(column));
                }
            }
        }
        throw new AssertionError("row " + sheetRow + " of pizzas has no marked cell");
    }

    /** The first finding of a row of pizzas. */
    private static SheetAudit.Finding findingOf(SheetEditorView view, int sheetRow) {
        SheetTable table = table(view, "pizzas");
        SheetTableModel model = (SheetTableModel) table.getModel();
        for (int row = 0; row < model.getRowCount(); row++) {
            if (model.sheetRowOf(row) != sheetRow) {
                continue;
            }
            for (int column = 0; column < model.getColumnCount(); column++) {
                if (model.findingAt(row, column) != null) {
                    return model.findingAt(row, column);
                }
            }
        }
        throw new AssertionError("row " + sheetRow + " of pizzas has no marked cell");
    }

    /** The menu a right-click shows on the Label cell of a row of pizzas. */
    private static JPopupMenu menuAt(SheetEditorView view, int sheetRow) {
        SheetTable table = table(view, "pizzas");
        SheetTableModel model = (SheetTableModel) table.getModel();
        for (int row = 0; row < model.getRowCount(); row++) {
            if (model.sheetRowOf(row) == sheetRow) {
                return rightClick(table).menu(row, table.convertColumnIndexToView(1));
            }
        }
        throw new AssertionError("pizzas has no row " + sheetRow);
    }

    /** Shows pizzas and chooses these of its rows. */
    private static void choose(SheetEditorView view, int... sheetRows) {
        SheetTable table = table(view, "pizzas");
        JTabbedPane tabs = (JTabbedPane) SwingUtilities.getAncestorOfClass(JTabbedPane.class,
                table);
        for (int tab = 0; tab < tabs.getTabCount(); tab++) {
            if (SwingUtilities.isDescendingFrom(table, tabs.getComponentAt(tab))) {
                tabs.setSelectedIndex(tab);
            }
        }
        SheetTableModel model = (SheetTableModel) table.getModel();
        table.clearSelection();
        for (int row = 0; row < model.getRowCount(); row++) {
            for (int wanted : sheetRows) {
                if (model.sheetRowOf(row) == wanted) {
                    table.addRowSelectionInterval(row, row);
                }
            }
        }
    }

    private static SheetEditorView.RightClick rightClick(SheetTable table) {
        for (MouseListener listener : table.getMouseListeners()) {
            if (listener instanceof SheetEditorView.RightClick) {
                return (SheetEditorView.RightClick) listener;
            }
        }
        throw new AssertionError("the table has no right-click menu");
    }

    private static SheetTable table(Container in, String sheet) {
        for (Component child : in.getComponents()) {
            if (child instanceof SheetTable && ((SheetTable) child).getModel()
                    instanceof SheetTableModel && sheet.equals(((SheetTableModel)
                            ((SheetTable) child).getModel()).getSheetName())) {
                return (SheetTable) child;
            }
            if (child instanceof Container) {
                SheetTable deeper = table((Container) child, sheet);
                if (deeper != null) {
                    return deeper;
                }
            }
        }
        return null;
    }

    /** A button with this text, not a menu's item; null where there is none. */
    private static AbstractButton button(Container in, String text) {
        for (Component child : in.getComponents()) {
            if (child instanceof AbstractButton && !(child instanceof JMenuItem)
                    && text.equals(((AbstractButton) child).getText())) {
                return (AbstractButton) child;
            }
            if (child instanceof Container) {
                AbstractButton deeper = button((Container) child, text);
                if (deeper != null) {
                    return deeper;
                }
            }
        }
        return null;
    }

    private static List<String> buttons(Container in) {
        List<String> texts = new ArrayList<String>();
        for (Component child : in.getComponents()) {
            if (child instanceof AbstractButton) {
                texts.add(((AbstractButton) child).getText());
            }
            if (child instanceof Container) {
                texts.addAll(buttons((Container) child));
            }
        }
        return texts;
    }

    private static List<String> texts(JPopupMenu menu) {
        List<String> texts = new ArrayList<String>();
        for (Component part : menu.getComponents()) {
            if (part instanceof JMenuItem) {
                texts.add(((JMenuItem) part).getText());
            }
        }
        return texts;
    }

    private static JMenuItem item(JPopupMenu menu, String text) {
        for (Component part : menu.getComponents()) {
            if (part instanceof JMenuItem && text.equals(((JMenuItem) part).getText())) {
                return (JMenuItem) part;
            }
        }
        throw new AssertionError("no " + text + " in " + texts(menu));
    }

    private void write(String name, String text) throws Exception {
        Files.write(new File(folder, name).toPath(), text.getBytes(StandardCharsets.UTF_8));
    }
}

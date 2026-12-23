package de.fizkarlsruhe.ise.ontoboard.menu;

import static de.fizkarlsruhe.ise.ontoboard.menu.FindTermsWindowTest.onTheEventThread;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.assistant.context.ContextItem;
import de.fizkarlsruhe.ise.ontoboard.assistant.session.Questions;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dialog;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.Window;
import java.awt.event.MouseEvent;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import javax.swing.AbstractButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.semanticweb.owlapi.model.IRI;

/**
 * N13 (1.158.0): a result that failed or warned can be asked about - all of it from "Ask the
 * assistant" beside Save report..., one row from the table's right-click - and asking leaves the
 * dialog open, modeless, beside the column, so its Fix buttons can still be pressed.
 */
class ResultDialogTest {

    static final Supplier<Collection<String>> NO_KEYS = Collections::<String>emptyList;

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

    /** A build that stopped: more rows and log than a chip holds. */
    private static OperationResult failedBuild() {
        OperationResult.Builder build = OperationResult.of("Build")
                .columns("rule", "term", "message");
        for (int i = 1; i <= 200; i++) {
            build.row("missing_definition", "term " + i, "Term " + i + " has no definition.");
        }
        for (int i = 1; i <= 200; i++) {
            build.note("log line " + i + " of the make run, saying what it did at this step");
        }
        return build.failed("make prepare_release stopped: 200 terms have no definition.")
                .build();
    }

    private static final String MARGHERITA = "http://example.org/pizza#Margherita";
    private static final String AMERICANA = "http://example.org/pizza#Americana";

    /** A quality report that warned: three rows, two of them about a term. */
    private static OperationResult warnedReport() {
        return OperationResult.of("Quality report").columns("rule", "term", "message")
                .rowAbout(MARGHERITA, "missing_definition", "margherita", "No definition.")
                .row("ontology_iri", "", "The ontology IRI does not resolve.")
                .rowAbout(AMERICANA, "missing_label", "americana", "No label.")
                .summary("3 violations of the ROBOT report.").warn("3 violations.").build();
    }

    /** A clean one: nothing to ask about. */
    private static OperationResult cleanReport() {
        return OperationResult.of("Quality report").columns("rule", "term", "message")
                .rowAbout(MARGHERITA, "info", "margherita", "Fine.")
                .summary("No violations.").build();
    }

    @Test
    void onlyAFailedOrWarnedResultHasAskTheAssistant() {
        Asked asked = new Asked();
        for (OperationResult result : Arrays.asList(failedBuild(), warnedReport())) {
            JOptionPane pane = ResultDialog.pane(null, result, asked, NO_KEYS);
            assertEquals(Arrays.asList("Ask the assistant", "Save report...", "Close"),
                    optionTexts(pane), result.getStatus().toString());
            assertNotNull(rowItem(find((Container) pane.getMessage(), JTable.class)),
                    "and its rows are asked about on a right-click: " + result.getStatus());
        }
        JOptionPane clean = ResultDialog.pane(null, cleanReport(), asked, NO_KEYS);
        assertEquals(Arrays.asList("Save report...", "Close"), optionTexts(clean));
        assertNull(rowItem(find((Container) clean.getMessage(), JTable.class)),
                "a clean result's rows are not asked about");
        JOptionPane nobody = ResultDialog.pane(null, failedBuild(), null, NO_KEYS);
        assertEquals(Arrays.asList("Save report...", "Close"), optionTexts(nobody),
                "with no assistant to ask, no button");
        assertNull(rowItem(find((Container) nobody.getMessage(), JTable.class)));
        assertTrue(asked.questions.isEmpty(), "nothing asked by showing it");
    }

    /** A sheet check that found something: it succeeded, and lists findings to fix (S4). */
    private static OperationResult sheetFindings() {
        return OperationResult.of("Check sheets")
                .columns("Where", "What", "Cell", "Change it to", "Why").listsFindings()
                .row("pizzas row 4, Toppings", "Unresolved reference", "nothing called this", "",
                        "Nothing is called \"nothing called this\".")
                .summary("1 finding in 2 sheets.").build();
    }

    /**
     * S4 (1.159.0, C5): a result that lists findings - a sheet check's - is asked about though it
     * succeeded: all of it from Ask the assistant, a row from the table's right-click, each with
     * the question about findings. A check with nothing to list is not.
     */
    @Test
    void aResultThatListsFindingsCanBeAskedAbout() {
        Asked asked = new Asked();
        OperationResult findings = sheetFindings();
        JOptionPane pane = ResultDialog.pane(null, findings, asked, NO_KEYS);
        assertEquals(Arrays.asList("Ask the assistant", "Save report...", "Close"),
                optionTexts(pane), "though it " + findings.getStatus());
        JTable table = find((Container) pane.getMessage(), JTable.class);
        assertNotNull(rowItem(table), "and its rows on a right-click");

        ((AbstractButton) pane.getOptions()[0]).doClick();
        table.setRowSelectionInterval(0, 0);
        rowItem(table).doClick();
        assertEquals(Arrays.asList(Questions.explainFindings(), Questions.explainFindings()),
                asked.questions);

        OperationResult none = OperationResult.of("Check sheets")
                .columns("Where", "What", "Cell", "Change it to", "Why").listsFindings()
                .summary("Nothing to report in 2 sheets.").build();
        assertFalse(none.listsFindings(), "no rows, nothing listed");
        assertEquals(Arrays.asList("Save report...", "Close"),
                optionTexts(ResultDialog.pane(null, none, asked, NO_KEYS)));
    }

    /**
     * Check sheets... keeps its status - it succeeded, findings or not - and says that what it
     * lists are findings (S4).
     */
    @Test
    void itsStatusIsUnchanged(@TempDir File folder) throws Exception {
        File pizzas = new File(folder, "pizzas.tsv");
        Files.write(pizzas.toPath(), ("ID\tLabel\tToppings\n"
                + "ID\tLABEL\tI 'has topping'\n"
                + "ex:odd\todd pizza\tnothing called this\n").getBytes(StandardCharsets.UTF_8));
        SheetCheckAction check = new SheetCheckAction();
        java.lang.reflect.Field chosen = SheetCheckAction.class.getDeclaredField("folder");
        chosen.setAccessible(true);
        chosen.set(check, folder);

        OperationResult found = check.run(null);
        assertEquals(OperationResult.Status.SUCCEEDED, found.getStatus(), found.getSummary());
        assertTrue(found.listsFindings(), found.getSummary() + " " + found.getRows());

        Files.write(pizzas.toPath(), ("ID\tLabel\n"
                + "ID\tLABEL\n"
                + "ex:odd\todd pizza\n").getBytes(StandardCharsets.UTF_8));
        OperationResult clean = check.run(null);
        assertEquals(OperationResult.Status.SUCCEEDED, clean.getStatus(), clean.getSummary());
        assertFalse(clean.listsFindings(), clean.getSummary() + " " + clean.getRows());
    }

    /**
     * Pressed, Ask the assistant sends the result as the dialog shows it - capped, saying what it
     * left out - with the question about a result. The dialog then goes on modeless and stays open;
     * what waits on it goes on only once it is closed, as before.
     */
    @Test
    void askingSendsWhatTheDialogShowsAndLeavesItOpenModeless() throws Exception {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(), "a dialog needs a display");
        OperationResult result = failedBuild();
        Asked asked = new Asked();
        AtomicBoolean returned = new AtomicBoolean();
        SwingUtilities.invokeLater(() -> ResultDialog.show(null, result, asked, NO_KEYS,
                () -> returned.set(true)));
        try {
            JDialog dialog = shownDialog("OntoBoard: Build");
            assertTrue(onTheEventThread(dialog::isModal), "modal until asked");

            onTheEventThread(() -> {
                button(dialog, "Ask the assistant").doClick();
                return null;
            });
            onTheEventThread(() -> null);

            assertEquals(1, asked.chips.size(), asked.questions.toString());
            List<ContextItem> chips = asked.chips.get(0);
            ContextItem shown = ResultContext.of(result, NO_KEYS.get()).get(0);
            assertEquals(1, chips.size(), chips.toString());
            assertEquals("Result: Build failed", chips.get(0).getTitle());
            assertEquals(shown.getText(), chips.get(0).getText());
            assertTrue(chips.get(0).getText().contains(" more rows, not sent."),
                    "capped, saying what it left out: " + chips.get(0).getText());
            assertEquals(Questions.explainResult(), asked.questions.get(0));

            assertEquals(Dialog.ModalityType.MODELESS, onTheEventThread(dialog::getModalityType));
            assertTrue(onTheEventThread(dialog::isVisible), "still open, beside the column");
            assertFalse(onTheEventThread(() -> button(dialog, "Ask the assistant").isEnabled()),
                    "asked once");
            assertFalse(returned.get(), "what waits on it goes on once it is closed, as before");

            onTheEventThread(() -> {
                button(dialog, "Close").doClick();
                return null;
            });
            waitFor(returned::get, "what waited on it to go on once it was closed");
            assertFalse(onTheEventThread(dialog::isDisplayable), "and the dialog is gone");
        } finally {
            closeAll("OntoBoard: Build");
        }
    }

    /**
     * A fix's own result is shown over the dialog its button is in (self-review): it can be asked
     * about too, and asked, both go on modeless and stay open, so the column can be used beside
     * them. Closing the first closes both, and what waits on the first goes on.
     */
    @Test
    void aFixsResultCanBeAskedAboutAndLeavesBothOpenModeless() throws Exception {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(), "a dialog needs a display");
        OperationResult.Fix declare = new OperationResult.Fix() {
            @Override
            public String label() {
                return "Declare it";
            }

            @Override
            public OperationResult apply() {
                return OperationResult.of("Declare it")
                        .failed("The configuration could not be written.").build();
            }
        };
        OperationResult imports = OperationResult.of("Imports").columns("Import", "Resolved to")
                .row("https://example.invalid/whole.owl", "whole.owl")
                .warn("https://example.invalid/whole.owl is imported by the edit file, and the "
                        + "project's configuration does not declare it.", declare)
                .summary("1 import is not declared.").build();
        Asked asked = new Asked();
        AtomicBoolean returned = new AtomicBoolean();
        SwingUtilities.invokeLater(() -> ResultDialog.show(null, imports, asked, NO_KEYS,
                () -> returned.set(true)));
        try {
            JDialog first = shownDialog("OntoBoard: Imports");
            onTheEventThread(() -> {
                button(first, "Declare it").doClick();
                return null;
            });
            JDialog second = shownDialog("OntoBoard: Declare it");
            assertTrue(onTheEventThread(() -> second.getOwner() == first), "over the first");

            onTheEventThread(() -> {
                button(second, "Ask the assistant").doClick();
                return null;
            });
            onTheEventThread(() -> null);

            assertEquals(1, asked.chips.size(), asked.questions.toString());
            assertEquals("Result: Declare it failed", asked.chips.get(0).get(0).getTitle());
            for (JDialog each : Arrays.asList(first, second)) {
                assertEquals(Dialog.ModalityType.MODELESS, onTheEventThread(each::getModalityType),
                        each.getTitle());
                assertTrue(onTheEventThread(each::isVisible), "still open: " + each.getTitle());
            }
            assertFalse(returned.get(), "what waits on the first goes on once it is closed");

            onTheEventThread(() -> {
                button(first, "Close").doClick();
                return null;
            });
            waitFor(returned::get, "what waited on the first to go on once it was closed");
            assertFalse(onTheEventThread(first::isDisplayable), "the first is gone");
            assertFalse(onTheEventThread(second::isDisplayable), "and the one over it");
        } finally {
            closeAll("OntoBoard: Declare it");
            closeAll("OntoBoard: Imports");
        }
    }

    /**
     * F9 (N6, 1.159.0): two results asked about stay open, modeless, beside the column. The first
     * closed lets what waited on it go on at once - its command's next step - while the second is
     * still open; it no longer waits until the second is closed too.
     */
    @Test
    void aResultClosedFirstLetsItsCallerGoOnWhileAnotherStaysOpen() throws Exception {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(), "a dialog needs a display");
        Asked asked = new Asked();
        AtomicBoolean firstWentOn = new AtomicBoolean();
        AtomicBoolean secondWentOn = new AtomicBoolean();
        SwingUtilities.invokeLater(() -> ResultDialog.show(null, failedBuild(), asked, NO_KEYS,
                () -> firstWentOn.set(true)));
        try {
            JDialog first = shownDialog("OntoBoard: Build");
            onTheEventThread(() -> {
                button(first, "Ask the assistant").doClick();
                return null;
            });
            SwingUtilities.invokeLater(() -> ResultDialog.show(null, warnedReport(), asked,
                    NO_KEYS, () -> secondWentOn.set(true)));
            JDialog second = shownDialog("OntoBoard: Quality report");
            onTheEventThread(() -> {
                button(second, "Ask the assistant").doClick();
                return null;
            });
            onTheEventThread(() -> null);
            assertEquals(2, asked.chips.size(), asked.questions.toString());
            assertFalse(firstWentOn.get(), "nothing goes on while both are open");

            onTheEventThread(() -> {
                button(first, "Close").doClick();
                return null;
            });
            waitFor(firstWentOn::get, "what waited on the first to go on once it was closed");
            assertTrue(onTheEventThread(second::isVisible), "while the second is still open");
            assertFalse(secondWentOn.get(), "and what waits on the second still waits");

            onTheEventThread(() -> {
                button(second, "Close").doClick();
                return null;
            });
            waitFor(secondWentOn::get, "what waited on the second to go on once it was closed");
        } finally {
            closeAll("OntoBoard: Quality report");
            closeAll("OntoBoard: Build");
        }
    }

    /**
     * F9 (N6): a result asked about waits beside the column. Its window closed meanwhile - Protégé
     * closed with it open: hidden, then disposed - takes it away, and what waited on it does not go
     * on against a window that is gone.
     */
    @Test
    void aCallerDoesNotGoOnOnceItsWindowIsGone() throws Exception {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(), "a dialog needs a display");
        JFrame window = onTheEventThread(() -> {
            JFrame frame = new JFrame("OntoBoard test: a workspace's window");
            frame.setBounds(0, 0, 320, 200);
            frame.setVisible(true);
            return frame;
        });
        Asked asked = new Asked();
        AtomicBoolean wentOn = new AtomicBoolean();
        SwingUtilities.invokeLater(() -> ResultDialog.show(window, failedBuild(), asked, NO_KEYS,
                () -> wentOn.set(true)));
        try {
            JDialog dialog = shownDialog("OntoBoard: Build");
            onTheEventThread(() -> {
                button(dialog, "Ask the assistant").doClick();
                return null;
            });
            onTheEventThread(() -> null);
            assertTrue(onTheEventThread(dialog::isVisible), "asked, it waits beside the column");

            onTheEventThread(() -> {
                window.setVisible(false);
                return null;
            });
            onTheEventThread(() -> {
                window.dispose();
                return null;
            });
            onTheEventThread(() -> null);
            assertFalse(onTheEventThread(dialog::isDisplayable), "gone with its window");
            assertFalse(wentOn.get(), "what waited on it does not go on");
        } finally {
            closeAll("OntoBoard: Build");
            onTheEventThread(() -> {
                window.dispose();
                return null;
            });
        }
    }

    /**
     * A right-click on a row asks about that row - the row it is, however the table is sorted -
     * with its term as a chip beside it, and the question about a row.
     */
    @Test
    void aRowsAskCarriesItsTerm() throws Exception {
        OperationResult result = warnedReport();
        Asked asked = new Asked();
        onTheEventThread(() -> {
            JPanel content = ResultDialog.buildContent(result, fixable -> { }, null, asked,
                    NO_KEYS);
            JTable table = find(content, JTable.class);
            // Sorted by its rule: the second row shown is the model's third, the americana's.
            table.getRowSorter().toggleSortOrder(0);
            table.setSize(680, 300);
            table.doLayout();
            int view = 1;
            int model = table.convertRowIndexToModel(view);
            assertEquals(2, model, "the table is sorted");
            assertNotEquals(view, model);

            Rectangle cell = table.getCellRect(view, 2, false);
            MouseEvent rightClick = new MouseEvent(table, MouseEvent.MOUSE_PRESSED,
                    System.currentTimeMillis(), MouseEvent.BUTTON3_DOWN_MASK,
                    cell.x + 2, cell.y + 2, 1, true, MouseEvent.BUTTON3);
            table.getPopupLocation(rightClick);
            assertEquals(view, table.getSelectedRow(), "the right-click chose its row");
            JMenuItem item = rowItem(table);
            assertEquals("Ask the assistant about this row", item.getText());
            item.doClick();
            return null;
        });

        assertEquals(1, asked.chips.size(), asked.questions.toString());
        List<ContextItem> chips = asked.chips.get(0);
        List<ContextItem> expected = ResultContext.ofRow(result, 2, NO_KEYS.get());
        assertEquals(2, chips.size(), chips.toString());
        assertEquals("Result: Quality report finished with warnings - row 3",
                chips.get(0).getTitle());
        assertEquals(expected.get(0).getText(), chips.get(0).getText());
        assertTrue(chips.get(0).getText().contains("\nterm: americana\n"), chips.toString());
        assertEquals(ContextItem.term(IRI.create(AMERICANA), false), chips.get(1));
        assertEquals(Questions.explainRow(), asked.questions.get(0));
    }

    // ------------------------------------------------------------------------------------- helpers

    /** The options under a question, as their buttons say them. */
    static List<String> optionTexts(JOptionPane pane) {
        List<String> texts = new ArrayList<String>();
        Object[] options = pane.getOptions();
        if (options != null) {
            for (Object option : options) {
                texts.add(option instanceof AbstractButton ? ((AbstractButton) option).getText()
                        : String.valueOf(option));
            }
        }
        return texts;
    }

    /** The option that is a button saying this. */
    static AbstractButton option(JOptionPane pane, String text) {
        for (Object option : pane.getOptions()) {
            if (option instanceof AbstractButton
                    && text.equals(((AbstractButton) option).getText())) {
                return (AbstractButton) option;
            }
        }
        throw new AssertionError("no option " + text + " in " + optionTexts(pane));
    }

    /** The table's right-click item that asks about a row, or null when it has none. */
    static JMenuItem rowItem(JTable table) {
        if (table.getComponentPopupMenu() == null) {
            return null;
        }
        for (Component part : table.getComponentPopupMenu().getComponents()) {
            if (part instanceof JMenuItem
                    && ((JMenuItem) part).getText().startsWith("Ask the assistant")) {
                return (JMenuItem) part;
            }
        }
        return null;
    }

    static <T extends Component> T find(Container in, Class<T> type) {
        for (Component child : in.getComponents()) {
            if (type.isInstance(child)) {
                return type.cast(child);
            }
            if (child instanceof Container) {
                T deeper = find((Container) child, type);
                if (deeper != null) {
                    return deeper;
                }
            }
        }
        return null;
    }

    private static AbstractButton button(Container in, String text) {
        AbstractButton found = buttonOrNull(in, text);
        if (found == null) {
            throw new AssertionError("no button " + text);
        }
        return found;
    }

    private static AbstractButton buttonOrNull(Container in, String text) {
        for (Component child : in.getComponents()) {
            if (child instanceof AbstractButton
                    && text.equals(((AbstractButton) child).getText())) {
                return (AbstractButton) child;
            }
            if (child instanceof Container) {
                AbstractButton deeper = buttonOrNull((Container) child, text);
                if (deeper != null) {
                    return deeper;
                }
            }
        }
        return null;
    }

    /** The dialog of this title once it is on screen, for at most 15 seconds. */
    private static JDialog shownDialog(String title) throws Exception {
        long until = System.currentTimeMillis() + 15000;
        while (true) {
            JDialog found = onTheEventThread(() -> {
                for (Window window : Window.getWindows()) {
                    if (window instanceof JDialog && window.isShowing()
                            && title.equals(((JDialog) window).getTitle())) {
                        return (JDialog) window;
                    }
                }
                return null;
            });
            if (found != null) {
                return found;
            }
            if (System.currentTimeMillis() > until) {
                throw new AssertionError("waited 15 s for " + title);
            }
            Thread.sleep(20);
        }
    }

    private static void closeAll(String title) throws Exception {
        onTheEventThread(() -> {
            for (Window window : Window.getWindows()) {
                if (window instanceof JDialog && title.equals(((JDialog) window).getTitle())) {
                    window.dispose();
                }
            }
            return null;
        });
    }

    private static void waitFor(Callable<Boolean> condition, String what) throws Exception {
        long until = System.currentTimeMillis() + 15000;
        while (!condition.call()) {
            if (System.currentTimeMillis() > until) {
                throw new AssertionError("waited 15 s for " + what);
            }
            Thread.sleep(20);
        }
    }

    /** Laid out at its own size, as a dialog lays its pane out. */
    static void laidOut(JComponent component) {
        component.setSize(component.getPreferredSize());
        component.addNotify();
        component.validate();
    }
}

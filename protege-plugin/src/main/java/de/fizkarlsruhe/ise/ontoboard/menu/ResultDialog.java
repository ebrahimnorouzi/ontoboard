package de.fizkarlsruhe.ise.ontoboard.menu;

import de.fizkarlsruhe.ise.ontoboard.assistant.context.ContextItem;
import de.fizkarlsruhe.ise.ontoboard.assistant.host.AssistantSessions;
import de.fizkarlsruhe.ise.ontoboard.assistant.session.Questions;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dialog;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Window;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseEvent;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Supplier;
import javax.swing.AbstractButton;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.event.PopupMenuEvent;
import javax.swing.event.PopupMenuListener;
import javax.swing.table.DefaultTableModel;
import org.protege.editor.owl.model.OWLWorkspace;

/**
 * Shows an {@link OperationResult}, and lets it be saved.
 *
 * <p>One dialog for every operation on the OntoBoard menu. The alternative - each operation
 * opening its own - produces a dozen slightly different dialogs, and reliably one that shows a
 * table while discarding the warnings that produced it.
 *
 * <p>Three things it insists on. The status is stated in words and colour, so a run that finished
 * with warnings does not read as a clean success. The log is always present as a tab, even when
 * empty, so nobody has to wonder whether there was one. And <b>Save</b> writes the whole thing -
 * summary, table, log, timing, files - because a saved report missing the warnings is the
 * half-truth this is meant to avoid.
 *
 * <p>Swing; every decision it renders is made in {@link OperationResult}, which is tested, and
 * what a decision looks like at the dialog's own size in {@code DialogDesignProofTest}.
 */
public final class ResultDialog {

    private static final Color GOOD = new Color(0x2E, 0x7D, 0x32);
    private static final Color WARN = new Color(0xB0, 0x6C, 0x00);
    private static final Color BAD = new Color(0xC6, 0x28, 0x28);

    /** How many written files are named above the log; more are counted there and listed in it. */
    static final int FILES_NAMED = 3;

    /** What the log keeps of the panel's height: its tab and a handful of lines. */
    private static final int LOG_KEEPS = 120;

    /** The tallest the panel grows to keep the log that room; a laptop screen still holds it. */
    private static final int TALLEST = 560;

    /** About the width a results table has in the dialog: 680 px, less its borders (S8). */
    static final int TABLE_WIDTH = 660;

    /** How many rows are read for a column's width: enough to be fair, few enough to be quick. */
    private static final int ROWS_MEASURED = 200;

    /** The room a scroll bar beside the header takes, so that it does not cut the text. */
    private static final int SCROLL_BAR = 20;

    private ResultDialog() {
    }

    /** How wide a warning with a fix is set beside its button, in the panel's CSS pixels. */
    private static final int FIX_TEXT = 300;

    /** The button that asks the assistant about a result that failed or warned (N13, 1.158.0). */
    static final String ASK = "Ask the assistant";

    /** The table's right-click that asks about the row it is on (N13). */
    static final String ASK_ROW = "Ask the assistant about this row";

    /** Marks a result dialog, which goes on modeless when it is asked about (N13). */
    private static final String RESULT = "ontoboard.resultDialog";

    /**
     * Asks the assistant (N12, N13, 1.158.0): these chips added to the column's conversation, and
     * the question asked with them.
     */
    public interface Asking {
        void ask(List<ContextItem> chips, String question);

        /**
         * As {@link #ask(List, String)}, telling {@code heard} what came of it (1.160.0, M26):
         * sent, or waiting in the column's box and why - told once the column has decided, which
         * may be after this returns. Where nothing can tell, {@code heard} is not told.
         */
        default void ask(List<ContextItem> chips, String question,
                java.util.function.Consumer<de.fizkarlsruhe.ise.ontoboard.assistant.host.Asked>
                        heard) {
            ask(chips, question);
        }

        /** The task prompts the question is asked with: the window's (1.159.0, Phase 2). */
        default de.fizkarlsruhe.ise.ontoboard.assistant.tasks.TaskLibrary prompts() {
            return de.fizkarlsruhe.ise.ontoboard.assistant.tasks.TaskLibrary.shipped();
        }
    }

    /**
     * Shows {@code result}: modal until it is closed, or until it is asked about - then it goes on
     * modeless beside the column (N13) and this returns. A caller with something to do once it is
     * closed gives it to {@link #show(Component, OperationResult, Runnable)}.
     */
    public static void show(Component parent, OperationResult result) {
        show(parent, result, asker(parent), ResultContext::knownKeys);
    }

    /**
     * As {@link #show(Component, OperationResult)}: {@code asking} asks the assistant about the
     * result - null offers no asking - with {@code keys} taken out first.
     */
    static void show(Component parent, OperationResult result, Asking asking,
            Supplier<Collection<String>> keys) {
        show(parent, result, asking, keys, () -> { });
    }

    /**
     * As {@link #show(Component, OperationResult)}, and {@code then} runs once it is closed: what
     * the caller does next - not when the window it was shown over went first (F9, 1.159.0).
     */
    public static void show(Component parent, OperationResult result, Runnable then) {
        show(parent, result, asker(parent), ResultContext::knownKeys, then);
    }

    /**
     * As {@link #show(Component, OperationResult, Asking, Supplier)}, and then {@code then}.
     *
     * <p>Closed while it is modal, as most are, {@code then} runs before this returns. Asked about,
     * it goes on modeless (N13) and this returns at once: {@code then} runs from the event of its
     * closing. It waited in a loop nested in this call, and such loops nest: a result closed first
     * waited until every result opened after it was closed too (F9, N6, 1.159.0).
     */
    static void show(Component parent, OperationResult result, Asking asking,
            Supplier<Collection<String>> keys, final Runnable then) {
        JOptionPane pane = pane(parent, result, asking, keys);
        final JDialog dialog = pane.createDialog(parent, "OntoBoard: " + result.getOperation());
        dialog.getRootPane().putClientProperty(RESULT, Boolean.TRUE);
        final Window over = shownOver(parent);
        dialog.setVisible(true);
        if (!dialog.isVisible()) {
            closed(dialog, over, then);
            return;
        }
        dialog.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentHidden(ComponentEvent event) {
                // Going modeless hid it for a moment: that event can come once it is open again.
                if (!dialog.isVisible()) {
                    dialog.removeComponentListener(this);
                    closed(dialog, over, then);
                }
            }
        });
    }

    /** The window a result is shown over, when it is on screen; null where there is none. */
    private static Window shownOver(Component parent) {
        Window window = parent instanceof Window ? (Window) parent
                : parent == null ? null : SwingUtilities.getWindowAncestor(parent);
        return window != null && window.isVisible() ? window : null;
    }

    /**
     * A result closed: it is gone, and what waited on it goes on - unless the window it was shown
     * over went first. Protégé closed with the result open; its caller went on against a workspace
     * being disposed (F9).
     */
    private static void closed(JDialog dialog, Window over, Runnable then) {
        boolean windowGone = over != null && !over.isVisible();
        dialog.dispose();
        if (!windowGone) {
            then.run();
        }
    }

    /**
     * The dialog's pane: the result, and under it Save report... and Close - and before them, for
     * a result that failed or warned where there is an assistant to ask, Ask the assistant (N13).
     */
    static JOptionPane pane(final Component parent, final OperationResult result,
            final Asking asking, final Supplier<Collection<String>> keys) {
        final Component[] shown = new Component[1];
        // Asked from the dialog, it goes on modeless first: the column is used beside it, and its
        // Fix buttons can still be pressed.
        final Asking fromHere = asking == null ? null : new Asking() {
            @Override
            public void ask(List<ContextItem> chips, String question) {
                modeless(shown[0]);
                asking.ask(chips, question);
            }

            @Override
            public void ask(List<ContextItem> chips, String question,
                    java.util.function.Consumer<de.fizkarlsruhe.ise.ontoboard.assistant.host.Asked>
                            heard) {
                modeless(shown[0]);
                asking.ask(chips, question, heard);
            }

            @Override
            public de.fizkarlsruhe.ise.ontoboard.assistant.tasks.TaskLibrary prompts() {
                return asking.prompts();
            }
        };
        // A fix is applied over this dialog, and its own result is shown over it in turn - asked
        // about as this one is.
        JPanel content = buildContent(result,
                fixable -> apply(over(shown[0], parent), fixable, asking, keys),
                TermLink.opener(parent), fromHere, keys);
        shown[0] = content;

        List<Object> options = new ArrayList<Object>();
        if (asks(result, fromHere)) {
            final JButton ask = new JButton(ASK);
            ask.setToolTipText("Ask the assistant what went wrong and how to fix it, with this "
                    + "result as a chip. This stays open beside the assistant's column.");
            ask.addActionListener(a -> {
                ask.setEnabled(false);
                ask.setToolTipText("Asked: the answer comes in the assistant's column");
                fromHere.ask(ResultContext.of(result, keys.get()),
                        question(result, fromHere.prompts()));
            });
            options.add(ask);
        }
        JButton save = new JButton("Save report...");
        save.setToolTipText("Write the summary, the table and the log to a file");
        save.addActionListener(a -> saveWithChooser(parent, result));
        options.add(save);
        options.add("Close");
        return new JOptionPane(content, JOptionPane.PLAIN_MESSAGE, JOptionPane.DEFAULT_OPTION,
                null, options.toArray(), "Close");
    }

    /**
     * "Ask the assistant" for a refusal before anything ran (N13, 1.158.0): pressed, it closes
     * the question {@code pane} asks, as its other buttons do, and asks the column why - the
     * refusal a chip named after the question, its keys taken out.
     */
    static JButton askAbout(final JOptionPane pane, final String title, final String refusal,
            final Asking asking, final Supplier<Collection<String>> keys) {
        final JButton ask = new JButton(ASK);
        ask.setToolTipText("Ask the assistant why, and how to get past it");
        ask.addActionListener(a -> {
            pane.setValue(ask);
            asking.ask(ResultContext.ofRefusal(title, refusal, keys.get()),
                    Questions.explainResult(asking.prompts()));
        });
        return ask;
    }

    /**
     * A refusal before anything ran, as it always said it - {@code shown}, its words or its
     * commands - and beside OK, where there is an assistant to ask, "Ask the assistant": pressed,
     * the refusal closes and the column is asked why, the refusal a chip named {@code title}, its
     * keys taken out. N13 of 1.158.0 gave it to a release's refusals; 1.159.0 (Task 9) to every
     * command's. With no assistant, OK alone, as before.
     */
    static JOptionPane refusal(String title, Object shown, String refusal, Asking asking,
            Supplier<Collection<String>> keys) {
        JOptionPane pane = new JOptionPane(shown, JOptionPane.INFORMATION_MESSAGE);
        if (asking != null) {
            pane.setOptions(new Object[] {askAbout(pane, title, refusal, asking, keys), "OK"});
            pane.setInitialValue("OK");
        }
        return pane;
    }

    /**
     * Whether {@code pane} was closed by asking the assistant about it - not by OK, nor by its
     * close box (1.159.0, Task 9).
     */
    static boolean wasAsked(JOptionPane pane) {
        Object value = pane.getValue();
        return value instanceof AbstractButton && ASK.equals(((AbstractButton) value).getText());
    }

    /** Shows {@code pane} over {@code parent}, with this title, until it is answered. */
    static void say(Component parent, String title, JOptionPane pane) {
        JDialog dialog = pane.createDialog(parent, title);
        dialog.setVisible(true);
        dialog.dispose();
    }

    /**
     * The assistant of the workspace {@code parent} is in (N12): its column brought forward -
     * placed where it is not - and asked. Null where there is no workspace, and then nothing
     * offers to ask.
     */
    public static Asking asker(Component parent) {
        Component found = parent instanceof OWLWorkspace || parent == null ? parent
                : SwingUtilities.getAncestorOfClass(OWLWorkspace.class, parent);
        if (!(found instanceof OWLWorkspace)) {
            return null;
        }
        final OWLWorkspace workspace = (OWLWorkspace) found;
        final Object kit = workspace.getOWLEditorKit();
        return new Asking() {
            @Override
            public void ask(List<ContextItem> chips, String question) {
                AssistantSessions.ask(kit, chips, question,
                        () -> AssistantMenuActions.showTheColumn(workspace, kit));
            }

            @Override
            public void ask(List<ContextItem> chips, String question,
                    java.util.function.Consumer<de.fizkarlsruhe.ise.ontoboard.assistant.host.Asked>
                            heard) {
                AssistantSessions.ask(kit, chips, question,
                        () -> AssistantMenuActions.showTheColumn(workspace, kit), heard);
            }

            /** The window's column's prompts: the project's edits (1.159.0, Phase 2). */
            @Override
            public de.fizkarlsruhe.ise.ontoboard.assistant.tasks.TaskLibrary prompts() {
                return AssistantSessions.prompts(kit);
            }
        };
    }

    /**
     * Whether a result is asked about (N13), with someone to ask: one that failed or warned, or
     * one that lists findings to fix, a sheet check's (1.159.0, S4).
     */
    private static boolean asks(OperationResult result, Asking asking) {
        return asking != null && (result.getStatus() != OperationResult.Status.SUCCEEDED
                || result.listsFindings());
    }

    /** The question a whole result is asked with: findings are asked about as findings (S4). */
    private static String question(OperationResult result,
            de.fizkarlsruhe.ise.ontoboard.assistant.tasks.TaskLibrary prompts) {
        return result.listsFindings() ? Questions.explainFindings(prompts)
                : Questions.explainResult(prompts);
    }

    /** The window {@code part} is shown in; {@code otherwise} before it is shown. */
    private static Component over(Component part, Component otherwise) {
        Window window = part == null ? null : SwingUtilities.getWindowAncestor(part);
        return window != null ? window : otherwise;
    }

    /**
     * The dialog {@code part} is shown in, and each result dialog it is shown over - a fix's result
     * is shown over the result it fixed - made modeless where modal (N13): hidden from the inside
     * out, which ends their modal waits, then shown again at once from the outside in, where they
     * were. Only result dialogs: what waits on one goes on once it is closed (show's {@code then}),
     * where another dialog's caller would go on as if it had been closed.
     */
    private static void modeless(Component part) {
        List<Dialog> modal = new ArrayList<Dialog>();
        Window at = part == null ? null : SwingUtilities.getWindowAncestor(part);
        while (at instanceof JDialog && at.isVisible()
                && Boolean.TRUE.equals(((JDialog) at).getRootPane().getClientProperty(RESULT))) {
            if (((Dialog) at).getModalityType() != Dialog.ModalityType.MODELESS) {
                modal.add((Dialog) at);
            }
            at = at.getOwner();
        }
        // Inside out: a dialog hidden first is not shown again with the one it is over.
        for (Dialog dialog : modal) {
            dialog.setVisible(false);
        }
        for (int i = modal.size() - 1; i >= 0; i--) {
            modal.get(i).setModalityType(Dialog.ModalityType.MODELESS);
            modal.get(i).setVisible(true);
        }
    }

    /**
     * Applies a fix off the dispatch thread, as every operation runs, and shows its result, asked
     * about as the result it fixed is (N13).
     */
    private static void apply(final Component over, final OperationResult.Fixable fixable,
            final Asking asking, final Supplier<Collection<String>> keys) {
        BackgroundRun.execute(over, fixable.fix().label(), () -> fixable.fix().apply(),
                applied -> {
                    if (applied != null) {
                        show(over, applied, asking, keys);
                    }
                });
    }

    /**
     * The panel the dialog shows, separated from showing it.
     *
     * <p>Visible to the package so a test can paint it. This is what every operation in the
     * plugin puts on screen when it finishes, and until it could be rendered headlessly any
     * claim about how it looks meant launching Prot&eacute;g&eacute; and running something. See
     * {@code DialogDesignProofTest}, and {@code CanvasDesignProofTest} for the same argument
     * about the diagram.
     */
    static JPanel buildContent(OperationResult result) {
        return buildContent(result, fixable -> { });
    }

    /**
     * As {@link #buildContent(OperationResult)}, with a button beside each warning that
     * carries its fix: pressed, it is off - a fix is applied once - and the fix is handed to
     * {@code applying}.
     */
    static JPanel buildContent(OperationResult result,
            java.util.function.Consumer<OperationResult.Fixable> applying) {
        return buildContent(result, applying, null);
    }

    /**
     * As {@link #buildContent(OperationResult, java.util.function.Consumer)}, a click on a row
     * about a term handing its IRI to {@code opening} (1.155.0); null makes no row a link.
     */
    static JPanel buildContent(OperationResult result,
            java.util.function.Consumer<OperationResult.Fixable> applying,
            java.util.function.Consumer<String> opening) {
        return buildContent(result, applying, opening, null, null);
    }

    /**
     * As {@link #buildContent(OperationResult, java.util.function.Consumer,
     * java.util.function.Consumer)}; for a result that failed or warned, a right-click on a row
     * of its table asks {@code asking} about that row (N13, 1.158.0), {@code keys} taken out
     * first. Null asks nothing.
     */
    static JPanel buildContent(OperationResult result,
            java.util.function.Consumer<OperationResult.Fixable> applying,
            java.util.function.Consumer<String> opening, Asking asking,
            Supplier<Collection<String>> keys) {
        JPanel content = new JPanel(new BorderLayout(0, 8));
        Component header = header(result, applying);
        // The dialog cannot be resized, so what the header takes the log loses - and what is
        // pushed out of the panel cannot be reached. A long sentence above the log makes the
        // panel taller instead: a release's result showed no log at all (1.153.0, live run).
        // Past what a laptop screen holds, it is the sentence that scrolls, not the log that
        // goes.
        int usual = result.hasTable() ? 460 : 260;
        int room = TALLEST - 8 - LOG_KEEPS;
        int headerHeight = header.getPreferredSize().height;
        boolean scrolled = headerHeight > room;
        int width = (result.hasTable() ? 680 : 520) + (scrolled ? SCROLL_BAR : 0);
        if (scrolled) {
            JScrollPane pane = new JScrollPane(header,
                    JScrollPane.VERTICAL_SCROLLBAR_ALWAYS,
                    JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
            pane.setBorder(BorderFactory.createEmptyBorder());
            pane.setPreferredSize(new Dimension(width, room));
            content.add(pane, BorderLayout.NORTH);
        } else {
            content.add(header, BorderLayout.NORTH);
        }
        content.add(body(result, opening, asks(result, asking) ? asking : null, keys),
                BorderLayout.CENTER);
        content.setPreferredSize(new Dimension(width, Math.min(TALLEST,
                Math.max(usual, Math.min(headerHeight, room) + 8 + LOG_KEEPS))));
        return content;
    }

    private static Component header(OperationResult result,
            java.util.function.Consumer<OperationResult.Fixable> applying) {
        JPanel header = new JPanel();
        header.setLayout(new BoxLayout(header, BoxLayout.Y_AXIS));

        JLabel status = new JLabel(statusText(result));
        status.setFont(status.getFont().deriveFont(Font.BOLD));
        status.setForeground(colourFor(result));
        status.setAlignmentX(Component.LEFT_ALIGNMENT);
        header.add(status);

        // 390, not 460: Swing draws a CSS pixel 1.3 screen pixels wide, so 460 asked for 598 px in a
        // 520 px panel, and a tester found every failed build's message cut off at the right.
        JLabel summary = new JLabel("<html><body style='width:390px'>"
                + escape(result.getSummary()) + "</body></html>");
        summary.setAlignmentX(Component.LEFT_ALIGNMENT);
        summary.setBorder(BorderFactory.createEmptyBorder(4, 0, 0, 0));
        header.add(summary);

        List<File> wrote = result.getFiles();
        if (!wrote.isEmpty()) {
            // A release writes a dozen files. Named one a line they took the panel; the first
            // two are named here and all of them at the end of the log.
            boolean all = wrote.size() <= FILES_NAMED;
            StringBuilder written = new StringBuilder("<html><body style='width:390px'>Wrote: ");
            for (File file : all ? wrote : wrote.subList(0, FILES_NAMED - 1)) {
                written.append("<br>").append(escape(file.getAbsolutePath()));
            }
            if (!all) {
                written.append("<br>and ").append(wrote.size() - (FILES_NAMED - 1))
                        .append(" more - all are listed at the end of the log");
            }
            JLabel files = new JLabel(written.append("</body></html>").toString());
            files.setAlignmentX(Component.LEFT_ALIGNMENT);
            files.setBorder(BorderFactory.createEmptyBorder(6, 0, 0, 0));
            header.add(files);
        }
        // Each warning that carries its fix, with the button that applies it beside it: what
        // the warning says to do by hand, in one press.
        for (final OperationResult.Fixable fixable : result.getFixes()) {
            JPanel row = new JPanel(new BorderLayout(8, 0));
            row.setAlignmentX(Component.LEFT_ALIGNMENT);
            row.setBorder(BorderFactory.createEmptyBorder(6, 0, 0, 0));
            row.add(new JLabel("<html><body style='width:" + FIX_TEXT + "px'>"
                    + escape(fixable.warning()) + "</body></html>"), BorderLayout.CENTER);
            final JButton button = new JButton(fixable.fix().label());
            button.addActionListener(a -> {
                button.setEnabled(false);
                applying.accept(fixable);
            });
            JPanel top = new JPanel(new BorderLayout());
            top.add(button, BorderLayout.NORTH);
            row.add(top, BorderLayout.EAST);
            header.add(row);
        }
        header.add(Box.createVerticalStrut(4));
        return header;
    }

    private static Component body(OperationResult result,
            java.util.function.Consumer<String> opening, Asking asking,
            Supplier<Collection<String>> keys) {
        JTabbedPane tabs = new JTabbedPane();
        if (result.hasTable()) {
            tabs.addTab("Results (" + result.getRows().size() + ")",
                    new JScrollPane(table(result, opening, asking, keys)));
        }
        // Always a log tab, even when empty: an absent tab leaves the user wondering whether
        // there was a log they are not being shown.
        StringBuilder logged = new StringBuilder(result.getLog().isEmpty()
                ? "Nothing was logged." : String.join("\n", result.getLog()));
        if (result.getFiles().size() > FILES_NAMED) {
            logged.append("\n\nWrote:");
            for (File file : result.getFiles()) {
                logged.append('\n').append(file.getAbsolutePath());
            }
        }
        JTextArea log = new JTextArea(logged.toString());
        log.setCaretPosition(0);
        log.setEditable(false);
        log.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        tabs.addTab("Log (" + result.getLog().size() + ")", new JScrollPane(log));
        return tabs;
    }

    /**
     * The table of a result. A row about a term is a link (1.155.0): pointed at, it says so; a
     * click hands its term's IRI to {@code opening} - the row it is, however the table is sorted.
     *
     * @param opening shows a term; null makes no row a link
     */
    static JTable table(final OperationResult result,
            final java.util.function.Consumer<String> opening) {
        return table(result, opening, null, null);
    }

    /**
     * As {@link #table(OperationResult, java.util.function.Consumer)}, a right-click on a row
     * asking {@code asking} about it (N13, 1.158.0) - the row it is, however the table is sorted -
     * with {@code keys} taken out; null asks nothing.
     */
    static JTable table(final OperationResult result,
            final java.util.function.Consumer<String> opening, final Asking asking,
            final Supplier<Collection<String>> keys) {
        List<String> columns = result.getColumns();
        DefaultTableModel model = new DefaultTableModel(
                columns.toArray(new Object[0]), 0) {
            private static final long serialVersionUID = 1L;

            @Override
            public boolean isCellEditable(int row, int column) {
                // A results table nobody can edit, because editing it would change nothing and
                // imply it would.
                return false;
            }
        };
        for (List<String> row : result.getRows()) {
            model.addRow(row.toArray(new Object[0]));
        }
        JTable table = new JTable(model) {
            private static final long serialVersionUID = 1L;

            /**
             * A cell too long for its column is cut, and the dialog cannot be made wider:
             * pointed at, such a cell says its whole text. One that fits says nothing.
             */
            @Override
            public String getToolTipText(MouseEvent pointer) {
                int row = rowAtPoint(pointer.getPoint());
                int column = columnAtPoint(pointer.getPoint());
                if (row < 0 || column < 0) {
                    return null;
                }
                String term = opening == null ? null : termAt(result, this, row);
                if (term != null) {
                    return "Show on the board: " + term;
                }
                Object value = getValueAt(row, column);
                Component shown = prepareRenderer(getCellRenderer(row, column), row, column);
                boolean cut = shown.getPreferredSize().width
                        > getCellRect(row, column, false).width;
                return cut && value != null ? value.toString() : null;
            }

            /** A right-click asks about the row it is on (N13): that row is the one chosen. */
            @Override
            public java.awt.Point getPopupLocation(MouseEvent event) {
                int row = event == null ? -1 : rowAtPoint(event.getPoint());
                if (row >= 0) {
                    setRowSelectionInterval(row, row);
                }
                return super.getPopupLocation(event);
            }
        };
        table.setAutoCreateRowSorter(true);
        if (asking != null) {
            final JPopupMenu menu = new JPopupMenu();
            final JMenuItem item = new JMenuItem(ASK_ROW);
            item.addActionListener(a -> {
                int view = table.getSelectedRow();
                if (view >= 0) {
                    asking.ask(ResultContext.ofRow(result, table.convertRowIndexToModel(view),
                            keys.get()), result.listsFindings()
                                    ? Questions.explainFindings(asking.prompts())
                                    : Questions.explainRow(asking.prompts()));
                }
            });
            menu.add(item);
            menu.addPopupMenuListener(new PopupMenuListener() {
                @Override
                public void popupMenuWillBecomeVisible(PopupMenuEvent event) {
                    item.setEnabled(table.getSelectedRow() >= 0);
                }

                @Override
                public void popupMenuWillBecomeInvisible(PopupMenuEvent event) {
                }

                @Override
                public void popupMenuCanceled(PopupMenuEvent event) {
                }
            });
            table.setComponentPopupMenu(menu);
        }
        table.setFillsViewportHeight(true);
        fitColumns(table, TABLE_WIDTH);
        if (opening != null && hasATerm(result)) {
            table.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
            table.addMouseListener(new java.awt.event.MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent click) {
                    if (click.getButton() != MouseEvent.BUTTON1) {
                        return;
                    }
                    int row = table.rowAtPoint(click.getPoint());
                    String term = row < 0 ? null : termAt(result, table, row);
                    if (term != null) {
                        opening.accept(term);
                    }
                }
            });
        }
        return table;
    }

    /**
     * Each column as wide as its words, as far as the table's width goes (S8, 1.159.0; 1.157.0's
     * minor): Check sheets' list gave its five columns 135 px each, and Where and What were cut
     * beside a Why with the room of three. A column that needs less than an even share of what is
     * left has what it needs; the wider ones share the rest evenly, cut, each cell's whole text
     * in its tooltip. The dialog cannot be resized, so no column is given more than the table has.
     */
    static void fitColumns(JTable table, int width) {
        javax.swing.table.TableColumnModel columns = table.getColumnModel();
        int count = columns.getColumnCount();
        if (count == 0) {
            return;
        }
        final int[] needs = new int[count];
        javax.swing.table.TableCellRenderer headings = table.getTableHeader() == null ? null
                : table.getTableHeader().getDefaultRenderer();
        int rows = Math.min(table.getRowCount(), ROWS_MEASURED);
        int spacing = table.getIntercellSpacing().width + 4;
        for (int column = 0; column < count; column++) {
            int need = 0;
            if (headings != null) {
                need = headings.getTableCellRendererComponent(table,
                        columns.getColumn(column).getHeaderValue(), false, false, -1, column)
                        .getPreferredSize().width;
            }
            for (int row = 0; row < rows; row++) {
                need = Math.max(need, table.prepareRenderer(table.getCellRenderer(row, column),
                        row, column).getPreferredSize().width);
            }
            needs[column] = need + spacing;
        }
        Integer[] narrowestFirst = new Integer[count];
        for (int column = 0; column < count; column++) {
            narrowestFirst[column] = column;
        }
        java.util.Arrays.sort(narrowestFirst, (one, other) -> needs[one] - needs[other]);
        int left = width;
        int open = count;
        for (Integer column : narrowestFirst) {
            int given = Math.max(1, Math.min(needs[column], left / open));
            columns.getColumn(column).setPreferredWidth(given);
            left -= given;
            open--;
        }
    }

    private static boolean hasATerm(OperationResult result) {
        for (String term : result.getRowTerms()) {
            if (term != null) {
                return true;
            }
        }
        return false;
    }

    /** The term of the row shown at this place in the table, or null. */
    private static String termAt(OperationResult result, JTable table, int viewRow) {
        int row = table.convertRowIndexToModel(viewRow);
        List<String> terms = result.getRowTerms();
        return row < 0 || row >= terms.size() ? null : terms.get(row);
    }

    private static void saveWithChooser(Component parent, OperationResult result) {
        JFileChooser chooser = new JFileChooser();
        chooser.setSelectedFile(new File(result.suggestedFileName()));
        chooser.setDialogTitle("Save the " + result.getOperation() + " report");
        if (chooser.showSaveDialog(parent) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        try {
            File written = result.saveTo(chooser.getSelectedFile());
            JOptionPane.showMessageDialog(parent, "Saved to\n" + written.getAbsolutePath(),
                    "Saved", JOptionPane.INFORMATION_MESSAGE);
        } catch (IOException failed) {
            JOptionPane.showMessageDialog(parent,
                    "Could not write the report:\n" + failed.getMessage(),
                    "Not saved", JOptionPane.ERROR_MESSAGE);
        }
    }

    private static String statusText(OperationResult result) {
        switch (result.getStatus()) {
            case FAILED:
                return "Did not finish  (" + result.getMillis() + " ms)";
            case SUCCEEDED_WITH_WARNINGS:
                return "Finished, with warnings  (" + result.getMillis() + " ms)";
            case SUCCEEDED:
            default:
                return "Finished  (" + result.getMillis() + " ms)";
        }
    }

    private static Color colourFor(OperationResult result) {
        switch (result.getStatus()) {
            case FAILED:
                return BAD;
            case SUCCEEDED_WITH_WARNINGS:
                return WARN;
            case SUCCEEDED:
            default:
                return GOOD;
        }
    }

    private static String escape(String text) {
        return text == null ? "" : text.replace("&", "&amp;").replace("<", "&lt;")
                .replace(">", "&gt;");
    }
}

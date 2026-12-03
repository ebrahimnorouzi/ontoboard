package de.fizkarlsruhe.ise.ontoboard.views;

import de.fizkarlsruhe.ise.ontoboard.sheet.SheetSuggestions;
import java.awt.Component;
import java.awt.GraphicsConfiguration;
import java.awt.Insets;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.EventObject;
import java.util.List;
import java.util.function.Function;
import javax.swing.AbstractAction;
import javax.swing.AbstractCellEditor;
import javax.swing.Action;
import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.JWindow;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.TableCellEditor;

/**
 * A sheet's cell that suggests as you type (F3, 1.157.0, N22).
 *
 * <p>Asked for: "for ontoboard sheet I want to see the options with search". The cell's combo
 * filled only on Enter - on purpose, so that a list rebuilt under somebody's fingers would not
 * move what they were about to click - and offered every label of every kind. Here a list under
 * the cell follows each key, from {@link SheetSuggestions}, and changes only when a key does,
 * never while the pointer moves to it.
 *
 * <ul>
 *   <li>Nothing is selected until a person moves to a line (D5).</li>
 *   <li>Down and Up move; Enter takes the selected line, or the only one, or else keeps the text
 *       as typed, as a plain cell does; Tab does the same and moves on.</li>
 *   <li>Escape closes the list; a second Escape cancels the edit.</li>
 *   <li>The list is a window that cannot take the focus, so every key stays with the cell.</li>
 *   <li>Where a refresh is slow - a large ontology - the next one waits for a pause in the
 *       typing, as F1's chooser does above 5,000 terms.</li>
 * </ul>
 */
public final class SuggestingEditor extends AbstractCellEditor implements TableCellEditor {

    private static final long serialVersionUID = 1L;

    /** How many lines to offer: more is a list nobody reads. */
    public static final int MOST = 20;
    private static final int VISIBLE = 10;
    private static final int SLOW_MILLIS = 20;
    private static final int PAUSE_MILLIS = 150;
    private static final int WIDEST = 560;

    private final transient Function<String, List<SheetSuggestions.Suggestion>> suggest;
    private final JTextField field = new JTextField();
    private final DefaultListModel<SheetSuggestions.Suggestion> lines =
            new DefaultListModel<SheetSuggestions.Suggestion>();
    private final JList<SheetSuggestions.Suggestion> list =
            new JList<SheetSuggestions.Suggestion>(lines);
    private final JScrollPane scroll = new JScrollPane(list);
    private final Timer pause;
    private JWindow popup;
    private JTable table;
    private int row;
    private int column;
    private boolean quiet;
    private long lastMillis;

    /** @param suggest what the cell offers for what was typed, at most {@link #MOST} */
    public SuggestingEditor(Function<String, List<SheetSuggestions.Suggestion>> suggest) {
        this.suggest = suggest;
        field.setBorder(BorderFactory.createEmptyBorder(0, 3, 0, 3));
        // Tab is the cell's to handle - take what is selected, then move on - not the focus
        // manager's, which would carry the focus out of the table.
        field.setFocusTraversalKeysEnabled(false);
        list.setFocusable(false);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setCellRenderer(new Line());
        scroll.setFocusable(false);
        scroll.getVerticalScrollBar().setFocusable(false);
        scroll.getHorizontalScrollBar().setFocusable(false);
        pause = new Timer(PAUSE_MILLIS, event -> refresh());
        pause.setRepeats(false);
        field.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent event) {
                typed();
            }

            @Override
            public void removeUpdate(DocumentEvent event) {
                typed();
            }

            @Override
            public void changedUpdate(DocumentEvent event) {
                typed();
            }
        });
        bind(KeyEvent.VK_DOWN, "suggestions-down", this::down);
        bind(KeyEvent.VK_UP, "suggestions-up", this::up);
        bind(KeyEvent.VK_ENTER, "suggestions-take", this::enter);
        bind(KeyEvent.VK_TAB, "suggestions-take-and-move", this::tab);
        bind(KeyEvent.VK_ESCAPE, "suggestions-escape", this::escape);
        list.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                int at = list.locationToIndex(event.getPoint());
                if (at >= 0 && list.getCellBounds(at, at).contains(event.getPoint())) {
                    take(at);
                }
            }
        });
    }

    private void bind(int key, String name, Runnable what) {
        field.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke(key, 0), name);
        Action action = new AbstractAction(name) {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent event) {
                what.run();
            }
        };
        field.getActionMap().put(name, action);
    }

    // ---------------------------------------------------------------- the cell

    @Override
    public Component getTableCellEditorComponent(JTable table, Object value, boolean selected,
            int row, int column) {
        this.table = table;
        this.row = row;
        this.column = column;
        hide();
        lines.clear();
        // What the cells offer is built - or read again after an edit - here, as the edit
        // starts, so that the pause below is decided by how long a search takes, not by the
        // one building.
        suggest.apply("");
        lastMillis = 0;
        quietly(value == null ? "" : value.toString());
        return field;
    }

    @Override
    public Object getCellEditorValue() {
        return field.getText();
    }

    /** A double click starts an edit, as before; a key starts one at once. */
    @Override
    public boolean isCellEditable(EventObject event) {
        return !(event instanceof MouseEvent) || ((MouseEvent) event).getClickCount() >= 2;
    }

    @Override
    public boolean stopCellEditing() {
        pause.stop();
        hide();
        return super.stopCellEditing();
    }

    @Override
    public void cancelCellEditing() {
        pause.stop();
        hide();
        super.cancelCellEditing();
    }

    // ---------------------------------------------------------------- the keys

    private void typed() {
        if (quiet) {
            return;
        }
        if (lastMillis > SLOW_MILLIS) {
            pause.restart();
        } else {
            refresh();
        }
    }

    private void down() {
        if (!listShowing()) {
            refresh();
            return;
        }
        int at = list.getSelectedIndex();
        if (at < lines.getSize() - 1) {
            list.setSelectedIndex(at + 1);
            list.ensureIndexIsVisible(at + 1);
        }
    }

    private void up() {
        if (!listShowing()) {
            return;
        }
        int at = list.getSelectedIndex();
        if (at > 0) {
            list.setSelectedIndex(at - 1);
            list.ensureIndexIsVisible(at - 1);
        } else {
            list.clearSelection();
        }
    }

    private void enter() {
        int chosen = chosenLine();
        if (chosen >= 0) {
            take(chosen);
            return;
        }
        stopCellEditing();
    }

    private void tab() {
        int chosen = chosenLine();
        if (chosen >= 0) {
            quietly(lines.get(chosen).written());
        }
        hide();
        Action next = table == null ? null : table.getActionMap().get("selectNextColumnCell");
        if (next != null) {
            next.actionPerformed(new ActionEvent(table, ActionEvent.ACTION_PERFORMED, ""));
        } else {
            stopCellEditing();
        }
    }

    private void escape() {
        if (listShowing()) {
            hide();
        } else {
            cancelCellEditing();
        }
    }

    /** The line a person chose, or the only one shown; -1 for none. */
    private int chosenLine() {
        if (!listShowing()) {
            return -1;
        }
        int selected = list.getSelectedIndex();
        return selected >= 0 ? selected : lines.getSize() == 1 ? 0 : -1;
    }

    private void take(int index) {
        quietly(lines.get(index).written());
        stopCellEditing();
    }

    private void quietly(String text) {
        quiet = true;
        try {
            field.setText(text);
        } finally {
            quiet = false;
        }
    }

    // ---------------------------------------------------------------- the list

    private void refresh() {
        pause.stop();
        if (field.getText().trim().isEmpty()) {
            // Nothing typed offers nothing, without asking.
            lines.clear();
            hide();
            return;
        }
        long started = System.nanoTime();
        List<SheetSuggestions.Suggestion> found = suggest.apply(field.getText());
        lastMillis = (System.nanoTime() - started) / 1000000;
        lines.clear();
        for (SheetSuggestions.Suggestion each : found) {
            lines.addElement(each);
        }
        list.clearSelection();
        if (lines.isEmpty()) {
            hide();
        } else {
            show();
        }
    }

    private void show() {
        if (table == null || !table.isShowing()) {
            return;
        }
        Window owner = SwingUtilities.getWindowAncestor(table);
        if (popup == null || popup.getOwner() != owner) {
            if (popup != null) {
                popup.dispose();
            }
            popup = new JWindow(owner);
            popup.setFocusableWindowState(false);
            popup.getContentPane().add(scroll);
        }
        list.setVisibleRowCount(Math.min(lines.getSize(), VISIBLE));
        Rectangle cell = table.getCellRect(row, column, true);
        Point top = cell.getLocation();
        SwingUtilities.convertPointToScreen(top, table);
        Insets around = scroll.getInsets();
        int lineWidth = list.getPreferredSize().width;
        int bar = lines.getSize() > VISIBLE ? scroll.getVerticalScrollBar().getPreferredSize().width
                : 0;
        int width = Math.max(cell.width, Math.min(WIDEST, lineWidth + bar + around.left
                + around.right));
        int height = list.getPreferredScrollableViewportSize().height + around.top
                + around.bottom;
        Rectangle screen = usableScreen(table.getGraphicsConfiguration());
        int x = Math.max(screen.x, Math.min(top.x, screen.x + screen.width - width));
        int y = top.y + cell.height;
        if (y + height > screen.y + screen.height) {
            y = top.y - height;
        }
        popup.setBounds(x, y, width, height);
        popup.validate();
        if (!popup.isVisible()) {
            popup.setVisible(true);
        }
    }

    private static Rectangle usableScreen(GraphicsConfiguration screen) {
        Rectangle bounds = screen.getBounds();
        Insets taken = Toolkit.getDefaultToolkit().getScreenInsets(screen);
        return new Rectangle(bounds.x + taken.left, bounds.y + taken.top,
                bounds.width - taken.left - taken.right,
                bounds.height - taken.top - taken.bottom);
    }

    private void hide() {
        if (popup != null && popup.isVisible()) {
            popup.setVisible(false);
        }
    }

    /** One line: the label, then the kind and where it comes from, in grey. */
    private static final class Line extends DefaultListCellRenderer {
        private static final long serialVersionUID = 1L;

        @Override
        public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                boolean selected, boolean focused) {
            JLabel shown = (JLabel) super.getListCellRendererComponent(list, value, index,
                    selected, focused);
            if (value instanceof SheetSuggestions.Suggestion) {
                SheetSuggestions.Suggestion each = (SheetSuggestions.Suggestion) value;
                String grey = " - " + each.kind().said() + " - " + each.source()
                        + (each.fits() ? " - fits" : "")
                        + (each.why() == null ? "" : " - written as " + each.written());
                shown.setText("<html>" + escape(each.label()) + "<font color='"
                        + (selected ? "#e0e0e0" : "#808080") + "'>" + escape(grey)
                        + "</font></html>");
                shown.setToolTipText(each.why());
            }
            return shown;
        }

        private static String escape(String text) {
            return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
        }
    }

    // ---------------------------------------------------------------- for tests

    JTextField field() {
        return field;
    }

    JList<SheetSuggestions.Suggestion> list() {
        return list;
    }

    boolean listShowing() {
        return popup != null && popup.isVisible();
    }

    JWindow popup() {
        return popup;
    }
}

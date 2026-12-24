package de.fizkarlsruhe.ise.ontoboard.menu;

import de.fizkarlsruhe.ise.ontoboard.odk.ImportsOverview;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableRowSorter;

/**
 * Imports graph's table (F6, N19, 1.157.0): what each import brings, how, and with whom it
 * shares terms - sortable by any column, numbers as numbers, and copied as text; a click on an
 * import lists its terms below, and tells the graph which import to show.
 */
final class ImportsOverviewPanel extends JPanel {

    private static final long serialVersionUID = 1L;

    private static final List<String> NUMBERS = Arrays.asList("Chosen", "Brought along",
            "Axioms", "Worded differently");

    private final ImportsOverview overview;
    private final Consumer<String> moduleChosen;
    private final JTable table;
    private final DefaultTableModel termsModel = new DefaultTableModel(
            new String[] {"Label", "Term", "How", "Also in"}, 0) {
        private static final long serialVersionUID = 1L;

        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    // Fills its pane while its columns fit, and scrolls sideways once a module's IRIs do not
    // (M11, 1.160.0): four equal columns cut all 135 IRIs of the pizza project's largest import.
    private final JTable terms = TableFit.scrollingWhenWide(termsModel);
    private final JLabel termsHeading = new JLabel("Choose an import to list its terms.");

    /**
     * @param moduleChosen told the name of the import chosen in the table, for the graph to show
     */
    ImportsOverviewPanel(ImportsOverview overview, Consumer<String> moduleChosen) {
        super(new BorderLayout(0, 6));
        this.overview = overview;
        this.moduleChosen = moduleChosen;

        AbstractTableModel model = new AbstractTableModel() {
            private static final long serialVersionUID = 1L;

            @Override
            public int getRowCount() {
                return overview.rows().size();
            }

            @Override
            public int getColumnCount() {
                return ImportsOverview.COLUMNS.length;
            }

            @Override
            public String getColumnName(int column) {
                return ImportsOverview.COLUMNS[column];
            }

            @Override
            public Class<?> getColumnClass(int column) {
                return NUMBERS.contains(ImportsOverview.COLUMNS[column]) ? Integer.class
                        : String.class;
            }

            @Override
            public Object getValueAt(int row, int column) {
                ImportsOverview.Row each = overview.rows().get(row);
                switch (ImportsOverview.COLUMNS[column]) {
                    case "Chosen":
                        return each.chosen();
                    case "Brought along":
                        return each.broughtAlong();
                    case "Axioms":
                        return each.axioms();
                    case "Worded differently":
                        return each.wordedDifferently();
                    default:
                        return ImportsOverview.cells(each)[column];
                }
            }
        };
        table = new JTable(model);
        table.setRowSorter(new TableRowSorter<AbstractTableModel>(model));
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setRowHeight(22);
        // Ten columns: each as wide as its heading and a value, the rest reached by scrolling
        // sideways - squeezed into the window, every heading was cut to "Brough..." and "Worde...".
        // Since 1.160.0 (M11) each grows to its widest cell: the sources' addresses and "Shared
        // with" were cut at these widths, and the table scrolls sideways anyway.
        table.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        table.setDefaultRenderer(Object.class, new TableFit.WholeInItsTooltip());
        // A module not built has no axioms to count: said, and sorted before every count.
        table.setDefaultRenderer(Integer.class, new DefaultTableCellRenderer() {
            private static final long serialVersionUID = 1L;

            @Override
            protected void setValue(Object value) {
                setHorizontalAlignment(RIGHT);
                setText(value instanceof Integer && (Integer) value < 0 ? "not built"
                        : String.valueOf(value));
            }
        });
        TableFit.toContent(table, new int[] {120, 110, 70, 110, 70, 150, 140, 220, 220, 260});
        table.getSelectionModel().addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting() && table.getSelectedRow() >= 0) {
                String name = String.valueOf(table.getModel().getValueAt(
                        table.convertRowIndexToModel(table.getSelectedRow()), 0));
                showTerms(name);
                moduleChosen.accept(name);
            }
        });

        JButton copy = new JButton("Copy as text");
        copy.setToolTipText("The table, tab-separated, with its column names: for a spreadsheet "
                + "or a report");
        copy.addActionListener(e -> copyAsText());
        JPanel underTheTable = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        underTheTable.add(copy);
        JPanel top = new JPanel(new BorderLayout(0, 4));
        top.add(new JScrollPane(table), BorderLayout.CENTER);
        top.add(underTheTable, BorderLayout.SOUTH);

        terms.setRowHeight(22);
        TableFit.toContent(terms, null);
        JPanel bottom = new JPanel(new BorderLayout(0, 4));
        termsHeading.setBorder(BorderFactory.createEmptyBorder(4, 2, 0, 2));
        bottom.add(termsHeading, BorderLayout.NORTH);
        bottom.add(new JScrollPane(terms), BorderLayout.CENTER);

        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, top, bottom);
        split.setResizeWeight(0.5);
        split.setBorder(BorderFactory.createEmptyBorder());
        add(split, BorderLayout.CENTER);
    }

    JTable table() {
        return table;
    }

    JTable terms() {
        return terms;
    }

    /** Chooses the import called {@code name}, as a click on its row or its node does. */
    void select(String name) {
        for (int row = 0; row < table.getModel().getRowCount(); row++) {
            if (name.equals(table.getModel().getValueAt(row, 0))) {
                int view = table.convertRowIndexToView(row);
                if (view >= 0 && table.getSelectedRow() != view) {
                    table.setRowSelectionInterval(view, view);
                    table.scrollRectToVisible(table.getCellRect(view, 0, true));
                }
                return;
            }
        }
    }

    /** The table, tab-separated with its column names, onto the clipboard. */
    void copyAsText() {
        java.awt.Toolkit.getDefaultToolkit().getSystemClipboard().setContents(
                new java.awt.datatransfer.StringSelection(overview.asText()), null);
    }

    private void showTerms(String name) {
        termsModel.setRowCount(0);
        for (ImportsOverview.Row row : overview.rows()) {
            if (row.name().equals(name)) {
                for (ImportsOverview.TermLine term : row.terms()) {
                    termsModel.addRow(new Object[] {term.label(), term.iri(), term.how(),
                        term.alsoIn()});
                }
                TableFit.toContent(terms, null);
                termsHeading.setText("<html><b>" + name.replace("<", "&lt;") + "</b>: "
                        + de.fizkarlsruhe.ise.ontoboard.Counted.of(row.terms().size(), "term",
                                "terms") + " - " + row.method() + "</html>");
            }
        }
    }
}

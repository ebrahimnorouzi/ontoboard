package de.fizkarlsruhe.ise.ontoboard.menu;

import java.awt.Component;
import java.awt.Container;
import javax.swing.JTable;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.TableCellRenderer;
import javax.swing.table.TableColumn;
import javax.swing.table.TableColumnModel;
import javax.swing.table.TableModel;

/**
 * Tables whose columns are as wide as what they hold (M11, 1.160.0): Imports graph's two tables
 * cut every term's IRI and the sources' addresses at widths set once for headings alone.
 */
final class TableFit {

    /** No column grows past this; its wider text is cut with dots and whole in its tooltip. */
    static final int MOST = 600;

    /** Rows measured: a module of 50,000 terms is not measured row by row on a click. */
    static final int MEASURED = 2000;

    private TableFit() {
    }

    /**
     * A table that fills its pane while its columns fit, and scrolls sideways once they do not,
     * each cell's tooltip holding its text when the column cuts it.
     */
    static JTable scrollingWhenWide(TableModel model) {
        JTable table = new JTable(model) {
            private static final long serialVersionUID = 1L;

            @Override
            public boolean getScrollableTracksViewportWidth() {
                Container pane = getParent();
                return pane == null || getPreferredSize().width <= pane.getWidth();
            }
        };
        table.setDefaultRenderer(Object.class, new WholeInItsTooltip());
        return table;
    }

    /**
     * Each column of {@code table} as wide as its heading and its widest cell - of the first
     * {@link #MEASURED} rows - and at least {@code least[column]} where given, up to {@link #MOST}.
     */
    static void toContent(JTable table, int[] least) {
        TableColumnModel columns = table.getColumnModel();
        int margin = columns.getColumnMargin();
        int rows = Math.min(table.getRowCount(), MEASURED);
        for (int column = 0; column < columns.getColumnCount(); column++) {
            TableColumn each = columns.getColumn(column);
            TableCellRenderer heading = each.getHeaderRenderer() != null
                    ? each.getHeaderRenderer() : table.getTableHeader().getDefaultRenderer();
            int widest = heading.getTableCellRendererComponent(table, each.getHeaderValue(),
                    false, false, -1, column).getPreferredSize().width;
            for (int row = 0; row < rows; row++) {
                Component cell = table.prepareRenderer(table.getCellRenderer(row, column), row,
                        column);
                widest = Math.max(widest, cell.getPreferredSize().width);
            }
            int wanted = Math.min(MOST, widest + margin);
            if (least != null && column < least.length) {
                wanted = Math.max(wanted, least[column]);
            }
            each.setPreferredWidth(wanted);
            if (table.getAutoResizeMode() == JTable.AUTO_RESIZE_OFF) {
                each.setWidth(wanted);
            }
        }
        table.revalidate();
    }

    /** A cell whose column cuts its text has the text whole in its tooltip. */
    static final class WholeInItsTooltip extends DefaultTableCellRenderer {
        private static final long serialVersionUID = 1L;

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value,
                boolean selected, boolean focused, int row, int column) {
            super.getTableCellRendererComponent(table, value, selected, focused, row, column);
            int room = table.getColumnModel().getColumn(column).getWidth()
                    - table.getColumnModel().getColumnMargin();
            setToolTipText(value != null && getPreferredSize().width > room
                    ? String.valueOf(value) : null);
            return this;
        }
    }
}

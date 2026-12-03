package de.fizkarlsruhe.ise.ontoboard.menu;

import de.fizkarlsruhe.ise.ontoboard.pattern.DesignPattern;
import de.fizkarlsruhe.ise.ontoboard.pattern.PatternFilters;
import de.fizkarlsruhe.ise.ontoboard.pattern.PatternFilters.Chosen;
import de.fizkarlsruhe.ise.ontoboard.pattern.PatternFilters.Facet;
import java.awt.Component;
import java.awt.FlowLayout;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import javax.swing.AbstractButton;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JList;
import javax.swing.JPanel;

/**
 * The row of filters beside the pattern library's search (1.157.0, N48): a drop-down each for
 * publisher, category and domain, and Show all.
 *
 * <p>Each drop-down opens on "All publishers (162)" and lists its values with the number each would
 * show, in {@link PatternFilters}' order. As wide as a value of thirty characters or so: a longer
 * one is cut in the drop-down and whole in its tooltip, so the row fits a 1,024 screen.
 */
final class PatternFilterBar {

    /** Told when a choice changes; not when the counts are redone. */
    interface Listener {
        void changed();
    }

    /** An item of a drop-down: a value, or null for all, and what it reads. */
    static final class Choice {
        private final String value;
        private final String label;

        Choice(String value, String label) {
            this.value = value;
            this.label = label;
        }

        String value() {
            return value;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    /** How wide a drop-down is: a value about this long shows whole. */
    private static final Choice PROTOTYPE = new Choice(null, "ontologydesignpatterns.org (84)");

    private final Listener listener;
    private final Map<Facet, JComboBox<Choice>> combos =
            new EnumMap<Facet, JComboBox<Choice>>(Facet.class);
    private final JButton showAll = new JButton("Show all");
    private final JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
    private Chosen chosen = Chosen.none();
    /** Set while the drop-downs are refilled, so that is not taken as a choice. */
    private boolean refilling;

    PatternFilterBar(Listener listener) {
        this.listener = listener;
        for (final Facet facet : Facet.values()) {
            final JComboBox<Choice> combo = new JComboBox<Choice>();
            combo.setPrototypeDisplayValue(PROTOTYPE);
            combo.setRenderer(new WholeNameRenderer());
            combo.addActionListener(event -> {
                if (refilling) {
                    return;
                }
                Choice picked = (Choice) combo.getSelectedItem();
                chosen = chosen.with(facet, picked == null ? null : picked.value());
                combo.setToolTipText(picked == null ? null : picked.toString());
                listener.changed();
            });
            combos.put(facet, combo);
            row.add(combo);
        }
        showAll.setToolTipText("Every publisher, category and domain again. The search stays as "
                + "it is.");
        showAll.addActionListener(event -> {
            if (chosen.isEmpty()) {
                return;
            }
            chosen = Chosen.none();
            refilling = true;
            try {
                for (JComboBox<Choice> combo : combos.values()) {
                    if (combo.getItemCount() > 0) {
                        combo.setSelectedIndex(0);
                        combo.setToolTipText(String.valueOf(combo.getItemAt(0)));
                    }
                }
            } finally {
                refilling = false;
            }
            listener.changed();
        });
        row.add(showAll);
    }

    JComponent component() {
        return row;
    }

    JComboBox<Choice> combo(Facet facet) {
        return combos.get(facet);
    }

    AbstractButton showAll() {
        return showAll;
    }

    /** What is chosen. */
    Chosen chosen() {
        return chosen;
    }

    /**
     * Redoes each drop-down's counts for the search and the other choices, keeping what is chosen.
     * A value no longer in the library - one of the person's own patterns, removed - goes back to
     * all.
     */
    void recount(List<DesignPattern> all, String search) {
        refilling = true;
        try {
            for (Facet facet : Facet.values()) {
                JComboBox<Choice> combo = combos.get(facet);
                String keep = chosen.get(facet);
                combo.removeAllItems();
                combo.addItem(new Choice(null, "All " + facet.plural() + " ("
                        + PatternFilters.allCount(all, facet, chosen, search) + ")"));
                int selected = 0;
                for (PatternFilters.Value value
                        : PatternFilters.values(all, facet, chosen, search)) {
                    if (value.getName().equals(keep)) {
                        selected = combo.getItemCount();
                    }
                    combo.addItem(new Choice(value.getName(),
                            value.getName() + " (" + value.getCount() + ")"));
                }
                if (keep != null && selected == 0) {
                    chosen = chosen.with(facet, null);
                }
                combo.setSelectedIndex(selected);
                combo.setToolTipText(String.valueOf(combo.getSelectedItem()));
            }
        } finally {
            refilling = false;
        }
    }

    /** What to say when the filters leave nothing: how to widen the list. Null with no filter. */
    String nothingShown() {
        return chosen.isEmpty() ? null
                : "Nothing matches with these filters. Show all clears them; the search stays as "
                        + "it is.";
    }

    /** Each value whole in its tooltip, as it is cut in the drop-down. */
    private static final class WholeNameRenderer extends DefaultListCellRenderer {
        private static final long serialVersionUID = 1L;

        @Override
        public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                boolean selected, boolean focused) {
            super.getListCellRendererComponent(list, value, index, selected, focused);
            setToolTipText(value == null ? null : value.toString());
            return this;
        }
    }
}

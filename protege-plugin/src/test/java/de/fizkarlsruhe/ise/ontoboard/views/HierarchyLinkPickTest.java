package de.fizkarlsruhe.ise.ontoboard.views;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Component;
import java.awt.Container;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import javax.swing.JComboBox;
import javax.swing.JList;
import javax.swing.JOptionPane;
import org.junit.jupiter.api.Test;

/**
 * N2 (1.156.0): "nothing in the list is selected until the person selects it, as D5 asks
 * everywhere". The board's list of a parent or a type to link to opened with its first item
 * chosen, as Choose target did (D5): OK without a choice linked the term to whatever came first.
 */
class HierarchyLinkPickTest {

    /** The answers a person would give, one dialog at a time. */
    private static final class Answers implements SchemaCanvasView.PickDialogs {
        final Deque<Object> picks = new ArrayDeque<Object>();
        final List<String> told = new ArrayList<String>();

        @Override
        public Object pick(Object[] items, String title, String message) {
            return picks.isEmpty() ? null : picks.poll();
        }

        @Override
        public void tell(String title, String message) {
            told.add(message);
        }
    }

    @Test
    void okWithNothingPickedSaysSoAndAsksAgain() {
        Answers answers = new Answers();
        answers.picks.add(SchemaCanvasView.NOTHING_PICKED);
        answers.picks.add("material entity");

        Object picked = SchemaCanvasView.pickOne(new Object[] {"material entity", "object"},
                "Subclass of", "pizza ⊑ ...", answers);

        assertEquals("material entity", picked);
        assertEquals(1, answers.told.size(), String.valueOf(answers.told));
        assertTrue(answers.told.get(0).startsWith("Choose one first"), answers.told.get(0));
    }

    @Test
    void cancelPicksNothing() {
        Answers answers = new Answers();

        assertNull(SchemaCanvasView.pickOne(new Object[] {"material entity", "object"},
                "Subclass of", "pizza ⊑ ...", answers));
        assertTrue(answers.told.isEmpty());
    }

    /**
     * A list, short or long, with nothing picked. Not JOptionPane's own input: below 20 items
     * that is a combo box, whose model picks the first item the moment it is added.
     */
    @Test
    void theListStartsWithNothingPicked() {
        Object[] many = new Object[25];
        for (int at = 0; at < many.length; at++) {
            many[at] = "class " + at;
        }
        for (Object[] items : new Object[][] {{"a", "b", "c"}, many}) {
            JOptionPane pane = SchemaCanvasView.pickPane(items, "Pick");
            assertNull(find(pane, JComboBox.class), "no combo box for " + items.length);
            JList<?> list = find(pane, JList.class);
            assertNotNull(list, "a list for " + items.length);
            assertEquals(items.length, list.getModel().getSize());
            assertEquals(-1, list.getSelectedIndex(), "nothing picked of " + items.length);
        }
    }

    private static <T extends Component> T find(Container in, Class<T> type) {
        for (Component child : in.getComponents()) {
            if (type.isInstance(child)) {
                return type.cast(child);
            }
            if (child instanceof Container) {
                T found = find((Container) child, type);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }
}

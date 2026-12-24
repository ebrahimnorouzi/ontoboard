package de.fizkarlsruhe.ise.ontoboard.assistant.ui;

import de.fizkarlsruhe.ise.ontoboard.assistant.chat.NameResolver;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Insets;
import java.util.ArrayList;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.plaf.basic.BasicHTML;
import javax.swing.text.View;

/**
 * What the model asked for (spec D7), as one click: "Add hasTopping and cheese topping, and ask
 * again". Names not in the ontology and names two terms share are listed and not added - the
 * person decides what goes to the model, never the model.
 *
 * <p>Its words wrap at the width the column gives it (Task 44, 1.160.0): on one line the
 * button ran past a narrow column's edge, and the person could not read all the terms it adds
 * and sends.
 */
public final class NeedsBar extends JPanel implements StackLayout.Measured {

    private static final long serialVersionUID = 1L;

    /** Adds the found terms and asks the same question again. */
    public interface OnAdd {
        void addAndAsk(List<NameResolver.Resolution> found);
    }

    private final OnAdd onAdd;

    /** The button and the lines: their words wrap at the bar's width. */
    private final List<JComponent> words = new ArrayList<JComponent>();

    public NeedsBar(OnAdd onAdd) {
        this.onAdd = onAdd;
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setBorder(BorderFactory.createEmptyBorder(2, 4, 2, 4));
        setVisible(false);
    }

    public void setNeeds(List<NameResolver.Resolution> resolutions) {
        removeAll();
        words.clear();
        final List<NameResolver.Resolution> found = new ArrayList<NameResolver.Resolution>();
        List<String> missing = new ArrayList<String>();
        List<String> ambiguous = new ArrayList<String>();
        for (NameResolver.Resolution resolution : resolutions) {
            if (resolution.isFound()) {
                found.add(resolution);
            } else if (resolution.isAmbiguous()) {
                ambiguous.add(resolution.getName() + " ("
                        + String.join(", ", resolution.getCandidates()) + ")");
            } else {
                missing.add(resolution.getName());
            }
        }
        if (!found.isEmpty()) {
            List<String> labels = new ArrayList<String>();
            for (NameResolver.Resolution resolution : found) {
                labels.add(resolution.getLabel());
            }
            JButton add = wrapping(new JButton(), "Add " + joined(labels) + ", and ask again");
            add.setToolTipText("The model asked to see these terms. They are added to the context"
                    + " and the same question is sent again.");
            add.addActionListener(event -> {
                setVisible(false);
                onAdd.addAndAsk(found);
            });
            JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
            row.setOpaque(false);
            // Left, as the lines are: a box lines up its parts' alignments, and a centred row
            // put the lines' left edge at the bar's middle.
            row.setAlignmentX(LEFT_ALIGNMENT);
            row.add(add);
            add(row);
            words.add(add);
        }
        if (!missing.isEmpty()) {
            add(muted("not in this ontology: " + String.join(", ", missing)));
        }
        if (!ambiguous.isEmpty()) {
            add(muted("ambiguous: " + String.join("; ", ambiguous)));
        }
        setVisible(!resolutions.isEmpty());
        revalidate();
        repaint();
    }

    private JLabel muted(String text) {
        JLabel label = wrapping(new JLabel(), text);
        label.setForeground(Color.GRAY);
        label.setAlignmentX(LEFT_ALIGNMENT);
        words.add(label);
        return label;
    }

    /** The words as HTML, so they can wrap; its name for a screen reader stays the words. */
    private static <T extends JComponent> T wrapping(T part, String words) {
        String html = "<html>" + words.replace("&", "&amp;").replace("<", "&lt;")
                .replace(">", "&gt;") + "</html>";
        if (part instanceof JLabel) {
            ((JLabel) part).setText(html);
        } else {
            ((JButton) part).setText(html);
        }
        part.getAccessibleContext().setAccessibleName(words);
        return part;
    }

    /** The bar's height at the width, its words wrapped there. */
    @Override
    public int heightAt(int width) {
        Insets insets = getInsets();
        int inner = Math.max(1, width - insets.left - insets.right);
        for (JComponent part : words) {
            if (fit(part, inner)) {
                part.invalidate();
            }
        }
        return getPreferredSize().height;
    }

    /**
     * Gives a label or button the size of its words wrapped at the width, or leaves it its own
     * size when they fit on one line. True when its preferred size changed.
     */
    static boolean fit(JComponent part, int width) {
        Object html = part.getClientProperty(BasicHTML.propertyKey);
        if (!(html instanceof View)) {
            return false;
        }
        View root = (View) html;
        Insets insets = part.getInsets();
        int room = Math.max(1, width - insets.left - insets.right);
        // The root's own width is the one it was last laid out at; its view's is one line's.
        float oneLine = root.getView(0).getPreferredSpan(View.X_AXIS);
        Dimension wanted = null;
        if (oneLine > room) {
            root.setSize(room, 0);
            int height = (int) Math.ceil(root.getPreferredSpan(View.Y_AXIS));
            wanted = new Dimension(width, height + insets.top + insets.bottom);
        } else {
            root.setSize(oneLine, 0);
        }
        Dimension was = part.isPreferredSizeSet() ? part.getPreferredSize() : null;
        part.setPreferredSize(wanted);
        return wanted == null ? was != null : !wanted.equals(was);
    }

    /** "a", "a and b", "a, b and c". */
    static String joined(List<String> labels) {
        if (labels.size() <= 1) {
            return labels.isEmpty() ? "" : labels.get(0);
        }
        return String.join(", ", labels.subList(0, labels.size() - 1)) + " and "
                + labels.get(labels.size() - 1);
    }
}

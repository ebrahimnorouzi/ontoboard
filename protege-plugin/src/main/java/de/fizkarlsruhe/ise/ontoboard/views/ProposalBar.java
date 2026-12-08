package de.fizkarlsruhe.ise.ontoboard.views;

import de.fizkarlsruhe.ise.ontoboard.canvas.SchemaStyles;
import de.fizkarlsruhe.ise.ontoboard.canvas.WrapLayout;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.util.function.Supplier;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.UIManager;

/**
 * Above the board while it shows an answer's changes (N10, 1.158.0): what is proposed,
 * in the proposal's colour, then Accept all, Reject all and Hide - and why a decision made on the
 * board did nothing, when it did not. Its words wrap, so it is as tall as the width it is given
 * needs.
 */
final class ProposalBar extends JPanel {

    private static final long serialVersionUID = 1L;
    private static final int GAP = 6;

    private final JTextArea sentence = area();
    private final JTextArea refused = area();
    private final JPanel buttons = new JPanel(new WrapLayout(FlowLayout.LEFT, 4, 2));
    private final JButton acceptAll = new JButton("Accept all");
    private final JButton rejectAll = new JButton("Reject all");
    private final JButton hide = new JButton("Hide");

    /**
     * @param accept the answer's Accept all: null when applied, else why nothing was
     * @param reject its Reject all
     * @param hideIt takes the preview off the board
     */
    ProposalBar(Supplier<String> accept, Runnable reject, Runnable hideIt) {
        super(null);
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));
        sentence.setFont(sentence.getFont().deriveFont(Font.BOLD));
        sentence.setForeground(Color.decode(SchemaStyles.PROPOSED_INK));
        refused.setForeground(Color.decode(SchemaStyles.UNSATISFIABLE_STROKE));
        refused.setVisible(false);
        acceptAll.setToolTipText("Apply every open change of this answer as one change: one"
                + " Edit > Undo takes all of it back.");
        acceptAll.addActionListener(event -> {
            refuse(null);
            refuse(accept.get());
        });
        rejectAll.setToolTipText("Decline every open change of this answer. Nothing changes.");
        rejectAll.addActionListener(event -> {
            refuse(null);
            reject.run();
        });
        hide.setToolTipText("Take the preview off the board. Nothing changes, and the answer's"
                + " changes stay open in the assistant's column.");
        hide.addActionListener(event -> hideIt.run());
        buttons.setOpaque(false);
        buttons.add(acceptAll);
        buttons.add(rejectAll);
        buttons.add(hide);
        add(sentence);
        add(refused);
        add(buttons);
    }

    private static JTextArea area() {
        JTextArea area = new JTextArea();
        area.setEditable(false);
        area.setFocusable(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setOpaque(false);
        area.setBorder(BorderFactory.createEmptyBorder());
        Font font = UIManager.getFont("Label.font");
        if (font != null) {
            area.setFont(font);
        }
        return area;
    }

    /** What is proposed, in a sentence. */
    void say(String text) {
        if (!text.equals(sentence.getText())) {
            sentence.setText(text);
            revalidate();
            repaint();
        }
    }

    /**
     * Why a decision made on the board did nothing - Accept all, or a box's Accept, Rename or Ask
     * the assistant to revise (N11); null clears it.
     */
    void refuse(String why) {
        refused.setText(why == null ? "" : why);
        refused.setVisible(why != null);
        revalidate();
        repaint();
    }

    /**
     * Whether Accept all and Reject all can be pressed: not once nothing of the answer is drawn,
     * where the bar stays only to say why a decision did nothing (N11 review).
     */
    void deciding(boolean open) {
        acceptAll.setEnabled(open);
        rejectAll.setEnabled(open);
    }

    /** As tall as its words need at this width, with the buttons under them. */
    int heightAt(int width) {
        Insets insets = getInsets();
        int inner = Math.max(1, width - insets.left - insets.right);
        int height = insets.top + textHeight(sentence, inner) + GAP + buttonsHeight(inner)
                + insets.bottom;
        return refused.isVisible() ? height + GAP + textHeight(refused, inner) : height;
    }

    private static int textHeight(JTextArea area, int width) {
        area.setSize(width, Short.MAX_VALUE);
        return area.getPreferredSize().height;
    }

    private int buttonsHeight(int width) {
        buttons.setSize(width, Short.MAX_VALUE);
        return buttons.getPreferredSize().height;
    }

    /** The words on one line, or the buttons in one row, whichever is wider. */
    @Override
    public Dimension getPreferredSize() {
        Insets insets = getInsets();
        FontMetrics metrics = sentence.getFontMetrics(sentence.getFont());
        int words = metrics.stringWidth(sentence.getText()) + 4;
        int row = 0;
        for (java.awt.Component button : buttons.getComponents()) {
            row += button.getPreferredSize().width + 4;
        }
        int width = Math.max(words, row) + insets.left + insets.right;
        return new Dimension(width, heightAt(width));
    }

    @Override
    public void doLayout() {
        Insets insets = getInsets();
        int inner = Math.max(1, getWidth() - insets.left - insets.right);
        int y = insets.top;
        int words = textHeight(sentence, inner);
        sentence.setBounds(insets.left, y, inner, words);
        y += words + GAP;
        if (refused.isVisible()) {
            int why = textHeight(refused, inner);
            refused.setBounds(insets.left, y, inner, why);
            y += why + GAP;
        }
        buttons.setBounds(insets.left, y, inner, buttonsHeight(inner));
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(Color.WHITE);
            g.fillRoundRect(1, 1, getWidth() - 3, getHeight() - 3, 12, 12);
            g.setColor(Color.decode(SchemaStyles.PROPOSED_INK));
            g.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 10f,
                    new float[] {10f, 4f}, 0f));
            g.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3, 12, 12);
        } finally {
            g.dispose();
        }
    }
}

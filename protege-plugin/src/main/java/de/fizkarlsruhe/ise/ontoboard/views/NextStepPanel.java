package de.fizkarlsruhe.ise.ontoboard.views;

import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.ProposedStep;
import java.awt.Color;
import java.awt.Font;
import java.util.function.Function;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;

/**
 * The project's next step with its button, in a column with no model set up (1.159.0, C6): the
 * step OntoBoard worked out needs no model to be shown or run. A run refused says why.
 */
final class NextStepPanel extends JPanel {

    private static final long serialVersionUID = 1L;

    private final transient Function<String, String> runner;
    private final JLabel title = new JLabel();
    private final JLabel words = new JLabel();
    private final JButton button = new JButton();
    private final JLabel why = new JLabel();
    private transient ProposedStep shown;
    private String wordsText = "";
    private String whyText = "";

    /** @param runner runs a step's action: null when it ran, otherwise why not */
    NextStepPanel(Function<String, String> runner) {
        this.runner = runner;
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setOpaque(false);
        title.setFont(title.getFont().deriveFont(Font.BOLD));
        why.setForeground(new Color(0xA0, 0x40, 0x00));
        for (JComponent each : new JComponent[] {title, words, button, why}) {
            each.setAlignmentX(CENTER_ALIGNMENT);
            add(each);
        }
        why.setVisible(false);
        button.addActionListener(event -> run());
        setVisible(false);
    }

    /** Shows a step, or hides the panel for none. */
    void show(ProposedStep step) {
        shown = step;
        whyText = "";
        why.setVisible(false);
        setVisible(step != null);
        if (step == null) {
            return;
        }
        title.setText("Next: " + step.getTitle());
        wordsText = step.getWords() == null ? "" : step.getWords();
        words.setText(wrapped(wordsText));
        button.setText(step.getActionLabel() == null ? "" : step.getActionLabel());
        button.setVisible(step.getAction() != null);
        revalidate();
        repaint();
    }

    private void run() {
        if (shown == null || shown.getAction() == null) {
            return;
        }
        String refused = runner.apply(shown.getAction());
        whyText = refused == null ? "" : shown.getActionLabel() + " did not run: " + refused;
        why.setText(wrapped(whyText));
        why.setVisible(refused != null);
        revalidate();
        repaint();
    }

    private static String wrapped(String text) {
        return "<html><div style='width:220px;text-align:center'>" + text.replace("&", "&amp;")
                .replace("<", "&lt;").replace(">", "&gt;") + "</div></html>";
    }

    /** What it says, for tests: the title, the words, and why a run did not happen. */
    String text() {
        return (title.getText() + "\n" + wordsText + (whyText.isEmpty() ? "" : "\n" + whyText))
                .trim();
    }

    JButton button() {
        return button;
    }
}

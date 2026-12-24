package de.fizkarlsruhe.ise.ontoboard.assistant.ui;

import de.fizkarlsruhe.ise.ontoboard.assistant.tasks.TaskLibrary;
import de.fizkarlsruhe.ise.ontoboard.assistant.tasks.TaskPrompts;
import java.awt.Color;
import java.awt.Component;
import java.awt.FlowLayout;
import java.io.IOException;
import java.util.List;
import java.util.function.Predicate;
import java.util.function.Supplier;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

/**
 * Settings' Tasks page (1.159.0, Phase 2): what the assistant is asked when a button asks it,
 * task by task, in words a person or a team can change. The text, its placeholders, what an edit
 * leaves out or names wrongly - saved all the same, with a warning - and where an edit is kept.
 *
 * <p>The fixed rules are not here and cannot be edited: they go with every request, whatever a
 * prompt says - proposals only, never an IRI the model was not shown, the block formats.
 */
public final class TaskEditor extends JPanel {

    private static final long serialVersionUID = 1L;

    /** A warning's colour: readable on the panel, as a note's grey is. */
    private static final Color WARNING = new Color(0x9A, 0x4A, 0x00);

    private final transient Supplier<TaskLibrary> library;
    private final transient Supplier<String> whereKept;
    private final transient Predicate<String> confirm;
    private final JComboBox<String> tasks =
            new JComboBox<String>(TaskPrompts.ids().toArray(new String[0]));
    private final JTextArea text = new JTextArea(8, 30);
    private final Note placeholders = new Note(" ", Color.GRAY);
    private final Note warnings = new Note(" ", WARNING);
    private final Note where = new Note(" ", Color.GRAY);
    private final JButton save = new JButton("Save");
    private final JButton discard = new JButton("Discard");
    private final JButton reset = new JButton("Reset");
    private String shown;
    /** What the shown prompt held when it was read or saved: typed text differs from it. */
    private String loaded = "";
    /** Typed and not saved, by task, while another task is shown (E1, 1.159.0, I3). */
    private final java.util.Map<String, String> drafts = new java.util.HashMap<String, String>();

    /**
     * @param library the active ontology's prompts: its project's, or the person's
     * @param whereKept the line that says where an edit is kept now
     * @param confirm asks a yes-or-no question; Reset asks first
     */
    public TaskEditor(Supplier<TaskLibrary> library, Supplier<String> whereKept,
            Predicate<String> confirm) {
        super(new StackLayout(4));
        this.library = library;
        this.whereKept = whereKept;
        this.confirm = confirm;
        tasks.setRenderer(new DefaultListCellRenderer() {
            private static final long serialVersionUID = 1L;

            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                    boolean selected, boolean focused) {
                return super.getListCellRendererComponent(list,
                        value == null ? "" : TaskPrompts.name(value.toString()), index, selected,
                        focused);
            }
        });
        tasks.addActionListener(event -> {
            Object chosen = tasks.getSelectedItem();
            if (chosen != null && !chosen.equals(shown)) {
                pick(chosen.toString());
            }
        });
        text.setLineWrap(true);
        text.setWrapStyleWord(true);
        text.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent event) {
                warn();
            }

            @Override
            public void removeUpdate(DocumentEvent event) {
                warn();
            }

            @Override
            public void changedUpdate(DocumentEvent event) {
                warn();
            }
        });
        save.setToolTipText("Keep this text as the task's prompt");
        save.addActionListener(event -> keep());
        discard.setToolTipText("Show the prompt as it is kept, dropping what was typed");
        discard.addActionListener(event -> {
            drafts.remove(shown);
            show(shown);
        });
        reset.setToolTipText("Go back to OntoBoard's own prompt for this task");
        reset.addActionListener(event -> backToShipped());
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        buttons.add(save);
        buttons.add(discard);
        buttons.add(reset);
        add(tasks);
        add(new JScrollPane(text));
        add(placeholders);
        add(warnings);
        add(buttons);
        add(where);
        show(TaskPrompts.ids().get(0));
    }

    /**
     * Shows the chosen task's prompt again, as it is kept: another ontology may be active. Text
     * typed and not saved stays on screen (E1, I3): Save keeps it, Discard drops it.
     */
    public void reload() {
        if (typed()) {
            placeholders.setText(placeholderLine(shown));
            lines();
            where.setText(where.getText() + NOT_SAVED);
            return;
        }
        show(shown);
    }

    /** What the line under the text adds while typed text is not saved. */
    private static final String NOT_SAVED =
            " What you typed is not saved: Save keeps it, Discard drops it.";

    /** Whether the text shown is not what is kept: typed, and not saved. */
    private boolean typed() {
        return shown != null && !text.getText().equals(loaded);
    }

    /** Another task: what was typed for this one waits until it is shown again (E1, I3). */
    private void pick(String id) {
        if (typed()) {
            drafts.put(shown, text.getText());
        }
        show(id);
        String draft = drafts.remove(id);
        if (draft != null) {
            text.setText(draft);
            text.setCaretPosition(0);
            where.setText(where.getText() + NOT_SAVED);
        }
    }

    private void show(String id) {
        shown = id;
        if (!id.equals(tasks.getSelectedItem())) {
            tasks.setSelectedItem(id);
        }
        loaded = library.get().text(id);
        text.setText(loaded);
        text.setCaretPosition(0);
        placeholders.setText(placeholderLine(id));
        lines();
    }

    private void keep() {
        try {
            library.get().edit(shown, text.getText());
        } catch (IOException notKept) {
            warnings.setText("Not saved: " + notKept.getMessage());
            return;
        }
        loaded = text.getText();
        drafts.remove(shown);
        lines();
    }

    private void backToShipped() {
        if (!confirm.test("Reset \"" + TaskPrompts.name(shown) + "\" to OntoBoard's own prompt?"
                + " The edited text is lost.")) {
            return;
        }
        try {
            library.get().reset(shown);
        } catch (IOException notReset) {
            warnings.setText("Not reset: " + notReset.getMessage());
            return;
        }
        drafts.remove(shown);
        show(shown);
    }

    private void lines() {
        warn();
        // M35 (1.160.0): Reset waits for an edited prompt; it was enabled on OntoBoard's own.
        reset.setEnabled(library.get().isEdited(shown));
        where.setText(whereKept.get() + (library.get().isEdited(shown)
                ? " This prompt is edited: Reset brings OntoBoard's own back."
                : " This is OntoBoard's own prompt."));
    }

    private void warn() {
        List<String> said = TaskPrompts.check(shown, text.getText());
        warnings.setText(said.isEmpty() ? " " : String.join(" ", said));
        // M35 (1.160.0): Save and Discard wait for typed text; they were always enabled.
        save.setEnabled(typed());
        discard.setEnabled(typed());
    }

    /** The task's placeholders, each with what it stands for, and how a choice is written. */
    static String placeholderLine(String id) {
        List<String> names = TaskPrompts.placeholders(id);
        if (names.isEmpty()) {
            return "This prompt has no placeholders.";
        }
        StringBuilder line = new StringBuilder("Placeholders: ");
        for (int i = 0; i < names.size(); i++) {
            line.append(i == 0 ? "" : ", ").append('{').append(names.get(i)).append("} ")
                    .append(TaskPrompts.means(names.get(i)));
        }
        return line.append(". {?name}...{/name} is kept only when it has a value,"
                + " {!name}...{/name} only when it has none.").toString();
    }

    void choose(String id) {
        pick(id);
    }

    JTextArea text() {
        return text;
    }

    String warnings() {
        return warnings.getText();
    }

    String where() {
        return where.getText();
    }

    JButton save() {
        return save;
    }

    JButton discard() {
        return discard;
    }

    JButton reset() {
        return reset;
    }
}

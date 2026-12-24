package de.fizkarlsruhe.ise.ontoboard.assistant.ui;

import de.fizkarlsruhe.ise.ontoboard.assistant.history.DecisionSummary;
import de.fizkarlsruhe.ise.ontoboard.assistant.project.ProjectFolder;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTextArea;
import javax.swing.ListSelectionModel;
import org.semanticweb.owlapi.model.OWLOntology;

/**
 * The History tab: this project's saved conversations, newest first, and the one picked, as it
 * was written - read-only. First of all, chosen when the tab opens, the decisions of them all
 * summed up (C7, 1.158.0), and Copy as TSV gives every decision to a spreadsheet. Without a
 * project folder, or before anything was saved, it says how conversations come to be saved.
 */
public final class HistoryPanel extends JPanel {

    private static final long serialVersionUID = 1L;

    static final String HOW = "Conversations are kept here when Settings > \"Save conversations in"
            + " this project\" is on. Each one is a Markdown file in assistant/conversations/,"
            + " next to the ontology, with a table of its decisions beside it - or in"
            + " assistant/conversations/released/ for those whose author released them. Each"
            + " person chooses for their own in Settings.";

    private final Supplier<ProjectFolder> project;
    private final Supplier<OWLOntology> ontology;
    private final Supplier<File> projectRoot;
    private final Supplier<File> sheetsFolder;
    private final DefaultListModel<String> names = new DefaultListModel<String>();
    private final JList<String> list = new JList<String>(names);
    private final JTextArea shown = new JTextArea();
    private final List<File> files = new ArrayList<File>();
    private final JButton copyTsv = new JButton("Copy as TSV");
    private final JLabel copied = new JLabel(" ");
    private Consumer<String> clipboard = text -> Toolkit.getDefaultToolkit().getSystemClipboard()
            .setContents(new StringSelection(text), null);
    /** Read at every reload: what the first entry shows and Copy as TSV copies. */
    private DecisionSummary summary;
    private boolean summaryListed;

    public HistoryPanel(Supplier<ProjectFolder> project) {
        this(project, () -> null);
    }

    /**
     * @param ontology the ontology open now, which the accepted changes are checked against
     *     (C7, N7); null from the supplier when none is
     */
    public HistoryPanel(Supplier<ProjectFolder> project, Supplier<OWLOntology> ontology) {
        this(project, ontology, () -> null, () -> null);
    }

    /**
     * @param projectRoot the project around the open ontology, whose src/sparql holds the tests
     *     accepted (1.160.0, M9); null from the supplier when there is none
     * @param sheetsFolder the folder of its sheets, where accepted sheet changes are looked for
     *     (M15); null from the supplier when there is none
     */
    public HistoryPanel(Supplier<ProjectFolder> project, Supplier<OWLOntology> ontology,
            Supplier<File> projectRoot, Supplier<File> sheetsFolder) {
        super(new BorderLayout(0, 4));
        this.project = project;
        this.ontology = ontology;
        this.projectRoot = projectRoot;
        this.sheetsFolder = sheetsFolder;
        setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) {
                showPicked();
            }
        });
        shown.setEditable(false);
        shown.setLineWrap(true);
        shown.setWrapStyleWord(true);
        shown.setFont(new Font(Font.MONOSPACED, Font.PLAIN, shown.getFont().getSize()));
        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, new JScrollPane(list),
                new JScrollPane(shown));
        split.setResizeWeight(0.25);
        split.setBorder(BorderFactory.createEmptyBorder());
        JButton refresh = new JButton("Refresh");
        refresh.addActionListener(event -> reload());
        copyTsv.setToolTipText("Every decision of every conversation counted, one row each with"
                + " its file, for a spreadsheet");
        copyTsv.setEnabled(false);
        copyTsv.addActionListener(event -> copyTsv());
        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        top.add(refresh);
        top.add(copyTsv);
        top.add(copied);
        add(top, BorderLayout.NORTH);
        add(split, BorderLayout.CENTER);
    }

    /** The active ontology's saved conversations, and their decisions summed up, again. */
    public void reload() {
        names.clear();
        files.clear();
        copied.setText(" ");
        ProjectFolder folder = project.get();
        summary = null;
        if (folder != null) {
            files.addAll(folder.conversations());
            summary = DecisionSummary.of(folder);
            OWLOntology open = ontology.get();
            if (open != null) {
                summary.checkedAgainst(open, DecisionSummary.nameOf(open), projectRoot.get(),
                        sheetsFolder.get());
            }
        }
        // Listed whenever something was saved: it also names what it could not count.
        summaryListed = summary != null && (!files.isEmpty() || !summary.counted().isEmpty()
                || !summary.unreadable().isEmpty());
        copyTsv.setEnabled(summary != null && summary.proposals() > 0);
        if (summaryListed) {
            names.addElement(DecisionSummary.TITLE);
        }
        for (File file : files) {
            names.addElement(file.getName());
        }
        if (names.isEmpty()) {
            shown.setLineWrap(true);
            shown.setText(HOW);
        } else {
            list.setSelectedIndex(0);
            showPicked();
        }
    }

    private void showPicked() {
        int index = list.getSelectedIndex();
        if (summaryListed && index == 0) {
            // Its tables are aligned in columns: wrapped, they would not be.
            shown.setLineWrap(false);
            shown.setText(summary.text());
            shown.setCaretPosition(0);
            return;
        }
        int file = summaryListed ? index - 1 : index;
        if (file < 0 || file >= files.size()) {
            return;
        }
        shown.setLineWrap(true);
        try {
            shown.setText(new String(Files.readAllBytes(files.get(file).toPath()),
                    StandardCharsets.UTF_8));
            shown.setCaretPosition(0);
        } catch (IOException unreadable) {
            shown.setText("This file could not be read: " + unreadable.getMessage());
        }
    }

    /** Every row the summary counted, with its file, onto the clipboard. */
    void copyTsv() {
        if (summary == null || summary.proposals() == 0) {
            return;
        }
        try {
            clipboard.accept(summary.tsv());
            copied.setText("Copied " + summary.proposals()
                    + (summary.proposals() == 1 ? " row." : " rows."));
        } catch (RuntimeException unavailable) {
            // HeadlessException, or the clipboard busy with another program.
            copied.setText("Not copied: the clipboard is busy. Try again.");
        }
    }

    // ------------------------------------------------------------------ for tests

    void setClipboard(Consumer<String> copier) {
        clipboard = copier;
    }

    List<String> listedNames() {
        List<String> listed = new ArrayList<String>();
        for (int i = 0; i < names.size(); i++) {
            listed.add(names.get(i));
        }
        return listed;
    }

    void select(int index) {
        list.setSelectedIndex(index);
        showPicked();
    }

    String shownText() {
        return shown.getText();
    }
}

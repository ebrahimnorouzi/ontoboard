package de.fizkarlsruhe.ise.ontoboard.menu;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.event.ActionEvent;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JEditorPane;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.ListSelectionModel;
import org.protege.editor.owl.ui.action.ProtegeOWLAction;
import org.semanticweb.owlapi.model.OWLOntology;

/**
 * OntoBoard &gt; Start here: the guide... - the steps from an idea to a released ontology, where the
 * open project is along them, and a button for each that does it.
 *
 * <p>Asked for: "if the user does not know ODK, ROBOT and eXtreme Design they are lost - where to
 * start, what the steps to a release are. Assist them in the plugin: a design or decision tree
 * they can see, click on steps, see what each does, why it is important, the next steps, and what
 * they gain by using OntoBoard - with as little learning as possible." {@link Guide} holds the
 * steps and reads the progress; this draws them.
 */
public class GuideAction extends ProtegeOWLAction {

    private static final long serialVersionUID = 1L;

    private static final Color DONE_COLOUR = new Color(0x2E, 0x7D, 0x32);
    private static final Color NEXT_COLOUR = new Color(0x1F, 0x5F, 0xAF);
    private static final Color LATER_COLOUR = new Color(0x70, 0x70, 0x70);

    private JDialog dialog;
    private JComboBox<Guide.Start> start;
    private JList<Guide.Step> path;
    private JEditorPane details;
    private JButton doIt;
    private JButton back;
    private JButton next;
    private Map<String, Guide.State> states;

    /** Where the guide's facts come from: the open project, but in tests. */
    private final transient Project project;
    /** Works the facts out off the event thread and keeps them until the project changes. */
    private transient ProjectStateCache factsCache;
    /** Rebuilt and waiting for the facts: their next step is selected when they arrive. */
    private boolean selectNextOnArrival;

    /** The menu item's: the guide reads the open project. */
    public GuideAction() {
        this(null, null);
    }

    /**
     * For tests: the guide's facts from {@code project}, worked out by {@code cache}.
     *
     * @param project null for the open project
     * @param cache null for one of its own, off the event thread
     */
    GuideAction(Project project, ProjectStateCache cache) {
        this.project = project != null ? project : new OpenProject();
        this.factsCache = cache;
    }

    @Override
    public void initialise() {
    }

    @Override
    public void dispose() {
    }

    @Override
    public void actionPerformed(ActionEvent event) {
        dialog = new JDialog(javax.swing.SwingUtilities.getWindowAncestor(getOWLWorkspace()),
                "OntoBoard guide", java.awt.Dialog.ModalityType.MODELESS);
        dialog.setContentPane(content());
        dialog.setSize(1020, 640);
        dialog.setLocationRelativeTo(getOWLWorkspace());
        // Coming back to the guide after doing a step is when its tick should appear.
        dialog.addWindowFocusListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowGainedFocus(java.awt.event.WindowEvent event) {
                refreshProgress();
            }
        });
        dialog.setVisible(true);
    }

    /**
     * The guide's content (1.159.0, C6): its steps at once, and their ticks once the project's
     * facts have been worked out off the event thread - at once when nothing changed since.
     */
    JPanel content() {
        JLabel title = new JLabel("From an idea to a released ontology, step by step");
        title.setFont(title.getFont().deriveFont(Font.BOLD, 16f));
        JLabel subtitle = new JLabel("<html>OntoBoard runs what the Ontology Development Kit "
                + "(ODK) and ROBOT would run, from these steps and its menus - inside Protege, "
                + "with nothing else to install. Choose a step to see what it does and why; the "
                + "button under it does it.</html>");
        start = new JComboBox<Guide.Start>(Guide.Start.values());
        start.addActionListener(e -> rebuild());
        JPanel startRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        startRow.add(new JLabel("Starting from:"));
        startRow.add(start);
        JPanel header = new JPanel(new BorderLayout(0, 4));
        header.add(title, BorderLayout.NORTH);
        header.add(subtitle, BorderLayout.CENTER);
        header.add(startRow, BorderLayout.SOUTH);

        path = new JList<Guide.Step>();
        path.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        path.setCellRenderer(new StepRenderer());
        path.setFixedCellHeight(34);
        path.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                describe();
            }
        });
        JScrollPane pathScroll = new JScrollPane(path);
        pathScroll.setPreferredSize(new Dimension(350, 400));

        details = new JEditorPane("text/html", "");
        details.setEditable(false);
        doIt = new JButton();
        doIt.addActionListener(e -> runSelected());
        back = new JButton("Back");
        back.addActionListener(e -> path.setSelectedIndex(Math.max(0,
                path.getSelectedIndex() - 1)));
        next = new JButton("Next step");
        next.addActionListener(e -> path.setSelectedIndex(Math.min(
                path.getModel().getSize() - 1, path.getSelectedIndex() + 1)));
        JPanel stepButtons = new JPanel(new FlowLayout(FlowLayout.LEFT));
        stepButtons.add(doIt);
        stepButtons.add(back);
        stepButtons.add(next);
        JPanel right = new JPanel(new BorderLayout(0, 6));
        right.add(new JScrollPane(details), BorderLayout.CENTER);
        right.add(stepButtons, BorderLayout.SOUTH);

        JLabel why = new JLabel("<html><b>Why OntoBoard:</b> nothing to install - no Docker, no "
                + "command line &nbsp;&middot;&nbsp; your questions become tests that run in "
                + "seconds &nbsp;&middot;&nbsp; start from proven patterns, not a blank page "
                + "&nbsp;&middot;&nbsp; every release versioned, kept and compared &nbsp;&middot;"
                + "&nbsp; one board your team can share</html>");
        why.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, new Color(0xDD, 0xDD, 0xDD)),
                BorderFactory.createEmptyBorder(8, 2, 0, 2)));

        JPanel content = new JPanel(new BorderLayout(10, 10));
        content.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        content.add(header, BorderLayout.NORTH);
        content.add(pathScroll, BorderLayout.WEST);
        content.add(right, BorderLayout.CENTER);
        content.add(why, BorderLayout.SOUTH);
        rebuild();
        return content;
    }

    /**
     * The steps for where the user is starting, shown at once; their ticks follow, and with them
     * the next step to do is selected - unless somebody chose a step meanwhile.
     */
    void rebuild() {
        show(Guide.steps((Guide.Start) start.getSelectedItem()));
        states = null;
        selectNextOnArrival = true;
        path.setSelectedIndex(0);
        refreshProgress();
    }

    /** Puts the steps into the list. */
    private void show(List<Guide.Step> steps) {
        javax.swing.DefaultListModel<Guide.Step> model =
                new javax.swing.DefaultListModel<Guide.Step>();
        for (Guide.Step step : steps) {
            model.addElement(step);
        }
        path.setModel(model);
    }

    /**
     * Asks for the project's facts (1.159.0, C6): worked out off the event thread by N1's cache
     * and kept until the project changes, so coming back to an unchanged project ticks at once.
     */
    void refreshProgress() {
        if (factsCache == null) {
            factsCache = ProjectStateCache.offTheEventThread();
        }
        final Supplier<Guide.Facts> read = project.facts();
        factsCache.get(project.key(), () -> ProjectState.builder(read.get()).make(),
                state -> apply(state.getGuide()));
    }

    /** The project's facts arrived: the steps that fit it, their ticks, and its next step. */
    private void apply(Guide.Facts facts) {
        // One step depends on the project that is open - a project made by 1.135 or before
        // is carried over first. Once it has been, or another project is open, the step is
        // read again; where somebody stands in the list stays.
        List<Guide.Step> fitting = Guide.steps((Guide.Start) start.getSelectedItem(), facts);
        if (path.getModel().getSize() == fitting.size() && !fitting.isEmpty()
                && !fitting.get(0).getAction().equals(
                        path.getModel().getElementAt(0).getAction())) {
            int selected = path.getSelectedIndex();
            show(fitting);
            path.setSelectedIndex(selected);
        }
        java.util.List<Guide.Step> steps = new java.util.ArrayList<Guide.Step>();
        for (int at = 0; at < path.getModel().getSize(); at++) {
            steps.add(path.getModel().getElementAt(at));
        }
        states = Guide.progress(steps, facts);
        if (selectNextOnArrival) {
            selectNextOnArrival = false;
            // Only from where the guide put it: a step chosen while the facts were read stays.
            if (path.getSelectedIndex() <= 0) {
                for (int at = 0; at < steps.size(); at++) {
                    if (states.get(steps.get(at).getId()) == Guide.State.NEXT) {
                        path.setSelectedIndex(at);
                        break;
                    }
                }
            }
        }
        path.repaint();
        describe();
    }

    private void describe() {
        Guide.Step step = path.getSelectedValue();
        if (step == null) {
            return;
        }
        Guide.State state = states == null ? null : states.get(step.getId());
        // The facts are read off the event thread; the step can be read meanwhile.
        String standing = state == null
                ? "<span style='color:#707070'>Reading how far the project is...</span>"
                : standing(step, state);
        int index = path.getSelectedIndex();
        details.setText("<html><body style='font-family:sans-serif;font-size:12px'>"
                + "<h2 style='margin:0'>" + (index + 1) + ". " + escape(step.getTitle()) + "</h2>"
                + "<p>" + standing + "</p>"
                + "<h3 style='margin-bottom:2px'>What it does</h3><p>" + escape(step.getWhat())
                + "</p>"
                + "<h3 style='margin-bottom:2px'>Why it matters</h3><p>" + escape(step.getWhy())
                + "</p>"
                + "<h3 style='margin-bottom:2px'>What OntoBoard does for you</h3><p>"
                + escape(step.getInstead()) + "</p>"
                + (index + 1 < path.getModel().getSize()
                        ? "<p style='color:#707070'>Next: "
                                + escape(path.getModel().getElementAt(index + 1).getTitle())
                                + "</p>" : "<p style='color:#707070'>That is the whole path."
                                + " From here it is a loop: model, test, release.</p>")
                + "</body></html>");
        details.setCaretPosition(0);
        doIt.setText(step.getActionLabel());
        back.setEnabled(index > 0);
        next.setEnabled(index + 1 < path.getModel().getSize());
    }

    /** How a step stands, in a line. */
    private static String standing(Guide.Step step, Guide.State state) {
        switch (state) {
            case DONE:
                return "<span style='color:#2E7D32'><b>Done</b></span> - "
                        + escape(step.getDoneWhen());
            case NEXT:
                return "<span style='color:#1F5FAF'><b>You are here</b></span> - this is "
                        + "the next step for the project you have open.";
            case OPTIONAL:
                return "<b>Optional</b> - " + escape(step.getDoneWhen());
            case EVERY_TIME:
                return "<b>Every time</b> - " + escape(step.getDoneWhen());
            default:
                return "<b>Later</b> - done when: " + escape(step.getDoneWhen());
        }
    }

    /**
     * The term a step shows (1.159.0, C6): {@link ProjectState#SELECT} and its IRI; null for any
     * other action.
     */
    static org.semanticweb.owlapi.model.IRI selectedTerm(String action) {
        if (action == null || !action.startsWith(ProjectState.SELECT)) {
            return null;
        }
        String iri = action.substring(ProjectState.SELECT.length()).trim();
        return iri.isEmpty() ? null : org.semanticweb.owlapi.model.IRI.create(iri);
    }

    /**
     * The competency question a step's action opens Write a test from a question... on (1.160.0,
     * M18): {@link ProjectState#TEST} and its words; null for any other action.
     */
    static String questionOf(String action) {
        if (action == null || !action.startsWith(ProjectState.TEST)) {
            return null;
        }
        String words = action.substring(ProjectState.TEST.length()).trim();
        return words.isEmpty() ? null : words;
    }

    /**
     * A step's action run as its button runs it, from anywhere in the window (1.159.0, C6): the
     * assistant's step card, and the column's next step while no model is set up.
     *
     * @return null when it ran; otherwise why not
     */
    public static String runFor(org.protege.editor.owl.OWLEditorKit kit, String action) {
        GuideAction runner = new GuideAction();
        runner.setEditorKit(kit);
        return runner.run(action);
    }

    /** Does the selected step: its menu item, or one of the guide's own three. */
    private void runSelected() {
        Guide.Step step = path.getSelectedValue();
        if (step == null) {
            return;
        }
        String refused = run(step.getAction());
        if (refused != null) {
            javax.swing.JOptionPane.showMessageDialog(dialog, "Could not do that: " + refused,
                    step.getTitle(), javax.swing.JOptionPane.WARNING_MESSAGE);
        }
        refreshProgress();
    }

    /**
     * Runs a step's action: its menu item, one of the guide's own three, a term selected, or
     * Write a test from a question... opened on a question.
     *
     * @return null when it ran; otherwise why not
     */
    String run(String what) {
        if (what == null) {
            return "This step has nothing to run.";
        }
        try {
            org.semanticweb.owlapi.model.IRI term = selectedTerm(what);
            if (term != null) {
                return select(term);
            }
            String question = questionOf(what);
            if (question != null) {
                // 1.160.0, M18: the step's question, kept as the test's own words.
                QuestionTestAction write = new QuestionTestAction();
                write.setEditorKit(getOWLEditorKit());
                write.openFor(question);
                return null;
            }
            if ("requirements".equals(what)) {
                openRequirements();
            } else if ("board".equals(what)) {
                openTheBoard();
            } else if ("tests".equals(what)) {
                // The question picked from lists, rather than a stub to fill with SPARQL.
                QuestionTestAction write = new QuestionTestAction();
                write.setEditorKit(getOWLEditorKit());
                write.actionPerformed(null);
            } else {
                ProtegeOWLAction action = (ProtegeOWLAction) Class.forName(what).newInstance();
                action.setEditorKit(getOWLEditorKit());
                action.initialise();
                action.actionPerformed(null);
            }
            return null;
        } catch (Exception cannot) {
            return cannot.getMessage() == null ? cannot.toString() : cannot.getMessage();
        }
    }

    /** Selects a term of the open ontology: every view that follows the selection shows it. */
    private String select(org.semanticweb.owlapi.model.IRI term) {
        OWLOntology ontology = getOWLModelManager().getActiveOntology();
        java.util.Set<org.semanticweb.owlapi.model.OWLEntity> found = ontology == null
                ? java.util.Collections.<org.semanticweb.owlapi.model.OWLEntity>emptySet()
                : ontology.getEntitiesInSignature(term,
                        org.semanticweb.owlapi.model.parameters.Imports.INCLUDED);
        if (found.isEmpty()) {
            return "<" + term + "> is not in the open ontology.";
        }
        getOWLWorkspace().getOWLSelectionModel().setSelectedEntity(found.iterator().next());
        return null;
    }

    private void openRequirements() throws java.io.IOException {
        File root = projectRoot();
        if (root == null) {
            return;
        }
        File existing = new File(root, "docs/xd/requirements.md");
        File document = existing.isFile() ? existing : new File(root, "docs/requirements.md");
        if (!document.isFile()) {
            document.getParentFile().mkdirs();
            Files.write(document.toPath(), Guide.requirementsTemplate(projectTitle())
                    .getBytes(StandardCharsets.UTF_8));
        }
        open(document);
    }

    /** Opens a file in the program the system uses for it, or says where it is. */
    private void open(File file) {
        try {
            if (java.awt.Desktop.isDesktopSupported()
                    && java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.OPEN)) {
                java.awt.Desktop.getDesktop().open(file);
                return;
            }
        } catch (Exception noProgramForIt) {
            // Said below instead.
        }
        javax.swing.JOptionPane.showMessageDialog(dialog, "It is here:\n" + file.getAbsolutePath(),
                "Open it in any text editor", javax.swing.JOptionPane.INFORMATION_MESSAGE);
    }

    private void openTheBoard() {
        org.protege.editor.core.ui.workspace.TabbedWorkspace workspace = getOWLWorkspace();
        for (org.protege.editor.core.ui.workspace.WorkspaceTab tab : workspace.getWorkspaceTabs()) {
            if (tab.getId() != null && tab.getId().endsWith("OntoBoardTab")) {
                workspace.setSelectedTab(tab);
                return;
            }
        }
        for (org.protege.editor.core.ui.workspace.WorkspaceTabPlugin plugin
                : workspace.getOrderedPlugins()) {
            if ("OntoBoard".equals(plugin.getLabel())) {
                workspace.setSelectedTab(workspace.addTabForPlugin(plugin));
                return;
            }
        }
    }

    private File projectRoot() {
        File edit = editFile();
        // 1.160.0, M17/M32: the name alone, on the event thread - factsOf runs git.
        if (edit == null || !Guide.inProject(edit)) {
            javax.swing.JOptionPane.showMessageDialog(dialog, "Set up a project first - step 1 - "
                    + "so there is somewhere to keep this.", "No project yet",
                    javax.swing.JOptionPane.INFORMATION_MESSAGE);
            return null;
        }
        return ReleaseAction.projectRootOf(edit);
    }

    private String projectTitle() {
        OWLOntology ontology = activeOntology();
        if (ontology == null) {
            return "";
        }
        for (org.semanticweb.owlapi.model.OWLAnnotation annotation : ontology.getAnnotations()) {
            if (annotation.getProperty().getIRI().toString().endsWith("/title")
                    && annotation.getValue() instanceof org.semanticweb.owlapi.model.OWLLiteral) {
                return ((org.semanticweb.owlapi.model.OWLLiteral) annotation.getValue())
                        .getLiteral();
            }
        }
        return "";
    }

    private OWLOntology activeOntology() {
        return getOWLModelManager() == null ? null : getOWLModelManager().getActiveOntology();
    }

    private File editFile() {
        OWLOntology ontology = activeOntology();
        if (ontology == null) {
            return null;
        }
        java.net.URI physical = getOWLModelManager().getOntologyPhysicalURI(ontology);
        return physical != null && "file".equals(physical.getScheme()) ? new File(physical)
                : null;
    }

    /** The list of steps, for tests. */
    JList<Guide.Step> path() {
        return path;
    }

    /** How each step stands; null until the project's facts arrived. For tests. */
    Map<String, Guide.State> states() {
        return states;
    }

    /** The chosen step's description, as HTML. For tests. */
    String details() {
        return details.getText();
    }

    /** Where the guide's facts come from (1.159.0, C6): the open project, or a test's. */
    interface Project {
        /** On the event thread: what the facts read, as a key; a new key reads them again. */
        Object key();

        /** On the event thread: what reads the facts, run on a worker. */
        Supplier<Guide.Facts> facts();
    }

    /** The open project: its edit file and ontology, taken on the event thread. */
    private final class OpenProject implements Project {
        @Override
        public Object key() {
            OWLOntology ontology = activeOntology();
            // The axiom count stands for the ontology's changes: the guide reads its patterns
            // and own classes, which an edit adds or takes away. The ontology itself tells an
            // unsaved one from another.
            return ProjectStateCache.keyOf(editFile(),
                    ontology == null ? 0L : ontology.getAxiomCount(),
                    System.identityHashCode(ontology));
        }

        @Override
        public Supplier<Guide.Facts> facts() {
            final File edit = editFile();
            final OWLOntology ontology = activeOntology();
            return () -> {
                try {
                    return Guide.factsOf(edit, ontology);
                } catch (RuntimeException editedMeanwhile) {
                    // Edited while read: its own facts wait for the next look, which the edit's
                    // new key asks for.
                    return Guide.factsOf(edit, null);
                }
            };
        }
    }

    private static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    /** A step in the path: its mark, number and title, coloured by how it stands. */
    private final class StepRenderer extends DefaultListCellRenderer {
        private static final long serialVersionUID = 1L;

        @Override
        public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                boolean isSelected, boolean cellHasFocus) {
            super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
            Guide.Step step = (Guide.Step) value;
            Guide.State state = states == null ? Guide.State.TO_DO : states.get(step.getId());
            String mark;
            Color colour;
            switch (state) {
                case DONE:
                    mark = "✓";
                    colour = DONE_COLOUR;
                    break;
                case NEXT:
                    mark = "▶";
                    colour = NEXT_COLOUR;
                    break;
                case EVERY_TIME:
                    mark = "↻";
                    colour = NEXT_COLOUR;
                    break;
                case OPTIONAL:
                    mark = "○";
                    colour = LATER_COLOUR;
                    break;
                default:
                    mark = "○";
                    colour = LATER_COLOUR;
                    break;
            }
            setText(mark + "  " + (index + 1) + ". " + step.getTitle()
                    + (state == Guide.State.NEXT ? "  - you are here"
                            : state == Guide.State.OPTIONAL ? "  (optional)" : ""));
            setFont(getFont().deriveFont(state == Guide.State.NEXT ? Font.BOLD : Font.PLAIN));
            if (!isSelected) {
                setForeground(colour);
            }
            setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));
            return this;
        }
    }
}

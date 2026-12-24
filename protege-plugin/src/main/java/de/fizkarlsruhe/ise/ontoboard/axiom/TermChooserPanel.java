package de.fizkarlsruhe.ise.ontoboard.axiom;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JCheckBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTextField;
import javax.swing.JTree;
import javax.swing.ListSelectionModel;
import javax.swing.Timer;
import javax.swing.UIManager;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.event.TreeExpansionEvent;
import javax.swing.event.TreeWillExpandListener;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeCellRenderer;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import javax.swing.tree.TreeSelectionModel;
import org.semanticweb.owlapi.model.IRI;

/**
 * The chooser's window (F1, 1.156.0): a search over a list, and the hierarchy beside it, for
 * Choose target's classes and Create relation's properties.
 *
 * <p>The list shows what the search finds, the best first - each row "label - identifier ·
 * source", and for a property the grey line of its domain and range under it; properties that fit
 * the relation come under "Fit source → target", the rest under "Others". The tree shows where a
 * term sits; typing opens the way to what it finds. Choosing in either chooses in both. Nothing is
 * chosen until a person chooses: a click, a key, or Enter when the search finds exactly one.
 */
public final class TermChooserPanel extends JPanel {

    private static final long serialVersionUID = 1L;

    /** Below this many entries, the list follows each key; above it, a pause in the typing. */
    static final int FILTER_AT_ONCE_BELOW = 5_000;
    /** The pause, in milliseconds. */
    static final int PAUSE_MILLIS = 150;
    /** How many of the matches the tree opens the way to. */
    static final int TREE_MATCHES = 200;

    /** A row of the list that names a group of properties; it is not a choice. */
    static final class Heading {
        private final String text;

        Heading(String text) {
            this.text = text;
        }

        @Override
        public String toString() {
            return text;
        }
    }

    private static final Object LOADING = "...";

    private TermChoices choices;
    private final JTextField search = new JTextField();
    private final DefaultListModel<Object> rows = new DefaultListModel<Object>();
    private final JList<Object> list = new JList<Object>(rows);
    private final DefaultMutableTreeNode root = new DefaultMutableTreeNode();
    private final DefaultTreeModel treeModel = new DefaultTreeModel(root);
    private final JTree tree = new JTree(treeModel);
    private final Map<IRI, DefaultMutableTreeNode> shownInTree =
            new HashMap<IRI, DefaultMutableTreeNode>();
    private final JCheckBox tick;
    private final Timer pause;
    private TermChoices.Entry chosen;
    private Consumer<TermChoices.Entry> onChosen = entry -> { };
    private Runnable onEnterWithOnlyMatch = () -> { };
    /** While the panel moves a selection itself, which is no person's choice. */
    private boolean quiet;

    public TermChooserPanel(TermChoices choices, String whatToChoose) {
        this(choices, whatToChoose, null);
    }

    /**
     * @param whatToChoose said in the search's label: "a target", "a property"
     * @param tick the words of a tick under the list and the tree, or null for none; its owner
     *     listens to it and gives the panel new choices ({@link #setChoices})
     */
    public TermChooserPanel(TermChoices choices, String whatToChoose, String tick) {
        super(new BorderLayout(0, 6));
        this.choices = choices;
        this.tick = tick == null ? null : new JCheckBox(tick);

        JPanel top = new JPanel(new BorderLayout(6, 0));
        JLabel searchLabel = new JLabel("Search for " + whatToChoose + ":");
        searchLabel.setLabelFor(search);
        searchLabel.setDisplayedMnemonic('S');
        top.add(searchLabel, BorderLayout.WEST);
        top.add(search, BorderLayout.CENTER);
        add(top, BorderLayout.NORTH);

        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setCellRenderer(new RowRenderer());
        FontMetrics metrics = list.getFontMetrics(list.getFont());
        // Fixed, so that a list of 50,000 rows is not measured row by row.
        list.setFixedCellHeight(metrics.getHeight() * (choices.areProperties() ? 2 : 1) + 6);
        list.setFixedCellWidth(120);
        list.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting() && !quiet) {
                chosenInTheList();
            }
        });

        tree.setRootVisible(false);
        tree.setShowsRootHandles(true);
        tree.setRowHeight(metrics.getHeight() + 4);
        tree.setLargeModel(true);
        tree.getSelectionModel().setSelectionMode(TreeSelectionModel.SINGLE_TREE_SELECTION);
        tree.setCellRenderer(new NodeRenderer());
        tree.addTreeWillExpandListener(new TreeWillExpandListener() {
            @Override
            public void treeWillExpand(TreeExpansionEvent event) {
                load((DefaultMutableTreeNode) event.getPath().getLastPathComponent());
            }

            @Override
            public void treeWillCollapse(TreeExpansionEvent event) {
            }
        });
        tree.addTreeSelectionListener(event -> {
            if (!quiet) {
                chosenInTheTree();
            }
        });

        JScrollPane listScroll = new JScrollPane(list);
        JScrollPane treeScroll = new JScrollPane(tree);
        listScroll.setMinimumSize(new Dimension(150, 120));
        treeScroll.setMinimumSize(new Dimension(150, 120));
        // The list leads: packed, a tree of long labels took the room and left the list its
        // fixed 120 px (Task 25's probe).
        listScroll.setPreferredSize(new Dimension(330, 220));
        treeScroll.setPreferredSize(new Dimension(230, 220));
        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, listScroll, treeScroll);
        // The list takes most of what the window gains: the tree shows labels alone (M10).
        split.setResizeWeight(0.7);
        split.setBorder(BorderFactory.createEmptyBorder());
        add(split, BorderLayout.CENTER);
        if (this.tick != null) {
            add(this.tick, BorderLayout.SOUTH);
        }

        pause = new Timer(PAUSE_MILLIS, event -> refilter());
        pause.setRepeats(false);
        search.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent event) {
                typed();
            }

            @Override
            public void removeUpdate(DocumentEvent event) {
                typed();
            }

            @Override
            public void changedUpdate(DocumentEvent event) {
                typed();
            }
        });
        search.addActionListener(event -> enter());
        search.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent event) {
                if (event.getKeyCode() == KeyEvent.VK_DOWN) {
                    intoTheList();
                    event.consume();
                }
            }
        });
        setPreferredSize(new Dimension(600, 380));
        refilter();
    }

    /** The entry a person chose, in the list or the tree; null until one has. */
    public TermChoices.Entry chosen() {
        return chosen;
    }

    /** Told each time a person chooses an entry. */
    public void onChosen(Consumer<TermChoices.Entry> listener) {
        onChosen = listener == null ? entry -> { } : listener;
    }

    /** Run when Enter in the search finds exactly one entry, which is then chosen. */
    public void onEnterWithOnlyMatch(Runnable listener) {
        onEnterWithOnlyMatch = listener == null ? () -> { } : listener;
    }

    /** The tick under the list and the tree, or null when this panel has none. */
    public JCheckBox beyondTheBoard() {
        return tick;
    }

    /** What the search field holds. */
    public String searchText() {
        return search.getText();
    }

    /** The search field, for a dialog to give the focus to first. */
    public JTextField searchField() {
        return search;
    }

    /**
     * Other choices, as the tick asks: the search stays, and so does what was chosen, if the new
     * choices hold it.
     */
    public void setChoices(TermChoices next) {
        choices = next;
        if (chosen != null) {
            chosen = next.entryFor(chosen.iri());
        }
        pause.stop();
        refilter();
    }

    private void typed() {
        if (choices.entries().size() < FILTER_AT_ONCE_BELOW) {
            refilter();
        } else {
            pause.restart();
        }
    }

    /** The list and the tree for what the search holds now. */
    private void refilter() {
        List<TermChoices.Entry> found = choices.filter(search.getText());
        if (chosen != null && !found.contains(chosen)) {
            chosen = null;
        }
        quiet = true;
        try {
            rows.clear();
            List<Object> next = new ArrayList<Object>(found.size() + 2);
            if (choices.areProperties() && choices.fitting() != null) {
                List<Object> fit = new ArrayList<Object>();
                List<Object> others = new ArrayList<Object>();
                for (TermChoices.Entry entry : found) {
                    (entry.fits() ? fit : others).add(entry);
                }
                if (!fit.isEmpty()) {
                    next.add(new Heading("Fit " + choices.fitting()));
                    next.addAll(fit);
                }
                if (!others.isEmpty()) {
                    next.add(new Heading("Others"));
                    next.addAll(others);
                }
            } else {
                next.addAll(found);
            }
            for (Object row : next) {
                rows.addElement(row);
            }
            buildTree(search.getText().trim().isEmpty() ? null : found);
            if (chosen != null) {
                list.setSelectedValue(chosen, true);
                showInTree(chosen);
            } else {
                list.clearSelection();
                tree.clearSelection();
            }
        } finally {
            quiet = false;
        }
    }

    /**
     * The whole hierarchy, its nodes loaded when opened; or, for what a search found, the way to
     * each of its first {@link #TREE_MATCHES} matches, opened.
     */
    private void buildTree(List<TermChoices.Entry> found) {
        root.removeAllChildren();
        shownInTree.clear();
        if (found == null) {
            for (TermChoices.Entry top : choices.childrenOf(null)) {
                root.add(node(top, true));
            }
            treeModel.reload();
            return;
        }
        Set<TermChoices.Entry> kept = new LinkedHashSet<TermChoices.Entry>();
        for (TermChoices.Entry match : found.subList(0, Math.min(TREE_MATCHES, found.size()))) {
            kept.add(match);
            kept.addAll(choices.ancestorsOf(match));
        }
        for (TermChoices.Entry top : choices.childrenOf(null)) {
            if (kept.contains(top)) {
                root.add(within(top, kept, new java.util.HashSet<TermChoices.Entry>()));
            }
        }
        treeModel.reload();
        for (int row = 0; row < tree.getRowCount(); row++) {
            tree.expandRow(row);
        }
    }

    /**
     * A node of the searched tree: its children only those on the way to a match, and none
     * already on the way to it - two classes each a subclass of the other went round without
     * end, a StackOverflowError at the key press (the 1.156.0 review).
     */
    private DefaultMutableTreeNode within(TermChoices.Entry entry, Set<TermChoices.Entry> kept,
            Set<TermChoices.Entry> above) {
        DefaultMutableTreeNode node = new DefaultMutableTreeNode(entry);
        remember(entry, node);
        above.add(entry);
        for (TermChoices.Entry child : choices.childrenOf(entry)) {
            if (kept.contains(child) && !above.contains(child)) {
                node.add(within(child, kept, above));
            }
        }
        above.remove(entry);
        return node;
    }

    /** A node of the whole tree; its children wait until it is opened. */
    private DefaultMutableTreeNode node(TermChoices.Entry entry, boolean lazy) {
        DefaultMutableTreeNode node = new DefaultMutableTreeNode(entry);
        remember(entry, node);
        if (lazy && !choices.childrenOf(entry).isEmpty()) {
            node.add(new DefaultMutableTreeNode(LOADING));
        }
        return node;
    }

    private void remember(TermChoices.Entry entry, DefaultMutableTreeNode node) {
        if (!shownInTree.containsKey(entry.iri())) {
            shownInTree.put(entry.iri(), node);
        }
    }

    /** Opening a node of the whole tree reads its children. */
    private void load(DefaultMutableTreeNode node) {
        if (node.getChildCount() != 1 || !LOADING.equals(
                ((DefaultMutableTreeNode) node.getChildAt(0)).getUserObject())) {
            return;
        }
        node.removeAllChildren();
        TermChoices.Entry opened = (TermChoices.Entry) node.getUserObject();
        for (TermChoices.Entry child : choices.childrenOf(opened)) {
            node.add(node(child, true));
        }
        treeModel.nodeStructureChanged(node);
    }

    private void chosenInTheList() {
        Object row = list.getSelectedValue();
        if (row instanceof Heading) {
            quiet = true;
            try {
                list.clearSelection();
            } finally {
                quiet = false;
            }
            return;
        }
        if (row instanceof TermChoices.Entry) {
            choose((TermChoices.Entry) row);
            quiet = true;
            try {
                showInTree(chosen);
            } finally {
                quiet = false;
            }
        }
    }

    private void chosenInTheTree() {
        TreePath path = tree.getSelectionPath();
        Object entry = path == null ? null
                : ((DefaultMutableTreeNode) path.getLastPathComponent()).getUserObject();
        if (!(entry instanceof TermChoices.Entry)) {
            return;
        }
        choose((TermChoices.Entry) entry);
        quiet = true;
        try {
            if (rows.contains(chosen)) {
                list.setSelectedValue(chosen, true);
            } else {
                list.clearSelection();
            }
        } finally {
            quiet = false;
        }
    }

    private void choose(TermChoices.Entry entry) {
        chosen = entry;
        onChosen.accept(entry);
    }

    /** Selects the entry's node, where the tree shows it, and scrolls to it. */
    private void showInTree(TermChoices.Entry entry) {
        DefaultMutableTreeNode node = entry == null ? null : shownInTree.get(entry.iri());
        if (node == null || node.getParent() == null) {
            tree.clearSelection();
            return;
        }
        TreePath path = new TreePath(node.getPath());
        tree.setSelectionPath(path);
        tree.scrollPathToVisible(path);
    }

    /** Enter in the search: the one entry it finds is chosen, and the dialog is told. */
    private void enter() {
        if (pause.isRunning()) {
            pause.stop();
            refilter();
        }
        TermChoices.Entry only = null;
        int entries = 0;
        for (int at = 0; at < rows.getSize(); at++) {
            if (rows.getElementAt(at) instanceof TermChoices.Entry) {
                entries++;
                only = (TermChoices.Entry) rows.getElementAt(at);
            }
        }
        if (entries != 1) {
            return;
        }
        quiet = true;
        try {
            list.setSelectedValue(only, true);
            showInTree(only);
        } finally {
            quiet = false;
        }
        choose(only);
        onEnterWithOnlyMatch.run();
    }

    /** Down in the search: into the list, on its first entry - a choice made with a key. */
    private void intoTheList() {
        for (int at = 0; at < rows.getSize(); at++) {
            if (rows.getElementAt(at) instanceof TermChoices.Entry) {
                list.requestFocusInWindow();
                list.setSelectedIndex(at);
                list.ensureIndexIsVisible(at);
                return;
            }
        }
    }

    private static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    /**
     * A row: "label - identifier · source"; for a property "label - identifier", with its source
     * and scope in grey under it; a heading.
     */
    private static final class RowRenderer extends DefaultListCellRenderer {
        private static final long serialVersionUID = 1L;

        @Override
        public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                boolean selected, boolean focused) {
            if (value instanceof Heading) {
                JLabel heading = (JLabel) super.getListCellRendererComponent(list, value, index,
                        false, false);
                heading.setFont(heading.getFont().deriveFont(Font.BOLD));
                Color grey = UIManager.getColor("Label.disabledForeground");
                heading.setForeground(grey != null ? grey.darker() : Color.DARK_GRAY);
                return heading;
            }
            if (!(value instanceof TermChoices.Entry)) {
                return super.getListCellRendererComponent(list, value, index, selected, focused);
            }
            TermChoices.Entry entry = (TermChoices.Entry) value;
            // Each line on one line: wrapped at a narrow list, the first pushed the scope out
            // of a cell two lines high (Task 25's probe). The source goes with the scope: on the
            // first line it was what a long label cut, mid-word (M10, 1.160.0).
            String text = entry.scope().isEmpty() ? entry.toString()
                    : "<html><nobr>" + escape(entry.label() + " - " + entry.identifier())
                    + "</nobr><br><nobr><font color='#6b7280'>" + escape(entry.source() + " · "
                    + entry.scope()) + "</font></nobr></html>";
            JLabel row = (JLabel) super.getListCellRendererComponent(list, text, index, selected,
                    focused);
            row.setToolTipText(entry.iri().toString());
            return row;
        }
    }

    /** A node: the term's label. */
    private static final class NodeRenderer extends DefaultTreeCellRenderer {
        private static final long serialVersionUID = 1L;

        @Override
        public Component getTreeCellRendererComponent(JTree tree, Object value, boolean selected,
                boolean expanded, boolean leaf, int row, boolean focused) {
            Object shown = value;
            Object user = value instanceof DefaultMutableTreeNode
                    ? ((DefaultMutableTreeNode) value).getUserObject() : null;
            if (user instanceof TermChoices.Entry) {
                shown = ((TermChoices.Entry) user).label();
            }
            Component node = super.getTreeCellRendererComponent(tree, shown, selected, expanded,
                    leaf, row, focused);
            if (user instanceof TermChoices.Entry) {
                setToolTipText(((TermChoices.Entry) user).identifier() + " · "
                        + ((TermChoices.Entry) user).source());
            }
            return node;
        }
    }

    @Override
    public String toString() {
        return "chooser of " + choices + (chosen == null ? "" : ", " + chosen.label());
    }
}

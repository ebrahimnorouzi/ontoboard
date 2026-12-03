package de.fizkarlsruhe.ise.ontoboard.menu;

import de.fizkarlsruhe.ise.ontoboard.Counted;
import de.fizkarlsruhe.ise.ontoboard.robot.SourceHierarchy;
import de.fizkarlsruhe.ise.ontoboard.robot.TermSearch;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.JTree;
import javax.swing.Timer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.event.TreeExpansionEvent;
import javax.swing.event.TreeWillExpandListener;
import javax.swing.table.AbstractTableModel;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import org.semanticweb.owlapi.model.IRI;

/**
 * Find terms' window (F4, 1.157.0): the source, a tab for each kind of term with its hierarchy
 * beside the search, the selected term, and what is chosen - kept apart from the action that loads
 * and imports, so it can be built and measured without Protégé.
 *
 * <p>Asked for: "Find terms in another ontology, should also have some hierarch or separation ...
 * some tabs to separate class, properties, data and object ... and see the axioms there". It was
 * one table over a search.
 *
 * <p>The tabs say how many of their kind the source has, and while searching how many of them the
 * search found; a kind the source has none of keeps its tab, disabled, so the tabs never move. The
 * tree is opened a node at a time: ChEBI lite has a node with 8,797 children. Above 5,000 terms
 * the search waits for a pause in the typing, as F1's chooser does.
 *
 * <p>Once a source is shown, the suggestions under the Ontology box fold away, so the terms get the
 * room; Suggestions opens them again.
 */
final class FindTermsWindow {

    /** The size the window opens at, or the screen's usable size when that is smaller. */
    static final Dimension OPENING = new Dimension(1280, 800);
    /** More than anyone reads, few enough that typing stays instant on a large ontology. */
    static final int SHOWN = 500;
    /** Below this many terms, the search follows each key; above it, a pause in the typing. */
    static final int FILTER_AT_ONCE_BELOW = 5_000;
    /** The pause, in milliseconds: F1's. */
    static final int PAUSE_MILLIS = 150;

    /** What the window asks of its action. */
    interface Actions {
        /** Load what was typed or picked; or stop the load under way. */
        void load(String typed);

        void browse();

        void importChosen();

        void close();
    }

    /** A node of a tab's tree: a term, or the last node, of the terms with no place in it. */
    static final class Item {
        private final IRI iri;
        private final String text;
        private final boolean loose;

        Item(IRI iri, String text, boolean loose) {
            this.iri = iri;
            this.text = text;
            this.loose = loose;
        }

        /** The term, or null for the last node. */
        IRI iri() {
            return iri;
        }

        boolean isLoose() {
            return loose;
        }

        @Override
        public String toString() {
            return text;
        }
    }

    private static final Object LOADING = "...";

    /** One tab: a kind of term, its tree and its table. */
    private final class Tab {
        final SourceHierarchy.Kind kind;
        final String name;
        final String termKind;
        final FoundModel model;
        final JTable table;
        final DefaultMutableTreeNode root = new DefaultMutableTreeNode();
        final DefaultTreeModel treeModel = new DefaultTreeModel(root);
        final JTree tree = new JTree(treeModel);
        SourceHierarchy hierarchy;

        Tab(SourceHierarchy.Kind kind, String name, String termKind) {
            this.kind = kind;
            this.name = name;
            this.termKind = termKind;
            this.model = new FoundModel(alreadyYours, chosen, () -> source,
                    () -> search.getText(), FindTermsWindow.this::chosenChanged);
            this.table = new JTable(model) {
                private static final long serialVersionUID = 1L;

                /** The whole IRI, which the table shortens. */
                @Override
                public String getToolTipText(java.awt.event.MouseEvent event) {
                    int row = rowAtPoint(event.getPoint());
                    return row < 0 ? null : model.termAt(convertRowIndexToModel(row)).getIri();
                }
            };
            table.setRowHeight(22);
            table.getColumnModel().getColumn(0).setMaxWidth(34);
            table.getColumnModel().getColumn(1).setPreferredWidth(220);
            // Wide enough to tell purl.obolibrary.org/obo/IAO_... from .../BFO_... (1.157.0).
            table.getColumnModel().getColumn(2).setPreferredWidth(230);
            table.getColumnModel().getColumn(3).setPreferredWidth(330);
            tree.setRootVisible(false);
            tree.setShowsRootHandles(true);
            tree.addTreeWillExpandListener(new TreeWillExpandListener() {
                @Override
                public void treeWillExpand(TreeExpansionEvent event) {
                    open((DefaultMutableTreeNode) event.getPath().getLastPathComponent());
                }

                @Override
                public void treeWillCollapse(TreeExpansionEvent event) {
                }
            });
        }

        JComponent component() {
            JScrollPane treeScroll = new JScrollPane(tree);
            treeScroll.setPreferredSize(new Dimension(300, 200));
            JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, treeScroll,
                    new JScrollPane(table));
            split.setDividerLocation(300);
            split.setResizeWeight(0.3);
            return split;
        }

        /** The tree of a newly shown source: its roots, then its terms with no place in it. */
        void showTree(SourceHierarchy shown) {
            hierarchy = shown;
            root.removeAllChildren();
            if (shown != null) {
                for (IRI top : shown.roots()) {
                    root.add(node(top));
                }
                if (!shown.loose().isEmpty()) {
                    DefaultMutableTreeNode last = new DefaultMutableTreeNode(new Item(null,
                            (kind == SourceHierarchy.Kind.INDIVIDUALS ? "(no class)"
                                    : "Not in a hierarchy") + " (" + grouped(shown.loose().size())
                                    + ")", true));
                    last.add(new DefaultMutableTreeNode(LOADING));
                    root.add(last);
                }
            }
            treeModel.reload();
        }

        DefaultMutableTreeNode node(IRI term) {
            DefaultMutableTreeNode node = new DefaultMutableTreeNode(new Item(term,
                    index.labelOf(term), false));
            if (hierarchy.hasChildren(term)) {
                node.add(new DefaultMutableTreeNode(LOADING));
            }
            return node;
        }

        /** What is under a node, made when it is opened. */
        void open(DefaultMutableTreeNode node) {
            if (node.getChildCount() != 1 || !LOADING.equals(
                    ((DefaultMutableTreeNode) node.getChildAt(0)).getUserObject())) {
                return;
            }
            node.removeAllChildren();
            Item item = (Item) node.getUserObject();
            for (IRI child : item.isLoose() ? hierarchy.loose()
                    : hierarchy.childrenOf(item.iri())) {
                node.add(node(child));
            }
            treeModel.nodeStructureChanged(node);
        }
    }

    private final JPanel content = new JPanel(new BorderLayout(0, 6));
    private final JPanel sourceChooser;
    private final Supplier<String> picked;
    private final ChosenTerms chosen;
    private final Set<String> alreadyYours;
    private final String targetImport;
    private final Actions actions;

    private final JLabel status;
    private final JProgressBar progress = new JProgressBar(0, 100);
    private final JLabel notes = new JLabel();
    private final JTextField search = new JTextField(30);
    private final JCheckBox obsolete = new JCheckBox("Show obsolete terms");
    private final JTabbedPane tabs = new JTabbedPane();
    private final Map<SourceHierarchy.Kind, Tab> byKind =
            new EnumMap<SourceHierarchy.Kind, Tab>(SourceHierarchy.Kind.class);
    private final List<Tab> inOrder = new ArrayList<Tab>();
    private final JPanel termPane = new JPanel(new BorderLayout());
    private final JScrollPane termScroll;
    private final DefaultListModel<Object> chosenRows = new DefaultListModel<Object>();
    private final JList<Object> chosenList = new JList<Object>(chosenRows);
    private final JButton load = new JButton("Load");
    private final JButton suggestions = new JButton("Suggestions");
    private final JButton importButton = new JButton();
    private final JButton close = new JButton("Close");
    private final Timer pause;

    private TermSearch index;
    private ChosenTerms.Source source;
    private String sourceName = "";
    private boolean showing;

    /**
     * @param intro         what the window is for, at its top
     * @param sourceChooser the Ontology box with its suggestions under it (J2): a panel with the
     *                      box at its top and the list's scroll pane in its centre
     * @param picked        what Load loads: the suggestion picked, or what was typed
     * @param alreadyYours  the IRIs of the project's own terms and its imports', which cannot be
     *                      ticked (F8)
     * @param targetImport  the import being added to, when opened from Imported terms; else null
     */
    FindTermsWindow(String intro, JPanel sourceChooser, Supplier<String> picked,
            ChosenTerms chosen, Set<String> alreadyYours, String targetImport, Actions actions) {
        this.sourceChooser = sourceChooser;
        this.picked = picked;
        this.chosen = chosen;
        this.alreadyYours = alreadyYours;
        this.targetImport = targetImport;
        this.actions = actions;
        this.status = new JLabel(targetImport == null ? "Nothing loaded yet." : "Loading...");
        this.pause = new Timer(PAUSE_MILLIS, event -> refilter());
        pause.setRepeats(false);

        inOrder.add(tab(SourceHierarchy.Kind.CLASSES, "Classes", "Class"));
        inOrder.add(tab(SourceHierarchy.Kind.OBJECT_PROPERTIES, "Object properties",
                "Object property"));
        inOrder.add(tab(SourceHierarchy.Kind.DATA_PROPERTIES, "Data properties",
                "Data property"));
        inOrder.add(tab(SourceHierarchy.Kind.ANNOTATION_PROPERTIES, "Annotation properties",
                "Annotation property"));
        inOrder.add(tab(SourceHierarchy.Kind.INDIVIDUALS, "Individuals", "Individual"));
        for (Tab tab : inOrder) {
            tabs.addTab(tab.name, tab.component());
            tabs.setEnabledAt(tabs.getTabCount() - 1, false);
        }
        tabs.addChangeListener(event -> refilter());

        JLabel introLabel = new JLabel(intro);
        introLabel.setBorder(BorderFactory.createEmptyBorder(0, 0, 8, 0));

        JButton browse = new JButton("Browse...");
        browse.addActionListener(e -> actions.browse());
        load.addActionListener(e -> actions.load(picked.get()));
        suggestions.setVisible(false);
        suggestions.addActionListener(e -> foldSuggestions(isUnfolded()));
        JPanel besideTheBox = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        besideTheBox.add(browse);
        besideTheBox.add(load);
        besideTheBox.add(suggestions);
        JPanel buttonsAtTop = new JPanel(new BorderLayout());
        buttonsAtTop.add(besideTheBox, BorderLayout.NORTH);
        JPanel labelAtTop = new JPanel(new BorderLayout());
        labelAtTop.add(new JLabel("Ontology:"), BorderLayout.NORTH);
        JPanel sourceRow = new JPanel(new BorderLayout(6, 0));
        sourceRow.add(labelAtTop, BorderLayout.WEST);
        sourceRow.add(sourceChooser, BorderLayout.CENTER);
        sourceRow.add(buttonsAtTop, BorderLayout.EAST);

        status.setBorder(BorderFactory.createEmptyBorder(6, 2, 6, 2));
        progress.setVisible(false);
        progress.setPreferredSize(new Dimension(160, 14));
        JPanel progressAtMiddle = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 6));
        progressAtMiddle.add(progress);
        JPanel statusRow = new JPanel(new BorderLayout(8, 0));
        statusRow.add(status, BorderLayout.CENTER);
        statusRow.add(progressAtMiddle, BorderLayout.EAST);
        notes.setForeground(new java.awt.Color(0xA0, 0x4A, 0x00));
        notes.setVisible(false);

        search.setEnabled(false);
        search.setToolTipText("Part of a label, a synonym, or the end of an IRI");
        search.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                typed();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                typed();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                typed();
            }
        });
        obsolete.addActionListener(e -> refilter());
        JPanel finder = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        finder.add(new JLabel("Search:"));
        finder.add(search);
        finder.add(obsolete);

        JPanel top = new JPanel();
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
        for (JComponent row : new JComponent[] {wrap(introLabel), sourceRow, statusRow,
            wrap(notes), finder}) {
            row.setAlignmentX(0f);
            top.add(row);
        }

        JLabel nothingYet = new JLabel("Select a term to see what it means and how it is "
                + "defined.");
        nothingYet.setForeground(java.awt.Color.GRAY);
        nothingYet.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));
        termPane.add(nothingYet, BorderLayout.NORTH);
        termScroll = new JScrollPane(termPane);
        termScroll.setPreferredSize(new Dimension(600, 150));
        termScroll.setMinimumSize(new Dimension(200, 120));
        JPanel left = new JPanel(new BorderLayout(0, 6));
        left.add(tabs, BorderLayout.CENTER);
        left.add(termScroll, BorderLayout.SOUTH);

        chosenList.setCellRenderer(new DefaultListCellRenderer() {
            private static final long serialVersionUID = 1L;

            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value,
                    int index, boolean selected, boolean focused) {
                Component shown = super.getListCellRendererComponent(list,
                        value instanceof ChosenTerms.Entry ? "   " + value : value, index,
                        selected, focused);
                if (value instanceof ChosenTerms.Source) {
                    shown.setFont(shown.getFont().deriveFont(Font.BOLD));
                }
                return shown;
            }
        });
        JButton remove = new JButton("Remove");
        remove.addActionListener(e -> removeSelected());
        JPanel side = new JPanel(new BorderLayout(0, 4));
        side.add(new JLabel("Chosen"), BorderLayout.NORTH);
        side.add(new JScrollPane(chosenList), BorderLayout.CENTER);
        side.add(remove, BorderLayout.SOUTH);
        side.setPreferredSize(new Dimension(280, 300));

        JPanel middle = new JPanel(new BorderLayout(8, 0));
        middle.add(left, BorderLayout.CENTER);
        middle.add(side, BorderLayout.EAST);

        importButton.setEnabled(false);
        importButton.addActionListener(e -> actions.importChosen());
        close.addActionListener(e -> actions.close());
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        buttons.add(importButton);
        buttons.add(close);

        content.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        content.add(top, BorderLayout.NORTH);
        content.add(middle, BorderLayout.CENTER);
        content.add(buttons, BorderLayout.SOUTH);
        chosenChanged();
    }

    private Tab tab(SourceHierarchy.Kind kind, String name, String termKind) {
        Tab tab = new Tab(kind, name, termKind);
        byKind.put(kind, tab);
        return tab;
    }

    private static JPanel wrap(JComponent component) {
        JPanel row = new JPanel(new BorderLayout());
        row.add(component, BorderLayout.CENTER);
        return row;
    }

    /** The window's content, for a dialog or a test's frame. */
    JPanel content() {
        return content;
    }

    /**
     * Shows a loaded source: its terms in the tabs, its hierarchies, nothing ticked. The
     * suggestions fold away.
     *
     * @param shownSource where what is ticked is chosen from
     */
    void show(TermSearch shownIndex, Map<SourceHierarchy.Kind, SourceHierarchy> trees,
            ChosenTerms.Source shownSource) {
        this.index = shownIndex;
        this.source = shownSource;
        this.sourceName = shownSource == null ? "" : shownSource.ontology() != null
                && shownSource.ontology().getOntologyID().getOntologyIRI().isPresent()
                        ? shownSource.ontology().getOntologyID().getOntologyIRI().get().toString()
                        : shownSource.address();
        for (Tab tab : inOrder) {
            tab.model.show(new ArrayList<TermSearch.Term>());
            tab.showTree(trees.get(tab.kind));
        }
        TermSearch.Found all = shownIndex.search("", null, 0, true);
        int first = -1;
        for (int i = 0; i < inOrder.size(); i++) {
            boolean has = all.total(inOrder.get(i).termKind) > 0;
            tabs.setEnabledAt(i, has);
            if (has && first < 0) {
                first = i;
            }
        }
        showing = true;
        if (first >= 0 && tabs.getSelectedIndex() != first) {
            tabs.setSelectedIndex(first);
        }
        search.setEnabled(true);
        search.setText("");
        refilter();
        foldSuggestions(true);
        chosenChanged();
    }

    /** Folds the suggestions under the Ontology box away, or opens them again. */
    void foldSuggestions(boolean folded) {
        Component list = ((BorderLayout) sourceChooser.getLayout())
                .getLayoutComponent(BorderLayout.CENTER);
        if (list != null) {
            list.setVisible(!folded);
        }
        suggestions.setVisible(showing);
        suggestions.setText(folded ? "Suggestions" : "Hide suggestions");
        content.revalidate();
        content.repaint();
    }

    private boolean isUnfolded() {
        Component list = ((BorderLayout) sourceChooser.getLayout())
                .getLayoutComponent(BorderLayout.CENTER);
        return list != null && list.isVisible();
    }

    /** Says what is happening, on the status line. */
    void status(String text) {
        status.setText(text);
    }

    /** Sentences about the load - an import that could not be read - or none when null. */
    void notes(String html) {
        notes.setText(html == null ? "" : html);
        notes.setVisible(html != null && !html.isEmpty());
    }

    /** How far a load has come, in percent; null while that cannot be told. */
    void progress(Integer percent) {
        progress.setVisible(true);
        progress.setIndeterminate(percent == null);
        if (percent != null) {
            progress.setValue(percent);
        }
    }

    /** The load is over: no progress bar. */
    void progressDone() {
        progress.setVisible(false);
        progress.setIndeterminate(false);
    }

    /** A load is under way: Load says Stop, and there is nothing to search yet. */
    void loading(boolean underWay) {
        load.setText(underWay ? "Stop" : "Load");
        search.setEnabled(!underWay && index != null);
    }

    JTabbedPane tabs() {
        return tabs;
    }

    JTree treeOf(SourceHierarchy.Kind kind) {
        return byKind.get(kind).tree;
    }

    JTable tableOf(SourceHierarchy.Kind kind) {
        return byKind.get(kind).table;
    }

    JTextField search() {
        return search;
    }

    /** The term pane as it is laid out: its scroll pane. */
    JComponent termPane() {
        return termScroll;
    }

    JList<Object> chosenList() {
        return chosenList;
    }

    JButton suggestionsButton() {
        return suggestions;
    }

    JButton closeButton() {
        return close;
    }

    JButton importButton() {
        return importButton;
    }

    private void typed() {
        if (index != null && index.size() >= FILTER_AT_ONCE_BELOW) {
            pause.restart();
        } else {
            refilter();
        }
    }

    private Tab selected() {
        int at = tabs.getSelectedIndex();
        return at < 0 ? inOrder.get(0) : inOrder.get(at);
    }

    /** The selected tab's terms for what is typed, and every tab's count. */
    private void refilter() {
        if (index == null || !showing) {
            return;
        }
        String query = search.getText();
        boolean searching = !query.trim().isEmpty();
        Tab tab = selected();
        TermSearch.Found found = index.search(query, tab.termKind, SHOWN, obsolete.isSelected());
        tab.model.show(found.terms());
        for (int i = 0; i < inOrder.size(); i++) {
            Tab each = inOrder.get(i);
            tabs.setTitleAt(i, each.name + " (" + (searching ? grouped(found.count(each.termKind))
                    + " of " : "") + grouped(found.total(each.termKind)) + ")");
        }
        int matched = found.count(tab.termKind);
        status.setText(Counted.of(index.size(), "term", "terms") + " in " + sourceName + ". "
                + (!searching ? "Type to search their labels."
                        : matched == 0 ? "Nothing of this kind is called that - try part of a "
                                + "word, or another tab."
                        : matched > found.terms().size() ? "Showing the best "
                                + grouped(found.terms().size()) + " of " + grouped(matched)
                                + " - type more to narrow it."
                        : grouped(matched) + " found."));
    }

    /** The chosen list and the Import button, after anything was chosen or taken out. */
    void chosenChanged() {
        chosenRows.clear();
        for (ChosenTerms.Source each : chosen.sources()) {
            chosenRows.addElement(each);
            for (ChosenTerms.Entry entry : each.entries()) {
                chosenRows.addElement(entry);
            }
        }
        int count = chosen.count();
        importButton.setEnabled(count > 0);
        String counted = Counted.of(count, "term", "terms");
        importButton.setText(targetImport != null
                ? (count == 0 ? "Add the chosen terms to " + targetImport
                        : "Add " + counted + " to " + targetImport)
                : count == 0 ? "Import the chosen terms..." : "Import " + counted + "...");
        for (Tab tab : inOrder) {
            tab.model.fireTableDataChanged();
        }
    }

    /** Takes out the entries selected in the chosen list; a source's heading takes out all. */
    private void removeSelected() {
        List<Object> selected = chosenList.getSelectedValuesList();
        for (Object row : selected) {
            if (row instanceof ChosenTerms.Source) {
                chosen.removeSource((ChosenTerms.Source) row);
            }
        }
        for (Object row : selected) {
            if (row instanceof ChosenTerms.Entry) {
                ChosenTerms.Source owner = ownerOf((ChosenTerms.Entry) row);
                if (owner != null) {
                    chosen.remove(owner, ((ChosenTerms.Entry) row).iri());
                }
            }
        }
        chosenChanged();
    }

    private ChosenTerms.Source ownerOf(ChosenTerms.Entry entry) {
        ChosenTerms.Source owner = null;
        for (int i = 0; i < chosenRows.size(); i++) {
            Object row = chosenRows.get(i);
            if (row instanceof ChosenTerms.Source) {
                owner = (ChosenTerms.Source) row;
            } else if (row == entry) {
                return owner;
            }
        }
        return null;
    }

    static String grouped(int count) {
        return String.format(Locale.ROOT, "%,d", count);
    }

    /**
     * The terms found, with a box to tick each one - none for a term that is already the
     * project's, which imported again would be a second copy of what it has (F8 tries it).
     */
    static final class FoundModel extends AbstractTableModel {
        private static final long serialVersionUID = 1L;
        private final String[] columns = {"", "Label", "Term", "Definition"};
        private final Set<String> alreadyYours;
        private final ChosenTerms chosen;
        private final Supplier<ChosenTerms.Source> source;
        private final Supplier<String> query;
        private final Runnable chosenChanged;
        private List<TermSearch.Term> rows = new ArrayList<TermSearch.Term>();

        /**
         * @param alreadyYours  the IRIs of the project's own terms and its imports'
         * @param chosen        what is chosen: what the boxes show and change
         * @param source        the source the terms shown are from
         * @param query         what was searched for, which the label column names
         * @param chosenChanged told after a box changed
         */
        FoundModel(Set<String> alreadyYours, ChosenTerms chosen,
                Supplier<ChosenTerms.Source> source, Supplier<String> query,
                Runnable chosenChanged) {
            this.alreadyYours = alreadyYours;
            this.chosen = chosen;
            this.source = source;
            this.query = query;
            this.chosenChanged = chosenChanged;
        }

        void show(List<TermSearch.Term> shown) {
            rows = shown;
            fireTableDataChanged();
        }

        @Override
        public int getRowCount() {
            return rows.size();
        }

        @Override
        public int getColumnCount() {
            return columns.length;
        }

        @Override
        public String getColumnName(int column) {
            return columns[column];
        }

        @Override
        public Class<?> getColumnClass(int column) {
            return column == 0 ? Boolean.class : String.class;
        }

        @Override
        public boolean isCellEditable(int row, int column) {
            return column == 0 && source.get() != null
                    && !alreadyYours.contains(rows.get(row).getIri());
        }

        TermSearch.Term termAt(int row) {
            return rows.get(row);
        }

        @Override
        public Object getValueAt(int row, int column) {
            TermSearch.Term term = rows.get(row);
            switch (column) {
                case 0:
                    return source.get() != null && source.get().holds(IRI.create(term.getIri()));
                case 1:
                    return FindTermsAction.shownLabel(term, query.get(),
                            alreadyYours.contains(term.getIri()));
                case 2:
                    return term.getShortIri();
                default:
                    return term.getDefinition();
            }
        }

        @Override
        public void setValueAt(Object value, int row, int column) {
            ChosenTerms.Source from = source.get();
            if (from == null) {
                return;
            }
            TermSearch.Term term = rows.get(row);
            if (Boolean.TRUE.equals(value)) {
                chosen.add(from, term);
            } else {
                chosen.remove(from, IRI.create(term.getIri()));
            }
            chosenChanged.run();
        }
    }
}

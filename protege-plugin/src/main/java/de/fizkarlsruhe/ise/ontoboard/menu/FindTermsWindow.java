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
    /** A branch of more terms than this is asked about before it is chosen (N3). */
    static final int ASK_ABOVE = 5_000;

    /** What the window asks of its action. */
    interface Actions {
        /** Load what was typed or picked; or stop the load under way. */
        void load(String typed);

        void browse();

        void importChosen();

        void close();

        /**
         * Whether to choose a branch of more than {@link #ASK_ABOVE} terms; asked with its top's
         * label and how many terms it holds.
         */
        default boolean largeBranch(String label, int terms) {
            return true;
        }

        /** Whether there is an assistant to ask (1.159.0, C3). */
        default boolean canAsk() {
            return false;
        }

        /** Asks the assistant which terms found for these words to reuse (1.159.0, C3). */
        default void ask(String words) {
        }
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
            // M10 (1.160.0): kept wide enough for the labels and identifiers shown.
            table.addComponentListener(new java.awt.event.ComponentAdapter() {
                @Override
                public void componentResized(java.awt.event.ComponentEvent event) {
                    fitColumns(table);
                }
            });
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
            // N4: ranges with Shift and Control; Space ticks what is selected, or a branch.
            table.setSelectionMode(javax.swing.ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
            table.getSelectionModel().addListSelectionListener(event -> {
                updateButtons();
                int lead = table.getSelectionModel().getLeadSelectionIndex();
                if (!event.getValueIsAdjusting() && lead >= 0 && lead < table.getRowCount()
                        && table.isRowSelected(lead)) {
                    showTerm(this, IRI.create(model.termAt(table.convertRowIndexToModel(lead))
                            .getIri()));
                }
            });
            tree.addTreeSelectionListener(event -> {
                updateButtons();
                IRI selected = selectedTop();
                if (selected != null) {
                    showTerm(this, selected);
                }
            });
            bind(table, "tick the selected rows", () -> tickSelected());
            bind(tree, "choose the branch", () -> chooseBranch());
            javax.swing.JPopupMenu menu = new javax.swing.JPopupMenu();
            javax.swing.JMenuItem branch = new javax.swing.JMenuItem("Choose the branch");
            branch.addActionListener(event -> chooseBranch());
            menu.add(branch);
            tree.addMouseListener(new java.awt.event.MouseAdapter() {
                @Override
                public void mousePressed(java.awt.event.MouseEvent event) {
                    offer(event);
                }

                @Override
                public void mouseReleased(java.awt.event.MouseEvent event) {
                    offer(event);
                }

                private void offer(java.awt.event.MouseEvent event) {
                    if (!event.isPopupTrigger()) {
                        return;
                    }
                    javax.swing.tree.TreePath at = tree.getPathForLocation(event.getX(),
                            event.getY());
                    if (at != null) {
                        tree.setSelectionPath(at);
                        branch.setEnabled(chooseBranch.isEnabled());
                        menu.show(tree, event.getX(), event.getY());
                    }
                }
            });
        }

        /** The selected node's term, or null for none, or for the last node. */
        IRI selectedTop() {
            javax.swing.tree.TreePath path = tree.getSelectionPath();
            if (path == null) {
                return null;
            }
            Object user = ((DefaultMutableTreeNode) path.getLastPathComponent()).getUserObject();
            return user instanceof Item && !((Item) user).isLoose() ? ((Item) user).iri() : null;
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
    /** The selected term: what it means, how the source defines it, where it uses it (N5). */
    private final TermPane termView = new TermPane();
    private final JScrollPane termScroll;
    private final DefaultListModel<Object> chosenRows = new DefaultListModel<Object>();
    private final JList<Object> chosenList = new JList<Object>(chosenRows);
    private final JButton load = new JButton("Load");
    private final JButton suggestions = new JButton("Suggestions");
    private final JButton repositoryLink = new JButton();
    private String repositoryAddress;
    private final JButton tickSelected = new JButton("Tick selected");
    private final JButton tickAllShown = new JButton("Tick all shown");
    private final JButton chooseBranch = new JButton("Choose the branch");
    private final JButton importButton = new JButton();
    private final JButton close = new JButton("Close");
    /** Asks the assistant which of the terms found to reuse (1.159.0, C3). */
    private final JButton ask = new JButton(ResultDialog.ASK);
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
        // I1 (N17): the source's repository, a link the browser opens.
        repositoryLink.setVisible(false);
        repositoryLink.setBorderPainted(false);
        repositoryLink.setContentAreaFilled(false);
        repositoryLink.setFocusPainted(false);
        repositoryLink.setForeground(new java.awt.Color(0x1A, 0x5F, 0xB4));
        repositoryLink.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        repositoryLink.addActionListener(e -> openRepository());
        JPanel progressAtMiddle = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 4));
        progressAtMiddle.add(repositoryLink);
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

        termScroll = new JScrollPane(termView);
        termScroll.setPreferredSize(new Dimension(600, 150));
        termScroll.setMinimumSize(new Dimension(200, 120));
        tickSelected.setToolTipText("Ticks the rows selected - Shift and Control select "
                + "ranges - or unticks them when all are ticked. Space does the same.");
        tickSelected.addActionListener(e -> tickSelected());
        tickAllShown.setToolTipText("Ticks every row this tab shows for the search");
        tickAllShown.addActionListener(e -> tickAllShown());
        chooseBranch.setToolTipText("Chooses the node selected in the tree with everything "
                + "under it, as one entry. Space in the tree does the same.");
        chooseBranch.addActionListener(e -> chooseBranch());
        JPanel ticking = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        ticking.add(chooseBranch);
        ticking.add(tickSelected);
        ticking.add(tickAllShown);
        JPanel underTheTabs = new JPanel(new BorderLayout(0, 6));
        underTheTabs.add(ticking, BorderLayout.NORTH);
        underTheTabs.add(termScroll, BorderLayout.CENTER);
        JPanel left = new JPanel(new BorderLayout(0, 6));
        left.add(tabs, BorderLayout.CENTER);
        left.add(underTheTabs, BorderLayout.SOUTH);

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
                // Phase 1's hand check: a branch's entry is wider than the list, which cuts it
                // short; the whole of it shows when the pointer rests on it.
                setToolTipText(getPreferredSize().width > list.getVisibleRect().width
                        ? String.valueOf(value) : null);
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

        // C3 (1.159.0): the assistant asked which terms found for the words typed to reuse -
        // from this source, the project's imports and the pattern library. Offered where there
        // is an assistant to ask, once there are words to ask about.
        ask.setVisible(actions.canAsk());
        ask.setEnabled(false);
        ask.setToolTipText("Asks the assistant which terms to reuse for what you typed: from this"
                + " source, the terms your project imports already and the pattern library. It"
                + " answers in its column; nothing is imported until you accept a card.");
        ask.addActionListener(e -> actions.ask(search.getText().trim()));
        importButton.setEnabled(false);
        importButton.addActionListener(e -> actions.importChosen());
        close.addActionListener(e -> actions.close());
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        buttons.add(ask);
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
        termView.show(null);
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
        updateAsk();
    }

    /** Ask the assistant, once a source is shown and there are words to ask about (C3). */
    private void updateAsk() {
        ask.setEnabled(index != null && source != null && !search.getText().trim().isEmpty());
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

    /**
     * The source's repository, as a link in the status row (I1, N17); hidden for null.
     *
     * @param text    what the link says: "Repository: github.com/o/r", and whether it was found
     * @param address what it opens
     */
    void repository(String text, String address) {
        repositoryAddress = address;
        repositoryLink.setVisible(text != null);
        repositoryLink.setText(text == null ? "" : "<html><u>" + text.replace("&", "&amp;")
                .replace("<", "&lt;") + "</u></html>");
        repositoryLink.setToolTipText(address);
        content.revalidate();
    }

    JButton repositoryLink() {
        return repositoryLink;
    }

    private void openRepository() {
        if (repositoryAddress == null) {
            return;
        }
        try {
            java.awt.Desktop.getDesktop().browse(java.net.URI.create(repositoryAddress));
        } catch (Exception cannot) {
            status.setText("The browser could not be opened: " + repositoryAddress);
        }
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

    JButton askButton() {
        return ask;
    }

    JButton closeButton() {
        return close;
    }

    JButton importButton() {
        return importButton;
    }

    JButton tickSelectedButton() {
        return tickSelected;
    }

    TermPane termView() {
        return termView;
    }

    /**
     * Shows {@code iri} of the tab's kind in the term pane - or, for a class individuals are
     * grouped under, that class.
     */
    private void showTerm(Tab tab, IRI iri) {
        if (source == null || source.ontology() == null || index == null) {
            return;
        }
        org.semanticweb.owlapi.model.OWLDataFactory factory = source.ontology()
                .getOWLOntologyManager().getOWLDataFactory();
        org.semanticweb.owlapi.model.OWLEntity entity;
        switch (tab.kind) {
            case OBJECT_PROPERTIES:
                entity = factory.getOWLObjectProperty(iri);
                break;
            case DATA_PROPERTIES:
                entity = factory.getOWLDataProperty(iri);
                break;
            case ANNOTATION_PROPERTIES:
                entity = factory.getOWLAnnotationProperty(iri);
                break;
            case INDIVIDUALS:
                entity = tab.hierarchy != null && tab.hierarchy.isGroup(iri)
                        ? factory.getOWLClass(iri) : factory.getOWLNamedIndividual(iri);
                break;
            case CLASSES:
            default:
                entity = factory.getOWLClass(iri);
                break;
        }
        termView.show(TermPane.contentFor(source.ontology(), entity, index.termFor(iri)));
    }

    JButton tickAllShownButton() {
        return tickAllShown;
    }

    JButton chooseBranchButton() {
        return chooseBranch;
    }

    /** Space, in {@code component}, does {@code what}. */
    private static void bind(JComponent component, String name, Runnable what) {
        component.getInputMap(JComponent.WHEN_FOCUSED).put(
                javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_SPACE, 0), name);
        component.getActionMap().put(name, new javax.swing.AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(java.awt.event.ActionEvent event) {
                what.run();
            }
        });
    }

    /** What the ticking buttons can do for the selected tab, now. */
    private void updateButtons() {
        if (inOrder.isEmpty() || tabs.getTabCount() < inOrder.size()) {
            return;
        }
        Tab tab = selected();
        boolean shown = index != null && source != null;
        tickSelected.setEnabled(shown && tab.table.getSelectedRowCount() > 0);
        tickAllShown.setEnabled(shown && tab.model.getRowCount() > 0);
        chooseBranch.setEnabled(shown && tab.hierarchy != null && tab.selectedTop() != null);
    }

    /** Ticks the selected rows - or unticks them, when every one of them is ticked (N4). */
    private void tickSelected() {
        Tab tab = selected();
        int[] rows = tab.table.getSelectedRows();
        if (rows.length == 0 || source == null) {
            return;
        }
        boolean allTicked = true;
        for (int view : rows) {
            int row = tab.table.convertRowIndexToModel(view);
            if (tab.model.isCellEditable(row, 0)
                    && !Boolean.TRUE.equals(tab.model.getValueAt(row, 0))) {
                allTicked = false;
                break;
            }
        }
        for (int view : rows) {
            int row = tab.table.convertRowIndexToModel(view);
            if (tab.model.isCellEditable(row, 0)) {
                tab.model.tick(row, !allTicked);
            }
        }
        chosenChanged();
    }

    /** Ticks every row the selected tab shows for the search (N4). */
    private void tickAllShown() {
        Tab tab = selected();
        if (source == null) {
            return;
        }
        for (int row = 0; row < tab.model.getRowCount(); row++) {
            if (tab.model.isCellEditable(row, 0)) {
                tab.model.tick(row, true);
            }
        }
        chosenChanged();
    }

    /**
     * Chooses the node selected in the tree with everything under it, as one entry (N3): less
     * the obsolete terms, unless they are shown, and the terms already the project's (F8), each
     * counted. A branch of more than {@link #ASK_ABOVE} terms is asked about first.
     */
    private void chooseBranch() {
        Tab tab = selected();
        IRI top = tab.selectedTop();
        if (top == null || source == null || tab.hierarchy == null) {
            return;
        }
        Set<IRI> kept = new java.util.LinkedHashSet<IRI>();
        int obsoleteLeftOut = 0;
        int yoursLeftOut = 0;
        for (IRI term : tab.hierarchy.branchOf(top)) {
            TermSearch.Term found = index.termFor(term);
            if (found != null && found.isObsolete() && !obsolete.isSelected()) {
                obsoleteLeftOut++;
            } else if (alreadyYours.contains(term.toString())) {
                yoursLeftOut++;
            } else {
                kept.add(term);
            }
        }
        String label = index.labelOf(top);
        if (kept.isEmpty()) {
            status.setText("Nothing under " + label + " is left to choose: "
                    + Counted.of(obsoleteLeftOut, "is", "are") + " obsolete, and "
                    + grouped(yoursLeftOut) + " already yours.");
            return;
        }
        if (kept.size() > ASK_ABOVE && !actions.largeBranch(label, kept.size())) {
            return;
        }
        if (tab.hierarchy.isGroup(top)) {
            chosen.addIndividualsOf(source, top, label, kept, obsoleteLeftOut, yoursLeftOut);
        } else {
            chosen.addBranch(source, top, label, kept, obsoleteLeftOut, yoursLeftOut);
        }
        chosenChanged();
    }

    /**
     * Opens the way to {@code term} in its kind's tree and selects it: through its first
     * parent each step up, or under the last node when it has no place in the hierarchy.
     *
     * @return the path selected, or null when the term is not in that tree
     */
    javax.swing.tree.TreePath revealInTree(SourceHierarchy.Kind kind, IRI term) {
        Tab tab = byKind.get(kind);
        if (tab.hierarchy == null) {
            return null;
        }
        tabs.setSelectedIndex(inOrder.indexOf(tab));
        List<IRI> way = new ArrayList<IRI>();
        Set<IRI> seen = new java.util.HashSet<IRI>();
        for (IRI at = term; at != null && seen.add(at);) {
            way.add(0, at);
            List<IRI> up = tab.hierarchy.parentsOf(at);
            at = up.isEmpty() ? null : up.get(0);
        }
        DefaultMutableTreeNode node = tab.root;
        if (way.size() == 1 && !tab.hierarchy.hasChildren(term)) {
            node = childWhere(tab.root, item -> item.isLoose());
            if (node == null) {
                return null;
            }
        }
        for (IRI step : way) {
            tab.open(node);
            node = childWhere(node, item -> step.equals(item.iri()));
            if (node == null) {
                return null;
            }
        }
        javax.swing.tree.TreePath path = new javax.swing.tree.TreePath(node.getPath());
        tab.tree.expandPath(path.getParentPath());
        tab.tree.setSelectionPath(path);
        tab.tree.scrollPathToVisible(path);
        return path;
    }

    private static DefaultMutableTreeNode childWhere(DefaultMutableTreeNode parent,
            java.util.function.Predicate<Item> wanted) {
        for (int i = 0; i < parent.getChildCount(); i++) {
            DefaultMutableTreeNode child = (DefaultMutableTreeNode) parent.getChildAt(i);
            if (child.getUserObject() instanceof Item
                    && wanted.test((Item) child.getUserObject())) {
                return child;
            }
        }
        return null;
    }

    private void typed() {
        updateAsk();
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

    /**
     * M10 (1.160.0): the Label column, 220 of the table's 780 preferred pixels, cut BFO 2020's
     * long property labels - "has proper continuant part ..." for both "... at all times" and
     * "... at some time", two rows that then read alike - while Term kept 230 for an identifier.
     * Each of the two is kept as wide as its widest cell shown, the label up to half the table and
     * the identifier up to a quarter; the definition, cut with dots, takes the rest.
     */
    static void fitColumns(JTable table) {
        java.awt.Container port = table.getParent();
        int room = port instanceof javax.swing.JViewport ? port.getWidth() : table.getWidth();
        if (room <= 0) {
            return;
        }
        keepWide(table, 1, 220, room / 2);
        keepWide(table, 2, 230, room / 4);
    }

    /** {@code column} at least as wide as its widest cell, up to {@code most}. */
    private static void keepWide(JTable table, int column, int preferred, int most) {
        int widest = 0;
        for (int row = 0; row < table.getRowCount(); row++) {
            widest = Math.max(widest, table.prepareRenderer(table.getCellRenderer(row, column),
                    row, column).getPreferredSize().width);
        }
        // A cell is its column less the column margin: as wide as the column, a label was cut.
        int least = Math.max(15, Math.min(widest + table.getColumnModel().getColumnMargin(),
                most));
        javax.swing.table.TableColumn shown = table.getColumnModel().getColumn(column);
        shown.setMinWidth(15);
        shown.setPreferredWidth(Math.max(preferred, least));
        shown.setMinWidth(least);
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
        fitColumns(tab.table);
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
        updateButtons();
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
            int[] selected = tab.table.getSelectedRows();
            tab.model.fireTableDataChanged();
            // A tick repaints the rows; the selection a person made stays.
            for (int row : selected) {
                if (row < tab.table.getRowCount()) {
                    tab.table.addRowSelectionInterval(row, row);
                }
            }
        }
        updateButtons();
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
                    chosen.remove(owner, (ChosenTerms.Entry) row);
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
            if (tick(row, Boolean.TRUE.equals(value))) {
                chosenChanged.run();
            }
        }

        /**
         * Ticks or unticks one row without telling anyone, for ticking many at once; a term a
         * branch holds stays chosen with its branch.
         *
         * @return whether there was a source to choose from
         */
        boolean tick(int row, boolean on) {
            ChosenTerms.Source from = source.get();
            if (from == null) {
                return false;
            }
            TermSearch.Term term = rows.get(row);
            if (on) {
                chosen.add(from, term);
            } else {
                chosen.remove(from, IRI.create(term.getIri()));
            }
            return true;
        }
    }
}

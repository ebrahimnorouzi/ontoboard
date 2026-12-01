package de.fizkarlsruhe.ise.ontoboard.menu;

import de.fizkarlsruhe.ise.ontoboard.robot.OntologySource;
import de.fizkarlsruhe.ise.ontoboard.robot.TermSearch;
import de.fizkarlsruhe.ise.ontoboard.robot.WebOntology;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingWorker;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.AbstractTableModel;
import org.protege.editor.owl.ui.action.ProtegeOWLAction;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.parameters.Imports;

/**
 * OntoBoard &gt; Find terms in another ontology... - search an ontology by its labels, tick the terms
 * you want, and import them.
 *
 * <p>Asked for: "what if the user doesn't know the terms? Load the ontology from a URL, search
 * through the labels, select the terms they want, and they should be added - user friendly and
 * easy to use." Import terms asked for IRIs, which is to say it asked people to have found the
 * terms somewhere else first.
 *
 * <p><b>This finds and chooses; Import terms imports.</b> The chosen terms are handed to
 * {@code ROBOT &gt; Import terms...} with the ontology already loaded, as the pattern library hands
 * over a pattern: it extracts the module, writes the term list, adds the import and the catalog
 * entry, and has the guards each of those steps needed.
 */
public class FindTermsAction extends ProtegeOWLAction {

    private static final long serialVersionUID = 1L;

    /** More than anyone reads, few enough that typing stays instant on a large ontology. */
    static final int SHOWN = 500;

    private JDialog dialog;
    /** The Ontology box, and the suggestions listed under it (J2). */
    private JTextField whereField;
    private JList<String> whereList;
    private JButton load;
    /** The load under way, which the Load button - then saying Stop - can end; null when none. */
    private WebOntology.Attempt loading;
    private javax.swing.Timer ticking;
    private volatile String stage = "";
    private volatile long stageSince;
    /** Set when opened from Imported terms to add to one import: its name, and what adds. */
    private String targetImport;
    private AddToImport addToImport;
    private String startWith;
    private final Map<String, String> suggested = new LinkedHashMap<String, String>();
    private JLabel status;
    private JTextField search;
    private JCheckBox obsolete;
    private FoundModel found;
    private final Map<String, TermSearch.Term> chosen =
            new LinkedHashMap<String, TermSearch.Term>();
    private final DefaultListModel<String> chosenList = new DefaultListModel<String>();
    private JButton importButton;
    private TermSearch index;
    private OWLOntology loaded;
    private String loadedFrom;
    /** Which of the loaded ontology's imports could not be fetched; hidden when none. */
    private JLabel missingImports;
    private final Set<String> alreadyYours = new java.util.HashSet<String>();

    /** What adds the chosen terms to one import, for Find terms opened from Imported terms. */
    public interface AddToImport {
        /**
         * @param labels the chosen terms, each with its label
         * @param source the ontology they were found in, already loaded
         * @param sourceText where it was loaded from, as typed
         */
        void add(Map<IRI, String> labels, OWLOntology source, String sourceText);
    }

    /**
     * Find terms opened to add to one import: its source loaded straight away, and the chosen
     * terms handed to {@code adder} instead of to Import terms.
     */
    public static void openToAddTo(org.protege.editor.owl.OWLEditorKit kit, String source,
            String importName, AddToImport adder) {
        FindTermsAction finder = new FindTermsAction();
        finder.setEditorKit(kit);
        finder.targetImport = importName;
        finder.addToImport = adder;
        finder.startWith = source;
        finder.actionPerformed(null);
    }

    @Override
    public void initialise() {
    }

    @Override
    public void dispose() {
    }

    @Override
    public void actionPerformed(ActionEvent event) {
        alreadyYours.clear();
        OWLOntology yours = getOWLModelManager().getActiveOntology();
        if (yours != null) {
            for (org.semanticweb.owlapi.model.OWLEntity entity
                    : yours.getSignature(Imports.INCLUDED)) {
                alreadyYours.add(entity.getIRI().toString());
            }
        }
        show();
    }

    private void show() {
        dialog = new JDialog(javax.swing.SwingUtilities.getWindowAncestor(getOWLWorkspace()),
                targetImport == null ? "Find terms in another ontology"
                        : "Add terms to " + targetImport, java.awt.Dialog.ModalityType.MODELESS);

        JLabel intro = new JLabel(targetImport == null
                ? "<html><b>Find the terms you need by what they are called.</b> "
                        + "Load an ontology from its web address or a file, search its labels, "
                        + "tick the terms you want and import them. Each comes with what it "
                        + "needs, as a module of your project - there are no IRIs to look up."
                        + "</html>"
                : "<html><b>Find the terms to add to " + escape(targetImport) + ".</b> Search "
                        + "its source's labels and tick the terms you want; adding them rebuilds "
                        + "the import with them at once. Terms it has already are marked.</html>");
        intro.setBorder(BorderFactory.createEmptyBorder(0, 0, 8, 0));

        suggested.clear();
        suggested.putAll(suggestions());
        JPanel chooser = sourceChooser(
                new SourceSuggestions(new LinkedHashMap<String, String>(suggested)), this::loadIt);
        whereField.setText(startWith == null ? "" : startWith);
        whereField.setToolTipText("<html>A web address - https://... - or the path of an ontology "
                + "file.<br>The list under it has this project's imports and some widely used "
                + "ontologies; typing narrows it.<br>The address of a page about an ontology works "
                + "too: its link to the ontology's file is followed.</html>");
        JButton browse = new JButton("Browse...");
        browse.addActionListener(e -> browse());
        load = new JButton("Load");
        load.addActionListener(e -> loadIt());
        JPanel besideTheBox = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        besideTheBox.add(browse);
        besideTheBox.add(load);
        JPanel buttonsAtTop = new JPanel(new BorderLayout());
        buttonsAtTop.add(besideTheBox, BorderLayout.NORTH);
        JPanel labelAtTop = new JPanel(new BorderLayout());
        labelAtTop.add(new JLabel("Ontology:"), BorderLayout.NORTH);
        JPanel source = new JPanel(new BorderLayout(6, 0));
        source.add(labelAtTop, BorderLayout.WEST);
        source.add(chooser, BorderLayout.CENTER);
        source.add(buttonsAtTop, BorderLayout.EAST);

        status = new JLabel(targetImport == null ? "Nothing loaded yet."
                : "Loading " + startWith + "...");
        missingImports = new JLabel();
        missingImports.setForeground(new java.awt.Color(0xA0, 0x4A, 0x00));
        missingImports.setVisible(false);
        status.setBorder(BorderFactory.createEmptyBorder(6, 2, 6, 2));

        search = new JTextField(30);
        search.setEnabled(false);
        search.setToolTipText("Part of a label, a synonym, or the end of an IRI");
        search.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                refilter();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                refilter();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                refilter();
            }
        });
        obsolete = new JCheckBox("Show obsolete terms");
        obsolete.addActionListener(e -> refilter());
        JPanel finder = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        finder.add(new JLabel("Search:"));
        finder.add(search);
        finder.add(obsolete);

        JPanel top = new JPanel();
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
        for (JPanel row : new JPanel[] {wrap(intro), source, wrap(status),
            wrap(missingImports), finder}) {
            row.setAlignmentX(0f);
            top.add(row);
        }

        found = new FoundModel(alreadyYours, chosen, () -> search.getText(), this::chosenChanged);
        JTable table = new JTable(found) {
            /** The whole IRI, which the table shortens. */
            @Override
            public String getToolTipText(java.awt.event.MouseEvent event) {
                int row = rowAtPoint(event.getPoint());
                return row < 0 ? null : found.termAt(convertRowIndexToModel(row)).getIri();
            }
        };
        table.setRowHeight(22);
        table.getColumnModel().getColumn(0).setMaxWidth(34);
        table.getColumnModel().getColumn(1).setPreferredWidth(220);
        table.getColumnModel().getColumn(2).setPreferredWidth(100);
        table.getColumnModel().getColumn(3).setPreferredWidth(140);
        table.getColumnModel().getColumn(4).setPreferredWidth(420);

        JList<String> picked = new JList<String>(chosenList);
        JButton remove = new JButton("Remove");
        remove.addActionListener(e -> {
            for (String label : picked.getSelectedValuesList()) {
                String iri = iriOfChosen(label);
                if (iri != null) {
                    chosen.remove(iri);
                }
            }
            chosenChanged();
        });
        JPanel side = new JPanel(new BorderLayout(0, 4));
        side.add(new JLabel("Chosen"), BorderLayout.NORTH);
        side.add(new JScrollPane(picked), BorderLayout.CENTER);
        side.add(remove, BorderLayout.SOUTH);
        side.setPreferredSize(new Dimension(240, 300));

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, new JScrollPane(table),
                side);
        split.setResizeWeight(0.8);

        importButton = new JButton(targetImport == null ? "Import the chosen terms..."
                : "Add the chosen terms to " + targetImport);
        importButton.setEnabled(false);
        importButton.addActionListener(e -> importChosen());
        JButton close = new JButton("Close");
        close.addActionListener(e -> {
            if (loading != null) {
                loading.stop();
            }
            dialog.dispose();
        });
        DialogKeys.escapePresses(dialog.getRootPane(), close);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        buttons.add(importButton);
        buttons.add(close);

        JPanel content = new JPanel(new BorderLayout(0, 6));
        content.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        content.add(top, BorderLayout.NORTH);
        content.add(split, BorderLayout.CENTER);
        content.add(buttons, BorderLayout.SOUTH);
        dialog.setContentPane(content);
        dialog.setSize(1180, 680);
        dialog.setLocationRelativeTo(getOWLWorkspace());
        dialog.setVisible(true);
        whereField.requestFocusInWindow();
        if (startWith != null && !startWith.trim().isEmpty()) {
            loadIt();
        }
    }

    /**
     * The Ontology box with the suggested ontologies listed under it, narrowed as one types (J2).
     *
     * <p>A study participant typed BFO 2020's address by hand: it was the first suggestion of an
     * editable combo box, behind its small arrow. Here the list is always in sight, six to eight
     * rows, each with its name, what it is and its address in grey. Nothing in it is chosen for the
     * person (N2): Enter and Load take the row they picked, or else what they typed. Up and Down
     * move from the box through the list, and a double-click loads a row.
     *
     * @param load given the address or path to load
     */
    JPanel sourceChooser(SourceSuggestions suggestions, java.util.function.Consumer<String> load) {
        DefaultListModel<String> shown = new DefaultListModel<String>();
        for (String address : suggestions.filter("")) {
            shown.addElement(address);
        }
        JList<String> list = new JList<String>(shown);
        list.setSelectionMode(javax.swing.ListSelectionModel.SINGLE_SELECTION);
        list.setVisibleRowCount(8);
        list.setCellRenderer(new javax.swing.DefaultListCellRenderer() {
            private static final long serialVersionUID = 1L;

            @Override
            public java.awt.Component getListCellRendererComponent(JList<?> into, Object value,
                    int index, boolean selected, boolean focused) {
                String address = String.valueOf(value);
                String what = suggestions.describe(address);
                String name = SourceSuggestions.nameOf(what);
                String rest = name.isEmpty() ? what : what.substring(what.indexOf(" - ") + 3);
                return super.getListCellRendererComponent(into, "<html>"
                        + (name.isEmpty() ? "" : "<b>" + escape(name) + "</b> - ") + escape(rest)
                        + " &nbsp;<font color=gray>" + escape(address) + "</font></html>",
                        index, selected, focused);
            }
        });
        JTextField field = new JTextField(40);
        field.getDocument().addDocumentListener(new DocumentListener() {
            private void narrow() {
                shown.clear();
                for (String address : suggestions.filter(field.getText())) {
                    shown.addElement(address);
                }
                list.clearSelection();
            }

            @Override
            public void insertUpdate(DocumentEvent e) {
                narrow();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                narrow();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                narrow();
            }
        });
        field.addActionListener(e -> load.accept(pickedOrTyped(field, list)));
        field.getInputMap().put(javax.swing.KeyStroke.getKeyStroke(KeyEvent.VK_DOWN, 0),
                "next suggestion");
        field.getActionMap().put("next suggestion", new javax.swing.AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                if (shown.isEmpty()) {
                    return;
                }
                int next = Math.min(list.getSelectedIndex() + 1, shown.size() - 1);
                list.setSelectedIndex(next);
                list.ensureIndexIsVisible(next);
            }
        });
        field.getInputMap().put(javax.swing.KeyStroke.getKeyStroke(KeyEvent.VK_UP, 0),
                "previous suggestion");
        field.getActionMap().put("previous suggestion", new javax.swing.AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                int previous = list.getSelectedIndex() - 1;
                if (previous < 0) {
                    // Back up into the box: nothing picked, so Enter loads what was typed.
                    list.clearSelection();
                } else {
                    list.setSelectedIndex(previous);
                    list.ensureIndexIsVisible(previous);
                }
            }
        });
        list.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent event) {
                int row = list.locationToIndex(event.getPoint());
                if (event.getClickCount() == 2 && row >= 0
                        && list.getCellBounds(row, row).contains(event.getPoint())) {
                    load.accept(shown.get(row));
                }
            }
        });
        list.getInputMap().put(javax.swing.KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0),
                "load suggestion");
        list.getActionMap().put("load suggestion", new javax.swing.AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                load.accept(pickedOrTyped(field, list));
            }
        });
        JPanel chooser = new JPanel(new BorderLayout(0, 2));
        chooser.add(field, BorderLayout.NORTH);
        chooser.add(new JScrollPane(list), BorderLayout.CENTER);
        whereField = field;
        whereList = list;
        return chooser;
    }

    /** What Enter and Load load: the row the person picked, or else what they typed. */
    private static String pickedOrTyped(JTextField field, JList<String> list) {
        String picked = list.getSelectedValue();
        return picked != null ? picked : field.getText().trim();
    }

    private static JPanel wrap(java.awt.Component component) {
        JPanel row = new JPanel(new BorderLayout());
        row.add(component, BorderLayout.CENTER);
        return row;
    }

    private void browse() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("An ontology to find terms in");
        if (chooser.showOpenDialog(dialog) == JFileChooser.APPROVE_OPTION) {
            whereField.setText(chooser.getSelectedFile().getAbsolutePath());
            whereList.clearSelection();
            loadIt();
        }
    }

    private String whereText() {
        return pickedOrTyped(whereField, whereList);
    }

    /**
     * Sources to offer: where this ontology's imports came from, then a few ontologies many
     * others reuse. Each with a few words on what it is.
     */
    private Map<String, String> suggestions() {
        Map<String, String> sources = new LinkedHashMap<String, String>();
        OWLOntology yours = getOWLModelManager() == null ? null
                : getOWLModelManager().getActiveOntology();
        if (yours != null) {
            // Where each import says it was read from - the address its term list records, as
            // Imported terms shows it - rather than the upstream's ontology IRI, which for BFO 2020
            // is the unversioned bfo.owl. A pattern's module is left out: the pattern library
            // brings those, and their IRIs are not addresses anything answers at.
            java.io.File editFile = null;
            try {
                java.net.URI document = getOWLModelManager().getOWLOntologyManager()
                        .getOntologyDocumentIRI(yours).toURI();
                editFile = "file".equalsIgnoreCase(document.getScheme())
                        ? new java.io.File(document) : null;
            } catch (RuntimeException notAFile) {
                editFile = null;
            }
            java.io.File root = editFile == null ? null : ReleaseAction.projectRootOf(editFile);
            List<String> patterns = new ArrayList<String>();
            for (de.fizkarlsruhe.ise.ontoboard.odk.ImportedTerms.Source source
                    : de.fizkarlsruhe.ise.ontoboard.odk.ImportedTerms.of(yours, root,
                            editFile == null ? null : editFile.getParentFile())) {
                patterns.add(source.getPattern());
                String from = source.getFrom();
                boolean fromTheWeb = from != null && (from.startsWith("http://")
                        || from.startsWith("https://"));
                if (fromTheWeb && source.getPattern() == null
                        && (source.getModule() != null || isFetchable(from))) {
                    sources.put(from, source.getModule() != null
                            ? "already imported: " + source.getName()
                            : "imported whole by your ontology");
                }
            }
            offerWhatPatternsAreCutFrom(sources, patterns);
        }
        sources.putIfAbsent("http://purl.obolibrary.org/obo/bfo/2020/bfo.owl",
                "BFO 2020 - a top-level ontology many others build on");
        sources.putIfAbsent("http://purl.obolibrary.org/obo/ro.owl",
                "RO - relations such as part of and participates in");
        sources.putIfAbsent("http://purl.obolibrary.org/obo/iao.owl",
                "IAO - documents, data and identifiers");
        sources.putIfAbsent("http://www.w3.org/ns/prov-o", "PROV-O - provenance");
        sources.putIfAbsent("http://www.w3.org/2006/time", "OWL-Time - instants and intervals");
        sources.putIfAbsent("http://www.w3.org/2004/02/skos/core",
                "SKOS - concepts and vocabularies");
        return sources;
    }

    /** Where PMDco is read from: its namespace, which its w3id address answers. */
    static final String PMDCO = "https://w3id.org/pmd/co/";

    /** Where TTO is read from, likewise. */
    static final String TTO = "https://w3id.org/pmd/tto/";

    /**
     * The ontologies the library patterns imported here are cut from, offered by name (1.135.2).
     *
     * <p>Found building an application ontology on PMDco: its patterns were imported, the list
     * offered BFO, RO, IAO, PROV-O, OWL-Time and SKOS, and the user typed
     * https://w3id.org/pmd/co/ - the ontology whose terms such a project wants next. TTO comes
     * with it: PMD's ontology of the tensile test, built on PMDco, which materials projects build
     * on too. Only for a project that imports a PMDco pattern, known from the library's own record
     * of the pattern's collection: for anybody else they would be two more lines to read past.
     *
     * @param patterns the library ids of the patterns imported; null entries are skipped
     */
    static void offerWhatPatternsAreCutFrom(Map<String, String> sources,
            java.util.Collection<String> patterns) {
        for (String id : patterns) {
            de.fizkarlsruhe.ise.ontoboard.pattern.DesignPattern pattern = id == null ? null
                    : de.fizkarlsruhe.ise.ontoboard.pattern.PatternLibrary.find(id);
            if (pattern != null && "pmdco".equalsIgnoreCase(pattern.getCollection())) {
                sources.putIfAbsent(PMDCO, "PMDco - materials science; your PMDco patterns are"
                        + " cut from it");
                sources.putIfAbsent(TTO, "TTO - the tensile test, built on PMDco");
                return;
            }
        }
    }

    /**
     * What the Label column says for a term found by {@code query}: its label, and the name the
     * search found it by when that is another - "mould - found as "mold"" (1.135.2).
     */
    static String shownLabel(TermSearch.Term term, String query, boolean yours) {
        String matched = term.nameMatching(query);
        return term.getLabel() + (matched.isEmpty() ? "" : " - found as \"" + matched + "\"")
                + (term.isObsolete() ? " (obsolete)" : "")
                + (yours ? " - already yours" : "");
    }

    /** Not one of OntoBoard's own pattern IRIs, which name no address on the web. */
    private static boolean isFetchable(String address) {
        return !address.startsWith("https://ontoboard.org/patterns/")
                && !address.startsWith("http://www.ontoboard.org/");
    }

    private static String escape(String text) {
        return text == null ? "" : text.replace("&", "&amp;").replace("<", "&lt;")
                .replace(">", "&gt;");
    }

    /** The current step of a load and how long it has taken, every second while it runs. */
    private void showStage() {
        WebOntology.Attempt running = loading;
        if (running == null) {
            return;
        }
        long seconds = (System.currentTimeMillis() - stageSince) / 1000;
        String what = stage;
        if (what.startsWith("Waiting for")) {
            status.setText(what + " " + seconds + " s - OntoBoard stops waiting after "
                    + running.getSilentSeconds() + " s; Stop ends it now.");
        } else {
            status.setText(what + (seconds >= 2 ? " " + seconds + " s" : ""));
        }
    }

    /**
     * Loads the ontology and indexes its terms, off the event thread - or, while a load is under
     * way and the button says Stop, stops it.
     *
     * <p>A server that accepts the connection and then sends nothing used to hold this at
     * "Loading..." for minutes, with no way out; {@link WebOntology} now gives up after
     * {@link WebOntology#SILENT_SECONDS}, and Stop ends it at once.
     */
    private void loadIt() {
        loadIt(whereText());
    }

    /** Loads {@code text}, the address or path picked or typed; or stops the load under way. */
    private void loadIt(final String text) {
        if (loading != null) {
            loading.stop();
            status.setText("Stopping...");
            return;
        }
        if (text.isEmpty()) {
            status.setText("Give the ontology's web address, or the path of its file.");
            return;
        }
        final WebOntology.Attempt attempt = new WebOntology.Attempt();
        loading = attempt;
        load.setText("Stop");
        search.setEnabled(false);
        missingImports.setVisible(false);
        stage = "Loading " + text + "...";
        stageSince = System.currentTimeMillis();
        status.setText(stage);
        ticking = new javax.swing.Timer(1000, e -> showStage());
        ticking.start();
        final List<String> notes = new java.util.concurrent.CopyOnWriteArrayList<String>();
        new SwingWorker<Object[], Void>() {
            @Override
            protected Object[] doInBackground() {
                OWLOntology ontology = OntologySource.loadLeavingOutMissingImports(
                        OWLManager.createOWLOntologyManager(), OntologySource.toIri(text),
                        attempt, what -> {
                            stage = what;
                            stageSince = System.currentTimeMillis();
                        }, notes);
                stage = "Indexing its terms...";
                stageSince = System.currentTimeMillis();
                return new Object[] {ontology, TermSearch.of(ontology),
                    OntologySource.describeMissingImports(
                            OntologySource.missingImportsOf(ontology))};
            }

            @Override
            protected void done() {
                ticking.stop();
                loading = null;
                load.setText("Load");
                try {
                    Object[] result = get();
                    loaded = (OWLOntology) result[0];
                    index = (TermSearch) result[1];
                    List<String> said = new ArrayList<String>(notes);
                    if (result[2] != null) {
                        said.add(result[2] + ".");
                    }
                    StringBuilder shown = new StringBuilder("<html>");
                    for (String note : said) {
                        shown.append(shown.length() > 6 ? "<br>" : "").append(escape(note));
                    }
                    missingImports.setText(shown.append("</html>").toString());
                    missingImports.setVisible(!said.isEmpty());
                    loadedFrom = text;
                } catch (Exception failed) {
                    Throwable cause = failed.getCause() != null ? failed.getCause() : failed;
                    status.setText("<html>Could not load it. " + escape(cause.getMessage())
                            + "</html>");
                    return;
                }
                chosen.clear();
                chosenChanged();
                search.setEnabled(true);
                search.setText("");
                refilter();
                search.requestFocusInWindow();
            }
        }.execute();
    }

    private void refilter() {
        if (index == null) {
            return;
        }
        String query = search.getText();
        List<TermSearch.Term> shown = index.find(query, SHOWN, obsolete.isSelected());
        found.show(shown);
        int total = index.count(query, obsolete.isSelected());
        String name = loaded.getOntologyID().getOntologyIRI().isPresent()
                ? loaded.getOntologyID().getOntologyIRI().get().toString() : loadedFrom;
        status.setText(index.size() + " terms in " + name + ". "
                + (query.trim().isEmpty() ? "Type to search their labels."
                        : total == 0 ? "Nothing is called that - try part of a word."
                        : total > shown.size() ? "Showing the best " + shown.size() + " of "
                                + total + " - type more to narrow it."
                        : total + " found."));
    }

    private void chosenChanged() {
        chosenList.clear();
        for (TermSearch.Term term : chosen.values()) {
            chosenList.addElement(chosenText(term));
        }
        importButton.setEnabled(!chosen.isEmpty());
        String counted = chosen.size() + " term" + (chosen.size() == 1 ? "" : "s");
        importButton.setText(targetImport != null
                ? (chosen.isEmpty() ? "Add the chosen terms to " + targetImport
                        : "Add " + counted + " to " + targetImport)
                : chosen.isEmpty() ? "Import the chosen terms..." : "Import " + counted + "...");
        found.fireTableDataChanged();
    }

    private static String chosenText(TermSearch.Term term) {
        return term.getLabel() + "  (" + term.getShortIri() + ")";
    }

    private String iriOfChosen(String shown) {
        for (TermSearch.Term term : chosen.values()) {
            if (shown.equals(chosenText(term))) {
                return term.getIri();
            }
        }
        return null;
    }

    /** Hands the chosen terms to Import terms, with the ontology already loaded. */
    /**
     * Adds the chosen terms. Opened from Imported terms, to that import at once; otherwise after
     * one confirmation that names the files it writes - with the choice of method and place
     * behind "Advanced...", where Import terms' own dialog has them.
     */
    private void importChosen() {
        if (chosen.isEmpty() || loaded == null) {
            return;
        }
        if (addToImport != null) {
            Map<IRI, String> labels = new LinkedHashMap<IRI, String>();
            for (TermSearch.Term term : chosen.values()) {
                labels.put(IRI.create(term.getIri()), term.getLabel());
            }
            dialog.dispose();
            addToImport.add(labels, loaded, loadedFrom);
            return;
        }
        String[] options = {"Add them", "Advanced...", "Cancel"};
        int answer = JOptionPane.showOptionDialog(dialog, whatAddingWrites(), "Add "
                + chosen.size() + (chosen.size() == 1 ? " term" : " terms"),
                JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE, null, options,
                options[0]);
        if (answer != 0 && answer != 1) {
            return;
        }
        StringBuilder terms = new StringBuilder();
        for (String iri : chosen.keySet()) {
            terms.append(iri).append('\n');
        }
        dialog.dispose();
        ImportTermsAction importer = new ImportTermsAction();
        importer.setEditorKit(getOWLEditorKit());
        try {
            importer.initialise();
        } catch (Exception cannot) {
            throw new IllegalStateException(cannot);
        }
        importer.seedWithLoaded(loadedFrom, terms.toString().trim(), loaded);
        if (answer == 0) {
            importer.withoutAsking();
        }
        importer.actionPerformed(null);
    }

    /** What "Add them" will do, file by file, for the confirmation. */
    private String whatAddingWrites() {
        OWLOntology yours = getOWLModelManager().getActiveOntology();
        java.io.File editFile = null;
        try {
            java.net.URI document = getOWLModelManager().getOWLOntologyManager()
                    .getOntologyDocumentIRI(yours).toURI();
            editFile = "file".equalsIgnoreCase(document.getScheme())
                    ? new java.io.File(document) : null;
        } catch (RuntimeException notAFile) {
            editFile = null;
        }
        // The name the import will give the module: the project's own for this source, or a
        // recognisable one - "Add 1 term from co" named PMDco by the last part of its IRI.
        String name = ImportTermsAction.moduleNameFor(
                editFile == null ? null : ReleaseAction.projectRootOf(editFile), loaded,
                loadedFrom);
        StringBuilder text = new StringBuilder("Add " + chosen.size()
                + (chosen.size() == 1 ? " term" : " terms") + " from " + name
                + " to your ontology.\n\n");
        if (editFile == null) {
            return text.append("Your ontology has not been saved yet, so there is nowhere to put "
                    + "the import. Save it first (File > Save as...), then add the terms.")
                    .toString();
        }
        java.io.File imports = new java.io.File(editFile.getParentFile(), "imports");
        java.io.File list = new java.io.File(imports, name + "_terms.txt");
        text.append("OntoBoard will:\n")
                .append("  - cut them out of ").append(loadedFrom).append(", with the terms "
                        + "they need, into\n      ")
                // Relative to the edit file: the whole path made the dialog 1,446 px wide on a
                // tester's machine, past the edge of a laptop screen at 150%.
                .append("imports").append(java.io.File.separator).append(name)
                .append("_import.owl, beside your edit file\n")
                .append("  - list them in ").append(list.getName()).append(", so the import can "
                        + "be rebuilt and changed later\n      (OntoBoard > Reuse > Imported terms...)\n")
                .append(importSteps(odkConfigurationOf(editFile)));
        // Not for a list an undone import left behind: that import is not in force (1.135.1).
        if (list.isFile() && !ImportTermsAction.leftByAnImportTakenBack(yours, list,
                new java.io.File(imports, name + "_import.owl"))) {
            text.append("\n").append(name).append(" is imported already: these join the terms "
                    + "it has, and none of those is taken out.\n");
        }
        return text.append("\nAdvanced... lets you choose how much comes with them, and where "
                + "the module goes.").toString();
    }

    /** The name of the configuration of the ODK project an edit file is in; else null. */
    private static String odkConfigurationOf(java.io.File editFile) {
        if (editFile == null
                || !de.fizkarlsruhe.ise.ontoboard.odk.OdkRelease.isOdkProject(editFile)) {
            return null;
        }
        java.io.File yaml = de.fizkarlsruhe.ise.ontoboard.odk.OdkBuildSettings.yamlIn(
                editFile.getAbsoluteFile().getParentFile());
        return yaml == null ? null : yaml.getName();
    }

    /**
     * How the module becomes an import, for the confirmation: in an ODK project the way ODK
     * does it - through the configuration, with the project's files following it - and
     * elsewhere by an import statement and a catalog entry.
     *
     * @param odkConfiguration the name of the ODK project's configuration; null where the
     *                         ontology is in no ODK project
     */
    static String importSteps(String odkConfiguration) {
        if (odkConfiguration == null) {
            return "  - import that module into your ontology, with a catalog entry beside it\n";
        }
        return "  - declare the import in " + odkConfiguration + ", which is how ODK imports;\n"
                + "      the Makefile, the catalog and your edit file follow it\n"
                + "      (as OntoBoard > Project > Update project files... writes them)\n"
                + "  - have ODK's own refresh build the module from that list:\n"
                + "      " + de.fizkarlsruhe.ise.ontoboard.odk.ImportProducts.Kind.MODULE.words()
                + " (Advanced... offers ODK's other kinds)\n";
    }

    /**
     * The terms found, with a box to tick each one - none for a term that is already the
     * project's, which imported again would be a second copy of what it has (F8 tries it).
     */
    static final class FoundModel extends AbstractTableModel {
        private static final long serialVersionUID = 1L;
        private final String[] columns = {"", "Label", "Kind", "Term", "Definition"};
        private final Set<String> alreadyYours;
        private final Map<String, TermSearch.Term> chosen;
        private final java.util.function.Supplier<String> query;
        private final Runnable chosenChanged;
        private List<TermSearch.Term> rows = new ArrayList<TermSearch.Term>();

        /**
         * @param alreadyYours  the IRIs of the project's own terms and its imports'
         * @param chosen        the terms ticked, by IRI: what the boxes show and change
         * @param query         what was searched for, which the label column names
         * @param chosenChanged told after a box changed
         */
        FoundModel(Set<String> alreadyYours, Map<String, TermSearch.Term> chosen,
                java.util.function.Supplier<String> query, Runnable chosenChanged) {
            this.alreadyYours = alreadyYours;
            this.chosen = chosen;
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
            return column == 0 && !alreadyYours.contains(rows.get(row).getIri());
        }

        TermSearch.Term termAt(int row) {
            return rows.get(row);
        }

        @Override
        public Object getValueAt(int row, int column) {
            TermSearch.Term term = rows.get(row);
            switch (column) {
                case 0:
                    return chosen.containsKey(term.getIri());
                case 1:
                    return shownLabel(term, query.get(), alreadyYours.contains(term.getIri()));
                case 2:
                    return term.getKind();
                case 3:
                    return term.getShortIri();
                default:
                    return term.getDefinition();
            }
        }

        @Override
        public void setValueAt(Object value, int row, int column) {
            TermSearch.Term term = rows.get(row);
            if (Boolean.TRUE.equals(value)) {
                chosen.put(term.getIri(), term);
            } else {
                chosen.remove(term.getIri());
            }
            chosenChanged.run();
        }
    }
}

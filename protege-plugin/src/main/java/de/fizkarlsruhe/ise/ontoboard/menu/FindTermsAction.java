package de.fizkarlsruhe.ise.ontoboard.menu;

import de.fizkarlsruhe.ise.ontoboard.robot.OntologySource;
import de.fizkarlsruhe.ise.ontoboard.robot.SourceHierarchy;
import de.fizkarlsruhe.ise.ontoboard.robot.TermSearch;
import de.fizkarlsruhe.ise.ontoboard.robot.WebOntology;
import java.awt.BorderLayout;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.swing.DefaultListModel;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.SwingWorker;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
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
    static final int SHOWN = FindTermsWindow.SHOWN;

    private JDialog dialog;
    /** The tabs, the trees, the term pane and the chosen list (F4, 1.157.0). */
    private FindTermsWindow window;
    /** The Ontology box, and the suggestions listed under it (J2). */
    private JTextField whereField;
    private JList<String> whereList;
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
    /** What is chosen, by the source it comes from (I3, 1.157.0). */
    private final ChosenTerms chosen = new ChosenTerms();
    /** The sources read while the window is open, kept by the rule N8 states. */
    private final SessionSources sessions = new SessionSources();
    /** What the repository link says for each source read, and what it opens, by address (I1). */
    private final Map<String, String[]> repositoryShown =
            new java.util.concurrent.ConcurrentHashMap<String, String[]>();
    /** Each source's repository, checked to exist, by address: kept in its terms file (N17). */
    private final Map<String, String> repositoryKept =
            new java.util.concurrent.ConcurrentHashMap<String, String>();
    private TermSearch index;
    private OWLOntology loaded;
    private String loadedFrom;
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

        String intro = targetImport == null
                ? "<html><b>Find the terms you need by what they are called.</b> "
                        + "Load an ontology from its web address or a file, search its labels, "
                        + "tick the terms you want and import them. Each comes with what it "
                        + "needs, as a module of your project - there are no IRIs to look up."
                        + "</html>"
                : "<html><b>Find the terms to add to " + escape(targetImport) + ".</b> Search "
                        + "its source's labels and tick the terms you want; adding them rebuilds "
                        + "the import with them at once. Terms it has already are marked.</html>";

        suggested.clear();
        suggested.putAll(suggestions());
        JPanel chooser = sourceChooser(
                new SourceSuggestions(new LinkedHashMap<String, String>(suggested)), this::loadIt);
        whereField.setText(startWith == null ? "" : startWith);
        whereField.setToolTipText("<html>A web address - https://... - or the path of an ontology "
                + "file.<br>The list under it has this project's imports and some widely used "
                + "ontologies; typing narrows it.<br>The address of a page about an ontology works "
                + "too: its link to the ontology's file is followed.</html>");

        window = new FindTermsWindow(intro, chooser, this::whereText, chosen, alreadyYours,
                targetImport, new FindTermsWindow.Actions() {
                    @Override
                    public void load(String typed) {
                        loadIt(typed);
                    }

                    @Override
                    public void browse() {
                        FindTermsAction.this.browse();
                    }

                    @Override
                    public void importChosen() {
                        FindTermsAction.this.importChosen();
                    }

                    @Override
                    public void close() {
                        closeWindow();
                    }

                    @Override
                    public boolean largeBranch(String label, int terms) {
                        return JOptionPane.showConfirmDialog(dialog, label + " has "
                                + de.fizkarlsruhe.ise.ontoboard.Counted.of(terms, "term", "terms")
                                + " with everything under it.\n\nAn import of a branch this "
                                + "large cuts a module of much of the source. To take the "
                                + "whole source, ODK's mirror module type does that\n(Import "
                                + "the chosen terms... > Advanced...). Choose all of them?",
                                "A large branch", JOptionPane.YES_NO_OPTION,
                                JOptionPane.QUESTION_MESSAGE) == JOptionPane.YES_OPTION;
                    }

                    /** Not while adding to one import: that adds what is ticked, at once. */
                    @Override
                    public boolean canAsk() {
                        return targetImport == null
                                && ResultDialog.asker(getOWLWorkspace()) != null;
                    }

                    @Override
                    public void ask(String words) {
                        askAboutReuse(words);
                    }
                });
        if (targetImport != null) {
            window.status("Loading " + startWith + "...");
        }
        DialogKeys.escapePresses(dialog.getRootPane(), window.closeButton());
        closesBy(dialog, this::closeWindow);
        dialog.setContentPane(window.content());
        dialog.setSize(openingSize());
        dialog.setLocationRelativeTo(getOWLWorkspace());
        // M34 (1.160.0): as tall as the usable screen and centred on the workspace, its bottom
        // - Close with it - ran under the taskbar.
        Windows.keepInside(dialog, getOWLWorkspace());
        dialog.setVisible(true);
        whereField.requestFocusInWindow();
        if (startWith != null && !startWith.trim().isEmpty()) {
            loadIt();
        }
    }

    /** The window's opening size, or the screen's usable size when that is smaller. */
    private static java.awt.Dimension openingSize() {
        java.awt.Rectangle usable = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment()
                .getMaximumWindowBounds();
        return new java.awt.Dimension(Math.min(FindTermsWindow.OPENING.width, usable.width),
                Math.min(FindTermsWindow.OPENING.height, usable.height));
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
            window.status(what + " " + seconds + " s - OntoBoard stops waiting after "
                    + running.getSilentSeconds() + " s; Stop ends it now.");
        } else {
            window.status(what + (seconds >= 2 ? " " + seconds + " s" : ""));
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
            window.status("Stopping...");
            return;
        }
        if (text.isEmpty()) {
            window.status("Give the ontology's web address, or the path of its file.");
            return;
        }
        final WebOntology.Attempt attempt = new WebOntology.Attempt();
        loading = attempt;
        window.loading(true);
        window.notes(null);
        window.progress(null);
        stage = "Loading " + text + "...";
        stageSince = System.currentTimeMillis();
        window.status(stage);
        ticking = new javax.swing.Timer(1000, e -> showStage());
        ticking.start();
        final List<String> notes = new java.util.concurrent.CopyOnWriteArrayList<String>();
        final boolean keptAlready = sessions.get(text) != null;
        new SwingWorker<SessionSources.Loaded, Integer>() {
            @Override
            protected SessionSources.Loaded doInBackground() throws Exception {
                // A source something is chosen from is kept, and not read again (N8).
                return sessions.obtain(text, address -> {
                    OWLOntology ontology = OntologySource.loadLeavingOutMissingImports(
                            OWLManager.createOWLOntologyManager(), OntologySource.toIri(address),
                            attempt, what -> {
                                stage = what;
                                stageSince = System.currentTimeMillis();
                            }, notes);
                    String missing = OntologySource.describeMissingImports(
                            OntologySource.missingImportsOf(ontology));
                    if (missing != null) {
                        notes.add(missing + ".");
                    }
                    stage = "Indexing its terms...";
                    stageSince = System.currentTimeMillis();
                    publish(0);
                    TermSearch terms = TermSearch.ofEveryKind(ontology);
                    stage = "Reading its hierarchy...";
                    stageSince = System.currentTimeMillis();
                    Map<SourceHierarchy.Kind, SourceHierarchy> trees =
                            new java.util.EnumMap<SourceHierarchy.Kind, SourceHierarchy>(
                                    SourceHierarchy.Kind.class);
                    int made = 0;
                    for (SourceHierarchy.Kind kind : SourceHierarchy.Kind.values()) {
                        publish(50 + 10 * made++);
                        SourceHierarchy tree = SourceHierarchy.of(ontology, kind,
                                terms::labelOf);
                        tree.roots();
                        trees.put(kind, tree);
                    }
                    return new SessionSources.Loaded(address, ontology, terms, trees);
                });
            }

            @Override
            protected void process(List<Integer> percents) {
                window.progress(percents.get(percents.size() - 1));
            }

            @Override
            protected void done() {
                ticking.stop();
                loading = null;
                window.loading(false);
                window.progressDone();
                SessionSources.Loaded read;
                try {
                    read = get();
                } catch (Exception failed) {
                    Throwable cause = failed.getCause() != null ? failed.getCause() : failed;
                    window.status("<html>Could not load it. " + escape(
                            cause instanceof OutOfMemoryError
                                    ? SessionSources.tooLarge(Runtime.getRuntime().maxMemory())
                                    : cause.getMessage()) + "</html>");
                    return;
                }
                remember(read.index(), read.ontology(), text);
                List<String> said = new ArrayList<String>(notes);
                if (keptAlready) {
                    said.add("Kept from before in this window, so it was not read again.");
                } else if (attempt.readFrom() != null && !attempt.readFrom().equals(text)) {
                    // I1 (N15): where it ended up, after its redirects.
                    said.add(text + " was read from " + attempt.readFrom() + ".");
                }
                StringBuilder shown = new StringBuilder("<html>");
                for (String note : said) {
                    shown.append(shown.length() > 6 ? "<br>" : "").append(escape(note));
                }
                window.notes(said.isEmpty() ? null : shown.append("</html>").toString());
                // What is chosen from other sources stays chosen (I3); a source nothing is chosen
                // from is let go, so its memory comes back (N8).
                sessions.keepWhatIsChosenAnd(read, chosen);
                window.show(read.index(), read.trees(), chosen.sourceFor(read.ontology(), text));
                window.search().requestFocusInWindow();
                showRepository(text, keptAlready ? null : attempt.readFrom(), read.ontology());
            }
        }.execute();
    }

    /** Terms at most from each place: enough to choose from, few enough to read (C3). */
    static final int REUSE_PER_PLACE = 6;

    /** Patterns at most whose terms are offered for the words (C3). */
    static final int REUSE_PATTERNS = 3;

    /**
     * Asks the assistant which terms found for {@code words} to reuse (1.159.0, C3): from what
     * the project imports already, the source shown and the pattern library - found off the event
     * thread, reading the imports and the patterns - sent as the chip "Terms to reuse", with
     * the class hierarchy (R7), and the task that asks for reuse cards. Nothing found is said,
     * and nothing is asked.
     */
    private void askAboutReuse(String words) {
        final ResultDialog.Asking asking = ResultDialog.asker(getOWLWorkspace());
        final TermSearch shown = index;
        final String from = loadedFrom;
        final OWLOntology yours = getOWLModelManager().getActiveOntology();
        if (asking == null || shown == null || words == null || words.trim().isEmpty()) {
            return;
        }
        window.status("Looking for terms to reuse for \"" + words + "\"...");
        new SwingWorker<List<de.fizkarlsruhe.ise.ontoboard.assistant.reuse.ReuseCandidates
                .Candidate>, Void>() {
            @Override
            protected List<de.fizkarlsruhe.ise.ontoboard.assistant.reuse.ReuseCandidates
                    .Candidate> doInBackground() {
                return reuseCandidates(yours, from, shown, words);
            }

            @Override
            protected void done() {
                List<de.fizkarlsruhe.ise.ontoboard.assistant.reuse.ReuseCandidates.Candidate>
                        found;
                try {
                    found = get();
                } catch (Exception failed) {
                    Throwable cause = failed.getCause() != null ? failed.getCause() : failed;
                    window.status("<html>Could not look for terms to reuse. "
                            + escape(String.valueOf(cause.getMessage())) + "</html>");
                    return;
                }
                if (found.isEmpty()) {
                    window.status("Nothing found for \"" + words + "\" in this source, in what"
                            + " your project imports or in the pattern library: nothing to ask"
                            + " about.");
                    return;
                }
                window.status(de.fizkarlsruhe.ise.ontoboard.Counted.of(found.size(), "term",
                        "terms") + " found for \"" + words + "\": asked in the assistant's"
                        + " column.");
                asking.ask(de.fizkarlsruhe.ise.ontoboard.assistant.context.ContextItem
                        .forReuse(found), asking.prompts().ask("suggest-reuse"));
            }
        }.execute();
    }

    /**
     * The candidates to reuse for {@code words}: what the project imports first - used as it is -
     * then the source shown, then the patterns with a term called so.
     */
    static List<de.fizkarlsruhe.ise.ontoboard.assistant.reuse.ReuseCandidates.Candidate>
            reuseCandidates(OWLOntology yours, String from, TermSearch shown, String words) {
        List<String> queries = java.util.Collections.singletonList(words.trim());
        List<de.fizkarlsruhe.ise.ontoboard.assistant.reuse.ReuseCandidates.Place> places =
                new ArrayList<de.fizkarlsruhe.ise.ontoboard.assistant.reuse.ReuseCandidates
                        .Place>(de.fizkarlsruhe.ise.ontoboard.assistant.reuse.ReuseCandidates
                                .importedPlaces(yours));
        places.add(new de.fizkarlsruhe.ise.ontoboard.assistant.reuse.ReuseCandidates.Place(
                de.fizkarlsruhe.ise.ontoboard.assistant.reuse.ReuseCandidates.Where.LOADED, from,
                shown));
        places.add(de.fizkarlsruhe.ise.ontoboard.assistant.reuse.ReuseCandidates.libraryPlace(
                queries, REUSE_PATTERNS));
        return de.fizkarlsruhe.ise.ontoboard.assistant.reuse.ReuseCandidates.of(queries, places,
                REUSE_PER_PLACE);
    }

    /** Hands the chosen terms to Import terms, with the ontology already loaded. */
    /**
     * Adds the chosen terms. Opened from Imported terms, to that import at once; otherwise after
     * one confirmation that names the files it writes - with the choice of method and place
     * behind "Advanced...", where Import terms' own dialog has them.
     */
    private void importChosen() {
        List<ChosenTerms.Source> sources = chosen.sources();
        if (sources.isEmpty()) {
            return;
        }
        if (addToImport != null) {
            // Opened to add to one import: the terms of the source it reads. Terms chosen from
            // another source cannot go into that import, and are said not to.
            ChosenTerms.Source from = sources.get(0);
            for (ChosenTerms.Source each : sources) {
                if (each.address().equals(startWith)) {
                    from = each;
                }
            }
            List<String> others = new ArrayList<String>();
            for (ChosenTerms.Source each : sources) {
                if (each != from) {
                    others.add(each.name());
                }
            }
            if (!others.isEmpty()) {
                JOptionPane.showMessageDialog(dialog, "Only the terms from " + from.name()
                        + " are added to " + targetImport + ", which reads " + from.address()
                        + ".\nThe terms chosen from " + String.join(", ", others) + " are not: "
                        + "import them with Find terms on its own, each as its own import.",
                        "Add terms to " + targetImport, JOptionPane.INFORMATION_MESSAGE);
            }
            // The labels of the source the terms are from, which need not be the one shown last.
            SessionSources.Loaded kept = sessions.get(from.address());
            TermSearch named = kept != null ? kept.index() : index;
            Map<IRI, String> labels = new LinkedHashMap<IRI, String>();
            for (IRI term : from.terms()) {
                labels.put(term, named == null ? TermSearch.localName(term.toString())
                        : named.labelOf(term));
            }
            letGo();
            dialog.dispose();
            addToImport.add(labels, from.ontology(), from.address());
            return;
        }
        // N9: several sources import in one run, each as its own import; Advanced... is the form,
        // which is for one source at a time.
        boolean one = sources.size() == 1;
        String[] options = one ? new String[] {"Add them", "Advanced...", "Cancel"}
                : new String[] {"Add them", "Cancel"};
        // H3 (N11): what the terms carry that ODK would strip, offered to keep, ticked.
        KeepAnnotations ticks = KeepAnnotations.offeredFor(odkConfigurationText(), sources);
        Object message = ticks == null ? whatAddingWrites(sources)
                : ticks.panel(whatAddingWrites(sources));
        int answer = JOptionPane.showOptionDialog(dialog, message, "Add "
                + de.fizkarlsruhe.ise.ontoboard.Counted.of(chosen.count(), "term", "terms")
                + (one ? "" : " from " + sources.size() + " ontologies"),
                JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE, null, options,
                options[0]);
        boolean advanced = one && answer == 1;
        if (answer != 0 && !advanced) {
            return;
        }
        List<ImportTermsAction.Seed> seeds = new ArrayList<ImportTermsAction.Seed>();
        Map<String, String> repositories = new LinkedHashMap<String, String>();
        for (ChosenTerms.Source each : sources) {
            seeds.add(new ImportTermsAction.Seed(each.address(), termsOf(each), each.ontology()));
            if (repositoryKept.containsKey(each.address())) {
                repositories.put(each.address(), repositoryKept.get(each.address()));
            }
        }
        letGo();
        dialog.dispose();
        ImportTermsAction importer = new ImportTermsAction();
        importer.setEditorKit(getOWLEditorKit());
        try {
            importer.initialise();
        } catch (Exception cannot) {
            throw new IllegalStateException(cannot);
        }
        if (ticks != null) {
            importer.keepAnnotations(ticks.ticked());
        }
        for (Map.Entry<String, String> each : repositories.entrySet()) {
            importer.repositoryOf(each.getKey(), each.getValue());
        }
        if (one) {
            ChosenTerms.Source from = sources.get(0);
            importer.seedWithLoaded(from.address(), termsOf(from), from.ontology());
            if (!advanced) {
                importer.withoutAsking();
            }
        } else {
            importer.seedWithSeveral(seeds);
        }
        importer.actionPerformed(null);
    }

    /** The ODK project's configuration, as text; null outside an ODK project. */
    private String odkConfigurationText() {
        try {
            java.net.URI document = getOWLModelManager().getOWLOntologyManager()
                    .getOntologyDocumentIRI(getOWLModelManager().getActiveOntology()).toURI();
            if (!"file".equalsIgnoreCase(document.getScheme())) {
                return null;
            }
            java.io.File editFile = new java.io.File(document);
            if (!de.fizkarlsruhe.ise.ontoboard.odk.OdkRelease.isOdkProject(editFile)) {
                return null;
            }
            java.io.File yaml = de.fizkarlsruhe.ise.ontoboard.odk.OdkBuildSettings.yamlIn(
                    editFile.getAbsoluteFile().getParentFile());
            return yaml == null ? null : new String(java.nio.file.Files.readAllBytes(
                    yaml.toPath()), java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.IOException | RuntimeException unreadable) {
            return null;
        }
    }

    /**
     * The confirmation's offer to keep the annotations the chosen terms carry (H3, N11): each that
     * ODK would strip, ticked as the user decided (decision 3), with how many of the terms carry
     * it, and for several sources which of them.
     */
    static final class KeepAnnotations {
        private final Map<String, javax.swing.JCheckBox> boxes =
                new LinkedHashMap<String, javax.swing.JCheckBox>();

        /**
         * What to offer for these sources' chosen terms; null for nothing - no ODK configuration,
         * one that strips nothing, or terms that carry nothing it would strip.
         */
        static KeepAnnotations offeredFor(String configYaml, List<ChosenTerms.Source> sources) {
            if (configYaml == null) {
                return null;
            }
            Map<IRI, Integer> carriers = new LinkedHashMap<IRI, Integer>();
            Map<IRI, List<String>> from = new LinkedHashMap<IRI, List<String>>();
            int terms = 0;
            try {
                for (ChosenTerms.Source source : sources) {
                    for (Map.Entry<IRI, Integer> offered : de.fizkarlsruhe.ise.ontoboard.odk
                            .ImportAnnotations.offered(configYaml, source.ontology(),
                                    source.terms()).entrySet()) {
                        Integer before = carriers.get(offered.getKey());
                        carriers.put(offered.getKey(), (before == null ? 0 : before)
                                + offered.getValue());
                        if (!from.containsKey(offered.getKey())) {
                            from.put(offered.getKey(), new ArrayList<String>());
                        }
                        from.get(offered.getKey()).add(source.name());
                    }
                    terms += source.count();
                }
            } catch (RuntimeException unreadable) {
                return null;
            }
            if (carriers.isEmpty()) {
                return null;
            }
            KeepAnnotations ticks = new KeepAnnotations();
            for (Map.Entry<IRI, Integer> each : carriers.entrySet()) {
                String written = de.fizkarlsruhe.ise.ontoboard.odk.ImportAnnotations.written(
                        each.getKey());
                ticks.boxes.put(written, new javax.swing.JCheckBox(written + " - on "
                        + each.getValue() + " of " + de.fizkarlsruhe.ise.ontoboard.Counted.of(
                                terms, "term", "terms") + (sources.size() > 1 ? " ("
                                + String.join(", ", from.get(each.getKey())) + ")" : ""), true));
            }
            return ticks;
        }

        /** The box for one property, as ROBOT reads it; null when it is not offered. */
        javax.swing.JCheckBox boxFor(String written) {
            return boxes.get(written);
        }

        /** The properties ticked, as ROBOT reads them. */
        List<String> ticked() {
            List<String> ticked = new ArrayList<String>();
            for (Map.Entry<String, javax.swing.JCheckBox> each : boxes.entrySet()) {
                if (each.getValue().isSelected()) {
                    ticked.add(each.getKey());
                }
            }
            return ticked;
        }

        /** The confirmation's text, with the offer under it. */
        javax.swing.JPanel panel(String whatAddingWrites) {
            javax.swing.JTextArea said = new javax.swing.JTextArea(whatAddingWrites);
            said.setEditable(false);
            said.setOpaque(false);
            said.setFont(javax.swing.UIManager.getFont("Label.font"));
            javax.swing.JPanel keep = new javax.swing.JPanel();
            keep.setLayout(new javax.swing.BoxLayout(keep, javax.swing.BoxLayout.Y_AXIS));
            keep.add(new javax.swing.JLabel("<html><body style='width: 460px'><b>Keep these "
                    + "annotations of the terms.</b> ODK strips any annotation its list does not "
                    + "name, and keeps one list for all imports (import_group."
                    + "annotation_properties): what is ticked here is kept in every import whose "
                    + "source has it.</body></html>"));
            for (javax.swing.JCheckBox box : boxes.values()) {
                keep.add(box);
            }
            javax.swing.JPanel panel = new javax.swing.JPanel(new BorderLayout(0, 10));
            panel.add(said, BorderLayout.NORTH);
            panel.add(keep, BorderLayout.CENTER);
            return panel;
        }
    }

    /**
     * The source's repository (I1, N16 N17): found by SourceRepository's rules, shown at once as
     * being checked, then checked off the event thread - and kept for its terms file when it is
     * there and is the ontology's own, not w3id's rules.
     */
    private void showRepository(final String typed, String readFrom, OWLOntology ontology) {
        String[] known = repositoryShown.get(typed);
        if (known != null) {
            window.repository(known[0], known[1]);
            return;
        }
        final de.fizkarlsruhe.ise.ontoboard.robot.SourceRepository found =
                de.fizkarlsruhe.ise.ontoboard.robot.SourceRepository.of(typed, readFrom, ontology);
        if (found == null) {
            window.repository(null, null);
            return;
        }
        final boolean rules = found.basis()
                == de.fizkarlsruhe.ise.ontoboard.robot.SourceRepository.Basis.W3ID_RULES;
        final String name = rules ? found.describe() : "Repository: " + found.describe();
        window.repository(name + " - checking...", found.address());
        new SwingWorker<de.fizkarlsruhe.ise.ontoboard.robot.SourceRepository.Check, Void>() {
            @Override
            protected de.fizkarlsruhe.ise.ontoboard.robot.SourceRepository.Check doInBackground() {
                return de.fizkarlsruhe.ise.ontoboard.robot.SourceRepository.check(
                        found.address(), 5000);
            }

            @Override
            protected void done() {
                de.fizkarlsruhe.ise.ontoboard.robot.SourceRepository.Check checked;
                try {
                    checked = get();
                } catch (Exception failed) {
                    checked = null;
                }
                String said;
                if (checked != null && checked.state()
                        == de.fizkarlsruhe.ise.ontoboard.robot.SourceRepository.Check.State.EXISTS) {
                    said = name;
                    if (!rules) {
                        repositoryKept.put(typed, found.address());
                    }
                } else if (checked != null && checked.state()
                        == de.fizkarlsruhe.ise.ontoboard.robot.SourceRepository.Check.State.MISSING) {
                    said = name + " - not found";
                } else {
                    said = name + " - not checked" + (checked == null ? "" : ": " + checked.why());
                }
                repositoryShown.put(typed, new String[] {said, found.address()});
                if (typed.equals(loadedFrom) && dialog != null && dialog.isDisplayable()) {
                    window.repository(said, found.address());
                }
            }
        }.execute();
    }

    /** A source's chosen terms, one IRI a line, as Import terms reads them. */
    private static String termsOf(ChosenTerms.Source source) {
        StringBuilder terms = new StringBuilder();
        for (IRI iri : source.terms()) {
            terms.append(iri).append('\n');
        }
        return terms.toString().trim();
    }

    /** The window's sources and what was chosen are handed on: this keeps none of them (N8). */
    /** The source shown last, held for the questions asked of it while the window is open. */
    void remember(TermSearch shown, OWLOntology ontology, String from) {
        loaded = ontology;
        index = shown;
        loadedFrom = from;
    }

    /** Whether the source shown last is still held. */
    boolean holdsASource() {
        return index != null || loaded != null || loadedFrom != null;
    }

    /**
     * A window's X does what its Close does (R7, 1.159.0). It only hid the window, which kept
     * what was read, and a load still running went on.
     */
    static void closesBy(JDialog window, final Runnable close) {
        window.setDefaultCloseOperation(javax.swing.WindowConstants.DO_NOTHING_ON_CLOSE);
        window.addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowClosing(java.awt.event.WindowEvent event) {
                close.run();
            }
        });
    }

    /** Closing, by Close, Escape or the X: a load still running stops, and all is let go. */
    private void closeWindow() {
        if (loading != null) {
            loading.stop();
        }
        letGo();
        dialog.dispose();
    }

    /**
     * Lets go of every source read and of what was chosen (N8), and of the source shown last,
     * which a closed window held until it was opened again (R7, 1.159.0).
     */
    void letGo() {
        sessions.clear();
        repositoryShown.clear();
        repositoryKept.clear();
        chosen.clear();
        loaded = null;
        index = null;
        loadedFrom = null;
    }

    /**
     * What "Add them" will do, for the confirmation: for one source, file by file, as before; for
     * several, each source's module and terms file, then what is done once (N9).
     */
    private String whatAddingWrites(List<ChosenTerms.Source> sources) {
        if (sources.size() == 1) {
            return whatAddingWrites(sources.get(0));
        }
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
        StringBuilder text = new StringBuilder("Add "
                + de.fizkarlsruhe.ise.ontoboard.Counted.of(chosen.count(), "term", "terms")
                + " from " + sources.size() + " ontologies to your ontology, each as its own "
                + "import.\n\n");
        if (editFile == null) {
            return text.append("Your ontology has not been saved yet, so there is nowhere to put "
                    + "the imports. Save it first (File > Save as...), then add the terms.")
                    .toString();
        }
        java.io.File imports = new java.io.File(editFile.getParentFile(), "imports");
        java.util.List<java.io.File> folders = ImportTermsAction.importsFoldersOf(editFile);
        java.util.Set<String> named = new java.util.HashSet<String>();
        text.append("OntoBoard will cut each out of its source, with the terms they need:\n");
        for (ChosenTerms.Source each : sources) {
            String name = ImportTermsAction.moduleNameFor(folders, each.ontology(),
                    each.address());
            // Where the list is, a plain file's from before 1.160.0 included (F2).
            java.io.File list = de.fizkarlsruhe.ise.ontoboard.odk.ImportModules.termsFileIn(
                    folders, name);
            text.append("  - ").append(de.fizkarlsruhe.ise.ontoboard.Counted.of(each.count(),
                    "term", "terms")).append(" from ").append(each.address())
                    .append("\n      into imports").append(java.io.File.separator).append(name)
                    .append("_import.owl, listed in ").append(list.getName());
            if (!named.add(name)) {
                text.append(" - a name another of these has, so it gets one of its own when it "
                        + "is written");
            } else if (list.isFile() && !ImportTermsAction.leftByAnImportTakenBack(yours, list,
                    new java.io.File(imports, name + "_import.owl"))) {
                text.append(" - imported already: these join its terms");
            }
            text.append('\n');
        }
        text.append("Then, once for all of them:\n")
                .append(importSteps(odkConfigurationOf(editFile)));
        return text.append("\nAdvanced... is for one ontology at a time: to choose how one is cut, "
                + "take the others out of the chosen list.").toString();
    }

    /** What "Add them" will do, file by file, for the confirmation. */
    private String whatAddingWrites(ChosenTerms.Source from) {
        OWLOntology loaded = from.ontology();
        String loadedFrom = from.address();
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
                ImportTermsAction.importsFoldersOf(editFile), loaded, loadedFrom);
        StringBuilder text = new StringBuilder("Add "
                + de.fizkarlsruhe.ise.ontoboard.Counted.of(from.count(), "term", "terms")
                + " from " + name + " to your ontology.\n\n");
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
}

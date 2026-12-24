package de.fizkarlsruhe.ise.ontoboard.views;

import de.fizkarlsruhe.ise.ontoboard.Counted;
import de.fizkarlsruhe.ise.ontoboard.assistant.context.SheetRowsChip;
import de.fizkarlsruhe.ise.ontoboard.assistant.host.AssistantSessions;
import de.fizkarlsruhe.ise.ontoboard.assistant.session.Questions;
import de.fizkarlsruhe.ise.ontoboard.menu.ResultContext;
import de.fizkarlsruhe.ise.ontoboard.menu.ResultDialog;
import de.fizkarlsruhe.ise.ontoboard.menu.TemplateAction;
import de.fizkarlsruhe.ise.ontoboard.prov.Provenance;
import de.fizkarlsruhe.ise.ontoboard.prov.ProvenanceSettings;
import de.fizkarlsruhe.ise.ontoboard.sheet.IriGenerator;
import de.fizkarlsruhe.ise.ontoboard.sheet.SheetAudit;
import de.fizkarlsruhe.ise.ontoboard.sheet.SheetBook;
import de.fizkarlsruhe.ise.ontoboard.sheet.SheetFix;
import de.fizkarlsruhe.ise.ontoboard.sheet.SheetGraph;
import de.fizkarlsruhe.ise.ontoboard.sheet.SheetLocation;
import de.fizkarlsruhe.ise.ontoboard.sheet.SheetProvenance;
import de.fizkarlsruhe.ise.ontoboard.sheet.SheetTableModel;
import de.fizkarlsruhe.ise.ontoboard.sheet.TemplateDiscovery;
import de.fizkarlsruhe.ise.ontoboard.sheet.TermCreation;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTextField;
import javax.swing.JToolBar;
import javax.swing.SwingUtilities;
import org.protege.editor.owl.model.event.EventType;
import org.protege.editor.owl.model.event.OWLModelManagerListener;
import org.protege.editor.owl.ui.view.AbstractOWLViewComponent;
import org.semanticweb.owlapi.model.OWLOntology;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * A folder of spreadsheets, open for editing, inside Prot&eacute;g&eacute;.
 *
 * <p>The surface over everything in {@code sheet/}. A knowledge graph built from ROBOT
 * templates is edited in a spreadsheet program today, which means the names a cell has to
 * match live in another window, nothing says which of them are wrong until a build runs, and
 * creating the thing a cell refers to means leaving the sheet entirely. This closes that loop:
 * the names come from every open sheet and from the ontology, the mistakes are marked where
 * the typing happens, a reference to something that does not exist can be made to exist
 * without going anywhere, and a new row gets an identifier out of the project's own allocated
 * block rather than out of somebody's head.
 *
 * <p>It has a workspace tab of its own from 1.117.0 - see {@link SheetsTab} - because for five
 * releases it was a third of a window and a sheet is twenty-six columns wide.
 *
 * <p>Thin on purpose. Every action here is one call into a tested class - {@code SheetBook}
 * for the edits and the search, {@code SheetAudit} for the marks, {@code SheetFix} for the
 * corrections, {@code TermCreation} for the new row, {@code IriGenerator} for the identifiers,
 * {@code SheetProvenance} for who did it - so what is left is wiring, a file chooser and some
 * buttons. That is the half a test cannot reach, and keeping it small is what makes the rest of
 * it testable at all.
 *
 * <p>Nothing is written until <i>Save</i>. These files are in git and somebody else is editing
 * them.
 */
public class SheetEditorView extends AbstractOWLViewComponent {

    private static final long serialVersionUID = 1L;

    private final JTabbedPane sheets = new JTabbedPane();

    /** Where the sheets sit: alone, or beside their graph (F2, 1.157.0, N25). */
    private final JPanel centre = new JPanel(new java.awt.BorderLayout());
    /** Shows the sheets' graph beside them, and hides it. */
    private final javax.swing.JToggleButton graphToggle = new javax.swing.JToggleButton("Graph");
    /** The graph of the sheets; made when first shown. */
    private SheetGraphPanel graphPane;
    private javax.swing.JSplitPane split;
    /** The rows, copied on the event thread for the build, which runs off it. */
    private volatile Map<String, List<List<String>>> graphRows =
            new LinkedHashMap<String, List<List<String>>>();
    private volatile OWLOntology graphOntology;
    /**
     * What the editor last did, read whole (S8, 1.159.0; S1's minor, and 1.157.0's on Linux): a
     * long message takes a second line rather than being cut - at the window's opening size "0
     * with an obvious correction." could not be read beside Declare kg:.
     */
    private final de.fizkarlsruhe.ise.ontoboard.canvas.StatusLine status =
            new de.fizkarlsruhe.ise.ontoboard.canvas.StatusLine();
    private final JPanel fixes = new JPanel();
    private final JTextField search = new JTextField(16);
    private final Map<String, SheetTableModel> models =
            new LinkedHashMap<String, SheetTableModel>();
    private final Map<String, SheetHeaderTable> headers =
            new LinkedHashMap<String, SheetHeaderTable>();

    /**
     * The source the dialog was last told to use, so the right-click mint agrees with it.
     *
     * <p>Not a saved preference: a choice remembered across sessions would quietly outlive the
     * sheet it was made for, and the right answer is per sheet - the live MatWerk tabs want a
     * timestamp and the hand-written MWO templates want the ID ranges.
     */
    private IriGenerator.Source lastChosen;

    private static final Logger LOGGER = LoggerFactory.getLogger(SheetEditorView.class);

    private SheetBook book = SheetBook.empty();

    /**
     * Where unsaved sheets are kept outside the project, and how the next open asks about them
     * (1.160.0, F3). Protégé's Exit asks only about ontologies, so an unsaved sheet was lost
     * there. Null until Protégé initialises the view: one built in a test keeps nothing unless
     * told where.
     */
    private de.fizkarlsruhe.ise.ontoboard.sheet.SheetDrafts drafts;
    private DraftOffer draftOffer = this::askToRestore;
    /** Whether the open folder's draft is this view's, so that a save may remove it. */
    private boolean keptHere;
    /** Whether the open folder's draft could not be kept: said once, not after every edit. */
    private boolean draftTrouble;
    /** While the offer is asked, the draft is left alone. */
    private boolean offering;
    /** A little after the last edit, the draft is kept. */
    private final javax.swing.Timer draftSoon = new javax.swing.Timer(1500,
            event -> keepDraftNow());

    {
        draftSoon.setRepeats(false);
    }

    /** What the next open of a folder with a draft asks: true puts the changes back. */
    interface DraftOffer {
        boolean restore(de.fizkarlsruhe.ise.ontoboard.sheet.SheetDrafts.Draft draft);
    }

    /**
     * This editor as the assistant reads and changes it (C5, 1.159.0), registered with the
     * window while the view is open. Every change the assistant makes to a sheet comes through
     * here, into this book, where it shows, is unsaved and is one undo away.
     */
    private final SheetBookEditing editing = new SheetBookEditing(new SheetBookEditing.Editor() {
        @Override
        public SheetBook book() {
            return book;
        }

        @Override
        public String shownSheet() {
            return SheetEditorView.this.shownSheet();
        }

        @Override
        public List<Integer> selectedRows() {
            List<Integer> rows = new ArrayList<Integer>();
            String shown = SheetEditorView.this.shownSheet();
            SheetTable table = selectedTableOrNull();
            SheetTableModel model = shown == null ? null : models.get(shown);
            if (table == null || model == null) {
                return rows;
            }
            for (int row : table.getSelectedRows()) {
                rows.add(model.sheetRowOf(table.convertRowIndexToModel(row)));
            }
            return rows;
        }

        @Override
        public void changed(String sheet) {
            SheetTableModel model = models.get(sheet);
            if (model != null) {
                model.fireTableDataChanged();
            }
            recheck();
        }

        @Override
        public IriGenerator identifiers(String sheet) {
            return minterFor(sheet);
        }

        /** Undo took back a card's change: the column is told (1.160.0, M36). */
        @Override
        public void takenBack(String what) {
            Object kit;
            try {
                kit = getOWLEditorKit();
            } catch (RuntimeException noWorkspace) {
                return;
            }
            AssistantSessions.takenBack(kit, what);
        }
    });
    private File folder;

    /**
     * Which folder is open and why, always visible.
     *
     * <p>The status line is overwritten by every check and every paste, so it cannot be the only
     * place that says which folder these sheets came from. Until 1.134.0 nothing else did, and a
     * project whose templates were one folder away from where the editor looked said "No
     * templates yet" with no way to tell where it had looked.
     */
    private final JLabel where = new JLabel(" ");

    /** What was worked out for the active ontology when the open folder was chosen. */
    private TemplateDiscovery discovery = TemplateDiscovery.of(null);

    /** The project the open folder belongs to, so switching to another file of it is not news. */
    private File shownKey;

    /** Whether somebody picked the open folder; an ontology switch never takes that away. */
    private boolean chosenByHand;

    /** The ontology the status line asked somebody to save, until it is saved (S8, 1.159.0). */
    private OWLOntology toBeSaved;

    /** The status line's advice to save it, and what the advice becomes once it is saved. */
    private String adviceToSave;
    private String adviceOnceSaved;

    /** Whether a click in the graph is showing its row's tab, which leaves the graph as drawn. */
    private boolean goingToARow;

    /**
     * Hears the active ontology change.
     *
     * <p>The folder used to be worked out once, when the view was built. Protege restores the
     * last tab at startup, before any ontology is open, so the sheet editor was often built
     * against nothing and stayed that way for the session.
     */
    private final OWLModelManagerListener ontologyListener = event -> {
        if (event.isType(EventType.ACTIVE_ONTOLOGY_CHANGED)) {
            if (SwingUtilities.isEventDispatchThread()) {
                activeOntologyChanged();
            } else {
                SwingUtilities.invokeLater(this::activeOntologyChanged);
            }
        } else if (event.isType(EventType.ONTOLOGY_SAVED)) {
            // S8 (1.159.0): which ontology was saved the event does not say; those Protégé still
            // holds unsaved do.
            Runnable heard = () -> ontologySaved(getOWLModelManager().getDirtyOntologies());
            if (SwingUtilities.isEventDispatchThread()) {
                heard.run();
            } else {
                SwingUtilities.invokeLater(heard);
            }
        }
    };

    /**
     * Hears an axiom change in the open ontology, so that what the cells offer, and what the
     * headings may name, are read again (F3, 1.157.0). Marking them is all it does: the
     * reading waits for the next suggestion or check.
     */
    private final org.semanticweb.owlapi.model.OWLOntologyChangeListener ontologyChanges =
            changes -> book.ontologyChanged();

    /** Where the last search landed, so the next press moves on rather than finding it again. */
    private SheetBook.Match lastFound;

    /**
     * Builds the view, and says so.
     *
     * <p>The report is the point, and the reasoning is {@code SchemaCanvasView}'s: Protege's
     * {@code View.createContent} catches whatever {@code initialise()} throws and puts "An
     * error occurred whilst creating the view" in its place, so from outside this method a view
     * that died looks exactly like one that worked. That is how 1.73.0 shipped with the canvas
     * crashing on every open and a receipt recording PASS 10/10. {@link ViewHealth} is read by
     * the self-test immediately after it opens the tab, and from 1.113.0 that check requires
     * every view the tab's own layout asks for rather than merely one of them.
     *
     * <p>The throwable is re-thrown unchanged. Protege's handling of it is right, and a view
     * that swallowed its own construction failure would be a worse lie than the one this fixes.
     */
    @Override
    protected void initialiseOWLView() {
        try {
            // Before the view is built: building it opens the project's sheets, and that open
            // is when a draft is offered.
            drafts = de.fizkarlsruhe.ise.ontoboard.sheet.SheetDrafts.inUserHome();
            buildView();
            getOWLModelManager().addListener(ontologyListener);
            getOWLModelManager().addOntologyChangeListener(ontologyChanges);
            AssistantSessions.register(getOWLEditorKit(), editing);
        } catch (RuntimeException | Error broke) {
            ViewHealth.failed(getClass().getSimpleName(), broke);
            throw broke;
        }
        ViewHealth.constructed(getClass().getSimpleName());
    }

    private void buildView() {
        setLayout(new BorderLayout());
        JPanel north = new JPanel(new BorderLayout());
        north.add(toolbar(), BorderLayout.NORTH);
        north.add(dataBar(), BorderLayout.SOUTH);
        add(north, BorderLayout.NORTH);
        centre.add(sheets, BorderLayout.CENTER);
        add(centre, BorderLayout.CENTER);
        makeGraphPane();
        // S8 (1.159.0; 1.157.0's minor): where the pane draws the sheet in front in place of them
        // all, it follows the tab shown. A box clicked shows its row's tab and leaves the drawing
        // it was clicked in.
        sheets.addChangeListener(event -> {
            if (!goingToARow && graphShowing()) {
                graphPane.sheetShown();
            }
        });

        JPanel bottom = new JPanel(new BorderLayout());
        fixes.setLayout(new javax.swing.BoxLayout(fixes, javax.swing.BoxLayout.X_AXIS));
        status.setBorder(BorderFactory.createEmptyBorder(4, 6, 4, 6));
        bottom.add(status, BorderLayout.CENTER);
        bottom.add(fixes, BorderLayout.EAST);
        bottom.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0,
                new java.awt.Color(0xC8, 0xC8, 0xC8)));
        add(bottom, BorderLayout.SOUTH);

        showDiscovered(TemplateDiscovery.of(ontologyFileOrNull()));
    }

    /**
     * Opens the templates that belong to the active ontology, without being asked.
     *
     * <p>A project has an obvious place for them and the editor knows the short list of places
     * to look - {@link TemplateDiscovery} - so beginning with an empty grid and a file chooser
     * puts a question to somebody whose answer was already determined. If one of those places
     * holds sheets they are open before anybody clicks anything; if none does, the status line
     * names every place it looked rather than making them guess.
     *
     * <p>Called only when nothing unsaved is open: at construction, and when the active ontology
     * moves to another project with nothing unsaved. Nothing is created here. An editor that puts
     * a directory into a repository just by being opened would be a surprise in somebody's next
     * {@code git status}.
     */
    private void showDiscovered(TemplateDiscovery found) {
        discovery = found;
        shownKey = found.getKey();
        chosenByHand = false;
        TemplateDiscovery.Candidate chosen = found.getChosen();
        if (chosen == null) {
            folder = found.getFolderForNewSheets();
            if (book.size() > 0) {
                open(SheetBook.empty());
            }
            showWhere();
            say(found.describe());
            return;
        }
        folder = chosen.getFolder();
        open(SheetBook.open(folder).against(ontologyOrNull(), "the open ontology"));
        say(found.describe() + "  " + status.getText());
    }

    /**
     * The active ontology changed: another file of the same project changes nothing, another
     * project opens its own templates - unless that would replace unsaved edits or a folder
     * somebody chose, in which case it says where the new one's templates are and waits.
     */
    private void activeOntologyChanged() {
        try {
            TemplateDiscovery now = TemplateDiscovery.of(ontologyFileOrNull());
            switch (TemplateDiscovery.onActiveOntologyChanged(now, shownKey, book.isUnsaved(),
                    chosenByHand)) {
                case OPEN:
                    showDiscovered(now);
                    break;
                case HOLD:
                    TemplateDiscovery.Candidate theirs = now.getChosen();
                    say("The active ontology is now "
                            + (now.getOntologyFile() == null ? "another one"
                                    : now.getOntologyFile().getName())
                            + (theirs == null ? ", which has no templates yet."
                                    : ", whose templates are in "
                                            + theirs.getFolder().getAbsolutePath() + ".")
                            + (book.isUnsaved()
                                    ? " Your unsaved edits are kept here - Save, then Project "
                                            + "templates to switch."
                                    : " The folder you chose stays open - Project templates "
                                            + "switches."));
                    break;
                default:
                    break;
            }
        } catch (RuntimeException broke) {
            // A listener that throws breaks Protege's event dispatch for every other view.
            LOGGER.warn("OntoBoard: the sheet editor could not follow the active ontology", broke);
        }
    }

    /**
     * The places this project's templates may be, to choose from.
     *
     * <p>Every place on the list is offered, including one that is not there yet: choosing it
     * empties the editor and makes it the folder <i>New sheet...</i> writes into, which is the
     * only way to start a {@code kg/templates} in a project that has {@code src/templates}.
     * Choosing creates nothing.
     */
    private void chooseProjectTemplates(Component invoker) {
        final TemplateDiscovery found = TemplateDiscovery.of(ontologyFileOrNull());
        JPopupMenu menu = new JPopupMenu();
        if (found.getCandidates().isEmpty()) {
            JMenuItem none = new JMenuItem("The active ontology is not saved in a file");
            none.setEnabled(false);
            menu.add(none);
        }
        TemplateDiscovery.Candidate first = found.getChosen();
        for (final TemplateDiscovery.Candidate each : found.getCandidates()) {
            String state = each.getSheets() > 0
                    ? each.getSheets() + (each.getSheets() == 1 ? " sheet" : " sheets")
                    : each.exists() ? "empty" : "not there yet";
            JMenuItem entry = item(TemplateDiscovery.shortName(each.getFolder(),
                    found.getProjectRoot()) + "  -  " + state
                    + (each == first ? "  (found first)" : ""),
                    new ActionListener() {
                        @Override
                        public void actionPerformed(ActionEvent event) {
                            openCandidate(found, each);
                        }
                    });
            entry.setToolTipText(each.getFolder().getAbsolutePath() + " - "
                    + each.getReason().says());
            menu.add(entry);
        }
        menu.addSeparator();
        JMenuItem reload = item("Reload this folder from disk", new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent event) {
                reload();
            }
        });
        reload.setEnabled(folder != null && folder.isDirectory());
        menu.add(reload);
        menu.add(item("Another folder...", new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent event) {
                openFolder();
            }
        }));
        menu.show(invoker, 0, invoker.getHeight());
    }

    private void openCandidate(TemplateDiscovery found, TemplateDiscovery.Candidate chosen) {
        String name = TemplateDiscovery.shortName(chosen.getFolder(), found.getProjectRoot());
        if (decideAboutUnsaved("Opening " + name + " would replace them.") == Unsaved.CANCEL) {
            return;
        }
        discovery = found;
        shownKey = found.getKey();
        chosenByHand = chosen != found.getChosen();
        folder = chosen.getFolder();
        if (chosen.getSheets() == 0) {
            open(SheetBook.empty());
            showWhere();
            say(name + (chosen.exists() ? " has no .tsv or .csv in it yet."
                    : " is not there yet.")
                    + " New sheet... starts one there; nothing is created until then.");
            return;
        }
        open(SheetBook.open(folder).against(ontologyOrNull(), "the open ontology"));
    }

    /** Reads the open folder again, for files changed outside Protege - a pull, an export. */
    private void reload() {
        if (folder == null || !folder.isDirectory()) {
            say("There is no folder open to reload.");
            return;
        }
        if (decideAboutUnsaved("Reloading reads the files again, which would replace them.")
                == Unsaved.CANCEL) {
            return;
        }
        open(SheetBook.open(folder).against(ontologyOrNull(), "the open ontology"));
    }

    /** The always-visible line saying which folder these sheets are from. */
    private void showWhere() {
        if (folder == null) {
            where.setText(" No folder open ");
            where.setToolTipText(wrap(discovery.describe()));
            return;
        }
        String state = book.size() > 0
                ? book.size() + (book.size() == 1 ? " sheet" : " sheets")
                : folder.isDirectory() ? "empty" : "not created yet";
        where.setText(" Folder: " + TemplateDiscovery.shortName(folder,
                discovery.getProjectRoot()) + " (" + state + (chosenByHand ? ", chosen by you" : "")
                + ") ");
        where.setToolTipText(wrap(folder.getAbsolutePath() + "\n\n" + discovery.describe()));
    }

    /**
     * Where the open ontology was loaded from, or null.
     *
     * <p>Through {@link TemplateDiscovery#fileOf}, which reads a Windows network share and
     * matches the scheme without regard to case; {@code new File(URI)} did neither.
     */
    private File ontologyFileOrNull() {
        OWLOntology ontology = ontologyOrNull();
        if (ontology == null) {
            return null;
        }
        try {
            org.semanticweb.owlapi.model.IRI document = getOWLModelManager()
                    .getOWLOntologyManager().getOntologyDocumentIRI(ontology);
            return document == null ? null : TemplateDiscovery.fileOf(document.toURI());
        } catch (RuntimeException notAFile) {
            return null;
        }
    }

    @Override
    protected void disposeOWLView() {
        // First, so that nothing below can stop it (1.160.0, F3): Protégé's Exit asks only about
        // ontologies, and this is the last the editor hears before its edits are gone.
        keepDraftNow();
        getOWLModelManager().removeListener(ontologyListener);
        getOWLModelManager().removeOntologyChangeListener(ontologyChanges);
        AssistantSessions.unregister(getOWLEditorKit(), editing);
        // Unsaved edits are deliberately not written here: closing a view is not consent. The
        // draft kept above is outside the project, and the next open offers it back.
    }

    /** The file row: where the sheets come from and where they go. */
    private JComponent toolbar() {
        JToolBar bar = wrapping(new JToolBar());
        final JButton project = button("Project templates ▾",
                "Every place this project's templates may be, with how many sheets each holds - "
                        + "choose one, reload the open folder, or open another", null);
        project.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent event) {
                chooseProjectTemplates(project);
            }
        });
        bar.add(project);
        bar.add(button("Open folder...", "Read every .tsv and .csv in some other folder",
                new ActionListener() {
                    @Override
                    public void actionPerformed(ActionEvent event) {
                        openFolder();
                    }
                }));
        bar.add(button("New sheet...", "Add another template to this folder",
                new ActionListener() {
                    @Override
                    public void actionPerformed(ActionEvent event) {
                        newSheet();
                    }
                }));
        bar.add(button("Import Excel...", "Read an .xlsx workbook and add each of its tabs to "
                + "this folder as a template", new ActionListener() {
                    @Override
                    public void actionPerformed(ActionEvent event) {
                        importWorkbook();
                    }
                }));
        bar.addSeparator();
        bar.add(button("Save", "Write this sheet back to its file", new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent event) {
                save(false);
            }
        }));
        bar.add(button("Save all", "Write back every sheet that has changed",
                new ActionListener() {
                    @Override
                    public void actionPerformed(ActionEvent event) {
                        save(true);
                    }
                }));
        bar.add(button("Undo", "Reverse the last change", new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent event) {
                undo();
            }
        }));
        bar.addSeparator();
        bar.add(button("Check", "Look again for mistakes in every sheet",
                new ActionListener() {
                    @Override
                    public void actionPerformed(ActionEvent event) {
                        recheck();
                        if (graphShowing()) {
                            redrawGraph();
                        }
                    }
                }));
        graphToggle.setToolTipText("Shows the graph of the sheets beside them - only what they "
                + "make, or with the ontology's classes above - drawn again after a save or a "
                + "check. A click on a box goes to its row.");
        graphToggle.addActionListener(event -> showGraph(graphToggle.isSelected()));
        bar.add(graphToggle);
        bar.addSeparator();
        bar.add(where);
        return bar;
    }

    /**
     * The data row: the operations on rows, and the search.
     *
     * <p>Two rows rather than one because there are now eleven of these and a single toolbar
     * wrapped - a wrapped toolbar hides whichever buttons happen to fall off the end, which for
     * five releases was every one past "Fill down".
     */
    private JComponent dataBar() {
        JToolBar bar = wrapping(new JToolBar());
        bar.add(button("Add row", "A new empty row at the end", new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent event) {
                withSheet(ADD_ROW);
            }
        }));
        bar.add(button("Duplicate row", "A copy of the selected row, below it",
                new ActionListener() {
                    @Override
                    public void actionPerformed(ActionEvent event) {
                        withSheet(DUPLICATE);
                    }
                }));
        bar.add(button("Delete row", "Remove the selected row", new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent event) {
                withSheet(DELETE);
            }
        }));
        bar.add(button("Fill down", "Copy the top cell of the selection down, counting up "
                + "where it ends in a number", new ActionListener() {
                    @Override
                    public void actionPerformed(ActionEvent event) {
                        withSheet(FILL_DOWN);
                    }
                }));
        bar.add(button("Add column", "A new column, with its template row left empty until "
                + "you say what it does", new ActionListener() {
                    @Override
                    public void actionPerformed(ActionEvent event) {
                        addColumn();
                    }
                }));
        bar.addSeparator();
        bar.add(button("Generate IRIs...", "Mint identifiers for the rows that have none, out "
                + "of this project's own allocated block", new ActionListener() {
                    @Override
                    public void actionPerformed(ActionEvent event) {
                        generateIdentifiers();
                    }
                }));
        bar.add(button("Record who", "Add the provenance columns and stamp every row",
                new ActionListener() {
                    @Override
                    public void actionPerformed(ActionEvent event) {
                        stamp();
                    }
                }));
        bar.addSeparator();
        bar.add(findGroup());
        return bar;
    }

    /**
     * Find, its box and Next, as one piece: when the data row wraps (see {@link #wrapping}) they
     * go on to the next line together, never the word at the end of one line and its box at the
     * start of the next, as they did when each wrapped alone. A toolbar of its own, so that Next
     * is drawn as the row's other buttons are under any look and feel, with no border and no
     * background, so that it does not show as one.
     */
    private JToolBar findGroup() {
        JToolBar find = new JToolBar();
        find.setFloatable(false);
        find.setBorder(BorderFactory.createEmptyBorder());
        find.setOpaque(false);
        find.add(new JLabel(" Find "));
        search.setToolTipText("Any text, in any sheet. Enter finds the next one and wraps "
                + "round.");
        search.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent event) {
                findNext();
            }
        });
        find.add(search);
        find.add(button("Next", "The next cell containing that text, in any sheet",
                new ActionListener() {
                    @Override
                    public void actionPerformed(ActionEvent event) {
                        findNext();
                    }
                }));
        return find;
    }

    /**
     * A toolbar row whose buttons go on to a second line when the editor is narrower than they
     * are, and which is as tall as its lines - {@code canvas/WrapLayout}, as the board's toolbar
     * has had since 1.136.0. {@code JToolBar}'s own layout keeps one line and leaves the rest past
     * the edge, unpainted.
     *
     * <p>Since 1.159.0 the Sheets tab gives the assistant's column 28% of its width. In a window
     * 1,024 pixels wide the editor then has about 730, and with DejaVu Sans, the font Linux draws
     * with, both rows are 30 to 40 pixels longer than that.
     *
     * <p>No gaps, as {@code JToolBar}'s own layout had none, so the rows are as tall and their
     * buttons as close together as before. What changed is the Find box: it keeps its own width
     * instead of filling the rest of the row, as the board's has since 1.136.0.
     */
    private static JToolBar wrapping(JToolBar bar) {
        bar.setFloatable(false);
        bar.setLayout(new de.fizkarlsruhe.ise.ontoboard.canvas.WrapLayout(
                java.awt.FlowLayout.LEFT, 0, 0));
        return bar;
    }

    private static JMenuItem item(String text, ActionListener action) {
        JMenuItem entry = new JMenuItem(text);
        entry.addActionListener(action);
        return entry;
    }

    private static JButton button(String text, String tip, ActionListener action) {
        JButton button = new JButton(text);
        button.setToolTipText(tip);
        button.setFocusable(false);
        button.addActionListener(action);
        return button;
    }

    // ---------------------------------------------------------------- opening

    private void openFolder() {
        JFileChooser chooser = new JFileChooser(folder);
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        chooser.setDialogTitle("A folder of ROBOT templates");
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        if (decideAboutUnsaved("Opening another folder would replace them.")
                == Unsaved.CANCEL) {
            return;
        }
        folder = chooser.getSelectedFile();
        // Chosen by hand: switching the active ontology names its own templates from now on
        // rather than taking this folder away.
        discovery = TemplateDiscovery.of(ontologyFileOrNull());
        shownKey = discovery.getKey();
        chosenByHand = true;
        open(SheetBook.open(folder).against(ontologyOrNull(), "the open ontology"));
    }

    /**
     * Puts the files that did not open where they can be seen.
     *
     * <p>In the status line rather than a dialog, because the folder being opened may hold a
     * stray one-line csv and nobody wants a modal for that - but in the status line and not
     * only the log, because the thing being reported is that a sheet somebody has is not in
     * front of them. The reasons go in the tooltip, one per file.
     *
     * <p>The alternative, which is what this did until 1.119.0, is that the tab count is one
     * short and nothing anywhere says why.
     */
    private void tellAboutWhatDidNotOpen() {
        List<SheetBook.Unreadable> missing = book.getUnreadable();
        if (missing.isEmpty()) {
            status.setToolTipText(null);
            return;
        }
        if (book.size() > 0) {
            say(status.getText().trim() + "  -  " + countOf(missing.size())
                    + " did not open. Hover for why.");
        }
        StringBuilder why = new StringBuilder("<html><body style='width:420px'>");
        for (SheetBook.Unreadable each : missing) {
            why.append("<b>").append(each.getFile().getName()).append("</b> - ")
                    .append(each.getReason()).append("<br>");
        }
        status.setToolTipText(why.append("</body></html>").toString());
    }

    private static String countOf(int files) {
        return Counted.of(files, "file", "files");
    }

    /**
     * One sheet's grid as its tab shows it: the data in a scroll pane, the sheet's row numbers
     * down the left, and above the data the column letters with the two editable header rows.
     * Package-visible so a test can lay out exactly what the view shows.
     */
    static JScrollPane gridFor(SheetTable table, SheetHeaderTable header) {
        table.autofitColumns();
        JScrollPane scrolled = new JScrollPane(table);
        // Row numbers down the left, as a spreadsheet has: every message about these sheets
        // names a row, and until 1.117.0 the grid showed none, so finding the row a message
        // named meant counting.
        scrolled.setRowHeaderView(table.rowNumbers());

        // The two header rows, editable, where the column header goes. The real
        // JTableHeader stays above them - it is what resizes columns - and now carries the
        // spreadsheet column letter, because the heading it used to paint is in the row
        // immediately below and is editable there.
        JPanel columnHeader = new ColumnHeader();
        columnHeader.add(table.getTableHeader(), BorderLayout.NORTH);
        columnHeader.add(header, BorderLayout.CENTER);
        table.setCompositeColumnHeader(columnHeader);
        scrolled.setColumnHeaderView(columnHeader);
        scrolled.setCorner(JScrollPane.UPPER_LEFT_CORNER,
                header.corner(table.getTableHeader().getPreferredSize().height));
        return scrolled;
    }

    /**
     * The panel above a grid: the column letters and the two editable header rows. Never wider
     * than the columns.
     *
     * <p>As a plain {@code JPanel} it was not {@code Scrollable}, so its {@code JViewport}
     * stretched it to the full width of the tab whenever a sheet was narrower than the window.
     * The header-row table inside it shares the grid's column model, and a {@code JTable} spreads
     * whatever width it is given across its columns - so every column grew to fill the tab, while
     * the grid itself, {@code AUTO_RESIZE_OFF}, stayed as wide as its columns had asked to be. The
     * grid then drew columns wider than itself and was cut off at its own edge: pizza-bfo's
     * four-column sheets in Protege 5.6.9, rows visible only part of the way into the second
     * column. A {@code Scrollable} that does not track the viewport's width is left at its
     * preferred width - the columns' - so both tables lay the columns out alike, at the widths
     * their contents asked for.
     */
    static final class ColumnHeader extends JPanel implements javax.swing.Scrollable {

        private static final long serialVersionUID = 1L;

        ColumnHeader() {
            super(new BorderLayout());
        }

        @Override
        public java.awt.Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(java.awt.Rectangle visible, int orientation,
                int direction) {
            return 16;
        }

        @Override
        public int getScrollableBlockIncrement(java.awt.Rectangle visible, int orientation,
                int direction) {
            return orientation == javax.swing.SwingConstants.HORIZONTAL ? visible.width
                    : visible.height;
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return false;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return false;
        }
    }

    /** Package-visible so a test can open a book without a file chooser. */
    void open(SheetBook opened) {
        draftSoon.stop();
        book = opened;
        keptHere = false;
        draftTrouble = false;
        lastFound = null;
        models.clear();
        sheets.removeAll();
        headers.clear();
        for (SheetBook.Sheet sheet : book.getSheets()) {
            final String name = sheet.getName();
            SheetTableModel model = new SheetTableModel(book, name);
            models.put(name, model);
            // A cell typed into changes the model and nothing else, so the draft hears it here.
            model.addTableModelListener(event -> draftSoon());
            final SheetTable table = new SheetTable(model);
            table.addMouseListener(new RightClick(table, model));
            SheetClipboard.install(table, new Runnable() {
                @Override
                public void run() {
                    recheck();
                    say("Pasted into " + name + ".");
                }
            });
            final SheetHeaderTable header = new SheetHeaderTable(book, name, table);
            headers.put(name, header);
            JScrollPane scrolled = gridFor(table, header);
            // A person's edit of the two rows, not every change of the table's model: answering
            // those by refreshing the table changed it again, without end (1.155.0).
            header.whenEdited(() -> headerEdited(name, table, header));
            sheets.addTab(name, scrolled);
        }
        showWhere();
        if (book.size() == 0) {
            say(book.getUnreadable().isEmpty()
                    ? "No .tsv or .csv files there, so there is nothing to edit."
                    : countOf(book.getUnreadable().size()) + " there, and none of them opened. "
                            + "Hover for why.");
            tellAboutWhatDidNotOpen();
            return;
        }
        tellAboutWhatDidNotOpen();
        recheck();
        offerDraft();
    }

    // ---------------------------------------------------------------- drafts (1.160.0, F3)

    /** For a test: where drafts are kept, and what the offer answers. */
    void draftsWith(de.fizkarlsruhe.ise.ontoboard.sheet.SheetDrafts store, DraftOffer offer) {
        drafts = store;
        draftOffer = offer;
    }

    /** The folder the open sheets were read from, or null for a book with no file. */
    private File draftFolder() {
        for (SheetBook.Sheet sheet : book.getSheets()) {
            if (sheet.getFile() != null) {
                return sheet.getFile().getParentFile();
            }
        }
        return null;
    }

    /** Keeps the draft a little after the last edit. */
    private void draftSoon() {
        if (drafts != null && !offering && book.isUnsaved()) {
            draftSoon.restart();
        }
    }

    /**
     * Keeps every unsaved sheet outside the project now, or removes this view's draft when
     * nothing is unsaved. A store that cannot be written is said once; editing goes on.
     */
    void keepDraftNow() {
        draftSoon.stop();
        File where = draftFolder();
        if (drafts == null || where == null || offering || (!book.isUnsaved() && !keptHere)) {
            return;
        }
        try {
            drafts.keep(where, book);
            keptHere = book.isUnsaved();
            draftTrouble = false;
        } catch (IOException | RuntimeException cannot) {
            if (!draftTrouble) {
                draftTrouble = true;
                LOGGER.warn("OntoBoard: the sheets' draft could not be kept", cannot);
                say("Unsaved changes cannot be kept outside the sheets (" + cannot.getMessage()
                        + "): if Protégé closes now they are lost, so save them to keep them.");
            }
        }
    }

    /** The draft is not wanted: the person chose to discard what it keeps. */
    private void discardDraft() {
        draftSoon.stop();
        File where = draftFolder();
        if (drafts != null && where != null) {
            drafts.discard(where);
        }
        keptHere = false;
    }

    /** Offers the open folder's draft, if there is one: Restore puts its changes back. */
    private void offerDraft() {
        File where = draftFolder();
        if (drafts == null || where == null || book.size() == 0) {
            return;
        }
        de.fizkarlsruhe.ise.ontoboard.sheet.SheetDrafts.Draft draft = drafts.draftFor(where);
        if (draft == null) {
            return;
        }
        boolean restore;
        offering = true;
        try {
            restore = draftOffer.restore(draft);
        } finally {
            offering = false;
        }
        if (!restore) {
            drafts.discard(where);
            say("Discarded the changes that were not saved.");
            return;
        }
        List<String> back = drafts.restore(draft, book);
        for (String name : back) {
            SheetTableModel model = models.get(name);
            if (model != null) {
                model.fireTableDataChanged();
            }
        }
        keptHere = true;
        recheck();
        say(back.isEmpty() ? "Nothing of the draft could be put back: its sheets are gone."
                : "Restored the changes not saved in " + String.join(", ", back)
                        + ". They are not saved yet: save to keep them.");
    }

    /** The offer as a question: Restore or Discard, with the draft's own words. */
    private boolean askToRestore(de.fizkarlsruhe.ise.ontoboard.sheet.SheetDrafts.Draft draft) {
        Object[] answers = new Object[] {"Restore", "Discard"};
        int answer = JOptionPane.showOptionDialog(this, wrap(draft.describe()
                + "\n\nRestore puts them back, unsaved, one Undo away. Discard forgets them; the"
                + " files are as they are on disk."), "Changes not saved",
                JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE, null, answers,
                answers[0]);
        return answer == 0;
    }

    /**
     * Adds another template to the folder that is open, and opens it with the others.
     *
     * <p>A knowledge graph is many sheets - the one this was built against is twenty-six - so
     * adding the second is not an unusual thing to want. The new sheet gets the same starter
     * columns {@code Knowledge graph > Build from sheets...} writes, with identifiers taken from the project's
     * own id ranges, because a new sheet full of examples that produce nothing is how the old
     * starter wasted people's time.
     */
    private void newSheet() {
        if (folder == null) {
            say("Open a folder first, so there is somewhere to put it.");
            return;
        }
        if (decideAboutUnsaved("Adding a sheet rereads the folder, which would replace them.")
                == Unsaved.CANCEL) {
            return;
        }
        String name = JOptionPane.showInputDialog(this,
                wrap("What should the sheet be called? It becomes a .tsv in "
                        + folder.getAbsolutePath() + "."), "terms");
        if (name == null || name.trim().isEmpty()) {
            return;
        }
        File created = SheetLocation.create(folder);
        if (created == null) {
            say("Could not create " + folder.getAbsolutePath());
            return;
        }
        File file = SheetLocation.freeNameIn(created, name.trim().replaceAll("[^A-Za-z0-9_-]",
                "-"));
        if (file == null) {
            say("Could not find a free name for it.");
            return;
        }
        String[] ids = TemplateAction.starterIdentifiersFor(ontologyOrNull(),
                ontologyFileOrNull(), created);
        try {
            java.nio.file.Files.write(file.toPath(),
                    de.fizkarlsruhe.ise.ontoboard.robot.TemplateSheet
                            .starterWithIris(ids[0], ids[1], ids[2])
                            .getBytes(java.nio.charset.Charset.forName("UTF-8")));
        } catch (IOException cannotWrite) {
            say("Could not write " + file.getName() + ": " + cannotWrite.getMessage());
            return;
        }
        open(SheetBook.open(folder).against(ontologyOrNull(), "the open ontology"));
        for (int at = 0; at < sheets.getTabCount(); at++) {
            if (sheets.getTitleAt(at).equals(stemOf(file.getName()))) {
                sheets.setSelectedIndex(at);
            }
        }
        say("Wrote " + file.getName() + " with three example rows to replace. Its identifiers "
                + "continue this project's own numbering.");
    }

    /**
     * Reads an Excel workbook and adds each of its tabs to this folder as a template.
     *
     * <p>Converted, not opened in place. {@link de.fizkarlsruhe.ise.ontoboard.sheet.Workbook}
     * reads the format and deliberately does not write it, so a workbook left open here could
     * never be saved - and TSV is what ROBOT reads and what git can show a diff of anyway.
     * Said plainly in the result, because somebody who imported a workbook will go looking for
     * it again.
     */
    private void importWorkbook() {
        if (folder == null) {
            say("Open a folder first, so there is somewhere to put the tabs.");
            return;
        }
        if (decideAboutUnsaved("Importing a workbook rereads the folder, which would replace "
                + "them.") == Unsaved.CANCEL) {
            return;
        }
        JFileChooser chooser = new JFileChooser(folder);
        chooser.setDialogTitle("An Excel workbook");
        chooser.setFileFilter(new javax.swing.filechooser.FileFilter() {
            @Override
            public boolean accept(File file) {
                return file.isDirectory()
                        || file.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".xlsx");
            }

            @Override
            public String getDescription() {
                return "Excel workbooks (*.xlsx)";
            }
        });
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        File workbook = chooser.getSelectedFile();
        String refusal = de.fizkarlsruhe.ise.ontoboard.sheet.Workbook.whyNot(workbook);
        if (!refusal.isEmpty()) {
            // Which is usually not a corrupt file: it is a tab-separated file named .xlsx, and
            // saying so is the difference between a five-minute fix and an afternoon.
            JOptionPane.showMessageDialog(this, wrap(refusal), "Not a workbook",
                    JOptionPane.WARNING_MESSAGE);
            return;
        }
        List<File> written;
        try {
            written = de.fizkarlsruhe.ise.ontoboard.sheet.Workbook.importInto(workbook, folder);
        } catch (IOException cannotRead) {
            JOptionPane.showMessageDialog(this, wrap(cannotRead.getMessage()),
                    "Could not import it", JOptionPane.WARNING_MESSAGE);
            return;
        }
        open(SheetBook.open(folder).against(ontologyOrNull(), "the open ontology"));
        StringBuilder names = new StringBuilder();
        for (File each : written) {
            names.append(names.length() == 0 ? "" : ", ").append(each.getName());
        }
        say("Imported " + written.size() + (written.size() == 1 ? " tab" : " tabs")
                + " from " + workbook.getName() + " as " + names + ". They are tab-separated "
                + "files now, which is what the build reads - the workbook itself is not "
                + "changed and is not written back to.");
    }

    /**
     * What has to be redone when a header cell changes.
     *
     * <p>The model layer needs nothing - {@code SheetBook.setCell} already takes rows 1 and 2,
     * and {@code Sheet.getColumns()} re-parses the template row on every call, with no cache
     * anywhere. What goes stale is Swing: {@code SheetTable.configureColumns} binds each
     * column's cell editor and width from the spec <em>once</em>, so a column changed from
     * {@code A rdfs:label} to {@code I RO:0001025} keeps a plain text field and offers no
     * completion until this runs.
     *
     * <p>And a structure change only when the column COUNT moved, which typing into a cell past
     * the end of the sheet does - {@code getColumnCount()} is the width of the widest row,
     * header rows included. Firing it unconditionally would throw away the column widths and the
     * renderers on every keystroke.
     */
    private void headerEdited(String name, SheetTable table, SheetHeaderTable header) {
        SheetTableModel model = models.get(name);
        if (model == null || inHeaderEdit) {
            return;
        }
        inHeaderEdit = true;
        try {
            answerTheHeaderEdit(model, table, header);
        } finally {
            inHeaderEdit = false;
        }
    }

    /** Whether a heading's edit is being answered: what that does may not start it again. */
    private boolean inHeaderEdit;

    private void answerTheHeaderEdit(SheetTableModel model, SheetTable table,
            SheetHeaderTable header) {
        if (model.getColumnCount() != table.getColumnCount()) {
            model.fireTableStructureChanged();
            header.refreshStructure();
        }
        table.configureColumns();
        // Its cells are read from the sheet as they are painted; only the marks change.
        header.repaint();
        recheck();
        String wrong = header.summary();
        if (!wrong.isEmpty()) {
            say(wrong + "  Hover the marked cell for what ROBOT would say.");
        }
    }

    private static String stemOf(String name) {
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    private OWLOntology ontologyOrNull() {
        try {
            return getOWLModelManager().getActiveOntology();
        } catch (RuntimeException noOntology) {
            return null;
        }
    }

    // ---------------------------------------------------------------- checking and fixing

    private void recheck() {
        draftSoon();
        if (book.size() == 0) {
            return;
        }
        for (SheetTableModel model : models.values()) {
            model.refreshFindings();
        }
        List<SheetAudit.Finding> all = book.auditAll();
        Map<SheetAudit.Kind, Integer> fixable = SheetFix.fixableByKind(all);

        fixes.removeAll();
        for (final Map.Entry<SheetAudit.Kind, Integer> each : fixable.entrySet()) {
            fixes.add(button("Fix " + each.getValue() + " " + readable(each.getKey()),
                    "Apply the correction to every one of them, in one step you can undo",
                    new ActionListener() {
                        @Override
                        public void actionPerformed(ActionEvent event) {
                            applyKind(each.getKey());
                        }
                    }));
        }
        // E2 (1.156.0): a prefix the sheets write and the graph does not declare - each row's
        // name twice until it is - declared at the address the graph gives, on agreement.
        final OWLOntology graph = ontologyOrNull();
        if (graph != null) {
            for (final String prefix : de.fizkarlsruhe.ise.ontoboard.sheet.PrefixDeclaration
                    .undeclared(book, graph)) {
                String address = de.fizkarlsruhe.ise.ontoboard.sheet.PrefixDeclaration
                        .likelyAddress(prefix, graph);
                if (address != null) {
                    fixes.add(button("Declare " + prefix + ": as " + address + "...",
                            "Declare the prefix the sheets write in the open ontology, as "
                                    + "Protégé's Ontology Prefixes would; then save it",
                            event -> declarePrefix(graph, prefix)));
                }
            }
        }
        // S4 (1.159.0, C5): the findings asked about - those of the rows chosen, or else of every
        // row of the sheet shown with one - where there is an assistant to ask.
        if (!all.isEmpty() && asking() != null) {
            fixes.add(button("Ask the assistant",
                    "Ask the assistant about the findings: those of the rows chosen, or else of "
                            + "every row of this sheet that has one",
                    event -> askAboutTheFindings()));
        }
        fixes.revalidate();
        fixes.repaint();

        int correctable = 0;
        for (Integer count : fixable.values()) {
            correctable += count;
        }
        int waiting = identifiersWanted();
        say(statusSummary(book.size(), book.index().size(), all.size(), correctable, waiting,
                book.isUnsaved()));
    }

    /** How many rows in the open sheet have content but no identifier. */
    private int identifiersWanted() {
        SheetTable table = selectedTableOrNull();
        return table == null ? 0 : IriGenerator.rowsNeedingAnIdentifier(book,
                ((SheetTableModel) table.getModel()).getSheetName()).size();
    }

    /**
     * Declares the prefix on the open ontology after asking (E2, 1.156.0), tells Protégé the
     * ontology changed, and checks the sheets again. Saving it is the person's.
     */
    private void declarePrefix(OWLOntology graph, String prefix) {
        boolean declared;
        try {
            declared = de.fizkarlsruhe.ise.ontoboard.sheet.PrefixDeclaration.offer(graph, prefix,
                    question -> JOptionPane.showConfirmDialog(this, wrap(question),
                            "Declare " + prefix + ":", JOptionPane.YES_NO_OPTION,
                            JOptionPane.QUESTION_MESSAGE) == JOptionPane.YES_OPTION);
        } catch (IllegalStateException noPrefixes) {
            say(noPrefixes.getMessage());
            return;
        }
        if (!declared) {
            return;
        }
        getOWLModelManager().setDirty(graph);
        book.against(graph, "the open ontology");
        recheck();
        declared(graph, prefix);
    }

    /**
     * Says the prefix is declared and the ontology wants saving (E2, 1.156.0), and keeps that
     * advice until the ontology is saved (S8, 1.159.0).
     */
    void declared(OWLOntology graph, String prefix) {
        String name = de.fizkarlsruhe.ise.ontoboard.sheet.PrefixDeclaration.graphNameOf(graph);
        toBeSaved = graph;
        adviceToSave = "Declared " + prefix + ": in " + name + " - save it, File > Save, to keep "
                + "it.";
        adviceOnceSaved = "Declared " + prefix + ": in " + name + ", which is saved.";
        say(adviceToSave + " " + statusText());
    }

    /**
     * Hears a save (S8, 1.159.0; 1.157.0's minor): after Declare the status line said "save it,
     * File > Save" - and still did after File > Save. Once the ontology declared in is not among
     * those still unsaved, the advice says it is saved, while it is what the status line says;
     * something said since is left as it is.
     *
     * @param stillUnsaved the ontologies Protégé still holds unsaved
     */
    void ontologySaved(java.util.Set<OWLOntology> stillUnsaved) {
        if (toBeSaved == null || stillUnsaved.contains(toBeSaved)) {
            return;
        }
        String now = statusText();
        if (now.startsWith(adviceToSave)) {
            say(adviceOnceSaved + now.substring(adviceToSave.length()));
        }
        toBeSaved = null;
        adviceToSave = null;
        adviceOnceSaved = null;
    }

    private void applyKind(SheetAudit.Kind kind) {
        SheetFix.Outcome outcome = SheetFix.applyKind(book, book.auditAll(), kind);
        recheck();
        say(outcome.describe() + "  Undo reverses them one at a time.");
    }

    private static String readable(SheetAudit.Kind kind) {
        switch (kind) {
            case WHITESPACE:
                return "whitespace";
            case TYPOGRAPHIC_CHARACTER:
                return "curly quotes";
            case UNRESOLVED_REFERENCE:
                return "near-miss names";
            case QUOTED_REFERENCE:
                return "quoted names";
            case UNKNOWN_HEADING_PROPERTY:
                return "headings naming no property";
            case SHARED_HEADING_PROPERTY_LABEL:
                return "headings naming two properties";
            default:
                return kind.name().toLowerCase().replace('_', ' ');
        }
    }

    // ---------------------------------------------------------------- identifiers

    /**
     * Mints identifiers for the rows that have none.
     *
     * <p>Every source is offered with a real example of what it would produce, because the
     * choice is not a preference - it decides what the identifiers of this graph look like for
     * ever, and the shapes are not interchangeable. The example is the value that will actually
     * be written: each generator fixes its instant and its UUIDs when it is built, so the
     * preview and the write agree.
     *
     * <p>A source that cannot be used is still listed, greyed, with the reason - "no ID range is
     * allocated to you" has a remedy one menu item away, and hiding it would hide the remedy.
     */
    private void generateIdentifiers() {
        SheetTable table = selectedTable();
        if (table == null) {
            return;
        }
        final String sheetName = ((SheetTableModel) table.getModel()).getSheetName();
        List<Integer> waiting = IriGenerator.rowsNeedingAnIdentifier(book, sheetName);
        if (waiting.isEmpty()) {
            say("Every row in " + sheetName + " that has anything in it already has an "
                    + "identifier.");
            return;
        }

        final Map<IriGenerator.Source, IriGenerator> offered =
                new LinkedHashMap<IriGenerator.Source, IriGenerator>();
        String editor = IriGenerator.editorName(ontologyFileOrNull());
        for (IriGenerator.Source source : IriGenerator.Source.values()) {
            offered.put(source, IriGenerator.using(source, book, ontologyOrNull(),
                    ontologyFileOrNull(), editor, sheetName, IriGenerator.Moment.now()));
        }
        boolean anyUsable = false;
        for (IriGenerator each : offered.values()) {
            anyUsable |= each.canMint();
        }
        if (!anyUsable) {
            StringBuilder why = new StringBuilder("Nothing can be minted for this sheet.\n");
            for (Map.Entry<IriGenerator.Source, IriGenerator> each : offered.entrySet()) {
                why.append("\n").append(each.getKey().getLabel()).append(": ")
                        .append(each.getValue().getRefusal());
            }
            JOptionPane.showMessageDialog(this, wrap(why.toString()), "No identifiers to give",
                    JOptionPane.WARNING_MESSAGE);
            return;
        }

        IriGenerator.Source preferred = lastChosen != null && offered.get(lastChosen).canMint()
                ? lastChosen
                : IriGenerator.preferredFor(book, sheetName, ontologyFileOrNull());
        if (!offered.get(preferred).canMint()) {
            for (Map.Entry<IriGenerator.Source, IriGenerator> each : offered.entrySet()) {
                if (each.getValue().canMint()) {
                    preferred = each.getKey();
                    break;
                }
            }
        }

        final javax.swing.JComboBox<IriGenerator.Source> choice =
                new javax.swing.JComboBox<IriGenerator.Source>();
        for (IriGenerator.Source source : IriGenerator.Source.values()) {
            choice.addItem(source);
        }
        choice.setSelectedItem(preferred);
        choice.setRenderer(new javax.swing.DefaultListCellRenderer() {
            private static final long serialVersionUID = 1L;

            @Override
            public java.awt.Component getListCellRendererComponent(javax.swing.JList<?> list,
                    Object value, int index, boolean selected, boolean focused) {
                java.awt.Component painted = super.getListCellRendererComponent(list, value,
                        index, selected, focused);
                IriGenerator.Source source = (IriGenerator.Source) value;
                setText(source.getLabel());
                setEnabled(offered.get(source).canMint());
                return painted;
            }
        });

        final JLabel preview = new JLabel();
        preview.setBorder(BorderFactory.createEmptyBorder(8, 0, 0, 0));
        choice.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent event) {
                IriGenerator.Source source = (IriGenerator.Source) choice.getSelectedItem();
                preview.setText(wrap(offered.get(source).describe()));
            }
        });
        preview.setText(wrap(offered.get(preferred).describe()));

        JPanel panel = new JPanel(new BorderLayout());
        panel.add(new JLabel(wrap(rowsWithoutIdentifier(waiting.size(), sheetName))),
                BorderLayout.NORTH);
        JPanel middle = new JPanel(new BorderLayout());
        middle.setBorder(BorderFactory.createEmptyBorder(10, 0, 0, 0));
        middle.add(choice, BorderLayout.NORTH);
        middle.add(preview, BorderLayout.CENTER);
        panel.add(middle, BorderLayout.CENTER);

        if (JOptionPane.showConfirmDialog(this, panel, "Generate identifiers",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE)
                != JOptionPane.OK_OPTION) {
            return;
        }
        IriGenerator.Source chosen = (IriGenerator.Source) choice.getSelectedItem();
        IriGenerator minting = offered.get(chosen);
        if (!minting.canMint()) {
            JOptionPane.showMessageDialog(this, wrap(minting.getRefusal()),
                    "That one cannot be used here", JOptionPane.WARNING_MESSAGE);
            return;
        }
        lastChosen = chosen;
        int filled;
        try {
            filled = minting.fillBlanks(sheetName);
        } catch (RuntimeException cannotMint) {
            JOptionPane.showMessageDialog(this, wrap(cannotMint.getMessage()),
                    "Nothing was written", JOptionPane.WARNING_MESSAGE);
            return;
        }
        SheetTableModel model = models.get(sheetName);
        if (model != null) {
            model.fireTableDataChanged();
        }
        recheck();
        say(filled + (filled == 1 ? " identifier" : " identifiers") + " minted in " + sheetName
                + " - " + chosen.getLabel().toLowerCase(java.util.Locale.ROOT)
                + ". Undo reverses them one at a time; nothing is written until you save.");
    }

    /**
     * What mints one identifier into a sheet: whatever the Generate IRIs dialog was last told to
     * use, so the ways of minting into one sheet - the right-click menu, and a row the assistant
     * added (1.159.0, S5) - do not quietly disagree about its shape.
     */
    private IriGenerator minterFor(String sheetName) {
        return lastChosen == null
                ? IriGenerator.forSheet(book, sheetName, ontologyOrNull(), ontologyFileOrNull(),
                        IriGenerator.editorName(ontologyFileOrNull()))
                : IriGenerator.using(lastChosen, book, ontologyOrNull(), ontologyFileOrNull(),
                        IriGenerator.editorName(ontologyFileOrNull()), sheetName,
                        IriGenerator.Moment.now());
    }

    /** Mints one identifier into one cell, from the right-click menu. */
    private void generateOneIdentifier(String sheetName, int sheetRow, int column) {
        IriGenerator minting = minterFor(sheetName);
        if (!minting.canMint()) {
            JOptionPane.showMessageDialog(this, wrap(minting.getRefusal()),
                    "No identifier to give", JOptionPane.WARNING_MESSAGE);
            return;
        }
        String minted;
        try {
            minted = minting.getSource().needsALabel()
                    ? minting.mintFor(java.util.Collections.singletonList(
                            minting.labelIn(sheetName, sheetRow))).get(0)
                    : minting.mint(1).get(0);
        } catch (RuntimeException cannotMint) {
            JOptionPane.showMessageDialog(this, wrap(cannotMint.getMessage()),
                    "No identifier to give", JOptionPane.WARNING_MESSAGE);
            return;
        }
        book.setCell(sheetName, sheetRow, column, minted);
        SheetTableModel model = models.get(sheetName);
        if (model != null) {
            model.fireTableDataChanged();
        }
        recheck();
        say("Row " + sheetRow + " of " + sheetName + " is now " + minted + ".");
    }


    // ---------------------------------------------------------------- searching

    /**
     * The next cell containing what is in the search box, in any sheet.
     *
     * <p>Across the book, because a graph spread over twenty-six files is one body of data and
     * "which sheet is this in" is the question. Wrapping, so repeated presses walk every match.
     */
    private void findNext() {
        String wanted = search.getText();
        if (wanted == null || wanted.trim().isEmpty()) {
            for (SheetTableModel model : models.values()) {
                SheetTable table = tableFor(model.getSheetName());
                if (table != null) {
                    table.clearFound();
                }
            }
            say("Type something to find.");
            return;
        }
        SheetBook.Match found = lastFound == null
                ? book.findNext(wanted, null, 0, 0)
                : book.findNext(wanted, lastFound.getSheet(), lastFound.getRow(),
                        lastFound.getColumn());
        if (found == null) {
            lastFound = null;
            say("Nothing in any sheet contains \"" + wanted.trim() + "\".");
            return;
        }
        lastFound = found;
        for (int at = 0; at < sheets.getTabCount(); at++) {
            if (sheets.getTitleAt(at).equals(found.getSheet())) {
                sheets.setSelectedIndex(at);
            }
        }
        SheetTable table = tableFor(found.getSheet());
        int total = book.countMatches(wanted);
        if (found.getRow() <= 2) {
            // A match in a heading or a template row. Those are editable from 1.118.0, so the
            // search goes to them rather than apologising for not being able to.
            SheetHeaderTable header = headers.get(found.getSheet());
            if (header != null && header.goTo(found.getRow(), found.getColumn())) {
                say("Found in " + found.getSheet() + ", row " + found.getRow()
                        + " - the " + (found.getRow() == 1 ? "heading" : "template")
                        + " row. " + total + (total == 1 ? " match in all." : " matches in "
                                + "all."));
                return;
            }
        }
        if (table == null || !table.goTo(found.getRow(), found.getColumn())) {
            say("Found in " + found.getSheet() + " at row " + found.getRow() + ", column "
                    + found.getColumn() + ", which is not in the grid. " + total + " in all.");
            return;
        }
        say("Found in " + found.getSheet() + ", row " + found.getRow() + ". " + total
                + (total == 1 ? " match in all." : " matches in all.  Press Next for the "
                        + "following one."));
    }

    private SheetTable tableFor(String sheetName) {
        for (int at = 0; at < sheets.getTabCount(); at++) {
            if (!sheets.getTitleAt(at).equals(sheetName)) {
                continue;
            }
            Component chosen = sheets.getComponentAt(at);
            if (chosen instanceof JScrollPane) {
                Component inside = ((JScrollPane) chosen).getViewport().getView();
                if (inside instanceof SheetTable) {
                    return (SheetTable) inside;
                }
            }
        }
        return null;
    }

    // ---------------------------------------------------------------- editing

    private static final int ADD_ROW = 0;
    private static final int DUPLICATE = 1;
    private static final int DELETE = 2;
    private static final int FILL_DOWN = 3;

    private void withSheet(int what) {
        SheetTable table = selectedTable();
        if (table == null) {
            return;
        }
        SheetTableModel model = (SheetTableModel) table.getModel();
        int row = table.getSelectedRow();
        switch (what) {
            case ADD_ROW:
                int added = model.addRow();
                table.changeSelection(added, 0, false, false);
                break;
            case DUPLICATE:
                if (row >= 0) {
                    model.duplicateRow(row);
                }
                break;
            case DELETE:
                if (row >= 0 && confirm("Delete row " + model.sheetRowOf(row) + "?")) {
                    model.deleteRow(row);
                }
                break;
            case FILL_DOWN:
                int[] rows = table.getSelectedRows();
                int column = table.getSelectedColumn();
                if (rows.length > 1 && column >= 0) {
                    int changed = model.fillDown(table.convertColumnIndexToModel(column),
                            rows[0], rows[rows.length - 1]);
                    say(changed + (changed == 1 ? " cell" : " cells") + " filled.");
                } else {
                    say("Select the cell to copy and the ones below it, then fill down.");
                }
                break;
            default:
                break;
        }
        recheck();
    }

    /**
     * Adds a column at the end, named but not yet doing anything.
     *
     * <p>Its template cell is left empty on purpose: an empty template string is ROBOT's own way
     * of saying "ignore this column", so a new column changes nothing about what the sheet
     * builds until somebody says what it is for. Inventing a spec would be inventing axioms.
     *
     * <p>Only the heading is written, and {@code width()} is the widest row, so that one cell is
     * what makes the column exist.
     */
    private void addColumn() {
        SheetTable table = selectedTable();
        if (table == null) {
            return;
        }
        String sheetName = ((SheetTableModel) table.getModel()).getSheetName();
        int next = book.width(sheetName) + 1;
        String name = JOptionPane.showInputDialog(this,
                wrap("What should column " + SheetHeaderTable.letterFor(next - 1)
                        + " be called? That is the heading in row 1 - ROBOT needs every column "
                        + "with a template string to have one."), "New column");
        if (name == null || name.trim().isEmpty()) {
            return;
        }
        addColumn(sheetName, name);
    }

    /** Adds the column named {@code name} to the sheet, and shows it. */
    void addColumn(String sheetName, String name) {
        SheetTable table = tableFor(sheetName);
        int next = book.width(sheetName) + 1;
        // One change, whose undo takes the column away (A11, 1.156.0).
        book.addColumn(sheetName, name.trim());
        SheetTableModel model = models.get(sheetName);
        if (model != null) {
            model.fireTableStructureChanged();
        }
        SheetHeaderTable header = headers.get(sheetName);
        if (header != null) {
            header.refreshStructure();
        }
        if (table != null) {
            table.configureColumns();
        }
        recheck();
        say("Column " + SheetHeaderTable.letterFor(next - 1) + " added as \"" + name.trim()
                + "\". Its template row is empty, so the build ignores it - click the cell "
                + "under the heading and choose what the column should do.");
    }

    void undo() {
        Map<String, String> columnsBefore = new java.util.HashMap<String, String>();
        for (String open : models.keySet()) {
            columnsBefore.put(open, columnsOf(open));
        }
        String where = editing.undo();
        if (where.isEmpty()) {
            say("Nothing to undo.");
            return;
        }
        SheetTableModel model = models.get(where);
        SheetHeaderTable header = headers.get(where);
        SheetTable table = tableFor(where);
        if (model != null) {
            model.fireTableDataChanged();
        }
        if (model != null && header != null && table != null
                && !columnsOf(where).equals(columnsBefore.get(where))) {
            // A9, A11 (1.156.0): a template string or the sheet's width came back, and each
            // column's editor is bound from them: answered as a heading's edit is.
            inHeaderEdit = true;
            try {
                answerTheHeaderEdit(model, table, header);
            } finally {
                inHeaderEdit = false;
            }
        } else {
            if (header != null) {
                // An undone heading shows what it is again.
                header.repaint();
            }
            recheck();
        }
        say("Undone, in " + where + ".");
    }

    /** What a sheet's columns are made of: how many, and their template strings (row 2). */
    private String columnsOf(String sheetName) {
        int width = book.width(sheetName);
        StringBuilder made = new StringBuilder().append(width);
        for (int column = 1; column <= width; column++) {
            made.append('\t').append(book.cell(sheetName, 2, column));
        }
        return made.toString();
    }

    /**
     * Writes the open sheets back, asking about any file that changed under us.
     *
     * <p>The asking is the point. Saving used to be a bare write, so a sheet opened before a
     * {@code git pull} - or before the pipeline rebuilt it, or while the same folder was open in
     * Excel - was written back as it had been read, and the other change was gone with nothing
     * said and nothing in the undo history. The question is per file, because one stale sheet
     * is no reason not to save the other twenty-five.
     */
    private void save(boolean everything) {
        SheetTable table = selectedTable();
        List<String> written = new ArrayList<String>();
        List<String> left = new ArrayList<String>();
        for (SheetBook.Sheet sheet : book.getSheets()) {
            boolean wanted = everything
                    || (table != null && ((SheetTableModel) table.getModel())
                            .getSheetName().equals(sheet.getName()));
            if (!wanted || !sheet.isUnsaved()) {
                continue;
            }
            String name = sheet.getName();
            try {
                book.save(name);
                written.add(name);
            } catch (SheetBook.ChangedOnDisk moved) {
                if (!confirm(moved.getMessage() + "\n\nOverwrite it with what is open here?"
                        + " Cancel to leave the file alone and keep the edits unsaved.")) {
                    left.add(name);
                    continue;
                }
                try {
                    book.save(name, true);
                    written.add(name);
                } catch (IOException cannotWrite) {
                    say("Could not write " + name + ": " + cannotWrite.getMessage());
                    return;
                }
            } catch (IOException cannotWrite) {
                say("Could not write " + name + ": " + cannotWrite.getMessage());
                return;
            }
        }
        String said = written.isEmpty() ? "Nothing written."
                : "Wrote " + written.size() + ": " + String.join(", ", written) + ".";
        if (!left.isEmpty()) {
            said += "  Left alone, still unsaved: " + String.join(", ", left) + ".";
        } else if (written.isEmpty()) {
            said = "Nothing had changed.";
        }
        say(said);
        if (!written.isEmpty()) {
            // Saved sheets need no draft; with nothing left unsaved the draft goes (F3).
            keepDraftNow();
        }
        if (!written.isEmpty() && graphShowing()) {
            redrawGraph();
        }
    }

    // ---------------------------------------------------------------- the sheets' graph

    /**
     * Shows the sheets' graph beside them, or hides it (F2, 1.157.0, N25). Inside this view, not
     * a second Protege view: the Edit sheets tab holds one, and Protege drops a second placed
     * beside it.
     */
    private void showGraph(boolean shown) {
        graphToggle.setSelected(shown);
        centre.removeAll();
        if (shown) {
            if (graphPane == null) {
                makeGraphPane();
            }
            split.setLeftComponent(sheets);
            split.setRightComponent(graphPane);
            centre.add(split, BorderLayout.CENTER);
            if (split.getDividerLocation() <= 0 && centre.getWidth() > 0) {
                split.setDividerLocation((int) (centre.getWidth() * 0.6));
            }
        } else {
            centre.add(sheets, BorderLayout.CENTER);
        }
        centre.revalidate();
        centre.repaint();
        if (shown) {
            redrawGraph();
        }
    }

    /** The graph pane and its split: made with the view, built and drawn only when shown. */
    private void makeGraphPane() {
        graphPane = new SheetGraphPanel(this::buildGraph, this::goToRow, this::shownSheet);
        split = new javax.swing.JSplitPane(javax.swing.JSplitPane.HORIZONTAL_SPLIT);
        split.setResizeWeight(0.6);
        split.setContinuousLayout(true);
    }

    private boolean graphShowing() {
        return graphPane != null && graphToggle.isSelected();
    }

    /** Copies the rows here, on the event thread, and has the graph build them off it. */
    private void redrawGraph() {
        Map<String, List<List<String>>> copied = new LinkedHashMap<String, List<List<String>>>();
        for (SheetBook.Sheet sheet : book.getSheets()) {
            List<List<String>> rows = new ArrayList<List<String>>();
            for (List<String> row : sheet.getRows()) {
                rows.add(new ArrayList<String>(row));
            }
            copied.put(sheet.getName(), rows);
        }
        graphRows = copied;
        // The ontology the book is checked against: the open one, as the view opened it.
        graphOntology = book.getOntology();
        graphPane.redraw();
    }

    /** The build, off the event thread, of the rows last copied. */
    private SheetGraph buildGraph() {
        OWLOntology ontology = graphOntology;
        return SheetGraph.build(graphRows, ontology,
                de.fizkarlsruhe.ise.ontoboard.robot.TemplateSheet.prefixesOf(ontology));
    }

    /** Goes to a row of a sheet: its tab, and the row's identifier (N29). */
    private void goToRow(SheetGraph.SheetRow row) {
        goingToARow = true;
        try {
            for (int at = 0; at < sheets.getTabCount(); at++) {
                if (sheets.getTitleAt(at).equals(row.sheet())) {
                    sheets.setSelectedIndex(at);
                }
            }
        } finally {
            goingToARow = false;
        }
        SheetTable table = tableFor(row.sheet());
        if (table == null || row.row() < SheetBook.FIRST_DATA_ROW) {
            return;
        }
        SheetBook.Sheet sheet = book.get(row.sheet());
        de.fizkarlsruhe.ise.ontoboard.robot.TemplateColumns.Column id = sheet == null ? null
                : sheet.getColumns().firstOf(
                        de.fizkarlsruhe.ise.ontoboard.robot.TemplateColumns.Kind.ID);
        table.goTo(row.row(), id == null ? 1 : id.getNumber());
    }

    /** The sheet in front, by name; null when none is open. */
    private String shownSheet() {
        int at = sheets.getSelectedIndex();
        return at < 0 ? null : sheets.getTitleAt(at);
    }

    /** For tests: the graph pane, once made. */
    SheetGraphPanel graphPane() {
        return graphPane;
    }

    /** For tests: the grid in front. */
    SheetTable shownTable() {
        return selectedTableOrNull();
    }

    // ---------------------------------------------------------------- provenance

    private void stamp() {
        SheetTable table = selectedTable();
        if (table == null) {
            return;
        }
        String name = ((SheetTableModel) table.getModel()).getSheetName();
        ProvenanceSettings settings = ProvenanceSettings.load();
        String agent = settings.canonicalAgent();
        if (agent == null || agent.trim().isEmpty()) {
            say("Nobody to record. Set who you are in OntoBoard > Record who edits terms... first.");
            return;
        }
        int added = SheetProvenance.ensureColumns(book, name, settings.hasOrcid());
        int stamped = SheetProvenance.stampEveryRow(book, name, agent, Provenance.today());
        SheetTable rebuilt = selectedTable();
        if (rebuilt != null) {
            ((SheetTableModel) rebuilt.getModel()).fireTableStructureChanged();
            rebuilt.configureColumns();
        }
        recheck();
        say((added > 0 ? added + " columns added. " : "")
                + stamped + (stamped == 1 ? " row" : " rows") + " recorded as "
                + agent + " on " + Provenance.today() + ". Nothing is written until you save.");
    }

    // ---------------------------------------------------------------- create what it refers to

    /** Offers to create the thing a cell refers to, when it refers to nothing. */
    final class RightClick extends MouseAdapter {
        private final SheetTable table;
        private final SheetTableModel model;

        RightClick(SheetTable table, SheetTableModel model) {
            this.table = table;
            this.model = model;
        }

        @Override
        public void mousePressed(MouseEvent event) {
            maybe(event);
        }

        @Override
        public void mouseReleased(MouseEvent event) {
            maybe(event);
        }

        private void maybe(MouseEvent event) {
            if (!event.isPopupTrigger()) {
                return;
            }
            int row = table.rowAtPoint(event.getPoint());
            int column = table.columnAtPoint(event.getPoint());
            if (row < 0 || column < 0) {
                return;
            }
            table.changeSelection(row, column, false, false);
            JPopupMenu menu = menu(row, column);
            if (menu.getComponentCount() > 0) {
                menu.show(table, event.getX(), event.getY());
            }
        }

        /** The menu a right-click on this cell shows: empty where it has nothing to offer. */
        JPopupMenu menu(int row, int column) {
            final int modelColumn = table.convertColumnIndexToModel(column);
            final int sheetRow = model.sheetRowOf(row);
            final String sheetName = model.getSheetName();
            JPopupMenu menu = new JPopupMenu();

            final SheetAudit.Finding finding = model.findingAt(row, modelColumn);
            if (finding != null && finding.isFixable()) {
                menu.add(item("Change to \"" + finding.getSuggestion() + "\"",
                        new ActionListener() {
                            @Override
                            public void actionPerformed(ActionEvent event) {
                                SheetFix.apply(book, finding);
                                recheck();
                            }
                        }));
            }
            for (final TermCreation.Proposal proposal : TermCreation.proposeAll(book,
                    sheetName, sheetRow, modelColumn + 1,
                    IriGenerator.forSheet(book, sheetName, ontologyOrNull(),
                            ontologyFileOrNull(), IriGenerator.editorName(
                                    ontologyFileOrNull())))) {
                if (!proposal.isPossible()) {
                    continue;
                }
                menu.add(item("Create \"" + proposal.getLabel() + "\" in "
                        + proposal.getTargetSheet() + "...", new ActionListener() {
                            @Override
                            public void actionPerformed(ActionEvent event) {
                                create(proposal);
                            }
                        }));
            }
            // Minting into the cell that is open, which is the other half of "a new row needs an
            // identifier": Generate IRIs... fills a whole column, and this is for the one row
            // somebody is typing.
            if (model.columnAt(modelColumn + 1) != null
                    && model.columnAt(modelColumn + 1).getKind()
                            == de.fizkarlsruhe.ise.ontoboard.robot.TemplateColumns.Kind.ID) {
                menu.add(item("Mint an identifier here", new ActionListener() {
                    @Override
                    public void actionPerformed(ActionEvent event) {
                        generateOneIdentifier(sheetName, sheetRow, modelColumn + 1);
                    }
                }));
            }
            menu.addSeparator();
            menu.add(item("Insert a row above this one", new ActionListener() {
                @Override
                public void actionPerformed(ActionEvent event) {
                    book.insertRow(sheetName, sheetRow);
                    model.fireTableDataChanged();
                    recheck();
                }
            }));
            menu.add(item("Duplicate this row", new ActionListener() {
                @Override
                public void actionPerformed(ActionEvent event) {
                    book.duplicateRow(sheetName, sheetRow);
                    model.fireTableDataChanged();
                    recheck();
                }
            }));
            menu.add(item("Delete this row", new ActionListener() {
                @Override
                public void actionPerformed(ActionEvent event) {
                    if (confirm("Delete row " + sheetRow + " of " + sheetName + "?")) {
                        book.deleteRow(sheetName, sheetRow);
                        model.fireTableDataChanged();
                        recheck();
                    }
                }
            }));
            final String value = book.cell(sheetName, sheetRow, modelColumn + 1);
            if (!value.trim().isEmpty()) {
                menu.addSeparator();
                menu.add(item("Find \"" + shorten(value) + "\" everywhere",
                        new ActionListener() {
                            @Override
                            public void actionPerformed(ActionEvent event) {
                                search.setText(value.trim());
                                lastFound = null;
                                findNext();
                            }
                        }));
            }
            if (finding != null) {
                menu.addSeparator();
                menu.add(item("Why is this marked?", new ActionListener() {
                    @Override
                    public void actionPerformed(ActionEvent event) {
                        JOptionPane.showMessageDialog(SheetEditorView.this,
                                wrap(finding.getMessage()), finding.where(),
                                JOptionPane.INFORMATION_MESSAGE);
                    }
                }));
                // S4 (1.159.0, C5): the row, with its findings, asked about.
                final ResultDialog.Asking asking = asking();
                if (asking != null) {
                    menu.add(item("Ask the assistant about this finding", new ActionListener() {
                        @Override
                        public void actionPerformed(ActionEvent event) {
                            askAbout(asking, sheetName,
                                    java.util.Collections.singletonList(sheetRow));
                        }
                    }));
                    // S7 (1.159.0, C5): a fix asked for, where OntoBoard has none of its own.
                    if (!finding.isFixable()) {
                        menu.add(item("Ask the assistant for a fix", new ActionListener() {
                            @Override
                            public void actionPerformed(ActionEvent event) {
                                askForAFix(asking, sheetName, sheetRow);
                            }
                        }));
                    }
                }
            }
            // S6 (1.159.0, C5): rows like this one - or like the rows chosen, when it is among
            // them - asked for.
            final ResultDialog.Asking askingRows = asking();
            if (askingRows != null && sheetRow >= SheetBook.FIRST_DATA_ROW) {
                if (menu.getComponentCount() > 0) {
                    menu.addSeparator();
                }
                menu.add(item("Ask the assistant for rows like this", new ActionListener() {
                    @Override
                    public void actionPerformed(ActionEvent event) {
                        askForRows(askingRows, sheetName, sheetRow);
                    }
                }));
            }
            return menu;
        }
    }

    /** A cell value short enough for a menu entry. */
    private static String shorten(String value) {
        String trimmed = value.trim();
        return trimmed.length() <= 40 ? trimmed : trimmed.substring(0, 37) + "...";
    }

    private void create(TermCreation.Proposal proposal) {
        if (!confirm(proposal.describe())) {
            return;
        }
        int row = TermCreation.create(book, proposal);
        if (row == 0) {
            say("Nothing was added.");
            return;
        }
        SheetTableModel target = models.get(proposal.getTargetSheet());
        if (target != null) {
            target.fireTableDataChanged();
        }
        recheck();
        say("Added \"" + proposal.getLabel() + "\" to " + proposal.getTargetSheet()
                + " at row " + row + " as " + proposal.getIri()
                + ". Nothing is written until you save.");
    }

    // ---------------------------------------------------------------- odds and ends

    /** The grid in front, or null, having said why. */
    private SheetTable selectedTable() {
        SheetTable found = selectedTableOrNull();
        if (found == null) {
            say("Open a folder of templates first.");
        }
        return found;
    }

    /** The grid in front, or null, saying nothing. */
    private SheetTable selectedTableOrNull() {
        Component chosen = sheets.getSelectedComponent();
        if (!(chosen instanceof JScrollPane)) {
            return null;
        }
        Component inside = ((JScrollPane) chosen).getViewport().getView();
        return inside instanceof SheetTable ? (SheetTable) inside : null;
    }

    /** What to do about unsaved edits before the open sheets are replaced. */
    private enum Unsaved {
        /** Nothing was unsaved, or it has just been written. */
        DEALT_WITH,
        /** Throw the edits away, as asked. */
        DISCARD,
        /** Do not do the thing that would have replaced them. */
        CANCEL
    }

    /**
     * Asks before replacing sheets that have unsaved edits, and offers to save them.
     *
     * <p>Three answers rather than two. Only one of the four paths that replace the open
     * sheets used to ask at all - the other three were "add a sheet", "import a workbook" and
     * "open this project's templates", each of which rereads the folder from disk and so threw
     * away every unsaved edit in every sheet without a word. Those three are things somebody
     * does in the middle of editing, so offering a choice between discarding and cancelling
     * would be answering the wrong question: what they want is to keep the edits and carry on.
     *
     * <p>A failed write leaves the book unsaved, and that counts as cancelling - the one thing
     * this must never do is carry on after failing to keep what it offered to keep.
     */
    private Unsaved decideAboutUnsaved(String what) {
        if (!book.isUnsaved()) {
            return Unsaved.DEALT_WITH;
        }
        Object[] answers = new Object[] {"Save first", "Discard them", "Cancel"};
        int answer = JOptionPane.showOptionDialog(this, wrap(unsavedSheets() + " " + what),
                "Unsaved changes", JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE, null,
                answers, answers[0]);
        if (answer == 0) {
            save(true);
            return book.isUnsaved() ? Unsaved.CANCEL : Unsaved.DEALT_WITH;
        }
        if (answer == 1) {
            // Discarded here means discarded: the next open must not offer them back (F3).
            discardDraft();
            return Unsaved.DISCARD;
        }
        return Unsaved.CANCEL;
    }

    /** The unsaved sheets, named, because "some sheets" is not enough to decide by. */
    private String unsavedSheets() {
        List<String> names = new ArrayList<String>();
        for (SheetBook.Sheet sheet : book.getSheets()) {
            if (sheet.isUnsaved()) {
                names.add(sheet.getName());
            }
        }
        return names.size() == 1 ? "Sheet " + names.get(0) + " has unsaved changes."
                : "Sheets " + String.join(", ", names) + " have unsaved changes.";
    }

    private boolean confirm(String question) {
        return JOptionPane.showConfirmDialog(this, wrap(question), "OntoBoard",
                JOptionPane.OK_CANCEL_OPTION) == JOptionPane.OK_OPTION;
    }

    private static String wrap(String text) {
        return "<html><body style='width:420px'>"
                + text.replace("&", "&amp;").replace("<", "&lt;").replace("\n", "<br>")
                + "</body></html>";
    }

    private void say(String text) {
        status.setText(text);
    }

    // ---------------------------------------------------------------- asking the assistant

    /**
     * The assistant to ask (S4): the workspace's, found through the editor kit - the view is not
     * yet inside the workspace when it first opens a folder. Null outside Protégé.
     */
    private java.util.function.Supplier<ResultDialog.Asking> askers = () -> {
        try {
            return ResultDialog.asker(getOWLWorkspace());
        } catch (RuntimeException noWorkspace) {
            return null;
        }
    };

    /** The assistant to ask; null where there is none, and then nothing offers to ask (S4). */
    ResultDialog.Asking asking() {
        return askers.get();
    }

    /** For a test: the assistant to ask, or null for none (S4). */
    void askWith(final ResultDialog.Asking asking) {
        askers = () -> asking;
    }

    /**
     * The fixes bar's Ask (S4): the findings of the rows chosen in the sheet shown, or else of
     * every row of it with one - or, where it has none, of the first sheet that has.
     */
    private void askAboutTheFindings() {
        ResultDialog.Asking asking = asking();
        if (asking == null) {
            return;
        }
        String sheet = shownSheet();
        List<Integer> rows = rowsWithFindings(sheet, editing.selectedRows());
        if (rows.isEmpty()) {
            rows = rowsWithFindings(sheet, null);
        }
        for (SheetBook.Sheet each : book.getSheets()) {
            if (!rows.isEmpty()) {
                break;
            }
            sheet = each.getName();
            rows = rowsWithFindings(sheet, null);
        }
        if (!rows.isEmpty()) {
            askAbout(asking, sheet, rows);
        }
    }

    /** The rows of {@code sheet} with a finding, in order: those among {@code among}, or all. */
    private List<Integer> rowsWithFindings(String sheet, List<Integer> among) {
        java.util.TreeSet<Integer> rows = new java.util.TreeSet<Integer>();
        if (sheet != null && models.containsKey(sheet)) {
            for (SheetAudit.Finding finding : book.audit(sheet)) {
                if (among == null || among.contains(finding.getRow())) {
                    rows.add(finding.getRow());
                }
            }
        }
        return new ArrayList<Integer>(rows);
    }

    /** Asks the assistant about these rows of {@code sheet}, the rows a chip (S4). */
    private void askAbout(ResultDialog.Asking asking, String sheet, List<Integer> rows) {
        ask(asking, java.util.Collections.singletonList(SheetRowsChip.of(editing, sheet, rows,
                ResultContext.knownKeys())), Questions.explainFindings(asking.prompts()),
                "about " + Counted.of(rows.size(), "row", "rows") + " of " + sheet,
                "the answer comes in its column");
    }

    /**
     * Asks, and says what came of it (1.160.0, M26): "Asked the assistant ..." once the column
     * has sent it; where it waits in the column's box, that it waits, and why. It said "Asked"
     * as soon as the question was handed over, and with no model set up no answer came.
     *
     * @param what "about 2 rows of pizzas"
     * @param comes "the answer comes in its column"
     */
    private void ask(ResultDialog.Asking asking,
            List<de.fizkarlsruhe.ise.ontoboard.assistant.context.ContextItem> chips,
            String question, final String what, final String comes) {
        say("Asking the assistant " + what + "…");
        asking.ask(chips, question, asked -> {
            Runnable told = () -> say(said(asked, what, comes));
            if (SwingUtilities.isEventDispatchThread()) {
                told.run();
            } else {
                SwingUtilities.invokeLater(told);
            }
        });
    }

    /** What the status line says of a question handed to the assistant (M26). */
    static String said(de.fizkarlsruhe.ise.ontoboard.assistant.host.Asked asked, String what,
            String comes) {
        String waits = "The question " + what + " waits in the assistant's question box";
        switch (asked) {
            case SENT:
                return "Asked the assistant " + what + ": " + comes + ".";
            case WAITS_NO_MODEL:
                return waits + ": no model is set up. Set one up in its Settings tab, then press"
                        + " Send.";
            case WAITS_ANSWER_COMING:
                return waits + ": an answer is still coming. Press Send when it has finished.";
            case WAITS_DECLINED:
                return waits + ", not sent: the column says why.";
            case WAITS_FOR_COLUMN:
            default:
                return "The question " + what + " waits for the Assistant column, which is"
                        + " opening.";
        }
    }

    /**
     * Asks the assistant for rows like {@code sheetRow} of {@code sheet} - or like the rows chosen,
     * when it is among them (S6): the rows a chip, asked with the fill prompt, and the sheet's
     * labels a second chip, so that no row the sheet has is proposed again (1.160.0, F5).
     */
    private void askForRows(ResultDialog.Asking asking, String sheet, int sheetRow) {
        List<Integer> chosen = sheet.equals(shownSheet()) ? editing.selectedRows()
                : java.util.Collections.<Integer>emptyList();
        List<Integer> rows = chosen.contains(sheetRow)
                ? new ArrayList<Integer>(new java.util.TreeSet<Integer>(chosen))
                : java.util.Collections.singletonList(sheetRow);
        ask(asking, java.util.Arrays.asList(
                SheetRowsChip.of(editing, sheet, rows, ResultContext.knownKeys()),
                SheetRowsChip.labels(editing, sheet, ResultContext.knownKeys())),
                Questions.fillSheet(asking.prompts()),
                "for rows like " + (rows.size() == 1 ? "row " + sheetRow
                        : Counted.of(rows.size(), "row", "rows")) + " of " + sheet,
                "its cards come in its column");
    }

    /**
     * Asks the assistant for fixes for the findings of a row that OntoBoard cannot fix itself
     * (S7): the row a chip, asked with the clean prompt.
     */
    private void askForAFix(ResultDialog.Asking asking, String sheet, int sheetRow) {
        ask(asking, java.util.Collections.singletonList(SheetRowsChip.of(editing, sheet,
                java.util.Collections.singletonList(sheetRow), ResultContext.knownKeys())),
                Questions.cleanSheet(asking.prompts()), "for a fix for row " + sheetRow + " of "
                        + sheet, "its cards come in its column");
    }

    /** What the status line says, so a test can read it without a screen. */
    String statusText() {
        return status.getText();
    }

    /** For tests: the status line itself. */
    javax.swing.JComponent statusLine() {
        return status;
    }

    /** How many sheets are open, for the same reason. */
    int openSheets() {
        return sheets.getTabCount();
    }

    /** The status line after a check, each count read right for one (D11, 1.156.0). */
    static String statusSummary(int sheets, int names, int findings, int correctable,
            int waiting, boolean unsaved) {
        return Counted.of(sheets, "sheet", "sheets") + ", "
                + Counted.of(names, "name", "names") + ". "
                + Counted.of(findings, "finding", "findings") + ", " + correctable
                + " with an obvious correction."
                + (waiting == 0 ? "" : "  " + Counted.of(waiting, "row", "rows") + " "
                        + Counted.word(waiting, "needs", "need") + " an identifier.")
                + (unsaved ? "  Unsaved changes." : "");
    }

    /** "1 row in 01_pizza_nights has content but no identifier..." (D11, 1.156.0). */
    static String rowsWithoutIdentifier(int rows, String sheetName) {
        return Counted.of(rows, "row", "rows") + " in " + sheetName + " "
                + Counted.word(rows, "has", "have") + " content but no identifier."
                + " Nothing is written to the file until you save.";
    }
}

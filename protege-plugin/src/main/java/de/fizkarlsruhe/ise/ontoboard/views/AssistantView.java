package de.fizkarlsruhe.ise.ontoboard.views;

import de.fizkarlsruhe.ise.ontoboard.assistant.BuildInfo;
import de.fizkarlsruhe.ise.ontoboard.assistant.chat.MarkdownExport;
import de.fizkarlsruhe.ise.ontoboard.assistant.history.ConversationLog;
import de.fizkarlsruhe.ise.ontoboard.assistant.history.ConversationRecorder;
import de.fizkarlsruhe.ise.ontoboard.assistant.history.KeyRedactor;
import de.fizkarlsruhe.ise.ontoboard.assistant.ui.HistoryPanel;
import de.fizkarlsruhe.ise.ontoboard.assistant.connect.ApiKeys;
import de.fizkarlsruhe.ise.ontoboard.assistant.connect.Connection;
import de.fizkarlsruhe.ise.ontoboard.assistant.context.ContextBuilder;
import de.fizkarlsruhe.ise.ontoboard.assistant.context.ContextItem;
import de.fizkarlsruhe.ise.ontoboard.assistant.context.Problems;
import de.fizkarlsruhe.ise.ontoboard.assistant.context.TermLine;
import de.fizkarlsruhe.ise.ontoboard.assistant.context.TermLines;
import de.fizkarlsruhe.ise.ontoboard.assistant.host.AssistantPreferences;
import de.fizkarlsruhe.ise.ontoboard.assistant.host.AssistantSessions;
import de.fizkarlsruhe.ise.ontoboard.assistant.host.WindowSessions;
import de.fizkarlsruhe.ise.ontoboard.assistant.project.ProjectFolder;
import de.fizkarlsruhe.ise.ontoboard.assistant.roles.Role;
import de.fizkarlsruhe.ise.ontoboard.assistant.roles.RoleLibrary;
import de.fizkarlsruhe.ise.ontoboard.assistant.roles.RoleStore;
import de.fizkarlsruhe.ise.ontoboard.assistant.session.AssistantSession;
import de.fizkarlsruhe.ise.ontoboard.assistant.session.OntologyAccess;
import de.fizkarlsruhe.ise.ontoboard.assistant.session.Questions;
import de.fizkarlsruhe.ise.ontoboard.assistant.session.SessionKeys;
import de.fizkarlsruhe.ise.ontoboard.assistant.ui.AssistantPanel;
import de.fizkarlsruhe.ise.ontoboard.assistant.ui.SettingsPanel;
import de.fizkarlsruhe.ise.ontoboard.assistant.ui.WhatIsSentDialog;
import de.fizkarlsruhe.ise.ontoboard.model.DisplayLabels;
import de.fizkarlsruhe.ise.ontoboard.robot.Explanations;
import de.fizkarlsruhe.ise.ontoboard.robot.TermSearch;
import de.fizkarlsruhe.ise.ontoboard.sheet.TemplateDiscovery;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.FlowLayout;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import javax.swing.JButton;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTabbedPane;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import org.protege.editor.owl.model.event.EventType;
import org.protege.editor.owl.model.event.OWLModelManagerListener;
import org.protege.editor.owl.model.inference.ProtegeOWLReasonerInfo;
import org.protege.editor.owl.model.inference.ReasonerStatus;
import org.protege.editor.owl.model.selection.OWLSelectionModelListener;
import org.protege.editor.owl.ui.view.AbstractOWLViewComponent;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLEntity;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyChangeListener;
import org.semanticweb.owlapi.reasoner.OWLReasoner;
import org.semanticweb.owlapi.reasoner.OWLReasonerFactory;

/**
 * The assistant column (spec D6): the right-hand column of the OntoBoard tab, and a view any tab
 * can place from Window &gt; Views.
 *
 * <p>The only assistant class in this package, and it must stay so: {@code ShippedLayout} counts
 * every component whose class is in {@code views} as one of the tab's views, so the column's
 * panels live in {@code assistant.ui}, where they cannot hide a view that went missing.
 *
 * <p>This class is the bridge and nothing more. It keeps one session per ontology - a
 * conversation is about one ontology, and switching to another shows that one's - and hands each
 * session the active connection with its key (typed this session, from the environment, or
 * remembered only if the person ticked the box), the role, and the project's local-only switch.
 * It answers the panel's questions about the selection and the reasoner. It changes the ontology
 * in one place only: a proposal the person accepted, applied through the model manager as one
 * change list, so one Edit > Undo takes it back.
 */
public class AssistantView extends AbstractOWLViewComponent {

    private static final long serialVersionUID = 1L;

    /**
     * The window's conversations, one per ontology, which each of the window's Assistant columns
     * shows - the OntoBoard tab's and the Sheets tab's (C5, 1.159.0) - with their board previews
     * and the threads they run on. Each column kept its own until then.
     */
    private WindowSessions<AssistantSession> window;
    /** This column, as the window's conversations know it. */
    private WindowSessions.Viewer<AssistantSession> viewer;
    private AssistantPreferences preferences;
    /** Closed: what arrives later on the event thread leaves it alone. */
    private boolean disposed;
    private AssistantPanel panel;
    private SettingsPanel settings;
    private HistoryPanel history;
    private JTabbedPane tabs;
    private JPanel cards;
    /** The project's next step, shown while no model is set up (1.159.0, C6). */
    private NextStepPanel nextStep;
    /** When the no-model column works out the project's next step (1.159.0, C6; E1). */
    private final NextStepTiming nextStepTiming = new NextStepTiming();
    /** The edits this column heard: part of the project state's key (1.159.0, C6). */
    private long ontologyChanges;
    /** The project's state, one run per key, off the event thread (1.159.0, C6). */
    private final de.fizkarlsruhe.ise.ontoboard.menu.ProjectStateCache states =
            de.fizkarlsruhe.ise.ontoboard.menu.ProjectStateCache.offTheEventThread();
    private CardLayout cardLayout;
    private AssistantSession shown;
    private TermSearch search;
    private OWLOntology searched;
    /** This column's own registrations: closing it forgets these alone (F7, N6, 1.159.0). */
    private java.util.function.Consumer<IRI> adder;
    private AssistantSessions.Column column;

    private final OWLSelectionModelListener selectionListener = this::refresh;
    private final OWLModelManagerListener modelListener = event -> {
        if (event.isType(EventType.ACTIVE_ONTOLOGY_CHANGED)
                || event.isType(EventType.ONTOLOGY_LOADED)
                || event.isType(EventType.ONTOLOGY_RELOADED)) {
            SwingUtilities.invokeLater(this::showCurrent);
        } else if (event.isType(EventType.ONTOLOGY_SAVED)) {
            // A first save gives the ontology its project folder, and Save As may give it another:
            // the session's local-only switch and role, and Settings' role line, follow at once.
            // Settings said Protégé's preferences while Save wrote next to the ontology, and the
            // view noticed only at the next show or ontology change (1.146.0, review 1.145.0 ui-2).
            SwingUtilities.invokeLater(this::projectMayHaveChanged);
        }
    };
    /**
     * An edit only invalidates what was rendered (review #2): the chips are rendered again when
     * they are next needed, once, rather than on every selection change after it.
     */
    private final OWLOntologyChangeListener changeListener = changes -> {
        // A new ontology IRI or version IRI keeps the conversation: under the old ID, the column
        // showed it while every problem and board term went to a new one (review 1.153.0
        // reasoner-01).
        if (window != null) {
            window.follow(changes);
        }
        search = null;
        ontologyChanges++;
        // A change to the logic leaves a problem chip to be asked about again before it is sent:
        // it told the model the ontology was inconsistent after the repair too (1.151.0, asked by
        // the person). A label or a comment cannot change what the reasoner finds.
        boolean logic = false;
        for (org.semanticweb.owlapi.model.OWLOntologyChange change : changes) {
            if (change.isImportChange()
                    || change.isAxiomChange() && change.getAxiom().isLogicalAxiom()) {
                logic = true;
                break;
            }
        }
        // Each of the window's columns hears the edit and passes it on, so a conversation hears
        // it once for each column: it only forgets what it rendered and counts a change.
        if (window != null) {
            for (AssistantSession session : window.sessions()) {
                session.ontologyChanged(logic);
            }
        }
        SwingUtilities.invokeLater(this::refresh);
    };

    /** A refresh skipped while the column was hidden, done when it is shown again. */
    private boolean stale;

    /**
     * Reports to {@link ViewHealth} either way, as the board does: Protégé catches whatever this
     * throws and shows an error label instead, so the host self-test asks the register rather
     * than the screen - and a view that does not report reads as one that never built.
     */
    @Override
    protected void initialiseOWLView() {
        try {
            build();
        } catch (RuntimeException | Error broke) {
            ViewHealth.failed(getClass().getSimpleName(), broke);
            throw broke;
        }
        ViewHealth.constructed(getClass().getSimpleName());
    }

    private void build() {
        setLayout(new BorderLayout());
        preferences = AssistantPreferences.load();
        // A key kept in the operating system's store is read in the background (K1, 1.160.0):
        // once it is, the shown conversation takes it. Asked before this column first reads a
        // key, so a read that ends in between is not missed.
        preferences.whenKeysRead(() -> SwingUtilities.invokeLater(() -> {
            if (!disposed) {
                settingsChanged();
            }
        }));
        window = WindowSessions.of(getOWLEditorKit());
        viewer = new WindowSessions.Viewer<AssistantSession>() {
            @Override
            public AssistantSession shown() {
                return shown;
            }

            @Override
            public void notice(String text) {
                if (panel != null) {
                    panel.onNotice(text);
                }
            }

            @Override
            public void settingsChanged() {
                SwingUtilities.invokeLater(AssistantView.this::settingsChangedElsewhere);
            }
        };
        window.join(viewer);
        panel = new AssistantPanel(new Bridge());
        settings = new SettingsPanel(preferences, this::projectFolder, this::settingsChanged);

        cardLayout = new CardLayout();
        cards = new JPanel(cardLayout);
        cards.add(setUpFirst(), "setup");
        cards.add(panel, "chat");
        tabs = new JTabbedPane();
        tabs.addTab("Assistant", cards);
        tabs.addTab("Settings", settings);
        // The accepted changes are checked against the ontology open now (C7, 1.158.0).
        // Tests and sheet changes are checked in the project's files (1.160.0, M9, M15).
        history = new HistoryPanel(this::projectFolder,
                () -> getOWLModelManager().getActiveOntology(),
                () -> projectRootOf(fileOf(getOWLModelManager().getActiveOntology())),
                () -> sheetsFolderOf(fileOf(getOWLModelManager().getActiveOntology())));
        tabs.addTab("History", history);
        tabs.addChangeListener(event -> {
            if (tabs.getSelectedComponent() == history) {
                history.reload();
            }
        });
        add(tabs, BorderLayout.CENTER);

        addHierarchyListener(event -> {
            if ((event.getChangeFlags() & java.awt.event.HierarchyEvent.SHOWING_CHANGED) != 0
                    && isShowing() && stale) {
                refresh();
            }
        });
        getOWLWorkspace().getOWLSelectionModel().addListener(selectionListener);
        getOWLModelManager().addListener(modelListener);
        getOWLModelManager().addOntologyChangeListener(changeListener);
        adder = iri -> SwingUtilities.invokeLater(() -> {
            AssistantSession session = current();
            if (session != null) {
                session.addContext(ContextItem.term(iri, false));
                tabs.setSelectedIndex(0);
            }
        });
        AssistantSessions.register(getOWLEditorKit(), adder);
        // H4 (1.156.0): OntoBoard > Assistant reaches this column through the same registry.
        column = new AssistantSessions.Column() {
            @Override
            public void showSettings() {
                AssistantView.this.showSettings();
            }

            /** The project's task prompts, or the person's (1.159.0, Phase 2). */
            @Override
            public de.fizkarlsruhe.ise.ontoboard.assistant.tasks.TaskLibrary prompts() {
                AssistantSession now = current();
                return now == null ? de.fizkarlsruhe.ise.ontoboard.assistant.tasks.TaskLibrary.shipped() : now.prompts();
            }

            @Override
            public boolean askAboutSelected() {
                return AssistantView.this.askAboutSelected();
            }

            @Override
            public void explain(List<ContextItem> items, String question) {
                explain(items, question, null);
            }

            @Override
            public void explain(List<ContextItem> items, String question,
                    java.util.function.Consumer<de.fizkarlsruhe.ise.ontoboard.assistant.host.Asked>
                            heard) {
                // Later on the event thread: a column placed for the question registers before
                // it shows its session (N12, 1.158.0).
                SwingUtilities.invokeLater(() -> {
                    de.fizkarlsruhe.ise.ontoboard.assistant.host.Asked asked =
                            AssistantView.this.explain(items, question);
                    if (heard != null && asked != null) {
                        heard.accept(asked);
                    }
                });
            }

            /** Add to assistant context from a board in this column's tab (1.160.0, M5). */
            @Override
            public boolean addTerm(IRI iri) {
                adder.accept(iri);
                return true;
            }

            /** The Sheets tab's Undo took back a card's change (1.160.0, M36). */
            @Override
            public void takenBack(String what) {
                SwingUtilities.invokeLater(() -> {
                    AssistantSession now = current();
                    if (now != null) {
                        now.takenBackInTheSheets(what);
                    }
                });
            }

            @Override
            public void whatNext() {
                SwingUtilities.invokeLater(AssistantView.this::whatNext);
            }

            @Override
            public boolean isIn(Object container) {
                // The tab brought forward to show it (F7, N6, 1.159.0).
                return container instanceof java.awt.Component && SwingUtilities.isDescendingFrom(
                        AssistantView.this, (java.awt.Component) container);
            }

            @Override
            public void boardsChanged() {
                // A board of the window opened or closed (N6, 1.159.0): an answer drawn moves to
                // the window's board, one that came before any board opened is drawn on it, and
                // the bars offer Show on the board while there is a board. Later on the event
                // thread: a board registers while it is being built.
                SwingUtilities.invokeLater(() -> {
                    // Each column passes it on; a preview the board has not changed for does
                    // nothing the second time.
                    for (de.fizkarlsruhe.ise.ontoboard.assistant.host.BoardPreviews board
                            : window.previews()) {
                        board.boardsChanged();
                    }
                    if (panel != null) {
                        panel.boardsChanged();
                    }
                });
            }
        };
        AssistantSessions.register(getOWLEditorKit(), column);
        showCurrent();
    }

    @Override
    protected void disposeOWLView() {
        disposed = true;
        getOWLWorkspace().getOWLSelectionModel().removeListener(selectionListener);
        getOWLModelManager().removeListener(modelListener);
        getOWLModelManager().removeOntologyChangeListener(changeListener);
        // This column alone: a column in another tab stays reachable (F7, N6, 1.159.0).
        AssistantSessions.unregister(getOWLEditorKit(), column);
        AssistantSessions.unregisterAdder(getOWLEditorKit(), adder);
        if (panel != null) {
            // The conversation may go on in another of the window's columns: not in this one.
            panel.stopShowing();
        }
        if (window != null) {
            // The board's bar acts on the conversations' answers (N10): with the window's last
            // column gone they are stopped, and so is the preview; while another column shows
            // them, the board keeps it (C5, 1.159.0).
            AssistantSessions.Board board = AssistantSessions.boardOf(getOWLEditorKit());
            boolean drawn = !window.previews().isEmpty();
            if (window.leave(viewer) && board != null && drawn) {
                board.endPreview();
            }
        }
    }

    private JPanel setUpFirst() {
        JPanel empty = new JPanel(new FlowLayout(FlowLayout.CENTER, 8, 40));
        JLabel words = new JLabel("<html><div style='width:220px;text-align:center'>"
                + "The assistant needs a model: a key for a cloud model, or Ollama running on"
                + " this machine.</div></html>");
        JButton open = new JButton("Set up a model…");
        open.addActionListener(event -> tabs.setSelectedIndex(1));
        empty.add(words);
        empty.add(open);
        // C6 (1.159.0): above it, the project's next step and its button - no model needed.
        nextStep = new NextStepPanel(action -> de.fizkarlsruhe.ise.ontoboard.menu.GuideAction
                .runFor(getOWLEditorKit(), action));
        JPanel step = new JPanel(new FlowLayout(FlowLayout.CENTER, 8, 16));
        step.add(nextStep);
        JPanel column = new JPanel(new BorderLayout());
        column.add(step, BorderLayout.NORTH);
        column.add(empty, BorderLayout.CENTER);
        return column;
    }

    /**
     * The active ontology's session, made the first time it is needed; null while there is no
     * active ontology. Protégé can build a tab's views before any ontology is active - measured in
     * the host self-test, where every hierarchy view threw on that and this one did too, until
     * this returned null instead.
     */
    private AssistantSession current() {
        final OWLOntology ontology = getOWLModelManager().getActiveOntology();
        if (ontology == null) {
            return null;
        }
        // The window's conversation for it, made the first time any of the window's columns needs
        // it (C5, 1.159.0). F11 (N6, 1.159.0): an ontology removed and its file opened again has
        // the same ID and is another object; the window stops the conversation made for the
        // removed one - an Accept changed the removed object - and this one gets its own.
        AssistantSession session = window.sessionFor(ontology, () -> made(ontology));
        // The reasoner a removal is checked with is the one Protégé runs now, chosen in its
        // Reasoner menu; HermiT only when none is chosen.
        Object[] reasoner = runningReasoner();
        session.setReasoner((OWLReasonerFactory) reasoner[0], (String) reasoner[1]);
        return session;
    }

    /**
     * A conversation about this ontology, for the window (C5, 1.159.0). Nothing in it holds this
     * column, which can close while another column of the window goes on showing it: a dialog
     * opens over the window, a notice goes to the columns that show the conversation.
     */
    private AssistantSession made(final OWLOntology ontology) {
        final org.protege.editor.owl.model.OWLWorkspace workspace = getOWLWorkspace();
        final java.awt.Component parent = workspace;
        final org.protege.editor.owl.model.OWLModelManager models = getOWLModelManager();
        final org.protege.editor.owl.OWLEditorKit kit = getOWLEditorKit();
        final AssistantPreferences prefs = preferences;
        final WindowSessions<AssistantSession> store = window;
        AssistantSession session = new AssistantSession(new OntologyAccess() {
            @Override
            public OWLOntology ontology() {
                return ontology;
            }

            @Override
            public IRI selected() {
                return selectedIri(workspace);
            }

            @Override
            public File ontologyFile() {
                return fileOf(ontology);
            }
        }, store.background(), SwingUtilities::invokeLater);
        session.setConfirmer((host, tokens, subject) -> JOptionPane.showConfirmDialog(parent,
                "This sends about " + tokens + " tokens about " + subject + " to " + host
                        + ".\n\n\"What is sent\" shows the exact text. You are asked once"
                        + " for each server in this session.",
                "Send to a cloud model?", JOptionPane.YES_NO_OPTION,
                JOptionPane.QUESTION_MESSAGE) == JOptionPane.YES_OPTION);
        // Through the model manager: one Edit > Undo, and every view hears of it.
        session.setProposalApplier(changes -> models.applyChanges(changes));
        // A new term accepted is minted as the board mints it (C1, 1.158.0): the project's
        // identifier style, a range claimed first, the board's provenance stamp.
        session.setTermMinting(NewTermSteps.minting(parent, kit,
                () -> fileOf(ontology),
                de.fizkarlsruhe.ise.ontoboard.sheet.IriGenerator::editorName));
        session.setCheckExecutor(store.checker());
        final AssistantSession recorded = session;
        ConversationRecorder.attach(session, () -> ProjectFolder.of(fileOf(ontology)),
                folder -> ProjectFolder.ConversationSharing.of(
                        prefs.conversationSharing(folder.key())),
                turn -> header(ontology, recorded, turn), () -> knownKeys(prefs),
                notice -> store.say(recorded, notice), problem -> store.say(recorded, problem));
        // An answer's open changes drawn on the window's board (N10, 1.158.0) - only while
        // this session's ontology is the one the board shows.
        de.fizkarlsruhe.ise.ontoboard.assistant.host.BoardPreviews board =
                new de.fizkarlsruhe.ise.ontoboard.assistant.host.BoardPreviews(
                        () -> models.getActiveOntology() == ontology
                                ? AssistantSessions.boardOf(kit) : null,
                        new de.fizkarlsruhe.ise.ontoboard.assistant.host.BoardPreviews
                                .Decisions() {
                            @Override
                            public void accept(
                                    de.fizkarlsruhe.ise.ontoboard.assistant.proposals.Proposal
                                            proposal) {
                                recorded.accept(proposal);
                            }

                            @Override
                            public String acceptAll(
                                    de.fizkarlsruhe.ise.ontoboard.assistant.chat.Turn turn) {
                                return recorded.acceptAll(turn);
                            }

                            @Override
                            public void rejectAll(
                                    de.fizkarlsruhe.ise.ontoboard.assistant.chat.Turn turn) {
                                recorded.rejectAll(turn);
                            }

                            @Override
                            public void reject(
                                    de.fizkarlsruhe.ise.ontoboard.assistant.proposals.Proposal
                                            proposal) {
                                recorded.reject(proposal);
                            }

                            @Override
                            public String rename(
                                    de.fizkarlsruhe.ise.ontoboard.assistant.proposals.Proposal
                                            proposal, String name) {
                                return recorded.rename(proposal, name);
                            }

                            @Override
                            public boolean revise(
                                    de.fizkarlsruhe.ise.ontoboard.assistant.proposals.Proposal
                                            proposal, String request) {
                                return recorded.revise(proposal, request);
                            }
                        });
        session.addListener(board);
        store.preview(session, board);
        configure(session, ontology);
        return session;
    }

    /** The active connection with its key, the role and the project's switch. */
    private void configure(AssistantSession session, OWLOntology ontology) {
        Connection active = preferences.active();
        String key = active == null ? "" : ApiKeys.resolve(active,
                SessionKeys.get(active.getName()), System.getenv(),
                preferences.rememberedKey(active.getName())).getKey();
        session.setConnection(active, key);
        configureProject(session, ontology);
    }

    /**
     * The parts that follow the ontology's project folder: the role, the local-only switch, the
     * rules for saved conversations and provenance. Not the connection: a save re-applied it, and
     * an answer in progress stopped when another view had changed the active connection (1.147.0,
     * review 1.146.0 ui-4).
     */
    /**
     * Asks whether to open the OntoBoard Sheets tab, for a sheet card accepted with none open,
     * and opens it, selected (1.159.0, C5).
     *
     * @return whether it shows now
     */
    private static boolean offerTheSheetsTab(org.protege.editor.owl.OWLEditorKit kit, String why) {
        org.protege.editor.owl.model.OWLWorkspace workspace = kit.getOWLWorkspace();
        Object[] choices = {"Open the Sheets tab", "Cancel"};
        int chosen = javax.swing.JOptionPane.showOptionDialog(workspace, why, "OntoBoard Sheets",
                javax.swing.JOptionPane.OK_CANCEL_OPTION, javax.swing.JOptionPane.QUESTION_MESSAGE,
                null, choices, choices[0]);
        if (chosen != 0) {
            return false;
        }
        String failed = de.fizkarlsruhe.ise.ontoboard.menu.SheetEditorAction
                .showTheSheetsTab(workspace);
        if (failed != null) {
            javax.swing.JOptionPane.showMessageDialog(workspace, failed, "OntoBoard Sheets",
                    javax.swing.JOptionPane.WARNING_MESSAGE);
            return false;
        }
        return true;
    }

    private void configureProject(AssistantSession session, OWLOntology ontology) {
        // What the conversation keeps holds the window and the preferences, not this column:
        // another of the window's columns may show it after this one closed (C5, 1.159.0).
        final org.protege.editor.owl.OWLEditorKit kit = getOWLEditorKit();
        final AssistantPreferences prefs = preferences;
        ProjectFolder project = ProjectFolder.of(fileOf(ontology));
        RoleStore store = project != null ? project.roles(() -> knownKeys(prefs))
                : preferences.roles();
        // A test card writes into the project around the ontology's file (1.159.0, C4).
        session.setTestWriter(de.fizkarlsruhe.ise.ontoboard.menu.ProjectTestWriter
                .forOntologyFile(fileOf(ontology)));
        // A reuse card opens Import terms, filled in; a pattern's term, the pattern library at
        // the pattern (1.159.0, C3).
        session.setImportRunner(de.fizkarlsruhe.ise.ontoboard.assistant.session.ImportRunner
                .byPlace((candidate, method) -> de.fizkarlsruhe.ise.ontoboard.menu
                        .ImportTermsAction.openForReuse(kit, candidate.getSource(),
                                candidate.getIri(), method),
                        (candidate, method) -> de.fizkarlsruhe.ise.ontoboard.menu
                                .PatternLibraryAction.openAt(kit,
                                        candidate.getSource(), candidate.getIri())));
        // A sheet card is checked and made by the window's sheet editor; with none open, Accept
        // offers to open the Sheets tab (1.159.0, C5).
        session.setSheets(() -> de.fizkarlsruhe.ise.ontoboard.assistant.host.AssistantSessions
                .sheetsOf(kit));
        session.setSheetOpener(why -> offerTheSheetsTab(kit, why));
        // A step card runs its step as the guide's button does (1.159.0, C6).
        session.setActionRunner(action -> de.fizkarlsruhe.ise.ontoboard.menu.GuideAction
                .runFor(kit, action));
        // The task prompts, from the same place as the role (1.159.0, Phase 2).
        session.setPrompts(new de.fizkarlsruhe.ise.ontoboard.assistant.tasks.TaskLibrary(project != null ? project.tasks(() -> knownKeys(prefs))
                : preferences.tasks()));
        try {
            RoleLibrary library = new RoleLibrary(store);
            Role role = library.get(preferences.roleId());
            if (role == null) {
                role = library.get("ontology-expert");
            }
            session.setRole(role.getName(), RoleLibrary.render(role, preferences.field()));
        } catch (IOException unreadable) {
            session.setRole("Ontology expert", RoleLibrary.shipped("ontology-expert"));
        }
        session.setLocalModelsOnly(project != null && project.isLocalModelsOnly());
        if (project != null && project.isSavingConversations()) {
            // When a project is opened or Settings change, not only before the next save: a pull
            // can have removed the block or put a line after it (1.144.0, the git probe).
            try {
                project.ensureConversationRules();
            } catch (IOException notNow) {
                // The recorder says so, and saves nothing, at the next answer.
            }
        }
        session.setProvenance(preferences.isProvenance());
    }

    /** A saved conversation's header: when, which OntoBoard, which ontology, model and role. */
    private static ConversationLog.Header header(OWLOntology ontology, AssistantSession session,
            de.fizkarlsruhe.ise.ontoboard.assistant.chat.Turn turn) {
        Connection connection = session.getConnection();
        String iri = ontology.getOntologyID().getOntologyIRI().isPresent()
                ? ontology.getOntologyID().getOntologyIRI().get().toString() : null;
        String version = ontology.getOntologyID().getVersionIRI().isPresent()
                ? ontology.getOntologyID().getVersionIRI().get().toString() : null;
        return new ConversationLog.Header(turn.getStarted(), BuildInfo.version(), iri, version,
                connection == null ? "" : connection.getName(),
                connection == null ? "" : connection.getKind().getId(),
                connection == null ? "" : connection.getHost(),
                connection == null ? "" : connection.getModel(), session.getRoleName());
    }

    /**
     * Every key OntoBoard knows now or knew before in this session, so none of them is ever
     * written into the project - not after it was replaced in Settings either (1.145.0, review
     * 1.144.0 privacy-01).
     */
    private java.util.Collection<String> knownKeys() {
        return knownKeys(preferences);
    }

    private static java.util.Collection<String> knownKeys(AssistantPreferences preferences) {
        return KeyRedactor.everKnown(preferences.connections(), System.getenv(),
                preferences::rememberedKey);
    }

    /** OntoBoard &gt; Assistant &gt; Set up a model... (H4, 1.156.0): the column's Settings. */
    void showSettings() {
        if (tabs != null) {
            tabs.setSelectedIndex(1);
            settings.showTheModel();
        }
    }

    /**
     * OntoBoard &gt; Assistant &gt; Ask about the selected term... (H4, 1.156.0): the chat in
     * front, the cursor in its question box, the selected term its first chip. Before a model is
     * set up, the column's first card says how, and that is what is shown.
     */
    boolean askAboutSelected() {
        if (tabs == null || panel == null) {
            return false;
        }
        tabs.setSelectedIndex(0);
        if (preferences.active() == null) {
            return true;
        }
        return panel.askAboutSelected();
    }

    /**
     * A result handed to the assistant (N12, 1.158.0): the chat in front, the result's chips
     * added and its question asked as Send asks what is typed. Before a model is set up, the
     * column's first card says how, and the question waits in the box.
     *
     * @return what came of it (1.160.0, M26); null when nothing was asked
     */
    de.fizkarlsruhe.ise.ontoboard.assistant.host.Asked explain(List<ContextItem> items,
            String question) {
        if (tabs == null || panel == null) {
            return null;
        }
        tabs.setSelectedIndex(0);
        if (shown == null || shown != current()) {
            showCurrent();
        }
        if (shown == null) {
            panel.onNotice("Open an ontology first.");
            return null;
        }
        shown.addTogether(items);
        return panel.ask(question);
    }

    private void showCurrent() {
        if (panel == null) {
            return;
        }
        shown = current();
        if (shown != null) {
            // The project folder, and so the roles and the local-only switch, follow the
            // ontology: read here and when Settings change, not at every selection (review #2).
            configure(shown, getOWLModelManager().getActiveOntology());
        }
        panel.showSession(shown);
        settings.reload();
        if (tabs.getSelectedComponent() == history) {
            history.reload();
        }
        // Another ontology: its project's next step is worked out again (1.159.0, C6).
        nextStepTiming.again();
        refreshShown();
    }

    /**
     * After the ontology was saved, perhaps to its first or another folder: the project's parts
     * of the session, Settings, and the column's line, which named the old role and size until
     * the next refresh (1.147.0, review 1.146.0 ui-3).
     */
    private void projectMayHaveChanged() {
        if (panel == null) {
            return;
        }
        if (shown != null) {
            configureProject(shown, getOWLModelManager().getActiveOntology());
        }
        settings.projectMayHaveChanged();
        nextStepTiming.again();
        refreshShown();
    }

    /** After a selection or an edit. Skipped while the column is hidden (review #2). */
    private void refresh() {
        if (panel == null) {
            return;
        }
        if (!isShowing()) {
            stale = true;
            return;
        }
        if (shown == null && getOWLModelManager().getActiveOntology() != null) {
            // An ontology became active after the view was built.
            showCurrent();
            return;
        }
        refreshShown();
    }

    private void refreshShown() {
        stale = false;
        boolean setup = preferences.active() == null;
        cardLayout.show(cards, setup ? "setup" : "chat");
        // C6 (1.159.0): with no model, the project's next step - worked out when the card comes
        // up, another ontology is shown or the ontology is saved, not at every edit; and only
        // while the column shows (E1, M4): hidden, it waits until the column comes back.
        if (nextStepTiming.due(setup, isShowing())) {
            refreshNextStep();
        } else if (nextStepTiming.owed()) {
            stale = true;
        }
        panel.refresh();
    }

    /**
     * What next? (1.159.0, C6): the project's state worked out off the event thread, then asked
     * about with it as a chip, the assistant wording the step and offering its cards. With no
     * model set up, the column shows the step and its button instead.
     */
    void whatNext() {
        if (tabs == null || panel == null) {
            return;
        }
        tabs.setSelectedIndex(0);
        if (preferences.active() == null) {
            nextStepTiming.again();
            refreshShown();
            return;
        }
        OWLOntology ontology = getOWLModelManager().getActiveOntology();
        if (ontology == null || fileOf(ontology) == null) {
            panel.onNotice("What next? is worked out from the ontology's file and its project:"
                    + " save the ontology first.");
            return;
        }
        panel.onNotice("Working out what comes next\u2026");
        // E1 (M2): worked out for this ontology, it is asked about only while this one is shown.
        withState(NextStepTiming.<de.fizkarlsruhe.ise.ontoboard.menu.ProjectState>onlyFor(
                () -> getOWLModelManager().getActiveOntology(), ontology, state -> {
                    if (state == null) {
                        // 1.160.0, M20: said, never "Working out what comes next..." for good.
                        String why = states.failure();
                        panel.onNotice("What next? could not be worked out"
                                + (why == null ? "" : ": " + why) + ". Ask again after the next"
                                + " change; Protégé's log has the details.");
                        return;
                    }
                    panel.onNotice(" ");
                    AssistantSession now = current();
                    // 1.160.0, M37: with the tests this conversation's cards wrote that are
                    // gone, read now.
                    explain(de.fizkarlsruhe.ise.ontoboard.menu.WhatNext.chips(state,
                            now == null ? java.util.Collections.<String>emptyList()
                                    : now.testsGone()),
                            Questions.whatNext(now == null
                                    ? de.fizkarlsruhe.ise.ontoboard.assistant.tasks
                                            .TaskLibrary.shipped() : now.prompts()));
                }, () -> panel.onNotice("Another ontology is shown now: What next? asks about"
                        + " it when you choose it again.")));
    }

    /** The no-model column's next step (1.159.0, C6), worked out off the event thread. */
    private void refreshNextStep() {
        if (nextStep == null) {
            return;
        }
        // E1 (M2): a step worked out for one ontology never lands beside another.
        withState(NextStepTiming.<de.fizkarlsruhe.ise.ontoboard.menu.ProjectState>onlyFor(
                () -> getOWLModelManager().getActiveOntology(),
                getOWLModelManager().getActiveOntology(),
                state -> nextStep.show(state != null
                        ? de.fizkarlsruhe.ise.ontoboard.menu.WhatNext.offered(state.next())
                        : notWorkedOut())));
    }

    /**
     * The column's step when the state could not be worked out for a saved ontology (1.160.0,
     * M20): why, and no button; none for an ontology with no file, which has no state.
     */
    private de.fizkarlsruhe.ise.ontoboard.assistant.proposals.ProposedStep notWorkedOut() {
        String why = states.failure();
        if (why == null || fileOf(getOWLModelManager().getActiveOntology()) == null) {
            return null;
        }
        return de.fizkarlsruhe.ise.ontoboard.assistant.proposals.ProposedStep.offered("unread",
                "What next? could not be worked out", why + ". It is worked out again after"
                        + " the next change; Protégé's log has the details.", null, null);
    }

    /**
     * The project's state, worked out off the event thread and handed to {@code then} on it
     * (1.159.0, C6). What lives in this window - the imports not made, the open sheets'
     * findings, the last Build and Release - is read here first. Null for an ontology with no
     * file yet.
     */
    private void withState(
            java.util.function.Consumer<de.fizkarlsruhe.ise.ontoboard.menu.ProjectState> then) {
        OWLOntology ontology = getOWLModelManager().getActiveOntology();
        File editFile = ontology == null ? null : fileOf(ontology);
        if (editFile == null) {
            then.accept(null);
            return;
        }
        final de.fizkarlsruhe.ise.ontoboard.menu.ProjectStates.Inputs in =
                new de.fizkarlsruhe.ise.ontoboard.menu.ProjectStates.Inputs(editFile, ontology);
        File root = de.fizkarlsruhe.ise.ontoboard.menu.ReleaseAction.projectRootOf(editFile);
        de.fizkarlsruhe.ise.ontoboard.menu.RunRecords records =
                de.fizkarlsruhe.ise.ontoboard.menu.RunRecords.forThisPerson();
        in.lastBuild = records.last(root, de.fizkarlsruhe.ise.ontoboard.menu.RunRecords.Run.BUILD);
        in.lastRelease = records.last(root,
                de.fizkarlsruhe.ise.ontoboard.menu.RunRecords.Run.RELEASE);
        AssistantSession session = current();
        if (session != null) {
            in.importsNotMade = session.importsNotMade();
        }
        // 1.160.0, M21: a save without edits asks no test again.
        in.questionsKey = de.fizkarlsruhe.ise.ontoboard.menu.ProjectStateCache.questionsKeyOf(
                editFile, ontology, ontologyChanges);
        in.answers = states.answers();
        de.fizkarlsruhe.ise.ontoboard.assistant.session.SheetEditing sheets =
                AssistantSessions.sheetsOf(getOWLEditorKit());
        if (sheets != null) {
            in.sheetFindings = sheets.findingsBySheet();
        } else {
            // 1.160.0, F3: until the Sheets tab is shown no editor holds the sheets; their
            // findings are read from the files, off this thread, and the files key the state.
            in.sheetFolder = de.fizkarlsruhe.ise.ontoboard.sheet.SheetFolderFindings.folderOf(
                    editFile);
        }
        Object key = de.fizkarlsruhe.ise.ontoboard.menu.ProjectStateCache.keyOf(editFile,
                ontologyChanges, in.importsNotMade, in.sheetFindings, timeOf(in.lastBuild),
                timeOf(in.lastRelease),
                de.fizkarlsruhe.ise.ontoboard.menu.ProjectStateCache.filesKeyOf(in.sheetFolder));
        states.get(key, () -> de.fizkarlsruhe.ise.ontoboard.menu.ProjectStates.of(in), then);
    }

    private static long timeOf(de.fizkarlsruhe.ise.ontoboard.menu.ProjectState.LastRun run) {
        return run == null ? 0L : run.getTime();
    }

    /**
     * Settings changed. The shown session takes the new connection, role and switches; an
     * answer in flight is stopped only when its connection changed (setConnection decides), so
     * ticking "Save conversations" or provenance never cuts an answer off (1.138.0).
     */
    private void settingsChanged() {
        if (shown != null) {
            configure(shown, getOWLModelManager().getActiveOntology());
        }
        refreshShown();
        // The window's other columns show the same conversations, under the same preferences.
        if (window != null) {
            window.settingsChanged(viewer);
        }
    }

    /**
     * Settings changed in another of the window's columns (C5, 1.159.0): this column's Settings
     * and its card follow - a model set up in the Sheets tab, and the OntoBoard tab's column no
     * longer says the assistant needs one. Refreshed now if it is showing, else when it is shown.
     */
    private void settingsChangedElsewhere() {
        if (panel == null) {
            return;
        }
        settings.reload();
        refresh();
    }

    private ProjectFolder projectFolder() {
        return ProjectFolder.of(fileOf(getOWLModelManager().getActiveOntology()));
    }

    /** The project around an ontology's file, whose src/sparql holds its tests; null for none. */
    private static File projectRootOf(File ontologyFile) {
        return ontologyFile == null ? null
                : de.fizkarlsruhe.ise.ontoboard.menu.ProjectTestWriter.projectRootOf(ontologyFile);
    }

    /** The folder of the sheets the Sheets tab would open for an ontology's file; null for none. */
    private static File sheetsFolderOf(File ontologyFile) {
        if (ontologyFile == null) {
            return null;
        }
        TemplateDiscovery.Candidate chosen = TemplateDiscovery.of(ontologyFile).getChosen();
        return chosen == null || !chosen.exists() ? null : chosen.getFolder();
    }

    private static File fileOf(OWLOntology ontology) {
        if (ontology == null) {
            return null;
        }
        try {
            IRI document = ontology.getOWLOntologyManager().getOntologyDocumentIRI(ontology);
            return document == null ? null : TemplateDiscovery.fileOf(document.toURI());
        } catch (RuntimeException notSaved) {
            return null;
        }
    }

    private IRI selectedIri() {
        return selectedIri(getOWLWorkspace());
    }

    private static IRI selectedIri(org.protege.editor.owl.model.OWLWorkspace workspace) {
        OWLEntity selected = workspace.getOWLSelectionModel().getSelectedEntity();
        return selected == null ? null : selected.getIRI();
    }

    /**
     * The reasoner chosen in Protégé's Reasoner menu, or HermiT, named, when none is chosen -
     * decided by the reasoner chosen, not by the name of the one running, which is Protégé's
     * null reasoner until one is started ({@link ProblemReasoner}).
     */
    private Object[] runningReasoner() {
        ProtegeOWLReasonerInfo chosen;
        try {
            chosen = getOWLModelManager().getOWLReasonerManager().getCurrentReasonerFactory();
        } catch (RuntimeException | LinkageError unavailable) {
            chosen = null;
        }
        return de.fizkarlsruhe.ise.ontoboard.assistant.host.ProblemReasoner.of(chosen);
    }

    /** Runs the reasoner off the event thread, then adds the problem and asks about it. */
    private void explainProblem() {
        final OWLOntology ontology = getOWLModelManager().getActiveOntology();
        final AssistantSession session = current();
        if (ontology == null || session == null) {
            panel.onNotice("Open an ontology first.");
            return;
        }
        final Object[] reasoner = runningReasoner();
        // On the status line, with Stop beside it, which ends the reasoning; and within a limit
        // (1.160.0, M1): it ran with neither.
        final de.fizkarlsruhe.ise.ontoboard.reason.BoundedReasoning bound =
                session.startReasoning("Running " + reasoner[1] + "…");
        new SwingWorker<Explanations.Result, Void>() {
            @Override
            protected Explanations.Result doInBackground() {
                return Problems.diagnose(ontology, (OWLReasonerFactory) reasoner[0], bound);
            }

            @Override
            protected void done() {
                session.reasoned(bound, " ");
                if (bound.isCancelled()) {
                    // Stop said so, on the status line.
                    return;
                }
                Explanations.Result result;
                try {
                    result = get();
                } catch (Exception failed) {
                    panel.onNotice("The reasoner could not explain it: " + cause(failed));
                    return;
                }
                panel.onNotice(" ");
                // A chip the reasoner no longer bears out goes now, not only at the next
                // question (1.151.0, asked by the person) - a class's too while another class is
                // still unsatisfiable (review 1.153.0 reasoner-02).
                for (ContextItem item : Problems.noLongerFound(session.context(), result)) {
                    session.removeContext(item);
                }
                if (!result.isConsistent()) {
                    session.addContext(Problems.inconsistency(ontology, result,
                            (String) reasoner[1]));
                    session.send(Questions.whyInconsistent(session.prompts()));
                } else if (result.getUnsatisfiable().isEmpty()) {
                    panel.onNotice("The reasoner finds no problem: the ontology is consistent and"
                            + " every class is satisfiable.");
                } else {
                    // Each with its class: chosen by its label, of two classes labelled alike
                    // the satisfiable one could be explained (review 1.153.0 reasoner-03).
                    List<Problems.Unsatisfiable> choices = Problems.choices(result);
                    Object chosen = choices.isEmpty() ? null : JOptionPane.showInputDialog(
                            AssistantView.this, "These classes can have no instances. Which one"
                                    + " should the assistant explain?",
                            "Explain the reasoner problem", JOptionPane.QUESTION_MESSAGE, null,
                            choices.toArray(), choices.get(0));
                    OWLClass cls = chosen instanceof Problems.Unsatisfiable
                            ? ontology.getOWLOntologyManager().getOWLDataFactory().getOWLClass(
                                    ((Problems.Unsatisfiable) chosen).getIri())
                            : null;
                    if (cls != null) {
                        explainClass(ontology, reasoner, cls, session);
                    }
                }
            }
        }.execute();
    }

    private void explainClass(final OWLOntology ontology, final Object[] reasoner,
            final OWLClass cls, final AssistantSession session) {
        final String label = DisplayLabels.forEntity(ontology, cls);
        final de.fizkarlsruhe.ise.ontoboard.reason.BoundedReasoning bound =
                session.startReasoning("Explaining why " + label + " is unsatisfiable…");
        new SwingWorker<ContextItem, Void>() {
            @Override
            protected ContextItem doInBackground() {
                // Asked first: "Why is this unsatisfiable?" shows from Protégé's last
                // classification, and the question was sent whatever the reasoner found now
                // (1.151.0, asked by the person).
                return Problems.now(ontology, (OWLReasonerFactory) reasoner[0], cls.getIRI(),
                        (String) reasoner[1], bound);
            }

            @Override
            protected void done() {
                session.reasoned(bound, " ");
                if (bound.isCancelled()) {
                    return;
                }
                ContextItem found;
                try {
                    found = get();
                } catch (Exception failed) {
                    panel.onNotice("The reasoner could not explain it: " + cause(failed));
                    return;
                }
                if (found == null) {
                    panel.onNotice(reasoner[1] + " finds " + label + " satisfiable now: there is"
                            + " nothing to explain.");
                    return;
                }
                panel.onNotice(" ");
                session.addContext(found);
                // Inconsistent now: every class is unsatisfiable, and the inconsistency is what
                // there is to explain.
                session.send(found.getSubject() == null
                        ? Questions.whyInconsistent(session.prompts())
                        : Questions.whyUnsatisfiable(session.prompts(), label));
            }
        }.execute();
    }

    private static String cause(Exception failed) {
        Throwable cause = failed.getCause() == null ? failed : failed.getCause();
        return cause.getMessage() == null ? cause.getClass().getSimpleName() : cause.getMessage();
    }

    /** What the panel asks of Protégé. */
    private final class Bridge implements AssistantPanel.Host {

        private OWLOntology ontology() {
            return getOWLModelManager().getActiveOntology();
        }

        @Override
        public List<TermLine> lines() {
            IRI selected = selectedIri();
            return selected == null || ontology() == null ? Collections.<TermLine>emptyList()
                    : TermLines.of(ontology(), selected);
        }

        @Override
        public String termTitle() {
            if (ontology() == null) {
                return "No ontology is open";
            }
            IRI selected = selectedIri();
            return selected == null ? "Nothing selected"
                    : ContextBuilder.titleOf(ontology(), ContextItem.term(selected, true));
        }

        @Override
        public boolean selectedIsUnsatisfiable() {
            OWLEntity selected = getOWLWorkspace().getOWLSelectionModel().getSelectedEntity();
            if (!(selected instanceof OWLClass)) {
                return false;
            }
            try {
                // Only a classified reasoner is asked: asking one that is not would start a
                // classification on the event thread.
                if (getOWLModelManager().getOWLReasonerManager().getReasonerStatus()
                        != ReasonerStatus.INITIALIZED) {
                    return false;
                }
                OWLReasoner reasoner = getOWLModelManager().getReasoner();
                return reasoner != null && reasoner.getUnsatisfiableClasses()
                        .contains((OWLClass) selected);
            } catch (RuntimeException | LinkageError unavailable) {
                return false;
            }
        }

        @Override
        public void explainSelected() {
            OWLEntity selected = getOWLWorkspace().getOWLSelectionModel().getSelectedEntity();
            AssistantSession session = current();
            if (selected instanceof OWLClass && session != null) {
                explainClass(ontology(), runningReasoner(), (OWLClass) selected, session);
            }
        }

        @Override
        public void explainProblem() {
            AssistantView.this.explainProblem();
        }

        @Override
        public List<AssistantPanel.Candidate> complete(String prefix) {
            OWLOntology ontology = ontology();
            if (ontology == null) {
                return Collections.emptyList();
            }
            if (search == null || searched != ontology) {
                search = TermSearch.of(ontology);
                searched = ontology;
            }
            List<AssistantPanel.Candidate> candidates = new ArrayList<AssistantPanel.Candidate>();
            for (TermSearch.Term term : search.find(prefix, 12, false)) {
                String label = term.getLabel() == null || term.getLabel().isEmpty()
                        ? term.getShortIri() : term.getLabel();
                candidates.add(new AssistantPanel.Candidate(IRI.create(term.getIri()), label,
                        term.getKind()));
            }
            return candidates;
        }

        @Override
        public IRI selectedIri() {
            return AssistantView.this.selectedIri();
        }

        @Override
        public void openSettings() {
            showSettings();
        }

        @Override
        public boolean hasBoard() {
            return AssistantSessions.boardOf(getOWLEditorKit()) != null;
        }

        /**
         * The project's competency questions, their states computed off the event thread - each
         * test is a query - then asked about with them as a chip (1.159.0, C4).
         */
        @Override
        public void explainQuestions() {
            final OWLOntology ontology = ontology();
            final java.io.File root = ontology == null ? null
                    : de.fizkarlsruhe.ise.ontoboard.menu.ProjectTestWriter.projectRootOf(
                            fileOf(ontology));
            if (root == null) {
                panel.onNotice("Competency questions are a project's: its tests in src/sparql"
                        + " and its requirements table. This ontology is in no project.");
                return;
            }
            panel.onNotice("Asking the project's questions of the ontology…");
            new javax.swing.SwingWorker<List<de.fizkarlsruhe.ise.ontoboard.assistant.questions
                    .Question>, Void>() {
                @Override
                protected List<de.fizkarlsruhe.ise.ontoboard.assistant.questions.Question>
                        doInBackground() {
                    return de.fizkarlsruhe.ise.ontoboard.assistant.questions.ProjectQuestions
                            .of(root, ontology);
                }

                @Override
                protected void done() {
                    List<de.fizkarlsruhe.ise.ontoboard.assistant.questions.Question> found;
                    try {
                        found = get();
                    } catch (Exception failed) {
                        panel.onNotice("The questions could not be asked: " + failed.getMessage());
                        return;
                    }
                    panel.onNotice(" ");
                    if (found.isEmpty()) {
                        panel.onNotice(de.fizkarlsruhe.ise.ontoboard.assistant.questions
                                .ProjectQuestions.describe(found));
                        return;
                    }
                    AssistantSession now = current();
                    explain(java.util.Collections.singletonList(
                            de.fizkarlsruhe.ise.ontoboard.assistant.questions.ProjectQuestions
                                    .chip(found)),
                            Questions.explainQuestions(now == null
                                    ? de.fizkarlsruhe.ise.ontoboard.assistant.tasks.TaskLibrary
                                            .shipped() : now.prompts()));
                }
            }.execute();
        }

        @Override
        public void whatNext() {
            AssistantView.this.whatNext();
        }

        @Override
        public String showOnBoard(de.fizkarlsruhe.ise.ontoboard.assistant.chat.Turn turn) {
            de.fizkarlsruhe.ise.ontoboard.assistant.host.BoardPreviews board =
                    window.previewOf(shown);
            return board == null ? "No board is open in this window." : board.show(turn);
        }

        @Override
        public String destination() {
            Connection connection = shown == null ? null : shown.getConnection();
            return connection == null ? "No model set up"
                    : connection.getName() + " · " + connection.getHost() + " ("
                            + connection.describeWhere() + ")";
        }

        @Override
        public String titleOf(ContextItem item) {
            return ontology() == null ? item.getTitle() : ContextBuilder.titleOf(ontology(), item);
        }

        @Override
        public int sizeOf(ContextItem item) {
            // From the session's cache: rendered once per version of the ontology (review #2).
            return shown == null ? 0 : shown.sizeOf(item);
        }

        @Override
        public void saveConversation() {
            if (shown == null || shown.turns().isEmpty()) {
                panel.onNotice("There is no conversation to save yet.");
                return;
            }
            JFileChooser chooser = new JFileChooser();
            chooser.setSelectedFile(new File("assistant-conversation.md"));
            if (chooser.showSaveDialog(AssistantView.this) != JFileChooser.APPROVE_OPTION) {
                return;
            }
            String title = ContextBuilder.header(ontology()).replaceFirst("^Ontology: ", "");
            // Wherever it is saved, a key is not: a file chosen here may be in a repository too.
            String markdown = KeyRedactor.redact(MarkdownExport.of(title, shown.getConnection(),
                    shown.getRoleName(), shown.turns()), knownKeys());
            try {
                Files.write(chooser.getSelectedFile().toPath(),
                        markdown.getBytes(StandardCharsets.UTF_8));
            } catch (IOException cannotWrite) {
                panel.onNotice("Could not save: " + cannotWrite.getMessage());
            }
        }

        @Override
        public void showWhatIsSent(String draft) {
            if (shown == null || shown.getConnection() == null) {
                panel.onNotice("Set up a model in the Settings tab first.");
                return;
            }
            String message = draft == null || draft.trim().isEmpty()
                    ? "(your next message)" : draft.trim();
            // Under the task prompt that made it, if a task's question waits in the box (1.159.0).
            WhatIsSentDialog.show(AssistantView.this, de.fizkarlsruhe.ise.ontoboard.assistant.tasks.TaskUses.headed(message,
                    shown.preview(message).describe(shown.getConnection())));
        }
    }
}

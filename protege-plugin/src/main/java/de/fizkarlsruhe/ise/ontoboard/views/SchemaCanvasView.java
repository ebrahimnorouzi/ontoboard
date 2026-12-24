package de.fizkarlsruhe.ise.ontoboard.views;

import com.mxgraph.swing.mxGraphOutline;
import com.mxgraph.util.mxEvent;
import com.mxgraph.util.mxEventSource.mxIEventListener;
import de.fizkarlsruhe.ise.ontoboard.ProtegeWarmUp;
import de.fizkarlsruhe.ise.ontoboard.axiom.AxiomRemoval;
import de.fizkarlsruhe.ise.ontoboard.axiom.DrawnEdge;
import de.fizkarlsruhe.ise.ontoboard.axiom.HierarchyAxioms;
import de.fizkarlsruhe.ise.ontoboard.axiom.EdgeAxioms;
import de.fizkarlsruhe.ise.ontoboard.axiom.EntityFactory;
import de.fizkarlsruhe.ise.ontoboard.axiom.RelationDialog;
import de.fizkarlsruhe.ise.ontoboard.axiom.TermChoices;
import de.fizkarlsruhe.ise.ontoboard.axiom.TermChooserPanel;
import de.fizkarlsruhe.ise.ontoboard.canvas.BoardLook;
import de.fizkarlsruhe.ise.ontoboard.canvas.CanvasExport;
import de.fizkarlsruhe.ise.ontoboard.canvas.CanvasGesture;
import de.fizkarlsruhe.ise.ontoboard.canvas.CanvasIcons;
import de.fizkarlsruhe.ise.ontoboard.canvas.CanvasLayouts;
import de.fizkarlsruhe.ise.ontoboard.canvas.CanvasMembership;
import de.fizkarlsruhe.ise.ontoboard.canvas.CanvasPan;
import de.fizkarlsruhe.ise.ontoboard.canvas.CanvasSearch;
import de.fizkarlsruhe.ise.ontoboard.canvas.CanvasZoom;
import de.fizkarlsruhe.ise.ontoboard.canvas.CollaborativeGraphComponent;
import de.fizkarlsruhe.ise.ontoboard.canvas.LegendPanel;
import de.fizkarlsruhe.ise.ontoboard.canvas.PrefixColours;
import de.fizkarlsruhe.ise.ontoboard.canvas.SchemaGraph;
import de.fizkarlsruhe.ise.ontoboard.canvas.SelectionBridge;
import de.fizkarlsruhe.ise.ontoboard.canvas.NoteToEditorNote;
import de.fizkarlsruhe.ise.ontoboard.canvas.StartPanel;
import de.fizkarlsruhe.ise.ontoboard.canvas.BoardScroll;
import de.fizkarlsruhe.ise.ontoboard.canvas.WheelGesture;
import de.fizkarlsruhe.ise.ontoboard.collab.BoardId;
import de.fizkarlsruhe.ise.ontoboard.collab.CollabDialog;
import de.fizkarlsruhe.ise.ontoboard.collab.CollabSession;
import de.fizkarlsruhe.ise.ontoboard.collab.CollabSettings;
import de.fizkarlsruhe.ise.ontoboard.collab.OperationMapper;
import de.fizkarlsruhe.ise.ontoboard.collab.PeerGeometry;
import de.fizkarlsruhe.ise.ontoboard.layout.BoardHistory;
import de.fizkarlsruhe.ise.ontoboard.layout.CanvasLayout;
import de.fizkarlsruhe.ise.ontoboard.layout.CanvasLayoutStore;
import de.fizkarlsruhe.ise.ontoboard.model.CanvasEdge;
import de.fizkarlsruhe.ise.ontoboard.model.DisplayLabels;
import de.fizkarlsruhe.ise.ontoboard.model.OntologyProjection;
import de.fizkarlsruhe.ise.ontoboard.model.CanvasNode;
import de.fizkarlsruhe.ise.ontoboard.model.Projection;
import de.fizkarlsruhe.ise.ontoboard.model.PropertyEdgeId;
import de.fizkarlsruhe.ise.ontoboard.prov.EditorNotes;
import de.fizkarlsruhe.ise.ontoboard.prov.EditWatcher;
import de.fizkarlsruhe.ise.ontoboard.prov.Provenance;
import de.fizkarlsruhe.ise.ontoboard.prov.ProvenanceSettings;
import de.fizkarlsruhe.ise.ontoboard.reason.InferredEdges;
import de.fizkarlsruhe.ise.ontoboard.reason.ProfileCheck;
import de.fizkarlsruhe.ise.ontoboard.odk.IdRanges;
import de.fizkarlsruhe.ise.ontoboard.odk.TermMinter;
import de.fizkarlsruhe.ise.ontoboard.odk.OdkProjectLoader;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Point;
import java.awt.dnd.DropTarget;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFileChooser;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JToolBar;
import javax.swing.Timer;
import javax.swing.TransferHandler;
import org.protege.editor.owl.model.event.EventType;
import org.protege.editor.owl.model.event.OWLModelManagerListener;
import org.protege.editor.owl.model.selection.OWLSelectionModelListener;
import org.protege.editor.owl.ui.transfer.OWLObjectDataFlavor;
import org.protege.editor.owl.ui.view.AbstractOWLViewComponent;
import org.semanticweb.owlapi.model.AddAxiom;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLEntity;
import org.semanticweb.owlapi.model.OWLObjectProperty;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLOntology;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.semanticweb.owlapi.model.OWLOntologyChange;
import org.semanticweb.owlapi.model.OWLOntologyChangeListener;

public class SchemaCanvasView extends AbstractOWLViewComponent {

    private static final Logger LOGGER =
            LoggerFactory.getLogger(SchemaCanvasView.class);

    private SchemaGraph graph;
    private CollaborativeGraphComponent graphComponent;
    private JPanel centre;
    private CardLayout cards;
    private CanvasLayout layout = new CanvasLayout();
    private CanvasMembership membership;
    /**
     * The file whose sidecar {@link #layout} currently reflects. Recorded whenever
     * {@link #layout} is (re)loaded, and deliberately NOT recomputed from
     * {@code getOWLModelManager().getActiveOntology()} at save time - see
     * {@link #switchToActiveOntology()} for why that distinction matters.
     */
    private File currentOntologyFile;

    /**
     * Where the board's arrangement may be written, or null when it may not.
     *
     * <p>Separate from {@link #currentOntologyFile} because that field answers a different
     * question - which project the open ontology belongs to - and the two were one field. Refusing
     * to write a sidecar therefore also switched off ID-range minting and provenance for the rest
     * of the session: {@code TermMinter.forOntologyFile(null, ...)} falls back to naming from the
     * typed text, so "New class here..." in an ODK project silently minted
     * {@code ontologyIri#TypedName} instead of an identifier from the editor's own block - outside
     * the project's scheme, permanently, which is what the ID ranges exist to prevent.
     *
     * <p>Nulling a field to protect a file must not change what the identifiers mean.
     */
    private File layoutFile;
    private OWLOntologyChangeListener changeListener;
    private OWLModelManagerListener modelManagerListener;
    /** The last peer-mismatch warning shown, so it is not repeated on every cursor move. */
    private String lastPeerOntologyWarning;
    /**
     * Whether an anonymous class expression gets a node of its own.
     *
     * <p>On by default, because off is a diagram that silently omits a third of what the
     * ontology says - 39 of MWO 3.0.1's 116 restriction occurrences were undrawable before
     * there was a node to point at. Measured cost of having it on, over the whole of MWO with
     * every term on the board: 524 nodes and 525 edges become 553 and 652, and a render goes
     * from 70ms to 123ms. The switch is there because a reader who wants the plain class
     * hierarchy should be able to have it, not because the cost demands one.
     */
    private boolean showExpressions = false;

    /** Where that choice is remembered, so it survives a restart. */
    static final String EXPRESSIONS_PREFERENCE = "ontoboard.canvas.expressions";

    /**
     * How many terms a board shows before it stops: the ontology's own first, then what it
     * imports. A board is drawn again after every edit, and beyond this the drawing is what the
     * user waits on. The two published ontologies measured hold 399 and 660.
     */
    static final int EVERYTHING_LIMIT = 1500;

    /** Layer switches, by preference key: whether that kind of term is drawn. */
    static final String SHOW_OBJECT_PROPERTIES = "ontoboard.canvas.show.objectProperties";
    static final String SHOW_DATA_PROPERTIES = "ontoboard.canvas.show.dataProperties";
    static final String SHOW_INDIVIDUALS = "ontoboard.canvas.show.individuals";
    static final String SHOW_IMPORTED = "ontoboard.canvas.show.imported";
    static final String SHOW_RULES = "ontoboard.canvas.show.rules";
    static final String FOCUS_PREFERENCE = "ontoboard.canvas.focus";

    /**
     * Where a person's own board look is kept (1.155.0): what it changes of the defaults, a key
     * and its value to a line - see {@link BoardLook#format}. A project's is in the board's
     * sidecar, over it; whether properties are rows or boxes is one of its settings.
     */
    static final String LOOK_PREFERENCE = "ontoboard.board.look";

    /**
     * Where a person's pointing device is kept (1.159.0, N11): Auto, Mouse or Trackpad, by its
     * name - see {@link WheelGesture.Device}. Theirs alone, whichever look is edited.
     */
    static final String POINTER_PREFERENCE = "ontoboard.board.pointer";

    /** The pointing device, read once from the preferences and kept in step by Board settings. */
    private static volatile WheelGesture.Device pointingDevice;

    /** Whether a UML-like board draws, as boxes, the open ontology's own properties it shows nowhere else. */
    static final String SHOW_UNUSED_PROPERTIES = "ontoboard.canvas.show.unusedProperties";

    /** Whether selecting a term brings it and its neighbours forward and fades the rest. */
    private boolean focusOnSelection = true;

    private javax.swing.JToggleButton focusButton;

    /**
     * An edit arrived while the board was not on screen. The board used to be drawn again after
     * every edit anywhere in Protege, shown or not - on a board of 660 terms, half a second per
     * keystroke in the class hierarchy for a picture nobody was looking at.
     */
    private boolean stale;

    /** Several change events from one edit are one drawing. */
    private Timer refreshTimer;

    /**
     * When not null, the board shows only these terms: the selection the reader isolated and
     * everything an edge joins it to. Not saved - a way of reading, not a change to the board.
     */
    private java.util.Set<String> isolated;

    /** How many terms each folded class holds out of sight, for its label. */
    private final java.util.Map<String, Integer> folded = new java.util.HashMap<String, Integer>();

    private SelectionBridge selectionBridge;
    private OWLSelectionModelListener selectionListener;
    /**
     * Debounces the sidecar save that follows a drag. {@code mxEvent.CELLS_MOVED} fires
     * repeatedly while the mouse moves, and writing the sidecar on every one of those events
     * would be wasteful, so {@link #positionSaveTimer} is restarted on each event and only
     * the last one in a burst - after ~800ms of quiet, mirroring the retired web app's
     * debounce - actually reaches disk. {@code capturePositions()} itself still runs
     * synchronously on every event since copying live geometry into {@link #layout} is
     * cheap; only the disk write is deferred.
     */
    private Timer positionSaveTimer;
    private mxIEventListener cellsMovedListener;
    /**
     * Whether the reasoner's conclusions are drawn alongside the asserted axioms. Off by default:
     * reasoning costs time on a large ontology, and a diagram should show what the ontology says
     * until someone asks what it means.
     */
    private boolean showInferences;
    private javax.swing.JToggleButton inferencesButton;

    /** What the board last drew, for an export that works from the model. */
    private Projection lastProjection;

    /**
     * An answer's open changes, drawn dashed over the board with a bar saying what they are, until
     * they are accepted, rejected or hidden (N10, 1.158.0). Never in the board's membership, which
     * is saved: a proposed class has no IRI until it is accepted. Once accepted, the boxes of its
     * changes stay where it drew them, members of the board, and the board is saved (N11).
     */
    private final BoardAssistantLink link = new BoardAssistantLink(new LinkHost());
    private final ProposalOnTheBoard proposalOnTheBoard = link.proposal();

    /** What the board's side of the assistant needs of the view (F13, N6, 1.159.0). */
    private final class LinkHost implements BoardAssistantLink.Host {
        @Override
        public OWLOntology activeOntology() {
            return getOWLModelManager().getActiveOntology();
        }

        @Override
        public SchemaGraph graph() {
            return graph;
        }

        @Override
        public CanvasLayout layout() {
            return layout;
        }

        @Override
        public java.util.Collection<String> broughtAlongBy(OWLOntology ontology) {
            return SchemaCanvasView.this.broughtAlongBy(ontology);
        }

        @Override
        public void redrawSoon() {
            refreshSoon();
        }

        @Override
        public void whenFree(Runnable then) {
            ((CollaborativeGraphComponent) graphComponent).whenFree(then);
        }

        @Override
        public void remember(String what, CanvasLayout before) {
            rememberBoard(what, before);
        }

        @Override
        public void save() {
            saveLayoutTo(layoutFile);
        }

        @Override
        public java.util.Set<String> isolated() {
            return isolated;
        }

        @Override
        public void membersChanged() {
            sayTheCountAgain();
        }
    }

    /** How the window's assistant reaches this board while the view is open (N10). */
    private de.fizkarlsruhe.ise.ontoboard.assistant.host.AssistantSessions.Board assistantBoard;

    /** The two halves of the gesture mode, in a button group so exactly one is on. */
    private javax.swing.JToggleButton panButton;
    private javax.swing.JToggleButton selectButton;

    /**
     * The Find box, and what it last found.
     *
     * <p>The projection is kept because search asks a question only the drawn board can answer -
     * "which of these is on screen" - and rebuilding it per keystroke would re-walk the ontology on
     * every letter typed. {@code termsToFind} is the wider index, built on the first search that
     * finds nothing on the board and dropped when the ontology changes in a way that changes the
     * answer to "is this term in the ontology at all" - see {@link TermsToFind}.
     */
    private javax.swing.JTextField searchField;
    private javax.swing.JLabel searchCount;
    private Projection rendered;
    private List<CanvasNode> searchMatches = Collections.emptyList();
    private int searchCursor;

    /**
     * Whether Enter was pressed since the query last changed. Typing has already gone to the best
     * match, so the first Enter confirms it rather than skipping it (1.135.1).
     */
    private boolean searchStepped;
    private final TermsToFind termsToFind = new TermsToFind(ontology -> OntologyProjection
            .everyTermWorthShowing(ontology, org.semanticweb.owlapi.model.parameters.Imports.INCLUDED));

    /** The zoom readout in the status bar. A button, because clicking it returns to 100%. */
    private JButton zoomReadout;

    /** Kept so the algorithm menu can be popped underneath it. */
    private JButton arrangeButton;

    /** The zoom controls, floating over the bottom-right of the board. */
    private JPanel zoomCluster;

    /** The overview, floating above the zoom controls. */
    private JPanel minimapPanel;

    /**
     * The ontology's properties in their hierarchy (1.155.0), floating at the board's right edge
     * while the toolbar's Properties button is down: on a board drawn UML-like no property is a
     * box of its own.
     */
    private de.fizkarlsruhe.ise.ontoboard.canvas.PropertiesPanel propertiesPanel;

    /** The toolbar's button that opens and closes {@link #propertiesPanel}. */
    private javax.swing.JToggleButton propertiesButton;

    /** Whether the overview was showing when the properties opened, to show it again after. */
    private boolean overviewBeforeProperties = true;

    /** The outline inside it, kept so the open/closed state can be restored. */
    private mxGraphOutline minimapOutline;

    /**
     * What each expansion added, so it can be taken back.
     *
     * <p>Held for the session and not written to the sidecar. Collapse is an answer to "I have just
     * expanded this and it was too much", which is a question asked seconds later and never after
     * reopening the project - and a sidecar that recorded it would be promising an undo that survives
     * a restart, which is A5 in the canvas plan and is a different piece of work.
     */
    private final java.util.Map<String, List<String>> expansions =
            new java.util.LinkedHashMap<String, List<String>>();

    /**
     * Undo for the board, which had none.
     *
     * <p>Not persisted, and cleared when the ontology changes. An undo stack from another ontology
     * would offer to restore a board of identifiers this one does not declare, which the sidecar loader
     * would then prune to nothing - so "put it back" would empty the board.
     */
    private final BoardHistory history = new BoardHistory();

    /**
     * True while this class is moving cells itself, so the move listener does not record a step.
     *
     * <p>Arrange already remembers the board before it runs; without this it would push a second,
     * identical step from the CELLS_MOVED the layout produces, and one Ctrl+Z would look like it had
     * done nothing.
     */
    private boolean movingProgrammatically;
    /**
     * The live session, or null when working through git. Created on demand from the
     * Collaborate dialog rather than at startup, because most sessions are single-user and
     * opening a socket nobody asked for is the wrong default.
     */
    private CollabSession collab;
    private JButton collaborateButton;
    private javax.swing.JLabel collabStatus;

    /**
     * What the board just did, kept apart from what the session is doing.
     *
     * <p>One label served both until 1.67.0, and they are not the same kind of message. A board
     * confirmation is transient - "Arranged the board", "Undid: adding 7 terms" - while a session
     * notice is persistent state that needs acting on: "3 changes not shared", "Disconnected - you
     * switched ontology". Whichever wrote last won, permanently. So arranging the board erased the
     * only warning that a colleague would never see your edit, and nothing brought it back.
     */
    private de.fizkarlsruhe.ise.ontoboard.canvas.StatusLine boardStatus;

    /**
     * How many of this user's edits were never shared, in a place nothing else writes.
     *
     * <p>1.67.0 split the transient board message out of the session label because whichever wrote
     * last won permanently, so arranging the board erased the warning that a colleague would never
     * see an edit. The same bug survived one level down, inside the session label itself: the count
     * and the connection status were both written there, so the next "Connected" - and every
     * automatic reconnect produces one - erased it. The user is then told their session is healthy
     * when three of their axioms have gone nowhere, which is the most misleading state this view
     * can show.
     *
     * <p>Its own label rather than a carefully composed string, because the two facts have
     * different lifetimes. A connection status is true now; "3 changes not shared" stays true for
     * the rest of the session however many times the socket comes and goes, and nothing that writes
     * a status should have to remember to carry it.
     */
    private javax.swing.JLabel unshareableStatus;

    /**
     * The notices that last a whole session, and their rules.
     *
     * <p>A separate object rather than two fields here, because this view has made the same mistake
     * twice: a lasting notice kept in the same place as a changing one gets overwritten by it, and
     * neither line of code looks wrong on its own. Keeping the rules in
     * {@link de.fizkarlsruhe.ise.ontoboard.collab.SessionNotices} also makes them testable, which
     * nothing in a view needing a live {@code OWLEditorKit} can be.
     */
    private final de.fizkarlsruhe.ise.ontoboard.collab.SessionNotices notices =
            new de.fizkarlsruhe.ise.ontoboard.collab.SessionNotices();

    /**
     * Set when a session is started, acted on when one is actually joined.
     *
     * <p>"A new session" has to mean a session that happened. Clearing the notices where the session
     * object is constructed meant a refused connection - a bad token, a server that is not running -
     * destroyed a count that was still true, so the way to make "3 changes not shared" go away was
     * to attempt a session and fail. And because {@code onConnected} fires on every automatic
     * reconnect, clearing in the callback without this flag would have reintroduced the exact bug
     * {@link de.fizkarlsruhe.ise.ontoboard.collab.SessionNotices} exists to prevent.
     */
    private boolean clearNoticesOnFirstJoin;

    /**
     * When the cursor was last published. Presence is sent on mouse movement, which fires far
     * faster than anyone needs to see, so it is throttled - and the client's own heartbeat
     * keeps the cursor alive in between.
     */
    private long lastCursorSentAt;

    /**
     * The last cursor position published, so presence can be re-announced without one.
     *
     * <p>Presence used to be sent only from mouse motion, so a selection made with the keyboard, from
     * the Find box, or by clicking once and not moving never reached anybody. Re-announcing needs a
     * position, and the last one the peer saw is a better answer than the origin - which is where the
     * canvas is not, for anybody who has scrolled.
     */
    private Point lastCursorPoint;

    /**
     * Builds the view, and says whether it managed to.
     *
     * <p>The report is the point. Protege's {@code View.createContent} catches whatever
     * {@code initialise()} throws and replaces the view with "An error occurred whilst creating
     * the view", so from outside this method a canvas that died looks exactly like one that
     * worked - which is how 1.73.0 shipped with the canvas crashing on every open and a smoke
     * receipt recording PASS 10/10. {@link ViewHealth} is read by the self-test straight after it
     * opens the tab, so the failure is now reported by the thing that failed rather than inferred
     * from the absence of a complaint.
     *
     * <p>The throwable is re-thrown unchanged: Protege's handling of it is correct, and a view
     * that swallowed its own construction failure would be a worse lie than the one this fixes.
     */
    @Override
    protected void initialiseOWLView() {
        try {
            buildView();
        } catch (RuntimeException | Error broke) {
            ViewHealth.failed(getClass().getSimpleName(), broke);
            throw broke;
        }
        ViewHealth.constructed(getClass().getSimpleName());
    }

    private void buildView() {
        setLayout(new BorderLayout());

        graph = new SchemaGraph();
        graphComponent = new CollaborativeGraphComponent(graph);
        // A label dragged somewhere stays there (1.157.0, H6).
        ((CollaborativeGraphComponent) graphComponent).whenALabelIsDropped(this::keepLabel);
        // Turned on in installDragToConnect below, which also fixes the library default that would
        // have made a press on a node start a connection rather than move it.
        graphComponent.setToolTips(true);
        graphComponent.setPanning(true);
        graphComponent.getPanningHandler().setEnabled(true);
        // Card deck so an empty board shows guidance instead of a blank grid.
        zoomCluster = buildZoomCluster();
        minimapPanel = buildMinimap();
        propertiesPanel = new de.fizkarlsruhe.ise.ontoboard.canvas.PropertiesPanel(
                this::pushSelectionToProtege, () -> setPropertiesOpen(false));
        propertiesPanel.setVisible(false);

        cards = new CardLayout();
        centre = new JPanel(cards);
        centre.add(buildBoardLayers(), "canvas");
        // The window's assistant draws an answer's changes on this board (N10, 1.158.0): see
        // BoardAssistantLink.
        assistantBoard = link.board();
        de.fizkarlsruhe.ise.ontoboard.assistant.host.AssistantSessions.register(getOWLEditorKit(),
                assistantBoard);
        centre.add(new StartPanel(this::openTheGuide,
                () -> createEntityAt(EntityFactory.Kind.CLASS, 80, 80), this::runNewProjectWizard,
                this::openExistingProject, null, this::showEverything), "start");
        add(centre, BorderLayout.CENTER);
        // Before the toolbar, because the status bar owns collabStatus and the toolbar used to.
        add(buildStatusBar(), BorderLayout.SOUTH);

        // The outline used to be pinned EAST at a fixed 180px, present even while the start card
        // was showing - where it is a blank grey rectangle beside a "nothing here yet" message. It
        // floats over the board now, above the zoom cluster, and collapses.
        graphComponent.setPageBackgroundColor(
                java.awt.Color.decode(de.fizkarlsruhe.ise.ontoboard.canvas.SchemaStyles
                        .CANVAS_BACKGROUND));
        add(buildToolBar(), BorderLayout.NORTH);
        graphComponent.getViewport().setOpaque(true);
        graphComponent.getViewport().setBackground(
                Color.decode(de.fizkarlsruhe.ise.ontoboard.canvas.SchemaStyles.CANVAS_BACKGROUND));
        // A border, and its colour taken from the theme. The canvas stays light on purpose - it is
        // the surface every exported PNG is composed on, and a diagram whose colours depend on the
        // author's IDE theme is not reproducible - but on a dark look and feel a borderless white
        // slab reads as a rendering fault rather than as a choice.
        java.awt.Color themePanel = javax.swing.UIManager.getColor("Panel.background");
        boolean darkTheme = themePanel != null && (0.2126 * themePanel.getRed()
                + 0.7152 * themePanel.getGreen() + 0.0722 * themePanel.getBlue()) / 255.0 < 0.4;
        graphComponent.setBorder(javax.swing.BorderFactory.createMatteBorder(1, 1, 1, 1,
                darkTheme ? new java.awt.Color(0x3A, 0x40, 0x4A)
                        : new java.awt.Color(0xD8, 0xDD, 0xE3)));
        graphComponent.setGridVisible(true);
        // Dots rather than lines, and pale enough to be texture: #D4D8DF is about 1.5:1 on the
        // canvas, present to align against and never competing with a 1.6px node stroke. The pitch
        // and the snap step are SchemaGraph's setGridSize - the component owns how the grid looks,
        // mxGraph owns what it does.
        graphComponent.setGridStyle(com.mxgraph.swing.mxGraphComponent.GRID_STYLE_DOT);
        graphComponent.setGridColor(java.awt.Color.decode("#D4D8DF"));
        // Enter commits an in-place edit and Escape abandons it, which is what every other text
        // field in Protege does. Without them the only way out of an edit is to click elsewhere.
        graphComponent.setEnterStopsCellEditing(true);
        graphComponent.setEscapeEnabled(true);
        installEntityDropTarget();
        installDoubleClickToCreate();
        installCursorSharing();
        installSelection();
        installDragToConnect();
        installUndo();
        installBoardShortcuts();
        installWheelZoom();
        installPinchZoom();
        installZoomReadout();
        installKeyboardShortcuts();
        followTheDescriptionView();
        // After the toolbar, which owns the two buttons this sets.
        applyGestureMode(CanvasGesture.byName(java.util.prefs.Preferences
                .userNodeForPackage(SchemaCanvasView.class)
                .get(CanvasGesture.PREFERENCE_KEY, null)), false);

        showExpressions = java.util.prefs.Preferences
                .userNodeForPackage(SchemaCanvasView.class)
                .getBoolean(EXPRESSIONS_PREFERENCE, false);
        focusOnSelection = java.util.prefs.Preferences
                .userNodeForPackage(SchemaCanvasView.class).getBoolean(FOCUS_PREFERENCE, true);
        if (focusButton != null) {
            focusButton.setSelected(focusOnSelection);
        }
        refreshTimer = new Timer(120, event -> refresh());
        refreshTimer.setRepeats(false);
        addHierarchyListener(event -> {
            if ((event.getChangeFlags() & java.awt.event.HierarchyEvent.SHOWING_CHANGED) != 0
                    && isShowing() && stale) {
                refresh();
            }
        });
        graph.getSelectionModel().addListener(com.mxgraph.util.mxEvent.CHANGE,
                (sender, event) -> applyFocus());
        loadLayoutForActiveOntology();
        installContextMenu();
        if (!fillTheBoardIfNew()) {
            refresh();
        }

        selectionBridge = new SelectionBridge(graph, this::pushSelectionToProtege);
        // A term selected in Protege's tree is one the reader is asking about, so bring it into
        // view rather than highlighting it somewhere off-screen. Only when none of its cells is
        // already visible: a node the reader is looking at must not jump under the cursor.
        selectionBridge.setReveal(this::bringIntoViewIfOffScreen);
        selectionBridge.install();

        // Once, ever, per user. The pan gesture has now been decided in both directions - it
        // panned until 1.68.0, selected until 1.73.0, and pans again because that is the one
        // people reached for - so it is a mode with a button, and this sentence names the default
        // and the modifier that reaches the other one. It goes to the board channel, so it cannot
        // overwrite a collaboration warning.
        //
        // It can still collide with a board message, and one in particular: loadLayoutForActiveOntology
        // above says "the saved arrangement could not be read" on the same label, and that sentence is
        // the last one this hint may be allowed to bury. So it yields, and does not mark itself seen -
        // a hint that is worth showing once is worth showing next time instead.
        java.util.prefs.Preferences prefs =
                java.util.prefs.Preferences.userNodeForPackage(SchemaCanvasView.class);
        if (firstRunHintFits(prefs.getBoolean("ontoboard.hintsSeen", false),
                boardStatus == null ? null : boardStatus.getText())) {
            // The device in hand: one chosen in Board settings, and before that a Mac's trackpad.
            WheelGesture.Device device = pointingDevice();
            boolean mac = System.getProperty("os.name", "").startsWith("Mac");
            setStatus(firstRunHint(device == WheelGesture.Device.TRACKPAD
                    || (device == WheelGesture.Device.AUTO && mac), mac));
            prefs.putBoolean("ontoboard.hintsSeen", true);
        }
        // And the overview starts open only on a board big enough to need one.
        setMinimapOpen(prefs.getBoolean("ontoboard.minimap.open", membership.size() >= 25),
                minimapPanel);

        positionSaveTimer = new Timer(800, event -> saveLayoutTo(layoutFile));
        positionSaveTimer.setRepeats(false);
        cellsMovedListener = (sender, event) -> {
            // One step per completed drag. The guard here used to be "only if the save timer is not
            // running", on the stated grounds that mxGraph fires CELLS_MOVED repeatedly during a
            // drag. It does not: mxGraphHandler sets livePreview = false and imagePreview = true in
            // 4.2.2, so a drag shows a ghost bitmap and the model is touched exactly once, on
            // release. What that guard actually did was swallow the step for any second drag started
            // within 800ms of the first - move one node, immediately move another, press Ctrl+Z, and
            // both went back with no way to take back only the second.
            // Only the assistant's new boxes moved: nothing of the board's is kept, so it is not
            // the board arranged by hand, nor a step to undo (N10, 1.158.0 review).
            Object[] moved = (Object[]) event.getProperty("cells");
            boolean onlyThePreview = moved != null && moved.length > 0;
            for (Object cell : moved == null ? new Object[0] : moved) {
                onlyThePreview &= onlyThePreviews(cell);
            }
            if (!movingProgrammatically && !onlyThePreview) {
                rememberBoard(mxEvent.CELLS_RESIZED.equals(event.getName())
                        ? "resizing things on the board" : "moving things on the board");
                sayOnceThatMovesStayHere();
                layout.arrangedByHand = Boolean.TRUE;
            }
            capturePositions();
            if (!arranging) {
                graph.routeEdges();
            }
            // A board being laid out is saved, or not, by whatever laid it out. The outline drawn
            // when a board first opens is deliberately not saved, and restarting the timer here
            // saved it 800ms later all the same - so opening a tab left a file beside the ontology.
            if (!arranging) {
                positionSaveTimer.restart();
            }
        };
        listenForMovesAndResizes(graph, cellsMovedListener);
        installFrameDragging();

        // Without this an in-place edit is lost at the next refresh, which any edit anywhere in
        // Protege triggers: mxGraph writes the new text into the cell, and render rebuilds every
        // cell from the layout, which still holds the old words.
        graph.addListener(mxEvent.LABEL_CHANGED, (sender, event) -> {
            Object cell = event.getProperty("cell");
            String id = graph.getIdForCell(cell);
            if (id == null || !SchemaGraph.isAnnotationId(id)) {
                return;
            }
            Object value = graph.getModel().getValue(cell);
            String text = value == null ? "" : value.toString().trim();
            if (text.isEmpty()) {
                // An emptied note is almost always a mis-keyed edit rather than a request to blank
                // it, and a note with nothing in it is indistinguishable from a rendering fault.
                refresh();
                setStatus("A sticky note needs some words. Nothing was changed.");
                return;
            }
            rememberBoard(id.startsWith(SchemaGraph.NOTE_ID_PREFIX)
                    ? "editing a sticky note" : "renaming a frame");
            for (CanvasLayout.NoteLayout note : layout.notes) {
                if (id.equals(note.id)) {
                    note.text = text;
                }
            }
            for (CanvasLayout.FrameLayout frame : layout.frames) {
                if (id.equals(frame.id)) {
                    frame.label = text;
                }
            }
            saveLayoutTo(layoutFile);
        });

        selectionListener = () -> {
            OWLEntity selected = getOWLEditorKit().getOWLWorkspace()
                    .getOWLSelectionModel().getSelectedEntity();
            selectionBridge.selectOnCanvas(selected == null ? null : selected.getIRI().toString());
        };
        getOWLEditorKit().getOWLWorkspace().getOWLSelectionModel()
                .addListener(selectionListener);
        // A term Protege has selected when the board is first built - a report's row clicked on
        // another tab, a class picked in Entities - is shown on it, as Protege's own views show
        // the selection they open with (the hand check of 1.155.0). Protege builds a view the
        // first time it is shown, before it is laid out: the term is brought into view once the
        // board has its size.
        onceSized(graphComponent.getViewport(), () -> {
            OWLEntity selected = getOWLEditorKit().getOWLWorkspace()
                    .getOWLSelectionModel().getSelectedEntity();
            if (selected != null && selectionBridge != null) {
                selectionBridge.selectOnCanvas(selected.getIRI().toString());
            }
        });

        changeListener = changes -> {
            // Publishing from here rather than from the canvas is deliberate: this listener sees
            // edits made anywhere in Protege - the class hierarchy, the Manchester syntax
            // editor - so those travel too. CollabSession refuses while it is applying a remote
            // operation, which is what stops the two ends amplifying each other.
            if (collab != null) {
                collab.publishLocalChanges(changes, canvasHints());
            }
            stampEditsMadeElsewhere(changes);
            sayWhenAnImportIsTakenBack(changes);
            sayWhenSavedNoLongerHolds(changes);
            termsToFind.changed(changes, getOWLModelManager().getActiveOntology());
            refreshSoon();
        };
        getOWLModelManager().addOntologyChangeListener(changeListener);

        // Axiom edits, active-ontology switches and classification are three separate Protege
        // event channels, and the canvas has to hear all three. Switching the active ontology
        // fires no axiom change; classifying fires no axiom change either. See
        // shouldRefreshFor for which of them matter and why.
        modelManagerListener = event -> {
            // A reload, a load, another ontology: Find's list of the ontology's terms is built
            // again when next asked for. Not for a classification or a save, which change no term.
            if (!event.isType(EventType.ONTOLOGY_CLASSIFIED)
                    && !event.isType(EventType.REASONER_CHANGED)
                    && !event.isType(EventType.ONTOLOGY_SAVED)) {
                termsToFind.forget();
            }
            if (event.isType(EventType.ACTIVE_ONTOLOGY_CHANGED)) {
                switchToActiveOntology();
            } else if (event.isType(EventType.ONTOLOGY_SAVED)) {
                javax.swing.SwingUtilities.invokeLater(this::saidSaved);
            } else if (shouldRefreshFor(event.getType(), showInferences)) {
                refreshSoon();
            }
        };
        getOWLModelManager().addListener(modelManagerListener);
    }

    @Override
    protected void disposeOWLView() {
        if (assistantBoard != null) {
            // Only this board: another opened in the window since is the one drawn on now.
            de.fizkarlsruhe.ise.ontoboard.assistant.host.AssistantSessions.unregister(
                    getOWLEditorKit(), assistantBoard);
        }
        if (descriptionWatcher != null) {
            descriptionWatcher.stop();
        }
        if (changeListener != null) {
            getOWLModelManager().removeOntologyChangeListener(changeListener);
        }
        if (modelManagerListener != null) {
            getOWLModelManager().removeListener(modelManagerListener);
        }
        if (selectionBridge != null) {
            selectionBridge.uninstall();
        }
        if (selectionListener != null) {
            getOWLEditorKit().getOWLWorkspace().getOWLSelectionModel()
                    .removeListener(selectionListener);
        }
        if (collab != null) {
            // Before the timer work below: stopping the socket first means no remote operation
            // can arrive while the view is being torn down.
            collab.stop();
            collab = null;
        }
        if (cellsMovedListener != null) {
            graph.removeListener(cellsMovedListener);
        }
        saveOnTheWayOut();
    }

    /**
     * Saves the board on its way out - the view closing, or another ontology becoming active - if
     * there is anything to keep.
     *
     * <p>The debounce timer is stopped first so it cannot fire afterwards, and the save it would
     * have done is done here: a drag just before closing must not be lost because the 800ms quiet
     * period never elapsed. Otherwise only a board saved before is written. Every change saves as
     * it happens, so a board with no file was opened and left untouched - and both ways out used to
     * write one regardless: Protégé makes the ontology active again while it builds its menus, so
     * merely opening a file left {@code .ontoboard.json} beside it in somebody's repository, and
     * froze an outline that is otherwise drawn afresh, so a pattern recognised later never got its
     * frame.
     */
    private void saveOnTheWayOut() {
        boolean moveWaiting = positionSaveTimer != null && positionSaveTimer.isRunning();
        if (positionSaveTimer != null) {
            positionSaveTimer.stop();
        }
        if (moveWaiting || (layoutFile != null
                && de.fizkarlsruhe.ise.ontoboard.layout.CanvasLayoutStore.sidecarFor(layoutFile)
                        .isFile())) {
            capturePositions();
            saveLayoutTo(layoutFile);
        }
    }

    /**
     * A label cut to fit, ending in an ellipsis.
     *
     * <p>Package-private and pure so the rule can be tested at the boundary rather than eyeballed on
     * one example. U+2026 is present in Tahoma, Segoe UI and the logical Dialog family, which are the
     * three this plugin can actually end up drawing with.
     */
    static String elide(String label, int limit) {
        if (label == null) {
            return "";
        }
        String trimmed = label.trim();
        if (trimmed.length() <= limit) {
            return trimmed;
        }
        return trimmed.substring(0, Math.max(1, limit - 1)).trim() + "\u2026";
    }

    /**
     * Pushes a canvas selection outward so Protege's editors follow it. {@code iri} is
     * {@code null} when {@link SelectionBridge#resyncAfterRender} determines the
     * previously-selected node fell off the canvas during a refresh; passing {@code null}
     * through to {@code setSelectedEntity} clears Protege's selection so it does not keep
     * pointing at an entity the canvas no longer highlights.
     */
    private void pushSelectionToProtege(String id) {
        // Out to collaborators as well as to Protege. The canvas selection is the most useful thing
        // presence can carry - "she is looking at Margherita" - and it was the one thing the presence
        // message only ever carried by accident, when a mouse movement happened to follow.
        announcePresence();
        if (id == null) {
            getOWLEditorKit().getOWLWorkspace().getOWLSelectionModel().setSelectedEntity(null);
            return;
        }
        OWLEntity entity = entityToSelect(getOWLModelManager().getActiveOntology(), id);
        if (entity != null) {
            getOWLEditorKit().getOWLWorkspace().getOWLSelectionModel().setSelectedEntity(entity);
            raiseTheTreeThatCanShow(entity);
        }
    }

    /**
     * Brings the left column's tab for this kind of entity to the front.
     *
     * <p><b>Why clicking the canvas looked like nothing had happened.</b> All six entity trees
     * share one {@code CNode}, so they are one tabbed pane and five of the six are hidden.
     * {@code AbstractOWLSelectionViewComponent.updateViewContentAndHeader} returns early with
     * {@code needsRefresh = true} when the view is not showing, and acts on that flag from its own
     * {@code HierarchyListener} - so the selection does reach a hidden tree, and the tree waits
     * until somebody reveals it. Click an object property on the board while Classes is in front
     * and the tab that would show it is the one tab you cannot see.
     *
     * <p><b>Why by plugin id and not by asking the views.</b> The obvious loop - over
     * {@code ViewsPane.getViews()}, asking each {@code canShowEntity} - cannot work here, and that
     * was measured before it was abandoned: {@code View.getViewComponent()} is a bare field read
     * and the field is written only by {@code createUI()}, which Prot&eacute;g&eacute; calls from a
     * {@code HierarchyListener} the first time the view is shown. So a tab that has never been in
     * front has no component at all - 1 of 3 non-null in a fresh tabbed pane - and the loop would
     * skip exactly the tabs that need raising. The ids below are the ones
     * {@code viewconfig-ontoboardtab.xml} names, which is the same file that decides the tabs
     * exist.
     *
     * <p>Nothing happens when this view is not itself showing: another workspace tab is in front,
     * and raising a tab underneath it would be an invisible change that moves what the reader
     * comes back to.
     */
    private void raiseTheTreeThatCanShow(OWLEntity entity) {
        String wanted = treeViewIdFor(entity);
        if (wanted == null || !isShowing()) {
            return;
        }
        org.protege.editor.owl.ui.OWLWorkspaceViewsTab tab =
                (org.protege.editor.owl.ui.OWLWorkspaceViewsTab) javax.swing.SwingUtilities
                        .getAncestorOfClass(org.protege.editor.owl.ui.OWLWorkspaceViewsTab.class,
                                this);
        if (tab == null || tab.getViewsPane() == null) {
            // A detached view, or the self-test's harness, which builds this view with no tab.
            return;
        }
        try {
            tab.getViewsPane().bringViewToFront(wanted);
        } catch (RuntimeException notThere) {
            // A user who rearranged the tab may not have that view any more. Their arrangement
            // is theirs; a selection is not worth an exception dialog over it.
            LOGGER.debug("OntoBoard: no {} view to raise for the selected entity", wanted);
        }
    }

    /**
     * The plugin id of the tree that shows this kind of entity, or null for a kind with no tab.
     *
     * <p>Read off {@code viewconfig-ontoboardtab.xml} rather than guessed; {@code ViewConfigTest}
     * pins that those ids are what the layout asks for, so the two cannot drift apart silently.
     */
    static String treeViewIdFor(OWLEntity entity) {
        if (entity == null) {
            return null;
        }
        if (entity.isOWLClass()) {
            return "org.protege.editor.owl.OWLAssertedClassHierarchy";
        }
        if (entity.isOWLObjectProperty()) {
            return "org.protege.editor.owl.OWLObjectPropertyTree";
        }
        if (entity.isOWLDataProperty()) {
            return "org.protege.editor.owl.OWLDataPropertyTree";
        }
        if (entity.isOWLAnnotationProperty()) {
            return "org.protege.editor.owl.OWLAnnotationPropertyTree";
        }
        if (entity.isOWLDatatype()) {
            return "org.protege.editor.owl.OWLDatatypeList";
        }
        if (entity.isOWLNamedIndividual()) {
            return "org.protege.editor.owl.OWLIndividualsList";
        }
        return null;
    }

    /**
     * The entity Prot&eacute;g&eacute;'s panels should show for whatever was clicked, or null.
     *
     * <p>Two things were wrong here and both were invisible, because failing to select an entity
     * looks exactly like not having clicked.
     *
     * <p><b>Imports were excluded.</b> {@code getEntitiesInSignature(IRI)} searches one ontology,
     * so clicking any term that came from an import selected nothing - and on the projects this
     * plugin is for, most of what is on a board is imported. The entity panels were right there
     * in the tab, showing whatever had been selected before.
     *
     * <p><b>An arrow is a property.</b> Since 1.75.0 a property is usually drawn as an edge
     * rather than a box - that was the point of the change - so the commonest way a property
     * appears on the board answered nothing at all when clicked. The edge id carries which
     * property it stands for; {@link PropertyEdgeId#propertyIn} reads it, for every id shape the
     * canvas has ever written.
     *
     * <p>Punning makes the answer ambiguous: one IRI can be a class and an individual at once,
     * and OWL API returns both in no particular order. The order below is fixed so that the
     * same click always selects the same thing, rather than whichever the hash happened to
     * yield.
     */
    static OWLEntity entityToSelect(OWLOntology ontology, String id) {
        if (ontology == null || id == null || id.isEmpty()) {
            return null;
        }
        OWLEntity direct = entityWithIri(ontology, id);
        if (direct != null) {
            return direct;
        }
        String property = PropertyEdgeId.propertyIn(id);
        return property == null ? null : entityWithIri(ontology, property);
    }

    /** The entity with this IRI anywhere in the imports closure, preferring a stable kind. */
    private static OWLEntity entityWithIri(OWLOntology ontology, String iri) {
        java.util.Set<OWLEntity> found;
        try {
            found = ontology.getEntitiesInSignature(IRI.create(iri),
                    org.semanticweb.owlapi.model.parameters.Imports.INCLUDED);
        } catch (RuntimeException notAnIri) {
            // An edge id is not an IRI. Asking is cheaper than guessing its shape first.
            return null;
        }
        OWLEntity best = null;
        int bestRank = Integer.MAX_VALUE;
        for (OWLEntity candidate : found) {
            int rank = rankOf(candidate);
            if (rank < bestRank) {
                bestRank = rank;
                best = candidate;
            }
        }
        return best;
    }

    /** Which kind wins when one IRI names several, lowest first. */
    private static int rankOf(OWLEntity entity) {
        if (entity.isOWLClass()) {
            return 0;
        }
        if (entity.isOWLObjectProperty()) {
            return 1;
        }
        if (entity.isOWLDataProperty()) {
            return 2;
        }
        if (entity.isOWLNamedIndividual()) {
            return 3;
        }
        if (entity.isOWLDatatype()) {
            return 4;
        }
        return 5;
    }

    /**
     * Shows the key to the diagram, built from the same styles the canvas draws with.
     *
     * <p>Given this board's namespace colours, not just the stylesheet. The canvas outlines every
     * node in a colour derived from its namespace and the key used to say nothing about it, so a
     * board with two vocabularies showed purple outlines beside a legend whose only purple swatch
     * was "Individual" - and the obvious reading was wrong.
     */
    private void showLegend() {
        JOptionPane.showMessageDialog(this, new LegendPanel(namespacesOnTheBoard(idsOnTheBoard()),
                effectiveLook()), "What the diagram means", JOptionPane.PLAIN_MESSAGE);
    }

    /**
     * The namespaces of these terms, with their colours as the board draws them (1.157.0, H6): the
     * key lists only those on the board, as the exported key has since 1.156.0.
     */
    private java.util.List<de.fizkarlsruhe.ise.ontoboard.canvas.CanvasLegend.Namespace>
            namespacesOnTheBoard(java.util.Collection<String> ids) {
        return de.fizkarlsruhe.ise.ontoboard.canvas.CanvasLegend.namespaces(
                de.fizkarlsruhe.ise.ontoboard.canvas.CanvasLegend.coloursIn(
                        layout == null ? null : layout.prefixColors, ids),
                prefixesByNamespace(), effectiveLook(), layout == null ? null : layout.prefixFills);
    }

    /** The ids of every box on the board. */
    private java.util.List<String> idsOnTheBoard() {
        return idsOf(graph.getChildVertices(graph.getDefaultParent()));
    }

    /**
     * Whether a model-manager event means the diagram is now out of date.
     *
     * <p>Classification is its own event channel. Starting a reasoner, or re-running one after an
     * edit, changes nothing about the axioms, so neither the ontology-change listener nor the
     * active-ontology listener hears anything - and the canvas went on showing the inferences it
     * had computed before, or none at all. The symptom was precisely backwards from useful: turn
     * inferences on with no reasoner started, get told to start one, start one, and the canvas
     * still showed nothing until you toggled the button off and on again or happened to make an
     * edit.
     *
     * <p>Only when inferences are actually being shown, because a classification changes nothing a
     * user can see on an asserted-only diagram, and re-rendering a large board for no visible
     * difference is a stutter with no purpose.
     *
     * <p>Static and package-visible so the policy can be tested; everything around it is Swing.
     *
     * @param showingInferences whether the reasoner's conclusions are currently on the diagram
     */
    static boolean shouldRefreshFor(EventType type, boolean showingInferences) {
        if (type == null) {
            return false;
        }
        switch (type) {
            case ONTOLOGY_CLASSIFIED:
                // The conclusions have just changed. This is the event the canvas most needed and
                // was not listening for.
                return showingInferences;
            case REASONER_CHANGED:
                // A different reasoner reaches different conclusions - ELK and HermiT genuinely
                // disagree on an ontology that uses anything outside OWL EL - so what is drawn is
                // no longer what the selected reasoner says.
                return showingInferences;
            case ONTOLOGY_RELOADED:
                // Reverted from disk. Every axiom may have changed and no axiom-change event is
                // fired for it.
                return true;
            default:
                // Everything else - visibility, renderer changes, saves, loads of ontologies that
                // are not the active one - either cannot alter this diagram or already arrives
                // through the ontology-change listener, and refreshing twice for one edit makes
                // a large board stutter.
                return false;
        }
    }

    // ------------------------------------------------------------------ inferences

    /**
     * Adds the reasoner's conclusions to the projection, when the user has asked for them.
     *
     * <p>Failures are reported once, through the status line, and then the toggle is turned back
     * off - a button that stays pressed while showing nothing is a worse lie than an error. The
     * asserted diagram is always still drawn, because losing the whole canvas because a reasoner
     * was not started would be an absurd punishment for asking a question.
     */
    private Projection withInferences(Projection asserted) {
        if (!showInferences) {
            return asserted;
        }
        try {
            List<CanvasEdge> inferred = new ArrayList<CanvasEdge>(InferredEdges.subClassEdges(
                    getOWLModelManager().getReasoner(), membership.asSet(),
                    asserted.getEdges(),
                    getOWLModelManager().getOWLDataFactory()));
            // Types as well as subsumptions. Drawing only subsumptions meant a board of
            // individuals showed nothing when inferences were switched on, which reads as "the
            // reasoner found nothing" rather than "this tool does not look".
            inferred.addAll(InferredEdges.typeEdges(
                    getOWLModelManager().getReasoner(), membership.asSet(),
                    asserted.getEdges(),
                    getOWLModelManager().getOWLDataFactory()));
            if (inferred.isEmpty()) {
                // Still worth re-rendering: no new edges does not mean no unsatisfiable classes,
                // and those are the more important of the two things a reasoner has to say.
                List<CanvasNode> onlyMarked = markUnsatisfiable(asserted.getNodes());
                setStatus("Nothing further was inferred: the ontology already states what it "
                        + "entails for the entities on this board." + unsatisfiableNote(onlyMarked));
                return new Projection(onlyMarked, asserted.getEdges());
            }
            List<CanvasEdge> combined = new ArrayList<CanvasEdge>(asserted.getEdges());
            combined.addAll(inferred);
            List<CanvasNode> nodes = markUnsatisfiable(asserted.getNodes());
            setStatus(inferred.size() + " inferred edge" + (inferred.size() == 1 ? "" : "s")
                    + " shown, dotted and grey." + unsatisfiableNote(nodes));
            return new Projection(nodes, combined);
        } catch (InferredEdges.NotAvailable unavailable) {
            showInferences = false;
            if (inferencesButton != null) {
                inferencesButton.setSelected(false);
            }
            setStatus(unavailable.getMessage());
            JOptionPane.showMessageDialog(this, unavailable.getMessage(),
                    "No inferences available", JOptionPane.INFORMATION_MESSAGE);
            return asserted;
        }
    }

    /**
     * The same nodes, with the ones the reasoner says can have no instances marked.
     *
     * <p>{@code InferredEdges.unsatisfiableClasses} was computed on every refresh and thrown away
     * - the single most useful thing a reasoner has to say, calculated and discarded. An
     * unsatisfiable class is a modelling error, not a shape, and on a diagram that draws it like
     * everything else it is invisible.
     */
    private List<CanvasNode> markUnsatisfiable(List<CanvasNode> nodes) {
        java.util.Set<String> unsatisfiable = InferredEdges.unsatisfiableClasses(
                getOWLModelManager().getReasoner(), membership.asSet());
        if (unsatisfiable.isEmpty()) {
            return nodes;
        }
        List<CanvasNode> marked = new ArrayList<CanvasNode>(nodes.size());
        for (CanvasNode node : nodes) {
            marked.add(unsatisfiable.contains(node.getId()) ? node.asUnsatisfiable() : node);
        }
        return marked;
    }

    /** A sentence about unsatisfiable classes, or nothing when there are none. */
    private static String unsatisfiableNote(List<CanvasNode> nodes) {
        int count = 0;
        for (CanvasNode node : nodes) {
            if (node.isUnsatisfiable()) {
                count++;
            }
        }
        if (count == 0) {
            return "";
        }
        return "  " + count + " class" + (count == 1 ? "" : "es")
                + " on this board cannot have instances - shown in red.";
    }

    /**
     * Says once when the people on this board are editing a different ontology.
     *
     * <p>Once, not on every presence update: peers arrive with every cursor movement, and a
     * dialog per update would be unusable. The warning is repeated only when the set of
     * disagreeing peers changes, which is when there is genuinely something new to say.
     *
     * <p>A dialog rather than the status line, unlike the other collaboration messages, because
     * this one means every edit either side makes is landing in the wrong file - it is not a
     * condition to notice eventually.
     */
    private void warnAboutPeersEditingSomethingElse() {
        if (collab == null) {
            return;
        }
        String warning = collab.peerOntologyWarning();
        if (warning == null) {
            lastPeerOntologyWarning = null;
            return;
        }
        setStatus(warning);
        if (warning.equals(lastPeerOntologyWarning)) {
            return;
        }
        lastPeerOntologyWarning = warning;
        JOptionPane.showMessageDialog(this, warning, "Different ontologies on one board",
                JOptionPane.WARNING_MESSAGE);
    }

    // ------------------------------------------------------------------ notes and frames

    /**
     * A sticky note on the diagram.
     *
     * <p>Deliberately not in the ontology, and the menu says so. A note at x=340, y=90 reading
     * "check this with Bob" is meaningless without the diagram it is stuck to, and putting it in
     * the ontology would mean every consumer of every release downloads somebody's reminder to
     * themselves. The durable, per-term kind that does belong in the ontology is
     * {@code IAO:0000116}, which OntoBoard > Notes writes.
     *
     * <p>Kept in the sidecar, which is committed - so a note does reach collaborators through
     * git, and reaches them live once the sidecar is synced.
     */
    private void createStickyNote(java.awt.Point at) {
        String text = JOptionPane.showInputDialog(this,
                "What should the note say?\n\nThis stays on the diagram - it is not written "
                        + "into the ontology and will not appear in a release.",
                "Sticky note", JOptionPane.PLAIN_MESSAGE);
        if (text == null || text.trim().isEmpty()) {
            return;
        }
        rememberBoard("adding a sticky note");
        CanvasLayout.NoteLayout note = new CanvasLayout.NoteLayout();
        note.id = SchemaGraph.NOTE_ID_PREFIX + nextAnnotationSuffix();
        note.text = text.trim();
        note.x = at == null ? 60 : at.getX();
        note.y = at == null ? 60 : at.getY();
        layout.notes.add(note);
        refresh();
        saveLayoutTo(layoutFile);
    }

    /** A labelled region grouping what is inside it. Also diagram-only. */
    private void createFrame(java.awt.Point at) {
        String label = JOptionPane.showInputDialog(this,
                "What is this group called?\n\nA frame is a region on the diagram. Dragging it "
                        + "takes whatever is inside it along; resizing it does not. If it is really "
                        + "a module, make it one - an import, or IAO:0000113 in branch - rather "
                        + "than a rectangle.",
                "Frame", JOptionPane.PLAIN_MESSAGE);
        if (label == null || label.trim().isEmpty()) {
            return;
        }
        rememberBoard("adding a frame");
        CanvasLayout.FrameLayout frame = new CanvasLayout.FrameLayout();
        frame.id = SchemaGraph.FRAME_ID_PREFIX + nextAnnotationSuffix();
        frame.label = label.trim();
        frame.x = at == null ? 40 : at.getX();
        frame.y = at == null ? 40 : at.getY();
        frame.w = 340;
        frame.h = 240;
        layout.frames.add(frame);
        refresh();
        saveLayoutTo(layoutFile);
    }

    /**
     * Reads and writes a term's editorial note, on the canvas.
     *
     * <p>{@code IAO:0000116}, the same annotation the Notes menu writes - so this is not a second
     * kind of note but the same one, reachable where the user is already pointing. A sticky note
     * lives in the sidecar and never reaches a release; this is an axiom and does.
     *
     * <p>Applied through {@code OWLModelManager} rather than straight into the ontology, which buys
     * two things: Protege's undo covers it, and the view's change listener publishes it to a live
     * session - so a note written on the canvas reaches a colleague as an {@code updateAnnotation}.
     *
     * <p>Pre-filled with the existing note and empty-means-delete, because the alternative is a
     * separate menu item for removing one and a curator who has to know which to reach for.
     */
    private void editDefinition(String iri) {
        OWLOntology ontology = getOWLModelManager().getActiveOntology();
        if (ontology == null) {
            return;
        }
        IRI entity = IRI.create(iri);
        String was = de.fizkarlsruhe.ise.ontoboard.prov.TermDefinitions.of(ontology, entity);
        javax.swing.JTextArea area = new javax.swing.JTextArea(was, 5, 44);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        String name = nameOnTheBoard(iri);
        if (JOptionPane.showConfirmDialog(this,
                new Object[] {"What " + name + " means, in a sentence. It goes into the ontology "
                        + "as its definition (IAO:0000115); clear the box to remove it.",
                    new javax.swing.JScrollPane(area)},
                was.isEmpty() ? "Add a definition" : "Edit the definition",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) {
            return;
        }
        String now = area.getText() == null ? "" : area.getText().trim();
        if (now.equals(was)) {
            return;
        }
        getOWLModelManager().applyChanges(
                de.fizkarlsruhe.ise.ontoboard.prov.TermDefinitions.set(ontology, entity, now));
        setStatus(now.isEmpty() ? "Removed the definition of " + name + "."
                : "Defined " + name + ". File > Save keeps it.");
    }

    private void editEditorialNote(String iri) {
        OWLOntology ontology = getOWLModelManager().getActiveOntology();
        if (ontology == null) {
            return;
        }
        IRI entity = IRI.create(iri);
        List<String> existing =
                EditorNotes.notesOn(ontology, entity, EditorNotes.Kind.EDITOR);
        String was = existing.isEmpty() ? "" : existing.get(0);

        javax.swing.JTextArea area = new javax.swing.JTextArea(was, 7, 44);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        String label = graph.getCellForId(iri) == null ? shortNameOf(iri)
                : DisplayLabels.shortNameOf(entity);
        int answer = JOptionPane.showConfirmDialog(this,
                new Object[] {
                    "An editor note on " + label + ". This goes into the ontology and travels with "
                            + "it - clear the box to remove the note.",
                    new javax.swing.JScrollPane(area) },
                was.isEmpty() ? "Add an editorial note" : "Edit the editorial note",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (answer != JOptionPane.OK_OPTION) {
            return;
        }
        String now = area.getText() == null ? "" : area.getText().trim();
        List<OWLOntologyChange> changes;
        String said;
        switch (noteEditFor(was, now)) {
            case UNCHANGED:
                setStatus("The note on " + label + " is unchanged.");
                return;
            case REMOVE:
                changes = EditorNotes.removeNote(ontology, entity, EditorNotes.Kind.EDITOR, was);
                said = "Removed the editorial note from " + label + ".";
                break;
            case ADD:
                changes = EditorNotes.addNote(ontology, entity, EditorNotes.Kind.EDITOR, now);
                said = "Added an editorial note to " + label + ". It is in the ontology, so it "
                        + "will appear in a release.";
                break;
            case REPLACE:
            default:
                changes = EditorNotes.replaceNote(ontology, entity, EditorNotes.Kind.EDITOR,
                        was, now);
                said = "Changed the editorial note on " + label + ".";
                break;
        }
        if (changes.isEmpty()) {
            setStatus("Nothing to change in the note on " + label + ".");
            return;
        }
        getOWLModelManager().applyChanges(changes);
        setStatus(said);
    }

    /** What editing a note box amounts to. */
    enum NoteEdit {
        UNCHANGED, ADD, REPLACE, REMOVE
    }

    /**
     * Which of the four things a note box's contents mean, given what was there before.
     *
     * <p>Separated from the dialog because this is the part that can be wrong and the dialog is the
     * part that cannot be tested: a JOptionPane needs a display. Getting it wrong is quiet -
     * replacing when it should add throws away nobody's note but writes a second annotation, and
     * treating whitespace as text leaves an empty note in a release.
     *
     * <p>Both sides are trimmed, so a note whose only change is trailing whitespace is unchanged.
     * That is deliberate: an editor note is prose and an invisible edit to it is not an edit, while
     * the alternative rewrites the axiom - and in a live session republishes it to every peer - for
     * a space nobody typed on purpose.
     */
    static NoteEdit noteEditFor(String was, String now) {
        String before = was == null ? "" : was.trim();
        String after = now == null ? "" : now.trim();
        if (before.equals(after)) {
            return NoteEdit.UNCHANGED;
        }
        if (after.isEmpty()) {
            return NoteEdit.REMOVE;
        }
        return before.isEmpty() ? NoteEdit.ADD : NoteEdit.REPLACE;
    }

    /** The bit after the last # or /, for a label when the ontology offers none. */
    private static String shortNameOf(String iri) {
        int cut = Math.max(iri.lastIndexOf('#'), iri.lastIndexOf('/'));
        return cut < 0 ? iri : iri.substring(cut + 1);
    }

    /** Changes the text of a note or the label of a frame. */
    private void editAnnotation(String id) {
        for (CanvasLayout.NoteLayout note : layout.notes) {
            if (id.equals(note.id)) {
                String text = JOptionPane.showInputDialog(this, "Note", note.text);
                if (text != null && !text.trim().isEmpty()) {
                    rememberBoard("editing a sticky note");
                    note.text = text.trim();
                    refresh();
                    saveLayoutTo(layoutFile);
                }
                return;
            }
        }
        for (CanvasLayout.FrameLayout frame : layout.frames) {
            if (id.equals(frame.id)) {
                String label = JOptionPane.showInputDialog(this, "Frame name", frame.label);
                if (label != null && !label.trim().isEmpty()) {
                    rememberBoard("renaming a frame");
                    frame.label = label.trim();
                    refresh();
                    saveLayoutTo(layoutFile);
                }
                return;
            }
        }
    }

    /**
     * Removes a note or a frame.
     *
     * <p>No confirmation, unlike deleting a term: nothing in the ontology changes, the sidecar is
     * in git, and a prompt for every sticky note would be the kind of friction that stops people
     * using them. Since 1.62.0 Ctrl+Z on the canvas brings it back, which is the answer a prompt was
     * standing in for.
     */
    private void deleteAnnotation(String id) {
        rememberBoard("deleting a note or frame");
        boolean removed = false;
        for (java.util.Iterator<CanvasLayout.NoteLayout> notes = layout.notes.iterator();
                notes.hasNext();) {
            if (id.equals(notes.next().id)) {
                notes.remove();
                removed = true;
            }
        }
        for (java.util.Iterator<CanvasLayout.FrameLayout> frames = layout.frames.iterator();
                frames.hasNext();) {
            if (id.equals(frames.next().id)) {
                frames.remove();
                removed = true;
            }
        }
        if (removed) {
            refresh();
            saveLayoutTo(layoutFile);
        }
    }

    /**
     * Makes a sticky note the editorial note of a term chosen in the terms chooser, and takes it
     * off the board (H2, 1.156.0).
     *
     * <p>The annotation goes in through Protégé's model manager, so Protégé's Undo takes it back;
     * the note leaves through the board's history, so the board's Undo brings it back. The
     * confirmation says both, since neither undo knows of the other.
     */
    private void makeEditorialNote(String noteId) {
        CanvasLayout.NoteLayout note = null;
        for (CanvasLayout.NoteLayout each : layout.notes) {
            if (noteId.equals(each.id)) {
                note = each;
            }
        }
        OWLOntology ontology = getOWLModelManager().getActiveOntology();
        if (note == null || ontology == null) {
            return;
        }
        IRI term = chooseTermForNote(this, ontology, membership.asSet(), termsUnder(noteId),
                targetDialogs(this));
        if (term == null) {
            return;
        }
        String label = DisplayLabels.forEntity(ontology,
                getOWLModelManager().getOWLDataFactory().getOWLClass(term));
        List<OWLOntologyChange> changes;
        try {
            changes = NoteToEditorNote.changes(ontology, term, note.text);
        } catch (IllegalArgumentException blank) {
            JOptionPane.showMessageDialog(this, blank.getMessage(), "Make it an editorial note",
                    JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        if (changes.isEmpty()) {
            JOptionPane.showMessageDialog(this, label + " has these words as its editorial note "
                    + "already, so nothing was written and the note stays on the board.",
                    "Make it an editorial note", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        getOWLModelManager().applyChanges(changes);
        deleteAnnotation(noteId);
        setStatus("The note is now the editorial note of " + label + ".");
        JOptionPane.showMessageDialog(this, NoteToEditorNote.madeMessage(label),
                "Made an editorial note", JOptionPane.INFORMATION_MESSAGE);
    }

    /** The board's terms whose boxes the note with this id lies on, as drawn. */
    private java.util.Set<IRI> termsUnder(String noteId) {
        java.util.Set<IRI> under = new java.util.LinkedHashSet<IRI>();
        Object noteCell = graph.getCellForId(noteId);
        com.mxgraph.util.mxRectangle noteBox = noteCell == null ? null
                : graph.getCellBounds(noteCell);
        if (noteBox == null) {
            return under;
        }
        java.awt.Rectangle area = noteBox.getRectangle();
        for (String iri : membership.asSet()) {
            Object cell = graph.getCellForId(iri);
            com.mxgraph.util.mxRectangle box = cell == null ? null : graph.getCellBounds(cell);
            if (box != null && area.intersects(box.getRectangle())) {
                under.add(IRI.create(iri));
            }
        }
        return under;
    }

    /**
     * A suffix that does not collide with one made on another machine.
     *
     * <p>The sidecar is committed and merged, so two people adding a note between pulls would
     * otherwise both create note-1 and git would resolve it by keeping one of them.
     */
    private String nextAnnotationSuffix() {
        return java.util.UUID.randomUUID().toString().substring(0, 8);
    }

    /** Puts a line in the toolbar's status label, reusing the collaboration one. */
    private void setStatus(String text) {
        say(boardStatus, text, text);
    }

    /**
     * After a save, a status line still asking for one no longer does: a tester read "Defined X.
     * File > Save keeps it." after pressing File > Save. Not while the open ontology is unsaved,
     * though: Imported terms... saves the module it rebuilt, and Protege reports that as a save.
     */
    private void saidSaved() {
        String now = boardStatus == null ? null : boardStatus.getText();
        OWLOntology open = getOWLModelManager().getActiveOntology();
        String next = SavedStatus.afterSave(now,
                open != null && getOWLModelManager().getDirtyOntologies().contains(open));
        if (next != null && !next.equals(now)) {
            setStatus(next);
        }
    }

    /**
     * "Saved." is about the open ontology, and the next change to it ends it - Edit > Undo above
     * all, which reaches the board only as a change: a tester read "Saved." after an Undo while
     * Build asked "Save first?" (1.135.1, Windows study rehearsal).
     */
    private void sayWhenSavedNoLongerHolds(List<? extends OWLOntologyChange> changes) {
        String now = boardStatus == null ? null : boardStatus.getText();
        String next = SavedStatus.afterChanges(now, changes,
                getOWLModelManager().getActiveOntology());
        if (next != null && !next.equals(now)) {
            setStatus(next);
        }
    }

    /**
     * Says, once per session, that moving a node does not reach anybody.
     *
     * <p>A gap the product was silent about. Positions <em>are</em> shared, but only as a hint
     * attached to the operation that creates a term - there is no "moved" operation in the
     * vocabulary, and {@link de.fizkarlsruhe.ise.ontoboard.collab.PeerGeometry} deliberately
     * refuses to overwrite a position the receiving board already has, so that a colleague adding a
     * label cannot yank a node across somebody's screen. Both halves of that are right. What was
     * wrong is that nothing said so: an unshareable <em>axiom</em> is counted and reported, while
     * arranging thirty classes into a readable diagram produced no count, no message and no hint
     * that the colleague watching sees none of it.
     *
     * <p>Once, and in the transient board line rather than the session one. Dragging is the most
     * repeated action on this canvas; a message per drag would be noise, and a persistent one would
     * occupy the place that belongs to warnings that need acting on. Only while connected, because
     * with no session there is nobody for a move to fail to reach.
     */
    private void sayOnceThatMovesStayHere() {
        // Only while connected, because with no session there is nobody for a move to fail to
        // reach - and the check comes first, so an offline drag does not use up the one chance to
        // say it.
        if (collab == null || !notices.shouldSayMovesAreLocal()) {
            return;
        }
        say(boardStatus,
                de.fizkarlsruhe.ise.ontoboard.collab.SessionNotices.MOVES_ARE_LOCAL,
                de.fizkarlsruhe.ise.ontoboard.collab.SessionNotices.MOVES_ARE_LOCAL_DETAIL);
    }

    /**
     * What a term, a note or a frame dragged somewhere else on the board is followed by - and one
     * resized by its handles, which JGraphX tells apart. A review of 1.135.1 found only moves
     * listened for: after a box was widened, a line a selection showed ran through it, the board's
     * own lines at it lost their routes, and the resize was not kept.
     */
    static void listenForMovesAndResizes(com.mxgraph.view.mxGraph graph,
            mxIEventListener listener) {
        graph.addListener(mxEvent.CELLS_MOVED, listener);
        graph.addListener(mxEvent.CELLS_RESIZED, listener);
    }

    /**
     * The collaboration channel: connected, retrying, refused, or how much is unshared.
     *
     * <p>Separate from {@link #setStatus} so that a board message cannot overwrite it. The dot is the
     * part that reads at a glance - green connected, amber something needs attention, grey not in a
     * session - and the words are for when it does not.
     */
    private void setSessionStatus(String text, java.awt.Color light) {
        say(collabStatus, text, text);
        if (collabStatus != null) {
            collabStatus.setIcon(new CanvasIcons.Dot(light));
        }
    }

    /**
     * Shows how many edits were never shared, and what the last one was.
     *
     * <p>Separate from {@link #setSessionStatus} on purpose - see {@link #unshareableStatus}. The
     * count never goes down within a session, because an axiom that was not sent is not sent later;
     * {@link #forgetUnshareable} is called when a new session begins, and only then.
     */
    private void showUnshareable(int count, String exampleReason) {
        notices.noteUnshareable(count, exampleReason);
        if (unshareableStatus == null) {
            return;
        }
        say(unshareableStatus, notices.unshareableLabel(), notices.unshareableTooltip());
        unshareableStatus.setVisible(notices.hasUnshareable());
    }

    /**
     * Clears the count, for a new session only.
     *
     * <p>Not on disconnect. Those edits are still unshared after the socket closes, and clearing the
     * warning when the session ends would hide it at exactly the moment it starts to matter - the
     * user is about to commit, and this is the thing telling them that a commit is how their
     * colleagues get these changes.
     */
    private void forgetUnshareable() {
        notices.forget();
        if (unshareableStatus != null) {
            say(unshareableStatus, "", null);
            unshareableStatus.setVisible(false);
        }
    }

    /** Green: in a session and up to date. */
    private static final java.awt.Color LIGHT_CONNECTED = new java.awt.Color(0x16, 0xA3, 0x4A);

    /** Amber: in a session, and something the user has to know about. */
    private static final java.awt.Color LIGHT_ATTENTION = new java.awt.Color(0xD9, 0x77, 0x06);

    /** Grey: not in a session. Working through git, which is the ordinary state. */
    private static final java.awt.Color LIGHT_OFFLINE = new java.awt.Color(0x9C, 0xA3, 0xAF);



    /**
     * One keystroke on the canvas, without an anonymous action per binding.
     *
     * <p>Bound on the graph component's ancestor map, like every other shortcut here, so none of
     * them fires while the focus is in Prot&eacute;g&eacute;'s class hierarchy or an annotation
     * field.
     */
    private void bindOnCanvas(String name, int keyCode, int modifiers, final Runnable action) {
        graphComponent.getInputMap(javax.swing.JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                .put(javax.swing.KeyStroke.getKeyStroke(keyCode, modifiers), name);
        graphComponent.getActionMap().put(name, new javax.swing.AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(java.awt.event.ActionEvent event) {
                action.run();
            }
        });
    }

    /**
     * The zoom and selection keys every board has.
     *
     * <p>Ctrl+0, Ctrl+1 and Ctrl+2 are the three a person reaches for without looking: actual size,
     * fit everything, frame what I have selected. Plus and minus go through the same clamped step the
     * wheel uses rather than {@code zoomIn()}, which has no ceiling.
     *
     * <p>Ctrl+A selects vertices only, deliberately. Delete on a selection containing edges produces
     * the "an arrow is an axiom, so use the right-click menu" message once per edge, which reads as a
     * half-broken shortcut rather than as the refusal it is.
     */
    private void installBoardShortcuts() {
        for (int mask : new int[] { java.awt.event.InputEvent.CTRL_DOWN_MASK,
                java.awt.event.InputEvent.META_DOWN_MASK }) {
            bindOnCanvas("ontoboard.zoomActual", java.awt.event.KeyEvent.VK_0, mask, () -> {
                zoomToActualSize();
                updateZoomReadout();
                setStatus("Actual size.");
            });
            bindOnCanvas("ontoboard.fitBoard", java.awt.event.KeyEvent.VK_1, mask,
                    this::fitToWindow);
            bindOnCanvas("ontoboard.fitSelection", java.awt.event.KeyEvent.VK_2, mask,
                    this::fitToSelection);
            bindOnCanvas("ontoboard.zoomIn", java.awt.event.KeyEvent.VK_EQUALS, mask,
                    () -> zoomAt(true, null));
            bindOnCanvas("ontoboard.zoomInPad", java.awt.event.KeyEvent.VK_ADD, mask,
                    () -> zoomAt(true, null));
            bindOnCanvas("ontoboard.zoomOut", java.awt.event.KeyEvent.VK_MINUS, mask,
                    () -> zoomAt(false, null));
            bindOnCanvas("ontoboard.zoomOutPad", java.awt.event.KeyEvent.VK_SUBTRACT, mask,
                    () -> zoomAt(false, null));
            bindOnCanvas("ontoboard.selectAll", java.awt.event.KeyEvent.VK_A, mask, () -> {
                graph.selectCells(true, false);
                setStatus(graph.getSelectionCount() + " selected. Delete takes them off the board; "
                        + "the ontology is unchanged.");
            });
            bindOnCanvas("ontoboard.duplicate", java.awt.event.KeyEvent.VK_D, mask,
                    this::duplicateSelectedAnnotations);
        }
    }

    /**
     * Ctrl+D copies the selected sticky notes and frames.
     *
     * <p>Notes and frames only. A node is a term and a term appears once - that is the invariant the
     * whole canvas rests on, and the same one a Ctrl+drag quietly broke until 1.66.0 - so duplicating
     * one is not a gesture this board offers. Saying so is better than doing nothing, because doing
     * nothing is indistinguishable from a shortcut that is not bound.
     */
    private void duplicateSelectedAnnotations() {
        Object[] selected = graph.getSelectionCells();
        if (selected == null || selected.length == 0) {
            setStatus("Nothing selected. Ctrl+D copies sticky notes and frames.");
            return;
        }

        List<CanvasLayout.NoteLayout> newNotes = new ArrayList<CanvasLayout.NoteLayout>();
        List<CanvasLayout.FrameLayout> newFrames = new ArrayList<CanvasLayout.FrameLayout>();
        for (Object cell : selected) {
            String id = graph.getIdForCell(cell);
            if (id == null) {
                continue;
            }
            for (CanvasLayout.NoteLayout note : layout.notes) {
                if (id.equals(note.id)) {
                    CanvasLayout.NoteLayout copy = note.copy();
                    copy.id = SchemaGraph.NOTE_ID_PREFIX + nextAnnotationSuffix();
                    copy.x += 20;
                    copy.y += 20;
                    newNotes.add(copy);
                }
            }
            for (CanvasLayout.FrameLayout frame : layout.frames) {
                if (id.equals(frame.id)) {
                    CanvasLayout.FrameLayout copy = frame.copy();
                    copy.id = SchemaGraph.FRAME_ID_PREFIX + nextAnnotationSuffix();
                    copy.x += 20;
                    copy.y += 20;
                    newFrames.add(copy);
                }
            }
        }
        if (newNotes.isEmpty() && newFrames.isEmpty()) {
            setStatus("A node is a term, and a term appears once. Ctrl+D copies sticky notes and "
                    + "frames.");
            return;
        }

        int copied = newNotes.size() + newFrames.size();
        rememberBoard(copied == 1 ? "copying a note or frame" : "copying " + copied + " of them");
        layout.notes.addAll(newNotes);
        layout.frames.addAll(newFrames);
        refresh();
        saveLayoutTo(layoutFile);
        setStatus("Copied " + copied + (copied == 1 ? " item" : " items")
                + ", offset so you can see both. The ontology is unchanged.");
    }

    /**
     * Recolours a sticky note or a frame.
     *
     * <p>{@code NoteLayout.color} has existed, been persisted in the sidecar and been read by
     * {@code SchemaGraph.render} since sticky notes were added - and nothing in the plugin has ever
     * written it, so every note on every board has been the same yellow. The model, the persistence
     * and the renderer were all already there; only the menu was missing.
     */
    private void recolourAnnotation(String id, String hex) {
        for (CanvasLayout.NoteLayout note : layout.notes) {
            if (id.equals(note.id)) {
                rememberBoard("recolouring a sticky note");
                note.color = hex;
                refresh();
                saveLayoutTo(layoutFile);
                return;
            }
        }
        for (CanvasLayout.FrameLayout frame : layout.frames) {
            if (id.equals(frame.id)) {
                rememberBoard("recolouring a frame");
                frame.stroke = hex;
                refresh();
                saveLayoutTo(layoutFile);
                return;
            }
        }
    }

    /** The colours a note can be, as {name, hex}. All light enough for the note's dark ink. */
    private static final String[][] NOTE_COLOURS = {
        {"Yellow", "#FFF3B0"}, {"Green", "#D8F0D5"}, {"Blue", "#D6E8FB"},
        {"Pink", "#FBD9E6"}, {"Orange", "#FFE2C4"}, {"Violet", "#E5DCF6"},
    };

    /** The colours a frame's outline can be, drawn from the palette the nodes use. */
    private static final String[][] FRAME_COLOURS = {
        {"Blue", "#2D6FBF"}, {"Green", "#2F7A4C"}, {"Amber", "#B35C00"}, {"Slate", "#3B4652"},
    };

    /** A small filled square, so a colour menu shows its colours. */
    private static final class SwatchIcon implements javax.swing.Icon {

        private final java.awt.Color colour;

        SwatchIcon(java.awt.Color colour) {
            this.colour = colour;
        }

        @Override
        public int getIconWidth() {
            return 14;
        }

        @Override
        public int getIconHeight() {
            return 14;
        }

        @Override
        public void paintIcon(java.awt.Component host, java.awt.Graphics graphics, int x, int y) {
            java.awt.Graphics2D g = (java.awt.Graphics2D) graphics.create();
            try {
                g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,
                        java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(colour);
                g.fillRoundRect(x, y + 1, 13, 12, 4, 4);
                g.setColor(java.awt.Color.decode("#9AA3AF"));
                g.drawRoundRect(x, y + 1, 13, 12, 4, 4);
            } finally {
                g.dispose();
            }
        }
    }

    /** The colour submenu for a note or a frame, or null when the id is neither. */
    private javax.swing.JMenu colourMenuFor(final String id) {
        boolean isNote = id.startsWith(SchemaGraph.NOTE_ID_PREFIX);
        String[][] palette = isNote ? NOTE_COLOURS : FRAME_COLOURS;
        javax.swing.JMenu menu = new javax.swing.JMenu(isNote ? "Note colour" : "Frame colour");
        for (final String[] swatch : palette) {
            JMenuItem item = new JMenuItem(swatch[0],
                    new SwatchIcon(java.awt.Color.decode(swatch[1])));
            item.addActionListener(a -> recolourAnnotation(id, swatch[1]));
            menu.add(item);
        }
        return menu;
    }

    /**
     * Dragging a frame takes whatever is inside it along.
     *
     * <p>The one behaviour that makes a frame a frame rather than a rectangle. {@code SchemaGraph}
     * inserts frames, terms, edges and notes all under the default parent, so a frame is a
     * <em>sibling</em> of the nodes it visually encloses and {@code moveCells} moves only the frame:
     * drag the "Toppings" frame and it arrives somewhere else, still empty.
     *
     * <p>Real parenting is the wrong fix and was rejected deliberately. Making nodes children of the
     * frame cell makes their geometry relative to it, and {@code captureInto} reads {@code getX()}
     * as an absolute board coordinate straight into the sidecar - so every saved board would shift
     * by the frame origin the first time it was loaded. {@code constrainChildren} and
     * {@code extendParents}, both on by default, would also start resizing frames behind the user.
     *
     * <p>So: after a move, work out which cells were inside the frame's <em>old</em> box and move
     * those by the same delta. {@code moveCells} fires this once at the end, after the geometry is
     * already final, which is why the old box is reconstructed by subtracting the delta rather than
     * read.
     *
     * <p>Containment is by centre point, not by whole bounds: a node overlapping the frame edge by a
     * few pixels is one the user considers inside. Resizing a frame deliberately does not move
     * anything - a frame is a reading aid, and a resize that dragged terms around would make it a
     * container.
     */
    private void installFrameDragging() {
        graph.addListener(mxEvent.MOVE_CELLS, (sender, event) -> {
            if (movingProgrammatically) {
                return;
            }
            Object[] moved = (Object[]) event.getProperty("cells");
            Object dxValue = event.getProperty("dx");
            Object dyValue = event.getProperty("dy");
            if (moved == null || !(dxValue instanceof Number) || !(dyValue instanceof Number)) {
                return;
            }
            double dx = ((Number) dxValue).doubleValue();
            double dy = ((Number) dyValue).doubleValue();
            if (dx == 0 && dy == 0) {
                return;
            }

            java.util.Set<Object> alreadyMoving = new java.util.HashSet<Object>(
                    java.util.Arrays.asList(moved));
            List<Object> passengers = new ArrayList<Object>();
            for (Object cell : moved) {
                String id = graph.getIdForCell(cell);
                if (id == null || !id.startsWith(SchemaGraph.FRAME_ID_PREFIX)) {
                    continue;
                }
                com.mxgraph.model.mxGeometry frame = graph.getModel().getGeometry(cell);
                if (frame == null) {
                    continue;
                }
                java.awt.geom.Rectangle2D.Double before = new java.awt.geom.Rectangle2D.Double(
                        frame.getX() - dx, frame.getY() - dy, frame.getWidth(), frame.getHeight());
                for (Object other : graph.getChildVertices(graph.getDefaultParent())) {
                    if (other == cell || alreadyMoving.contains(other)) {
                        continue;
                    }
                    com.mxgraph.model.mxGeometry box = graph.getModel().getGeometry(other);
                    if (box == null) {
                        continue;
                    }
                    if (before.contains(box.getX() + box.getWidth() / 2,
                            box.getY() + box.getHeight() / 2)) {
                        passengers.add(other);
                        alreadyMoving.add(other);
                    }
                }
            }
            if (passengers.isEmpty()) {
                return;
            }

            movingProgrammatically = true;
            try {
                graph.moveCells(passengers.toArray(), dx, dy);
            } finally {
                movingProgrammatically = false;
            }
            capturePositions();
            positionSaveTimer.restart();
        });
    }

    // ------------------------------------------------------------------ what floats over the board

    /**
     * The board, with the zoom cluster and the overview floating on top of it.
     *
     * <p>The canvas used to be framed on all four sides by fixed chrome - toolbar above, a 180px
     * outline panel pinned right, status bar below - and the outline was a permanent tax. It was
     * there while the start card was showing, where it is a blank grey rectangle beside a "nothing
     * here yet" message; and on a board large enough to need an overview it fails at the one job
     * it has, because a 3694x613 strip scaled into a 140px box paints as a grey smear.
     *
     * <p>Hand-laid rather than given a layout manager, and {@code doLayout} is overridden rather than
     * hung off a {@code ComponentListener}, so the first layout is placed correctly instead of
     * appearing in the top-left corner and then moving.
     */
    private javax.swing.JLayeredPane buildBoardLayers() {
        javax.swing.JLayeredPane layers = new javax.swing.JLayeredPane() {
            private static final long serialVersionUID = 1L;

            @Override
            public void doLayout() {
                int margin = 12;
                // What an answer proposes, in a strip along the top while it is drawn (N10,
                // 1.158.0), and the board below it: drawn over the board, the bar hid its top row.
                int top = proposalOnTheBoard.place(getWidth(), margin);
                graphComponent.setBounds(0, top, getWidth(), Math.max(0, getHeight() - top));
                // The window just changed size, so the slack a drag needs has too. Here rather
                // than on a ComponentListener for the reason this class already documents: this
                // runs before the first paint, so the board is draggable immediately instead of
                // becoming draggable after the first resize.
                giveTheBoardRoomToPan();
                // The two cards are placed by their faces, what is seen of them; their bounds
                // take in the shadow round the face as well (1.159.0, the look phase).
                Dimension zoom = de.fizkarlsruhe.ise.ontoboard.canvas.FloatingCard.faceOf(
                        zoomCluster.getPreferredSize());
                Dimension map = de.fizkarlsruhe.ise.ontoboard.canvas.FloatingCard.faceOf(
                        minimapPanel.getPreferredSize());
                int right = getWidth() - margin;
                int bottom = getHeight() - margin;
                zoomCluster.setBounds(de.fizkarlsruhe.ise.ontoboard.canvas.FloatingCard.around(
                        new java.awt.Rectangle(right - zoom.width, bottom - zoom.height,
                                zoom.width, zoom.height)));
                minimapPanel.setBounds(de.fizkarlsruhe.ise.ontoboard.canvas.FloatingCard.around(
                        overviewBounds(getWidth(), getHeight(), zoom, map)));
                // The properties down the right edge, above the zoom: the overview steps aside
                // while they are open (1.155.0) - beside it they were 200px tall at 1024x768.
                int panelBottom = bottom - zoom.height - 8
                        - (minimapPanel.isVisible() ? map.height + OVERVIEW_GAP : 0);
                propertiesPanel.setBounds(right - propertiesPanel.getPreferredSize().width,
                        top + margin, propertiesPanel.getPreferredSize().width,
                        Math.max(120, panelBottom - margin - top));
            }

            @Override
            public Dimension getPreferredSize() {
                return graphComponent.getPreferredSize();
            }
        };
        layers.add(graphComponent, javax.swing.JLayeredPane.DEFAULT_LAYER);
        layers.add(minimapPanel, javax.swing.JLayeredPane.PALETTE_LAYER);
        layers.add(zoomCluster, javax.swing.JLayeredPane.PALETTE_LAYER);
        layers.add(propertiesPanel, javax.swing.JLayeredPane.PALETTE_LAYER);
        layers.add(proposalOnTheBoard.bar(), javax.swing.JLayeredPane.PALETTE_LAYER);
        return layers;
    }

    /** The Overview's size - its card's face: its board outline, 200 x 140, under its title. */
    static final Dimension OVERVIEW_SIZE = new Dimension(200, 168);

    /**
     * How far above the zoom's card the Overview's stands: 12px, as its shadow reaches 11px below
     * it and would otherwise fall on the zoom's (1.159.0).
     */
    static final int OVERVIEW_GAP =
            de.fizkarlsruhe.ise.ontoboard.canvas.FloatingCard.SHADOW.bottom + 1;

    /**
     * Where the Overview's face floats on a board this size, given the faces' sizes: at the right
     * edge, above the zoom cluster, 12px in from the edges and {@link #OVERVIEW_GAP} above the
     * zoom.
     */
    static java.awt.Rectangle overviewBounds(int width, int height, Dimension zoom,
            Dimension map) {
        int right = width - 12;
        int bottom = height - 12;
        return new java.awt.Rectangle(right - map.width,
                bottom - zoom.height - OVERVIEW_GAP - map.height, map.width, map.height);
    }

    /**
     * The part of the window nothing floats over (A5, 1.156.0): {@code view} - the viewport, in
     * its own coordinates - less {@code covering}, the open Overview and properties panel there.
     * The largest such rectangle that holds a box of size {@code fit}, or the largest of all.
     */
    static java.awt.Rectangle freeArea(java.awt.Rectangle view,
            java.util.List<java.awt.Rectangle> covering, Dimension fit) {
        java.util.List<java.awt.Rectangle> parts = new ArrayList<java.awt.Rectangle>();
        freeParts(new java.awt.Rectangle(view), covering, parts);
        java.awt.Rectangle largest = null;
        java.awt.Rectangle largestFitting = null;
        for (java.awt.Rectangle part : parts) {
            long area = (long) part.width * part.height;
            if (largest == null || area > (long) largest.width * largest.height) {
                largest = part;
            }
            if (fit != null && part.width >= fit.width && part.height >= fit.height
                    && (largestFitting == null
                            || area > (long) largestFitting.width * largestFitting.height)) {
                largestFitting = part;
            }
        }
        return largestFitting != null ? largestFitting
                : largest != null ? largest : new java.awt.Rectangle(view);
    }

    /** The largest parts of {@code part} that no rectangle of {@code covering} touches. */
    private static void freeParts(java.awt.Rectangle part,
            java.util.List<java.awt.Rectangle> covering, java.util.List<java.awt.Rectangle> into) {
        if (part.width <= 0 || part.height <= 0) {
            return;
        }
        for (java.awt.Rectangle cover : covering) {
            if (cover != null && cover.intersects(part)) {
                int right = part.x + part.width;
                int bottom = part.y + part.height;
                freeParts(new java.awt.Rectangle(part.x, part.y, cover.x - part.x, part.height),
                        covering, into);
                freeParts(new java.awt.Rectangle(cover.x + cover.width, part.y,
                        right - cover.x - cover.width, part.height), covering, into);
                freeParts(new java.awt.Rectangle(part.x, part.y, part.width, cover.y - part.y),
                        covering, into);
                freeParts(new java.awt.Rectangle(part.x, cover.y + cover.height, part.width,
                        bottom - cover.y - cover.height), covering, into);
                return;
            }
        }
        into.add(part);
    }

    /**
     * The view position that puts {@code box} - in the board's pixels - in the middle of
     * {@code free}, the part of the window it is to be seen in, as far as the board's scroll range
     * allows.
     */
    static Point centredIn(java.awt.Rectangle box, java.awt.Rectangle free, Dimension port,
            Dimension board) {
        int x = (int) Math.round(box.getCenterX() - (free.x + free.width / 2.0));
        int y = (int) Math.round(box.getCenterY() - (free.y + free.height / 2.0));
        return new Point(Math.max(0, Math.min(x, Math.max(0, board.width - port.width))),
                Math.max(0, Math.min(y, Math.max(0, board.height - port.height))));
    }

    /**
     * Whether a box of the board is in sight in {@code view}, the window's rectangle on the
     * board, with {@code free} the part of the window nothing floats over.
     */
    static boolean inSight(java.awt.Rectangle box, java.awt.Rectangle view,
            java.awt.Rectangle free) {
        java.awt.Rectangle seen = new java.awt.Rectangle(free);
        seen.translate(view.x, view.y);
        return seen.intersects(box);
    }

    /**
     * The view position nearest to {@code at} that shows {@code box} whole within {@code free},
     * or, when it is larger, from its top-left corner.
     */
    static Point shownWithin(java.awt.Rectangle box, java.awt.Rectangle free, Point at,
            Dimension port, Dimension board) {
        java.awt.Rectangle within = free;
        int x = at.x;
        int y = at.y;
        if (box.width > within.width || box.x - x < within.x) {
            x = box.x - within.x;
        } else if (box.x + box.width - x > within.x + within.width) {
            x = box.x + box.width - within.x - within.width;
        }
        if (box.height > within.height || box.y - y < within.y) {
            y = box.y - within.y;
        } else if (box.y + box.height - y > within.y + within.height) {
            y = box.y + box.height - within.y - within.height;
        }
        return new Point(Math.max(0, Math.min(x, Math.max(0, board.width - port.width))),
                Math.max(0, Math.min(y, Math.max(0, board.height - port.height))));
    }

    /**
     * The part of the board's window that the open Overview and properties panel leave free, in
     * the viewport's coordinates (A5, 1.156.0).
     */
    java.awt.Rectangle freeArea() {
        return freeArea((Dimension) null);
    }

    /** As {@link #freeArea()}, the largest free part that holds a box of size {@code fit}. */
    private java.awt.Rectangle freeArea(Dimension fit) {
        javax.swing.JViewport port = graphComponent.getViewport();
        java.awt.Rectangle view = new java.awt.Rectangle(port.getExtentSize());
        List<java.awt.Rectangle> covering = new ArrayList<java.awt.Rectangle>();
        for (java.awt.Component floating : new java.awt.Component[] {minimapPanel,
            propertiesPanel}) {
            if (floating != null && floating.isVisible() && floating.getParent() != null) {
                // A card covers the board with its face; its shadow is drawn round it.
                java.awt.Rectangle seen = floating
                        instanceof de.fizkarlsruhe.ise.ontoboard.canvas.FloatingCard
                        ? de.fizkarlsruhe.ise.ontoboard.canvas.FloatingCard.faceOf(
                                floating.getBounds())
                        : floating.getBounds();
                covering.add(javax.swing.SwingUtilities.convertRectangle(floating.getParent(),
                        seen, port));
            }
        }
        return freeArea(view, covering, fit);
    }

    /** Puts these cells in the middle of the board's free area (A5, 1.156.0). */
    private void centreInFreeArea(Object... cells) {
        javax.swing.JViewport port = graphComponent.getViewport();
        java.awt.Rectangle box = boxOf(cells);
        if (port == null || box == null) {
            return;
        }
        port.setViewPosition(centredIn(box, freeArea(box.getSize()), port.getExtentSize(),
                graphComponent.getGraphControl().getPreferredSize()));
    }

    /** Scrolls as little as shows this cell whole in the board's free area (A5, 1.156.0). */
    private void showWholeInFreeArea(Object cell) {
        javax.swing.JViewport port = graphComponent.getViewport();
        java.awt.Rectangle box = boxOf(cell);
        if (port == null || box == null) {
            return;
        }
        port.setViewPosition(shownWithin(box, freeArea(box.getSize()), port.getViewPosition(),
                port.getExtentSize(), graphComponent.getGraphControl().getPreferredSize()));
    }

    /** The box of one cell's own shape, or of several cells with their labels; null for none. */
    private java.awt.Rectangle boxOf(Object... cells) {
        if (cells.length == 1) {
            com.mxgraph.view.mxCellState state = graph.getView().getState(cells[0]);
            return state == null ? null : state.getRectangle();
        }
        com.mxgraph.util.mxRectangle box = graph.getView().getBoundingBox(cells);
        return box == null ? null : box.getRectangle();
    }

    /**
     * Opens or closes the properties panel, filled from the ontology as it is now, and hands the
     * keyboard back to the board.
     */
    private void setPropertiesOpen(boolean open) {
        if (open) {
            propertiesPanel.show(de.fizkarlsruhe.ise.ontoboard.model.PropertyOutline.of(
                    getOWLModelManager().getActiveOntology()));
            if (!propertiesPanel.isVisible()) {
                overviewBeforeProperties = minimapPanel.isVisible();
                minimapPanel.setVisible(false);
            }
        } else if (propertiesPanel.isVisible()) {
            minimapPanel.setVisible(overviewBeforeProperties);
        }
        propertiesPanel.setVisible(open);
        if (propertiesButton != null) {
            propertiesButton.setSelected(open);
        }
        java.awt.Container layers = propertiesPanel.getParent();
        if (layers != null) {
            layers.doLayout();
            layers.repaint();
        }
        graphComponent.requestFocusInWindow();
    }

    /**
     * A button that floats over the board and never takes the keyboard.
     *
     * <p>This is the single most likely way to break this canvas. Delete, Escape, Ctrl+Z, Ctrl+F,
     * Ctrl+A and the five zoom keys are all bound on {@code graphComponent}'s
     * {@code WHEN_ANCESTOR_OF_FOCUSED_COMPONENT} input map - so the moment focus moves to a sibling
     * of the graph component, every one of them stops firing: silently, with no error, and nothing
     * on screen to say why. A floating button is exactly such a sibling.
     *
     * <p>Hence both flags and the explicit hand-back at the end of every action.
     */
    private JButton floatingButton(javax.swing.Icon icon, String text, String tooltip,
            final Runnable action) {
        JButton button = icon == null ? new JButton(text) : new JButton(icon);
        button.setToolTipText(tooltip);
        button.setFocusable(false);
        button.setRequestFocusEnabled(false);
        button.setMargin(new java.awt.Insets(2, 6, 2, 6));
        if (action != null) {
            button.addActionListener(a -> {
                action.run();
                graphComponent.requestFocusInWindow();
            });
        }
        return button;
    }

    /** Zoom out, the readout, zoom in, fit, and the key to everything else. */
    private JPanel buildZoomCluster() {
        // A card that floats over the board (1.159.0, the look phase), its buttons flat.
        JPanel cluster = new de.fizkarlsruhe.ise.ontoboard.canvas.FloatingCard(
                new java.awt.FlowLayout(java.awt.FlowLayout.CENTER, 2, 3));

        // U+2212, the minus sign, which is present in Tahoma, Segoe UI and the logical Dialog
        // family - the three this plugin can end up drawing with.
        cluster.add(floatingButton(null, "−", "Zoom out (Ctrl+-)", () -> zoomAt(false, null)));

        zoomReadout = new JButton(CanvasZoom.readout(1.0));
        zoomReadout.setToolTipText("How far the board is zoomed. Click, or Ctrl+0, for 100%.");
        zoomReadout.setFocusable(false);
        zoomReadout.setRequestFocusEnabled(false);
        zoomReadout.addActionListener(a -> {
            zoomToActualSize();
            updateZoomReadout();
            graphComponent.requestFocusInWindow();
        });
        // Wide enough for "400%", so the cluster does not resize as the number changes.
        zoomReadout.setPreferredSize(new Dimension(64, zoomReadout.getPreferredSize().height));
        cluster.add(zoomReadout);

        cluster.add(floatingButton(null, "+", "Zoom in (Ctrl++)", () -> zoomAt(true, null)));
        cluster.add(floatingButton(null, "Fit", "Zoom so the whole board is visible (Ctrl+1). "
                + "Ctrl+2 frames the selection.", this::fitToWindow));
        cluster.add(floatingButton(null, "?", "Every keyboard shortcut and mouse gesture",
                this::showShortcuts));
        return de.fizkarlsruhe.ise.ontoboard.canvas.FlatButtons.flatten(cluster);
    }

    /** The overview, with a header that collapses it. */
    private JPanel buildMinimap() {
        minimapOutline = new mxGraphOutline(graphComponent);
        // The constructor sets antialiasing off, which at a 4% scale is the difference between
        // shapes and grit.
        minimapOutline.setAntiAlias(true);
        minimapOutline.setPreferredSize(new Dimension(200, 140));

        // A card that floats over the board (1.159.0, the look phase): OVERVIEW_SIZE is its face.
        final JPanel panel = new de.fizkarlsruhe.ise.ontoboard.canvas.FloatingCard(
                new BorderLayout());
        panel.setPreferredSize(de.fizkarlsruhe.ise.ontoboard.canvas.FloatingCard.around(
                OVERVIEW_SIZE));

        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        header.setBorder(javax.swing.BorderFactory.createEmptyBorder(2, 8, 2, 2));
        javax.swing.JLabel title = new javax.swing.JLabel("Overview");
        title.setForeground(new java.awt.Color(0x5A, 0x64, 0x70));
        title.setFont(title.getFont().deriveFont(java.awt.Font.PLAIN, 11f));
        header.add(title, BorderLayout.WEST);
        header.add(floatingButton(new CanvasIcons.Caret(), null, "Show or hide the overview",
                () -> setMinimapOpen(!minimapOutline.isVisible(), panel)), BorderLayout.EAST);

        panel.add(header, BorderLayout.NORTH);
        // A little in from the face's edges, so the outline's square corners stay inside its
        // round ones.
        JPanel inset = new JPanel(new BorderLayout());
        inset.setOpaque(false);
        inset.setBorder(javax.swing.BorderFactory.createEmptyBorder(0, 2, 2, 2));
        inset.add(minimapOutline, BorderLayout.CENTER);
        panel.add(inset, BorderLayout.CENTER);
        return de.fizkarlsruhe.ise.ontoboard.canvas.FlatButtons.flatten(panel);
    }

    /**
     * Opens or closes the overview and remembers which.
     *
     * <p>In {@code Preferences} rather than the JSON sidecar, deliberately: whether a panel is open
     * is a property of this person's screen and not of the diagram, and putting it in the sidecar
     * would mean collapsing a panel dirties a file that is committed to somebody's repository.
     */
    private void setMinimapOpen(boolean open, JPanel panel) {
        minimapOutline.setVisible(open);
        // Closed, the face keeps its header's 22 px inside the card's padding.
        panel.setPreferredSize(de.fizkarlsruhe.ise.ontoboard.canvas.FloatingCard.around(
                open ? OVERVIEW_SIZE : new Dimension(OVERVIEW_SIZE.width, 26)));
        panel.revalidate();
        if (panel.getParent() != null) {
            panel.getParent().doLayout();
            panel.getParent().repaint();
        }
        java.util.prefs.Preferences.userNodeForPackage(SchemaCanvasView.class)
                .putBoolean("ontoboard.minimap.open", open);
    }

    // ------------------------------------------------------------------ undo for the board

    /**
     * Remembers the board before an action changes it.
     *
     * <p>Every board-owned mutation calls this first. What counts as board-owned is what the sidecar
     * holds: which terms are shown, where they are, and the sticky notes and frames. Axioms are not,
     * and Ctrl+Z here never touches them - Prot&eacute;g&eacute;'s own undo owns that half, and mixing
     * the two would make one keystroke mean "move that node back" or "retract that axiom" depending on
     * what happened to be last.
     *
     * @param action phrased to complete "Undid: ..." - for instance "adding 7 terms"
     */
    private void rememberBoard(String action) {
        rememberBoard(action, layout);
    }

    /** The same, after an action that may change nothing: the board as it was before it. */
    private void rememberBoard(String action, CanvasLayout before) {
        history.record(action, before);
    }

    /**
     * Ctrl+Z and Ctrl+Shift+Z, on the board only.
     *
     * <p>Bound on the graph component rather than globally, so it cannot fight Prot&eacute;g&eacute;'s
     * undo while the focus is in a class hierarchy or an annotation field. Inside the canvas it is the
     * board's undo, which is the state the canvas is responsible for and the only state that had none.
     */
    private void installUndo() {
        javax.swing.InputMap keys = graphComponent.getInputMap(
                javax.swing.JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT);
        for (int mask : new int[] { java.awt.event.InputEvent.CTRL_DOWN_MASK,
                java.awt.event.InputEvent.META_DOWN_MASK }) {
            keys.put(javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_Z, mask),
                    "ontoboard.undoBoard");
            keys.put(javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_Z,
                    mask | java.awt.event.InputEvent.SHIFT_DOWN_MASK), "ontoboard.redoBoard");
            // Ctrl+Y as well, which is what a Windows user reaches for first.
            keys.put(javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_Y, mask),
                    "ontoboard.redoBoard");
        }
        graphComponent.getActionMap().put("ontoboard.undoBoard",
                new javax.swing.AbstractAction() {
                    private static final long serialVersionUID = 1L;

                    @Override
                    public void actionPerformed(java.awt.event.ActionEvent event) {
                        undoBoardChange();
                    }
                });
        graphComponent.getActionMap().put("ontoboard.redoBoard",
                new javax.swing.AbstractAction() {
                    private static final long serialVersionUID = 1L;

                    @Override
                    public void actionPerformed(java.awt.event.ActionEvent event) {
                        redoBoardChange();
                    }
                });
    }

    /** Steps the board back one action, and says what it did and what it did not. */
    private void undoBoardChange() {
        BoardHistory.Step step = history.undo(layout);
        if (step == null) {
            setStatus("Nothing on the board to undo. Axioms are undone with Protege's own Edit > "
                    + "Undo.");
            return;
        }
        restoreBoard(step.getBoard());
        // The second sentence is the one that matters. A user who has removed a term from the board
        // and deleted a class will otherwise read one keystroke as having reversed both.
        setStatus("Undid: " + step.getAction() + ". The ontology is unchanged - use Protege's "
                + "Edit > Undo for axioms.");
    }

    /** Puts back what the last undo took away. */
    private void redoBoardChange() {
        BoardHistory.Step step = history.redo(layout);
        if (step == null) {
            setStatus("Nothing to redo on the board.");
            return;
        }
        restoreBoard(step.getBoard());
        setStatus("Redid: " + step.getAction() + ". The ontology is unchanged.");
    }

    /**
     * Puts a remembered board back on screen and in the sidecar.
     *
     * <p>{@code copyFrom} rather than assigning the field, because {@code CanvasMembership} and the
     * position capture hold this exact instance. Replacing it would leave membership editing a board
     * nobody draws, which looks like an undo that works and is then undone by the next action.
     */
    private void restoreBoard(CanvasLayout remembered) {
        layout.copyFrom(remembered);
        // An expansion's record refers to terms that may have just left the board, and a collapse
        // offered after an undo would remove terms the user has not expanded.
        expansions.clear();
        refresh();
        saveLayoutTo(layoutFile);
    }

    // ------------------------------------------------------------------ draw an edge, get an axiom

    /**
     * Lets an edge be drawn on the board, and turns the gesture into the question it asked.
     *
     * <p>`docs/feature-parity.md` claimed the plugin could author edges from the canvas while
     * {@code setConnectable(false)} sat in this file, so there was no connection handle to find and the
     * capability was two levels into a context menu. People looked for the handle - it is the gesture
     * every diagram tool has - and concluded the feature was missing.
     *
     * <p>One line here is load-bearing and its default is wrong for this canvas.
     * {@code mxConstants.CONNECT_HANDLE_ENABLED} is {@code false} in JGraphX 4.2.2 - checked, not
     * assumed - and with the handle disabled {@code mxConnectionHandler.isHighlighting()} returns true,
     * which makes a press anywhere in a node's hotspot start a connection instead of moving the node.
     * That would have traded the canvas's most-used gesture for its newest one. With the handle enabled
     * a small square appears on hover, dragging from it draws an edge, and dragging the node itself
     * still moves it.
     *
     * <p>{@code setCreateTarget(false)} because a drag ending on empty canvas must not invent a term.
     * Which class to create, called what, minted from which range, is the {@code New class here...}
     * conversation, not something to infer from where a mouse was let go.
     */
    private void installDragToConnect() {
        graphComponent.setConnectable(true);
        com.mxgraph.swing.handler.mxConnectionHandler handler =
                graphComponent.getConnectionHandler();
        handler.setHandleEnabled(true);
        handler.setCreateTarget(false);
        handler.addListener(mxEvent.CONNECT, (sender, event) -> {
            Object drawn = event.getProperty("cell");
            Object mouse = event.getProperty("event");
            Point where = mouse instanceof MouseEvent
                    ? new Point(((MouseEvent) mouse).getX(), ((MouseEvent) mouse).getY()) : null;
            // Off the handler's own event dispatch: it is still inside the model update that
            // inserted this edge, and the first thing we do is take that edge back out.
            javax.swing.SwingUtilities.invokeLater(() -> edgeWasDrawn(drawn, where));
        });
    }

    /**
     * Asks what a freshly drawn edge means, and removes it either way.
     *
     * <p>The edge mxGraph just inserted is deleted before anything else. Every line on this board is a
     * projection of an axiom - that is the property the whole canvas rests on - and an edge that is
     * only a drawing would be the one line on screen that means nothing, indistinguishable from the
     * ones that do. If an axiom is written, the refresh that follows draws the edge again from the
     * ontology; if the user cancels, there is nothing left behind.
     */
    private void edgeWasDrawn(Object drawn, Point where) {
        if (drawn == null) {
            return;
        }
        String sourceIri = graph.getIdForCell(graph.getModel().getTerminal(drawn, true));
        String targetIri = graph.getIdForCell(graph.getModel().getTerminal(drawn, false));
        graph.getModel().remove(drawn);

        // The rules live in DrawnEdge, where they can be tested. They were four ifs in this method
        // and every one of them exists to stop the same thing - a line on the board with no axiom
        // behind it - which makes them worth stating in one place.
        DrawnEdge.Verdict verdict =
                DrawnEdge.verdictFor(sourceIri, targetIri, membership.asSet());
        if (verdict != DrawnEdge.Verdict.OFFER) {
            if (verdict.getMessage() != null) {
                setStatus(verdict.getMessage());
            }
            return;
        }
        offerAxiomsFor(sourceIri, targetIri, where);
    }

    /**
     * The picker: what the two ends could mean, at the point the edge was dropped.
     *
     * <p>A popup at the cursor rather than a modal, because the answer is one click and a dialog in the
     * middle of the screen for a one-click answer covers the two terms being talked about. The options
     * are built from what the ends are, so the menu cannot offer something that would only produce an
     * error - {@link HierarchyAxioms#applicableTo} decides which single hierarchy link is legal, and a
     * restriction is offered only between two classes.
     *
     * <p>Nothing has been written to the ontology at this point and nothing is drawn, so dismissing the
     * menu is a complete undo. The status line says so, because a vanished edge and a rejected edge
     * look identical.
     */
    private void offerAxiomsFor(String sourceIri, String targetIri, Point where) {
        OWLOntology ontology = getOWLModelManager().getActiveOntology();
        OWLEntity source = entityOnCanvas(ontology, sourceIri);
        OWLEntity target = entityOnCanvas(ontology, targetIri);
        if (source == null || target == null) {
            setStatus("One of those terms is not in this ontology, so nothing can be asserted "
                    + "between them.");
            return;
        }

        JPopupMenu menu = new JPopupMenu();
        String sourceName = nameOnTheBoard(sourceIri);
        String targetName = nameOnTheBoard(targetIri);
        javax.swing.JLabel heading = new javax.swing.JLabel(
                "  " + sourceName + "  \u2192  " + targetName + "  ");
        heading.setFont(heading.getFont().deriveFont(java.awt.Font.BOLD,
                heading.getFont().getSize() - 1f));
        menu.add(heading);
        menu.addSeparator();

        List<DrawnEdge.Option> options = DrawnEdge.optionsFor(ontology, source, target);
        if (options.isEmpty()) {
            // Nothing legal between these two ends. Saying why is the useful answer, and
            // HierarchyAxioms already words it - for instance an individual dragged to a property.
            setStatus(HierarchyAxioms.whyNot(source, target));
            return;
        }
        for (DrawnEdge.Option option : options) {
            if (option == DrawnEdge.Option.HIERARCHY) {
                HierarchyAxioms.Kind kind = HierarchyAxioms.applicableTo(source, target).get(0);
                JMenuItem hierarchy = new JMenuItem(kind.getDisplayName());
                hierarchy.setToolTipText(kind.getExplanation());
                hierarchy.addActionListener(a -> linkHierarchy(source, target));
                menu.add(hierarchy);
            } else {
                JMenuItem relation = new JMenuItem("Related by an object property...");
                relation.setToolTipText("Choose the property and how strong the reading is - some, "
                        + "only, exactly one, and the rest");
                relation.addActionListener(a -> relateWithObjectProperty(sourceIri, targetIri));
                menu.add(relation);
            }
        }

        menu.addSeparator();
        JMenuItem cancel = new JMenuItem("Cancel - write nothing");
        cancel.addActionListener(a -> setStatus("No axiom written, and the edge was not kept."));
        menu.add(cancel);

        setStatus("Drew " + sourceName + " \u2192 " + targetName
                + " - choose what it asserts, or dismiss to write nothing.");
        Point at = where != null ? where : new Point(40, 40);
        menu.show(graphComponent.getGraphControl(), at.x, at.y);
    }

    // ------------------------------------------------------------------ expand and collapse

    /**
     * Puts a term's neighbours on the board, around it, and says how many arrived.
     *
     * <p>All four of the things this now does were missing, and they were the same omission:
     * {@code expandOneHop} returned a count that the caller threw away. So the new terms had no
     * geometry and {@code SchemaGraph.render} laid them in a row along the top of the board - nowhere
     * near the term they neighbour, overlapping whatever was already up there; nothing was saved, so
     * the next refresh moved them again; nothing was said, so an expansion that found nothing looked
     * exactly like one that worked; and nothing remembered what had been added, so there was no way
     * back.
     *
     * <p>The ring is {@link CanvasLayouts#ringOffsets}. Positions are written into the layout
     * <em>before</em> the refresh, because render reads the layout - placing them afterwards would
     * draw them in the wrong place first and move them a frame later.
     */
    private void expandNeighbours(String iri) {
        rememberBoard("expanding " + nameOnTheBoard(iri));
        List<String> added = membership.expandOneHop(getOWLModelManager().getActiveOntology(), iri);
        if (added.isEmpty()) {
            setStatus(nameOnTheBoard(iri) + " has no neighbours that are not already on the board.");
            return;
        }

        placeAround(iri, added);
        expansions.put(iri, new ArrayList<String>(added));
        refresh();
        capturePositions();
        saveLayoutTo(layoutFile);
        setStatus("Expanded " + nameOnTheBoard(iri) + " - " + added.size()
                + (added.size() == 1 ? " neighbour added" : " neighbours added")
                + ". Right-click it to collapse again.");
    }

    /**
     * Takes back exactly what one expansion added.
     *
     * <p>Deliberately not a general undo - that is A5 in the canvas plan and is not done. This removes
     * the terms that this expansion put on the board, which is the promise the menu item makes, and
     * nothing else: a term the user has since moved, annotated or drawn an axiom on is still one this
     * expansion added, and leaving it behind would make "collapse" mean something different every time.
     *
     * <p>Only the board is touched. Anything written to the ontology in between - an axiom drawn
     * between two of these neighbours - stays in the ontology, which is the same rule
     * {@code Remove from canvas} follows.
     */
    private void collapseExpansion(String iri) {
        rememberBoard("collapsing " + nameOnTheBoard(iri));
        List<String> added = expansions.remove(iri);
        if (added == null || added.isEmpty()) {
            setStatus("Nothing to collapse on " + nameOnTheBoard(iri) + ".");
            return;
        }
        int removed = 0;
        for (String neighbour : added) {
            if (membership.remove(neighbour)) {
                removed++;
                // An expansion rooted at a term that is leaving cannot be collapsed later.
                expansions.remove(neighbour);
            }
        }
        refresh();
        capturePositions();
        saveLayoutTo(layoutFile);
        setStatus("Collapsed " + nameOnTheBoard(iri) + " - " + removed
                + (removed == 1 ? " term removed from the board" : " terms removed from the board")
                + ". The ontology is unchanged.");
    }

    /** Of a remembered expansion, the terms that are still drawn. Never null. */
    private List<String> stillOnTheBoard(List<String> remembered) {
        List<String> present = new ArrayList<String>();
        if (remembered != null) {
            for (String iri : remembered) {
                if (membership.contains(iri)) {
                    present.add(iri);
                }
            }
        }
        return present;
    }

    /** Writes ring positions for newly added neighbours into the layout. */
    private void placeAround(String iri, List<String> neighbours) {
        double[] source = boundsOf(iri);
        double centreX = source[0] + source[2] / 2;
        double centreY = source[1] + source[3] / 2;

        List<double[]> offsets = CanvasLayouts.ringOffsets(neighbours.size());
        for (int i = 0; i < neighbours.size() && i < offsets.size(); i++) {
            CanvasLayout.NodeLayout position = new CanvasLayout.NodeLayout();
            position.w = 160;
            position.h = 60;
            // The offset is to the neighbour's centre, so half a node back to its corner.
            position.x = centreX + offsets.get(i)[0] - position.w / 2;
            position.y = centreY + offsets.get(i)[1] - position.h / 2;
            layout.nodes.put(neighbours.get(i), position);
        }
    }

    /** Where a term is, as {@code {x, y, w, h}}, from the live cell or the layout, or the origin. */
    private double[] boundsOf(String iri) {
        Object cell = graph.getCellForId(iri);
        if (cell instanceof com.mxgraph.model.mxCell) {
            com.mxgraph.model.mxGeometry geometry = ((com.mxgraph.model.mxCell) cell).getGeometry();
            if (geometry != null) {
                return new double[] { geometry.getX(), geometry.getY(),
                        geometry.getWidth(), geometry.getHeight() };
            }
        }
        CanvasLayout.NodeLayout stored = layout.nodes.get(iri);
        if (stored != null) {
            return new double[] { stored.x, stored.y,
                    stored.w > 0 ? stored.w : 160, stored.h > 0 ? stored.h : 60 };
        }
        return new double[] { 40, 40, 160, 60 };
    }

    /**
     * What a term is called, for a sentence in the status bar.
     *
     * <p>From the drawn projection, so it is the label the user is looking at. A message that named a
     * term by an IRI the board never shows would be describing something else as far as the reader is
     * concerned.
     */
    private String nameOnTheBoard(String iri) {
        for (CanvasNode node : termsOnTheBoard()) {
            if (node.getId().equals(iri)) {
                return CanvasSearch.nameOf(node);
            }
        }
        return CanvasSearch.localNameOf(iri);
    }

    // ------------------------------------------------------------------ find and zoom

    /**
     * Runs the current query and reports what it found.
     *
     * <p>Centring while typing is the behaviour worth having - you see the term arrive rather than
     * pressing Enter and hoping - but not on the first character, where the best match for "m" is
     * arbitrary and the canvas lurches to it. From two characters on, the view follows the query.
     *
     * @param centreTheBest whether to move the view, which stepping and re-running after an add do
     *     themselves
     */
    private void runSearch(boolean centreTheBest) {
        String query = searchField == null ? "" : searchField.getText();
        searchMatches = CanvasSearch.matches(query, termsOnTheBoard());
        searchCursor = 0;
        searchStepped = false;

        if (query.trim().isEmpty()) {
            say(searchCount, " ", null);
            return;
        }
        if (!searchMatches.isEmpty()) {
            say(searchCount, searchMatches.size() == 1 ? "1 match"
                    : searchMatches.size() + " matches", null);
            if (centreTheBest && query.trim().length() >= 2) {
                goToCurrentMatch();
            }
            return;
        }
        reportNothingFoundOnTheBoard(query, true);
    }

    /**
     * What to say when the board has no match, which is two different situations.
     *
     * <p>"No match" alone is the unhelpful answer, because the two reasons it can be true lead to
     * opposite next actions: the term does not exist and needs creating, or it exists and simply has
     * not been added to the board. Distinguishing them is the whole reason this looks past the board
     * at all.
     */
    private void reportNothingFoundOnTheBoard(String query, boolean inTheStatusLineToo) {
        List<CanvasNode> inTheOntology = CanvasSearch.matches(query, termsInTheOntology(), 1);
        if (inTheOntology.isEmpty()) {
            say(searchCount, "no match", "Nothing in this ontology matches that either.");
            if (inTheStatusLineToo) {
                setStatus("No term matching \"" + query.trim() + "\" - not on the board, and not in "
                        + "this ontology.");
            }
            return;
        }
        String name = CanvasSearch.nameOf(inTheOntology.get(0));
        say(searchCount, "not on board",
                name + " is in the ontology. Ctrl+Enter puts it on the board.");
        if (inTheStatusLineToo) {
            setStatus(name + " is in this ontology but not on the board - Ctrl+Enter adds it.");
        }
    }

    /**
     * Enter and Shift+Enter: the next match, wrapping - except that the first Enter after typing
     * stays on the match typing went to (1.135.1). See CanvasSearch.step.
     */
    private void stepThroughMatches(int delta) {
        if (searchMatches.isEmpty()) {
            // Enter on a query that matched nothing on the board does the obvious thing instead of
            // nothing at all: if the term exists, put it there.
            addBestMatchFromTheOntology();
            return;
        }
        searchCursor = CanvasSearch.step(searchCursor, searchMatches.size(), delta, searchStepped);
        searchStepped = true;
        goToCurrentMatch();
    }

    /**
     * Centres the current match, selects it, and names it.
     *
     * <p>Selecting rather than only scrolling is what makes this more than a camera move: the
     * selection goes out through {@link SelectionBridge} to Prot&eacute;g&eacute;'s own selection, so
     * finding a term on the board also brings up its annotations and its axioms in the panels beside
     * it - and out to collaborators, who see what their colleague is looking at.
     */
    private void goToCurrentMatch() {
        if (searchMatches.isEmpty()) {
            return;
        }
        CanvasNode match = searchMatches.get(searchCursor);
        Object cell = graph.getCellForId(match.getId());
        if (cell == null) {
            // The board was re-rendered between the search and the jump - an edit elsewhere in
            // Protege, or a collaborator removing the term.
            setStatus(CanvasSearch.nameOf(match) + " is no longer on the board.");
            runSearch(false);
            return;
        }
        graph.setSelectionCell(cell);
        centreInFreeArea(cell);
        String position = searchMatches.size() == 1
                ? "" : "(" + (searchCursor + 1) + " of " + searchMatches.size() + ") ";
        setStatus(position + CanvasSearch.nameOf(match) + " - " + match.getId());
    }

    /**
     * Ctrl+Enter: puts the best matching term in the ontology onto the board.
     *
     * <p>Placed at the centre of what the user is currently looking at, not at the origin. A node
     * that arrives off-screen after an explicit request to add it is indistinguishable from nothing
     * happening, which is the bug the drop path was fixed for and would be a new one here.
     */
    private void addBestMatchFromTheOntology() {
        String query = searchField == null ? "" : searchField.getText();
        if (query.trim().isEmpty()) {
            return;
        }
        List<CanvasNode> found = CanvasSearch.matches(query, termsInTheOntology(), 1);
        if (found.isEmpty()) {
            setStatus("No term in this ontology matches \"" + query.trim() + "\".");
            return;
        }
        CanvasNode term = found.get(0);
        if (!membership.add(term.getId())) {
            // Already there - so this is a search that should have matched, and the useful response
            // is to go to it rather than to report a no-op.
            runSearch(true);
            return;
        }

        rememberBoard("adding " + CanvasSearch.nameOf(term));
        // Under its parent when that is on the board, and in free space either way: the middle of
        // the view, where Find had just scrolled to, was often the parent's own box, and a tester
        // found the term drawn on top of it.
        OWLOntology ontology = getOWLModelManager().getActiveOntology();
        double[] near = ontology == null ? null
                : OntologyProjection.besideItsParent(ontology, term.getId(), layout);
        if (near == null) {
            Point where = centreOfTheVisibleCanvas();
            near = OntologyProjection.besideItsParentAt(layout, where.x, where.y);
        }
        CanvasLayout.NodeLayout position = new CanvasLayout.NodeLayout();
        position.x = near[0];
        position.y = near[1];
        position.w = 160;
        position.h = 60;
        layout.nodes.put(term.getId(), position);

        if (arrangesItself() && ontology != null) {
            arrangeEverything(ontology, true);
        } else {
            // In its parent's frame, as New subclass... keeps a new one: a tester found a term
            // brought back this way standing across its frame's border.
            if (ontology != null) {
                for (String parent : OntologyProjection.namedSuperclasses(ontology, term.getId())) {
                    if (layout.nodes.containsKey(parent)) {
                        keepInItsParentsFrame(parent, position);
                        break;
                    }
                }
            }
            refresh();
            saveLayoutTo(layoutFile);
        }
        setStatus("Added " + CanvasSearch.nameOf(term) + " to the board.");
        // Re-run so the count, the selection and the view all describe the board as it now is.
        runSearch(true);
    }

    /** The middle of the visible canvas, in graph coordinates. */
    private Point centreOfTheVisibleCanvas() {
        java.awt.Rectangle visible = graphComponent.getViewport().getViewRect();
        if (visible.width <= 0 || visible.height <= 0) {
            return new Point(40, 40);
        }
        // Half a default node up and left, so the node is centred rather than starting at the centre.
        Point centre = graphPointFromControl(visible.x + visible.width / 2,
                visible.y + visible.height / 2);
        return new Point(Math.max(0, centre.x - 80), Math.max(0, centre.y - 30));
    }

    /** Escape in the Find box: clear it and give the keyboard back to the canvas. */
    private void clearSearch() {
        if (searchField != null) {
            searchField.setText("");
        }
        searchMatches = Collections.emptyList();
        searchCursor = 0;
        searchStepped = false;
        say(searchCount, " ", null);
        graphComponent.requestFocusInWindow();
    }

    /**
     * The query in the Find box run again on the board as now drawn, without moving the view or
     * the status line (1.135.1, Windows study rehearsal). The count was worked out only as the box
     * was typed in, so after an import brought the term in it still said "no match".
     */
    private void searchAgainQuietly() {
        String query = searchField == null ? "" : searchField.getText();
        if (query.trim().isEmpty()) {
            return;
        }
        String wasOn = searchMatches.isEmpty() ? null
                : searchMatches.get(Math.min(searchCursor, searchMatches.size() - 1)).getId();
        searchMatches = CanvasSearch.matches(query, termsOnTheBoard());
        int still = CanvasSearch.indexOf(searchMatches, wasOn);
        searchCursor = Math.max(0, still);
        if (still < 0) {
            searchStepped = false;
        }
        if (searchMatches.isEmpty()) {
            reportNothingFoundOnTheBoard(query, false);
        } else {
            say(searchCount, searchMatches.size() == 1 ? "1 match"
                    : searchMatches.size() + " matches", null);
        }
    }

    /** The terms drawn on the board, which is what Find searches first. */
    private List<CanvasNode> termsOnTheBoard() {
        return rendered == null ? Collections.<CanvasNode>emptyList() : rendered.getNodes();
    }

    /**
     * Every term in the ontology, built on demand and kept while nothing changes what it holds.
     *
     * <p>Only reached when the board has no match, so the common case - searching for something that
     * is on screen - never walks the ontology. Imports included, so "not on the board" is answered
     * about the ontology the user is working in rather than about the edit file alone - and so
     * Ctrl+Enter can draw an imported term, which it now can.
     */
    private List<CanvasNode> termsInTheOntology() {
        return termsToFind.of(getOWLModelManager().getActiveOntology());
    }

    /**
     * Every term in an ontology, with its label, for Find: built when first asked for and kept until
     * an edit can change it (1.135.1 review). Every drawing of the board threw it away, and a
     * drawing follows every edit, so with a query in the Find box that nothing on the board matched,
     * each edit anywhere in Protégé read the label of every term in the imports closure again, on
     * the event thread.
     *
     * <p>An edit can change it when it adds a term or takes the last mention of one away, or adds or
     * takes away an rdfs:label, in the ontology or anything it imports; and any change that is not an
     * axiom's - an import, above all - is taken to. The board's own listener reports each edit to
     * {@link #changed}; another ontology made active is built for afresh.
     */
    static final class TermsToFind {
        private final java.util.function.Function<OWLOntology, List<CanvasNode>> build;
        // Volatile, and no lock: an import's changes are heard on the thread that applied them,
        // which may hold the ontology's lock. A list dropped meanwhile is only built once more.
        private volatile List<CanvasNode> terms;
        private volatile java.util.Set<String> ids;
        private volatile OWLOntology builtFor;

        TermsToFind(java.util.function.Function<OWLOntology, List<CanvasNode>> build) {
            this.build = build;
        }

        List<CanvasNode> of(OWLOntology active) {
            List<CanvasNode> listed = terms;
            if (listed == null || builtFor != active) {
                listed = build.apply(active);
                java.util.Set<String> named = new java.util.HashSet<String>();
                for (CanvasNode term : listed) {
                    named.add(term.getId());
                }
                ids = named;
                builtFor = active;
                terms = listed;
            }
            return listed;
        }

        /** These changes, applied: the list goes when they can change it. */
        void changed(List<? extends OWLOntologyChange> changes, OWLOntology active) {
            if (terms != null && (builtFor != active || changeWhatFindFinds(changes, active, ids))) {
                forget();
            }
        }

        void forget() {
            terms = null;
            ids = null;
            builtFor = null;
        }

        /** Whether these changes, applied already, can change what {@link #of} holds. */
        static boolean changeWhatFindFinds(List<? extends OWLOntologyChange> changes,
                OWLOntology active, java.util.Set<String> listed) {
            if (active == null || listed == null || changes == null) {
                return true;
            }
            java.util.Set<OWLOntology> closure = active.getImportsClosure();
            for (OWLOntologyChange change : changes) {
                if (!closure.contains(change.getOntology())) {
                    continue;
                }
                if (!(change instanceof org.semanticweb.owlapi.model.OWLAxiomChange)) {
                    return true;
                }
                org.semanticweb.owlapi.model.OWLAxiom axiom =
                        ((org.semanticweb.owlapi.model.OWLAxiomChange) change).getAxiom();
                if (axiom instanceof org.semanticweb.owlapi.model.OWLAnnotationAssertionAxiom
                        && ((org.semanticweb.owlapi.model.OWLAnnotationAssertionAxiom) axiom)
                                .getProperty().isLabel()) {
                    return true;
                }
                for (OWLEntity entity : axiom.getSignature()) {
                    if (!entity.isOWLClass() && !entity.isOWLNamedIndividual()
                            && !entity.isOWLObjectProperty() && !entity.isOWLDataProperty()) {
                        continue;
                    }
                    boolean present = active.containsEntityInSignature(entity,
                            org.semanticweb.owlapi.model.parameters.Imports.INCLUDED);
                    if (present != listed.contains(entity.getIRI().toString())) {
                        return true;
                    }
                }
            }
            return false;
        }
    }

    /** Text and tooltip together, because a label whose text is cut off needs the tooltip. */
    static void say(javax.swing.JComponent label, String text, String tooltip) {
        if (label instanceof javax.swing.JLabel) {
            ((javax.swing.JLabel) label).setText(text);
        } else if (label instanceof javax.swing.text.JTextComponent) {
            ((javax.swing.text.JTextComponent) label).setText(text);
        }
        if (label != null) {
            label.setToolTipText(tooltip);
        }
    }

    /**
     * Zooms so the whole board is visible.
     *
     * <p>The one thing to get right here is a unit: {@code mxGraphView.getGraphBounds()} reports the
     * board in <em>scaled</em> pixels, so dividing by the current scale is what makes Fit mean the
     * same thing from 40% as from 100%. Without it the arithmetic is right at 100% and wrong
     * everywhere else, which is a bug that survives every manual test that starts from 100%.
     */
    private void fitToWindow() {
        fitTo(graph.getView().getGraphBounds(), false, "the board");
    }

    /**
     * Frames whatever is selected, magnifying if it is small.
     *
     * <p>The one case where zooming past 1:1 is right: framing a single node in a large window is
     * the whole point of asking for it, where fitting the board past 1:1 would be a zoom level
     * nobody requested.
     */
    private void fitToSelection() {
        Object[] selected = graph.getSelectionCells();
        if (selected == null || selected.length == 0) {
            setStatus("Select something first - Ctrl+2 frames whatever is selected.");
            return;
        }
        fitTo(graph.getView().getBoundingBox(selected), true,
                selected.length == 1 ? "the selection" : selected.length + " selected");
    }

    /**
     * Zooms and scrolls so {@code bounds} fills the window.
     *
     * <p>The one thing to get right here is a unit: {@code mxGraphView} reports bounds in
     * <em>scaled</em> pixels, so dividing by the current scale is what makes this mean the same
     * thing from 40% as from 100%. Without it the arithmetic is right at 100% and wrong everywhere
     * else, which is a bug that survives every manual test that starts from 100%.
     */
    private void fitTo(com.mxgraph.util.mxRectangle bounds, boolean allowMagnify, String what) {
        java.awt.Rectangle window = graphComponent.getViewport().getViewRect();
        double scale = graph.getView().getScale();
        double zoom = scale <= 0 ? 1 : scale;
        if (bounds == null || bounds.getWidth() <= 0 || bounds.getHeight() <= 0) {
            setStatus("Nothing on the board to fit.");
            return;
        }

        double fitted = allowMagnify
                ? CanvasZoom.scaleToFill(bounds.getWidth() / zoom, bounds.getHeight() / zoom,
                        window.getWidth(), window.getHeight())
                : CanvasZoom.scaleToFit(bounds.getWidth() / zoom, bounds.getHeight() / zoom,
                        window.getWidth(), window.getHeight());
        graphComponent.zoomTo(fitted, false);
        giveTheBoardRoomToPan(false);

        // Then bring the content itself into view: fitting the scale without scrolling leaves a board
        // that starts at x=2000 exactly as invisible as it was, only smaller.
        double ratio = fitted / zoom;
        graphComponent.getGraphControl().scrollRectToVisible(new java.awt.Rectangle(
                (int) (bounds.getX() * ratio), (int) (bounds.getY() * ratio),
                (int) (bounds.getWidth() * ratio), (int) (bounds.getHeight() * ratio)));
        updateZoomReadout();
        setStatus(CanvasZoom.fitted(what, fitted));
    }

    /**
     * Keeps the readout honest however the zoom changed.
     *
     * <p>Bound to the view rather than to the wheel handler and the two buttons, so a zoom from
     * anywhere - the outline panel, a future keyboard shortcut, mxGraph itself - updates it. A readout
     * that is right only when you zoom the way its author expected is worse than none.
     */
    private void installZoomReadout() {
        mxIEventListener onScale = (sender, event) -> updateZoomReadout();
        graph.getView().addListener(mxEvent.SCALE, onScale);
        graph.getView().addListener(mxEvent.SCALE_AND_TRANSLATE, onScale);
        updateZoomReadout();
    }

    /** Puts the current scale in the status bar. */
    private void updateZoomReadout() {
        double scale = graph.getView().getScale();
        if (zoomReadout != null) {
            zoomReadout.setText(CanvasZoom.readout(scale));
        }
        // A line the zoom, Fit or Arrange wrote names this zoom: "...at 26%" stayed with the board
        // at 46% (1.135.1). Fit and Arrange say theirs after the zoom, so theirs win. Any other
        // line is left as it is, Relate's "...at 80%. File > Save keeps it." too (1.135.1 review).
        if (boardStatus != null) {
            String said = boardStatus.getText();
            String now = CanvasZoom.afterZoom(said, scale);
            if (now != null && !now.equals(said)) {
                setStatus(now);
            }
        }
    }

    // ------------------------------------------------------------------ interaction

    /**
     * Rubberband selection, and multiple selection generally.
     *
     * <p>Whether a press starts a marquee is {@link CanvasGesture}'s decision, shared with
     * {@code CollaborativeGraphComponent.isPanningEvent} so that the two cannot both claim the
     * same drag - or both decline it, which would make the gesture do nothing at all. Ctrl-click
     * to add one node at a time needs no code here; mxGraph does it, but only once the graph
     * allows more than one cell to be selected, which {@code mxGraphSelectionModel} has to be
     * told.
     *
     * <p>Three explicit tests rather than belt-and-braces. {@code mxRubberband.mousePressed} in
     * 4.2.2 checks isConsumed, isEnabled, isRubberbandTrigger and isPopupTrigger and never asks
     * what is under the cursor or which button was pressed - {@code isRubberbandTrigger} is
     * literally {@code return true}. It behaved only because the handlers registered before it
     * consume the event first, and depending on registration order is a thing to do deliberately
     * or not at all.
     */
    private void installSelection() {
        graph.getSelectionModel().setSingleSelection(false);
        new com.mxgraph.swing.handler.mxRubberband(graphComponent) {
            @Override
            public void mousePressed(java.awt.event.MouseEvent event) {
                CollaborativeGraphComponent board = (CollaborativeGraphComponent) graphComponent;
                if (javax.swing.SwingUtilities.isLeftMouseButton(event)
                        && CanvasGesture.leftDragSelects(board.getGestureMode(),
                                board.isSpaceHeld(),
                                event.isShiftDown() || event.isControlDown(),
                                board.isOnSomethingToDrag(event))) {
                    super.mousePressed(event);
                }
            }
        };
    }

    /**
     * The wheel and two fingers (1.159.0, N11): a mouse's wheel zooms about the pointer, two
     * fingers on a trackpad or a Magic Mouse move the board, and a pinch, Cmd + scroll or
     * Ctrl + scroll zooms on any device - {@link WheelGesture} reads which is which.
     *
     * <p>mxGraph zooms on Ctrl+wheel and leaves a plain wheel to scroll; until 1.159.0 every wheel
     * event zoomed one step, so on a Mac each small step of a two-finger scroll zoomed the board in
     * or out (the user's report). Wheel scrolling stays off on the scroll pane, because a wheel
     * still zooms; the board's moves are made here, as far as the fingers went.
     */
    private void installWheelZoom() {
        graphComponent.setWheelScrollingEnabled(false);
        // M28 (1.160.0): the first scroll Auto reads as a touchpad on Windows or Linux says so.
        graphComponent.addMouseWheelListener(WheelGesture.listener(WheelGesture.forThisComputer(),
                SchemaCanvasView::pointingDevice, this::zoomBy, this::moveBoardBy,
                this::setStatus));
    }

    /** Zooms by {@code factor} about the pointer: a wheel's notch, a pinch's or a scroll's share. */
    private void zoomBy(double factor, java.awt.event.MouseEvent event) {
        javax.swing.JViewport port = graphComponent.getViewport();
        zoomAround(CanvasZoom.clamp(graph.getView().getScale() * factor),
                javax.swing.SwingUtilities.convertPoint(
                        (java.awt.Component) event.getSource(), event.getPoint(), port));
    }

    /** Where the view goes when steps come faster than Swing settles them; see BoardScroll. */
    private final BoardScroll boardScroll = new BoardScroll();

    /**
     * Moves the board by {@code dx}, {@code dy} pixels - two fingers on a trackpad - as far as the
     * room a drag has (see {@link CanvasPan}).
     */
    private void moveBoardBy(double dx, double dy) {
        javax.swing.JViewport port = graphComponent.getViewport();
        java.awt.Dimension size = graphComponent.getGraphControl().getPreferredSize();
        java.awt.Point to = boardScroll.move(port.getViewPosition(), dx, dy,
                Math.max(0, size.width - port.getWidth()), Math.max(0, size.height - port.getHeight()));
        if (to != null) {
            port.setViewPosition(to);
        }
    }

    /**
     * Zooms one step, keeping the point under the cursor under the cursor.
     *
     * <p>Two faults this replaces. {@code mxGraphComponent.centerZoom} defaults to true and was never
     * set, so the board zoomed towards the middle of the viewport: on a 3694px board the node you
     * were pointing at slid off the screen at every click, which is the opposite of what pointing at
     * it means. And {@code mxGraphComponent.zoom} is guarded only by {@code newScale > 0.04} with no
     * upper bound, so the wheel ran to 800% while {@link CanvasZoom#MAX_SCALE} documented a ceiling
     * of 400% that nothing enforced.
     *
     * <p>The arithmetic is exact rather than approximate: {@code zoomTo} calls
     * {@code scaleAndTranslate(newScale, 0, 0)} whenever page view is off - it is, and nothing here
     * turns it on - so the view translate is permanently (0,0) and a graph point's pixel is exactly
     * its coordinate times the scale.
     *
     * @param event where the cursor is, or null to zoom about the selection or the board's content
     */
    private void zoomAt(boolean in, java.awt.event.MouseEvent event) {
        double scale = graph.getView().getScale();
        double target = CanvasZoom.clamp(in
                ? scale * graphComponent.getZoomFactor()
                : scale / graphComponent.getZoomFactor());
        javax.swing.JViewport port = graphComponent.getViewport();
        zoomAround(target, event == null ? zoomAnchor()
                : javax.swing.SwingUtilities.convertPoint(
                        (java.awt.Component) event.getSource(), event.getPoint(), port));
    }

    /** 100%, about the selection or the board's content - Ctrl+0 and the zoom button. */
    private void zoomToActualSize() {
        zoomAround(1.0, zoomAnchor());
    }

    /**
     * Where a zoom from a button or a key keeps still: the selection, when it is in view, or else
     * the middle of the part of the board's content that is - not the middle of the window.
     *
     * <p>Found by a tester: after Fit the board filled the top of the window, + zoomed about the
     * middle of the window, which was empty board, and after three presses no box was in sight;
     * the 100% button went to the board's top-left corner rather than to the box selected.
     */
    private java.awt.Point zoomAnchor() {
        // A box rather than the middle of what is in view (1.135.1, Windows study rehearsal):
        // after Fit that middle lay in the empty band between two frames. See CanvasZoom.anchor.
        java.awt.Rectangle view = graphComponent.getViewport().getViewRect();
        Object[] selected = graph.getSelectionCells();
        com.mxgraph.util.mxRectangle around = selected != null && selected.length > 0
                ? graph.getView().getBoundingBox(selected) : null;
        com.mxgraph.util.mxRectangle content = graph.getView().getGraphBounds();
        List<java.awt.Rectangle> boxes = new ArrayList<java.awt.Rectangle>();
        for (CanvasNode node : termsOnTheBoard()) {
            Object cell = graph.getCellForId(node.getId());
            // Boxes only: a property drawn as an arrow is an edge, as wide as the board.
            if (cell == null || !graph.getModel().isVertex(cell)) {
                continue;
            }
            com.mxgraph.view.mxCellState state = graph.getView().getState(cell);
            if (state != null) {
                boxes.add(state.getRectangle());
            }
        }
        return CanvasZoom.anchor(view, around == null ? null : around.getRectangle(),
                content == null || content.getWidth() <= 0 ? null : content.getRectangle(), boxes);
    }

    /**
     * Pinch to zoom on a Mac trackpad, about the pointer, by as much as the fingers moved.
     *
     * <p>A pinch reaches Java as macOS's own magnification gesture rather than as a wheel event,
     * so the wheel zoom never heard it; {@link PinchZoom} says why it is reached the way it is.
     * Continuous rather than in the wheel's steps, because a pinch is: each report is a small
     * fraction, and stepping a fifth at a time on each of them would leap.
     */
    private void installPinchZoom() {
        String why = PinchZoom.install(graphComponent, magnification -> {
            javax.swing.JViewport port = graphComponent.getViewport();
            java.awt.Point pointer = port.getMousePosition();
            zoomAround(CanvasZoom.clamp(graph.getView().getScale() * (1 + magnification)),
                    pointer != null ? pointer
                            : new java.awt.Point(port.getWidth() / 2, port.getHeight() / 2));
        });
        if (why == null) {
            LOGGER.info("OntoBoard: pinch to zoom installed on the canvas");
        } else if (!"not a Mac".equals(why)) {
            LOGGER.info("OntoBoard: pinch to zoom not available - {}", why);
        }
    }

    /** Zooms to {@code target}, keeping the point at {@code inPort} where it is on screen. */
    private void zoomAround(double target, final java.awt.Point inPort) {
        double scale = graph.getView().getScale();
        if (target == scale) {
            return;
        }
        final javax.swing.JViewport port = graphComponent.getViewport();
        // From the last zoom's plan while its position waits to be set (1.159.0, N11): a pinch
        // or Cmd + scroll zooms dozens of times a second. See BoardScroll.
        boardScroll.zoom(port.getViewPosition(), inPort, target / scale);
        double wasX = graph.getView().getTranslate().getX();
        double wasY = graph.getView().getTranslate().getY();
        try {
            graphComponent.zoomTo(target, false);
            // zoomTo calls scaleAndTranslate(newScale, 0, 0) whenever page view is off, which it
            // is - so it throws the board's translate away and the content above the origin goes
            // out of reach again. Measured: (-250,-175) became (0,0) on one zoom.
            giveTheBoardRoomToPan(false);
            // And the drawing moves with a translate that changed: its margin is in pixels, so in
            // board units it is another at another scale. Measured in the N11 hand check, pizza at
            // 100 %: the point under the pointer slid 8 pixels on one notch, 20 board units on three.
            boardScroll.move(port.getViewPosition(),
                    (graph.getView().getTranslate().getX() - wasX) * target,
                    (graph.getView().getTranslate().getY() - wasY) * target, 0, 0);
        } finally {
            // After the component has finished: zoomTo defers its own scrollbar maintenance to an
            // invokeLater, so a scroll position set synchronously here would simply be
            // overwritten. Always, so that no plan waits for ever and swallows the moves.
            javax.swing.SwingUtilities.invokeLater(new Runnable() {
                @Override
                public void run() {
                    java.awt.Dimension size = graphComponent.getGraphControl().getPreferredSize();
                    java.awt.Point to = boardScroll.settle(Math.max(0, size.width - port.getWidth()),
                            Math.max(0, size.height - port.getHeight()));
                    if (to != null) {
                        port.setViewPosition(to);
                    }
                }
            });
        }
    }

    /**
     * Delete removes the selection from the canvas, and Escape clears it.
     *
     * <p>Delete removes from the <em>board</em>, not from the ontology. Retracting an axiom is a
     * separate, confirmed action, and a keystroke that silently deleted classes from someone's
     * ontology - with a collaborator watching them vanish - is not a keystroke worth having. The
     * status line says which of the two happened, because "delete" reasonably means either.
     */
    private void installKeyboardShortcuts() {
        javax.swing.InputMap keys =
                graphComponent.getInputMap(javax.swing.JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT);
        // TAB, as in a mind map: a subclass of the selected class. Swing spends Tab on moving the
        // focus before any binding sees it, so on the board itself focus moves with Ctrl+Tab.
        graphComponent.getGraphControl().setFocusTraversalKeys(
                java.awt.KeyboardFocusManager.FORWARD_TRAVERSAL_KEYS,
                java.util.Collections.singleton(javax.swing.KeyStroke.getKeyStroke(
                        java.awt.event.KeyEvent.VK_TAB, java.awt.event.InputEvent.CTRL_DOWN_MASK)));
        graphComponent.getGraphControl().setFocusTraversalKeys(
                java.awt.KeyboardFocusManager.BACKWARD_TRAVERSAL_KEYS,
                java.util.Collections.singleton(javax.swing.KeyStroke.getKeyStroke(
                        java.awt.event.KeyEvent.VK_TAB, java.awt.event.InputEvent.CTRL_DOWN_MASK
                                | java.awt.event.InputEvent.SHIFT_DOWN_MASK)));
        keys.put(javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_TAB, 0),
                "ontoboard.newSubclass");
        graphComponent.getActionMap().put("ontoboard.newSubclass",
                new javax.swing.AbstractAction() {
                    private static final long serialVersionUID = 1L;

                    @Override
                    public void actionPerformed(java.awt.event.ActionEvent event) {
                        newSubclassOfSelection();
                    }
                });
        // Enter, also as in a mind map: a sibling of the selected class.
        keys.put(javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ENTER, 0),
                "ontoboard.newSibling");
        graphComponent.getActionMap().put("ontoboard.newSibling",
                new javax.swing.AbstractAction() {
                    private static final long serialVersionUID = 1L;

                    @Override
                    public void actionPerformed(java.awt.event.ActionEvent event) {
                        newSiblingOfSelection();
                    }
                });
        keys.put(javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_DELETE, 0),
                "ontoboard.removeFromCanvas");
        keys.put(javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_BACK_SPACE, 0),
                "ontoboard.removeFromCanvas");
        graphComponent.getActionMap().put("ontoboard.removeFromCanvas",
                new javax.swing.AbstractAction() {
                    private static final long serialVersionUID = 1L;

                    @Override
                    public void actionPerformed(java.awt.event.ActionEvent event) {
                        reportRemoval(removeSelectionFromCanvas());
                    }
                });

        // Escape clears the selection. Documented in the testing guide and simply absent, so the
        // only way out of a rubber-band selection was to click empty canvas and hope not to hit a
        // node - with Delete one keystroke away from removing whatever was still selected.
        // Ctrl+F from the canvas, because the point of a find box is not having to reach for the
        // mouse. Both masks rather than Toolkit.getMenuShortcutKeyMask(), which is deprecated on the
        // newer of the two Java versions this plugin is built for.
        for (int mask : new int[] { java.awt.event.InputEvent.CTRL_DOWN_MASK,
                java.awt.event.InputEvent.META_DOWN_MASK }) {
            keys.put(javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_F, mask),
                    "ontoboard.find");
        }
        graphComponent.getActionMap().put("ontoboard.find",
                new javax.swing.AbstractAction() {
                    private static final long serialVersionUID = 1L;

                    @Override
                    public void actionPerformed(java.awt.event.ActionEvent event) {
                        if (searchField != null) {
                            searchField.requestFocusInWindow();
                            searchField.selectAll();
                        }
                    }
                });

        // Space held pans, which is the gesture every canvas application uses and the one this
        // canvas took away from a plain drag. Bound on press and on release, with the cursor saying
        // which mode the board is in - without that the only feedback is that dragging does
        // something different, which is how a deliberate inversion reads as a fault.
        keys.put(javax.swing.KeyStroke.getKeyStroke(
                java.awt.event.KeyEvent.VK_SPACE, 0, false), "ontoboard.panOn");
        keys.put(javax.swing.KeyStroke.getKeyStroke(
                java.awt.event.KeyEvent.VK_SPACE, 0, true), "ontoboard.panOff");
        graphComponent.getActionMap().put("ontoboard.panOn", holdSpace(true));
        graphComponent.getActionMap().put("ontoboard.panOff", holdSpace(false));

        // H and V, the keys every canvas application uses for the hand and the pointer. Without a
        // modifier, so Ctrl+V still pastes wherever Protege pastes.
        bindOnCanvas("ontoboard.gesture.pan", java.awt.event.KeyEvent.VK_H, 0,
                () -> applyGestureMode(CanvasGesture.Mode.PAN, true));
        bindOnCanvas("ontoboard.gesture.select", java.awt.event.KeyEvent.VK_V, 0,
                () -> applyGestureMode(CanvasGesture.Mode.SELECT, true));

        // P pins the selection's tooltip open, Shift+P clears them all. A hover tooltip vanishes
        // when the pointer leaves, so comparing two terms - what each is a subclass of, what each
        // is disjoint from - is otherwise a matter of memory.
        bindOnCanvas("ontoboard.pin", java.awt.event.KeyEvent.VK_P, 0, this::pinSelection);
        bindOnCanvas("ontoboard.unpinAll", java.awt.event.KeyEvent.VK_P,
                java.awt.event.InputEvent.SHIFT_DOWN_MASK, this::unpinAll);

        keys.put(javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ESCAPE, 0),
                "ontoboard.clearSelection");
        graphComponent.getActionMap().put("ontoboard.clearSelection",
                new javax.swing.AbstractAction() {
                    private static final long serialVersionUID = 1L;

                    @Override
                    public void actionPerformed(java.awt.event.ActionEvent event) {
                        // Escape again, with nothing selected, leaves Show only this.
                        if (graph.isSelectionEmpty()) {
                            showWholeBoard();
                        }
                        graph.clearSelection();
                    }
                });
    }

    /**
     * Whether the first-run hint may take the board's status line.
     *
     * <p>A pure function because the interesting case is not the hint: {@code boardStatus} starts as a
     * single space, which is not the same as empty, and {@code loadLayoutForActiveOntology} runs first
     * and may already have written "the saved arrangement could not be read" there. That sentence
     * carries a file the user has to go and look at, and it must outrank a hint about the mouse.
     *
     * <p>Yielding is safe because the caller only marks the hint seen when it shows: a hint worth
     * showing once is worth showing next session instead.
     */
    static boolean firstRunHintFits(boolean alreadySeen, String boardMessage) {
        return !alreadySeen && (boardMessage == null || boardMessage.trim().isEmpty());
    }

    /**
     * The first-run hint, for the device in hand (1.159.0, N11): on a trackpad or a Magic Mouse
     * two fingers move the board and a pinch or Cmd + scroll (Ctrl + scroll) zooms; a wheel zooms.
     */
    static String firstRunHint(boolean touch, boolean mac) {
        if (touch) {
            return "Drag or use two fingers to move the board, Shift-drag to select a region, pinch or "
                    + (mac ? "Cmd" : "Ctrl") + " + scroll to zoom, double-click for a new class. "
                    + "Press ? on the board for every shortcut.";
        }
        return "Drag to move the board, Shift-drag to select a region, wheel to zoom, "
                + "double-click for a new class. Press ? on the board for every shortcut.";
    }

    /** The space-bar action, in both directions, with the cursor to match. */
    /**
     * Switches what a plain drag does, remembers it, and says so.
     *
     * <p>Remembered per user rather than per board: it is a preference about how somebody works,
     * not a property of a diagram, and resetting it on every ontology would make it useless.
     *
     * @param announce whether to put the new meaning on the status line. False when restoring the
     *     stored choice at startup, where it would push aside whatever the board had to say about
     *     the ontology just loaded.
     */
    private void applyGestureMode(CanvasGesture.Mode mode, boolean announce) {
        CanvasGesture.Mode chosen = mode == null ? CanvasGesture.DEFAULT : mode;
        ((CollaborativeGraphComponent) graphComponent).setGestureMode(chosen);
        if (panButton != null) {
            panButton.setSelected(chosen == CanvasGesture.Mode.PAN);
        }
        if (selectButton != null) {
            selectButton.setSelected(chosen == CanvasGesture.Mode.SELECT);
        }
        java.util.prefs.Preferences.userNodeForPackage(SchemaCanvasView.class)
                .put(CanvasGesture.PREFERENCE_KEY, chosen.name());
        if (announce) {
            setStatus(chosen.getHelp());
        }
    }

    /**
     * Pins the selected cells' tooltips open, or unpins ones already pinned.
     *
     * <p>Works on the selection rather than on what is under the pointer, so it can be reached
     * from the keyboard and so selecting two terms and pressing P puts both side by side - which
     * is the whole reason OntoGraf has the feature.
     */
    private void pinSelection() {
        Object[] selected = graph.getSelectionCells();
        if (selected == null || selected.length == 0) {
            setStatus("Select a term, then press P to keep its details on screen.");
            return;
        }
        de.fizkarlsruhe.ise.ontoboard.canvas.PinnedTooltips pins =
                ((CollaborativeGraphComponent) graphComponent).getPins();
        int opened = 0;
        for (Object cell : selected) {
            if (cell instanceof com.mxgraph.model.mxCell
                    && pins.toggle(((com.mxgraph.model.mxCell) cell).getId())) {
                opened++;
            }
        }
        graphComponent.getGraphControl().repaint();
        setStatus(opened > 0
                ? "Pinned. " + pins.size() + " of " + de.fizkarlsruhe.ise.ontoboard.canvas
                        .PinnedTooltips.MOST_PINNED + " open - Shift+P clears them."
                : "Unpinned. " + pins.size() + " still open.");
    }

    /** Closes every pinned card. */
    private void unpinAll() {
        de.fizkarlsruhe.ise.ontoboard.canvas.PinnedTooltips pins =
                ((CollaborativeGraphComponent) graphComponent).getPins();
        if (pins.isEmpty()) {
            setStatus("Nothing is pinned. Select a term and press P.");
            return;
        }
        pins.clear();
        graphComponent.getGraphControl().repaint();
        setStatus("Cleared the pinned details.");
    }

    private javax.swing.Action holdSpace(final boolean held) {
        return new javax.swing.AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(java.awt.event.ActionEvent event) {
                ((CollaborativeGraphComponent) graphComponent).setSpaceHeld(held);
                graphComponent.getGraphControl().setCursor(java.awt.Cursor.getPredefinedCursor(
                        held ? java.awt.Cursor.MOVE_CURSOR : java.awt.Cursor.DEFAULT_CURSOR));
            }
        };
    }

    /** The shortcut list, which is what makes the inverted pan gesture defensible. */
    private void showShortcuts() {
        JOptionPane.showMessageDialog(this, shortcutsShown(), "Canvas shortcuts",
                JOptionPane.PLAIN_MESSAGE);
    }

    /**
     * What the shortcuts dialog shows: the list, scrolled when it is taller than the screen allows
     * - with the wheel's three rows (1.159.0) its OK was below a 720-pixel screen.
     */
    static java.awt.Component shortcutsShown() {
        Dimension usable;
        try {
            usable = java.awt.GraphicsEnvironment.isHeadless() ? new Dimension(1280, 680)
                    : java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment()
                            .getMaximumWindowBounds().getSize();
        } catch (RuntimeException cannotAsk) {
            usable = new Dimension(1280, 680);
        }
        return shortcutsShownOn(usable);
    }

    /**
     * The shortcuts as shown on a screen whose windows can be {@code usable} big (1.159.0): in
     * two columns where their dialog fits its width, in one where not - a 1152 x 720 screen at
     * 300% had two columns 1,263 px wide - and scrolled when taller than {@code TallForm}
     * allows there.
     */
    static java.awt.Component shortcutsShownOn(Dimension usable) {
        de.fizkarlsruhe.ise.ontoboard.canvas.ShortcutsPanel panel =
                new de.fizkarlsruhe.ise.ontoboard.canvas.ShortcutsPanel();
        if (dialogWidth(panel) > usable.width) {
            panel = new de.fizkarlsruhe.ise.ontoboard.canvas.ShortcutsPanel(1);
        }
        return de.fizkarlsruhe.ise.ontoboard.menu.TallForm.scrolledIfTallerThan(panel,
                de.fizkarlsruhe.ise.ontoboard.menu.TallForm.tallestUnscrolledOn(usable.height));
    }

    /** How wide the message dialog showing {@code shown} is, a window's frame included. */
    static int dialogWidth(javax.swing.JComponent shown) {
        // A window's frame adds 8 px a side on Windows.
        return new JOptionPane(shown, JOptionPane.PLAIN_MESSAGE).getPreferredSize().width + 16;
    }

    /**
     * Says what Delete did, in one sentence, and whether the ontology was touched.
     *
     * <p>That last clause carries more weight here than in most software. "Removed from the board"
     * and "deleted from the ontology" look identical on a canvas - the node disappears either way -
     * and the current interface distinguished them nowhere. A curator who believes they have retired
     * a term and has only hidden it will find out at the next release; one who believes the reverse
     * will spend an afternoon looking for a class that is still there.
     *
     * <p>Delete discarded the count this reports. Pressing it on a sticky note, a frame or an edge
     * did nothing at all and said nothing either, so the reasonable conclusion was that the keyboard
     * shortcut was broken.
     */
    private void reportRemoval(Removal removal) {
        if (removal.nothingSelected()) {
            setStatus("Nothing is selected. Click a node, or drag a box around several.");
            return;
        }
        StringBuilder said = new StringBuilder();
        if (removal.terms > 0) {
            said.append(removal.terms).append(removal.terms == 1 ? " term" : " terms")
                    .append(" taken off the board. The ontology is unchanged - they are still "
                            + "there, and More > Show every term, or the entity trees, will bring"
                            + " them back.");
        }
        if (removal.annotations > 0) {
            if (said.length() > 0) {
                said.append(' ');
            }
            said.append(removal.annotations)
                    .append(removal.annotations == 1 ? " note or frame deleted."
                            : " notes and frames deleted.");
        }
        if (removal.skipped > 0) {
            if (said.length() > 0) {
                said.append(' ');
            }
            // Edges are the common case, and the distinction is the point: an edge is an axiom, so
            // removing one is a change to the ontology and belongs behind the confirmation the
            // context menu already has.
            said.append(removal.skipped)
                    .append(removal.skipped == 1 ? " selected item was left alone"
                            : " selected items were left alone")
                    .append(" - an arrow is an axiom, so use the right-click menu to remove one.");
        }
        setStatus(said.toString());
    }

    /** What one Delete did, so it can be reported rather than counted and dropped. */
    static final class Removal {
        private final int terms;
        private final int annotations;
        private final int skipped;

        Removal(int terms, int annotations, int skipped) {
            this.terms = terms;
            this.annotations = annotations;
            this.skipped = skipped;
        }

        boolean nothingSelected() {
            return terms == 0 && annotations == 0 && skipped == 0;
        }

        int getTerms() {
            return terms;
        }

        int getAnnotations() {
            return annotations;
        }

        int getSkipped() {
            return skipped;
        }
    }

    /**
     * Takes the selection off the board, leaving the ontology untouched.
     *
     * <p>Three outcomes, counted separately because they mean different things to the user. A term
     * comes off the board and stays in the ontology. A sticky note or a frame is deleted outright -
     * it exists nowhere else, so there is nothing to come off. Anything else, an edge in practice, is
     * left alone: an edge is an axiom, and removing one is a change to the ontology that belongs
     * behind the confirmation the context menu already has.
     *
     * <p>Notes and frames used to fall into a silent gap. {@code membership.remove} returns false for
     * an id that is not a term, so pressing Delete on a note did nothing and said nothing, and the
     * shortcut looked broken.
     */
    private Removal removeSelectionFromCanvas() {
        Object[] selected = graph.getSelectionCells();
        if (selected == null || selected.length == 0) {
            return new Removal(0, 0, 0);
        }
        // Recorded after the empty check, so pressing Delete on nothing does not push a step that
        // undoes nothing and hides the one before it.
        rememberBoard(selected.length == 1 ? "removing a term from the board"
                : "removing " + selected.length + " things from the board");
        int terms = 0;
        int annotations = 0;
        int skipped = 0;
        for (Object cell : selected) {
            String id = graph.getIdForCell(cell);
            if (id == null) {
                skipped++;
            } else if (SchemaGraph.isAnnotationId(id)) {
                // deleteAnnotation refreshes and saves for itself, which is why this loop does not
                // count it towards the redraw below.
                deleteAnnotation(id);
                annotations++;
            } else if (membership.remove(id)) {
                terms++;
            } else {
                skipped++;
            }
        }
        if (terms > 0) {
            refresh();
            saveLayoutTo(layoutFile);
        }
        return new Removal(terms, annotations, skipped);
    }

    /**
     * Puts every entity the ontology declares onto the board.
     *
     * <p>The canvas is opt-in because Protege routinely opens ontologies with a hundred thousand
     * classes, and rendering all of them hangs it. But for an ontology of a few hundred terms,
     * choosing them one at a time is absurd - so this exists, with a confirmation whose threshold
     * is about when the layout stops being readable rather than when it stops being possible.
     */
    /**
     * Shows only the selected terms and everything an edge joins them to - a board of 660 terms
     * read one neighbourhood at a time. Asked for by a domain expert who could find a concept
     * but not read its surroundings among a thousand lines.
     */
    private void isolateSelection() {
        java.util.Set<String> keep = new java.util.HashSet<String>();
        for (Object cell : graph.getSelectionCells()) {
            String id = graph.getIdForCell(cell);
            if (id != null && graph.getModel().isVertex(cell) && !SchemaGraph.isAnnotationId(id)) {
                keep.add(id);
            }
        }
        if (keep.isEmpty()) {
            setStatus("Select a term first - then Show only this shows it and its neighbours.");
            return;
        }
        java.util.Set<String> around = new java.util.HashSet<String>(keep);
        for (Object edge : graph.getChildEdges(graph.getDefaultParent())) {
            String source = graph.getIdForCell(graph.getModel().getTerminal(edge, true));
            String target = graph.getIdForCell(graph.getModel().getTerminal(edge, false));
            if (keep.contains(source) || keep.contains(target)) {
                around.add(source);
                around.add(target);
            }
        }
        // Derived nodes - a restriction's - are drawn from their class's axioms, so they come
        // with it; their own ids need not be listed.
        isolated = around;
        refresh();
        fitToWindow();
        setStatus("Showing " + rendered.getNodes().size() + " terms: the selection and what it is"
                + " connected to. More > Show the whole board again, or press Escape twice.");
    }

    /** Back to the whole board after Show only this. */
    private void showWholeBoard() {
        if (isolated == null) {
            return;
        }
        isolated = null;
        refresh();
        setStatus("The whole board again.");
    }

    /**
     * Folds a class away, or opens it again: what is under it - subclasses, transitively, and
     * their individuals - is not drawn while it is folded, and the class says how many terms it
     * holds. One undo step; kept with the board.
     */
    private void fold(String iri, boolean close) {
        rememberBoard(close ? "collapsing a class" : "expanding a class");
        layout.collapsed.remove(iri);
        if (close) {
            layout.collapsed.add(iri);
        }
        refresh();
        saveLayoutTo(layoutFile);
        Integer under = folded.get(iri);
        setStatus(close ? "Collapsed: " + (under == null ? 0 : under) + " terms under it are not"
                + " drawn. Right-click it and Expand subclasses to draw them again."
                : "Expanded: everything under it is drawn again.");
    }

    /** How many terms under {@code iri} are drawn on the board now - what folding it would hide. */
    private int drawnUnder(String iri) {
        int drawn = 0;
        for (String under : OntologyProjection.everythingUnder(
                getOWLModelManager().getActiveOntology(), iri)) {
            if (!under.equals(iri) && graph.getCellForId(under) != null) {
                drawn++;
            }
        }
        return drawn;
    }

    /** The frames on the board, to jump to one - the way a board of many regions is read. */
    private void showFramesMenu(java.awt.Component from) {
        JPopupMenu menu = new JPopupMenu();
        java.util.List<CanvasLayout.FrameLayout> frames =
                new java.util.ArrayList<CanvasLayout.FrameLayout>();
        for (CanvasLayout.FrameLayout frame : layout.frames) {
            if (frame != null && frame.id != null && graph.getCellForId(frame.id) != null) {
                frames.add(frame);
            }
        }
        if (frames.isEmpty()) {
            JMenuItem none = new JMenuItem("No frames on this board yet");
            none.setEnabled(false);
            menu.add(none);
        }
        for (final CanvasLayout.FrameLayout frame : frames) {
            JMenuItem item = new JMenuItem(frame.label == null || frame.label.trim().isEmpty()
                    ? "(a frame with no name)" : frame.label);
            item.addActionListener(a -> {
                Object cell = graph.getCellForId(frame.id);
                if (cell != null) {
                    graph.setSelectionCell(cell);
                    fitTo(graph.getView().getBoundingBox(new Object[] {cell}), true,
                            "the frame " + frame.label);
                }
            });
            menu.add(item);
        }
        JMenuItem all = new JMenuItem("The whole board");
        all.addActionListener(a -> fitToWindow());
        menu.addSeparator();
        menu.add(all);
        menu.show(from, 0, from.getHeight());
    }

    /**
     * A subclass of the selected class, named in one dialog and placed below it - Tab, as in a mind
     * map. Nothing happens unless exactly one class is selected on the board.
     */
    private void newSubclassOfSelection() {
        Object[] selected = graph.getSelectionCells();
        String parent = selected != null && selected.length == 1
                ? graph.getIdForCell(selected[0]) : null;
        OWLOntology ontology = getOWLModelManager().getActiveOntology();
        if (parent == null || SchemaGraph.isAnnotationId(parent) || ontology == null
                || !ontology.containsClassInSignature(IRI.create(parent),
                        org.semanticweb.owlapi.model.parameters.Imports.INCLUDED)) {
            setStatus("Select one class on the board, then press Tab to give it a subclass.");
            return;
        }
        com.mxgraph.model.mxGeometry at = graph.getModel().getGeometry(selected[0]);
        double[] spot = OntologyProjection.belowItsParent(layout, at.getX(), at.getY(),
                at.getHeight());
        createEntityAt(EntityFactory.Kind.CLASS, (int) spot[0], (int) spot[1], IRI.create(parent));
    }

    private javax.swing.Timer descriptionWatcher;
    private final java.util.Set<Object> followedLists = java.util.Collections.newSetFromMap(
            new java.util.WeakHashMap<Object, Boolean>());

    /**
     * Clicking an axiom's line in Protégé's description view - "SubClass Of: hasTopping some
     * Cheese" - selects the arrows that draw it on the board, with the terms at their ends, and
     * brings them into view. Asked for, so that the logic in the left panel and the picture on
     * the board are one thing rather than two to match up by eye.
     *
     * <p>Protégé's frame lists tell nobody what is clicked in them, so the board looks for them:
     * every two seconds it adds itself to any it has not seen, which also catches a view opened
     * later. A weak set, so a closed view is not kept alive by it.
     */
    private void followTheDescriptionView() {
        descriptionWatcher = new javax.swing.Timer(2000, event -> {
            if (!isShowing()) {
                return;
            }
            java.awt.Window window = javax.swing.SwingUtilities.getWindowAncestor(this);
            if (window == null) {
                return;
            }
            java.util.List<java.awt.Component> todo = new java.util.ArrayList<java.awt.Component>();
            todo.add(window);
            while (!todo.isEmpty()) {
                java.awt.Component next = todo.remove(todo.size() - 1);
                if (next instanceof org.protege.editor.owl.ui.framelist.OWLFrameList
                        && followedLists.add(next)) {
                    final javax.swing.JList<?> list = (javax.swing.JList<?>) next;
                    list.addListSelectionListener(change -> {
                        if (!change.getValueIsAdjusting()) {
                            showAxiomOnBoard(list.getSelectedValue());
                        }
                    });
                }
                if (next instanceof java.awt.Container) {
                    todo.addAll(java.util.Arrays.asList(
                            ((java.awt.Container) next).getComponents()));
                }
            }
        });
        descriptionWatcher.start();
    }

    private void showAxiomOnBoard(Object row) {
        if (!(row instanceof org.protege.editor.owl.ui.frame.OWLFrameSectionRow) || !isShowing()) {
            return;
        }
        Object axiom = ((org.protege.editor.owl.ui.frame.OWLFrameSectionRow<?, ?, ?>) row)
                .getAxiom();
        if (!(axiom instanceof org.semanticweb.owlapi.model.OWLAxiom)) {
            return;
        }
        java.util.List<de.fizkarlsruhe.ise.ontoboard.model.AxiomOnBoard.Arrow> arrows =
                new java.util.ArrayList<de.fizkarlsruhe.ise.ontoboard.model.AxiomOnBoard.Arrow>();
        java.util.Map<String, Object> byId = new java.util.HashMap<String, Object>();
        for (Object edge : graph.getChildEdges(graph.getDefaultParent())) {
            Object source = graph.getModel().getTerminal(edge, true);
            Object target = graph.getModel().getTerminal(edge, false);
            String id = graph.getIdForCell(edge);
            if (id == null || source == null || target == null) {
                continue;
            }
            byId.put(id, edge);
            arrows.add(new de.fizkarlsruhe.ise.ontoboard.model.AxiomOnBoard.Arrow(id,
                    graph.getIdForCell(source), graph.getIdForCell(target),
                    String.valueOf(graph.getModel().getValue(edge))));
        }
        java.util.List<String> found = de.fizkarlsruhe.ise.ontoboard.model.AxiomOnBoard.arrowsFor(
                (org.semanticweb.owlapi.model.OWLAxiom) axiom,
                getOWLModelManager().getActiveOntology(), arrows);
        if (found.isEmpty()) {
            setStatus("That axiom is not drawn on the board as it is now.");
            return;
        }
        java.util.List<Object> cells = new java.util.ArrayList<Object>();
        for (String id : found) {
            Object edge = byId.get(id);
            cells.add(edge);
            cells.add(graph.getModel().getTerminal(edge, true));
            cells.add(graph.getModel().getTerminal(edge, false));
        }
        graph.setSelectionCells(cells.toArray());
        centreInFreeArea(cells.get(0));
        setStatus("On the board: " + found.size() + (found.size() == 1 ? " arrow" : " arrows")
                + " for the axiom selected in the description.");
    }

    /**
     * A sibling of the selected class - Enter, as in a mind map: a new class under the same
     * parent, named in one dialog and placed below it. A class with no named parent gets a
     * sibling with none either. Nothing happens unless exactly one class is selected.
     */
    private void newSiblingOfSelection() {
        Object[] selected = graph.getSelectionCells();
        String sibling = selected != null && selected.length == 1
                ? graph.getIdForCell(selected[0]) : null;
        OWLOntology ontology = getOWLModelManager().getActiveOntology();
        if (sibling == null || SchemaGraph.isAnnotationId(sibling) || ontology == null
                || !ontology.containsClassInSignature(IRI.create(sibling),
                        org.semanticweb.owlapi.model.parameters.Imports.INCLUDED)) {
            setStatus("Select one class on the board, then press Enter to give it a sibling.");
            return;
        }
        IRI parent = null;
        org.semanticweb.owlapi.model.OWLClass cls =
                getOWLModelManager().getOWLDataFactory().getOWLClass(IRI.create(sibling));
        for (OWLOntology part : ontology.getImportsClosure()) {
            for (org.semanticweb.owlapi.model.OWLSubClassOfAxiom axiom
                    : part.getSubClassAxiomsForSubClass(cls)) {
                if (parent == null && !axiom.getSuperClass().isAnonymous()
                        && !axiom.getSuperClass().isOWLThing()) {
                    parent = axiom.getSuperClass().asOWLClass().getIRI();
                }
            }
        }
        com.mxgraph.model.mxGeometry at = graph.getModel().getGeometry(selected[0]);
        double[] spot = OntologyProjection.besideItsParentAt(layout, at.getX(),
                at.getY() + at.getHeight() + 20);
        createEntityAt(EntityFactory.Kind.CLASS, (int) spot[0], (int) spot[1], parent);
    }

    /**
     * Every term of the ontology on the board from now on: for a board chosen term by term before
     * 1.131.0, or one whose terms were hidden. Arranged afresh, as one undo step.
     */
    private void showEverything() {
        OWLOntology ontology = getOWLModelManager().getActiveOntology();
        if (ontology == null) {
            return;
        }
        java.util.List<String> terms = OntologyProjection.termsToShow(ontology,
                java.util.Collections.<String>emptyList());
        if (terms.isEmpty()) {
            JOptionPane.showMessageDialog(this,
                    "This ontology declares no classes, individuals or properties yet.",
                    "Nothing to show", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        rememberBoard("showing every term");
        layout.showsEverything = Boolean.TRUE;
        layout.hidden.clear();
        for (String iri : terms.subList(0, Math.min(terms.size(), EVERYTHING_LIMIT))) {
            membership.add(iri);
        }
        arrangeEverything(ontology, true);
        fitToWindow();
        sayHowMuchIsShown(terms.size());
    }

    /** A layer switch: whether one kind of term is drawn, remembered for next time. */
    private javax.swing.JCheckBoxMenuItem layerSwitch(final String name, final String key) {
        final java.util.prefs.Preferences preferences =
                java.util.prefs.Preferences.userNodeForPackage(SchemaCanvasView.class);
        final javax.swing.JCheckBoxMenuItem item =
                new javax.swing.JCheckBoxMenuItem(name, preferences.getBoolean(key, true));
        item.addActionListener(a -> {
            preferences.putBoolean(key, item.isSelected());
            refresh();
            setStatus(name + (item.isSelected() ? " are drawn."
                    : " are not drawn. They are still in the ontology, and back on the board when"
                            + " this is switched on again."));
        });
        return item;
    }

    /** OntoBoard &gt; Start here: the guide..., offered on the empty board as well. */
    private void openTheGuide() {
        de.fizkarlsruhe.ise.ontoboard.menu.GuideAction guide =
                new de.fizkarlsruhe.ise.ontoboard.menu.GuideAction();
        guide.setEditorKit(getOWLEditorKit());
        try {
            guide.initialise();
        } catch (Exception cannot) {
            LOGGER.warn("OntoBoard: the guide could not start", cannot);
            return;
        }
        guide.actionPerformed(null);
    }

    /** The space between the row of pattern frames and the rest of the board. */
    private static final int BELOW_THE_PATTERNS = 80;

    /**
     * Frames each imported pattern that has no frame on the board, in a row along the top.
     *
     * <p>Asked for: an ontology opened and put on the board with Add all showed no frames, though
     * it imports three patterns - frames were only drawn as a pattern was imported, in that
     * session. Its classes move into the frame, unlike when a pattern is imported, because that is
     * what Add all was pressed for: on a board where they are already, pressing it again frames
     * them.
     *
     * <p><b>Along the top, in rows</b> about as wide as a board of their size would be, so a long
     * row of them does not reach over the property sections.
     *
     * <p><b>Along the top, and the board moved down to make room.</b> The first version placed the
     * frames where FramedGroup finds space, which after Add all on the pizza ontology was beyond
     * an 80-term layout, 7000 pixels to the right of where the board opens: framed, and nowhere a
     * reader would look. Everything else moves down as one block, so its arrangement is kept.
     *
     * @return the frames added, in order; empty when there was nothing to frame
     */
    private java.util.List<CanvasLayout.FrameLayout> frameImportedPatterns(
            java.util.List<de.fizkarlsruhe.ise.ontoboard.pattern.ImportedPatterns.Found> patterns,
            java.util.Map<String, Integer> rows, java.util.Set<String> staying) {
        lastFraming.clear();
        java.util.Set<String> alreadyFramed = new java.util.HashSet<String>();
        for (CanvasLayout.FrameLayout frame : layout.frames) {
            if (frame != null && frame.label != null) {
                alreadyFramed.add(frame.label);
            }
        }
        // Planned on an empty board, so the frames come out in a row from the corner and their
        // size is known before anything is moved to make room for them.
        CanvasLayout row = new CanvasLayout();
        OWLOntology ontology = getOWLModelManager().getActiveOntology();
        java.util.Set<String> inPatterns = new java.util.HashSet<String>();
        for (de.fizkarlsruhe.ise.ontoboard.pattern.ImportedPatterns.Found pattern : patterns) {
            inPatterns.addAll(pattern.getClasses());
        }
        // A class somebody made under a pattern's class stands under it, in that pattern's frame:
        // extending a pattern is what it is imported for, and the hierarchy is what shows how. So
        // does a class from elsewhere under one - found and added, or brought by an import - and
        // first, so that a class made under that one follows it in.
        java.util.Map<String, String> extensions = new java.util.LinkedHashMap<String, String>();
        if (ontology != null) {
            extensions.putAll(OntologyProjection.importedClassesUnder(ontology, inPatterns,
                    membership.asSet(), staying));
            java.util.Set<String> framed = new java.util.HashSet<String>(inPatterns);
            framed.addAll(extensions.keySet());
            extensions.putAll(OntologyProjection.ownClassesUnder(ontology, framed));
        }
        java.util.Map<String, java.util.List<String>> above = ontology == null
                ? new java.util.HashMap<String, java.util.List<String>>()
                : superclassesToFrame(ontology, patterns, extensions, staying);
        java.util.Set<String> allOfThem = new java.util.HashSet<String>(inPatterns);
        allOfThem.addAll(extensions.keySet());
        for (java.util.List<String> taken : above.values()) {
            allOfThem.addAll(taken);
        }
        java.util.Map<String, double[]> sizes = new java.util.HashMap<String, double[]>();
        java.util.Map<String, String> names = new java.util.HashMap<String, String>();
        fittedSizesOf(allOfThem, sizes, names);
        java.util.Map<String, String> parents = ontology == null
                ? new java.util.HashMap<String, String>()
                : OntologyProjection.superclassesAmong(ontology, allOfThem);
        // A property whose domain names one class on the board stands beside it, in its frame
        // (1.135.1): worked out from the board as it will be drawn, as the Outline works it out
        // from the board drawn - the framed classes, which stay, left out as it leaves them out -
        // so that each puts a property where the other would.
        java.util.Map<String, java.util.List<de.fizkarlsruhe.ise.ontoboard.layout.PropertiesBeside
                .Item>> beside = new java.util.HashMap<String, java.util.List<
                        de.fizkarlsruhe.ise.ontoboard.layout.PropertiesBeside.Item>>();
        java.util.Set<String> hanging = new java.util.HashSet<String>();
        if (ontology != null) {
            java.util.Set<String> drawn = drawnMembers(ontology);
            drawn.addAll(allOfThem);
            java.util.Set<String> framed = new java.util.HashSet<String>(allOfThem);
            framed.addAll(staying);
            beside = CanvasLayouts.besideTheirClass(
                    drawBoard(ontology, drawn, showExpressions, Drawing.from(effectiveLook())), graph,
                    framed);
            for (java.util.List<de.fizkarlsruhe.ise.ontoboard.layout.PropertiesBeside.Item> items
                    : beside.values()) {
                for (de.fizkarlsruhe.ise.ontoboard.layout.PropertiesBeside.Item item : items) {
                    java.util.List<String> ids = item.getIds();
                    hanging.addAll(ids.subList(1, ids.size()));
                }
            }
        }
        java.util.List<de.fizkarlsruhe.ise.ontoboard.layout.FramedGroup.Placement> planned =
                new java.util.ArrayList<de.fizkarlsruhe.ise.ontoboard.layout.FramedGroup.Placement>();
        java.util.Map<de.fizkarlsruhe.ise.ontoboard.layout.FramedGroup.Placement, String> notes =
                new java.util.HashMap<de.fizkarlsruhe.ise.ontoboard.layout.FramedGroup.Placement,
                        String>();
        java.util.Map<String, String> heldBy = new java.util.HashMap<String, String>();
        for (de.fizkarlsruhe.ise.ontoboard.pattern.ImportedPatterns.Found pattern : patterns) {
            if (alreadyFramed.contains(pattern.getLabel())) {
                continue;
            }
            java.util.List<String> members = new java.util.ArrayList<String>(pattern.getClasses());
            java.util.List<String> taken = above.get(pattern.getLabel());
            if (taken != null) {
                members.addAll(taken);
            }
            for (java.util.Map.Entry<String, String> extension : extensions.entrySet()) {
                if (members.contains(extension.getValue())) {
                    members.add(extension.getKey());
                }
            }
            de.fizkarlsruhe.ise.ontoboard.layout.FramedGroup.Placement placement =
                    de.fizkarlsruhe.ise.ontoboard.layout.FramedGroup.plan(
                            pattern.getLabel(), members, row, sizes, parents, names, beside,
                            CanvasLayouts.outlineSpacing(effectiveLook()));
            if (placement.isEmpty()) {
                // No frame: every class is in an earlier one. Said so, rather than counted as in
                // a frame that was never made.
                java.util.Map<String, String> all = new java.util.LinkedHashMap<String, String>();
                for (String iri : pattern.getClasses()) {
                    if (heldBy.containsKey(iri)) {
                        all.put(iri, heldBy.get(iri));
                    }
                }
                lastFraming.put(pattern.getLabel(), new Framing(0, all));
                continue;
            }
            de.fizkarlsruhe.ise.ontoboard.layout.FramedGroup.withId(placement.getFrame(),
                    SchemaGraph.FRAME_ID_PREFIX + nextAnnotationSuffix());
            placement.getFrame().pattern = pattern.getPattern().getId();
            // The pattern's classes an earlier frame holds: each class is drawn once, so the frame
            // says where the rest of its pattern is rather than looking like all of it.
            java.util.Map<String, String> elsewhere = new java.util.LinkedHashMap<String, String>();
            for (String iri : placement.getAlreadyOnTheBoard()) {
                if (pattern.getClasses().contains(iri) && heldBy.containsKey(iri)
                        && !isUpperLevel(iri)) {
                    elsewhere.put(iri, heldBy.get(iri));
                }
            }
            int own = 0;
            for (String iri : placement.getNodes().keySet()) {
                heldBy.put(iri, pattern.getLabel());
                own += pattern.getClasses().contains(iri) ? 1 : 0;
            }
            lastFraming.put(pattern.getLabel(), new Framing(own, elsewhere));
            if (!elsewhere.isEmpty()) {
                String text = whereTheRestIs(elsewhere, names);
                makeRoomForANote(placement, text);
                notes.put(placement, text);
            }
            row.frames.add(placement.getFrame());
            row.nodes.putAll(placement.getNodes());
            planned.add(placement);
        }
        java.util.List<CanvasLayout.FrameLayout> added =
                new java.util.ArrayList<CanvasLayout.FrameLayout>();
        if (planned.isEmpty()) {
            return added;
        }
        de.fizkarlsruhe.ise.ontoboard.layout.FramedGroup.wrap(planned, rows);

        for (String iri : row.nodes.keySet()) {
            layout.nodes.remove(iri);
        }
        double bottom = 0;
        for (CanvasLayout.FrameLayout frame : row.frames) {
            bottom = Math.max(bottom, frame.y + (frame.h <= 0 ? 220 : frame.h));
        }
        double top = Double.MAX_VALUE;
        for (CanvasLayout.NodeLayout node : layout.nodes.values()) {
            top = Math.min(top, node.y);
        }
        for (CanvasLayout.FrameLayout frame : layout.frames) {
            if (frame != null) {
                top = Math.min(top, frame.y);
            }
        }
        for (CanvasLayout.NoteLayout note : layout.notes) {
            if (note != null) {
                top = Math.min(top, note.y);
            }
        }
        double down = top == Double.MAX_VALUE ? 0
                : Math.max(0, bottom + BELOW_THE_PATTERNS - top);
        if (down > 0) {
            for (CanvasLayout.NodeLayout node : layout.nodes.values()) {
                node.y += down;
            }
            for (CanvasLayout.FrameLayout frame : layout.frames) {
                if (frame != null) {
                    frame.y += down;
                }
            }
            for (CanvasLayout.NoteLayout note : layout.notes) {
                if (note != null) {
                    note.y += down;
                }
            }
        }

        for (de.fizkarlsruhe.ise.ontoboard.layout.FramedGroup.Placement placement : planned) {
            layout.frames.add(placement.getFrame());
            added.add(placement.getFrame());
            for (java.util.Map.Entry<String, CanvasLayout.NodeLayout> entry
                    : placement.getNodes().entrySet()) {
                layout.nodes.put(entry.getKey(), entry.getValue());
                // A datatype under a property is no term of the board's.
                if (!hanging.contains(entry.getKey())) {
                    membership.add(entry.getKey());
                }
            }
            String text = notes.get(placement);
            if (text != null) {
                layout.notes.add(noteAtTheTopOf(placement.getFrame(), text));
            }
        }
        return added;
    }

    /** What the last arrangement put in each pattern's frame, by label, for the status line. */
    private final java.util.Map<String, Framing> lastFraming = new java.util.HashMap<String, Framing>();

    /** A pattern's frame as the last arrangement made it. */
    private static final class Framing {
        /** How many of the pattern's own classes are in its frame. */
        final int classes;
        /** Its classes drawn in another frame, by IRI, each with that frame's label. */
        final java.util.Map<String, String> elsewhere;

        Framing(int classes, java.util.Map<String, String> elsewhere) {
            this.classes = classes;
            this.elsewhere = elsewhere;
        }
    }

    /** The id every note that says where the rest of a pattern is starts with. */
    static final String SHARED_NOTE_PREFIX = CanvasLayout.PATTERN_NOTE_PREFIX;

    /** How wide that note is at least, and the room between it and the frame's first box. */
    private static final double SHARED_NOTE_W = 260;
    private static final double SHARED_NOTE_GAP = 20;

    /**
     * Whether a pattern frame is for one of {@code patterns}, or was made for a pattern at all: a
     * frame made for a pattern that is no longer imported - an import undone - goes with the rest
     * when the board is arranged, instead of standing empty.
     */
    private static boolean isPatternFrame(CanvasLayout.FrameLayout frame,
            java.util.Set<String> patterns) {
        return frame.pattern != null || patterns.contains(frame.label);
    }

    /**
     * Each pattern frame's row on the board, by label, in reading order: row by row, left to right.
     *
     * <p>Asked of the board by a tester who added subclasses one after another: the frame being
     * worked in jumped 1,640 pixels between two of them, because every arrangement folded the
     * frames into rows afresh and one frame growing moved where the rows broke. The rows a board
     * already has are kept; a new pattern's frame joins the last.
     */
    private java.util.LinkedHashMap<String, Integer> rowsOfPatternFrames(
            java.util.Set<String> patterns) {
        java.util.List<CanvasLayout.FrameLayout> framed =
                new java.util.ArrayList<CanvasLayout.FrameLayout>();
        java.util.TreeSet<Double> tops = new java.util.TreeSet<Double>();
        for (CanvasLayout.FrameLayout frame : layout.frames) {
            if (frame != null && frame.label != null && isPatternFrame(frame, patterns)) {
                framed.add(frame);
                tops.add(Math.rint(frame.y));
            }
        }
        final java.util.List<Double> rowTops = new java.util.ArrayList<Double>(tops);
        java.util.Collections.sort(framed, (a, b) -> {
            int byRow = Integer.compare(rowTops.indexOf(Math.rint(a.y)),
                    rowTops.indexOf(Math.rint(b.y)));
            return byRow != 0 ? byRow : Double.compare(a.x, b.x);
        });
        java.util.LinkedHashMap<String, Integer> rows = new java.util.LinkedHashMap<String, Integer>();
        for (CanvasLayout.FrameLayout frame : framed) {
            rows.put(frame.label, rowTops.indexOf(Math.rint(frame.y)));
        }
        return rows;
    }

    /**
     * The patterns in the order their frames stand on the board, and any new one after them, in
     * the order given.
     *
     * <p>The order decides more than where a frame goes: a class two patterns share is drawn in
     * the frame planned first. It used to be alphabetical, so importing a pattern named
     * <i>dataset</i> took two classes out of a <i>Measurement</i> pattern already on the board,
     * and left their subclasses there without them.
     */
    static java.util.List<de.fizkarlsruhe.ise.ontoboard.pattern.ImportedPatterns.Found> inBoardOrder(
            java.util.List<de.fizkarlsruhe.ise.ontoboard.pattern.ImportedPatterns.Found> patterns,
            java.util.Map<String, Integer> rows) {
        return inBoardOrder(patterns,
                de.fizkarlsruhe.ise.ontoboard.pattern.ImportedPatterns.Found::getLabel, rows);
    }

    /** The same for anything with a label: what the order itself is decided by. */
    static <T> java.util.List<T> inBoardOrder(java.util.List<T> items,
            final java.util.function.Function<T, String> labelOf,
            java.util.Map<String, Integer> rows) {
        final java.util.List<String> known = new java.util.ArrayList<String>(rows.keySet());
        java.util.List<T> ordered = new java.util.ArrayList<T>(items);
        // Stable: the new ones keep the order they came in.
        java.util.Collections.sort(ordered, (a, b) -> Integer.compare(
                known.contains(labelOf.apply(a)) ? known.indexOf(labelOf.apply(a)) : Integer.MAX_VALUE,
                known.contains(labelOf.apply(b)) ? known.indexOf(labelOf.apply(b))
                        : Integer.MAX_VALUE));
        return ordered;
    }

    /**
     * The superclasses each pattern's frame takes in with its classes: those on the board, in no
     * frame, above one of its classes - and theirs, up to the top.
     *
     * <p>Reported by two testers: <i>process</i>, which an import brought along as the superclass
     * of a pattern's <i>planned process</i>, stood in the outline at the bottom of the board,
     * 1,200 pixels below its own subclass, with the line between them running up the margin. The
     * outline goes below the frames, so a superclass outside them was always drawn under what it
     * is above. In its subclass's frame it stands above it.
     *
     * <p>Frames are served in board order, each taking its classes and then their superclasses
     * before the next frame takes anything, so a class above several patterns is in the first
     * one's frame - which is above or left of the others, and their lines to it go up. That holds
     * for a class a later pattern lists too: its frame's note says where it is.
     */
    private java.util.Map<String, java.util.List<String>> superclassesToFrame(OWLOntology ontology,
            java.util.List<de.fizkarlsruhe.ise.ontoboard.pattern.ImportedPatterns.Found> patterns,
            java.util.Map<String, String> extensions, java.util.Set<String> staying) {
        java.util.Set<String> onBoard = membership.asSet();
        java.util.Map<String, String> frameOf = new java.util.HashMap<String, String>();
        java.util.Map<String, java.util.List<String>> taken =
                new java.util.LinkedHashMap<String, java.util.List<String>>();
        for (de.fizkarlsruhe.ise.ontoboard.pattern.ImportedPatterns.Found pattern : patterns) {
            String label = pattern.getLabel();
            java.util.Deque<String> waiting = new java.util.ArrayDeque<String>();
            java.util.List<String> own = new java.util.ArrayList<String>(pattern.getClasses());
            for (java.util.Map.Entry<String, String> extension : extensions.entrySet()) {
                if (own.contains(extension.getValue())) {
                    own.add(extension.getKey());
                }
            }
            for (String iri : own) {
                if (!frameOf.containsKey(iri) && !staying.contains(iri)) {
                    frameOf.put(iri, label);
                    waiting.add(iri);
                }
            }
            while (!waiting.isEmpty()) {
                for (String up : OntologyProjection.namedSuperclasses(ontology, waiting.poll())) {
                    if (frameOf.containsKey(up) || staying.contains(up) || !onBoard.contains(up)) {
                        continue;
                    }
                    frameOf.put(up, label);
                    java.util.List<String> list = taken.get(label);
                    if (list == null) {
                        list = new java.util.ArrayList<String>();
                        taken.put(label, list);
                    }
                    list.add(up);
                    waiting.add(up);
                }
            }
        }
        return taken;
    }

    /** BFO's classes, under everything: a note listing them would say nothing. */
    private static boolean isUpperLevel(String iri) {
        return iri.startsWith("http://purl.obolibrary.org/obo/BFO_");
    }

    /**
     * A class made under a class in a frame, on a board somebody arranged, stays in that frame:
     * the frame grows to hold it, and what stands below the frame moves down by as much - frames
     * whole, with what is in them, and loose boxes. Nothing beside the frame moves.
     *
     * <p>Found twice before a user study: once by a tester who moved two boxes and then added a
     * subclass, which landed under its frame's border, and once by a code review that counted 25
     * of the 39 classes in the study's frames whose next subclass would have done the same.
     */
    private void keepInItsParentsFrame(String parent, CanvasLayout.NodeLayout placed) {
        CanvasLayout.NodeLayout at = layout.nodes.get(parent);
        if (at == null || placed == null) {
            return;
        }
        CanvasLayout.FrameLayout holding = innermostFrameAt(at.x + at.w / 2, at.y + at.h / 2);
        if (holding == null) {
            return;
        }
        double padding = de.fizkarlsruhe.ise.ontoboard.layout.FramedGroup.PADDING;
        double w = placed.w > 0 ? placed.w : 160;
        double h = placed.h > 0 ? placed.h : 60;
        double across = placed.x + w + padding - (holding.x + holding.w);
        if (across > 0) {
            // What stands beside the frame, level with it, moves along: a review found a frame
            // grown this way covering the first column of the frame next to it.
            double oldRight = holding.x + holding.w;
            java.util.Set<CanvasLayout.FrameLayout> along =
                    new java.util.HashSet<CanvasLayout.FrameLayout>();
            for (CanvasLayout.FrameLayout frame : layout.frames) {
                if (frame != null && frame != holding && frame.x >= oldRight - 1
                        && frame.y < holding.y + holding.h && frame.y + frame.h > holding.y) {
                    along.add(frame);
                }
            }
            for (CanvasLayout.NodeLayout node : layout.nodes.values()) {
                CanvasLayout.FrameLayout in = node == null ? null
                        : innermostFrameAt(node.x + node.w / 2, node.y + node.h / 2);
                if (node != null && node != placed && (in == null ? node.x >= oldRight - 1
                        && node.y < holding.y + holding.h && node.y + node.h > holding.y
                        : along.contains(in))) {
                    node.x += across;
                }
            }
            for (CanvasLayout.NoteLayout note : layout.notes) {
                CanvasLayout.FrameLayout in = note == null ? null
                        : innermostFrameAt(note.x + note.w / 2, note.y + note.h / 2);
                if (note != null && (in == null ? note.x >= oldRight - 1
                        && note.y < holding.y + holding.h && note.y + note.h > holding.y
                        : along.contains(in))) {
                    note.x += across;
                }
            }
            for (CanvasLayout.FrameLayout frame : along) {
                frame.x += across;
            }
            // Grown last, so that what stood just right of it was not taken for its own.
            holding.w += across;
        }
        double down = placed.y + h + padding - (holding.y + holding.h);
        if (down <= 0) {
            return;
        }
        double oldBottom = holding.y + holding.h;
        holding.h += down;
        java.util.Set<CanvasLayout.FrameLayout> moving = new java.util.HashSet<CanvasLayout.FrameLayout>();
        for (CanvasLayout.FrameLayout frame : layout.frames) {
            if (frame != null && frame != holding && frame.y >= oldBottom - 1) {
                moving.add(frame);
            }
        }
        for (CanvasLayout.NodeLayout node : layout.nodes.values()) {
            if (node != null && node != placed && movesWith(moving, oldBottom, node.x + node.w / 2,
                    node.y + node.h / 2, node.y)) {
                node.y += down;
            }
        }
        for (CanvasLayout.NoteLayout note : layout.notes) {
            if (note != null && movesWith(moving, oldBottom, note.x + note.w / 2,
                    note.y + note.h / 2, note.y)) {
                note.y += down;
            }
        }
        for (CanvasLayout.FrameLayout frame : moving) {
            frame.y += down;
        }
    }

    /** Whether what stands at ({@code x}, {@code y}) goes down with the frames below a frame. */
    private boolean movesWith(java.util.Set<CanvasLayout.FrameLayout> moving, double below,
            double x, double y, double top) {
        CanvasLayout.FrameLayout in = innermostFrameAt(x, y);
        return in == null ? top >= below - 1 : moving.contains(in);
    }

    /** The smallest frame on the board holding a point, or null. */
    private CanvasLayout.FrameLayout innermostFrameAt(double x, double y) {
        CanvasLayout.FrameLayout best = null;
        for (CanvasLayout.FrameLayout frame : layout.frames) {
            if (frame != null && contains(frame, x, y)
                    && (best == null || frame.w * frame.h < best.w * best.h)) {
                best = frame;
            }
        }
        return best;
    }

    /** The label of the frame a term stands in on the board, or "" when it is in none. */
    private String frameHolding(String iri) {
        CanvasLayout.NodeLayout at = layout.nodes.get(iri);
        if (at != null) {
            for (CanvasLayout.FrameLayout frame : layout.frames) {
                if (frame != null && frame.label != null
                        && contains(frame, at.x + at.w / 2, at.y + at.h / 2)) {
                    return frame.label;
                }
            }
        }
        return "";
    }

    /** The id of the library pattern called {@code name}, or null. */
    private static String patternIdNamed(String name) {
        for (de.fizkarlsruhe.ise.ontoboard.pattern.DesignPattern pattern
                : de.fizkarlsruhe.ise.ontoboard.pattern.PatternLibrary.all()) {
            if (pattern.getName().equals(name)) {
                return pattern.getId();
            }
        }
        return null;
    }

    /**
     * "Also part of this pattern, drawn in Measurement: scalar value specification and value
     * specification. Type a name in Find to go there."
     *
     * <p>Found by every tester who took the study's last task: the second pattern's frame held two
     * classes, the class the task was about stood in the first pattern's frame, a thousand pixels
     * away, and the frame's title had the same words as that class.
     */
    static String whereTheRestIs(java.util.Map<String, String> elsewhere,
            java.util.Map<String, String> names) {
        java.util.Map<String, java.util.List<String>> byFrame =
                new java.util.LinkedHashMap<String, java.util.List<String>>();
        for (java.util.Map.Entry<String, String> entry : elsewhere.entrySet()) {
            java.util.List<String> list = byFrame.get(entry.getValue());
            if (list == null) {
                list = new java.util.ArrayList<String>();
                byFrame.put(entry.getValue(), list);
            }
            String name = names.containsKey(entry.getKey()) ? names.get(entry.getKey())
                    : entry.getKey().substring(Math.max(entry.getKey().lastIndexOf('/'),
                            entry.getKey().lastIndexOf('#')) + 1);
            list.add(name.split("\n")[0].trim());
        }
        StringBuilder text = new StringBuilder("Also part of this pattern, ");
        if (byFrame.size() == 1) {
            java.util.Map.Entry<String, java.util.List<String>> only =
                    byFrame.entrySet().iterator().next();
            text.append(only.getKey().isEmpty() ? "already on the board"
                    : "drawn in " + only.getKey()).append(": ").append(listOf(only.getValue()));
        } else {
            java.util.List<String> each = new java.util.ArrayList<String>();
            for (java.util.Map.Entry<String, java.util.List<String>> entry : byFrame.entrySet()) {
                for (String name : entry.getValue()) {
                    each.add(entry.getKey().isEmpty() ? name
                            : name + " (" + entry.getKey() + ")");
                }
            }
            text.append("drawn elsewhere: ").append(listOf(each));
        }
        return text.append(". Type a name in Find to go there.").toString();
    }

    /** "a", "a and b", "a, b and c", "a, b, c, d and 3 more". */
    private static String listOf(java.util.List<String> names) {
        int shown = names.size() > 5 ? 4 : names.size();
        StringBuilder text = new StringBuilder();
        for (int at = 0; at < shown; at++) {
            if (at > 0) {
                text.append(at == names.size() - 1 ? " and " : ", ");
            }
            text.append(names.get(at));
        }
        if (shown < names.size()) {
            text.append(" and ").append(names.size() - shown).append(" more");
        }
        return text.toString();
    }

    /** Moves a planned frame's boxes down, and widens it if need be, to fit a note at its top. */
    private static void makeRoomForANote(
            de.fizkarlsruhe.ise.ontoboard.layout.FramedGroup.Placement placement, String text) {
        CanvasLayout.FrameLayout frame = placement.getFrame();
        double[] size = noteSize(frame, text);
        double down = size[1] + SHARED_NOTE_GAP;
        for (CanvasLayout.NodeLayout node : placement.getNodes().values()) {
            node.y += down;
        }
        frame.h += down;
        frame.w = Math.max(frame.w, size[0] + 2 * de.fizkarlsruhe.ise.ontoboard.layout.FramedGroup.PADDING);
    }

    /** The note itself, under the frame's title, for a frame {@link #makeRoomForANote} widened. */
    private CanvasLayout.NoteLayout noteAtTheTopOf(CanvasLayout.FrameLayout frame, String text) {
        double[] size = noteSize(frame, text);
        CanvasLayout.NoteLayout note = new CanvasLayout.NoteLayout();
        note.id = SHARED_NOTE_PREFIX + nextAnnotationSuffix();
        note.text = text;
        note.x = frame.x + de.fizkarlsruhe.ise.ontoboard.layout.FramedGroup.PADDING;
        note.y = frame.y + de.fizkarlsruhe.ise.ontoboard.layout.FramedGroup.LABEL_BAND;
        note.w = size[0];
        note.h = size[1];
        return note;
    }

    /** {w, h}: as wide as the frame's inside, at least {@link #SHARED_NOTE_W}, and tall enough. */
    private static double[] noteSize(CanvasLayout.FrameLayout frame, String text) {
        double w = Math.max(SHARED_NOTE_W,
                frame.w - 2 * de.fizkarlsruhe.ise.ontoboard.layout.FramedGroup.PADDING);
        w = Math.min(w, 480);
        // About 7 px a character at the notes' 12 pt, and a line of 16 px.
        int perLine = Math.max(10, (int) ((w - 16) / 7));
        int lines = 1;
        int used = 0;
        for (String word : text.split(" ")) {
            if (used > 0 && used + 1 + word.length() > perLine) {
                lines++;
                used = word.length();
            } else {
                used += (used == 0 ? 0 : 1) + word.length();
            }
        }
        double h = Math.ceil((lines * 16 + 20) / 20.0) * 20;
        return new double[] {Math.ceil(w / 20) * 20, Math.max(60, h)};
    }

    // ------------------------------------------------------------------ collaboration

    /**
     * Opens the Collaborate dialog, or leaves a session that is already running.
     *
     * <p>One button for both because they are the same question - am I sharing this or not - and
     * a separate Disconnect that only appears sometimes is harder to find than a label that
     * changes.
     */
    private void toggleCollaboration() {
        if (collab != null) {
            collab.stop();
            collab = null;
            graphComponent.setPeerCursors(null);
            graphComponent.getGraphControl().repaint();
            collaborateButton.setText("Collaborate...");
            setSessionStatus("Working through git", LIGHT_OFFLINE);
            return;
        }
        OWLOntology open = getOWLModelManager().getActiveOntology();
        String ontologyIri = open != null && open.getOntologyID().getOntologyIRI().isPresent()
                ? open.getOntologyID().getOntologyIRI().get().toString() : null;
        CollabSettings settings = CollabDialog.show(this, ontologyIri);
        if (settings == null) {
            return;
        }
        if (!settings.isLive()) {
            // A deliberate choice, not a failure: the dialog says so too.
            setSessionStatus("Working through git", LIGHT_OFFLINE);
            JOptionPane.showMessageDialog(this, settings.explainWhyNotLive(),
                    "Working through git", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        // Before connecting, not after. A board that is not this ontology's is legitimate when
        // it is meant - one board across a pair of related files - but when it is not, the
        // consequence is somebody else's classes arriving in this file, and nothing later in the
        // session would say so.
        String mismatch = BoardId.mismatchWarning(settings.getBoard(), ontologyIri);
        if (mismatch != null && JOptionPane.showConfirmDialog(this,
                mismatch + "\n\nConnect anyway?",
                "This board is for another ontology",
                JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE)
                != JOptionPane.YES_OPTION) {
            return;
        }
        collab = new CollabSession(settings.forOntology(ontologyIri), new CanvasCollabHost(),
                javax.swing.SwingUtilities::invokeLater);
        graphComponent.setPeerCursors(collab.getCursors());
        collaborateButton.setText("Disconnect");
        setSessionStatus("Connecting...", LIGHT_ATTENTION);
        // A new session, so the previous one's count no longer describes anything on screen. The
        // only place this is cleared: a reconnect inside a session must not clear it, which is the
        // defect this whole arrangement exists to fix.
        // Armed here, acted on in onJoined - not cleared here. A session that is refused, or that
        // never connects, must leave the previous one's count alone, because those edits are still
        // unshared and this attempt shared nothing.
        clearNoticesOnFirstJoin = true;
        collab.start();
    }

    /**
     * Publishes the pointer position while it moves over the canvas.
     *
     * <p>Throttled because mouse-moved fires far faster than anyone can perceive, and every frame
     * would be a WebSocket write. The client re-sends the last position on its own heartbeat, so
     * a position dropped here is never the last one anyone sees.
     */
    private void installCursorSharing() {
        graphComponent.getGraphControl().addMouseMotionListener(
                new java.awt.event.MouseMotionAdapter() {
                    @Override
                    public void mouseMoved(java.awt.event.MouseEvent event) {
                        shareCursor(event);
                    }

                    @Override
                    public void mouseDragged(java.awt.event.MouseEvent event) {
                        shareCursor(event);
                    }
                });
    }

    private void shareCursor(java.awt.event.MouseEvent event) {
        if (collab == null) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastCursorSentAt < 80) {
            return;
        }
        lastCursorSentAt = now;
        // The event is on the graph control, which is the scrolled content, so only the zoom and
        // the view translate have to be undone - the mirror of PeerCursorLayer. Through the shared
        // converter rather than inline: this path had the arithmetic right and the drop path did not,
        // and one function is what stops them differing again. It also picks up the translate term,
        // which the inline version omitted - zero on a default view, not in general.
        Point inGraph = graphPointFromControl(event.getX(), event.getY());
        lastCursorPoint = inGraph;
        collab.publishCursor(inGraph.x, inGraph.y,
                selectionBridge == null ? null : selectionBridge.currentCanvasSelection());
    }

    /**
     * Says where this editor is looking, without waiting for the mouse to move.
     *
     * <p>Two absences this closes, both of which made a live session look emptier than it was.
     * Selecting a term published nothing until the mouse happened to move afterwards - so clicking a
     * node and reading it, or finding it with Ctrl+F, told nobody; and a peer who joined and then read
     * the diagram without moving the mouse was invisible, indistinguishable from nobody having joined.
     *
     * <p>The position is the last one the peers saw, or the selected node's centre, or the middle of
     * the visible canvas - in that order. The origin is the one answer never given: for anybody who has
     * scrolled, it is somewhere the canvas is not.
     */
    private void announcePresence() {
        if (collab == null) {
            return;
        }
        String selection = selectionBridge == null ? null : selectionBridge.currentCanvasSelection();
        Point where = presencePoint(selection);
        lastCursorPoint = where;
        collab.publishCursor(where.x, where.y, selection);
    }

    /** Where to say this editor is, when the mouse has not said. */
    private Point presencePoint(String selection) {
        if (selection != null) {
            // The selected node's centre beats a stale cursor: it is what the user is actually
            // looking at, and it is where a colleague following them wants to be taken.
            double[] box = boundsOf(selection);
            return new Point((int) (box[0] + box[2] / 2), (int) (box[1] + box[3] / 2));
        }
        if (lastCursorPoint != null) {
            return lastCursorPoint;
        }
        return centreOfTheVisibleCanvas();
    }

    /**
     * Canvas geometry for the operations being published, so a peer draws a new node where it
     * actually is rather than at the origin.
     */
    private OperationMapper.CanvasHints canvasHints() {
        return iri -> {
            Object cell = graph.getCellForId(iri);
            if (!(cell instanceof com.mxgraph.model.mxCell)) {
                return null;
            }
            com.mxgraph.model.mxGeometry geometry =
                    ((com.mxgraph.model.mxCell) cell).getGeometry();
            if (geometry == null) {
                return null;
            }
            // Coloured by the node's OWN namespace, not the ontology's: distinguishing imported
            // vocabulary at a glance is the whole point of the colouring, and publishing every
            // node in the ontology's colour would throw that away on the receiving canvas.
            return new OperationMapper.NodeHint(geometry.getX(), geometry.getY(),
                    geometry.getWidth(), geometry.getHeight(),
                    new PrefixColours(layout.prefixColors).colourFor(iri));
        };
    }

    /** What the session needs from Protege and from this view. */
    private final class CanvasCollabHost implements CollabSession.Host {

        @Override
        public OWLOntology activeOntology() {
            return getOWLModelManager().getActiveOntology();
        }

        @Override
        public void applyChanges(List<OWLOntologyChange> changes) {
            // Through the model manager, never straight into the ontology: that is what keeps
            // Protege's undo and its other views correct for a change that came from someone else.
            getOWLModelManager().applyChanges(changes);
        }

        @Override
        public void onStatus(String status, boolean connected) {
            setSessionStatus(status, connected ? LIGHT_CONNECTED : LIGHT_ATTENTION);
            // The label says what the button will DO, which depends on whether a session exists - not
            // on whether its socket happens to be up this second. Taking it from `connected` meant
            // that during an automatic reconnect, and after a refusal, the button read
            // "Collaborate..." while a live session object was still held: clicking it disconnected
            // instead of opening the dialog, and the only way to find that out was to try.
            collaborateButton.setText(collab != null ? "Disconnect" : "Collaborate...");
        }

        @Override
        public void onPeersChanged() {
            graphComponent.getGraphControl().repaint();
            warnAboutPeersEditingSomethingElse();
        }

        @Override
        public void onUnshareable(int count, String exampleReason) {
            // A running count in its own corner of the status bar rather than a dialog per change:
            // Protege can produce a dozen unshareable axioms from one action, and a dozen modal
            // dialogs would be worse than the problem. The tooltip carries the detail.
            //
            // Not through setSessionStatus, which is what this used to do. That put the count in
            // the label the connection status also writes, so the next "Connected" - and every
            // automatic reconnect produces one - erased it, leaving a green light over a session in
            // which some of the user's axioms had gone nowhere.
            showUnshareable(count, exampleReason);
        }

        @Override
        public void onNotApplied(int count, String exampleReason) {
            // Said on the board line rather than beside the unshareable count, because it is
            // the opposite problem and the remedy is the opposite too: committing does not
            // help, and the thing to do is ask the colleague what they changed. Said once per
            // change, not accumulated into a badge, because unlike an unshared edit of your
            // own there is nothing here you can fix later from this machine.
            setStatus("A change from another editor was not applied here"
                    + (exampleReason == null || exampleReason.trim().isEmpty()
                            ? "" : " - " + exampleReason)
                    + ". The two copies are out of step; " + count
                    + " so far this session.");
        }

        @Override
        public void onPeerGeometry(String iri, java.util.Map<String, Object> data) {
            // The rule is PeerGeometry's: take a colleague's position only for a term this board has
            // no position for, and treat the origin as "no hint" rather than as a coordinate.
            if (PeerGeometry.adoptInto(layout, iri, data)) {
                saveLayoutTo(layoutFile);
            }
        }

        @Override
        public void onSessionEnded(String reason) {
            // A refusal is final. Holding the session afterwards left the button and the state
            // disagreeing; dropping it here is what makes the label above correct.
            if (collab != null) {
                collab.stop();
                collab = null;
            }
            graphComponent.setPeerCursors(null);
            graphComponent.getGraphControl().repaint();
            collaborateButton.setText("Collaborate...");
            setSessionStatus(reason + " - not connected.", LIGHT_ATTENTION);
        }

        @Override
        public void onJoined() {
            // The one place the lasting notices are cleared, and it is a JOIN rather than an
            // attempt. Clearing them where the session is constructed looked equivalent and was
            // not: a connection the server refuses, or one that never comes up, had already wiped a
            // count that was still true of the ontology in front of the user - so the remedy for
            // "3 changes not shared" became "try to collaborate and fail". onConnected fires again
            // on every automatic reconnect, which is why the flag is needed: the invariant this
            // class exists to keep is that a reconnect changes nothing about the count.
            if (clearNoticesOnFirstJoin) {
                clearNoticesOnFirstJoin = false;
                forgetUnshareable();
            }
            announcePresence();
        }
    }

    /**
     * The row of controls above the board.
     *
     * <p>It did not fit. Measured with the real components under Java 11 the bar wanted 1261px and
     * began clipping at 1030; the OntoBoard tab in a 1440px Prot&eacute;g&eacute; window gives it 857,
     * at which {@code Collaborate...} is laid out at x=812 - past the right edge, unpainted and
     * unclickable. {@code JToolBar} uses a {@code BoxLayout}, which lays overflowing children out
     * beyond the container rather than wrapping them, and there is no overflow or chevron to switch
     * on. Nothing said so: the button was simply not there.
     *
     * <p>Three changes bring it to 777px. The layout combo goes - 201px to choose between four
     * entries nobody reopens - and Arrange becomes a button that pops them. Legend, Export and
     * Collaborate move into an overflow menu, because none of them is a thing you do twice a minute.
     * And the two widths that were free to grow are pinned: the Find box, whose slack reached 407px
     * on a wide bar, and the Add button.
     *
     * <p>Add selected, Add all, Find and Inferences stay visible. Inferences is a mode with a visible
     * consequence on the diagram, and a mode you can forget you are in must not be hidden in a menu.
     *
     * <p><b>Since 1.136.0 the bar wraps.</b> The assistant column took a third of the tab's width
     * beside the board (the maintainer's choice, so a proposal's preview stays in view), and 777px
     * in one row no longer fits a 1440px window. {@code JToolBar}'s own {@code BoxLayout} would lay
     * the rest out past the edge, unpainted, as above; {@link
     * de.fizkarlsruhe.ise.ontoboard.canvas.WrapLayout} moves it onto a second row and reports the
     * height of both, so {@code BorderLayout.NORTH} makes room for them.
     */
    private JToolBar buildToolBar() {
        JToolBar bar = new JToolBar();
        bar.setFloatable(false);
        bar.setLayout(new de.fizkarlsruhe.ise.ontoboard.canvas.WrapLayout(
                java.awt.FlowLayout.LEFT, 4, 2));

        // FOCUS, where Add selected and Add all were: since 1.131.0 a board shows every term, so
        // there is nothing to add - and on a board of hundreds, what a reader needs instead is to
        // see what one term is connected to.
        focusButton = new javax.swing.JToggleButton("Focus", new CanvasIcons.Marquee());
        focusButton.setToolTipText("<html><b>Focus on the selection</b><br>Selecting a term "
                + "brings it and everything it is connected to forward,<br>and fades the rest. "
                + "Its disjointness, domains, ranges and rules, and a line<br>to a property "
                + "standing elsewhere, appear only then - with Focus off,<br>not at all."
                + "</html>");
        focusButton.setSelected(focusOnSelection);
        focusButton.addActionListener(a -> {
            focusOnSelection = focusButton.isSelected();
            java.util.prefs.Preferences.userNodeForPackage(SchemaCanvasView.class)
                    .putBoolean(FOCUS_PREFERENCE, focusOnSelection);
            applyFocus();
        });

        arrangeButton = new JButton("Arrange", new CanvasIcons.Tree());
        arrangeButton.setToolTipText("Lay the board out - superclasses above their subclasses");
        arrangeButton.addActionListener(a -> {
            JPopupMenu algorithms = new JPopupMenu();
            for (final CanvasLayouts.Algorithm algorithm : CanvasLayouts.Algorithm.values()) {
                JMenuItem item = new JMenuItem(algorithm.getDisplayName());
                item.addActionListener(b -> arrangeWith(algorithm));
                algorithms.add(item);
            }
            algorithms.show(arrangeButton, 0, arrangeButton.getHeight());
        });

        // What a plain drag does, shown rather than remembered. A mode with no visible state is
        // the thing that makes a canvas feel broken: you drag, something unexpected happens, and
        // nothing on screen would have told you why.
        panButton = new javax.swing.JToggleButton(new CanvasIcons.Hand());
        panButton.setToolTipText("<html><b>Pan (H)</b><br>"
                + CanvasGesture.Mode.PAN.getHelp() + "</html>");
        panButton.addActionListener(a -> applyGestureMode(CanvasGesture.Mode.PAN, true));
        selectButton = new javax.swing.JToggleButton(new CanvasIcons.Marquee());
        selectButton.setToolTipText("<html><b>Select (V)</b><br>"
                + CanvasGesture.Mode.SELECT.getHelp() + "</html>");
        selectButton.addActionListener(a -> applyGestureMode(CanvasGesture.Mode.SELECT, true));
        javax.swing.ButtonGroup gestures = new javax.swing.ButtonGroup();
        gestures.add(panButton);
        gestures.add(selectButton);

        inferencesButton = new javax.swing.JToggleButton("Inferences", new CanvasIcons.Dashed());
        inferencesButton.setToolTipText("Also draw what the running reasoner concludes, dotted");
        inferencesButton.addActionListener(a -> {
            showInferences = inferencesButton.isSelected();
            refresh();
        });

        collaborateButton = new JButton("Collaborate...");
        collaborateButton.addActionListener(a -> toggleCollaboration());

        bar.add(focusButton);
        bar.addSeparator();
        bar.add(panButton);
        bar.add(selectButton);
        bar.addSeparator();
        bar.add(buildFindBox());
        bar.addSeparator();
        bar.add(arrangeButton);
        final JButton framesButton = new JButton("Frames");
        framesButton.setToolTipText("Jump to a frame - a pattern, the properties, or one you drew");
        framesButton.addActionListener(a -> showFramesMenu(framesButton));
        bar.add(framesButton);
        // On a board drawn UML-like no property is a box of its own (1.155.0): their hierarchy,
        // characteristics and domains and ranges are here, on demand.
        propertiesButton = new javax.swing.JToggleButton("Properties");
        propertiesButton.setToolTipText("<html><b>Properties</b><br>This ontology's properties "
                + "and its imports', in their hierarchy,<br>with their characteristics and domain "
                + "and range.<br>A click selects one in Protégé and shows its arrows."
                + "</html>");
        propertiesButton.addActionListener(a -> setPropertiesOpen(propertiesButton.isSelected()));
        bar.add(propertiesButton);
        bar.add(inferencesButton);
        bar.add(javax.swing.Box.createHorizontalGlue());
        // HELP IN SIGHT. The legend lived only in the menu behind the three dots, whose tooltip
        // says "More" - a newcomer looking at a board of coloured shapes had no way to learn
        // what they meant without already knowing where to look.
        final JButton help = new JButton("?");
        help.setToolTipText("What the shapes and lines mean, and the keyboard shortcuts");
        help.addActionListener(a -> {
            JPopupMenu menu = new JPopupMenu();
            JMenuItem legend = new JMenuItem("Legend - what the shapes and lines mean\u2026",
                    new CanvasIcons.Key());
            legend.addActionListener(b -> showLegend());
            menu.add(legend);
            JMenuItem keys = new JMenuItem("Keyboard shortcuts\u2026");
            keys.addActionListener(b -> showShortcuts());
            menu.add(keys);
            JMenuItem guide = new JMenuItem("Start here: the guide\u2026");
            guide.addActionListener(b -> openTheGuide());
            menu.add(guide);
            menu.show(help, 0, help.getHeight());
        });
        bar.add(help);
        bar.add(buildOverflowButton());
        return flat(bar);
    }

    /**
     * The toolbar's buttons, flat (1.159.0, the look phase): their words and icons on the bar,
     * with a background under the pointer, while pressed and while a mode is on.
     */
    static JToolBar flat(JToolBar bar) {
        return de.fizkarlsruhe.ise.ontoboard.canvas.FlatButtons.flatten(bar);
    }

    /**
     * Everything that does not need to be one click away.
     *
     * <p>Collaborate is in here rather than on the bar because it is pressed once a session, and
     * because its state is already reported continuously in the status bar - which is where somebody
     * looks to find out whether they are sharing, not at a button.
     */
    private JButton buildOverflowButton() {
        final JButton more = new JButton(new CanvasIcons.Kebab());
        more.setToolTipText("More");
        more.addActionListener(a -> {
            JPopupMenu menu = new JPopupMenu();

            JMenuItem legend = new JMenuItem("Legend...", new CanvasIcons.Key());
            legend.setToolTipText("What the shapes and lines mean");
            legend.addActionListener(b -> showLegend());
            menu.add(legend);

            JMenuItem export = new JMenuItem("Export image...", new CanvasIcons.Download());
            export.addActionListener(b -> exportWithOptions());
            menu.add(export);
            menu.addSeparator();

            JMenuItem collaborate = new JMenuItem(collaborateButton.getText());
            collaborate.addActionListener(b -> toggleCollaboration());
            menu.add(collaborate);
            menu.addSeparator();

            final javax.swing.JCheckBoxMenuItem expressions =
                    new javax.swing.JCheckBoxMenuItem("Show class expressions", showExpressions);
            expressions.setToolTipText("Draw a node for a restriction, union, complement or "
                    + "enumeration that has no name. Off, those shapes are not drawn at all.");
            expressions.addActionListener(b -> {
                showExpressions = expressions.isSelected();
                java.util.prefs.Preferences.userNodeForPackage(SchemaCanvasView.class)
                        .putBoolean(EXPRESSIONS_PREFERENCE, showExpressions);
                refresh();
                setStatus(showExpressions
                        ? "Class expressions are drawn. A grey rounded node is a restriction, "
                                + "a union, a complement or an enumeration."
                        : "Class expressions are hidden. Anything whose filler has no name is "
                                + "not drawn.");
            });
            menu.add(expressions);
            // How properties are drawn (1.155.0): UML-like unless asked for as boxes.
            final java.util.prefs.Preferences boardPreferences =
                    java.util.prefs.Preferences.userNodeForPackage(SchemaCanvasView.class);
            final Drawing drawing = Drawing.from(effectiveLook());
            final javax.swing.JCheckBoxMenuItem unused =
                    new javax.swing.JCheckBoxMenuItem("Show unused properties", drawing.showUnused);
            unused.setToolTipText("Draw, as boxes, this ontology's own properties that no row and "
                    + "no arrow on the board shows.");
            unused.setEnabled(!drawing.asBoxes);
            unused.addActionListener(b -> {
                boardPreferences.putBoolean(SHOW_UNUSED_PROPERTIES, unused.isSelected());
                refresh();
                setStatus(unused.isSelected()
                        ? "This ontology's properties that no row and no arrow shows are drawn "
                                + "as boxes."
                        : "Only the properties a row or an arrow shows are on the board.");
            });
            final javax.swing.JCheckBoxMenuItem boxes =
                    new javax.swing.JCheckBoxMenuItem("Properties as boxes", drawing.asBoxes);
            boxes.setToolTipText("Draw every property as a box of its own, as before 1.155.0. "
                    + "Off, the board is drawn UML-like: a data property is a row in its class's "
                    + "box, an object property is its arrows.");
            boxes.addActionListener(b -> {
                java.util.Map<String, String> person = personLook();
                person.put(BoardLook.PROPERTIES, boxes.isSelected() ? "boxes" : "rows");
                boardPreferences.put(LOOK_PREFERENCE,
                        BoardLook.format(BoardLook.defaults().withChanges(person).changes()));
                refresh();
                setStatus(boxes.isSelected()
                        ? "Every property is drawn as a box of its own. Arrange puts them in "
                                + "their frames."
                        : "The board is drawn UML-like: a data property is a row in its class's "
                                + "box, an object property is its arrows.");
            });
            if (layout.look != null && layout.look.containsKey(BoardLook.PROPERTIES)) {
                // The project's setting is over the person's: switching here would change nothing.
                boxes.setEnabled(false);
                boxes.setToolTipText("This project sets how its properties are drawn - More > "
                        + "Board settings..., This project.");
            }
            menu.add(boxes);
            menu.add(unused);
            JMenuItem boardSettings = new JMenuItem("Board settings...");
            boardSettings.setToolTipText("Each kind's colour, shape and line, and the arrangement - "
                    + "for all your ontologies, or for this project");
            boardSettings.addActionListener(b -> showBoardSettings());
            menu.add(boardSettings);
            javax.swing.JMenu layers = new javax.swing.JMenu("Show on the board");
            layers.add(layerSwitch("Object properties", SHOW_OBJECT_PROPERTIES));
            layers.add(layerSwitch("Data properties", SHOW_DATA_PROPERTIES));
            layers.add(layerSwitch("Individuals", SHOW_INDIVIDUALS));
            layers.add(layerSwitch("Imported terms", SHOW_IMPORTED));
            layers.add(layerSwitch("Rules", SHOW_RULES));
            menu.add(layers);
            if (isolated != null) {
                JMenuItem whole = new JMenuItem("Show the whole board");
                whole.addActionListener(b -> showWholeBoard());
                menu.add(whole);
            }
            if (!layout.collapsed.isEmpty()) {
                JMenuItem unfold = new JMenuItem("Expand every folded class ("
                        + layout.collapsed.size() + ")");
                unfold.addActionListener(b -> {
                    rememberBoard("expanding every folded class");
                    layout.collapsed.clear();
                    refresh();
                    saveLayoutTo(layoutFile);
                });
                menu.add(unfold);
            }
            if (!Boolean.TRUE.equals(layout.showsEverything) || !layout.hidden.isEmpty()) {
                JMenuItem everything = new JMenuItem(layout.hidden.isEmpty()
                        ? "Show every term" : "Show every term (" + layout.hidden.size()
                                + " hidden)");
                everything.setToolTipText("Put every class, property and individual of the "
                        + "ontology on the board, and keep new ones coming");
                everything.addActionListener(b -> showEverything());
                menu.add(everything);
            }
            menu.addSeparator();

            final javax.swing.JCheckBoxMenuItem snap =
                    new javax.swing.JCheckBoxMenuItem("Snap to grid", graph.isGridEnabled());
            snap.setToolTipText("A 20px grid. Alt while dragging ignores it for one move.");
            snap.addActionListener(b -> {
                graph.setGridEnabled(snap.isSelected());
                graphComponent.setGridVisible(snap.isSelected());
                graphComponent.getGraphControl().repaint();
            });
            menu.add(snap);
            menu.addSeparator();

            JMenuItem shortcuts = new JMenuItem("Keyboard shortcuts\u2026");
            shortcuts.addActionListener(b -> showShortcuts());
            menu.add(shortcuts);

            menu.show(more, 0, more.getHeight());
        });
        return more;
    }

    /**
     * Find a term on the board.
     *
     * <p>The gap this closes is the largest one in the interface, and it is a gap rather than a bug:
     * on a board with a hundred terms - what <em>Add all</em> produces on the pizza ontology, and
     * small for the ontologies this plugin is for - there was no way to locate {@code Margherita}
     * except to drag the canvas until it appeared, or to leave the canvas for the class hierarchy,
     * find it there, and come back. People did the second, which made the canvas a thing to look at
     * rather than to work in.
     *
     * <p>Four keys, because a search box that only searches is half of one. <b>Enter</b> steps to the
     * next match and <b>Shift+Enter</b> back, so a term whose name is a prefix of four others is two
     * keystrokes away rather than a longer query. <b>Ctrl+Enter</b> adds the best match that is in the
     * ontology but not yet on the board - the case where the honest answer to a search is "it exists,
     * you just have not drawn it", and where sending somebody back to the class hierarchy to drag it
     * across is exactly the round trip this box exists to remove. <b>Escape</b> clears the box and
     * returns the keyboard to the canvas.
     *
     * <p>Matching is {@link CanvasSearch}, tested separately, because the ranking is the part that
     * can be quietly wrong: with a plain substring match, typing {@code marg} on the pizza ontology
     * centres whichever of {@code Margherita} and {@code VegetarianMargheritaBase} the ontology
     * happens to list first.
     */
    private JPanel buildFindBox() {
        JPanel box = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 4, 0));
        box.setOpaque(false);

        javax.swing.JLabel caption = new javax.swing.JLabel("Find");
        searchField = new javax.swing.JTextField(13);
        // A floor and a ceiling. JToolBar's BoxLayout pours all of a wide bar's slack into the one
        // growable child, which took the field to 407px on a 1400px bar and left it at its minimum
        // on a narrow one.
        searchField.setMinimumSize(new Dimension(140, searchField.getPreferredSize().height));
        searchField.setToolTipText("<html><b>Find a term on the board</b> by label or IRI."
                + "<br>Enter: go to the match, again for the next &nbsp; Shift+Enter: previous"
                + "<br>Ctrl+Enter: add a match that is in the ontology but not on the board"
                + "<br>Escape: clear &nbsp; Ctrl+F: come back here</html>");
        caption.setLabelFor(searchField);
        // Clicking back in selects the last query, so typing replaces it (1.135.1).
        CanvasSearch.selectAllOnFocus(searchField);

        searchCount = new javax.swing.JLabel(" ");
        searchCount.setFont(searchCount.getFont().deriveFont(
                java.awt.Font.PLAIN, searchCount.getFont().getSize() - 1f));
        // Fixed width so the toolbar does not reflow on every keystroke, which reads as the whole
        // row twitching while you type.
        searchCount.setPreferredSize(new Dimension(92, searchField.getPreferredSize().height));

        searchField.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            @Override
            public void insertUpdate(javax.swing.event.DocumentEvent event) {
                runSearch(true);
            }

            @Override
            public void removeUpdate(javax.swing.event.DocumentEvent event) {
                runSearch(true);
            }

            @Override
            public void changedUpdate(javax.swing.event.DocumentEvent event) {
                runSearch(true);
            }
        });

        bindInField("ontoboard.find.next", javax.swing.KeyStroke.getKeyStroke(
                java.awt.event.KeyEvent.VK_ENTER, 0), () -> stepThroughMatches(1));
        bindInField("ontoboard.find.previous", javax.swing.KeyStroke.getKeyStroke(
                java.awt.event.KeyEvent.VK_ENTER,
                java.awt.event.InputEvent.SHIFT_DOWN_MASK), () -> stepThroughMatches(-1));
        bindInField("ontoboard.find.add", javax.swing.KeyStroke.getKeyStroke(
                java.awt.event.KeyEvent.VK_ENTER,
                java.awt.event.InputEvent.CTRL_DOWN_MASK), this::addBestMatchFromTheOntology);
        bindInField("ontoboard.find.addMeta", javax.swing.KeyStroke.getKeyStroke(
                java.awt.event.KeyEvent.VK_ENTER,
                java.awt.event.InputEvent.META_DOWN_MASK), this::addBestMatchFromTheOntology);
        bindInField("ontoboard.find.clear", javax.swing.KeyStroke.getKeyStroke(
                java.awt.event.KeyEvent.VK_ESCAPE, 0), this::clearSearch);

        box.add(caption);
        box.add(searchField);
        box.add(searchCount);
        box.setMaximumSize(new Dimension(320, Short.MAX_VALUE));
        return box;
    }

    /** One keystroke inside the Find box, without five anonymous actions in the builder. */
    private void bindInField(String name, javax.swing.KeyStroke key, final Runnable action) {
        searchField.getInputMap(javax.swing.JComponent.WHEN_FOCUSED).put(key, name);
        searchField.getActionMap().put(name, new javax.swing.AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(java.awt.event.ActionEvent event) {
                action.run();
            }
        });
    }

    /**
     * A status bar along the bottom, with the zoom controls in it.
     *
     * <p>The status text used to live in the toolbar, which put a line of prose that grows and
     * shrinks - "3 changes not shared", "Disconnected - you switched ontology" - in the middle of a
     * row of buttons, pushing them sideways as it changed and squeezing them out of the panel
     * entirely on a narrow one. A status line belongs under the thing it describes.
     *
     * <p>Zoom sits here rather than in the toolbar for the same reason every drawing tool puts it
     * here: it is a property of the view, not an action on the ontology, and the bottom-right corner
     * is where people look for it.
     */
    private JPanel buildStatusBar() {
        collabStatus = new javax.swing.JLabel("Working through git", new CanvasIcons.Dot(
                LIGHT_OFFLINE), javax.swing.SwingConstants.LEADING);
        collabStatus.setFont(collabStatus.getFont().deriveFont(
                java.awt.Font.PLAIN, collabStatus.getFont().getSize() - 1f));
        collabStatus.setIconTextGap(6);

        boardStatus = (de.fizkarlsruhe.ise.ontoboard.canvas.StatusLine) boardLine();
        // On the right, and invisible until there is something to say. A warning that outlives
        // every connection status needs somewhere no status writes over it.
        unshareableStatus = new javax.swing.JLabel("", new CanvasIcons.Dot(LIGHT_ATTENTION),
                javax.swing.SwingConstants.LEADING);
        unshareableStatus.setFont(unshareableStatus.getFont().deriveFont(
                java.awt.Font.PLAIN, unshareableStatus.getFont().getSize() - 1f));
        unshareableStatus.setIconTextGap(6);
        unshareableStatus.setVisible(false);
        // The zoom controls moved onto the board itself in 1.68.0, where a drawing tool puts them
        // and where they are next to what they act on. Keeping a second copy here would also have
        // meant two buttons claiming to be the readout, with only whichever was built last actually
        // wired to the scale event.
        return statusBar(collabStatus, boardStatus, unshareableStatus);
    }

    /**
     * The board's own line in the status bar, where the board says what it did: read whole, on a
     * second line if it must (1.159.0; 1.157.0's minor).
     */
    static javax.swing.JComponent boardLine() {
        return new de.fizkarlsruhe.ise.ontoboard.canvas.StatusLine();
    }

    /** The status bar: the session's line, the board's, and a warning that outlives them. */
    static JPanel statusBar(javax.swing.JComponent session, javax.swing.JComponent board,
            javax.swing.JComponent warning) {
        JPanel statusBar = new JPanel(new BorderLayout(8, 0));
        Color rule = javax.swing.UIManager.getColor("controlShadow");
        statusBar.setBorder(javax.swing.BorderFactory.createCompoundBorder(
                javax.swing.BorderFactory.createMatteBorder(1, 0, 0, 0,
                        rule == null ? Color.GRAY : rule),
                javax.swing.BorderFactory.createEmptyBorder(2, 8, 2, 4)));
        // The session on the left at a fixed width, the board's own line in the middle taking
        // whatever is left. Fixed, so a long session message does not push the board's line about.
        session.setPreferredSize(new Dimension(220, session.getPreferredSize().height));
        statusBar.add(session, BorderLayout.WEST);
        statusBar.add(board, BorderLayout.CENTER);
        statusBar.add(warning, BorderLayout.EAST);
        return statusBar;
    }

    /**
     * One export button, then the choices.
     *
     * <p>Two buttons for two formats does not scale past two formats, and it put the least
     * interesting decision - the file type - in the toolbar while the one that matters, how big,
     * was not offered at all.
     */
    /**
     * Arranges the board and keeps the result.
     *
     * <p>The capture and the save are the point. Without them an arrangement lived only in the live
     * graph, so the next {@code refresh()} - any edit anywhere in Protege - redrew every node from
     * the stored positions and the arrangement was gone. Somebody who arranged thirty classes into
     * a readable tree and then added one subclass watched the tree collapse.
     *
     * <p>Both other callers of {@code CanvasLayouts.apply} already did this; only the toolbar button
     * did not, which is the kind of difference that survives because each path looks right alone.
     */
    private void arrangeWith(CanvasLayouts.Algorithm algorithm) {
        if (algorithm == null) {
            return;
        }
        // The action undo exists for. Arrange replaces every position at once, so a misdirected click
        // discarded an arrangement somebody had spent an afternoon on, and the only way back was to do
        // it again by hand.
        rememberBoard("arranging the board");
        // The outline is the arrangement the board keeps by itself; anything else is a choice it
        // must not undo the next time a class arrives.
        BoardLook look = effectiveLook();
        layout.arrangedByHand = algorithm == arrangementOf(look) ? Boolean.FALSE : Boolean.TRUE;
        OWLOntology ontology = getOWLModelManager().getActiveOntology();
        if (algorithm == arrangementOf(look)
                && Boolean.TRUE.equals(layout.showsEverything) && ontology != null) {
            // The outline the board opened with, patterns found again: a board saved before a
            // pattern could be recognised by its terms gets its frame here.
            arrangeEverything(ontology, true, false);
        } else {
            // Laid out without the assistant's preview, which is drawn again after (N10 review).
            boolean previewing = link.previewing();
            if (previewing) {
                arranging = true;
                try {
                    refresh();
                } finally {
                    arranging = false;
                }
            }
            movingProgrammatically = true;
            java.util.List<de.fizkarlsruhe.ise.ontoboard.layout.BoardSections.Section> sections =
                    null;
            try {
                if (algorithm == CanvasLayouts.Algorithm.SECTIONS) {
                    sections = CanvasLayouts.applySections(graph, null, true, look);
                } else {
                    keptInFrames = CanvasLayouts.apply(graph, algorithm, look);
                }
            } finally {
                movingProgrammatically = false;
            }
            capturePositions();
            if (sections != null) {
                frameSections(sections);
                refresh();
            } else {
                // The outline's frames went with the outline; drawn again from the board they
                // would enclose nothing (1.135.1).
                int frames = layout.frames.size();
                frameSections(java.util.Collections
                        .<de.fizkarlsruhe.ise.ontoboard.layout.BoardSections.Section>emptyList());
                if (layout.frames.size() != frames) {
                    refresh();
                }
            }
            saveLayoutTo(layoutFile);
            if (previewing) {
                refresh();
            }
        }
        // Fit afterwards, because even a well-shaped tree is bigger than the viewport: a corrected
        // 31-term hierarchy is 3694px wide, so on a 1200px panel the user saw six terms of thirty-one
        // and no evidence that Arrange had done anything at all. But not below a size that can be
        // read: Outline is the guide's remedy for an untidy board, and a tester found it left a board
        // of six patterns at 18%, where nothing could be read and their place was lost.
        fitToWindow();
        boolean fitted = graph.getView().getScale() >= LEGIBLE;
        if (!fitted) {
            zoomAround(LEGIBLE, zoomAnchor());
            updateZoomReadout();
        }
        setStatus(CanvasZoom.arranged(fitted, fitted ? graph.getView().getScale() : LEGIBLE,
                algorithm)
                + inFramesSentence(algorithm == CanvasLayouts.Algorithm.SECTIONS ? 0 : keptInFrames));
        keptInFrames = 0;
    }

    /** How many terms the last arrangement left in their frames. */
    private int keptInFrames;

    /** What Arrange says about the terms it left in frames, so nobody looks for them moved. */
    static String inFramesSentence(int kept) {
        if (kept <= 0) {
            return "";
        }
        return kept == 1 ? " The term inside a frame stays where it is."
                : " The " + kept + " terms inside frames stay where they are.";
    }

    /** The smallest zoom Arrange leaves a board at: labels can still be read. */
    private static final double LEGIBLE = 0.5;

    private void exportWithOptions() {
        JComboBox<String> format = new JComboBox<String>(new String[] {
            "PNG - a picture, for slides and papers",
            "SVG - vector, scales without blurring",
            "DOT - the graph itself, to render with GraphViz"});
        JComboBox<String> resolution = new JComboBox<String>(new String[] {
            "Screen size (1x)", "Double (2x)", "Triple (3x) - for print"});
        // H5 (1.156.0): what the picture holds - the whole board at any zoom, which is the
        // default, or the part chosen - and a key of only what it shows.
        JComboBox<String> what = new JComboBox<String>(EXPORT_AREAS);
        // On by default. A diagram whose dashed arrows and outline colours are unexplained is
        // one the reader has to be told about separately, and the picture usually outlives the
        // conversation - so the key travels with it unless somebody says otherwise.
        JComboBox<String> key = new JComboBox<String>(new String[] {
            "The kinds and namespaces in the picture", "None"});
        javax.swing.JCheckBox notes = new javax.swing.JCheckBox("Include notes", true);

        javax.swing.JPanel form = new javax.swing.JPanel(new java.awt.GridLayout(0, 2, 6, 6));
        form.add(new javax.swing.JLabel("Format"));
        form.add(format);
        form.add(new javax.swing.JLabel("What"));
        form.add(what);
        form.add(new javax.swing.JLabel("Key"));
        form.add(key);
        form.add(new javax.swing.JLabel(""));
        form.add(notes);
        form.add(new javax.swing.JLabel("Resolution"));
        form.add(resolution);
        // Only a raster has a resolution, and only a drawn picture has a part, a key and notes:
        // DOT is handed to another layout engine, which will draw its own.
        format.addActionListener(a -> {
            resolution.setEnabled(format.getSelectedIndex() == 0);
            boolean drawn = format.getSelectedIndex() != 2;
            what.setEnabled(drawn);
            key.setEnabled(drawn);
            notes.setEnabled(drawn);
        });

        if (JOptionPane.showConfirmDialog(this, form, "Export diagram",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE)
                != JOptionPane.OK_OPTION) {
            return;
        }
        String extension = format.getSelectedIndex() == 0 ? "png"
                : format.getSelectedIndex() == 1 ? "svg" : "dot";
        CanvasExport.Area area = CanvasExport.Area.values()[what.getSelectedIndex()];
        if (area == CanvasExport.Area.SELECTION && graph.getSelectionCount() == 0
                && !"dot".equals(extension)) {
            JOptionPane.showMessageDialog(this, "Nothing is selected. Select the boxes to export"
                    + " - a frame brings the boxes it holds - and export again.",
                    "Export diagram", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        // The 1.156.0 review: a selection of lines only drew nothing, and wrote one white pixel.
        if (area == CanvasExport.Area.SELECTION && !"dot".equals(extension)
                && CanvasExport.drawsNothing(graph, area, null, notes.isSelected())) {
            JOptionPane.showMessageDialog(this, CanvasExport.nothingToDrawMessage(),
                    "Export diagram", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        exportTo(extension, 1.0 + resolution.getSelectedIndex(), area, notes.isSelected(),
                key.getSelectedIndex() == 0);
    }

    /** The export's choices of what the picture holds, in {@link CanvasExport.Area}'s order. */
    static final String[] EXPORT_AREAS = {"The whole board", "What is shown now",
        "The selection"};

    private void exportTo(String extension, double scale, CanvasExport.Area area, boolean notes,
            boolean withKey) {
        JFileChooser chooser = new JFileChooser();
        chooser.setSelectedFile(new File("schema-diagram." + extension));
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        // D18: under Show only this, the whole board is the part shown.
        graph.setShowingPart(isolated != null);
        java.awt.Rectangle shown = area == CanvasExport.Area.SHOWN_NOW
                && graphComponent.getViewport() != null
                ? graphComponent.getViewport().getViewRect() : null;
        // The same two lists the Legend dialog is built from, so the picture and the dialog
        // cannot disagree about what the board's colours mean - kept to what the picture shows.
        java.util.List<de.fizkarlsruhe.ise.ontoboard.canvas.CanvasLegend.Entry> entries =
                withKey ? de.fizkarlsruhe.ise.ontoboard.canvas.CanvasLegend.entries(effectiveLook()) : null;
        java.util.List<de.fizkarlsruhe.ise.ontoboard.canvas.CanvasLegend.Namespace> namespaces =
                withKey ? namespacesOnTheBoard(idsOf(CanvasExport.cellsFor(graph, area, shown,
                        notes))) : null;
        try {
            if ("dot".equals(extension)) {
                java.nio.file.Files.write(chooser.getSelectedFile().toPath(),
                        de.fizkarlsruhe.ise.ontoboard.canvas.DotExport
                                .of(lastProjection, ontologyIriOf(
                                        getOWLModelManager().getActiveOntology()))
                                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
            } else if ("png".equals(extension)) {
                CanvasExport.writePng(graph, chooser.getSelectedFile(), scale, area, shown,
                        notes, entries, namespaces);
            } else {
                CanvasExport.writeSvg(graph, chooser.getSelectedFile(), area, shown, notes,
                        entries, namespaces);
            }
        } catch (CanvasExport.TooLarge tooLarge) {
            // Nothing was written; the message names the scale that fits.
            JOptionPane.showMessageDialog(this, "<html><body style='width:420px'>"
                    + tooLarge.getMessage().replace("&", "&amp;").replace("<", "&lt;")
                    + "</body></html>", "Export diagram", JOptionPane.WARNING_MESSAGE);
        } catch (IOException e) {
            JOptionPane.showMessageDialog(this, "Export failed: " + e.getMessage(),
                    "OntoBoard", JOptionPane.ERROR_MESSAGE);
        }
    }

    /** The ids of these cells. */
    private java.util.List<String> idsOf(Object[] cells) {
        java.util.List<String> ids = new java.util.ArrayList<String>();
        for (Object cell : cells) {
            String id = graph.getIdForCell(cell);
            if (id != null) {
                ids.add(id);
            }
        }
        return ids;
    }

    /**
     * Namespace IRI to the prefix the ontology declares for it, for the exported key.
     *
     * <p>Inverted from {@code Curies}, which already reads an ontology's own prefix map for the
     * identifiers shown on nodes - so the key and the node labels name a namespace the same way
     * rather than two ways in one picture.
     */
    private java.util.Map<String, String> prefixesByNamespace() {
        java.util.Map<String, String> byNamespace = new java.util.HashMap<String, String>();
        try {
            for (java.util.Map.Entry<String, String> declared
                    : de.fizkarlsruhe.ise.ontoboard.model.Curies
                            .prefixesOf(getOWLModelManager().getActiveOntology()).entrySet()) {
                // Longest namespace wins, as it does for the identifiers on nodes: an ontology
                // declaring both obo: and a narrower bfo: must not label one namespace twice.
                String existing = byNamespace.get(declared.getValue());
                if (existing == null || declared.getKey().length() < existing.length()) {
                    byNamespace.put(declared.getValue(), declared.getKey());
                }
            }
        } catch (RuntimeException noPrefixes) {
            return byNamespace;
        }
        return byNamespace;
    }

    /** A separator, unless the menu is empty or already ends with one. */
    private static void separate(JPopupMenu menu) {
        int count = menu.getComponentCount();
        if (count > 0 && !(menu.getComponent(count - 1) instanceof JPopupMenu.Separator)) {
            menu.addSeparator();
        }
    }

    private void installContextMenu() {
        graphComponent.getGraphControl().addMouseListener(new MouseAdapter() {

            /** Tells a right-click from the end of a pan, whichever event the platform triggers on. */
            private final PopupGesture gesture = new PopupGesture();

            @Override
            public void mousePressed(MouseEvent event) {
                gesture.pressed(event);
            }

            @Override
            public void mouseReleased(MouseEvent event) {
                // A right-drag pans this canvas, by design - isPanningEvent defers to the library
                // for any non-left button. But on Windows the popup trigger IS the button-3
                // release, so the documented pan gesture ended with an eleven-item menu opening
                // wherever the user happened to drag to, every single time. The tolerance is the
                // same threshold mxGraphComponent.isSignificant uses to tell a click from a drag.
                if (!gesture.opensMenu(event, graphComponent.getTolerance())) {
                    return;
                }
                Object cell = graphComponent.getCellAt(event.getX(), event.getY());
                String iri = graph.getIdForCell(cell);
                JPopupMenu menu = new JPopupMenu();

                boolean onAnnotation = iri != null && SchemaGraph.isAnnotationId(iri);
                boolean onTerm = iri != null && !onAnnotation && membership.contains(iri);
                // A line of the assistant's proposal is not in the ontology yet, or is about to
                // leave it: its menu decides the change, and no axiom of it is deleted or
                // explained from here (N11, 1.158.0).
                boolean onEdge = cell != null && graph.getModel().isEdge(cell)
                        && !graph.isPreview(cell);

                // Where the user actually right-clicked, in graph coordinates, worked out
                // once while the event is still in hand.
                //
                // Four call sites below used to get this wrong in two different ways. The note and
                // frame items asked `getGraphControl().getMousePosition()` from inside their action
                // listeners - by which time the pointer is over the menu, not the canvas, so it
                // returns null and both fell back to (60, 60). Every note a curator placed landed
                // in the top-left corner, stacked on the ones before it, however far away they were
                // looking. "New class here..." captured the raw event coordinates, which are
                // graph-control pixels: correct at 100% zoom and wrong by the scale factor at any
                // other, so after a wheel-zoom a term appeared nowhere near the click.
                //
                // getPointForEvent is JGraphX's own converter and handles scale and translation. The
                // double-click path has always used it, which is why that one gesture was right.
                // Using the library's arithmetic rather than repeating it here is also why there is
                // no unit test for the conversion: there is no longer any arithmetic of ours to test.
                com.mxgraph.util.mxPoint graphPoint = graphComponent.getPointForEvent(event);
                final java.awt.Point where =
                        new java.awt.Point((int) graphPoint.getX(), (int) graphPoint.getY());

                // ---- 1. what is under the cursor -------------------------------------------
                // N11 (1.158.0): a box or line the assistant's proposal draws says its change
                // first, and decides it as the change's card does.
                for (JMenuItem proposed : link.menuFor(iri)) {
                    menu.add(proposed);
                }
                separate(menu);
                if (onAnnotation) {
                    boolean note = iri.startsWith(SchemaGraph.NOTE_ID_PREFIX);
                    if (note) {
                        // H2 (1.156.0): first, where the note is kept - asked in the study.
                        JMenuItem kept = new JMenuItem(NoteToEditorNote.whereKept(
                                layoutFile == null ? null : CanvasLayoutStore.sidecarFor(
                                        layoutFile)));
                        kept.setEnabled(false);
                        menu.add(kept);
                    }
                    JMenuItem edit = new JMenuItem("Edit this note or frame\u2026");
                    edit.addActionListener(a -> editAnnotation(iri));
                    menu.add(edit);
                    if (note) {
                        JMenuItem toEditorNote = new JMenuItem("Make it an editorial note\u2026");
                        toEditorNote.setToolTipText("Writes the note's words as the editor note "
                                + "(IAO:0000116) of a term you choose, and takes the note off the "
                                + "board");
                        toEditorNote.addActionListener(a -> makeEditorialNote(iri));
                        menu.add(toEditorNote);
                    }
                    menu.add(colourMenuFor(iri));
                }
                if (onTerm && getOWLModelManager().getActiveOntology().containsClassInSignature(
                        IRI.create(iri), org.semanticweb.owlapi.model.parameters.Imports.INCLUDED)) {
                    final com.mxgraph.model.mxGeometry box = graph.getModel().getGeometry(cell);
                    JMenuItem subclass = new JMenuItem("New subclass\u2026");
                    subclass.setToolTipText("A class under this one, placed beside it (Tab)");
                    subclass.addActionListener(a -> {
                        double[] spot = OntologyProjection.belowItsParent(layout, box.getX(),
                                box.getY(), box.getHeight());
                        createEntityAt(EntityFactory.Kind.CLASS, (int) spot[0], (int) spot[1],
                                IRI.create(iri));
                    });
                    menu.add(subclass);
                    JMenuItem member = new JMenuItem("New individual of this class\u2026");
                    member.setToolTipText("An instance of this class, placed beside it");
                    member.addActionListener(a -> {
                        double[] spot = OntologyProjection.belowItsParent(layout, box.getX(),
                                box.getY(), box.getHeight());
                        createEntityAt(EntityFactory.Kind.INDIVIDUAL, (int) spot[0],
                                (int) spot[1], IRI.create(iri));
                    });
                    menu.add(member);
                }
                if (onTerm && layout.collapsed.contains(iri)) {
                    JMenuItem open = new JMenuItem("Expand subclasses ("
                            + folded.getOrDefault(iri, 0) + ")");
                    open.setToolTipText("Draw again everything under this class");
                    open.addActionListener(a -> fold(iri, false));
                    menu.add(open);
                } else if (onTerm && drawnUnder(iri) > 0) {
                    JMenuItem close = new JMenuItem("Collapse subclasses");
                    close.setToolTipText("Fold away everything under this class - its subclasses"
                            + " and their individuals - until it is expanded again");
                    close.addActionListener(a -> fold(iri, true));
                    menu.add(close);
                }
                if (onTerm) {
                    JMenuItem only = new JMenuItem("Show only this and its neighbours");
                    only.setToolTipText("Hide everything else until More > Show the whole board");
                    only.addActionListener(a -> {
                        if (!graph.isCellSelected(cell)) {
                            graph.setSelectionCell(cell);
                        }
                        isolateSelection();
                    });
                    menu.add(only);
                    JMenuItem expand = new JMenuItem("Expand neighbours (1 hop)");
                    expand.setToolTipText("Put everything directly related to this term on the "
                            + "board, in a ring around it");
                    expand.addActionListener(a -> expandNeighbours(iri));
                    menu.add(expand);

                    // Offered only when there is something to take back, counted over what is still
                    // on the board: the user may have removed some of those terms by hand since, and
                    // a menu item promising to remove four when three remain is a menu item that
                    // reports the wrong number after doing the right thing.
                    List<String> lastExpansion = stillOnTheBoard(expansions.get(iri));
                    if (!lastExpansion.isEmpty()) {
                        JMenuItem collapse = new JMenuItem(
                                "Collapse (" + lastExpansion.size() + " added)");
                        collapse.setToolTipText("Take the terms that expansion added off the board. "
                                + "The ontology is not touched.");
                        collapse.addActionListener(a -> collapseExpansion(iri));
                        menu.add(collapse);
                    }

                    // The note a domain expert leaves is the one that belongs in the ontology, and
                    // reading it used to mean leaving the canvas: the heavy border said a note
                    // existed and nothing on the board would say what it was. The main menu's
                    // Notes > Note on the selected term... writes the same IAO:0000116, so this is
                    // the same capability where the user is already looking.
                    JMenuItem note = new JMenuItem(
                            EditorNotes.notesOn(getOWLModelManager().getActiveOntology(),
                                    IRI.create(iri), EditorNotes.Kind.EDITOR).isEmpty()
                                    ? "Editorial note\u2026" : "Editorial note (has one)\u2026");
                    note.setToolTipText("An IAO:0000116 editor note. Unlike a sticky note this is "
                            + "in the ontology and travels with it.");
                    note.addActionListener(a -> editEditorialNote(iri));
                    menu.add(note);
                    // On the ontology's own terms: an imported term's definition is its author's.
                    // Declared here, not merely mentioned: an imported class the file's axioms use
                    // is in its signature too, and a tester was offered to define one.
                    if (declaredIn(getOWLModelManager().getActiveOntology(), iri)) {
                        boolean defined = !de.fizkarlsruhe.ise.ontoboard.prov.TermDefinitions.of(
                                getOWLModelManager().getActiveOntology(), IRI.create(iri)).isEmpty();
                        JMenuItem definition = new JMenuItem(
                                defined ? "Definition (has one)\u2026" : "Definition\u2026");
                        definition.setToolTipText("What the term means, as IAO:0000115: what a "
                                + "quality report asks every term for.");
                        definition.addActionListener(a -> editDefinition(iri));
                        menu.add(definition);
                    }

                    // The board is where a person sees which terms a question is about, so this
                    // is where they hand one to the assistant (1.136.0). It joins the context
                    // chips in this window's assistant column; nothing is sent until they ask.
                    JMenuItem toAssistant = new JMenuItem("Add to assistant context");
                    // To the column in the board's own tab, where it has one (1.160.0, M5).
                    final java.awt.Container boardsTab = (java.awt.Container) javax.swing
                            .SwingUtilities.getAncestorOfClass(org.protege.editor.core.ui.workspace
                                    .WorkspaceTab.class, SchemaCanvasView.this);
                    boolean canAdd = de.fizkarlsruhe.ise.ontoboard.assistant.host
                            .AssistantSessions.canAdd(getOWLEditorKit(), boardsTab);
                    toAssistant.setEnabled(canAdd);
                    toAssistant.setToolTipText(canAdd
                            ? "Send this term with the next questions to the assistant."
                            : "Open the Assistant column first.");
                    toAssistant.addActionListener(a -> de.fizkarlsruhe.ise.ontoboard.assistant
                            .host.AssistantSessions.addTerm(getOWLEditorKit(), boardsTab,
                                    IRI.create(iri)));
                    menu.add(toAssistant);
                }

                if (onEdge) {
                    // The question an unexpected dotted edge provokes, answered where it is
                    // provoked. Without it the canvas could draw a conclusion and never say
                    // where it came from, which is the wrong relationship to have with a
                    // reasoner: the useful question is almost never "is this right", it is
                    // "which of my axioms did I not mean".
                    final String inferredEdgeId = graph.getIdForCell(cell);
                    if (isInferred(inferredEdgeId)) {
                        JMenuItem why = new JMenuItem("Why is this inferred?…");
                        why.setToolTipText("The axioms that force this conclusion. The reasoner "
                                + "is asked, so it can take a while on a large ontology.");
                        why.addActionListener(a -> explainInferredEdge(inferredEdgeId));
                        menu.add(why);
                    }
                }

                // ---- 2. what it can be joined to -------------------------------------------
                if (onTerm) {
                    menu.addSeparator();
                    JMenuItem hierarchy = new JMenuItem("Set parent or type\u2026");
                    hierarchy.setToolTipText("Assert rdfs:subClassOf, rdf:type or "
                            + "rdfs:subPropertyOf between this term and another on the board");
                    hierarchy.addActionListener(a -> createHierarchyLinkFrom(iri));
                    menu.add(hierarchy);

                    JMenuItem relate = new JMenuItem("Relate to another term\u2026");
                    relate.setToolTipText("An object property restriction. Dragging from this "
                            + "node's handle to another does the same thing.");
                    relate.addActionListener(a -> createRelationFrom(iri));
                    menu.add(relate);
                }

                // ---- 3. what can be made here ----------------------------------------------
                separate(menu);
                JMenuItem newClass = new JMenuItem("New class here\u2026");
                newClass.addActionListener(a -> createEntityAt(
                        EntityFactory.Kind.CLASS, where.x, where.y));
                menu.add(newClass);

                JMenuItem newIndividual = new JMenuItem("New individual here\u2026");
                newIndividual.addActionListener(a -> createEntityAt(
                        EntityFactory.Kind.INDIVIDUAL, where.x, where.y));
                menu.add(newIndividual);

                JMenuItem addNote = new JMenuItem("Sticky note here\u2026");
                addNote.setToolTipText("A note on the diagram. It is not in the ontology and "
                        + "never appears in a release - see OntoBoard > Terms > Note on the selected term... for one that does.");
                addNote.addActionListener(a -> createStickyNote(where));
                menu.add(addNote);

                JMenuItem addFrame = new JMenuItem("Frame here\u2026");
                addFrame.setToolTipText("A labelled region to group what is inside it. Also only "
                        + "on the diagram.");
                addFrame.addActionListener(a -> createFrame(where));
                menu.add(addFrame);

                // ---- 4. what it takes away, last -------------------------------------------
                if (onTerm || onAnnotation || onEdge) {
                    menu.addSeparator();
                }
                if (onTerm) {
                    JMenuItem remove = new JMenuItem(Boolean.TRUE.equals(layout.showsEverything)
                            ? "Hide from board" : "Remove from board");
                    remove.setToolTipText("The term and its axioms stay in the ontology."
                            + (Boolean.TRUE.equals(layout.showsEverything)
                                    ? " It stays hidden until More > Show every term." : ""));
                    remove.setAccelerator(javax.swing.KeyStroke.getKeyStroke(
                            java.awt.event.KeyEvent.VK_DELETE, 0));
                    remove.addActionListener(a -> {
                        membership.remove(iri);
                        refresh();
                        // Saved now: on a board that shows everything, a hidden term is the one
                        // thing a restart would otherwise put back.
                        saveLayoutTo(layoutFile);
                    });
                    menu.add(remove);
                }
                if (onEdge) {
                    final String edgeId = graph.getIdForCell(cell);
                    if (isInferred(edgeId)) {
                        // An inferred edge has no axiom behind it, so there is nothing to delete.
                        // Offering the item anyway produced "Cannot work out which axiom edge
                        // 'inf|...' stands for", which reads as a plugin defect rather than as the
                        // plain fact that the reasoner worked this out and the ontology does not
                        // say it. A disabled item explains; a missing one leaves the user
                        // right-clicking again to check they had not misread the menu.
                        JMenuItem inferred = new JMenuItem("Inferred - no axiom to delete");
                        inferred.setEnabled(false);
                        inferred.setToolTipText("The reasoner worked this out; the ontology does "
                                + "not assert it. Nothing to remove - but \"Why is this "
                                + "inferred?\" above names the axioms that do force it, and "
                                + "those can be deleted.");
                        menu.add(inferred);
                    } else {
                        JMenuItem deleteAxiom = new JMenuItem("Delete axiom from ontology\u2026");
                        deleteAxiom.addActionListener(a -> deleteAxiomFor(edgeId));
                        menu.add(deleteAxiom);
                    }
                }
                if (onAnnotation) {
                    JMenuItem delete = new JMenuItem("Delete this note or frame");
                    delete.addActionListener(a -> deleteAnnotation(iri));
                    menu.add(delete);
                }

                menu.show(graphComponent.getGraphControl(), event.getX(), event.getY());
            }
        });
    }

    /**
     * Starts the view over for whichever ontology Protege just made active. By the time
     * {@code ACTIVE_ONTOLOGY_CHANGED} fires, {@code getOWLModelManager().getActiveOntology()}
     * already returns the INCOMING ontology, not the one this view is currently showing.
     * That makes ordering critical:
     *
     * <ol>
     *   <li>Capture live node positions from the still-on-screen outgoing diagram into
     *       {@link #layout}, if there is anything to keep - see {@link #saveOnTheWayOut}.
     *   <li>Save that {@link #layout} to {@link #currentOntologyFile} - the file recorded
     *       when it was loaded, i.e. the OUTGOING ontology's sidecar. Recomputing the file
     *       here via {@code getActiveOntology()} would resolve to the incoming ontology's
     *       document instead, and this save would silently overwrite the incoming
     *       ontology's sidecar with the outgoing diagram - the exact corruption this
     *       method exists to prevent.
     *   <li>Only then load (or create) the layout for the now-active incoming ontology,
     *       replacing {@link #layout}, {@link #currentOntologyFile} and {@link #membership}
     *       wholesale.
     *   <li>Redraw.
     * </ol>
     */
    private void switchToActiveOntology() {
        saveOnTheWayOut();

        stopCollaborationIfTheOntologyChanged();
        loadLayoutForActiveOntology();
        // The history described the previous ontology's board. Restoring it here would put back
        // identifiers this ontology does not declare, which the sidecar loader prunes to nothing - so
        // "undo" would empty the board rather than restore it.
        history.clear();
        expansions.clear();
        // An answer drawn on the board was about the ontology that was active (N10, 1.158.0).
        link.ontologySwitched();
        if (!fillTheBoardIfNew()) {
            refresh();
        }
    }

    /**
     * Ends a live session when the user switches to a different ontology.
     *
     * <p>A board belongs to an ontology, and after a switch the canvas is showing something the
     * session is not about: peer cursors are positions in the other ontology's diagram, and the
     * edits being made here are not the ones the board carries. {@link CollabSession} now refuses to
     * publish or apply across that boundary, so nothing is corrupted by staying connected - but a
     * connected toolbar over an ontology that is not being shared says the opposite of the truth,
     * which is its own kind of wrong.
     *
     * <p>So it disconnects and says why, rather than leaving a half-state to be discovered. Coming
     * back to the original ontology does not reconnect on its own; that would be a surprising amount
     * of initiative for something holding a credential.
     */
    private void stopCollaborationIfTheOntologyChanged() {
        if (collab == null) {
            return;
        }
        OWLOntology sessionOntology = collab.getSubject();
        OWLOntology nowActive = getOWLModelManager().getActiveOntology();
        if (sessionOntology == null || sessionOntology.equals(nowActive)) {
            return;
        }
        collab.stop();
        collab = null;
        graphComponent.setPeerCursors(null);
        lastPeerOntologyWarning = null;
        collaborateButton.setText("Collaborate...");
        String message = "Disconnected: the session was for "
                + ontologyIriOf(sessionOntology)
                + ", and you have switched to another ontology. Collaborate... to start a session "
                + "for this one.";
        setSessionStatus("Disconnected - you switched ontology", LIGHT_ATTENTION);
        collabStatus.setToolTipText(message);
        LOGGER.info("OntoBoard: {}", message);
    }

    /**
     * Produces a clean, correctly-IRI-stamped layout for an ontology that has no
     * persisted diagram yet. Kept as the single source of truth for "what does an empty
     * layout for ontology X look like" - the clearing it performs is a no-op here (a
     * freshly constructed {@link CanvasLayout} is already empty), but it stamps
     * {@code ontologyIri} the same way a loaded sidecar would have, and it is never
     * called on a layout that came from an existing sidecar, so it can never discard
     * persisted membership or positions. Package-private so a unit test can drive it
     * directly without a live {@code OWLEditorKit}.
     */
    static void resetLayoutForOntology(OWLOntology ontology, CanvasLayout layout) {
        // Null when Protege has nothing open. An empty board for no ontology is the honest
        // result; until 1.74.0 this threw and took the whole view with it.
        layout.ontologyIri = ontology == null
                ? ""
                : ontology.getOntologyID().getOntologyIRI().transform(Object::toString).or("");
        layout.onCanvas.clear();
        layout.nodes.clear();
        layout.frames.clear();
        layout.notes.clear();
        layout.prefixColors.clear();
        layout.prefixFills.clear();
    }

    /**
     * Re-renders the canvas. {@link SchemaGraph#render} clears and recreates every cell,
     * which silently drops any live selection - so whatever was selected beforehand is
     * captured and handed to {@link SelectionBridge#resyncAfterRender} afterwards, which
     * restores it if it is still on the canvas, or clears it (and reports the loss outward)
     * if it is not. {@code selectionBridge} is null the first time this runs, during
     * {@link #initialiseOWLView()}, before there is anything to preserve.
     */
    private void refresh() {
        String selectedBeforeRender =
                selectionBridge != null ? selectionBridge.currentCanvasSelection() : null;

        // A pattern imported since the last refresh arrives as a group, in a frame that names it,
        // rather than scattered along the top of the board among everything else.
        frameAnyArrivedPattern();
        stale = false;
        hideWhatFoldedClassesHeld(getOWLModelManager().getActiveOntology());
        boolean gained = includeNewTerms();
        boolean lost = dropGoneTerms();
        if (gained || lost) {
            sayTheCountAgain();
        }
        // An import taken back takes its pattern's frame off, and counts as a loss: the sidecar
        // reload had already dropped its terms, so a self-arranging board saw nothing go (1.135.1).
        boolean takenAway = importTakenAway;
        importTakenAway = false;
        // Only the frames of the patterns whose imports went (1.135.1 review).
        java.util.Set<String> patternsGone = new java.util.HashSet<String>(patternsTakenAway);
        patternsTakenAway.clear();
        boolean unframed = takenAway && unframePatternsNoLongerImported(patternsGone);
        if ((gained || lost || (takenAway && !layout.onCanvas.isEmpty())) && !arranging
                && arrangesItself()) {
            rememberBoard("arranging the board");
            arrangeEverything(getOWLModelManager().getActiveOntology(), true);
            return;
        }
        dropEmptyPatternFrames();
        if (unframed) {
            // A board arranged by hand keeps the frame gone across a restart.
            saveLayoutTo(layoutFile);
        }

        Drawing drawing = Drawing.from(effectiveLook());
        OWLOntology active = getOWLModelManager().getActiveOntology();
        java.util.Set<String> members = drawnMembers(active);
        Projection projection = drawBoard(active, members, showExpressions, drawing);
        if (!drawing.asBoxes) {
            dropEmptyPropertyFrames(layout.frames, projection);
        }
        projection = withInferences(projection);
        if (!java.util.prefs.Preferences.userNodeForPackage(SchemaCanvasView.class)
                .getBoolean(SHOW_RULES, true)) {
            projection = projection.withoutRules();
        }
        if (!folded.isEmpty()) {
            java.util.List<de.fizkarlsruhe.ise.ontoboard.model.CanvasNode> relabelled =
                    new java.util.ArrayList<de.fizkarlsruhe.ise.ontoboard.model.CanvasNode>();
            for (de.fizkarlsruhe.ise.ontoboard.model.CanvasNode node : projection.getNodes()) {
                Integer under = folded.get(node.getId());
                relabelled.add(under == null ? node
                        : node.withLabel(node.getLabel() + "  \u25B8 " + under));
            }
            projection = new Projection(relabelled, projection.getEdges());
        }
        // Kept because the DOT export needs the model rather than the rendered picture, and
        // recomputing it at export time could disagree with what is on screen. Without the
        // assistant's preview: its provisional terms are not the ontology's (N10 review).
        lastProjection = projection;
        // An answer's open changes over what the board draws, dashed (N10): a new class under its
        // parent, a class they name brought on beside what they relate it to. Not while the board
        // is arranged: its boxes are not the board's to lay out, and went on being laid out
        // around after it went (review).
        if (!arranging) {
            projection = proposalOnTheBoard.over(active, members, showExpressions, drawing,
                    projection);
            graph.placeUnder(proposalOnTheBoard.anchors());
        }
        boolean restyled = applyLook();
        graph.render(projection, layout);
        if (restyled) {
            // Every cell's style read again from the stylesheet the look just built.
            graph.refresh();
        }
        // An edit that adds, renames or moves a property shows in the open properties panel too.
        if (propertiesPanel != null && propertiesPanel.isVisible()) {
            propertiesPanel.show(de.fizkarlsruhe.ise.ontoboard.model.PropertyOutline.of(
                    getOWLModelManager().getActiveOntology()));
        }
        // A pin on a cell the rebuild dropped would be a card floating where that term used to
        // be, saying something true about something no longer on the board.
        ((CollaborativeGraphComponent) graphComponent).getPins()
                .keepOnly(graph.tooltips().keySet());
        // What search matches against. The ontology's terms for Find are not dropped here: the
        // change listener drops them when an edit changes them (TermsToFind, 1.135.1 review).
        rendered = projection;
        if (autoArrangeIfUnpositioned()) {
            // Drawn again, the answer over the board laid out, by the refresh it ran (N6, 1.159.0).
            return;
        }
        showAppropriateCard();
        // The content just changed, so what there is to pan over has too.
        giveTheBoardRoomToPan();

        if (selectionBridge != null) {
            selectionBridge.resyncAfterRender(selectedBeforeRender);
        }
        // Not at the in-between positions of an arrangement, which routes once at its end.
        if (!arranging) {
            graph.routeEdges();
            sayOnceIfNotAllRouted();
            sayOnceIfArrangementTakenOut();
        }
        applyFocus();
        // What the Find box says is about the board as now drawn: an import that brought the term
        // in left it saying "no match" (1.135.1).
        if (!arranging) {
            searchAgainQuietly();
            bringTheAnswerIntoView();
        }
    }

    /**
     * Scrolls to an answer of the assistant the board has just been given to draw, unless some of it
     * is in sight (Task 19): once for each time it is shown, as {@link ProposalOnTheBoard} says.
     */
    private void bringTheAnswerIntoView() {
        final java.util.List<Object> cells = new java.util.ArrayList<Object>();
        for (String id : proposalOnTheBoard.toBringIntoView()) {
            Object cell = graph.getCellForId(id);
            if (cell != null) {
                cells.add(cell);
            }
        }
        if (!cells.isEmpty()) {
            // After the layout that gives the bar its strip above the board, and not under a drag
            // begun since the answer was shown.
            javax.swing.SwingUtilities.invokeLater(() -> onceSized(graphComponent.getViewport(),
                    () -> ((CollaborativeGraphComponent) graphComponent).whenFree(
                            () -> bringIntoViewIfOffScreen(cells))));
        }
    }

    /** Whether this session has said that some lines could not be routed. */
    private boolean saidNotAllRouted;

    /**
     * Says once that some lines are drawn straight, rather than leaving a line through a box to
     * look like the board's best: on a board too large to route within the time a click may take,
     * a tester found new relations drawn straight through three boxes, and nothing said why.
     */
    /** Whether the board has said that its settings ask for an arrangement taken out. */
    private boolean saidArrangementTakenOut;

    /**
     * Says, once, that the board's settings ask for an arrangement 1.157.0 took out, and what lays
     * the board out instead (H7). Last, after the routing's own line: it is the one to read.
     */
    private void sayOnceIfArrangementTakenOut() {
        if (saidArrangementTakenOut) {
            return;
        }
        String gone = BoardLook.takenOut(personLook(), layout == null ? null : layout.look);
        if (gone != null) {
            saidArrangementTakenOut = true;
            setStatus(arrangementTakenOut(gone, arrangementOf(effectiveLook())));
        }
    }

    /** What the board says when its settings ask for an arrangement 1.157.0 took out. */
    static String arrangementTakenOut(String gone, CanvasLayouts.Algorithm instead) {
        return "This board's settings ask for " + gone + ", which OntoBoard 1.157.0 took out: it"
                + " could not keep lines off labels. The board is laid out by "
                + instead.getDisplayName().split(" - ", 2)[0]
                + "; More > Board settings... chooses another arrangement.";
    }

    private void sayOnceIfNotAllRouted() {
        if (!saidNotAllRouted && !graph.isFullyRouted()) {
            saidNotAllRouted = true;
            setStatus(graph.isDense()
                    ? "This board has over " + SchemaGraph.DENSE + " lines: relation arrows are"
                            + " drawn straight and faded until you select a term."
                    : "Some lines could not be routed around the boxes and are drawn straight."
                            + " Select a term to bring its own lines forward.");
        }
    }

    /** A redraw for a change that may have happened anywhere: soon, and only if it is seen. */
    private void refreshSoon() {
        if (!isShowing() || refreshTimer == null) {
            stale = true;
            return;
        }
        refreshTimer.restart();
    }

    /** The selected terms and their neighbours forward, the rest faded - when focus is on. */
    private void applyFocus() {
        java.util.List<String> ids = new java.util.ArrayList<String>();
        if (focusOnSelection) {
            for (Object cell : graph.getSelectionCells()) {
                if (graph.getModel().isVertex(cell)) {
                    ids.add(graph.getIdForCell(cell));
                }
            }
        }
        graph.setFocus(ids);
    }

    /**
     * Every term of the ontology on a board that shows everything, the first time it is opened:
     * the patterns framed along the top, the rest as an outline under them, each property beside
     * the one class its domain names and the others in sections of their own. Returns false, and
     * does nothing, for any other board.
     */
    private boolean fillTheBoardIfNew() {
        OWLOntology ontology = getOWLModelManager().getActiveOntology();
        if (ontology == null || !Boolean.TRUE.equals(layout.showsEverything)
                || !layout.onCanvas.isEmpty()) {
            return false;
        }
        java.util.List<String> terms = OntologyProjection.termsToShow(ontology, layout.hidden,
                broughtAlongBy(ontology));
        if (terms.isEmpty()) {
            return false;
        }
        for (String iri : terms.subList(0, Math.min(terms.size(), EVERYTHING_LIMIT))) {
            membership.add(iri);
        }
        // Not saved: opening a tab must not leave a file in somebody's repository. The outline is
        // the same every time for the same ontology, and the board is saved from its first change.
        // Said first, so that what a pattern arriving has to say comes after it.
        sayHowMuchIsShown(terms.size());
        arrangeEverything(ontology, false);
        return true;
    }

    /** "Showing all 660 terms" - or how many of how many, and how to see the others. */
    private void sayHowMuchIsShown(int total) {
        setStatus(howMuchIsShown(total));
    }

    /** What {@link #sayHowMuchIsShown} says about a board of this many terms. */
    static String howMuchIsShown(int total) {
        return total <= EVERYTHING_LIMIT
                ? "Showing all " + total + " terms. Select one to bring its relations forward;"
                        + " right-click to hide it."
                : "Showing " + EVERYTHING_LIMIT + " of " + total + " terms - the ontology's own"
                        + " first. Drag any other in from the entity trees on the left.";
    }

    /**
     * The status line once a board that shows everything has this many terms to show (N6,
     * 1.159.0): the count said again while the line still says the count, and any other line as
     * it is - what the board said since is newer. "Showing all 85 terms" stayed with 88 on the
     * board, an answer's three classes accepted.
     */
    static String statusAfter(String status, int total) {
        return saysHowMuchIsShown(status) ? howMuchIsShown(total) : status;
    }

    /** "Showing all 85 terms" or "Showing 1500 of 1612 terms", and its number. */
    private static final java.util.regex.Pattern HOW_MUCH = java.util.regex.Pattern.compile(
            "Showing (?:all (\\d{1,9})|\\d{1,9} of (\\d{1,9})) terms");

    /** Whether the status line says what {@link #howMuchIsShown} says, of some number of terms. */
    static boolean saysHowMuchIsShown(String status) {
        java.util.regex.Matcher said = status == null ? null : HOW_MUCH.matcher(status);
        if (said == null || !said.lookingAt()) {
            return false;
        }
        String number = said.group(1) != null ? said.group(1) : said.group(2);
        return status.equals(howMuchIsShown(Integer.parseInt(number)));
    }

    /**
     * Says again how many terms a board that shows everything has, while the status line says the
     * count it had (N6, 1.159.0): an answer's classes accepted, a class made, deleted or taken back
     * with Edit &gt; Undo.
     */
    private void sayTheCountAgain() {
        OWLOntology active = getOWLModelManager().getActiveOntology();
        String now = boardStatus == null ? null : boardStatus.getText();
        if (active == null || !Boolean.TRUE.equals(layout.showsEverything)
                || !saysHowMuchIsShown(now)) {
            return;
        }
        String next = statusAfter(now, OntologyProjection.termsToShow(active, layout.hidden,
                broughtAlongBy(active)).size());
        if (!next.equals(now)) {
            setStatus(next);
        }
    }

    /**
     * The whole board laid out again: patterns framed along the top, the rest as an outline.
     * Positions are replaced; notes and frames a person drew stay where they are.
     */
    private void arrangeEverything(OWLOntology ontology, boolean save) {
        arrangeEverything(ontology, save, true);
    }

    /**
     * The same, the pattern frames kept in their rows or - for Arrange > Outline, asked for by
     * name - folded into rows afresh: a review found frames moved by hand each came back as a row
     * of their own, the board a tall strip.
     */
    private void arrangeEverything(OWLOntology ontology, boolean save, boolean keepRows) {
        java.util.List<de.fizkarlsruhe.ise.ontoboard.pattern.ImportedPatterns.Found> patterns =
                de.fizkarlsruhe.ise.ontoboard.pattern.ImportedPatterns.in(ontology);
        java.util.Set<String> patternLabels = new java.util.HashSet<String>();
        for (de.fizkarlsruhe.ise.ontoboard.pattern.ImportedPatterns.Found pattern : patterns) {
            patternLabels.add(pattern.getLabel());
        }
        // The frames keep their order and their rows: the board's, before it is planned again.
        java.util.Map<String, Integer> rows = rowsOfPatternFrames(patternLabels);
        patterns = inBoardOrder(patterns, rows);
        if (!keepRows) {
            rows = new java.util.HashMap<String, Integer>();
        }
        // What stands in a frame somebody drew stays there, by where the board last had it.
        java.util.Set<String> staying = new java.util.HashSet<String>();
        for (CanvasLayout.FrameLayout frame : layout.frames) {
            if (frame == null || isPatternFrame(frame, patternLabels) || (frame.id != null
                    && frame.id.startsWith(CanvasLayouts.SECTION_PREFIX))) {
                continue;
            }
            for (java.util.Map.Entry<String, CanvasLayout.NodeLayout> node
                    : layout.nodes.entrySet()) {
                CanvasLayout.NodeLayout at = node.getValue();
                if (at != null && at.x >= frame.x && at.y >= frame.y
                        && at.x + at.w <= frame.x + frame.w && at.y + at.h <= frame.y + frame.h) {
                    staying.add(node.getKey());
                }
            }
        }
        // Their positions are kept, so that when the row of patterns grows and moves the frames
        // somebody drew down to make room, what is in those frames moves down with them.
        layout.nodes.keySet().retainAll(staying);
        java.util.Iterator<CanvasLayout.FrameLayout> frames = layout.frames.iterator();
        while (frames.hasNext()) {
            CanvasLayout.FrameLayout frame = frames.next();
            if (frame != null && (isPatternFrame(frame, patternLabels) || (frame.id != null
                    && frame.id.startsWith(CanvasLayouts.SECTION_PREFIX)))) {
                frames.remove();
            }
        }
        layout.notes.removeIf(note -> note != null && note.id != null
                && note.id.startsWith(SHARED_NOTE_PREFIX));
        frameImportedPatterns(patterns, rows, staying);
        staying.addAll(layout.nodes.keySet());
        layout.arrangedByHand = Boolean.FALSE;
        java.util.List<de.fizkarlsruhe.ise.ontoboard.layout.BoardSections.Section> sections;
        // Where the boxes stand before the drawing moves each pattern's terms into its frame: a
        // line it moved keeps no bend from another arrangement either (1.135.1 review).
        java.util.Map<String, double[]> before = CanvasLayouts.boxesOf(graph);
        arranging = true;
        movingProgrammatically = true;
        try {
            refresh();
            BoardLook look = effectiveLook();
            if (arrangementOf(look) == CanvasLayouts.Algorithm.SECTIONS) {
                sections = CanvasLayouts.applySections(graph, staying, false, look);
            } else {
                // The arrangement the board's look lays it out in (1.155.0): a pattern's frame
                // keeps its terms, and the rest is arranged under the frames.
                // Routed once, by the refresh at the end.
                CanvasLayouts.apply(graph, arrangementOf(look), look, false);
                sections = java.util.Collections
                        .<de.fizkarlsruhe.ise.ontoboard.layout.BoardSections.Section>emptyList();
            }
            CanvasLayouts.dropBendsOfLinesMovedSince(graph, before);
        } finally {
            movingProgrammatically = false;
            arranging = false;
        }
        capturePositions();
        frameSections(sections);
        if (save) {
            saveLayoutTo(layoutFile);
        }
        refresh();
    }

    /** Set while {@link #arrangeEverything} lays the board out, so nothing else does meanwhile. */
    private boolean arranging;

    /** The size each class's label fits in, as the board will draw it, and what the box says. */
    private void fittedSizesOf(java.util.Collection<String> classes,
            java.util.Map<String, double[]> sizes, java.util.Map<String, String> names) {
        OWLOntology ontology = getOWLModelManager().getActiveOntology();
        if (ontology == null || classes.isEmpty()) {
            return;
        }
        Projection classesDrawn = OntologyProjection.project(ontology,
                new java.util.HashSet<String>(classes), false);
        // With the rows a UML-like board draws in them: a pattern's frame is planned round boxes
        // as tall as they will be.
        Drawing drawing = Drawing.from(effectiveLook());
        if (!drawing.asBoxes && drawing.dataLayer) {
            classesDrawn = de.fizkarlsruhe.ise.ontoboard.model.UmlBoard.withRows(classesDrawn,
                    ontology);
        }
        for (de.fizkarlsruhe.ise.ontoboard.model.CanvasNode node : classesDrawn.getNodes()) {
            String drawn = de.fizkarlsruhe.ise.ontoboard.model.Curies.displayLabel(node.getCurie(),
                    node.getLabel(), node.getId());
            sizes.put(node.getId(), graph.fittedSize(drawn,
                    de.fizkarlsruhe.ise.ontoboard.canvas.SchemaStyles.CLASS, node.getRows()));
            names.put(node.getId(), drawn);
        }
    }

    /** The property sections' frames, replacing the last arrangement's. */
    private void frameSections(
            java.util.List<de.fizkarlsruhe.ise.ontoboard.layout.BoardSections.Section> sections) {
        java.util.Iterator<CanvasLayout.FrameLayout> frames = layout.frames.iterator();
        while (frames.hasNext()) {
            CanvasLayout.FrameLayout frame = frames.next();
            if (frame != null && frame.id != null
                    && frame.id.startsWith(CanvasLayouts.SECTION_PREFIX)) {
                frames.remove();
            }
        }
        for (de.fizkarlsruhe.ise.ontoboard.layout.BoardSections.Section section : sections) {
            CanvasLayout.FrameLayout frame = new CanvasLayout.FrameLayout();
            frame.id = CanvasLayouts.SECTION_PREFIX
                    + section.label.toLowerCase(java.util.Locale.ROOT).replace(' ', '-');
            frame.label = section.label;
            frame.x = section.x;
            frame.y = section.y;
            frame.w = section.w;
            frame.h = section.h;
            frame.stroke = "#B35C00";
            layout.frames.add(frame);
        }
    }

    /** What the ontology gained since the board was last drawn joins it: whether any did. */
    private boolean includeNewTerms() {
        OWLOntology ontology = getOWLModelManager().getActiveOntology();
        return membership.includeNewTerms(ontology, () -> broughtAlongBy(ontology),
                EVERYTHING_LIMIT);
    }

    /** What {@link #broughtAlongBy} last worked out, and for which state of the imports. */
    private String broughtAlongFor = "";
    private java.util.Set<String> broughtAlong = new java.util.HashSet<String>();

    /**
     * What the imports hold only because a term somebody chose needs it: not the chosen terms, and
     * not their superclasses, which are what shows where a chosen term belongs.
     */
    private java.util.Set<String> broughtAlongBy(OWLOntology ontology) {
        StringBuilder state = new StringBuilder();
        for (OWLOntology part : ontology.getImportsClosure()) {
            if (!part.equals(ontology)) {
                state.append(part.getOntologyID()).append(part.getAxiomCount()).append(';');
            }
        }
        if (state.toString().equals(broughtAlongFor)) {
            return broughtAlong;
        }
        broughtAlongFor = state.toString();
        java.util.Set<String> brought = new java.util.HashSet<String>();
        java.util.Set<String> chosen = new java.util.HashSet<String>();
        try {
            java.io.File file = currentOntologyFile;
            java.io.File directory = file == null ? null : file.getAbsoluteFile().getParentFile();
            java.io.File root = file == null ? null
                    : de.fizkarlsruhe.ise.ontoboard.menu.ReleaseAction.projectRootOf(file);
            for (de.fizkarlsruhe.ise.ontoboard.odk.ImportedTerms.Source source
                    : de.fizkarlsruhe.ise.ontoboard.odk.ImportedTerms.of(ontology, root, directory)) {
                // A term list whose module is not imported now chooses nothing: Edit > Undo
                // leaves the list on disk so that Redo works (1.135.1).
                if (source.getOntology() == null) {
                    continue;
                }
                for (de.fizkarlsruhe.ise.ontoboard.odk.ImportedTerms.Term term : source.getTerms()) {
                    (term.getHow() == de.fizkarlsruhe.ise.ontoboard.odk.ImportedTerms.How.BROUGHT_ALONG
                            ? brought : chosen).add(term.getIri().toString());
                }
            }
        } catch (RuntimeException cannotTell) {
            // Drawing too much is a nuisance; failing to draw the board would be a fault.
            brought.clear();
        }
        brought.removeAll(chosen);
        java.util.List<String> climbing = new java.util.ArrayList<String>(chosen);
        org.semanticweb.owlapi.model.OWLDataFactory factory =
                getOWLModelManager().getOWLDataFactory();
        while (!climbing.isEmpty()) {
            String iri = climbing.remove(climbing.size() - 1);
            for (OWLOntology part : ontology.getImportsClosure()) {
                for (org.semanticweb.owlapi.model.OWLSubClassOfAxiom axiom
                        : part.getSubClassAxiomsForSubClass(factory.getOWLClass(IRI.create(iri)))) {
                    if (!axiom.getSuperClass().isAnonymous()) {
                        String up = axiom.getSuperClass().asOWLClass().getIRI().toString();
                        if (brought.remove(up)) {
                            climbing.add(up);
                        }
                    }
                }
            }
        }
        broughtAlong = brought;
        return brought;
    }

    /** More terms than this and arranging on every new class would be felt: it waits for Arrange. */
    private static final int MOST_ARRANGED_BY_ITSELF = 400;

    /**
     * Whether something new on the board arrives by arranging it again, which keeps the hierarchy
     * clear: until somebody moves a box themselves, and on a board small enough not to feel it.
     */
    private boolean arrangesItself() {
        return !Boolean.TRUE.equals(layout.arrangedByHand)
                && Boolean.TRUE.equals(layout.showsEverything)
                && membership.size() <= MOST_ARRANGED_BY_ITSELF;
    }

    /**
     * How a board draws its properties (1.155.0): UML-like - a data property a row in its
     * classes' boxes, an object property its arrows - or every property a box of its own, as
     * before; on a UML-like board, whether the open ontology's own properties nothing on it shows
     * are drawn as boxes too; and the two property layer switches.
     */
    static final class Drawing {
        final boolean asBoxes;
        final boolean showUnused;
        final boolean dataLayer;
        final boolean objectLayer;

        Drawing(boolean asBoxes, boolean showUnused, boolean dataLayer, boolean objectLayer) {
            this.asBoxes = asBoxes;
            this.showUnused = showUnused;
            this.dataLayer = dataLayer;
            this.objectLayer = objectLayer;
        }

        /** As the board's look and the user's layer switches say. */
        static Drawing from(BoardLook look) {
            java.util.prefs.Preferences preferences =
                    java.util.prefs.Preferences.userNodeForPackage(SchemaCanvasView.class);
            return new Drawing("boxes".equals(look.get(BoardLook.PROPERTIES)),
                    preferences.getBoolean(SHOW_UNUSED_PROPERTIES, false),
                    preferences.getBoolean(SHOW_DATA_PROPERTIES, true),
                    preferences.getBoolean(SHOW_OBJECT_PROPERTIES, true));
        }
    }

    /** The person's pointing device, as Board settings last kept it; Auto until then. */
    static WheelGesture.Device pointingDevice() {
        WheelGesture.Device known = pointingDevice;
        if (known == null) {
            known = WheelGesture.Device.named(java.util.prefs.Preferences
                    .userNodeForPackage(SchemaCanvasView.class).get(POINTER_PREFERENCE, ""));
            pointingDevice = known;
        }
        return known;
    }

    /** A person's own board look: what it changes of the defaults, from Protégé's preferences. */
    static java.util.Map<String, String> personLook() {
        return BoardLook.parse(java.util.prefs.Preferences.userNodeForPackage(SchemaCanvasView.class)
                .get(LOOK_PREFERENCE, ""));
    }

    /**
     * The look this board is drawn in (1.155.0): the defaults, the person's own over them, and the
     * project's - in the board's sidecar - over both.
     */
    private BoardLook effectiveLook() {
        return BoardLook.effective(personLook(), layout == null ? null : layout.look);
    }

    /** The look the stylesheet was last built from. */
    private BoardLook appliedLook;

    /**
     * Builds the stylesheet from the board's look when it is not the one drawn - after Board
     * settings..., an Undo that took a project's look back, another ontology's board. Whether it
     * was rebuilt.
     */
    private boolean applyLook() {
        BoardLook look = effectiveLook();
        if (look.equals(appliedLook)) {
            return false;
        }
        graph.useLook(look);
        appliedLook = look;
        return true;
    }

    /** The arrangement the board's look lays it out in; the Outline for one it does not know. */
    private static CanvasLayouts.Algorithm arrangementOf(BoardLook look) {
        try {
            return CanvasLayouts.Algorithm.valueOf(look.get(BoardLook.ARRANGEMENT));
        } catch (RuntimeException unknown) {
            return CanvasLayouts.Algorithm.SECTIONS;
        }
    }

    /**
     * More > Board settings...: each kind's colour, shape and line and the arrangement, for all a
     * person's ontologies - kept in the preferences - or for this project, kept in the sidecar and
     * shared through git (1.155.0).
     */
    private void showBoardSettings() {
        java.util.Map<String, String> project = layout.look == null
                ? java.util.Collections.<String, String>emptyMap() : layout.look;
        // The namespaces on the board, each by its prefix, with its colours (1.157.0, H6).
        java.util.Map<String, String> outlines =
                de.fizkarlsruhe.ise.ontoboard.canvas.CanvasLegend.coloursIn(layout.prefixColors,
                        idsOnTheBoard());
        java.util.Map<String, String> prefixes = prefixesByNamespace();
        java.util.Map<String, String> names = new java.util.LinkedHashMap<String, String>();
        for (String namespace : outlines.keySet()) {
            String prefix = prefixes == null ? null : prefixes.get(namespace);
            names.put(namespace, prefix == null || prefix.trim().isEmpty() ? namespace : prefix + ":");
        }
        de.fizkarlsruhe.ise.ontoboard.canvas.BoardSettingsPanel panel =
                new de.fizkarlsruhe.ise.ontoboard.canvas.BoardSettingsPanel(personLook(), project,
                        layoutFile != null, names, outlines, layout.prefixFills);
        panel.previewTheBoard(boardPreview());
        panel.showPointingDevice(pointingDevice());
        // OK and Cancel above the taskbar on a short screen (Tasks 51 and 52's hand checks): the
        // panel is held to the usable height of the screen the board is on, and the dialog is
        // placed inside it - centred on the board, Java kept it inside the whole screen only.
        java.awt.Rectangle usable = null;
        try {
            usable = de.fizkarlsruhe.ise.ontoboard.canvas.BoardSettingsPanel.usableScreen(
                    getGraphicsConfiguration());
            panel.fitScreenHeight(usable.height);
        } catch (RuntimeException noScreen) {
            // No screen to ask, HeadlessException among them: the panel keeps its own size.
            usable = null;
        }
        JOptionPane pane = new JOptionPane(panel, JOptionPane.PLAIN_MESSAGE,
                JOptionPane.OK_CANCEL_OPTION);
        javax.swing.JDialog asked = pane.createDialog(this, "Board settings");
        if (usable != null) {
            asked.setLocation(de.fizkarlsruhe.ise.ontoboard.canvas.BoardSettingsPanel.placeInside(
                    asked.getBounds(), usable));
        }
        asked.setVisible(true);
        asked.dispose();
        Object answer = pane.getValue();
        if (!(answer instanceof Integer) || ((Integer) answer).intValue() != JOptionPane.OK_OPTION) {
            return;
        }
        java.util.prefs.Preferences.userNodeForPackage(SchemaCanvasView.class).put(LOOK_PREFERENCE,
                BoardLook.format(panel.personChanges()));
        // The pointing device is the person's, whichever look was edited (1.159.0, N11).
        pointingDevice = panel.pointingDevice();
        java.util.prefs.Preferences.userNodeForPackage(SchemaCanvasView.class).put(POINTER_PREFERENCE,
                pointingDevice.name());
        java.util.Map<String, String> changed = panel.projectChanges();
        boolean lookChanged = !changed.equals(project);
        boolean recoloured = !panel.namespaceOutlines().equals(outlines)
                || !panel.namespaceFills().equals(layout.prefixFills);
        if (lookChanged || recoloured) {
            rememberBoard(lookChanged ? "changing this project's board settings"
                    : "changing the namespaces' colours");
            if (lookChanged) {
                layout.look = changed.isEmpty() ? null
                        : new java.util.LinkedHashMap<String, String>(changed);
            }
            if (recoloured) {
                layout.prefixColors.putAll(panel.namespaceOutlines());
                layout.prefixFills.clear();
                layout.prefixFills.putAll(panel.namespaceFills());
            }
            saveLayoutTo(layoutFile);
        }
        refresh();
        setStatus(changed.isEmpty() ? "The board's settings are saved for all your ontologies."
                : "The board's settings are saved - this project's in its sidecar, committed with it.");
    }

    /**
     * Board settings' preview of this board (1.157.0, H6): the terms selected, or else those in
     * the window, drawn as the board draws them in each look. Null without an ontology.
     */
    private de.fizkarlsruhe.ise.ontoboard.canvas.BoardPreview boardPreview() {
        final OWLOntology ontology = getOWLModelManager().getActiveOntology();
        if (ontology == null) {
            return null;
        }
        java.util.Set<String> selected = new java.util.HashSet<String>(
                idsOf(graph.getSelectionCells()));
        java.awt.Rectangle view = graphComponent.getViewport().getViewRect();
        double scale = graph.getView().getScale() <= 0 ? 1 : graph.getView().getScale();
        com.mxgraph.util.mxPoint translate = graph.getView().getTranslate();
        com.mxgraph.util.mxRectangle inView = new com.mxgraph.util.mxRectangle(
                view.x / scale - translate.getX(), view.y / scale - translate.getY(),
                view.width / scale, view.height / scale);
        final boolean expressions = showExpressions;
        return de.fizkarlsruhe.ise.ontoboard.canvas.BoardPreview.of(graph, selected, inView,
                (look, members) -> drawBoard(ontology, members, expressions, Drawing.from(look)));
    }

    /**
     * The board's projection of these members, drawn as {@code drawing} says. As boxes it is
     * 1.154.0's board - the layer switches have taken their properties' boxes out of the members
     * already. UML-like, they take the rows and the object properties' arrows as well.
     */
    static Projection drawBoard(OWLOntology ontology, java.util.Set<String> members,
            boolean showExpressions, Drawing drawing) {
        if (drawing.asBoxes) {
            return OntologyProjection.project(ontology, members, showExpressions);
        }
        Projection drawn = de.fizkarlsruhe.ise.ontoboard.model.UmlBoard.draw(ontology, members,
                showExpressions, drawing.showUnused);
        if (!drawing.dataLayer) {
            drawn = de.fizkarlsruhe.ise.ontoboard.model.UmlBoard.withoutRows(drawn);
        }
        if (!drawing.objectLayer) {
            drawn = de.fizkarlsruhe.ise.ontoboard.model.UmlBoard.withoutObjectProperties(drawn,
                    ontology);
        }
        return drawn;
    }

    /**
     * Takes the property sections' frames a UML-like board has nothing for (1.155.0): "Object
     * properties" when no object property is a box on it, "Data properties" when no data property
     * is. A board arranged by 1.154.0 kept its property boxes in them, and drawn UML-like they
     * would stand empty. Returns whether one went.
     */
    static boolean dropEmptyPropertyFrames(java.util.List<CanvasLayout.FrameLayout> frames,
            Projection drawn) {
        boolean objectBoxes = false;
        boolean dataBoxes = false;
        for (de.fizkarlsruhe.ise.ontoboard.model.CanvasNode node : drawn.getNodes()) {
            objectBoxes |= node.getKind() == de.fizkarlsruhe.ise.ontoboard.model.NodeKind.OBJECT_PROPERTY;
            dataBoxes |= node.getKind() == de.fizkarlsruhe.ise.ontoboard.model.NodeKind.DATA_PROPERTY;
        }
        final String objects = CanvasLayouts.SECTION_PREFIX + "object-properties";
        final String data = CanvasLayouts.SECTION_PREFIX + "data-properties";
        final boolean keepObjects = objectBoxes;
        final boolean keepData = dataBoxes;
        return frames.removeIf(frame -> frame != null && frame.id != null
                && (frame.id.equals(objects) && !keepObjects || frame.id.equals(data) && !keepData));
    }

    /** The members the layer switches and folded classes let through. */
    private java.util.Set<String> drawnMembers(OWLOntology ontology) {
        java.util.Set<String> members = membership.asSet();
        folded.clear();
        java.util.prefs.Preferences preferences =
                java.util.prefs.Preferences.userNodeForPackage(SchemaCanvasView.class);
        boolean objectProperties = preferences.getBoolean(SHOW_OBJECT_PROPERTIES, true);
        boolean dataProperties = preferences.getBoolean(SHOW_DATA_PROPERTIES, true);
        boolean individuals = preferences.getBoolean(SHOW_INDIVIDUALS, true);
        boolean imported = preferences.getBoolean(SHOW_IMPORTED, true);
        if (ontology == null || (objectProperties && dataProperties && individuals && imported)) {
            return fold(ontology, members);
        }
        java.util.Set<String> local = imported ? null
                : OntologyProjection.termIdentifiers(ontology,
                        org.semanticweb.owlapi.model.parameters.Imports.EXCLUDED);
        java.util.Iterator<String> each = members.iterator();
        while (each.hasNext()) {
            org.semanticweb.owlapi.model.IRI iri =
                    org.semanticweb.owlapi.model.IRI.create(each.next());
            org.semanticweb.owlapi.model.parameters.Imports closure =
                    org.semanticweb.owlapi.model.parameters.Imports.INCLUDED;
            if (ontology.containsClassInSignature(iri, closure)) {
                if (local != null && !local.contains(iri.toString())) {
                    each.remove();
                }
                continue;
            }
            if ((!objectProperties && ontology.containsObjectPropertyInSignature(iri, closure))
                    || (!dataProperties && ontology.containsDataPropertyInSignature(iri, closure))
                    || (!individuals && ontology.containsIndividualInSignature(iri, closure))
                    || (local != null && !local.contains(iri.toString()))) {
                each.remove();
            }
        }
        return fold(ontology, members);
    }

    /**
     * What folded classes leave out of {@code members}, each counted - after the layer
     * switches, so the count is what Expand would really bring back.
     */
    private java.util.Set<String> fold(OWLOntology ontology, java.util.Set<String> members) {
        if (isolated != null) {
            members.retainAll(isolated);
        }
        folded.clear();
        if (ontology == null) {
            return members;
        }
        for (String root : layout.collapsed) {
            if (!members.contains(root)) {
                continue;
            }
            java.util.Set<String> under = OntologyProjection.everythingUnder(ontology, root);
            under.retainAll(members);
            under.remove(root);
            folded.put(root, under.size());
            members.removeAll(under);
        }
        return members;
    }

    /**
     * A folded class taken off the board takes what it folds with it: the box stood for all of
     * it, and its subtree used to come back, every term of it, the moment the box was hidden.
     */
    private void hideWhatFoldedClassesHeld(OWLOntology ontology) {
        if (ontology == null) {
            return;
        }
        for (String root : new java.util.ArrayList<String>(layout.collapsed)) {
            if (membership.contains(root)) {
                continue;
            }
            for (String under : OntologyProjection.everythingUnder(ontology, root)) {
                if (!under.equals(root)) {
                    membership.remove(under);
                }
            }
            layout.collapsed.remove(root);
        }
    }

    /**
     * Puts each just-imported pattern on the board as a named group.
     *
     * <p>Asked for: the terms of an imported pattern should appear inside a frame, together, with
     * the frame named after the pattern. Before this they went wherever {@code SchemaGraph} puts a
     * node with no position - a row along the top, mixed in with everything else, with nothing to
     * say that these eight classes arrived together or what they are.
     *
     * <p>Three decisions worth stating, all of them about not overruling the user:
     *
     * <ul>
     *   <li><b>Terms already on the board keep their positions.</b> Somebody who has arranged a
     *       class is saying where they want it, and importing a pattern that happens to mention it
     *       is not a reason to move it into a box. {@link FramedGroup} reports those separately and
     *       the status line says how many, so the frame holding less than the whole pattern is
     *       explained rather than puzzling.
     *   <li><b>It is one undo step.</b> Through {@code rememberBoard}, like every other board
     *       change, so a pattern that landed somewhere unhelpful is one Ctrl+Z away.
     *   <li><b>A note is removed once its pattern is framed.</b> So a refresh for any other
     *       reason - an edit, a reasoner run, changing tab - cannot re-frame a pattern that is
     *       already framed and drag the user's arrangement back into a box.
     *   <li><b>Every pattern waiting is framed, not only the last.</b> With the board closed,
     *       each import leaves a note and none is collected until the board opens; the board then
     *       frames them in the order they were imported, each in its own frame and undo step.
     * </ul>
     */
    private void frameAnyArrivedPattern() {
        java.util.List<de.fizkarlsruhe.ise.ontoboard.pattern.PatternArrival.Arrival> arrivals =
                de.fizkarlsruhe.ise.ontoboard.pattern.PatternArrival.waiting();
        if (arrivals.isEmpty()) {
            return;
        }
        org.semanticweb.owlapi.model.OWLOntology active = getOWLModelManager().getActiveOntology();
        String board = de.fizkarlsruhe.ise.ontoboard.pattern.PatternArrival.idOf(active);
        java.util.Set<String> present = null;
        StringBuilder said = new StringBuilder();
        boolean framedAny = false;
        if (arrangesItself()) {
            frameArrivalsByArranging(arrivals, active, board);
            return;
        }
        for (de.fizkarlsruhe.ise.ontoboard.pattern.PatternArrival.Arrival arrival : arrivals) {
            if (!arrival.isFor(board)) {
                continue;
            }
            // NOT REMOVED UNTIL THE TERMS ARE THERE. The note is left before the import runs, and
            // the import runs after its own dialog, on a worker thread, loading a module and then
            // adding an owl:imports - each of which can refresh this board first. Taking the note
            // on such a refresh framed terms the ontology did not have yet: positions for nothing,
            // which the next reload pruned, leaving no frame. Only the terms present are framed,
            // so a term the module extraction did not bring in leaves no hole in the grid.
            if (present == null) {
                present = OntologyProjection.termIdentifiers(active,
                        org.semanticweb.owlapi.model.parameters.Imports.INCLUDED);
            }
            java.util.List<String> arrived = new java.util.ArrayList<String>();
            for (String iri : arrival.getIris()) {
                if (present.contains(iri)) {
                    arrived.add(iri);
                }
            }
            if (arrived.isEmpty()) {
                continue;
            }
            de.fizkarlsruhe.ise.ontoboard.pattern.PatternArrival.take(arrival);
            java.util.Map<String, double[]> sizes = new java.util.HashMap<String, double[]>();
            java.util.Map<String, String> names = new java.util.HashMap<String, String>();
            fittedSizesOf(arrived, sizes, names);
            de.fizkarlsruhe.ise.ontoboard.layout.FramedGroup.Placement placement =
                    de.fizkarlsruhe.ise.ontoboard.layout.FramedGroup.plan(
                            arrival.getLabel(), arrived, layout, sizes,
                            OntologyProjection.superclassesAmong(active, arrived), names,
                            java.util.Collections.<String, java.util.List<
                                    de.fizkarlsruhe.ise.ontoboard.layout.PropertiesBeside.Item>>emptyMap(),
                            CanvasLayouts.outlineSpacing(effectiveLook()));
            if (placement.isEmpty()) {
                if (!placement.getAlreadyOnTheBoard().isEmpty()) {
                    said.append(said.length() == 0 ? "" : " ").append("Every term of ")
                            .append(arrival.getLabel()).append(" was already on the board.");
                }
                continue;
            }
            rememberBoard("importing " + arrival.getLabel());
            de.fizkarlsruhe.ise.ontoboard.layout.FramedGroup.withId(placement.getFrame(),
                    SchemaGraph.FRAME_ID_PREFIX + nextAnnotationSuffix());
            placement.getFrame().pattern = patternIdNamed(arrival.getLabel());
            // Its classes the board already shows stay where they are; the frame says where.
            java.util.Map<String, String> elsewhere = new java.util.LinkedHashMap<String, String>();
            for (String iri : placement.getAlreadyOnTheBoard()) {
                if (!isUpperLevel(iri) && active.containsClassInSignature(IRI.create(iri),
                        org.semanticweb.owlapi.model.parameters.Imports.INCLUDED)) {
                    elsewhere.put(iri, frameHolding(iri));
                }
            }
            String note = elsewhere.isEmpty() ? null : whereTheRestIs(elsewhere, names);
            if (note != null) {
                makeRoomForANote(placement, note);
            }
            layout.frames.add(placement.getFrame());
            for (java.util.Map.Entry<String, CanvasLayout.NodeLayout> entry
                    : placement.getNodes().entrySet()) {
                layout.nodes.put(entry.getKey(), entry.getValue());
                // Positioned AND on the board: a position for a term the canvas is not showing
                // draws nothing, and this is the step that makes the pattern visible at all.
                membership.add(entry.getKey());
            }
            if (note != null) {
                layout.notes.add(noteAtTheTopOf(placement.getFrame(), note));
            }
            int placed = placement.getNodes().size();
            int kept = placement.getAlreadyOnTheBoard().size();
            said.append(said.length() == 0 ? "" : " ").append("Framed ")
                    .append(arrival.getLabel()).append(": ").append(placed).append(" term")
                    .append(placed == 1 ? "" : "s")
                    .append(kept == 0 ? "" : ", " + kept + " already on the board and left where "
                            + (kept == 1 ? "it was" : "they were"))
                    .append('.');
            framedAny = true;
        }
        if (said.length() > 0) {
            setStatus(said.toString());
        }
        if (framedAny) {
            saveLayoutTo(layoutFile);
        }
    }

    /**
     * The patterns that have arrived, on a board nobody has moved anything on: the whole board
     * arranged again, every pattern in its frame as a hierarchy, and the view brought to the new one.
     * Scrolling is the point of a pattern just imported being findable: it lands wherever the
     * arrangement puts it, and a frame nobody can see might as well not have arrived.
     */
    private void frameArrivalsByArranging(
            java.util.List<de.fizkarlsruhe.ise.ontoboard.pattern.PatternArrival.Arrival> arrivals,
            OWLOntology active, String board) {
        java.util.Set<String> present = OntologyProjection.termIdentifiers(active,
                org.semanticweb.owlapi.model.parameters.Imports.INCLUDED);
        String last = null;
        int terms = 0;
        for (de.fizkarlsruhe.ise.ontoboard.pattern.PatternArrival.Arrival arrival : arrivals) {
            if (!arrival.isFor(board)) {
                continue;
            }
            int arrived = 0;
            for (String iri : arrival.getIris()) {
                if (present.contains(iri)) {
                    arrived++;
                }
            }
            // As below: the note stays until the terms are there, and the import is still running.
            if (arrived == 0) {
                continue;
            }
            de.fizkarlsruhe.ise.ontoboard.pattern.PatternArrival.take(arrival);
            last = arrival.getLabel();
            terms = arrived;
        }
        if (last == null) {
            return;
        }
        rememberBoard("importing " + last);
        // The import's terms on the board first, so the arrangement sees them: arranged without
        // them, a superclass the import brought stood in the new pattern's frame, and moved to its
        // subclass's frame at the next arrangement - a tester saw a frame lose three classes.
        includeNewTerms();
        arrangeEverything(active, true);
        for (CanvasLayout.FrameLayout frame : layout.frames) {
            if (frame != null && last.equals(frame.label)) {
                bringIntoViewAtItsCorner(frame);
            }
        }
        setStatus(saidOfAnImport(last, lastFraming.get(last), terms));
    }

    /**
     * What the status line says once a pattern is in its frame: how many of its classes the frame
     * holds - not how many arrived, which a tester found counted the classes shown elsewhere too -
     * and where the others are.
     */
    private String saidOfAnImport(String pattern, Framing framing, int arrived) {
        if (framing != null && framing.classes == 0 && !framing.elsewhere.isEmpty()) {
            java.util.Set<String> frames =
                    new java.util.LinkedHashSet<String>(framing.elsewhere.values());
            return pattern + ": no frame of its own - its classes are already on the board, in "
                    + listOf(new java.util.ArrayList<String>(frames))
                    + ". File > Save keeps the import.";
        }
        int inFrame = framing == null ? arrived : framing.classes;
        StringBuilder said = new StringBuilder("Imported ").append(pattern).append(": ")
                .append(inFrame).append(" class").append(inFrame == 1 ? "" : "es")
                .append(" in its frame");
        if (framing != null && !framing.elsewhere.isEmpty()) {
            java.util.List<String> names = new java.util.ArrayList<String>();
            java.util.Set<String> frames = new java.util.LinkedHashSet<String>();
            for (java.util.Map.Entry<String, String> entry : framing.elsewhere.entrySet()) {
                names.add(nameOnTheBoard(entry.getKey()));
                frames.add(entry.getValue());
            }
            said.append("; ").append(listOf(names))
                    .append(names.size() == 1 ? " was" : " were")
                    .append(" already on the board, in ").append(listOf(
                            new java.util.ArrayList<String>(frames)))
                    .append(" (the note in its frame says so)");
        }
        return said.append(". Right-click a class for New subclass... to extend it, and"
                + " File > Save to keep the import.").toString();
    }

    /**
     * Terms the ontology no longer has, off a board that shows everything: a class taken back with
     * Edit > Undo, or deleted in Protégé. The board then arranges itself as it does when one is
     * added - a tester found a frame stayed at the size its undone subclasses had made it. See
     * {@link CanvasMembership#dropGoneTerms}.
     */
    private boolean dropGoneTerms() {
        return membership.dropGoneTerms(getOWLModelManager().getActiveOntology());
    }

    /**
     * Says so when the active ontology stops importing something - Edit &gt; Undo of an import, as
     * a rule - since the status line went on saying it had been imported, with no frame on the board.
     * Found by a tester; the module's files stay in the project, and Imported terms... says the
     * module is not imported now.
     */
    private void sayWhenAnImportIsTakenBack(
            java.util.List<? extends org.semanticweb.owlapi.model.OWLOntologyChange> changes) {
        java.util.List<String> gone = importsTakenBack(changes,
                getOWLModelManager().getActiveOntology());
        if (!gone.isEmpty()) {
            setStatus(takenBackStatus(gone));
            importTakenAway = true;
            patternsTakenAway.addAll(patternsTakenBack(changes,
                    getOWLModelManager().getActiveOntology()));
        }
        java.util.List<String> back = importsBroughtBack(changes,
                getOWLModelManager().getActiveOntology());
        if (!back.isEmpty() && boardStatus != null && boardStatus.getText() != null
                && boardStatus.getText().startsWith("No longer imported")) {
            setStatus(broughtBackStatus(back));
        }
    }

    /**
     * The imports of {@code active} these changes take away, by name. An import removed and added
     * again in the same step - a module rebuilt, a pattern imported again - has not gone.
     */
    static java.util.List<String> importsTakenBack(
            java.util.List<? extends org.semanticweb.owlapi.model.OWLOntologyChange> changes,
            OWLOntology active) {
        java.util.Set<String> removed = new java.util.LinkedHashSet<String>();
        java.util.Set<String> added = new java.util.HashSet<String>();
        for (org.semanticweb.owlapi.model.OWLOntologyChange change : changes) {
            if (change instanceof org.semanticweb.owlapi.model.RemoveImport
                    && change.getOntology().equals(active)) {
                removed.add(((org.semanticweb.owlapi.model.RemoveImport) change)
                        .getImportDeclaration().getIRI().toString());
            } else if (change instanceof org.semanticweb.owlapi.model.AddImport
                    && change.getOntology().equals(active)) {
                added.add(((org.semanticweb.owlapi.model.AddImport) change)
                        .getImportDeclaration().getIRI().toString());
            }
        }
        removed.removeAll(added);
        java.util.List<String> gone = new java.util.ArrayList<String>();
        for (String iri : removed) {
            gone.add(takenBackName(iri));
        }
        return gone;
    }

    /** {@code nfdi-dataset-description} for {@code .../imports/nfdi-dataset-description_import.owl}. */
    static String takenBackName(String iri) {
        String name = iri.substring(Math.max(iri.lastIndexOf('/'), iri.lastIndexOf('#')) + 1);
        return name.replaceAll("(_import)?\\.(owl|ttl|obo|ofn|omn|owx)$", "");
    }

    static String takenBackStatus(java.util.List<String> names) {
        return "No longer imported: " + String.join(", ", names) + ". Its terms left the board;"
                + " its files stay in the project (see Imported terms...).";
    }

    /**
     * The imports of {@code active} these changes bring back, by name - Edit &gt; Redo of an
     * import, as a rule. An import removed and added in the same step has not come back.
     */
    static java.util.List<String> importsBroughtBack(
            java.util.List<? extends org.semanticweb.owlapi.model.OWLOntologyChange> changes,
            OWLOntology active) {
        java.util.Set<String> added = new java.util.LinkedHashSet<String>();
        java.util.Set<String> removed = new java.util.HashSet<String>();
        for (org.semanticweb.owlapi.model.OWLOntologyChange change : changes) {
            if (change instanceof org.semanticweb.owlapi.model.AddImport
                    && change.getOntology().equals(active)) {
                added.add(((org.semanticweb.owlapi.model.AddImport) change)
                        .getImportDeclaration().getIRI().toString());
            } else if (change instanceof org.semanticweb.owlapi.model.RemoveImport
                    && change.getOntology().equals(active)) {
                removed.add(((org.semanticweb.owlapi.model.RemoveImport) change)
                        .getImportDeclaration().getIRI().toString());
            }
        }
        added.removeAll(removed);
        java.util.List<String> back = new java.util.ArrayList<String>();
        for (String iri : added) {
            back.add(takenBackName(iri));
        }
        return back;
    }

    /**
     * What the line says when an import taken back comes back (1.135.1, Windows study rehearsal):
     * it went on saying "No longer imported: iao" after Edit &gt; Redo had brought it back.
     */
    static String broughtBackStatus(java.util.List<String> names) {
        return "Imported again: " + String.join(", ", names) + ". File > Save keeps it.";
    }

    /** Set when an import was taken back; the next drawing takes its pattern's frame off. */
    private boolean importTakenAway;

    /** The patterns whose imports were taken back since the last drawing, by id. */
    private final java.util.Set<String> patternsTakenAway = new java.util.LinkedHashSet<String>();

    /**
     * The frames of patterns no longer imported, taken off the board with their shared notes and -
     * on a board that shows everything - the terms only they put there (1.135.1, Windows study
     * rehearsal). After Edit &gt; Undo of a pattern import, its frame stayed until the next import
     * arranged the board again, and three terms it had put there stayed to the end of the study.
     *
     * @param inUse the ids and labels of the patterns the ontology imports now
     * @param shown what a board showing everything lists now; null for a board of hand-picked terms,
     *     which keeps what somebody put on it
     * @param termsOf a pattern's own terms, by its id
     * @return the labels of the frames taken off
     */
    static java.util.List<String> unframePatternsNotInUse(CanvasLayout board,
            java.util.Set<String> inUse, java.util.Set<String> shown,
            java.util.function.Function<String, java.util.Collection<String>> termsOf) {
        java.util.List<String> gone = new java.util.ArrayList<String>();
        java.util.Iterator<CanvasLayout.FrameLayout> frames = board.frames.iterator();
        while (frames.hasNext()) {
            final CanvasLayout.FrameLayout frame = frames.next();
            if (frame == null || frame.pattern == null || inUse.contains(frame.pattern)
                    || (frame.label != null && inUse.contains(frame.label))) {
                continue;
            }
            if (shown != null) {
                java.util.Set<String> brought =
                        new java.util.LinkedHashSet<String>(termsOf.apply(frame.pattern));
                for (java.util.Map.Entry<String, CanvasLayout.NodeLayout> node
                        : board.nodes.entrySet()) {
                    CanvasLayout.NodeLayout at = node.getValue();
                    if (at != null && contains(frame, at.x + at.w / 2, at.y + at.h / 2)) {
                        brought.add(node.getKey());
                    }
                }
                for (String iri : brought) {
                    if (shown.contains(iri) || CanvasLayout.isDerived(iri)
                            || SchemaGraph.isAnnotationId(iri)) {
                        continue;
                    }
                    board.onCanvas.remove(iri);
                    board.nodes.remove(iri);
                }
            }
            frames.remove();
            board.notes.removeIf(note -> note != null && note.id != null
                    && note.id.startsWith(SHARED_NOTE_PREFIX)
                    && contains(frame, note.x + note.w / 2, note.y + note.h / 2));
            gone.add(frame.label == null ? frame.pattern : frame.label);
        }
        return gone;
    }

    /** {@link #unframePatternsNotInUse} on this board, for the ontology open now. */
    private boolean unframePatternsNoLongerImported(java.util.Set<String> takenBack) {
        boolean anyPatternFrame = false;
        for (CanvasLayout.FrameLayout frame : layout.frames) {
            anyPatternFrame |= frame != null && frame.pattern != null;
        }
        OWLOntology active = getOWLModelManager().getActiveOntology();
        if (!anyPatternFrame || active == null) {
            return false;
        }
        java.util.Set<String> shown = Boolean.TRUE.equals(layout.showsEverything)
                ? new java.util.HashSet<String>(OntologyProjection.termsToShow(active,
                        layout.hidden, broughtAlongBy(active)))
                : null;
        return !unframePatternsTakenBack(layout, active, takenBack, shown, id -> {
            de.fizkarlsruhe.ise.ontoboard.pattern.DesignPattern pattern =
                    de.fizkarlsruhe.ise.ontoboard.pattern.PatternLibrary.find(id);
            return pattern == null ? Collections.<String>emptyList() : pattern.getTermIris();
        }).isEmpty();
    }

    /**
     * {@link #unframePatternsNotInUse} after imports were taken back: only the frames of the
     * patterns whose imports they were (1.135.1 review). As soon as the ontology imports one
     * pattern, the ones it uses are taken to be the imported ones only - so Edit &gt; Undo of an IAO
     * import took off the frame of a pattern added with "Copy the axioms straight into this
     * ontology", which nothing had taken back.
     *
     * @param takenBack the ids of the library patterns whose imports were taken back
     * @return the labels of the frames taken off
     */
    static java.util.List<String> unframePatternsTakenBack(CanvasLayout board, OWLOntology active,
            java.util.Set<String> takenBack, java.util.Set<String> shown,
            java.util.function.Function<String, java.util.Collection<String>> termsOf) {
        if (takenBack == null || takenBack.isEmpty()) {
            return java.util.Collections.emptyList();
        }
        java.util.Set<String> inUse = new java.util.HashSet<String>();
        for (de.fizkarlsruhe.ise.ontoboard.pattern.ImportedPatterns.Found found
                : de.fizkarlsruhe.ise.ontoboard.pattern.ImportedPatterns.in(active)) {
            inUse.add(found.getPattern().getId());
            inUse.add(found.getLabel());
        }
        // A pattern whose import was not taken back is as much in use as it was.
        for (CanvasLayout.FrameLayout frame : board.frames) {
            if (frame != null && frame.pattern != null && !takenBack.contains(frame.pattern)) {
                inUse.add(frame.pattern);
            }
        }
        return unframePatternsNotInUse(board, inUse, shown, termsOf);
    }

    /**
     * The ids of the library patterns whose imports these changes take back: known by the module,
     * as {@code ImportedPatterns} knew it - its term list's {@code # Pattern:} line, or its name -
     * and by the name alone when the module is no longer loaded. Agent Role's module is
     * {@code agentrole_import.owl}, and "agentrole" is another pattern. An import removed and added
     * again in the same step - a module rebuilt - has not been taken back.
     */
    static java.util.Set<String> patternsTakenBack(
            java.util.List<? extends org.semanticweb.owlapi.model.OWLOntologyChange> changes,
            OWLOntology active) {
        java.util.Map<IRI, org.semanticweb.owlapi.model.OWLImportsDeclaration> removed =
                new java.util.LinkedHashMap<IRI, org.semanticweb.owlapi.model.OWLImportsDeclaration>();
        java.util.Set<IRI> added = new java.util.HashSet<IRI>();
        for (org.semanticweb.owlapi.model.OWLOntologyChange change : changes) {
            if (change instanceof org.semanticweb.owlapi.model.RemoveImport
                    && change.getOntology().equals(active)) {
                org.semanticweb.owlapi.model.OWLImportsDeclaration declaration =
                        ((org.semanticweb.owlapi.model.RemoveImport) change).getImportDeclaration();
                removed.put(declaration.getIRI(), declaration);
            } else if (change instanceof org.semanticweb.owlapi.model.AddImport
                    && change.getOntology().equals(active)) {
                added.add(((org.semanticweb.owlapi.model.AddImport) change).getImportDeclaration()
                        .getIRI());
            }
        }
        removed.keySet().removeAll(added);
        java.util.Set<String> ids = new java.util.LinkedHashSet<String>();
        for (org.semanticweb.owlapi.model.OWLImportsDeclaration declaration : removed.values()) {
            OWLOntology module = active.getOWLOntologyManager().getImportedOntology(declaration);
            de.fizkarlsruhe.ise.ontoboard.pattern.DesignPattern pattern = module == null ? null
                    : de.fizkarlsruhe.ise.ontoboard.pattern.ImportedPatterns.patternOf(module);
            if (pattern == null) {
                pattern = de.fizkarlsruhe.ise.ontoboard.pattern.PatternLibrary.find(
                        takenBackName(declaration.getIRI().toString()));
            }
            if (pattern != null) {
                ids.add(pattern.getId());
            }
        }
        return ids;
    }

    /**
     * A pattern's frame with no term left in it, and the note it carried: what an undone import
     * leaves on a board somebody arranged by hand, where nothing arranges the frames again.
     */
    private void dropEmptyPatternFrames() {
        java.util.Iterator<CanvasLayout.FrameLayout> frames = layout.frames.iterator();
        while (frames.hasNext()) {
            final CanvasLayout.FrameLayout frame = frames.next();
            if (frame == null || frame.pattern == null) {
                continue;
            }
            boolean holdsATerm = false;
            for (java.util.Map.Entry<String, CanvasLayout.NodeLayout> node
                    : layout.nodes.entrySet()) {
                CanvasLayout.NodeLayout at = node.getValue();
                if (at != null && membership.contains(node.getKey())
                        && contains(frame, at.x + at.w / 2, at.y + at.h / 2)) {
                    holdsATerm = true;
                    break;
                }
            }
            if (!holdsATerm) {
                frames.remove();
                layout.notes.removeIf(note -> note != null && note.id != null
                        && note.id.startsWith(SHARED_NOTE_PREFIX)
                        && contains(frame, note.x + note.w / 2, note.y + note.h / 2));
            }
        }
    }

    private static boolean contains(CanvasLayout.FrameLayout frame, double x, double y) {
        return x >= frame.x && x <= frame.x + frame.w && y >= frame.y && y <= frame.y + frame.h;
    }

    /** Scrolls so a frame's top-left is on screen, as much of it showing as the view holds. */
    private void bringIntoViewAtItsCorner(CanvasLayout.FrameLayout frame) {
        if (graphComponent.getViewport() == null) {
            return;
        }
        double scale = graph.getView().getScale();
        javax.swing.JViewport port = graphComponent.getViewport();
        // A5 (1.156.0): as much of it as the part the Overview and the properties leave free
        // holds, in that part.
        java.awt.Rectangle free = freeArea();
        com.mxgraph.util.mxPoint at = graph.getView().getTranslate();
        java.awt.Rectangle corner = new java.awt.Rectangle(
                (int) ((frame.x + at.getX()) * scale) - 20, (int) ((frame.y + at.getY()) * scale) - 20,
                Math.min(free.width, (int) (frame.w * scale) + 40),
                Math.min(free.height, (int) (frame.h * scale) + 40));
        port.setViewPosition(shownWithin(corner, free, port.getViewPosition(),
                port.getExtentSize(), graphComponent.getGraphControl().getPreferredSize()));
    }

    /** Copies live cell geometry back into the layout so it survives the next save. */
    private void capturePositions() {
        captureFrom(graph, layout, membership.asSet());
    }

    /**
     * Copies where the board's boxes stand, and how big they are, into its layout: its members and
     * the boxes the projection makes for them. Kept apart from the view so a test can capture a
     * board it drew.
     */
    static void captureFrom(SchemaGraph graph, CanvasLayout layout, java.util.Set<String> members) {
        // The nodes the projection makes - restrictions, datatypes - as well as the terms: an
        // arrangement that placed them was otherwise undone by the next drawing.
        java.util.Set<String> placed = new java.util.HashSet<String>(members);
        for (Object vertex : graph.getChildVertices(graph.getDefaultParent())) {
            String id = graph.getIdForCell(vertex);
            if (CanvasLayout.isDerived(id)) {
                placed.add(id);
            }
        }
        // A restriction's or a rule's node is named by a digest of its text, so every edit to
        // one leaves the old name behind. Those positions went on piling up in the sidecar and
        // pushed every new box down past obstacles nobody could see.
        layout.nodes.keySet().removeIf(id -> CanvasLayout.isDerived(id)
                && graph.getCellForId(id) == null);
        captureInto(layout, placed, new Bounds() {
            @Override
            public double[] of(String id) {
                Object cell = graph.getCellForId(id);
                if (!(cell instanceof com.mxgraph.model.mxCell)) {
                    return null;
                }
                com.mxgraph.model.mxGeometry geometry =
                        ((com.mxgraph.model.mxCell) cell).getGeometry();
                if (geometry == null) {
                    return null;
                }
                if (graph.isPreview(cell)) {
                    // The assistant's preview is not the board's (N10, 1.158.0 review): a box it
                    // adds is not kept, and one it changes - drawn bigger for the rows it would
                    // have - keeps its own size, standing where it was put.
                    CanvasLayout.NodeLayout stored = layout.nodes.get(id);
                    return stored == null ? null : new double[] {
                            geometry.getX(), geometry.getY(), stored.w, stored.h };
                }
                return new double[] {
                        geometry.getX(), geometry.getY(),
                        geometry.getWidth(), geometry.getHeight() };
            }
        });
        // A label put somewhere holds while its line's ends stay; one moved, it goes (1.157.0). The
        // ends of a line of a box the preview changes are where they were: the box is only drawn
        // bigger for now (N10).
        java.util.Map<String, double[]> ends = graph.lineEnds();
        for (String line : graph.linesAtPreviewBoxes()) {
            CanvasLayout.LabelLayout kept = layout.labels.get(line);
            if (kept != null) {
                ends.put(line, kept.ends);
            }
        }
        de.fizkarlsruhe.ise.ontoboard.layout.LabelPlaces.dropMoved(layout, ends);
    }

    /**
     * Whether a box on the board is the assistant's preview and nothing of the board's (N10,
     * 1.158.0): a box it adds. A box it changes is the board's, drawn bigger for now.
     */
    private boolean onlyThePreviews(Object cell) {
        return graph.isPreview(cell) && layout.nodes.get(graph.getIdForCell(cell)) == null;
    }

    /**
     * Keeps a label where somebody dropped it (1.157.0, H6), until a box its line hangs from moves.
     * Undo takes it back.
     */
    private void keepLabel(String line, double x, double y) {
        double[] ends = endsToKeep(graph, layout, line);
        if (ends == null) {
            return;
        }
        rememberBoard("moving a label");
        de.fizkarlsruhe.ise.ontoboard.layout.LabelPlaces.keep(layout, line, x, y, ends);
        saveLayoutTo(layoutFile);
        graph.routeEdges();
        graph.refresh();
    }

    /**
     * The ends a label put on this line is kept with (see {@link #keepLabel}): null for a line of
     * the assistant's preview, or one it strikes, which keeps no place - its label is the
     * preview's (N10, 1.158.0 review). Kept apart from the view so a test can keep a label as the
     * view does (N6, 1.159.0).
     *
     * <p>A box the preview changes is drawn bigger for now: the line's end there is kept with the
     * size the board has for the box, the size it is drawn at once the preview goes (N6, 1.159.0).
     * Kept with the bigger one, the label was dropped at the first capture after the preview.
     */
    static double[] endsToKeep(SchemaGraph graph, CanvasLayout layout, String line) {
        Object cell = graph.getCellForId(line);
        double[] ends = cell == null || graph.isPreview(cell) ? null : graph.endsOf(cell);
        if (ends == null) {
            return null;
        }
        for (int end = 0; end < 2; end++) {
            Object box = graph.getModel().getTerminal(cell, end == 0);
            CanvasLayout.NodeLayout stored = graph.isPreview(box)
                    ? layout.nodes.get(graph.getIdForCell(box)) : null;
            if (stored != null && stored.w > 0 && stored.h > 0) {
                ends[end * 4 + 2] = stored.w;
                ends[end * 4 + 3] = stored.h;
            }
        }
        return ends;
    }

    /** Where a cell is now, as {@code {x, y, w, h}}, or null when it is not on the board. */
    interface Bounds {
        double[] of(String id);
    }

    /**
     * Copies live geometry back into the layout - terms, sticky notes and frames alike.
     *
     * <p>Notes and frames were missing, and their absence was invisible: the {@code CELLS_MOVED}
     * listener ran, this captured nothing about them, and an unchanged sidecar was saved. The next
     * refresh - which any edit anywhere in Protege triggers - redrew both from the position they
     * had before the user moved them. Dragging a note beside the class it comments on and then
     * editing anything put it back in the corner; a frame resized to enclose a group snapped back.
     *
     * <p>Separated from the view and given a {@link Bounds} lookup so a test can drive it without a
     * live {@code OWLEditorKit} - which is why the gap survived, there was nothing a unit test
     * could call. Package-private for the same reason {@link #resetLayoutForOntology} is.
     */
    static void captureInto(CanvasLayout layout, java.util.Set<String> terms, Bounds bounds) {
        for (String iri : terms) {
            double[] box = bounds.of(iri);
            if (box != null) {
                CanvasLayout.NodeLayout node =
                        layout.nodes.computeIfAbsent(iri, k -> new CanvasLayout.NodeLayout());
                node.x = box[0];
                node.y = box[1];
                node.w = box[2];
                node.h = box[3];
            }
        }
        for (CanvasLayout.NoteLayout note : layout.notes) {
            double[] box = bounds.of(note.id);
            if (box != null) {
                note.x = box[0];
                note.y = box[1];
                // Its size too (1.135.1): a note resized by its handles was drawn at its old size
                // again at the next refresh, saved at it, and put back at it by Redo.
                note.w = box[2];
                note.h = box[3];
            }
        }
        for (CanvasLayout.FrameLayout frame : layout.frames) {
            double[] box = bounds.of(frame.id);
            if (box != null) {
                frame.x = box[0];
                frame.y = box[1];
                frame.w = box[2];
                frame.h = box[3];
            }
        }
    }

    /**
     * The file the active ontology was loaded from, or null when there is not one.
     *
     * <p>Null is the ordinary answer for an ontology held in memory, a URL, or a Protege session
     * with nothing open yet - and every caller already treats null as "no sidecar", so none of
     * the three is exceptional.
     *
     * <p>Guarded as of 1.74.0, because it was not. With no active ontology this threw a
     * NullPointerException out of {@code initialiseOWLView}, and Protege replaced the whole
     * Schema Canvas with "An error occurred whilst creating the view" - the tab's one view, lost,
     * for the lifetime of the session. It had been that way since the view was written and no
     * release caught it, because the host self-test opened the tab without ever building what is
     * inside it. The first run that did build it found this.
     */
    private File activeOntologyFile() {
        OWLOntology ontology = getOWLModelManager().getActiveOntology();
        if (ontology == null) {
            return null;
        }
        org.semanticweb.owlapi.model.IRI documentIri;
        try {
            documentIri = getOWLModelManager().getOWLOntologyManager()
                    .getOntologyDocumentIRI(ontology);
        } catch (RuntimeException notTracked) {
            // getOntologyDocumentIRI throws UnknownOWLOntologyException for an ontology this
            // manager does not hold, which happens while Protege is switching between them.
            return null;
        }
        if (documentIri == null) {
            return null;
        }
        URI documentUri = documentIri.toURI();
        return "file".equalsIgnoreCase(documentUri.getScheme()) ? new File(documentUri) : null;
    }

    /**
     * Loads the sidecar for whichever ontology is currently active into {@link #layout},
     * records its file as {@link #currentOntologyFile}, and rebuilds {@link #membership}
     * on top of it. Must only be called once the active ontology already reflects the
     * one to load for - see {@link #switchToActiveOntology()}.
     */
    private void loadLayoutForActiveOntology() {
        currentOntologyFile = activeOntologyFile();
        TermMinter.readReleasesInBackground(currentOntologyFile);
        // D17: Protégé's link registries, built here off the Swing thread, not on it when the
        // first new class's annotations are drawn. Protégé's OWL bundle exports them.
        ProtegeWarmUp.startOnce(AbstractOWLViewComponent.class.getClassLoader());
        layoutFile = currentOntologyFile;
        OWLOntology ontology = getOWLModelManager().getActiveOntology();
        layout = null;

        if (currentOntologyFile != null
                && CanvasLayoutStore.sidecarFor(currentOntologyFile).isFile()) {
            // A sidecar this plugin cannot read must cost the arrangement, never the view.
            // CanvasLayoutStore.load throws by design - UncheckedIOException on unparseable JSON,
            // UnsupportedLayoutVersionException on a file written by a newer OntoBoard - and
            // nothing caught either. This runs from initialiseOWLView, so a half-written sidecar
            // (an interrupted save, a merge conflict, a colleague on a newer version) stopped the
            // OntoBoard tab from opening at all, every time, with no way back except finding and
            // deleting a file whose name the user has no reason to know.
            CanvasLayout stored;
            try {
                stored = CanvasLayoutStore.load(currentOntologyFile);
            } catch (RuntimeException unreadable) {
                LOGGER.warn("OntoBoard: cannot read {}; starting with an empty board and leaving "
                        + "the file alone", CanvasLayoutStore.sidecarFor(currentOntologyFile),
                        unreadable);
                setStatus("The saved arrangement could not be read, so the board starts empty. "
                        + "The file has been left alone rather than overwritten, and your "
                        + "ontology is untouched. " + unreadable.getMessage());
                stored = null;
                // The line that makes the rest of this true. Without it the guard was worse than
                // the crash it replaced: currentOntologyFile still pointed at the ontology, so
                // the 800ms debounce timer wrote an empty board over the sidecar after the first
                // node drag - destroying a file that, in the case this guard exists for, is
                // perfectly good data written by a newer OntoBoard. The sibling branch below got
                // this right and said why; this one omitted exactly that line.
                //
                // layoutFile only. The first version of this guard cleared currentOntologyFile,
                // which the ID ranges and the provenance settings also read - so refusing to write
                // a sidecar quietly switched off minting from the editor's own block, and "New
                // class here..." started naming terms after the typed text, outside the project's
                // scheme, permanently.
                layoutFile = null;
            }
            if (stored == null) {
                layout = null;
            } else if (stored.belongsTo(ontologyIriOf(ontology))) {
                layout = stored;
                pruneStaleMembers(ontology, layout);
                // A 1.135.0 board's pattern frames: titled with the pattern's name, without the
                // pattern field. That pattern's again, so an empty one goes at the next drawing as
                // an empty pattern frame does, rather than pushing the outline (1.135.2).
                // Modules and, since 1.160.0 (F2), term lists go beside the edit file; lists of
                // a plain file written before then are under the root's src/ontology/imports.
                java.io.File root =
                        de.fizkarlsruhe.ise.ontoboard.menu.ReleaseAction.projectRootOf(
                                currentOntologyFile);
                final java.util.List<java.io.File> imports =
                        de.fizkarlsruhe.ise.ontoboard.odk.ImportModules.importsDirectoriesFor(
                                currentOntologyFile.getAbsoluteFile().getParentFile(), root);
                int adopted = layout.adoptPatternFramesSavedBy1350(SchemaCanvasView::patternIdNamed,
                        id -> de.fizkarlsruhe.ise.ontoboard.odk.ImportModules
                                .patternImportedOnceIn(imports, id));
                if (adopted > 0) {
                    LOGGER.info("OntoBoard: {} pattern frame(s) saved by 1.135.0 recognised by"
                            + " their title", adopted);
                }
                // Saved before 1.135.1, which did not say whether a person arranged it. One that
                // holds positions keeps them: arranging it at its first new class would throw
                // somebody's work away, with nothing to undo it with. Arrange > Outline opts in.
                if (layout.arrangedByHand == null && !layout.nodes.isEmpty()) {
                    layout.arrangedByHand = Boolean.TRUE;
                }
                if (layout.showsEverything == null && !layout.onCanvas.isEmpty()) {
                    setStatus("This board was saved by an earlier OntoBoard and shows the "
                            + layout.onCanvas.size() + " terms chosen then. More > Show every term"
                            + " shows the whole ontology from now on.");
                }
            } else {
                // A sidecar for a different ontology, which happens after a clone to another
                // machine or a corrected ontology IRI. Adopting it would render an empty canvas -
                // every stored IRI matches nothing - and then save that emptiness back over
                // someone's arrangement. Starting fresh loses the diagram either way, but does
                // not destroy the file that still holds it.
                LOGGER.warn("OntoBoard: {} describes '{}' but the open ontology is '{}'. Starting "
                        + "with an empty board rather than overwriting it.",
                        CanvasLayoutStore.sidecarFor(currentOntologyFile).getName(),
                        stored.ontologyIri, ontologyIriOf(ontology));
                // So nothing is written back over it. Same distinction as above: the arrangement
                // is not saved, and the project is still the project.
                layoutFile = null;
            }
        }
        if (layout == null) {
            layout = new CanvasLayout();
            resetLayoutForOntology(ontology, layout);
            // A new board shows the whole ontology. Boards saved before 1.131.0 were chosen term
            // by term, so they keep what they show - the overflow menu offers the rest.
            layout.showsEverything = Boolean.TRUE;
            // Said outright, so that a board saved before anything arranged it is not taken for a
            // board from before 1.135.1, which never wrote this, and kept as arranged by hand.
            layout.arrangedByHand = Boolean.FALSE;
        }
        membership = new CanvasMembership(layout);
    }

    /**
     * Removes sidecar entries for entities the ontology no longer declares.
     *
     * <p>Deleting an entity in Protege leaves its position behind, and a stale entry renders
     * nothing - so it is invisible and survives every save. Logged rather than done quietly,
     * because a board that silently loses members would be worse than one that says so.
     */
    private void pruneStaleMembers(OWLOntology ontology, CanvasLayout candidate) {
        // Imports included: an imported term on the board is not stale. Excluding them meant a
        // board holding bfo:continuant had that entry deleted from the sidecar on the next load,
        // which is the second half of why dragging an imported term appeared to do nothing.
        //
        // Through OntologyProjection rather than ontology.getSignature(INCLUDED), which in OWL API
        // 4.5.29 corrupts the same ontology's cached EXCLUDED signature - see termIdentifiers.
        Set<String> declared = OntologyProjection.termIdentifiers(ontology,
                org.semanticweb.owlapi.model.parameters.Imports.INCLUDED);
        List<String> removed = candidate.pruneMissing(declared);
        if (!removed.isEmpty()) {
            LOGGER.info("OntoBoard: dropped {} canvas entr{} for entities no longer in the "
                    + "ontology: {}", removed.size(), removed.size() == 1 ? "y" : "ies", removed);
        }
    }

    private static String ontologyIriOf(OWLOntology ontology) {
        if (ontology == null) {
            return null;
        }
        com.google.common.base.Optional<IRI> iri = ontology.getOntologyID().getOntologyIRI();
        return iri.isPresent() ? iri.get().toString() : null;
    }

    /**
     * Saves the arrangement, or says once that it cannot.
     *
     * <p>Caught here so no caller has to. The callers are a debounce {@link Timer} and nine mouse
     * and menu handlers, none of which has anything above it to catch an exception - so an
     * ontology opened from somewhere readable but not writable (a read-only checkout, a mounted
     * share, a protected directory) turned every node drag into an uncaught
     * {@code UncheckedIOException} on the event thread, 800ms after the user let go of the mouse.
     *
     * <p>Reported once per session. A failing drag reports on every mouse release otherwise, and
     * a dialog per drag is worse than the silence it replaced.
     */
    private void saveLayoutTo(File file) {
        if (file == null) {
            return;
        }
        try {
            CanvasLayoutStore.save(file, layout);
        } catch (RuntimeException cannotWrite) {
            if (reportedSaveFailure.compareAndSet(false, true)) {
                LOGGER.warn("OntoBoard: cannot write {}",
                        CanvasLayoutStore.sidecarFor(file), cannotWrite);
                setStatus("This board's arrangement cannot be saved: " + cannotWrite.getMessage()
                        + " The ontology itself is unaffected.");
            }
        }
    }

    /** So a board that cannot be saved says so once rather than on every drag. */
    private final java.util.concurrent.atomic.AtomicBoolean reportedSaveFailure =
            new java.util.concurrent.atomic.AtomicBoolean();

    /**
     * Creates a class or individual and places it where the user clicked.
     *
     * <p>The position is written into {@link #layout} <em>before</em> refreshing, because
     * render() reads geometry from the layout - without this the new node would appear at
     * the default position rather than under the cursor.
     */
    private void createEntityAt(EntityFactory.Kind kind, int x, int y) {
        createEntityAt(kind, x, y, null);
    }

    /** Whether the ontology itself declares the term, as opposed to using one it imports. */
    static boolean declaredIn(OWLOntology ontology, String iri) {
        for (org.semanticweb.owlapi.model.OWLEntity entity
                : ontology.getEntitiesInSignature(IRI.create(iri))) {
            if (!ontology.getDeclarationAxioms(entity).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    /** The same, as a subclass of {@code parent} when one is given. */
    private void createEntityAt(EntityFactory.Kind kind, int x, int y, IRI parent) {
        OWLOntology ontology = getOWLModelManager().getActiveOntology();
        String what = kind == EntityFactory.Kind.INDIVIDUAL ? "individual" : "class";
        // The policy comes from the project, not from a setting: an ODK project mints numeric
        // identifiers from this editor's allocated range, anything else names the term from what
        // is typed. describe() goes in the prompt because the two produce very different IRIs and
        // a user expecting #Person who gets MWO_0001000 will think something has broken.
        TermMinter minter = TermMinter.forOntologyFile(currentOntologyFile, editorName());
        String name = JOptionPane.showInputDialog(this,
                "Name for the new " + what + (parent == null ? ""
                        : (kind == EntityFactory.Kind.INDIVIDUAL ? " - an individual of "
                                : " - a subclass of ") + DisplayLabels.forEntity(ontology,
                                        getOWLModelManager().getOWLDataFactory().getOWLClass(parent)))
                        // On lines of its own: the dialog does not wrap, and the sentence
                        // about ODK's placeholder ranges made it wider than a screen.
                        + ":\n\n" + TermMinter.onLines(minter.describe(ontology), 90),
                parent == null ? "New " + what : kind == EntityFactory.Kind.INDIVIDUAL
                        ? "New individual" : "New subclass", JOptionPane.PLAIN_MESSAGE);
        if (name == null) {
            return;
        }
        // The board's steps, shared with the assistant's Accept (C1, 1.158.0).
        name = NewTermSteps.checkName(this, ontology, name, what);
        if (name == null) {
            return;
        }
        minter = NewTermSteps.afterClaimingARange(this, editorName(), minter, what);
        if (minter == null) {
            return;
        }
        IRI iri;
        try {
            iri = minter.mintFor(ontology, name, kind);
        } catch (IllegalArgumentException invalid) {
            JOptionPane.showMessageDialog(this, invalid.getMessage(),
                    "Cannot use that name", JOptionPane.WARNING_MESSAGE);
            return;
        } catch (IdRanges.NoRangeException cannotMint) {
            // Deliberately not falling back to a name-derived IRI. That would put the term
            // outside the project's own identifier scheme without saying so, and the whole point
            // of the ranges is that nobody mints outside their block.
            NewTermSteps.explainNoRange(this, getOWLEditorKit(), cannotMint.getMessage());
            return;
        }
        List<OWLOntologyChange> changes = minter.declare(ontology, iri, kind, name);
        if (parent != null) {
            org.semanticweb.owlapi.model.OWLDataFactory df =
                    getOWLModelManager().getOWLDataFactory();
            // An individual made from a class's menu is of that class: made from empty space it
            // had no class at all, and a specimen nobody can tell is a specimen is not much use.
            changes.add(new org.semanticweb.owlapi.model.AddAxiom(ontology,
                    kind == EntityFactory.Kind.INDIVIDUAL
                            ? df.getOWLClassAssertionAxiom(df.getOWLClass(parent),
                                    df.getOWLNamedIndividual(iri))
                            : df.getOWLSubClassOfAxiom(df.getOWLClass(iri),
                                    df.getOWLClass(parent))));
            // Made under a folded class it would be folded out of sight the moment it exists,
            // and a user who sees nothing tries again and makes two. The fold opens instead.
            for (String root : new java.util.ArrayList<String>(layout.collapsed)) {
                if (OntologyProjection.everythingUnder(ontology, root)
                        .contains(parent.toString())) {
                    layout.collapsed.remove(root);
                }
            }
        }
        changes.addAll(NewTermSteps.provenanceFor(ontology, iri, minter.isOdkProject()));
        if (!changes.isEmpty()) {
            getOWLModelManager().applyChanges(changes);
        }
        layout.nodes.put(iri.toString(), new CanvasLayout.NodeLayout(x, y));
        membership.add(iri.toString());
        if (parent != null && kind == EntityFactory.Kind.CLASS && arrangesItself()) {
            // Under its parent, in the parent's frame, everything else making room.
            rememberBoard("arranging the board");
            arrangeEverything(ontology, true);
            Object made = graph.getCellForId(iri.toString());
            if (made != null) {
                showWholeInFreeArea(made);
            }
            return;
        }
        if (parent != null) {
            rememberBoard("adding a class");
            keepInItsParentsFrame(parent.toString(), layout.nodes.get(iri.toString()));
        }
        refresh();
        saveLayoutTo(layoutFile);
    }

    /**
     * Provenance for a term this plugin has just changed, or nothing.
     *
     * <p>{@code dcterms:date} answers "when did this term last change", which is the question a
     * curator asks before trusting a definition. {@link Provenance#stampModified} was written and
     * tested and never called, so every term in every ontology edited here carried a creation
     * date and no modification date at all - and the absence reads as "never touched since it was
     * made", which was false for any term anybody had worked on.
     *
     * <p>Stamped where this plugin makes the edit rather than from the change listener. The
     * listener sees every change including the ones arriving from a collaborator, and stamping
     * those would record the local user as having modified a term somebody else changed - and
     * would then publish that stamp back, which is a loop.
     *
     * @param iri the term that was edited, not the axiom that did it
     */
    private List<OWLOntologyChange> modificationProvenanceFor(OWLOntology ontology, IRI iri) {
        ProvenanceSettings settings = ProvenanceSettings.load();
        if (!settings.shouldStamp(ontology, isOdkProject())) {
            return new ArrayList<OWLOntologyChange>();
        }
        List<OWLOntologyChange> changes = new ArrayList<OWLOntologyChange>(
                Provenance.declareProperties(ontology));
        changes.addAll(Provenance.stampModified(ontology, iri, settings.canonicalAgent(),
                today()));
        return changes;
    }

    /**
     * Provenance for edits made in Protege's own editors rather than on the canvas.
     *
     * <p>A gap this plugin created. Until this existed, provenance was stamped only where the
     * canvas made the edit - so a term dragged here recorded who and when, and the same term
     * re-parented in the class hierarchy, or given a restriction in the Manchester syntax editor,
     * recorded nothing. Which is most editing. The result was worse than no provenance at all: a
     * reader sees dates on some terms and none on others and concludes the undated ones were never
     * touched, when what actually happened is that somebody used a different view.
     *
     * <p>Three things make this safe to do from the change listener, which an earlier comment here
     * rightly said it was not:
     *
     * <ul>
     *   <li><b>Remote changes are skipped.</b> The listener sees a collaborator's edits arriving,
     *       and stamping those would record the local user as having modified somebody else's
     *       work - then publish that back, which is a loop.
     *   <li><b>A stamp is not an edit.</b> {@link EditWatcher} ignores changes that only write
     *       provenance, which is what terminates the recursion of stamping causing a stamp.
     *   <li><b>It is applied afterwards, not during.</b> Protege is in the middle of broadcasting
     *       this change to every listener; applying more changes inside that broadcast is asking
     *       for trouble. The cost is that Edit &gt; Undo takes two steps - the stamp, then the
     *       edit - which is the honest price of recording something Protege itself does not.
     * </ul>
     */
    private void stampEditsMadeElsewhere(List<? extends OWLOntologyChange> changes) {
        if (collab != null && collab.isApplyingRemote()) {
            return;
        }
        final OWLOntology ontology = getOWLModelManager().getActiveOntology();
        ProvenanceSettings settings = ProvenanceSettings.load();
        if (ontology == null || !settings.shouldStamp(ontology, isOdkProject())
                || !EditWatcher.isWorthStamping(ontology, changes)) {
            return;
        }
        final List<OWLOntologyChange> snapshot =
                new ArrayList<OWLOntologyChange>(changes);
        final String agent = settings.canonicalAgent();
        javax.swing.SwingUtilities.invokeLater(() -> {
            // Recomputed against the ontology as it is now rather than as it was, so an edit
            // undone or a term deleted in the meantime is not stamped back into existence.
            List<OWLOntologyChange> stamps =
                    EditWatcher.stampsFor(ontology, snapshot, agent, today());
            if (!stamps.isEmpty()) {
                getOWLModelManager().applyChanges(stamps);
            }
        });
    }

    /**
     * Whether the open ontology is an ODK project, for the provenance default.
     *
     * <p>A project this plugin scaffolded gets provenance by default; somebody else's ontology
     * does not, because introducing a convention its maintainers never chose would show up as
     * unexplained churn in their next diff.
     */
    private boolean isOdkProject() {
        return currentOntologyFile != null
                && TermMinter.findRangesFile(currentOntologyFile) != null;
    }

    /**
     * Today, as {@code YYYY-MM-DD}.
     *
     * <p>Java 8 has {@code LocalDate}, but this bundle targets the Java 8 <em>API surface</em> on a
     * JRE that Protege supplies, and SimpleDateFormat is available everywhere without question.
     * The format is fixed to ISO regardless of locale, since a date in the ontology must not depend
     * on the machine that wrote it.
     */
    private static String today() {
        return Provenance.today();
    }

    /**
     * Who is minting, for matching against the ID ranges: the name Protege's own ID ranges know
     * the person by, so the range the board claims is the one Protege finds.
     */
    private String editorName() {
        // One rule for every place that mints or allocates: the sheet editor and ID ranges...
        // call the same function, so a block allocated there is the block the board mints from.
        return de.fizkarlsruhe.ise.ontoboard.sheet.IriGenerator.editorName(currentOntologyFile);
    }

    /**
     * Asks for a target, a property and how the edge should be read, then writes the chosen
     * OWL axiom. Cancelling at any point writes nothing at all.
     */
    private void createRelationFrom(String sourceIri) {
        OWLOntology ontology = getOWLModelManager().getActiveOntology();
        java.util.Set<String> onBoard = membership.asSet();
        IRI target = chooseTarget(this, ontology, sourceIri, onBoard, targetDialogs(this));
        if (target == null) {
            return;
        }
        // N8: a class chosen with the tick is put on the board, so the arrow has two ends there -
        // and N55 (1.157.0): it comes off again when no relation is made.
        boolean offTheBoard = offTheBoard(target, onBoard);
        if (!relateToChosen(membership, target.toString(), offTheBoard,
                () -> relateWithObjectProperty(sourceIri, target.toString())) && offTheBoard) {
            refresh();
        }
    }

    /**
     * Relates the source to a target chosen in Choose target (finding 13 of the 1.156.0 review,
     * N55, 1.157.0). A class from beyond the board goes on it while the relation is asked, so the
     * arrow has two ends there (N8), and comes off again when no relation is made: Cancel, or any
     * other way out that writes nothing. It stayed on the board, a box nobody had asked for.
     *
     * @param relate asks for the relation and writes it; true when it was written
     * @return whether the relation was written
     */
    static boolean relateToChosen(CanvasMembership membership, String target, boolean offTheBoard,
            java.util.function.BooleanSupplier relate) {
        CanvasMembership.Added added = offTheBoard ? membership.putOn(target) : null;
        boolean related = relate.getAsBoolean();
        if (!related && added != null) {
            added.takeOff();
        }
        return related;
    }

    /** Choose target's dialogs: the chooser shown, and something said. A test answers them. */
    interface TargetDialogs {
        /** The chooser in a dialog titled {@code title}; true for OK. */
        boolean form(TermChooserPanel chooser, String title);

        /** Something said, with OK to close it. */
        void tell(String title, String message);
    }

    /** The words of Choose target's tick. */
    static final String EVERY_CLASS = "Show every class, not only the board's";

    /**
     * The class a relation from {@code sourceIri} goes to, chosen in the terms chooser; null for
     * Cancel (D5, F1, H1, 1.156.0).
     *
     * <p>It was a list of the board's classes with its first item chosen before anybody chose,
     * so OK related the source to whatever came first in the alphabet. Now the board's classes
     * are offered, and every class with the tick - ticked from the start when the board has
     * nothing else (N8; "Add another class to the canvas first" is gone) - with a search and the
     * hierarchy beside them. The source is never among them, and OK with nothing chosen asks
     * again. Each choice carries its IRI, so two classes that read alike stay two.
     */
    static IRI chooseTarget(java.awt.Component parent, OWLOntology ontology, String sourceIri,
            java.util.Collection<String> onBoard, TargetDialogs dialogs) {
        final IRI source = IRI.create(sourceIri);
        String title = "Relate " + DisplayLabels.forEntity(ontology,
                ontology.getOWLOntologyManager().getOWLDataFactory().getOWLClass(source))
                + " to";
        return chooseClass(ontology, onBoard, choices -> choices.without(source), "a target",
                title, "Choose a target first: click it in the list or the tree, or type until "
                        + "only one is left and press Enter.", dialogs);
    }

    /**
     * The term a sticky note becomes the editorial note of, chosen in the terms chooser; null for
     * Cancel (H2, 1.156.0). The terms the note lies on come first, nothing is chosen, and OK
     * without a choice asks again.
     */
    static IRI chooseTermForNote(java.awt.Component parent, OWLOntology ontology,
            java.util.Collection<String> onBoard, final java.util.Collection<IRI> lyingOn,
            TargetDialogs dialogs) {
        return chooseClass(ontology, onBoard, choices -> choices.firstOf(lyingOn), "a term",
                "Make the note an editorial note", "Choose a term first: click it in the list or "
                        + "the tree, or type until only one is left and press Enter.", dialogs);
    }

    /**
     * A class chosen in the terms chooser: the board's classes, shaped by {@code shaped}, and
     * every class with the tick - ticked from the start when the board offers nothing else. OK
     * with nothing chosen tells {@code chooseFirst} and asks again; null for Cancel.
     */
    private static IRI chooseClass(final OWLOntology ontology, java.util.Collection<String> onBoard,
            final java.util.function.UnaryOperator<TermChoices> shaped, String what, String title,
            String chooseFirst, TargetDialogs dialogs) {
        final List<IRI> board = new ArrayList<IRI>();
        for (String iri : onBoard) {
            board.add(IRI.create(iri));
        }
        TermChoices boardOnly = shaped.apply(TermChoices.classes(ontology, board, false));
        boolean everyClass = boardOnly.entries().isEmpty();
        final TermChooserPanel chooser = new TermChooserPanel(everyClass
                ? shaped.apply(TermChoices.classes(ontology, board, true)) : boardOnly, what,
                EVERY_CLASS);
        final javax.swing.JCheckBox tick = chooser.beyondTheBoard();
        tick.setSelected(everyClass);
        tick.addItemListener(event -> chooser.setChoices(shaped.apply(
                TermChoices.classes(ontology, board, tick.isSelected()))));
        while (dialogs.form(chooser, title)) {
            TermChoices.Entry chosen = chooser.chosen();
            if (chosen != null) {
                return chosen.iri();
            }
            dialogs.tell(title, chooseFirst);
        }
        return null;
    }

    /** Whether a chosen target is still to be put on the board. */
    static boolean offTheBoard(IRI target, java.util.Collection<String> onBoard) {
        return target != null && !onBoard.contains(target.toString());
    }

    /** Choose target's dialogs, shown: Enter when the search finds one class is OK. */
    private static TargetDialogs targetDialogs(final java.awt.Component parent) {
        return new TargetDialogs() {
            @Override
            public boolean form(final TermChooserPanel chooser, String title) {
                final JOptionPane pane = new JOptionPane(chooser, JOptionPane.PLAIN_MESSAGE,
                        JOptionPane.OK_CANCEL_OPTION);
                javax.swing.JDialog dialog = pane.createDialog(parent, title);
                dialog.setResizable(true);
                chooser.onEnterWithOnlyMatch(() -> pane.setValue(JOptionPane.OK_OPTION));
                dialog.addWindowListener(new java.awt.event.WindowAdapter() {
                    @Override
                    public void windowOpened(java.awt.event.WindowEvent event) {
                        chooser.searchField().requestFocusInWindow();
                    }
                });
                dialog.setVisible(true);
                dialog.dispose();
                return Integer.valueOf(JOptionPane.OK_OPTION).equals(pane.getValue());
            }

            @Override
            public void tell(String title, String message) {
                JOptionPane.showMessageDialog(parent, message, title,
                        JOptionPane.INFORMATION_MESSAGE);
            }
        };
    }

    /**
     * The classes on the board a term can be related to, the imported ones among them.
     *
     * <p>The board has drawn imported terms since 1.131.0, and this list went on asking for the
     * ontology's own signature. So after importing a pattern the one thing a pattern is for - saying
     * that your new class relates to the pattern's classes - offered only what your own axioms
     * already mentioned, with no word about the rest. Found rehearsing a user study: "import a
     * pattern and extend it" stopped at its first relation.
     */
    static List<String> relationTargets(Iterable<String> onBoard, String sourceIri,
            OWLOntology ontology) {
        List<String> targets = new ArrayList<String>();
        for (String onCanvas : onBoard) {
            if (!onCanvas.equals(sourceIri) && ontology.containsClassInSignature(
                    IRI.create(onCanvas),
                    org.semanticweb.owlapi.model.parameters.Imports.INCLUDED)) {
                targets.add(onCanvas);
            }
        }
        return targets;
    }

    /**
     * Label order, for a list somebody reads: the IRI order it was in put {@code steel plate} after
     * every BFO and IAO class, and an import can bring dozens of those.
     */
    static void sortByWhatTheySay(Object[] choices) {
        java.util.Arrays.sort(choices, new java.util.Comparator<Object>() {
            @Override
            public int compare(Object a, Object b) {
                return String.valueOf(a).compareToIgnoreCase(String.valueOf(b));
            }
        });
    }

    /**
     * Writes one object property restriction between two terms already chosen.
     *
     * <p>Split out of {@link #createRelationFrom} so that drawing an edge on the canvas and picking a
     * target from a list end at the same code. The alternative was a second copy of the property
     * picker, the minting of a new property, the EL profile warning and the provenance stamp - four
     * things that are subtle once and would be wrong in the copy.
     *
     * @return whether the relation was written; false for every way out that writes nothing
     */
    private boolean relateWithObjectProperty(String sourceIri, String targetIri) {
        OWLOntology ontology = getOWLModelManager().getActiveOntology();
        OWLDataFactory factory = getOWLModelManager().getOWLDataFactory();

        // A restriction is asserted about a class and points at a class. Reached from the canvas
        // gesture this can be untrue - somebody drags from an individual - so it is checked here
        // rather than only by the target list that the menu path filters.
        org.semanticweb.owlapi.model.parameters.Imports closure =
                org.semanticweb.owlapi.model.parameters.Imports.INCLUDED;
        if (!ontology.containsClassInSignature(IRI.create(sourceIri), closure)
                || !ontology.containsClassInSignature(IRI.create(targetIri), closure)) {
            JOptionPane.showMessageDialog(this,
                    "An object property restriction goes from a class to a class.\n\n"
                            + "For an individual, use its type; for a property, its parent "
                            + "property - both are on the node menu.",
                    "Not two classes", JOptionPane.INFORMATION_MESSAGE);
            return false;
        }
        String sourceLabel = DisplayLabels.forEntity(ontology,
                factory.getOWLClass(IRI.create(sourceIri)));
        String targetLabel = DisplayLabels.forEntity(ontology,
                factory.getOWLClass(IRI.create(targetIri)));

        // The classes, not their labels: the dialog checks the relation against the property's
        // domain and range before OK (1.135.1).
        RelationDialog.Choice choice = RelationDialog.ask(this, ontology,
                factory.getOWLClass(IRI.create(sourceIri)), factory.getOWLClass(IRI.create(targetIri)));
        if (choice == null) {
            return false;
        }

        List<OWLOntologyChange> changes = new ArrayList<OWLOntologyChange>();
        OWLObjectProperty property = choice.getProperty();
        if (property == null) {
            // Through the same minter that createEntityAt uses. This called EntityFactory.iriFor
            // directly, so a new property got ontologyIri#TypedName with no label - the exact
            // fallback createEntityAt refuses in writing, on the grounds that "the whole point of
            // the ranges is that nobody mints outside their block". A project can therefore have
            // its classes inside its scheme and its properties outside it, which is worse than
            // either policy applied consistently.
            TermMinter minter = NewTermSteps.afterClaimingARange(this, editorName(),
                    TermMinter.forOntologyFile(currentOntologyFile, editorName()), "property");
            if (minter == null) {
                return false;
            }
            IRI propertyIri;
            try {
                propertyIri = minter.mintFor(ontology, choice.getNewPropertyName(),
                        EntityFactory.Kind.OBJECT_PROPERTY);
            } catch (IllegalArgumentException invalid) {
                JOptionPane.showMessageDialog(this, invalid.getMessage(),
                        "Cannot use that name", JOptionPane.WARNING_MESSAGE);
                return false;
            } catch (IdRanges.NoRangeException cannotMint) {
                NewTermSteps.explainNoRange(this, getOWLEditorKit(), cannotMint.getMessage());
                return false;
            }
            // declare, not EntityFactory.declare: in numeric mode the typed text becomes the
            // rdfs:label, which is the only thing that makes MWO_0001000 readable afterwards.
            changes.addAll(minter.declare(ontology, propertyIri,
                    EntityFactory.Kind.OBJECT_PROPERTY, choice.getNewPropertyName()));
            changes.addAll(NewTermSteps.provenanceFor(ontology, propertyIri,
                    minter.isOdkProject()));
            property = factory.getOWLObjectProperty(propertyIri);
        }

        OWLAxiom relation = EdgeAxioms.build(factory, choice.getCandidate(),
                factory.getOWLClass(IRI.create(sourceIri)), property,
                factory.getOWLClass(IRI.create(targetIri)));

        // Asked here, at the gesture, and not at release time. By release the axiom is one of
        // thousands and whoever wrote it has long forgotten which arrow it was; right now they
        // are looking straight at it. The dialog offers readings that leave OWL 2 EL, and both
        // this plugin's release action and the ODK build it scaffolds classify with ELK - which
        // ignores what it cannot express without saying so.
        String outsideProfile = ProfileCheck.warningFor(relation, ProfileCheck.Target.EL);
        if (outsideProfile != null && JOptionPane.showConfirmDialog(this,
                outsideProfile + "\n\nWrite it anyway?", "Outside the EL profile",
                JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE)
                != JOptionPane.YES_OPTION) {
            return false;
        }
        changes.add(new AddAxiom(ontology, relation));
        // The restriction is asserted about the source class, so the source is what changed.
        changes.addAll(modificationProvenanceFor(ontology, IRI.create(sourceIri)));

        // Applying fires the ontology-change listener, which refreshes the canvas. The edge
        // therefore appears only because the axiom exists - if the change were rejected,
        // no edge would be drawn.
        getOWLModelManager().applyChanges(changes);
        showTheRelationJustDrawn(sourceIri, targetIri, sourceLabel + " to " + targetLabel + " by "
                + DisplayLabels.forEntity(ontology, property));
        return true;
    }

    /**
     * The new arrow and both its boxes in view, as large as the window allows and never past 100%
     * (1.135.1, Windows study rehearsal). A tester relating egg boiling to raw egg saw nothing
     * happen: raw egg stood 1,160 px away, off the window, and the arrow with it. Only the view
     * moves; when both ends are already on screen at a readable zoom, nothing does.
     */
    private void showTheRelationJustDrawn(String sourceIri, String targetIri, String named) {
        if (!isShowing() || graphComponent.getViewport() == null) {
            return;
        }
        // The change listener only scheduled one; the arrow has to be on the board to be shown.
        refresh();
        Object[] cells = de.fizkarlsruhe.ise.ontoboard.canvas.RelationInView.cellsOf(graph,
                sourceIri, targetIri);
        if (cells.length == 0) {
            return;
        }
        com.mxgraph.util.mxRectangle box = graph.getView().getBoundingBox(cells);
        if (box == null) {
            return;
        }
        java.awt.Rectangle visible = graphComponent.getViewport().getViewRect();
        double scale = graph.getView().getScale() <= 0 ? 1 : graph.getView().getScale();
        double target = de.fizkarlsruhe.ise.ontoboard.canvas.RelationInView.scaleToShow(box.getWidth() / scale,
                box.getHeight() / scale, visible.width, visible.height, scale,
                visible.contains(box.getRectangle()));
        if (!Double.isNaN(target)) {
            centreOn(cells, target);
        }
        setStatus(relatedStatus(named, target));
    }

    /**
     * What Relate says: "Related egg boiling to raw egg by has specified input: both ends in view at
     * 80%. File > Save keeps it." - without the zoom when the view did not move. Without the arrow's
     * symbol, which Segoe UI drew as a box; and in words saidSaved() knows. Not a line a zoom
     * rewrites (1.135.1 review): see CanvasZoom.afterZoom.
     */
    static String relatedStatus(String named, double target) {
        return "Related " + named + (Double.isNaN(target) ? "."
                : ": both ends in view at " + CanvasZoom.readout(target) + ".")
                + " File > Save keeps it.";
    }

    /** These cells in the middle of the window at this zoom. */
    private void centreOn(final Object[] cells, double target) {
        if (target != graph.getView().getScale()) {
            graphComponent.zoomTo(target, false);
            giveTheBoardRoomToPan(false);
        }
        // After zoomTo's own deferred scroll-bar upkeep, as zoomAround does.
        javax.swing.SwingUtilities.invokeLater(() -> {
            com.mxgraph.util.mxRectangle box = graph.getView().getBoundingBox(cells);
            javax.swing.JViewport port = graphComponent.getViewport();
            if (box == null || port == null) {
                return;
            }
            // A5 (1.156.0): in the middle of what the Overview and the properties leave free.
            java.awt.Rectangle shape = box.getRectangle();
            port.setViewPosition(centredIn(shape, freeArea(shape.getSize()),
                    port.getExtentSize(), graphComponent.getGraphControl().getPreferredSize()));
        });
    }

    /**
     * Asserts the parent, type or sub-property link between this term and another on the board.
     *
     * <p>The canvas drew all three of these edges and could create none of them: the legend
     * advertised {@code rdfs:subClassOf}, {@code rdf:type} and {@code rdfs:subPropertyOf}, the
     * projection rendered them from the ontology, and the only authoring path - the relation
     * dialog - offered six property restrictions and no way to say "this is a kind of that". To
     * add a parent a user had to leave the canvas for Protege's class hierarchy.
     *
     * <p>Which of the three is offered is decided from what the two ends are rather than asked,
     * because only one is ever legal for a given pair - see {@link HierarchyAxioms#applicableTo}.
     * Offering a choice would be offering two ways to get an error, and letting somebody pick
     * "subclass of" between an individual and a class is exactly the confusion this diagram
     * exists to dispel.
     */
    private void createHierarchyLinkFrom(String sourceIri) {
        OWLOntology ontology = getOWLModelManager().getActiveOntology();
        OWLDataFactory factory = getOWLModelManager().getOWLDataFactory();
        OWLEntity source = entityOnCanvas(ontology, sourceIri);
        if (source == null) {
            return;
        }

        // Only terms this one could legally be linked to, so the list cannot contain a choice
        // that produces an error message.
        List<String> targets = new ArrayList<String>();
        for (String onCanvas : membership.asSet()) {
            OWLEntity candidate = entityOnCanvas(ontology, onCanvas);
            if (candidate != null && !HierarchyAxioms.applicableTo(source, candidate).isEmpty()) {
                targets.add(onCanvas);
            }
        }
        if (targets.isEmpty()) {
            JOptionPane.showMessageDialog(this,
                    "Nothing on the board can be a parent or a type for "
                            + getOWLModelManager().getRendering(source) + ".\n\n"
                            + "A class takes a class as its parent, an individual takes a class "
                            + "as its type, and a property takes a property of the same kind. "
                            + "Add one to the board first.",
                    "Nothing to link to", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        Collections.sort(targets);

        // Identity, not rendered text - the same reason as in createRelationFrom. Two board
        // entries that render alike both resolved to the first one's IRI, so the axiom was
        // written against a term the user had not chosen.
        Target[] labels = new Target[targets.size()];
        for (int i = 0; i < targets.size(); i++) {
            labels[i] = new Target(targets.get(i), getOWLModelManager().getRendering(
                    entityOnCanvas(ontology, targets.get(i))));
        }
        sortByWhatTheySay(labels);
        HierarchyAxioms.Kind kind = HierarchyAxioms.applicableTo(source,
                entityOnCanvas(ontology, targets.get(0))).get(0);

        Object chosen = pickOne(labels, kind.getDisplayName(),
                getOWLModelManager().getRendering(source) + " " + kind.getDlNotation()
                        + " ...\n\n" + kind.getExplanation() + "\n", pickDialogs(this));
        if (chosen == null) {
            return;
        }
        linkHierarchy(source, entityOnCanvas(ontology, ((Target) chosen).iri));
    }

    /** A list a person picks one item from; a test answers it. */
    interface PickDialogs {
        /** The item picked; {@link #NOTHING_PICKED} for OK with nothing picked; null for Cancel. */
        Object pick(Object[] items, String title, String message);

        /** Something said, with OK to close it. */
        void tell(String title, String message);
    }

    /** OK in a {@link PickDialogs} list with nothing picked. */
    static final Object NOTHING_PICKED = new Object();

    /**
     * One of {@code items}, or null for Cancel (N2, 1.156.0: "nothing in the list is selected
     * until the person selects it, as D5 asks everywhere"). The board's list of a parent or a type
     * opened with its first item chosen, so OK without a choice linked the term to whatever came
     * first; OK with nothing picked now says so and asks again.
     */
    static Object pickOne(Object[] items, String title, String message, PickDialogs dialogs) {
        while (true) {
            Object picked = dialogs.pick(items, title, message);
            if (picked != NOTHING_PICKED) {
                return picked;
            }
            dialogs.tell(title, "Choose one first, or Cancel.");
        }
    }

    /** Where {@link #pickPane} keeps its list. */
    private static final String PICK_LIST = "ontoboard.pickList";

    /**
     * The pane that asks for one of {@code items}: the message, and a list with nothing picked.
     * Not JOptionPane's own input - below 20 items that is a combo box, whose model picks the
     * first item the moment it is added. A double-click on a row is OK.
     */
    static JOptionPane pickPane(Object[] items, String message) {
        final javax.swing.JList<Object> list = new javax.swing.JList<Object>(items);
        list.setSelectionMode(javax.swing.ListSelectionModel.SINGLE_SELECTION);
        list.setVisibleRowCount(Math.max(4, Math.min(12, items.length)));
        final JOptionPane pane = new JOptionPane(new Object[] {message,
                new javax.swing.JScrollPane(list)}, JOptionPane.PLAIN_MESSAGE,
                JOptionPane.OK_CANCEL_OPTION);
        pane.putClientProperty(PICK_LIST, list);
        list.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent event) {
                if (event.getClickCount() == 2 && list.getSelectedIndex() >= 0) {
                    pane.setValue(JOptionPane.OK_OPTION);
                }
            }
        });
        return pane;
    }

    /** The pick, shown. */
    private static PickDialogs pickDialogs(final java.awt.Component parent) {
        return new PickDialogs() {
            @Override
            public Object pick(Object[] items, String title, String message) {
                JOptionPane pane = pickPane(items, message);
                javax.swing.JDialog dialog = pane.createDialog(parent, title);
                dialog.setResizable(true);
                dialog.setVisible(true);
                dialog.dispose();
                if (!Integer.valueOf(JOptionPane.OK_OPTION).equals(pane.getValue())) {
                    return null;
                }
                Object picked = ((javax.swing.JList<?>) pane.getClientProperty(PICK_LIST))
                        .getSelectedValue();
                return picked == null ? NOTHING_PICKED : picked;
            }

            @Override
            public void tell(String title, String message) {
                JOptionPane.showMessageDialog(parent, message, title,
                        JOptionPane.INFORMATION_MESSAGE);
            }
        };
    }

    /**
     * Asserts the one hierarchy link that is legal between these two terms.
     *
     * <p>Split out of {@link #createHierarchyLinkFrom} so the canvas gesture and the target list write
     * the same axiom, stamp the same term and refuse the same pairs.
     */
    private void linkHierarchy(OWLEntity source, OWLEntity target) {
        OWLOntology ontology = getOWLModelManager().getActiveOntology();
        OWLDataFactory factory = getOWLModelManager().getOWLDataFactory();
        if (source == null || target == null) {
            return;
        }

        // Re-read for the chosen target: a list can hold more than one kind of term, and the
        // kind used for the prompt came from the first of them.
        List<HierarchyAxioms.Kind> applicable = HierarchyAxioms.applicableTo(source, target);
        if (applicable.isEmpty()) {
            JOptionPane.showMessageDialog(this, HierarchyAxioms.whyNot(source, target),
                    "Cannot link those", JOptionPane.WARNING_MESSAGE);
            return;
        }

        OWLAxiom axiom = HierarchyAxioms.build(factory, applicable.get(0), source, target);
        if (ontology.containsAxiom(axiom)) {
            JOptionPane.showMessageDialog(this, "That link is already asserted.",
                    "Nothing to add", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        List<OWLOntologyChange> changes = new ArrayList<OWLOntologyChange>();
        changes.add(new AddAxiom(ontology, axiom));
        // The SOURCE term is the one that changed - it gained a parent, a type or a super
        // property. The target is untouched by this axiom and stamping it would claim an edit
        // nobody made.
        changes.addAll(modificationProvenanceFor(ontology, source.getIRI()));
        // Applying fires the ontology-change listener, which refreshes the canvas and publishes
        // to the shared session. The edge appears only because the axiom exists.
        getOWLModelManager().applyChanges(changes);
        if (arrangesItself()) {
            rememberBoard("arranging the board");
            arrangeEverything(ontology, true);
        }
    }


    /** The name this operation reports itself under, in the dialog and in a saved report. */
    private static final String EXPLAIN_EDGE = "Why is this inferred?";

    /**
     * Shows the axioms that force an inferred edge.
     *
     * <p>Off the event thread without exception. A justification is found by taking axioms away
     * and asking the reasoner whether the conclusion survives, so the cost is many
     * classifications rather than one; doing that on the EDT would freeze Protege with no window
     * repainting and nothing on screen to say why.
     *
     * <p>Both preconditions are checked before the dialog appears, because a minute spent
     * reaching an empty table is worse than an immediate refusal that says what to do.
     */
    private void explainInferredEdge(final String edgeId) {
        String unavailable = de.fizkarlsruhe.ise.ontoboard.reason.EdgeExplanation
                .whyUnavailable(getOWLModelManager().getReasoner());
        if (unavailable != null) {
            JOptionPane.showMessageDialog(this, unavailable, "Cannot explain this edge",
                    JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        final org.semanticweb.owlapi.reasoner.OWLReasonerFactory factory = runningReasonerFactory();
        if (factory == null) {
            JOptionPane.showMessageDialog(this,
                    "Protege did not hand over a factory for the running reasoner, so this edge "
                            + "cannot be explained with the reasoner that drew it. Stopping and "
                            + "starting the reasoner from Protege's Reasoner menu usually "
                            + "restores it.",
                    "Cannot explain this edge", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        final OWLOntology ontology = getOWLModelManager().getActiveOntology();
        final String reasonerName = reasonerName();
        de.fizkarlsruhe.ise.ontoboard.menu.BackgroundRun.execute(this, EXPLAIN_EDGE,
                // The reasoners it makes are stopped with the run's Stop (1.160.0, M2).
                () -> explanationOf(ontology,
                        de.fizkarlsruhe.ise.ontoboard.menu.BackgroundRun.reasoned(factory), edgeId,
                        reasonerName),
                result -> de.fizkarlsruhe.ise.ontoboard.menu.ResultDialog.show(this, result));
    }

    /**
     * The explanation as a result the standard dialog can show and save.
     *
     * <p>Static and free of Swing, so it runs on the worker thread; everything it needs was read
     * on the EDT before the work started.
     */
    private static de.fizkarlsruhe.ise.ontoboard.menu.OperationResult explanationOf(
            OWLOntology ontology, org.semanticweb.owlapi.reasoner.OWLReasonerFactory factory,
            String edgeId, String reasonerName) {
        de.fizkarlsruhe.ise.ontoboard.menu.OperationResult.Builder result =
                de.fizkarlsruhe.ise.ontoboard.menu.OperationResult.of(EXPLAIN_EDGE)
                        .columns("Justification", "Axiom");
        try {
            de.fizkarlsruhe.ise.ontoboard.reason.EdgeExplanation.Why why =
                    de.fizkarlsruhe.ise.ontoboard.reason.EdgeExplanation
                            .explain(ontology, factory, edgeId);
            result.note("Inferred: " + why.getEntailment());
            result.note("Reasoner: " + reasonerName);
            if (why.isEmpty()) {
                // Not a clean success. An empty table under a green heading would read as "there
                // is no reason", and there is always a reason - the generator did not find it.
                return result.summary("No justification found for this edge.")
                        .warn(why.getSummary()).build();
            }
            boolean several = why.getJustifications().size() > 1;
            int number = 1;
            for (java.util.List<String> justification : why.getJustifications()) {
                for (String axiom : justification) {
                    result.row(several ? "Justification " + number : "Forces this edge", axiom);
                }
                number++;
            }
            return result.summary(why.getSummary()).build();
        } catch (RuntimeException | LinkageError failed) {
            String message = failed.getMessage();
            return de.fizkarlsruhe.ise.ontoboard.menu.OperationResult.failed(EXPLAIN_EDGE,
                    message == null || message.trim().isEmpty()
                            ? failed.getClass().getName() : message);
        }
    }

    /**
     * The factory behind the reasoner Protege is running, or null when there is not one.
     *
     * <p>Protege's own factory, not one this plugin picks. Explaining with a different reasoner
     * is not a smaller answer but a wrong one: ELK cannot see an entailment that follows from a
     * cardinality restriction, so asking it why HermiT concluded something comes back empty, and
     * empty reads as "there is no reason".
     */
    private org.semanticweb.owlapi.reasoner.OWLReasonerFactory runningReasonerFactory() {
        try {
            org.protege.editor.owl.model.inference.ProtegeOWLReasonerInfo info =
                    getOWLModelManager().getOWLReasonerManager().getCurrentReasonerFactory();
            return info == null ? null : info.getReasonerFactory();
        } catch (RuntimeException | LinkageError unavailable) {
            return null;
        }
    }

    /** What to record in the report, so a saved explanation says what produced it. */
    private String reasonerName() {
        try {
            String name = getOWLModelManager().getOWLReasonerManager().getCurrentReasonerName();
            return name == null || name.trim().isEmpty() ? "unknown" : name;
        } catch (RuntimeException | LinkageError unavailable) {
            return "unknown";
        }
    }

    /** Whether this edge is the reasoner's conclusion rather than an axiom in the ontology. */
    private static boolean isInferred(String edgeId) {
        return edgeId != null
                && (edgeId.startsWith(InferredEdges.SUBCLASS_ID_PREFIX)
                        || edgeId.startsWith(InferredEdges.TYPE_ID_PREFIX));
    }

    /**
     * Retracts the axiom an edge stands for, after confirmation.
     *
     * <p>Deliberately worded and separated from "Remove from canvas (keeps axioms)": one
     * changes the ontology and one changes only the view, and confusing them would lose a
     * user's work. Legacy rdfs:domain/rdfs:range edges get an extra warning because those
     * axioms are global - every other arrow drawn with the same property depends on them.
     */
    private void deleteAxiomFor(String edgeId) {
        OWLOntology ontology = getOWLModelManager().getActiveOntology();
        List<OWLOntologyChange> removals;
        try {
            removals = AxiomRemoval.removalsFor(ontology, edgeId);
        } catch (AxiomRemoval.UnknownEdgeException unknown) {
            JOptionPane.showMessageDialog(this, unknown.getMessage(),
                    "Cannot delete this edge", JOptionPane.WARNING_MESSAGE);
            return;
        }
        if (removals.isEmpty()) {
            JOptionPane.showMessageDialog(this,
                    "That axiom is not asserted in this ontology - it may be inferred, or "
                            + "it may live in an imported ontology.",
                    "Nothing to delete", JOptionPane.INFORMATION_MESSAGE);
            return;
        }

        StringBuilder message = new StringBuilder();
        message.append("Permanently remove ")
                .append(removals.size() == 1 ? "this axiom" : removals.size() + " axioms")
                .append(" from the ontology?\n\n");
        // In labels, as the board names things: a tester was shown functional syntax with full
        // IRIs, and told to use a menu item that had been renamed.
        for (OWLOntologyChange change : removals) {
            message.append("    ").append(de.fizkarlsruhe.ise.ontoboard.robot.Explanations
                    .render(ontology, change.getAxiom())).append('\n');
        }
        if (AxiomRemoval.isGlobalDomainRange(edgeId)) {
            message.append("\nThese are GLOBAL rdfs:domain / rdfs:range axioms. Every other "
                    + "arrow drawn with this property depends on them and will disappear too.");
        }
        message.append("\n\nTo take the arrow off the board without changing the ontology, use \""
                + (Boolean.TRUE.equals(layout.showsEverything) ? "Hide from board" : "Remove from board")
                + "\" on a term instead.");

        int answer = JOptionPane.showConfirmDialog(this, message.toString(),
                "Delete axiom", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (answer == JOptionPane.YES_OPTION) {
            getOWLModelManager().applyChanges(removals);
        }
    }

    /**
     * Accepts entity drops from the palette.
     *
     * <p>This must be a {@link TransferHandler} on the component, not a raw
     * {@code DropTarget} on the graph control. mxGraphComponent installs its own transfer
     * handler (see {@code createTransferHandler}), which owns the component's drop plumbing -
     * a competing DropTarget is simply never called, which is exactly how the first attempt
     * failed: the palette dragged, and nothing landed.
     *
     * <p>Anything this handler does not recognise is delegated back to mxGraph's handler, so
     * the component's own drag behaviour keeps working.
     */
    private void installEntityDropTarget() {
        final TransferHandler mxHandler = graphComponent.getTransferHandler();
        graphComponent.setTransferHandler(new TransferHandler() {
            private static final long serialVersionUID = 1L;

            @Override
            public boolean canImport(TransferSupport support) {
                if (support.isDataFlavorSupported(
                        OWLObjectDataFlavor.OWL_OBJECT_DATA_FLAVOR)) {
                    return true;
                }
                return mxHandler != null && mxHandler.canImport(support);
            }

            @Override
            public boolean importData(TransferSupport support) {
                if (support.isDataFlavorSupported(
                        OWLObjectDataFlavor.OWL_OBJECT_DATA_FLAVOR)) {
                    try {
                        Object payload = support.getTransferable().getTransferData(
                                OWLObjectDataFlavor.OWL_OBJECT_DATA_FLAVOR);
                        Point graphPoint = graphPointOfDrop(support);
                        if (dropEntities(payload, graphPoint)) {
                            return true;
                        }
                    } catch (Exception notOurs) {
                        // Something else was dragged in. Fall through to mxGraph rather than
                        // consuming the drop, or its own cell moves would stop working.
                        LOGGER.debug("OntoBoard: not an OWL entity drop", notOurs);
                    }
                }
                return mxHandler != null && mxHandler.importData(support);
            }
        });
        // The trees are the drag source, so a drop has to be accepted anywhere the canvas is
        // visible - including the empty area, which is not a cell and so is not something
        // mxGraph's own handler would claim.
        graphComponent.getGraphControl().setTransferHandler(
                graphComponent.getTransferHandler());
    }

    /**
     * Puts entities dragged in from Protege's trees onto the canvas at {@code at}.
     *
     * <p>Adds existing terms rather than creating new ones, which is the difference between this
     * and double-clicking. Several can arrive at once, because Protege's trees allow a multiple
     * selection, and they are laid out in a small grid from the drop point so a drag of twenty
     * classes does not stack them all on one spot.
     *
     * @return true when at least one entity was recognised, so the drop is consumed
     */
    private boolean dropEntities(Object payload, Point at) {
        if (!(payload instanceof List)) {
            return false;
        }
        rememberBoard("dropping terms on the board");
        int added = 0;
        int column = 0;
        int row = 0;
        for (Object dragged : (List<?>) payload) {
            if (!(dragged instanceof OWLEntity)) {
                // Protege can carry class expressions and axioms in the same flavour. Those have
                // no node, so they are skipped rather than turned into something invented.
                continue;
            }
            String iri = ((OWLEntity) dragged).getIRI().toString();
            if (!membership.add(iri)) {
                continue;
            }
            CanvasLayout.NodeLayout position = new CanvasLayout.NodeLayout();
            // 200 and 100 rather than 190 and 90, so a dropped cluster lands on the 20px grid
            // instead of one pixel off every second column.
            position.x = at.x + column * 200;
            position.y = at.y + row * 100;
            position.w = 160;
            position.h = 60;
            layout.nodes.put(iri, position);
            added++;
            if (++column == 3) {
                column = 0;
                row++;
            }
        }
        if (added == 0) {
            return false;
        }
        refresh();
        saveLayoutTo(layoutFile);
        return true;
    }

    /**
     * Double-clicking empty canvas creates a class there.
     *
     * <p>The fastest path to a new term, and the one every other diagram tool offers.
     *
     * <p>This replaced a palette whose two items had to be dragged onto the canvas. Choosing
     * "Class" before dragging is a mode, and modes are ceremony for the most common action in
     * ontology sketching - especially when the canvas already had to give up a column of width to
     * hold the palette. Existing terms now arrive by being dragged from Protege's own trees, which
     * is a different gesture for a different thing: this creates, that adds.
     */
    private void installDoubleClickToCreate() {
        graphComponent.getGraphControl().addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                if (event.getClickCount() != 2 || event.isPopupTrigger()) {
                    return;
                }
                Object cell = graphComponent.getCellAt(event.getX(), event.getY());
                // The empty inside of a frame is board here too: a new class, not the frame's name.
                if (cell != null && !((CollaborativeGraphComponent) graphComponent)
                        .isOnSomethingToDrag(event)) {
                    cell = null;
                }
                if (cell != null) {
                    // Double-clicking a node is not a request for a new one. On a term it is the
                    // ordinary board gesture for "show me what this connects to"; on a note or a
                    // frame mxGraph starts an in-place edit, which isCellEditable allows for
                    // exactly those two.
                    String onIt = graph.getIdForCell(cell);
                    String rule = OntologyProjection.readableRule(
                            String.valueOf(graph.getModel().getValue(cell)));
                    if (rule != null) {
                        // A rule's node reads the whole rule on one line; set out, it can be read.
                        javax.swing.JTextArea text = new javax.swing.JTextArea(rule);
                        text.setEditable(false);
                        text.setFont(new java.awt.Font(java.awt.Font.MONOSPACED,
                                java.awt.Font.PLAIN, 13));
                        JOptionPane.showMessageDialog(SchemaCanvasView.this,
                                new javax.swing.JScrollPane(text), "Rule",
                                JOptionPane.PLAIN_MESSAGE);
                        return;
                    }
                    if (onIt != null && !SchemaGraph.isAnnotationId(onIt)
                            && membership.contains(onIt)) {
                        expandNeighbours(onIt);
                    }
                    return;
                }
                com.mxgraph.util.mxPoint at = graphComponent.getPointForEvent(event);
                createEntityAt(EntityFactory.Kind.CLASS, (int) at.getX(), (int) at.getY());
            }
        });
    }

    /**
     * The entity behind an IRI on the board, or null.
     *
     * <p>An IRI can name more than one kind of entity in the same ontology - OWL 2 punning - and
     * the board holds one node per IRI. Classes first because that is what a board is mostly made
     * of, and because a punned IRI drawn as a class should link as one.
     */
    private OWLEntity entityOnCanvas(OWLOntology ontology, String iri) {
        return entityIn(ontology, getOWLModelManager().getOWLDataFactory(), iri);
    }

    /**
     * What an IRI on the board is, in the ontology or in what it imports - the board draws both, so
     * a parent, a type or a drawn edge can end on either. See {@link #relationTargets}.
     */
    static OWLEntity entityIn(OWLOntology ontology, OWLDataFactory factory, String iri) {
        IRI subject = IRI.create(iri);
        org.semanticweb.owlapi.model.parameters.Imports closure =
                org.semanticweb.owlapi.model.parameters.Imports.INCLUDED;
        if (ontology.containsClassInSignature(subject, closure)) {
            return factory.getOWLClass(subject);
        }
        if (ontology.containsIndividualInSignature(subject, closure)) {
            return factory.getOWLNamedIndividual(subject);
        }
        if (ontology.containsObjectPropertyInSignature(subject, closure)) {
            return factory.getOWLObjectProperty(subject);
        }
        if (ontology.containsDataPropertyInSignature(subject, closure)) {
            return factory.getOWLDataProperty(subject);
        }
        return null;
    }

    /**
     * A term offered in a chooser, carrying what it is as well as what it looks like.
     *
     * <p>{@code JOptionPane} renders options with {@code toString()}, so the dialog looks exactly
     * as it did - but identity no longer depends on two terms rendering differently.
     */
    private static final class Target {
        private final String iri;
        private final String label;

        Target(String iri, String label) {
            this.iri = iri;
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    /**
     * Where a drop landed, in graph coordinates.
     *
     * <p>The scroll offset used to be added here, and that was the bug. The same
     * {@code TransferHandler} instance is installed on two components - on {@code graphComponent}
     * and again on {@code graphComponent.getGraphControl()} - and a drop point is relative to
     * whichever one received it. The graph control is the full-size canvas <em>inside</em> the
     * viewport, so its coordinates already account for scrolling; adding the offset counted it
     * twice. On a board scrolled down 500 pixels, a class dropped in the middle of the visible area
     * was recorded 500 units below it - off-screen, so the drop looked like it had done nothing.
     *
     * <p>Worth noting where the right answer already was: {@link #shareCursor} converts a graph
     * control event with a comment saying only the zoom had to be undone - naming this very method as
     * the one that wrongly added a scroll term. The right arithmetic was written down eight lines
     * from the wrong one, and the comment flagged the difference without resolving it. Both now
     * call the same function.
     */
    private Point graphPointOfDrop(javax.swing.TransferHandler.TransferSupport support) {
        Point dropped = support.getDropLocation().getDropPoint();
        java.awt.Component onto = support.getComponent();
        Point onControl = onto == null || onto == graphComponent.getGraphControl()
                ? dropped
                : javax.swing.SwingUtilities.convertPoint(onto, dropped,
                        graphComponent.getGraphControl());
        return graphPointFromControl(onControl.x, onControl.y);
    }

    /** {@link #graphPointFromControl(int, int, double, double, double)} for this graph's view. */
    private Point graphPointFromControl(int controlX, int controlY) {
        com.mxgraph.util.mxPoint translate = graph.getView().getTranslate();
        return graphPointFromControl(controlX, controlY, graph.getView().getScale(),
                translate == null ? 0 : translate.getX(),
                translate == null ? 0 : translate.getY());
    }

    /**
     * The arithmetic {@code mxGraphComponent.getPointForEvent} performs, over a point already in the
     * graph control's coordinates.
     *
     * <p>One function for every gesture that turns a position on screen into a position in the
     * diagram. There were three different answers before: the double-click path called the library's
     * own converter and was right, the cursor-sharing path divided by the zoom and was right, and the
     * drop path added the scroll offset as well and was wrong. Three spellings of one calculation is
     * how one of them stays wrong.
     *
     * <p>Static and package-private so it can be tested without a live component, which the inline
     * versions could not be. There is deliberately no scroll term, and the test asserting its absence
     * is what will keep it from coming back.
     */
    static Point graphPointFromControl(int controlX, int controlY, double scale,
            double translateX, double translateY) {
        double zoom = scale <= 0 ? 1 : scale;
        return new Point((int) (controlX / zoom - translateX),
                (int) (controlY / zoom - translateY));
    }

    /**
     * Arranges the diagram when nothing has a stored position yet.
     *
     * <p>Without this, a freshly populated canvas stacks everything near the origin and
     * looks broken. Only applied when the layout carries no geometry, so a user's own
     * arrangement is never silently rearranged.
     */
    private boolean autoArrangeIfUnpositioned() {
        if (arranging || !layout.nodes.isEmpty()) {
            return false;
        }
        if (membership.size() < 2) {
            return false;
        }
        // The outline since 1.131.0: the arrangement a board of the whole ontology is drawn in.
        final BoardLook look = effectiveLook();
        return link.layOutUnplaced(() -> {
            arranging = true;
            try {
                refresh();
            } finally {
                arranging = false;
            }
        }, () -> {
            // Routed once, by the refresh this is part of.
            CanvasLayouts.apply(graph, arrangementOf(look), look, false);
            capturePositions();
        }, this::refresh);
    }

    /**
     * Runs {@code then} once {@code port} has a size: at once when it has one, else at its first
     * resize to one.
     */
    static void onceSized(final java.awt.Component port, final Runnable then) {
        if (port.getWidth() > 0 && port.getHeight() > 0) {
            then.run();
            return;
        }
        port.addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override
            public void componentResized(java.awt.event.ComponentEvent resized) {
                if (port.getWidth() > 0 && port.getHeight() > 0) {
                    port.removeComponentListener(this);
                    then.run();
                }
            }
        });
    }

    /**
     * Scrolls to the nearest of these cells, unless one of them is already on screen.
     *
     * <p>A property is several arrows, so "the" cell to go to is a choice: the nearest to what is
     * already in view, which keeps the board from leaping across itself when a reader walks down
     * the property tree. Nothing moves when one of them is visible, because a reader clicking in
     * the tree to check what they are looking at must not have it slide away.
     */
    private void bringIntoViewIfOffScreen(java.util.List<Object> cells) {
        if (cells == null || cells.isEmpty() || graphComponent.getViewport() == null) {
            return;
        }
        java.awt.Rectangle visible = graphComponent.getViewport().getViewRect();
        // A5 (1.156.0): a cell under the Overview or the properties is not in sight.
        java.awt.Rectangle free = freeArea();
        Object nearest = null;
        double best = Double.MAX_VALUE;
        for (Object cell : cells) {
            com.mxgraph.view.mxCellState state = graph.getView().getState(cell);
            if (state == null) {
                continue;
            }
            java.awt.Rectangle box = state.getRectangle();
            if (inSight(box, visible, free)) {
                return;
            }
            double away = Math.hypot(box.getCenterX() - visible.getCenterX(),
                    box.getCenterY() - visible.getCenterY());
            if (away < best) {
                best = away;
                nearest = cell;
            }
        }
        if (nearest != null) {
            centreInFreeArea(nearest);
        }
    }

    /**
     * Makes sure a drag has somewhere to move the board to.
     *
     * <p>A pan in JGraphX is a scroll of the viewport, and the graph control is only ever as big
     * as the content's far edge, so a board that fits the window has a scroll range of zero and
     * cannot be dragged at all - measured, 0px of board for 100px of cursor. {@link CanvasPan}
     * carries the whole explanation and the arithmetic; this is the wiring, called from the two
     * places that can change the answer: a render, which moves the content, and a layout, which
     * resizes the window.
     *
     * <p>Only written when it differs, because {@code updatePreferredSize} revalidates and this
     * is called from {@code doLayout}.
     */
    private void giveTheBoardRoomToPan() {
        giveTheBoardRoomToPan(true);
    }

    /**
     * @param compensateViewport false when the caller sets the scroll position itself, as a zoom
     *                           does - compensating and then being overruled makes the board jump
     */
    private void giveTheBoardRoomToPan(boolean compensateViewport) {
        if (graph == null || graphComponent == null || graphComponent.getViewport() == null) {
            return;
        }
        com.mxgraph.util.mxRectangle content = graph.getView().getGraphBounds();
        java.awt.Rectangle visible = graphComponent.getViewport().getViewRect();

        // ANYTHING ABOVE OR LEFT OF THE ORIGIN IS OUTSIDE THE SCROLLABLE AREA, because the
        // control's preferred size is the content's FAR edge and a negative origin is subtracted
        // from it. Pushing the drawing into positive space is what makes the top of a board
        // reachable at all; see CanvasPan.shiftFor for the measurement.
        double scale = graph.getView().getScale();
        com.mxgraph.util.mxPoint was = graph.getView().getTranslate();
        java.awt.Point shift = CanvasPan.shiftFor(
                content == null ? 0 : content.getX(), content == null ? 0 : content.getY());
        // IN BOARD UNITS, because the view translate is applied before the scale.
        double wantX = was.getX() + (scale > 0 ? shift.x / scale : shift.x);
        double wantY = was.getY() + (scale > 0 ? shift.y / scale : shift.y);
        if (shift.x != 0 || shift.y != 0) {
            // THE VIEW'S TRANSLATE, NOT THE CONTROL'S. 1.123.0 used mxGraphControl.setTranslate,
            // which moves the pixels and nothing else: measured, with the control translated by
            // (340,540) a cell painted at (520,670) was still found by getCellAt at (180,130) and
            // not at all where it was drawn. So every click, drag and marquee landed at the wrong
            // place on any board with content above the origin - which is "select is not working"
            // and "I cannot move the items". The view translate is part of the coordinate
            // transform, so the cell state itself reports the new position and hit testing agrees;
            // cell geometry is untouched either way.
            graph.getView().setTranslate(new com.mxgraph.util.mxPoint(wantX, wantY));
            // And move the viewport by the same amount, so nothing appears to move. Without it
            // the board drifts: drag a node further above the origin, the shift grows, and the
            // whole drawing slides under a viewport that stayed where it was.
            if (compensateViewport) {
                java.awt.Point where = graphComponent.getViewport().getViewPosition();
                graphComponent.getViewport().setViewPosition(new java.awt.Point(
                        Math.max(0, where.x + shift.x), Math.max(0, where.y + shift.y)));
            }
        }

        java.awt.Dimension wanted = CanvasPan.room(
                (content == null ? 0 : content.getX() + content.getWidth()) + shift.x,
                (content == null ? 0 : content.getY() + content.getHeight()) + shift.y,
                visible.width, visible.height, scale);
        if (wanted.width <= 0 || wanted.height <= 0) {
            return;
        }
        com.mxgraph.util.mxRectangle current = graph.getMinimumGraphSize();
        if (current != null && (int) current.getWidth() == wanted.width
                && (int) current.getHeight() == wanted.height) {
            return;
        }
        graph.setMinimumGraphSize(
                new com.mxgraph.util.mxRectangle(0, 0, wanted.width, wanted.height));
        graphComponent.getGraphControl().updatePreferredSize();
    }

    /** Guidance while the board is empty, the board once it is not. */
    private void showAppropriateCard() {
        if (cards == null) {
            return;
        }
        cards.show(centre, membership.size() == 0 ? "start" : "canvas");
    }

    /** The same wizard the Tools menu offers, reachable from the empty board. */
    private void runNewProjectWizard() {
        de.fizkarlsruhe.ise.ontoboard.odk.ProjectWizard.show(this, getOWLModelManager());
    }

    /**
     * Opens an existing ODK repository.
     *
     * <p>The work moved to {@link de.fizkarlsruhe.ise.ontoboard.odk.ProjectOpener} in 1.69.0 so
     * that OntoBoard &gt; Project could offer it too. While it lived here it was reachable only
     * from the start card, which is to say only while the board was empty.
     */
    private void openExistingProject() {
        de.fizkarlsruhe.ise.ontoboard.odk.ProjectOpener.open(this, getOWLEditorKit());
    }
}

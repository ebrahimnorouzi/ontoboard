package de.fizkarlsruhe.ise.ontoboard.menu;

import de.fizkarlsruhe.ise.ontoboard.git.GitClone;
import de.fizkarlsruhe.ise.ontoboard.odk.Release;
import de.fizkarlsruhe.ise.ontoboard.odk.ReleaseDiff;
import de.fizkarlsruhe.ise.ontoboard.odk.ReleaseHistory;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.event.ActionEvent;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JEditorPane;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;
import javax.swing.SwingWorker;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import org.protege.editor.owl.ui.action.ProtegeOWLAction;
import org.semanticweb.owlapi.model.OWLOntology;

/**
 * OntoBoard &gt; Project &gt; History... - every version the project kept, what each holds, what
 * changed from one to the next, and any of them opened in a window of its own.
 *
 * <p>Asked for: "go through the evolution of the ontology by opening the versions in Protege - all
 * the available versions, click one to open it in a new Protege window, and the statistics of what
 * was changed: what was added, deleted, obsoleted... useful and practical." Compare releases
 * already answered one pair at a time; this is the whole path in one table, with that comparison
 * underneath it for whichever row is chosen.
 *
 * <p>The versions are the project's releases ({@link ReleaseHistory#releasesOf}): the git tags
 * {@code v<version>} ODK's release makes, and the copies OntoBoard keeps in
 * {@code releases/<version>/}. Without git, the folders alone; no network either way.
 *
 * <p>The menu keeps one of these for the whole session; each window it opens is filled by one of
 * its own ({@link #another}).
 */
public class HistoryAction extends ProtegeOWLAction {

    private static final long serialVersionUID = 1L;

    private static final Color BAR = new Color(0xCF, 0xE0, 0xF5);

    private final List<ReleaseHistory.Version> versions = new ArrayList<ReleaseHistory.Version>();
    private VersionsModel model;
    private JTable table;
    private JEditorPane details;
    private ChangesModel changes;
    private JComboBox<String> against;
    private JButton open;
    private JButton record;
    /** Opens the selected release on GitHub, where the project's origin is there (1.155.0). */
    private JButton onGitHub;
    /** The project's repository on GitHub, {@code owner/name}; null where its origin is not. */
    private String repository;
    /** The ontology's id, which names its release files on GitHub. */
    private String historyId;
    /**
     * The tags whose releases GitHub keeps files for (A6, 1.156.0): asked once per window, at
     * the first opening on GitHub; null until then.
     */
    private java.util.Set<String> tagsWithFiles;
    private boolean askingGitHub;
    private javax.swing.JTextArea status;
    private OWLOntology workingCopy;
    /** The working copy's file, whose project says which reasoner Release would use (A1). */
    private File workingCopyFile;

    /**
     * How History finds a project's releases, and the tags left out: {@link
     * ReleaseHistory#listing}, or a test's.
     */
    interface Lister {
        ReleaseHistory.Listing list(File projectRoot, String id);
    }

    /** Asked off the Swing thread (N2, 1.158.0): it runs git, seconds a process on a busy PC. */
    Lister lister = ReleaseHistory::listing;
    /** How it reads one release: {@link ReleaseHistory.Entry#load}, or a test's. */
    ReleaseHistory.Loader loader = ReleaseHistory.Entry::load;

    /** How History reads the working copy, compared with the newest release, until stopped. */
    interface WorkingCopyReader {
        ReleaseHistory.Version read(OWLOntology workingCopy, File editFile,
                OWLOntology newestRelease, ReleaseHistory.Stop stop) throws Exception;
    }

    /** Read apart, after the releases are shown (N2, 1.158.0): on PMDco HermiT took minutes. */
    WorkingCopyReader workingCopyReader = ReleaseHistory::workingCopyVersion;
    /** "Compare without reasoning": shown while the working copy is reasoned. */
    private JButton stopReasoning;
    /**
     * Beneath the status line: the tags left out (N2, 1.158.0), or what kept git from listing
     * them and what to do (N10, 1.159.0) - text that wraps and can be copied, as git's fix is a
     * command. Hidden when there is nothing to say.
     */
    private javax.swing.JTextArea leftOut;
    /** The project whose releases the window lists, and what was found of them (N10, 1.159.0). */
    private File historyRoot;
    private ReleaseHistory.Listing listed;
    /** The working copy's reasoning that runs, or null. */
    private ReleaseHistory.Stop reasoning;
    /**
     * What fills the window now: its releases read, then the working copy reasoned. Ended when the
     * window is closed and when it is filled again, it shows nothing more (1.158.0's review).
     */
    private ReleaseHistory.Stop filling;
    /** The window is closed: nothing more is read, asked or downloaded for it. */
    private volatile boolean closed;
    /** "Fetch the whole history from GitHub..."; null where the project's origin is elsewhere. */
    private JButton fetch;
    /** How github.com is reached: over HTTPS, or a test's answer. */
    java.util.function.Supplier<de.fizkarlsruhe.ise.ontoboard.tools.Download.Opener> gitHub =
            de.fizkarlsruhe.ise.ontoboard.tools.HttpsOpener::real;
    /**
     * For a test: told on the Swing thread when one of the window's workers is done - "releases",
     * "reasoning" or "github" - after whatever it then did, a closed window's worker's too
     * (1.159.0, Task 2's sweep: tests waited a second or two instead, and what a late worker did
     * went unchecked).
     */
    java.util.function.Consumer<String> settled = what -> { };

    @Override
    public void initialise() {
    }

    @Override
    public void dispose() {
    }

    @Override
    public void actionPerformed(ActionEvent event) {
        OWLOntology workingCopy = getOWLModelManager().getActiveOntology();
        java.net.URI physical = getOWLModelManager().getOntologyPhysicalURI(workingCopy);
        File editFile = physical != null && "file".equals(physical.getScheme())
                ? new File(physical) : null;
        if (editFile == null) {
            JOptionPane.showMessageDialog(getOWLWorkspace(),
                    "This ontology has not been saved, so it has no project and no releases yet.",
                    "No history", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        File projectRoot = ReleaseAction.projectRootOf(editFile);
        String id = Release.ontologyIdFrom(editFile);
        // The window first, its releases after (N2, 1.158.0): they were looked for here, on the
        // Swing thread, and on PMDco under load Protege stood still before History showed at all.
        another().showFor(javax.swing.SwingUtilities.getWindowAncestor(getOWLWorkspace()),
                getOWLWorkspace(), id, editFile, projectRoot, workingCopy);
    }

    /**
     * A History of its own for the next window. All windows were filled by the menu's one: opened
     * again while the first still read, both readings went into the second's list, and it named
     * releases twice (1.158.0's review).
     */
    HistoryAction another() {
        HistoryAction another = new HistoryAction();
        another.setEditorKit(getEditorKit());
        another.lister = lister;
        another.loader = loader;
        another.workingCopyReader = workingCopyReader;
        another.gitHub = gitHub;
        another.settled = settled;
        return another;
    }

    /**
     * Opens the window at once, then finds the releases and reads them off the Swing thread, each
     * shown as it is read (N2, 1.158.0).
     *
     * @param parent     the window it belongs to; null for a test
     * @param relativeTo where it opens; null for the screen's middle
     * @return the window, open
     */
    JDialog showFor(java.awt.Window parent, java.awt.Component relativeTo, final String id,
            final File editFile, final File projectRoot, OWLOntology workingCopy) {
        this.workingCopy = workingCopy;
        final JDialog dialog = new JDialog(parent, "History of " + id,
                java.awt.Dialog.ModalityType.MODELESS);
        // The X ends what the window does, as Close and Esc do: hiding it, Swing's default, ended
        // nothing, and the reasoner went on for a window nobody saw (1.158.0's review).
        dialog.setDefaultCloseOperation(javax.swing.WindowConstants.DISPOSE_ON_CLOSE);

        model = new VersionsModel();
        table = new JTable(model);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setRowHeight(24);
        table.getColumnModel().getColumn(1).setCellRenderer(new TermsBar());
        // A release's version leads to it on GitHub (1.155.0, asked by the user).
        table.getColumnModel().getColumn(0).setCellRenderer(new VersionLink());
        historyId = id;
        tagsWithFiles = null;
        table.addMouseListener(new VersionClicks(table, this::linkOf, this::openOnGitHub));
        table.addMouseMotionListener(new java.awt.event.MouseMotionAdapter() {
            @Override
            public void mouseMoved(java.awt.event.MouseEvent moved) {
                int row = table.rowAtPoint(moved.getPoint());
                boolean onALink = table.columnAtPoint(moved.getPoint()) == 0
                        && onTheText(table, row, moved.getPoint()) && linkOf(row) != null;
                table.setCursor(java.awt.Cursor.getPredefinedCursor(onALink
                        ? java.awt.Cursor.HAND_CURSOR : java.awt.Cursor.DEFAULT_CURSOR));
            }
        });
        table.getColumnModel().getColumn(0).setPreferredWidth(110);
        table.getColumnModel().getColumn(1).setPreferredWidth(170);
        table.getColumnModel().getColumn(7).setPreferredWidth(380);
        table.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                selected();
            }
        });

        details = new JEditorPane("text/html", "");
        details.setEditable(false);
        changes = new ChangesModel();
        JTable changeTable = new JTable(changes);
        changeTable.setAutoCreateRowSorter(true);
        changeTable.getColumnModel().getColumn(0).setPreferredWidth(110);
        changeTable.getColumnModel().getColumn(1).setPreferredWidth(200);

        JPanel lower = new JPanel(new BorderLayout(0, 6));
        JScrollPane summary = new JScrollPane(details);
        summary.setPreferredSize(new Dimension(800, 130));
        lower.add(summary, BorderLayout.NORTH);
        lower.add(new JScrollPane(changeTable), BorderLayout.CENTER);

        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT,
                new JScrollPane(table), lower);
        split.setResizeWeight(0.45);

        against = new JComboBox<String>();
        against.addActionListener(e -> compareChosen());
        open = new JButton("Open in a new window");
        open.setToolTipText("Opens the selected version in a Protege window of its own");
        open.setEnabled(false);
        open.addActionListener(e -> openSelected());
        record = new JButton("Release record...");
        record.setToolTipText("What the selected release recorded of itself: what built it, its "
                + "reasoner's verdict, its checks, its measures, what changed");
        record.setEnabled(false);
        record.addActionListener(e -> showRecord(dialog));
        onGitHub = new JButton("Open on GitHub");
        onGitHub.setToolTipText("Opens the selected release on GitHub: the files as its tag "
                + "holds them");
        onGitHub.setEnabled(false);
        onGitHub.addActionListener(e -> {
            String link = linkOf(table.getSelectedRow());
            if (link != null) {
                openOnGitHub(link);
            }
        });
        JButton close = new JButton("Close");
        close.addActionListener(e -> dialog.dispose());
        DialogKeys.escapePresses(dialog.getRootPane(), close);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT));
        buttons.add(open);
        buttons.add(record);
        buttons.add(onGitHub);
        buttons.add(new JLabel("   Compare with:"));
        buttons.add(against);
        // Releases kept on GitHub only (ODK v1.6.1 keeps release files out of git): fetched when
        // the person asks, never on opening (1.155.0).
        final String repository = de.fizkarlsruhe.ise.ontoboard.odk.GitHubReleases
                .repositoryOf(projectRoot);
        this.repository = repository;
        onGitHub.setVisible(repository != null);
        if (repository != null) {
            fetch = new JButton("Fetch the whole history from GitHub...");
            fetch.addActionListener(e -> fetchFromGitHub(dialog, fetch, repository, id,
                    editFile, projectRoot));
            buttons.add(new JLabel("   "));
            buttons.add(fetch);
        }
        JPanel bottom = new JPanel(new BorderLayout());
        bottom.add(buttons, BorderLayout.WEST);
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        right.add(close);
        bottom.add(right, BorderLayout.EAST);

        stopReasoning = new JButton("Compare without reasoning");
        stopReasoning.setToolTipText("Stops reasoning over the working copy, and compares it with "
                + "the releases as it is");
        stopReasoning.setVisible(false);
        status = wrapped(stopReasoning);
        status.setText("Looking for releases of " + id + "...");
        status.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
        stopReasoning.addActionListener(e -> {
            if (reasoning != null) {
                reasoning.stop();
                stopReasoning.setEnabled(false);
                status.setText("Stopping the reasoning over the working copy...");
            }
        });
        leftOut = beneathTheStatus();
        JPanel top = new JPanel(new BorderLayout(8, 0));
        top.add(status, BorderLayout.CENTER);
        top.add(stopReasoning, BorderLayout.EAST);
        top.add(leftOut, BorderLayout.SOUTH);
        // Closed while it reads or reasons: both end with the window.
        dialog.addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowClosed(java.awt.event.WindowEvent event) {
                closed = true;
                end();
            }
        });

        JPanel content = new JPanel(new BorderLayout(0, 4));
        content.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        content.add(top, BorderLayout.NORTH);
        content.add(split, BorderLayout.CENTER);
        content.add(bottom, BorderLayout.SOUTH);
        dialog.setContentPane(content);
        dialog.setSize(1100, 720);
        dialog.setLocationRelativeTo(relativeTo);
        dialog.setVisible(true);
        find(id, editFile, projectRoot);
        return dialog;
    }

    /**
     * The line beneath the status: read as a label, but wrapped to the window's width and
     * selectable, so that a command in it - git's fix (N10, 1.159.0) - can be copied.
     */
    private static javax.swing.JTextArea beneathTheStatus() {
        javax.swing.JTextArea area = wrapped(null);
        area.setBorder(BorderFactory.createEmptyBorder(0, 8, 4, 8));
        area.setVisible(false);
        return area;
    }

    /**
     * A line of the window read as a label, but wrapped to the width it is laid out in, and
     * selectable. The status line is one (1.159.0, Task 3): as a label it was cut at the window's
     * edge, and on PMDco what HermiT's "did not finish" went on to say was lost. {@code beside},
     * while it shows, shares the line's row and takes its width from it: "Compare without
     * reasoning" beside the status.
     */
    private static javax.swing.JTextArea wrapped(final java.awt.Component beside) {
        javax.swing.JTextArea area = new javax.swing.JTextArea() {
            private static final long serialVersionUID = 1L;

            @Override
            public Dimension getPreferredSize() {
                // Wrapped at the width it is laid out in: until a text area has a width, its
                // preferred height is that of its lines unwrapped, and the rest would be cut.
                java.awt.Container parent = getParent();
                if (parent != null && parent.getWidth() > 0) {
                    java.awt.Insets insets = parent.getInsets();
                    int width = parent.getWidth() - insets.left - insets.right;
                    if (beside != null && beside.isVisible()) {
                        int gap = parent.getLayout() instanceof BorderLayout
                                ? ((BorderLayout) parent.getLayout()).getHgap() : 0;
                        width -= beside.getPreferredSize().width + gap;
                    }
                    setSize(Math.max(1, width), Short.MAX_VALUE);
                }
                return super.getPreferredSize();
            }
        };
        area.setEditable(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setOpaque(false);
        area.setFont(javax.swing.UIManager.getFont("Label.font"));
        area.setForeground(javax.swing.UIManager.getColor("Label.foreground"));
        return area;
    }

    /** Ends what fills the window: no further release is read, and the reasoner stops. */
    private void end() {
        if (filling != null) {
            filling.stop();
        }
        if (reasoning != null) {
            reasoning.stop();
        }
    }

    /**
     * "Fetch the whole history from GitHub..." is for the releases the list lacks, so it waits for
     * the list (1.158.0's review: pressed while the releases were read, it offered to download the
     * ones still to come).
     */
    private void fetchable(boolean listed) {
        if (fetch == null) {
            return;
        }
        fetch.setEnabled(listed);
        fetch.setToolTipText(listed ? "Asks github.com which releases of " + repository
                + " there are, and - once you say so - downloads the ones History does not have"
                : "Once the releases here are read: it is for the ones History does not have");
    }

    /** For a test: "Fetch the whole history from GitHub...". */
    JButton fetch() {
        return fetch;
    }

    /** For a test: what the line above the table says. */
    String statusText() {
        return status == null ? "" : status.getText();
    }

    /** For a test: the line above the table itself. */
    javax.swing.JComponent statusLine() {
        return status;
    }

    /** For a test: how many rows the table shows. */
    int rows() {
        return model == null ? 0 : model.getRowCount();
    }

    /** For a test: the table of versions. */
    JTable table() {
        return table;
    }

    /** For a test: what is said of the chosen version, as HTML. */
    String detailsText() {
        return details == null ? "" : details.getText();
    }

    /** For a test: "Compare without reasoning". */
    JButton stopReasoning() {
        return stopReasoning;
    }

    /** For a test: the line naming the tags left out; empty when none were. */
    String leftOutText() {
        return leftOut == null ? "" : leftOut.getText();
    }

    /** For a test: that line's tooltip, every tag left out. */
    String leftOutToolTip() {
        return leftOut == null || leftOut.getToolTipText() == null ? ""
                : leftOut.getToolTipText();
    }

    /** How many tags the line names; its tooltip names them all. */
    private static final int TAGS_NAMED = 5;

    /**
     * The line naming the version tags that hold no release (N2, 1.158.0): "7 tags hold no
     * release of pmdco at the project's root - no pmdco.owl, and no file declaring its ontology
     * IRI - and are not listed: v2.0.8, ... and 2 more." With nothing to know a release by, it
     * says so: which file of theirs would be the release is not guessed.
     */
    static String tagsLeftOutLine(String id, List<String> tags, boolean iriUnknown) {
        int count = tags.size();
        StringBuilder named = new StringBuilder();
        for (int at = 0; at < Math.min(count, TAGS_NAMED); at++) {
            named.append(at == 0 ? "" : ", ").append(tags.get(at));
        }
        if (count > TAGS_NAMED) {
            named.append(" and ").append(count - TAGS_NAMED).append(" more");
        }
        String tagsHold = count + (count == 1 ? " tag holds" : " tags hold");
        String are = count == 1 ? "is" : "are";
        if (iriUnknown) {
            return tagsHold + " no " + id + ".owl at the project's root and " + are
                    + " not listed: " + named + ". Neither the edit file nor a release named "
                    + id + ".owl declares the ontology's IRI, so which of "
                    + (count == 1 ? "its" : "their")
                    + " files would be the release cannot be told.";
        }
        return tagsHold + " no release of " + id + " at the project's root - no " + id
                + ".owl, and no file declaring its ontology IRI - and " + are + " not listed: "
                + named + ".";
    }

    /**
     * The status where no release is listed (N10, 1.159.0): where History looked and, where git
     * did not list the tags, what kept it from them. "No releases yet" alone stood for PMDco's 23
     * releases, in a clone git refused to work in.
     */
    static String nothingListedLine(String id, File root, ReleaseHistory.Listing listing) {
        String where = root == null ? "the project's folder" : root.getAbsolutePath();
        if (listing != null && listing.isGitUnanswered()) {
            String said = String.join("\n", listing.gitSaid());
            if (GitClone.isOwnershipRefused(said)) {
                return "No releases of " + id + " are listed: git refused to work in " + where
                        + ", so its tags could not be read.";
            }
            if (couldNotRun(said)) {
                return "No releases of " + id + " are listed: git could not be run, so the tags "
                        + "in " + where + " could not be read.";
            }
            return "No releases of " + id + " are listed: git did not answer which tags in "
                    + where + " hold them.";
        }
        return "No releases of " + id + " yet in " + where + ". A release is a git tag such as "
                + "v1.0.0 that holds " + id + ".owl, or a copy under releases/. Build and release "
                + "> Release... makes one, and it will be listed here.";
    }

    /**
     * Beneath the status, where git did not list the tags (N10, 1.159.0): what it said, and what
     * to do - in a folder that belongs to another account, git's own fix on a line of its own, to
     * be copied. Where releases kept as folders are listed, first that those kept only as tags are
     * not.
     */
    static String gitUnansweredLine(File root, List<String> gitSaid, boolean anyListed) {
        String where = root == null ? "the project's folder" : root.getAbsolutePath();
        String said = String.join("\n", gitSaid);
        String why;
        String then;
        if (GitClone.isOwnershipRefused(said)) {
            why = "git refused to work in " + where + ".";
            then = GitClone.ownershipRefused(said, root) + "\nThen open History again.";
        } else if (couldNotRun(said)) {
            why = "git could not be run in " + where + ".";
            then = GitClone.lastLineOf(said) + ". Install git, or put it on the PATH Protege "
                    + "starts with, and open History again.";
        } else {
            why = "git did not answer which tags in " + where + " hold them.";
            then = "git said: " + GitClone.lastLineOf(said);
        }
        return anyListed ? "Releases kept only as git tags are not listed: " + why + " " + then
                : then;
    }

    /** Whether git could not be started at all: none installed, or not on the PATH. */
    private static boolean couldNotRun(String said) {
        return said.toLowerCase(java.util.Locale.ROOT).contains("cannot run program");
    }

    /**
     * What "Fetch the whole history from GitHub..." says where there is nothing to download (N10,
     * 1.159.0). PMDco's 23 releases carry no files, and "has 0 releases with pmdco's file, and
     * History shows every one" read as if History had them all, while it showed none.
     */
    static String nothingToFetch(String repository, String id, int releases, int withFile) {
        if (withFile == 0) {
            String how = releases == 0 ? "no releases"
                    : releases == 1 ? "1 release, without " + id + ".owl attached"
                    : releases + " releases, none with " + id + ".owl attached";
            return "github.com/" + repository + " has " + how + ", so there is nothing to "
                    + "download. History reads the releases from the project's git tags and "
                    + "releases/.";
        }
        return "github.com/" + repository + " has " + withFile + " release"
                + (withFile == 1 ? "" : "s") + " with " + id
                + "'s file, and History shows every one. Nothing was downloaded.";
    }

    /**
     * The tags left out, named beneath the status line, every one in its tooltip - or, where git
     * could not be asked, that the tags are not listed (1.158.0's Review Focus 1).
     */
    private void saidLeftOut(String id, ReleaseHistory.Listing listing) {
        listed = listing;
        if (listing.isGitUnanswered()) {
            leftOut.setVisible(true);
            leftOut.setText(listing.gitSaid().isEmpty()
                    ? "git could not be asked, or did not answer, which tags hold releases "
                            + "of " + id + ": releases kept only as git tags are not listed."
                    : gitUnansweredLine(historyRoot, listing.gitSaid(),
                            !listing.releases().isEmpty()));
            leftOut.setToolTipText(null);
            return;
        }
        List<String> tags = listing.tagsLeftOut();
        leftOut.setVisible(!tags.isEmpty());
        leftOut.setText(tags.isEmpty() ? "" : tagsLeftOutLine(id, tags, listing.isIriUnknown()));
        leftOut.setToolTipText(tags.isEmpty() ? null
                : "<html><body style='width:420px'>Not listed: "
                        + escape(String.join(", ", tags)) + "</body></html>");
    }

    /**
     * Finds the project's releases and reads them, each shown as soon as it is read, newest on
     * top, off the Swing thread; then the working copy, apart (N2, 1.158.0). What filled the window
     * before ends; a closed window is not filled again.
     */
    void find(final String id, final File editFile, final File projectRoot) {
        if (closed) {
            return;
        }
        end();
        final ReleaseHistory.Stop run = new ReleaseHistory.Stop();
        filling = run;
        reasoning = null;
        stopReasoning.setVisible(false);
        fetchable(false);
        workingCopyFile = editFile;
        historyRoot = projectRoot;
        listed = null;
        versions.clear();
        model.fireTableDataChanged();
        against.removeAllItems();
        against.addItem(THE_ONE_BEFORE);
        status.setText("Looking for releases of " + id + "...");
        leftOut.setVisible(false);
        leftOut.setText("");
        leftOut.setToolTipText(null);
        new SwingWorker<ReleaseHistory.Releases, Object>() {
            /**
             * What was found, for done(): a chunk published can come after it, since chunks are
             * gathered on a timer (N10, 1.159.0). Read after get(), which orders it.
             */
            private ReleaseHistory.Listing found;

            @Override
            protected ReleaseHistory.Releases doInBackground() throws Exception {
                // Finding the releases and reading them: what the tags hold through one git
                // process (N2, 1.158.0).
                try (de.fizkarlsruhe.ise.ontoboard.odk.GitTags.Reading reading =
                        de.fizkarlsruhe.ise.ontoboard.odk.GitTags.reading(projectRoot)) {
                    ReleaseHistory.Listing listing = lister.list(projectRoot, id);
                    found = listing;
                    publish(listing);
                    return ReleaseHistory.releases(listing.releases(),
                            (version, index, of) -> publish("Read " + (index - 1) + " of " + of
                                    + " release" + (of == 1 ? "" : "s") + "; reading " + version
                                    + "..."),
                            this::publish, loader, run);
                }
            }

            @Override
            protected void process(List<Object> chunks) {
                if (run.isStopped()) {
                    return;
                }
                for (Object chunk : chunks) {
                    if (chunk instanceof ReleaseHistory.Version) {
                        shown((ReleaseHistory.Version) chunk);
                    } else if (chunk instanceof ReleaseHistory.Listing) {
                        saidLeftOut(id, (ReleaseHistory.Listing) chunk);
                    } else {
                        status.setText(String.valueOf(chunk));
                    }
                }
            }

            @Override
            protected void done() {
                try {
                    whenDone();
                } finally {
                    settled.accept("releases");
                }
            }

            private void whenDone() {
                if (run.isStopped()) {
                    return;
                }
                fetchable(true);
                ReleaseHistory.Releases read;
                try {
                    read = get();
                } catch (Exception failed) {
                    Throwable cause = failed.getCause() != null ? failed.getCause() : failed;
                    status.setText("Could not read the history: " + cause.getMessage());
                    return;
                }
                if (found != null) {
                    listed = found;
                }
                if (workingCopy == null) {
                    finish(id);
                } else {
                    reason(id, editFile, read, run);
                }
            }
        }.execute();
    }

    /**
     * The working copy, reasoned as Release would and compared with the newest release, while the
     * releases can be chosen; "Compare without reasoning" ends it (N2, 1.158.0).
     */
    private void reason(final String id, final File editFile,
            final ReleaseHistory.Releases read, final ReleaseHistory.Stop run) {
        final ReleaseHistory.Stop stop = new ReleaseHistory.Stop();
        reasoning = stop;
        int releases = read.newestFirst().size();
        String reasoner = de.fizkarlsruhe.ise.ontoboard.odk.ReleaseReasoners.preselected(editFile);
        long minutes = de.fizkarlsruhe.ise.ontoboard.odk.ReleaseVerdict.DEFAULT_LIMIT_MILLIS
                / 60_000;
        status.setText(releases + " release" + (releases == 1 ? "" : "s") + " shown; reasoning "
                + "over the working copy with " + reasoner + ", as Release would - up to "
                + minutes + " minute" + (minutes == 1 ? "" : "s") + ". Choose a release meanwhile.");
        stopReasoning.setEnabled(true);
        stopReasoning.setVisible(true);
        new SwingWorker<ReleaseHistory.Version, Void>() {
            @Override
            protected ReleaseHistory.Version doInBackground() throws Exception {
                return workingCopyReader.read(workingCopy, editFile, read.newest(), stop);
            }

            @Override
            protected void done() {
                try {
                    whenDone();
                } finally {
                    settled.accept("reasoning");
                }
            }

            private void whenDone() {
                if (run.isStopped()) {
                    // Closed, or filled again: the window's list is no longer this one's.
                    return;
                }
                reasoning = null;
                stopReasoning.setVisible(false);
                try {
                    shown(get());
                } catch (Exception failed) {
                    Throwable cause = failed.getCause() != null ? failed.getCause() : failed;
                    status.setText("Could not read the working copy: " + cause.getMessage());
                    return;
                }
                finish(id);
            }
        }.execute();
    }

    /** Once every version is read: the list to compare with, and what was read, said. */
    private void finish(final String id) {
        against.removeAllItems();
        against.addItem(THE_ONE_BEFORE);
        int releases = 0;
        String how = null;
        for (ReleaseHistory.Version version : versions) {
            against.addItem(version.getName());
            if (version.isWorkingCopy()) {
                // A1 (1.156.0): how the working copy was reasoned - as Release would - said.
                how = version.getReasoning();
            } else {
                releases++;
            }
        }
        status.setText(releases == 0
                ? nothingListedLine(id, historyRoot, listed)
                : releases + " release" + (releases == 1 ? "" : "s") + ", newest first, "
                        + "and the working copy above them"
                        + (how == null ? "" : " - " + how)
                        + ". Choose one to see what changed in it.");
        // The newest, unless one was chosen while the others were read.
        if (!versions.isEmpty() && table.getSelectedRow() < 0) {
            table.setRowSelectionInterval(0, 0);
        }
    }

    /**
     * One version read, shown on top of those read before it: read oldest first, each is the
     * newest so far, and the working copy comes last. A row chosen meanwhile stays chosen.
     */
    private void shown(ReleaseHistory.Version version) {
        versions.add(0, version);
        model.fireTableRowsInserted(0, 0);
    }

    private static final String THE_ONE_BEFORE = "the version before";

    /**
     * The working copy's change when no release was read to compare it with (1.160.0, M38): git
     * refused the tags, or every release found was unreadable. It is no first release.
     */
    static final String NOTHING_TO_COMPARE = "Nothing to compare with: no release could be read";

    /**
     * Shows what the selected release recorded of itself (1.155.0): its RELEASE.md, or its
     * tag's message - read off the Swing thread, since a tag's is git's to say.
     */
    private void showRecord(final JDialog dialog) {
        final ReleaseHistory.Version version = selectedVersion();
        if (version == null || version.getRelease() == null) {
            return;
        }
        record.setEnabled(false);
        new SwingWorker<String, Void>() {
            @Override
            protected String doInBackground() {
                return version.getRelease().record();
            }

            @Override
            protected void done() {
                record.setEnabled(true);
                String text;
                try {
                    text = get();
                } catch (Exception failed) {
                    text = null;
                }
                if (text == null) {
                    status.setText(version.getName() + " recorded nothing of itself: it was "
                            + "released before 1.155.0, or not by OntoBoard.");
                    return;
                }
                javax.swing.JTextArea area = new javax.swing.JTextArea(text);
                area.setEditable(false);
                area.setCaretPosition(0);
                area.setFont(new java.awt.Font(java.awt.Font.MONOSPACED, java.awt.Font.PLAIN, 12));
                JScrollPane scroll = new JScrollPane(area);
                scroll.setPreferredSize(new Dimension(760, 480));
                JOptionPane.showMessageDialog(dialog, scroll, "Release record of "
                        + version.getName(), JOptionPane.PLAIN_MESSAGE);
            }
        }.execute();
    }

    /**
     * "Fetch the whole history from GitHub": asks github.com which releases there are, says how
     * many History does not have, from where and how much, and downloads them only on the
     * person's word - each time, never remembered - with its progress and a Stop; then reads the
     * history again (1.155.0, asked by the user).
     */
    private void fetchFromGitHub(final JDialog dialog, final JButton fetch,
            final String repository, final String id, final File editFile,
            final File projectRoot) {
        fetch.setEnabled(false);
        status.setText("Asking github.com which releases of " + repository + " there are...");
        new SwingWorker<de.fizkarlsruhe.ise.ontoboard.odk.GitHubReleases.Listed, Void>() {
            @Override
            protected de.fizkarlsruhe.ise.ontoboard.odk.GitHubReleases.Listed doInBackground()
                    throws Exception {
                return de.fizkarlsruhe.ise.ontoboard.odk.GitHubReleases.listing(repository, id,
                        gitHub.get());
            }

            @Override
            protected void done() {
                try {
                    whenDone();
                } finally {
                    settled.accept("github");
                }
            }

            private void whenDone() {
                if (closed) {
                    return;
                }
                de.fizkarlsruhe.ise.ontoboard.odk.GitHubReleases.Listed there;
                List<de.fizkarlsruhe.ise.ontoboard.odk.GitHubReleases.Asset> listed;
                try {
                    there = get();
                    listed = there.assets();
                } catch (Exception failed) {
                    Throwable cause = failed.getCause() != null ? failed.getCause() : failed;
                    status.setText("Could not ask github.com: " + cause.getMessage()
                            + ". Nothing was downloaded.");
                    fetch.setEnabled(true);
                    return;
                }
                // A6 (1.156.0): the same answer says which releases keep their files there.
                tagsWithFiles = tagsOf(listed);
                java.util.Set<String> have = new java.util.HashSet<String>();
                for (ReleaseHistory.Version version : versions) {
                    have.add(version.getName());
                }
                List<de.fizkarlsruhe.ise.ontoboard.odk.GitHubReleases.Asset> missing =
                        new ArrayList<de.fizkarlsruhe.ise.ontoboard.odk.GitHubReleases.Asset>();
                long bytes = 0;
                StringBuilder named = new StringBuilder();
                for (de.fizkarlsruhe.ise.ontoboard.odk.GitHubReleases.Asset asset : listed) {
                    if (!have.contains(asset.version())) {
                        missing.add(asset);
                        bytes += Math.max(0, asset.size());
                        named.append(named.length() == 0 ? "" : ", ").append(asset.tag());
                    }
                }
                if (missing.isEmpty()) {
                    status.setText(nothingToFetch(repository, id, there.releases(),
                            listed.size()));
                    fetch.setEnabled(true);
                    return;
                }
                String question = "github.com/" + repository + " has " + missing.size()
                        + (missing.size() == 1 ? " release" : " releases") + " whose " + id
                        + " file History does not have: " + named + " - "
                        + String.format(java.util.Locale.ROOT, "%.1f MB", bytes / 1e6)
                        + " in all.\n\nDownload " + (missing.size() == 1 ? "it" : "them")
                        + " into " + de.fizkarlsruhe.ise.ontoboard.odk.GitHubReleases
                                .cacheFolder().getAbsolutePath()
                        + "? They are read for History only - nothing in the project changes. "
                        + "OntoBoard asks again the next time.";
                int answer = JOptionPane.showConfirmDialog(dialog, ReleaseAction.wrapped(question),
                        "Fetch the history from GitHub", JOptionPane.OK_CANCEL_OPTION,
                        JOptionPane.QUESTION_MESSAGE);
                if (answer != JOptionPane.OK_OPTION) {
                    status.setText("Nothing was downloaded.");
                    fetch.setEnabled(true);
                    return;
                }
                download(fetch, repository, id, missing, editFile, projectRoot);
            }
        }.execute();
    }

    /** Downloads what the person agreed to, with its progress, and Stop on the same button. */
    private void download(final JButton fetch, final String repository, final String id,
            final List<de.fizkarlsruhe.ise.ontoboard.odk.GitHubReleases.Asset> missing,
            final File editFile, final File projectRoot) {
        final java.util.concurrent.atomic.AtomicBoolean stopped =
                new java.util.concurrent.atomic.AtomicBoolean();
        final String label = fetch.getText();
        final java.awt.event.ActionListener[] listeners = fetch.getActionListeners();
        for (java.awt.event.ActionListener listener : listeners) {
            fetch.removeActionListener(listener);
        }
        final java.awt.event.ActionListener stop = e -> {
            stopped.set(true);
            fetch.setEnabled(false);
        };
        fetch.setText("Stop");
        fetch.addActionListener(stop);
        fetch.setEnabled(true);
        new SwingWorker<Integer, String>() {
            @Override
            protected Integer doInBackground() throws Exception {
                int done = 0;
                for (int at = 0; at < missing.size() && !stopped.get() && !closed; at++) {
                    final de.fizkarlsruhe.ise.ontoboard.odk.GitHubReleases.Asset asset =
                            missing.get(at);
                    final String which = asset.tag() + " (" + (at + 1) + " of "
                            + missing.size() + ")";
                    publish("Downloading " + which + "...");
                    de.fizkarlsruhe.ise.ontoboard.odk.GitHubReleases.fetch(asset,
                            de.fizkarlsruhe.ise.ontoboard.odk.GitHubReleases.cached(
                                    de.fizkarlsruhe.ise.ontoboard.odk.GitHubReleases
                                            .cacheFolder(), repository, asset),
                            gitHub.get(),
                            new de.fizkarlsruhe.ise.ontoboard.tools.Download.Progress() {
                                @Override
                                public void bytes(long so, long total) {
                                    publish("Downloading " + which + ": "
                                            + String.format(java.util.Locale.ROOT,
                                                    "%.1f of %.1f MB", so / 1e6,
                                                    Math.max(so, total) / 1e6));
                                }

                                @Override
                                public boolean isCancelled() {
                                    return stopped.get() || closed;
                                }
                            });
                    done++;
                }
                return done;
            }

            @Override
            protected void process(List<String> said) {
                status.setText(said.get(said.size() - 1));
            }

            @Override
            protected void done() {
                fetch.removeActionListener(stop);
                for (java.awt.event.ActionListener listener : listeners) {
                    fetch.addActionListener(listener);
                }
                fetch.setText(label);
                fetch.setEnabled(true);
                int fetched;
                try {
                    fetched = get();
                } catch (Exception failed) {
                    Throwable cause = failed.getCause() != null ? failed.getCause() : failed;
                    fetched = -1;
                    status.setText((stopped.get() ? "Stopped" : "Could not download all of "
                            + "them: " + cause.getMessage()) + ". What was downloaded is read.");
                }
                if (fetched >= 0 && stopped.get()) {
                    status.setText("Stopped after " + fetched + " of " + missing.size()
                            + ". What was downloaded is read.");
                }
                find(id, editFile, projectRoot);
            }
        }.execute();
    }

    private ReleaseHistory.Version selectedVersion() {
        int row = table.getSelectedRow();
        return row < 0 || row >= versions.size() ? null : versions.get(row);
    }

    /** Shows what changed in the chosen version, against the one before it. */
    private void selected() {
        ReleaseHistory.Version version = selectedVersion();
        open.setEnabled(version != null && !version.isWorkingCopy());
        record.setEnabled(version != null && version.getRelease() != null);
        onGitHub.setEnabled(version != null && linkOf(table.getSelectedRow()) != null);
        if (version == null) {
            return;
        }
        if (!THE_ONE_BEFORE.equals(against.getSelectedItem())) {
            against.setSelectedItem(THE_ONE_BEFORE);
            return;
        }
        if (!version.isReadable()) {
            // Shown as such, not as a release of nothing (1.155.0).
            details.setText(html("<p><b>" + escape(version.getName()) + "</b> &middot; "
                    + escape(version.describeChange()) + "</p><p>The releases before and after "
                    + "it are compared with each other.</p>"));
            changes.show(new ArrayList<String[]>());
            return;
        }
        int row = versions.indexOf(version);
        ReleaseHistory.Version before = row + 1 < versions.size() ? versions.get(row + 1) : null;
        while (before != null && !before.isReadable()) {
            int at = versions.indexOf(before);
            before = at + 1 < versions.size() ? versions.get(at + 1) : null;
        }
        showChange(before, version, version.getSincePrevious(), version.getPropertiesAdded(),
                version.getPropertiesRemoved(), version.getIndividualsAdded(),
                version.getIndividualsRemoved());
    }

    /** Compares the chosen version with another one picked from the list. */
    private void compareChosen() {
        final ReleaseHistory.Version version = selectedVersion();
        Object choice = against.getSelectedItem();
        if (version == null || choice == null) {
            return;
        }
        if (THE_ONE_BEFORE.equals(choice)) {
            selected();
            return;
        }
        ReleaseHistory.Version other = null;
        for (ReleaseHistory.Version candidate : versions) {
            if (candidate.getName().equals(choice)) {
                other = candidate;
            }
        }
        if (other == null || other == version) {
            details.setText(html("<p>Choose a different version to compare with.</p>"));
            changes.show(new ArrayList<String[]>());
            return;
        }
        // Earlier against later, whichever way round they were picked: the comparison is
        // asymmetric, and backwards it reports everything added as removed.
        final ReleaseHistory.Version earlier =
                versions.indexOf(other) > versions.indexOf(version) ? other : version;
        final ReleaseHistory.Version later = earlier == other ? version : other;
        status.setText("Comparing " + earlier.getName() + " with " + later.getName() + "...");
        new SwingWorker<ReleaseHistory.Version, Void>() {
            @Override
            protected ReleaseHistory.Version doInBackground() throws Exception {
                return ReleaseHistory.compare(earlier, later, workingCopy, workingCopyFile);
            }

            @Override
            protected void done() {
                try {
                    ReleaseHistory.Version compared = get();
                    showChange(earlier, later, compared.getSincePrevious(),
                            compared.getPropertiesAdded(), compared.getPropertiesRemoved(),
                            compared.getIndividualsAdded(), compared.getIndividualsRemoved());
                    status.setText("Compared " + earlier.getName() + " with "
                            + later.getName() + (compared.getReasoning() == null ? "."
                                    : ": " + compared.getReasoning() + "."));
                } catch (Exception failed) {
                    status.setText("Could not compare them: " + failed.getMessage());
                }
            }
        }.execute();
    }

    private void showChange(ReleaseHistory.Version before, ReleaseHistory.Version after,
            ReleaseDiff diff, List<String> propertiesAdded, List<String> propertiesRemoved,
            List<String> individualsAdded, List<String> individualsRemoved) {
        ReleaseHistory.Counts counts = after.getCounts();
        StringBuilder text = new StringBuilder();
        text.append("<p><b>").append(escape(after.getName())).append("</b>")
                .append(after.getVersionInfo().isEmpty() || after.isWorkingCopy() ? ""
                        : " &middot; version label " + escape(after.getVersionInfo()))
                .append(" &middot; ").append(countsLine(counts))
                .append(counts.getObsolete() == 0 ? "" : ", " + counts.getObsolete() + " obsolete")
                .append("</p>");
        List<String[]> rows = new ArrayList<String[]>();
        if ((before == null || diff == null) && nothingToCompare(after)) {
            text.append("<p>").append(NOTHING_TO_COMPARE).append(listed != null
                    && listed.isGitUnanswered() ? ". Git did not say which tags hold releases,"
                    : ". None of the releases found could be read,")
                    .append(" so what the working copy holds is shown, not what changed.</p>");
        } else if (before == null || diff == null) {
            text.append("<p>The first release: everything in it is new.</p>");
        } else {
            text.append("<p>Since <b>").append(escape(before.getName())).append("</b>: ");
            boolean any = false;
            for (ReleaseDiff.Change change : ReleaseDiff.Change.values()) {
                int count = diff.count(change);
                if (count > 0) {
                    text.append(any ? ", " : "").append(count).append(' ')
                            .append(change.getLabel().toLowerCase(java.util.Locale.ROOT));
                    any = true;
                }
            }
            text.append(any ? " (classes)" : "no class changed").append(". ");
            text.append(signed(propertiesAdded.size(), propertiesRemoved.size(), "properties"))
                    .append(signed(individualsAdded.size(), individualsRemoved.size(),
                            "individuals"));
            text.append(axiomsLine(before.getCounts(), counts)).append("</p>");
            if (diff.count(ReleaseDiff.Change.REMOVED) > 0) {
                text.append("<p style='color:#B06C00'><b>")
                        .append(diff.count(ReleaseDiff.Change.REMOVED))
                        .append(" class(es) were removed rather than made obsolete.</b> "
                                + "Anything that imported them now refers to nothing. Making a "
                                + "term obsolete keeps it, marked deprecated, and tells its "
                                + "users what to use instead.</p>");
            }
            for (ReleaseDiff.TermChange change : diff.getChanges()) {
                rows.add(new String[] {change.getChange().getLabel(),
                    ReleaseDiff.shortForm(change.getIri()), change.getBefore(),
                    change.getAfter()});
            }
            addRows(rows, "Property added", propertiesAdded);
            addRows(rows, "Property removed", propertiesRemoved);
            addRows(rows, "Individual added", individualsAdded);
            addRows(rows, "Individual removed", individualsRemoved);
        }
        details.setText(html(text.toString()));
        details.setCaretPosition(0);
        changes.show(rows);
    }

    /**
     * Whether this is the working copy with no release read to compare it with (M38): git did not
     * answer about the tags, or the releases listed could none of them be read.
     */
    private boolean nothingToCompare(ReleaseHistory.Version version) {
        if (!version.isWorkingCopy() || !version.isReadable()
                || version.getSincePrevious() != null) {
            return false;
        }
        if (listed != null && listed.isGitUnanswered()) {
            return true;
        }
        for (ReleaseHistory.Version other : versions) {
            if (other != version && other.isReadable()) {
                return false;
            }
        }
        return versions.size() > 1;
    }

    /**
     * What a version holds, in words: "69 classes, 29 properties, 55 individuals, 273 logical
     * axioms, imports included" - counted as its record and Compare count it, the SWRL rules said
     * apart when there are any (D9, 1.156.0).
     */
    static String countsLine(ReleaseHistory.Counts counts) {
        return counted(counts.getClasses(), "class", "classes") + ", "
                + counted(counts.getProperties(), "property", "properties") + ", "
                + counted(counts.getIndividuals(), "individual", "individuals") + ", "
                + counted(counts.getLogicalAxioms(), "logical axiom", "logical axioms")
                + ", imports included"
                + (counts.getRules() == 0 ? "" : ", and " + counted(counts.getRules(),
                        "SWRL rule", "SWRL rules"));
    }

    /** "Logical axioms, imports included: 172 &rarr; 273." (D9, 1.156.0). */
    static String axiomsLine(ReleaseHistory.Counts before, ReleaseHistory.Counts after) {
        return "Logical axioms, imports included: " + before.getLogicalAxioms() + " &rarr; "
                + after.getLogicalAxioms() + ".";
    }

    private static String counted(int count, String one, String many) {
        return count + " " + (count == 1 ? one : many);
    }

    private static String signed(int added, int removed, String what) {
        if (added == 0 && removed == 0) {
            return "";
        }
        return what.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + what.substring(1) + ": "
                + (added == 0 ? "" : "+" + added) + (added > 0 && removed > 0 ? " " : "")
                + (removed == 0 ? "" : "-" + removed) + ". ";
    }

    private static void addRows(List<String[]> rows, String change, List<String> iris) {
        for (String iri : iris) {
            rows.add(new String[] {change, ReleaseHistory.shortForm(iri), "", ""});
        }
    }

    /**
     * Opens the chosen release in a Protege window of its own: its folder's file, or - for a
     * release that is only a git tag - a read-only copy of what the tag holds, written outside
     * the project ({@link ReleaseHistory.Entry#openable}).
     */
    private void openSelected() {
        ReleaseHistory.Version version = selectedVersion();
        if (version == null || version.isWorkingCopy()) {
            return;
        }
        File file;
        try {
            file = version.getRelease() != null ? version.getRelease().openable()
                    : version.getFile();
        } catch (java.io.IOException cannotCopy) {
            status.setText("Could not open " + version.getName() + ": " + cannotCopy.getMessage());
            return;
        }
        if (file == null) {
            return;
        }
        boolean copy = version.getRelease() != null && version.getRelease().file() == null;
        try {
            org.protege.editor.core.ProtegeManager protege =
                    org.protege.editor.core.ProtegeManager.getInstance();
            org.protege.editor.core.editorkit.EditorKitFactoryPlugin owl = null;
            for (org.protege.editor.core.editorkit.EditorKitFactoryPlugin plugin
                    : protege.getEditorKitFactoryPlugins()) {
                if (owl == null || String.valueOf(plugin.getId()).contains("OWL")) {
                    owl = plugin;
                }
            }
            if (owl == null || !protege.loadAndSetupEditorKitFromURI(owl, file.toURI())) {
                status.setText("Protege did not open " + file.getName() + ".");
                return;
            }
            status.setText(copy
                    ? "Opened " + version.getName() + " in a new window, from a read-only copy "
                            + "of the git tag " + version.getRelease().tag() + " in "
                            + file.getParent() + " - not a file of the project."
                    : "Opened " + version.getName() + " in a new window.");
        } catch (Exception cannotOpen) {
            status.setText("Could not open " + version.getName() + ": "
                    + cannotOpen.getMessage());
        }
    }

    /**
     * Where a release is on GitHub: the files as its tag holds them, or its folder under
     * {@code releases/} where the release is a folder only; null without a repository there, or
     * for what is open, which no release is.
     *
     * @param repository {@code owner/name}
     */
    static String gitHubLink(String repository, String tag, String folderName) {
        if (repository == null || (tag == null && folderName == null)) {
            return null;
        }
        return tag != null ? linkFor(repository, tag, false)
                : "https://github.com/" + repository + "/tree/HEAD/releases/"
                        + pathSegment(folderName);
    }

    /**
     * Where a tagged release is on GitHub (A6, 1.156.0): its release page where GitHub keeps its
     * files, else the files as its tag holds them; null without a repository or a tag.
     */
    static String linkFor(String repository, String tag, boolean releaseHasAssets) {
        if (repository == null || tag == null) {
            return null;
        }
        return "https://github.com/" + repository
                + (releaseHasAssets ? "/releases/tag/" : "/tree/") + pathSegment(tag);
    }

    /**
     * Whether a point is on the text the version column draws in this row (A6, 1.156.0): the
     * rest of the cell is a click on the row, which selects it.
     */
    static boolean onTheText(JTable table, int row, java.awt.Point at) {
        if (row < 0 || row >= table.getRowCount()) {
            return false;
        }
        Component drawn = table.prepareRenderer(table.getCellRenderer(row, 0), row, 0);
        java.awt.Rectangle cell = table.getCellRect(row, 0, false);
        java.awt.Insets insets = drawn instanceof javax.swing.JComponent
                ? ((javax.swing.JComponent) drawn).getInsets() : new java.awt.Insets(0, 0, 0, 0);
        int text = Math.max(0, drawn.getPreferredSize().width - insets.left - insets.right);
        return new java.awt.Rectangle(cell.x + insets.left, cell.y,
                Math.min(text, Math.max(0, cell.width - insets.left)), cell.height).contains(at);
    }

    /**
     * A click on a version's text opens it on GitHub, once (A6, 1.156.0): Swing tells a
     * double-click as a click and then a click of count two, and the browser opened twice.
     */
    static final class VersionClicks extends java.awt.event.MouseAdapter {
        private final JTable table;
        private final java.util.function.IntFunction<String> linkOf;
        private final java.util.function.Consumer<String> browse;

        VersionClicks(JTable table, java.util.function.IntFunction<String> linkOf,
                java.util.function.Consumer<String> browse) {
            this.table = table;
            this.linkOf = linkOf;
            this.browse = browse;
        }

        @Override
        public void mouseClicked(java.awt.event.MouseEvent click) {
            java.awt.Point at = click.getPoint();
            int row = table.rowAtPoint(at);
            if (click.getButton() != java.awt.event.MouseEvent.BUTTON1
                    || click.getClickCount() != 1 || table.columnAtPoint(at) != 0
                    || !onTheText(table, row, at)) {
                return;
            }
            String link = linkOf.apply(row);
            if (link != null) {
                browse.accept(link);
            }
        }
    }

    /** A tag or a folder's name as one segment of a link's path. */
    private static String pathSegment(String text) {
        StringBuilder written = new StringBuilder();
        for (byte b : text.getBytes(java.nio.charset.StandardCharsets.UTF_8)) {
            char c = (char) (b & 0xff);
            if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')
                    || c == '.' || c == '-' || c == '_' || c == '~') {
                written.append(c);
            } else {
                written.append('%').append(String.format("%02X", b & 0xff));
            }
        }
        return written.toString();
    }

    /** The link of the release in this row, or null. */
    private String linkOf(int row) {
        if (row < 0 || row >= versions.size()) {
            return null;
        }
        ReleaseHistory.Entry release = versions.get(row).getRelease();
        if (release == null) {
            return null;
        }
        if (release.tag() != null) {
            return linkFor(repository, release.tag(),
                    tagsWithFiles != null && tagsWithFiles.contains(release.tag()));
        }
        return gitHubLink(repository, null,
                release.folder() == null ? null : release.folder().getName());
    }

    /**
     * Opens a release on GitHub (A6, 1.156.0). At the first opening in a window, asks
     * api.github.com once which releases keep their files there - ODK v1.6.1 keeps release files
     * out of git, so the tag's tree has none of them - in the background, on the person's click
     * as every other question to GitHub here is. Offline, or on any error, the tag's tree.
     */
    private void openOnGitHub(final String link) {
        if (tagsWithFiles != null || repository == null || historyId == null) {
            browse(withFiles(link));
            return;
        }
        if (askingGitHub) {
            return;
        }
        askingGitHub = true;
        final String asked = repository;
        final String id = historyId;
        status.setText("Asking github.com which releases of " + asked + " keep their files...");
        new SwingWorker<java.util.Set<String>, Void>() {
            @Override
            protected java.util.Set<String> doInBackground() throws Exception {
                return tagsOf(de.fizkarlsruhe.ise.ontoboard.odk.GitHubReleases.list(asked, id,
                        gitHub.get()));
            }

            @Override
            protected void done() {
                askingGitHub = false;
                try {
                    tagsWithFiles = get();
                } catch (Exception offline) {
                    tagsWithFiles = java.util.Collections.<String>emptySet();
                }
                browse(withFiles(link));
                table.repaint();
            }
        }.execute();
    }

    /** The tags of these releases' files on GitHub. */
    private static java.util.Set<String> tagsOf(
            List<de.fizkarlsruhe.ise.ontoboard.odk.GitHubReleases.Asset> listed) {
        java.util.Set<String> tags = new java.util.HashSet<String>();
        for (de.fizkarlsruhe.ise.ontoboard.odk.GitHubReleases.Asset asset : listed) {
            tags.add(asset.tag());
        }
        return tags;
    }

    /** The link at its release's page, where GitHub is known to keep the release's files. */
    private String withFiles(String link) {
        if (tagsWithFiles != null) {
            for (String tag : tagsWithFiles) {
                if (link.equals(linkFor(repository, tag, false))) {
                    return linkFor(repository, tag, true);
                }
            }
        }
        return link;
    }

    private void browse(String link) {
        try {
            java.awt.Desktop.getDesktop().browse(new java.net.URI(link));
            status.setText("Opened " + link);
        } catch (Exception cannotOpen) {
            status.setText("Could not open the browser for " + link + ": "
                    + cannotOpen.getMessage());
        }
    }

    /** The version, as a link where the release is on GitHub. */
    private final class VersionLink extends javax.swing.table.DefaultTableCellRenderer {
        private static final long serialVersionUID = 1L;

        @Override
        public Component getTableCellRendererComponent(JTable owner, Object value,
                boolean isSelected, boolean hasFocus, int row, int column) {
            // DefaultTableCellRenderer keeps a colour set on it for every cell after: the
            // table's own is put back first, so only a link is blue.
            setForeground(null);
            super.getTableCellRendererComponent(owner, value, isSelected, hasFocus, row, column);
            String link = linkOf(owner.convertRowIndexToModel(row));
            if (link == null) {
                setToolTipText(null);
                return this;
            }
            setText("<html><u>" + escape(String.valueOf(value)) + "</u></html>");
            if (!isSelected) {
                setForeground(new java.awt.Color(0x0B, 0x57, 0xD0));
            }
            setToolTipText("Open it on GitHub: " + link);
            return this;
        }
    }

    private static String html(String body) {
        return "<html><body style='font-family:sans-serif;font-size:11px'>" + body
                + "</body></html>";
    }

    private static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    /** The versions, newest first. */
    private final class VersionsModel extends AbstractTableModel {
        private static final long serialVersionUID = 1L;
        private final String[] columns = {"Version", "Terms", "Classes", "Properties",
            "Individuals", "Logical axioms, imports included", "Obsolete",
            "What changed since the one before"};

        @Override
        public int getRowCount() {
            return versions.size();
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
        public Object getValueAt(int row, int column) {
            ReleaseHistory.Version version = versions.get(row);
            ReleaseHistory.Counts counts = version.getCounts();
            switch (column) {
                case 0:
                    return version.getName();
                case 1:
                    return counts.getTerms();
                case 2:
                    return counts.getClasses();
                case 3:
                    return counts.getProperties();
                case 4:
                    return counts.getIndividuals();
                case 5:
                    return counts.getLogicalAxioms();
                case 6:
                    return counts.getObsolete();
                default:
                    return nothingToCompare(version) ? NOTHING_TO_COMPARE
                            : version.describeChange();
            }
        }
    }

    /** One row per change, for whichever comparison is showing. */
    private static final class ChangesModel extends AbstractTableModel {
        private static final long serialVersionUID = 1L;
        private final String[] columns = {"Change", "Term", "Was", "Now"};
        private List<String[]> rows = new ArrayList<String[]>();

        void show(List<String[]> shown) {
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
        public Object getValueAt(int row, int column) {
            return rows.get(row)[column];
        }
    }

    /** The number of terms, with a bar behind it as long as the version is large. */
    private final class TermsBar extends DefaultTableCellRenderer {
        private static final long serialVersionUID = 1L;
        private double share;

        @Override
        public Component getTableCellRendererComponent(JTable owner, Object value,
                boolean isSelected, boolean hasFocus, int row, int column) {
            super.getTableCellRendererComponent(owner, value, isSelected, hasFocus, row, column);
            int most = 1;
            for (ReleaseHistory.Version version : versions) {
                most = Math.max(most, version.getCounts().getTerms());
            }
            share = value instanceof Integer ? (Integer) value / (double) most : 0;
            return this;
        }

        @Override
        protected void paintComponent(Graphics g) {
            g.setColor(BAR);
            g.fillRect(2, 4, (int) Math.round((getWidth() - 4) * share), getHeight() - 8);
            super.paintComponent(g);
        }

        @Override
        public boolean isOpaque() {
            return false;
        }
    }
}

package de.fizkarlsruhe.ise.ontoboard.menu;

import de.fizkarlsruhe.ise.ontoboard.Counted;
import de.fizkarlsruhe.ise.ontoboard.assistant.session.Questions;
import de.fizkarlsruhe.ise.ontoboard.odk.ProjectScripts;
import de.fizkarlsruhe.ise.ontoboard.odk.ScriptArguments;
import de.fizkarlsruhe.ise.ontoboard.odk.ScriptRun;
import de.fizkarlsruhe.ise.ontoboard.odk.ScriptText;
import de.fizkarlsruhe.ise.ontoboard.proc.ProcessRunner;
import de.fizkarlsruhe.ise.ontoboard.proc.ProcessTree;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.io.File;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import javax.swing.AbstractButton;
import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.JToggleButton;
import javax.swing.ListCellRenderer;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.UIManager;

/**
 * OntoBoard &gt; Project &gt; Project scripts... (1.157.0, F5): the project's scripts in one
 * window, in place of the drop-down that only ran one.
 * <ul>
 *   <li>On the left, the scripts, each with its name and what it is for (N41).</li>
 *   <li>On the right, what the selected one is for, its text - read-only until <i>Edit</i>, then
 *       <i>Save</i> or <i>Revert</i> (N42) - and the arguments to <i>Run</i> it with.</li>
 *   <li>Under them, a run's output as it comes, and the status; <i>New script...</i> makes one
 *       from a template (N43), and <i>Why scripts?</i> says what scripts are for (N45).</li>
 * </ul>
 *
 * <p>The window holds the parts and their rules. What it cannot do alone - run a script, and ask
 * the person something - comes through {@link Actions}, so the tests drive it without dialogs.
 */
final class ProjectScriptsWindow {

    /** The opening size, or the screen's usable size when that is smaller (N40). */
    static final Dimension OPENING = new Dimension(1280, 800);

    /** More than a script: a file this large - a jar, a data file - is not read into the window. */
    static final long LARGEST = 1024L * 1024L;

    /** The lines of a run's output the window keeps: the last ones (N44). */
    static final int KEPT = 4000;

    /** How wide the question before a run is: on a 1,024 screen, with its icon and buttons. */
    private static final int CONSENT_WIDTH = 560;

    /** The grey of what a script is for, under its name in the list. */
    private static final Color QUIET = new Color(0x5F, 0x6B, 0x76);

    /** The background of a script's text while it is read-only. */
    private static final Color READ_ONLY = new Color(0xF6, 0xF7, 0xF9);

    /** What a person chooses on leaving a script with unsaved edits. */
    enum Unsaved {
        SAVE, DISCARD, CANCEL
    }

    /** What the window asks of the action that opened it. */
    interface Actions {
        /**
         * Where the script would run, and the command (N44). It runs programs to find out, so
         * the window asks it off the event thread.
         */
        ScriptRun.Prepared prepare(ProjectScripts.Script script, List<String> arguments);

        /** Shows the command, and waits for a yes: nothing runs without one. */
        boolean agree(String title, JComponent consent);

        /**
         * Runs the agreed command, each line told to {@code output} as it comes and stopped by
         * {@code stop}; then Protege reads again what it has open of the files the run wrote.
         * Off the event thread.
         */
        Ran run(ScriptRun.Plan plan, ProcessRunner.Sink output, ProcessRunner.Cancellation stop)
                throws IOException;

        /** Asks whether to stop the script that runs, to close the window. */
        boolean stopToClose(String name);

        /** Asks what to do with the unsaved edits to the script of this name. */
        Unsaved unsaved(String name);

        /**
         * Asks for a new script's name.
         *
         * @param problem what was wrong with the name given last, or null the first time
         * @return the name, or null when the person cancelled
         */
        String newName(String problem);

        /** Tells the person something they need to read, such as a save that did not happen. */
        void tell(String title, String message);

        /** Closes the window: its edits are saved or discarded by then. */
        void close();

        /** The assistant, asked about a run that failed (N13); null where there is none. */
        ResultDialog.Asking assistant();

        /** The keys taken out of what the assistant is asked: every one OntoBoard knows. */
        Collection<String> keys();
    }

    /** How a run ended, and what Protege read again after it (N44). */
    static final class Ran {
        private final ProcessRunner.Outcome outcome;
        private final String readAgain;
        private final List<String> notRead;

        Ran(ProcessRunner.Outcome outcome, String readAgain, List<String> notRead) {
            this.outcome = outcome;
            this.readAgain = readAgain;
            this.notRead = notRead == null ? Collections.<String>emptyList() : notRead;
        }

        ProcessRunner.Outcome outcome() {
            return outcome;
        }

        /** What Protege read again of the files the run wrote, in a sentence; null for nothing. */
        String readAgain() {
            return readAgain;
        }

        /** Each file it could not read again, and why. */
        List<String> notRead() {
            return notRead;
        }
    }

    private final File ontologyDirectory;
    /** The scripts folder, or null when there is no project around the ontology. */
    private final File folder;
    /** The folder as the person reads it: from the project's root, else the whole path. */
    private final String where;
    private final Actions actions;

    private final DefaultListModel<ProjectScripts.Script> scripts =
            new DefaultListModel<ProjectScripts.Script>();
    private final JList<ProjectScripts.Script> list;
    private final JTextArea about = note(4, 30);
    private final JTextArea text = code();
    private final JTextArea output = code();
    private final JTextArea why = note(4, 40);
    private final JScrollPane whyPane;
    private final JTextField arguments = new JTextField();
    private final JLabel status = new JLabel(" ");
    private final JButton edit = new JButton("Edit");
    private final JButton save = new JButton("Save");
    private final JButton revert = new JButton("Revert");
    private final JButton run = new JButton("Run");
    private final JButton stop = new JButton("Stop");
    private final JButton newScript = new JButton("New script...");
    private final JToggleButton whyButton = new JToggleButton("Why scripts?");
    /** After a run that failed, beside what the status line says of it (N13). */
    private final JButton ask = new JButton(ResultDialog.ASK);
    private final JButton close = new JButton("Close");
    private final JPanel content = new JPanel(new BorderLayout(0, 8));

    /** The script shown, or null when there is none. */
    private ProjectScripts.Script shown;
    /** Its text as read from the file, or null when it could not be read or is too large. */
    private ScriptText read;
    private boolean editing;
    /** Set while the window changes the selection itself, so that is not taken as a choice. */
    private boolean selecting;

    /** From Run until the run ends: one script runs at a time. */
    private boolean busy;
    /** The run going on, which Stop cancels; null when none is. */
    private ProcessRunner.Cancellation running;
    private boolean stopRequested;
    private String runName;
    /** The command the run going on, or the last one, ran. */
    private String runCommand;
    /** The last run, as a result for the assistant, when it failed; else null (N13). */
    private OperationResult failure;
    private long startedAt;
    /** Lines from the run's thread, not yet in the output: at most the last {@link #KEPT}. */
    private final ArrayDeque<String> pending = new ArrayDeque<String>();
    private long pendingLost;
    /** The lines the output shows, and how many earlier ones it does not. */
    private final ArrayDeque<String> kept = new ArrayDeque<String>();
    private long dropped;
    /** Every 100 ms while a script runs: its lines onto the output, and the time. */
    private final Timer ticker = new Timer(100, event -> tick());
    /** Set when the window is closed: what a run's threads hand back is not shown. */
    private boolean closed;

    ProjectScriptsWindow(File ontologyDirectory, Actions actions) {
        this.ontologyDirectory = ontologyDirectory;
        this.actions = actions;
        this.folder = ProjectScripts.directoryFor(ontologyDirectory);
        this.where = shownPath(folder, ontologyDirectory);

        list = new JList<ProjectScripts.Script>(scripts) {
            private static final long serialVersionUID = 1L;

            /** As wide as its pane: what a script is for is cut to fit, never scrolled to. */
            @Override
            public boolean getScrollableTracksViewportWidth() {
                return true;
            }
        };
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setCellRenderer(new Row());
        list.addListSelectionListener(event -> {
            if (event.getValueIsAdjusting() || selecting) {
                return;
            }
            ProjectScripts.Script chosen = list.getSelectedValue();
            if (sameScript(chosen, shown)) {
                return;
            }
            if (!leaveEdits()) {
                select(shown == null ? null : shown.getName());
                return;
            }
            show(chosen);
        });

        why.setText(whyText(where, ownMakefile(ontologyDirectory)));
        why.setOpaque(true);
        why.setBackground(new Color(0xF2, 0xF5, 0xF8));
        why.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
        whyPane = new JScrollPane(why, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        whyPane.setVisible(false);

        text.setTabSize(4);
        output.setEditable(false);
        arguments.setToolTipText("Passed to the script as arguments. Quote anything with a space "
                + "in it.");
        edit.setToolTipText("Edit the script here. Save writes it back as it was read.");
        save.setToolTipText("Write the edit to the file, in its own encoding and line endings");
        revert.setToolTipText("Leave the edit, and read the file again");
        newScript.setToolTipText("A new script, from a template with the header that says what "
                + "it is for");
        whyButton.setToolTipText("What scripts are for, and where else a step can go");
        // S3 (1.160.0): what Stop ends, as this Java can tell it.
        stop.setToolTipText(ProcessTree.system().seesChildren()
                ? "Kill the script that runs, and the programs it started. It may have changed "
                        + "the project by then."
                : "Kill the script that runs. Programs it started may go on: Java 8 on Windows "
                        + "cannot tell which they are. It may have changed the project by then.");

        edit.addActionListener(event -> startEditing());
        save.addActionListener(event -> saveIt());
        revert.addActionListener(event -> {
            String name = shown.getName();
            show(shown);
            say("Read " + name + " again from the file.");
        });
        run.addActionListener(event -> runIt());
        stop.addActionListener(event -> {
            if (running != null) {
                stopRequested = true;
                running.cancel();
                buttons();
                say("Stopping " + runName + "...");
            }
        });
        newScript.addActionListener(event -> newScript());
        whyButton.addActionListener(event -> showWhy(!whyPane.isVisible()));
        ask.setToolTipText("Ask the assistant what went wrong and how to fix it, with the "
                + "command and the output's last lines as a chip");
        ask.setVisible(false);
        ask.addActionListener(event -> askAboutTheRun());
        close.addActionListener(event -> {
            if (running != null) {
                if (!actions.stopToClose(runName)) {
                    return;
                }
                stopRequested = true;
                running.cancel();
            }
            if (leaveEdits()) {
                closed = true;
                ticker.stop();
                actions.close();
            }
        });

        layOut();
        reload(null);
    }

    // ---------------------------------------------------------------------------------- the parts

    JComponent content() {
        return content;
    }

    AbstractButton closeButton() {
        return close;
    }

    JList<ProjectScripts.Script> list() {
        return list;
    }

    JTextArea about() {
        return about;
    }

    JTextArea text() {
        return text;
    }

    JTextArea output() {
        return output;
    }

    JTextArea why() {
        return why;
    }

    boolean whyShown() {
        return whyPane.isVisible();
    }

    JTextField arguments() {
        return arguments;
    }

    AbstractButton editButton() {
        return edit;
    }

    AbstractButton saveButton() {
        return save;
    }

    AbstractButton revertButton() {
        return revert;
    }

    AbstractButton runButton() {
        return run;
    }

    AbstractButton stopButton() {
        return stop;
    }

    AbstractButton newScriptButton() {
        return newScript;
    }

    AbstractButton whyButton() {
        return whyButton;
    }

    AbstractButton askButton() {
        return ask;
    }

    /** What the status line says. */
    String said() {
        return status.getText();
    }

    // ------------------------------------------------------------------------------- what it does

    /** Lists the folder again, and shows the script of this name, or else the first. */
    private void reload(String name) {
        selecting = true;
        try {
            scripts.clear();
            int at = -1;
            for (ProjectScripts.Script each : ProjectScripts.in(ontologyDirectory)) {
                if (each.getName().equals(name)) {
                    at = scripts.size();
                }
                scripts.addElement(each);
            }
            if (at < 0 && !scripts.isEmpty()) {
                at = 0;
            }
            if (at >= 0) {
                list.setSelectedIndex(at);
                list.ensureIndexIsVisible(at);
            } else {
                list.clearSelection();
            }
        } finally {
            selecting = false;
        }
        if (scripts.isEmpty()) {
            showWhy(true);
            say(folder == null
                    ? "OntoBoard cannot find a project around this ontology: it looks for the "
                            + "scripts two folders up from it, in src/scripts."
                    : "This project has no scripts yet. They go in " + where + ": New script... "
                            + "makes one there.");
        } else {
            say(Counted.of(scripts.size(), "script", "scripts") + " in " + where + ".");
        }
        // After the count: what is wrong with the script shown says more.
        show(list.getSelectedValue());
    }

    /** Shows a script as it is on disk, read-only; null shows that there is none. */
    private void show(ProjectScripts.Script script) {
        shown = script;
        editing = false;
        read = null;
        text.setText("");
        if (script == null) {
            about.setText(folder == null ? ""
                    : "No scripts yet. A script goes in " + where + "; New script... makes one "
                            + "there from a template, with the comment that says what it is for.");
        } else {
            about.setText(describe(script));
            if (script.getFile().length() > LARGEST) {
                say(script.getName() + " is larger than 1 MB, which is more than a script, "
                        + "and is not shown here. Open it in an editor.");
            } else {
                try {
                    read = ScriptText.read(script.getFile());
                    text.setText(read.text());
                } catch (IOException cannotRead) {
                    say("Cannot read " + script.getName() + ": " + cannotRead.getMessage());
                }
            }
        }
        about.setCaretPosition(0);
        text.setCaretPosition(0);
        buttons();
    }

    /** What a script is for, and what runs it - or why nothing here does. */
    private static String describe(ProjectScripts.Script script) {
        StringBuilder said = new StringBuilder(script.about());
        if (script.isRunnable()) {
            said.append("\n\nRuns with ").append(script.getInterpreter()).append('.');
        } else if (!script.odks()) {
            // ODK's own say it in their description already.
            said.append("\n\nRun is off: ").append(script.getWhyNotRunnable());
        }
        return said.toString();
    }

    private void startEditing() {
        editing = true;
        buttons();
        text.requestFocusInWindow();
        say("Editing " + shown.getName() + ": Save writes it, Revert reads the file again.");
    }

    /** Whether there are edits the file does not have. */
    private boolean unsaved() {
        return editing && read != null && !text.getText().equals(read.text());
    }

    /**
     * Writes the edit, as the file was read. Not over a file that changed on disk: that is said,
     * and the edit stays, to be copied from or left with Revert.
     *
     * @return whether it was written
     */
    private boolean saveIt() {
        String name = shown.getName();
        try {
            read = read.save(text.getText());
        } catch (ScriptText.ChangedOnDisk changed) {
            actions.tell("Not saved", changed.getMessage());
            return false;
        } catch (IOException failed) {
            actions.tell("Not saved", "Could not write " + name + ": " + failed.getMessage());
            return false;
        }
        editing = false;
        describedAgain(name);
        buttons();
        say("Saved " + name + ".");
        return true;
    }

    /** The script of this name described again, in its place: its comment may say more now. */
    private void describedAgain(String name) {
        for (ProjectScripts.Script each : ProjectScripts.in(ontologyDirectory)) {
            if (!each.getName().equals(name)) {
                continue;
            }
            for (int at = 0; at < scripts.size(); at++) {
                if (scripts.get(at).getName().equals(name)) {
                    scripts.set(at, each);
                }
            }
            if (shown != null && shown.getName().equals(name)) {
                shown = each;
                about.setText(describe(each));
                about.setCaretPosition(0);
            }
        }
    }

    /**
     * Whether the script shown may be left: it has no unsaved edits, or they were saved or
     * discarded when asked.
     */
    private boolean leaveEdits() {
        if (!unsaved()) {
            return true;
        }
        switch (actions.unsaved(shown.getName())) {
            case SAVE:
                return saveIt();
            case DISCARD:
                show(shown);
                return true;
            case CANCEL:
            default:
                return false;
        }
    }

    /** Selects the script of this name without taking it as a choice; null selects none. */
    private void select(String name) {
        selecting = true;
        try {
            for (int at = 0; at < scripts.size(); at++) {
                if (scripts.get(at).getName().equals(name)) {
                    list.setSelectedIndex(at);
                    list.ensureIndexIsVisible(at);
                    return;
                }
            }
            list.clearSelection();
        } finally {
            selecting = false;
        }
    }

    /** A new script from the template, opened in Edit; a name that will not do is asked again. */
    private void newScript() {
        if (!leaveEdits()) {
            return;
        }
        String problem = null;
        while (true) {
            String name = actions.newName(problem);
            if (name == null) {
                return;
            }
            name = name.trim();
            problem = ScriptText.nameProblem(folder, name);
            if (problem != null) {
                continue;
            }
            try {
                ScriptText.create(folder, name);
            } catch (IOException failed) {
                actions.tell("Not made", failed.getMessage());
                return;
            }
            reload(name);
            startEditing();
            int header = text.getText().indexOf("What this script does");
            if (header >= 0) {
                text.select(header, text.getText().indexOf('\n', header));
            }
            say("Made " + name + " in " + where + ". Say what it does in the comment at the "
                    + "top, then Save.");
            return;
        }
    }

    /**
     * Run (N44): where it runs is found off the event thread - finding out runs programs, each
     * given a minute - then the command is shown and agreed, then it runs, its output streamed
     * into the window.
     */
    private void runIt() {
        if (shown == null || busy) {
            return;
        }
        final ProjectScripts.Script script = shown;
        final List<String> parsed;
        try {
            parsed = ScriptArguments.parse(arguments.getText());
        } catch (ScriptArguments.Malformed cannotSplit) {
            actions.tell("Check the arguments", cannotSplit.getMessage());
            return;
        }
        busy = true;
        buttons();
        say("Finding where to run " + script.getName() + "...");
        Thread finding = new Thread(() -> {
            ScriptRun.Prepared prepared = null;
            RuntimeException failed = null;
            try {
                prepared = actions.prepare(script, parsed);
            } catch (RuntimeException thrown) {
                failed = thrown;
            }
            final ScriptRun.Prepared found = prepared;
            final RuntimeException broke = failed;
            SwingUtilities.invokeLater(() -> prepared(script, parsed, found, broke));
        }, "ontoboard-script-route");
        finding.setDaemon(true);
        finding.start();
    }

    /** Back on the event thread with where it runs: the command is asked about, then run. */
    private void prepared(ProjectScripts.Script script, List<String> parsed,
            ScriptRun.Prepared prepared, RuntimeException failed) {
        if (closed) {
            return;
        }
        String name = script.getName();
        if (failed != null || prepared == null) {
            busy = false;
            buttons();
            say("Could not find where to run " + name + ": " + (failed == null ? "no answer."
                    : failed.getMessage() != null ? failed.getMessage()
                            : failed.getClass().getSimpleName()));
            return;
        }
        if (prepared.refusal() != null) {
            busy = false;
            buttons();
            say(name + " was not run.");
            actions.tell("Cannot run " + name, prepared.refusal());
            return;
        }
        ScriptRun.Plan plan = prepared.plan();
        if (!actions.agree("Run " + name + "?", consent(name, plan, parsed,
                prepared.imageNote(), ScriptRun.warningFor(script, plan.getRoute())))) {
            busy = false;
            buttons();
            say(name + " was not run.");
            return;
        }
        start(name, plan);
    }

    /** The agreed command, run on a thread of its own, its lines gathered for the window. */
    private void start(String name, final ScriptRun.Plan plan) {
        final ProcessRunner.Cancellation stopping = new ProcessRunner.Cancellation();
        running = stopping;
        stopRequested = false;
        runName = name;
        runCommand = plan.asCommandLine();
        failure = null;
        ask.setVisible(false);
        startedAt = System.currentTimeMillis();
        synchronized (pending) {
            pending.clear();
            pendingLost = 0;
        }
        kept.clear();
        dropped = 0;
        output.setText("");
        buttons();
        tick();
        ticker.start();
        Thread worker = new Thread(() -> {
            Ran ran = null;
            Exception failed = null;
            try {
                ran = actions.run(plan, this::arrived, stopping);
            } catch (IOException | RuntimeException thrown) {
                failed = thrown;
            }
            final Ran done = ran;
            final Exception broke = failed;
            SwingUtilities.invokeLater(() -> ended(done, broke));
        }, "ontoboard-project-script");
        worker.setDaemon(true);
        worker.start();
    }

    /** A line of output, from the run's thread: gathered until the next flush. */
    private void arrived(String line) {
        synchronized (pending) {
            if (pending.size() == KEPT) {
                pending.removeFirst();
                pendingLost++;
            }
            pending.addLast(line);
        }
    }

    /** Every 100 ms while it runs: the lines that came, and the time. */
    private void tick() {
        flush();
        if (running != null) {
            say((stopRequested ? "Stopping " : "Running ") + runName + "... "
                    + time(System.currentTimeMillis() - startedAt));
        }
    }

    /**
     * The lines gathered since the last flush, onto the output: one change to the text however
     * fast they came. The last {@link #KEPT} are kept, after a first line that says how many
     * earlier ones are not shown.
     */
    private void flush() {
        List<String> fresh;
        long lost;
        synchronized (pending) {
            fresh = new ArrayList<String>(pending);
            pending.clear();
            lost = pendingLost;
            pendingLost = 0;
        }
        if (fresh.isEmpty() && lost == 0) {
            return;
        }
        long droppedBefore = dropped;
        dropped += lost;
        kept.addAll(fresh);
        while (kept.size() > KEPT) {
            kept.removeFirst();
            dropped++;
        }
        if (dropped == droppedBefore) {
            StringBuilder more = new StringBuilder();
            for (String line : fresh) {
                more.append(line).append('\n');
            }
            output.append(more.toString());
        } else {
            StringBuilder all = new StringBuilder(Counted.of((int) Math.min(dropped,
                    Integer.MAX_VALUE), "earlier line", "earlier lines"))
                    .append(dropped == 1 ? " is" : " are")
                    .append(" not shown: the window keeps the last ")
                    .append(Counted.of(KEPT, "line", "lines")).append(".\n");
            for (String line : kept) {
                all.append(line).append('\n');
            }
            output.setText(all.toString());
        }
        output.setCaretPosition(output.getDocument().getLength());
    }

    /** The run's end, on the event thread: its last lines, and how it ended, after how long. */
    private void ended(Ran ran, Exception failed) {
        ticker.stop();
        flush();
        String name = runName;
        long millis = System.currentTimeMillis() - startedAt;
        // Seen in Protege: a run under a second read "after 0:00".
        String took = millis < 1000 ? "within a second" : "after " + time(millis);
        running = null;
        stopRequested = false;
        busy = false;
        buttons();
        if (failed instanceof IOException) {
            say("Could not start " + name + ": " + failed.getMessage());
            offer(name);
            return;
        }
        if (failed != null || ran == null) {
            say(name + " failed: " + (failed == null ? "no outcome." : failed.toString()));
            offer(name);
            return;
        }
        ProcessRunner.Outcome outcome = ran.outcome();
        // S3 (1.160.0): a stop and a time that ran out end the script with what it started -
        // and where this run's stop could not tell all of that, it says so in the outcome:
        // Java 8 on Windows, and a shell whose own list of its programs could not be read.
        String left = outcome.whatAStopLeft();
        String said;
        if (outcome.wasCancelled()) {
            said = "Stopped " + name + " " + took
                    + (left.isEmpty() ? ", with the programs it started" : "")
                    + ". It may have changed the project before it was killed." + left;
        } else if (outcome.timedOut()) {
            said = name + " did not finish within " + ScriptRun.TIMEOUT_MINUTES + " minutes and "
                    + "was stopped." + left;
        } else if (outcome.isSuccess()) {
            said = name + " finished with exit code 0 " + took + ".";
        } else {
            said = name + " ended with exit code " + outcome.getExitCode() + " " + took + ".";
        }
        if (ran.readAgain() != null) {
            said += " " + ran.readAgain();
        }
        say(said);
        // Stopped by the person, it is not a failure to explain.
        if (!outcome.isSuccess() && !outcome.wasCancelled()) {
            offer(name);
        }
        if (!ran.notRead().isEmpty() && !closed) {
            actions.tell("Not read again", String.join("\n\n", ran.notRead()));
        }
    }

    /**
     * A run that failed, offered to the assistant (N13), where there is one: Ask the assistant
     * beside the status line, which says how it ended.
     */
    private void offer(String name) {
        if (closed || actions.assistant() == null) {
            return;
        }
        failure = failedRun(name, said(), runCommand, output.getText());
        ask.setEnabled(true);
        ask.setVisible(true);
        content.revalidate();
        content.repaint();
    }

    /** Asks the assistant about the run that failed, once. */
    private void askAboutTheRun() {
        ResultDialog.Asking asking = actions.assistant();
        if (asking == null || failure == null) {
            return;
        }
        ask.setEnabled(false);
        asking.ask(ResultContext.of(failure, actions.keys()),
                Questions.explainResult(asking.prompts()));
    }

    /**
     * A run that failed, as a result for the assistant (N13): how it ended and the command it ran,
     * then the output as the window shows it - of which its chip keeps the last lines.
     */
    static OperationResult failedRun(String name, String ended, String command, String output) {
        OperationResult.Builder run = OperationResult.of("Project script " + name);
        for (String line : output.split("\n")) {
            run.note(line);
        }
        return run.failed(ended)
                .summary(command == null ? ended : ended + "\nThe command: " + command).build();
    }

    /** A time as minutes and seconds: 0:07, 12:30. */
    static String time(long millis) {
        long seconds = Math.max(0, millis) / 1000;
        return (seconds / 60) + ":" + (seconds % 60 < 10 ? "0" : "") + (seconds % 60);
    }

    private void showWhy(boolean visible) {
        whyPane.setVisible(visible);
        whyButton.setSelected(visible);
        content.revalidate();
        content.repaint();
    }

    private void buttons() {
        boolean any = shown != null;
        text.setEditable(editing);
        text.setBackground(editing ? UIManager.getColor("TextArea.background") : READ_ONLY);
        edit.setEnabled(any && read != null && !editing && !busy);
        save.setEnabled(editing);
        revert.setEnabled(editing);
        boolean runnable = any && shown.isRunnable();
        // Run runs the file as it is saved: not while it is being edited (N44).
        run.setEnabled(runnable && !editing && !busy);
        arguments.setEnabled(runnable && !busy);
        run.setToolTipText(!any ? null
                : !runnable ? shown.getWhyNotRunnable()
                : editing ? "Save first: Run runs the file as it is saved."
                : busy ? "One script runs at a time."
                : "Runs it with these arguments. The command is shown before anything runs.");
        stop.setEnabled(running != null && !stopRequested);
        newScript.setEnabled(folder != null && !busy);
    }

    private void say(String said) {
        status.setText(said);
        status.setToolTipText(said);
    }

    // --------------------------------------------------------------------------------- the words

    /**
     * What is asked before a script runs (N44), in the drop-down's words: where it runs; the
     * command and the arguments as understood, in a view that wraps and scrolls, so a long one
     * fits a 1,024 screen; the image's note; anything to do first; and that OntoBoard has not
     * inspected the script, always in sight under them.
     */
    static JComponent consent(String name, ScriptRun.Plan plan, List<String> arguments,
            String imageNote, String warning) {
        JPanel asked = new JPanel(new BorderLayout(0, 8));
        asked.add(new JLabel("<html><b>" + escape(name) + "</b> will run "
                + routeWords(plan.getRoute()) + ".</html>"), BorderLayout.NORTH);
        String shown = plan.asCommandLine();
        if (!arguments.isEmpty()) {
            // Spelled out under the command, because quoting is where a typed argument line goes
            // wrong and the count is the fact that says whether it did. Thirty of them are many
            // lines: they scroll with the command, and what is said under it stays in sight.
            shown += "\n\n" + ScriptArguments.describe(arguments);
        }
        JScrollPane command = ReleaseAction.commandsShown(shown);
        command.setPreferredSize(new Dimension(CONSENT_WIDTH, arguments.isEmpty() ? 96 : 132));
        asked.add(command, BorderLayout.CENTER);
        StringBuilder after = new StringBuilder("<html><body style='width: "
                + (CONSENT_WIDTH - 20) + "px'>");
        if (imageNote != null) {
            after.append(escape(imageNote)).append("<br><br>");
        }
        if (warning != null) {
            after.append("<b>Before you do:</b> ").append(escape(warning)).append("<br><br>");
        }
        after.append("OntoBoard has not inspected this script. It runs with your permissions "
                + "and can change the project.</html>");
        asked.add(new JLabel(after.toString()), BorderLayout.SOUTH);
        return asked;
    }

    /** Where a script runs, in the drop-down's words. */
    static String routeWords(ScriptRun.Route route) {
        switch (route) {
            case IN_CONTAINER:
                return "inside the project's ODK container";
            case NATIVE:
                return "in the native ODK environment";
            case HOST:
            default:
                return "directly on this machine";
        }
    }

    /** For putting text into a label's HTML. */
    private static String escape(String text) {
        return text == null ? ""
                : text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    /** Why scripts? (N45), with the project's own scripts folder and Makefile. */
    static String whyText(String scriptsFolder, String ownMakefile) {
        return "A script is a step the Makefile does not express - a check, a conversion, a "
                + "tidy-up - kept in " + scriptsFolder + ", versioned with the project and run the "
                + "same way by everyone. A step that belongs to the build is better a goal in the "
                + "project's own Makefile, " + ownMakefile + ", which ODK keeps and every build "
                + "runs. OntoBoard runs a script in the project's ODK container when it can, else "
                + "in a native ODK environment, else on this machine, and always shows the "
                + "command first: it has not read the script.";
    }

    /** The project's own Makefile, which ODK keeps: the one {@code *.Makefile} beside the ontology. */
    private static String ownMakefile(File ontologyDirectory) {
        File[] found = ontologyDirectory == null ? null
                : ontologyDirectory.listFiles((directory, name) -> name.endsWith(".Makefile")
                        && !name.startsWith("."));
        return found != null && found.length == 1 ? found[0].getName() : "<id>.Makefile";
    }

    /** The folder from the project's root, with '/' - src/scripts - or its whole path. */
    private static String shownPath(File folder, File ontologyDirectory) {
        if (folder == null) {
            return "src/scripts";
        }
        File src = ontologyDirectory.getAbsoluteFile().getParentFile();
        File root = src == null ? null : src.getParentFile();
        if (root != null) {
            try {
                java.nio.file.Path from = root.getCanonicalFile().toPath();
                java.nio.file.Path to = folder.getCanonicalFile().toPath();
                if (to.startsWith(from)) {
                    return from.relativize(to).toString().replace(File.separatorChar, '/');
                }
            } catch (IOException notResolvable) {
                // The whole path, then.
            }
        }
        return folder.getPath();
    }

    /**
     * The text as it fits this width, cut at a word with "\u2026", with a twentieth of the width
     * to spare. At 150 % Swing draws text a little wider than it measures it, and a label that
     * cut its own text lost the "..." past its edge: "has an English." for "has an English...".
     * A width not known yet keeps the whole text.
     */
    static String fitted(String text, java.awt.FontMetrics metrics, int width) {
        int room = width - width / 20 - 2;
        if (width <= 0 || metrics.stringWidth(text) <= room) {
            return text;
        }
        String cut = text;
        while (!cut.isEmpty()) {
            int space = cut.lastIndexOf(' ');
            cut = space > 0 ? cut.substring(0, space) : cut.substring(0, cut.length() - 1);
            String shown = cut.replaceAll("[\\s,;:.\u2026-]+$", "") + "\u2026";
            if (metrics.stringWidth(shown) <= room) {
                return shown;
            }
        }
        return "\u2026";
    }

    private static boolean sameScript(ProjectScripts.Script one, ProjectScripts.Script other) {
        return one == null ? other == null
                : other != null && one.getFile().equals(other.getFile());
    }

    // --------------------------------------------------------------------------------- the layout

    private void layOut() {
        JPanel left = new JPanel(new BorderLayout(0, 4));
        JLabel heading = new JLabel("Scripts in " + where);
        heading.setToolTipText(folder == null ? null : folder.getPath());
        left.add(heading, BorderLayout.NORTH);
        left.add(new JScrollPane(list), BorderLayout.CENTER);
        left.add(row(FlowLayout.LEFT, newScript), BorderLayout.SOUTH);
        left.setPreferredSize(new Dimension(300, 300));
        left.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 4));
        left.setMinimumSize(new Dimension(160, 0));

        JScrollPane aboutPane = new JScrollPane(about, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        aboutPane.setBorder(BorderFactory.createEmptyBorder());
        aboutPane.setOpaque(false);
        aboutPane.getViewport().setOpaque(false);
        JScrollPane textPane = new JScrollPane(text);
        // Its own size, not the script's: a long script would push the output out of sight.
        textPane.setPreferredSize(new Dimension(500, 300));
        JPanel argumentsRow = new JPanel(new BorderLayout(6, 0));
        argumentsRow.add(new JLabel("Arguments"), BorderLayout.WEST);
        argumentsRow.add(arguments, BorderLayout.CENTER);
        argumentsRow.add(row(FlowLayout.RIGHT, run, stop), BorderLayout.EAST);
        JPanel underText = new JPanel(new BorderLayout(0, 6));
        underText.add(row(FlowLayout.LEFT, edit, save, revert), BorderLayout.NORTH);
        underText.add(argumentsRow, BorderLayout.SOUTH);
        JPanel right = new JPanel(new BorderLayout(0, 6));
        right.add(aboutPane, BorderLayout.NORTH);
        right.add(textPane, BorderLayout.CENTER);
        right.add(underText, BorderLayout.SOUTH);
        right.setMinimumSize(new Dimension(300, 0));
        right.setBorder(BorderFactory.createEmptyBorder(0, 6, 0, 0));

        JSplitPane sides = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, left, right);
        sides.setBorder(BorderFactory.createEmptyBorder());
        sides.setResizeWeight(0);

        JScrollPane outputPane = new JScrollPane(output);
        outputPane.setPreferredSize(new Dimension(500, 160));
        JPanel below = new JPanel(new BorderLayout(0, 4));
        below.add(new JLabel("Output"), BorderLayout.NORTH);
        below.add(outputPane, BorderLayout.CENTER);
        JPanel statusRow = new JPanel(new BorderLayout(8, 0));
        statusRow.add(status, BorderLayout.CENTER);
        statusRow.add(ask, BorderLayout.EAST);
        below.add(statusRow, BorderLayout.SOUTH);
        below.setMinimumSize(new Dimension(0, 140));
        below.setBorder(BorderFactory.createEmptyBorder(4, 0, 0, 0));

        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, sides, below) {
            private static final long serialVersionUID = 1L;
            /** The height the divider was last placed for: 0 before it has one. */
            private int placedFor;
            private boolean placing;
            /** Drawn, or its divider moved by a drag or by code: it is placed no more. */
            private boolean settled;

            {
                addPropertyChangeListener(DIVIDER_LOCATION_PROPERTY, event -> {
                    if (!placing) {
                        settled = true;
                    }
                });
            }

            /**
             * Until it is drawn, the script's side gets about two thirds of each height it is
             * laid out at, and the output the rest. From the parts' own sizes the output came
             * out taller than the script's text. A window system may make the window smaller
             * after its first layout and before it is drawn, as macOS's did, and a divider set
             * before the split pane is drawn stays where it is: placed for the first height
             * alone, it left the output 69 px of 640 (S9, 1.160.0). Once drawn, or moved,
             * resizing shares by the weight below.
             */
            @Override
            public void doLayout() {
                int height = getHeight();
                if (!settled && height > 0 && height != placedFor) {
                    placedFor = height;
                    placing = true;
                    try {
                        setDividerLocation((int) Math.round(height * 0.62));
                    } finally {
                        placing = false;
                    }
                }
                super.doLayout();
            }

            @Override
            public void paint(java.awt.Graphics g) {
                settled = true;
                super.paint(g);
            }
        };
        split.setBorder(BorderFactory.createEmptyBorder());
        split.setResizeWeight(0.7);

        JPanel buttons = new JPanel(new BorderLayout());
        buttons.add(row(FlowLayout.LEFT, whyButton), BorderLayout.WEST);
        buttons.add(row(FlowLayout.RIGHT, close), BorderLayout.EAST);

        content.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
        content.add(whyPane, BorderLayout.NORTH);
        content.add(split, BorderLayout.CENTER);
        content.add(buttons, BorderLayout.SOUTH);
    }

    private static JPanel row(int align, AbstractButton... buttons) {
        JPanel row = new JPanel(new FlowLayout(align, 6, 0));
        for (AbstractButton button : buttons) {
            row.add(button);
        }
        return row;
    }

    /** A note: wrapped by words, read-only, as tall as these rows and as wide as its pane. */
    private static JTextArea note(int rows, int columns) {
        JTextArea area = new JTextArea(rows, columns);
        area.setEditable(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setOpaque(false);
        Font label = UIManager.getFont("Label.font");
        if (label != null) {
            area.setFont(label.deriveFont(Font.PLAIN));
        }
        return area;
    }

    /** A script's text, or its output: monospaced, at the size of the rest. */
    private static JTextArea code() {
        JTextArea area = new JTextArea();
        Font label = UIManager.getFont("Label.font");
        area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, label == null ? 12 : label.getSize()));
        return area;
    }

    /** A script's row: its name, and under it what it is for, cut to the list's width. */
    private static final class Row extends JPanel
            implements ListCellRenderer<ProjectScripts.Script> {
        private static final long serialVersionUID = 1L;
        private final JLabel name = new JLabel();
        private final JLabel purpose = new JLabel();

        Row() {
            super(new BorderLayout(0, 1));
            setBorder(BorderFactory.createEmptyBorder(4, 6, 4, 6));
            name.setFont(name.getFont().deriveFont(Font.BOLD));
            purpose.setFont(purpose.getFont().deriveFont(Font.PLAIN));
            add(name, BorderLayout.NORTH);
            add(purpose, BorderLayout.CENTER);
        }

        @Override
        public Component getListCellRendererComponent(
                JList<? extends ProjectScripts.Script> list, ProjectScripts.Script script,
                int index, boolean selected, boolean focused) {
            int width = list.getWidth() - getInsets().left - getInsets().right;
            name.setText(fitted(script.getName(), name.getFontMetrics(name.getFont()), width));
            purpose.setText(fitted(script.purpose(), purpose.getFontMetrics(purpose.getFont()),
                    width));
            setToolTipText(script.purpose());
            setOpaque(true);
            setBackground(selected ? list.getSelectionBackground() : list.getBackground());
            name.setForeground(selected ? list.getSelectionForeground() : list.getForeground());
            purpose.setForeground(selected ? list.getSelectionForeground() : QUIET);
            return this;
        }
    }
}

package de.fizkarlsruhe.ise.ontoboard.menu;

import de.fizkarlsruhe.ise.ontoboard.odk.FileStamps;
import de.fizkarlsruhe.ise.ontoboard.odk.ProjectScripts;
import de.fizkarlsruhe.ise.ontoboard.odk.ScriptRun;
import de.fizkarlsruhe.ise.ontoboard.odk.Toolchain;
import de.fizkarlsruhe.ise.ontoboard.proc.ProcessRunner;
import java.awt.Dialog;
import java.awt.Dimension;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.File;
import java.io.IOException;
import java.util.Collections;
import java.util.List;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import javax.swing.WindowConstants;
import org.semanticweb.owlapi.model.OWLOntology;

/**
 * OntoBoard &gt; Project &gt; Project scripts... (1.157.0, F5): the window with the project's
 * scripts - {@link ProjectScriptsWindow} - in place of the drop-down that only ran one.
 *
 * <p>Asked for directly: "it should be possible that users have scripts and it should be run
 * everything inside the protege". ODK puts its scripts in {@code src/scripts}, and a project adds
 * its own there.
 *
 * <p><b>The command is shown before it runs.</b> This is the only place in the plugin that runs
 * code somebody else wrote and OntoBoard has not inspected, so the consent is explicit: the
 * route, the exact argv and any warning are on screen, and nothing starts until the person agrees
 * to that particular command. The plugin already shows the command for a build; here it is not
 * a courtesy.
 *
 * <p>A script runs in the window (N44): where it runs is found off the event thread, its output
 * streams in, Stop kills it, and Protege then reads again what it has open of the files it wrote,
 * as after Build.
 */
public class ProjectScriptsAction extends OntoBoardAction {

    private static final long serialVersionUID = 1L;

    /** The window open, and the folder it is for: opening it again brings it to the front. */
    private JDialog dialog;
    private File openFor;

    @Override
    protected String operationName() {
        return "Project scripts";
    }

    /** It opens a window, on the event thread. */
    @Override
    protected boolean runsInBackground() {
        return false;
    }

    @Override
    protected OperationResult run(OWLOntology ontology) {
        File file = fileOf(ontology);
        File ontologyDirectory = file == null ? null : file.getAbsoluteFile().getParentFile();
        if (ontologyDirectory == null) {
            JOptionPane.showMessageDialog(getOWLWorkspace(), "This ontology is not saved to a "
                    + "file, so OntoBoard cannot find a project around it.", "No project",
                    JOptionPane.INFORMATION_MESSAGE);
            return null;
        }
        if (dialog != null && dialog.isDisplayable() && ontologyDirectory.equals(openFor)) {
            dialog.toFront();
            return null;
        }
        open(ontologyDirectory);
        return null;
    }

    private void open(final File ontologyDirectory) {
        final JDialog opened = new JDialog(SwingUtilities.getWindowAncestor(getOWLWorkspace()),
                "Project scripts", Dialog.ModalityType.MODELESS);
        final ProjectScriptsWindow window = new ProjectScriptsWindow(ontologyDirectory,
                new ProjectScriptsWindow.Actions() {
                    @Override
                    public ScriptRun.Prepared prepare(ProjectScripts.Script script,
                            List<String> arguments) {
                        return ScriptRun.prepare(script, ontologyDirectory, arguments,
                                Toolchain.activationScript(Toolchain.nativeEnvironment()),
                                ProcessRunner.real());
                    }

                    @Override
                    public boolean agree(String title, JComponent consent) {
                        return JOptionPane.showConfirmDialog(opened, consent, title,
                                JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE)
                                == JOptionPane.OK_OPTION;
                    }

                    @Override
                    public ProjectScriptsWindow.Ran run(ScriptRun.Plan plan,
                            ProcessRunner.Sink output, ProcessRunner.Cancellation stop)
                            throws IOException {
                        // What Protege has open, as it is before the script runs: what the
                        // script rewrites of it is read again afterwards, as after Build.
                        return ran(plan.getCommand(), ontologyDirectory, output, stop,
                                ProcessRunner.real(), stampsOfWhatIsOpen(), protegeReadsAgain());
                    }

                    @Override
                    public boolean stopToClose(String name) {
                        return JOptionPane.showConfirmDialog(opened, name + " is still running. "
                                + "Stop it, and close the window?", "Stop " + name + "?",
                                JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE)
                                == JOptionPane.YES_OPTION;
                    }

                    @Override
                    public ProjectScriptsWindow.Unsaved unsaved(String name) {
                        Object[] options = {"Save", "Discard", "Cancel"};
                        int chosen = JOptionPane.showOptionDialog(opened, name + " has edits "
                                + "that are not saved.", "Unsaved edits",
                                JOptionPane.YES_NO_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE,
                                null, options, options[0]);
                        return chosen == 0 ? ProjectScriptsWindow.Unsaved.SAVE
                                : chosen == 1 ? ProjectScriptsWindow.Unsaved.DISCARD
                                        : ProjectScriptsWindow.Unsaved.CANCEL;
                    }

                    @Override
                    public String newName(String problem) {
                        return JOptionPane.showInputDialog(opened, (problem == null ? ""
                                : problem + "\n\n") + "The new script's name, with its ending: "
                                + ".py for Python, .sh or none for the shell.", "New script",
                                JOptionPane.QUESTION_MESSAGE);
                    }

                    @Override
                    public void tell(String title, String message) {
                        JOptionPane.showMessageDialog(opened, message, title,
                                JOptionPane.WARNING_MESSAGE);
                    }

                    @Override
                    public void close() {
                        opened.dispose();
                    }

                    @Override
                    public ResultDialog.Asking assistant() {
                        return ResultDialog.asker(getOWLWorkspace());
                    }

                    @Override
                    public java.util.Collection<String> keys() {
                        return ResultContext.knownKeys();
                    }
                });
        // Closing the window as Close does: a run and unsaved edits are asked about first.
        opened.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        opened.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent event) {
                window.closeButton().doClick();
            }
        });
        DialogKeys.escapePresses(opened.getRootPane(), window.closeButton());
        opened.setContentPane(window.content());
        opened.setSize(openingSize());
        opened.setLocationRelativeTo(getOWLWorkspace());
        // M34 (1.160.0): as tall as the usable screen and centred on the workspace, its bottom
        // - Close with it - ran under the taskbar.
        Windows.keepInside(opened, getOWLWorkspace());
        dialog = opened;
        openFor = ontologyDirectory;
        opened.setVisible(true);
    }

    /** The window's opening size, or the screen's usable size when that is smaller (N40). */
    private static Dimension openingSize() {
        Rectangle usable = GraphicsEnvironment.getLocalGraphicsEnvironment()
                .getMaximumWindowBounds();
        return new Dimension(Math.min(ProjectScriptsWindow.OPENING.width, usable.width),
                Math.min(ProjectScriptsWindow.OPENING.height, usable.height));
    }

    /**
     * A project script's run (N44): the agreed command, each line to {@code output} as it comes,
     * stopped by {@code stop}; then Protege reads again what it has open of the files the run
     * wrote, as after Build. Off the event thread.
     *
     * @param before  what Protege had open, stamped before the run
     * @param protege what reads those files again
     */
    static ProjectScriptsWindow.Ran ran(List<String> command, File workingDirectory,
            ProcessRunner.Sink output, ProcessRunner.Cancellation stop,
            ProcessRunner.Runner runner, FileStamps before, ReadsAgain protege)
            throws IOException {
        ProcessRunner.Outcome outcome;
        ProcessRunner.cancelWith(stop);
        try {
            outcome = runner.run(workingDirectory, command, ScriptRun.TIMEOUT_MINUTES, output);
        } finally {
            ProcessRunner.stopCancelling();
        }
        List<File> written = before.now().writtenSince(before);
        if (written.isEmpty()) {
            return new ProjectScriptsWindow.Ran(outcome, null, Collections.<String>emptyList());
        }
        WhatARunWrote.Done done = protege.readAgain(written);
        return new ProjectScriptsWindow.Ran(outcome, done.said(), done.notRead());
    }
}

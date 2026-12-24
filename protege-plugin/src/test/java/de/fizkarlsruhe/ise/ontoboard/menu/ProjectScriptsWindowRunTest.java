package de.fizkarlsruhe.ise.ontoboard.menu;

import static de.fizkarlsruhe.ise.ontoboard.menu.FindTermsWindowTest.onTheEventThread;
import static de.fizkarlsruhe.ise.ontoboard.menu.ProjectScriptsWindowTest.Recorded.textOf;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.assistant.context.ContextItem;
import de.fizkarlsruhe.ise.ontoboard.assistant.session.Questions;
import de.fizkarlsruhe.ise.ontoboard.odk.OdkContainer;
import de.fizkarlsruhe.ise.ontoboard.odk.ProjectScripts;
import de.fizkarlsruhe.ise.ontoboard.odk.ScriptArguments;
import de.fizkarlsruhe.ise.ontoboard.odk.ScriptRun;
import de.fizkarlsruhe.ise.ontoboard.proc.ProcessRunner;
import java.awt.Dimension;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.AbstractButton;
import javax.swing.JComponent;
import javax.swing.JOptionPane;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Run, in the Project scripts window (1.157.0, F5, N44): the route found off the event thread,
 * the command shown and agreed before anything runs - in the drop-down's words, and on a 1,024
 * screen - the output streamed into the window and its last 4,000 lines kept, the exit code and
 * the time, Stop, and Run off where it cannot run the file as it is saved. With runs made in the
 * test; ProjectScriptsActionTest runs a real one.
 */
class ProjectScriptsWindowRunTest {

    @TempDir
    Path project;

    private File ontologyDirectory;
    private File scripts;
    private final ProjectScriptsWindowTest.Recorded actions =
            new ProjectScriptsWindowTest.Recorded();

    @BeforeEach
    void aProjectWithAScript() throws Exception {
        ontologyDirectory = project.resolve("src").resolve("ontology").toFile();
        scripts = project.resolve("src").resolve("scripts").toFile();
        assertTrue(ontologyDirectory.mkdirs() && scripts.mkdirs());
        script("hello.sh", "#!/bin/sh\n# Says hello.\necho hello\n");
    }

    @Test
    void nothingRunsUntilTheCommandIsAgreed() throws Exception {
        actions.agreeing = false;
        ProjectScriptsWindow window = opened();
        click(window.runButton());
        waitFor(() -> window.said().contains("hello.sh was not run"), "the run turned down");
        assertEquals(1, actions.consents.size(), "the command was shown");
        assertEquals(0, actions.runs.get(), "and nothing ran");

        actions.agreeing = true;
        click(window.runButton());
        waitFor(() -> window.said().contains("exit code 0"), "the run agreed to");
        assertEquals(1, actions.runs.get());
    }

    /** The consent is the drop-down's, in its words; the route's words for each route. */
    @Test
    void theConsentSaysWhatItAlwaysSaid() throws Exception {
        ProjectScriptsWindow window = opened();
        onTheEventThread(() -> {
            window.arguments().setText("one 'two words'");
            return null;
        });
        click(window.runButton());
        waitFor(() -> window.said().contains("exit code 0"), "the run");
        String asked = actions.consents.get(0);
        assertTrue(asked.startsWith("Run hello.sh?\n"), asked);
        assertTrue(asked.contains("<b>hello.sh</b> will run directly on this machine."), asked);
        assertTrue(asked.contains(ScriptArguments.describe(Arrays.asList("one", "two words"))),
                asked);
        assertTrue(asked.contains("OntoBoard has not inspected this script. It runs with your "
                + "permissions and can change the project."), asked);

        ProjectScripts.Script hello = ProjectScripts.in(ontologyDirectory).get(0);
        // Canonical, as the command names it: GitHub's Windows runner gives the temporary folder
        // by its short name (C:\Users\RUNNER~1\...), which getAbsolutePath keeps (PR #46).
        String file = new File(scripts, "hello.sh").getCanonicalPath();
        assertTrue(asked.contains(file), "the command, with the script: " + asked);
        onTheEventThread(() -> {
            String inside = textOf(ProjectScriptsWindow.consent("hello.sh",
                    inTheContainer(hello, Collections.<String>emptyList()),
                    Collections.<String>emptyList(), "The image is not the project's own.",
                    "hello.sh has Windows line endings."));
            assertTrue(inside.contains("will run inside the project's ODK container."), inside);
            assertTrue(inside.contains("The image is not the project's own."), inside);
            assertTrue(inside.contains("<b>Before you do:</b> hello.sh has Windows line endings."),
                    inside);
            String nativeOdk = textOf(ProjectScriptsWindow.consent("hello.sh",
                    ScriptRun.planFor(hello, ontologyDirectory, null,
                            new File(project.toFile(), "activate"), false),
                    Collections.<String>emptyList(), null, null));
            assertTrue(nativeOdk.contains("will run in the native ODK environment."), nativeOdk);
            return null;
        });
    }

    /** A long container command, many arguments, a note and a warning: on a 1,024 x 768 screen. */
    @Test
    void theConsentFitsA1024Screen() throws Exception {
        ProjectScripts.Script hello = ProjectScripts.in(ontologyDirectory).get(0);
        List<String> many = new ArrayList<String>();
        for (int at = 0; at < 30; at++) {
            many.add("/work/src/ontology/imports/an-import-with-a-long-name-" + at + "_import.owl");
        }
        StringBuilder note = new StringBuilder();
        for (int at = 0; at < 8; at++) {
            note.append("The project asks for ODK v1.6.1, and this machine has another image. ");
        }
        onTheEventThread(() -> {
            JComponent consent = ProjectScriptsWindow.consent("hello.sh",
                    inTheContainer(hello, many), many, note.toString(),
                    "hello.sh has Windows line endings. A shell inside the container will report "
                            + "\"cannot execute: required file not found\".");
            Dimension size = new JOptionPane(consent, JOptionPane.WARNING_MESSAGE,
                    JOptionPane.OK_CANCEL_OPTION).getPreferredSize();
            assertTrue(size.width <= 980, "the question is " + size.width + " px wide");
            assertTrue(size.height <= 700, "the question is " + size.height + " px tall");
            return null;
        });
    }

    /** Lines are in the window while the script still runs. */
    @Test
    void theOutputStreamsIntoTheWindow() throws Exception {
        CountDownLatch seen = new CountDownLatch(1);
        actions.running = (plan, output, stop) -> {
            output.line("first line");
            assertTrue(seen.await(15, TimeUnit.SECONDS), "the first line was not seen");
            output.line("second line");
            return new ProcessRunner.Outcome(0, Collections.<String>emptyList(), false);
        };
        ProjectScriptsWindow window = opened();
        click(window.runButton());
        waitFor(() -> window.output().getText().contains("first line"), "the first line");
        assertTrue(said(window).startsWith("Running hello.sh..."), said(window));
        seen.countDown();
        waitFor(() -> window.said().contains("exit code 0"), "the end of the run");
        assertTrue(window.output().getText().contains("first line\nsecond line"),
                window.output().getText());
    }

    /** A flood: the last 4,000 lines, and how many came before them. */
    @Test
    void aFloodKeepsTheLastLines() throws Exception {
        actions.running = (plan, output, stop) -> {
            for (int line = 1; line <= 10000; line++) {
                output.line("line " + line);
            }
            return new ProcessRunner.Outcome(0, Collections.<String>emptyList(), false);
        };
        ProjectScriptsWindow window = opened();
        click(window.runButton());
        waitFor(() -> window.said().contains("exit code 0"), "the end of the run");
        String[] lines = onTheEventThread(() -> window.output().getText()).split("\n");
        assertEquals(4001, lines.length);
        assertTrue(lines[0].contains("6,000 earlier lines are not shown"), lines[0]);
        assertEquals("line 6001", lines[1]);
        assertEquals("line 10000", lines[4000]);
    }

    /**
     * A flood that lasts: 2,000 lines at a time, each batch in the output before the next comes.
     * The output then cuts its own lines to the last 4,000; a flood between two flushes is cut
     * before it gets there. The run waits until the output ends with the batch's last line, not
     * a quarter of a second: on a slow event thread the batches met between two flushes, and the
     * output's own cut went untested (1.159.0, Task 2's sweep).
     */
    @Test
    void aFloodThatLastsKeepsTheLastLinesToo() throws Exception {
        AtomicReference<ProjectScriptsWindow> shown = new AtomicReference<ProjectScriptsWindow>();
        actions.running = (plan, output, stop) -> {
            for (int line = 1; line <= 10000; line++) {
                output.line("line " + line);
                if (line % 2000 == 0) {
                    untilTheOutputEndsWith(shown.get(), "line " + line);
                }
            }
            return new ProcessRunner.Outcome(0, Collections.<String>emptyList(), false);
        };
        ProjectScriptsWindow window = opened();
        shown.set(window);
        click(window.runButton());
        waitFor(() -> window.said().contains("exit code 0") || window.said().contains(" failed: "),
                "the end of the run");
        assertTrue(said(window).contains("exit code 0"), said(window));
        String[] lines = onTheEventThread(() -> window.output().getText()).split("\n");
        assertEquals(4001, lines.length);
        assertTrue(lines[0].contains("6,000 earlier lines are not shown"), lines[0]);
        assertEquals("line 6001", lines[1]);
        assertEquals("line 10000", lines[4000]);
    }

    /**
     * The time while it runs, then the exit code and how long it took. The run lasts until the
     * time has been seen, and a second more: a run of a fixed 1.1 seconds could end before a slow
     * event thread had shown the time (1.159.0, Task 2's sweep).
     */
    @Test
    void theStatusSaysTheExitCodeAndTheTime() throws Exception {
        CountDownLatch seen = new CountDownLatch(1);
        actions.running = (plan, output, stop) -> {
            assertTrue(seen.await(15, TimeUnit.SECONDS), "the time was not seen");
            Thread.sleep(1100);
            return new ProcessRunner.Outcome(3, Collections.singletonList("it broke"), false);
        };
        ProjectScriptsWindow window = opened();
        click(window.runButton());
        waitFor(() -> window.said().matches("Running hello\\.sh\\.\\.\\. \\d+:\\d\\d"),
                "the time while it runs");
        seen.countDown();
        waitFor(() -> window.said().contains("exit code 3"), "the end of the run");
        assertTrue(said(window).matches("hello\\.sh ended with exit code 3 after \\d+:\\d\\d\\."),
                said(window));
    }

    /** Seen in Protege: a run under a second read "after 0:00". */
    @Test
    void aRunUnderASecondSaysSo() throws Exception {
        ProjectScriptsWindow window = opened();
        click(window.runButton());
        waitFor(() -> window.said().contains("exit code 0"), "the run");
        assertEquals("hello.sh finished with exit code 0 within a second.", said(window));
    }

    @Test
    void stopEndsTheRun() throws Exception {
        actions.running = ProjectScriptsWindowRunTest::untilStopped;
        ProjectScriptsWindow window = opened();
        assertFalse(onTheEventThread(() -> window.stopButton().isEnabled()));
        click(window.runButton());
        waitFor(() -> window.stopButton().isEnabled(), "Stop");
        click(window.stopButton());
        waitFor(() -> window.said().startsWith("Stopped hello.sh "), "the run stopped");
        assertFalse(onTheEventThread(() -> window.stopButton().isEnabled()));
        assertTrue(onTheEventThread(() -> window.runButton().isEnabled()));

        // S3 (1.160.0): the words say what Stop ended - the script with what it started, as
        // this run's stop left nothing to add.
        String stopped = said(window);
        assertTrue(stopped.matches("Stopped hello\\.sh (within a second|after \\d+:\\d\\d), "
                + "with the programs it started\\. It may have changed the project before it "
                + "was killed\\."), stopped);
        // And the button says what this Java can tell, before any run.
        boolean sees = de.fizkarlsruhe.ise.ontoboard.proc.ProcessTree.system().seesChildren();
        String tip = onTheEventThread(() -> window.stopButton().getToolTipText());
        assertTrue(sees ? tip.contains("and the programs it started")
                : tip.contains("Programs it started may go on"), tip);
    }

    /** What a test's stop says it could not end. */
    private static final String LEFT =
            " Programs it started may still run: a test's tree could not tell.";

    /**
     * S3 on Windows (1.160.0): where the stop could not tell all that the script had started,
     * the words say so, and no longer that its programs ended with it. Seen in Protégé on
     * 2026-12-22: "with the programs it started", and the script's sleep still running.
     */
    @Test
    void aStopThatCouldNotEndAllSaysSo() throws Exception {
        actions.running = (plan, output, stop) -> untilStopped(plan, output, stop).leaving(LEFT);
        ProjectScriptsWindow window = opened();
        click(window.runButton());
        waitFor(() -> window.stopButton().isEnabled(), "Stop");
        click(window.stopButton());
        waitFor(() -> window.said().startsWith("Stopped hello.sh "), "the run stopped");

        String stopped = said(window);
        assertTrue(stopped.matches("Stopped hello\\.sh (within a second|after \\d+:\\d\\d)\\. "
                + "It may have changed the project before it was killed\\. Programs it started "
                + "may still run: a test's tree could not tell\\."), stopped);
    }

    /** A time that ran out ends the script as a stop does, and says the same of what it left. */
    @Test
    void aTimeThatRanOutSaysWhatItLeft() throws Exception {
        actions.running = (plan, output, stop) -> new ProcessRunner.Outcome(-1,
                Collections.<String>emptyList(), true).leaving(LEFT);
        ProjectScriptsWindow window = opened();
        click(window.runButton());
        waitFor(() -> window.said().contains("did not finish within"), "the run");

        assertEquals("hello.sh did not finish within " + ScriptRun.TIMEOUT_MINUTES
                + " minutes and was stopped." + LEFT, said(window));
    }

    /** And nothing more where the time's stop ended all that the script had started. */
    @Test
    void aTimeThatRanOutAndEndedAllSaysNoMore() throws Exception {
        actions.running = (plan, output, stop) -> new ProcessRunner.Outcome(-1,
                Collections.<String>emptyList(), true);
        ProjectScriptsWindow window = opened();
        click(window.runButton());
        waitFor(() -> window.said().contains("did not finish within"), "the run");

        assertEquals("hello.sh did not finish within " + ScriptRun.TIMEOUT_MINUTES
                + " minutes and was stopped.", said(window));
    }

    /** Closing the window while a script runs asks, and stops it. */
    @Test
    void closingWhileItRunsAsksToStopIt() throws Exception {
        AtomicReference<ProcessRunner.Cancellation> stopped =
                new AtomicReference<ProcessRunner.Cancellation>();
        actions.running = (plan, output, stop) -> {
            stopped.set(stop);
            return untilStopped(plan, output, stop);
        };
        ProjectScriptsWindow window = opened();
        click(window.runButton());
        waitFor(() -> window.stopButton().isEnabled() && stopped.get() != null, "the run");
        actions.stopping = false;
        click(window.closeButton());
        assertTrue(actions.asked.contains("stop hello.sh"), actions.asked.toString());
        assertEquals(0, actions.closed, "not stopped, so not closed");
        assertFalse(stopped.get().isCancelled());

        actions.stopping = true;
        click(window.closeButton());
        assertEquals(1, actions.closed);
        assertTrue(stopped.get().isCancelled(), "closing stopped it");
    }

    /**
     * run-command.sh is ODK's debugging shell, make's with ODK_DEBUG=yes and not a script to run
     * on its own: Run is off, and a click on it starts nothing. Seen in the turn of the click - a
     * run that starts says "Finding where to run" before the click returns - not looked for 200
     * ms later, by when a late search might not have begun (1.159.0, Task 2's sweep).
     */
    @Test
    void runCommandCannotBeRun() throws Exception {
        script("run-command.sh", "#!/bin/sh\nset -e\n\"$@\"\n");
        ProjectScriptsWindow window = opened();
        String said = onTheEventThread(() -> {
            window.list().setSelectedIndex(1);
            assertEquals("run-command.sh", window.list().getSelectedValue().getName());
            assertFalse(window.runButton().isEnabled());
            assertTrue(window.runButton().getToolTipText().contains("ODK_DEBUG=yes"),
                    window.runButton().getToolTipText());
            window.runButton().doClick();
            return window.said();
        });
        assertFalse(said.contains("Finding where to run"), "the click started a run: " + said);
        assertTrue(actions.preparedOnTheEventThread.isEmpty(), "nothing was looked for");
    }

    @Test
    void unsavedEditsBlockRun() throws Exception {
        ProjectScriptsWindow window = opened();
        onTheEventThread(() -> {
            window.editButton().doClick();
            window.text().setText("#!/bin/sh\necho changed\n");
            assertFalse(window.runButton().isEnabled(), "Run runs the file as it is saved");
            assertTrue(window.runButton().getToolTipText().contains("Save first"),
                    window.runButton().getToolTipText());
            window.saveButton().doClick();
            assertTrue(window.runButton().isEnabled(), "saved, it runs");
            return null;
        });
    }

    @Test
    void theRouteIsFoundOffTheEventThread() throws Exception {
        actions.holdPrepare = new CountDownLatch(1);
        ProjectScriptsWindow window = opened();
        click(window.runButton());
        waitFor(() -> window.said().equals("Finding where to run hello.sh..."), "the search");
        assertFalse(onTheEventThread(() -> window.runButton().isEnabled()),
                "one run at a time");
        actions.holdPrepare.countDown();
        waitFor(() -> window.said().contains("exit code 0"), "the run");
        assertEquals(Collections.singletonList(Boolean.FALSE), actions.preparedOnTheEventThread);
    }

    /** No route: why, and nothing asked or run. */
    @Test
    void aScriptWithNoRouteSaysWhy() throws Exception {
        actions.refusal = "Nothing here can run hello.sh.";
        ProjectScriptsWindow window = opened();
        click(window.runButton());
        waitFor(() -> window.said().contains("hello.sh was not run"), "the refusal");
        assertTrue(actions.told.toString().contains("Cannot run hello.sh: Nothing here can run "
                + "hello.sh."), actions.told.toString());
        assertTrue(actions.consents.isEmpty());
        assertEquals(0, actions.runs.get());
    }

    /**
     * N13 (1.158.0): a run that fails offers "Ask the assistant" in the window - its command and
     * the output's last lines, as a result's chip - once; a run that succeeds offers nothing, nor
     * does a failed one with no assistant to ask.
     */
    @Test
    void aFailedRunOffersAskTheAssistant() throws Exception {
        actions.running = (plan, output, stop) -> {
            for (int line = 1; line <= 300; line++) {
                output.line("step " + line + " of the script, saying what it did then");
            }
            output.line("error: the term list is empty");
            return new ProcessRunner.Outcome(2, Collections.<String>emptyList(), false);
        };
        ProjectScriptsWindow window = opened();
        assertFalse(onTheEventThread(() -> window.askButton().isVisible()),
                "nothing to ask about yet");
        click(window.runButton());
        waitFor(() -> window.said().contains("exit code 2"), "the run");
        assertTrue(onTheEventThread(() -> window.askButton().isVisible()
                && window.askButton().isEnabled()), "the failed run is offered");
        assertEquals("Ask the assistant", onTheEventThread(() -> window.askButton().getText()));
        click(window.askButton());

        assertEquals(1, actions.askedChips.size(), actions.questions.toString());
        List<ContextItem> chips = actions.askedChips.get(0);
        assertEquals(1, chips.size(), chips.toString());
        assertEquals("Result: Project script hello.sh failed", chips.get(0).getTitle());
        String text = chips.get(0).getText();
        assertTrue(text.length() <= ResultContext.CAP, text.length() + " characters");
        assertTrue(text.contains("hello.sh ended with exit code 2"), text);
        assertTrue(text.contains(new File(scripts, "hello.sh").getCanonicalPath()),
                "its command: " + text);
        assertTrue(text.contains("\nerror: the term list is empty\n"),
                "the output's last lines: " + text);
        assertFalse(text.contains("step 1 of the script"), "not its first: " + text);
        assertEquals(Questions.explainResult(), actions.questions.get(0));
        assertFalse(onTheEventThread(() -> window.askButton().isEnabled()), "asked once");

        actions.running = (plan, output, stop) -> new ProcessRunner.Outcome(0,
                Collections.<String>emptyList(), false);
        click(window.runButton());
        waitFor(() -> window.said().contains("exit code 0"), "the second run");
        assertFalse(onTheEventThread(() -> window.askButton().isVisible()),
                "a run that succeeds offers nothing");

        actions.withAssistant = false;
        actions.running = (plan, output, stop) -> new ProcessRunner.Outcome(1,
                Collections.<String>emptyList(), false);
        click(window.runButton());
        waitFor(() -> window.said().contains("exit code 1"), "the third run");
        assertFalse(onTheEventThread(() -> window.askButton().isVisible()),
                "with no assistant to ask, nothing is offered");
    }

    // ------------------------------------------------------------------------------------- helpers

    /** A run that goes on until it is stopped, as a script that waits does. */
    static ProcessRunner.Outcome untilStopped(ScriptRun.Plan plan, ProcessRunner.Sink output,
            ProcessRunner.Cancellation stop) throws InterruptedException {
        long until = System.currentTimeMillis() + 15000;
        while (!stop.isCancelled() && System.currentTimeMillis() < until) {
            Thread.sleep(20);
        }
        return new ProcessRunner.Outcome(-1, Collections.<String>emptyList(), false,
                stop.isCancelled());
    }

    private ScriptRun.Plan inTheContainer(ProjectScripts.Script script, List<String> arguments) {
        ScriptRun.Plan plan = ScriptRun.planFor(script, ontologyDirectory, "docker", null, false,
                arguments, "obolibrary/odkfull:v1.6.1", OdkContainer.Host.unknown(), null);
        assertEquals(ScriptRun.Route.IN_CONTAINER, plan.getRoute());
        return plan;
    }

    private ProjectScriptsWindow opened() throws Exception {
        return onTheEventThread(() -> new ProjectScriptsWindow(ontologyDirectory, actions));
    }

    private void script(String name, String text) throws Exception {
        Files.write(new File(scripts, name).toPath(), text.getBytes(StandardCharsets.UTF_8));
    }

    private static void click(AbstractButton button) throws Exception {
        onTheEventThread(() -> {
            button.doClick();
            return null;
        });
    }

    private static String said(ProjectScriptsWindow window) throws Exception {
        return onTheEventThread(window::said);
    }

    /**
     * From the run's thread: until the window's output ends with {@code last}, for at most 15
     * seconds, after which the run fails and says why.
     */
    private static void untilTheOutputEndsWith(ProjectScriptsWindow window, String last)
            throws Exception {
        long until = System.currentTimeMillis() + 15000;
        while (!onTheEventThread(() -> window.output().getText().endsWith(last + "\n"))) {
            if (System.currentTimeMillis() > until) {
                throw new IllegalStateException(last + " was not in the output after 15 s");
            }
            Thread.sleep(20);
        }
    }

    /** Until the condition holds on the event thread, for at most 15 seconds. */
    private static void waitFor(Callable<Boolean> condition, String what) throws Exception {
        long until = System.currentTimeMillis() + 15000;
        while (!onTheEventThread(condition)) {
            if (System.currentTimeMillis() > until) {
                throw new AssertionError("waited 15 s for " + what);
            }
            Thread.sleep(20);
        }
    }
}

package de.fizkarlsruhe.ise.ontoboard.menu;

import static de.fizkarlsruhe.ise.ontoboard.menu.FindTermsWindowTest.onTheEventThread;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.assistant.context.ContextItem;
import de.fizkarlsruhe.ise.ontoboard.odk.ProjectScripts;
import de.fizkarlsruhe.ise.ontoboard.odk.ScriptRun;
import de.fizkarlsruhe.ise.ontoboard.proc.ProcessRunner;
import java.awt.Component;
import java.awt.Container;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.SwingUtilities;
import javax.swing.text.JTextComponent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * OntoBoard &gt; Project &gt; Project scripts... (1.157.0, F5, N40 N45): the project's scripts,
 * each with what it is for; a script's text, read-only until Edit; Save and Revert; leaving
 * unsaved edits asks; New script... opens the new one in Edit; Why scripts? says what scripts are
 * for; and a project without scripts is told where they go. On a project made in the test.
 */
class ProjectScriptsWindowTest {

    @TempDir
    Path project;

    private File ontologyDirectory;
    private File scripts;
    private final Recorded actions = new Recorded();

    @BeforeEach
    void aProject() {
        ontologyDirectory = project.resolve("src").resolve("ontology").toFile();
        assertTrue(ontologyDirectory.mkdirs());
        scripts = project.resolve("src").resolve("scripts").toFile();
    }

    @Test
    void theScriptsAreListedWithWhatEachIsFor() throws Exception {
        script("run-command.sh", "#!/bin/sh\nset -e\n\"$@\"\n");
        script("tidy.py", "#!/usr/bin/env python3\n# Tidies the term labels. Run it after a "
                + "merge.\n#\n# Usage: tidy.py [file]\nimport sys\n");
        script("plain.sh", "#!/bin/sh\necho plain\n");
        script(".gitkeep", "");
        ProjectScriptsWindow window = opened();
        onTheEventThread(() -> {
            JList<ProjectScripts.Script> list = window.list();
            assertEquals(3, list.getModel().getSize(), "the hidden file is left out");
            assertEquals("plain.sh", list.getModel().getElementAt(0).getName());
            assertTrue(rendered(list, 0).contains("No description yet"), rendered(list, 0));
            assertTrue(rendered(list, 1).contains("ODK's debugging shell"), rendered(list, 1));
            String tidy = rendered(list, 2);
            assertTrue(tidy.contains("tidy.py") && tidy.contains("Tidies the term labels."), tidy);
            assertFalse(tidy.contains("after a merge"), "the list shows the first sentence");

            list.setSelectedIndex(2);
            assertTrue(window.about().getText().contains("Usage: tidy.py [file]"),
                    window.about().getText());
            assertTrue(window.runButton().isEnabled());

            list.setSelectedIndex(1);
            assertTrue(window.about().getText().contains("ODK_DEBUG=yes"),
                    window.about().getText());
            assertFalse(window.runButton().isEnabled(), "ODK's debugging shell is not run alone");
            return null;
        });
    }

    @Test
    void theTextIsReadOnlyUntilEdit() throws Exception {
        String text = "#!/bin/sh\n# Says hello.\necho hello\n";
        script("hello.sh", text);
        ProjectScriptsWindow window = opened();
        onTheEventThread(() -> {
            assertEquals(text, window.text().getText());
            assertFalse(window.text().isEditable());
            assertTrue(window.editButton().isEnabled());
            assertFalse(window.saveButton().isEnabled());
            assertFalse(window.revertButton().isEnabled());

            window.editButton().doClick();
            assertTrue(window.text().isEditable());
            assertFalse(window.editButton().isEnabled());
            assertTrue(window.saveButton().isEnabled());
            assertTrue(window.revertButton().isEnabled());
            return null;
        });
    }

    @Test
    void saveWritesTheEditAndRevertReadsTheFileAgain() throws Exception {
        File hello = script("hello.sh", "#!/bin/sh\n# Says hello.\necho hello\n");
        ProjectScriptsWindow window = opened();
        onTheEventThread(() -> {
            window.editButton().doClick();
            window.text().setText("#!/bin/sh\n# Says goodbye.\necho goodbye\n");
            window.saveButton().doClick();
            assertEquals("#!/bin/sh\n# Says goodbye.\necho goodbye\n", read(hello));
            assertFalse(window.text().isEditable(), "saved, it is read-only again");
            assertTrue(window.said().contains("Saved hello.sh"), window.said());
            assertTrue(window.about().getText().contains("Says goodbye."),
                    "what it is for is read again: " + window.about().getText());

            window.editButton().doClick();
            window.text().setText("#!/bin/sh\necho mine\n");
            Files.write(hello.toPath(), "#!/bin/sh\necho theirs\n".getBytes(
                    StandardCharsets.UTF_8));
            window.saveButton().doClick();
            assertEquals("#!/bin/sh\necho theirs\n", read(hello), "not written over");
            assertTrue(actions.told.toString().contains("changed on disk"),
                    actions.told.toString());
            assertTrue(window.text().isEditable(), "the edit is kept, to copy from");

            window.revertButton().doClick();
            assertEquals("#!/bin/sh\necho theirs\n", window.text().getText());
            assertFalse(window.text().isEditable());
            return null;
        });
    }

    @Test
    void leavingUnsavedEditsAsks() throws Exception {
        File a = script("a.sh", "#!/bin/sh\necho a\n");
        File b = script("b.sh", "#!/bin/sh\necho b\n");
        ProjectScriptsWindow window = opened();
        onTheEventThread(() -> {
            JList<ProjectScripts.Script> list = window.list();
            window.editButton().doClick();
            list.setSelectedIndex(1);
            assertTrue(actions.asked.isEmpty(), "an unchanged text is not an unsaved edit");
            assertEquals("#!/bin/sh\necho b\n", window.text().getText());

            list.setSelectedIndex(0);
            window.editButton().doClick();
            window.text().setText("#!/bin/sh\necho changed\n");
            actions.answers.add(ProjectScriptsWindow.Unsaved.CANCEL);
            list.setSelectedIndex(1);
            assertEquals(1, actions.asked.size(), "asked: " + actions.asked);
            assertEquals("a.sh", actions.asked.get(0));
            assertEquals(0, list.getSelectedIndex(), "cancelled, it stays on a.sh");
            assertEquals("#!/bin/sh\necho changed\n", window.text().getText());

            actions.answers.add(ProjectScriptsWindow.Unsaved.DISCARD);
            list.setSelectedIndex(1);
            assertEquals(1, list.getSelectedIndex());
            assertEquals("#!/bin/sh\necho b\n", window.text().getText());
            assertEquals("#!/bin/sh\necho a\n", read(a), "discarded, a.sh is as it was");

            window.editButton().doClick();
            window.text().setText("#!/bin/sh\necho b, changed\n");
            actions.answers.add(ProjectScriptsWindow.Unsaved.CANCEL);
            window.closeButton().doClick();
            assertEquals(0, actions.closed, "cancelled, the window stays");
            actions.answers.add(ProjectScriptsWindow.Unsaved.SAVE);
            window.closeButton().doClick();
            assertEquals("#!/bin/sh\necho b, changed\n", read(b));
            assertEquals(1, actions.closed);
            return null;
        });
    }

    @Test
    void aNewScriptOpensInEdit() throws Exception {
        ProjectScriptsWindow window = opened();
        actions.names.add("check labels.sh");
        actions.names.add("check-labels.sh");
        onTheEventThread(() -> {
            window.newScriptButton().doClick();
            assertEquals(2, actions.asked.size(), "asked again: " + actions.asked);
            assertTrue(actions.asked.get(1).contains("letters, digits"), actions.asked.get(1));
            File made = new File(scripts, "check-labels.sh");
            assertTrue(made.isFile(), "the folder and the script are made");
            assertEquals(1, window.list().getModel().getSize());
            assertEquals("check-labels.sh", window.list().getSelectedValue().getName());
            assertTrue(window.text().isEditable(), "it opens in Edit");
            assertTrue(window.text().getText().startsWith("#!/bin/sh\n"));
            assertTrue(window.text().getText().contains("What this script does"));

            window.newScriptButton().doClick();
            assertEquals(1, window.list().getModel().getSize(), "no name given, nothing made");
            return null;
        });
    }

    @Test
    void whyScriptsSaysWhatScriptsAreFor() throws Exception {
        script("hello.sh", "#!/bin/sh\necho hello\n");
        Files.write(new File(ontologyDirectory, "pizza.Makefile").toPath(), new byte[0]);
        ProjectScriptsWindow window = opened();
        onTheEventThread(() -> {
            assertFalse(window.whyShown());
            window.whyButton().doClick();
            assertTrue(window.whyShown());
            String why = window.why().getText();
            assertTrue(why.contains("A script is a step the Makefile does not express"), why);
            assertTrue(why.contains("pizza.Makefile"), "the project's own Makefile: " + why);
            assertTrue(why.contains("always shows the command first"), why);
            window.whyButton().doClick();
            assertFalse(window.whyShown());
            return null;
        });
    }

    @Test
    void anEmptyProjectSaysWhereScriptsGo() throws Exception {
        assertTrue(scripts.mkdirs());
        script(".gitkeep", "");
        ProjectScriptsWindow window = opened();
        onTheEventThread(() -> {
            assertEquals(0, window.list().getModel().getSize());
            assertTrue(window.said().contains("src/scripts"), window.said());
            assertTrue(window.said().contains("New script..."), window.said());
            assertFalse(window.editButton().isEnabled());
            assertFalse(window.saveButton().isEnabled());
            assertFalse(window.runButton().isEnabled());
            assertTrue(window.newScriptButton().isEnabled());
            assertTrue(window.whyShown(), "an empty project is told what scripts are for");
            return null;
        });
    }

    /** A jar or a data file left among the scripts is not read into the window. */
    @Test
    void aFileTooLargeToBeAScriptIsNotRead() throws Exception {
        script("robot.jar", "");
        Files.write(new File(scripts, "robot.jar").toPath(),
                new byte[(int) ProjectScriptsWindow.LARGEST + 1]);
        ProjectScriptsWindow window = opened();
        onTheEventThread(() -> {
            assertEquals("robot.jar", window.list().getSelectedValue().getName());
            assertEquals("", window.text().getText());
            assertTrue(window.said().contains("larger than 1 MB"), window.said());
            assertFalse(window.editButton().isEnabled());
            return null;
        });
    }

    // ------------------------------------------------------------------------------------- helpers

    private ProjectScriptsWindow opened() throws Exception {
        return onTheEventThread(() -> new ProjectScriptsWindow(ontologyDirectory, actions));
    }

    private File script(String name, String text) throws Exception {
        assertTrue(scripts.isDirectory() || scripts.mkdirs());
        File file = new File(scripts, name);
        Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
        return file;
    }

    private static String read(File file) throws Exception {
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    /** What a row of the list says: the text of every label its cell is drawn with. */
    static String rendered(JList<ProjectScripts.Script> list, int index) {
        Component cell = list.getCellRenderer().getListCellRendererComponent(list,
                list.getModel().getElementAt(index), index, false, false);
        StringBuilder said = new StringBuilder();
        labels(cell, said);
        return said.toString();
    }

    private static void labels(Component component, StringBuilder said) {
        if (component instanceof JLabel) {
            said.append(((JLabel) component).getText()).append('\n');
        }
        if (component instanceof Container) {
            for (Component child : ((Container) component).getComponents()) {
                labels(child, said);
            }
        }
    }

    /** What the window asked and said, with the answers given beforehand. */
    static final class Recorded implements ProjectScriptsWindow.Actions {
        final List<String> asked = Collections.synchronizedList(new ArrayList<String>());
        final List<String> told = Collections.synchronizedList(new ArrayList<String>());
        final Deque<ProjectScriptsWindow.Unsaved> answers =
                new ArrayDeque<ProjectScriptsWindow.Unsaved>();
        final Deque<String> names = new ArrayDeque<String>();
        volatile int closed;

        /** Where each route was found: true for the event thread. */
        final List<Boolean> preparedOnTheEventThread =
                Collections.synchronizedList(new ArrayList<Boolean>());
        /** When set, finding the route waits for it. */
        volatile CountDownLatch holdPrepare;
        /** When set, there is no route, and this is why. */
        volatile String refusal;
        /** Each consent asked: its title, a line break, and its words. */
        final List<String> consents = Collections.synchronizedList(new ArrayList<String>());
        volatile boolean agreeing = true;
        final AtomicInteger runs = new AtomicInteger();
        /** What a run does: unless a test says otherwise, nothing, with exit code 0. */
        volatile Running running = (plan, output, stop) -> new ProcessRunner.Outcome(0,
                Collections.<String>emptyList(), false);
        /** The answer to "stop it and close the window?". */
        volatile boolean stopping = true;
        /** Whether there is an assistant to ask about a failed run (N13). */
        volatile boolean withAssistant = true;
        /** What it was asked: each question, and the chips it came with. */
        final List<List<ContextItem>> askedChips =
                Collections.synchronizedList(new ArrayList<List<ContextItem>>());
        final List<String> questions = Collections.synchronizedList(new ArrayList<String>());

        /** A run, made in the test. */
        interface Running {
            ProcessRunner.Outcome run(ScriptRun.Plan plan, ProcessRunner.Sink output,
                    ProcessRunner.Cancellation stop) throws Exception;
        }

        @Override
        public ScriptRun.Prepared prepare(ProjectScripts.Script script, List<String> arguments) {
            preparedOnTheEventThread.add(SwingUtilities.isEventDispatchThread());
            CountDownLatch hold = holdPrepare;
            if (hold != null) {
                try {
                    hold.await(15, TimeUnit.SECONDS);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
            }
            // On this machine, with the script's own interpreter: a route that needs no probe.
            ScriptRun.Plan plan = ScriptRun.planFor(script, script.getFile().getParentFile(),
                    null, null, true, arguments);
            return new ScriptRun.Prepared(plan, null, refusal);
        }

        @Override
        public boolean agree(String title, JComponent consent) {
            consents.add(title + "\n" + textOf(consent));
            return agreeing;
        }

        @Override
        public ProjectScriptsWindow.Ran run(ScriptRun.Plan plan, ProcessRunner.Sink output,
                ProcessRunner.Cancellation stop) throws java.io.IOException {
            runs.incrementAndGet();
            try {
                return new ProjectScriptsWindow.Ran(running.run(plan, output, stop), null,
                        Collections.<String>emptyList());
            } catch (java.io.IOException | RuntimeException thrown) {
                throw thrown;
            } catch (Exception other) {
                throw new java.io.IOException(other);
            }
        }

        @Override
        public boolean stopToClose(String name) {
            asked.add("stop " + name);
            return stopping;
        }

        @Override
        public ProjectScriptsWindow.Unsaved unsaved(String name) {
            asked.add(name);
            return answers.isEmpty() ? ProjectScriptsWindow.Unsaved.CANCEL
                    : answers.removeFirst();
        }

        @Override
        public String newName(String problem) {
            asked.add(problem == null ? "a name" : problem);
            return names.pollFirst();
        }

        @Override
        public void tell(String title, String message) {
            told.add(title + ": " + message);
        }

        @Override
        public void close() {
            closed++;
        }

        @Override
        public ResultDialog.Asking assistant() {
            if (!withAssistant) {
                return null;
            }
            return (chips, question) -> {
                askedChips.add(chips);
                questions.add(question);
            };
        }

        @Override
        public Collection<String> keys() {
            return Collections.<String>emptyList();
        }

        /** The words of a component: its labels' and its text areas' texts. */
        static String textOf(Component component) {
            StringBuilder said = new StringBuilder();
            words(component, said);
            return said.toString();
        }

        private static void words(Component component, StringBuilder said) {
            if (component instanceof JLabel) {
                said.append(((JLabel) component).getText()).append('\n');
            } else if (component instanceof JTextComponent) {
                said.append(((JTextComponent) component).getText()).append('\n');
            }
            if (component instanceof Container) {
                for (Component child : ((Container) component).getComponents()) {
                    words(child, said);
                }
            }
        }
    }
}

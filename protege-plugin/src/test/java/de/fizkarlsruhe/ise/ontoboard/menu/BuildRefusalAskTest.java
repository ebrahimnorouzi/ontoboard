package de.fizkarlsruhe.ise.ontoboard.menu;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.assistant.context.ContextItem;
import de.fizkarlsruhe.ise.ontoboard.assistant.session.Questions;
import java.awt.Font;
import java.io.File;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;
import javax.swing.AbstractButton;
import javax.swing.JOptionPane;
import javax.swing.JScrollPane;
import javax.swing.text.JTextComponent;
import org.junit.jupiter.api.Test;

/**
 * N6's third group (1.159.0): Build's own refusals before a run - and a save that failed before
 * it, and the refusal of a refresh of the imports beside it - say why as they always did, with
 * "Ask the assistant" beside OK where there is an assistant to ask, as a release's refusals have
 * since 1.158.0 (N13).
 */
class BuildRefusalAskTest {

    private static final String KEY = "my-own-proxy-key-0123456789";

    private static final Supplier<Collection<String>> THE_KEY =
            () -> Collections.singletonList(KEY);

    /** One case for each pane, each failing for itself. */
    @Test
    void cannotBuildCanBeAskedAbout() {
        File folder = new File("eggboil", "src");
        String notRunnable = "Nothing here can run the Makefile in eggboil: make is not "
                + "installed. The proxy turned the key " + KEY + " down.";
        String engine = "OntoBoard's own engine cannot build this project: it does not run "
                + "the rule for eggboil-edit.owl.\n\nTo build it with ODK's tools:\n"
                + "  make test\n\nThe proxy turned the key " + KEY + " down.";
        String boxes = "With \"Mirror the imports\" off, OntoBoard's engine has no module to "
                + "build the imports from. The proxy turned the key " + KEY + " down.";
        String failure = "eggboil-edit.owl is read only. The proxy turned the key " + KEY
                + " down.";
        assertAll("Build's refusals before a run",
            () -> assertAskable(asking -> BuildAction.nothingToBuild(folder, asking, THE_KEY),
                    "Nothing to build", "The Makefile in " + folder.getAbsolutePath()
                            + " declares no targets this can run.",
                    "declares no targets", false, JOptionPane.INFORMATION_MESSAGE),
            () -> assertAskable(asking -> BuildAction.cannotBuild(notRunnable, asking, THE_KEY),
                    "Cannot build", notRunnable, "make is not installed", false,
                    JOptionPane.INFORMATION_MESSAGE),
            () -> assertAskable(asking -> BuildAction.cannotBuildShowing(engine, asking,
                    THE_KEY), "Cannot build", engine,
                    "does not run the rule for eggboil-edit.owl", true,
                    JOptionPane.INFORMATION_MESSAGE),
            () -> assertAskable(asking -> BuildAction.cannotBuildWithThoseBoxes(boxes, asking,
                    THE_KEY), "Cannot build with those boxes", boxes,
                    "has no module to build the imports", false,
                    JOptionPane.INFORMATION_MESSAGE),
            () -> assertAskable(asking -> SaveFirst.cannotSave(failure, "Cannot build", asking,
                    THE_KEY), "Cannot build", "Could not save: " + failure,
                    "eggboil-edit.owl is read only", false, JOptionPane.WARNING_MESSAGE));
    }

    @Test
    void refreshingTheImportsCanBeAskedAboutAsWell() {
        String refusal = "Nobody can refresh the imports here: Docker is not running and "
                + "ODK's tools are not installed.\n\n  make refresh-imports\n\nThe proxy turned "
                + "the key " + KEY + " down.";
        assertAskable(asking -> RefreshImportsAction.cannotRefresh(refusal, asking, THE_KEY),
                "Cannot refresh the imports", refusal, "Docker is not running", true,
                JOptionPane.INFORMATION_MESSAGE);
    }

    @Test
    void okIsNotAskingTheAssistant() {
        JOptionPane pane = BuildAction.cannotBuild("make is not installed.",
                new ResultDialogTest.Asked(), THE_KEY);
        pane.setValue("OK");
        assertFalse(ResultDialog.wasAsked(pane), "OK closes it and asks nobody");
        pane.setValue(null);
        assertFalse(ResultDialog.wasAsked(pane), "nor does the close box");
    }

    /**
     * The refusal {@code made} with an assistant to ask: its words as before, Ask beside OK, and,
     * pressed, the column asked why with the refusal a chip, its key taken out. Made with none,
     * OK alone, as before.
     */
    private static void assertAskable(Function<ResultDialog.Asking, JOptionPane> made,
            String title, String said, String phrase, boolean commands, int messageType) {
        ResultDialogTest.Asked asked = new ResultDialogTest.Asked();
        JOptionPane pane = made.apply(asked);

        assertEquals(Arrays.asList("Ask the assistant", "OK"), ResultDialogTest.optionTexts(pane),
                title);
        assertEquals("OK", pane.getInitialValue(), title + ": Enter still says OK");
        assertEquals(messageType, pane.getMessageType(), title);
        assertEquals(said, shown(pane, commands), title + ": its words, as before");
        assertFalse(ResultDialog.wasAsked(pane), title + ": nothing pressed yet");
        AbstractButton ask = ResultDialogTest.option(pane, "Ask the assistant");
        ask.doClick();
        assertSame(ask, pane.getValue(), title + ": pressed, it closes the refusal as OK does");
        assertTrue(ResultDialog.wasAsked(pane), title);

        assertEquals(1, asked.chips.size(), title);
        List<ContextItem> chips = asked.chips.get(0);
        assertEquals(1, chips.size(), chips.toString());
        assertEquals(ContextItem.Kind.RESULT, chips.get(0).getKind());
        assertEquals("Result: " + title, chips.get(0).getTitle());
        String text = chips.get(0).getText();
        assertTrue(text.startsWith("OntoBoard: " + title
                + "\nStatus: refused before anything ran\n"), text);
        assertTrue(text.contains(phrase), text);
        assertFalse(text.contains(KEY), "its keys taken out: " + text);
        assertTrue(text.length() <= ResultContext.CAP, text.length() + " characters");
        assertEquals(Questions.explainResult(), asked.questions.get(0), title);

        JOptionPane alone = made.apply(null);
        assertNull(alone.getOptions(), title + ": with no assistant to ask, OK alone, as before");
        assertEquals(messageType, alone.getMessageType(), title);
        assertEquals(said, shown(alone, commands), title);
    }

    /** The words a refusal shows: commands in a monospaced box, or words wrapped. */
    private static String shown(JOptionPane pane, boolean commands) {
        Object message = pane.getMessage();
        if (commands) {
            JTextComponent text =
                    (JTextComponent) ((JScrollPane) message).getViewport().getView();
            assertEquals(Font.MONOSPACED, text.getFont().getName(), "shown as commands");
            return text.getText();
        }
        return ((JTextComponent) message).getText();
    }
}

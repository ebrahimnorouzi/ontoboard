package de.fizkarlsruhe.ise.ontoboard.menu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.assistant.context.ContextItem;
import de.fizkarlsruhe.ise.ontoboard.assistant.session.Questions;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import javax.swing.AbstractButton;
import javax.swing.JOptionPane;
import javax.swing.text.JTextComponent;
import org.junit.jupiter.api.Test;

/**
 * N13 (1.158.0): a refusal before a release runs - the start's, the route's - says why as it
 * always did, with "Ask the assistant" beside OK where there is an assistant to ask.
 */
class ReleaseActionTest {

    @Test
    void aRefusalOffersAskTheAssistant() {
        String key = "my-own-proxy-key-0123456789";
        String refusal = "Nobody can release this project here: Docker is not running, ODK's "
                + "tools are not installed, and OntoBoard's own engine cannot run the rule for "
                + "eggboil.owl.\n\nThe proxy turned the key " + key + " down.";
        ResultDialogTest.Asked asked = new ResultDialogTest.Asked();

        JOptionPane pane = ReleaseAction.refusal(refusal, asked,
                () -> Collections.singletonList(key));

        assertEquals(Arrays.asList("Ask the assistant", "OK"), ResultDialogTest.optionTexts(pane));
        assertEquals(JOptionPane.INFORMATION_MESSAGE, pane.getMessageType());
        assertEquals(refusal, ((JTextComponent) pane.getMessage()).getText(),
                "the refusal's words, as before");
        AbstractButton ask = ResultDialogTest.option(pane, "Ask the assistant");
        ask.doClick();
        assertSame(ask, pane.getValue(), "pressed, it closes the refusal as OK does");

        assertEquals(1, asked.chips.size());
        List<ContextItem> chips = asked.chips.get(0);
        assertEquals(1, chips.size(), chips.toString());
        assertEquals(ContextItem.Kind.RESULT, chips.get(0).getKind());
        assertEquals("Result: Cannot release", chips.get(0).getTitle());
        String text = chips.get(0).getText();
        assertTrue(text.startsWith("OntoBoard: Cannot release\nStatus: refused before anything "
                + "ran\n"), text);
        assertTrue(text.contains("Docker is not running, ODK's tools are not installed"), text);
        assertFalse(text.contains(key), "its keys taken out: " + text);
        assertTrue(text.length() <= ResultContext.CAP, text.length() + " characters");
        assertEquals(Questions.explainResult(), asked.questions.get(0));

        JOptionPane alone = ReleaseAction.refusal(refusal, null, ResultDialogTest.NO_KEYS);
        assertNull(alone.getOptions(), "with no assistant to ask, OK alone, as before");
    }
}

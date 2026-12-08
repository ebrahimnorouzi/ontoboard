package de.fizkarlsruhe.ise.ontoboard.menu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.assistant.context.ContextItem;
import de.fizkarlsruhe.ise.ontoboard.assistant.session.Questions;
import de.fizkarlsruhe.ise.ontoboard.odk.DosdpTools;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * When Build and Release offer to download DOSDP-Tools: where OntoBoard's own engine refused
 * for want of it - and only there, as the download would cure nothing else.
 */
class DosdpOfferTest {

    private static final String WANTED = "'test' needs something OntoBoard's own engine does "
            + "not do: " + DosdpTools.NOT_INSTALLED + " - OntoBoard downloads it once.";

    @Test
    void buildOffersItWhenNothingRunsForWantOfIt() {
        String nothing = "Docker is not running, and OntoBoard's own engine does not run this "
                + "project either: " + WANTED;

        assertEquals(nothing, DosdpOffer.forBuild(nothing,
                Collections.<String, String>emptyMap()));
    }

    /** The other targets are offered meanwhile; test is the one the form starts with. */
    @Test
    void buildOffersItWhenTestIsNotRunForWantOfIt() {
        Map<String, String> refused = new LinkedHashMap<String, String>();
        refused.put("reason_test", "'reason_test' needs something else.");
        refused.put("test", WANTED);

        assertEquals(WANTED, DosdpOffer.forBuild(null, refused));
    }

    @Test
    void buildDoesNotOfferItForAnythingElse() {
        Map<String, String> refused = Collections.singletonMap("test",
                "'test' needs something OntoBoard's own engine does not do: 'dosdp' is a "
                        + "program OntoBoard's own engine has no stand-in for.");

        assertNull(DosdpOffer.forBuild(null, refused));
        assertNull(DosdpOffer.forBuild("Docker is not running, and OntoBoard's own engine "
                + "does not run this project either: no Makefile.", refused));
        assertNull(DosdpOffer.forBuild(null, Collections.singletonMap("reason_test", WANTED)));
    }

    /**
     * G1 (1.156.0): what is downloaded on first use is said with its licence, as the jar now says
     * what it carries - DOSDP-Tools 0.19.3 is under the MIT License (its LICENSE at the tag).
     */
    @Test
    void theOfferNamesDosdpToolsLicence() {
        String asked = DosdpOffer.question(WANTED);

        assertTrue(asked.startsWith(WANTED), asked);
        assertTrue(asked.contains("MIT License"), asked);
    }

    @Test
    void releaseOffersItWhenItIsRefusedForWantOfIt() {
        assertEquals(WANTED, DosdpOffer.forRelease(WANTED));
        assertNull(DosdpOffer.forRelease("Docker is not running."));
        assertNull(DosdpOffer.forRelease(null));
    }

    /**
     * N13 (1.158.0): beside the offer's buttons, "Ask the assistant" - pressed, it closes the
     * offer, a no to the download, and asks about the refusal, without the licence's words.
     */
    @Test
    void theOfferCanAskTheAssistantInstead() {
        ResultDialogTest.Asked asked = new ResultDialogTest.Asked();
        javax.swing.JOptionPane pane = DosdpOffer.offer(WANTED, "Cannot release", false, asked,
                ResultDialogTest.NO_KEYS);

        assertEquals(java.util.Arrays.asList(DosdpOffer.DOWNLOAD, "Ask the assistant", "Cancel"),
                ResultDialogTest.optionTexts(pane));
        javax.swing.AbstractButton ask = ResultDialogTest.option(pane, "Ask the assistant");
        ask.doClick();
        assertSame(ask, pane.getValue(), "pressed, it closes the offer");
        assertEquals(1, asked.chips.size());
        java.util.List<ContextItem> chips = asked.chips.get(0);
        assertEquals(1, chips.size(), chips.toString());
        assertEquals("Result: Cannot release", chips.get(0).getTitle());
        assertTrue(chips.get(0).getText().contains(WANTED), chips.get(0).getText());
        assertFalse(chips.get(0).getText().contains("MIT License"), chips.get(0).getText());
        assertEquals(Questions.explainResult(), asked.questions.get(0));

        javax.swing.JOptionPane without = DosdpOffer.offer(WANTED, "Cannot build", true, null,
                ResultDialogTest.NO_KEYS);
        assertEquals(java.util.Arrays.asList(DosdpOffer.DOWNLOAD, "Not now"),
                ResultDialogTest.optionTexts(without), "with no assistant to ask, as before");
    }

    /**
     * The 1.158.0 review: "Ask the assistant" was taken for "Not now", so Build went on to its
     * form, a window in front of the column the answer comes in. Asked, nothing goes on; "Not now",
     * the X and a download that failed go on without DOSDP-Tools where Build can.
     */
    @Test
    void askingTheAssistantIsNoNotNow() {
        java.util.function.BooleanSupplier never = () -> {
            throw new AssertionError("downloaded without being asked to");
        };
        javax.swing.JOptionPane pane = DosdpOffer.offer(WANTED, "Cannot build", true,
                new ResultDialogTest.Asked(), ResultDialogTest.NO_KEYS);
        ResultDialogTest.option(pane, "Ask the assistant").doClick();

        assertEquals(DosdpOffer.Answer.ASKED, DosdpOffer.answer(pane.getValue(), never));
        assertEquals(DosdpOffer.Answer.DECLINED, DosdpOffer.answer("Not now", never));
        assertEquals(DosdpOffer.Answer.DECLINED, DosdpOffer.answer(null, never), "the X");
        assertEquals(DosdpOffer.Answer.INSTALLED,
                DosdpOffer.answer(DosdpOffer.DOWNLOAD, () -> true));
        assertEquals(DosdpOffer.Answer.DECLINED,
                DosdpOffer.answer(DosdpOffer.DOWNLOAD, () -> false), "the download failed");
    }
}

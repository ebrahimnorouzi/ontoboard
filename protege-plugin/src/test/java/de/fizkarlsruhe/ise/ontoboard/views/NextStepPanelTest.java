package de.fizkarlsruhe.ise.ontoboard.views;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.ProposedStep;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;

/**
 * N4 (1.159.0, C6): with no model connected, the column still shows the project's next step and
 * its button, above "Set up a model...". The button runs the step; a run refused says why.
 */
class NextStepPanelTest {

    private static final String MENU = "de.fizkarlsruhe.ise.ontoboard.menu.";

    private static final ProposedStep BUILD = ProposedStep.offered("failed-build",
            "Make the build pass", "The last Build here failed: test.", MENU + "BuildAction",
            "Build...");

    private static final ProposedStep NOTHING = ProposedStep.offered("none", "Nothing waits",
            "Nothing waits that OntoBoard can see.", null, null);

    private final List<String> ran = new ArrayList<String>();
    private String refusal;

    @Test
    void theStepAndItsButtonAreShownAndTheButtonRunsIt() throws Exception {
        List<String> seen = onEdt(() -> {
            NextStepPanel panel = new NextStepPanel(this::run);
            List<String> found = new ArrayList<String>();
            found.add(String.valueOf(panel.isVisible()));
            panel.show(BUILD);
            found.add(String.valueOf(panel.isVisible()));
            found.add(panel.text().contains("Make the build pass")
                    && panel.text().contains("The last Build here failed: test.")
                    ? "the step" : panel.text());
            found.add(panel.button().isVisible() ? panel.button().getText() : "no button");
            panel.button().doClick();
            return found;
        });

        assertEquals(Arrays.asList("false", "true", "the step", "Build..."), seen);
        assertEquals(Arrays.asList(MENU + "BuildAction"), ran);
    }

    @Test
    void aRunRefusedSaysWhy() throws Exception {
        refusal = "No project is open.";
        String text = onEdt(() -> {
            NextStepPanel panel = new NextStepPanel(this::run);
            panel.show(BUILD);
            panel.button().doClick();
            return panel.text();
        });

        assertTrue(text.contains("Build... did not run: No project is open."), text);
    }

    @Test
    void aStepWithNothingToRunHasNoButton() throws Exception {
        boolean[] shown = onEdt(() -> {
            NextStepPanel panel = new NextStepPanel(this::run);
            panel.show(NOTHING);
            boolean words = panel.text().contains("Nothing waits that OntoBoard can see.");
            boolean button = panel.button().isVisible();
            panel.show(null);
            return new boolean[] {words, button, panel.isVisible()};
        });

        assertTrue(shown[0], "the words are shown");
        assertFalse(shown[1], "no button");
        assertFalse(shown[2], "no step: hidden");
    }

    private String run(String action) {
        ran.add(action);
        return refusal;
    }

    private static <T> T onEdt(java.util.concurrent.Callable<T> work) throws Exception {
        AtomicReference<T> result = new AtomicReference<T>();
        AtomicReference<Exception> failed = new AtomicReference<Exception>();
        SwingUtilities.invokeAndWait(() -> {
            try {
                result.set(work.call());
            } catch (Exception e) {
                failed.set(e);
            }
        });
        if (failed.get() != null) {
            throw failed.get();
        }
        return result.get();
    }
}

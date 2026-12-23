package de.fizkarlsruhe.ise.ontoboard.menu;

import static de.fizkarlsruhe.ise.ontoboard.menu.FindTermsWindowTest.onTheEventThread;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import de.fizkarlsruhe.ise.ontoboard.robot.TermSearch;
import java.awt.GraphicsEnvironment;
import java.awt.event.WindowEvent;
import java.util.concurrent.atomic.AtomicInteger;
import javax.swing.JDialog;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLOntology;

/**
 * 1.157.0's deferred minor, taken up by 1.159.0 (R7): Find terms kept the source it showed last -
 * the ontology and its index of labels - after its window closed, until it was opened again; a
 * large source stays in memory all that time. And the window's X only hid it, without the clean
 * up its Close does: a load still running went on.
 */
class FindTermsLetsGoTest {

    @Test
    void closingLetsGoOfTheSourceShownLast() throws Exception {
        FindTermsAction finder = new FindTermsAction();
        OWLOntology source = OWLManager.createOWLOntologyManager().createOntology(
                IRI.create("https://example.org/a"));
        finder.remember(TermSearch.ofEveryKind(source), source, "https://example.org/a.owl");
        assertTrue(finder.holdsASource(), "shown, it is held for the questions asked of it");

        finder.letGo();

        assertFalse(finder.holdsASource(), "closed, it is let go");
    }

    @Test
    void theWindowsXClosesAsItsCloseButtonDoes() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "a window needs a display");
        AtomicInteger closed = new AtomicInteger();
        onTheEventThread(() -> {
            JDialog window = new JDialog((java.awt.Frame) null, "Find terms in another ontology");
            FindTermsAction.closesBy(window, closed::incrementAndGet);
            window.dispatchEvent(new WindowEvent(window, WindowEvent.WINDOW_CLOSING));
            window.dispose();
            return null;
        });

        assertEquals(1, closed.get(), "the X runs what Close runs, once");
    }
}

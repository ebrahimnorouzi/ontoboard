package de.fizkarlsruhe.ise.ontoboard.menu;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.assistant.MiniPizza;
import de.fizkarlsruhe.ise.ontoboard.assistant.context.ContextItem;
import de.fizkarlsruhe.ise.ontoboard.robot.QuestionTests;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.model.OWLOntology;

/**
 * Write a test from a question... (1.159.0, C4): its test is asked off the event thread - a query
 * over a large ontology with its imports took seconds there - and a result that is not a pass can
 * be asked about.
 */
class QuestionTestActionTest {

    private final OWLOntology pizza = MiniPizza.load();

    private static final String NAMED = "Every kind of named pizza has some topping";

    private String namedTest() {
        return QuestionTests.query(QuestionTests.Template.EVERY_SUBCLASS_HAS_SOME, NAMED,
                MiniPizza.iri("NamedPizza"), MiniPizza.iri("hasTopping"), null, 0);
    }

    /**
     * Nothing is asked on the calling thread: the query waits for the background, and its answer
     * comes back on the event thread.
     */
    @Test
    void theTestRunsOffTheEventThread() throws Exception {
        final List<Runnable> queued = new ArrayList<Runnable>();
        final List<String> answers = new ArrayList<String>();
        final boolean[] onTheEventThread = new boolean[1];
        final CountDownLatch answered = new CountDownLatch(1);
        SwingUtilities.invokeAndWait(() -> QuestionTestAction.answerApart(pizza, namedTest(),
                queued::add, answer -> {
                    onTheEventThread[0] = SwingUtilities.isEventDispatchThread();
                    answers.add(answer);
                    answered.countDown();
                }));
        boolean waited = answers.isEmpty() && queued.size() == 1;
        assertEquals(1, queued.size(), "the query waits for the background; answered at once: "
                + answers);
        Thread background = new Thread(queued.get(0));
        background.start();
        boolean came = answered.await(30, TimeUnit.SECONDS);
        assertAll(
                () -> assertTrue(waited, "nothing asked on the calling thread"),
                () -> assertTrue(came, "the answer came"),
                () -> assertTrue(onTheEventThread[0], "on the event thread"),
                () -> assertTrue(!answers.isEmpty() && answers.get(0).contains("breaks the rule"),
                        "the answer: " + answers));
    }

    /**
     * A test that does not pass can be asked about: the question's state goes to the assistant as
     * a chip, as More > Competency questions sends it. A pass offers nothing to ask.
     */
    @Test
    void aResultCanBeAskedAbout() {
        List<ContextItem> chips = QuestionTestAction.askAbout(pizza, NAMED,
                "src/sparql/" + QuestionTests.fileNameFor(NAMED), namedTest());
        String margherita = "Every kind of margherita has some topping";
        List<ContextItem> passing = QuestionTestAction.askAbout(pizza, margherita, null,
                QuestionTests.query(QuestionTests.Template.EVERY_SUBCLASS_HAS_SOME, margherita,
                        MiniPizza.iri("Margherita"), MiniPizza.iri("hasTopping"), null, 0));
        assertAll(
                () -> assertEquals(1, chips.size(), "one chip"),
                () -> assertTrue(!chips.isEmpty() && chips.get(0).getText().contains(
                        NAMED + "\": not answered yet"), chips.isEmpty() ? "none"
                        : chips.get(0).getText()),
                () -> assertFalse(!passing.isEmpty(), "a pass offers nothing to ask"));
    }

    /**
     * Opened for a competency question (1.160.0, M18: What next's step card), the question box
     * keeps the question's words while the rule and its terms are picked, so the test is saved
     * under that question; opened from the menu, the box follows the rule as before.
     */
    @Test
    void openedForAQuestionKeepsItsWords() throws Exception {
        String italy = "Which cities are in Italy?";
        String[] seen = new String[4];
        SwingUtilities.invokeAndWait(() -> {
            QuestionTestAction.Form asked = QuestionTestAction.Form.of(pizza, italy);
            seen[0] = asked.question.getText();
            asked.cls.setSelectedIndex(asked.cls.getItemCount() - 1);
            asked.template.setSelectedIndex(1);
            seen[1] = asked.question.getText();
            QuestionTestAction.Form plain = QuestionTestAction.Form.of(pizza, null);
            seen[2] = plain.question.getText();
            plain.cls.setSelectedIndex(plain.cls.getItemCount() - 1);
            seen[3] = plain.question.getText();
        });
        assertAll(
                () -> assertEquals(italy, seen[0], "the question's words"),
                () -> assertEquals(italy, seen[1], "kept while the rule is picked"),
                () -> assertFalse(seen[2].equals(seen[3]),
                        "from the menu the box follows the rule: " + seen[2]));
    }
}

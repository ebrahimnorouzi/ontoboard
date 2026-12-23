package de.fizkarlsruhe.ise.ontoboard.assistant.session;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.assistant.MiniPizza;
import de.fizkarlsruhe.ise.ontoboard.assistant.StandInModel;
import de.fizkarlsruhe.ise.ontoboard.assistant.chat.Turn;
import de.fizkarlsruhe.ise.ontoboard.assistant.connect.Connection;
import de.fizkarlsruhe.ise.ontoboard.assistant.connect.ConnectionKind;
import de.fizkarlsruhe.ise.ontoboard.assistant.context.ContextItem;
import de.fizkarlsruhe.ise.ontoboard.assistant.history.ConversationLog;
import de.fizkarlsruhe.ise.ontoboard.assistant.history.DecisionTable;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.Proposal;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.ProposedStep;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLOntology;

/**
 * N3 (1.159.0, C6): a step card - {@code action: run} with a step OntoBoard offered - runs that
 * step's action as its button does, one step at a time. A step OntoBoard did not offer is
 * refused; a run refused leaves the card open; Accept all never takes it, and says so; its
 * decision row says "ran", never "still in effect".
 */
class StepCardTest {

    private static final String MENU = "de.fizkarlsruhe.ise.ontoboard.menu.";

    private static final ProposedStep BUILD = ProposedStep.offered("failed-build",
            "Make the build pass", "The last build failed at make test: 2 questions.",
            MENU + "BuildAction", "Build...");

    private static final ProposedStep TEST = ProposedStep.offered("no-test",
            "Write a test for a question", "1 question has no test.",
            MENU + "QuestionTestAction", "Write a test from a question...");

    private static final ProposedStep NOTHING = ProposedStep.offered("none", "Nothing waits",
            "Nothing waits that OntoBoard can see.", null, null);

    private static final String RUN_BUILD = "action: run\nstep: \"failed-build\"\n"
            + "reason: The last build failed; run it again once the questions are answered.";

    private static final String RUN_TEST = "action: run\nstep: no-test\n"
            + "reason: A question has no test.";

    private static final String DEFINITION = "action: set\nsubject: vegetarian pizza\n"
            + "property: definition\nvalue: A pizza whose toppings are all vegetarian.";

    @TempDir
    File folder;

    private final OWLOntology pizza = MiniPizza.load();
    private final StandInModel client = new StandInModel();
    private final List<String> notices = new ArrayList<String>();
    private final List<String> ran = new ArrayList<String>();
    private String refusal;
    private AssistantSession session;

    @BeforeEach
    void open() {
        session = new AssistantSession(new OntologyAccess() {
            @Override
            public OWLOntology ontology() {
                return pizza;
            }

            @Override
            public IRI selected() {
                return null;
            }

            @Override
            public File ontologyFile() {
                return null;
            }
        }, Runnable::run, Runnable::run);
        session.setClientFactory((connection, key) -> client);
        session.addListener(new SessionListener() {
            @Override
            public void onNotice(String message) {
                notices.add(message);
            }
        });
        session.setConnection(Connection.of("Ollama", ConnectionKind.OLLAMA)
                .withModel("qwen2.5:7b"), "");
        session.setProposalApplier(changes -> pizza.getOWLOntologyManager()
                .applyChanges(changes));
        session.setActionRunner(action -> {
            ran.add(action);
            return refusal;
        });
    }

    @Test
    void aStepCardIsReadWithTheStepOntoBoardOffered() {
        offer(BUILD, TEST);
        Proposal card = card(block(RUN_BUILD));

        assertEquals(Proposal.Action.RUN, card.getAction());
        assertEquals(Proposal.Status.OFFERED, card.getStatus(), card.getProblem());
        assertEquals("failed-build", card.getStep().getId());
        assertEquals("Make the build pass", card.getStep().getTitle());
        assertEquals(MENU + "BuildAction", card.getStep().getAction());
        assertEquals("Build...", card.getStep().getActionLabel());
        assertEquals("Run \"Make the build pass\"", card.describe());
        assertEquals("Run a step", card.kind());
        assertTrue(ran.isEmpty(), "nothing runs until it is accepted");
    }

    @Test
    void aStepOntoBoardDidNotOfferIsRefused() {
        offer(TEST);
        Proposal card = card(block(RUN_BUILD));

        assertEquals(Proposal.Status.INVALID, card.getStatus());
        assertTrue(card.getProblem().contains("\"failed-build\" is not a step OntoBoard offered"),
                card.getProblem());
        assertTrue(card.getProblem().contains("no-test"), "it names the step offered: "
                + card.getProblem());
    }

    @Test
    void withNoStepOfferedEveryStepCardIsRefused() {
        Proposal card = card(block(RUN_BUILD));

        assertEquals(Proposal.Status.INVALID, card.getStatus());
        assertTrue(card.getProblem().contains("none was offered with this question"),
                card.getProblem());
    }

    @Test
    void aStepCardWithoutAStepOrWithNothingToRunIsRefused() {
        offer(BUILD, NOTHING);
        List<Proposal> cards = answer(block("action: run\nreason: Something should run.")
                + block("action: run\nstep: none\nreason: Nothing waits."));

        assertEquals(Proposal.Status.INVALID, cards.get(0).getStatus());
        assertTrue(cards.get(0).getProblem().contains("names no step"),
                cards.get(0).getProblem());
        assertEquals(Proposal.Status.INVALID, cards.get(1).getStatus());
        assertTrue(cards.get(1).getProblem().contains("nothing to run"),
                cards.get(1).getProblem());
    }

    @Test
    void acceptingRunsTheStepsActionOnce() {
        offer(BUILD);
        Proposal card = card(block(RUN_BUILD));

        session.accept(card);
        assertEquals(Arrays.asList(MENU + "BuildAction"), ran);
        assertEquals(Proposal.Status.ACCEPTED, now(card).getStatus());
        String said = notices.get(notices.size() - 1);
        assertTrue(said.contains("Ran \"Build\"") && said.contains("Make the build pass"), said);
        assertTrue(said.contains("Edit > Undo does not take a run back"), said);

        session.accept(now(card));
        assertEquals(1, ran.size(), "a step card runs once");
    }

    @Test
    void aRunRefusedLeavesTheCardOpen() {
        offer(BUILD);
        Proposal card = card(block(RUN_BUILD));
        refusal = "No project is open.";

        session.accept(card);
        assertEquals(1, ran.size());
        assertEquals(Proposal.Status.OFFERED, now(card).getStatus());
        String said = notices.get(notices.size() - 1);
        assertTrue(said.contains("did not run: No project is open.")
                && said.contains("The card stays open."), said);
    }

    @Test
    void aViewThatCannotRunStepsRunsNothing() {
        offer(BUILD);
        Proposal card = card(block(RUN_BUILD));
        session.setActionRunner(null);

        session.accept(card);
        assertEquals(Proposal.Status.OFFERED, now(card).getStatus());
        assertTrue(notices.get(notices.size() - 1).contains("cannot run"),
                notices.get(notices.size() - 1));
    }

    @Test
    void acceptAllNeverTakesAStepCardAndSaysSo() {
        offer(BUILD, TEST);
        List<Proposal> cards = answer(block(RUN_BUILD) + block(DEFINITION));
        assertEquals(Proposal.Status.OFFERED, cards.get(1).getStatus(), cards.get(1).getProblem());

        assertNull(session.acceptAll(last()));
        assertTrue(ran.isEmpty(), "Accept all ran a step: " + ran);
        assertEquals(Proposal.Status.OFFERED, now(cards.get(0)).getStatus());
        assertEquals(Proposal.Status.ACCEPTED, now(cards.get(1)).getStatus());
        assertTrue(notices.stream().anyMatch(n -> n.contains(
                "The step card is not accepted with the others") && n.contains(
                "Run it on its card")), notices.toString());

        List<Proposal> steps = answer(block(RUN_BUILD) + block(RUN_TEST));
        String why = session.acceptAll(last());
        assertTrue(why != null && why.contains("a step is run on its card"), why);
        assertTrue(ran.isEmpty(), "Accept all ran a step: " + ran);
        assertEquals(Proposal.Status.OFFERED, now(steps.get(0)).getStatus());
    }

    @Test
    void itsDecisionRowSaysRanNeverAccepted() {
        offer(BUILD);
        Proposal card = card(block(RUN_BUILD));
        session.accept(card);

        Map<String, String> row = DecisionTable.rows(session.turns(), proposal -> null).get(0);
        assertEquals("Run a step", row.get("kind"));
        assertEquals("Make the build pass", row.get("term"));
        assertEquals("Build...", row.get("now"));
        assertEquals("ran", row.get("decision"), "never read as an accepted change to check");
        assertEquals("", row.get("adds"));
        assertEquals("", row.get("removes"));
    }

    @Test
    void theConversationSaysWhatItRan() throws Exception {
        offer(BUILD);
        Proposal card = card(block(RUN_BUILD));
        session.accept(card);

        ConversationLog log = ConversationLog.start(folder, "steps",
                new ConversationLog.Header(1L, "1.159.0", "http://example.org/pizza", null,
                        "Ollama", "ollama", "localhost", "qwen2.5:7b", ""));
        log.write(session.turns(), Collections.<String>emptyList(), proposal -> null);
        String text = new String(Files.readAllBytes(log.getFile().toPath()),
                StandardCharsets.UTF_8);
        assertTrue(text.contains("- Run \"Make the build pass\": ran\n"), text);
        assertTrue(text.contains("  - runs: Build...\n"), text);
    }

    private void offer(ProposedStep... steps) {
        session.addContext(ContextItem.projectState("The next step: make the build pass.",
                Arrays.asList(steps)));
    }

    private static String block(String body) {
        return "```ontoboard-proposal\n" + body + "\n```\n";
    }

    private List<Proposal> answer(String reply) {
        client.deltas = Arrays.asList("I suggest this.\n" + reply);
        session.send("What next?");
        return last().getProposals();
    }

    private Proposal card(String reply) {
        return answer(reply).get(0);
    }

    private Turn last() {
        return session.turns().get(session.turns().size() - 1);
    }

    private Proposal now(Proposal card) {
        for (Turn turn : session.turns()) {
            for (Proposal proposal : turn.getProposals()) {
                if (proposal.getId() == card.getId()) {
                    return proposal;
                }
            }
        }
        throw new AssertionError("no card " + card.getId());
    }
}

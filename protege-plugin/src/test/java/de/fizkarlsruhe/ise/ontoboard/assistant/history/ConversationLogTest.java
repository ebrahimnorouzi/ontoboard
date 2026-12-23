package de.fizkarlsruhe.ise.ontoboard.assistant.history;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.assistant.MiniPizza;
import de.fizkarlsruhe.ise.ontoboard.assistant.chat.Turn;
import de.fizkarlsruhe.ise.ontoboard.assistant.connect.Reply;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.Proposal;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.ProposalBlock;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.ProposalCheck;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.ProposalValidator;
import de.fizkarlsruhe.ise.ontoboard.robot.Reasoners;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.semanticweb.owlapi.model.OWLOntology;

/**
 * A conversation saved in the project (maintainer: "saved and annotated clearly, when, which
 * models used"): a header saying when, with which OntoBoard, about which ontology, with which
 * model and role; each turn with its time, context, model, time taken and tokens; and every
 * proposal with what the person did with it.
 */
class ConversationLogTest {

    @TempDir
    File dir;

    private final OWLOntology pizza = MiniPizza.load();
    private static final long STARTED = 1_793_000_000_000L;

    private final ConversationLog.Header header = new ConversationLog.Header(STARTED, "1.137.0",
            "http://example.org/mini-pizza", null, "Ollama", "ollama", "localhost",
            "qwen2.5:7b", "Ontology expert");

    private static final String REPLY = "The definition says what it lacks.\n"
            + "```ontoboard-proposal\naction: set\nsubject: vegetarian pizza\nproperty: definition\n"
            + "value: A pizza whose toppings are all vegetarian.\nreason: Names the genus.\n```";

    private Turn answered(String question, String reply) {
        Turn turn = new Turn(question, Arrays.asList("vegetarian pizza"), "Ollama",
                "ollama qwen2.5:7b");
        turn.append(reply);
        turn.finish(new Reply(reply, 1840, 96, "stop", 4200));
        turn.setProposals(new ProposalValidator(pizza).validateAll(ProposalBlock.parse(reply)));
        return turn;
    }

    private String read(ConversationLog log) throws IOException {
        return new String(Files.readAllBytes(log.getFile().toPath()), StandardCharsets.UTF_8);
    }

    @Test
    void theHeaderSaysWhenWhatAndWithWhichModel() throws IOException {
        ConversationLog log = ConversationLog.start(new File(dir, "conversations"),
                "2026-11-06-143012-ollama", header);

        log.write(Arrays.asList(answered("Write a definition.", REPLY)),
                Collections.<String>emptyList(), proposal -> null);

        String text = read(log);
        assertEquals(new File(new File(dir, "conversations"), "2026-11-06-143012-ollama.md"),
                log.getFile());
        String started = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.ROOT)
                .format(new Date(STARTED));
        assertTrue(text.contains("| Started | " + started + " |"), text);
        assertTrue(text.contains("| OntoBoard | 1.137.0 |"), text);
        assertTrue(text.contains("| Ontology | http://example.org/mini-pizza |"), text);
        assertTrue(text.contains("| Ontology version | (none) |"), text);
        assertTrue(text.contains("| Connection | Ollama (ollama) at localhost |"), text);
        assertTrue(text.contains("| Model | qwen2.5:7b |"), text);
        assertTrue(text.contains("| Role | Ontology expert |"), text);
    }

    @Test
    void eachTurnSaysItsContextModelTimeAndTokens() throws IOException {
        ConversationLog log = ConversationLog.start(dir, "t", header);

        log.write(Arrays.asList(answered("Write a definition.", REPLY)),
                Collections.<String>emptyList(), proposal -> null);

        String text = read(log);
        assertTrue(text.contains("Write a definition."), text);
        assertTrue(text.contains("Context: vegetarian pizza"), text);
        assertTrue(text.contains("qwen2.5:7b (ollama) · 4.2 s · 1,840 → 96 tokens"), text);
        assertTrue(text.contains("The definition says what it lacks."), text);
    }

    @Test
    void proposalsAreRecordedWithWhatWasDone() throws IOException {
        Turn turn = answered("Write a definition.", REPLY);
        Proposal offered = turn.getProposals().get(0);
        turn.replaceProposal(offered.withStatus(Proposal.Status.ACCEPTED));
        ConversationLog log = ConversationLog.start(dir, "t", header);

        log.write(Arrays.asList(turn), Collections.<String>emptyList(), proposal -> null);

        String text = read(log);
        assertTrue(text.contains("Set the definition of vegetarian pizza: accepted"), text);
        assertTrue(text.contains("was: A pizza with no meat."), text);
        assertTrue(text.contains("now: A pizza whose toppings are all vegetarian."), text);
        assertTrue(text.contains("why: Names the genus."), text);
    }

    /** 1.139.0: a replacement is recorded with the axiom it removes and the one it adds. */
    @Test
    void aReplacementIsRecordedWithBothAxioms() throws IOException {
        Turn turn = answered("Fix it.", "```ontoboard-proposal\naction: replace-axiom\n"
                + "axiom: 'cheese topping' SubClassOf VegetarianTopping\n"
                + "with: 'cheese topping' SubClassOf PizzaTopping\n```");
        ConversationLog log = ConversationLog.start(dir, "t", header);

        log.write(Arrays.asList(turn), Collections.<String>emptyList(), proposal -> null);

        String text = read(log);
        assertTrue(text.contains("Replace an axiom: not decided"), text);
        assertTrue(text.contains("removes: 'cheese topping' SubClassOf VegetarianTopping"), text);
        assertTrue(text.contains("adds: 'cheese topping' SubClassOf PizzaTopping"), text);
    }

    /**
     * C1 (1.158.0): a new class and a new relation are written as their cards said them - never
     * as the "now:" of an annotation, which an action OntoBoard did not know fell into.
     */
    @Test
    void aNewClassIsWrittenAsTheCardSaidIt() throws IOException {
        Turn turn = answered("Bases, please.", "```ontoboard-proposal\naction: add-class\n"
                + "subject: thin base\nparent: Pizza\nreason: Bases differ.\n```\n"
                + "```ontoboard-proposal\naction: add-relation\nsubject: has base\n```\n"
                + "```ontoboard-proposal\naction: add-class\nsubject: Cheese Topping\n```");
        ConversationLog log = ConversationLog.start(dir, "t", header);

        log.write(Arrays.asList(turn), Collections.<String>emptyList(), proposal -> null);

        String text = read(log);
        assertTrue(text.contains("- Add the class thin base, under Pizza: not decided\n"
                + "  - adds: 'thin base' SubClassOf Pizza\n  - why: Bases differ."), text);
        assertTrue(text.contains("- Add the relation has base: not decided\n"
                + "  - adds: ObjectProperty: 'has base'"), text);
        assertTrue(!text.contains("now: "), text);
        // One that cannot be applied adds nothing, and no empty line says it does.
        assertTrue(text.contains("- Add the class Cheese Topping: cannot be applied ('Cheese"
                + " Topping' already names cheese topping"), text);
        assertTrue(!text.contains("adds: \n"), text);
    }

    /**
     * N11 (1.158.0): a new class renamed on the board before it was accepted is written under the
     * name it was made with, and says what the answer called it - the reply above still does.
     */
    @Test
    void aNewClassRenamedBeforeAcceptingSaysWhatItWasCalled() throws IOException {
        Turn turn = answered("Bases, please.", "```ontoboard-proposal\naction: add-class\n"
                + "subject: thin base\nparent: Pizza\n```");
        ProposalValidator.Renaming renaming = ProposalValidator.rename(pizza,
                turn.getProposals(), turn.getProposals().get(0), "crust");
        for (Proposal changed : renaming.getChanged()) {
            turn.replaceProposal(changed);
        }
        turn.replaceProposal(turn.getProposals().get(0).withStatus(Proposal.Status.ACCEPTED));
        ConversationLog log = ConversationLog.start(dir, "t", header);

        log.write(Arrays.asList(turn), Collections.<String>emptyList(), proposal -> null);

        String text = read(log);
        assertTrue(text.contains("- Add the class crust, under Pizza: accepted\n"
                + "  - adds: crust SubClassOf Pizza\n  - edited: renamed from 'thin base'\n"),
                text);
    }

    /**
     * N9 (1.158.0): changes accepted together are said so under the answer - how many, and one
     * Undo - with what the reasoner found of them together.
     */
    @Test
    void changesAcceptedTogetherAreSaidSo() throws IOException {
        Turn turn = answered("Cheese.", "```ontoboard-proposal\naction: add\n"
                + "subject: vegetarian pizza\nproperty: synonym\nvalue: veggie pie\n```\n"
                + "```ontoboard-proposal\naction: add-axiom\n"
                + "axiom: 'vegetarian pizza' SubClassOf hasTopping some 'cheese topping'\n```");
        java.util.Set<org.semanticweb.owlapi.model.OWLAxiom> added =
                new java.util.HashSet<org.semanticweb.owlapi.model.OWLAxiom>();
        long decided = System.currentTimeMillis();
        for (Proposal offered : new ArrayList<Proposal>(turn.getProposals())) {
            added.addAll(de.fizkarlsruhe.ise.ontoboard.assistant.proposals.ProposalChanges.added(
                    offered, pizza.getOWLOntologyManager().getOWLDataFactory()));
            turn.replaceProposal(offered.acceptedTogether(2, decided));
        }
        org.semanticweb.owlapi.reasoner.OWLReasonerFactory hermit =
                Reasoners.Choice.HERMIT.newFactory();
        java.util.Set<org.semanticweb.owlapi.model.OWLAxiom> axioms =
                ProposalCheck.snapshot(pizza);
        turn.setTogetherCheck(ProposalCheck.after(axioms, ProposalCheck.before(axioms, hermit,
                new ProposalCheck.Run()), hermit,
                Collections.<org.semanticweb.owlapi.model.OWLAxiom>emptySet(), added, "HermiT",
                new ProposalCheck.Run()).about("these 2 changes"), 2);
        ConversationLog log = ConversationLog.start(dir, "t", header);

        log.write(Arrays.asList(turn), Collections.<String>emptyList(), proposal -> null);

        String text = read(log);
        assertTrue(text.contains("\nAccepted together: 2 changes, one Undo.\n"), text);
        assertTrue(text.contains("\nChecked together: HermiT, on a copy with these 2 changes: the"
                + " ontology stays consistent, and no class becomes unsatisfiable.\n"), text);
    }

    /** Review 1.139.0 I1: the log says what was written, under the ontology's names. */
    @Test
    void theLogRecordsTheAxiomAsWritten() throws IOException {
        Turn turn = answered("Cheese.", "```ontoboard-proposal\naction: add-axiom\n"
                + "axiom: 'veggie pizza' SubClassOf hasTopping some 'cheese topping'\n```");
        ConversationLog log = ConversationLog.start(dir, "t", header);

        log.write(Arrays.asList(turn), Collections.<String>emptyList(), proposal -> null);

        String text = read(log);
        assertTrue(text.contains("adds: 'vegetarian pizza' SubClassOf hasTopping some"
                + " 'cheese topping'"), text);
    }

    @Test
    void aKeyInAReplyIsNeverWritten() throws IOException {
        ConversationLog log = ConversationLog.start(dir, "t", header);

        log.write(Arrays.asList(answered("my key is sk-test-1234567890abcdef, is it safe?",
                "Do not share sk-test-1234567890abcdef.")),
                Arrays.asList("sk-test-1234567890abcdef"), proposal -> null);

        String text = read(log);
        assertFalse(text.contains("sk-test-1234567890abcdef"), text);
        assertTrue(text.contains("(your key)"), text);
    }

    @Test
    void eachWriteIsTheWholeConversationOnce() throws IOException {
        ConversationLog log = ConversationLog.start(dir, "t", header);
        Turn first = answered("First?", "One.");
        Turn second = answered("Second?", "Two.");

        log.write(Arrays.asList(first), Collections.<String>emptyList(), proposal -> null);
        log.write(Arrays.asList(first, second), Collections.<String>emptyList(),
                proposal -> null);

        String text = read(log);
        assertEquals(1, text.split("\\| OntoBoard \\|", -1).length - 1, text);
        assertTrue(text.indexOf("First?") < text.indexOf("Second?"), text);
    }

    /** C7 (1.158.0): the decisions as a table beside the Markdown, whole at each write. */
    @Test
    void theDecisionsAreATableBesideTheConversation() throws IOException {
        ConversationLog log = ConversationLog.start(dir, "t", header);
        Turn first = answered("my key is sk-test-1234567890abcdef, write a definition.", REPLY);
        first.replaceProposal(first.getProposals().get(0).withStatus(Proposal.Status.ACCEPTED));
        java.util.List<String> keys = Arrays.asList("sk-test-1234567890abcdef");

        log.write(Arrays.asList(first), keys, proposal -> null);
        log.write(Arrays.asList(first, answered("Again?", REPLY)), keys, proposal -> null);

        assertEquals(new File(dir, "t.tsv"), log.getTable());
        String table = new String(Files.readAllBytes(log.getTable().toPath()),
                StandardCharsets.UTF_8);
        assertFalse(table.contains("sk-test-1234567890abcdef"), table);
        java.util.List<java.util.Map<String, String>> rows = DecisionTable.read(table);
        assertEquals(2, rows.size(), table);
        assertEquals("accepted", rows.get(0).get("decision"));
        assertTrue(rows.get(0).get("question").contains("(your key)"), table);
        assertEquals("2", rows.get(1).get("turn"));
        assertEquals("not decided", rows.get(1).get("decision"));
    }

    /** C7 (1.158.0): a table left without its Markdown is not overwritten by a later conversation. */
    @Test
    void aTableLeftAloneKeepsItsName() throws IOException {
        Files.write(new File(dir, "t.tsv").toPath(), "turn\n".getBytes(StandardCharsets.UTF_8));

        ConversationLog log = ConversationLog.start(dir, "t", header);

        assertEquals(new File(dir, "t-2.md"), log.getFile());
        assertEquals(new File(dir, "t-2.tsv"), log.getTable());
    }

    @Test
    void theFileNameIsTheStartAndTheConnection() {
        String expected = new SimpleDateFormat("yyyy-MM-dd-HHmmss", Locale.ROOT)
                .format(new Date(STARTED)) + "-my-ollama";

        assertEquals(expected, ConversationLog.stem(STARTED, "My Ollama!"));
    }

    /** A turn a task's prompt asked records the task, whether its prompt was edited, and its hash. */
    @Test
    void aTurnRecordsItsTaskAndHash() throws IOException {
        ConversationLog log = ConversationLog.start(dir, "t", header);
        Turn turn = answered("Define vegetarian pizza in one line.", REPLY);
        turn.setTask(new de.fizkarlsruhe.ise.ontoboard.assistant.tasks.TaskUse(
                "suggest-definition", "a1b2c3d4", true));

        log.write(Arrays.asList(turn), Collections.<String>emptyList(), proposal -> null);

        String text = read(log);
        assertTrue(text.contains("Task prompt: Suggest a definition, edited (a1b2c3d4)"), text);
    }

    /** A test card's line names the file it writes (1.159.0, C4's probe: "now:" was empty). */
    @Test
    void aTestCardIsLoggedWithItsFile() throws IOException {
        ConversationLog log = ConversationLog.start(dir, "t", header);
        log.write(Arrays.asList(answered("Write a test.", "```ontoboard-proposal\n"
                + "action: add-test\nquestion: Every kind of vegetarian pizza has some topping\n"
                + "template: Every kind of <class> has some <property>\n"
                + "class: vegetarian pizza\nproperty: hasTopping\n```")),
                Collections.<String>emptyList(), proposal -> null);
        String text = read(log);
        assertTrue(text.contains(
                "  - writes: src/sparql/every_kind_of_vegetarian_pizza_has_some_topping.rq"), text);
        assertFalse(text.contains("  - now: \n"), "no empty now: " + text);
    }

    /** An answer with a reuse card, checked against one candidate (1.159.0, C3). */
    private Turn reused() {
        String reply = "I suggest:\n```ontoboard-proposal\naction: reuse\n"
                + "term: http://example.org/kitchen#pizza_topping\nmethod: MIREOT\n```";
        Turn turn = new Turn("Which terms could be reused?", Arrays.asList("Terms to reuse"),
                "Ollama", "ollama qwen2.5:7b");
        turn.append(reply);
        turn.finish(new Reply(reply, 1840, 96, "stop", 4200));
        turn.setProposals(new ProposalValidator(pizza).withCandidates(Arrays.asList(
                new de.fizkarlsruhe.ise.ontoboard.assistant.reuse.ReuseCandidates.Candidate(
                "pizza topping", "http://example.org/kitchen#pizza_topping", "Class",
                "A food put on a pizza base.", "https://example.org/kitchen.owl",
                de.fizkarlsruhe.ise.ontoboard.assistant.reuse.ReuseCandidates.Where.LOADED)))
                .validateAll(ProposalBlock.parse(reply)));
        return turn;
    }

    /** C3 (1.159.0): a reuse card is logged with its term, source and method. */
    @Test
    void aReuseCardIsLoggedWithItsTerm() throws IOException {
        ConversationLog log = ConversationLog.start(dir, "t", header);
        log.write(Arrays.asList(reused()), Collections.<String>emptyList(), proposal -> null);
        String text = read(log);
        assertTrue(text.contains("  - reuses: http://example.org/kitchen#pizza_topping, from"
                + " https://example.org/kitchen.owl, MIREOT"), text);
        assertFalse(text.contains("  - now: \n"), "no empty now: " + text);
    }

    /** An answer with a reuse card for a pattern's term (1.159.0, C3). */
    private Turn fromTheLibrary() {
        String reply = "I suggest:\n```ontoboard-proposal\naction: reuse\n"
                + "term: http://example.org/price#Price\n```";
        Turn turn = new Turn("Which terms could be reused?", Arrays.asList("Terms to reuse"),
                "Ollama", "ollama qwen2.5:7b");
        turn.append(reply);
        turn.finish(new Reply(reply, 1840, 96, "stop", 4200));
        turn.setProposals(new ProposalValidator(pizza).withCandidates(Arrays.asList(
                new de.fizkarlsruhe.ise.ontoboard.assistant.reuse.ReuseCandidates.Candidate("price",
                "http://example.org/price#Price", "Class", null, "price",
                de.fizkarlsruhe.ise.ontoboard.assistant.reuse.ReuseCandidates.Where.LIBRARY)))
                .validateAll(ProposalBlock.parse(reply)));
        return turn;
    }

    /** C3 (1.159.0): a pattern's term is logged with its pattern. */
    @Test
    void aLibraryCardIsLoggedWithItsPattern() throws IOException {
        ConversationLog log = ConversationLog.start(dir, "t", header);
        log.write(Arrays.asList(fromTheLibrary()), Collections.<String>emptyList(),
                proposal -> null);
        String text = read(log);
        assertTrue(text.contains("  - reuses: http://example.org/price#Price, from the pattern"
                + " library: price\n"), text);
    }
}

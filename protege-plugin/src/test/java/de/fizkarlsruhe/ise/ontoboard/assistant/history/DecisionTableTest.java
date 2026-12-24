package de.fizkarlsruhe.ise.ontoboard.assistant.history;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.assistant.MiniPizza;
import de.fizkarlsruhe.ise.ontoboard.assistant.chat.Turn;
import de.fizkarlsruhe.ise.ontoboard.assistant.connect.Reply;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.Proposal;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.ProposalBlock;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.ProposalCheck;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.ProposalValidator;
import de.fizkarlsruhe.ise.ontoboard.robot.Reasoners;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.model.OWLOntology;

/**
 * C7 (1.158.0): the decisions of a saved conversation as a table beside it, one row per proposal,
 * with the model, the question and what became of it - read back by its columns' names, for
 * History's summary, a spreadsheet and the study's scripts.
 */
class DecisionTableTest {

    private final OWLOntology pizza = MiniPizza.load();

    private static final String QUESTION = "Help me with vegetarian pizza.";

    private static String block(String body) {
        return "```ontoboard-proposal\n" + body + "\n```\n";
    }

    /** The definition, a synonym, an axiom, a term that is not there, a comment: in that order. */
    private static final String REPLY = "Here is what I suggest.\n"
            + block("action: set\nsubject: vegetarian pizza\nproperty: definition\n"
                    + "value: A pizza whose toppings are all vegetarian.\nreason: Names the genus.")
            + block("action: add\nsubject: vegetarian pizza\nproperty: synonym\n"
                    + "value: veggie pie")
            + block("action: add-axiom\n"
                    + "axiom: 'vegetarian pizza' SubClassOf hasTopping some 'cheese topping'")
            + block("action: set\nsubject: calzone of the moon\nproperty: label\nvalue: moon")
            + block("action: set\nsubject: vegetarian pizza\nproperty: comment\n"
                    + "value: Popular.");

    private Turn answered(String question, String reply) {
        Turn turn = new Turn(question, Arrays.asList("vegetarian pizza"), "Ollama",
                "ollama qwen2.5:7b");
        turn.append(reply);
        turn.finish(new Reply(reply, 1840, 96, "stop", 4200));
        turn.setProposals(new ProposalValidator(pizza).validateAll(ProposalBlock.parse(reply)));
        return turn;
    }

    private static String iso(long millis) {
        return new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.ROOT)
                .format(new Date(millis));
    }

    @Test
    void eachProposalIsARowWithItsDecision() {
        Turn turn = answered(QUESTION, REPLY);
        List<Proposal> offered = turn.getProposals();
        assertEquals(5, offered.size());
        assertEquals(Proposal.Status.INVALID, offered.get(3).getStatus());
        long before = System.currentTimeMillis();
        turn.replaceProposal(offered.get(0).withStatus(Proposal.Status.ACCEPTED));
        turn.replaceProposal(offered.get(1).withStatus(Proposal.Status.REJECTED));
        turn.replaceProposal(offered.get(2).withStatus(Proposal.Status.REVISED));
        long after = System.currentTimeMillis();
        Proposal axiom = turn.getProposals().get(2);
        ProposalCheck.Check check = ProposalCheck.check(pizza,
                Reasoners.Choice.HERMIT.newFactory(), axiom);

        List<Map<String, String>> rows = DecisionTable.rows(Arrays.asList(turn),
                proposal -> proposal.getId() == axiom.getId() ? check : null);

        assertEquals(5, rows.size());
        for (Map<String, String> row : rows) {
            assertEquals(DecisionTable.COLUMNS, new ArrayList<String>(row.keySet()));
            assertEquals("1", row.get("turn"));
            assertEquals(iso(turn.getStarted()), row.get("asked"));
            assertEquals("ollama qwen2.5:7b", row.get("model"));
            assertEquals(QUESTION, row.get("question"));
        }
        for (int i = 0; i < 3; i++) {
            Proposal decided = turn.getProposals().get(i);
            assertTrue(decided.getDecided() >= before && decided.getDecided() <= after,
                    "decided between " + before + " and " + after + ": " + decided.getDecided());
            assertEquals(iso(decided.getDecided()), rows.get(i).get("decided"));
        }

        Map<String, String> definition = rows.get(0);
        assertEquals("Set the definition", definition.get("kind"));
        assertEquals("vegetarian pizza", definition.get("term"));
        assertEquals(MiniPizza.iri("VegetarianPizza").toString(), definition.get("iri"));
        assertEquals("A pizza with no meat.", definition.get("was"));
        assertEquals("A pizza whose toppings are all vegetarian.", definition.get("now"));
        assertEquals("Names the genus.", definition.get("why"));
        assertEquals("accepted", definition.get("decision"));
        assertEquals("", definition.get("reasoner"));
        assertEquals("", definition.get("problem"));
        String adds = definition.get("adds");
        assertTrue(adds.startsWith("AnnotationAssertion("), adds);
        assertTrue(adds.contains("<http://purl.obolibrary.org/obo/IAO_0000115>"), adds);
        assertTrue(adds.contains("<" + MiniPizza.iri("VegetarianPizza") + ">"), adds);
        assertTrue(adds.contains("\"A pizza whose toppings are all vegetarian.\""), adds);
        assertEquals("", definition.get("removes"), "a set's old values are in was");

        Map<String, String> synonym = rows.get(1);
        assertEquals("Add a synonym", synonym.get("kind"));
        assertEquals("veggie pie", synonym.get("now"));
        assertEquals("rejected", synonym.get("decision"));
        assertTrue(synonym.get("adds").contains("\"veggie pie\""), synonym.get("adds"));

        Map<String, String> added = rows.get(2);
        assertEquals("Add an axiom", added.get("kind"));
        assertEquals("'vegetarian pizza' SubClassOf hasTopping some 'cheese topping'",
                added.get("now"));
        assertEquals("revision asked", added.get("decision"));
        assertEquals(check.describe(), added.get("reasoner"));
        assertTrue(added.get("adds").startsWith("SubClassOf("), added.get("adds"));
        assertTrue(added.get("adds").contains("<" + MiniPizza.iri("CheeseTopping") + ">"),
                added.get("adds"));
        assertEquals("", added.get("removes"));

        Map<String, String> notThere = rows.get(3);
        assertEquals("Set the label", notThere.get("kind"));
        assertEquals("calzone of the moon", notThere.get("term"));
        assertEquals("cannot be applied", notThere.get("decision"));
        assertEquals(offered.get(3).getProblem(), notThere.get("problem"));
        assertEquals("", notThere.get("decided"));
        assertEquals("", notThere.get("adds"), "nothing resolved, nothing to add");

        Map<String, String> comment = rows.get(4);
        assertEquals("Set the comment", comment.get("kind"));
        assertEquals("not decided", comment.get("decision"));
        assertEquals("", comment.get("decided"));
    }

    /**
     * The 1.158.0 review: a spreadsheet calculates what starts with =, +, - or @, whoever wrote it.
     * A model's "=HYPERLINK(...)" would have become a link in the opened table, and a question
     * written as a list, "- thin base", an error. Such a value is kept as text by an apostrophe
     * before it, and read back as it was.
     */
    @Test
    void aValueASpreadsheetWouldCalculateIsWrittenAsText() throws IOException {
        List<String> values = Arrays.asList("=HYPERLINK(\"https://example.org\",\"see\")",
                "- thin base\n- deep pan base", "+1", "@SUM(A1)", " =1+1", "\t=1+1", "'=1+1", "''-1",
                "'thin base' SubClassOf Pizza", "a = b", "'", "");
        List<Map<String, String>> rows = new ArrayList<Map<String, String>>();
        for (String value : values) {
            Map<String, String> row = new LinkedHashMap<String, String>();
            row.put("turn", "1");
            row.put("question", value);
            rows.add(row);
        }

        String text = DecisionTable.text(Arrays.asList("turn", "question"), rows);

        assertEquals("turn\tquestion\n"
                + "1\t\"'=HYPERLINK(\"\"https://example.org\"\",\"\"see\"\")\"\n"
                + "1\t\"'- thin base\n- deep pan base\"\n"
                + "1\t'+1\n"
                + "1\t'@SUM(A1)\n"
                + "1\t' =1+1\n"
                + "1\t\"'\t=1+1\"\n"
                + "1\t''=1+1\n"
                + "1\t'''-1\n"
                + "1\t'thin base' SubClassOf Pizza\n"
                + "1\ta = b\n"
                + "1\t'\n"
                + "1\t\n", text);
        List<String> back = new ArrayList<String>();
        for (Map<String, String> row : DecisionTable.read(text)) {
            back.add(row.get("question"));
        }
        assertEquals(values, back);
    }

    /**
     * C1 (1.158.0): a new class's row says what it adds - its declaration, its label and its
     * parent - under the IRI the card has: provisional until it is accepted.
     */
    @Test
    void aNewClassIsRecordedWithWhatItAdds() {
        Turn turn = answered(QUESTION, block("action: add-class\nsubject: thin base\n"
                + "parent: Pizza\nreason: Bases differ."));

        Map<String, String> row = DecisionTable.rows(Arrays.asList(turn), proposal -> null)
                .get(0);

        assertEquals("Add a class", row.get("kind"));
        assertEquals("thin base", row.get("term"));
        assertTrue(row.get("iri").startsWith("urn:ontoboard:proposed:"), row.get("iri"));
        assertEquals("", row.get("was"));
        assertEquals("'thin base' SubClassOf Pizza", row.get("now"));
        assertEquals("Bases differ.", row.get("why"));
        assertEquals("not decided", row.get("decision"));
        String[] adds = row.get("adds").split("\n");
        assertEquals(3, adds.length, row.get("adds"));
        assertTrue(adds[0].startsWith("Declaration(Class(<urn:ontoboard:proposed:"), adds[0]);
        assertTrue(adds[1].contains("rdfs:label") && adds[1].contains("\"thin base\"@en"),
                adds[1]);
        assertTrue(adds[2].startsWith("SubClassOf(<urn:ontoboard:proposed:"), adds[2]);
        assertTrue(adds[2].contains("<" + MiniPizza.iri("Pizza") + ">"), adds[2]);
    }

    /**
     * N9 (1.158.0): changes accepted together keep a row each, decided at one moment, and say how
     * many the one Accept applied; one accepted on its own says nothing there.
     */
    @Test
    void changesAcceptedTogetherSayHowMany() {
        Turn turn = answered(QUESTION, REPLY);
        long decided = System.currentTimeMillis() - 60_000L;
        for (int i : new int[] {0, 1, 2, 4}) {
            turn.replaceProposal(turn.getProposals().get(i).acceptedTogether(4, decided));
        }
        Turn alone = answered(QUESTION, block("action: add\nsubject: vegetarian pizza\n"
                + "property: synonym\nvalue: veggie pie"));
        alone.replaceProposal(alone.getProposals().get(0).withStatus(Proposal.Status.ACCEPTED));

        List<Map<String, String>> rows = DecisionTable.rows(Arrays.asList(turn, alone),
                proposal -> null);

        assertEquals(DecisionTable.COLUMNS.indexOf("decided") + 1,
                DecisionTable.COLUMNS.indexOf("together"), DecisionTable.COLUMNS.toString());
        for (int i : new int[] {0, 1, 2, 4}) {
            assertEquals("accepted", rows.get(i).get("decision"));
            assertEquals(iso(decided), rows.get(i).get("decided"));
            assertEquals("4", rows.get(i).get("together"));
        }
        assertEquals("", rows.get(3).get("together"), "the one that cannot be applied");
        assertEquals("accepted", rows.get(5).get("decision"));
        assertEquals("", rows.get(5).get("together"), "accepted on its own");
    }

    /**
     * N11 (1.158.0): a new class renamed on the board before it was accepted keeps one row, under
     * the name it was made with, and says what the person changed in a column of its own, after
     * together. The change that only shows the new name says nothing there.
     */
    @Test
    void anEditBeforeAcceptingIsRecorded() {
        Turn turn = answered(QUESTION, block("action: add-class\nsubject: thin base\nparent: Pizza")
                + block("action: add-axiom\n"
                        + "axiom: 'thin base' SubClassOf hasTopping some 'cheese topping'"));
        ProposalValidator.Renaming renaming = ProposalValidator.rename(pizza, turn.getProposals(),
                turn.getProposals().get(0), "crust");
        assertNull(renaming.getWhy(), renaming.getWhy());
        for (Proposal changed : renaming.getChanged()) {
            turn.replaceProposal(changed);
        }
        turn.replaceProposal(turn.getProposals().get(0).withStatus(Proposal.Status.ACCEPTED));

        List<Map<String, String>> rows = DecisionTable.rows(Arrays.asList(turn), proposal -> null);

        assertEquals(DecisionTable.COLUMNS.indexOf("together") + 1,
                DecisionTable.COLUMNS.indexOf("edited"), DecisionTable.COLUMNS.toString());
        Map<String, String> renamed = rows.get(0);
        assertEquals(DecisionTable.COLUMNS, new ArrayList<String>(renamed.keySet()));
        assertEquals("crust", renamed.get("term"));
        assertEquals("crust SubClassOf Pizza", renamed.get("now"));
        assertEquals("accepted", renamed.get("decision"));
        assertEquals("renamed from 'thin base'", renamed.get("edited"));
        assertTrue(renamed.get("adds").contains("\"crust\"@en"), renamed.get("adds"));
        assertEquals("crust SubClassOf hasTopping some 'cheese topping'", rows.get(1).get("now"));
        assertEquals("", rows.get(1).get("edited"), "shown with the new name; nobody edited it");
    }

    /**
     * N12 (1.158.0): the chips the question was sent with, one per line, after the question - so
     * a change proposed from a result names it.
     */
    @Test
    void theContextTheQuestionWasSentWithIsRecorded() {
        String reply = block("action: set\nsubject: vegetarian pizza\nproperty: definition\n"
                + "value: A pizza whose toppings are all vegetarian.");
        Turn turn = new Turn("Explain this result.", Arrays.asList("Result: Build failed",
                "vegetarian pizza"), "Ollama", "ollama qwen2.5:7b");
        turn.append(reply);
        turn.finish(new Reply(reply, 1840, 96, "stop", 4200));
        turn.setProposals(new ProposalValidator(pizza).validateAll(ProposalBlock.parse(reply)));

        List<Map<String, String>> rows = DecisionTable.rows(Arrays.asList(turn), proposal -> null);

        assertEquals(DecisionTable.COLUMNS.indexOf("question") + 1,
                DecisionTable.COLUMNS.indexOf("context"), DecisionTable.COLUMNS.toString());
        assertEquals(DecisionTable.COLUMNS, new ArrayList<String>(rows.get(0).keySet()));
        assertEquals("Result: Build failed\nvegetarian pizza", rows.get(0).get("context"));
        assertEquals("vegetarian pizza", DecisionTable.rows(Arrays.asList(answered(QUESTION,
                REPLY)), p -> null).get(0).get("context"));
    }

    /** Turns are numbered from 1 as the Markdown numbers them, and a turn without cards has no row. */
    @Test
    void rowsAreNumberedByTheirTurn() {
        Turn plain = answered("What is a pizza?", "A dish.");
        Turn second = answered(QUESTION, REPLY);

        List<Map<String, String>> rows = DecisionTable.rows(Arrays.asList(plain, second),
                proposal -> null);

        assertEquals(5, rows.size());
        assertEquals("2", rows.get(0).get("turn"));
    }

    @Test
    void textWithTabsLineBreaksQuotesAndNonAsciiReadsBackExactly() throws IOException {
        Map<String, String> row = new LinkedHashMap<String, String>();
        for (String column : DecisionTable.COLUMNS) {
            row.put(column, "");
        }
        String question = "Is \"∃ hasTopping\" right?\tTab,\nnew line,\r\nand ü; \"quoted\"";
        row.put("question", question);
        row.put("now", "a\tb");
        row.put("adds", "SubClassOf(<http://e.org/a> <http://e.org/b>)\nSubClassOf(<http://e.org/c>"
                + " <http://e.org/d>)");
        row.put("why", "\"");

        String text = DecisionTable.text(Collections.singletonList(row));
        List<Map<String, String>> back = DecisionTable.read(text);

        assertEquals(1, back.size());
        assertEquals(row, back.get(0));
        assertEquals(String.join("\t", DecisionTable.COLUMNS), text.substring(0,
                text.indexOf('\n')), "the header row names the columns");
    }

    /** A colleague's table from another version: an extra column, two swapped. */
    @Test
    void columnsAreReadByName() throws IOException {
        String text = "decision\tturn\tsomething new\tkind\n"
                + "accepted\t3\t42\tSet the label\n";

        List<Map<String, String>> rows = DecisionTable.read(text);

        assertEquals(1, rows.size());
        assertEquals("accepted", rows.get(0).get("decision"));
        assertEquals("3", rows.get(0).get("turn"));
        assertEquals("Set the label", rows.get(0).get("kind"));
        assertEquals("", rows.get(0).get("model"), "a column the table lacks reads empty");
    }

    @Test
    void aTableCutShortSaysWhereItStopped() {
        String text = "turn\tquestion\n1\t\"never closed\n2\tsecond\n";

        IOException stopped = assertThrows(IOException.class, () -> DecisionTable.read(text));

        assertTrue(stopped.getMessage().contains("line 2"), stopped.getMessage());
    }

    /** A decision's row names the prompt that asked for it: the task and its prompt's hash. */
    @Test
    void aRowNamesItsPrompt() {
        Turn asked = answered(QUESTION, REPLY);
        asked.setTask(new de.fizkarlsruhe.ise.ontoboard.assistant.tasks.TaskUse(
                "suggest-definition", "a1b2c3d4", false));
        Turn typed = answered(QUESTION, REPLY);
        assertEquals("suggest-definition@a1b2c3d4",
                DecisionTable.rows(Arrays.asList(asked), proposal -> null).get(0).get("prompt"));
        assertEquals("", DecisionTable.rows(Arrays.asList(typed), proposal -> null).get(0)
                .get("prompt"), "a question typed by the person");
    }

    /** A test card's row: the kind, the question, and the file it writes (1.159.0, C4). */
    @Test
    void aTestCardsRow() {
        Turn turn = answered("Write a test.", block("action: add-test\n"
                + "question: Every kind of vegetarian pizza has some topping\n"
                + "template: Every kind of <class> has some <property>\n"
                + "class: vegetarian pizza\nproperty: hasTopping"));
        Map<String, String> row = DecisionTable.rows(Arrays.asList(turn), proposal -> null)
                .get(0);
        org.junit.jupiter.api.Assertions.assertAll(
                () -> assertEquals("Write a test", row.get("kind")),
                () -> assertEquals("Every kind of vegetarian pizza has some topping",
                        row.get("term")),
                () -> assertEquals("src/sparql/every_kind_of_vegetarian_pizza_has_some_topping.rq",
                        row.get("now")));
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

    /**
     * C3 (1.159.0): a reuse card's row names the term, its source and method, and adds its
     * declaration: still in effect while the imports bring the term.
     */
    @Test
    void aReuseCardsRow() {
        Map<String, String> row = DecisionTable.rows(Arrays.asList(reused()), proposal -> null)
                .get(0);
        org.junit.jupiter.api.Assertions.assertAll(
                () -> assertEquals("Reuse a term", row.get("kind")),
                () -> assertEquals("pizza topping", row.get("term")),
                () -> assertEquals("http://example.org/kitchen#pizza_topping", row.get("iri")),
                () -> assertEquals("https://example.org/kitchen.owl, MIREOT", row.get("now")),
                () -> assertTrue(String.valueOf(row.get("adds")).contains(
                        "Declaration(Class(<http://example.org/kitchen#pizza_topping>))"),
                        String.valueOf(row.get("adds"))));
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

    /**
     * S5 (1.159.0, C5): a sheet card's row - "Change a sheet", where (the row and its heading, or
     * a new row), what the cell held and what it holds now; it adds and removes no axiom.
     */
    @Test
    void aSheetCardsRow() {
        String reply = "I suggest:\n" + block("action: set-cell\nsheet: pizzas\nrow: 4\n"
                + "heading: Toppings\nwas: nothing called this\nvalue: mushroom\n"
                + "reason: The row names no topping.")
                + block("action: add-row\nsheet: pizzas\ncell Label: hawaii\n"
                        + "cell Kind: ex:Pizza");
        List<Map<String, String>> rows = DecisionTable.rows(Arrays.asList(answered(
                "Fix the sheet.", reply)), proposal -> null);
        Map<String, String> cell = rows.get(0);
        Map<String, String> added = rows.get(1);
        org.junit.jupiter.api.Assertions.assertAll(
                () -> assertEquals("Change a sheet", cell.get("kind")),
                () -> assertEquals("row 4 of pizzas, Toppings", cell.get("term")),
                () -> assertEquals("", cell.get("iri")),
                () -> assertEquals("nothing called this", cell.get("was")),
                () -> assertEquals("mushroom", cell.get("now")),
                () -> assertEquals("The row names no topping.", cell.get("why")),
                () -> assertEquals("", cell.get("adds")),
                () -> assertEquals("", cell.get("removes")),
                () -> assertEquals("Change a sheet", added.get("kind")),
                () -> assertEquals("the new row \"hawaii\" of pizzas", added.get("term")),
                () -> assertEquals("", added.get("was")),
                () -> assertEquals("Label: hawaii | Kind: ex:Pizza", added.get("now")));
    }

    /**
     * M16 (1.160.0): a new row is named by its label - "the new row "hawaii" of pizza-extras" -
     * whichever cell holds it; only a row without a label cell is "a new row of" its sheet.
     */
    @Test
    void anAcceptedRowIsNamedByItsLabel() {
        String reply = "I suggest:\n" + block("action: add-row\nsheet: pizza-extras\n"
                + "cell Kind: ex:Pizza\ncell pizza label: hawaii")
                + block("action: add-row\nsheet: pizza-extras\ncell Kind: ex:Pizza");
        List<Map<String, String>> rows = DecisionTable.rows(Arrays.asList(answered(
                "Add a pizza.", reply)), proposal -> null);

        assertEquals("the new row \"hawaii\" of pizza-extras", rows.get(0).get("term"));
        assertEquals("a new row of pizza-extras", rows.get(1).get("term"));
    }

    /** C3 (1.159.0): a pattern's term is brought by the pattern library: its row says so. */
    @Test
    void aLibraryCardsRowNamesThePattern() {
        Map<String, String> row = DecisionTable.rows(Arrays.asList(fromTheLibrary()),
                proposal -> null).get(0);
        assertEquals("the pattern library: price", row.get("now"));
    }
}

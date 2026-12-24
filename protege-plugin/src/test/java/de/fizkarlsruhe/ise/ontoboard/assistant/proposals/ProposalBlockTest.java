package de.fizkarlsruhe.ise.ontoboard.assistant.proposals;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The line format the fixed rules ask for, read as models actually write it. */
class ProposalBlockTest {

    /** The maintainer's own case: a definition for pizza's Concept, as a card to accept. */
    @Test
    void parsesTheConceptExample() {
        String reply = "Here is a definition in genus-differentia form.\n\n"
                + "```ontoboard-proposal\n"
                + "action: set\n"
                + "subject: Concept\n"
                + "property: definition\n"
                + "value: An entity that classifies other entities by a shared meaning.\n"
                + "reason: Concept has no definition yet.\n"
                + "```\n";

        List<Proposal> found = ProposalBlock.parse(reply);

        assertEquals(1, found.size());
        Proposal proposal = found.get(0);
        assertEquals(Proposal.Action.SET, proposal.getAction());
        assertEquals("Concept", proposal.getSubject());
        assertEquals(Proposal.Property.DEFINITION, proposal.getProperty());
        assertEquals("An entity that classifies other entities by a shared meaning.",
                proposal.getValue());
        assertEquals("Concept has no definition yet.", proposal.getReason());
        assertNull(proposal.getLanguage());
        assertEquals(Proposal.Status.OFFERED, proposal.getStatus());
    }

    @Test
    void aBlockCutOffIsIgnored() {
        String reply = "```ontoboard-proposal\naction: add\nsubject: x\nproperty: synonym\n"
                + "value: y\n```\nand\n```ontoboard-proposal\naction: set\nsubject: z\n";

        List<Proposal> found = ProposalBlock.parse(reply);

        assertEquals(1, found.size());
        assertEquals("x", found.get(0).getSubject());
    }

    @Test
    void twoBlocksGiveTwoProposals() {
        String reply = "```ontoboard-proposal\naction: remove-axiom\n"
                + "axiom: Naples hasPrice \"9.50\"^^xsd:decimal\n```\n"
                + "```ontoboard-proposal\naction: add\nsubject: x\nproperty: example\n"
                + "value: y\n```";

        List<Proposal> found = ProposalBlock.parse(reply);

        assertEquals(2, found.size());
        assertEquals(Proposal.Action.REMOVE_AXIOM, found.get(0).getAction());
        assertEquals("Naples hasPrice \"9.50\"^^xsd:decimal", found.get(0).getAxiom());
        assertEquals(Proposal.Property.EXAMPLE, found.get(1).getProperty());
    }

    @Test
    void keysAreCaseInsensitiveAndAValueContinuesOverLines() {
        String reply = "```ontoboard-proposal\nAction: SET\nSubject: vegetarian pizza\n"
                + "Property: Label\nLanguage: de\nValue: first line\n  second line\n```";

        Proposal proposal = ProposalBlock.parse(reply).get(0);

        assertEquals(Proposal.Action.SET, proposal.getAction());
        assertEquals(Proposal.Property.LABEL, proposal.getProperty());
        assertEquals("de", proposal.getLanguage());
        assertEquals("first line\nsecond line", proposal.getValue());
    }

    @Test
    void quotesAroundAValueAreDropped() {
        String reply = "```ontoboard-proposal\naction: add\nsubject: `cheese topping`\n"
                + "property: synonym\nvalue: \"cheese\"\n```";

        Proposal proposal = ProposalBlock.parse(reply).get(0);

        assertEquals("cheese topping", proposal.getSubject());
        assertEquals("cheese", proposal.getValue());
    }

    @Test
    void anUnknownActionOrPropertyIsKeptAsWritten() {
        String reply = "```ontoboard-proposal\naction: rename\nsubject: x\nproperty: colour\n"
                + "value: y\n```";

        Proposal proposal = ProposalBlock.parse(reply).get(0);

        assertNull(proposal.getAction());
        assertEquals("rename", proposal.getActionText());
        assertNull(proposal.getProperty());
        assertEquals("colour", proposal.getPropertyText());
    }

    /** 1.139.0: a replacement names the axiom it replaces and the one it puts in its place. */
    @Test
    void aReplacementReadsItsTwoAxioms() {
        Proposal proposal = ProposalBlock.parse("```ontoboard-proposal\naction: replace-axiom\n"
                + "axiom: hasPrice Range: xsd:float\nwith: hasPrice Range: xsd:decimal\n"
                + "reason: the prices are decimals\n```").get(0);

        assertEquals(Proposal.Action.REPLACE_AXIOM, proposal.getAction());
        assertEquals("hasPrice Range: xsd:float", proposal.getAxiom());
        assertEquals("hasPrice Range: xsd:decimal", proposal.getWith());
    }

    @Test
    void anAdditionIsRead() {
        Proposal proposal = ProposalBlock.parse("```ontoboard-proposal\naction: add-axiom\n"
                + "axiom: 'vegetarian pizza' SubClassOf hasTopping some 'cheese topping'\n```")
                .get(0);

        assertEquals(Proposal.Action.ADD_AXIOM, proposal.getAction());
        assertEquals("'vegetarian pizza' SubClassOf hasTopping some 'cheese topping'",
                proposal.getAxiom());
    }

    @Test
    void eachProposalHasItsOwnId() {
        String block = "```ontoboard-proposal\naction: add\nsubject: x\nproperty: example\n"
                + "value: y\n```\n";

        List<Proposal> found = ProposalBlock.parse(block + block);

        assertFalse(found.get(0).getId() == found.get(1).getId());
    }

    @Test
    void withoutBlocksKeepsTheProseAndACutOffBlock() {
        String reply = "Before.\n```ontoboard-proposal\naction: add\nsubject: x\n"
                + "property: example\nvalue: y\n```\nAfter.\n```ontoboard-proposal\naction: se";

        String shown = ProposalBlock.withoutBlocks(reply);

        assertTrue(shown.startsWith("Before."), shown);
        assertTrue(shown.contains("After."), shown);
        assertFalse(shown.contains("subject: x"), shown);
        assertTrue(shown.contains("action: se"), shown);
    }

    /**
     * A test card (1.159.0, C4): the question, a template and its terms by name - or SPARQL
     * over several lines instead.
     */
    @Test
    void anAddTestBlockIsRead() {
        List<Proposal> read = ProposalBlock.parse("```ontoboard-proposal\naction: add-test\n"
                + "question: Every kind of vegetarian pizza has some topping\n"
                + "template: Every kind of <class> has some <property>\n"
                + "class: vegetarian pizza\nproperty: hasTopping\nreason: It is not asked yet.\n"
                + "```\n```ontoboard-proposal\naction: add-test\nquestion: Nothing is a city\n"
                + "sparql: SELECT ?term WHERE {\n  ?term a <http://example.org/City> .\n}\n"
                + "reason: Written by hand.\n```\n");
        assertEquals(2, read.size());
        Proposal template = read.get(0);
        Proposal sparql = read.get(1);
        org.junit.jupiter.api.Assertions.assertAll(
                () -> assertEquals(Proposal.Action.ADD_TEST, template.getAction()),
                () -> assertEquals("Every kind of vegetarian pizza has some topping",
                        template.getTest().getQuestion()),
                () -> assertEquals("Every kind of <class> has some <property>",
                        template.getTest().getTemplateText()),
                () -> assertEquals("vegetarian pizza", template.getTest().getClassName()),
                () -> assertEquals("hasTopping", template.getPropertyText()),
                () -> assertEquals("SELECT ?term WHERE {\n?term a <http://example.org/City> .\n}",
                        sparql.getTest().getSparql()),
                () -> assertEquals("Written by hand.", sparql.getReason()));
    }

    /**
     * 1.160.0, Phase 2's end (F7): Claude names a template's terms by the template's own words,
     * and the two-class templates say "&lt;second class&gt;". Its "second class: menu price" was
     * read as a second line of the property, and the card "could not be applied": "has
     * price\nsecond class: menu price" is not in this ontology. Claude's card, word for word
     * (2026-12-21, 15:56), then the other spellings of the key.
     */
    @Test
    void aSecondClassIsReadByTheTemplatesOwnWords() {
        Proposal card = ProposalBlock.parse("```ontoboard-proposal\naction: add-test\n"
                + "question: Every kind of pizza has a menu price\n"
                + "template: Every kind of <class> has some <property> that is a <second class>\n"
                + "class: pizza\nproperty: has price\nsecond class: menu price\n"
                + "reason: \"Which pizzas cost less than 10 euros?\" can only be answered if pizzas"
                + " have a menu price; this checks that first.\n```\n").get(0);
        org.junit.jupiter.api.Assertions.assertAll(
                () -> assertEquals("pizza", card.getTest().getClassName()),
                () -> assertEquals("has price", card.getPropertyText()),
                () -> assertEquals("menu price", card.getTest().getSecond()));
        for (String key : new String[] {"Second class", "second_class", "second-class",
            "second"}) {
            Proposal spelt = ProposalBlock.parse("```ontoboard-proposal\naction: add-test\n"
                    + "question: Nothing is both a pizza and a topping\n"
                    + "template: Nothing is both a <class> and a <second class>\n"
                    + "class: pizza\n" + key + ": topping\n```\n").get(0);
            assertEquals("topping", spelt.getTest().getSecond(), key);
        }
    }

    /** C3 (1.159.0): a reuse card's term and method, which are keys in a reuse block only. */
    @Test
    void aReuseBlockIsRead() {
        List<Proposal> read = ProposalBlock.parse("```ontoboard-proposal\naction: reuse\n"
                + "term: http://example.org/kitchen#pizza_topping\nmethod: MIREOT\n"
                + "reason: It is what a topping is.\n```\n```ontoboard-proposal\naction: set\n"
                + "subject: pizza\nproperty: comment\nvalue: Tasty.\nterm: none\n```\n");
        assertEquals(2, read.size());
        Proposal reuse = read.get(0);
        org.junit.jupiter.api.Assertions.assertAll(
                () -> assertEquals(Proposal.Action.REUSE, reuse.getAction()),
                () -> assertEquals("http://example.org/kitchen#pizza_topping",
                        reuse.getReuse().getTerm()),
                () -> assertEquals("MIREOT", reuse.getReuse().getMethodText()),
                () -> assertEquals("It is what a topping is.", reuse.getReason()),
                () -> assertEquals("Tasty.\nterm: none", read.get(1).getValue(),
                        "\"term:\" continues another card's value"));
    }

    /**
     * S5 (1.159.0, C5): a sheet card - its sheet, row, heading and what the cell held; a new row's
     * cells, one "cell <heading>:" line each, the heading as written, even one called "value".
     */
    @Test
    void aSheetCardsCellsKeepTheirHeadings() {
        List<Proposal> read = ProposalBlock.parse("```ontoboard-proposal\naction: add-row\n"
                + "sheet: pizzas\ncell Label: hawaii\ncell Has Topping: tomato\n"
                + "  and pineapple\ncell value: 9\nreason: On the menu.\n```\n"
                + "```ontoboard-proposal\naction: set-cell\nsheet: pizzas\nrow: 4\n"
                + "heading: Toppings\nwas:\nvalue: tomato\n```\n");
        assertEquals(Proposal.Action.ADD_ROW, read.get(0).getAction());
        ProposedSheetChange row = read.get(0).getSheetChange();
        assertEquals("pizzas", row.getSheet());
        Map<String, String> cells = new LinkedHashMap<String, String>();
        cells.put("Label", "hawaii");
        cells.put("Has Topping", "tomato\nand pineapple");
        cells.put("value", "9");
        assertEquals(cells, row.getCells());
        assertEquals("On the menu.", read.get(0).getReason());

        assertEquals(Proposal.Action.SET_CELL, read.get(1).getAction());
        ProposedSheetChange cell = read.get(1).getSheetChange();
        assertEquals("pizzas", cell.getSheet());
        assertEquals(4, cell.getRow());
        assertEquals("Toppings", cell.getHeading());
        assertEquals("", cell.getWas());
        assertEquals("tomato", read.get(1).getValue());
    }

    /**
     * A heading may hold a colon (1.160.0, M22): "cell rdfs:label: hawaii" was read as the heading
     * "rdfs" holding "label: hawaii", and the sheet had no column headed rdfs. A heading ends at
     * the first colon followed by a space; at the first colon where there is none.
     */
    @Test
    void aCellHeadingMayHoldAColon() {
        List<Proposal> read = ProposalBlock.parse("```ontoboard-proposal\naction: add-row\n"
                + "sheet: pizzas\ncell rdfs:label: hawaii\ncell Label: a: b\n"
                + "cell Kind:ex:Pizza\nreason: On the menu.\n```\n");
        Map<String, String> cells = new LinkedHashMap<String, String>();
        cells.put("rdfs:label", "hawaii");
        cells.put("Label", "a: b");
        cells.put("Kind", "ex:Pizza");
        assertEquals(cells, read.get(0).getSheetChange().getCells());
    }
}

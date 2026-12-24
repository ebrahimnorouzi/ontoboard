package de.fizkarlsruhe.ise.ontoboard.assistant.roles;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.assistant.chat.NeedBlock;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.Proposal;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.ProposalBlock;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The rules every request carries: their examples are what OntoBoard itself reads. */
class FixedRulesTest {

    /** A model copies the example; the example must therefore be a block OntoBoard parses. */
    @Test
    void theProposalExamplesAreBlocksOntoBoardReads() {
        List<Proposal> examples = ProposalBlock.parse(FixedRules.text());

        assertEquals(8, examples.size());
        assertEquals(Proposal.Action.SET, examples.get(0).getAction());
        assertEquals(Proposal.Property.DEFINITION, examples.get(0).getProperty());
        assertEquals(Proposal.Action.ADD_AXIOM, examples.get(1).getAction());
        assertEquals(Proposal.Action.REMOVE_AXIOM, examples.get(2).getAction());
        assertEquals(Proposal.Action.REPLACE_AXIOM, examples.get(3).getAction());
        assertTrue(examples.get(3).getWith() != null && !examples.get(3).getWith().isEmpty());
        // C1 (1.158.0): a new class, under its parent.
        assertEquals(Proposal.Action.ADD_CLASS, examples.get(4).getAction());
        assertTrue(examples.get(4).getParent() != null && !examples.get(4).getParent().isEmpty());
        // C4 (1.159.0): a test, from a template and its terms.
        assertEquals(Proposal.Action.ADD_TEST, examples.get(5).getAction());
        assertEquals("Every kind of pizza has some topping",
                examples.get(5).getTest().getQuestion());
        assertTrue(examples.get(5).getTest().getTemplateText() != null);
        // C3 (1.159.0): a term to reuse, by a candidate's IRI.
        assertEquals(Proposal.Action.REUSE, examples.get(6).getAction());
        assertTrue(examples.get(6).getReuse().getTerm() != null
                && examples.get(6).getReuse().getTerm().startsWith("http"));
        // C6 (1.159.0): a step run, by the id "Project state" gives it.
        assertEquals(Proposal.Action.RUN, examples.get(7).getAction());
        assertEquals("no-test", examples.get(7).getStep().getId());
    }

    /** C6 (1.159.0): a step card runs only a step "Project state" offers. */
    @Test
    void theRulesSayOnlyAnOfferedStepIsRun() {
        String rules = FixedRules.text();

        assertTrue(rules.contains("\"Project state\""), rules);
        assertTrue(rules.contains("Propose only a step it offers"), rules);
        assertTrue(rules.contains("or `run`"), rules);
    }

    /** C3 (1.159.0): a reuse card chooses among the terms found, and never names one. */
    @Test
    void theRulesSayATermToReuseIsChosenAmongThoseFound() {
        String rules = FixedRules.text();

        assertTrue(rules.contains("Terms to reuse"), rules);
        assertTrue(rules.contains("never name another"), rules);
    }

    /**
     * 1.160.0, M14: the size of what Import terms brings is known only once it is extracted, so
     * the rules ask the model not to guess it.
     */
    @Test
    void theRulesSayAModulesSizeIsNotGuessed() {
        String rules = FixedRules.text();

        assertTrue(rules.contains("never guess how many axioms"), rules);
    }

    /** C1 (1.158.0): the rules name both new actions and say how a small hierarchy is written. */
    @Test
    void theRulesSayHowNewTermsAreProposed() {
        String rules = FixedRules.text();

        assertTrue(rules.contains("add-class"), rules);
        assertTrue(rules.contains("add-relation"), rules);
        assertTrue(rules.contains("together on the board"), rules);
        // The 1.158.0 review: a label block beside an add-class block gave the class two labels.
        assertTrue(rules.contains("The name is also the new term's English label"), rules);
    }

    /** 1.139.0: the repair question allows a change, not only a removal. */
    @Test
    void theRepairQuestionAllowsAReplacement() {
        String asked = de.fizkarlsruhe.ise.ontoboard.assistant.session.Questions.whyInconsistent();

        assertTrue(asked.contains("replace-axiom"), asked);
        assertTrue(asked.contains("remove-axiom"), asked);
    }

    @Test
    void theNeedExampleIsStillABlockOntoBoardReads() {
        assertTrue(NeedBlock.parse(FixedRules.text()).contains("hasTopping"));
    }

    @Test
    void theRulesSayAProposalIsNotAChange() {
        String rules = FixedRules.text();

        assertTrue(rules.contains("ontoboard-proposal"), rules);
        assertTrue(rules.contains("never say it is done"), rules);
    }
}

package de.fizkarlsruhe.ise.ontoboard.assistant.proposals;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.assistant.MiniPizza;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.model.EntityType;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLOntology;

/**
 * C1 (1.158.0): an answer may add classes and relations, and its other blocks may use them by the
 * names it gave them. Nothing is declared until a person accepts: until then a new term has a
 * provisional IRI that only the answer's own blocks know.
 */
class ProposedTermsTest {

    static String block(String body) {
        return "```ontoboard-proposal\n" + body + "\n```\n";
    }

    /** A small hierarchy under a new class, a new relation, and an axiom using both. */
    static final String HIERARCHY = "Three classes and a relation.\n"
            + block("action: add-class\nsubject: pizza base\nparent: Thing")
            + block("action: add-class\nsubject: thin base\nparent: pizza base")
            + block("action: add-class\nsubject: deep pan base\nparent: 'pizza base'")
            + block("action: add-relation\nsubject: has base")
            + block("action: add-axiom\naxiom: Pizza SubClassOf 'has base' some 'pizza base'");

    private final OWLOntology pizza = MiniPizza.load();
    private final OWLDataFactory factory = pizza.getOWLOntologyManager().getOWLDataFactory();

    @Test
    void anAnswersNewClassesAreKnownToItsOtherBlocks() {
        List<Proposal> checked = new ProposalValidator(pizza)
                .validateAll(ProposalBlock.parse(HIERARCHY));

        assertEquals(5, checked.size());
        for (Proposal proposal : checked) {
            assertEquals(Proposal.Status.OFFERED, proposal.getStatus(),
                    proposal + ": " + proposal.getProblem());
        }
        ProposedTerms terms = ProposedTerms.of(checked);
        IRI base = checked.get(0).getSubjectIri();
        IRI hasBase = checked.get(3).getSubjectIri();
        assertTrue(ProposedTerms.isProposed(base), String.valueOf(base));
        assertTrue(ProposedTerms.isProposed(hasBase), String.valueOf(hasBase));
        assertEquals("pizza base", terms.name(base));
        assertEquals(base, terms.iri("Pizza  Base", EntityType.CLASS), "named as the parser names");
        assertNull(terms.iri("pizza base", EntityType.OBJECT_PROPERTY), "a class is no relation");
        assertEquals(EntityType.OBJECT_PROPERTY, terms.type(hasBase));
        assertNull(checked.get(0).getParentIri(), "Thing is no parent to write");
        assertEquals(base, checked.get(1).getParentIri());
        assertEquals(base, checked.get(2).getParentIri(), "a quoted name is the same name");

        assertEquals(factory.getOWLSubClassOfAxiom(factory.getOWLClass(MiniPizza.iri("Pizza")),
                factory.getOWLObjectSomeValuesFrom(factory.getOWLObjectProperty(hasBase),
                        factory.getOWLClass(base))), checked.get(4).getNewAxiom());
        // The cards read with the names given - never the provisional IRI.
        assertEquals("Pizza SubClassOf 'has base' some 'pizza base'",
                checked.get(4).getShownAxiom());
        assertEquals("'thin base' SubClassOf 'pizza base'", checked.get(1).getShownAxiom());
        assertEquals("Class: 'pizza base'", checked.get(0).getShownAxiom());
        assertEquals("ObjectProperty: 'has base'", checked.get(3).getShownAxiom());
        assertEquals("Add the class thin base, under pizza base", checked.get(1).describe());
        assertEquals("Add the class pizza base", checked.get(0).describe());
        assertEquals("Add the relation has base", checked.get(3).describe());
        assertEquals("Add a class", checked.get(1).kind());
        assertEquals("Add a relation", checked.get(3).kind());
    }

    /** Built again from the checked proposals, the names are the same terms: the IRI is the card's. */
    @Test
    void theNamesAreTheSameTermsWhenReadAgain() {
        List<Proposal> checked = new ProposalValidator(pizza)
                .validateAll(ProposalBlock.parse(HIERARCHY));

        ProposedTerms again = ProposedTerms.of(checked);

        assertEquals(checked.get(1).getSubjectIri(), again.iri("thin base", EntityType.CLASS));
        assertEquals(4, again.names().size());
    }

    /** A card's note names a new class as the answer named it, never by its provisional IRI. */
    @Test
    void aNoteNamesANewClassAsTheAnswerNamedIt() {
        List<Proposal> checked = new ProposalValidator(pizza).validateAll(ProposalBlock.parse(
                block("action: add-class\nsubject: thin base\nparent: Pizza")
                        + block("action: add-axiom\naxiom: 'thin base' SubClassOf hasTopping only"
                                + " 'cheese topping'")));

        assertEquals(Proposal.Status.OFFERED, checked.get(1).getStatus(),
                checked.get(1).getProblem());
        String note = String.join(" ", checked.get(1).getNotes());
        assertTrue(note.contains("says what a thin base's hasTopping may be"), note);
        assertTrue(!note.contains(ProposedTerms.PREFIX), note);
    }
}

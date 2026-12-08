package de.fizkarlsruhe.ise.ontoboard.assistant.proposals;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.semanticweb.owlapi.model.AddAxiom;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAnnotationAssertionAxiom;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLLiteral;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyChange;
import org.semanticweb.owlapi.model.RemoveAxiom;

/**
 * What Accept writes: one change list, so one *Edit → Undo* takes it back.
 *
 * <ul>
 *   <li>{@code set}: the term's values of the property in the proposal's language are removed and
 *       the new one added - the same values the card struck through.</li>
 *   <li>{@code add}: the new value is added.</li>
 *   <li>{@code remove-axiom}: the matched axiom is removed.</li>
 * </ul>
 *
 * <p>What is added carries {@code dcterms:contributor "<provenance>"} as an axiom annotation
 * (spec D5), so the ontology records which suggestions came from a model, and which model.
 */
public final class ProposalChanges {

    static final IRI CONTRIBUTOR = IRI.create("http://purl.org/dc/terms/contributor");

    private ProposalChanges() {
    }

    /**
     * @param proposal validated and OFFERED
     * @param provenance "OntoBoard assistant (ollama qwen2.5:7b)", or null for no annotation
     */
    public static List<OWLOntologyChange> build(OWLOntology ontology, Proposal proposal,
            String provenance) {
        if (proposal.getStatus() != Proposal.Status.OFFERED) {
            throw new IllegalArgumentException("Only an offered proposal is applied: " + proposal);
        }
        List<OWLOntologyChange> changes = new ArrayList<OWLOntologyChange>();
        // The matched axiom as the ontology holds it, its own annotations with it: without them
        // it is another axiom, and removing that would remove nothing.
        OWLAxiom matched = ProposalCheck.removed(proposal);
        if (matched != null) {
            changes.add(new RemoveAxiom(ontology, matched));
        }
        if (proposal.getAction() == Proposal.Action.SET) {
            for (OWLAnnotationAssertionAxiom old : ProposalValidator.inLanguage(
                    ProposalValidator.assertions(ontology, proposal.getSubjectIri(),
                            proposal.getPropertyIri()), proposal.getLanguage())) {
                changes.add(new RemoveAxiom(ontology, old));
            }
        }
        OWLDataFactory factory = ontology.getOWLOntologyManager().getOWLDataFactory();
        for (OWLAxiom added : added(proposal, factory)) {
            changes.add(new AddAxiom(ontology, provenance == null ? added
                    : added.getAnnotatedAxiom(Collections.singleton(factory.getOWLAnnotation(
                            factory.getOWLAnnotationProperty(CONTRIBUTOR),
                            factory.getOWLLiteral(provenance))))));
        }
        return changes;
    }

    /**
     * The axioms the change adds, without annotations: the value as an annotation assertion, or
     * the new axiom (C7, 1.158.0). What a decision's record keeps, to tell later whether an
     * accepted change is still in the ontology. Nothing for a proposal that resolved to no term or
     * axiom.
     */
    public static List<OWLAxiom> added(Proposal proposal, OWLDataFactory factory) {
        Proposal.Action action = proposal.getAction();
        if (action == Proposal.Action.ADD_AXIOM || action == Proposal.Action.REPLACE_AXIOM) {
            return proposal.getNewAxiom() == null ? Collections.<OWLAxiom>emptyList()
                    : Collections.singletonList(proposal.getNewAxiom().getAxiomWithoutAnnotations());
        }
        if ((action != Proposal.Action.SET && action != Proposal.Action.ADD)
                || proposal.getSubjectIri() == null || proposal.getPropertyIri() == null) {
            return Collections.emptyList();
        }
        OWLLiteral value = proposal.getLanguage() == null
                ? factory.getOWLLiteral(proposal.getValueText())
                : factory.getOWLLiteral(proposal.getValueText(), proposal.getLanguage());
        return Collections.<OWLAxiom>singletonList(factory.getOWLAnnotationAssertionAxiom(
                factory.getOWLAnnotationProperty(proposal.getPropertyIri()),
                proposal.getSubjectIri(), value));
    }

    /**
     * The axiom the change removes, without annotations: the matched one of a removal or a
     * replacement (C7, 1.158.0). A set's old values, struck through on the card, are not among
     * them: the record keeps them as the values they were.
     */
    public static List<OWLAxiom> removed(Proposal proposal) {
        OWLAxiom matched = ProposalCheck.removed(proposal);
        return matched == null ? Collections.<OWLAxiom>emptyList()
                : Collections.singletonList(matched.getAxiomWithoutAnnotations());
    }
}

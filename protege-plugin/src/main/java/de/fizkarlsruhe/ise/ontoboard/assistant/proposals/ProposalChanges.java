package de.fizkarlsruhe.ise.ontoboard.assistant.proposals;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.semanticweb.owlapi.model.AddAxiom;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAnnotationAssertionAxiom;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLEntity;
import org.semanticweb.owlapi.model.OWLLiteral;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyChange;
import org.semanticweb.owlapi.model.RemoveAxiom;
import org.semanticweb.owlapi.util.OWLObjectDuplicator;

/**
 * What Accept writes: one change list, so one *Edit → Undo* takes it back.
 *
 * <ul>
 *   <li>{@code set}: the term's values of the property in the proposal's language are removed and
 *       the new one added - the same values the card struck through.</li>
 *   <li>{@code add}: the new value is added.</li>
 *   <li>{@code remove-axiom}: the matched axiom is removed.</li>
 *   <li>{@code add-class} and {@code add-relation} (C1, 1.158.0): the term is declared and
 *       labelled, and a class put under its parent - under the IRI it was minted, never the
 *       provisional one the card had.</li>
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
     * A change naming no term an answer only proposed.
     *
     * @param proposal validated and OFFERED
     * @param provenance "OntoBoard assistant (ollama qwen2.5:7b)", or null for no annotation
     * @throws IllegalStateException when the change names a new term that was not minted
     */
    public static List<OWLOntologyChange> build(OWLOntology ontology, Proposal proposal,
            String provenance) {
        return build(ontology, proposal, provenance, Collections.<IRI, IRI>emptyMap());
    }

    /**
     * @param proposal validated and OFFERED
     * @param provenance "OntoBoard assistant (ollama qwen2.5:7b)", or null for no annotation
     * @param minted the IRI each new term of the answer was minted under (C1, 1.158.0): what is
     *     added is written under those
     * @throws IllegalStateException when a provisional IRI is left over: it is never written
     */
    public static List<OWLOntologyChange> build(OWLOntology ontology, Proposal proposal,
            String provenance, Map<IRI, IRI> minted) {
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
        OWLObjectDuplicator asMinted = new OWLObjectDuplicator(factory, minted);
        for (OWLAxiom proposed : added(proposal, factory)) {
            OWLAxiom added = minted.isEmpty() ? proposed
                    : asMinted.<OWLAxiom>duplicateObject(proposed);
            if (ProposedTerms.usedIn(added)) {
                throw new IllegalStateException("A term this change names was proposed but not"
                        + " minted: " + added);
            }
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
        if (action != null && action.isNewTerm()) {
            return newTerm(proposal, factory);
        }
        if (action == Proposal.Action.REUSE) {
            return reused(proposal, factory);
        }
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
     * A term to reuse (1.159.0, C3): its declaration, which the import brings - in effect while
     * the imports closure declares it. Never applied by the card: Import terms brings it.
     */
    private static List<OWLAxiom> reused(Proposal proposal, OWLDataFactory factory) {
        de.fizkarlsruhe.ise.ontoboard.assistant.reuse.ReuseCandidates.Candidate found =
                proposal.getReuse().getCandidate();
        if (found == null) {
            return Collections.emptyList();
        }
        IRI iri = IRI.create(found.getIri());
        String kind = found.getKind() == null ? "" : found.getKind();
        OWLEntity entity = kind.startsWith("Object") ? factory.getOWLObjectProperty(iri)
                : kind.startsWith("Data") ? factory.getOWLDataProperty(iri)
                : kind.startsWith("Annotation") ? factory.getOWLAnnotationProperty(iri)
                : kind.startsWith("Individual") ? factory.getOWLNamedIndividual(iri)
                : factory.getOWLClass(iri);
        return Collections.<OWLAxiom>singletonList(factory.getOWLDeclarationAxiom(entity));
    }

    /**
     * A new class or relation (C1, 1.158.0): its declaration, its English label - the name the
     * answer gave it - and, for a class with a parent, the class under it. Under the IRI the card
     * has, provisional until minted; nothing for one that resolved to no term.
     */
    private static List<OWLAxiom> newTerm(Proposal proposal, OWLDataFactory factory) {
        IRI iri = proposal.getSubjectIri();
        if (iri == null) {
            return Collections.emptyList();
        }
        boolean isClass = proposal.getAction() == Proposal.Action.ADD_CLASS;
        OWLEntity entity = isClass ? factory.getOWLClass(iri) : factory.getOWLObjectProperty(iri);
        List<OWLAxiom> axioms = new ArrayList<OWLAxiom>();
        axioms.add(factory.getOWLDeclarationAxiom(entity));
        axioms.add(factory.getOWLAnnotationAssertionAxiom(factory.getRDFSLabel(), iri,
                factory.getOWLLiteral(ProposedTerms.spaced(proposal.getSubject()), "en")));
        if (isClass && proposal.getParentIri() != null) {
            axioms.add(factory.getOWLSubClassOfAxiom(factory.getOWLClass(iri),
                    factory.getOWLClass(proposal.getParentIri())));
        }
        return axioms;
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

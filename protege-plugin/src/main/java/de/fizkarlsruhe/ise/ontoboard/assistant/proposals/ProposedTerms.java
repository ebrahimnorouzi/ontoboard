package de.fizkarlsruhe.ise.ontoboard.assistant.proposals;

import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.semanticweb.owlapi.model.EntityType;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAnnotationAssertionAxiom;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLEntity;

/**
 * The terms one answer adds (C1, 1.158.0): each {@code add-class} and {@code add-relation}
 * block's name under a provisional IRI, so that the answer's other blocks may use the name as if
 * the term existed. Only the same answer knows them; a later answer asks the ontology, which has
 * them once a person accepted them.
 *
 * <p>Besides, the terms its reuse cards bring (1.159.0, C3), under their own IRIs: candidates
 * OntoBoard found, which the answer's other blocks may use too, and which wait for their import.
 *
 * <p>A provisional IRI is never written: Accept mints the real one, and
 * {@link ProposalChanges#build} refuses a change list that still holds a provisional IRI. The IRI
 * is {@link #PREFIX} and the block's id, so the same blocks read again give the same terms.
 */
public final class ProposedTerms {

    /** What every provisional IRI starts with. */
    public static final String PREFIX = "urn:ontoboard:proposed:";

    private static final ProposedTerms NONE = new ProposedTerms(
            Collections.<IRI, String>emptyMap(), Collections.<IRI, EntityType<?>>emptyMap());

    /** Each new term's name as the answer gave it, spaces collapsed, in the answer's order. */
    private final Map<IRI, String> names;
    private final Map<IRI, EntityType<?>> types;

    /** The terms the answer's reuse cards bring, under their own IRIs (1.159.0, C3). */
    private final Map<IRI, String> reused;
    private final Map<IRI, EntityType<?>> reusedTypes;

    private ProposedTerms(Map<IRI, String> names, Map<IRI, EntityType<?>> types) {
        this(names, types, Collections.<IRI, String>emptyMap(),
                Collections.<IRI, EntityType<?>>emptyMap());
    }

    private ProposedTerms(Map<IRI, String> names, Map<IRI, EntityType<?>> types,
            Map<IRI, String> reused, Map<IRI, EntityType<?>> reusedTypes) {
        this.names = names;
        this.types = types;
        this.reused = reused;
        this.reusedTypes = reusedTypes;
    }

    /**
     * These terms and the ones the answer's reuse cards bring (1.159.0, C3): each a candidate's
     * IRI, its label and its kind, a class or an object property.
     */
    public ProposedTerms withReused(Map<IRI, String> labels, Map<IRI, EntityType<?>> kinds) {
        if (labels == null || labels.isEmpty()) {
            return this;
        }
        return new ProposedTerms(names, types,
                Collections.unmodifiableMap(new LinkedHashMap<IRI, String>(labels)),
                Collections.unmodifiableMap(new LinkedHashMap<IRI, EntityType<?>>(kinds)));
    }

    /** No new terms: what a proposal outside an answer knows. */
    public static ProposedTerms none() {
        return NONE;
    }

    /**
     * The new terms of these proposals: each {@code add-class} or {@code add-relation} that names
     * one and was neither found invalid nor rejected. Where two name the same, the first counts.
     */
    public static ProposedTerms of(List<Proposal> proposals) {
        Map<IRI, String> names = new LinkedHashMap<IRI, String>();
        Map<IRI, EntityType<?>> types = new LinkedHashMap<IRI, EntityType<?>>();
        Set<String> seen = new HashSet<String>();
        for (Proposal proposal : proposals) {
            if (proposal.getAction() == null || !proposal.getAction().isNewTerm()
                    || proposal.getStatus() == Proposal.Status.INVALID
                    || proposal.getStatus() == Proposal.Status.REJECTED
                    || normal(proposal.getSubject()).isEmpty()
                    || !seen.add(normal(proposal.getSubject()))) {
                continue;
            }
            IRI iri = iriOf(proposal);
            names.put(iri, spaced(proposal.getSubject()));
            types.put(iri, proposal.getAction() == Proposal.Action.ADD_CLASS ? EntityType.CLASS
                    : EntityType.OBJECT_PROPERTY);
        }
        return names.isEmpty() ? NONE : new ProposedTerms(Collections.unmodifiableMap(names),
                Collections.unmodifiableMap(types));
    }

    /**
     * The provisional IRI of a block that adds a term: what the reasoner calls the term where a
     * check's copy has no label for it (N11, 1.158.0).
     */
    public static IRI iriOf(Proposal proposal) {
        return IRI.create(PREFIX + proposal.getId());
    }

    /** Whether the IRI is a provisional one: a term an answer proposed and nobody accepted yet. */
    public static boolean isProposed(IRI iri) {
        return iri != null && iri.toString().startsWith(PREFIX);
    }

    /**
     * The provisional IRIs a proposal holds besides its own term's (C1, 1.158.0): in the axiom it
     * adds, as the parent it goes under, as the term it is about. Empty for one using no new term.
     */
    public static Set<IRI> usedBy(Proposal proposal) {
        Set<IRI> used = new LinkedHashSet<IRI>();
        if (proposal.getNewAxiom() != null) {
            for (OWLEntity entity : proposal.getNewAxiom().getSignature()) {
                if (isProposed(entity.getIRI())) {
                    used.add(entity.getIRI());
                }
            }
        }
        if (isProposed(proposal.getParentIri())) {
            used.add(proposal.getParentIri());
        }
        boolean itsOwn = proposal.getAction() != null && proposal.getAction().isNewTerm();
        if (!itsOwn && isProposed(proposal.getSubjectIri())) {
            used.add(proposal.getSubjectIri());
        }
        return used;
    }

    /** A provisional IRI anywhere in the axiom: a term, or an annotation's subject or value. */
    public static boolean usedIn(OWLAxiom axiom) {
        for (OWLEntity entity : axiom.getSignature()) {
            if (isProposed(entity.getIRI())) {
                return true;
            }
        }
        if (axiom instanceof OWLAnnotationAssertionAxiom) {
            OWLAnnotationAssertionAxiom assertion = (OWLAnnotationAssertionAxiom) axiom;
            return (assertion.getSubject() instanceof IRI
                    && isProposed((IRI) assertion.getSubject()))
                    || (assertion.getValue() instanceof IRI
                            && isProposed((IRI) assertion.getValue()));
        }
        return false;
    }

    /**
     * The term of this kind the answer adds under this name, case and spacing aside, as the
     * parser compares names; null when it adds none.
     */
    public IRI iri(String name, EntityType<?> type) {
        String key = normal(name);
        if (key.isEmpty()) {
            return null;
        }
        for (Map.Entry<IRI, String> entry : names.entrySet()) {
            if (normal(entry.getValue()).equals(key) && types.get(entry.getKey()).equals(type)) {
                return entry.getKey();
            }
        }
        for (Map.Entry<IRI, String> entry : reused.entrySet()) {
            if (normal(entry.getValue()).equals(key)
                    && type.equals(reusedTypes.get(entry.getKey()))) {
                return entry.getKey();
            }
        }
        return null;
    }

    /** Whether the answer adds a term of any kind under this name. */
    public boolean adds(String name) {
        return iri(name, EntityType.CLASS) != null || iri(name, EntityType.OBJECT_PROPERTY) != null;
    }

    /** The name the answer gave the term, or a reused term's label; null for neither. */
    public String name(IRI iri) {
        String named = names.get(iri);
        return named != null ? named : reused.get(iri);
    }

    /** {@code CLASS} or {@code OBJECT_PROPERTY}; null for a term the answer does not add. */
    public EntityType<?> type(IRI iri) {
        EntityType<?> type = types.get(iri);
        return type != null ? type : reusedTypes.get(iri);
    }

    /** Every name the answer's other blocks may use: its new terms' and its reused terms'. */
    public Map<IRI, String> allNames() {
        if (reused.isEmpty()) {
            return names;
        }
        Map<IRI, String> all = new LinkedHashMap<IRI, String>(names);
        all.putAll(reused);
        return all;
    }

    /** Every new term with its name, in the answer's order. */
    public Map<IRI, String> names() {
        return names;
    }

    public boolean isEmpty() {
        return names.isEmpty();
    }

    /** As written, spaces collapsed: the name a new term's label gets, and is minted from. */
    public static String spaced(String name) {
        return name == null ? "" : name.trim().replaceAll("\\s+", " ");
    }

    /** Lower case, spaces collapsed: as the parser compares names. */
    static String normal(String name) {
        return spaced(name).toLowerCase(Locale.ROOT);
    }
}

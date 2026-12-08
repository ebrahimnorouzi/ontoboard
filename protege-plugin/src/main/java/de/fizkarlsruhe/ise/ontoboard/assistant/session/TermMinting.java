package de.fizkarlsruhe.ise.ontoboard.assistant.session;

import de.fizkarlsruhe.ise.ontoboard.axiom.EntityFactory;
import de.fizkarlsruhe.ise.ontoboard.odk.TermMinter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.semanticweb.owlapi.model.EntityType;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyChange;

/**
 * How Accept gives a new term its identifier (C1, 1.158.0). In Protégé it is the board's own
 * steps: the project's identifier style, an ID range claimed first where the project still has
 * only ODK's placeholders, released identifiers skipped, and the board's provenance stamp - so a
 * class the assistant adds is made as one made with New subclass... is.
 */
public interface TermMinting {

    /**
     * An identifier for each new term, in order: each new, and no two the same.
     *
     * @param types {@code CLASS} or {@code OBJECT_PROPERTY}, one per name
     * @return null when they cannot all be minted, after the person was told why; then nothing is
     *     applied
     */
    List<IRI> mint(OWLOntology ontology, List<String> names, List<EntityType<?>> types);

    /** What the board stamps on a term it made: nothing where the project keeps no provenance. */
    List<OWLOntologyChange> stamp(OWLOntology ontology, IRI iri);

    /**
     * From the names, beside the ontology's own terms, nothing stamped and nothing asked: for
     * tests and the benchmark. A name it cannot make an identifier of gives null.
     */
    static TermMinting fromNames() {
        return new TermMinting() {
            @Override
            public List<IRI> mint(OWLOntology ontology, List<String> names,
                    List<EntityType<?>> types) {
                TermMinter minter = TermMinter.forOntologyFile(null, "");
                Set<String> taken = new HashSet<String>();
                List<IRI> minted = new ArrayList<IRI>();
                try {
                    for (int i = 0; i < names.size(); i++) {
                        IRI iri = minter.mintFor(ontology, names.get(i), kindOf(types.get(i)),
                                taken);
                        taken.add(iri.toString());
                        minted.add(iri);
                    }
                } catch (IllegalArgumentException cannot) {
                    return null;
                }
                return minted;
            }

            @Override
            public List<OWLOntologyChange> stamp(OWLOntology ontology, IRI iri) {
                return new ArrayList<OWLOntologyChange>();
            }
        };
    }

    /** The board's word for a kind of term. */
    static EntityFactory.Kind kindOf(EntityType<?> type) {
        return EntityType.OBJECT_PROPERTY.equals(type) ? EntityFactory.Kind.OBJECT_PROPERTY
                : EntityFactory.Kind.CLASS;
    }
}

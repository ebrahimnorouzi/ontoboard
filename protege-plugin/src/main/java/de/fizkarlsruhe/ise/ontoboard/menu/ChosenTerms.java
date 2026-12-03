package de.fizkarlsruhe.ise.ontoboard.menu;

import de.fizkarlsruhe.ise.ontoboard.Counted;
import de.fizkarlsruhe.ise.ontoboard.robot.TermExtract;
import de.fizkarlsruhe.ise.ontoboard.robot.TermSearch;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLOntology;

/**
 * The terms chosen in Find terms, kept by the ontology they come from (I3 and F4, 1.157.0).
 *
 * <p>Asked: "i load one ontology, choose some terms to import, then select another ontology and
 * load it and wanted to select some more terms from the second loaded ontology but previous terms
 * gone ... is it possible to add multiple terms from multiple ontologies but still save everything
 * separately". Loading emptied one list of IRIs. Each source now keeps its own, so each is still
 * imported as its own module.
 *
 * <p>A source is known by its ontology IRI, and only without one by the address it was loaded
 * from: w3id's address and the github.io file it redirects to are one ontology, and two imports of
 * it would be two modules of the same terms.
 *
 * <p>A branch - a node of the tree with everything under it - is one entry, saying how many terms
 * it holds; on import it is written as its terms (decision 1). A term chosen alone that a branch
 * holds is the branch's, so it is counted once.
 *
 * <p>No Swing, so what the list keeps is testable without a window.
 */
public final class ChosenTerms {

    /** One ontology terms are chosen from, with what is chosen from it. */
    public static final class Source {
        private final String key;
        private final String address;
        private final OWLOntology ontology;
        private final String name;
        private final Map<IRI, Entry> entries = new LinkedHashMap<IRI, Entry>();

        Source(String key, String address, OWLOntology ontology) {
            this.key = key;
            this.address = address;
            this.ontology = ontology;
            this.name = TermExtract.shortNameOf(ontology);
        }

        /** The address it was first loaded from: what the import reads it from. */
        public String address() {
            return address;
        }

        /** The ontology as it was loaded, to extract the module from without reading it again. */
        public OWLOntology ontology() {
            return ontology;
        }

        /** A short name for it - {@code bfo}, {@code co} - for the list's heading. */
        public String name() {
            return name;
        }

        /** What is chosen from it, terms and branches, in the order chosen. */
        public List<Entry> entries() {
            return Collections.unmodifiableList(new ArrayList<Entry>(entries.values()));
        }

        /** Every term chosen from it, a branch as its terms, each once. */
        public Set<IRI> terms() {
            Set<IRI> all = new LinkedHashSet<IRI>();
            for (Entry entry : entries.values()) {
                all.addAll(entry.terms);
            }
            return all;
        }

        /** How many terms are chosen from it. */
        public int count() {
            return terms().size();
        }

        /** "co: 3 terms", "bfo: 1 branch, 41 terms": the list's heading for it. */
        public String describe() {
            int branches = 0;
            for (Entry entry : entries.values()) {
                branches += entry.isBranch() ? 1 : 0;
            }
            return name + ": " + (branches == 0 ? "" : Counted.of(branches, "branch", "branches")
                    + ", ") + Counted.of(count(), "term", "terms");
        }

        private boolean holds(IRI term) {
            for (Entry entry : entries.values()) {
                if (entry.terms.contains(term)) {
                    return true;
                }
            }
            return false;
        }

        @Override
        public String toString() {
            return describe();
        }
    }

    /** One line of the list: a term, or a branch with everything under it. */
    public static final class Entry {
        private final IRI iri;
        private final String label;
        private final boolean branch;
        private final Set<IRI> terms;
        private final int obsoleteLeftOut;

        Entry(IRI iri, String label, boolean branch, Set<IRI> terms, int obsoleteLeftOut) {
            this.iri = iri;
            this.label = label;
            this.branch = branch;
            this.terms = Collections.unmodifiableSet(new LinkedHashSet<IRI>(terms));
            this.obsoleteLeftOut = obsoleteLeftOut;
        }

        /** The term, or the branch's top. */
        public IRI iri() {
            return iri;
        }

        public String label() {
            return label;
        }

        public boolean isBranch() {
            return branch;
        }

        /** How many terms it holds: 1 for a term. */
        public int size() {
            return terms.size();
        }

        /** The obsolete terms under a branch that were not chosen with it. */
        public int obsoleteLeftOut() {
            return obsoleteLeftOut;
        }

        /** The terms it holds. */
        public Set<IRI> terms() {
            return terms;
        }

        /**
         * The term's label, or "material entity, with everything under it (41 terms)" - and how
         * many obsolete ones were left out, when any were.
         */
        public String describe() {
            if (!branch) {
                return label;
            }
            return label + ", with everything under it (" + Counted.of(size(), "term", "terms")
                    + (obsoleteLeftOut == 0 ? "" : "; " + Counted.of(obsoleteLeftOut,
                            "obsolete", "obsolete") + " left out") + ")";
        }

        @Override
        public String toString() {
            return describe();
        }
    }

    private final Map<String, Source> sources = new LinkedHashMap<String, Source>();

    /**
     * The source for this ontology, made when it is new: found by its ontology IRI, or by the
     * address when it has none. It keeps the address it was first loaded from.
     */
    public Source sourceFor(OWLOntology loaded, String address) {
        String key = loaded != null && loaded.getOntologyID().getOntologyIRI().isPresent()
                ? loaded.getOntologyID().getOntologyIRI().get().toString()
                : "address:" + address;
        Source known = sources.get(key);
        if (known == null) {
            known = new Source(key, address, loaded);
            sources.put(key, known);
        }
        return known;
    }

    /** Chooses one term; nothing new when a branch already holds it. */
    public void add(Source source, TermSearch.Term term) {
        IRI iri = IRI.create(term.getIri());
        if (source.holds(iri)) {
            return;
        }
        source.entries.put(iri, new Entry(iri, term.getLabel(), false,
                Collections.singleton(iri), 0));
    }

    /**
     * Chooses a branch: its top and the terms under it, as one entry. A term chosen alone that it
     * holds becomes the branch's.
     *
     * @param obsoleteLeftOut the obsolete terms under it that are not among {@code terms}
     */
    public void addBranch(Source source, IRI root, String label, Set<IRI> terms,
            int obsoleteLeftOut) {
        for (Iterator<Entry> each = source.entries.values().iterator(); each.hasNext();) {
            Entry entry = each.next();
            if (!entry.isBranch() && terms.contains(entry.iri())) {
                each.remove();
            }
        }
        source.entries.put(root, new Entry(root, label, true, terms, obsoleteLeftOut));
    }

    /** Takes out the term or branch whose top is {@code iri}. */
    public void remove(Source source, IRI iri) {
        source.entries.remove(iri);
    }

    /** Takes out everything chosen from {@code source}. */
    public void removeSource(Source source) {
        sources.remove(source.key);
    }

    /** The sources something is chosen from, in the order they were loaded. */
    public List<Source> sources() {
        List<Source> chosen = new ArrayList<Source>();
        for (Source source : sources.values()) {
            if (!source.entries.isEmpty()) {
                chosen.add(source);
            }
        }
        return chosen;
    }

    /** How many terms are chosen from all sources together. */
    public int count() {
        int all = 0;
        for (Source source : sources.values()) {
            all += source.count();
        }
        return all;
    }
}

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
        /** By a key that keeps a class chosen alone apart from its individuals chosen. */
        private final Map<String, Entry> entries = new LinkedHashMap<String, Entry>();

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

        /** Whether {@code term} is chosen from it, alone or with a branch. */
        public boolean holds(IRI term) {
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

    /** What an entry of the list is. */
    enum Kind {
        TERM, BRANCH, INDIVIDUALS
    }

    /**
     * One line of the list: a term; a branch, a node with everything under it; or the
     * individuals of a class, chosen together from the Individuals tab.
     */
    public static final class Entry {
        private final IRI iri;
        private final String label;
        private final Kind kind;
        private final Set<IRI> terms;
        private final int obsoleteLeftOut;
        private final int yoursLeftOut;

        Entry(IRI iri, String label, Kind kind, Set<IRI> terms, int obsoleteLeftOut,
                int yoursLeftOut) {
            this.iri = iri;
            this.label = label;
            this.kind = kind;
            this.terms = Collections.unmodifiableSet(new LinkedHashSet<IRI>(terms));
            this.obsoleteLeftOut = obsoleteLeftOut;
            this.yoursLeftOut = yoursLeftOut;
        }

        /** The term; the branch's top; or the class whose individuals these are. */
        public IRI iri() {
            return iri;
        }

        public String label() {
            return label;
        }

        /** A branch, or a class's individuals: more than one term, chosen as one. */
        public boolean isBranch() {
            return kind != Kind.TERM;
        }

        /** The terms under a branch that were already the project's, and so not chosen (F8). */
        public int yoursLeftOut() {
            return yoursLeftOut;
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
         * The term's label; "material entity, with everything under it (41 terms)"; or "person: its
         * 5 individuals" - each with what was left out, when anything was: "(41 terms; 2 obsolete
         * and 3 already yours left out)".
         */
        public String describe() {
            switch (kind) {
                case TERM:
                    return label;
                case INDIVIDUALS:
                    String leftOut = leftOut();
                    return label + ": its " + Counted.of(size(), "individual", "individuals")
                            + (leftOut.isEmpty() ? "" : " (" + leftOut + ")");
                case BRANCH:
                default:
                    String left = leftOut();
                    return label + ", with everything under it (" + Counted.of(size(), "term",
                            "terms") + (left.isEmpty() ? "" : "; " + left) + ")";
            }
        }

        /** "2 obsolete and 3 already yours left out", or "" when nothing was. */
        private String leftOut() {
            List<String> parts = new ArrayList<String>();
            if (obsoleteLeftOut > 0) {
                parts.add(Counted.of(obsoleteLeftOut, "obsolete", "obsolete"));
            }
            if (yoursLeftOut > 0) {
                parts.add(Counted.of(yoursLeftOut, "already yours", "already yours"));
            }
            return parts.isEmpty() ? "" : String.join(" and ", parts) + " left out";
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
        source.entries.put(iri.toString(), new Entry(iri, term.getLabel(), Kind.TERM,
                Collections.singleton(iri), 0, 0));
    }

    /**
     * Chooses a branch: its top and the terms under it, as one entry. A term chosen alone that it
     * holds becomes the branch's.
     *
     * @param obsoleteLeftOut the obsolete terms under it that are not among {@code terms}
     */
    public void addBranch(Source source, IRI root, String label, Set<IRI> terms,
            int obsoleteLeftOut) {
        addBranch(source, root, label, terms, obsoleteLeftOut, 0);
    }

    /**
     * Chooses a branch, as {@link #addBranch(Source, IRI, String, Set, int)} does.
     *
     * @param yoursLeftOut the terms under it that are already the project's, so not among
     *     {@code terms} (F8)
     */
    public void addBranch(Source source, IRI root, String label, Set<IRI> terms,
            int obsoleteLeftOut, int yoursLeftOut) {
        dropTermsHeldBy(source, terms);
        source.entries.put(root.toString(), new Entry(root, label, Kind.BRANCH, terms,
                obsoleteLeftOut, yoursLeftOut));
    }

    /**
     * Chooses the individuals of a class together, as one entry; the class itself is not
     * chosen.
     */
    public void addIndividualsOf(Source source, IRI type, String label, Set<IRI> individuals,
            int obsoleteLeftOut, int yoursLeftOut) {
        dropTermsHeldBy(source, individuals);
        source.entries.put("individuals of " + type, new Entry(type, label, Kind.INDIVIDUALS,
                individuals, obsoleteLeftOut, yoursLeftOut));
    }

    /** A term chosen alone that {@code terms} hold becomes theirs. */
    private static void dropTermsHeldBy(Source source, Set<IRI> terms) {
        for (Iterator<Entry> each = source.entries.values().iterator(); each.hasNext();) {
            Entry entry = each.next();
            if (!entry.isBranch() && terms.contains(entry.iri())) {
                each.remove();
            }
        }
    }

    /** Takes out the term or branch whose top is {@code iri}. */
    public void remove(Source source, IRI iri) {
        source.entries.remove(iri.toString());
    }

    /** Takes out one entry of the list, whatever it is. */
    public void remove(Source source, Entry entry) {
        source.entries.values().remove(entry);
    }

    /**
     * Takes out everything chosen from {@code source}. The source stays, as the window may show
     * it still (1.157.0's fix pass, finding 15): dropped, it took what was ticked after it into no
     * list. A source nothing is chosen from is let go once another loads, and all at closing.
     */
    public void removeSource(Source source) {
        source.entries.clear();
    }

    /** Lets go of every source, chosen from or not: the window is closed, or handed them on (N8). */
    public void clear() {
        sources.clear();
    }

    /**
     * Forgets every source nothing is chosen from, but the one holding {@code shown}, which a
     * choice goes into next. Find terms lets go of such a source when another loads (N8), and a
     * source kept here held its ontology until the window closed - GO, then ChEBI lite, then a
     * third, all in memory - and, read again, came back holding the ontology let go (1.157.0's
     * review, finding 7).
     *
     * @param shown the ontology Find terms shows; null for none
     */
    void forgetUnchosenBut(OWLOntology shown) {
        for (Iterator<Source> each = sources.values().iterator(); each.hasNext();) {
            Source source = each.next();
            if (source.entries.isEmpty() && (shown == null || source.ontology != shown)) {
                each.remove();
            }
        }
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

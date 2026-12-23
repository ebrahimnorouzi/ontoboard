package de.fizkarlsruhe.ise.ontoboard.robot;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAnnotationAssertionAxiom;
import org.semanticweb.owlapi.model.OWLEntity;
import org.semanticweb.owlapi.model.OWLLiteral;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.parameters.Imports;
import org.semanticweb.owlapi.vocab.OWLRDFVocabulary;

/**
 * The terms of an ontology, searchable by what they are called.
 *
 * <p>Asked for: "what if the user doesn't know the terms? They need the source ontology, and from
 * the labels there choose - load the ontology from a URL, search through the labels, select the
 * terms they want, and they are added." Import terms asked for IRIs, which is to say it asked the
 * user to have found the terms somewhere else first.
 *
 * <p>A term is found by its label, by any of its synonyms, or by its IRI's local name - what people
 * type when they know the term is "the one with 'temperature' in it". Ranked so that what they
 * most likely mean comes first: the label exactly, then a label starting with it, then a label
 * containing it, then a synonym, then the IRI.
 *
 * <p>Every label, in every language, since 1.135.2. Found building an application ontology on
 * PMDco: PMDco's mould is labelled "mold"@en-us and "mould"@en, and only the first English label
 * was kept - the term was listed as "mold", and "mould" found nothing. The label shown is the one
 * the board shows, chosen the same deterministic way; what else a search matched is said beside
 * it.
 */
public final class TermSearch {

    /**
     * Annotation properties a synonym is commonly given with: OBO's alternative label
     * ({@code IAO_0000118}, which PMDco and TTO use, since 1.135.2), oboInOwl's synonyms and
     * SKOS's labels.
     */
    private static final Set<String> SYNONYMS = new LinkedHashSet<String>(java.util.Arrays.asList(
            "http://purl.obolibrary.org/obo/IAO_0000118",
            "http://www.geneontology.org/formats/oboInOwl#hasExactSynonym",
            "http://www.geneontology.org/formats/oboInOwl#hasRelatedSynonym",
            "http://www.geneontology.org/formats/oboInOwl#hasBroadSynonym",
            "http://www.geneontology.org/formats/oboInOwl#hasNarrowSynonym",
            "http://www.w3.org/2004/02/skos/core#prefLabel",
            "http://www.w3.org/2004/02/skos/core#altLabel"));

    /** Annotation properties a definition is commonly given with, the first found winning. */
    private static final List<String> DEFINITIONS = java.util.Arrays.asList(
            "http://purl.obolibrary.org/obo/IAO_0000115",
            "http://www.w3.org/2004/02/skos/core#definition",
            "http://www.w3.org/2000/01/rdf-schema#comment");

    /** One term: what it is called, what kind of thing it is, and what it means. */
    public static final class Term {
        private final String iri;
        private final String label;
        private final List<String> labels;
        private final String kind;
        private final String definition;
        private final List<String> synonyms;
        private final boolean obsolete;
        private final boolean described;
        private String shortIri;
        /**
         * Its names as a search compares them, lower-cased once (N2, 1.157.0): the labels - or the
         * name it is shown under, when it has none - its synonyms, and its IRI. Lower-casing each
         * of them on every keystroke made one search over ChEBI lite take 2.4 s.
         */
        private final String[] foldedNames;
        private final String[] foldedSynonyms;
        private final String foldedIri;

        Term(String iri, String label, List<String> labels, String kind, String definition,
                List<String> synonyms, boolean obsolete, boolean described) {
            this.iri = iri;
            this.label = label;
            this.labels = labels;
            this.kind = kind;
            this.definition = definition;
            this.synonyms = synonyms;
            this.obsolete = obsolete;
            this.described = described;
            this.shortIri = localName(iri);
            this.foldedNames = folded(labels.isEmpty() ? Collections.singletonList(label) : labels);
            this.foldedSynonyms = folded(synonyms);
            this.foldedIri = iri.toLowerCase(Locale.ROOT);
        }

        private static String[] folded(List<String> names) {
            String[] folded = new String[names.size()];
            for (int i = 0; i < folded.length; i++) {
                folded[i] = names.get(i).toLowerCase(Locale.ROOT);
            }
            return folded;
        }

        /** Every label it has, in every language, the one shown first. */
        public List<String> getLabels() {
            return labels;
        }

        public String getIri() {
            return iri;
        }

        /** Its label, or its IRI's local name when it has none. */
        public String getLabel() {
            return label;
        }

        /**
         * "Class", "Object property", "Data property" or "Individual"; also "Annotation property"
         * in a search made by {@link TermSearch#ofEveryKind}.
         */
        public String getKind() {
            return kind;
        }

        /** Its definition, or "" when it has none. */
        public String getDefinition() {
            return definition;
        }

        public List<String> getSynonyms() {
            return synonyms;
        }

        /** Marked {@code owl:deprecated}: usually not what anybody means to import. */
        public boolean isObsolete() {
            return obsolete;
        }

        /**
         * Declared or annotated in the ontology, rather than only used in one of its axioms - as
         * FOAF uses schema.org's Person, which it says nothing else about.
         */
        public boolean isDescribed() {
            return described;
        }

        /**
         * The local name for a term in the ontology's own namespace, and otherwise enough of the
         * IRI to tell where it is from - {@code schema.org/Person} - so three terms called Person
         * are not three identical rows.
         */
        public String getShortIri() {
            return shortIri;
        }

        /**
         * The name {@code query} found this term by, when it is not the label shown: another of
         * its labels - "mold" for PMDco's mould - or a synonym. Empty when the label shown
         * matches as well as any, and when only the IRI does.
         */
        public String nameMatching(String query) {
            String wanted = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
            if (wanted.isEmpty()) {
                return "";
            }
            int shown = rankOfName(label, wanted);
            String best = "";
            int bestRank = shown < 0 ? Integer.MAX_VALUE : shown;
            for (String other : labels) {
                int rank = rankOfName(other, wanted);
                if (rank >= 0 && rank < bestRank) {
                    best = other;
                    bestRank = rank;
                }
            }
            if (best.isEmpty() && shown < 0) {
                for (String synonym : synonyms) {
                    if (synonym.toLowerCase(Locale.ROOT).contains(wanted)) {
                        return synonym;
                    }
                }
            }
            return best;
        }
    }

    /** 0 for the name exactly, 1 for a name starting with it, 2 containing it, -1 for none. */
    private static int rankOfName(String name, String wanted) {
        String folded = name.toLowerCase(Locale.ROOT);
        return folded.equals(wanted) ? 0 : folded.startsWith(wanted) ? 1
                : folded.contains(wanted) ? 2 : -1;
    }

    /**
     * What one search found (N2, 1.157.0): the terms to show, best first, and how many of each kind
     * it found and there are - Find terms' tabs say both - counted in the same pass.
     */
    public static final class Found {
        private final List<Term> terms;
        private final Map<String, Integer> counts;
        private final Map<String, Integer> totals;

        Found(List<Term> terms, Map<String, Integer> counts, Map<String, Integer> totals) {
            this.terms = Collections.unmodifiableList(terms);
            this.counts = counts;
            this.totals = totals;
        }

        /** The terms to show, best first, at most the limit asked for. */
        public List<Term> terms() {
            return terms;
        }

        /** How many of this kind the search found, without the limit; null for every kind. */
        public int count(String kind) {
            return sumOf(counts, kind);
        }

        /** How many of this kind there are to search; null for every kind. */
        public int total(String kind) {
            return sumOf(totals, kind);
        }

        private static int sumOf(Map<String, Integer> byKind, String kind) {
            if (kind != null) {
                Integer one = byKind.get(kind);
                return one == null ? 0 : one;
            }
            int all = 0;
            for (int each : byKind.values()) {
                all += each;
            }
            return all;
        }
    }

    private final List<Term> terms;
    private final Map<String, Term> byIri = new HashMap<String, Term>();
    private final Map<String, Integer> totals = new HashMap<String, Integer>();

    private TermSearch(List<Term> terms) {
        this.terms = terms;
        for (Term term : terms) {
            byIri.put(term.iri, term);
            Integer before = totals.get(term.kind);
            totals.put(term.kind, before == null ? 1 : before + 1);
        }
    }

    /** Every class, property and individual of {@code source}, its imports included. */
    public static TermSearch of(OWLOntology source) {
        return of(source, false);
    }

    /**
     * Every class, object, data and annotation property and individual of {@code source}, its
     * imports included: Find terms' five tabs (F4, 1.157.0). Kept apart from {@link #of}, which the
     * assistant completes names from, so its candidates stay what they were.
     */
    public static TermSearch ofEveryKind(OWLOntology source) {
        return of(source, true);
    }

    /** Terms made elsewhere, in the order {@link #of} gives them: what a test of size makes up. */
    static TermSearch ofTerms(List<Term> made) {
        List<Term> terms = new ArrayList<Term>(made);
        Collections.sort(terms, ORDER);
        return new TermSearch(terms);
    }

    private static TermSearch of(OWLOntology source, boolean annotationProperties) {
        List<Term> terms = new ArrayList<Term>();
        Set<IRI> seen = new java.util.HashSet<IRI>();
        Map<String, Integer> namespaces = new HashMap<String, Integer>();
        for (OWLEntity entity : source.getSignature(Imports.INCLUDED)) {
            String kind = kindOf(entity, annotationProperties);
            if (kind == null || entity.isBuiltIn() || !seen.add(entity.getIRI())) {
                continue;
            }
            Term term = termFor(source, entity, kind);
            terms.add(term);
            if (term.described) {
                String namespace = namespaceOf(term.iri);
                Integer count = namespaces.get(namespace);
                namespaces.put(namespace, count == null ? 1 : count + 1);
            }
        }
        String home = null;
        for (Map.Entry<String, Integer> namespace : namespaces.entrySet()) {
            if (home == null || namespace.getValue() > namespaces.get(home)) {
                home = namespace.getKey();
            }
        }
        for (Term term : terms) {
            if (home != null && !home.equals(namespaceOf(term.iri))) {
                term.shortIri = withoutScheme(term.iri);
            }
        }
        Collections.sort(terms, ORDER);
        return new TermSearch(terms);
    }

    /**
     * What the ontology describes before what it only mentions, each alphabetically: the order an
     * empty search lists them in, and the order within each kind of match.
     */
    private static final Comparator<Term> ORDER = new Comparator<Term>() {
        @Override
        public int compare(Term one, Term other) {
            if (one.described != other.described) {
                return one.described ? -1 : 1;
            }
            return one.label.compareToIgnoreCase(other.label);
        }
    };

    /** How many terms there are to search. */
    public int size() {
        return terms.size();
    }

    /** The term with this IRI, or null when there is none to search. */
    public Term termFor(IRI iri) {
        return iri == null ? null : byIri.get(iri.toString());
    }

    /** What the term with this IRI is shown as: its label, or its IRI's local name. */
    public String labelOf(IRI iri) {
        Term term = termFor(iri);
        return term != null ? term.label : iri == null ? "" : localName(iri.toString());
    }

    /**
     * The terms {@code query} finds, best first, at most {@code limit} of them. An empty query
     * lists terms alphabetically. Obsolete terms only when asked for.
     */
    public List<Term> find(String query, int limit, boolean withObsolete) {
        return search(query, null, limit, withObsolete).terms();
    }

    /** How many terms {@code query} finds, without the limit. */
    public int count(String query, boolean withObsolete) {
        return search(query, null, 0, withObsolete).count(null);
    }

    /**
     * The terms {@code query} finds of one kind, best first, at most {@code limit} of them, and
     * how many it finds of every kind - in one pass over the names lower-cased when the terms
     * were made (N2, 1.157.0).
     *
     * @param kind "Class", "Object property" and so on, as {@link Term#getKind} says it; null for
     *     every kind
     */
    public Found search(String query, String kind, int limit, boolean withObsolete) {
        String wanted = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        List<List<Term>> ranks = new ArrayList<List<Term>>();
        for (int rank = 0; rank < 5; rank++) {
            ranks.add(new ArrayList<Term>());
        }
        Map<String, Integer> counts = new HashMap<String, Integer>();
        for (Term term : terms) {
            if (term.obsolete && !withObsolete) {
                continue;
            }
            int rank = rankOf(term, wanted);
            if (rank < 0) {
                continue;
            }
            Integer before = counts.get(term.kind);
            counts.put(term.kind, before == null ? 1 : before + 1);
            if (kind == null || kind.equals(term.kind)) {
                ranks.get(rank).add(term);
            }
        }
        List<Term> found = new ArrayList<Term>();
        for (List<Term> rank : ranks) {
            for (Term term : rank) {
                if (found.size() >= limit) {
                    return new Found(found, counts, totals);
                }
                found.add(term);
            }
        }
        return new Found(found, counts, totals);
    }

    /**
     * 0 for a label exactly, 1 for a label starting with it, ... -1 for no match at all. Any of
     * the term's labels, in any language: "mould" finds the term shown as "mold" (1.135.2).
     */
    private static int rankOf(Term term, String wanted) {
        if (wanted.isEmpty()) {
            return 0;
        }
        int best = -1;
        // A term with no label is ranked by the name it is shown under, its IRI's last part
        // (1.135.2 review): it fell behind every label that merely began with the words.
        for (String folded : term.foldedNames) {
            int rank = folded.equals(wanted) ? 0 : folded.startsWith(wanted) ? 1
                    : folded.contains(wanted) ? 2 : -1;
            if (rank >= 0 && (best < 0 || rank < best)) {
                best = rank;
            }
        }
        if (best >= 0) {
            return best;
        }
        for (String synonym : term.foldedSynonyms) {
            if (synonym.contains(wanted)) {
                return 3;
            }
        }
        return term.foldedIri.contains(wanted) ? 4 : -1;
    }

    private static String kindOf(OWLEntity entity, boolean annotationProperties) {
        if (annotationProperties && entity.isOWLAnnotationProperty()) {
            return "Annotation property";
        }
        if (entity.isOWLClass()) {
            return "Class";
        }
        if (entity.isOWLObjectProperty()) {
            return "Object property";
        }
        if (entity.isOWLDataProperty()) {
            return "Data property";
        }
        if (entity.isOWLNamedIndividual()) {
            return "Individual";
        }
        return null;
    }

    private static Term termFor(OWLOntology source, OWLEntity entity, String kind) {
        List<OWLLiteral> named = new ArrayList<OWLLiteral>();
        String definition = "";
        List<String> synonyms = new ArrayList<String>();
        boolean obsolete = false;
        boolean described = false;
        int definitionRank = Integer.MAX_VALUE;
        for (OWLOntology part : source.getImportsClosure()) {
            described |= !part.getDeclarationAxioms(entity).isEmpty();
            for (OWLAnnotationAssertionAxiom axiom
                    : part.getAnnotationAssertionAxioms(entity.getIRI())) {
                described = true;
                if (!(axiom.getValue() instanceof OWLLiteral)) {
                    continue;
                }
                OWLLiteral literal = (OWLLiteral) axiom.getValue();
                IRI property = axiom.getProperty().getIRI();
                if (OWLRDFVocabulary.RDFS_LABEL.getIRI().equals(property)) {
                    if (!literal.getLiteral().trim().isEmpty()) {
                        named.add(literal);
                    }
                } else if (SYNONYMS.contains(property.toString())) {
                    synonyms.add(literal.getLiteral());
                } else if (DEFINITIONS.contains(property.toString())
                        && DEFINITIONS.indexOf(property.toString()) < definitionRank) {
                    definition = literal.getLiteral();
                    definitionRank = DEFINITIONS.indexOf(property.toString());
                } else if (OWLRDFVocabulary.OWL_DEPRECATED.getIRI().equals(property)
                        && DeprecatedValue.isTrue(literal)) {
                    obsolete = true;
                }
            }
        }
        String chosen = de.fizkarlsruhe.ise.ontoboard.model.DisplayLabels.chooseFromLiterals(named);
        List<String> labels = labelsInOrder(named);
        if (chosen != null) {
            labels.remove(chosen);
            labels.add(0, chosen);
        }
        String shown = labels.isEmpty() ? localName(entity.getIRI().toString()) : labels.get(0);
        return new Term(entity.getIRI().toString(), shown,
                Collections.unmodifiableList(labels), kind, definition,
                Collections.unmodifiableList(synonyms), obsolete, described);
    }

    /**
     * Every label: English, then one with no language, then another English - en-us, en-gb -
     * then any other; the smallest within each, so the same ontology lists a term the same way
     * every time. The one shown is put first by the caller, chosen as the board chooses it.
     */
    private static List<String> labelsInOrder(List<OWLLiteral> named) {
        List<OWLLiteral> sorted = new ArrayList<OWLLiteral>(named);
        Collections.sort(sorted, new Comparator<OWLLiteral>() {
            @Override
            public int compare(OWLLiteral one, OWLLiteral other) {
                int byLanguage = rankOfLanguage(one) - rankOfLanguage(other);
                return byLanguage != 0 ? byLanguage
                        : one.getLiteral().compareTo(other.getLiteral());
            }
        });
        Set<String> labels = new LinkedHashSet<String>();
        for (OWLLiteral literal : sorted) {
            labels.add(literal.getLiteral());
        }
        return new ArrayList<String>(labels);
    }

    private static int rankOfLanguage(OWLLiteral literal) {
        String language = literal.getLang().toLowerCase(Locale.ROOT);
        return language.equals("en") ? 0 : language.isEmpty() ? 1
                : language.startsWith("en-") ? 2 : 3;
    }

    /** The IRI up to and including its last {@code #} or {@code /}. */
    static String namespaceOf(String iri) {
        return iri.substring(0, Math.max(iri.lastIndexOf('#'), iri.lastIndexOf('/')) + 1);
    }

    /** {@code https://www.example.org/x#Y} as {@code example.org/x#Y}. */
    static String withoutScheme(String iri) {
        String shown = iri.replaceFirst("^[A-Za-z][A-Za-z0-9+.-]*://", "");
        return shown.startsWith("www.") ? shown.substring(4) : shown;
    }

    /**
     * What {@code entity} means in {@code source} and its imports, read as a term's definition
     * is: the IAO definition, SKOS's, then a comment; "" when none says (R7, 1.159.0).
     */
    public static String definitionOf(OWLOntology source, OWLEntity entity) {
        String definition = "";
        int rank = Integer.MAX_VALUE;
        for (OWLOntology part : source.getImportsClosure()) {
            for (OWLAnnotationAssertionAxiom axiom
                    : part.getAnnotationAssertionAxioms(entity.getIRI())) {
                int at = DEFINITIONS.indexOf(axiom.getProperty().getIRI().toString());
                if (at >= 0 && at < rank && axiom.getValue() instanceof OWLLiteral) {
                    definition = ((OWLLiteral) axiom.getValue()).getLiteral();
                    rank = at;
                }
            }
        }
        return definition;
    }

    /** The part of an IRI after its last {@code #} or {@code /}. */
    public static String localName(String iri) {
        int cut = Math.max(iri.lastIndexOf('#'), iri.lastIndexOf('/'));
        return cut >= 0 && cut < iri.length() - 1 ? iri.substring(cut + 1) : iri;
    }
}

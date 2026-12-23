package de.fizkarlsruhe.ise.ontoboard.assistant.reuse;

import de.fizkarlsruhe.ise.ontoboard.pattern.DesignPattern;
import de.fizkarlsruhe.ise.ontoboard.pattern.PatternLibrary;
import de.fizkarlsruhe.ise.ontoboard.robot.TermSearch;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLEntity;
import org.semanticweb.owlapi.model.OWLOntology;

/**
 * Candidates to reuse (1.159.0, C3): the terms OntoBoard finds for some words in the places it
 * knows - the terms the project imports already, the sources loaded in Find terms, the pattern
 * library. The assistant chooses among them and never names a term itself; a reuse card naming an
 * IRI that is not among them is refused. {@link #of} is pure: the places are given, each with its
 * index or its terms; {@link #importedPlaces}, {@link #libraryPlace} and {@link #ofPattern} make
 * them.
 */
public final class ReuseCandidates {

    /** Where a candidate was found, in the order a project reaches for one. */
    public enum Where {
        /** The project imports it already: used as it is, with no import. */
        IMPORTED("imported already"),
        /** In a source loaded in Find terms: imported with Import terms. */
        LOADED("in a loaded source"),
        /** In a pattern of OntoBoard's library. */
        LIBRARY("in the pattern library");

        private final String words;

        Where(String words) {
            this.words = words;
        }

        public String getWords() {
            return words;
        }
    }

    /** A place to look: what it is, its address or name, and its index. */
    public static final class Place {
        private final Where where;
        private final String source;
        private final TermSearch index;
        private final List<Candidate> given;

        public Place(Where where, String source, TermSearch index) {
            this.where = where;
            this.source = source;
            this.index = index;
            this.given = null;
        }

        /** A place of given terms: a pattern's, each with its own source (1.159.0, C3). */
        public Place(Where where, List<Candidate> given) {
            this.where = where;
            this.source = null;
            this.index = null;
            this.given = given;
        }

        public Where getWhere() {
            return where;
        }

        public String getSource() {
            return source;
        }

        TermSearch getIndex() {
            return index;
        }

        /** Its given terms; null for a place searched by its index. */
        List<Candidate> getGiven() {
            return given;
        }
    }

    /** One term to reuse. */
    public static final class Candidate {
        private final String label;
        private final String iri;
        private final String kind;
        private final String definition;
        private final String source;
        private final Where where;

        public Candidate(String label, String iri, String kind, String definition,
                String source, Where where) {
            this.label = label;
            this.iri = iri;
            this.kind = kind;
            this.definition = definition;
            this.source = source;
            this.where = where;
        }

        public String getLabel() {
            return label;
        }

        public String getIri() {
            return iri;
        }

        /** "Class", "Object property" and so on. */
        public String getKind() {
            return kind;
        }

        /** Its definition, or null. */
        public String getDefinition() {
            return definition;
        }

        /** Its source: a loaded source's address, an import's file, a pattern's name. */
        public String getSource() {
            return source;
        }

        public Where getWhere() {
            return where;
        }

        @Override
        public String toString() {
            return label + " <" + iri + "> (" + where + ", " + source + ")";
        }
    }

    private ReuseCandidates() {
    }

    /**
     * What the assistant is sent as "Terms to reuse": each candidate with its IRI, kind, where it
     * was found and its definition, and that a reuse card chooses among them only.
     */
    public static String describe(List<Candidate> found) {
        StringBuilder text = new StringBuilder("Terms OntoBoard found to reuse, in the project's"
                + " imports, the sources loaded in Find terms and the pattern library. A reuse"
                + " block chooses among these only, by the IRI shown; never name another.\n");
        if (found == null || found.isEmpty()) {
            return text.append("None were found.").toString();
        }
        for (Candidate candidate : found) {
            text.append("- ").append(candidate.getLabel()).append(" <")
                    .append(candidate.getIri()).append('>');
            if (candidate.getKind() != null && !candidate.getKind().isEmpty()) {
                text.append(", ").append(candidate.getKind().toLowerCase(Locale.ROOT));
            }
            text.append(", ").append(candidate.getWhere().getWords()).append(": ")
                    .append(candidate.getSource());
            if (candidate.getDefinition() != null) {
                text.append(". Definition: ").append(candidate.getDefinition());
            }
            text.append('\n');
        }
        return text.toString().trim();
    }

    /**
     * The candidates for {@code queries} - each a term's name or a search's words - from each
     * place in turn, at most {@code perPlace} from one place; an IRI once, where it is found
     * first. A place of given terms gives those whose label holds the words, and all of them for
     * an empty word.
     */
    public static List<Candidate> of(List<String> queries, List<Place> places, int perPlace) {
        List<Candidate> found = new ArrayList<Candidate>();
        Set<String> seen = new LinkedHashSet<String>();
        for (Place place : places) {
            int taken = 0;
            for (String query : queries) {
                if (place.getGiven() != null) {
                    String wanted = query == null ? ""
                            : query.trim().toLowerCase(Locale.ROOT);
                    for (Candidate one : place.getGiven()) {
                        if (taken < perPlace && (wanted.isEmpty() || one.getLabel()
                                .toLowerCase(Locale.ROOT).contains(wanted))
                                && seen.add(one.getIri())) {
                            found.add(one);
                            taken++;
                        }
                    }
                    continue;
                }
                if (query == null || query.trim().isEmpty() || taken >= perPlace) {
                    continue;
                }
                for (TermSearch.Term term : place.getIndex().search(query.trim(), null, perPlace,
                        false).terms()) {
                    if (taken >= perPlace || !seen.add(term.getIri())) {
                        continue;
                    }
                    String definition = term.getDefinition();
                    found.add(new Candidate(term.getLabel(), term.getIri(), term.getKind(),
                            definition == null || definition.trim().isEmpty() ? null : definition,
                            place.getSource(), place.getWhere()));
                    taken++;
                }
            }
        }
        return found;
    }

    /**
     * The terms the project imports already: each ontology of its imports closure a place, under
     * its IRI, in the order of their names. The ontology's own terms are not among them.
     */
    public static List<Place> importedPlaces(OWLOntology ontology) {
        List<Place> places = new ArrayList<Place>();
        if (ontology == null) {
            return places;
        }
        for (OWLOntology part : ontology.getImportsClosure()) {
            // equals, not ==: the closure can hand back another wrapper of the same ontology.
            if (!part.equals(ontology)) {
                places.add(new Place(Where.IMPORTED, nameOf(part), TermSearch.of(part)));
            }
        }
        Collections.sort(places, (one, other) -> one.getSource().compareTo(other.getSource()));
        return places;
    }

    /** An ontology's IRI, or the address it was read from when it declares none. */
    private static String nameOf(OWLOntology part) {
        if (part.getOntologyID().getOntologyIRI().isPresent()) {
            return part.getOntologyID().getOntologyIRI().get().toString();
        }
        return String.valueOf(part.getOWLOntologyManager().getOntologyDocumentIRI(part));
    }

    /**
     * The pattern library as a place: the shipped patterns with a term called by the words, as
     * the library's index names them - at most {@code patterns} of them - each read for its
     * terms. A pattern that will not parse is left out; the library says why when it is opened.
     */
    public static Place libraryPlace(List<String> queries, int patterns) {
        List<Candidate> given = new ArrayList<Candidate>();
        int taken = 0;
        for (DesignPattern pattern : PatternLibrary.all()) {
            if (taken >= patterns) {
                break;
            }
            if (!labelled(pattern, queries)) {
                continue;
            }
            try {
                given.addAll(ofPattern(pattern, PatternLibrary.contentsOf(pattern), null));
                taken++;
            } catch (java.io.IOException unreadable) {
                continue;
            }
        }
        return new Place(Where.LIBRARY, given);
    }

    /** Whether one of the pattern's terms is called by one of the words, by the library's index. */
    private static boolean labelled(DesignPattern pattern, List<String> queries) {
        for (String query : queries) {
            String wanted = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
            if (wanted.isEmpty()) {
                continue;
            }
            for (String label : pattern.getTermLabels()) {
                if (label.toLowerCase(Locale.ROOT).contains(wanted)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * A pattern's terms as candidates, classes first: each with its label - its IRI's last part
     * when the pattern gives none - its definition (R7), its kind and the pattern's id as its
     * source. One that an
     * import of {@code yours} declares already is used as it is, from that import.
     */
    public static List<Candidate> ofPattern(DesignPattern pattern,
            PatternLibrary.Contents contents, OWLOntology yours) {
        List<Candidate> found = new ArrayList<Candidate>();
        if (pattern == null || contents == null) {
            return found;
        }
        List<OWLEntity> entities = new ArrayList<OWLEntity>(contents.getClasses());
        entities.addAll(contents.getProperties());
        for (OWLEntity entity : entities) {
            IRI iri = entity.getIRI();
            String label = contents.labelOf(iri) != null ? contents.labelOf(iri)
                    : TermSearch.localName(iri.toString());
            OWLOntology importing = importDeclaring(yours, iri);
            String definition = contents.definitionOf(iri);
            found.add(importing != null
                    ? new Candidate(label, iri.toString(), kindOf(entity), definition,
                            nameOf(importing), Where.IMPORTED)
                    : new Candidate(label, iri.toString(), kindOf(entity), definition,
                            pattern.getId(), Where.LIBRARY));
        }
        return found;
    }

    /** The import of {@code yours} that declares {@code iri}; null when none does. */
    private static OWLOntology importDeclaring(OWLOntology yours, IRI iri) {
        if (yours == null) {
            return null;
        }
        for (OWLOntology part : yours.getImportsClosure()) {
            if (!part.equals(yours) && part.containsEntityInSignature(iri)) {
                return part;
            }
        }
        return null;
    }

    /** "Class", "Object property" and so on, as Find terms says them. */
    private static String kindOf(OWLEntity entity) {
        return entity.isOWLObjectProperty() ? "Object property"
                : entity.isOWLDataProperty() ? "Data property"
                : entity.isOWLAnnotationProperty() ? "Annotation property"
                : entity.isOWLNamedIndividual() ? "Individual" : "Class";
    }
}

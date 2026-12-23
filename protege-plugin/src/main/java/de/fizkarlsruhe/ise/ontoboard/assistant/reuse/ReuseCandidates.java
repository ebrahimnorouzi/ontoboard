package de.fizkarlsruhe.ise.ontoboard.assistant.reuse;

import de.fizkarlsruhe.ise.ontoboard.robot.TermSearch;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Candidates to reuse (1.159.0, C3): the terms OntoBoard finds for some words in the places it
 * knows - the terms the project imports already, the sources loaded in Find terms, the pattern
 * library. The assistant chooses among them and never names a term itself; a reuse card naming an
 * IRI that is not among them is refused. Pure: the places are given, each with its index.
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

        public Place(Where where, String source, TermSearch index) {
            this.where = where;
            this.source = source;
            this.index = index;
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
     * first.
     */
    public static List<Candidate> of(List<String> queries, List<Place> places, int perPlace) {
        List<Candidate> found = new ArrayList<Candidate>();
        Set<String> seen = new LinkedHashSet<String>();
        for (Place place : places) {
            int taken = 0;
            for (String query : queries) {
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
}

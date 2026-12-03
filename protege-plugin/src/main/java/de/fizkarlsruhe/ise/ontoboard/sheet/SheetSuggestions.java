package de.fizkarlsruhe.ise.ontoboard.sheet;

import de.fizkarlsruhe.ise.ontoboard.model.Curies;
import de.fizkarlsruhe.ise.ontoboard.axiom.TermChoices;
import de.fizkarlsruhe.ise.ontoboard.model.DisplayLabels;
import de.fizkarlsruhe.ise.ontoboard.robot.TemplateColumns;
import de.fizkarlsruhe.ise.ontoboard.robot.TemplateSheet;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLClassAssertionAxiom;
import org.semanticweb.owlapi.model.OWLClassExpression;
import org.semanticweb.owlapi.model.OWLEntity;
import org.semanticweb.owlapi.model.OWLNamedIndividual;
import org.semanticweb.owlapi.model.OWLObjectPropertyRangeAxiom;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLSubClassOfAxiom;
import org.semanticweb.owlapi.model.parameters.Imports;

/**
 * What a sheet's cell offers as somebody types (F3, 1.157.0, N21).
 *
 * <p>Asked for: "if i want to look for a class in Kind colum, or use a property then it should be
 * equipped with the search and retrieve the terms". The cell's combo offered every label of every
 * kind - a property in a TYPE cell as readily as a class - and only on Enter. This knows what each
 * term is, from the ontology with its imports and from the sheets' rows as the build reads them,
 * and what each column wants: classes for a type, individuals for an {@code I} property - those
 * of its range first - every named term for {@code AI}, and, for the template row, the properties
 * a keyword takes. Matching is F1's ({@link FoldedName}). What a cell gets written is the label,
 * unless another term of its kind has it too: then its CURIE, which names one.
 */
public final class SheetSuggestions {

    /** What a term is. */
    public enum Kind {
        CLASS("class"),
        OBJECT_PROPERTY("object property"),
        DATA_PROPERTY("data property"),
        ANNOTATION_PROPERTY("annotation property"),
        INDIVIDUAL("individual");

        private final String said;

        Kind(String said) {
            this.said = said;
        }

        /** As a person reads it: "object property". */
        public String said() {
            return said;
        }
    }

    /** One term offered for what was typed, and what choosing it writes. */
    public static final class Suggestion {
        private final Term term;
        private final boolean fits;
        private final String written;
        private final String why;

        Suggestion(Term term, boolean fits, String written, String why) {
            this.term = term;
            this.fits = fits;
            this.written = written;
            this.why = why;
        }

        public String label() {
            return term.label;
        }

        public IRI iri() {
            return term.iri;
        }

        public Kind kind() {
            return term.kind;
        }

        /** "yours", an import's name, or "sheet toppings, row 4". */
        public String source() {
            return term.source;
        }

        /** What the cell gets: the label, or the CURIE where the label names two of a kind. */
        public String written() {
            return written;
        }

        /** Why {@link #written} is not the label; null when it is. */
        public String why() {
            return why;
        }

        /** For an {@code I} column: whether the term is of the property's range. */
        public boolean fits() {
            return fits;
        }

        @Override
        public String toString() {
            return term.label + " - " + term.kind.said + " - " + term.source;
        }
    }

    /** A term, its names folded once. */
    private static final class Term {
        final IRI iri;
        final String label;
        final Kind kind;
        final String source;
        final String identifier;
        final FoldedName name;
        /** For an individual: the classes it is asserted to be. */
        final Set<IRI> types;

        Term(IRI iri, String label, Kind kind, String source, String identifier,
                Set<IRI> types) {
            this.iri = iri;
            this.label = label;
            this.kind = kind;
            this.source = source;
            this.identifier = identifier;
            this.name = new FoldedName(label, identifier, iri.getShortForm());
            this.types = types;
        }
    }

    private static final String OWL = "http://www.w3.org/2002/07/owl#";
    private static final Comparator<Term> BY_LABEL = new Comparator<Term>() {
        @Override
        public int compare(Term left, Term right) {
            int byLabel = left.label.compareToIgnoreCase(right.label);
            return byLabel != 0 ? byLabel : left.identifier.compareTo(right.identifier);
        }
    };

    private final OWLOntology ontology;
    private final Map<String, String> prefixes;
    private final List<Term> fromTheOntology;
    private final List<Term> terms;
    private final Map<Kind, Map<String, Set<IRI>>> byLabel;
    private final HeadingProperty.Context headings;
    private final Map<IRI, Set<IRI>> ancestors = new HashMap<IRI, Set<IRI>>();

    private SheetSuggestions(OWLOntology ontology, Map<String, String> prefixes,
            List<Term> fromTheOntology, Map<String, List<List<String>>> sheets) {
        this.ontology = ontology;
        this.prefixes = prefixes == null ? Collections.<String, String>emptyMap() : prefixes;
        this.fromTheOntology = fromTheOntology;
        Map<String, List<List<String>>> read = sheets == null
                ? Collections.<String, List<List<String>>>emptyMap() : sheets;
        List<Term> all = new ArrayList<Term>(fromTheOntology);
        Set<String> known = new HashSet<String>();
        for (Term term : fromTheOntology) {
            known.add(term.kind + " " + term.iri + " " + term.label);
        }
        for (Term term : termsOf(read)) {
            if (known.add(term.kind + " " + term.iri + " " + term.label)) {
                all.add(term);
            }
        }
        Collections.sort(all, BY_LABEL);
        this.terms = all;
        this.byLabel = new HashMap<Kind, Map<String, Set<IRI>>>();
        for (Kind kind : Kind.values()) {
            byLabel.put(kind, new HashMap<String, Set<IRI>>());
        }
        for (Term term : all) {
            Map<String, Set<IRI>> ofKind = byLabel.get(term.kind);
            Set<IRI> named = ofKind.get(term.label);
            if (named == null) {
                named = new LinkedHashSet<IRI>();
                ofKind.put(term.label, named);
            }
            named.add(term.iri);
        }
        this.headings = HeadingProperty.Context.of(ontology, read, this.prefixes);
    }

    /**
     * The terms of {@code ontology} and its imports, and of the sheets' rows.
     *
     * @param prefixes the build's, as {@link TemplateSheet#prefixesOf} gives them
     */
    public static SheetSuggestions of(OWLOntology ontology,
            Map<String, List<List<String>>> sheets, Map<String, String> prefixes) {
        return new SheetSuggestions(ontology, prefixes, termsOf(ontology), sheets);
    }

    /** The same ontology's terms, and these sheets' rows: after an edit. */
    public SheetSuggestions withSheets(Map<String, List<List<String>>> sheets) {
        return new SheetSuggestions(ontology, prefixes, fromTheOntology, sheets);
    }

    /** What {@code column}'s cell offers for {@code typed}, at most {@code limit}. */
    public List<Suggestion> forColumn(TemplateColumns.Column column, String typed, int limit) {
        String folded = LabelIndex.loosen(typed == null ? "" : typed);
        if (column == null || folded.isEmpty() || limit <= 0) {
            return Collections.emptyList();
        }
        String keyword = keywordOf(column.getSpec());
        Set<Kind> kinds;
        Set<IRI> ranges = null;
        boolean expression = false;
        switch (column.getKind()) {
            case TYPE:
                kinds = EnumSet.of(Kind.CLASS);
                break;
            case CLASS_EXPRESSION:
                kinds = EnumSet.of(Kind.CLASS);
                expression = true;
                break;
            case ANNOTATION_IRI:
                kinds = EnumSet.allOf(Kind.class);
                break;
            case INDIVIDUAL:
                if ("TI".equals(keyword)) {
                    kinds = EnumSet.of(Kind.CLASS);
                    expression = true;
                } else {
                    kinds = EnumSet.of(Kind.INDIVIDUAL);
                    if ("I".equals(keyword)) {
                        ranges = rangesOf(column);
                    }
                }
                break;
            default:
                return Collections.emptyList();
        }
        return ranked(folded, kinds, ranges, expression, limit);
    }

    /**
     * The properties a template keyword takes, for the template row: object and data properties
     * for {@code I}, annotation properties for {@code A}, {@code AL}, {@code AT} and {@code AI}.
     * What each writes goes after the keyword: the label in quotes, or the CURIE.
     */
    public List<Suggestion> properties(String keyword, String typed, int limit) {
        String folded = LabelIndex.loosen(typed == null ? "" : typed);
        String word = keywordOf(keyword);
        Set<Kind> kinds;
        if ("I".equals(word)) {
            kinds = EnumSet.of(Kind.OBJECT_PROPERTY, Kind.DATA_PROPERTY);
        } else if ("A".equals(word) || "AL".equals(word) || "AT".equals(word)
                || "AI".equals(word)) {
            kinds = EnumSet.of(Kind.ANNOTATION_PROPERTY);
        } else {
            return Collections.emptyList();
        }
        if (folded.isEmpty() || limit <= 0) {
            return Collections.emptyList();
        }
        List<Suggestion> found = new ArrayList<Suggestion>();
        for (Term term : ranked(folded, kinds)) {
            Set<IRI> same = new HashSet<IRI>();
            for (Kind kind : kinds) {
                Set<IRI> named = byLabel.get(kind).get(term.label);
                if (named != null) {
                    same.addAll(named);
                }
            }
            boolean unique = same.size() <= 1;
            found.add(new Suggestion(term, false, unique ? "'" + term.label + "'"
                    : curieOf(term.iri), unique ? null : "written as " + curieOf(term.iri)
                            + ": another property is called '" + term.label + "'"));
            if (found.size() == limit) {
                break;
            }
        }
        return found;
    }

    private List<Suggestion> ranked(String folded, Set<Kind> kinds, Set<IRI> ranges,
            boolean expression, int limit) {
        List<Term> matched = ranked(folded, kinds);
        List<Suggestion> fitting = new ArrayList<Suggestion>();
        List<Suggestion> others = new ArrayList<Suggestion>();
        for (Term term : matched) {
            boolean fits = ranges != null && fits(term, ranges);
            Set<IRI> same = byLabel.get(term.kind).get(term.label);
            boolean unique = same == null || same.size() <= 1;
            String written = unique ? (expression && needsQuotes(term.label)
                    ? "'" + term.label + "'" : term.label) : curieOf(term.iri);
            (fits ? fitting : others).add(new Suggestion(term, fits, written, unique ? null
                    : "written as " + written + ": another " + term.kind.said + " is called '"
                            + term.label + "'"));
        }
        List<Suggestion> found = new ArrayList<Suggestion>(fitting);
        found.addAll(others);
        return found.size() <= limit ? found : new ArrayList<Suggestion>(found.subList(0, limit));
    }

    /** The terms of these kinds that {@code folded} finds, the best first, as F1 ranks them. */
    private List<Term> ranked(String folded, Set<Kind> kinds) {
        List<List<Term>> byRank = new ArrayList<List<Term>>();
        for (int rank = 0; rank < 4; rank++) {
            byRank.add(new ArrayList<Term>());
        }
        for (Term term : terms) {
            if (kinds.contains(term.kind)) {
                int rank = term.name.rank(folded);
                if (rank >= 0) {
                    byRank.get(rank).add(term);
                }
            }
        }
        List<Term> found = new ArrayList<Term>();
        for (List<Term> ranked : byRank) {
            found.addAll(ranked);
        }
        return found;
    }

    /** The named classes an {@code I} column's object property ranges over; null for none. */
    private Set<IRI> rangesOf(TemplateColumns.Column column) {
        HeadingProperty property = HeadingProperty.resolve(column, headings);
        if (ontology == null || property.state() != HeadingProperty.State.RESOLVED) {
            return null;
        }
        Set<IRI> ranges = new LinkedHashSet<IRI>();
        OWLEntity asProperty = ontology.getOWLOntologyManager().getOWLDataFactory()
                .getOWLObjectProperty(property.iri());
        for (OWLOntology part : ontology.getImportsClosure()) {
            for (OWLObjectPropertyRangeAxiom range : part.getObjectPropertyRangeAxioms(
                    asProperty.asOWLObjectProperty())) {
                if (!range.getRange().isAnonymous()) {
                    ranges.add(range.getRange().asOWLClass().getIRI());
                }
            }
        }
        return ranges.isEmpty() ? null : ranges;
    }

    private boolean fits(Term term, Set<IRI> ranges) {
        if (term.kind != Kind.INDIVIDUAL) {
            return false;
        }
        for (IRI type : term.types) {
            if (ranges.contains(type)) {
                return true;
            }
            for (IRI above : ancestorsOf(type)) {
                if (ranges.contains(above)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** The named classes above {@code type}, asserted, through the imports. */
    private Set<IRI> ancestorsOf(IRI type) {
        Set<IRI> known = ancestors.get(type);
        if (known != null) {
            return known;
        }
        Set<IRI> found = new LinkedHashSet<IRI>();
        if (ontology != null) {
            Deque<IRI> next = new ArrayDeque<IRI>();
            next.add(type);
            while (!next.isEmpty()) {
                OWLClass at = ontology.getOWLOntologyManager().getOWLDataFactory()
                        .getOWLClass(next.poll());
                for (OWLOntology part : ontology.getImportsClosure()) {
                    for (OWLSubClassOfAxiom axiom : part.getSubClassAxiomsForSubClass(at)) {
                        OWLClassExpression above = axiom.getSuperClass();
                        if (!above.isAnonymous() && found.add(above.asOWLClass().getIRI())) {
                            next.add(above.asOWLClass().getIRI());
                        }
                    }
                }
            }
        }
        ancestors.put(type, found);
        return found;
    }

    /** A CURIE the build can read, else the whole IRI. */
    private String curieOf(IRI iri) {
        String text = iri.toString();
        String best = null;
        int longest = 0;
        for (Map.Entry<String, String> prefix : prefixes.entrySet()) {
            String address = prefix.getValue();
            if (address != null && address.length() > longest && text.startsWith(address)) {
                String name = prefix.getKey();
                best = (name.endsWith(":") ? name : name + ":") + text.substring(address.length());
                longest = address.length();
            }
        }
        if (best == null) {
            for (Map.Entry<String, String> prefix : TemplateSheet.builtInPrefixes().entrySet()) {
                String address = prefix.getValue();
                if (address != null && address.length() > longest && text.startsWith(address)) {
                    best = prefix.getKey() + ":" + text.substring(address.length());
                    longest = address.length();
                }
            }
        }
        return best == null ? text : best;
    }

    /** Whether a class expression needs the label quoted: anything but letters and digits. */
    private static boolean needsQuotes(String label) {
        for (int at = 0; at < label.length(); at++) {
            char each = label.charAt(at);
            if (!Character.isLetterOrDigit(each) && each != '_') {
                return true;
            }
        }
        return false;
    }

    private static String keywordOf(String spec) {
        String rest = spec == null ? "" : spec.trim();
        while (rest.startsWith(">")) {
            rest = rest.substring(1).trim();
        }
        int space = rest.indexOf(' ');
        return (space > 0 ? rest.substring(0, space) : rest).toUpperCase(Locale.ROOT);
    }

    // ---------------------------------------------------------------- the ontology's terms

    private static List<Term> termsOf(OWLOntology ontology) {
        List<Term> found = new ArrayList<Term>();
        if (ontology == null) {
            return found;
        }
        Map<String, String> curies = Curies.prefixesOf(ontology);
        Map<IRI, String> sources = TermChoices.sourcesOf(ontology);
        List<Object[]> entities = new ArrayList<Object[]>();
        for (OWLClass each : ontology.getClassesInSignature(Imports.INCLUDED)) {
            if (!each.isBuiltIn()) {
                entities.add(new Object[] {each, Kind.CLASS});
            }
        }
        for (OWLEntity each : ontology.getObjectPropertiesInSignature(Imports.INCLUDED)) {
            if (!each.isBuiltIn()) {
                entities.add(new Object[] {each, Kind.OBJECT_PROPERTY});
            }
        }
        for (OWLEntity each : ontology.getDataPropertiesInSignature(Imports.INCLUDED)) {
            if (!each.isBuiltIn()) {
                entities.add(new Object[] {each, Kind.DATA_PROPERTY});
            }
        }
        for (OWLEntity each : ontology.getAnnotationPropertiesInSignature(Imports.INCLUDED)) {
            entities.add(new Object[] {each, Kind.ANNOTATION_PROPERTY});
        }
        for (OWLNamedIndividual each : ontology.getIndividualsInSignature(Imports.INCLUDED)) {
            entities.add(new Object[] {each, Kind.INDIVIDUAL});
        }
        Map<String, Integer> identifiers = new HashMap<String, Integer>();
        List<Object[]> rows = new ArrayList<Object[]>();
        for (Object[] each : entities) {
            OWLEntity entity = (OWLEntity) each[0];
            IRI iri = entity.getIRI();
            String label = DisplayLabels.forEntity(ontology, entity);
            if (label == null || label.trim().isEmpty()) {
                label = iri.getShortForm();
            }
            String curie = Curies.curieFor(curies, iri.toString());
            String identifier = curie != null ? curie : iri.getShortForm();
            Integer seen = identifiers.get(identifier);
            identifiers.put(identifier, seen == null ? 1 : seen + 1);
            rows.add(new Object[] {entity, each[1], label.trim(), identifier});
        }
        for (Object[] row : rows) {
            OWLEntity entity = (OWLEntity) row[0];
            String identifier = (String) row[3];
            if (identifiers.get(identifier) > 1) {
                identifier = entity.getIRI().toString();
            }
            String from = sources.get(entity.getIRI());
            found.add(new Term(entity.getIRI(), (String) row[2], (Kind) row[1],
                    from == null ? "yours" : from, identifier,
                    entity.isOWLNamedIndividual() ? typesOf(ontology,
                            entity.asOWLNamedIndividual()) : Collections.<IRI>emptySet()));
        }
        return found;
    }

    private static Set<IRI> typesOf(OWLOntology ontology, OWLNamedIndividual individual) {
        Set<IRI> types = new LinkedHashSet<IRI>();
        for (OWLOntology part : ontology.getImportsClosure()) {
            for (OWLClassAssertionAxiom axiom : part.getClassAssertionAxioms(individual)) {
                if (!axiom.getClassExpression().isAnonymous()) {
                    types.add(axiom.getClassExpression().asOWLClass().getIRI());
                }
            }
        }
        return types;
    }

    // ---------------------------------------------------------------- the sheets' rows

    private List<Term> termsOf(Map<String, List<List<String>>> sheets) {
        List<Term> found = new ArrayList<Term>();
        Map<String, IRI> classesByLabel = new HashMap<String, IRI>();
        for (Term term : fromTheOntology) {
            if (term.kind == Kind.CLASS) {
                classesByLabel.put(term.label, term.iri);
            }
        }
        for (Map.Entry<String, List<List<String>>> sheet : sheets.entrySet()) {
            List<List<String>> rows = sheet.getValue();
            if (rows == null || rows.size() < 3) {
                continue;
            }
            String name = sheetName(sheet.getKey());
            TemplateColumns columns = TemplateColumns.of(rows);
            TemplateColumns.Column id = columns.firstOf(TemplateColumns.Kind.ID);
            TemplateColumns.Column type = columns.firstOf(TemplateColumns.Kind.TYPE);
            List<TemplateColumns.Column> labels = columns.labelColumns();
            if (id == null) {
                continue;
            }
            for (int at = 2; at < rows.size(); at++) {
                List<String> row = rows.get(at);
                String identifier = cell(row, id.getNumber()).trim();
                IRI iri = iriOf(identifier);
                if (iri == null) {
                    continue;
                }
                String typeCell = type == null ? "" : cell(row, type.getNumber()).trim();
                Kind kind = kindOf(typeCell);
                if (kind == null) {
                    continue;
                }
                Set<IRI> types = Collections.<IRI>emptySet();
                if (kind == Kind.INDIVIDUAL && !typeCell.isEmpty() && !isOwlType(typeCell)) {
                    IRI typed = iriOf(typeCell);
                    if (typed == null) {
                        typed = classesByLabel.get(typeCell);
                    }
                    types = typed == null ? Collections.<IRI>emptySet()
                            : Collections.singleton(typed);
                }
                String label = "";
                for (TemplateColumns.Column each : labels) {
                    label = cell(row, each.getNumber()).trim();
                    if (!label.isEmpty()) {
                        break;
                    }
                }
                found.add(new Term(iri, label.isEmpty() ? identifier : label, kind,
                        "sheet " + name + ", row " + (at + 1), identifier, types));
            }
        }
        return found;
    }

    /**
     * What a row is, as ROBOT reads its TYPE cell: a class when it is empty - ROBOT's default -
     * or names {@code owl:Class}; a property of the kind it names; otherwise an individual, of the
     * class the cell names. Null for a datatype.
     */
    private static Kind kindOf(String type) {
        String said = type.trim();
        String lower = said.toLowerCase(Locale.ROOT);
        if (said.isEmpty() || said.equals("owl:Class") || said.equals(OWL + "Class")
                || lower.equals("class")) {
            return Kind.CLASS;
        }
        if (said.equals("owl:ObjectProperty") || said.equals(OWL + "ObjectProperty")
                || lower.equals("object property")) {
            return Kind.OBJECT_PROPERTY;
        }
        if (said.equals("owl:DatatypeProperty") || said.equals(OWL + "DatatypeProperty")
                || lower.equals("data property") || lower.equals("datatype property")) {
            return Kind.DATA_PROPERTY;
        }
        if (said.equals("owl:AnnotationProperty") || said.equals(OWL + "AnnotationProperty")
                || lower.equals("annotation property")) {
            return Kind.ANNOTATION_PROPERTY;
        }
        if (said.equals("owl:Datatype") || said.equals("rdfs:Datatype")
                || lower.equals("datatype")) {
            return null;
        }
        return Kind.INDIVIDUAL;
    }

    private static boolean isOwlType(String type) {
        return type.startsWith("owl:") || type.startsWith(OWL)
                || type.toLowerCase(Locale.ROOT).endsWith("individual");
    }

    /** A sheet's identifier as ROBOT reads it: a full IRI, or a CURIE it can expand. */
    private IRI iriOf(String identifier) {
        String text = identifier == null ? "" : identifier.trim();
        if (text.isEmpty()) {
            return null;
        }
        if (text.startsWith("<") && text.endsWith(">") && text.length() > 2) {
            return IRI.create(text.substring(1, text.length() - 1));
        }
        if (text.startsWith("http://") || text.startsWith("https://")) {
            return IRI.create(text);
        }
        int colon = text.indexOf(':');
        if (colon <= 0 || text.indexOf(' ') >= 0) {
            return null;
        }
        String name = text.substring(0, colon);
        String address = prefixes.get(name + ":");
        if (address == null) {
            address = prefixes.get(name);
        }
        if (address == null) {
            address = TemplateSheet.builtInPrefixes().get(name);
        }
        return address == null ? null : IRI.create(address + text.substring(colon + 1));
    }

    private static String sheetName(String key) {
        String lower = key.toLowerCase(Locale.ROOT);
        return lower.endsWith(".tsv") || lower.endsWith(".csv")
                ? key.substring(0, key.length() - 4) : key;
    }

    private static String cell(List<String> row, int number) {
        return row == null || number < 1 || number > row.size() || row.get(number - 1) == null
                ? "" : row.get(number - 1);
    }
}

package de.fizkarlsruhe.ise.ontoboard.sheet;

import de.fizkarlsruhe.ise.ontoboard.Counted;
import de.fizkarlsruhe.ise.ontoboard.robot.TemplateColumns;
import de.fizkarlsruhe.ise.ontoboard.robot.TemplateSheet;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAnnotationAssertionAxiom;
import org.semanticweb.owlapi.model.OWLEntity;
import org.semanticweb.owlapi.model.OWLLiteral;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.parameters.Imports;

/**
 * What a sheet's heading names as its property (F3, 1.157.0, N20): {@code I 'denoted by'},
 * {@code I obo:IAO_0000235}, {@code A 'definition'}.
 *
 * <p>Asked for: "if the property label is also used in the table with 'label' like I 'denoted by'
 * then it should work because the ontology should be available in the background". The build
 * does understand a label: ROBOT's checker is filled with the ontology and its imports. But three
 * headings it passes over without a word (measured 2026-12-02, N20's table): in an {@code I}
 * column a label nobody has, and a prefix nobody declares, leave the column out; and a label two
 * properties share - in any column - takes one of them. So a heading is resolved here as ROBOT's
 * checker resolves it - among the properties its keyword takes, by {@code rdfs:label} or by the
 * short form of the IRI, in the ontology, its imports and the sheets' own property rows - and what
 * it cannot resolve is said.
 */
public final class HeadingProperty {

    /** What the heading's property came to. */
    public enum State {
        /** One property: by its label, or a CURIE or IRI ROBOT builds with, declared or not. */
        RESOLVED,
        /** A label no property of the keyword's kind has, or a prefix nobody declares. */
        UNKNOWN,
        /** A label two or more properties of the keyword's kind share. */
        SHARED,
        /** The column takes no property: {@code TI %}, {@code LABEL}, {@code SC %}. */
        NONE
    }

    private static final String OWL = "http://www.w3.org/2002/07/owl#";
    private static final Pattern TAGGED = Pattern.compile("^('.*')@[A-Za-z][A-Za-z0-9-]*$");

    /** The properties of a book by name, read once for all its headings. */
    public static final class Context {
        private final Map<String, Set<IRI>> objectAndData = new LinkedHashMap<String, Set<IRI>>();
        private final Map<String, Set<IRI>> annotation = new LinkedHashMap<String, Set<IRI>>();
        private final Map<String, String> prefixes;

        private Context(Map<String, String> prefixes) {
            this.prefixes = prefixes == null ? Collections.<String, String>emptyMap() : prefixes;
        }

        /**
         * The properties of {@code ontology} and its imports, and of the sheets' rows typed as
         * properties, by label and by the short form of their IRI.
         *
         * @param prefixes the build's, as {@link TemplateSheet#prefixesOf} gives them
         */
        public static Context of(OWLOntology ontology, Map<String, List<List<String>>> sheets,
                Map<String, String> prefixes) {
            Context context = new Context(prefixes);
            if (ontology != null) {
                for (OWLEntity property : ontology.getObjectPropertiesInSignature(
                        Imports.INCLUDED)) {
                    context.name(context.objectAndData, property.getIRI(), ontology);
                }
                for (OWLEntity property : ontology.getDataPropertiesInSignature(
                        Imports.INCLUDED)) {
                    context.name(context.objectAndData, property.getIRI(), ontology);
                }
                for (OWLEntity property : ontology.getAnnotationPropertiesInSignature(
                        Imports.INCLUDED)) {
                    context.name(context.annotation, property.getIRI(), ontology);
                }
            }
            if (sheets != null) {
                for (List<List<String>> rows : sheets.values()) {
                    context.rowsOf(rows);
                }
            }
            return context;
        }

        private void name(Map<String, Set<IRI>> into, IRI iri, OWLOntology ontology) {
            add(into, iri.getShortForm(), iri);
            for (OWLOntology part : ontology.getImportsClosure()) {
                for (OWLAnnotationAssertionAxiom axiom : part.getAnnotationAssertionAxioms(iri)) {
                    if (axiom.getProperty().isLabel() && axiom.getValue() instanceof OWLLiteral) {
                        add(into, ((OWLLiteral) axiom.getValue()).getLiteral(), iri);
                    }
                }
            }
        }

        /** The rows a sheet types as properties, by their labels and the IRIs of their IDs. */
        private void rowsOf(List<List<String>> rows) {
            if (rows == null || rows.size() < 3) {
                return;
            }
            TemplateColumns columns = TemplateColumns.of(rows);
            TemplateColumns.Column id = columns.firstOf(TemplateColumns.Kind.ID);
            TemplateColumns.Column type = columns.firstOf(TemplateColumns.Kind.TYPE);
            if (id == null || type == null) {
                return;
            }
            for (int at = 2; at < rows.size(); at++) {
                List<String> row = rows.get(at);
                Map<String, Set<IRI>> into = kindOf(cell(row, type.getNumber()));
                IRI iri = into == null ? null : iriOf(cell(row, id.getNumber()));
                if (iri == null) {
                    continue;
                }
                add(into, iri.getShortForm(), iri);
                for (TemplateColumns.Column label : columns.labelColumns()) {
                    add(into, cell(row, label.getNumber()), iri);
                }
            }
        }

        private Map<String, Set<IRI>> kindOf(String type) {
            String written = type.trim();
            if (written.equals("owl:ObjectProperty") || written.equals(OWL + "ObjectProperty")
                    || written.equals("owl:DatatypeProperty")
                    || written.equals(OWL + "DatatypeProperty")) {
                return objectAndData;
            }
            if (written.equals("owl:AnnotationProperty")
                    || written.equals(OWL + "AnnotationProperty")) {
                return annotation;
            }
            return null;
        }

        private static void add(Map<String, Set<IRI>> into, String name, IRI iri) {
            String trimmed = name == null ? "" : name.trim();
            if (trimmed.isEmpty()) {
                return;
            }
            Set<IRI> named = into.get(trimmed);
            if (named == null) {
                named = new LinkedHashSet<IRI>();
                into.put(trimmed, named);
            }
            named.add(iri);
        }

        /** A sheet's identifier as ROBOT reads it: a full IRI, or a CURIE it can expand. */
        private IRI iriOf(String identifier) {
            String text = identifier == null ? "" : identifier.trim();
            if (text.startsWith("<") && text.endsWith(">") && text.length() > 2) {
                return IRI.create(text.substring(1, text.length() - 1));
            }
            if (text.startsWith("http://") || text.startsWith("https://")) {
                return IRI.create(text);
            }
            return expand(text);
        }

        /** A CURIE expanded with the build's prefixes, then ROBOT's own; null when neither has it. */
        IRI expand(String curie) {
            int colon = curie.indexOf(':');
            if (colon <= 0) {
                return null;
            }
            String name = curie.substring(0, colon);
            String address = prefixes.get(name + ":");
            if (address == null) {
                address = prefixes.get(name);
            }
            if (address == null) {
                address = TemplateSheet.builtInPrefixes().get(name);
            }
            return address == null ? null : IRI.create(address + curie.substring(colon + 1));
        }

        /** An IRI as a person reads it in a message: a CURIE where a prefix covers it. */
        String written(IRI iri) {
            String text = iri.toString();
            String best = null;
            String bestAddress = "";
            for (Map.Entry<String, String> prefix : prefixes.entrySet()) {
                String address = prefix.getValue();
                if (address != null && text.startsWith(address)
                        && address.length() > bestAddress.length()) {
                    String name = prefix.getKey();
                    best = (name.endsWith(":") ? name : name + ":")
                            + text.substring(address.length());
                    bestAddress = address;
                }
            }
            return best == null ? text : best;
        }

        private static String cell(List<String> row, int number) {
            return row == null || number < 1 || number > row.size() || row.get(number - 1) == null
                    ? "" : row.get(number - 1);
        }
    }

    private final State state;
    private final String keyword;
    private final String named;
    private final IRI iri;
    private final List<IRI> candidates;
    private final String problem;

    private HeadingProperty(State state, String keyword, String named, IRI iri,
            List<IRI> candidates, String problem) {
        this.state = state;
        this.keyword = keyword;
        this.named = named;
        this.iri = iri;
        this.candidates = Collections.unmodifiableList(candidates);
        this.problem = problem;
    }

    /** Resolves {@code column}'s property against a context built for this once. */
    public static HeadingProperty resolve(TemplateColumns.Column column,
            OWLOntology ontology, Map<String, List<List<String>>> sheets,
            Map<String, String> prefixes) {
        return resolve(column, Context.of(ontology, sheets, prefixes));
    }

    /** Resolves {@code column}'s property as ROBOT's checker resolves it. */
    public static HeadingProperty resolve(TemplateColumns.Column column, Context context) {
        String keyword = keywordOf(column.getSpec());
        boolean individual = "I".equals(keyword);
        boolean annotation = "A".equals(keyword) || "AL".equals(keyword)
                || "AT".equals(keyword) || "AI".equals(keyword);
        String named = nameIn(column.getProperty());
        if ((!individual && !annotation) || named.isEmpty() || "%".equals(named)) {
            return new HeadingProperty(State.NONE, keyword, named, null,
                    Collections.<IRI>emptyList(), null);
        }
        Map<String, Set<IRI>> byName = individual ? context.objectAndData : context.annotation;
        if (named.length() >= 2 && named.startsWith("'") && named.endsWith("'")) {
            return byName(keyword, named, named.substring(1, named.length() - 1), byName,
                    context);
        }
        if (named.length() > 2 && named.startsWith("<") && named.endsWith(">")) {
            return resolved(keyword, named, IRI.create(named.substring(1, named.length() - 1)));
        }
        if (named.startsWith("http://") || named.startsWith("https://")) {
            return resolved(keyword, named, IRI.create(named));
        }
        if (named.indexOf(':') > 0) {
            IRI expanded = context.expand(named);
            if (expanded != null) {
                return resolved(keyword, named, expanded);
            }
            String prefix = named.substring(0, named.indexOf(':') + 1);
            return new HeadingProperty(State.UNKNOWN, keyword, named, null,
                    Collections.<IRI>emptyList(), prefix + " is not a prefix the ontology "
                            + "declares or ROBOT knows, so " + named + " names no property: "
                            + consequence(individual));
        }
        // A word without quotes: ROBOT's checker looks it up as it looks up a quoted one.
        return byName(keyword, named, named, byName, context);
    }

    private static HeadingProperty resolved(String keyword, String named, IRI iri) {
        return new HeadingProperty(State.RESOLVED, keyword, named, iri,
                Collections.singletonList(iri), null);
    }

    private static HeadingProperty byName(String keyword, String named, String name,
            Map<String, Set<IRI>> byName, Context context) {
        boolean individual = "I".equals(keyword);
        Set<IRI> found = byName.get(name.trim());
        if (found == null || found.isEmpty()) {
            return new HeadingProperty(State.UNKNOWN, keyword, named, null,
                    Collections.<IRI>emptyList(), "No " + (individual ? "object or data property"
                            : "annotation property") + " is called '" + name + "' in the "
                            + "ontology, its imports or the sheets: " + consequence(individual));
        }
        List<IRI> candidates = new ArrayList<IRI>(found);
        if (candidates.size() == 1) {
            return resolved(keyword, named, candidates.get(0));
        }
        List<String> written = new ArrayList<String>();
        for (IRI candidate : candidates) {
            written.add(context.written(candidate));
        }
        String listed = written.size() == 2 ? written.get(0) + " and " + written.get(1)
                : String.join(", ", written.subList(0, written.size() - 1)) + " and "
                        + written.get(written.size() - 1);
        return new HeadingProperty(State.SHARED, keyword, named, null, candidates,
                Counted.of(candidates.size(), "property is", "properties are") + " called '"
                        + name + "': " + listed + ". The build takes one of them, without a "
                        + "word: write the one you mean by its CURIE, as " + keyword + " "
                        + written.get(0) + ".");
    }

    private static String consequence(boolean individual) {
        return individual ? "the build leaves this column out, without a word."
                : "the build stops at each row of this column.";
    }

    /** The keyword of a template string: its first word, after any {@code >}. */
    private static String keywordOf(String spec) {
        String rest = spec == null ? "" : spec.trim();
        while (rest.startsWith(">")) {
            rest = rest.substring(1).trim();
        }
        int space = rest.indexOf(' ');
        return (space > 0 ? rest.substring(0, space) : rest).toUpperCase(Locale.ROOT);
    }

    /**
     * The property as written, without a language tag after a quoted label - which
     * {@link TemplateColumns} leaves on when the label has a space.
     */
    private static String nameIn(String property) {
        String text = property == null ? "" : property.trim();
        Matcher tagged = TAGGED.matcher(text);
        return tagged.matches() ? tagged.group(1) : text;
    }

    public State state() {
        return state;
    }

    /** The property, when {@link State#RESOLVED}; null otherwise. */
    public IRI iri() {
        return iri;
    }

    /** The properties the label names: two or more when {@link State#SHARED}. */
    public List<IRI> candidates() {
        return candidates;
    }

    /** The property as the heading names it: {@code 'denoted by'}, {@code obo:IAO_0000235}. */
    public String named() {
        return named;
    }

    /** The template's keyword: {@code I}, {@code A}, {@code AL}, {@code AT} or {@code AI}. */
    public String keyword() {
        return keyword;
    }

    /** What is wrong, in a sentence; null when nothing is. */
    public String problem() {
        return problem;
    }

    /**
     * Whether ROBOT says nothing of it (N20's table): an unknown property in an {@code I}
     * column, and a label two properties share in any column. ROBOT reports the others itself,
     * on each row.
     */
    public boolean silentInTheBuild() {
        return state == State.SHARED || (state == State.UNKNOWN && "I".equals(keyword));
    }
}

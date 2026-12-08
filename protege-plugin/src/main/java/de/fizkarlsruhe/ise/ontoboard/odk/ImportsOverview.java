package de.fizkarlsruhe.ise.ontoboard.odk;

import de.fizkarlsruhe.ise.ontoboard.robot.ImportProvenance;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLOntology;

/**
 * What each import brings, how, and where imports overlap: the numbers under Imports graph's
 * picture and its table (F6, 1.157.0).
 *
 * <p>Asked for: "import graph, should have more features that just showing the graph of imports,
 * maybe some statistics of what was imported, how (method of import), what is the overlap of the
 * imports". Imported terms already knew what each import brings and which terms several bring;
 * this puts it per import, as one table:
 * <ul>
 *   <li>its method - ODK's module type, and for slme the method (BOT, TOP, STAR); a library
 *       pattern's module; or an ontology imported whole;</li>
 *   <li>its terms, chosen and brought along, counted as Imported terms counts them, and its
 *       axioms;</li>
 *   <li>its source, its repository, and the source's version as the module records it;</li>
 *   <li>the imports it shares terms with, and how many of those terms the two word
 *       differently (D20).</li>
 * </ul>
 *
 * <p>No Swing: what the window draws is tested as numbers.
 */
public final class ImportsOverview {

    /** One term of an import, as a click on the import lists it. */
    public static final class TermLine {
        private final String label;
        private final String iri;
        private final String how;
        private final String alsoIn;

        /**
         * @param how    "chosen", "brought along" and so on
         * @param alsoIn the other imports that bring it, and whether they word it differently
         */
        public TermLine(String label, String iri, String how, String alsoIn) {
            this.label = label;
            this.iri = iri;
            this.how = how;
            this.alsoIn = alsoIn == null ? "" : alsoIn;
        }

        public String label() {
            return label;
        }

        public String iri() {
            return iri;
        }

        public String how() {
            return how;
        }

        public String alsoIn() {
            return alsoIn;
        }
    }

    /** One import, as the table has it. */
    public static final class Row {
        private final String name;
        private final String method;
        private final int chosen;
        private final int broughtAlong;
        private final int axioms;
        private final String source;
        private final String repository;
        private final String version;
        private final Map<String, Integer> sharedWith;
        private final int wordedDifferently;
        private final List<TermLine> terms;
        private final IRI ontologyIri;
        private final boolean ownComponent;

        /** One import's numbers; the window's tests make them as the window shows them. */
        public Row(String name, String method, int chosen, int broughtAlong, int axioms,
                String source, String repository, String version, Map<String, Integer> sharedWith,
                int wordedDifferently, List<TermLine> terms, IRI ontologyIri) {
            this(name, method, chosen, broughtAlong, axioms, source, repository, version,
                    sharedWith, wordedDifferently, terms, ontologyIri, false);
        }

        /** The same, for one of the project's own components when {@code ownComponent}. */
        public Row(String name, String method, int chosen, int broughtAlong, int axioms,
                String source, String repository, String version, Map<String, Integer> sharedWith,
                int wordedDifferently, List<TermLine> terms, IRI ontologyIri,
                boolean ownComponent) {
            this.ownComponent = ownComponent;
            this.name = name;
            this.method = method;
            this.chosen = chosen;
            this.broughtAlong = broughtAlong;
            this.axioms = axioms;
            this.source = source;
            this.repository = repository;
            this.version = version;
            this.sharedWith = Collections.unmodifiableMap(sharedWith);
            this.wordedDifferently = wordedDifferently;
            this.terms = Collections.unmodifiableList(terms);
            this.ontologyIri = ontologyIri;
        }

        /** The module's ontology IRI, for the graph's node of it; null when it is not open. */
        public IRI ontologyIri() {
            return ontologyIri;
        }

        public String name() {
            return name;
        }

        /**
         * "BOT", "filter", "minimal", "mirror", "custom", "pattern library", "imported whole", or
         * "component" for one of the project's own.
         */
        public String method() {
            return method;
        }

        /** The terms on its list. */
        public int chosen() {
            return chosen;
        }

        /** The terms it holds because a chosen one needs them. */
        public int broughtAlong() {
            return broughtAlong;
        }

        /** Its module's axioms; -1 when the module is not built or not open. */
        public int axioms() {
            return axioms;
        }

        /** Where it is read from, or "" when not recorded. */
        public String source() {
            return source;
        }

        /** Where its source is kept, or "" when not recorded. */
        public String repository() {
            return repository;
        }

        /** The source's version as the module records it, or "not recorded". */
        public String version() {
            return version;
        }

        /** The other imports it shares terms with, each with how many. */
        public Map<String, Integer> sharedWith() {
            return sharedWith;
        }

        /** How many of its shared terms another import words differently. */
        public int wordedDifferently() {
            return wordedDifferently;
        }

        /** Its terms, for a click on it to list. */
        public List<TermLine> terms() {
            return terms;
        }

        /**
         * Whether it is one of the project's own components (N1.3, 1.158.0): it shares nothing,
         * for the overlaps are between the imports from elsewhere.
         */
        public boolean isOwnComponent() {
            return ownComponent;
        }

        @Override
        public String toString() {
            return name;
        }
    }

    /** Two imports that bring the same terms. */
    public static final class Overlap {
        private final String a;
        private final String b;
        private final int shared;
        private final int wordedDifferently;

        public Overlap(String a, String b, int shared, int wordedDifferently) {
            this.a = a;
            this.b = b;
            this.shared = shared;
            this.wordedDifferently = wordedDifferently;
        }

        public String a() {
            return a;
        }

        public String b() {
            return b;
        }

        /** How many terms both bring. */
        public int shared() {
            return shared;
        }

        /** How many of those the two word differently. */
        public int wordedDifferently() {
            return wordedDifferently;
        }

        @Override
        public String toString() {
            return a + " - " + b + ": " + shared;
        }
    }

    private final List<Row> rows;
    private final List<Overlap> overlaps;

    private ImportsOverview(List<Row> rows, List<Overlap> overlaps) {
        this.rows = Collections.unmodifiableList(rows);
        this.overlaps = Collections.unmodifiableList(overlaps);
    }

    /**
     * The overview of these imports.
     *
     * @param sources    what Imported terms reads of the project
     * @param declared   the ODK configuration's import products
     * @param configYaml the ODK configuration, for the group's defaults; null outside ODK
     */
    public static ImportsOverview of(List<ImportedTerms.Source> sources,
            List<ImportProducts.Product> declared, String configYaml) {
        // N1.3 (1.158.0): the overlaps are between the imports from elsewhere. PMDco's 206 pairs
        // were mostly its own components using what its modules bring; a module's terms still
        // name them, in Also in.
        List<ImportedTerms.Source> elsewhere = new ArrayList<ImportedTerms.Source>();
        Map<String, ImportedTerms.Source> named = new HashMap<String, ImportedTerms.Source>();
        for (ImportedTerms.Source source : sources) {
            if (!source.isOwnComponent()) {
                elsewhere.add(source);
                if (!named.containsKey(source.getName())) {
                    named.put(source.getName(), source);
                }
            }
        }
        List<Row> rows = new ArrayList<Row>();
        for (ImportedTerms.Source source : sources) {
            Map<String, Integer> sharedWith = new LinkedHashMap<String, Integer>();
            int wordedDifferently = 0;
            for (ImportedTerms.Term term : source.isOwnComponent()
                    ? Collections.<ImportedTerms.Term>emptyList() : source.getTerms()) {
                boolean worded = false;
                for (String other : term.getAlsoIn()) {
                    ImportedTerms.Source them = named.get(other);
                    if (them == null) {
                        continue;
                    }
                    Integer before = sharedWith.get(other);
                    sharedWith.put(other, before == null ? 1 : before + 1);
                    worded = worded
                            || ImportedTerms.wordedDifferently(source, them, term.getIri());
                }
                wordedDifferently += worded ? 1 : 0;
            }
            OWLOntology module = source.getOntology();
            int chosen = source.getModule() == null ? 0 : source.countChosen();
            List<TermLine> lines = new ArrayList<TermLine>();
            for (ImportedTerms.Term term : source.getTerms()) {
                lines.add(new TermLine(term.getLabel(), term.getIri().toString(),
                        term.getHow().getWords(), term.describeAlsoIn()));
            }
            rows.add(new Row(source.getName(), methodOf(source, declared),
                    chosen, source.getTerms().size() - chosen,
                    module == null ? -1 : module.getAxiomCount(),
                    source.getFrom() == null ? "" : source.getFrom(),
                    source.getRepository() == null ? "" : source.getRepository(),
                    versionOf(module), sharedWith, wordedDifferently, lines,
                    module == null || !module.getOntologyID().getOntologyIRI().isPresent() ? null
                            : module.getOntologyID().getOntologyIRI().get(),
                    source.isOwnComponent()));
        }
        return new ImportsOverview(rows, overlapsOf(elsewhere));
    }

    /** An overview of rows and overlaps already counted: for the window's tests. */
    public static ImportsOverview made(List<Row> rows, List<Overlap> overlaps) {
        return new ImportsOverview(new ArrayList<Row>(rows), new ArrayList<Overlap>(overlaps));
    }

    /** ODK's module type and method, a library pattern, or an ontology imported whole. */
    static String methodOf(ImportedTerms.Source source, List<ImportProducts.Product> declared) {
        if (source.getPattern() != null) {
            return "pattern library";
        }
        if (source.getModule() == null) {
            return source.isOwnComponent() ? "component" : "imported whole";
        }
        ImportProducts.Product product = ImportProducts.named(declared, source.getName());
        if (product == null) {
            // The older layout: OntoBoard's own extraction, by its method.
            return source.getMethod().name();
        }
        // declaredIn gives the type and method in effect, the group's where the import gives none.
        return "slme".equals(product.getModuleType()) && product.getSlmeMethod() != null
                ? product.getSlmeMethod() : product.getModuleType();
    }

    /**
     * The source's version as the module records it: OntoBoard's provenance stamp
     * (prov:wasDerivedFrom), else its dcterms:source, which ODK's {@code odk:normalize
     * --add-source} writes with the source's version IRI.
     */
    static String versionOf(OWLOntology module) {
        if (module == null) {
            return "not recorded";
        }
        IRI cutFrom = ImportProvenance.cutFromOf(module);
        if (cutFrom != null) {
            return cutFrom.toString();
        }
        IRI source = ImportProvenance.sourceOf(module);
        return source != null ? source.toString() : "not recorded";
    }

    private static List<Overlap> overlapsOf(List<ImportedTerms.Source> sources) {
        List<Overlap> overlaps = new ArrayList<Overlap>();
        for (int at = 0; at < sources.size(); at++) {
            ImportedTerms.Source one = sources.get(at);
            for (ImportedTerms.Source other : sources.subList(at + 1, sources.size())) {
                int shared = 0;
                int worded = 0;
                for (ImportedTerms.Term term : one.getTerms()) {
                    if (term.getAlsoIn().contains(other.getName())) {
                        shared++;
                        worded += ImportedTerms.wordedDifferently(one, other, term.getIri())
                                ? 1 : 0;
                    }
                }
                if (shared > 0) {
                    overlaps.add(new Overlap(one.getName(), other.getName(), shared, worded));
                }
            }
        }
        return overlaps;
    }

    /** Each import, in Imported terms' order: its modules by name, then what is imported whole. */
    public List<Row> rows() {
        return rows;
    }

    /**
     * Each pair of imports from elsewhere that bring the same terms. The project's own components
     * are in no pair (N1.3, 1.158.0).
     */
    public List<Overlap> overlaps() {
        return overlaps;
    }

    /** The table's column names. */
    public static final String[] COLUMNS = {"Module", "Method", "Chosen", "Brought along",
        "Axioms", "Shared with", "Worded differently", "Source", "Repository", "Version"};

    /** One row's cells, as the table and the text have them. */
    public static String[] cells(Row row) {
        List<String> shared = new ArrayList<String>();
        for (Map.Entry<String, Integer> each : row.sharedWith().entrySet()) {
            shared.add(each.getKey() + " " + each.getValue());
        }
        return new String[] {row.name(), row.method(), String.valueOf(row.chosen()),
            String.valueOf(row.broughtAlong()),
            row.axioms() < 0 ? "not built" : String.valueOf(row.axioms()),
            String.join("; ", shared), String.valueOf(row.wordedDifferently()), row.source(),
            row.repository(), row.version()};
    }

    /** The table, tab-separated, with its column names first: what Copy as text copies. */
    public String asText() {
        StringBuilder text = new StringBuilder(String.join("\t", COLUMNS));
        for (Row row : rows) {
            text.append('\n').append(String.join("\t", cells(row)));
        }
        return text.toString();
    }
}

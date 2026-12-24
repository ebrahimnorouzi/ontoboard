package de.fizkarlsruhe.ise.ontoboard.odk;

import de.fizkarlsruhe.ise.ontoboard.model.DisplayLabels;
import de.fizkarlsruhe.ise.ontoboard.robot.ImportProvenance;
import de.fizkarlsruhe.ise.ontoboard.robot.TermExtract;
import de.fizkarlsruhe.ise.ontoboard.robot.TermList;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLClassExpression;
import org.semanticweb.owlapi.model.OWLDeclarationAxiom;
import org.semanticweb.owlapi.model.OWLEntity;
import org.semanticweb.owlapi.model.OWLObjectProperty;
import org.semanticweb.owlapi.model.OWLObjectPropertyExpression;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.parameters.Imports;

/**
 * Which terms an ontology takes from other ontologies, grouped by where each one comes from.
 *
 * <p>Asked for: "how can a user see which terms are imported from which ontologies, and add or
 * remove terms imported before, seeing the terms and their labels". The answer was spread over
 * four places - a module file, a term list of bare IRIs, the project's settings and the imports
 * dialog - and none of them said which terms somebody chose and which came along because a chosen
 * term needs them. This puts them in one list per source:
 *
 * <ul>
 *   <li><b>A module</b> (an import made from a term list) shows every term in it, each marked as
 *       <em>chosen</em> - on the list, so it can be removed - or <em>brought along</em>: a
 *       superclass or the like that the extraction keeps because a chosen term needs it, and which
 *       goes when the terms that need it go.
 *   <li><b>An ontology imported whole</b> shows its terms too, marked as such; there is no list to
 *       take one out of.
 * </ul>
 *
 * <p>Each term also says how many of your own axioms use it, which is the number to look at
 * before removing one. Pure OWL API; no Prot&eacute;g&eacute; types and no Swing.
 */
public final class ImportedTerms {

    private ImportedTerms() {
    }

    /** How a term came to be in the ontology. */
    public enum How {
        /** On the import's term list: somebody chose it, and it can be taken off again. */
        CHOSEN("chosen"),
        /** In the module because a chosen term needs it - a superclass, say. */
        BROUGHT_ALONG("brought along"),
        /** On the term list but not in the module: rebuilt since, or gone from the source. */
        NOT_IN_MODULE("chosen - not in the module yet"),
        /** From an ontology imported as a whole, with no term list. */
        WHOLE("imported whole");

        private final String words;

        How(String words) {
            this.words = words;
        }

        /** How it reads in a column. */
        public String getWords() {
            return words;
        }
    }

    /** {@code IAO:0000115}, OBO's definition. */
    public static final String IAO_DEFINITION = "http://purl.obolibrary.org/obo/IAO_0000115";
    /** {@code skos:definition}, as BFO 2020 states its elucidations. */
    public static final String SKOS_DEFINITION = "http://www.w3.org/2004/02/skos/core#definition";

    /**
     * How the copies of a term that more than one import brings compare (D20, 1.156.0). It was
     * one flag, "worded differently there", for two cases that are nothing alike: a copy that
     * only says more, and two definitions that both reach the release.
     */
    public enum Agreement {
        /** Every copy says the same. */
        SAME(""),
        /** One copy says more - a definition another leaves out - and nothing disagrees. */
        ONE_SAYS_MORE("one says more, nothing disagrees"),
        /**
         * One copy defines it with IAO:0000115 and another with skos:definition: the release,
         * which merges the imports, has both, and no check of ODK's says so.
         */
        TWO_DEFINITIONS("two definitions in the release"),
        /** The copies disagree: two labels, or two wordings of one definition. */
        DIFFERENT("worded differently there");

        private final String words;

        Agreement(String words) {
            this.words = words;
        }

        /** How it reads after the names of the other imports; empty for the same. */
        public String getWords() {
            return words;
        }
    }

    /** One imported term. */
    public static final class Term {
        private final IRI iri;
        private final String label;
        private final String kind;
        private final How how;
        private final int usedByYou;
        private final List<String> neededBy;
        private final List<String> alsoIn;
        private final Agreement agreement;
        private final Map<String, List<String>> definitionsFrom;

        Term(IRI iri, String label, String kind, How how, int usedByYou, List<String> neededBy) {
            this(iri, label, kind, how, usedByYou, neededBy, Collections.<String>emptyList(),
                    null, Collections.<String, List<String>>emptyMap());
        }

        Term(IRI iri, String label, String kind, How how, int usedByYou, List<String> neededBy,
                List<String> alsoIn, Agreement agreement,
                Map<String, List<String>> definitionsFrom) {
            this.iri = iri;
            this.label = label;
            this.kind = kind;
            this.how = how;
            this.usedByYou = usedByYou;
            this.neededBy = neededBy;
            this.alsoIn = alsoIn;
            this.agreement = agreement;
            this.definitionsFrom = definitionsFrom;
        }

        /** The other imports this term also comes from, by name. */
        public List<String> getAlsoIn() {
            return alsoIn;
        }

        /** How its copies in the imports that bring it compare, or null when one import does. */
        public Agreement getAgreement() {
            return agreement;
        }

        /**
         * Its definition properties - IAO:0000115, skos:definition - each with the imports that
         * give it, in the order they are listed; empty when one import brings it.
         */
        public Map<String, List<String>> getDefinitionsFrom() {
            return definitionsFrom;
        }

        /**
         * Whether those other imports give it a different label or definition - two copies of
         * one term that disagree, which the quality report counts as two labels or two
         * definitions on it.
         */
        public boolean isSaidDifferently() {
            return agreement == Agreement.DIFFERENT;
        }

        /**
         * The other imports and how their copies compare, as Imported terms' column shows it:
         * {@code bfo-pattern - one says more, nothing disagrees}.
         */
        public String describeAlsoIn() {
            String words = agreement == null ? "" : agreement.getWords();
            return String.join(", ", alsoIn) + (words.isEmpty() ? "" : " - " + words);
        }

        /** What the tooltip adds on how the copies compare, or nothing when they agree. */
        public String describeAgreement() {
            if (agreement == null || agreement == Agreement.SAME) {
                return "";
            }
            String others = String.join(", ", alsoIn);
            switch (agreement) {
                case ONE_SAYS_MORE:
                    return others + " says more or less of it than this import; nothing"
                            + " disagrees";
                case TWO_DEFINITIONS:
                    List<String> parts = new ArrayList<String>();
                    for (Map.Entry<String, List<String>> each : definitionsFrom.entrySet()) {
                        parts.add(shortName(each.getKey()) + " from "
                                + String.join(", ", each.getValue()));
                    }
                    return "the release merges the imports, so it gets two definitions: "
                            + String.join("; ", parts);
                default:
                    return others + " gives it a different label or definition, so your ontology"
                            + " has both";
            }
        }

        public IRI getIri() {
            return iri;
        }

        /** Its label, or the end of its IRI when it has none. */
        public String getLabel() {
            return label;
        }

        /** "class", "object property" and so on. */
        public String getKind() {
            return kind;
        }

        public How getHow() {
            return how;
        }

        /** How many axioms of the importing ontology itself mention it, declarations aside. */
        public int getUsedByYou() {
            return usedByYou;
        }

        /** For a term brought along: the labels of the chosen terms that need it. */
        public List<String> getNeededBy() {
            return neededBy;
        }

        /** Whether it can be taken off a term list. */
        public boolean isRemovable() {
            return how == How.CHOSEN || how == How.NOT_IN_MODULE;
        }
    }

    /** One place terms come from: a module with its term list, or an ontology imported whole. */
    public static final class Source {
        private final String name;
        private final String from;
        private final ImportModules.Module module;
        private final OWLOntology ontology;
        private final TermExtract.Method method;
        private final String pattern;
        private final List<Term> terms;
        private final boolean ownComponent;

        Source(String name, String from, ImportModules.Module module, OWLOntology ontology,
                TermExtract.Method method, String pattern, List<Term> terms) {
            this(name, from, module, ontology, method, pattern, terms, false);
        }

        Source(String name, String from, ImportModules.Module module, OWLOntology ontology,
                TermExtract.Method method, String pattern, List<Term> terms,
                boolean ownComponent) {
            this.name = name;
            this.from = from;
            this.module = module;
            this.ontology = ontology;
            this.method = method;
            this.pattern = pattern;
            this.terms = terms;
            this.ownComponent = ownComponent;
        }

        /** The import's short name - {@code bfo} for {@code bfo_import.owl} - or the ontology's. */
        public String getName() {
            return name;
        }

        /** Where its terms are read from when it is rebuilt, or null when that is not recorded. */
        public String getFrom() {
            return from;
        }

        /** The module and its term list, or null for an ontology imported whole. */
        public ImportModules.Module getModule() {
            return module;
        }

        /** The import as Prot&eacute;g&eacute; has it open, or null when it is not open. */
        public OWLOntology getOntology() {
            return ontology;
        }

        /** How it is extracted - BOT unless the project says otherwise. */
        public TermExtract.Method getMethod() {
            return method == null ? TermExtract.DEFAULT_METHOD : method;
        }

        /** The library pattern it was made from, or null. */
        public String getPattern() {
            return pattern;
        }

        /** Where its source is kept, as its term list records it (I1, 1.157.0); or null. */
        public String getRepository() {
            try {
                return module == null ? null : ImportModules.repositoryIn(module.getTermsFile());
            } catch (java.io.IOException unreadable) {
                return null;
            }
        }

        public List<Term> getTerms() {
            return terms;
        }

        /**
         * Whether terms can be added and removed here: a module with a term list and a source to
         * read from. A pattern's module changes when the pattern is imported again instead.
         */
        public boolean isEditable() {
            return module != null && module.isRebuildable() && from != null && pattern == null;
        }

        /** How many terms are on its term list. */
        public int countChosen() {
            int count = 0;
            for (Term term : terms) {
                count += term.isRemovable() ? 1 : 0;
            }
            return count;
        }

        /**
         * Whether it is one of the project's own components - read from a file under its
         * {@code src/ontology/components/}, where ODK keeps every component - and not an import
         * from elsewhere (N1.3, 1.158.0). Imports graph's overlaps leave it out; the modules'
         * terms still name it in their Also in.
         */
        public boolean isOwnComponent() {
            return ownComponent;
        }
    }

    /**
     * Every source of imported terms for this ontology: its modules first, by name, then what it
     * imports whole.
     *
     * @param projectRoot the project around the ontology, or null when there is none - then only
     *     what it imports whole, and whatever modules its imports are, can be shown
     * @param ontologyDirectory the directory of the edit file, where the project's settings are
     */
    public static List<Source> of(OWLOntology ontology, File projectRoot,
            File ontologyDirectory) {
        List<Source> modules = new ArrayList<Source>();
        List<Source> whole = new ArrayList<Source>();
        if (ontology == null) {
            return modules;
        }
        // Every folder the edit file's imports can be in (1.160.0, F2): outside an ODK project
        // the module is beside the edit file and 1.159.0 wrote its list under the root's
        // src/ontology/imports - one import, listed twice until both were read as one.
        List<ImportModules.Module> onDisk = projectRoot == null
                ? Collections.<ImportModules.Module>emptyList()
                : ImportModules.modulesAcross(ImportModules.importsDirectoriesFor(ontologyDirectory,
                        projectRoot));
        Map<String, ImportProducts.Row> rows = new HashMap<String, ImportProducts.Row>();
        if (projectRoot != null) {
            List<ImportProducts.Product> declared = ontologyDirectory == null
                    ? Collections.<ImportProducts.Product>emptyList()
                    : ImportProducts.declaredIn(ontologyDirectory);
            for (ImportProducts.Row row : ImportProducts.audit(declared, onDisk, projectRoot)) {
                rows.put(row.getName(), row);
            }
        }
        Set<ImportModules.Module> shown = new HashSet<ImportModules.Module>();
        File components = projectRoot == null ? null
                : new File(projectRoot, "src/ontology/components");
        for (OWLOntology part : ontology.getImportsClosure()) {
            // equals, not ==: the closure can hand back a different wrapper of the same ontology.
            if (part.equals(ontology)) {
                continue;
            }
            ImportModules.Module module = moduleOf(part, onDisk);
            if (module == null) {
                whole.add(wholeSource(ontology, part, readFrom(part, components)));
            } else {
                shown.add(module);
                modules.add(moduleSource(ontology, module, part, rows.get(module.getName())));
            }
        }
        // A module on disk that is not open - built, but not imported; or listed, but never
        // built - still has a term list to show and edit.
        for (ImportModules.Module module : onDisk) {
            if (!shown.contains(module) && module.isRebuildable()) {
                modules.add(moduleSource(ontology, module, null, rows.get(module.getName())));
            }
        }
        Collections.sort(modules, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        Collections.sort(whole, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        List<Source> all = new ArrayList<Source>(modules);
        all.addAll(whole);
        markSharedTerms(all);
        return all;
    }

    /**
     * Notes, on every term that more than one import brings, which others bring it and how
     * their copies compare (D20, 1.156.0: {@link Agreement}).
     *
     * <p>Common, and invisible before: a project built from library patterns had BFO's
     * {@code bearer of} from three imports and IAO's {@code information content entity} from
     * three, two of them with different definitions - which the quality report then counted as
     * two definitions on one term.
     */
    private static void markSharedTerms(List<Source> sources) {
        Map<IRI, List<Source>> bringing = new HashMap<IRI, List<Source>>();
        for (Source source : sources) {
            for (Term term : source.getTerms()) {
                if (term.getHow() == How.NOT_IN_MODULE) {
                    continue;
                }
                List<Source> by = bringing.get(term.getIri());
                if (by == null) {
                    by = new ArrayList<Source>();
                    bringing.put(term.getIri(), by);
                }
                by.add(source);
            }
        }
        for (Source source : sources) {
            List<Term> terms = source.getTerms();
            for (int at = 0; at < terms.size(); at++) {
                Term term = terms.get(at);
                List<Source> by = bringing.get(term.getIri());
                if (by == null || by.size() < 2) {
                    continue;
                }
                List<String> others = new ArrayList<String>();
                List<Map<String, Set<String>>> copies = new ArrayList<Map<String, Set<String>>>();
                for (Source other : by) {
                    copies.add(statementsIn(other.getOntology(), term.getIri()));
                    if (other != source) {
                        others.add(other.getName());
                    }
                }
                // IAO:0000115 first, then skos:definition, whatever order the imports are in.
                Map<String, List<String>> definitionsFrom =
                        new LinkedHashMap<String, List<String>>();
                for (String property : new String[] {IAO_DEFINITION, SKOS_DEFINITION}) {
                    for (int copy = 0; copy < by.size(); copy++) {
                        if (copies.get(copy).containsKey(property)) {
                            List<String> giving = definitionsFrom.get(property);
                            if (giving == null) {
                                giving = new ArrayList<String>();
                                definitionsFrom.put(property, giving);
                            }
                            giving.add(by.get(copy).getName());
                        }
                    }
                }
                terms.set(at, new Term(term.getIri(), term.getLabel(), term.getKind(),
                        term.getHow(), term.getUsedByYou(), term.getNeededBy(), others,
                        agreementOf(copies), definitionsFrom));
            }
        }
    }

    /**
     * How copies compare. Two copies that both state a property - a label, a definition - and
     * neither of whose values holds the other's disagree. Without that, two definition
     * properties between them both reach the release. Without either, the copies are the same,
     * or one says more.
     */
    static Agreement agreementOf(List<Map<String, Set<String>>> copies) {
        Set<String> definitions = new HashSet<String>();
        for (int one = 0; one < copies.size(); one++) {
            for (Map.Entry<String, Set<String>> said : copies.get(one).entrySet()) {
                if (IAO_DEFINITION.equals(said.getKey())
                        || SKOS_DEFINITION.equals(said.getKey())) {
                    definitions.add(said.getKey());
                }
                for (int other = one + 1; other < copies.size(); other++) {
                    Set<String> theirs = copies.get(other).get(said.getKey());
                    if (theirs != null && !theirs.containsAll(said.getValue())
                            && !said.getValue().containsAll(theirs)) {
                        return Agreement.DIFFERENT;
                    }
                }
            }
        }
        if (definitions.size() > 1) {
            return Agreement.TWO_DEFINITIONS;
        }
        return new HashSet<Map<String, Set<String>>>(copies).size() <= 1 ? Agreement.SAME
                : Agreement.ONE_SAYS_MORE;
    }

    /**
     * Whether these two imports' own copies of a term disagree - two labels, or two wordings of
     * one definition - whatever any third copy says. Imports graph's overlaps are between two
     * imports, and a component's copy, or a third import's, says nothing of theirs (1.158.0).
     */
    static boolean wordedDifferently(Source one, Source other, IRI iri) {
        List<Map<String, Set<String>>> copies = new ArrayList<Map<String, Set<String>>>();
        copies.add(statementsIn(one.getOntology(), iri));
        copies.add(statementsIn(other.getOntology(), iri));
        return agreementOf(copies) == Agreement.DIFFERENT;
    }

    /** A term's labels and definitions as one ontology states them: each property's values. */
    private static Map<String, Set<String>> statementsIn(OWLOntology part, IRI iri) {
        Map<String, Set<String>> said = new HashMap<String, Set<String>>();
        if (part == null) {
            return said;
        }
        for (org.semanticweb.owlapi.model.OWLAnnotationAssertionAxiom axiom
                : part.getAnnotationAssertionAxioms(iri)) {
            String property = axiom.getProperty().getIRI().toString();
            if (axiom.getProperty().isLabel() || property.equals(IAO_DEFINITION)
                    || property.equals(SKOS_DEFINITION)) {
                Set<String> values = said.get(property);
                if (values == null) {
                    values = new java.util.TreeSet<String>();
                    said.put(property, values);
                }
                values.add(axiom.getValue().asLiteral().isPresent()
                        ? axiom.getValue().asLiteral().get().getLiteral().trim()
                        : axiom.getValue().toString());
            }
        }
        return said;
    }

    // ------------------------------------------------------------------ D20: keeping one

    /**
     * The classes to which the imports, between them, give two definitions - IAO:0000115 from
     * one, skos:definition from another - both of which the release, merging the imports, has
     * (D20, 1.156.0).
     */
    public static final class TwoDefinitions {
        private final Set<IRI> classes;
        private final Map<String, Set<String>> from;

        TwoDefinitions(Set<IRI> classes, Map<String, Set<String>> from) {
            this.classes = classes;
            this.from = from;
        }

        /** How many classes. */
        public int count() {
            return classes.size();
        }

        /** Each definition property, with the imports that give it. */
        public Map<String, Set<String>> getFrom() {
            return from;
        }

        /** {@code IAO:0000115 from nfdi-process; skos:definition from bfo-pattern}. */
        public String describe() {
            List<String> parts = new ArrayList<String>();
            for (Map.Entry<String, Set<String>> each : from.entrySet()) {
                parts.add(shortName(each.getKey()) + " from " + String.join(", ", each.getValue()));
            }
            return String.join("; ", parts);
        }
    }

    /** What the release gets twice between these sources, or null when nothing. */
    public static TwoDefinitions twoDefinitionsIn(List<Source> sources) {
        Set<IRI> classes = new LinkedHashSet<IRI>();
        Map<String, Set<String>> from = new java.util.TreeMap<String, Set<String>>();
        for (Source source : sources) {
            for (Term term : source.getTerms()) {
                if (term.getAgreement() != Agreement.TWO_DEFINITIONS) {
                    continue;
                }
                classes.add(term.getIri());
                for (Map.Entry<String, List<String>> each : term.getDefinitionsFrom().entrySet()) {
                    Set<String> giving = from.get(each.getKey());
                    if (giving == null) {
                        giving = new java.util.TreeSet<String>();
                        from.put(each.getKey(), giving);
                    }
                    giving.addAll(each.getValue());
                }
            }
        }
        return classes.isEmpty() ? null : new TwoDefinitions(classes, from);
    }

    /** What keeping one definition does for one import (D20, 1.156.0). */
    public static final class KeepOne {
        private final String config;
        private final String said;

        KeepOne(String config, String said) {
            this.config = config;
            this.said = said;
        }

        /** The ODK configuration with the change made, or null when nothing is to be written. */
        public String getConfig() {
            return config;
        }

        /** What happens to the import, in words. */
        public String getSaid() {
            return said;
        }
    }

    /** ODK's import_group.annotation_properties when a configuration does not give them. */
    private static final List<String> ODK_KEPT = java.util.Arrays.asList("rdfs:label",
            "IAO:0000115", "OMO:0002000");

    /**
     * Leaving {@code drop} - a definition property's IRI - out of one import, by ODK's own filter
     * of a module it builds: the import's {@code annotation_properties}, which ODK v1.6.1 keeps
     * with its group's {@code annotation_properties} when it strips the others. Where that filter
     * cannot take it out - a module kept as imported, the whole of an ontology, a property kept
     * for every import - nothing is written, and the reason is said. The person refreshes the
     * import afterwards; nothing here rebuilds it.
     */
    public static KeepOne keepingOne(String config, String importId, String drop) {
        String name = shortName(drop);
        int product = -1;
        for (OdkYaml.Entry entry : OdkYaml.entriesIn(config)) {
            java.util.regex.Matcher id = PRODUCT_ID.matcher(entry.getPath());
            if (id.matches() && importId.equals(entry.getValue())) {
                product = Integer.parseInt(id.group(1));
            }
        }
        if (product < 0) {
            return new KeepOne(null, importId + " is not one of import_group.products, so ODK"
                    + " does not build it, and no setting of ODK's takes " + name + " out of it.");
        }
        String own = "import_group.products[" + product + "].";
        String moduleType = null;
        String groupType = "slme";
        boolean strip = true;
        List<String> groupKept = null;
        List<String> ownKept = new ArrayList<String>();
        for (OdkYaml.Entry entry : OdkYaml.entriesIn(config)) {
            String path = entry.getPath();
            if (path.equals(own + "module_type")) {
                moduleType = entry.getValue();
            } else if (path.startsWith(own + "annotation_properties[")) {
                ownKept.add(entry.getValue());
            } else if (path.equals("import_group.module_type")) {
                groupType = entry.getValue();
            } else if (path.equals("import_group.strip_annotation_properties")) {
                strip = !"false".equalsIgnoreCase(entry.getValue().trim());
            } else if (path.startsWith("import_group.annotation_properties[")) {
                if (groupKept == null) {
                    groupKept = new ArrayList<String>();
                }
                groupKept.add(entry.getValue());
            } else if (path.equals("import_group.annotation_properties")
                    && groupKept == null) {
                groupKept = new ArrayList<String>();
            }
        }
        String type = moduleType == null || moduleType.trim().isEmpty() ? groupType : moduleType;
        if ("custom".equalsIgnoreCase(type.trim())) {
            return new KeepOne(null, importId + " is kept as imported - a library pattern, or a"
                    + " module your project's own rule builds - so ODK does not rebuild it, and no"
                    + " setting of ODK's takes " + name + " out of it.");
        }
        if ("mirror".equalsIgnoreCase(type.trim())) {
            return new KeepOne(null, importId + " is the whole of its ontology (module_type:"
                    + " mirror), which ODK does not filter.");
        }
        if (!strip) {
            return new KeepOne(null, "import_group.strip_annotation_properties is false, so ODK"
                    + " keeps every annotation of every import, " + name + " among them.");
        }
        List<String> keptForAll = groupKept == null ? ODK_KEPT : groupKept;
        for (String kept : keptForAll) {
            if (names(kept, drop)) {
                return new KeepOne(null, "ODK keeps " + name + " for every import"
                        + " (import_group.annotation_properties). Taking it out there changes all"
                        + " of them, so it is left as it is.");
            }
        }
        for (int at = 0; at < ownKept.size(); at++) {
            if (names(ownKept.get(at), drop)) {
                return new KeepOne(OdkYaml.withoutItem(config, own + "annotation_properties", at),
                        name + " is taken out of " + importId + "'s annotation_properties. Refresh "
                                + importId + " to rebuild it without " + name + ".");
            }
        }
        return new KeepOne(null, "ODK keeps only " + String.join(", ", keptForAll) + " of "
                + importId + "'s annotations, so refreshing it leaves " + name + " out. Refresh "
                + importId + ".");
    }

    private static final java.util.regex.Pattern PRODUCT_ID =
            java.util.regex.Pattern.compile("import_group\\.products\\[(\\d+)\\]\\.id");

    /** Whether an entry of an ODK list - a CURIE or an IRI - names this property. */
    static boolean names(String declared, String iri) {
        String given = declared == null ? "" : declared.trim();
        if (given.equals(iri)) {
            return true;
        }
        int colon = given.indexOf(':');
        if (colon <= 0 || given.contains("://")) {
            return false;
        }
        String prefix = given.substring(0, colon);
        String local = given.substring(colon + 1);
        String namespace = KNOWN_PREFIXES.get(prefix);
        if (namespace != null) {
            return iri.equals(namespace + local);
        }
        // An OBO prefix: IAO:0000115 is http://purl.obolibrary.org/obo/IAO_0000115.
        return prefix.matches("[A-Za-z][A-Za-z0-9]*")
                && iri.equals("http://purl.obolibrary.org/obo/" + prefix + "_" + local);
    }

    /** The prefixes ROBOT knows that ODK's lists use besides OBO's. */
    private static final Map<String, String> KNOWN_PREFIXES = new HashMap<String, String>();

    static {
        KNOWN_PREFIXES.put("rdfs", "http://www.w3.org/2000/01/rdf-schema#");
        KNOWN_PREFIXES.put("skos", "http://www.w3.org/2004/02/skos/core#");
        KNOWN_PREFIXES.put("dc", "http://purl.org/dc/elements/1.1/");
        KNOWN_PREFIXES.put("dcterms", "http://purl.org/dc/terms/");
        KNOWN_PREFIXES.put("oboInOwl", "http://www.geneontology.org/formats/oboInOwl#");
        KNOWN_PREFIXES.put("owl", "http://www.w3.org/2002/07/owl#");
    }

    /** {@code IAO:0000115}, {@code skos:definition}: a definition property as ODK's lists name it. */
    public static String shortName(String iri) {
        if (iri.startsWith("http://purl.obolibrary.org/obo/")) {
            String local = iri.substring("http://purl.obolibrary.org/obo/".length());
            int underscore = local.indexOf('_');
            return underscore > 0 ? local.substring(0, underscore) + ":"
                    + local.substring(underscore + 1) : local;
        }
        for (Map.Entry<String, String> known : KNOWN_PREFIXES.entrySet()) {
            if (iri.startsWith(known.getValue())) {
                return known.getKey() + ":" + iri.substring(known.getValue().length());
            }
        }
        return iri;
    }

    /** The module whose file this open ontology was read from, or null. */
    static ImportModules.Module moduleOf(OWLOntology part,
            Collection<ImportModules.Module> onDisk) {
        IRI document = part.getOWLOntologyManager().getOntologyDocumentIRI(part);
        if (document == null || !"file".equalsIgnoreCase(document.getScheme())) {
            return null;
        }
        File file;
        try {
            file = new File(document.toURI()).getAbsoluteFile();
        } catch (IllegalArgumentException notAFile) {
            return null;
        }
        for (ImportModules.Module module : onDisk) {
            if (module.getModuleFile().getAbsoluteFile().equals(file)) {
                return module;
            }
        }
        return null;
    }

    /**
     * Whether this open ontology was read from a file under {@code folder}. Both are compared
     * as canonical paths: a temporary folder can be named in its short (8.3) form on one side
     * and its long form on the other.
     */
    static boolean readFrom(OWLOntology part, File folder) {
        if (folder == null) {
            return false;
        }
        IRI document = part.getOWLOntologyManager().getOntologyDocumentIRI(part);
        if (document == null || !"file".equalsIgnoreCase(document.getScheme())) {
            return false;
        }
        try {
            java.nio.file.Path file = new File(document.toURI()).getCanonicalFile().toPath();
            java.nio.file.Path under = folder.getCanonicalFile().toPath();
            return !file.equals(under) && file.startsWith(under);
        } catch (IllegalArgumentException | IOException notAFile) {
            return false;
        }
    }

    private static Source moduleSource(OWLOntology ontology, ImportModules.Module module,
            OWLOntology part, ImportProducts.Row row) {
        String listText = readOrEmpty(module.getTermsFile());
        List<TermFile.Line> lines = TermFile.linesIn(listText);
        Map<String, IRI> curies = curiesIn(lines, prefixesOf(ontology));
        Map<IRI, String> listed = new LinkedHashMap<IRI, String>();
        for (TermFile.Line line : lines) {
            if (line.getKind() != TermFile.Kind.TERM) {
                continue;
            }
            IRI term = termOn(line, curies);
            if (!listed.containsKey(term)) {
                listed.put(term, line.getComment());
            }
        }
        String pattern = null;
        String from = row == null ? null : row.getSource();
        try {
            pattern = module.isRebuildable() ? ImportModules.patternIn(module.getTermsFile())
                    : null;
            if (from == null && module.isRebuildable()) {
                from = ImportModules.sourceIn(module.getTermsFile());
            }
        } catch (IOException unreadable) {
            // Shown without a source; the term list itself will say why when opened.
        }
        if (from == null && part != null) {
            IRI recorded = ImportProvenance.sourceOf(part);
            from = recorded == null ? null : recorded.toString();
        }

        List<Term> terms = new ArrayList<Term>();
        Set<IRI> inModule = new HashSet<IRI>();
        if (part != null) {
            Map<IRI, List<String>> neededBy = whatNeeds(part, listed.keySet(), ontology);
            for (OWLEntity entity : termsOf(part)) {
                IRI iri = entity.getIRI();
                inModule.add(iri);
                boolean chosen = listed.containsKey(iri);
                List<String> needs = neededBy.get(iri);
                terms.add(new Term(iri, labelOf(ontology, entity), kindOf(entity),
                        chosen ? How.CHOSEN : How.BROUGHT_ALONG, usedBy(ontology, entity),
                        chosen || needs == null ? Collections.<String>emptyList() : needs));
            }
        }
        for (Map.Entry<IRI, String> entry : listed.entrySet()) {
            if (!inModule.contains(entry.getKey())) {
                String comment = entry.getValue();
                terms.add(new Term(entry.getKey(), comment == null || comment.isEmpty()
                        ? shortFormOf(entry.getKey()) : comment, "", How.NOT_IN_MODULE,
                        usedBy(ontology, entry.getKey()), Collections.<String>emptyList()));
            }
        }
        sortByLabel(terms);
        return new Source(module.getName(), from, module, part,
                row == null ? null : row.getMethod(), pattern, terms);
    }

    /**
     * What the CURIEs on a term list stand for, read the way ROBOT reads them: its OBO prefixes,
     * and the project's own.
     *
     * <p>A list written {@code IAO:0000088 # report} named no term of the module, because the
     * line was read as the IRI {@code IAO:0000088}. So nothing on it counted as chosen, and the
     * board, which keeps a chosen term's parents, left out {@code document} above
     * {@code report} - and dropped the listed terms the ontology itself does not use. ROBOT
     * builds the module from that very list, and expands the CURIE. OntoBoard writes full IRIs,
     * so this matters for lists written by hand or by other tools.
     */
    private static Map<String, IRI> curiesIn(List<TermFile.Line> lines,
            Map<String, String> prefixes) {
        Set<String> written = new LinkedHashSet<String>();
        for (TermFile.Line line : lines) {
            if (line.getKind() == TermFile.Kind.TERM
                    && !line.getTerm().toString().contains("://")) {
                written.add(line.getTerm().toString());
            }
        }
        try {
            return TermList.resolve(written, prefixes);
        } catch (RuntimeException cannotResolve) {
            // Read as written, as before: a list that cannot be resolved is still worth showing.
            return Collections.<String, IRI>emptyMap();
        }
    }

    /** The term a line names: the IRI its CURIE stands for, or what is written. */
    private static IRI termOn(TermFile.Line line, Map<String, IRI> curies) {
        IRI expanded = curies.get(line.getTerm().toString());
        return expanded == null ? line.getTerm() : expanded;
    }

    /**
     * The prefixes the ontology's own file declares, which its term lists may use as well - the
     * ones Import terms hands ROBOT beside its OBO prefixes.
     */
    public static Map<String, String> prefixesOf(OWLOntology ontology) {
        try {
            org.semanticweb.owlapi.model.OWLDocumentFormat format = ontology == null ? null
                    : ontology.getOWLOntologyManager().getOntologyFormat(ontology);
            if (format != null && format.isPrefixOWLOntologyFormat()) {
                return format.asPrefixOWLOntologyFormat().getPrefixName2PrefixMap();
            }
        } catch (RuntimeException noPrefixes) {
            // A format without prefixes is not a problem; ROBOT's OBO ones are still there.
        }
        return Collections.<String, String>emptyMap();
    }

    private static Source wholeSource(OWLOntology ontology, OWLOntology part,
            boolean ownComponent) {
        List<Term> terms = new ArrayList<Term>();
        for (OWLEntity entity : termsOf(part)) {
            terms.add(new Term(entity.getIRI(), labelOf(ontology, entity), kindOf(entity),
                    How.WHOLE, usedBy(ontology, entity), Collections.<String>emptyList()));
        }
        sortByLabel(terms);
        String name = nameOf(part);
        IRI iri = part.getOntologyID().getOntologyIRI().isPresent()
                ? part.getOntologyID().getOntologyIRI().get() : null;
        return new Source(name, iri == null ? null : iri.toString(), null, part, null, null,
                terms, ownComponent);
    }

    /**
     * The terms an imported ontology brings: its own signature, with OWL's built-ins and the
     * OWL, RDF, RDFS and XSD vocabularies left out - a module that records the date it was cut
     * declares {@code xsd:date}, which is not a term anybody imported.
     *
     * <p>Asked kind by kind, as the board asks (OntologyProjection.termIdentifiers): once an
     * ontology's signature with its imports was asked for, OWL API 4.5.x answers the signature
     * without them with the imports' terms too. nfdicore's components/imports-edit.owl, 4 axioms
     * and 7 terms, was listed with 196 (Phase 7, 2026-11-20).
     */
    public static List<OWLEntity> termsOf(OWLOntology part) {
        java.util.Set<OWLEntity> own = new java.util.LinkedHashSet<OWLEntity>();
        own.addAll(part.getClassesInSignature(Imports.EXCLUDED));
        own.addAll(part.getObjectPropertiesInSignature(Imports.EXCLUDED));
        own.addAll(part.getDataPropertiesInSignature(Imports.EXCLUDED));
        own.addAll(part.getAnnotationPropertiesInSignature(Imports.EXCLUDED));
        own.addAll(part.getIndividualsInSignature(Imports.EXCLUDED));
        own.addAll(part.getDatatypesInSignature(Imports.EXCLUDED));
        List<OWLEntity> terms = new ArrayList<OWLEntity>();
        for (OWLEntity entity : own) {
            if (entity.isBuiltIn() || isStandardVocabulary(entity.getIRI())) {
                continue;
            }
            terms.add(entity);
        }
        return terms;
    }

    private static boolean isStandardVocabulary(IRI iri) {
        String text = iri.toString();
        return text.startsWith("http://www.w3.org/2002/07/owl#")
                || text.startsWith("http://www.w3.org/1999/02/22-rdf-syntax-ns#")
                || text.startsWith("http://www.w3.org/2000/01/rdf-schema#")
                || text.startsWith("http://www.w3.org/2001/XMLSchema#");
    }

    /**
     * For each term of a module that is not on its list, the chosen terms that need it - by
     * subclass or sub-property, the way BOT keeps a term's ancestors.
     */
    static Map<IRI, List<String>> whatNeeds(OWLOntology part, Set<IRI> chosen,
            OWLOntology labels) {
        Map<IRI, Set<String>> needs = new HashMap<IRI, Set<String>>();
        for (OWLClass cls : part.getClassesInSignature(Imports.EXCLUDED)) {
            if (!chosen.contains(cls.getIRI())) {
                continue;
            }
            String label = labelOf(labels, cls);
            for (IRI ancestor : ancestorsOf(part, cls)) {
                if (!chosen.contains(ancestor)) {
                    add(needs, ancestor, label);
                }
            }
        }
        for (OWLObjectProperty property : part.getObjectPropertiesInSignature(Imports.EXCLUDED)) {
            if (!chosen.contains(property.getIRI())) {
                continue;
            }
            String label = labelOf(labels, property);
            Set<IRI> seen = new HashSet<IRI>();
            List<OWLObjectPropertyExpression> todo = superPropertiesOf(part, property);
            while (!todo.isEmpty()) {
                OWLObjectPropertyExpression next = todo.remove(todo.size() - 1);
                if (next.isAnonymous() || !seen.add(next.asOWLObjectProperty().getIRI())) {
                    continue;
                }
                if (!chosen.contains(next.asOWLObjectProperty().getIRI())) {
                    add(needs, next.asOWLObjectProperty().getIRI(), label);
                }
                todo.addAll(superPropertiesOf(part, next));
            }
        }
        Map<IRI, List<String>> sorted = new HashMap<IRI, List<String>>();
        for (Map.Entry<IRI, Set<String>> entry : needs.entrySet()) {
            List<String> names = new ArrayList<String>(entry.getValue());
            Collections.sort(names, String.CASE_INSENSITIVE_ORDER);
            sorted.put(entry.getKey(), names);
        }
        return sorted;
    }

    private static List<OWLObjectPropertyExpression> superPropertiesOf(OWLOntology part,
            OWLObjectPropertyExpression property) {
        List<OWLObjectPropertyExpression> supers = new ArrayList<OWLObjectPropertyExpression>();
        for (org.semanticweb.owlapi.model.OWLSubObjectPropertyOfAxiom axiom
                : part.getObjectSubPropertyAxiomsForSubProperty(property)) {
            supers.add(axiom.getSuperProperty());
        }
        return supers;
    }

    private static Set<IRI> ancestorsOf(OWLOntology part, OWLClass start) {
        Set<IRI> ancestors = new LinkedHashSet<IRI>();
        List<OWLClass> todo = new ArrayList<OWLClass>();
        todo.add(start);
        while (!todo.isEmpty()) {
            OWLClass next = todo.remove(todo.size() - 1);
            for (org.semanticweb.owlapi.model.OWLSubClassOfAxiom axiom
                    : part.getSubClassAxiomsForSubClass(next)) {
                OWLClassExpression parent = axiom.getSuperClass();
                if (!parent.isAnonymous() && !parent.isOWLThing()
                        && ancestors.add(parent.asOWLClass().getIRI())) {
                    todo.add(parent.asOWLClass());
                }
            }
        }
        return ancestors;
    }

    private static void add(Map<IRI, Set<String>> needs, IRI term, String chosenLabel) {
        Set<String> by = needs.get(term);
        if (by == null) {
            by = new LinkedHashSet<String>();
            needs.put(term, by);
        }
        by.add(chosenLabel);
    }

    /**
     * The importing ontology's own axioms that mention the term, declarations aside: what
     * Imported terms' last column counts, and lists on a double-click (I2, 1.156.0). Per entity
     * of that IRI, as the count is.
     */
    public static List<OWLAxiom> axiomsUsing(OWLOntology ontology, IRI iri) {
        List<OWLAxiom> using = new ArrayList<OWLAxiom>();
        for (OWLEntity entity : ontology.getEntitiesInSignature(iri, Imports.EXCLUDED)) {
            using.addAll(axiomsUsing(ontology, entity));
        }
        return using;
    }

    private static List<OWLAxiom> axiomsUsing(OWLOntology ontology, OWLEntity entity) {
        List<OWLAxiom> using = new ArrayList<OWLAxiom>();
        for (OWLAxiom axiom : ontology.getReferencingAxioms(entity, Imports.EXCLUDED)) {
            if (!(axiom instanceof OWLDeclarationAxiom)) {
                using.add(axiom);
            }
        }
        return using;
    }

    /** How many of the importing ontology's own axioms mention it, declarations aside. */
    static int usedBy(OWLOntology ontology, OWLEntity entity) {
        return axiomsUsing(ontology, entity).size();
    }

    private static int usedBy(OWLOntology ontology, IRI iri) {
        return axiomsUsing(ontology, iri).size();
    }

    private static String labelOf(OWLOntology ontology, OWLEntity entity) {
        String label = DisplayLabels.forEntity(ontology, entity);
        return label == null || label.trim().isEmpty() ? shortFormOf(entity.getIRI()) : label;
    }

    private static String kindOf(OWLEntity entity) {
        switch (entity.getEntityType().getName()) {
            case "Class":
                return "class";
            case "ObjectProperty":
                return "object property";
            case "DataProperty":
                return "data property";
            case "AnnotationProperty":
                return "annotation property";
            case "NamedIndividual":
                return "individual";
            case "Datatype":
                return "datatype";
            default:
                return entity.getEntityType().getName().toLowerCase(Locale.ROOT);
        }
    }

    private static String nameOf(OWLOntology part) {
        for (org.semanticweb.owlapi.model.OWLAnnotation annotation : part.getAnnotations()) {
            if (annotation.getProperty().isLabel()
                    && annotation.getValue().asLiteral().isPresent()) {
                return annotation.getValue().asLiteral().get().getLiteral();
            }
        }
        if (part.getOntologyID().getOntologyIRI().isPresent()) {
            return shortFormOf(part.getOntologyID().getOntologyIRI().get());
        }
        return "an ontology without a name";
    }

    static String shortFormOf(IRI iri) {
        String text = iri.toString();
        int cut = Math.max(text.lastIndexOf('#'), text.lastIndexOf('/'));
        String end = cut >= 0 && cut < text.length() - 1 ? text.substring(cut + 1) : text;
        return end.isEmpty() ? text : end;
    }

    private static void sortByLabel(List<Term> terms) {
        Collections.sort(terms, (a, b) -> {
            int byHow = Integer.compare(a.getHow() == How.BROUGHT_ALONG ? 1 : 0,
                    b.getHow() == How.BROUGHT_ALONG ? 1 : 0);
            return byHow != 0 ? byHow : a.getLabel().compareToIgnoreCase(b.getLabel());
        });
    }

    private static String readOrEmpty(File file) {
        if (file == null || !file.isFile()) {
            return "";
        }
        try {
            return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
        } catch (IOException unreadable) {
            return "";
        }
    }

    /**
     * A term list's text with these terms added after its last term, each with its label as the
     * comment when the file writes them; terms already on it are left where they are.
     */
    public static String withTerms(String listText, Map<IRI, String> labels) {
        String text = listText == null ? "" : listText;
        Set<IRI> already = new HashSet<IRI>(TermFile.termsIn(text));
        for (Map.Entry<IRI, String> term : labels.entrySet()) {
            if (already.add(term.getKey())) {
                text = TermFile.with(text, term.getKey(), term.getValue());
            }
        }
        return text;
    }

    /** A term list's text without the lines naming these terms; every other line unchanged. */
    public static String withoutTerms(String listText, Set<IRI> terms) {
        return withoutTerms(listText, terms, Collections.<String, String>emptyMap());
    }

    /**
     * The same, with the project's prefixes for the CURIEs on the list: Imported terms names a
     * term written {@code IAO:0000088} by its full IRI, and taking it out has to find that line.
     */
    public static String withoutTerms(String listText, Set<IRI> terms,
            Map<String, String> prefixes) {
        String text = listText == null ? "" : listText;
        List<TermFile.Line> all = TermFile.linesIn(text);
        Map<String, IRI> curies = curiesIn(all, prefixes);
        List<Integer> lines = new ArrayList<Integer>();
        for (TermFile.Line line : all) {
            if (line.getKind() == TermFile.Kind.TERM && (terms.contains(line.getTerm())
                    || terms.contains(termOn(line, curies)))) {
                lines.add(line.getNumber());
            }
        }
        // From the bottom up, so the numbers of the lines still to remove do not move.
        Collections.sort(lines, Collections.reverseOrder());
        for (int number : lines) {
            text = TermFile.without(text, number);
        }
        return text;
    }
}

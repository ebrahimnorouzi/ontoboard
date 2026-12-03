package de.fizkarlsruhe.ise.ontoboard.odk;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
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
import org.semanticweb.owlapi.model.OWLOntology;

/**
 * Which annotations of imported terms an ODK project keeps (H3, 1.157.0).
 *
 * <p>Found: "I added object but the annotations are not there." ODK's import recipe removes every
 * annotation property its list does not name, with {@code strip_annotation_properties} on - which
 * it is by default - and its list is {@code rdfs:label}, {@code IAO:0000115} and
 * {@code OMO:0002000}. BFO 2020 writes its definitions as {@code skos:definition}, so they went,
 * though Find terms had shown them.
 *
 * <p><b>The list that counts is the group's.</b> ODK v1.6.1 reads an import's own
 * {@code annotation_properties} only for a special product - one that is large, or has a module
 * type or an SLME method of its own - because only those get a Makefile rule of their own; every
 * other import is built by the group's pattern rule, which keeps the group's list alone
 * ({@code ImportGroup._derive_fields}, mirrored in {@code OdkProjectModel.deriveImports}). An
 * ordinary import's own list is written and then does nothing. So what is kept is written where
 * ODK reads it: the group's list, which every import keeps.
 *
 * <p>Properties are written as ROBOT reads them: a CURIE for a prefix ROBOT knows by default -
 * {@code rdfs}, {@code skos}, {@code oboInOwl} and the OBO ids - and the full IRI otherwise. ROBOT's
 * own {@code dc} is the dcterms namespace, so a {@code dc:} CURIE would be read as another
 * property than Dublin Core's elements; full IRIs avoid that.
 */
public final class ImportAnnotations {

    /** ODK's list when a project gives none. */
    public static final List<String> ODK_DEFAULTS = Collections.unmodifiableList(
            Arrays.asList("rdfs:label", "IAO:0000115", "OMO:0002000"));

    static final String LIST = "import_group.annotation_properties";
    private static final String STRIP = "import_group.strip_annotation_properties";

    private static final String RDFS = "http://www.w3.org/2000/01/rdf-schema#";
    private static final String SKOS = "http://www.w3.org/2004/02/skos/core#";
    private static final String OBO_IN_OWL = "http://www.geneontology.org/formats/oboInOwl#";
    private static final String OBO = "http://purl.obolibrary.org/obo/";
    private static final String DCTERMS = "http://purl.org/dc/terms/";
    private static final Pattern OBO_TERM = Pattern.compile(
            Pattern.quote(OBO) + "([A-Za-z][A-Za-z0-9]*)_([A-Za-z0-9_]+)");
    private static final Pattern OBO_CURIE = Pattern.compile("([A-Za-z][A-Za-z0-9]*):([A-Za-z0-9_]+)");

    private ImportAnnotations() {
    }

    /**
     * The annotation properties {@code terms} carry in {@code source} and its imports, each with
     * how many of the terms carry it: the most carried first.
     */
    public static Map<IRI, Integer> carriedBy(OWLOntology source, Collection<IRI> terms) {
        final Map<IRI, Integer> counts = new LinkedHashMap<IRI, Integer>();
        for (IRI term : new LinkedHashSet<IRI>(terms)) {
            Set<IRI> carried = new LinkedHashSet<IRI>();
            for (OWLOntology part : source.getImportsClosure()) {
                for (OWLAnnotationAssertionAxiom axiom : part.getAnnotationAssertionAxioms(term)) {
                    carried.add(axiom.getProperty().getIRI());
                }
            }
            for (IRI property : carried) {
                Integer before = counts.get(property);
                counts.put(property, before == null ? 1 : before + 1);
            }
        }
        List<IRI> order = new ArrayList<IRI>(counts.keySet());
        Collections.sort(order, new Comparator<IRI>() {
            @Override
            public int compare(IRI one, IRI other) {
                int byCount = counts.get(other) - counts.get(one);
                return byCount != 0 ? byCount : one.compareTo(other);
            }
        });
        Map<IRI, Integer> sorted = new LinkedHashMap<IRI, Integer>();
        for (IRI property : order) {
            sorted.put(property, counts.get(property));
        }
        return sorted;
    }

    /** The group's list, as written; ODK's defaults where the configuration gives none. */
    public static List<String> keptBy(String configYaml) {
        List<String> kept = new ArrayList<String>();
        boolean listed = false;
        for (OdkYaml.Entry entry : OdkYaml.entriesIn(configYaml)) {
            if (LIST.equals(entry.getPath())) {
                listed = true;
            } else if (entry.getPath().startsWith(LIST + "[")) {
                kept.add(entry.getValue());
            }
        }
        return listed ? kept : ODK_DEFAULTS;
    }

    /** Whether ODK strips the annotations its list does not name: by default it does. */
    public static boolean strips(String configYaml) {
        for (OdkYaml.Entry entry : OdkYaml.entriesIn(configYaml)) {
            if (STRIP.equals(entry.getPath())) {
                return !"false".equals(entry.getValue().trim().toLowerCase(Locale.ROOT));
            }
        }
        return true;
    }

    /**
     * The configuration with {@code more} added to the group's list - written in full, ODK's
     * defaults first, where it had none - and everything else as it was.
     */
    public static String withKept(String configYaml, List<String> more) {
        return OdkYaml.withItemsAdded(configYaml, LIST, ODK_DEFAULTS, more);
    }

    /** A property as ROBOT reads it in the list: a CURIE it knows by default, or the full IRI. */
    public static String written(IRI property) {
        String iri = property.toString();
        for (String[] prefix : new String[][] {{"rdfs", RDFS}, {"skos", SKOS},
            {"oboInOwl", OBO_IN_OWL}}) {
            if (iri.startsWith(prefix[1]) && iri.length() > prefix[1].length()) {
                return prefix[0] + ":" + iri.substring(prefix[1].length());
            }
        }
        Matcher obo = OBO_TERM.matcher(iri);
        return obo.matches() ? obo.group(1) + ":" + obo.group(2) : iri;
    }

    /** What a list entry names, as ROBOT reads it - its {@code dc} being dcterms. */
    static IRI expanded(String written) {
        String text = written.trim();
        for (String[] prefix : new String[][] {{"rdfs:", RDFS}, {"skos:", SKOS},
            {"oboInOwl:", OBO_IN_OWL}, {"dc:", DCTERMS}, {"dcterms:", DCTERMS}}) {
            if (text.startsWith(prefix[0])) {
                return IRI.create(prefix[1] + text.substring(prefix[0].length()));
            }
        }
        Matcher obo = OBO_CURIE.matcher(text);
        if (obo.matches() && !text.contains("//")) {
            return IRI.create(OBO + obo.group(1) + "_" + obo.group(2));
        }
        return IRI.create(text);
    }

    /**
     * The annotation properties to offer to keep: those {@code terms} carry that ODK would strip -
     * not on the group's list, and not among the terms themselves, which ODK keeps - each with how
     * many terms carry it. Nothing where the project strips nothing.
     */
    public static Map<IRI, Integer> offered(String configYaml, OWLOntology source,
            Collection<IRI> terms) {
        Map<IRI, Integer> offered = new LinkedHashMap<IRI, Integer>();
        if (!strips(configYaml)) {
            return offered;
        }
        Set<IRI> kept = listed(configYaml);
        Set<IRI> chosen = new HashSet<IRI>(terms);
        for (Map.Entry<IRI, Integer> carried : carriedBy(source, terms).entrySet()) {
            if (!kept.contains(carried.getKey()) && !chosen.contains(carried.getKey())) {
                offered.put(carried.getKey(), carried.getValue());
            }
        }
        return offered;
    }

    /**
     * Of these properties, those ODK keeps of every import it builds, from the import's next
     * refresh: those the group's list names, by what they mean - or every one, where the project
     * strips nothing. What a module left out and the list names, a refresh brings (Phase 1's hand
     * check: Keep them was offered for them again).
     */
    public static Set<IRI> onTheList(String configYaml, Collection<IRI> properties) {
        boolean every = !strips(configYaml);
        Set<IRI> kept = listed(configYaml);
        Set<IRI> on = new LinkedHashSet<IRI>();
        for (IRI property : properties) {
            if (every || kept.contains(property)) {
                on.add(property);
            }
        }
        return on;
    }

    /** What the group's list names, as ROBOT reads each entry. */
    private static Set<IRI> listed(String configYaml) {
        Set<IRI> kept = new HashSet<IRI>();
        for (String written : keptBy(configYaml)) {
            kept.add(expanded(written));
        }
        return kept;
    }

    /**
     * What a module left out (N13): the annotation properties its chosen terms carry in the
     * source and not in the module, each with how many of the terms lost it - the most first.
     */
    public static Map<IRI, Integer> leftOut(OWLOntology source, OWLOntology module,
            Collection<IRI> chosen) {
        final Map<IRI, Integer> counts = new LinkedHashMap<IRI, Integer>();
        for (IRI term : new LinkedHashSet<IRI>(chosen)) {
            Set<IRI> kept = new HashSet<IRI>();
            for (OWLOntology part : module.getImportsClosure()) {
                for (OWLAnnotationAssertionAxiom axiom : part.getAnnotationAssertionAxioms(term)) {
                    kept.add(axiom.getProperty().getIRI());
                }
            }
            for (IRI property : carriedBy(source, Collections.singleton(term)).keySet()) {
                if (!kept.contains(property)) {
                    Integer before = counts.get(property);
                    counts.put(property, before == null ? 1 : before + 1);
                }
            }
        }
        List<IRI> order = new ArrayList<IRI>(counts.keySet());
        Collections.sort(order, new Comparator<IRI>() {
            @Override
            public int compare(IRI one, IRI other) {
                int byCount = counts.get(other) - counts.get(one);
                return byCount != 0 ? byCount : one.compareTo(other);
            }
        });
        Map<IRI, Integer> sorted = new LinkedHashMap<IRI, Integer>();
        for (IRI property : order) {
            sorted.put(property, counts.get(property));
        }
        return sorted;
    }

    /**
     * Where ODK keeps an import's source after a refresh - {@code src/ontology/mirror/<id>.owl} -
     * or null when it is not there.
     */
    public static java.io.File mirrorOf(java.io.File projectRoot, String importId) {
        if (projectRoot == null || importId == null) {
            return null;
        }
        java.io.File mirror = new java.io.File(ImportModules.mirrorDirectoryIn(projectRoot),
                importId + ".owl");
        return mirror.isFile() ? mirror : null;
    }

    /**
     * Whether an import's own {@code annotation_properties} counts for ODK v1.6.1: whether it is a
     * special product, with a Makefile rule of its own (ODK fact 1).
     */
    public static boolean ownListCounts(String configYaml, String productId) {
        ImportProducts.Product product = ImportProducts.named(
                ImportProducts.declaredIn(configYaml), productId);
        return product != null && wouldBeSpecial(configYaml, product.getModuleType(),
                product.getSlmeMethod(), product.isLarge());
    }

    /**
     * Whether an import of this module type, SLME method and size would be a special product:
     * large, or with a module type or SLME method other than the group's.
     *
     * @param moduleType ODK's {@code module_type}, or null for the group's
     * @param slmeMethod ODK's {@code module_type_slme}, or null for the group's
     */
    public static boolean wouldBeSpecial(String configYaml, String moduleType,
            String slmeMethod, boolean large) {
        String groupType = valueOr(configYaml, "import_group.module_type", "slme");
        String groupMethod = valueOr(configYaml, "import_group.module_type_slme", "BOT");
        String type = moduleType == null ? groupType
                : "fast_slme".equals(moduleType) ? "slme" : moduleType;
        String method = slmeMethod == null ? groupMethod : slmeMethod;
        return large || !type.equals(groupType)
                || ("slme".equals(type) && !method.equals(groupMethod));
    }

    private static String valueOr(String configYaml, String path, String otherwise) {
        for (OdkYaml.Entry entry : OdkYaml.entriesIn(configYaml)) {
            if (path.equals(entry.getPath())) {
                String value = entry.getValue() == null ? "" : entry.getValue().trim();
                return value.isEmpty() ? otherwise : value;
            }
        }
        return otherwise;
    }
}

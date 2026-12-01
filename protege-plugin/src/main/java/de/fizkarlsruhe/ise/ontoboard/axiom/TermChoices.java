package de.fizkarlsruhe.ise.ontoboard.axiom;

import de.fizkarlsruhe.ise.ontoboard.model.Curies;
import de.fizkarlsruhe.ise.ontoboard.model.DisplayLabels;
import de.fizkarlsruhe.ise.ontoboard.sheet.LabelIndex;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLClassExpression;
import org.semanticweb.owlapi.model.OWLEntity;
import org.semanticweb.owlapi.model.OWLObjectProperty;
import org.semanticweb.owlapi.model.OWLObjectPropertyDomainAxiom;
import org.semanticweb.owlapi.model.OWLObjectPropertyExpression;
import org.semanticweb.owlapi.model.OWLObjectPropertyRangeAxiom;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLSubClassOfAxiom;
import org.semanticweb.owlapi.model.OWLSubObjectPropertyOfAxiom;
import org.semanticweb.owlapi.model.parameters.Imports;

/**
 * The terms a chooser offers (F1, 1.156.0): one model for Choose target's classes and Create
 * relation's properties.
 *
 * <p>Both were a combo box of labels. Two terms with one label were one line, a property that
 * fits was not told from one that does not, nothing said which import a term came from, and the
 * first item was chosen before anybody chose (D5). This finds a term by its label, its identifier
 * or its short form, whatever the case and punctuation, ranks what it finds - exact, then the
 * start, then the start of a word, then anywhere - keeps each term apart by its IRI, names the
 * module it comes from, puts the properties that fit first, and reads the hierarchy from what is
 * asserted. It holds no choice: choosing is the window's, and a person's.
 */
public final class TermChoices {

    /** One term to choose. */
    public static final class Entry {
        private final IRI iri;
        private final String label;
        private final String identifier;
        private final String source;
        private final boolean fits;
        private final String scope;
        private final int order;
        private final String foldedLabel;
        private final String foldedIdentifier;
        private final String foldedShortForm;
        /** Where, in {@link #foldedLabel}, each word after the first begins. */
        private final int[] wordStarts;

        Entry(IRI iri, String label, String identifier, String source, boolean fits,
                String scope, int order) {
            this.iri = iri;
            this.label = label;
            this.identifier = identifier;
            this.source = source;
            this.fits = fits;
            this.scope = scope;
            this.order = order;
            this.foldedLabel = LabelIndex.loosen(label);
            this.foldedIdentifier = LabelIndex.loosen(identifier);
            this.foldedShortForm = LabelIndex.loosen(iri.getShortForm());
            this.wordStarts = wordStartsOf(label);
        }

        public IRI iri() {
            return iri;
        }

        /** What a person reads: the term's label, or its short form when it has none. */
        public String label() {
            return label;
        }

        /**
         * The term's CURIE, else its short form; its whole IRI where two terms would otherwise
         * share one, so that each can be told from the other.
         */
        public String identifier() {
            return identifier;
        }

        /** "yours", or the file name of the module it comes from, without ".owl". */
        public String source() {
            return source;
        }

        /** For a property: whether a relation from the source to the target fits it. */
        public boolean fits() {
            return fits;
        }

        /** A property's domain and range in words; "" for a class. */
        public String scope() {
            return scope;
        }

        /** 0 exact, 1 the start, 2 the start of a word, 3 anywhere; -1 no match. */
        int rank(String folded) {
            if (folded.equals(foldedLabel) || folded.equals(foldedIdentifier)
                    || folded.equals(foldedShortForm)) {
                return 0;
            }
            if (foldedLabel.startsWith(folded) || foldedIdentifier.startsWith(folded)
                    || foldedShortForm.startsWith(folded)) {
                return 1;
            }
            for (int start : wordStarts) {
                if (foldedLabel.startsWith(folded, start)) {
                    return 2;
                }
            }
            if (foldedLabel.contains(folded) || foldedIdentifier.contains(folded)
                    || foldedShortForm.contains(folded)) {
                return 3;
            }
            return -1;
        }

        @Override
        public String toString() {
            return label + " - " + identifier + " · " + source;
        }
    }

    private static final String YOURS = "yours";

    private final OWLOntology ontology;
    private final List<Entry> entries;
    private final Map<IRI, Entry> byIri;
    private final boolean properties;
    /** For properties: "pizza → topping", what a property is to fit; else null. */
    private final String fitting;
    private Map<IRI, List<IRI>> parents;
    private Map<IRI, List<IRI>> children;
    /** The entries of a cycle no entry above leads to, at the top; computed with the rest. */
    private List<Entry> cycleTops;

    private TermChoices(OWLOntology ontology, List<Entry> entries, boolean properties,
            String fitting) {
        this.ontology = ontology;
        this.entries = Collections.unmodifiableList(entries);
        this.properties = properties;
        this.fitting = fitting;
        this.byIri = new HashMap<IRI, Entry>();
        for (Entry entry : entries) {
            byIri.put(entry.iri(), entry);
        }
    }

    /**
     * The classes to choose from: those on the board, or with {@code beyondTheBoard} every class
     * of the ontology and its imports.
     */
    public static TermChoices classes(OWLOntology ontology, Collection<IRI> onBoard,
            boolean beyondTheBoard) {
        Set<IRI> board = new HashSet<IRI>(onBoard == null ? Collections.<IRI>emptySet()
                : onBoard);
        List<OWLEntity> offered = new ArrayList<OWLEntity>();
        if (ontology != null) {
            for (OWLClass type : ontology.getClassesInSignature(Imports.INCLUDED)) {
                if (!type.isBuiltIn() && (beyondTheBoard || board.contains(type.getIRI()))) {
                    offered.add(type);
                }
            }
        }
        return new TermChoices(ontology, entriesFor(ontology, offered, null, null, false),
                false, null);
    }

    /**
     * The object properties to choose from for a relation from {@code source} to
     * {@code target}, those that fit it first.
     */
    public static TermChoices objectProperties(OWLOntology ontology, OWLClass source,
            OWLClass target) {
        List<OWLEntity> offered = new ArrayList<OWLEntity>();
        if (ontology != null) {
            for (OWLObjectProperty property
                    : ontology.getObjectPropertiesInSignature(Imports.INCLUDED)) {
                if (!property.isBuiltIn()) {
                    offered.add(property);
                }
            }
        }
        String fitting = source == null || target == null ? null
                : DisplayLabels.forEntity(ontology, source) + " → "
                        + DisplayLabels.forEntity(ontology, target);
        return new TermChoices(ontology, entriesFor(ontology, offered, source, target, true),
                true, fitting);
    }

    /**
     * Every entry, in order: for properties those that fit first; then by label, then by
     * identifier.
     */
    private static List<Entry> entriesFor(OWLOntology ontology, List<OWLEntity> offered,
            OWLClass source, OWLClass target, boolean properties) {
        Map<String, String> prefixes = ontology == null ? Collections.<String, String>emptyMap()
                : Curies.prefixesOf(ontology);
        Map<IRI, String> sources = sourcesOf(ontology);
        List<Object[]> rows = new ArrayList<Object[]>();
        Map<String, Integer> identifiers = new HashMap<String, Integer>();
        for (OWLEntity entity : offered) {
            IRI iri = entity.getIRI();
            String label = DisplayLabels.forEntity(ontology, entity);
            if (label == null || label.trim().isEmpty()) {
                label = iri.getShortForm();
            }
            String curie = Curies.curieFor(prefixes, iri.toString());
            String identifier = curie != null ? curie : iri.getShortForm();
            Integer seen = identifiers.get(identifier);
            identifiers.put(identifier, seen == null ? 1 : seen + 1);
            boolean fits = true;
            String scope = "";
            if (properties && entity instanceof OWLObjectProperty) {
                OWLObjectProperty property = (OWLObjectProperty) entity;
                fits = PropertyFit.warningFor(ontology, EdgeAxioms.Candidate.EXISTENTIAL, source,
                        property, target) == null;
                scope = scopeOf(ontology, property);
            }
            String from = sources.get(iri);
            rows.add(new Object[] {iri, label.trim(), identifier, from == null ? YOURS : from,
                    fits, scope});
        }
        Collections.sort(rows, new Comparator<Object[]>() {
            @Override
            public int compare(Object[] left, Object[] right) {
                int byFit = Boolean.compare((Boolean) right[4], (Boolean) left[4]);
                if (byFit != 0) {
                    return byFit;
                }
                int byLabel = ((String) left[1]).compareToIgnoreCase((String) right[1]);
                if (byLabel != 0) {
                    return byLabel;
                }
                return ((String) left[2]).compareTo((String) right[2]);
            }
        });
        List<Entry> entries = new ArrayList<Entry>(rows.size());
        for (Object[] row : rows) {
            IRI iri = (IRI) row[0];
            String identifier = (String) row[2];
            if (identifiers.get(identifier) > 1) {
                identifier = iri.toString();
            }
            entries.add(new Entry(iri, (String) row[1], identifier, (String) row[3],
                    (Boolean) row[4], (String) row[5], entries.size()));
        }
        return entries;
    }

    /**
     * For each term of an import, the import it comes from: the first module of the imports
     * closure that declares it - else the first that mentions it - named by its file without
     * ".owl". A term the ontology itself declares is not in the map: it is yours.
     */
    private static Map<IRI, String> sourcesOf(OWLOntology ontology) {
        Map<IRI, String> sources = new HashMap<IRI, String>();
        if (ontology == null) {
            return sources;
        }
        Set<IRI> yours = new HashSet<IRI>();
        for (OWLEntity entity : ontology.getSignature(Imports.EXCLUDED)) {
            if (!ontology.getDeclarationAxioms(entity).isEmpty()) {
                yours.add(entity.getIRI());
            }
        }
        Map<IRI, String> mentioned = new HashMap<IRI, String>();
        for (OWLOntology module : ontology.getImportsClosure()) {
            if (module.equals(ontology)) {
                continue;
            }
            String name = moduleName(module);
            for (OWLEntity entity : module.getSignature(Imports.EXCLUDED)) {
                IRI iri = entity.getIRI();
                if (yours.contains(iri) || sources.containsKey(iri)) {
                    continue;
                }
                if (!module.getDeclarationAxioms(entity).isEmpty()) {
                    sources.put(iri, name);
                } else if (!mentioned.containsKey(iri)) {
                    mentioned.put(iri, name);
                }
            }
        }
        for (Map.Entry<IRI, String> only : mentioned.entrySet()) {
            if (!sources.containsKey(only.getKey())) {
                sources.put(only.getKey(), only.getValue());
            }
        }
        return sources;
    }

    /** A module's file name without its extension, or its ontology IRI's last part. */
    static String moduleName(OWLOntology module) {
        IRI document = module.getOWLOntologyManager().getOntologyDocumentIRI(module);
        String path = document == null ? "" : document.toString();
        if (path.isEmpty() || path.startsWith("owlapi:")) {
            com.google.common.base.Optional<IRI> named = module.getOntologyID().getOntologyIRI();
            path = named.isPresent() ? named.get().toString() : "";
        }
        int slash = Math.max(path.lastIndexOf('/'), path.lastIndexOf('\\'));
        String file = slash >= 0 ? path.substring(slash + 1) : path;
        int dot = file.lastIndexOf('.');
        return dot > 0 ? file.substring(0, dot) : file;
    }

    /** "from pizza to topping": a property's told domains and ranges, by label. */
    private static String scopeOf(OWLOntology ontology, OWLObjectProperty property) {
        Set<String> domains = new LinkedHashSet<String>();
        Set<String> ranges = new LinkedHashSet<String>();
        for (OWLOntology part : ontology.getImportsClosure()) {
            for (OWLObjectPropertyDomainAxiom domain
                    : part.getObjectPropertyDomainAxioms(property)) {
                domains.add(named(ontology, domain.getDomain()));
            }
            for (OWLObjectPropertyRangeAxiom range : part.getObjectPropertyRangeAxioms(property)) {
                ranges.add(named(ontology, range.getRange()));
            }
        }
        return "from " + (domains.isEmpty() ? "anything" : String.join(" and ", domains))
                + " to " + (ranges.isEmpty() ? "anything" : String.join(" and ", ranges));
    }

    private static String named(OWLOntology ontology, OWLClassExpression expression) {
        return expression.isAnonymous() ? "a class expression"
                : DisplayLabels.forEntity(ontology, expression.asOWLClass());
    }

    private static int[] wordStartsOf(String label) {
        List<Integer> starts = new ArrayList<Integer>();
        int folded = 0;
        boolean inWord = false;
        for (int at = 0; at < label.length(); at++) {
            boolean letter = Character.isLetterOrDigit(label.charAt(at));
            if (letter) {
                if (!inWord && folded > 0) {
                    starts.add(folded);
                }
                folded++;
            }
            inWord = letter;
        }
        int[] out = new int[starts.size()];
        for (int at = 0; at < out.length; at++) {
            out[at] = starts.get(at);
        }
        return out;
    }

    /** Whether these are properties, which a relation's ends fit or do not. */
    public boolean areProperties() {
        return properties;
    }

    /**
     * For properties, what they are to fit: "pizza → topping", the relation's source and
     * target by label; null for classes.
     */
    public String fitting() {
        return fitting;
    }

    /** Every entry, in this model's order. */
    public List<Entry> entries() {
        return entries;
    }

    /**
     * These choices with the terms {@code first} at the top and the rest after, each part in this
     * model's order: H2's note lists the terms it lies on first (1.156.0). A search still ranks
     * by what is typed.
     */
    public TermChoices firstOf(Collection<IRI> first) {
        if (first == null || first.isEmpty()) {
            return this;
        }
        Set<IRI> wanted = new HashSet<IRI>(first);
        List<Entry> top = new ArrayList<Entry>();
        List<Entry> rest = new ArrayList<Entry>();
        for (Entry entry : entries) {
            (wanted.contains(entry.iri()) ? top : rest).add(entry);
        }
        top.addAll(rest);
        return new TermChoices(ontology, top, properties, fitting);
    }

    /** These choices without the term {@code iri}: a relation's source is not its own target. */
    public TermChoices without(IRI iri) {
        if (iri == null || !byIri.containsKey(iri)) {
            return this;
        }
        List<Entry> kept = new ArrayList<Entry>(entries.size());
        for (Entry entry : entries) {
            if (!entry.iri().equals(iri)) {
                kept.add(entry);
            }
        }
        return new TermChoices(ontology, kept, properties, fitting);
    }

    /**
     * The entries {@code typed} finds, the best first: exact, then the start, then the start of a
     * word, then anywhere - in the label, the identifier or the short form, case and punctuation
     * folded away. Nothing typed finds every entry.
     */
    public List<Entry> filter(String typed) {
        String folded = typed == null ? "" : LabelIndex.loosen(typed);
        if (folded.isEmpty()) {
            return entries;
        }
        List<List<Entry>> byRank = new ArrayList<List<Entry>>();
        for (int rank = 0; rank < 4; rank++) {
            byRank.add(new ArrayList<Entry>());
        }
        for (Entry entry : entries) {
            int rank = entry.rank(folded);
            if (rank >= 0) {
                byRank.get(rank).add(entry);
            }
        }
        List<Entry> found = new ArrayList<Entry>();
        for (List<Entry> ranked : byRank) {
            found.addAll(ranked);
        }
        return found;
    }

    /** The one entry {@code typed} finds, or null when it finds none or more than one. */
    public Entry onlyMatch(String typed) {
        List<Entry> found = filter(typed);
        return found.size() == 1 ? found.get(0) : null;
    }

    /** The entry for a term, or null. */
    public Entry entryFor(IRI iri) {
        return byIri.get(iri);
    }

    /**
     * The entries under {@code parent} in the asserted hierarchy, by label; for null those with
     * no parent among the entries, and those of a cycle - two each a subclass of the other - that
     * nothing above leads to, which would be nowhere in the tree (the 1.156.0 review).
     */
    public List<Entry> childrenOf(Entry parent) {
        hierarchy();
        List<Entry> found = new ArrayList<Entry>();
        if (parent == null) {
            for (Entry entry : entries) {
                if (!parents.containsKey(entry.iri())) {
                    found.add(entry);
                }
            }
            found.addAll(cycleTops());
        } else {
            List<IRI> under = children.get(parent.iri());
            for (IRI child : under == null ? Collections.<IRI>emptyList() : under) {
                found.add(byIri.get(child));
            }
        }
        Collections.sort(found, BY_ORDER);
        return found;
    }

    /**
     * The entries no entry without a parent leads to, which are above themselves: the members of
     * a cycle with no parent outside it. A class under such a cycle is under it, not at the top.
     */
    private List<Entry> cycleTops() {
        if (cycleTops != null) {
            return cycleTops;
        }
        Set<IRI> reached = new java.util.HashSet<IRI>();
        java.util.Deque<IRI> next = new java.util.ArrayDeque<IRI>();
        for (Entry entry : entries) {
            if (!parents.containsKey(entry.iri()) && reached.add(entry.iri())) {
                next.add(entry.iri());
            }
        }
        while (!next.isEmpty()) {
            List<IRI> under = children.get(next.poll());
            for (IRI child : under == null ? Collections.<IRI>emptyList() : under) {
                if (reached.add(child)) {
                    next.add(child);
                }
            }
        }
        List<Entry> tops = new ArrayList<Entry>();
        for (Entry entry : entries) {
            if (!reached.contains(entry.iri()) && ancestorsOf(entry).contains(entry)) {
                tops.add(entry);
            }
        }
        cycleTops = tops;
        return tops;
    }

    /** The entries above {@code entry} in the asserted hierarchy, the nearest first. */
    public List<Entry> ancestorsOf(Entry entry) {
        hierarchy();
        List<Entry> found = new ArrayList<Entry>();
        if (entry == null) {
            return found;
        }
        Set<IRI> seen = new HashSet<IRI>();
        List<IRI> level = Collections.singletonList(entry.iri());
        while (!level.isEmpty()) {
            List<IRI> next = new ArrayList<IRI>();
            for (IRI below : level) {
                List<IRI> above = parents.get(below);
                for (IRI parent : above == null ? Collections.<IRI>emptyList() : above) {
                    if (seen.add(parent)) {
                        found.add(byIri.get(parent));
                        next.add(parent);
                    }
                }
            }
            level = next;
        }
        return found;
    }

    private static final Comparator<Entry> BY_ORDER = new Comparator<Entry>() {
        @Override
        public int compare(Entry left, Entry right) {
            return Integer.compare(left.order, right.order);
        }
    };

    /**
     * Who is under whom, read once, when first asked: asserted SubClassOf between two named
     * classes, or SubObjectPropertyOf between two named properties, anywhere in the imports
     * closure, and only between two entries.
     */
    private void hierarchy() {
        if (parents != null) {
            return;
        }
        Map<IRI, List<IRI>> up = new LinkedHashMap<IRI, List<IRI>>();
        Map<IRI, List<IRI>> down = new LinkedHashMap<IRI, List<IRI>>();
        if (ontology != null) {
            for (OWLOntology part : ontology.getImportsClosure()) {
                if (properties) {
                    for (OWLSubObjectPropertyOfAxiom axiom
                            : part.getAxioms(org.semanticweb.owlapi.model.AxiomType
                                    .SUB_OBJECT_PROPERTY)) {
                        link(up, down, axiom.getSubProperty(), axiom.getSuperProperty());
                    }
                } else {
                    for (OWLSubClassOfAxiom axiom
                            : part.getAxioms(org.semanticweb.owlapi.model.AxiomType.SUBCLASS_OF)) {
                        if (!axiom.getSubClass().isAnonymous()
                                && !axiom.getSuperClass().isAnonymous()) {
                            link(up, down, axiom.getSubClass().asOWLClass().getIRI(),
                                    axiom.getSuperClass().asOWLClass().getIRI());
                        }
                    }
                }
            }
        }
        parents = up;
        children = down;
    }

    private void link(Map<IRI, List<IRI>> up, Map<IRI, List<IRI>> down,
            OWLObjectPropertyExpression sub, OWLObjectPropertyExpression sup) {
        if (!sub.isAnonymous() && !sup.isAnonymous()) {
            link(up, down, sub.asOWLObjectProperty().getIRI(), sup.asOWLObjectProperty().getIRI());
        }
    }

    private void link(Map<IRI, List<IRI>> up, Map<IRI, List<IRI>> down, IRI sub, IRI sup) {
        if (sub.equals(sup) || !byIri.containsKey(sub) || !byIri.containsKey(sup)) {
            return;
        }
        List<IRI> above = up.get(sub);
        if (above == null) {
            above = new ArrayList<IRI>();
            up.put(sub, above);
        }
        if (!above.contains(sup)) {
            above.add(sup);
        }
        List<IRI> below = down.get(sup);
        if (below == null) {
            below = new ArrayList<IRI>();
            down.put(sup, below);
        }
        if (!below.contains(sub)) {
            below.add(sub);
        }
    }

    @Override
    public String toString() {
        return entries.size() + (properties ? " properties" : " classes");
    }
}

package de.fizkarlsruhe.ise.ontoboard.robot;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import org.semanticweb.owlapi.model.AxiomType;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAnnotationProperty;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLClassAssertionAxiom;
import org.semanticweb.owlapi.model.OWLDataProperty;
import org.semanticweb.owlapi.model.OWLEntity;
import org.semanticweb.owlapi.model.OWLNamedIndividual;
import org.semanticweb.owlapi.model.OWLObjectProperty;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLSubAnnotationPropertyOfAxiom;
import org.semanticweb.owlapi.model.OWLSubClassOfAxiom;
import org.semanticweb.owlapi.model.OWLSubDataPropertyOfAxiom;
import org.semanticweb.owlapi.model.OWLSubObjectPropertyOfAxiom;
import org.semanticweb.owlapi.model.parameters.Imports;

/**
 * A source's hierarchy, one kind of term at a time, for Find terms' tree (F4, 1.157.0).
 *
 * <p>Asked for: "Find terms in another ontology, should also have some hierarch or separation, so
 * that i can import all the hierarchy by choosing the superclass". The table finds a term by what
 * it is called; the tree shows where it sits, and a node can be chosen with everything under it.
 *
 * <p>Read from what the source asserts between named terms, anywhere in its closure: SubClassOf,
 * SubObjectPropertyOf, SubDataPropertyOf and SubAnnotationPropertyOf - what F1's chooser reads, so
 * the two trees agree. Individuals sit under each named class they are asserted to be, one level
 * deep; those classes are groups, not terms of the kind.
 *
 * <p>Built for a source of ChEBI lite's size (238,259 classes, a node with 8,797 children): the
 * children are a map made once, a node's children are sorted the first time they are asked for, and
 * the tree's nodes are the window's to make as they are opened. Phase A measured 0.24 s for GO and
 * 1.2 s for ChEBI lite.
 *
 * <p>The tops are the terms with no parent that have children. Those with neither - 13,894 of GO's
 * 13,897, most of them obsolete - are kept apart, for one last node of the tree (N1): left at the
 * top they bury the three roots, left out they hide terms the search finds. Two terms each under the
 * other, with nothing above them, are a top too, as in F1's tree, or they would be nowhere.
 */
public final class SourceHierarchy {

    /** The kinds of term Find terms has a tab for, each with a hierarchy of its own. */
    public enum Kind {
        CLASSES, OBJECT_PROPERTIES, DATA_PROPERTIES, ANNOTATION_PROPERTIES, INDIVIDUALS
    }

    private final Set<IRI> terms;
    /** INDIVIDUALS' classes: nodes of the tree, never terms of the kind. */
    private final Set<IRI> groups;
    private final Map<IRI, List<IRI>> parents;
    private final Map<IRI, List<IRI>> children;
    private final Function<IRI, String> label;
    private final Map<IRI, String> sortKeys = new HashMap<IRI, String>();
    private final Map<IRI, List<IRI>> sortedChildren = new HashMap<IRI, List<IRI>>();
    private List<IRI> roots;
    private List<IRI> loose;

    private SourceHierarchy(Set<IRI> terms, Set<IRI> groups, Map<IRI, List<IRI>> parents,
            Function<IRI, String> label) {
        this.terms = terms;
        this.groups = groups;
        this.label = label;
        this.parents = new HashMap<IRI, List<IRI>>();
        this.children = new HashMap<IRI, List<IRI>>();
        for (Map.Entry<IRI, List<IRI>> each : parents.entrySet()) {
            IRI below = each.getKey();
            if (!isNode(below)) {
                continue;
            }
            Set<IRI> above = new LinkedHashSet<IRI>();
            for (IRI parent : each.getValue()) {
                // A parent that is not a node - owl:Thing, a class outside the source - is none.
                if (parent != null && !parent.equals(below) && isNode(parent)) {
                    above.add(parent);
                }
            }
            if (above.isEmpty()) {
                continue;
            }
            this.parents.put(below, new ArrayList<IRI>(above));
            for (IRI parent : above) {
                List<IRI> under = children.get(parent);
                if (under == null) {
                    under = new ArrayList<IRI>();
                    children.put(parent, under);
                }
                under.add(below);
            }
        }
    }

    /**
     * The hierarchy of one kind of term in {@code source} and its imports.
     *
     * @param label what a term is called, for the order of a node's children
     */
    public static SourceHierarchy of(OWLOntology source, Kind kind, Function<IRI, String> label) {
        Set<IRI> terms = new LinkedHashSet<IRI>();
        Set<IRI> groups = new HashSet<IRI>();
        Map<IRI, List<IRI>> parents = new HashMap<IRI, List<IRI>>();
        switch (kind) {
            case CLASSES:
                for (OWLClass type : source.getClassesInSignature(Imports.INCLUDED)) {
                    addTerm(terms, type);
                }
                for (OWLSubClassOfAxiom axiom
                        : source.getAxioms(AxiomType.SUBCLASS_OF, Imports.INCLUDED)) {
                    if (!axiom.getSubClass().isAnonymous() && !axiom.getSuperClass().isAnonymous()) {
                        addParent(parents, axiom.getSubClass().asOWLClass(),
                                axiom.getSuperClass().asOWLClass());
                    }
                }
                break;
            case OBJECT_PROPERTIES:
                for (OWLObjectProperty property
                        : source.getObjectPropertiesInSignature(Imports.INCLUDED)) {
                    addTerm(terms, property);
                }
                for (OWLSubObjectPropertyOfAxiom axiom
                        : source.getAxioms(AxiomType.SUB_OBJECT_PROPERTY, Imports.INCLUDED)) {
                    if (!axiom.getSubProperty().isAnonymous()
                            && !axiom.getSuperProperty().isAnonymous()) {
                        addParent(parents, axiom.getSubProperty().asOWLObjectProperty(),
                                axiom.getSuperProperty().asOWLObjectProperty());
                    }
                }
                break;
            case DATA_PROPERTIES:
                for (OWLDataProperty property
                        : source.getDataPropertiesInSignature(Imports.INCLUDED)) {
                    addTerm(terms, property);
                }
                for (OWLSubDataPropertyOfAxiom axiom
                        : source.getAxioms(AxiomType.SUB_DATA_PROPERTY, Imports.INCLUDED)) {
                    if (!axiom.getSubProperty().isAnonymous()
                            && !axiom.getSuperProperty().isAnonymous()) {
                        addParent(parents, axiom.getSubProperty().asOWLDataProperty(),
                                axiom.getSuperProperty().asOWLDataProperty());
                    }
                }
                break;
            case ANNOTATION_PROPERTIES:
                for (OWLAnnotationProperty property
                        : source.getAnnotationPropertiesInSignature(Imports.INCLUDED)) {
                    addTerm(terms, property);
                }
                for (OWLSubAnnotationPropertyOfAxiom axiom
                        : source.getAxioms(AxiomType.SUB_ANNOTATION_PROPERTY_OF,
                                Imports.INCLUDED)) {
                    addParent(parents, axiom.getSubProperty(), axiom.getSuperProperty());
                }
                break;
            case INDIVIDUALS:
            default:
                for (OWLNamedIndividual individual
                        : source.getIndividualsInSignature(Imports.INCLUDED)) {
                    addTerm(terms, individual);
                }
                for (OWLClassAssertionAxiom axiom
                        : source.getAxioms(AxiomType.CLASS_ASSERTION, Imports.INCLUDED)) {
                    if (axiom.getIndividual().isAnonymous()
                            || axiom.getClassExpression().isAnonymous()
                            || axiom.getClassExpression().asOWLClass().isBuiltIn()) {
                        continue;
                    }
                    groups.add(axiom.getClassExpression().asOWLClass().getIRI());
                    addParent(parents, axiom.getIndividual().asOWLNamedIndividual(),
                            axiom.getClassExpression().asOWLClass());
                }
                break;
        }
        return new SourceHierarchy(terms, groups, parents, label);
    }

    /**
     * A hierarchy from its parents, without the OWL API: what {@link #of} makes of an ontology,
     * and what a test of ChEBI lite's size makes up.
     */
    public static SourceHierarchy fromParents(Set<IRI> terms, Map<IRI, List<IRI>> parents,
            Function<IRI, String> label) {
        return new SourceHierarchy(new LinkedHashSet<IRI>(terms), Collections.<IRI>emptySet(),
                parents, label);
    }

    private static void addTerm(Set<IRI> terms, OWLEntity entity) {
        if (!entity.isBuiltIn()) {
            terms.add(entity.getIRI());
        }
    }

    private static void addParent(Map<IRI, List<IRI>> parents, OWLEntity below, OWLEntity above) {
        if (below.isBuiltIn() || above.isBuiltIn()) {
            return;
        }
        List<IRI> known = parents.get(below.getIRI());
        if (known == null) {
            known = new ArrayList<IRI>(1);
            parents.put(below.getIRI(), known);
        }
        known.add(above.getIRI());
    }

    private boolean isNode(IRI iri) {
        return terms.contains(iri) || groups.contains(iri);
    }

    /** How many terms of the kind there are; INDIVIDUALS' classes are not counted. */
    public int size() {
        return terms.size();
    }

    /** Whether this node is a class that individuals are grouped under, not a term of the kind. */
    public boolean isGroup(IRI node) {
        return groups.contains(node);
    }

    /**
     * The tops of the tree, by what they are called: the nodes with no parent that have children,
     * then the members of a cycle that nothing above leads to.
     */
    public synchronized List<IRI> roots() {
        if (roots == null) {
            List<IRI> found = new ArrayList<IRI>();
            for (IRI node : nodes()) {
                if (!parents.containsKey(node) && children.containsKey(node)) {
                    found.add(node);
                }
            }
            sort(found);
            List<IRI> cycles = cycleTops();
            sort(cycles);
            found.addAll(cycles);
            roots = Collections.unmodifiableList(found);
        }
        return roots;
    }

    /** The terms with no parent and no children, by what they are called: the tree's last node. */
    public synchronized List<IRI> loose() {
        if (loose == null) {
            List<IRI> found = new ArrayList<IRI>();
            for (IRI term : terms) {
                if (!parents.containsKey(term) && !children.containsKey(term)) {
                    found.add(term);
                }
            }
            sort(found);
            loose = Collections.unmodifiableList(found);
        }
        return loose;
    }

    /** Whether anything is under {@code node}, without sorting what is: for a tree's handle. */
    public boolean hasChildren(IRI node) {
        return children.containsKey(node);
    }

    /** What is directly under {@code node}, by what it is called. */
    public synchronized List<IRI> childrenOf(IRI node) {
        List<IRI> sorted = sortedChildren.get(node);
        if (sorted == null) {
            List<IRI> under = children.get(node);
            if (under == null) {
                return Collections.emptyList();
            }
            sorted = new ArrayList<IRI>(under);
            sort(sorted);
            sorted = Collections.unmodifiableList(sorted);
            sortedChildren.put(node, sorted);
        }
        return sorted;
    }

    /** What {@code term} is directly under, by what it is called. */
    public synchronized List<IRI> parentsOf(IRI term) {
        List<IRI> above = parents.get(term);
        if (above == null) {
            return Collections.emptyList();
        }
        List<IRI> sorted = new ArrayList<IRI>(above);
        sort(sorted);
        return sorted;
    }

    /**
     * What choosing {@code node} as a branch chooses: the node and everything under it, each once,
     * however many parents lead to it and whatever cycle it is in. For a class individuals are
     * grouped under, its individuals alone.
     */
    public Set<IRI> branchOf(IRI node) {
        Set<IRI> seen = new LinkedHashSet<IRI>();
        Deque<IRI> next = new ArrayDeque<IRI>();
        seen.add(node);
        next.add(node);
        while (!next.isEmpty()) {
            List<IRI> under = children.get(next.poll());
            if (under == null) {
                continue;
            }
            for (IRI child : under) {
                if (seen.add(child)) {
                    next.add(child);
                }
            }
        }
        seen.removeAll(groups);
        return seen;
    }

    private Set<IRI> nodes() {
        Set<IRI> all = new LinkedHashSet<IRI>(terms);
        all.addAll(groups);
        return all;
    }

    /**
     * The nodes no parentless node leads to that are above themselves: the members of a cycle with
     * no parent outside it. A node under such a cycle is under it, not at the top.
     */
    private List<IRI> cycleTops() {
        Set<IRI> reached = new HashSet<IRI>();
        Deque<IRI> next = new ArrayDeque<IRI>();
        for (IRI node : nodes()) {
            if (!parents.containsKey(node) && reached.add(node)) {
                next.add(node);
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
        List<IRI> tops = new ArrayList<IRI>();
        for (IRI node : nodes()) {
            if (!reached.contains(node) && isAboveItself(node)) {
                tops.add(node);
            }
        }
        return tops;
    }

    private boolean isAboveItself(IRI node) {
        Set<IRI> seen = new HashSet<IRI>();
        Deque<IRI> next = new ArrayDeque<IRI>();
        next.add(node);
        while (!next.isEmpty()) {
            List<IRI> above = parents.get(next.poll());
            for (IRI parent : above == null ? Collections.<IRI>emptyList() : above) {
                if (parent.equals(node)) {
                    return true;
                }
                if (seen.add(parent)) {
                    next.add(parent);
                }
            }
        }
        return false;
    }

    /** By what each is called, ignoring case; by IRI where two are called the same. */
    private void sort(List<IRI> iris) {
        for (IRI iri : iris) {
            if (!sortKeys.containsKey(iri)) {
                String name = label.apply(iri);
                sortKeys.put(iri, (name == null ? iri.toString() : name).toLowerCase(Locale.ROOT));
            }
        }
        Collections.sort(iris, new Comparator<IRI>() {
            @Override
            public int compare(IRI one, IRI other) {
                int byName = sortKeys.get(one).compareTo(sortKeys.get(other));
                return byName != 0 ? byName : one.compareTo(other);
            }
        });
    }
}

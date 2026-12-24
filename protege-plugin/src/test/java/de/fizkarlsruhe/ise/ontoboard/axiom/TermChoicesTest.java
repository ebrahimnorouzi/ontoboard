package de.fizkarlsruhe.ise.ontoboard.axiom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.sheet.FoldedName;
import java.io.File;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.AddImport;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLEntity;
import org.semanticweb.owlapi.model.OWLObjectProperty;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyManager;

/**
 * F1 (1.156.0): the model behind one chooser for terms and properties - Choose target and Create
 * relation's property. It finds a term by its label, its identifier or its short form, ranks
 * what it finds, keeps two terms with one label apart, says which module a term comes from, puts
 * the properties that fit first, and reads the hierarchy from what is asserted.
 */
class TermChoicesTest {

    private static final String OBO = "http://purl.obolibrary.org/obo/";
    private static final String NS = "https://example.org/pizzabfo/";
    private static final List<IRI> NONE_ON_THE_BOARD = Collections.<IRI>emptyList();

    private OWLOntologyManager manager;
    private OWLDataFactory factory;
    private OWLOntology ontology;

    @BeforeEach
    void anOntology() throws Exception {
        manager = OWLManager.createOWLOntologyManager();
        factory = manager.getOWLDataFactory();
        ontology = manager.createOntology(IRI.create("https://example.org/pizzabfo.owl"));
    }

    private OWLClass labelledClass(OWLOntology in, String iri, String label) {
        OWLClass type = factory.getOWLClass(IRI.create(iri));
        manager.addAxiom(in, factory.getOWLDeclarationAxiom(type));
        label(in, type, label);
        return type;
    }

    private OWLObjectProperty labelledProperty(String iri, String label) {
        OWLObjectProperty property = factory.getOWLObjectProperty(IRI.create(iri));
        manager.addAxiom(ontology, factory.getOWLDeclarationAxiom(property));
        label(ontology, property, label);
        return property;
    }

    private void label(OWLOntology in, OWLEntity entity, String label) {
        manager.addAxiom(in, factory.getOWLAnnotationAssertionAxiom(factory.getRDFSLabel(),
                entity.getIRI(), factory.getOWLLiteral(label, "en")));
    }

    private TermChoices allClasses() {
        return TermChoices.classes(ontology, NONE_ON_THE_BOARD, true);
    }

    private static List<String> labels(List<TermChoices.Entry> entries) {
        List<String> labels = new ArrayList<String>();
        for (TermChoices.Entry entry : entries) {
            labels.add(entry.label());
        }
        return labels;
    }

    private static Set<IRI> iris(List<TermChoices.Entry> entries) {
        Set<IRI> iris = new LinkedHashSet<IRI>();
        for (TermChoices.Entry entry : entries) {
            iris.add(entry.iri());
        }
        return iris;
    }

    @Test
    void matchesByLabelIdentifierAndShortForm() {
        OWLClass base = labelledClass(ontology, OBO + "PIZZABFO_0000003", "pizza base");
        labelledClass(ontology, OBO + "PIZZABFO_0000004", "topping");
        TermChoices choices = allClasses();

        for (String typed : new String[] {"pizza base", "PIZZABFO_0000003", "0000003"}) {
            List<TermChoices.Entry> found = choices.filter(typed);
            assertFalse(found.isEmpty(), typed);
            assertEquals(base.getIRI(), found.get(0).iri(), typed);
        }
    }

    @Test
    void ranksExactThenStartThenWordThenContains() {
        labelledClass(ontology, NS + "a", "database");
        labelledClass(ontology, NS + "b", "pizza base");
        labelledClass(ontology, NS + "c", "base layer");
        labelledClass(ontology, NS + "d", "base");

        assertEquals(Arrays.asList("base", "base layer", "pizza base", "database"),
                labels(allClasses().filter("base")));
    }

    @Test
    void foldsCaseAndPunctuation() {
        OWLClass base = labelledClass(ontology, NS + "PizzaBase", "pizza base");

        assertEquals(base.getIRI(), allClasses().filter("Pizza-Base").get(0).iri());
    }

    @Test
    void twoTermsWithOneLabelStayTwoChoices() {
        labelledClass(ontology, "https://example.org/a#Pizza", "Pizza");
        labelledClass(ontology, "https://example.org/b#Pizza", "Pizza");

        List<TermChoices.Entry> found = allClasses().filter("Pizza");

        assertEquals(2, found.size(), String.valueOf(labels(found)));
        assertNotEquals(found.get(0).identifier(), found.get(1).identifier());
        assertEquals(new HashSet<IRI>(Arrays.asList(IRI.create("https://example.org/a#Pizza"),
                IRI.create("https://example.org/b#Pizza"))), iris(found));
    }

    @Test
    void importedTermsNameTheirModule(@TempDir File dir) throws Exception {
        File imports = new File(dir, "imports");
        assertTrue(imports.mkdirs());
        File module = new File(imports, "bfo_import.owl");
        Files.write(module.toPath(), ("Prefix(obo:=<http://purl.obolibrary.org/obo/>)\n"
                + "Prefix(rdfs:=<http://www.w3.org/2000/01/rdf-schema#>)\n"
                + "Ontology(<http://purl.obolibrary.org/obo/pizzabfo/imports/bfo_import.owl>\n"
                + "Declaration(Class(obo:BFO_0000030))\n"
                + "AnnotationAssertion(rdfs:label obo:BFO_0000030 \"object\"@en))\n")
                .getBytes(StandardCharsets.UTF_8));
        OWLOntology loaded = manager.loadOntologyFromOntologyDocument(module);
        manager.applyChange(new AddImport(ontology, factory.getOWLImportsDeclaration(
                loaded.getOntologyID().getOntologyIRI().get())));
        labelledClass(ontology, OBO + "PIZZABFO_0000003", "pizza base");

        TermChoices choices = allClasses();

        assertEquals("bfo_import", choices.onlyMatch("object").source());
        assertEquals("yours", choices.onlyMatch("pizza base").source());
    }

    @Test
    void fittingPropertiesComeFirst() {
        OWLClass pizza = labelledClass(ontology, NS + "pizza", "pizza");
        OWLClass topping = labelledClass(ontology, NS + "topping", "topping");
        OWLClass bearer = labelledClass(ontology, NS + "qualityBearer", "quality bearer");
        OWLObjectProperty hasTopping = labelledProperty(NS + "hasTopping", "has topping");
        OWLObjectProperty bearerOf = labelledProperty(NS + "bearerOf", "bearer of");
        manager.addAxiom(ontology, factory.getOWLObjectPropertyDomainAxiom(hasTopping, pizza));
        manager.addAxiom(ontology, factory.getOWLObjectPropertyRangeAxiom(hasTopping, topping));
        manager.addAxiom(ontology, factory.getOWLObjectPropertyDomainAxiom(bearerOf, bearer));

        List<TermChoices.Entry> all =
                TermChoices.objectProperties(ontology, pizza, topping).filter("");

        assertEquals(Arrays.asList("has topping", "bearer of"), labels(all));
        assertTrue(all.get(0).fits());
        assertFalse(all.get(1).fits());
        assertTrue(all.get(0).scope().contains("pizza") && all.get(0).scope().contains("topping"),
                all.get(0).scope());
        assertEquals("", allClasses().filter("pizza").get(0).scope(), "a class has no scope");
    }

    /** Nothing in a chooser is picked for the person (D5, N2, N7): the model holds no choice. */
    @Test
    void nothingIsPreselected() {
        for (Class<?> type : new Class<?>[] {TermChoices.class, TermChoices.Entry.class}) {
            for (Method method : type.getDeclaredMethods()) {
                String name = method.getName().toLowerCase(Locale.ROOT);
                assertFalse(name.contains("select") || name.contains("chosen")
                        || name.contains("default"), type.getSimpleName() + "." + method.getName());
            }
        }
    }

    @Test
    void onlyMatchIsNullForTwo() {
        labelledClass(ontology, "https://example.org/a#Pizza", "Pizza");
        labelledClass(ontology, "https://example.org/b#Pizza", "Pizza");
        OWLClass base = labelledClass(ontology, NS + "base", "pizza base");
        TermChoices choices = allClasses();

        assertNull(choices.onlyMatch("Pizza"));
        assertEquals(base.getIRI(), choices.onlyMatch("pizza base").iri());
        assertNull(choices.onlyMatch("no such term"));
    }

    /** As in BFO 2020: object, fiat object part and object aggregate under material entity. */
    @Test
    void childrenAreReadFromAssertedNamedParents() {
        OWLClass material = labelledClass(ontology, OBO + "BFO_0000040", "material entity");
        OWLClass object = labelledClass(ontology, OBO + "BFO_0000030", "object");
        OWLClass part = labelledClass(ontology, OBO + "BFO_0000024", "fiat object part");
        OWLClass aggregate = labelledClass(ontology, OBO + "BFO_0000027", "object aggregate");
        OWLClass slice = labelledClass(ontology, NS + "slice", "pizza slice");
        for (OWLClass child : new OWLClass[] {object, part, aggregate}) {
            manager.addAxiom(ontology, factory.getOWLSubClassOfAxiom(child, material));
        }
        manager.addAxiom(ontology, factory.getOWLSubClassOfAxiom(slice, part));
        // A class expression is no parent to list a child under.
        manager.addAxiom(ontology, factory.getOWLSubClassOfAxiom(slice,
                factory.getOWLObjectSomeValuesFrom(factory.getOWLObjectProperty(
                        IRI.create(NS + "partOf")), material)));
        TermChoices choices = allClasses();

        assertEquals(new HashSet<IRI>(Arrays.asList(object.getIRI(), part.getIRI(),
                aggregate.getIRI())), iris(choices.childrenOf(choices.onlyMatch("material entity"))));
        assertTrue(iris(choices.childrenOf(null)).contains(material.getIRI()), "a root");
        assertFalse(iris(choices.childrenOf(null)).contains(slice.getIRI()), "not a root");
    }

    /**
     * The 1.156.0 review: two classes stated subclasses of each other, and of nothing outside, each
     * have a parent, so neither was at the top of the tree, and nothing above led to them: they
     * were nowhere in it. They are at its top, and a class under them is under them.
     */
    @Test
    void aCycleWithNoParentOutsideItIsAtTheTopOfTheTree() {
        OWLClass gamma = labelledClass(ontology, NS + "Gamma", "gamma");
        OWLClass delta = labelledClass(ontology, NS + "Delta", "delta");
        OWLClass epsilon = labelledClass(ontology, NS + "Epsilon", "epsilon");
        manager.addAxiom(ontology, factory.getOWLSubClassOfAxiom(gamma, delta));
        manager.addAxiom(ontology, factory.getOWLSubClassOfAxiom(delta, gamma));
        manager.addAxiom(ontology, factory.getOWLSubClassOfAxiom(epsilon, gamma));
        TermChoices choices = allClasses();

        List<String> top = labels(choices.childrenOf(null));
        assertTrue(top.contains("gamma") && top.contains("delta"), top.toString());
        assertFalse(top.contains("epsilon"), "its parent is in the tree: " + top);
        assertEquals(Arrays.asList("delta", "epsilon"),
                labels(choices.childrenOf(choices.entryFor(gamma.getIRI()))));
    }

    @Test
    void ancestorsAreTheAssertedNamedParentsNearestFirst() {
        OWLClass material = labelledClass(ontology, OBO + "BFO_0000040", "material entity");
        OWLClass part = labelledClass(ontology, OBO + "BFO_0000024", "fiat object part");
        OWLClass slice = labelledClass(ontology, NS + "slice", "pizza slice");
        manager.addAxiom(ontology, factory.getOWLSubClassOfAxiom(part, material));
        manager.addAxiom(ontology, factory.getOWLSubClassOfAxiom(slice, part));
        TermChoices choices = allClasses();

        assertEquals(Arrays.asList(part.getIRI(), material.getIRI()),
                new ArrayList<IRI>(iris(choices.ancestorsOf(choices.onlyMatch("pizza slice")))));
    }

    /** H2 (1.156.0): the terms a note lies on come first when it is made an editorial note. */
    @Test
    void firstOfPutsTheGivenTermsFirst() {
        labelledClass(ontology, NS + "a", "apple");
        OWLClass base = labelledClass(ontology, NS + "b", "pizza base");
        OWLClass crust = labelledClass(ontology, NS + "c", "crust");
        labelledClass(ontology, NS + "d", "dough");

        TermChoices choices = allClasses().firstOf(Arrays.asList(base.getIRI(), crust.getIRI()));

        assertEquals(Arrays.asList("crust", "pizza base", "apple", "dough"),
                labels(choices.filter("")));
        assertEquals(Arrays.asList("pizza base"), labels(choices.filter("base")),
                "a search still ranks by what is typed");
    }

    /**
     * A filter over 50,000 entries looks at each entry once. Counted, not timed (1.160.0, T1):
     * {@link FoldedName#rankedOnThisThread} counts every name ranked; it was under 200 ms.
     */
    @Test
    void fiftyThousandEntriesFilterWithinABudget() {
        Set<OWLAxiom> axioms = new HashSet<OWLAxiom>();
        for (int i = 0; i < 50_000; i++) {
            OWLClass type = factory.getOWLClass(IRI.create(NS + "C" + i));
            axioms.add(factory.getOWLDeclarationAxiom(type));
            axioms.add(factory.getOWLAnnotationAssertionAxiom(factory.getRDFSLabel(),
                    type.getIRI(), factory.getOWLLiteral("x" + i, "en")));
        }
        manager.addAxioms(ontology, axioms);
        TermChoices choices = allClasses();

        long before = FoldedName.rankedOnThisThread();
        List<TermChoices.Entry> found = choices.filter("x123");
        long looked = FoldedName.rankedOnThisThread() - before;

        assertEquals("x123", found.get(0).label());
        assertTrue(looked > 0, "a filter ranks each entry by its FoldedName, which counts it");
        assertTrue(looked <= choices.entries().size(), "one filter looked " + looked
                + " times at the names of " + choices.entries().size() + " entries");
    }
}

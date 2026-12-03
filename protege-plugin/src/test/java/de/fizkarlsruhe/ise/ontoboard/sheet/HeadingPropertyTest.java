package de.fizkarlsruhe.ise.ontoboard.sheet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.robot.TemplateColumns;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.AddImport;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLEntity;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyManager;

/**
 * F3 (1.157.0), N20: a sheet's heading that names its property - by a quoted label, a CURIE or an
 * IRI - is resolved as the build resolves it, among the properties its keyword takes, so that the
 * cases ROBOT passes over without a word can be said.
 */
class HeadingPropertyTest {

    private static final String OBO = "http://purl.obolibrary.org/obo/";
    private static final String EX = "http://example.org/o#";

    private OWLOntology ontology;
    private Map<String, String> prefixes;

    /** "denoted by" from an import; two "has part"; a class and a property both "same name". */
    @BeforeEach
    void anOntologyThatImportsDenotedBy() throws Exception {
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLDataFactory df = manager.getOWLDataFactory();
        OWLOntology imported = manager.createOntology(IRI.create("http://example.org/iao"));
        ontology = manager.createOntology(IRI.create("http://example.org/o"));
        manager.applyChange(new AddImport(ontology,
                df.getOWLImportsDeclaration(IRI.create("http://example.org/iao"))));
        declare(manager, imported, df.getOWLObjectProperty(IRI.create(OBO + "IAO_0000235")),
                "denoted by");
        declare(manager, ontology, df.getOWLObjectProperty(IRI.create(EX + "p1")), "has part");
        declare(manager, ontology, df.getOWLObjectProperty(IRI.create(EX + "p2")), "has part");
        declare(manager, ontology, df.getOWLClass(IRI.create(EX + "SameName")), "same name");
        declare(manager, ontology, df.getOWLObjectProperty(IRI.create(EX + "sameName")),
                "same name");
        declare(manager, ontology, df.getOWLAnnotationProperty(IRI.create(OBO + "IAO_0000115")),
                "definition");
        declare(manager, ontology, df.getOWLObjectProperty(IRI.create(EX + "defines")),
                "definition");
        declare(manager, ontology, df.getOWLAnnotationProperty(IRI.create(EX + "altDefinition")),
                "alternative definition");
        prefixes = new LinkedHashMap<String, String>();
        prefixes.put("ex:", EX);
        prefixes.put("obo:", OBO);
    }

    private static void declare(OWLOntologyManager manager, OWLOntology ontology,
            OWLEntity entity, String label) {
        OWLDataFactory df = manager.getOWLDataFactory();
        manager.addAxiom(ontology, df.getOWLDeclarationAxiom(entity));
        manager.addAxiom(ontology, df.getOWLAnnotationAssertionAxiom(df.getRDFSLabel(),
                entity.getIRI(), df.getOWLLiteral(label)));
    }

    private HeadingProperty resolve(String spec) {
        return resolve(spec, Collections.<String, List<List<String>>>emptyMap());
    }

    private HeadingProperty resolve(String spec, Map<String, List<List<String>>> sheets) {
        TemplateColumns.Column column = TemplateColumns.of(Arrays.asList("ID", "Value"),
                Arrays.asList("ID", spec)).at(2);
        return HeadingProperty.resolve(column, ontology, sheets, prefixes);
    }

    @Test
    void aQuotedLabelResolvesToAnImportsProperty() {
        HeadingProperty property = resolve("I 'denoted by'");

        assertEquals(HeadingProperty.State.RESOLVED, property.state());
        assertEquals(IRI.create(OBO + "IAO_0000235"), property.iri());
        assertNull(property.problem());
    }

    @Test
    void aCurieResolvesWithTheBuildsPrefixes() {
        assertEquals(IRI.create(OBO + "IAO_0000235"), resolve("I obo:IAO_0000235").iri());
        assertEquals(IRI.create(OBO + "IAO_0000235"), resolve("I IAO:0000235").iri(),
                "IAO: is one of ROBOT's own prefixes");
        assertEquals(IRI.create(OBO + "IAO_0000235"),
                resolve("I <" + OBO + "IAO_0000235>").iri());
    }

    @Test
    void aLabelNobodyHasIsUnknown() {
        HeadingProperty property = resolve("I 'denotes nothing'");

        assertEquals(HeadingProperty.State.UNKNOWN, property.state());
        assertTrue(property.silentInTheBuild(), "ROBOT leaves such a column out without a word");
        assertTrue(property.problem().contains("'denotes nothing'"), property.problem());
        assertTrue(property.problem().contains("leaves this column out"), property.problem());
    }

    @Test
    void aLabelTwoPropertiesShareIsShared() {
        HeadingProperty property = resolve("I 'has part'");

        assertEquals(HeadingProperty.State.SHARED, property.state());
        assertEquals(new HashSet<IRI>(Arrays.asList(IRI.create(EX + "p1"),
                IRI.create(EX + "p2"))), new HashSet<IRI>(property.candidates()));
        assertTrue(property.silentInTheBuild(), "ROBOT takes one of them without a word");
        assertTrue(property.problem().contains("ex:p1") && property.problem().contains("ex:p2"),
                property.problem());
    }

    @Test
    void aLabelAClassAlsoHasIsNotShared() {
        HeadingProperty property = resolve("I 'same name'");

        assertEquals(HeadingProperty.State.RESOLVED, property.state());
        assertEquals(IRI.create(EX + "sameName"), property.iri());
    }

    @Test
    void anAnnotationColumnLooksAmongAnnotationProperties() {
        assertEquals(IRI.create(OBO + "IAO_0000115"), resolve("A 'definition'").iri());
        assertEquals(IRI.create(EX + "defines"), resolve("I 'definition'").iri(),
                "an I column looks among object and data properties");
        assertEquals(IRI.create(OBO + "IAO_0000115"), resolve(">A 'definition'").iri());
    }

    @Test
    void aLanguageOrDatatypeAfterTheLabelIsNotPartOfIt() {
        assertEquals(IRI.create(OBO + "IAO_0000115"), resolve("AL 'definition'@en").iri());
        assertEquals(IRI.create(OBO + "IAO_0000115"),
                resolve("AT 'definition'^^xsd:string").iri());
        assertEquals(IRI.create(EX + "altDefinition"),
                resolve("AL 'alternative definition'@en").iri(),
                "a label with a space keeps its language tag after the quote");
    }

    @Test
    void aPropertyRowOfASheetCounts() {
        Map<String, List<List<String>>> sheets = new LinkedHashMap<String, List<List<String>>>();
        sheets.put("properties.tsv", Arrays.asList(
                Arrays.asList("ID", "Label", "Type"),
                Arrays.asList("ID", "LABEL", "TYPE"),
                Arrays.asList("ex:madeBy", "made by", "owl:ObjectProperty")));

        HeadingProperty property = resolve("I 'made by'", sheets);

        assertEquals(HeadingProperty.State.RESOLVED, property.state());
        assertEquals(IRI.create(EX + "madeBy"), property.iri());
    }

    @Test
    void aCurieWithAnUndeclaredPrefixIsUnknown() {
        HeadingProperty property = resolve("I foo:bar");

        assertEquals(HeadingProperty.State.UNKNOWN, property.state());
        assertTrue(property.silentInTheBuild());
        assertTrue(property.problem().contains("foo:"), property.problem());
    }

    @Test
    void aCurieWithAKnownPrefixIsResolvedDeclaredOrNot() {
        HeadingProperty property = resolve("I ex:undeclared");

        assertEquals(HeadingProperty.State.RESOLVED, property.state(),
                "ROBOT builds an assertion with it, declared or not");
        assertEquals(IRI.create(EX + "undeclared"), property.iri());
    }

    @Test
    void anAnnotationKeywordsUnknownLabelIsNotSilent() {
        HeadingProperty property = resolve("A 'nobody has this'");

        assertEquals(HeadingProperty.State.UNKNOWN, property.state());
        assertFalse(property.silentInTheBuild(), "ROBOT reports it on each row");
        assertTrue(property.problem().contains("annotation property"), property.problem());
    }

    @Test
    void aColumnThatTakesNoPropertyIsNone() {
        for (String spec : new String[] {"TI %", "DI %", "LABEL", "TYPE", "SC %", ""}) {
            assertEquals(HeadingProperty.State.NONE, resolve(spec).state(), spec);
        }
    }
}

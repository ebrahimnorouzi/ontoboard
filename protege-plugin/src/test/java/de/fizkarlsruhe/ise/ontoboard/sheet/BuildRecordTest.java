package de.fizkarlsruhe.ise.ontoboard.sheet;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAnnotationProperty;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLDataProperty;
import org.semanticweb.owlapi.model.OWLNamedIndividual;
import org.semanticweb.owlapi.model.OWLObjectProperty;
import org.semanticweb.owlapi.vocab.OWL2Datatype;

/**
 * The record of what each sheet's build added to a graph (E6, 1.156.0): the file beside the graph
 * a later build reads to take away what a sheet no longer says.
 *
 * <p>Building a sheet again only ever added: a label corrected in the sheet gave the individual a
 * second label, the old one kept (guide B, B-S6). Replacing what a sheet built needs to know what
 * it built, axiom for axiom - so the record has to give back exactly the axioms it was given, and
 * it is committed with the project, so the same record must be the same file.
 */
class BuildRecordTest {

    private static final String KG = "https://example.org/pizza/kg/";
    private static final String PIZZA = "https://example.org/pizza/";
    private static final String CITIES = "templates/01_cities.tsv";
    private static final String PIZZERIAS = "templates/02_pizzerias.tsv";

    private final OWLDataFactory factory =
            OWLManager.createOWLOntologyManager().getOWLDataFactory();

    /** What a sheet of pizzerias builds, with every kind of value a sheet writes. */
    private List<OWLAxiom> aSheetsOutput() {
        OWLNamedIndividual berlin = factory.getOWLNamedIndividual(IRI.create(KG + "PB_0000101"));
        OWLNamedIndividual napoli = factory.getOWLNamedIndividual(IRI.create(KG + "PB_0000201"));
        OWLClass city = factory.getOWLClass(IRI.create(PIZZA + "City"));
        OWLClass pizzeria = factory.getOWLClass(IRI.create(PIZZA + "Pizzeria"));
        OWLObjectProperty locatedIn =
                factory.getOWLObjectProperty(IRI.create(PIZZA + "located_in"));
        OWLDataProperty seats = factory.getOWLDataProperty(IRI.create(PIZZA + "seats"));
        OWLDataProperty opened = factory.getOWLDataProperty(IRI.create(PIZZA + "opened"));
        OWLAnnotationProperty definition = factory.getOWLAnnotationProperty(
                IRI.create("http://purl.obolibrary.org/obo/IAO_0000115"));

        List<OWLAxiom> axioms = new ArrayList<OWLAxiom>();
        axioms.add(factory.getOWLDeclarationAxiom(napoli));
        axioms.add(factory.getOWLClassAssertionAxiom(city, berlin));
        // A literal with a language.
        axioms.add(factory.getOWLAnnotationAssertionAxiom(factory.getRDFSLabel(),
                berlin.getIRI(), factory.getOWLLiteral("Berlin", "en")));
        // A plain one, with a quotation mark and a letter beyond ASCII.
        axioms.add(factory.getOWLAnnotationAssertionAxiom(factory.getRDFSLabel(),
                napoli.getIRI(), factory.getOWLLiteral("Pizzeria \"Da Michele\", Köln")));
        // A line break and a backslash, as a definition pasted into a cell may hold them.
        axioms.add(factory.getOWLAnnotationAssertionAxiom(definition, napoli.getIRI(),
                factory.getOWLLiteral("A pizzeria.\nIts ovens are listed in C:\\ovens.")));
        // Literals with a datatype.
        axioms.add(factory.getOWLDataPropertyAssertionAxiom(seats, napoli,
                factory.getOWLLiteral("42", OWL2Datatype.XSD_INTEGER)));
        axioms.add(factory.getOWLDataPropertyAssertionAxiom(opened, napoli,
                factory.getOWLLiteral("1889-06-11",
                        factory.getOWLDatatype(IRI.create(
                                "http://www.w3.org/2001/XMLSchema#date")))));
        axioms.add(factory.getOWLObjectPropertyAssertionAxiom(locatedIn, napoli, berlin));
        // An axiom with annotations of its own, as a sheet's >A column writes them.
        axioms.add(factory.getOWLClassAssertionAxiom(pizzeria, napoli, Collections.singleton(
                factory.getOWLAnnotation(factory.getRDFSComment(),
                        factory.getOWLLiteral("from the 1.0.0 sheet", "en")))));
        // A class expression, as a C column writes one.
        axioms.add(factory.getOWLSubClassOfAxiom(pizzeria,
                factory.getOWLObjectSomeValuesFrom(locatedIn, city)));
        // An annotation whose value is an IRI.
        axioms.add(factory.getOWLAnnotationAssertionAxiom(factory.getRDFSSeeAlso(),
                napoli.getIRI(), IRI.create("https://example.org/napoli")));
        return axioms;
    }

    @Test
    void axiomsRoundTripExactly(@TempDir File folder) throws Exception {
        Set<OWLAxiom> written = new LinkedHashSet<OWLAxiom>(aSheetsOutput());
        BuildRecord record = BuildRecord.read(new File(folder, "none.json"));
        record.setAddedBy(PIZZERIAS, written);
        File file = new File(folder, "pizza-kg.ttl.ontoboard-built.json");
        record.write(file);

        BuildRecord read = BuildRecord.read(file);

        assertTrue(read.exists(), "a record that was written is one that exists");
        assertEquals(Collections.singleton(PIZZERIAS), read.sheets());
        assertEquals(written, read.addedBy(PIZZERIAS));
        // Equal axioms have equal annotations; said once more, as this is what a >A column needs.
        OWLAxiom annotated = null;
        for (OWLAxiom axiom : read.addedBy(PIZZERIAS)) {
            if (axiom.isAnnotated()) {
                annotated = axiom;
            }
        }
        assertTrue(annotated != null && annotated.getAnnotations().size() == 1,
                "the axiom's own annotation came back: " + annotated);
    }

    /**
     * What a build took away is kept too, apart from what the sheets added (the 1.156.0 review):
     * an Undo, or a graph closed unsaved, brings it back into the graph, and the next build must
     * know it was the sheet's.
     */
    @Test
    void whatABuildTookAwayIsReadBackAsWritten(@TempDir File folder) throws Exception {
        List<OWLAxiom> axioms = aSheetsOutput();
        BuildRecord record = BuildRecord.read(new File(folder, "none.json"));
        record.setAddedBy(CITIES, new LinkedHashSet<OWLAxiom>(axioms.subList(0, 2)));
        Set<OWLAxiom> gone = new LinkedHashSet<OWLAxiom>(axioms.subList(2, axioms.size()));
        record.setTakenAwayBy(CITIES, gone);
        File file = new File(folder, "pizza-kg.ttl.ontoboard-built.json");
        record.write(file);

        BuildRecord read = BuildRecord.read(file);

        assertEquals(gone, read.takenAwayBy(CITIES));
        assertEquals(new LinkedHashSet<OWLAxiom>(axioms.subList(0, 2)), read.addedBy(CITIES),
                "what was added stays apart from what was taken away");
        assertTrue(read.sameAs(record) && record.sameAs(read), "the same record");
        BuildRecord without = read.copy();
        without.setTakenAwayBy(CITIES, Collections.<OWLAxiom>emptySet());
        assertTrue(without.takenAwayBy(CITIES).isEmpty());
        assertFalse(without.sameAs(read), "a record that let them go is another record");
        assertEquals(gone, read.takenAwayBy(CITIES), "a copy is changed without the original");
        String text = new String(java.nio.file.Files.readAllBytes(file.toPath()),
                java.nio.charset.StandardCharsets.UTF_8);
        assertTrue(text.contains("\"takenAway\""), text);

        File plain = new File(folder, "plain.json");
        without.write(plain);
        assertFalse(new String(java.nio.file.Files.readAllBytes(plain.toPath()),
                java.nio.charset.StandardCharsets.UTF_8).contains("takenAway"),
                "a record with nothing taken away is written as before");
    }

    @Test
    void aMissingRecordIsEmpty(@TempDir File folder) throws Exception {
        File graph = new File(folder, "pizza-kg.ttl");
        File file = BuildRecord.fileFor(graph);
        assertEquals(new File(folder, "pizza-kg.ttl.ontoboard-built.json"), file,
                "the record is beside the graph, named after it");

        BuildRecord record = BuildRecord.read(file);

        assertFalse(record.exists(), "a graph built before 1.156.0 has no record");
        assertTrue(record.sheets().isEmpty(), record.sheets().toString());
        assertTrue(record.addedBy(CITIES).isEmpty());
        assertFalse(file.exists(), "reading a record writes none");
    }

    @Test
    void theFileIsSortedForGit(@TempDir File folder) throws Exception {
        List<OWLAxiom> axioms = aSheetsOutput();
        List<OWLAxiom> backwards = new ArrayList<OWLAxiom>(axioms);
        Collections.reverse(backwards);
        BuildRecord first = BuildRecord.read(new File(folder, "none.json"));
        first.setAddedBy(CITIES, new LinkedHashSet<OWLAxiom>(axioms.subList(1, 3)));
        first.setAddedBy(PIZZERIAS, new LinkedHashSet<OWLAxiom>(axioms));
        BuildRecord second = BuildRecord.read(new File(folder, "none.json"));
        second.setAddedBy(PIZZERIAS, new LinkedHashSet<OWLAxiom>(backwards));
        second.setAddedBy(CITIES, new LinkedHashSet<OWLAxiom>(
                backwards.subList(backwards.size() - 3, backwards.size() - 1)));
        File one = new File(folder, "one.json");
        File two = new File(folder, "two.json");

        first.write(one);
        second.write(two);

        assertTrue(one.isFile() && two.isFile(), "the records were written");
        byte[] bytes = Files.readAllBytes(one.toPath());
        assertArrayEquals(bytes, Files.readAllBytes(two.toPath()),
                "the same record, put together in another order, is the same file");
        String text = new String(bytes, StandardCharsets.UTF_8);
        assertFalse(text.contains("\r"), "LF on every machine");
        assertTrue(text.endsWith("\n"), "a file that ends its last line");
        assertTrue(text.contains("<http://www.w3.org/2000/01/rdf-schema#label>"),
                "full IRIs: " + text);
        assertFalse(text.contains("rdfs:label"), "no prefixes to resolve: " + text);
        assertTrue(text.contains("Köln"), "letters as they are, not escaped: " + text);

        // Sorted: the sheets by name, each one's axioms as text.
        JsonNode sheets = new ObjectMapper().readTree(bytes).get("sheets");
        List<String> names = new ArrayList<String>();
        for (Iterator<String> each = sheets.fieldNames(); each.hasNext();) {
            names.add(each.next());
        }
        assertEquals(java.util.Arrays.asList(CITIES, PIZZERIAS), names);
        for (String name : names) {
            List<String> lines = new ArrayList<String>();
            for (JsonNode axiom : sheets.get(name)) {
                lines.add(axiom.asText());
            }
            List<String> sorted = new ArrayList<String>(lines);
            Collections.sort(sorted);
            assertEquals(sorted, lines, name);
        }
        // One axiom a line, so that git shows which axioms a build changed.
        int axiomLines = 0;
        for (String line : text.split("\n")) {
            String trimmed = line.trim();
            if (trimmed.startsWith("\"") && !trimmed.contains("\" : ")) {
                axiomLines++;
            }
        }
        assertEquals(2 + axioms.size(), axiomLines, text);
    }

    @Test
    void aRecordThatCannotBeReadSaysSo(@TempDir File folder) throws Exception {
        File file = new File(folder, "pizza-kg.ttl.ontoboard-built.json");
        // What git leaves in a file two branches changed.
        Files.write(file.toPath(), ("{\n<<<<<<< HEAD\n  \"sheets\" : { }\n=======\n"
                + "  \"sheets\" : { }\n>>>>>>> other\n}\n").getBytes(StandardCharsets.UTF_8));

        IOException refused = assertThrows(IOException.class, () -> BuildRecord.read(file));

        assertTrue(refused.getMessage() != null
                && refused.getMessage().contains(file.getName()), "names the file: "
                        + refused.getMessage());
        File axiomsItCannotParse = new File(folder, "other.ttl.ontoboard-built.json");
        Files.write(axiomsItCannotParse.toPath(), ("{\n  \"version\" : 1,\n  \"sheets\" : {\n"
                + "    \"" + CITIES + "\" : [ \"ClassAssertion(<" + PIZZA + "City>\" ]\n  }\n}\n")
                .getBytes(StandardCharsets.UTF_8));
        IOException unparsed = assertThrows(IOException.class,
                () -> BuildRecord.read(axiomsItCannotParse));
        assertTrue(unparsed.getMessage() != null && unparsed.getMessage().contains(CITIES),
                "names the sheet whose axioms could not be read: " + unparsed.getMessage());
    }
}

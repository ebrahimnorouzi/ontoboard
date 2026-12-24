package de.fizkarlsruhe.ise.ontoboard.robot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.e2e.PizzaOntology;
import de.fizkarlsruhe.ise.ontoboard.odk.RecordedProject;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.semanticweb.owlapi.model.OWLOntology;

/** SPARQL over the open ontology, and over an ODK project's own committed checks. */
class SparqlQueryTest {


    /** Every value in one column, across all rows. */
    private static List<String> column(SparqlQuery.Answer answer, String name) {
        int index = answer.getColumns().indexOf(name);
        List<String> values = new ArrayList<String>();
        for (List<String> row : answer.getRows()) {
            values.add(index >= 0 && index < row.size() ? row.get(index) : "");
        }
        return values;
    }

    @Test
    void selectsOverTheOpenOntology() throws Exception {
        SparqlQuery.Answer answer = SparqlQuery.run(PizzaOntology.v2(),
                "PREFIX owl: <http://www.w3.org/2002/07/owl#>\n"
                        + "SELECT ?c WHERE { ?c a owl:Class . FILTER(!isBlank(?c)) }");

        assertEquals(Arrays.asList("c"), answer.getColumns());
        assertTrue(answer.size() > 0, "the pizza has classes");
        assertTrue(column(answer, "c").contains("http://example.org/pizza#VegetarianPizza"),
                column(answer, "c").toString());
    }

    /**
     * The example query must parse and run, because it is what the panel opens with.
     *
     * <p>An example that does not work is worse than an empty box: the first thing a user does is
     * press Run, and the first thing they would learn is that the tool is broken.
     */
    @Test
    void theExampleQueryRuns() throws Exception {
        SparqlQuery.Answer answer = SparqlQuery.run(PizzaOntology.v1(), SparqlQuery.exampleQuery());

        assertEquals(Arrays.asList("class"), answer.getColumns());
    }

    /** A query with a syntax error must say where, not just that something went wrong. */
    @Test
    void abrokenQueryReportsTheParseError() throws Exception {
        RobotException failed = assertThrows(RobotException.class,
                () -> SparqlQuery.run(PizzaOntology.v1(), "SELECT ?x WHERE { ?x a"));

        assertTrue(failed.getMessage().toLowerCase().contains("line")
                        || failed.getMessage().toLowerCase().contains("encountered"),
                "Jena names the line and column; that is the useful part: " + failed.getMessage());
    }

    @Test
    void anEmptyQueryIsRefusedRatherThanRun() throws Exception {
        OWLOntology pizza = PizzaOntology.v1();
        assertThrows(RobotException.class, () -> SparqlQuery.run(pizza, ""));
        assertThrows(RobotException.class, () -> SparqlQuery.run(pizza, "   "));
        assertThrows(RobotException.class, () -> SparqlQuery.run(pizza, null));
        assertThrows(IllegalArgumentException.class,
                () -> SparqlQuery.run(null, SparqlQuery.exampleQuery()));
    }

    /**
     * The checks of a project of the older layout are found and run: the label check
     * OntoBoard 1.135 wrote into every project, and a test written from a question. (When
     * this was written, OntoBoard wrote {@code src/sparql/check_labels.rq} and nothing in
     * the plugin could run the file it had just written.)
     */
    @Test
    void theChecksOfAProjectOfTheOlderLayoutAreFoundAndRun(@TempDir File dir)
            throws Exception {
        File root = new File(dir, "eggboil");
        RecordedProject.of1352(root);

        List<File> checks = SparqlQuery.checksIn(root);
        assertEquals(2, checks.size(), checks.toString());
        assertEquals("check_labels.rq", checks.get(0).getName());
        assertEquals("every_dataset_has_part.rq", checks.get(1).getName());

        List<SparqlQuery.Check> results = SparqlQuery.verify(PizzaOntology.v2(), checks);
        assertEquals(2, results.size());
        for (SparqlQuery.Check result : results) {
            assertEquals(null, result.getFailure(), "each must at least parse and run");
        }
    }

    /**
     * A check "passes" when it returns nothing, and that has to be right way round.
     *
     * <p>ROBOT's verify convention is that the rows a query returns <em>are</em> the violations,
     * which is why {@code robot verify} exits non-zero when a query finds something.
     */
    @Test
    void aCheckPassesWhenItReturnsNothingAndFailsWhenItReturnsRows(@TempDir File dir)
            throws Exception {
        File findsNothing = new File(dir, "finds-nothing.rq");
        Files.write(findsNothing.toPath(),
                ("PREFIX owl: <http://www.w3.org/2002/07/owl#>\n"
                        + "SELECT ?c WHERE { ?c a owl:NoSuchThingAtAll }")
                        .getBytes(StandardCharsets.UTF_8));
        File findsEverything = new File(dir, "finds-everything.rq");
        Files.write(findsEverything.toPath(),
                ("PREFIX owl: <http://www.w3.org/2002/07/owl#>\n"
                        + "SELECT ?c WHERE { ?c a owl:Class . FILTER(!isBlank(?c)) }")
                        .getBytes(StandardCharsets.UTF_8));

        List<SparqlQuery.Check> checks = SparqlQuery.verify(PizzaOntology.v2(),
                Arrays.asList(findsEverything, findsNothing));

        // Sorted by nothing here - verify keeps the order it was given.
        assertEquals("finds-everything.rq", checks.get(0).getName());
        assertFalse(checks.get(0).isPassed(), "a query that returns rows has found violations");
        assertTrue(checks.get(0).getViolations() > 0);

        assertTrue(checks.get(1).isPassed(), "a query that returns nothing has found nothing");
        assertEquals(0, checks.get(1).getViolations());
    }

    /** One unparseable check must not cost the others their result. */
    @Test
    void onebrokenCheckDoesNotStopTheRest(@TempDir File dir) throws Exception {
        File broken = new File(dir, "a-broken.rq");
        Files.write(broken.toPath(), "SELECT ?x WHERE { ?x a".getBytes(StandardCharsets.UTF_8));
        File fine = new File(dir, "b-fine.rq");
        Files.write(fine.toPath(),
                ("PREFIX owl: <http://www.w3.org/2002/07/owl#>\n"
                        + "SELECT ?c WHERE { ?c a owl:NoSuchThingAtAll }")
                        .getBytes(StandardCharsets.UTF_8));

        List<SparqlQuery.Check> checks = SparqlQuery.verify(PizzaOntology.v1(),
                Arrays.asList(broken, fine));

        assertEquals(2, checks.size());
        assertFalse(checks.get(0).getFailure() == null, "the broken one must report why");
        assertFalse(checks.get(0).isPassed(),
                "a check that could not run has not passed, whatever else it did");
        assertTrue(checks.get(1).isPassed(), "the other one still ran");
    }

    /** Imported axioms are queryable, because that is what the release will contain. */
    @Test
    void theImportsClosureIsQueryable() throws Exception {
        OWLOntology withImport = PizzaOntology.v4("https://orcid.org/0000-0002-1825-0097",
                "2026-09-23");

        SparqlQuery.Answer answer = SparqlQuery.run(withImport,
                "PREFIX owl: <http://www.w3.org/2002/07/owl#>\n"
                        + "SELECT ?c WHERE { ?c a owl:Class . FILTER(!isBlank(?c)) }");

        assertTrue(answer.size() > 0);
    }

    /**
     * ODK asks its own checks of the edit file with its imports taken out. Asked that way
     * here, a query sees what the ontology says itself and nothing of what it imports -
     * so that the dialog's answer is the one ODK's test will give.
     */
    @Test
    void askedOfTheOntologyAloneAQueryDoesNotSeeTheImports(@TempDir File dir)
            throws Exception {
        org.semanticweb.owlapi.model.OWLOntologyManager manager =
                org.semanticweb.owlapi.apibinding.OWLManager.createOWLOntologyManager();
        org.semanticweb.owlapi.model.OWLDataFactory factory = manager.getOWLDataFactory();
        org.semanticweb.owlapi.model.IRI a =
                org.semanticweb.owlapi.model.IRI.create("https://example.org/A");
        OWLOntology imported = manager.createOntology(
                org.semanticweb.owlapi.model.IRI.create("https://example.org/imported.owl"));
        manager.addAxiom(imported, factory.getOWLAnnotationAssertionAxiom(
                factory.getRDFSLabel(), a, factory.getOWLLiteral("a")));
        OWLOntology own = manager.createOntology(
                org.semanticweb.owlapi.model.IRI.create("https://example.org/own.owl"));
        manager.applyChange(new org.semanticweb.owlapi.model.AddImport(own,
                factory.getOWLImportsDeclaration(org.semanticweb.owlapi.model.IRI.create(
                        "https://example.org/imported.owl"))));
        manager.addAxiom(own, factory.getOWLSubClassOfAxiom(factory.getOWLClass(
                org.semanticweb.owlapi.model.IRI.create("https://example.org/B")),
                factory.getOWLClass(a)));
        String labelled = "PREFIX rdfs: <http://www.w3.org/2000/01/rdf-schema#>\n"
                + "SELECT ?x WHERE { ?x rdfs:label \"a\" }";

        assertEquals(1, SparqlQuery.run(own, labelled).size(), "with its imports");
        assertEquals(0, SparqlQuery.runAlone(own, labelled).size(), "by itself");
        assertEquals(1, SparqlQuery.runAlone(own, "PREFIX rdfs: "
                + "<http://www.w3.org/2000/01/rdf-schema#>\nSELECT ?x WHERE { ?x "
                + "rdfs:subClassOf <https://example.org/A> }").size(),
                "what it says itself is there");
        assertEquals(0, SparqlQuery.runAlone(own, "PREFIX owl: "
                + "<http://www.w3.org/2002/07/owl#>\nSELECT ?x WHERE { ?o owl:imports ?x }")
                .size(), "ODK takes the import declarations out as well");

        File check = new File(dir, "labelled-violation.sparql");
        java.nio.file.Files.write(check.toPath(),
                labelled.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertTrue(SparqlQuery.verifyAlone(own, java.util.Collections.singletonList(check))
                .get(0).isPassed());
        assertFalse(SparqlQuery.verify(own, java.util.Collections.singletonList(check))
                .get(0).isPassed());
    }

    @Test
    void noChecksDirectoryIsEmptyRatherThanAFailure(@TempDir File dir) {
        assertTrue(SparqlQuery.checksIn(dir).isEmpty());
        assertTrue(SparqlQuery.checksIn(null).isEmpty());
        assertTrue(SparqlQuery.verify(null, new ArrayList<File>()).isEmpty());
    }

    /** Newline and tab as characters, so no escape has to survive a shell on the way here. */
    private static final String NL = String.valueOf((char) 10);
    private static final String TAB = String.valueOf((char) 9);

    /**
     * Results write as TSV, which is what ODK's custom_reports target produces.
     *
     * <p>That target is {@code robot query -f tsv -s <query>.sparql <report>.tsv} for each export a
     * project configures, and the file is the point - something a spreadsheet opens, or a script
     * diffs between releases.
     */
    @Test
    void resultsWriteAsTsvWithAHeaderRow(@TempDir File dir) throws Exception {
        SparqlQuery.Answer answer = SparqlQuery.run(PizzaOntology.v2(),
                "PREFIX owl: <http://www.w3.org/2002/07/owl#>" + NL
                        + "SELECT ?c WHERE { ?c a owl:Class . FILTER(!isBlank(?c)) }");
        File tsv = new File(dir, "classes.tsv");

        SparqlQuery.writeTsv(answer, tsv);

        String text = new String(Files.readAllBytes(tsv.toPath()), StandardCharsets.UTF_8);
        String[] lines = text.split(NL);
        assertEquals("c", lines[0], "the first line must be the header");
        assertEquals(answer.size() + 1, lines.length, "one line per row, plus the header");
        assertTrue(text.contains("http://example.org/pizza#"), text.substring(0, 120));
    }

    /**
     * A tab or newline inside a value becomes a space.
     *
     * <p>A TSV whose cells contain tabs is not a TSV: a definition with a newline in it would
     * silently shift every following column, and the file would look correct until somebody
     * counted.
     */
    @Test
    void tabsAndNewlinesInValuesDoNotBreakTheColumns(@TempDir File dir) throws Exception {
        org.semanticweb.owlapi.model.OWLOntologyManager manager =
                org.semanticweb.owlapi.apibinding.OWLManager.createOWLOntologyManager();
        OWLOntology awkward = manager.createOntology(
                org.semanticweb.owlapi.model.IRI.create("http://example.org/odd"));
        org.semanticweb.owlapi.model.OWLDataFactory factory = manager.getOWLDataFactory();
        org.semanticweb.owlapi.model.OWLClass thing = factory.getOWLClass(
                org.semanticweb.owlapi.model.IRI.create("http://example.org/odd#Thing"));
        manager.addAxiom(awkward, factory.getOWLDeclarationAxiom(thing));
        manager.addAxiom(awkward, factory.getOWLAnnotationAssertionAxiom(factory.getRDFSLabel(),
                thing.getIRI(), factory.getOWLLiteral("has" + TAB + "a tab and" + NL + "a line")));

        SparqlQuery.Answer answer = SparqlQuery.run(awkward,
                "PREFIX rdfs: <http://www.w3.org/2000/01/rdf-schema#>" + NL
                        + "SELECT ?c ?l WHERE { ?c rdfs:label ?l }");
        File tsv = new File(dir, "odd.tsv");
        SparqlQuery.writeTsv(answer, tsv);

        String text = new String(Files.readAllBytes(tsv.toPath()), StandardCharsets.UTF_8);
        for (String line : text.split(NL)) {
            assertEquals(2, line.split(TAB, -1).length,
                    "every line must have exactly two columns: " + line);
        }
    }

    @Test
    void writingNeedsBothAnAnswerAndAFile(@TempDir File dir) throws Exception {
        SparqlQuery.Answer answer =
                SparqlQuery.run(PizzaOntology.v1(), SparqlQuery.exampleQuery());

        assertThrows(IllegalArgumentException.class, () -> SparqlQuery.writeTsv(answer, null));
        assertThrows(IllegalArgumentException.class,
                () -> SparqlQuery.writeTsv(null, new File(dir, "x.tsv")));
    }

    /**
     * E5 (1.156.0): SPARQL asked what is asserted only, so a question a reasoner answers - an
     * individual of a subclass of C, asked as {@code ?x a C} - found nothing. Over the reasoned
     * copy it is found, and the ontology itself is left as it was.
     */
    @Test
    void anIndividualOfASubclassIsFoundOnlyWhenReasoned() throws Exception {
        org.semanticweb.owlapi.model.OWLOntologyManager manager =
                org.semanticweb.owlapi.apibinding.OWLManager.createOWLOntologyManager();
        org.semanticweb.owlapi.model.OWLDataFactory factory = manager.getOWLDataFactory();
        org.semanticweb.owlapi.model.OWLOntology egg = manager.createOntology(
                org.semanticweb.owlapi.model.IRI.create("https://example.org/egg.owl"));
        org.semanticweb.owlapi.model.OWLClass boiled = factory.getOWLClass(
                org.semanticweb.owlapi.model.IRI.create("https://example.org/egg#BoiledEgg"));
        org.semanticweb.owlapi.model.OWLClass food = factory.getOWLClass(
                org.semanticweb.owlapi.model.IRI.create("https://example.org/egg#Food"));
        org.semanticweb.owlapi.model.OWLNamedIndividual breakfast = factory.getOWLNamedIndividual(
                org.semanticweb.owlapi.model.IRI.create("https://example.org/egg#breakfast"));
        manager.addAxiom(egg, factory.getOWLSubClassOfAxiom(boiled, food));
        manager.addAxiom(egg, factory.getOWLClassAssertionAxiom(boiled, breakfast));
        String query = "SELECT ?x WHERE { ?x a <https://example.org/egg#Food> }";

        assertEquals(0, SparqlQuery.run(egg, query).size(), "asserted: nothing is food");

        org.semanticweb.owlapi.model.OWLOntology reasoned = SparqlQuery.reasonedCopy(egg,
                new org.semanticweb.HermiT.ReasonerFactory());
        SparqlQuery.Answer answer = SparqlQuery.run(reasoned, query);

        assertEquals(Arrays.asList("https://example.org/egg#breakfast"), column(answer, "x"));
        assertEquals(2, egg.getAxiomCount(), "the ontology itself is as it was");
    }

    private static boolean elsewhere(String sparql) {
        return SparqlQuery.asksAnotherEndpoint(org.apache.jena.query.QueryFactory.create(sparql));
    }

    /**
     * SERVICE is found wherever a query asks it - in a sub-query, in FILTER EXISTS, SILENT or by
     * a variable - and only there: a comment, a literal or a variable named so is none (1.160.0,
     * M29).
     */
    @Test
    void anotherEndpointIsFoundWhereverItIsAsked() {
        String endpoint = "<http://127.0.0.1:9/sparql>";
        org.junit.jupiter.api.Assertions.assertAll(
                () -> assertTrue(elsewhere("SELECT ?t WHERE { SERVICE " + endpoint
                        + " { ?t a ?k } }"), "plain"),
                () -> assertTrue(elsewhere("SELECT ?t WHERE { { SELECT ?t WHERE { SERVICE SILENT "
                        + endpoint + " { ?t a ?k } } } }"), "in a sub-query, SILENT"),
                () -> assertTrue(elsewhere("SELECT ?t WHERE { ?t a ?k FILTER EXISTS { service "
                        + endpoint + " { ?t ?p ?o } } }"), "in FILTER EXISTS, lower case"),
                () -> assertTrue(elsewhere("SELECT ?t WHERE { BIND(" + endpoint + " AS ?e)"
                        + " SERVICE ?e { ?t a ?k } }"), "by a variable"),
                () -> assertFalse(elsewhere("# SERVICE " + endpoint + "\nSELECT ?t WHERE"
                        + " { ?t a ?k }"), "a comment"),
                () -> assertFalse(elsewhere("SELECT ?t WHERE { ?t <http://x/note>"
                        + " \"SERVICE <http://x/y> asked\" }"), "a literal"),
                () -> assertFalse(elsewhere("SELECT ?SERVICE WHERE { ?SERVICE a ?k }"),
                        "a variable named so"));
    }

    /**
     * SERVICE is found however the query is written (the final review's finding 9): under a
     * prefix that fits its IRI, after a prefix that is not ASCII, between two IRIs that hold an
     * apostrophe - and in every place an EXISTS can be.
     */
    @Test
    void anotherEndpointIsFoundHoweverTheQueryIsWritten() {
        String endpoint = "<http://127.0.0.1:9/sparql>";
        String prefix = "PREFIX : <http://127.0.0.1:9/>\n";
        org.junit.jupiter.api.Assertions.assertAll(
                () -> assertTrue(elsewhere(prefix + "SELECT ?t WHERE { SERVICE :sparql"
                        + " { ?t a ?k } }"), "a prefixed name"),
                () -> assertTrue(elsewhere(prefix + "SELECT ?t WHERE { SERVICE " + endpoint
                        + " { ?t a ?k } }"), "in full, where a prefix fits"),
                () -> assertTrue(elsewhere("PREFIX \u00e9: <http://127.0.0.1:9/>\nSELECT ?t WHERE"
                        + " { SERVICE \u00e9:sparql { ?t a ?k } }"), "a prefix that is not ASCII"),
                () -> assertTrue(elsewhere("SELECT ?t WHERE { ?t <http://x/a'b> ?o . SERVICE "
                        + endpoint + " { ?t a ?k } ?t <http://x/c'd> ?p }"),
                        "between two IRIs with an apostrophe"),
                () -> assertTrue(elsewhere("SELECT ?t ?e WHERE { ?t a ?k BIND(EXISTS { SERVICE "
                        + endpoint + " { ?t ?p ?o } } AS ?e) }"), "in BIND"),
                () -> assertTrue(elsewhere("SELECT ?t (NOT EXISTS { SERVICE " + endpoint
                        + " { ?t ?p ?o } } AS ?e) WHERE { ?t a ?k }"), "in what is selected"),
                () -> assertTrue(elsewhere("SELECT ?t WHERE { ?t a ?k OPTIONAL { ?t ?p ?o"
                        + " FILTER EXISTS { SERVICE " + endpoint + " { ?o ?q ?r } } } }"),
                        "in OPTIONAL's filter"),
                () -> assertTrue(elsewhere("SELECT ?t WHERE { ?t a ?k } ORDER BY (EXISTS"
                        + " { SERVICE " + endpoint + " { ?t ?p ?o } })"), "in ORDER BY"),
                () -> assertTrue(elsewhere("SELECT ?k (COUNT(?t) AS ?n) WHERE { ?t a ?k }"
                        + " GROUP BY ?k HAVING (EXISTS { SERVICE " + endpoint
                        + " { ?k ?p ?o } })"), "in HAVING"),
                () -> assertTrue(elsewhere("SELECT ?e (COUNT(?t) AS ?n) WHERE { ?t a ?k }"
                        + " GROUP BY (EXISTS { SERVICE " + endpoint + " { ?t ?p ?o } } AS ?e)"),
                        "in GROUP BY"),
                () -> assertTrue(elsewhere("SELECT ?t WHERE { ?t a ?k MINUS { SERVICE " + endpoint
                        + " { ?t ?p ?o } } }"), "in MINUS"),
                () -> assertTrue(elsewhere("SELECT ?t WHERE { { ?t a ?k } UNION { GRAPH ?g"
                        + " { SERVICE " + endpoint + " { ?t ?p ?o } } } }"), "in UNION, in GRAPH"),
                () -> assertFalse(elsewhere("SELECT ?t WHERE { ?t <http://x/a'b> ?o ."
                        + " ?t <http://x/c'd> ?p }"), "two IRIs with an apostrophe, no SERVICE"),
                () -> assertFalse(elsewhere(prefix + "SELECT ?t WHERE { ?t :service ?o }"),
                        "a term named service"));
    }
}

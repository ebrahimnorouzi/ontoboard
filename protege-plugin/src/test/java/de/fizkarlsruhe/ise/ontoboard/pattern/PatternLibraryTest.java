package de.fizkarlsruhe.ise.ontoboard.pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.semanticweb.owlapi.model.IRI;

/**
 * Reading the bundled pattern library, and what it says about each pattern.
 *
 * <p>These run against the real 123 patterns rather than fixtures, because the thing worth
 * guarding is a claim about them - that the counts shown are the file's own, that the
 * duplicates are flagged, that nothing in the index is missing from the jar.
 */
class PatternLibraryTest {

    /** The library loads, and is the size the directory is. */
    @Test
    void theLibraryLoads() {
        PatternLibrary.forget();
        List<DesignPattern> all = PatternLibrary.all();

        assertEquals(162, all.size(), "the bundled collection");
        assertNotNull(PatternLibrary.find("componency"));
        assertNull(PatternLibrary.find("no-such-pattern"));
    }

    /**
     * The counts come from the file, not from the metadata that ships beside it.
     *
     * <p>The reason the index carries no counts. {@code affordance} declares two classes in its
     * metadata and has seven - eight in its signature, one of them owl:Nothing;
     * {@code vesselspecies} declares zero and has four - five, one of them owl:Thing.
     */
    @Test
    void theCountsAreTheFilesOwn() throws Exception {
        PatternLibrary.Contents affordance =
                PatternLibrary.contentsOf(PatternLibrary.find("affordance"));
        assertEquals(7, affordance.getClasses().size(),
                "metadata.json says 2; the ontology is what counts");

        PatternLibrary.Contents vessel =
                PatternLibrary.contentsOf(PatternLibrary.find("vesselspecies"));
        assertEquals(4, vessel.getClasses().size(), "metadata.json says 0");
    }

    /** Terms are classes then properties, and that is what would be imported. */
    @Test
    void theTermsAreTheSignature() throws Exception {
        PatternLibrary.Contents contents =
                PatternLibrary.contentsOf(PatternLibrary.find("componency"));

        assertEquals(contents.getClasses().size() + contents.getProperties().size(),
                contents.getTerms().size());
        assertFalse(contents.getTerms().isEmpty());
        for (IRI term : contents.getTerms()) {
            assertNotNull(term);
        }
    }

    /**
     * A pattern's own imports are reported, not resolved.
     *
     * <p>101 of the 123 declare them. Resolving them would make opening a pattern depend on
     * thirteen websites and would pull DUL in behind the ones that import it.
     */
    @Test
    void importsAreReportedRatherThanFollowed() throws Exception {
        PatternLibrary.Contents contents =
                PatternLibrary.contentsOf(PatternLibrary.find("componency"));

        assertFalse(contents.getImports().isEmpty(), "componency imports the annotation schema");
        // Nothing from the imported ontology leaked into the signature: the counts are small
        // and local, not the hundreds an upper ontology would add.
        assertTrue(contents.getClasses().size() < 20,
                "an import was followed: " + contents.describe());
    }

    /** Every pattern in the index opens. */
    @Test
    void allOfThemParse() throws Exception {
        List<String> broken = new ArrayList<String>();
        int classes = 0;
        for (DesignPattern pattern : PatternLibrary.all()) {
            try {
                classes += PatternLibrary.contentsOf(pattern).getClasses().size();
            } catch (IOException unreadable) {
                broken.add(pattern.getId() + ": " + unreadable.getMessage());
            }
        }
        assertEquals("[]", broken.toString());
        // 1,556, up from 1,391 before 1.121.0. Forty-one patterns had domains, ranges and
        // relations restored from the ontologies they were harvested from, and a restored
        // axiom brings the classes it names into the signature. Against that, thirteen
        // owl-api error placeholders were removed from three patterns. Only regenerating or
        // correcting the library should move this number.
        //
        // 1,556 until 1.128.0, when contentops was removed - it was never a pattern, but the
        // text of the ODP wiki's INDEX page with the SAN ontology attached by mistake, and the
        // 36 classes it contributed were actuation-actuator-effect's counted a second time.
        //
        // 1,520 until 1.129.0, when OWL's built-in classes stopped being counted: owl:Thing in 47
        // patterns and owl:Nothing in affordance, a term of none of them. No pattern changed.
        //
        // 1,472 until 1.135.1, when pmdco-scalar-value-specification got back the two classes
        // between datum label and continuant that its extraction had left out.
        assertEquals(1474, classes, "the measured total across the collection");
    }

    /**
     * A pattern whose import is an absolute path opens from the bundle.
     *
     * <p>The two airline patterns declare {@code owl:imports file:/schemas/cpannotationschema
     * .owl}. Read from a file that fails as an unreachable import and is silenced; read from a
     * bare stream it becomes {@code urn:absolute:/schemas/...}, for which no factory exists, and
     * that exception is not a missing import so nothing silences it. In the plugin they are
     * always read from a stream, so without a document IRI these two are the only patterns in
     * the library that will not open - and only in the shipped jar, never in a test that reads
     * the directory.
     */
    @Test
    void aPatternWithAnAbsoluteImportStillOpens() throws Exception {
        PatternLibrary.Contents contents =
                PatternLibrary.contentsOf(PatternLibrary.find("airline"));

        // Two, where it was eight: six of those were http://org.semanticweb.owlapi/error#
        // placeholders, which the OWL API substitutes for something it cannot read and then
        // serialises as if they were real - here as six superclasses of dbpedia:Airline.
        // They were removed in 1.121.0, and the pattern's own metadata.json always said two.
        assertEquals(2, contents.getClasses().size());
        assertFalse(contents.getImports().isEmpty(), "the import is still reported");
        assertTrue(PatternLibrary.baseFor(PatternLibrary.find("airline")).toString()
                .startsWith("file:/"), "the base has to be a scheme with a factory");
    }

    /**
     * owl:Thing is no term of a pattern, though most of the ones that say "only Thing" have it in
     * their signature.
     *
     * <p>Seen in a Mac smoke: importing Componency framed "2 terms", Object and owl:Thing, with
     * two edges' labels drawn over the second; importing Price then reported owl:Thing as the one
     * term "already on the board". Neither pattern defines owl:Thing.
     */
    @Test
    void owlThingIsNoTermOfAPattern() throws Exception {
        IRI thing = IRI.create("http://www.w3.org/2002/07/owl#Thing");
        PatternLibrary.Contents componency =
                PatternLibrary.contentsOf(PatternLibrary.find("componency"));
        assertFalse(componency.getTerms().contains(thing), componency.getTerms().toString());
        assertEquals("[http://www.ontologydesignpatterns.org/cp/owl/componency.owl#Object]",
                componency.getTerms().subList(0, componency.getClasses().size()).toString());

        List<String> withBuiltIns = new ArrayList<String>();
        for (DesignPattern pattern : PatternLibrary.all()) {
            for (IRI term : PatternLibrary.contentsOf(pattern).getTerms()) {
                if (term.toString().startsWith("http://www.w3.org/2002/07/owl#")) {
                    withBuiltIns.add(pattern.getId() + " " + term);
                }
            }
        }
        assertEquals("[]", withBuiltIns.toString());
    }

    // ---------- grouping, which is what was asked for ----------

    /** Grouped by publisher, which is the division that carries information. */
    @Test
    void theyGroupByPublisher() {
        Map<String, List<DesignPattern>> groups = PatternLibrary.byPublisher();

        assertEquals(20, groups.size(),
                "the hosts behind the ODP portal, the three pattern pages harvested in 1.87.0, "
                        + "basic-formal-ontology.org for the four extracted in 1.96.0, and since "
                        + "1.157.0 (N50) the projects behind w3id.org and purl.org by name");
        assertTrue(groups.containsKey("ontologydesignpatterns.org"));
        // The airline patterns' was "unknown" until 1.135.1 gave them back their IRI.
        assertFalse(groups.containsKey(PatternIndex.UNKNOWN_PUBLISHER));
        int total = 0;
        for (List<DesignPattern> group : groups.values()) {
            total += group.size();
        }
        assertEquals(162, total, "every pattern lands in exactly one group");
    }

    /** And by category, for the other way people look. */
    @Test
    void theyGroupByCategory() {
        Map<String, List<DesignPattern>> groups = PatternLibrary.byCategory();

        assertTrue(groups.containsKey("structural"));
        int total = 0;
        for (List<DesignPattern> group : groups.values()) {
            total += group.size();
        }
        assertEquals(162, total);
    }

    /** Ten patterns are another one under a second name, and say so. */
    @Test
    void duplicatesAreFlagged() {
        int duplicates = 0;
        for (DesignPattern pattern : PatternLibrary.all()) {
            if (pattern.isDuplicate()) {
                duplicates++;
                assertNotNull(PatternLibrary.find(pattern.getSameAs()),
                        pattern.getId() + " points at " + pattern.getSameAs()
                                + ", which is not in the library");
                assertFalse(PatternLibrary.find(pattern.getSameAs()).isDuplicate(),
                        "a duplicate must not point at another duplicate");
            }
        }
        // Nine since contentops was removed in 1.128.0; it was the tenth, pointing at
        // actuation-actuator-effect, whose ontology file it had been given by mistake. Ten again
        // in 1.135.1: with its IRI given back, Airline.owl is the same submission as Airline.
        assertEquals(10, duplicates);
        assertEquals("agent-role", PatternLibrary.find("agentrole").getSameAs());
        assertEquals("airline", PatternLibrary.find("airline-owl").getSameAs());
    }

    // ---------- search ----------

    /** Every word has to match, so a second word narrows. */
    @Test
    void searchNarrowsWithEachWord() {
        int justTime = PatternLibrary.matching("time").size();
        int timeAndPart = PatternLibrary.matching("time part").size();

        assertTrue(justTime > 0);
        assertTrue(timeAndPart < justTime, justTime + " then " + timeAndPart);
        assertEquals(162, PatternLibrary.matching("").size());
        assertEquals(162, PatternLibrary.matching(null).size());
    }

    /** Case does not matter, and the id is searched as well as the name. */
    @Test
    void searchIsForgiving() {
        assertFalse(PatternLibrary.matching("COMPONENCY").isEmpty());
        assertFalse(PatternLibrary.matching("agentrole").isEmpty());
    }

    // ---------- copying one out ----------

    /** A pattern can be written to disk, which is how ROBOT gets a file IRI for it. */
    @Test
    void aPatternCanBeCopiedOut(@TempDir File root) throws Exception {
        File mirror = new File(root, "mirror");

        File copied = PatternLibrary.copyTo(PatternLibrary.find("componency"), mirror);

        assertTrue(copied.isFile());
        assertEquals("componency.owl", copied.getName());
        assertTrue(copied.length() > 0);
        assertTrue(mirror.isDirectory(), "the directory is created rather than required");
    }

    /** Asking for something not in the build fails with the path, not with a null. */
    @Test
    void aMissingPatternSaysWhichOne() {
        DesignPattern invented = PatternIndexTestSupport.patternNamed("not-shipped");

        IOException failure = assertThrows(IOException.class,
                () -> PatternLibrary.contentsOf(invented));
        assertTrue(failure.getMessage().contains("not-shipped"), failure.getMessage());
    }

    /**
     * A pattern is findable by the QUESTION it answers, not only by its name.
     *
     * <p>The competency questions are the one field written in the words somebody actually
     * arrives with. "who works for which organization" is almost verbatim what actingfor's
     * coversRequirements says, and before the questions were searched the library could not be
     * searched by the thing it exists to answer: the query matched nothing, while the pattern
     * that answers it sat in the list under a name nobody would guess.
     */
    @Test
    void aPatternIsFoundByTheQuestionItAnswers() {
        List<DesignPattern> byQuestion = PatternLibrary.matching("working for which organization");

        assertFalse(byQuestion.isEmpty(),
                "the question actingfor answers should find actingfor");
        boolean found = false;
        for (DesignPattern pattern : byQuestion) {
            found = found || "actingfor".equals(pattern.getId());
        }
        assertTrue(found, "expected actingfor among " + byQuestion);

        // And the words still have to ALL appear: a query is a filter, not a suggestion.
        assertTrue(PatternLibrary.matching("organization aardvark").isEmpty(),
                "every word must match, so an absent one finds nothing");
    }

    /**
     * D17 (1.156.0): reading a pattern asks no website for its imports. A probe of the first New
     * subclass... found the board's first arrangement, on the Swing thread, connecting to a
     * pattern's imported ontology: {@code load} said it did not chase imports over the network,
     * but SILENT only keeps a failed import quiet - the OWL API still asks for every one.
     */
    @Test
    void readingAPatternAsksNoWebsiteForItsImports(@TempDir File root) throws Exception {
        try (ImportServer server = new ImportServer()) {
            File file = server.patternImportingIt(root);
            DesignPattern own = new DesignPattern("own", "Own", "yours", "me", "", "", "", "",
                    "", "", file);

            PatternLibrary.Contents contents = PatternLibrary.contentsOf(own);

            assertEquals(0, server.asked.get(), "no request for the import");
            assertEquals(1, contents.getClasses().size(), "the pattern's own class");
            assertEquals(java.util.Arrays.asList(IRI.create(server.url())),
                    contents.getImports(), "and the import is still reported");
        }
    }

    /**
     * The same for a pattern of the person's own as the library lists it: {@code PatternIndex}
     * read it with SILENT alone too, under the same comment, "Not over the network".
     */
    @Test
    void listingAPatternOfOnesOwnAsksNoWebsiteForItsImports(@TempDir File root)
            throws Exception {
        try (ImportServer server = new ImportServer()) {
            File file = server.patternImportingIt(root);

            org.semanticweb.owlapi.model.OWLOntology read = PatternIndex.load(file);

            assertEquals(0, server.asked.get(), "no request for the import");
            assertEquals(1, read.getClassesInSignature().size(), "the pattern's own class");
        }
    }

    /** A website on this machine that counts the requests for the ontology it serves. */
    private static final class ImportServer implements AutoCloseable {
        final java.util.concurrent.atomic.AtomicInteger asked =
                new java.util.concurrent.atomic.AtomicInteger();
        private final com.sun.net.httpserver.HttpServer server;

        ImportServer() throws IOException {
            server = com.sun.net.httpserver.HttpServer.create(
                    new java.net.InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/", exchange -> {
                asked.incrementAndGet();
                byte[] body = ("Prefix(:=<http://example.org/imported#>)\n"
                        + "Ontology(<http://example.org/imported>\n"
                        + "Declaration(Class(:Elsewhere)))\n")
                        .getBytes(java.nio.charset.StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
                exchange.close();
            });
            server.start();
        }

        String url() {
            return "http://127.0.0.1:" + server.getAddress().getPort() + "/imported.owl";
        }

        /** A pattern of one class that imports what this website serves. */
        File patternImportingIt(File root) throws IOException {
            File file = new File(root, "own.owl");
            java.nio.file.Files.write(file.toPath(), ("Prefix(:=<http://example.org/own#>)\n"
                    + "Ontology(<http://example.org/own>\n"
                    + "Import(<" + url() + ">)\n"
                    + "Declaration(Class(:Part)))\n")
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return file;
        }

        @Override
        public void close() {
            server.stop(0);
        }
    }
}

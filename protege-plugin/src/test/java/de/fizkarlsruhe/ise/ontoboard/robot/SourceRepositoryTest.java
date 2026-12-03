package de.fizkarlsruhe.ise.ontoboard.robot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyManager;

/**
 * I1 (1.157.0): "is it possible to get the github repo https://w3id.org/pmd/co for instance for
 * this iri". A source's repository, by GitHub's and GitLab's conventions for the address read, then
 * by what the ontology says of itself, and only then by w3id's own rules - said as what they are.
 */
class SourceRepositoryTest {

    /** GitHub Pages: <owner>.github.io/<repo>/ is github.com/<owner>/<repo>. */
    @Test
    void pagesNameTheirRepository() {
        SourceRepository found = SourceRepository.of("https://w3id.org/pmd/co",
                "https://materialdigital.github.io/core-ontology/ontology.ttl", null);

        assertEquals("https://github.com/materialdigital/core-ontology", found.address());
        assertEquals(SourceRepository.Basis.PAGES, found.basis());
        assertEquals("github.com/materialdigital/core-ontology", found.describe());
    }

    /** A file at the root of an owner's own Pages site is in <owner>/<owner>.github.io. */
    @Test
    void anOwnersPagesSite() {
        assertEquals("https://github.com/owner/owner.github.io", SourceRepository.of(
                "https://owner.github.io/x.ttl", null, null).address());
    }

    /** A file's own address on GitHub or GitLab names its repository outright. */
    @Test
    void rawAndBlobAddresses() {
        assertEquals("https://github.com/o/r", SourceRepository.of(
                "https://raw.githubusercontent.com/o/r/main/src/r.owl", null, null).address());
        assertEquals("https://github.com/o/r", SourceRepository.of(
                "https://github.com/o/r/blob/v1.0/r.ttl", null, null).address());
        assertEquals("https://github.com/o/r", SourceRepository.of(
                "https://github.com/o/r/raw/main/r.ttl", null, null).address());
        assertEquals("https://gitlab.com/group/sub/project", SourceRepository.of(
                "https://gitlab.com/group/sub/project/-/raw/main/p.owl", null, null).address());
        assertEquals(SourceRepository.Basis.FILE_ADDRESS, SourceRepository.of(
                "https://raw.githubusercontent.com/o/r/main/src/r.owl", null, null).basis());
    }

    /** Without an address rule, what the ontology says of itself; a homepage is no repository. */
    @Test
    void theOntologySaysItsRepository() throws Exception {
        OWLOntology says = annotated("http://usefulinc.com/ns/doap#repository",
                "https://github.com/o/r.git");
        SourceRepository found = SourceRepository.of("https://example.org/r.owl", null, says);
        assertEquals("https://github.com/o/r", found.address());
        assertEquals(SourceRepository.Basis.ANNOTATION, found.basis());

        assertEquals("https://github.com/o/r", SourceRepository.of("https://example.org/r.owl",
                null, annotated("http://purl.org/dc/terms/source",
                        "https://github.com/o/r/tree/main")).address());
        assertNull(SourceRepository.of("https://example.org/r.owl", null,
                annotated("http://xmlns.com/foaf/0.1/homepage", "https://example.org/home")));
    }

    /** w3id's address gives the folder of its redirect rules, said as that, not as a repository. */
    @Test
    void w3idIsItsRulesNotARepository() {
        SourceRepository rules = SourceRepository.of("https://w3id.org/pmd/co",
                "https://example.org/co.ttl", null);

        assertEquals("https://github.com/perma-id/w3id.org/tree/master/pmd", rules.address());
        assertEquals(SourceRepository.Basis.W3ID_RULES, rules.basis());
        assertEquals("w3id's redirect rules for pmd", rules.describe());
    }

    /** The address read comes first: typed w3id, read from github.io, is the Pages repository. */
    @Test
    void theAddressReadComesFirst() {
        assertEquals(SourceRepository.Basis.PAGES, SourceRepository.of("https://w3id.org/pmd/co",
                "https://materialdigital.github.io/core-ontology/ontology.ttl", null).basis());
        assertNull(SourceRepository.of("https://example.org/a.owl", "https://example.org/a.owl",
                null), "no rule knows it");
    }

    /** N17: a repository is shown as found only when it answers. */
    @Test
    void aRepositoryThatAnswersExists() throws Exception {
        com.sun.net.httpserver.HttpServer server = com.sun.net.httpserver.HttpServer.create(
                new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/o/r", exchange -> {
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        server.createContext("/o/gone", exchange -> {
            exchange.sendResponseHeaders(404, -1);
            exchange.close();
        });
        server.start();
        try {
            String base = "http://127.0.0.1:" + server.getAddress().getPort();
            assertEquals(SourceRepository.Check.State.EXISTS,
                    SourceRepository.ask(base + "/o/r", 5000).state());
            SourceRepository.Check gone = SourceRepository.ask(base + "/o/gone", 5000);
            assertEquals(SourceRepository.Check.State.MISSING, gone.state());
        } finally {
            server.stop(0);
        }
    }

    /** A server that never answers leaves it unchecked, with why, soon after the timeout. */
    @Test
    void aSilentServerIsUncheckedWithWhy() throws Exception {
        try (java.net.ServerSocket silent = new java.net.ServerSocket(0)) {
            java.util.List<java.net.Socket> held = new java.util.ArrayList<java.net.Socket>();
            Thread accepting = new Thread(() -> {
                try {
                    while (true) {
                        held.add(silent.accept());
                    }
                } catch (java.io.IOException closed) {
                    // The test is over.
                }
            });
            accepting.setDaemon(true);
            accepting.start();

            long started = System.currentTimeMillis();
            SourceRepository.Check check = SourceRepository.ask(
                    "http://127.0.0.1:" + silent.getLocalPort() + "/o/r", 1000);
            long took = System.currentTimeMillis() - started;

            assertEquals(SourceRepository.Check.State.UNCHECKED, check.state());
            org.junit.jupiter.api.Assertions.assertTrue(!check.why().isEmpty());
            org.junit.jupiter.api.Assertions.assertTrue(took < 2000 + 1000,
                    "gave up in " + took + " ms");
        }
    }

    /**
     * 1.157.0's review, finding 8: an ontology's doap:repository can name any address - this
     * machine, another on the person's network - and checking it sent a request there, without a
     * word to the person. Only GitHub and GitLab are asked; any other address is left unchecked,
     * and why is said.
     */
    @Test
    void anAddressElsewhereIsNeverAsked() throws Exception {
        java.util.concurrent.atomic.AtomicInteger requests =
                new java.util.concurrent.atomic.AtomicInteger();
        com.sun.net.httpserver.HttpServer server = com.sun.net.httpserver.HttpServer.create(
                new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            requests.incrementAndGet();
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        server.start();
        try {
            String at = "127.0.0.1:" + server.getAddress().getPort();

            SourceRepository.Check here = SourceRepository.check("http://" + at + "/o/r", 2000);

            assertEquals(0, requests.get(), "the server was asked");
            assertEquals(SourceRepository.Check.State.UNCHECKED, here.state());
            assertTrue(here.why().contains("was not asked"), here.why());

            // github.com as the user's name does not make the host GitHub.
            SourceRepository.Check dressedUp = SourceRepository.check(
                    "http://github.com@" + at + "/o/r", 2000);
            assertEquals(0, requests.get(), "the server was asked, as github.com@" + at);
            assertEquals(SourceRepository.Check.State.UNCHECKED, dressedUp.state());
        } finally {
            server.stop(0);
        }
    }

    /** Finding 8: who is asked - GitHub's and GitLab's own hosts, however written, and no other. */
    @Test
    void onlyGitHubAndGitLabAreAsked() {
        assertTrue(SourceRepository.asks("https://github.com/o/r"));
        assertTrue(SourceRepository.asks("https://WWW.GitHub.com/o/r"));
        assertTrue(SourceRepository.asks("http://gitlab.com/group/sub/project"));
        for (String elsewhere : new String[] {"https://github.com.example.org/o/r",
                "https://github.com@example.org/o/r", "https://gitlab.example.org/o/r",
                "https://raw.githubusercontent.com/o/r/main/r.owl", "http://localhost:8080/o/r",
                "http://192.168.1.20/o/r", "not an address", null}) {
            assertFalse(SourceRepository.asks(elsewhere), elsewhere);
        }
    }

    private static OWLOntology annotated(String property, String value) throws Exception {
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLDataFactory df = manager.getOWLDataFactory();
        OWLOntology made = manager.createOntology(IRI.create("http://example.org/r"));
        manager.applyChange(new org.semanticweb.owlapi.model.AddOntologyAnnotation(made,
                df.getOWLAnnotation(df.getOWLAnnotationProperty(IRI.create(property)),
                        IRI.create(value))));
        return made;
    }
}

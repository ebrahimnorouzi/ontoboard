package de.fizkarlsruhe.ise.ontoboard.robot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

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

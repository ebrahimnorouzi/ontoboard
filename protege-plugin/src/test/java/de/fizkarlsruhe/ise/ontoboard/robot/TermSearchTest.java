package de.fizkarlsruhe.ise.ontoboard.robot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLEntity;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyManager;
import org.semanticweb.owlapi.model.parameters.Imports;

class TermSearchTest {

    private static final String NS = "http://example.org/source#";

    /**
     * A term is found by what it is called, best match first.
     *
     * <p>Asked for: "the user doesn't know the terms - from the labels in the source ontology
     * they choose." Import terms wanted IRIs, found somewhere else first.
     */
    @Test
    void termsAreFoundByTheirLabelsBestFirst() throws Exception {
        TermSearch search = TermSearch.of(source());

        assertEquals("[temperature, temperature sensor, room temperature, heat]",
                labels(search.find("temperature", 10, false)),
                "exactly, then starting with it, then containing it, then a synonym");
        assertEquals("[heat]", labels(search.find("warmth", 10, false)), "by synonym");
        assertEquals("[temperature sensor]", labels(search.find("T0002", 10, false)),
                "and by the IRI, for whoever has one");
    }

    /** Obsolete terms stay out of the way unless asked for, and the limit is a limit. */
    @Test
    void obsoleteTermsOnlyWhenAskedAndNoMoreThanTheLimit() throws Exception {
        TermSearch search = TermSearch.of(source());

        assertTrue(labels(search.find("", 10, false)).indexOf("old heat") < 0);
        assertTrue(labels(search.find("", 10, true)).contains("old heat"));
        assertEquals(2, search.find("temperature", 2, false).size());
        assertEquals(4, search.count("temperature", false));
    }

    /** What a term is and means comes with it, so the right one can be told from the rest. */
    @Test
    void aTermSaysWhatItIsAndMeans() throws Exception {
        TermSearch.Term heat = TermSearch.of(source()).find("heat", 1, false).get(0);

        assertEquals("Class", heat.getKind());
        assertEquals("Energy transferred because of a temperature difference.",
                heat.getDefinition());
    }

    /**
     * Three terms called Person are not three identical rows.
     *
     * <p>Seen loading FOAF from its web address: FOAF's own Person, and schema.org's and another
     * vocabulary's Person, which FOAF only mentions in an axiom and says nothing else about. All
     * three showed as "Person | Class | Person".
     */
    @Test
    void aTermTheOntologyOnlyMentionsComesLastAndSaysWhereItIsFrom() throws Exception {
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLDataFactory df = manager.getOWLDataFactory();
        OWLOntology vocabulary = manager.createOntology(IRI.create("http://example.org/v"));
        org.semanticweb.owlapi.model.OWLClass own = df.getOWLClass(
                IRI.create("http://example.org/v/Person"));
        org.semanticweb.owlapi.model.OWLClass elsewhere = df.getOWLClass(
                IRI.create("https://www.example.com/other#Person"));
        manager.addAxiom(vocabulary, df.getOWLDeclarationAxiom(own));
        manager.addAxiom(vocabulary, df.getOWLAnnotationAssertionAxiom(df.getRDFSLabel(),
                own.getIRI(), df.getOWLLiteral("Person")));
        manager.addAxiom(vocabulary, df.getOWLEquivalentClassesAxiom(own, elsewhere));
        manager.addAxiom(vocabulary, df.getOWLDeclarationAxiom(
                df.getOWLClass(IRI.create("http://example.org/v/Agent"))));

        List<TermSearch.Term> found = TermSearch.of(vocabulary).find("person", 10, false);

        assertEquals(2, found.size());
        assertEquals("http://example.org/v/Person", found.get(0).getIri(), "its own first");
        assertEquals("Person", found.get(0).getShortIri());
        assertTrue(found.get(0).isDescribed());
        assertEquals("example.com/other#Person", found.get(1).getShortIri(),
                "where the other is from, without the scheme");
        assertTrue(!found.get(1).isDescribed());
    }

    /**
     * F4 (1.157.0): Find terms has a tab for each kind, each saying how many it holds and how many a
     * search finds - counted in the same pass as the search, not by searching again.
     */
    @Test
    void everyKindIsCountedInOnePass() throws Exception {
        OWLOntology nfdicore = nfdicore();
        TermSearch.Found everything = TermSearch.ofEveryKind(nfdicore).search("", null, 500,
                true);

        assertEquals(own(nfdicore.getClassesInSignature(Imports.INCLUDED)),
                everything.total("Class"));
        assertEquals(own(nfdicore.getObjectPropertiesInSignature(Imports.INCLUDED)),
                everything.total("Object property"));
        assertEquals(own(nfdicore.getDataPropertiesInSignature(Imports.INCLUDED)),
                everything.total("Data property"));
        assertEquals(own(nfdicore.getAnnotationPropertiesInSignature(Imports.INCLUDED)),
                everything.total("Annotation property"));
        assertEquals(own(nfdicore.getIndividualsInSignature(Imports.INCLUDED)),
                everything.total("Individual"));
        assertEquals(everything.total(null), everything.terms().size(),
                "NFDIcore has fewer than 500 terms, so all of them");
        assertEquals(100, TermSearch.ofEveryKind(nfdicore).search("", null, 100, true).terms()
                .size(), "the limit is a limit");

        TermSearch.Found process = TermSearch.ofEveryKind(nfdicore).search("process", "Class",
                500, false);
        int classes = 0;
        for (TermSearch.Term term : process.terms()) {
            assertEquals("Class", term.getKind(), "a tab lists its own kind");
            classes++;
        }
        assertEquals(classes, process.count("Class"));
        assertTrue(process.count("Object property") > 0,
                "the other kinds are counted all the same: "
                        + process.count("Object property"));
    }

    /** The prepared names find exactly what the scan of every name found, in the same order. */
    @Test
    void thePreparedIndexFindsWhatTheScanFound() throws Exception {
        TermSearch search = TermSearch.of(nfdicore());
        List<TermSearch.Term> all = search.find("", Integer.MAX_VALUE, true);

        for (String query : new String[] {"process", "obj", "BFO_0000", "", "Role", "zz"}) {
            for (boolean obsolete : new boolean[] {false, true}) {
                assertEquals(iris(scanned(all, query, 500, obsolete)),
                        iris(search.search(query, null, 500, obsolete).terms()),
                        "'" + query + "', obsolete " + obsolete);
            }
        }
    }

    /** The assistant's completion keeps its four kinds; Find terms' fifth tab has the rest. */
    @Test
    void annotationPropertiesOnlyFromOfEveryKind() throws Exception {
        OWLOntology nfdicore = nfdicore();
        int found = 0;
        for (TermSearch.Term term : TermSearch.of(nfdicore).find("", Integer.MAX_VALUE, true)) {
            found += "Annotation property".equals(term.getKind()) ? 1 : 0;
        }
        assertEquals(0, found);
        assertEquals(own(nfdicore.getAnnotationPropertiesInSignature(Imports.INCLUDED)),
                TermSearch.ofEveryKind(nfdicore).search("", "Annotation property",
                        Integer.MAX_VALUE, true).terms().size());
        assertEquals("object", TermSearch.ofEveryKind(nfdicore).labelOf(
                IRI.create("http://purl.obolibrary.org/obo/BFO_0000030")));
        assertEquals("Class", TermSearch.ofEveryKind(nfdicore).termFor(
                IRI.create("http://purl.obolibrary.org/obo/BFO_0000030")).getKind());
    }

    /** ChEBI lite's size: typing keeps up when the names were lower-cased once (N2). */
    @Test
    void searchOverTwoHundredFortyThousandTermsWithinABudget() {
        List<TermSearch.Term> made = new ArrayList<TermSearch.Term>();
        for (int i = 0; i < 240_000; i++) {
            String label = "X" + i + " Compound";
            made.add(new TermSearch.Term(NS + "C" + i, label,
                    java.util.Collections.singletonList(label), "Class", "",
                    java.util.Collections.singletonList("synonym of x" + i), false, true));
        }
        TermSearch search = TermSearch.ofTerms(made);
        search.search("x123", null, 500, false);

        long started = System.nanoTime();
        TermSearch.Found found = search.search("x1234", null, 500, false);
        long millis = (System.nanoTime() - started) / 1_000_000;

        assertEquals("X1234 Compound", found.terms().get(0).getLabel());
        assertEquals(111, found.count("Class"), "x1234, x12340 to x12349, x123400 to x123499");
        assertTrue(millis < 500, "searching 240,000 terms took " + millis + " ms");
    }

    private static OWLOntology nfdicore() throws Exception {
        return OWLManager.createOWLOntologyManager().loadOntologyFromOntologyDocument(
                new java.io.File("../benchmarks/assistant/ontologies/nfdicore.owl"));
    }

    private static int own(java.util.Set<? extends OWLEntity> entities) {
        int own = 0;
        for (OWLEntity entity : entities) {
            own += entity.isBuiltIn() ? 0 : 1;
        }
        return own;
    }

    private static List<String> iris(List<TermSearch.Term> found) {
        List<String> iris = new ArrayList<String>();
        for (TermSearch.Term term : found) {
            iris.add(term.getIri());
        }
        return iris;
    }

    /** 1.156.0's find, kept here as it was: a scan that lower-cases every name it compares. */
    private static List<TermSearch.Term> scanned(List<TermSearch.Term> terms, String query,
            int limit, boolean withObsolete) {
        String wanted = query.trim().toLowerCase(java.util.Locale.ROOT);
        List<List<TermSearch.Term>> ranks = new ArrayList<List<TermSearch.Term>>();
        for (int rank = 0; rank < 5; rank++) {
            ranks.add(new ArrayList<TermSearch.Term>());
        }
        for (TermSearch.Term term : terms) {
            if (term.isObsolete() && !withObsolete) {
                continue;
            }
            int rank = -1;
            if (wanted.isEmpty()) {
                rank = 0;
            } else {
                for (String label : term.getLabels().isEmpty()
                        ? java.util.Collections.singletonList(term.getLabel())
                        : term.getLabels()) {
                    String folded = label.toLowerCase(java.util.Locale.ROOT);
                    int byName = folded.equals(wanted) ? 0 : folded.startsWith(wanted) ? 1
                            : folded.contains(wanted) ? 2 : -1;
                    if (byName >= 0 && (rank < 0 || byName < rank)) {
                        rank = byName;
                    }
                }
                if (rank < 0) {
                    for (String synonym : term.getSynonyms()) {
                        if (synonym.toLowerCase(java.util.Locale.ROOT).contains(wanted)) {
                            rank = 3;
                            break;
                        }
                    }
                }
                if (rank < 0 && term.getIri().toLowerCase(java.util.Locale.ROOT)
                        .contains(wanted)) {
                    rank = 4;
                }
            }
            if (rank >= 0) {
                ranks.get(rank).add(term);
            }
        }
        List<TermSearch.Term> found = new ArrayList<TermSearch.Term>();
        for (List<TermSearch.Term> rank : ranks) {
            for (TermSearch.Term term : rank) {
                if (found.size() >= limit) {
                    return found;
                }
                found.add(term);
            }
        }
        return found;
    }

    private static OWLOntology source() throws Exception {
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLDataFactory df = manager.getOWLDataFactory();
        OWLOntology source = manager.createOntology(IRI.create("http://example.org/source"));
        String[][] terms = {{"T0001", "temperature"}, {"T0002", "temperature sensor"},
            {"T0003", "room temperature"}, {"T0004", "heat"}, {"T0005", "old heat"}};
        for (String[] term : terms) {
            IRI iri = IRI.create(NS + term[0]);
            manager.addAxiom(source, df.getOWLDeclarationAxiom(df.getOWLClass(iri)));
            manager.addAxiom(source, df.getOWLAnnotationAssertionAxiom(df.getRDFSLabel(), iri,
                    df.getOWLLiteral(term[1], "en")));
        }
        IRI heat = IRI.create(NS + "T0004");
        manager.addAxiom(source, df.getOWLAnnotationAssertionAxiom(df.getOWLAnnotationProperty(
                IRI.create("http://www.geneontology.org/formats/oboInOwl#hasExactSynonym")),
                heat, df.getOWLLiteral("warmth; temperature energy")));
        manager.addAxiom(source, df.getOWLAnnotationAssertionAxiom(df.getOWLAnnotationProperty(
                IRI.create("http://purl.obolibrary.org/obo/IAO_0000115")), heat,
                df.getOWLLiteral("Energy transferred because of a temperature difference.")));
        manager.addAxiom(source, df.getOWLAnnotationAssertionAxiom(df.getOWLDeprecated(),
                IRI.create(NS + "T0005"), df.getOWLLiteral(true)));
        return source;
    }

    private static String labels(List<TermSearch.Term> found) {
        List<String> labels = new ArrayList<String>();
        for (TermSearch.Term term : found) {
            labels.add(term.getLabel());
        }
        return labels.toString();
    }
}

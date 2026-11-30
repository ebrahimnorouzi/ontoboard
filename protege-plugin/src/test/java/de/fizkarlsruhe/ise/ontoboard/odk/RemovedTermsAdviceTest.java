package de.fizkarlsruhe.ise.ontoboard.odk;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.semanticweb.owlapi.model.EntityType;
import org.semanticweb.owlapi.model.IRI;

/**
 * What a release refused for terms that are gone tells the person to do, by whose terms they are.
 * MWO's release after a Build was refused for 20 PMDco terms that upstream no longer brings with
 * MWO's module, and told "Bring them back and mark them owl:deprecated with a replacement" - which
 * MWO cannot do for PMDco's terms (Phase 7, probe host, 2026-11-20).
 */
class RemovedTermsAdviceTest {

    private static final String MWO = "http://purls.helmholtz-metadaten.de/mwo/MWO_";

    private static ReleaseDiff.TermChange gone(String iri, String label) {
        return new ReleaseDiff.TermChange(IRI.create(iri), EntityType.CLASS,
                ReleaseDiff.Change.REMOVED, label, "");
    }

    private static final ReleaseDiff.TermChange GRAIN_SIZE =
            gone("https://w3id.org/pmd/co/PMD_0000503", "ASTM grainsize");
    private static final ReleaseDiff.TermChange TEMPERATURE =
            gone("https://w3id.org/pmd/co/PMD_0000967", "temperature");
    private static final ReleaseDiff.TermChange OWN =
            gone("http://purls.helmholtz-metadaten.de/mwo/MWO_0001049",
                    "crystal plasticity simulation");

    @Test
    void termsAllFromImportsAreToBeNamedInTheirLists() {
        String said = OdkRelease.whyTermsAreMissed(Arrays.asList(GRAIN_SIZE, TEMPERATURE),
                "3.0.2", MWO);

        // D7 (1.156.0): every term gone is named, not the first "among them".
        assertTrue(said.startsWith("2 terms that the 3.0.2 release published are gone from this "
                + "one: PMD_0000503 (ASTM grainsize) and PMD_0000967 (temperature)"), said);
        assertTrue(said.contains("none of them this project's own"), said);
        assertTrue(said.contains("_terms.txt"), said);
        assertFalse(said.contains("owl:deprecated"), "not ours to deprecate: " + said);
        assertTrue(said.contains("nothing was copied to releases/, committed or tagged"), said);
        assertTrue(said.contains(OdkRelease.REFUSE_LABEL), said);
    }

    @Test
    void theProjectsOwnAreToBeBroughtBackAndDeprecated() {
        String said = OdkRelease.whyTermsAreMissed(Arrays.asList(OWN), "3.0.2", MWO);

        assertTrue(said.contains("owl:deprecated"), said);
        assertFalse(said.contains("_terms.txt"), said);
    }

    @Test
    void ofBothKindsEachIsToldItsOwnWay() {
        String said = OdkRelease.whyTermsAreMissed(Arrays.asList(GRAIN_SIZE, OWN, TEMPERATURE),
                "3.0.2", MWO);

        assertTrue(said.contains("1 of them this project's own, 2 from its imports"), said);
        assertTrue(said.contains("owl:deprecated"), said);
        assertTrue(said.contains("_terms.txt"), said);
    }

    /** Without the project's prefix nothing tells whose a term is: both ways are said. */
    @Test
    void withoutThePrefixBothWaysAreSaid() {
        String said = OdkRelease.whyTermsAreMissed(Arrays.asList(GRAIN_SIZE), "3.0.2", null);

        assertTrue(said.contains("owl:deprecated"), said);
        assertTrue(said.contains("_terms.txt"), said);
    }

    // ---------------------------------------------------------------- D7, D8 (1.156.0)

    private static final String PIZZABFO = "https://w3id.org/pizzabfo/PIZZABFO_";

    private static ReleaseDiff.TermChange annotationGone(String iri) {
        return new ReleaseDiff.TermChange(IRI.create(iri), EntityType.ANNOTATION_PROPERTY,
                ReleaseDiff.Change.REMOVED, "", "");
    }

    /** The six annotation properties pizza-bfo's 1.1.1 release with Refresh lost (2026-11-26). */
    private static final java.util.List<ReleaseDiff.TermChange> SIX = Arrays.asList(
            annotationGone("http://purl.org/dc/terms/identifier"),
            annotationGone("http://www.w3.org/2004/02/skos/core#altLabel"),
            annotationGone("http://www.w3.org/2004/02/skos/core#example"),
            annotationGone("http://www.w3.org/2004/02/skos/core#prefLabel"),
            annotationGone("http://www.w3.org/2004/02/skos/core#scopeNote"),
            annotationGone("http://www.w3.org/ns/prov#wasDerivedFrom"));

    private static java.util.Map<IRI, String> heldBy(java.util.List<ReleaseDiff.TermChange> terms,
            String module) {
        java.util.Map<IRI, String> held = new java.util.LinkedHashMap<IRI, String>();
        for (ReleaseDiff.TermChange term : terms) {
            held.put(term.getIri(), module);
        }
        return held;
    }

    private static java.util.Set<IRI> irisOf(java.util.List<ReleaseDiff.TermChange> terms) {
        java.util.Set<IRI> iris = new java.util.LinkedHashSet<IRI>();
        for (ReleaseDiff.TermChange term : terms) {
            iris.add(term.getIri());
        }
        return iris;
    }

    /** D7: every term gone is a row of the result's table - the term, its import, its kind. */
    @Test
    void everyTermGoneIsARowWithItsImport() {
        java.util.List<java.util.List<String>> rows =
                OdkRelease.removedRows(SIX, heldBy(SIX, "bfo_import"), PIZZABFO);

        assertEquals(6, rows.size(), rows.toString());
        assertEquals(Arrays.asList("identifier", "bfo_import", "annotation property"), rows.get(0));
        assertEquals("wasDerivedFrom", rows.get(5).get(0));
        for (java.util.List<String> row : rows) {
            assertEquals("bfo_import", row.get(1), row.toString());
            assertEquals("annotation property", row.get(2), row.toString());
        }

        java.util.List<java.util.List<String>> mixed = OdkRelease.removedRows(
                Arrays.asList(OWN, GRAIN_SIZE), java.util.Collections.<IRI, String>emptyMap(), MWO);
        assertEquals(Arrays.asList("MWO_0001049 (crystal plasticity simulation)",
                "this project's own", "class"), mixed.get(0));
        assertEquals("-", mixed.get(1).get(1), "no import held it before the run");
    }

    /**
     * D7: pizza-bfo's release with "Refresh the imports first" was refused for six annotation
     * properties that ODK's import recipe keeps only when they are listed. The stop names all six
     * and the fixes that work in ODK v1.6.1: the import's term list, or import_group's
     * annotation_properties (a product's own is read only by a module with a rule of its own).
     */
    @Test
    void sixAnnotationPropertiesAreNamedWithTheFix() {
        String said = OdkRelease.whyTermsAreMissed(SIX, "1.1.0", PIZZABFO,
                heldBy(SIX, "bfo_import"), irisOf(SIX), "pizzabfo");

        assertTrue(said.startsWith("6 terms that the 1.1.0 release published are gone from this "
                + "one"), said);
        assertTrue(said.contains("annotation properties ODK's import recipe does not keep"), said);
        for (String name : new String[] {"identifier", "altLabel", "example", "prefLabel",
            "scopeNote", "wasDerivedFrom"}) {
            assertTrue(said.contains(name), name + ": " + said);
        }
        assertTrue(said.contains("src/ontology/imports/bfo_terms.txt"), said);
        assertTrue(said.contains("annotation_properties")
                && said.contains("src/ontology/pizzabfo-odk.yaml"), said);
        assertTrue(said.contains("\"" + OdkRelease.REFRESH_LABEL + "\" unticked"), said);
        assertFalse(said.contains("owl:deprecated"), "not ours to deprecate: " + said);
    }

    /** N15: a term the refresh took out of its module says to release with Refresh unticked. */
    @Test
    void aTermTheRefreshRemovedSaysToUntickRefresh() {
        java.util.List<ReleaseDiff.TermChange> process = Arrays.asList(
                gone("http://purl.obolibrary.org/obo/BFO_0000015", "process"));

        String said = OdkRelease.whyTermsAreMissed(process, "1.1.0", PIZZABFO,
                heldBy(process, "bfo_import"), irisOf(process), "pizzabfo");

        assertTrue(said.contains("the refresh of the imports rebuilt bfo_import without it"), said);
        assertTrue(said.contains("\"" + OdkRelease.REFRESH_LABEL + "\" unticked"), said);
        assertTrue(said.contains("src/ontology/imports/bfo_terms.txt"), said);
        assertFalse(said.contains("annotation_properties"), said);
        assertFalse(said.contains("owl:deprecated"), "not ours to deprecate: " + said);
    }

    @Test
    void theProjectsPrefixIsReadFromItsIdRanges(@TempDir File ontology) throws Exception {
        assertNull(OdkRelease.ownTermPrefix(ontology, "mwo"), "no ID ranges, no prefix");
        Files.write(new File(ontology, "mwo-idranges.owl").toPath(), ("Prefix: idprefix: "
                + "<http://purl.obolibrary.org/obo/IAO_0000599>\n"
                + "Prefix: idsfor: <http://purl.obolibrary.org/obo/IAO_0000598>\n"
                + "Prefix: iddigits: <http://purl.obolibrary.org/obo/IAO_0000596>\n\n"
                + "Ontology: <http://purls.helmholtz-metadaten.de/mwo/mwo-idranges.owl>\n\n"
                + "Annotations:\n    idsfor: \"MWO\",\n    idprefix: \"" + MWO + "\",\n"
                + "    iddigits: 7\n").getBytes(StandardCharsets.UTF_8));

        assertEquals(MWO, OdkRelease.ownTermPrefix(ontology, "mwo"));
    }
}

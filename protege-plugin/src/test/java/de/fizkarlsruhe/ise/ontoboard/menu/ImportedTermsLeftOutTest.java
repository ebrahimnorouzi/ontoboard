package de.fizkarlsruhe.ise.ontoboard.menu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.model.IRI;

/**
 * H3 (1.157.0), N13: Imported terms says which annotations ODK keeps of an import's terms, and,
 * when asked, which ones a module left out of its source.
 */
class ImportedTermsLeftOutTest {

    private static final String SEED_IMPORTS = "id: eggboil\nimport_group:\n  products:\n"
            + "    - id: bfo\n";
    private static final String WITH_A_FILE_SOURCE = SEED_IMPORTS
            + "    - id: nfdicore\n      module_type: custom\n      mirror_type: no_mirror\n";
    private static final IRI DEFINITION = IRI.create(
            "http://www.w3.org/2004/02/skos/core#definition");
    private static final IRI PREF_LABEL = IRI.create(
            "http://www.w3.org/2004/02/skos/core#prefLabel");
    private static final IRI IDENTIFIER = IRI.create("http://purl.org/dc/elements/1.1/identifier");

    /** ODK's own list, when the project gives none; every annotation when it strips none. */
    @Test
    void whatOdkKeepsIsSaid() {
        assertEquals("ODK keeps rdfs:label, IAO:0000115 and OMO:0002000 of its terms' "
                + "annotations, for every import, and strips the rest.",
                ImportedTermsAction.odkKeeps(SEED_IMPORTS, "bfo"));
        assertEquals("ODK keeps every annotation of its terms "
                + "(import_group.strip_annotation_properties is false).",
                ImportedTermsAction.odkKeeps(SEED_IMPORTS.replace("import_group:\n",
                        "import_group:\n  strip_annotation_properties: false\n"), "bfo"));
    }

    /**
     * Found in Phase 1's hand check: an import ODK does not build - a file source, declared
     * custom and no_mirror - keeps what it was cut with; ODK's list strips nothing of it.
     */
    @Test
    void anImportOdkDoesNotBuildKeepsWhatItWasCutWith() {
        assertTrue(ImportedTermsAction.keptAsItIs(WITH_A_FILE_SOURCE, "nfdicore"));
        assertFalse(ImportedTermsAction.keptAsItIs(WITH_A_FILE_SOURCE, "bfo"));
        assertFalse(ImportedTermsAction.keptAsItIs(WITH_A_FILE_SOURCE, "not declared"));
        assertEquals("ODK does not build this import (module_type: custom): its terms keep the "
                + "annotations they were cut with.",
                ImportedTermsAction.odkKeeps(WITH_A_FILE_SOURCE, "nfdicore"));
        assertEquals(ImportedTermsAction.odkKeeps(SEED_IMPORTS, "bfo"),
                ImportedTermsAction.odkKeeps(WITH_A_FILE_SOURCE, "bfo"));
    }

    /** What a module left out: each property, on how many of its chosen terms. */
    @Test
    void whatWasLeftOutIsListedWithCounts() {
        Map<IRI, Integer> leftOut = new LinkedHashMap<IRI, Integer>();
        leftOut.put(DEFINITION, 12);
        leftOut.put(IDENTIFIER, 3);

        String said = ImportedTermsAction.leftOutMessage("bfo", leftOut, 14,
                Collections.<IRI>emptySet());

        assertTrue(said.contains("skos:definition - on 12 of 14 chosen terms\n"), said);
        assertTrue(said.contains("http://purl.org/dc/elements/1.1/identifier - on 3 of 14 "
                + "chosen terms\n"), said);
        assertTrue(said.contains("Keep them adds them to the project's "
                + "import_group.annotation_properties"), said);
    }

    /**
     * Found in Phase 1's hand check: four of the five properties bfo left out were on the group's
     * list already, from an import that kept them, and the message offered to keep them again.
     */
    @Test
    void whatIsOnTheListAlreadyIsMarkedAndOnlyTheRestIsOffered() {
        Map<IRI, Integer> leftOut = new LinkedHashMap<IRI, Integer>();
        leftOut.put(DEFINITION, 2);
        leftOut.put(PREF_LABEL, 2);
        leftOut.put(IDENTIFIER, 1);
        Set<IRI> listed = new LinkedHashSet<IRI>(Arrays.asList(DEFINITION, IDENTIFIER));

        String said = ImportedTermsAction.leftOutMessage("bfo", leftOut, 2, listed);

        assertTrue(said.contains("skos:definition - on 2 of 2 chosen terms - on ODK's list "
                + "already\n"), said);
        assertTrue(said.contains("skos:prefLabel - on 2 of 2 chosen terms\n"), said);
        assertTrue(said.contains("Keep them adds skos:prefLabel to the project's "
                + "import_group.annotation_properties"), said);
        assertTrue(said.endsWith("OntoBoard > Reuse > Refresh imports..."),
                "the menu path's own dots end the sentence, not four (Phase 1's re-check): " + said);
        assertEquals(Collections.singletonList("skos:prefLabel"),
                ImportedTermsAction.toKeep(leftOut, listed));
    }

    /** Everything left out on the list already: nothing to keep, the refresh brings it. */
    @Test
    void everyOneOnTheListLeavesNothingToKeep() {
        Map<IRI, Integer> leftOut = new LinkedHashMap<IRI, Integer>();
        leftOut.put(DEFINITION, 2);
        leftOut.put(IDENTIFIER, 1);
        Set<IRI> listed = new LinkedHashSet<IRI>(leftOut.keySet());

        String said = ImportedTermsAction.leftOutMessage("bfo", leftOut, 2, listed);

        assertFalse(said.contains("Keep them"), said);
        assertTrue(said.contains("All of them are on ODK's list already"), said);
        assertTrue(said.contains("bfo keeps them from its next refresh"), said);
        assertTrue(said.contains("OntoBoard > Project > Update project files..."), said);
        assertTrue(said.endsWith("OntoBoard > Reuse > Refresh imports..."),
                "the menu path's own dots end the sentence, not four (Phase 1's re-check): " + said);
        assertTrue(ImportedTermsAction.toKeep(leftOut, listed).isEmpty());
    }

    /** Nothing left out is said in one line. */
    @Test
    void nothingLeftOutIsSaid() {
        assertEquals("bfo keeps every annotation its source gives its 14 chosen terms.",
                ImportedTermsAction.leftOutMessage("bfo", Collections.<IRI, Integer>emptyMap(),
                        14, Collections.<IRI>emptySet()));
    }
}

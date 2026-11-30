package de.fizkarlsruhe.ise.ontoboard.menu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import org.junit.jupiter.api.Test;

/**
 * J2 (1.155.0 study, T4): "had to copy the full BFO 2020 ontology path from the slides by hand, not
 * sure if this was intended or there should have been an autocomplete that did not trigger". BFO 2020
 * was the first suggestion all along, behind the small arrow of an editable combo box. The
 * suggestions are now a list under the Ontology box that narrows as one types.
 */
class SourceSuggestionsTest {

    private static final String BFO = "http://purl.obolibrary.org/obo/bfo/2020/bfo.owl";
    private static final String IAO = "http://purl.obolibrary.org/obo/iao.owl";
    private static final String TIME = "http://www.w3.org/2006/time";
    private static final String MODULE = "https://example.org/egg/imports/bfo_import.owl";

    /** As Find terms offers them: the project's own imports first, then the usual ones. */
    static LinkedHashMap<String, String> offered() {
        LinkedHashMap<String, String> offered = new LinkedHashMap<String, String>();
        offered.put(MODULE, "already imported: bfo_import");
        offered.put(BFO, "BFO 2020 - a top-level ontology many others build on");
        offered.put("http://purl.obolibrary.org/obo/ro.owl",
                "RO - relations such as part of and participates in");
        offered.put(IAO, "IAO - documents, data and identifiers");
        offered.put("http://www.w3.org/ns/prov-o", "PROV-O - provenance");
        offered.put(TIME, "OWL-Time - instants and intervals");
        offered.put("http://www.w3.org/2004/02/skos/core", "SKOS - concepts and vocabularies");
        return offered;
    }

    /** "bfo": the name that starts with it before the import whose address only holds the word. */
    @Test
    void bfoBringsBfo2020First() {
        assertEquals(BFO, new SourceSuggestions(offered()).filter("bfo").get(0));
        assertEquals(MODULE, new SourceSuggestions(offered()).filter("bfo").get(1));
    }

    @Test
    void aWordOfTheDescriptionMatches() {
        assertTrue(new SourceSuggestions(offered()).filter("time").contains(TIME));
        assertEquals(Collections.singletonList(TIME),
                new SourceSuggestions(offered()).filter("instants"));
    }

    @Test
    void caseDoesNotMatter() {
        SourceSuggestions suggestions = new SourceSuggestions(offered());

        assertEquals(Collections.singletonList(IAO), suggestions.filter("iao"));
        assertEquals(suggestions.filter("iao"), suggestions.filter("IAO"));
    }

    @Test
    void emptyShowsAllInOrder() {
        assertEquals(new ArrayList<String>(offered().keySet()),
                new SourceSuggestions(offered()).filter(""));
        assertEquals(new ArrayList<String>(offered().keySet()),
                new SourceSuggestions(offered()).filter("   "));
    }

    @Test
    void aWholeAddressMatchesItself() {
        assertEquals(Collections.singletonList(TIME), new SourceSuggestions(offered()).filter(TIME));
        assertEquals(Collections.singletonList(TIME),
                new SourceSuggestions(offered()).filter(" " + TIME + " "));
    }

    @Test
    void nothingMatchingGivesAnEmptyList() {
        assertTrue(new SourceSuggestions(offered()).filter("zebrafish").isEmpty());
    }

    @Test
    void eachAddressSaysWhatItIs() {
        SourceSuggestions suggestions = new SourceSuggestions(offered());

        assertEquals("BFO 2020 - a top-level ontology many others build on", suggestions.describe(BFO));
        assertEquals("", suggestions.describe("https://example.org/unknown.owl"));
    }
}

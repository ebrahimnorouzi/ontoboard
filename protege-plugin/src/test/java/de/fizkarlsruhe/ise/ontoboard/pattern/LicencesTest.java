package de.fizkarlsruhe.ise.ontoboard.pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** N52 (1.157.0): a licence is shown by its name, for the five the library's patterns state. */
class LicencesTest {

    @Test
    void theFiveAreNamed() {
        assertEquals("CC BY 4.0", Licences.nameOf("https://creativecommons.org/licenses/by/4.0/"));
        assertEquals("CC BY 4.0", Licences.nameOf("http://creativecommons.org/licenses/by/4.0/"));
        assertEquals("CC BY-SA 4.0",
                Licences.nameOf("https://creativecommons.org/licenses/by-sa/4.0/"));
        assertEquals("CC0 1.0",
                Licences.nameOf("https://creativecommons.org/publicdomain/zero/1.0/"));
        assertEquals("MIT", Licences.nameOf("https://opensource.org/licenses/MIT"));
        assertEquals("Apache 2.0", Licences.nameOf("https://www.apache.org/licenses/LICENSE-2.0"));
    }

    /** Every licence a pattern in the library states is one of them. */
    @Test
    void everyLicenceInTheLibraryIsNamed() {
        List<String> unnamed = new ArrayList<String>();
        int licensed = 0;
        for (DesignPattern pattern : PatternLibrary.all()) {
            if (pattern.getLicence().isEmpty()) {
                continue;
            }
            licensed++;
            if (Licences.nameOf(pattern.getLicence()).equals(pattern.getLicence())) {
                unnamed.add(pattern.getId() + ": " + pattern.getLicence());
            }
        }
        assertEquals(47, licensed, "the patterns that state a licence, as NOTICE counts them");
        assertTrue(unnamed.isEmpty(), unnamed.toString());
    }

    @Test
    void anotherShowsItsIri() {
        assertEquals("https://example.org/licence", Licences.nameOf("https://example.org/licence"));
    }
}

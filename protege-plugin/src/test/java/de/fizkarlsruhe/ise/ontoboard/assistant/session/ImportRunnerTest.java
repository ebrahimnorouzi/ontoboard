package de.fizkarlsruhe.ise.ontoboard.assistant.session;

import static org.junit.jupiter.api.Assertions.assertEquals;

import de.fizkarlsruhe.ise.ontoboard.assistant.reuse.ReuseCandidates;
import de.fizkarlsruhe.ise.ontoboard.robot.TermExtract;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Where accepting a term to reuse goes (1.159.0, C3): by where OntoBoard found it. */
class ImportRunnerTest {

    /** A pattern's term opens the pattern library; any other, Import terms. */
    @Test
    void aLibraryCandidateOpensThePatternLibrary() {
        List<String> opened = new ArrayList<String>();
        ImportRunner runner = ImportRunner.byPlace(
                (candidate, method) -> opened.add("Import terms: " + candidate.getIri()),
                (candidate, method) -> opened.add("the library: " + candidate.getSource()));
        runner.open(new ReuseCandidates.Candidate("price", "http://example.org/price#Price",
                "Class", null, "price", ReuseCandidates.Where.LIBRARY), TermExtract.Method.BOT);
        runner.open(new ReuseCandidates.Candidate("pizza topping",
                "http://example.org/kitchen#pizza_topping", "Class", null,
                "https://example.org/kitchen.owl", ReuseCandidates.Where.LOADED),
                TermExtract.Method.BOT);
        assertEquals(Arrays.asList("the library: price",
                "Import terms: http://example.org/kitchen#pizza_topping"), opened);
    }
}

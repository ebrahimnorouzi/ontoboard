package de.fizkarlsruhe.ise.ontoboard.pattern;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * N51 (1.157.0): what each pattern's publisher states as its reference is recorded, with where it
 * was read - patterns/references.tsv, as licences.tsv records licences. A pattern without one is
 * listed there, with the page and that none was stated, or that the page could not be read,
 * rather than given a guess. The index's reference cell is what the record says.
 */
class PatternReferencesRecordTest {

    /** The pattern directories, which sit beside the module rather than inside it. */
    private static File patternsDirectory() {
        return new File(new File(System.getProperty("user.dir")).getAbsoluteFile()
                .getParentFile(), "patterns");
    }

    /** The record's rows: the address prefix, the reference, the evidence page, the line quoted. */
    private static List<String[]> record() throws Exception {
        List<String[]> rows = new ArrayList<String[]>();
        File file = new File(patternsDirectory(), "references.tsv");
        assertTrue(file.isFile(), "no " + file);
        for (String line : Files.readAllLines(file.toPath(), StandardCharsets.UTF_8)) {
            if (line.startsWith("#") || line.trim().isEmpty()
                    || line.startsWith("source_prefix\t")) {
                continue;
            }
            rows.add(line.split("\t", -1));
        }
        return rows;
    }

    /** The row whose prefix is the longest one the address starts with, or null. */
    private static String[] rowFor(String address, List<String[]> record) {
        String[] best = null;
        for (String[] row : record) {
            if (row.length >= 4 && !row[0].isEmpty() && address.startsWith(row[0])
                    && (best == null || row[0].length() > best[0].length())) {
                best = row;
            }
        }
        return best;
    }

    /** Each pattern the index lists, with its cells and its metadata.json. */
    private static Map<String, Object[]> patterns() throws Exception {
        File patterns = patternsDirectory();
        Map<String, Object[]> found = new LinkedHashMap<String, Object[]>();
        for (String line : Files.readAllLines(new File(patterns, "index.tsv").toPath(),
                StandardCharsets.UTF_8)) {
            if (line.startsWith("#") || line.trim().isEmpty()) {
                continue;
            }
            String[] cells = line.split("\t", -1);
            JsonNode metadata = new ObjectMapper()
                    .readTree(new File(new File(patterns, cells[0]), "metadata.json"));
            found.put(cells[0], new Object[] {cells, metadata});
        }
        assertFalse(found.isEmpty(), "no pattern in patterns/index.tsv");
        return found;
    }

    @Test
    void everyPatternIsInTheRecord() throws Exception {
        List<String[]> record = record();
        List<String> unrecorded = new ArrayList<String>();
        for (Map.Entry<String, Object[]> each : patterns().entrySet()) {
            String source = ((JsonNode) each.getValue()[1]).path("source").asText("");
            if (rowFor(source, record) == null) {
                unrecorded.add(each.getKey() + " (" + source + ")");
            }
        }
        assertTrue(unrecorded.isEmpty(), unrecorded.size() + " patterns match no row of "
                + "patterns/references.tsv. Record what their page states, or that it states "
                + "none, or that it could not be read: " + unrecorded);
    }

    /** A reference has its evidence; a row without one says why. */
    @Test
    void noReferenceWithoutEvidence() throws Exception {
        List<String> wrong = new ArrayList<String>();
        for (String[] row : record()) {
            if (row.length < 4) {
                wrong.add(String.join(" | ", row) + ": fewer than four cells");
            } else if (!row[1].isEmpty()) {
                if (!row[2].startsWith("http") || row[3].trim().isEmpty()
                        || row[3].startsWith("none stated") || row[3].startsWith("not read")) {
                    wrong.add(row[0] + ": a reference without its page and its line quoted");
                }
            } else if (!row[3].startsWith("none stated") && !row[3].startsWith("not read: ")) {
                wrong.add(row[0] + ": no reference, and not said whether none is stated or the "
                        + "page was not read");
            }
        }
        assertTrue(wrong.isEmpty(), wrong.toString());
    }

    /** The index's reference cell is the record's, and metadata.json's. */
    @Test
    void theIndexSaysWhatTheRecordSays() throws Exception {
        List<String[]> record = record();
        List<String> wrong = new ArrayList<String>();
        for (Map.Entry<String, Object[]> each : patterns().entrySet()) {
            String[] cells = (String[]) each.getValue()[0];
            JsonNode metadata = (JsonNode) each.getValue()[1];
            String[] row = rowFor(metadata.path("source").asText(""), record);
            String recorded = row == null ? "(no row)" : row[1];
            String curated = metadata.path("reference").asText("");
            String held = cells.length > 11 ? cells[11] : "(" + cells.length + " cells)";
            if (!held.equals(recorded) || !curated.equals(recorded)) {
                wrong.add(each.getKey() + ": the index says '" + held + "', metadata.json '"
                        + curated + "', the record '" + recorded + "'");
            }
        }
        assertTrue(wrong.isEmpty(), wrong.size() + ": " + wrong);
    }
}

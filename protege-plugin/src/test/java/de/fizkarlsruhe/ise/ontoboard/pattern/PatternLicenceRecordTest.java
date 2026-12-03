package de.fizkarlsruhe.ise.ontoboard.pattern;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.rdf.model.Resource;
import org.apache.jena.rdf.model.Statement;
import org.apache.jena.riot.Lang;
import org.apache.jena.riot.RDFDataMgr;
import org.apache.jena.vocabulary.OWL;
import org.apache.jena.vocabulary.RDF;
import org.junit.jupiter.api.Test;

/**
 * 1.156.0: the library ships every pattern - the user decided on 2026-11-27 that the jar carries
 * all of them again, as 1.155.0 did - and what is known of each one's licence is recorded and
 * told.
 *
 * <p>Each pattern that patterns/index.tsv lists, which is what the jar bundles, matches a row of
 * patterns/licences.tsv: the one its {@code pattern_iri} starts with, else the one its
 * {@code source} does. The row either names the licence, quoted from where the publisher states
 * it, or records where it was looked for and not found. Where none was found the pattern states
 * none, and NOTICE counts the two kinds as the library does.
 */
class PatternLicenceRecordTest {

    /** The pattern directories, which sit beside the module rather than inside it. */
    private static File patternsDirectory() {
        return new File(new File(System.getProperty("user.dir")).getAbsoluteFile()
                .getParentFile(), "patterns");
    }

    /** Each pattern the index lists, with its row of licences.tsv, or null for none. */
    private static Map<String, String[]> rows() throws Exception {
        File patterns = patternsDirectory();
        PatternCuration.Licences licences =
                PatternCuration.Licences.read(new File(patterns, "licences.tsv"));
        Map<String, String[]> rows = new LinkedHashMap<String, String[]>();
        for (String line : Files.readAllLines(new File(patterns, "index.tsv").toPath(),
                StandardCharsets.UTF_8)) {
            if (line.startsWith("#") || line.trim().isEmpty()) {
                continue;
            }
            String id = line.split("\t", 2)[0];
            JsonNode metadata = new ObjectMapper()
                    .readTree(new File(new File(patterns, id), "metadata.json"));
            rows.put(id, licences.forPattern(metadata.path("source").asText(null),
                    metadata.path("pattern_iri").asText(null)));
        }
        return rows;
    }

    private static boolean known(String[] row) {
        return row != null && !row[1].trim().isEmpty();
    }

    @Test
    void everyBundledPatternsLicenceIsRecorded() throws Exception {
        Map<String, String[]> rows = rows();
        List<String> unrecorded = new ArrayList<String>();
        for (Map.Entry<String, String[]> each : rows.entrySet()) {
            if (each.getValue() == null) {
                unrecorded.add(each.getKey());
            }
        }
        assertFalse(rows.isEmpty(), "no pattern listed in patterns/index.tsv");
        assertTrue(unrecorded.isEmpty(), unrecorded.size() + " of " + rows.size() + " bundled"
                + " patterns match no row of patterns/licences.tsv. Record the licence with where"
                + " it was read, or where it was looked for and not found: " + unrecorded);
    }

    /**
     * A pattern whose licence was not found claims none: no statement in its header names a
     * licence, in its Turtle or in its RDF/XML. Read with Jena, so no import is fetched.
     */
    @Test
    void noLicenceIsClaimedWhereNoneWasFound() throws Exception {
        File patterns = patternsDirectory();
        List<String> claimed = new ArrayList<String>();
        int unknown = 0;
        for (Map.Entry<String, String[]> each : rows().entrySet()) {
            if (known(each.getValue())) {
                continue;
            }
            unknown++;
            File folder = new File(patterns, each.getKey());
            claimed.addAll(licenceStatements(new File(folder, "pattern.ttl"), Lang.TURTLE));
            claimed.addAll(licenceStatements(new File(folder, "pattern.owl"), Lang.RDFXML));
        }
        assertTrue(claimed.isEmpty(), "of the " + unknown + " patterns whose licence was not"
                + " found, these name one in their header: " + claimed);
    }

    /** NOTICE says how many patterns the jar carries, and how many of them have a known licence. */
    @Test
    void theNoticeCountsThePatternsAsTheLibraryDoes() throws Exception {
        Map<String, String[]> rows = rows();
        int known = 0;
        for (String[] row : rows.values()) {
            if (known(row)) {
                known++;
            }
        }
        int unknown = rows.size() - known;
        File notice = new File(patternsDirectory().getParentFile(), "NOTICE");
        String text = new String(Files.readAllBytes(notice.toPath()), StandardCharsets.UTF_8)
                .replaceAll("\\s+", " ");
        List<String> missing = new ArrayList<String>();
        List<String> said = new ArrayList<String>();
        said.add("The plugin jar carries " + rows.size() + " ontology design patterns");
        said.add(known + " of them carry the license their publisher states");
        if (unknown > 0) {
            said.add("For the other " + unknown + " no license was found");
        }
        for (String sentence : said) {
            if (!text.contains(sentence)) {
                missing.add(sentence);
            }
        }
        assertTrue(missing.isEmpty(), "NOTICE does not say: " + missing);
        if (unknown == 0) {
            assertFalse(text.contains("no license was found"),
                    "NOTICE says a licence was not found, and every pattern's is known");
        }
    }

    /**
     * N51 (1.157.0): the index's licence cell is the licence the pattern file's own header states,
     * or empty - and it is stated exactly where licences.tsv knows one.
     */
    @Test
    void theIndexLicenceIsTheFilesHeader() throws Exception {
        File patterns = patternsDirectory();
        Map<String, String[]> rows = rows();
        List<String> wrong = new ArrayList<String>();
        for (String line : Files.readAllLines(new File(patterns, "index.tsv").toPath(),
                StandardCharsets.UTF_8)) {
            if (line.startsWith("#") || line.trim().isEmpty()) {
                continue;
            }
            String[] cells = line.split("\t", -1);
            String held = cells.length > 12 ? cells[12] : "(" + cells.length + " cells)";
            String stated = headerLicence(new File(new File(patterns, cells[0]), "pattern.owl"));
            if (!held.equals(stated)) {
                wrong.add(cells[0] + ": the index says '" + held + "', the file '" + stated + "'");
            }
            if (known(rows.get(cells[0])) == stated.isEmpty()) {
                wrong.add(cells[0] + ": licences.tsv " + (stated.isEmpty() ? "knows a licence the "
                        + "file does not state" : "knows none, and the file states " + stated));
            }
        }
        assertTrue(wrong.isEmpty(), wrong.size() + ": " + wrong);
    }

    /** The licence a pattern file's ontology header states, as its IRI, or empty. */
    private static String headerLicence(File file) throws Exception {
        Model model = ModelFactory.createDefaultModel();
        try (InputStream in = new FileInputStream(file)) {
            RDFDataMgr.read(model, in, file.getAbsoluteFile().toURI().toString(), Lang.RDFXML);
        }
        for (Resource header : model.listSubjectsWithProperty(RDF.type, OWL.Ontology).toList()) {
            for (Statement statement : header.listProperties().toList()) {
                String predicate = statement.getPredicate().getURI();
                String local = predicate.substring(Math.max(predicate.lastIndexOf('#'),
                        predicate.lastIndexOf('/')) + 1).toLowerCase(Locale.ROOT);
                if ((local.equals("license") || local.equals("licence"))
                        && statement.getObject().isURIResource()) {
                    return statement.getObject().asResource().getURI();
                }
            }
        }
        return "";
    }

    /** The statements of a file's ontology header whose predicate is a licence, as text. */
    private static List<String> licenceStatements(File file, Lang lang) throws Exception {
        List<String> found = new ArrayList<String>();
        if (!file.isFile()) {
            return found;
        }
        Model model = ModelFactory.createDefaultModel();
        try (InputStream in = new FileInputStream(file)) {
            RDFDataMgr.read(model, in, file.getAbsoluteFile().toURI().toString(), lang);
        }
        for (Resource header : model.listSubjectsWithProperty(RDF.type, OWL.Ontology).toList()) {
            for (Statement statement : header.listProperties().toList()) {
                String predicate = statement.getPredicate().getURI();
                String local = predicate.substring(Math.max(predicate.lastIndexOf('#'),
                        predicate.lastIndexOf('/')) + 1).toLowerCase(Locale.ROOT);
                if (local.equals("license") || local.equals("licence")) {
                    found.add(file.getParentFile().getName() + "/" + file.getName() + ": "
                            + predicate + " " + statement.getObject());
                }
            }
        }
        return found;
    }
}

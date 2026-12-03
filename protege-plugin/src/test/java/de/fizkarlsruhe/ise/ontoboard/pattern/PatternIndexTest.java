package de.fizkarlsruhe.ise.ontoboard.pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The index is generated from the pattern directories, so it has to still match them.
 *
 * <p>A stale index is the failure mode that would not be noticed: a pattern added to the
 * repository and left out of the index simply never appears in the library, and nothing
 * complains. So the whole index is rebuilt here and compared.
 */
class PatternIndexTest {

    /** The pattern directories, which sit beside the module rather than inside it. */
    private static File patternsDirectory() {
        return new File(new File(System.getProperty("user.dir")).getAbsoluteFile()
                .getParentFile(), "patterns");
    }

    /**
     * Regenerating the index produces the file that is shipped.
     *
     * <p>If this fails, the fix is to regenerate: the message prints what the index should
     * contain. It is not a formatting check - it loads all 123 ontologies - so it is the
     * slowest test here and the only one that can catch a pattern going missing.
     *
     * <p><b>A line whose pattern could not fetch its imports is reported and not failed.</b>
     * That is not a softened assertion, it is the only one that can be made: 97 of the 163
     * patterns have a signature that depends on a live fetch - {@code affordance} is 237 terms
     * when its imports resolve and 24 when they do not - so for those, a rebuild on a machine
     * that cannot reach the web is not a different answer to the same question, it is an answer
     * to a different one. This failed on main on 2026-10-22 because
     * {@code ecareathome-ontology.mpi.aass.oru.se} stopped answering between 01:25 and 10:03,
     * having answered for every build before it, and nothing in the repository had changed.
     *
     * <p>The check stays sharp where it can be: every pattern whose imports <em>did</em> load is
     * compared exactly, a pattern that is missing from the index or new to it fails whatever the
     * network did, and the count of tolerated lines is printed so a build that quietly tolerates
     * half the library is visible rather than green.
     *
     * <p>The deeper problem is that the shipped index's content depends on thirteen websites,
     * which {@code PatternLibrary} already refuses to depend on at runtime for the same reason.
     * Fixing that means either vendoring those ontologies or rebuilding the index without
     * imports, and the second changes what the library says a pattern contains - 97 entries,
     * {@code affordance} by a factor of ten - so it is a maintainer's decision and not a test's.
     */
    @Test
    void theShippedIndexMatchesTheDirectories() throws Exception {
        File patterns = patternsDirectory();
        assertTrue(patterns.isDirectory(), "no patterns directory at " + patterns);

        String rebuilt = PatternIndex.buildFrom(patterns);

        // Regenerating it was documented only as "use PatternIndex.buildFrom", which is a Java
        // method and not something a maintainer can run. It is a command now, matching the one
        // PatternSoundnessTest already offers:
        //   mvn -o test -Dtest=PatternIndexTest -Dontoboard.writeIndex=true
        // Deliberately not automatic: a rebuild on a day when a cited server is unreachable
        // writes a SMALLER terms column for the 97 patterns whose terms come from an import, and
        // committing that would quietly shrink what the library says those patterns contain.
        if (Boolean.getBoolean("ontoboard.writeIndex")) {
            Files.write(new File(patterns, "index.tsv").toPath(),
                    rebuilt.getBytes(StandardCharsets.UTF_8));
            return;
        }

        String shipped = new String(Files.readAllBytes(new File(patterns, "index.tsv").toPath()),
                StandardCharsets.UTF_8).replace("\r\n", "\n");
        if (shipped.equals(rebuilt)) {
            return;
        }

        Map<String, String> shippedRows = rowsById(shipped);
        Map<String, String> rebuiltRows = rowsById(rebuilt);
        assertEquals(shippedRows.keySet().toString(), rebuiltRows.keySet().toString(),
                "patterns/index.tsv lists different patterns than the directories do. That is "
                        + "staleness, not a network problem - regenerate it with "
                        + "PatternIndex.buildFrom.");

        List<String> stale = new ArrayList<String>();
        List<String> unreachable = new ArrayList<String>();
        for (Map.Entry<String, String> row : shippedRows.entrySet()) {
            String rebuiltRow = rebuiltRows.get(row.getKey());
            if (row.getValue().equals(rebuiltRow)) {
                continue;
            }
            String verdict = verdict(patterns, row.getKey(), row.getValue(), rebuiltRow);
            if (STALE.equals(verdict)) {
                stale.add(row.getKey());
            } else if (verdict != null) {
                unreachable.add(row.getKey() + " (" + verdict + ")");
            }
        }

        if (!unreachable.isEmpty()) {
            System.out.println("PatternIndexTest: " + unreachable.size() + " of "
                    + shippedRows.size() + " rows differ from the rebuild because an import was "
                    + "not fetched, not because the index is stale: " + unreachable);
        }
        String firstOne = stale.isEmpty() ? ""
                : firstDifference(shippedRows.get(stale.get(0)), rebuiltRows.get(stale.get(0)));
        assertEquals("[]", stale.toString(),
                "patterns/index.tsv is stale for these, and their imports all loaded, so the "
                        + "network is not the reason. Regenerate it with PatternIndex.buildFrom. "
                        + firstOne);
    }

    /** What {@link #verdict} says of a row the directories no longer give. */
    static final String STALE = "stale";

    /**
     * The terms column, the tenth: see PatternIndex.buildFrom. The three after it (1.157.0) are
     * the source, the reference and the licence.
     */
    private static final int TERMS = 9;

    /**
     * Why a shipped row differs from the rebuilt one: {@link #STALE}, or why the network and not
     * the index is the difference.
     *
     * <p>Judged by one load of the pattern, the way the index loads it: if that load could not
     * fetch an import, the row is not compared; if it fetched every one, its terms are what the
     * row must hold, and every other column must be what the rebuild gave. The imports were
     * checked by a load of their own, and the row then compared with a second rebuild - three
     * fetches, any of which a flaky server could fail: on CI (Linux, 2026-11-09) the rebuild and
     * the second rebuild missed SmartHome_Property.owl while the check between them fetched it,
     * and an unchanged row was called stale.
     */
    static String verdict(File patterns, String id, String shippedRow, String rebuiltRow) {
        Loaded loaded = load(new File(new File(patterns, id), "pattern.owl"));
        if (!loaded.importsAllLoaded()) {
            return "not compared: its import did not load (" + loaded.missingImports() + ")";
        }
        String[] shipped = shippedRow.split("\t", -1);
        String[] rebuilt = rebuiltRow == null ? new String[0] : rebuiltRow.split("\t", -1);
        if (shipped.length != PatternIndex.COLUMNS || rebuilt.length != PatternIndex.COLUMNS
                || !shipped[TERMS].equals(loaded.terms())) {
            return STALE;
        }
        // Every other column must be what the rebuild gave, the three after the terms included.
        for (int column = 0; column < PatternIndex.COLUMNS; column++) {
            if (column != TERMS && !shipped[column].equals(rebuilt[column])) {
                return STALE;
            }
        }
        return "the rebuild missed an import, and a load that fetched them all gives this row";
    }

    /** A pattern's load, the way the index loads it, and the imports that load could not fetch. */
    static final class Loaded {
        private final List<String> missing;
        private final String terms;

        Loaded(List<String> missing, String terms) {
            this.missing = missing;
            this.terms = terms;
        }

        boolean importsAllLoaded() {
            return missing.isEmpty();
        }

        List<String> missingImports() {
            return missing;
        }

        /** The terms column this load gives; null when the file could not be read. */
        String terms() {
            return terms;
        }
    }

    /**
     * Loads a pattern as {@link PatternIndex#buildFrom} does, and says what did not load: its
     * own imports and its imports' imports, which is where a terms column comes from. Found on
     * CI: smarthome-situation's own import, SmartHome_FeatureOfInterest.owl, loaded while the
     * SmartHome_Property.owl it imports from the same server did not, and the rebuild lost three
     * SSN terms that file declares. A document the parser rejects counts as not loaded too.
     */
    static Loaded load(File owl) {
        List<String> missing = new ArrayList<String>();
        org.semanticweb.owlapi.model.OWLOntology ontology;
        try {
            ontology = PatternIndex.load(owl);
        } catch (java.io.IOException couldNotRead) {
            missing.add(owl.getName() + ": " + couldNotRead.getMessage());
            return new Loaded(missing, null);
        }
        org.semanticweb.owlapi.model.OWLOntologyManager manager = ontology.getOWLOntologyManager();
        for (org.semanticweb.owlapi.model.OWLOntology loaded : ontology.getImportsClosure()) {
            for (org.semanticweb.owlapi.model.OWLImportsDeclaration declared
                    : loaded.getImportsDeclarations()) {
                if (manager.getImportedOntology(declared) == null) {
                    missing.add(declared.getIRI().toString());
                }
            }
        }
        return new Loaded(missing, PatternIndex.termsOf(ontology));
    }

    /** A pattern folder as the index reads one: metadata.json, and a pattern.owl importing one. */
    private static File patternImporting(File patterns, String id, String imported)
            throws java.io.IOException {
        File folder = new File(patterns, id);
        assertTrue(folder.mkdirs());
        Files.write(new File(folder, "metadata.json").toPath(), ("{\"name\": \"Test " + id
                + "\", \"pattern_iri\": \"http://example.org/" + id + "\"}")
                        .getBytes(StandardCharsets.UTF_8));
        File owl = new File(folder, "pattern.owl");
        Files.write(owl.toPath(), ("<?xml version=\"1.0\"?>\n"
                + "<rdf:RDF xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\"\n"
                + "    xmlns:owl=\"http://www.w3.org/2002/07/owl#\">\n"
                + "  <owl:Ontology rdf:about=\"http://example.org/" + id + "\">\n"
                + (imported == null ? "" : "    <owl:imports rdf:resource=\"" + imported
                        + "\"/>\n")
                + "  </owl:Ontology>\n"
                + "  <owl:Class rdf:about=\"http://example.org/" + id + "#Thing\"/>\n"
                + "</rdf:RDF>\n").getBytes(StandardCharsets.UTF_8));
        return owl;
    }

    /** CI on Linux, 2026-11-09: an import the index's load could not fetch is no stale row. */
    @Test
    void aPatternWhoseImportDidNotLoadIsNotCalledStale(@org.junit.jupiter.api.io.TempDir File dir)
            throws Exception {
        File pattern = patternImporting(dir, "p", "http://localhost:9/nowhere.owl");

        Loaded loaded = load(pattern);

        assertFalse(loaded.importsAllLoaded());
        assertEquals(java.util.Collections.singletonList("http://localhost:9/nowhere.owl"),
                loaded.missingImports());
        String row = rowsById(PatternIndex.buildFrom(dir)).get("p");
        assertTrue(!STALE.equals(verdict(dir, "p", withExtraTerm(row), row)));
    }

    /**
     * The same CI run: the rebuild missed an import, the check of the imports - a load of its
     * own - fetched it, and a second rebuild missed it again, so the row was called stale though
     * the index had not changed. A row is judged by one load: the one whose terms it compares.
     * Here that load and the old check resolve a relative import differently, as the network did
     * between them on CI: the old check from the file's own folder, the index from a folder that
     * is the same on every machine.
     */
    @Test
    void aRowIsJudgedByTheLoadWhoseTermsItCompares(@org.junit.jupiter.api.io.TempDir File dir)
            throws Exception {
        File pattern = patternImporting(dir, "p", "imported.owl");
        Files.write(new File(pattern.getParentFile(), "imported.owl").toPath(),
                ("<?xml version=\"1.0\"?>\n"
                        + "<rdf:RDF xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\"\n"
                        + "    xmlns:owl=\"http://www.w3.org/2002/07/owl#\">\n"
                        + "  <owl:Ontology rdf:about=\"http://example.org/imported\"/>\n"
                        + "</rdf:RDF>\n").getBytes(StandardCharsets.UTF_8));
        String row = rowsById(PatternIndex.buildFrom(dir)).get("p");

        String verdict = verdict(dir, "p", withExtraTerm(row), row);

        assertTrue(!STALE.equals(verdict), verdict);
        assertTrue(verdict.contains("imported.owl"), verdict);
    }

    /** A row whose imports all loaded and that still differs is stale, network or not. */
    @Test
    void aRowWhoseImportsAllLoadedAndThatDiffersIsStale(@org.junit.jupiter.api.io.TempDir File dir)
            throws Exception {
        patternImporting(dir, "p", null);
        String row = rowsById(PatternIndex.buildFrom(dir)).get("p");

        assertEquals(STALE, verdict(dir, "p", withExtraTerm(row), row));
    }

    /** The row with one term more in its terms column, which is not the last column. */
    private static String withExtraTerm(String row) {
        String[] cells = row.split("\t", -1);
        cells[TERMS] = cells[TERMS] + " http://example.org/p#Extra";
        return String.join("\t", cells);
    }

    // ---------- 1.157.0: the source, the reference and the licence (N51); the publisher (N50) ----------

    /** A row of thirteen cells carries the three after its terms. */
    @Test
    void aRowCarriesItsSourceReferenceAndLicence() throws Exception {
        DesignPattern one = PatternIndex.read(new StringReader("p\tP\todp\thost.org\t"
                + "structural\tgeneral\t\tA pattern.\t\thttp://x.org/A\thttps://example.org/p\t"
                + "A paper: https://doi.org/10.1/x\thttps://creativecommons.org/licenses/by/4.0/\n"))
                .get(0);

        assertEquals(java.util.Collections.singletonList("http://x.org/A"), one.getTermIris());
        assertEquals("https://example.org/p", one.getSource());
        assertEquals("A paper: https://doi.org/10.1/x", one.getReference());
        assertEquals("https://creativecommons.org/licenses/by/4.0/", one.getLicence());
    }

    /** A row of ten, from an older index or a tool that knows only ten: read, its links empty. */
    @Test
    void aTenCellRowStillReads() throws Exception {
        List<DesignPattern> read = PatternIndex.read(new StringReader("p\tP\todp\thost.org\t"
                + "structural\tgeneral\t\tA pattern.\t\thttp://x.org/A\n"));

        assertEquals(1, read.size());
        assertEquals("", read.get(0).getSource());
        assertEquals("", read.get(0).getReference());
        assertEquals("", read.get(0).getLicence());
    }

    /** The generator writes the three after the terms: two from metadata.json, one from the file. */
    @Test
    void theGeneratorWritesTheThreeAfterTheTerms(@org.junit.jupiter.api.io.TempDir File dir)
            throws Exception {
        File folder = new File(dir, "p");
        assertTrue(folder.mkdirs());
        Files.write(new File(folder, "metadata.json").toPath(), ("{\"id\": \"p\", \"name\": \"P\", "
                + "\"pattern_iri\": \"http://example.org/p\", "
                + "\"source\": \"https://example.org/patterns#p\", "
                + "\"reference\": \"A paper: https://doi.org/10.1/x\"}")
                .getBytes(StandardCharsets.UTF_8));
        Files.write(new File(folder, "pattern.owl").toPath(), ("<?xml version=\"1.0\"?>\n"
                + "<rdf:RDF xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\"\n"
                + "    xmlns:owl=\"http://www.w3.org/2002/07/owl#\"\n"
                + "    xmlns:dcterms=\"http://purl.org/dc/terms/\">\n"
                + "  <owl:Ontology rdf:about=\"http://example.org/p\">\n"
                + "    <dcterms:license rdf:resource=\"https://creativecommons.org/licenses/by/4.0/\"/>\n"
                + "  </owl:Ontology>\n"
                + "  <owl:Class rdf:about=\"http://example.org/p#Thing\"/>\n"
                + "</rdf:RDF>\n").getBytes(StandardCharsets.UTF_8));

        String[] cells = rowsById(PatternIndex.buildFrom(dir)).get("p").split("\t", -1);

        assertEquals(PatternIndex.COLUMNS, cells.length);
        assertEquals("http://example.org/p#Thing", cells[TERMS]);
        assertEquals("https://example.org/patterns#p", cells[10]);
        assertEquals("A paper: https://doi.org/10.1/x", cells[11]);
        assertEquals("https://creativecommons.org/licenses/by/4.0/", cells[12]);
    }

    /**
     * Each row's source, reference and licence are what its folder says, and so is its publisher -
     * on any network day, for none of the four needs an import. The rows whose import did not
     * load are not compared by {@link #theShippedIndexMatchesTheDirectories}; these are.
     *
     * <p>Writing them: {@code mvn -o test -Dtest=PatternIndexTest#theNewCellsAreWhatTheFoldersSay
     * -Dontoboard.writeLinks=true}. That writes the four into the shipped file and nothing else:
     * the cells a rebuild would take from the network stay as they are, byte for byte, line
     * endings and all. A full rebuild on a bad network day would shrink the terms of the rows
     * whose imports did not load.
     */
    @Test
    void theNewCellsAreWhatTheFoldersSay() throws Exception {
        File patterns = patternsDirectory();
        File index = new File(patterns, "index.tsv");
        String shipped = new String(Files.readAllBytes(index.toPath()), StandardCharsets.UTF_8);
        if (Boolean.getBoolean("ontoboard.writeLinks")) {
            Files.write(index.toPath(), withFoldersCells(shipped, patterns)
                    .getBytes(StandardCharsets.UTF_8));
            return;
        }
        List<String> wrong = new ArrayList<String>();
        for (Map.Entry<String, String> row
                : rowsById(shipped.replace("\r\n", "\n")).entrySet()) {
            String[] cells = row.getValue().split("\t", -1);
            String[] said = foldersCells(new File(patterns, row.getKey()));
            String held = cells.length != PatternIndex.COLUMNS ? "(" + cells.length + " cells)"
                    : cells[3] + " | " + cells[10] + " | " + cells[11] + " | " + cells[12];
            String saidRow = said[0] + " | " + said[1] + " | " + said[2] + " | " + said[3];
            if (!held.equals(saidRow)) {
                wrong.add(row.getKey() + ": the index says " + held + ", its folder " + saidRow);
            }
        }
        assertTrue(wrong.isEmpty(), wrong.size() + " rows are not what their folders say, in "
                + "their publisher, source, reference or licence. Write them with "
                + "-Dontoboard.writeLinks=true: " + wrong);
    }

    /** What a folder says of the four cells that need no import: publisher, source, reference, licence. */
    private static String[] foldersCells(File folder) throws Exception {
        Map<String, Object> metadata = PatternIndex.metadataIn(new File(folder, "metadata.json"));
        org.semanticweb.owlapi.model.OWLOntology ontology =
                PatternIndex.loadWithoutImports(new File(folder, "pattern.owl"));
        String[] links = PatternIndex.linksOf(metadata, ontology).split("\t", -1);
        return new String[] {PatternIndex.publisherOf(metadata, ontology), links[0], links[1],
            links[2]};
    }

    /**
     * The shipped index with each row's publisher and its three last cells as its folder says,
     * the header as the generator writes it, and every other byte as it was.
     */
    private static String withFoldersCells(String shipped, File patterns) throws Exception {
        StringBuilder out = new StringBuilder();
        boolean headerWritten = false;
        for (String line : shipped.split("(?<=\n)")) {
            String ending = line.endsWith("\r\n") ? "\r\n" : line.endsWith("\n") ? "\n" : "";
            String body = line.substring(0, line.length() - ending.length());
            if (body.startsWith("#")) {
                if (!headerWritten) {
                    for (String comment : PatternIndex.HEADER) {
                        out.append(comment).append(ending);
                    }
                    headerWritten = true;
                }
                continue;
            }
            if (body.trim().isEmpty()) {
                out.append(line);
                continue;
            }
            String[] cells = body.split("\t", -1);
            String[] said = foldersCells(new File(patterns, cells[0]));
            List<String> kept = new ArrayList<String>(java.util.Arrays.asList(cells)
                    .subList(0, TERMS + 1));
            kept.set(3, said[0]);
            kept.add(said[1]);
            kept.add(said[2]);
            kept.add(said[3]);
            out.append(String.join("\t", kept)).append(ending);
        }
        return out.toString();
    }

    /** N50: a redirect service is not a publisher; the project behind it is. */
    @Test
    void aRedirectServiceIsNotAPublisher() {
        assertEquals("w3id.org/MON", PatternIndex.publisherOf("https://w3id.org/MON/affordance.owl"));
        assertEquals("w3id.org/daselab", PatternIndex.publisherOf("http://w3id.org/daselab/onto/event"));
        assertEquals("purl.org/net/detectorfinalstate",
                PatternIndex.publisherOf("http://purl.org/net/detectorfinalstate/"));
        assertEquals("purl.org/NET/rdfchess",
                PatternIndex.publisherOf("http://purl.org/NET/rdfchess/ontology/"));
        assertEquals("purl.org/andreapoltronieri",
                PatternIndex.publisherOf("https://purl.org/andreapoltronieri/notepattern/"));
        assertEquals("w3id.org", PatternIndex.publisherOf("https://w3id.org/"));
        assertEquals("ontologydesignpatterns.org",
                PatternIndex.publisherOf("http://www.ontologydesignpatterns.org/cp/owl/actingfor.owl"));
    }

    /** The index, as a map from a pattern id to its whole line. Comments and blanks dropped. */
    private static Map<String, String> rowsById(String index) {
        Map<String, String> rows = new LinkedHashMap<String, String>();
        for (String line : index.split("\n")) {
            if (line.trim().isEmpty() || line.startsWith("#")) {
                continue;
            }
            int tab = line.indexOf('\t');
            rows.put(tab < 0 ? line : line.substring(0, tab), line);
        }
        return rows;
    }

    /**
     * A pattern's description names only terms the pattern holds.
     *
     * <p>Two cards named classes NFDIcore 3.0.5 had made obsolete: the dataset pattern's
     * {@code nfdi:NFDI_0000009}, where the pattern holds {@code obo:IAO_0001000} data
     * collection, and the publication pattern's {@code NFDI_0000190} and {@code NFDI_0000014}.
     * An expert who looked for the class the card named found nothing. Checked against the
     * index's terms column, which is what the pattern's own file holds.
     */
    @Test
    void aDescriptionNamesOnlyTermsThePatternHolds() throws Exception {
        String shipped = new String(Files.readAllBytes(new File(patternsDirectory(), "index.tsv")
                .toPath()), StandardCharsets.UTF_8).replace("\r\n", "\n");
        java.util.regex.Pattern named =
                java.util.regex.Pattern.compile("\\b[a-z]+:([A-Za-z]+_[0-9]+)\\b");
        List<String> absent = new ArrayList<String>();
        for (Map.Entry<String, String> row : rowsById(shipped).entrySet()) {
            String[] cells = row.getValue().split("\t", -1);
            String terms = " " + cells[9] + " ";
            java.util.regex.Matcher term = named.matcher(cells[7]);
            while (term.find()) {
                if (!terms.contains("/" + term.group(1) + " ")
                        && !terms.contains("#" + term.group(1) + " ")) {
                    absent.add(row.getKey() + ": " + term.group());
                }
            }
        }
        assertEquals("[]", absent.toString());
    }

    /** The library loads what the index describes, out of the built classpath. */
    @Test
    void everyIndexedPatternIsInTheBuild() throws Exception {
        PatternLibrary.forget();
        List<DesignPattern> all = PatternLibrary.all();
        assertFalse(all.isEmpty(), "the index resource did not load from the classpath");

        List<String> missing = new ArrayList<String>();
        for (DesignPattern pattern : all) {
            if (PatternLibrary.class.getClassLoader()
                    .getResourceAsStream(pattern.getResourcePath()) == null) {
                missing.add(pattern.getResourcePath());
            }
        }
        assertEquals("[]", missing.toString(), "indexed but not packaged");
    }

    /** Every directory on disk is in the index - the direction a stale index fails in. */
    @Test
    void everyPatternOnDiskIsIndexed() throws Exception {
        File patterns = patternsDirectory();
        List<String> onDisk = new ArrayList<String>();
        File[] found = patterns.listFiles();
        assertNotNull(found);
        for (File candidate : found) {
            if (candidate.isDirectory() && new File(candidate, "pattern.owl").isFile()) {
                onDisk.add(candidate.getName());
            }
        }

        List<String> indexed = new ArrayList<String>();
        for (DesignPattern pattern : PatternLibrary.all()) {
            indexed.add(pattern.getId());
        }

        List<String> notIndexed = new ArrayList<String>(onDisk);
        notIndexed.removeAll(indexed);
        assertEquals("[]", notIndexed.toString(), "on disk but not in the index");
        assertEquals(onDisk.size(), indexed.size());
    }

    /**
     * Nothing in the index is a path on the machine that generated it.
     *
     * <p>This is how the shipped index stopped being reproducible. {@code airline/pattern.owl}
     * declares no usable ontology IRI, so its {@code hasAircraft} resolved against the file's
     * own location and the index came out containing
     * {@code file:/C:/Users/.../patterns/airline/pattern.owl#hasAircraft}. The same checkout on
     * another machine generates a different index, so {@link #theShippedIndexMatchesTheDirectories}
     * would have failed on CI and passed here - the worst way round.
     *
     * <p>The same file is malformed, so the OWL API also contributed
     * {@code http://org.semanticweb.owlapi/error#Error1} and five siblings.
     */
    @Test
    void theIndexIsTheSameOnAnyMachine() throws Exception {
        String shipped = new String(Files.readAllBytes(
                new File(patternsDirectory(), "index.tsv").toPath()), StandardCharsets.UTF_8);

        List<String> leaked = new ArrayList<String>();
        for (String line : shipped.split("\n")) {
            if (line.startsWith("#")) {
                continue;
            }
            for (String cell : line.split("\t")) {
                for (String term : cell.split(" ")) {
                    if (PatternIndex.isLocalOrBroken(term)) {
                        leaked.add(term);
                    }
                }
            }
        }
        assertEquals("[]", leaked.toString(),
                "the index records something only true on one machine");
        assertTrue(PatternIndex.isLocalOrBroken("file:/C:/Users/someone/x.owl#Thing"));
        assertTrue(PatternIndex.isLocalOrBroken(
                "http://org.semanticweb.owlapi/error#Error1"));
        assertFalse(PatternIndex.isLocalOrBroken("http://purl.obolibrary.org/obo/BFO_0000015"));
    }

    // ---------- the format ----------

    /** A row round-trips, including an empty trailing cell. */
    @Test
    void aRowParsesIntoItsColumns() throws Exception {
        String index = "# a comment\n\n"
                + "componency\tComponency Pattern\todp\tontologydesignpatterns.org\t"
                + "structural\tgeneral\t\tTo represent parts.\tWhat are the components?"
                + "\thttp://x.org/Whole http://x.org/hasPart\n";

        List<DesignPattern> read = PatternIndex.read(new StringReader(index));

        assertEquals(1, read.size());
        DesignPattern one = read.get(0);
        assertEquals("componency", one.getId());
        assertEquals("Componency Pattern", one.getName());
        assertEquals("odp", one.getCollection());
        assertEquals("ontologydesignpatterns.org", one.getPublisher());
        assertEquals("structural", one.getCategory());
        assertEquals("general", one.getDomain());
        assertEquals("", one.getSameAs());
        assertFalse(one.isDuplicate());
        assertEquals("To represent parts.", one.getDescription());
        assertEquals("What are the components?", one.getCompetencyQuestions());
        assertEquals(java.util.Arrays.asList("http://x.org/Whole", "http://x.org/hasPart"),
                one.getTermIris());
    }

    /** A short row is skipped rather than throwing or producing a half-built pattern. */
    @Test
    void aTruncatedRowIsSkipped() throws Exception {
        assertTrue(PatternIndex.read(new StringReader("a\tb\tc\n")).isEmpty());
    }

    // ---------- the publisher ----------

    /**
     * The publisher is the host, without the www - and behind w3id.org or purl.org, which
     * redirect for many projects, the project (N50, 1.157.0).
     */
    @Test
    void thePublisherIsTheHost() {
        assertEquals("ontologydesignpatterns.org",
                PatternIndex.publisherOf("http://www.ontologydesignpatterns.org/cp/owl/x.owl"));
        assertEquals("w3id.org/MON",
                PatternIndex.publisherOf("https://w3id.org/MON/affordance.owl"));
        assertEquals("daselab.org", PatternIndex.publisherOf("http://daselab.org/WinstonPartWhole"));
    }

    /**
     * A path from somebody's disk names no publisher, and says so.
     *
     * <p>Three patterns carry an absolute {@code file:} IRI from the machine the harvest ran on,
     * pointing into a directory that is no longer in the repository. Deriving a publisher from
     * that would invent one.
     */
    @Test
    void aFileIriHasNoPublisher() {
        assertEquals(PatternIndex.UNKNOWN_PUBLISHER,
                PatternIndex.publisherOf("file:///C:/Users/someone/patterns/Airline.owl"));
        assertEquals(PatternIndex.UNKNOWN_PUBLISHER, PatternIndex.publisherOf(""));
        assertEquals(PatternIndex.UNKNOWN_PUBLISHER, PatternIndex.publisherOf(null));
        assertEquals(PatternIndex.UNKNOWN_PUBLISHER, PatternIndex.publisherOf("not a uri at all"));
    }

    // ---------- the description ----------

    /** A wiki section heading is not a description. */
    @Test
    void theWikiHeadingsAreStripped() {
        assertEquals("", PatternIndex.descriptionOf(metadata("description",
                "Diagram (this article has no graphical representation)")));
        assertEquals("To model substitutes.", PatternIndex.descriptionOf(metadata("description",
                "Diagram | Intent: | To model substitutes.")));
        assertEquals("Plain prose survives.",
                PatternIndex.descriptionOf(metadata("description", "Plain prose survives.")));
    }

    /**
     * With nothing left, the scenarios stand in, and the competency questions never do (A4,
     * 1.156.0): the summary shows them under "Answers:" already, and ten patterns showed them
     * twice.
     */
    @Test
    void anEmptyDescriptionTakesTheScenariosNeverTheQuestions() {
        Map<String, Object> questionsOnly = metadata("description", "Diagram");
        questionsOnly.put("competency_questions", "What are the parts?");
        assertEquals("", PatternIndex.descriptionOf(questionsOnly));

        Map<String, Object> withScenarios = metadata("description", "Diagram");
        withScenarios.put("scenarios", "A car and its wheels.");
        withScenarios.put("competency_questions", "What are the parts?");
        assertEquals("A car and its wheels.", PatternIndex.descriptionOf(withScenarios));

        assertEquals("", PatternIndex.descriptionOf(metadata("description", "Diagram")));
    }

    /**
     * The wiki page's questions section is not a description either (A4, 1.156.0): two patterns
     * showed "Competency Questions: | ..." where a description belongs, one with its questions in
     * HTML list items.
     */
    @Test
    void theQuestionsSectionIsNotADescription() {
        assertEquals("", PatternIndex.descriptionOf(metadata("description",
                "Diagram | Competency Questions: | ...")));
        assertEquals("", PatternIndex.descriptionOf(metadata("description",
                "Diagram (this article has no graphical representation) | Competency Questions: "
                        + "| <li> What is the state?</li><li> Which is which?</li>")));
        assertEquals("Prose that mentions competency questions: stays.",
                PatternIndex.descriptionOf(metadata("description",
                        "Prose that mentions competency questions: stays.")));
    }

    /** The patterns whose source page states no description, so the library wrote one (A4). */
    static final String[] DESCRIPTIONS_WRITTEN = {"communities", "countingas",
        "food-recipe-ingredient-substitution-odp", "informationobjectsandrepresentationlanguages",
        "persons", "planconditions", "smarthome-featureofinterest", "smarthome-property",
        "smarthome-sensing", "smarthome-situation", "timeindexedclassification",
        "winstonpartwhole"};

    /**
     * A4 (1.156.0): no row of the shipped index has its competency questions for a description,
     * and each of the ten that had has one of its own.
     */
    @Test
    void noDescriptionRepeatsTheQuestions() throws Exception {
        String shipped = new String(Files.readAllBytes(
                new File(patternsDirectory(), "index.tsv").toPath()), StandardCharsets.UTF_8)
                .replace("\r\n", "\n");
        int description = 7;
        int questions = 8;
        List<String> repeating = new ArrayList<String>();
        Map<String, String> rows = rowsById(shipped);
        for (Map.Entry<String, String> row : rows.entrySet()) {
            String[] cells = row.getValue().split("\t", -1);
            if (!cells[questions].isEmpty() && cells[description].equals(cells[questions])) {
                repeating.add(row.getKey());
            }
        }
        assertEquals("[]", repeating.toString(), "description = competency questions");
        for (String id : DESCRIPTIONS_WRITTEN) {
            assertFalse(rows.get(id).split("\t", -1)[description].isEmpty(), id);
        }
    }

    /**
     * A4 (1.156.0): a description the library wrote says where it came from, as the questions it
     * wrote do, and the pattern's own header says it: its dcterms:description had the wiki
     * page's heading, "Diagram (this article has no graphical representation)".
     */
    @Test
    void aWrittenDescriptionSaysWhereItCameFromAndIsInThePattern() throws Exception {
        com.fasterxml.jackson.databind.ObjectMapper json =
                new com.fasterxml.jackson.databind.ObjectMapper();
        for (String id : DESCRIPTIONS_WRITTEN) {
            File folder = new File(patternsDirectory(), id);
            com.fasterxml.jackson.databind.JsonNode metadata =
                    json.readTree(new File(folder, "metadata.json"));
            String written = metadata.path("description").asText("");
            assertFalse(PatternIndex.descriptionOf(metadata(
                    "description", written)).isEmpty(), id + ": " + written);
            assertTrue(metadata.path("description_source").asText("").contains("source page"),
                    id + " says where its description came from");
            for (String file : new String[] {"pattern.owl", "pattern.ttl"}) {
                assertEquals(java.util.Collections.singletonList(written),
                        headerDescriptions(new File(folder, file)), id + "/" + file);
            }
        }
    }

    /**
     * Every row's description is what its metadata gives. The rebuild above compares no row whose
     * imports did not load - on 2026-11-28 seven of the ten A4 rewrote among them - and the
     * description column needs no import: this compares it on any machine.
     */
    @Test
    void everyDescriptionIsWhatItsMetadataGives() throws Exception {
        String shipped = new String(Files.readAllBytes(
                new File(patternsDirectory(), "index.tsv").toPath()), StandardCharsets.UTF_8)
                .replace("\r\n", "\n");
        com.fasterxml.jackson.databind.ObjectMapper json =
                new com.fasterxml.jackson.databind.ObjectMapper();
        List<String> differing = new ArrayList<String>();
        for (Map.Entry<String, String> row : rowsById(shipped).entrySet()) {
            @SuppressWarnings("unchecked")
            Map<String, Object> metadata = json.readValue(new File(new File(patternsDirectory(),
                    row.getKey()), "metadata.json"), Map.class);
            if (!PatternIndex.descriptionOf(metadata).equals(row.getValue().split("\t", -1)[7])) {
                differing.add(row.getKey());
            }
        }
        assertEquals("[]", differing.toString());
    }

    /** The dcterms:description values of a pattern file's header, its imports not asked for. */
    private static List<String> headerDescriptions(File file) throws Exception {
        org.semanticweb.owlapi.model.OWLOntologyManager manager =
                org.semanticweb.owlapi.apibinding.OWLManager.createOWLOntologyManager();
        manager.setOntologyLoaderConfiguration(manager.getOntologyLoaderConfiguration()
                .setMissingImportHandlingStrategy(
                        org.semanticweb.owlapi.model.MissingImportHandlingStrategy.SILENT));
        final org.semanticweb.owlapi.model.IRI nowhere = org.semanticweb.owlapi.model.IRI.create(
                new File(file.getParentFile(), "no-such-import.owl").toURI());
        manager.getIRIMappers().add(iri -> nowhere);
        org.semanticweb.owlapi.model.OWLOntology ontology =
                manager.loadOntologyFromOntologyDocument(file);
        List<String> values = new ArrayList<String>();
        for (org.semanticweb.owlapi.model.OWLAnnotation header : ontology.getAnnotations()) {
            if ("http://purl.org/dc/terms/description".equals(
                    header.getProperty().getIRI().toString())
                    && header.getValue() instanceof org.semanticweb.owlapi.model.OWLLiteral) {
                values.add(((org.semanticweb.owlapi.model.OWLLiteral) header.getValue())
                        .getLiteral());
            }
        }
        return values;
    }

    /** A cell cannot contain a tab or a newline, because the format is tab separated. */
    @Test
    void aCellIsFlattened() {
        assertEquals("a b c", PatternIndex.oneLine("a\tb\nc", "x"));
        assertEquals("a b", PatternIndex.oneLine("a      b", "x"));
        assertEquals("x", PatternIndex.oneLine("   ", "x"));
    }

    // ---------- duplicates ----------

    /** Two patterns with the same signature are the same pattern; the first id wins. */
    @Test
    void anIdenticalSignatureIsADuplicate() {
        Map<String, Map<String, Object>> metadata = new LinkedHashMap<String, Map<String, Object>>();
        metadata.put("zebra", metadata("pattern_iri", "http://example.org/z"));
        metadata.put("alpha", metadata("pattern_iri", "http://example.org/a"));
        Map<String, String> signatures = new LinkedHashMap<String, String>();
        signatures.put("zebra", "[http://x/A, http://x/B]");
        signatures.put("alpha", "[http://x/A, http://x/B]");

        Map<String, String> duplicates = PatternIndex.duplicatesIn(metadata, signatures);

        assertEquals("alpha", duplicates.get("zebra"));
        assertNull(duplicates.get("alpha"));
    }

    /** The same declared IRI is also a duplicate, even when the files differ. */
    @Test
    void theSameDeclaredIriIsADuplicate() {
        Map<String, Map<String, Object>> metadata = new LinkedHashMap<String, Map<String, Object>>();
        metadata.put("agentrole", metadata("pattern_iri", "http://odp.org/agentrole.owl"));
        metadata.put("agent-role", metadata("pattern_iri", "http://odp.org/agentrole.owl"));
        Map<String, String> signatures = new LinkedHashMap<String, String>();
        signatures.put("agentrole", "[http://x/A]");
        signatures.put("agent-role", "[http://x/A, http://x/B]");

        Map<String, String> duplicates = PatternIndex.duplicatesIn(metadata, signatures);

        assertEquals("agent-role", duplicates.get("agentrole"));
    }

    /**
     * Two machine-local paths are not evidence of anything.
     *
     * <p>Grouping on a {@code file:} IRI would relate patterns to each other purely because the
     * same harvest produced both, which is a relation about the harvest and not the patterns.
     */
    @Test
    void aFileIriIsNotEvidenceOfDuplication() {
        Map<String, Map<String, Object>> metadata = new LinkedHashMap<String, Map<String, Object>>();
        metadata.put("airline", metadata("pattern_iri", "file:///C:/x/Airline.owl"));
        metadata.put("ethnicgroup", metadata("pattern_iri", "file:///C:/x/Airline.owl"));
        Map<String, String> signatures = new LinkedHashMap<String, String>();
        signatures.put("airline", "[http://x/A]");
        signatures.put("ethnicgroup", "[http://x/B]");

        assertTrue(PatternIndex.duplicatesIn(metadata, signatures).isEmpty());
    }

    private static Map<String, Object> metadata(String key, String value) {
        Map<String, Object> one = new LinkedHashMap<String, Object>();
        one.put(key, value);
        return one;
    }

    /** The first differing line, which is what a developer needs when the index is stale. */
    private static String firstDifference(String shipped, String rebuilt) {
        String[] was = shipped.split("\n", -1);
        String[] now = rebuilt.split("\n", -1);
        for (int at = 0; at < Math.max(was.length, now.length); at++) {
            String left = at < was.length ? was[at] : "(no line)";
            String right = at < now.length ? now[at] : "(no line)";
            if (!left.equals(right)) {
                return "line " + (at + 1) + "\n  shipped : " + left + "\n  rebuilt : " + right;
            }
        }
        return "";
    }
}

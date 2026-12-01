package de.fizkarlsruhe.ise.ontoboard.sheet;

import com.fasterxml.jackson.core.util.DefaultIndenter;
import com.fasterxml.jackson.core.util.DefaultPrettyPrinter;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.File;
import java.io.IOException;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.functional.parser.OWLFunctionalSyntaxOWLParser;
import org.semanticweb.owlapi.functional.renderer.FunctionalSyntaxObjectRenderer;
import org.semanticweb.owlapi.io.StringDocumentSource;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyCreationException;
import org.semanticweb.owlapi.model.OWLOntologyManager;
import org.semanticweb.owlapi.util.DefaultPrefixManager;

/**
 * What each sheet's builds added to a graph, kept beside it as
 * {@code <graph file name>.ontoboard-built.json} (E6, 1.156.0; design note N17) - and what they
 * took away, until a later build finds it gone from the graph: an Undo of the build, or the graph
 * closed unsaved, brings it back, and it is still the sheet's to take away.
 *
 * <p>A build of the sheets only ever added. A label corrected in a sheet gave the individual a
 * second label, and nothing told which of the two the sheet had built (guide B, B-S6). Replacing
 * what a sheet built needs to know what it built, axiom for axiom, across sessions and across the
 * people who build the same graph - so the record is a file, committed with the project.
 *
 * <p>Per sheet, not per row: ROBOT builds a whole sheet at once, and building each row alone would
 * make every build as slow as its row-by-row fallback. The axioms are written in OWL functional
 * syntax with full IRIs - nothing to resolve, whatever prefixes the graph declares - and read back
 * through the OWL API's functional-syntax parser, so that what comes back equals what went in,
 * with its annotations, languages and datatypes. Sorted, one axiom a line, LF: the same record is
 * the same file on every machine, and git shows the axioms a build changed.
 */
public final class BuildRecord {

    /** What somebody opening the file reads first. */
    static final String ABOUT = "What each sheet's builds added to the graph beside this file, "
            + "kept by OntoBoard's Knowledge graph > Build from sheets... so that building a sheet "
            + "again can take away what the sheet no longer says. Commit it with the project.";

    /** The record's own version: a later OntoBoard that writes it otherwise says so. */
    private static final int VERSION = 1;

    private static final String SUFFIX = ".ontoboard-built.json";

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** By sheet, in order, so that the file is written in order. */
    private final Map<String, Set<OWLAxiom>> sheets = new TreeMap<String, Set<OWLAxiom>>();
    /**
     * What each sheet's builds took away, until a later build finds it gone from the graph: an
     * Undo, or a graph closed unsaved, brings it back, and the next build takes it away again
     * (the 1.156.0 review).
     */
    private final Map<String, Set<OWLAxiom>> takenAway = new TreeMap<String, Set<OWLAxiom>>();
    private final boolean exists;

    private BuildRecord(boolean exists) {
        this.exists = exists;
    }

    /** {@code kg/pizzabfo-kg.ttl} to {@code kg/pizzabfo-kg.ttl.ontoboard-built.json}. */
    public static File fileFor(File graphFile) {
        return new File(graphFile.getParentFile(), graphFile.getName() + SUFFIX);
    }

    /**
     * The record in the file; an empty one, which {@link #exists() does not exist}, when there is
     * no file - a graph built before 1.156.0, or never built.
     *
     * @throws IOException naming the file, and the sheet where it is its axioms, when it cannot be
     *         read: git's conflict markers, say, after two branches built the same graph
     */
    public static BuildRecord read(File recordFile) throws IOException {
        if (recordFile == null || !recordFile.isFile()) {
            return new BuildRecord(false);
        }
        JsonNode root;
        try {
            root = MAPPER.readTree(recordFile);
        } catch (IOException | RuntimeException unreadable) {
            throw new IOException(recordFile.getName() + " is not a record OntoBoard can read: "
                    + firstLineOf(unreadable), unreadable);
        }
        if (root == null || !root.isObject()) {
            throw new IOException(recordFile.getName() + " is not a record OntoBoard can read: "
                    + "it holds no JSON object.");
        }
        JsonNode version = root.get("version");
        if (version != null && version.asInt(VERSION) > VERSION) {
            throw new IOException(recordFile.getName() + " was written by a later OntoBoard "
                    + "(its version " + version.asText() + "; this one reads " + VERSION + ").");
        }
        BuildRecord record = new BuildRecord(true);
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        readSheets(recordFile, root.get("sheets"), "sheets", "added", record.sheets, manager);
        readSheets(recordFile, root.get("takenAway"), "takenAway", "took away", record.takenAway,
                manager);
        return record;
    }

    /** One list by sheet - what the sheets added, or what they took away - into {@code into}. */
    private static void readSheets(File recordFile, JsonNode listed, String key, String did,
            Map<String, Set<OWLAxiom>> into, OWLOntologyManager manager) throws IOException {
        if (listed == null || listed.isNull()) {
            return;
        }
        if (!listed.isObject()) {
            throw new IOException(recordFile.getName() + " is not a record OntoBoard can read: "
                    + "its \"" + key + "\" are not listed by sheet.");
        }
        for (Iterator<Map.Entry<String, JsonNode>> each = listed.fields(); each.hasNext();) {
            Map.Entry<String, JsonNode> sheet = each.next();
            List<String> axioms = new ArrayList<String>();
            if (sheet.getValue().isArray()) {
                for (JsonNode axiom : sheet.getValue()) {
                    if (axiom.isTextual()) {
                        axioms.add(axiom.asText());
                    } else {
                        axioms = null;
                        break;
                    }
                }
            }
            if (axioms == null || !sheet.getValue().isArray()) {
                throw new IOException(recordFile.getName() + ": what " + sheet.getKey() + " "
                        + did + " is not a list of axioms.");
            }
            try {
                into.put(sheet.getKey(), parse(axioms, manager));
            } catch (IOException | RuntimeException unparsed) {
                throw new IOException(recordFile.getName() + ": what " + sheet.getKey() + " "
                        + did + " could not be read as OWL: " + firstLineOf(unparsed), unparsed);
            }
        }
    }

    /** A record with nothing in it, for a graph that keeps none: one never saved to a file. */
    public static BuildRecord none() {
        return new BuildRecord(false);
    }

    /** The same record, to be changed without changing this one. */
    public BuildRecord copy() {
        BuildRecord copy = new BuildRecord(exists);
        for (Map.Entry<String, Set<OWLAxiom>> sheet : sheets.entrySet()) {
            copy.sheets.put(sheet.getKey(), new LinkedHashSet<OWLAxiom>(sheet.getValue()));
        }
        for (Map.Entry<String, Set<OWLAxiom>> sheet : takenAway.entrySet()) {
            copy.takenAway.put(sheet.getKey(), new LinkedHashSet<OWLAxiom>(sheet.getValue()));
        }
        return copy;
    }

    /** Whether the record was read from a file, rather than started because there was none. */
    public boolean exists() {
        return exists;
    }

    /** The sheets it holds additions of, in order. */
    public Set<String> sheets() {
        return Collections.unmodifiableSet(sheets.keySet());
    }

    /** What the sheet's builds added; empty for a sheet the record does not hold. */
    public Set<OWLAxiom> addedBy(String sheet) {
        Set<OWLAxiom> axioms = sheets.get(sheet);
        return axioms == null ? Collections.<OWLAxiom>emptySet()
                : Collections.unmodifiableSet(axioms);
    }

    /** Sets what the sheet's builds added; an empty set takes the sheet out of the record. */
    public void setAddedBy(String sheet, Set<OWLAxiom> axioms) {
        if (axioms == null || axioms.isEmpty()) {
            sheets.remove(sheet);
        } else {
            sheets.put(sheet, new LinkedHashSet<OWLAxiom>(axioms));
        }
    }

    /** What the sheet's builds took away, kept until a later build finds it gone from the graph. */
    public Set<OWLAxiom> takenAwayBy(String sheet) {
        Set<OWLAxiom> axioms = takenAway.get(sheet);
        return axioms == null ? Collections.<OWLAxiom>emptySet()
                : Collections.unmodifiableSet(axioms);
    }

    /** The sheets whose builds took something away that the record still keeps, in order. */
    public Set<String> sheetsThatTookAway() {
        return Collections.unmodifiableSet(takenAway.keySet());
    }

    /** Sets what the sheet's builds took away; an empty set takes the sheet out of that list. */
    public void setTakenAwayBy(String sheet, Set<OWLAxiom> axioms) {
        if (axioms == null || axioms.isEmpty()) {
            takenAway.remove(sheet);
        } else {
            takenAway.put(sheet, new LinkedHashSet<OWLAxiom>(axioms));
        }
    }

    /** Whether the other record holds the same, sheet for sheet and axiom for axiom. */
    public boolean sameAs(BuildRecord other) {
        return other != null && sheets.equals(other.sheets) && takenAway.equals(other.takenAway);
    }

    /** Writes the record: UTF-8, LF, the sheets in order and each one's axioms in order. */
    public void write(File recordFile) throws IOException {
        ObjectNode root = MAPPER.createObjectNode();
        root.put("about", ABOUT);
        root.put("version", VERSION);
        ObjectNode listed = root.putObject("sheets");
        OWLOntology scratch;
        try {
            scratch = OWLManager.createOWLOntologyManager().createOntology();
        } catch (OWLOntologyCreationException cannot) {
            throw new IOException("could not write " + recordFile.getName() + ": "
                    + firstLineOf(cannot), cannot);
        }
        writeSheets(listed, sheets, scratch);
        if (!takenAway.isEmpty()) {
            writeSheets(root.putObject("takenAway"), takenAway, scratch);
        }
        // One value a line, and LF whatever the machine: Jackson's own indenter takes the
        // system's line ending, and writes a list on a single line.
        DefaultIndenter lf = new DefaultIndenter("  ", "\n");
        DefaultPrettyPrinter printer = new DefaultPrettyPrinter();
        printer.indentObjectsWith(lf);
        printer.indentArraysWith(lf);
        String text = MAPPER.writer(printer).writeValueAsString(root) + "\n";
        File folder = recordFile.getAbsoluteFile().getParentFile();
        if (folder != null && !folder.isDirectory() && !folder.mkdirs()) {
            throw new IOException("could not create " + folder);
        }
        Files.write(recordFile.toPath(), text.getBytes(StandardCharsets.UTF_8));
    }

    /** Each sheet's axioms, sorted, one a line. */
    private static void writeSheets(ObjectNode into, Map<String, Set<OWLAxiom>> bySheet,
            OWLOntology scratch) {
        for (Map.Entry<String, Set<OWLAxiom>> sheet : bySheet.entrySet()) {
            List<String> axioms = new ArrayList<String>();
            for (OWLAxiom axiom : sheet.getValue()) {
                axioms.add(render(axiom, scratch));
            }
            Collections.sort(axioms);
            ArrayNode each = into.putArray(sheet.getKey());
            for (String axiom : axioms) {
                each.add(axiom);
            }
        }
    }

    /** The axiom in functional syntax, every IRI written whole. */
    static String render(OWLAxiom axiom, OWLOntology scratch) {
        StringWriter text = new StringWriter();
        FunctionalSyntaxObjectRenderer renderer = new FunctionalSyntaxObjectRenderer(scratch, text);
        DefaultPrefixManager none = new DefaultPrefixManager();
        none.clear();
        renderer.setPrefixManager(none);
        axiom.accept(renderer);
        return text.toString().trim();
    }

    /** The axioms back, through the OWL API's functional-syntax parser. */
    private static Set<OWLAxiom> parse(List<String> axioms, OWLOntologyManager manager)
            throws IOException {
        Set<OWLAxiom> parsed = new LinkedHashSet<OWLAxiom>();
        if (axioms.isEmpty()) {
            return parsed;
        }
        StringBuilder document = new StringBuilder("Ontology(\n");
        for (String axiom : axioms) {
            document.append(axiom).append('\n');
        }
        document.append(")\n");
        OWLOntology ontology;
        try {
            ontology = manager.createOntology();
        } catch (OWLOntologyCreationException cannot) {
            throw new IOException(firstLineOf(cannot), cannot);
        }
        try {
            new OWLFunctionalSyntaxOWLParser().parse(
                    new StringDocumentSource(document.toString()), ontology,
                    manager.getOntologyLoaderConfiguration());
            parsed.addAll(ontology.getAxioms());
        } finally {
            manager.removeOntology(ontology);
        }
        return parsed;
    }

    private static String firstLineOf(Throwable failure) {
        String said = failure.getMessage();
        if (said == null || said.trim().isEmpty()) {
            return failure.getClass().getSimpleName();
        }
        said = said.trim();
        int end = said.indexOf('\n');
        return (end < 0 ? said : said.substring(0, end)).trim();
    }
}

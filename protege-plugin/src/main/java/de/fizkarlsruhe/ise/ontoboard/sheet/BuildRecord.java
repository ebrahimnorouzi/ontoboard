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
 * {@code <graph file name>.ontoboard-built.json} (E6, 1.156.0; design note N17).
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
        JsonNode sheets = root.get("sheets");
        if (sheets == null || sheets.isNull()) {
            return record;
        }
        if (!sheets.isObject()) {
            throw new IOException(recordFile.getName() + " is not a record OntoBoard can read: "
                    + "its \"sheets\" are not listed by sheet.");
        }
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        for (Iterator<Map.Entry<String, JsonNode>> each = sheets.fields(); each.hasNext();) {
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
                throw new IOException(recordFile.getName() + ": what " + sheet.getKey()
                        + " added is not a list of axioms.");
            }
            try {
                record.sheets.put(sheet.getKey(), parse(axioms, manager));
            } catch (IOException | RuntimeException unparsed) {
                throw new IOException(recordFile.getName() + ": what " + sheet.getKey()
                        + " added could not be read as OWL: " + firstLineOf(unparsed), unparsed);
            }
        }
        return record;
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
        for (Map.Entry<String, Set<OWLAxiom>> sheet : sheets.entrySet()) {
            List<String> axioms = new ArrayList<String>();
            for (OWLAxiom axiom : sheet.getValue()) {
                axioms.add(render(axiom, scratch));
            }
            Collections.sort(axioms);
            ArrayNode each = listed.putArray(sheet.getKey());
            for (String axiom : axioms) {
                each.add(axiom);
            }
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

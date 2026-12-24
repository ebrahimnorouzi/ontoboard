package de.fizkarlsruhe.ise.ontoboard.assistant.history;

import de.fizkarlsruhe.ise.ontoboard.assistant.connect.ConnectionKind;
import de.fizkarlsruhe.ise.ontoboard.assistant.project.ProjectFolder;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.ProposedSheetChange;
import de.fizkarlsruhe.ise.ontoboard.robot.TemplateSheet;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLEntity;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.parameters.Imports;

/**
 * The decisions of a project's saved conversations summed up (C7, 1.158.0): History's first entry.
 * Read from the tables beside the conversations when asked - the person's own kept private in
 * {@code conversations/}, and everyone's released in {@code conversations/released/} - and nothing
 * kept beside them, so a colleague's conversations that arrive by git, or a file deleted, count at
 * once.
 *
 * <p>A table cut short, edited by hand or not in UTF-8 is counted as far as it reads, and named with
 * why; a conversation saved before 1.158.0 has no table, and is named as not counted.
 */
public final class DecisionSummary {

    public static final String TITLE = "All conversations: the decisions";

    /** The decisions as the tables word them, in the order they are counted and shown. */
    public static final List<String> DECISIONS = Collections.unmodifiableList(Arrays.asList(
            "accepted", "rejected", "revision asked", "cannot be applied", "not decided"));

    static final String NOTHING_SAVED = "Decisions are kept while Settings > \"Save conversations"
            + " in this project\" is on: beside each saved conversation, a table of what became of"
            + " each suggestion - accepted, rejected or revised - which model made it, and when."
            + " This entry sums them up, and Copy as TSV gives every row to a spreadsheet.";

    /**
     * The column Copy as TSV adds after the tables' own (N7): "yes" or "no" for an accepted change,
     * checked against the ontology open now; empty for the others, or when nothing was checked.
     */
    public static final String IN_EFFECT = "in effect now";

    /** An IRI as {@link DecisionTable#render} writes one outside the standard vocabulary. */
    private static final Pattern IRI_IN_RENDERING = Pattern.compile("<([^<>\\s\"]+)>");

    /** A cell as {@link ProposedSheetChange#where} names it: "row 4 of pizzas, Toppings". */
    private static final Pattern CELL_WHERE = Pattern.compile("^row (\\d{1,9}) of (.+?), (.+)$");

    /** A new row as it names one: "the new row "hawaii" of pizzas"; "a new row of" before 1.160.0. */
    private static final Pattern ROW_WHERE =
            Pattern.compile("^(?:a new row|the new row \".*\") of (.+)$");

    /** The kinds of card that change files, not axioms, as {@code Proposal#kind} words them. */
    private static final String TEST_KIND = "Write a test";
    private static final String SHEET_KIND = "Change a sheet";

    private static final String NOT_RECORDED = "not recorded";
    private static final int WIDEST_NAME = 60;

    private final List<File> counted = new ArrayList<File>();
    private final List<File> older = new ArrayList<File>();
    private final Map<File, String> unreadable = new LinkedHashMap<File, String>();
    private final List<Map<String, String>> rows = new ArrayList<Map<String, String>>();
    private final List<String> decisionNames = new ArrayList<String>(DECISIONS);
    private File releasedDirectory;
    private int keptPrivate;
    private int releasedCount;
    /** Null until {@link #checkedAgainst}. */
    private String checkedName;
    private int stillInEffect;
    private int undoneSince;
    private int testsRemoved;
    private int sheetsChanged;
    private int notFound;
    private int nothingToCheck;

    private DecisionSummary() {
    }

    /** Every table of this project's conversations, read now; an empty summary without a folder. */
    public static DecisionSummary of(ProjectFolder folder) {
        DecisionSummary summary = new DecisionSummary();
        if (folder == null) {
            return summary;
        }
        summary.releasedDirectory =
                folder.conversationsDirectory(ProjectFolder.ConversationSharing.RELEASED);
        List<File> tables = new ArrayList<File>();
        List<File> markdown = new ArrayList<File>();
        for (File directory : new File[] {folder.conversationsDirectory(),
            summary.releasedDirectory}) {
            File[] files = directory.listFiles(File::isFile);
            if (files == null) {
                continue;
            }
            for (File file : files) {
                if (file.getName().endsWith(".tsv")) {
                    tables.add(file);
                } else if (file.getName().endsWith(".md")) {
                    markdown.add(file);
                }
            }
        }
        // Newest first, as History lists the conversations: their names start with when.
        Collections.sort(tables, (a, b) -> b.getName().compareTo(a.getName()));
        Collections.sort(markdown, (a, b) -> b.getName().compareTo(a.getName()));
        for (File conversation : markdown) {
            if (!ConversationLog.tableOf(conversation).isFile()) {
                summary.older.add(conversation);
            }
        }
        for (File table : tables) {
            summary.read(table);
        }
        return summary;
    }

    private void read(File table) {
        byte[] bytes;
        try {
            bytes = Files.readAllBytes(table.toPath());
        } catch (IOException unread) {
            unreadable.put(table, "It could not be read (" + unread.getMessage() + "), so it is"
                    + " not counted.");
            return;
        }
        List<String> problems = new ArrayList<String>();
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException notUtf8) {
            // Saved again by a program that chose another encoding: the counts hold, a word may not.
            text = new String(bytes, StandardCharsets.UTF_8);
            problems.add("It is not UTF-8, so a character in it may read wrong");
        }
        List<Map<String, String>> read = DecisionTable.read(text, problems);
        boolean isReleased = isReleased(table);
        for (Map<String, String> row : read) {
            Map<String, String> withFile = new LinkedHashMap<String, String>();
            withFile.put("file", table.getName());
            withFile.put("released", isReleased ? "yes" : "no");
            withFile.putAll(row);
            rows.add(withFile);
            String decision = decisionOf(withFile);
            if (!decisionNames.contains(decision)) {
                decisionNames.add(decision);
            }
        }
        counted.add(table);
        if (isReleased) {
            releasedCount++;
        } else {
            keptPrivate++;
        }
        if (!problems.isEmpty()) {
            StringBuilder why = new StringBuilder();
            for (String problem : problems) {
                why.append(why.length() == 0 ? problem
                        : "; " + Character.toLowerCase(problem.charAt(0)) + problem.substring(1));
            }
            unreadable.put(table, why + "; " + count(read.size(), "row")
                    + (read.size() == 1 ? " is" : " are") + " counted.");
        }
    }

    /** {@link #checkedAgainst(OWLOntology, String, File, File)} with no project's files to read. */
    public DecisionSummary checkedAgainst(OWLOntology ontology, String name) {
        return checkedAgainst(ontology, name, null, null);
    }

    /**
     * Each accepted change checked against this ontology and its imports (C7, N7): still in effect
     * while every axiom it added is there and none it removed is, annotations aside. Undo is
     * Protégé's, and the assistant is not told what it took back: the ontology at the time of
     * asking says what stayed. A change written again in other words reads as undone.
     *
     * <p>A test and a sheet change are in files, not axioms (1.160.0, M9, M15): a test is in effect
     * while its file is in the project's src/sparql, a cell while the saved sheet holds what the
     * card wrote at the row it named, a new row while a row of the saved sheet holds its cells.
     *
     * @param name what the summary calls the ontology, as {@link #nameOf} does; null for that
     * @param projectRoot the project around the ontology, whose src/sparql holds the tests; null
     *     for none
     * @param sheetsFolder the folder of the project's sheets, as the Sheets tab finds it; null for
     *     none
     */
    public DecisionSummary checkedAgainst(OWLOntology ontology, String name, File projectRoot,
            File sheetsFolder) {
        checkedName = name == null ? nameOf(ontology) : name;
        stillInEffect = 0;
        undoneSince = 0;
        testsRemoved = 0;
        sheetsChanged = 0;
        notFound = 0;
        nothingToCheck = 0;
        Map<String, Set<String>> around = new HashMap<String, Set<String>>();
        Map<String, List<List<String>>> sheets = new HashMap<String, List<List<String>>>();
        for (Map<String, String> row : rows) {
            if (!DECISIONS.get(0).equals(decisionOf(row))) {
                row.put(IN_EFFECT, "");
                continue;
            }
            if (TEST_KIND.equals(row.get("kind"))) {
                testFile(row, projectRoot);
                continue;
            }
            if (SHEET_KIND.equals(row.get("kind"))) {
                sheetChange(row, sheetsFolder, sheets);
                continue;
            }
            List<String> adds = axioms(row.get("adds"));
            List<String> removes = axioms(row.get("removes"));
            if (adds.isEmpty() && removes.isEmpty()) {
                // A table edited by hand: nothing to tell by.
                row.put(IN_EFFECT, "");
                nothingToCheck++;
                continue;
            }
            boolean inEffect = true;
            for (int i = 0; inEffect && i < adds.size(); i++) {
                inEffect = holds(ontology, adds.get(i), row.get("iri"), around);
            }
            for (int i = 0; inEffect && i < removes.size(); i++) {
                inEffect = !holds(ontology, removes.get(i), row.get("iri"), around);
            }
            row.put(IN_EFFECT, inEffect ? "yes" : "no");
            if (inEffect) {
                stillInEffect++;
            } else {
                undoneSince++;
            }
        }
        return this;
    }

    /** An accepted test (M9): in effect while its file is in the project; else removed since. */
    private void testFile(Map<String, String> row, File projectRoot) {
        String path = row.get("now") == null ? "" : row.get("now").trim();
        if (projectRoot == null || !path.startsWith("src/sparql/") || path.contains("..")) {
            row.put(IN_EFFECT, "");
            notFound++;
            return;
        }
        boolean there = new File(projectRoot, path).isFile();
        row.put(IN_EFFECT, there ? "yes" : "no");
        if (there) {
            stillInEffect++;
        } else {
            testsRemoved++;
        }
    }

    /**
     * An accepted sheet change (M15), read in the saved sheet: a cell at the row the card named,
     * a new row anywhere among the data rows. Unsaved edits in the Sheets tab are not seen.
     */
    private void sheetChange(Map<String, String> row, File folder,
            Map<String, List<List<String>>> sheets) {
        String where = row.get("term") == null ? "" : row.get("term").trim();
        String now = row.get("now") == null ? "" : row.get("now");
        Matcher cell = CELL_WHERE.matcher(where);
        Matcher added = ROW_WHERE.matcher(where);
        boolean isCell = cell.matches();
        boolean isRow = !isCell && added.matches();
        String sheet = isCell ? cell.group(2) : isRow ? added.group(1) : null;
        List<List<String>> read = sheet == null ? null : sheetRows(folder, sheet, sheets);
        if (read == null || read.isEmpty()) {
            row.put(IN_EFFECT, "");
            notFound++;
            return;
        }
        boolean holds = isCell ? cellHolds(read, Integer.parseInt(cell.group(1)), cell.group(3),
                now) : rowHeld(read, cellsOf(now));
        row.put(IN_EFFECT, holds ? "yes" : "no");
        if (holds) {
            stillInEffect++;
        } else {
            sheetsChanged++;
        }
    }

    /** The rows of the sheet of this name in the folder, as its file holds them; null for none. */
    private static List<List<String>> sheetRows(File folder, String sheet,
            Map<String, List<List<String>>> sheets) {
        if (sheets.containsKey(sheet)) {
            return sheets.get(sheet);
        }
        List<List<String>> rows = null;
        File[] files = folder == null ? null : folder.listFiles(File::isFile);
        for (int i = 0; files != null && i < files.length; i++) {
            String file = files[i].getName();
            String lower = file.toLowerCase(Locale.ROOT);
            if ((lower.endsWith(".tsv") || lower.endsWith(".csv"))
                    && file.substring(0, file.lastIndexOf('.')).equals(sheet)) {
                try {
                    rows = TemplateSheet.read(files[i]);
                } catch (RuntimeException unreadable) {
                    rows = null;
                }
                break;
            }
        }
        sheets.put(sheet, rows);
        return rows;
    }

    /** Whether row {@code number}, as a spreadsheet numbers it, holds {@code now} under heading. */
    private static boolean cellHolds(List<List<String>> rows, int number, String heading,
            String now) {
        int column = columnOf(rows.get(0), heading);
        if (column < 0 || number < 1 || number > rows.size()) {
            return false;
        }
        List<String> cells = rows.get(number - 1);
        return column < cells.size() && ProposedSheetChange.oneLine(cells.get(column))
                .equals(ProposedSheetChange.oneLine(now));
    }

    /** Whether a data row - from the third, under the two heading rows - holds all these cells. */
    private static boolean rowHeld(List<List<String>> rows, Map<String, String> cells) {
        Map<Integer, String> wanted = new LinkedHashMap<Integer, String>();
        for (Map.Entry<String, String> cell : cells.entrySet()) {
            int column = columnOf(rows.get(0), cell.getKey());
            if (column < 0) {
                return false;
            }
            wanted.put(column, cell.getValue());
        }
        for (int at = 2; !wanted.isEmpty() && at < rows.size(); at++) {
            List<String> row = rows.get(at);
            boolean all = true;
            for (Map.Entry<Integer, String> cell : wanted.entrySet()) {
                String held = cell.getKey() < row.size() ? row.get(cell.getKey()) : "";
                if (!ProposedSheetChange.oneLine(held).equals(cell.getValue())) {
                    all = false;
                    break;
                }
            }
            if (all) {
                return true;
            }
        }
        return false;
    }

    /** The column under this heading, as the Sheets tab matches one; -1 for none. */
    private static int columnOf(List<String> headings, String heading) {
        for (int at = 0; at < headings.size(); at++) {
            if (headings.get(at) != null && headings.get(at).trim().equals(heading.trim())) {
                return at;
            }
        }
        return -1;
    }

    /** "Label: hawaii | Kind: ex:Pizza", as {@link ProposedSheetChange#cellsText} wrote it. */
    private static Map<String, String> cellsOf(String now) {
        Map<String, String> cells = new LinkedHashMap<String, String>();
        for (String line : now.split(" \\| ")) {
            int colon = line.indexOf(": ");
            String heading = colon >= 0 ? line.substring(0, colon)
                    : line.trim().endsWith(":") ? line.trim().substring(0, line.trim().length() - 1)
                    : null;
            if (heading != null && !heading.trim().isEmpty()) {
                cells.put(heading.trim(), colon >= 0 ? line.substring(colon + 2).trim() : "");
            }
        }
        return cells;
    }

    /**
     * What the summary calls an ontology: its file's name, else its IRI, else "no IRI, not saved"
     * - an ontology need not have an IRI.
     */
    public static String nameOf(OWLOntology ontology) {
        try {
            IRI document = ontology.getOWLOntologyManager().getOntologyDocumentIRI(ontology);
            if (document != null && "file".equalsIgnoreCase(document.getScheme())) {
                return new File(document.toURI()).getName();
            }
        } catch (RuntimeException notAFile) {
            // A file IRI Java cannot read as a path: named by the ontology's IRI below.
        }
        return ontology.getOntologyID().getOntologyIRI().isPresent()
                ? ontology.getOntologyID().getOntologyIRI().get().toString() : "no IRI, not saved";
    }

    /** The axioms of an {@code adds} or {@code removes} value, one per line. */
    private static List<String> axioms(String value) {
        List<String> axioms = new ArrayList<String>();
        if (value != null) {
            for (String line : value.split("\r?\n")) {
                if (!line.trim().isEmpty()) {
                    axioms.add(line.trim());
                }
            }
        }
        return axioms;
    }

    /**
     * Whether the ontology or an import holds this axiom, as {@link DecisionTable#render} wrote
     * it. Only the axioms that name its IRIs are rendered - the row's term first - each IRI once.
     */
    private static boolean holds(OWLOntology ontology, String axiom, String term,
            Map<String, Set<String>> around) {
        List<String> iris = new ArrayList<String>();
        if (term != null && !term.trim().isEmpty()) {
            iris.add(term.trim());
        }
        Matcher named = IRI_IN_RENDERING.matcher(axiom);
        while (named.find()) {
            if (!iris.contains(named.group(1))) {
                iris.add(named.group(1));
            }
        }
        String wanted = plain(axiom);
        if (iris.isEmpty()) {
            // Only the standard vocabulary: every axiom, once.
            return around.computeIfAbsent("", all -> renderedAll(ontology)).contains(wanted);
        }
        for (String iri : iris) {
            if (around.computeIfAbsent(iri, key -> renderedAround(ontology, IRI.create(key)))
                    .contains(wanted)) {
                return true;
            }
        }
        return false;
    }

    /**
     * A rendering with each xsd:string written as the plain literal it is equal to in OWL 2. The
     * assistant writes "text"^^xsd:string; the file has it without the datatype, and Protégé
     * 5.6.9's OWL API (4.5.29) reads it back as a plain literal, "text" - a definition saved and
     * opened again read as undone (Task 19's hand check).
     */
    static String plain(String rendering) {
        return rendering.replace("\"^^xsd:string", "\"");
    }

    /** Every axiom of the ontology and its imports that names this IRI, rendered. */
    private static Set<String> renderedAround(OWLOntology ontology, IRI iri) {
        Set<String> rendered = new HashSet<String>();
        Set<OWLEntity> entities = ontology.getEntitiesInSignature(iri, Imports.INCLUDED);
        for (OWLOntology part : ontology.getImportsClosure()) {
            for (OWLEntity entity : entities) {
                for (OWLAxiom axiom : part.getReferencingAxioms(entity)) {
                    rendered.add(plain(DecisionTable.render(axiom)));
                }
            }
            for (OWLAxiom axiom : part.getAnnotationAssertionAxioms(iri)) {
                rendered.add(plain(DecisionTable.render(axiom)));
            }
        }
        return rendered;
    }

    private static Set<String> renderedAll(OWLOntology ontology) {
        Set<String> rendered = new HashSet<String>();
        for (OWLOntology part : ontology.getImportsClosure()) {
            for (OWLAxiom axiom : part.getAxioms()) {
                rendered.add(plain(DecisionTable.render(axiom)));
            }
        }
        return rendered;
    }

    /** The tables whose rows are counted, newest first; one read in part among them. */
    public List<File> counted() {
        return Collections.unmodifiableList(counted);
    }

    /** Conversations saved before 1.158.0, which have no table: named, not counted. */
    public List<File> older() {
        return Collections.unmodifiableList(older);
    }

    /** A table read in part, or not at all, and why. */
    public Map<File, String> unreadable() {
        return Collections.unmodifiableMap(unreadable);
    }

    public int proposals() {
        return rows.size();
    }

    /** How many of each decision, in {@link #DECISIONS}' order, then any other a table holds. */
    public Map<String, Integer> decisions() {
        Map<String, Integer> counts = zeros();
        for (Map<String, String> row : rows) {
            counts.merge(decisionOf(row), 1, Integer::sum);
        }
        return counts;
    }

    /** The decisions by the kind of change, the most proposed first. */
    public Map<String, Map<String, Integer>> byKind() {
        return by("kind", false);
    }

    /** The decisions by the model that proposed them, "qwen2.5:7b (ollama)", the most first. */
    public Map<String, Map<String, Integer>> byModel() {
        return by("model", true);
    }

    private Map<String, Map<String, Integer>> by(String column, boolean model) {
        Map<String, Map<String, Integer>> groups = new LinkedHashMap<String, Map<String, Integer>>();
        for (Map<String, String> row : rows) {
            String value = row.get(column) == null ? "" : row.get(column).trim();
            String name = value.isEmpty() ? NOT_RECORDED : model ? modelName(value) : value;
            groups.computeIfAbsent(name, key -> zeros()).merge(decisionOf(row), 1, Integer::sum);
        }
        List<Map.Entry<String, Map<String, Integer>>> entries =
                new ArrayList<Map.Entry<String, Map<String, Integer>>>(groups.entrySet());
        entries.sort((a, b) -> {
            int most = Integer.compare(total(b.getValue()), total(a.getValue()));
            return most != 0 ? most : a.getKey().compareToIgnoreCase(b.getKey());
        });
        Map<String, Map<String, Integer>> sorted =
                new LinkedHashMap<String, Map<String, Integer>>();
        for (Map.Entry<String, Map<String, Integer>> entry : entries) {
            sorted.put(entry.getKey(), entry.getValue());
        }
        return sorted;
    }

    /** "ollama qwen2.5:7b", as a turn names its model, shown as "qwen2.5:7b (ollama)". */
    static String modelName(String model) {
        int space = model.indexOf(' ');
        if (space > 0) {
            String kind = model.substring(0, space);
            for (ConnectionKind known : ConnectionKind.values()) {
                if (known.getId().equalsIgnoreCase(kind)) {
                    return model.substring(space + 1).trim() + " (" + known.getId() + ")";
                }
            }
        }
        // A connection's own name, where the model was not known: as it is.
        return model;
    }

    /** The summary as History shows it, in a monospaced font. */
    public String text() {
        StringBuilder out = new StringBuilder(TITLE).append("\n\n");
        if (counted.isEmpty()) {
            out.append(older.isEmpty() && unreadable.isEmpty() ? NOTHING_SAVED
                    : "No conversation could be counted yet.").append('\n');
        } else {
            out.append(conversations()).append('\n');
            Map<String, Integer> decisions = decisions();
            if (rows.isEmpty()) {
                out.append("No proposals in them yet.\n");
            } else {
                out.append(count(rows.size(), "proposal")).append(": ")
                        .append(words(decisions)).append(".\n");
                String checked = checked();
                if (checked != null) {
                    out.append(checked);
                }
                out.append('\n');
                table(out, "By kind", byKind(), decisions);
                out.append('\n');
                table(out, "By model", byModel(), decisions);
            }
        }
        if (!older.isEmpty()) {
            out.append('\n').append("Not counted: ")
                    .append(count(older.size(), "conversation"))
                    .append(" saved before 1.158.0, without a table of decisions:\n");
            for (File conversation : older) {
                out.append("  ").append(shownPath(conversation)).append('\n');
            }
        }
        if (!unreadable.isEmpty()) {
            out.append('\n').append("Not read in full:\n");
            for (Map.Entry<File, String> entry : unreadable.entrySet()) {
                out.append("  ").append(shownPath(entry.getKey())).append(":\n    ")
                        .append(entry.getValue()).append('\n');
            }
        }
        return out.toString();
    }

    /**
     * Every row counted, newest table first, as a table for a spreadsheet: its {@code file} and
     * whether it is {@code released} first, then {@link DecisionTable#COLUMNS}, then
     * {@link #IN_EFFECT}, then any other column a table has.
     */
    public String tsv() {
        Set<String> columns = new LinkedHashSet<String>(Arrays.asList("file", "released"));
        columns.addAll(DecisionTable.COLUMNS);
        // There when nothing was checked too, empty: a script reads the same columns either way.
        columns.add(IN_EFFECT);
        for (Map<String, String> row : rows) {
            columns.addAll(row.keySet());
        }
        return DecisionTable.text(new ArrayList<String>(columns), rows);
    }

    /**
     * "Checked against the ontology open now (pizza-edit.owl):" and how many accepted changes are
     * still in effect, on a line of its own; null when nothing was checked or accepted.
     */
    private String checked() {
        int accepted = stillInEffect + undoneSince + testsRemoved + sheetsChanged + notFound
                + nothingToCheck;
        if (checkedName == null || accepted == 0) {
            return null;
        }
        List<String> parts = new ArrayList<String>();
        parts.add(stillInEffect + " still in effect");
        if (undoneSince > 0) {
            parts.add(undoneSince + " undone or changed since");
        }
        if (testsRemoved > 0) {
            parts.add(count(testsRemoved, "test file") + " removed since");
        }
        if (sheetsChanged > 0) {
            parts.add(count(sheetsChanged, "sheet change") + " not in the saved sheet"
                    + (sheetsChanged == 1 ? "" : "s"));
        }
        StringBuilder line = new StringBuilder("Checked against the ontology open now (")
                .append(checkedName).append("):\nof ").append(accepted).append(" accepted, ");
        for (int i = 0; i < parts.size(); i++) {
            line.append(i == 0 ? "" : i == parts.size() - 1 ? " and " : ", ").append(parts.get(i));
        }
        if (notFound > 0) {
            line.append("; ").append(notFound).append(notFound == 1
                    ? " could not be checked: the file it changed was not found"
                    : " could not be checked: the files they changed were not found");
        }
        if (nothingToCheck > 0) {
            line.append("; ").append(nothingToCheck)
                    .append(nothingToCheck == 1 ? " records" : " record")
                    .append(" no axioms to check");
        }
        return line.append(".\n").toString();
    }

    private String conversations() {
        String said = count(counted.size(), "conversation") + " counted";
        if (releasedCount == 0) {
            return said + ", kept private.";
        }
        if (keptPrivate == 0) {
            return said + ", released with the project.";
        }
        return said + ": " + keptPrivate + " kept private and " + releasedCount
                + " released with the project.";
    }

    /** "3 accepted, 1 rejected": the decisions that happened, in their order. */
    private static String words(Map<String, Integer> counts) {
        List<String> words = new ArrayList<String>();
        for (Map.Entry<String, Integer> entry : counts.entrySet()) {
            if (entry.getValue() > 0) {
                words.add(entry.getValue() + " " + entry.getKey());
            }
        }
        return String.join(", ", words);
    }

    /** An aligned table: a column per decision that happened at all, numbers to the right. */
    private static void table(StringBuilder out, String heading,
            Map<String, Map<String, Integer>> groups, Map<String, Integer> decisions) {
        List<String> shown = new ArrayList<String>();
        for (Map.Entry<String, Integer> entry : decisions.entrySet()) {
            if (entry.getValue() > 0) {
                shown.add(entry.getKey());
            }
        }
        int width = heading.length();
        for (String name : groups.keySet()) {
            width = Math.max(width, Math.min(WIDEST_NAME, name.length()));
        }
        List<String> headers = new ArrayList<String>();
        headers.add("Proposals");
        for (String decision : shown) {
            headers.add(Character.toUpperCase(decision.charAt(0)) + decision.substring(1));
        }
        out.append(pad(heading, width));
        for (String header : headers) {
            out.append("  ").append(header);
        }
        out.append('\n');
        for (Map.Entry<String, Map<String, Integer>> group : groups.entrySet()) {
            String name = group.getKey();
            if (name.length() > WIDEST_NAME) {
                name = name.substring(0, WIDEST_NAME - 3) + "...";
            }
            out.append(pad(name, width));
            List<Integer> numbers = new ArrayList<Integer>();
            numbers.add(total(group.getValue()));
            for (String decision : shown) {
                Integer number = group.getValue().get(decision);
                numbers.add(number == null ? 0 : number);
            }
            for (int i = 0; i < headers.size(); i++) {
                String number = Integer.toString(numbers.get(i));
                out.append("  ");
                for (int s = number.length(); s < headers.get(i).length(); s++) {
                    out.append(' ');
                }
                out.append(number);
            }
            out.append('\n');
        }
    }

    private static String pad(String text, int width) {
        StringBuilder padded = new StringBuilder(text);
        while (padded.length() < width) {
            padded.append(' ');
        }
        return padded.toString();
    }

    /** As the conversations folder names it: released ones under "released/". */
    private String shownPath(File file) {
        return isReleased(file) ? releasedDirectory.getName() + "/" + file.getName()
                : file.getName();
    }

    private boolean isReleased(File file) {
        return releasedDirectory != null && releasedDirectory.equals(file.getParentFile());
    }

    private Map<String, Integer> zeros() {
        Map<String, Integer> counts = new LinkedHashMap<String, Integer>();
        for (String decision : decisionNames) {
            counts.put(decision, 0);
        }
        return counts;
    }

    private static String decisionOf(Map<String, String> row) {
        String decision = row.get("decision") == null ? "" : row.get("decision").trim();
        return decision.isEmpty() ? NOT_RECORDED : decision;
    }

    private static int total(Map<String, Integer> counts) {
        int total = 0;
        for (int count : counts.values()) {
            total += count;
        }
        return total;
    }

    private static String count(int number, String noun) {
        return number + " " + noun + (number == 1 ? "" : "s");
    }
}

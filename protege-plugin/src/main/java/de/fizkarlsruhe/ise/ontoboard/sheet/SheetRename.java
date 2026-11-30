package de.fizkarlsruhe.ise.ontoboard.sheet;

import de.fizkarlsruhe.ise.ontoboard.model.Curies;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.semanticweb.owlapi.model.IRI;

/**
 * D16, E3 (1.156.0): Rename IRIs reaches the project's sheets.
 *
 * <p>A rename changed the ontology only. A sheet that named the old identifier -
 * {@code src/templates/toppings.tsv} in the pizzeria - brought the old term back the next time it
 * was built, and the log said only that files outside the ontology were not changed. This finds
 * the cells that name a renamed term in every sheet {@link TemplateDiscovery} finds for the
 * ontology, lists them, and writes them only when the list is agreed.
 *
 * <p>A cell is renamed when it is an identifier - a CURIE, a full IRI, or one of the values of a
 * cell its template splits ({@code SPLIT=|}) - that names a renamed term. A label, a comment, an
 * expression is text and stays as it is, as do the header row and the template row. A file is
 * changed only where its cells change: its quoting and its line endings stay as they were.
 */
public final class SheetRename {

    /** One cell whose identifier changes. */
    public static final class Change {
        private final File file;
        private final int row;
        private final int column;
        private final String oldText;
        private final String newText;

        Change(File file, int row, int column, String oldText, String newText) {
            this.file = file;
            this.row = row;
            this.column = column;
            this.oldText = oldText;
            this.newText = newText;
        }

        public File getFile() {
            return file;
        }

        /** The row, from 0: the header is 0 and the template row 1. */
        public int getRow() {
            return row;
        }

        /** The column, from 0. */
        public int getColumn() {
            return column;
        }

        public String getOldText() {
            return oldText;
        }

        public String getNewText() {
            return newText;
        }

        @Override
        public String toString() {
            return file.getName() + " row " + (row + 1) + ", column " + (column + 1) + ": "
                    + oldText + " -> " + newText;
        }
    }

    private static final String OBO = "http://purl.obolibrary.org/obo/";
    private static final Pattern FULL_IRI = Pattern.compile("[A-Za-z][A-Za-z0-9+.-]*:\\S+");
    private static final Pattern OBO_ID = Pattern.compile("([A-Za-z][A-Za-z0-9]*)_([^\\s/#_]+)");
    private static final Pattern SPLIT = Pattern.compile("SPLIT=(\\S+)");

    private SheetRename() {
    }

    /**
     * The cells to change, in every sheet of the folders {@link TemplateDiscovery} finds for
     * {@code ontologyFile}, in file and row order. Nothing is written.
     *
     * @param ontologyFile the edit file, or the project's root
     * @param renames      which IRI becomes which
     * @param prefixes     the CURIE prefixes the sheets are written with: the ontology's own
     */
    public static List<Change> plan(File ontologyFile, Map<IRI, IRI> renames,
            Map<String, String> prefixes) {
        List<Change> changes = new ArrayList<Change>();
        if (ontologyFile == null || renames == null || renames.isEmpty()) {
            return changes;
        }
        Map<String, String> byIri = new HashMap<String, String>();
        for (Map.Entry<IRI, IRI> rename : renames.entrySet()) {
            byIri.put(rename.getKey().toString(), rename.getValue().toString());
        }
        Map<String, String> known = prefixes == null ? Collections.<String, String>emptyMap()
                : prefixes;
        Set<String> seen = new HashSet<String>();
        for (TemplateDiscovery.Candidate candidate
                : TemplateDiscovery.of(ontologyFile).getCandidates()) {
            File folder = candidate.getFolder();
            if (!candidate.exists() || candidate.getSheets() == 0 || !seen.add(pathOf(folder))) {
                continue;
            }
            File[] files = folder.listFiles();
            if (files == null) {
                continue;
            }
            Arrays.sort(files, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
            for (File file : files) {
                if (!isSheet(file)) {
                    continue;
                }
                String text;
                try {
                    text = read(file);
                } catch (IOException unreadable) {
                    continue;
                }
                List<List<Cell>> rows = cells(text, delimiterOf(file));
                List<Cell> template = rows.size() > 1 ? rows.get(1)
                        : Collections.<Cell>emptyList();
                for (int row = 2; row < rows.size(); row++) {
                    List<Cell> cells = rows.get(row);
                    for (int column = 0; column < cells.size(); column++) {
                        String value = cells.get(column).value;
                        String split = column < template.size()
                                ? splitOf(template.get(column).value) : null;
                        String renamed = renamed(value, split, byIri, known);
                        if (!renamed.equals(value)) {
                            changes.add(new Change(file, row, column, value, renamed));
                        }
                    }
                }
            }
        }
        return changes;
    }

    /**
     * Writes the changes, each file once, every other byte as it was. A file whose cell no longer
     * holds what the list said is not written at all, and the exception names it.
     */
    public static void apply(List<Change> changes) throws IOException {
        Map<File, List<Change>> byFile = new LinkedHashMap<File, List<Change>>();
        for (Change change : changes) {
            List<Change> its = byFile.get(change.getFile());
            if (its == null) {
                its = new ArrayList<Change>();
                byFile.put(change.getFile(), its);
            }
            its.add(change);
        }
        for (Map.Entry<File, List<Change>> each : byFile.entrySet()) {
            File file = each.getKey();
            String text = read(file);
            char delimiter = delimiterOf(file);
            List<List<Cell>> rows = cells(text, delimiter);
            List<Object[]> splices = new ArrayList<Object[]>();
            for (Change change : each.getValue()) {
                Cell cell = change.getRow() < rows.size()
                        && change.getColumn() < rows.get(change.getRow()).size()
                        ? rows.get(change.getRow()).get(change.getColumn()) : null;
                if (cell == null || !cell.value.equals(change.getOldText())) {
                    throw new IOException(file.getName() + " has changed since the list was made:"
                            + " row " + (change.getRow() + 1) + ", column "
                            + (change.getColumn() + 1) + " no longer reads '"
                            + change.getOldText() + "'. Nothing was written to it.");
                }
                splices.add(new Object[] {cell, change.getNewText()});
            }
            Collections.sort(splices, (a, b) -> ((Cell) b[0]).start - ((Cell) a[0]).start);
            StringBuilder written = new StringBuilder(text);
            for (Object[] splice : splices) {
                Cell cell = (Cell) splice[0];
                String value = (String) splice[1];
                written.replace(cell.start, cell.end, cell.quoted
                        ? '"' + value.replace("\"", "\"\"") + '"'
                        : Delimited.escape(value, delimiter));
            }
            Files.write(file.toPath(), written.toString().getBytes(StandardCharsets.UTF_8));
        }
    }

    // ------------------------------------------------------------------ identifiers

    /** The cell with each identifier that names a renamed term renamed; else as it is. */
    static String renamed(String value, String split, Map<String, String> byIri,
            Map<String, String> prefixes) {
        if (value == null || value.isEmpty()) {
            return value;
        }
        if (split == null || split.isEmpty()) {
            return renamedToken(value, byIri, prefixes);
        }
        String[] parts = value.split(Pattern.quote(split), -1);
        StringBuilder out = new StringBuilder();
        for (int at = 0; at < parts.length; at++) {
            out.append(at == 0 ? "" : split).append(renamedToken(parts[at], byIri, prefixes));
        }
        return out.toString();
    }

    private static String renamedToken(String token, Map<String, String> byIri,
            Map<String, String> prefixes) {
        String trimmed = token.trim();
        if (trimmed.isEmpty()) {
            return token;
        }
        boolean bracketed = trimmed.startsWith("<") && trimmed.endsWith(">");
        String bare = bracketed ? trimmed.substring(1, trimmed.length() - 1) : trimmed;
        String iri = expand(bare, prefixes);
        String now = iri == null ? null : byIri.get(iri);
        if (now == null) {
            return token;
        }
        String written = bracketed || iri.equals(bare) ? now : compact(now, bare, prefixes);
        if (bracketed) {
            written = "<" + written + ">";
        }
        int lead = token.indexOf(trimmed);
        return token.substring(0, lead) + written + token.substring(lead + trimmed.length());
    }

    /** The IRI an identifier stands for: a full IRI as it is, a CURIE by the prefixes; else null. */
    static String expand(String token, Map<String, String> prefixes) {
        if (token.isEmpty() || token.chars().anyMatch(Character::isWhitespace)) {
            return null;
        }
        int colon = token.indexOf(':');
        if (colon <= 0) {
            return null;
        }
        String prefix = token.substring(0, colon);
        String local = token.substring(colon + 1);
        String namespace = prefixes.get(prefix);
        if (namespace != null) {
            return namespace + local;
        }
        if (local.startsWith("//") || prefix.toLowerCase(Locale.ROOT).equals("urn")) {
            return FULL_IRI.matcher(token).matches() ? token : null;
        }
        // An OBO identifier, PIZZA:0000001, as ROBOT reads one without a declared prefix.
        return prefix.matches("[A-Za-z][A-Za-z0-9]*") && !local.isEmpty()
                ? OBO + prefix + "_" + local : null;
    }

    /**
     * The new IRI written as the old identifier was: with the old CURIE's prefix where it still
     * fits, else the longest prefix that does, else as an OBO identifier, else in full.
     */
    private static String compact(String iri, String old, Map<String, String> prefixes) {
        String prefix = old.substring(0, old.indexOf(':'));
        String namespace = prefixes.get(prefix);
        if (namespace != null && iri.startsWith(namespace)
                && isLocal(iri.substring(namespace.length()))) {
            return prefix + ":" + iri.substring(namespace.length());
        }
        String curie = Curies.curieFor(prefixes, iri);
        if (curie != null) {
            return curie;
        }
        if (iri.startsWith(OBO)) {
            Matcher obo = OBO_ID.matcher(iri.substring(OBO.length()));
            if (obo.matches()) {
                return obo.group(1) + ":" + obo.group(2);
            }
        }
        return iri;
    }

    private static boolean isLocal(String rest) {
        return !rest.isEmpty() && rest.indexOf('/') < 0 && rest.indexOf('#') < 0;
    }

    /** {@code |} for a template cell {@code SC % SPLIT=|}; null when it splits nothing. */
    static String splitOf(String template) {
        Matcher split = SPLIT.matcher(template == null ? "" : template);
        return split.find() ? split.group(1) : null;
    }

    // ------------------------------------------------------------------ files

    /** A cell: its value, and where its text - quotes and all - sits in the file. */
    static final class Cell {
        final String value;
        final int start;
        final int end;
        final boolean quoted;

        Cell(String value, int start, int end, boolean quoted) {
            this.value = value;
            this.start = start;
            this.end = end;
            this.quoted = quoted;
        }
    }

    /**
     * The file's cells with where each sits, read by the rules {@link Delimited#parse} reads by: a
     * cell that starts with a quote is quoted, a doubled quote inside it is one quote, and a
     * trailing newline ends the last row rather than starting an empty one.
     */
    static List<List<Cell>> cells(String text, char delimiter) {
        List<List<Cell>> rows = new ArrayList<List<Cell>>();
        if (text == null || text.isEmpty()) {
            return rows;
        }
        List<Cell> row = new ArrayList<Cell>();
        StringBuilder value = new StringBuilder();
        boolean quoting = false;
        boolean quoted = false;
        int start = 0;
        int at = 0;
        while (at < text.length()) {
            char each = text.charAt(at);
            if (quoting) {
                if (each == '"') {
                    if (at + 1 < text.length() && text.charAt(at + 1) == '"') {
                        value.append('"');
                        at++;
                    } else {
                        quoting = false;
                    }
                } else {
                    value.append(each);
                }
            } else if (each == '"' && value.length() == 0 && !quoted) {
                quoting = true;
                quoted = true;
            } else if (each == delimiter) {
                row.add(new Cell(value.toString(), start, at, quoted));
                value.setLength(0);
                quoted = false;
                start = at + 1;
            } else if (each == '\n' || each == '\r') {
                int end = at;
                if (each == '\r' && at + 1 < text.length() && text.charAt(at + 1) == '\n') {
                    at++;
                }
                row.add(new Cell(value.toString(), start, end, quoted));
                value.setLength(0);
                quoted = false;
                rows.add(row);
                row = new ArrayList<Cell>();
                start = at + 1;
            } else {
                value.append(each);
            }
            at++;
        }
        if (value.length() > 0 || !row.isEmpty() || quoted) {
            row.add(new Cell(value.toString(), start, text.length(), quoted));
            rows.add(row);
        }
        return rows;
    }

    private static boolean isSheet(File file) {
        String name = file.getName().toLowerCase(Locale.ROOT);
        return file.isFile() && (name.endsWith(".tsv") || name.endsWith(".csv"));
    }

    private static char delimiterOf(File file) {
        return file.getName().toLowerCase(Locale.ROOT).endsWith(".csv") ? ',' : '\t';
    }

    private static String read(File file) throws IOException {
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    private static String pathOf(File folder) {
        try {
            return folder.getCanonicalPath();
        } catch (IOException notResolved) {
            return folder.getAbsolutePath();
        }
    }
}

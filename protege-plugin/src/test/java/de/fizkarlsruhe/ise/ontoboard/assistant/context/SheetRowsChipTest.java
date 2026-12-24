package de.fizkarlsruhe.ise.ontoboard.assistant.context;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.assistant.session.SheetChange;
import de.fizkarlsruhe.ise.ontoboard.assistant.session.SheetEditing;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * C5 (1.159.0): "Rows of a sheet", what the assistant is given about the rows asked about - the
 * headings and what each column means in the template, the rows, their findings - within a
 * result chip's 6,000 characters, saying what it left out, and never the whole folder.
 *
 * <p>Measured on a folder shaped like MatWerk's (26 sheets, 6,000 rows, 8,000 findings, up to 22
 * columns, definitions of up to 50 words), generated here from invented words: never their data.
 */
class SheetRowsChipTest {

    private static final Collection<String> NO_KEYS = Collections.emptyList();

    private static final Folder SHAPED = Folder.generated(1159);

    @Test
    void theFolderIsShapedLikeTheRealOne() {
        assertEquals(26, SHAPED.sheets().size());
        assertEquals(6000, SHAPED.dataRows());
        assertEquals(8000, SHAPED.findingCount());
    }

    /**
     * Every row with eight findings or more - the 125 the folder was given, in sheets up to 22
     * columns wide, and the one with the most - asked about alone: whole, every cell and every
     * finding, within the budget.
     */
    @Test
    void aFindingsRowsFitTheBudget() {
        int[] worst = SHAPED.rowWithMostFindings();
        assertTrue(SHAPED.findings(SHAPED.sheets().get(worst[0]), Arrays.asList(worst[1]))
                .size() >= 8);
        int asked = 0;
        for (String sheet : SHAPED.sheets()) {
            for (int row = 3; row <= SHAPED.lastRow(sheet); row++) {
                List<SheetEditing.Finding> found = SHAPED.findings(sheet, Arrays.asList(row));
                if (found.size() < 8) {
                    continue;
                }
                asked++;
                String text = SheetRowsChip.text(SHAPED, sheet, Arrays.asList(row), NO_KEYS);
                String where = sheet + " row " + row + ", " + found.size() + " findings, "
                        + text.length() + " characters";
                assertTrue(text.length() <= SheetRowsChip.CAP, where + ":\n" + text);
                assertTrue(text.contains("Row " + row + ":"), where);
                for (String cell : SHAPED.row(sheet, row)) {
                    assertTrue(text.contains(cell), where + ": the cell \"" + cell + "\"");
                }
                for (SheetEditing.Finding finding : found) {
                    assertTrue(text.contains(finding.getMessage()), where + ": " + finding);
                }
                assertFalse(text.contains("not sent"), where + ": something left out");
            }
        }
        assertTrue(asked >= 120, asked + " rows asked about");
    }

    @Test
    void whatIsLeftOutIsSaid() {
        String biggest = SHAPED.sheets().get(0);
        List<Integer> every = new ArrayList<Integer>();
        for (int row = 3; row <= SHAPED.lastRow(biggest); row++) {
            every.add(row);
        }
        assertEquals(1380, every.size());
        String text = SheetRowsChip.text(SHAPED, biggest, every, NO_KEYS);
        assertTrue(text.length() <= SheetRowsChip.CAP, text.length() + " characters");
        int sent = 0;
        for (String line : text.split("\n")) {
            if (line.startsWith("Row ")) {
                sent++;
            }
        }
        assertTrue(sent > 0, text);
        assertTrue(text.contains("Row 3:"), "the first rows asked are the ones sent");
        assertTrue(text.contains("and " + (every.size() - sent) + " more rows, not sent."),
                text.substring(Math.max(0, text.length() - 300)));
    }

    @Test
    void eachHeadingSaysWhatItMeans() {
        Folder pizzas = Folder.of("pizzas",
                row("ID", "Label", "Kind", "Definition", "Name (de)", "Price", "See also",
                        "Toppings", "Parent", "Notes"),
                row("ID", "LABEL", "TYPE", "A obo:IAO_0000115", "AL rdfs:label@de",
                        "AT ex:price^^xsd:decimal", "AI rdfs:seeAlso", "I ex:hasTopping SPLIT=|",
                        "SC %", ""),
                row("ex:margherita", "margherita", "pizza", "A pizza with tomato.",
                        "Margherita", "7.50", "https://example.org/m", "tomato|mozzarella",
                        "named pizza", "kept"));
        String text = SheetRowsChip.text(pizzas, "pizzas", Arrays.asList(3), NO_KEYS);
        line(text, "ID [ID]", "identifier");
        line(text, "Label [LABEL]", "label");
        line(text, "Kind [TYPE]", "names a term", "instance or subclass");
        line(text, "Definition [A obo:IAO_0000115]", "text", "obo:IAO_0000115");
        line(text, "Name (de) [AL rdfs:label@de]", "de", "rdfs:label");
        line(text, "Price [AT ex:price^^xsd:decimal]", "xsd:decimal", "ex:price");
        line(text, "See also [AI rdfs:seeAlso]", "IRI", "rdfs:seeAlso");
        line(text, "Toppings [I ex:hasTopping SPLIT=|]", "names a term", "ex:hasTopping",
                "\"|\"");
        line(text, "Parent [SC %]", "names a term", "SC %");
        line(text, "Notes []", "not used");
    }

    /**
     * Many long columns leave room for the row (1.160.0, M23): every column's line was sent, up to
     * 500 characters each and nothing capping them all, and the row asked about was cut to "...".
     */
    @Test
    void manyLongColumnsLeaveRoomForTheRow() {
        List<String> headings = new ArrayList<String>();
        List<String> specs = new ArrayList<String>();
        List<String> cells = new ArrayList<String>();
        StringBuilder long400 = new StringBuilder();
        while (long400.length() < 400) {
            long400.append("specimenProperty");
        }
        for (int column = 1; column <= 40; column++) {
            headings.add("Column " + column);
            specs.add("A ex:" + long400.substring(0, 400) + column);
            cells.add(column == 1 ? "ex:margherita" : "value " + column);
        }
        Folder wide = Folder.of("wide", headings, specs, cells);

        String text = SheetRowsChip.text(wide, "wide", Arrays.asList(3), NO_KEYS);

        assertTrue(text.contains("Row 3:"), text);
        assertTrue(text.contains("ex:margherita"), text);
        assertTrue(text.contains("Column 40"), "every column is named: " + text);
        assertTrue(text.length() <= SheetRowsChip.CAP, text.length() + " characters");
    }

    @Test
    void itIsTheAskedRowsOfOneSheetAndNothingElse() {
        Folder pizzas = Folder.of("pizzas", row("ID", "Label"), row("ID", "LABEL"),
                row("ex:a", "first pizza"), row("ex:b", "second pizza"));
        ContextItem chip = SheetRowsChip.of(pizzas, "pizzas", Arrays.asList(4), NO_KEYS);
        assertEquals("Rows of pizzas", chip.getTitle());
        assertTrue(chip.getText().contains("Row 4:"), chip.getText());
        assertTrue(chip.getText().contains("second pizza"), chip.getText());
        assertFalse(chip.getText().contains("first pizza"), chip.getText());
        String none = SheetRowsChip.text(pizzas, "pizzas", Collections.<Integer>emptyList(),
                NO_KEYS);
        assertTrue(none.contains("No rows"), none);
        assertFalse(none.contains("pizza\n"), none);
    }

    @Test
    void aKeyInACellIsTakenOut() {
        String key = "my-own-secret-key-1159-abcdef";
        Folder pizzas = Folder.of("pizzas", row("ID", "Comment"), row("ID", "A rdfs:comment"),
                row("ex:a", "the key is " + key));
        String text = SheetRowsChip.text(pizzas, "pizzas", Arrays.asList(3),
                Arrays.asList(key));
        assertFalse(text.contains(key), text);
        assertTrue(text.contains("the key is"), text);
    }

    /**
     * 1.160.0, F5 (Claude in a probe): asked for rows like row 9, Claude was shown row 9 alone,
     * proposed a pizza row 5 already is, and said it could not check. Fill is given the labels the
     * sheet's rows have, in order, keys taken out, empty ones skipped.
     */
    @Test
    void theLabelsChipListsTheSheetsLabels() {
        String key = "my-own-secret-key-1160-abcdef";
        Folder pizzas = Folder.of("pizzas", row("ID", "Label"), row("ID", "LABEL"),
                row("ex:a", "margherita"), row("ex:b", "capricciosa " + key), row("ex:c", ""),
                row("ex:d", "funghi"));

        ContextItem chip = SheetRowsChip.labels(pizzas, "pizzas", Arrays.asList(key));
        String text = chip.getText();

        assertEquals("Labels in pizzas", chip.getTitle());
        assertTrue(text.contains("margherita") && text.contains("capricciosa")
                && text.indexOf("margherita") < text.indexOf("funghi"), text);
        assertFalse(text.contains(key), text);
        assertFalse(text.contains("not sent"), text);
    }

    /** A sheet of MatWerk's size: as many labels as fit, then how many were left out. */
    @Test
    void theLabelsChipStopsAtItsCap() {
        String biggest = SHAPED.sheets().get(0);

        String text = SheetRowsChip.labels(SHAPED, biggest, NO_KEYS).getText();

        assertTrue(text.length() <= SheetRowsChip.LABELS, text.length() + " characters");
        assertTrue(text.contains("more labels, not sent"),
                text.substring(Math.max(0, text.length() - 200)));
    }

    @Test
    void aSheetWithoutALabelColumnSaysSo() {
        Folder notes = Folder.of("notes", row("ID", "Comment"), row("ID", "A rdfs:comment"),
                row("ex:a", "kept"));

        String text = SheetRowsChip.labels(notes, "notes", NO_KEYS).getText();

        assertTrue(text.contains("no label column"), text);
        assertFalse(text.contains("kept"), text);
    }

    private static void line(String text, String start, String... words) {
        for (String line : text.split("\n")) {
            if (line.startsWith("- " + start + ":")) {
                for (String word : words) {
                    assertTrue(line.contains(word), "\"" + word + "\" in: " + line);
                }
                return;
            }
        }
        throw new AssertionError("no line \"- " + start + ":\" in:\n" + text);
    }

    private static List<String> row(String... cells) {
        return Arrays.asList(cells);
    }

    /** Sheets in memory, read only: the chip may read them and must change nothing. */
    static final class Folder implements SheetEditing {

        private final Map<String, List<List<String>>> sheets =
                new LinkedHashMap<String, List<List<String>>>();
        private final Map<String, Map<Integer, List<Finding>>> findings =
                new LinkedHashMap<String, Map<Integer, List<Finding>>>();

        @SafeVarargs
        static Folder of(String name, List<String>... rows) {
            Folder folder = new Folder();
            folder.sheets.put(name, new ArrayList<List<String>>(Arrays.asList(rows)));
            folder.findings.put(name, new LinkedHashMap<Integer, List<Finding>>());
            return folder;
        }

        private static final String[] WORDS = {"specimen", "tensile", "alloy", "grain",
            "boundary", "furnace", "anneal", "quench", "lattice", "phase", "crystal", "fatigue",
            "creep", "hardness", "indent", "sample", "coating", "powder", "sinter", "weld",
            "fracture", "strain", "stress", "modulus", "yield", "ductile", "brittle", "texture",
            "polish", "etch", "micrograph", "detector", "beam", "scan", "probe", "dataset",
            "workflow", "simulation", "mesh", "solver", "property", "process", "instrument",
            "laboratory", "procedure", "measurement", "value", "unit", "temperature",
            "pressure", "duration", "rate", "thermal", "mechanical", "chemical", "surface",
            "layer", "interface", "defect", "dislocation"};

        private static final String[] HEADINGS = {"ID", "Label", "Type", "Definition",
            "Label (de)", "Value", "See also", "Has part", "Parent", "Comment"};
        private static final String[] SPECS = {"ID", "LABEL", "TYPE", "A obo:IAO_0000115",
            "AL rdfs:label@de", "AT ex:value^^xsd:decimal", "AI rdfs:seeAlso",
            "I ex:hasPart SPLIT=|", "SC %", "A rdfs:comment"};
        private static final int[] SIZES = {1380, 700, 500, 400, 350, 300, 280, 260, 240, 220,
            200, 180, 160, 140, 120, 100, 90, 80, 70, 60, 50, 40, 30, 20, 15, 15};

        /** 26 sheets, 6,000 rows, 8,000 findings: 7,000 anywhere, and 8 in each of 125 rows. */
        static Folder generated(long seed) {
            Random random = new Random(seed);
            Folder folder = new Folder();
            List<int[]> everyRow = new ArrayList<int[]>();
            for (int s = 0; s < SIZES.length; s++) {
                String name = "sheet" + (s < 9 ? "0" : "") + (s + 1);
                int width = 6 + (s * 7) % 17;
                List<String> headings = new ArrayList<String>();
                List<String> specs = new ArrayList<String>();
                for (int c = 0; c < width; c++) {
                    headings.add(c < HEADINGS.length ? HEADINGS[c] : "Note " + (c - 9));
                    specs.add(c < SPECS.length ? SPECS[c] : "A ex:note" + (c - 9));
                }
                List<List<String>> rows = new ArrayList<List<String>>();
                rows.add(headings);
                rows.add(specs);
                for (int r = 0; r < SIZES[s]; r++) {
                    List<String> cells = new ArrayList<String>();
                    for (int c = 0; c < width; c++) {
                        cells.add(cell(random, c));
                    }
                    rows.add(cells);
                    everyRow.add(new int[] {s, r + 3});
                }
                folder.sheets.put(name, rows);
                folder.findings.put(name, new LinkedHashMap<Integer, List<Finding>>());
            }
            List<String> names = new ArrayList<String>(folder.sheets.keySet());
            for (int f = 0; f < 7000; f++) {
                int[] at = everyRow.get(random.nextInt(everyRow.size()));
                folder.find(random, names.get(at[0]), at[1]);
            }
            for (int bad = 0; bad < 125; bad++) {
                int[] at = everyRow.get(random.nextInt(everyRow.size()));
                for (int f = 0; f < 8; f++) {
                    folder.find(random, names.get(at[0]), at[1]);
                }
            }
            return folder;
        }

        private static String cell(Random random, int column) {
            switch (column) {
                case 0:
                    return String.format("https://w3id.org/example/MW_%07d",
                            random.nextInt(10000000));
                case 1:
                case 4:
                    return words(random, 2 + random.nextInt(3));
                case 2:
                case 8:
                    return words(random, 1 + random.nextInt(3));
                case 3:
                    return words(random, 15 + random.nextInt(36)) + ".";
                case 5:
                    return random.nextInt(1000) + "." + random.nextInt(100);
                case 6:
                    return String.format("https://example.org/doc/%06d", random.nextInt(1000000));
                case 7:
                    StringBuilder parts = new StringBuilder();
                    for (int p = 1 + random.nextInt(5); p > 0; p--) {
                        parts.append(parts.length() == 0 ? "" : "|").append(words(random, 2));
                    }
                    return parts.toString();
                case 9:
                    return random.nextInt(10) < 4 ? "" : words(random, 1 + random.nextInt(25));
                default:
                    return random.nextInt(10) < 6 ? "" : words(random, 1 + random.nextInt(10));
            }
        }

        private static String words(Random random, int count) {
            StringBuilder text = new StringBuilder();
            for (int w = 0; w < count; w++) {
                text.append(w == 0 ? "" : " ").append(WORDS[random.nextInt(WORDS.length)]);
            }
            return text.toString();
        }

        private void find(Random random, String sheet, int row) {
            String named = words(random, 2);
            boolean twice = random.nextInt(5) == 0;
            String heading = twice ? "Label" : (random.nextBoolean() ? "Type" : "Parent");
            String message = twice
                    ? "Two rows are labelled \"" + named + "\": rows " + row + " and "
                            + (3 + random.nextInt(900)) + " of " + sheet + "."
                    : "No term is called \"" + named + "\": it is not a label in this sheet, in "
                            + "another open sheet, or in the ontology.";
            String suggestion = random.nextBoolean() ? words(random, 2) : "";
            List<Finding> here = findings.get(sheet).get(row);
            if (here == null) {
                here = new ArrayList<Finding>();
                findings.get(sheet).put(row, here);
            }
            here.add(new Finding(sheet, row, heading, message, suggestion));
        }

        int dataRows() {
            int rows = 0;
            for (List<List<String>> sheet : sheets.values()) {
                rows += sheet.size() - 2;
            }
            return rows;
        }

        int findingCount() {
            int count = 0;
            for (Map<Integer, List<Finding>> sheet : findings.values()) {
                for (List<Finding> row : sheet.values()) {
                    count += row.size();
                }
            }
            return count;
        }

        int lastRow(String sheet) {
            return sheets.get(sheet).size();
        }

        /** {sheet index, row} of the row with the most findings, the first if two have. */
        int[] rowWithMostFindings() {
            int[] worst = {0, 3};
            int most = -1;
            List<String> names = sheets();
            for (int s = 0; s < names.size(); s++) {
                for (Map.Entry<Integer, List<Finding>> row
                        : findings.get(names.get(s)).entrySet()) {
                    if (row.getValue().size() > most) {
                        most = row.getValue().size();
                        worst = new int[] {s, row.getKey()};
                    }
                }
            }
            return worst;
        }

        @Override
        public List<String> sheets() {
            return new ArrayList<String>(sheets.keySet());
        }

        @Override
        public List<String> headings(String sheet) {
            return row(sheet, 1);
        }

        @Override
        public List<String> row(String sheet, int row) {
            List<List<String>> rows = sheets.get(sheet);
            if (rows == null || row < 1 || row > rows.size()) {
                return Collections.emptyList();
            }
            return new ArrayList<String>(rows.get(row - 1));
        }

        @Override
        public String cell(String sheet, int row, String heading) {
            int column = headings(sheet).indexOf(heading);
            List<String> cells = row(sheet, row);
            return column < 0 || column >= cells.size() ? "" : cells.get(column);
        }

        @Override
        public String shownSheet() {
            return sheets().get(0);
        }

        @Override
        public List<Integer> selectedRows() {
            return Collections.emptyList();
        }

        @Override
        public List<Finding> findings(String sheet, List<Integer> rows) {
            List<Finding> found = new ArrayList<Finding>();
            Map<Integer, List<Finding>> bySheet = findings.get(sheet);
            if (bySheet == null) {
                return found;
            }
            for (Integer row : rows) {
                List<Finding> here = bySheet.get(row);
                if (here != null) {
                    found.addAll(here);
                }
            }
            return found;
        }

        @Override
        public String set(String sheet, int row, String heading, String was, String value) {
            throw new UnsupportedOperationException("the chip changes nothing");
        }

        @Override
        public String addRow(String sheet, Map<String, String> cells) {
            throw new UnsupportedOperationException("the chip changes nothing");
        }

        @Override
        public String check(SheetChange change) {
            throw new UnsupportedOperationException("read only");
        }

        @Override
        public String applyAll(List<SheetChange> changes) {
            throw new UnsupportedOperationException("read only");
        }

        @Override
        public String lastChange() {
            return "";
        }

        @Override
        public String undoHint() {
            return "";
        }
    }
}

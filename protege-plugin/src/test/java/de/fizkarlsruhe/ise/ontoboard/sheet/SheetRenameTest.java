package de.fizkarlsruhe.ise.ontoboard.sheet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.semanticweb.owlapi.model.IRI;

/**
 * D16, E3 (1.156.0): Rename IRIs reaches the project's sheets. A sheet that names the old
 * identifier - {@code src/templates/toppings.tsv} in the pizzeria - brought the old term back the
 * next time it was built; the log said only that files outside the ontology were not changed.
 */
class SheetRenameTest {

    private static final IRI OLD = IRI.create("http://example.org/OldName");
    private static final IRI NEW = IRI.create("http://example.org/NewName");
    private static final Map<IRI, IRI> RENAMES = Collections.singletonMap(OLD, NEW);
    private static final Map<String, String> PREFIXES = new LinkedHashMap<String, String>();

    static {
        PREFIXES.put("ex", "http://example.org/");
    }

    @TempDir
    File root;

    private File editFile;
    private File templates;

    @BeforeEach
    void project() throws Exception {
        File ontology = new File(root, "src/ontology");
        assertTrue(ontology.mkdirs());
        editFile = new File(ontology, "pizza-edit.owl");
        Files.write(editFile.toPath(), "Ontology()\n".getBytes(StandardCharsets.UTF_8));
        templates = new File(root, "src/templates");
        assertTrue(templates.mkdirs());
    }

    private File sheet(String name, String text) throws Exception {
        File file = new File(templates, name);
        Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
        return file;
    }

    private static String text(File file) throws Exception {
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    @Test
    void aCurieAndAFullIriAreBothRenamed() throws Exception {
        File toppings = sheet("toppings.tsv", "ID\tLabel\tParent\n"
                + "ID\tA rdfs:label\tSC %\n"
                + "ex:OldName\tOld name\thttp://example.org/Topping\n"
                + "ex:Mozzarella\tmozzarella\thttp://example.org/OldName\n");

        List<SheetRename.Change> changes = SheetRename.plan(editFile, RENAMES, PREFIXES);

        assertEquals(2, changes.size(), changes.toString());
        assertEquals("ex:OldName", changes.get(0).getOldText());
        assertEquals("ex:NewName", changes.get(0).getNewText());
        assertEquals(2, changes.get(0).getRow());
        assertEquals(0, changes.get(0).getColumn());
        assertEquals("http://example.org/NewName", changes.get(1).getNewText());
        assertEquals(toppings.getCanonicalFile(), changes.get(1).getFile().getCanonicalFile());

        SheetRename.apply(changes);

        assertEquals("ID\tLabel\tParent\n"
                + "ID\tA rdfs:label\tSC %\n"
                + "ex:NewName\tOld name\thttp://example.org/Topping\n"
                + "ex:Mozzarella\tmozzarella\thttp://example.org/NewName\n", text(toppings));
    }

    /**
     * The 1.156.0 review: a sheet Excel saved as "Text (Tab delimited)" is in the Windows code
     * page. Read as UTF-8, every byte that was not UTF-8 became U+FFFD, and the rename wrote it
     * back that way: Müller lost his ü, in a file the person never opened. Such a sheet is left
     * as it is, byte for byte, and named.
     */
    @Test
    void aSheetThatIsNotUtf8IsLeftAsItIsAndNamed() throws Exception {
        byte[] codePage = ("ID\tLabel\n" + "ID\tA rdfs:label\n" + "ex:OldName\tMüller\n")
                .getBytes("windows-1252");
        File people = new File(templates, "people.tsv");
        Files.write(people.toPath(), codePage);
        File toppings = sheet("toppings.tsv", "ID\tLabel\n" + "ID\tA rdfs:label\n"
                + "ex:OldName\tmozzarella\n");

        SheetRename.Planned planned = SheetRename.planned(editFile, RENAMES, PREFIXES);

        assertEquals(1, planned.changes().size(), planned.changes().toString());
        assertEquals(toppings.getCanonicalFile(),
                planned.changes().get(0).getFile().getCanonicalFile());
        assertEquals(1, planned.notUtf8().size(), planned.notUtf8().toString());
        assertEquals(people.getCanonicalFile(), planned.notUtf8().get(0).getCanonicalFile());
        SheetRename.apply(planned.changes());
        org.junit.jupiter.api.Assertions.assertArrayEquals(codePage,
                Files.readAllBytes(people.toPath()), "byte for byte as it was");
        assertTrue(text(toppings).contains("ex:NewName"), text(toppings));
    }

    /** A change listed while the sheet was UTF-8, applied after it was saved in the code page. */
    @Test
    void applyLeavesASheetThatIsNoLongerUtf8() throws Exception {
        File people = sheet("people.tsv", "ID\tLabel\n" + "ID\tA rdfs:label\n"
                + "ex:OldName\tMueller\n");
        List<SheetRename.Change> changes = SheetRename.plan(editFile, RENAMES, PREFIXES);
        byte[] codePage = ("ID\tLabel\n" + "ID\tA rdfs:label\n" + "ex:OldName\tMüller\n")
                .getBytes("windows-1252");
        Files.write(people.toPath(), codePage);

        java.io.IOException refused = org.junit.jupiter.api.Assertions.assertThrows(
                java.io.IOException.class, () -> SheetRename.apply(changes));

        assertTrue(refused.getMessage().contains("people.tsv")
                && refused.getMessage().contains("UTF-8"), refused.getMessage());
        org.junit.jupiter.api.Assertions.assertArrayEquals(codePage,
                Files.readAllBytes(people.toPath()));
    }

    /**
     * The 1.156.0 review: of two sheets, the first was written before the second was found
     * changed since the list, and the result said "the sheets as they were". Every sheet is read
     * and checked before any is written.
     */
    @Test
    void nothingIsWrittenWhenOneSheetChangedSinceTheList() throws Exception {
        String first = "ID\tLabel\n" + "ID\tA rdfs:label\n" + "ex:OldName\tolive\n";
        File a = sheet("a.tsv", first);
        File b = sheet("b.tsv", "ID\tLabel\n" + "ID\tA rdfs:label\n" + "ex:OldName\tbasil\n");
        List<SheetRename.Change> changes = SheetRename.plan(editFile, RENAMES, PREFIXES);
        assertEquals(2, changes.size(), changes.toString());
        Files.write(b.toPath(), ("ID\tLabel\n" + "ID\tA rdfs:label\n" + "ex:Basil\tbasil\n")
                .getBytes(StandardCharsets.UTF_8));

        org.junit.jupiter.api.Assertions.assertThrows(java.io.IOException.class,
                () -> SheetRename.apply(changes));

        assertEquals(first, text(a), "the first sheet is not written either");
    }

    /** A sheet that cannot be written, after others were: the refusal names those written. */
    @Test
    void aSheetThatCannotBeWrittenNamesThoseThatWere() throws Exception {
        File a = sheet("a.tsv", "ID\tLabel\n" + "ID\tA rdfs:label\n" + "ex:OldName\tolive\n");
        File b = sheet("b.tsv", "ID\tLabel\n" + "ID\tA rdfs:label\n" + "ex:OldName\tbasil\n");
        List<SheetRename.Change> changes = SheetRename.plan(editFile, RENAMES, PREFIXES);
        assertTrue(b.setWritable(false), "made read-only");
        try {
            SheetRename.PartlyWritten partly = org.junit.jupiter.api.Assertions.assertThrows(
                    SheetRename.PartlyWritten.class, () -> SheetRename.apply(changes));

            assertEquals(1, partly.written().size(), partly.written().toString());
            assertEquals(a.getCanonicalFile(), partly.written().get(0).getCanonicalFile());
            assertTrue(partly.getMessage().contains("b.tsv"), partly.getMessage());
        } finally {
            b.setWritable(true);
        }
    }

    /** A label is text, whatever it says: only identifiers are renamed. */
    @Test
    void labelsAreLeftAlone() throws Exception {
        File toppings = sheet("toppings.tsv", "ID\tLabel\tNote\n"
                + "ID\tA rdfs:label\tA rdfs:comment\n"
                + "ex:OldName\tOldName\tOldName, once ex:OldName\n");

        List<SheetRename.Change> changes = SheetRename.plan(editFile, RENAMES, PREFIXES);

        assertEquals(1, changes.size(), changes.toString());
        SheetRename.apply(changes);
        assertEquals("ID\tLabel\tNote\n"
                + "ID\tA rdfs:label\tA rdfs:comment\n"
                + "ex:NewName\tOldName\tOldName, once ex:OldName\n", text(toppings));
    }

    @Test
    void csvQuotingAndLineEndingsAreKept() throws Exception {
        File bases = sheet("bases.csv", "ID,Label,Parent\r\n"
                + "ID,A rdfs:label,SC %\r\n"
                + "\"ex:OldName\",\"thin, crisp\",ex:Base\r\n"
                + "ex:Thick,thick,ex:OldName\r\n");

        SheetRename.apply(SheetRename.plan(editFile, RENAMES, PREFIXES));

        assertEquals("ID,Label,Parent\r\n"
                + "ID,A rdfs:label,SC %\r\n"
                + "\"ex:NewName\",\"thin, crisp\",ex:Base\r\n"
                + "ex:Thick,thick,ex:NewName\r\n", text(bases));
    }

    /** A cell its template splits holds several identifiers, each renamed on its own. */
    @Test
    void aSplitCellRenamesEachOfItsValues() throws Exception {
        File toppings = sheet("toppings.tsv", "ID\tParents\n"
                + "ID\tSC % SPLIT=|\n"
                + "ex:Pepperoni\tex:Meat|ex:OldName\n");

        SheetRename.apply(SheetRename.plan(editFile, RENAMES, PREFIXES));

        assertEquals("ID\tParents\n" + "ID\tSC % SPLIT=|\n" + "ex:Pepperoni\tex:Meat|ex:NewName\n",
                text(toppings));
    }

    @Test
    void nothingIsWrittenBeforeTheListIsAgreed() throws Exception {
        File toppings = sheet("toppings.tsv", "ID\tLabel\n" + "ID\tA rdfs:label\n"
                + "ex:OldName\told name\n");
        byte[] before = Files.readAllBytes(toppings.toPath());
        long modified = toppings.lastModified();

        List<SheetRename.Change> changes = SheetRename.plan(editFile, RENAMES, PREFIXES);

        assertEquals(1, changes.size());
        assertEquals(new String(before, StandardCharsets.UTF_8), text(toppings));
        assertEquals(modified, toppings.lastModified());
    }
}

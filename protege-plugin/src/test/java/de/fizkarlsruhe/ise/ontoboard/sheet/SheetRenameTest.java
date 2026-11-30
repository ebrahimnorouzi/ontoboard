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

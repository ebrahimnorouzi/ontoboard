package de.fizkarlsruhe.ise.ontoboard.menu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.robot.TermRename;
import de.fizkarlsruhe.ise.ontoboard.sheet.SheetRename;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyManager;

/**
 * D16, E3 (1.156.0): Rename IRIs lists the cells of the project's sheets it would change beside
 * the axioms, before anything is applied - toppings.tsv in the pizzeria named the old identifier,
 * and building it again brought the old term back.
 */
class RenameReachesTheSheetsTest {

    @Test
    void theListShowsEverySheetCellBeforeApplying(@TempDir File root) throws Exception {
        File ontologyFolder = new File(root, "src/ontology");
        File templates = new File(root, "src/templates");
        assertTrue(ontologyFolder.mkdirs() && templates.mkdirs());
        File editFile = new File(ontologyFolder, "pizza-edit.owl");
        Files.write(editFile.toPath(), "Ontology()\n".getBytes(StandardCharsets.UTF_8));
        File toppings = new File(templates, "toppings.tsv");
        String sheet = "ID\tLabel\tParent\n" + "ID\tA rdfs:label\tSC %\n"
                + "ex:OldName\told name\tex:Topping\n" + "ex:Basil\tbasil\tex:OldName\n";
        Files.write(toppings.toPath(), sheet.getBytes(StandardCharsets.UTF_8));

        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLDataFactory df = manager.getOWLDataFactory();
        OWLOntology ontology = manager.createOntology(IRI.create("http://example.org/pizza.owl"));
        OWLClass old = df.getOWLClass(IRI.create("http://example.org/OldName"));
        manager.addAxiom(ontology, df.getOWLSubClassOfAxiom(old,
                df.getOWLClass(IRI.create("http://example.org/Topping"))));
        Map<String, String> mapping = new LinkedHashMap<String, String>();
        mapping.put("http://example.org/OldName", "http://example.org/NewName");
        TermRename.Plan plan = TermRename.plan(ontology, TermRename.Mode.FULL_IRI, mapping);
        Map<String, String> prefixes = new LinkedHashMap<String, String>();
        prefixes.put("ex", "http://example.org/");

        List<SheetRename.Change> changes = RenameAction.sheetChanges(editFile, plan, prefixes);

        List<String> listed = new ArrayList<String>();
        for (SheetRename.Change change : changes) {
            listed.add(RenameAction.sheetRow(change, root));
        }
        assertEquals(Arrays.asList(
                "src/templates/toppings.tsv, row 3, column 1: ex:OldName -> ex:NewName",
                "src/templates/toppings.tsv, row 4, column 3: ex:OldName -> ex:NewName"), listed);
        assertEquals(sheet, new String(Files.readAllBytes(toppings.toPath()),
                StandardCharsets.UTF_8), "listed, not written");
    }
}

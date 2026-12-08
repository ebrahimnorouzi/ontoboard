package de.fizkarlsruhe.ise.ontoboard.assistant.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.assistant.MiniPizza;
import de.fizkarlsruhe.ise.ontoboard.assistant.history.DecisionSummary;
import de.fizkarlsruhe.ise.ontoboard.assistant.history.DecisionTable;
import de.fizkarlsruhe.ise.ontoboard.assistant.project.ProjectFolder;
import java.awt.GraphicsEnvironment;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLOntology;

/** The History tab: this project's saved conversations, newest first, read-only. */
class HistoryPanelTest {

    @TempDir
    File dir;

    @BeforeEach
    void needsADisplay() {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(), "Swing needs a display");
    }

    private static <T> T onEdt(Callable<T> work) throws Exception {
        AtomicReference<T> result = new AtomicReference<T>();
        AtomicReference<Exception> failure = new AtomicReference<Exception>();
        SwingUtilities.invokeAndWait(() -> {
            try {
                result.set(work.call());
            } catch (Exception thrown) {
                failure.set(thrown);
            }
        });
        if (failure.get() != null) {
            throw failure.get();
        }
        return result.get();
    }

    @Test
    void listsNewestFirstAndShowsThePickedOne() throws Exception {
        ProjectFolder project = ProjectFolder.of(new File(dir, "pizza-edit.owl"));
        File conversations = new File(project.getDirectory(), "conversations");
        conversations.mkdirs();
        Files.write(new File(conversations, "2026-11-05-090000-ollama.md").toPath(),
                "older".getBytes(StandardCharsets.UTF_8));
        Files.write(new File(conversations, "2026-11-06-143012-claude.md").toPath(),
                "# newer conversation".getBytes(StandardCharsets.UTF_8));

        Object[] seen = onEdt(() -> {
            HistoryPanel panel = new HistoryPanel(() -> project);
            panel.reload();
            List<String> names = panel.listedNames();
            panel.select(1);
            return new Object[] {names, panel.shownText()};
        });

        assertEquals(Arrays.asList(DecisionSummary.TITLE, "2026-11-06-143012-claude.md",
                "2026-11-05-090000-ollama.md"), seen[0], "the summary first (C7, 1.158.0)");
        assertEquals("# newer conversation", seen[1]);
    }

    /** C7 (1.158.0): the decisions summed up come first, chosen when the tab opens. */
    @Test
    void theSummaryComesFirstAndIsChosen() throws Exception {
        ProjectFolder project = ProjectFolder.of(new File(dir, "pizza-edit.owl"));
        saved(project, "2026-12-05-100000-ollama", "accepted");

        String shown = onEdt(() -> {
            HistoryPanel panel = new HistoryPanel(() -> project);
            panel.reload();
            return panel.shownText();
        });

        assertTrue(shown.startsWith(DecisionSummary.TITLE), shown);
        assertTrue(shown.contains("1 conversation counted"), shown);
        assertTrue(shown.contains("1 proposal: 1 accepted."), shown);
    }

    /** C7 (1.158.0): Copy as TSV copies every row, each with its file, for a spreadsheet. */
    @Test
    void copyAsTsvCopiesEveryRowWithItsFile() throws Exception {
        ProjectFolder project = ProjectFolder.of(new File(dir, "pizza-edit.owl"));
        saved(project, "2026-12-05-100000-ollama", "accepted");
        saved(project, "2026-12-05-110000-ollama", "rejected");
        AtomicReference<String> copied = new AtomicReference<String>();

        onEdt(() -> {
            HistoryPanel panel = new HistoryPanel(() -> project);
            panel.setClipboard(copied::set);
            panel.reload();
            panel.copyTsv();
            return null;
        });

        List<java.util.Map<String, String>> rows = DecisionTable.read(copied.get());
        assertEquals(2, rows.size(), copied.get());
        assertEquals("2026-12-05-110000-ollama.tsv", rows.get(0).get("file"));
        assertEquals("rejected", rows.get(0).get("decision"));
        assertEquals("2026-12-05-100000-ollama.tsv", rows.get(1).get("file"));
    }

    /** C7, N7 (1.158.0): the accepted changes checked against the ontology the view has open. */
    @Test
    void theSummaryIsCheckedAgainstTheOntologyOpenNow() throws Exception {
        ProjectFolder project = ProjectFolder.of(new File(dir, "pizza-edit.owl"));
        OWLOntology pizza = MiniPizza.load();
        OWLDataFactory factory = pizza.getOWLOntologyManager().getOWLDataFactory();
        OWLAxiom cheese = factory.getOWLSubClassOfAxiom(
                factory.getOWLClass(MiniPizza.iri("CheeseTopping")),
                factory.getOWLClass(MiniPizza.iri("VegetarianTopping")));
        assertTrue(pizza.containsAxiom(cheese));
        File conversations = new File(project.getDirectory(), "conversations");
        conversations.mkdirs();
        Files.write(new File(conversations, "2026-12-05-100000-ollama.md").toPath(),
                "# conversation".getBytes(StandardCharsets.UTF_8));
        java.util.Map<String, String> row = new java.util.LinkedHashMap<String, String>();
        row.put("turn", "1");
        row.put("model", "ollama qwen2.5:7b");
        row.put("kind", "Add an axiom");
        row.put("decision", "accepted");
        row.put("adds", DecisionTable.render(cheese));
        Files.write(new File(conversations, "2026-12-05-100000-ollama.tsv").toPath(),
                DecisionTable.text(Arrays.asList(row)).getBytes(StandardCharsets.UTF_8));

        String shown = onEdt(() -> {
            HistoryPanel panel = new HistoryPanel(() -> project, () -> pizza);
            panel.reload();
            return panel.shownText();
        });

        assertTrue(shown.contains("Checked against the ontology open now"
                + " (http://example.org/mini-pizza)"), shown);
        assertTrue(shown.contains("of 1 accepted, 1 still in effect."), shown);
    }

    /** A conversation kept private and its table with one decision. */
    private static void saved(ProjectFolder project, String stem, String decision)
            throws Exception {
        File conversations = new File(project.getDirectory(), "conversations");
        conversations.mkdirs();
        Files.write(new File(conversations, stem + ".md").toPath(),
                "# conversation".getBytes(StandardCharsets.UTF_8));
        java.util.Map<String, String> row = new java.util.LinkedHashMap<String, String>();
        row.put("turn", "1");
        row.put("model", "ollama qwen2.5:7b");
        row.put("kind", "Set the definition");
        row.put("decision", decision);
        Files.write(new File(conversations, stem + ".tsv").toPath(),
                DecisionTable.text(Arrays.asList(row)).getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void withoutAProjectItSaysHowToSaveConversations() throws Exception {
        String shown = onEdt(() -> {
            HistoryPanel panel = new HistoryPanel(() -> null);
            panel.reload();
            return panel.shownText();
        });

        assertTrue(shown.contains("Save conversations in this project"), shown);
    }
}

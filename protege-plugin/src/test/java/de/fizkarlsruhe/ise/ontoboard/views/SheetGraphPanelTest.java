package de.fizkarlsruhe.ise.ontoboard.views;

import static de.fizkarlsruhe.ise.ontoboard.views.SuggestingEditorTest.onTheEventThread;
import static de.fizkarlsruhe.ise.ontoboard.views.SuggestingEditorTest.rows;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import de.fizkarlsruhe.ise.ontoboard.robot.TemplateSheet;
import de.fizkarlsruhe.ise.ontoboard.sheet.SheetGraph;
import java.awt.GraphicsEnvironment;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.JFrame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.formats.RDFXMLDocumentFormat;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLEntity;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyManager;

/**
 * F2 (1.157.0), N27 N28: the graph of the sheets - their individuals, types, links and values -
 * drawn by the board's own renderer from a scratch build that runs off the event thread.
 */
class SheetGraphPanelTest {

    static final String EX = "http://example.org/pizzeria#";

    private JFrame frame;

    @BeforeEach
    void display() {
        assumeFalse(GraphicsEnvironment.isHeadless(), "the pane needs a display");
    }

    @AfterEach
    void close() throws Exception {
        if (frame != null) {
            onTheEventThread(() -> {
                frame.dispose();
                return null;
            });
        }
    }

    /** Food above Pizza and Topping; "has topping" and "price". */
    static OWLOntology pizzeria() throws Exception {
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLDataFactory df = manager.getOWLDataFactory();
        OWLOntology context = manager.createOntology(IRI.create("http://example.org/pizzeria"));
        RDFXMLDocumentFormat format = new RDFXMLDocumentFormat();
        format.setPrefix("ex:", EX);
        manager.setOntologyFormat(context, format);
        OWLClass food = declare(context, df.getOWLClass(IRI.create(EX + "Food")), "food");
        OWLClass pizza = declare(context, df.getOWLClass(IRI.create(EX + "Pizza")), "pizza");
        OWLClass topping = declare(context, df.getOWLClass(IRI.create(EX + "Topping")),
                "topping");
        manager.addAxiom(context, df.getOWLSubClassOfAxiom(pizza, food));
        manager.addAxiom(context, df.getOWLSubClassOfAxiom(topping, food));
        declare(context, df.getOWLObjectProperty(IRI.create(EX + "hasTopping")), "has topping");
        declare(context, df.getOWLDataProperty(IRI.create(EX + "price")), "price");
        return context;
    }

    private static <T extends OWLEntity> T declare(OWLOntology ontology, T entity, String label) {
        OWLDataFactory df = ontology.getOWLOntologyManager().getOWLDataFactory();
        ontology.getOWLOntologyManager().addAxiom(ontology, df.getOWLDeclarationAxiom(entity));
        ontology.getOWLOntologyManager().addAxiom(ontology, df.getOWLAnnotationAssertionAxiom(
                df.getRDFSLabel(), entity.getIRI(), df.getOWLLiteral(label)));
        return entity;
    }

    /** Pizzas - margherita with tomato and a price, an odd one whose topping names nothing. */
    static Map<String, List<List<String>>> sheets() {
        Map<String, List<List<String>>> sheets = new LinkedHashMap<String, List<List<String>>>();
        sheets.put("pizzas", rows(
                new String[] {"ID", "Label", "Kind", "Toppings", "Price"},
                new String[] {"ID", "LABEL", "TYPE", "I 'has topping'", "I 'price'"},
                new String[] {"ex:margherita", "margherita", "ex:Pizza", "ex:tomato", "8"},
                new String[] {"ex:odd", "odd pizza", "ex:Pizza", "nothing called this", ""}));
        sheets.put("toppings", rows(
                new String[] {"ID", "Label", "Kind"},
                new String[] {"ID", "LABEL", "TYPE"},
                new String[] {"ex:tomato", "tomato", "ex:Topping"},
                new String[] {"ex:basil", "basil", "ex:Topping"}));
        return sheets;
    }

    static SheetGraph built(Map<String, List<List<String>>> sheets) throws Exception {
        OWLOntology context = pizzeria();
        return SheetGraph.build(sheets, context, TemplateSheet.prefixesOf(context));
    }

    /** A pane on screen, drawing what {@code build} gives, the current sheet "pizzas". */
    private SheetGraphPanel shown(java.util.function.Supplier<SheetGraph> build,
            List<SheetGraph.SheetRow> wentTo) throws Exception {
        return onTheEventThread(() -> {
            SheetGraphPanel panel = new SheetGraphPanel(build, wentTo::add, () -> "pizzas");
            frame = new JFrame("Graph");
            frame.setContentPane(panel);
            frame.setSize(640, 680);
            frame.setVisible(true);
            return panel;
        });
    }

    /** Redraws and waits for the drawing, which comes from a build off the event thread. */
    static void drawn(SheetGraphPanel panel) throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        onTheEventThread(() -> {
            panel.whenDrawn(done::countDown);
            panel.redraw();
            return null;
        });
        assertTrue(done.await(60, TimeUnit.SECONDS), "drawn within a minute");
    }

    private static boolean hasCellStartingWith(SheetGraphPanel panel, String prefix) {
        for (Object cell : panel.graph().getChildCells(panel.graph().getDefaultParent(), true,
                true)) {
            String id = panel.graph().getIdForCell(cell);
            if (id != null && id.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    @Test
    void theGraphDrawsIndividualsTypesAndValues() throws Exception {
        SheetGraph graph = built(sheets());
        SheetGraphPanel panel = shown(() -> graph, new ArrayList<SheetGraph.SheetRow>());

        drawn(panel);

        onTheEventThread(() -> {
            assertNotNull(panel.graph().getCellForId(EX + "margherita"));
            assertNotNull(panel.graph().getCellForId(EX + "tomato"));
            assertNotNull(panel.graph().getCellForId(EX + "Pizza"), "its type, as a class box");
            assertTrue(hasCellStartingWith(panel, "type|"), "the type's line");
            assertTrue(hasCellStartingWith(panel, "opa|"), "has topping's line");
            assertTrue(hasCellStartingWith(panel, "lit|"), "the price, in a box of its own");
            assertNull(panel.graph().getCellForId(EX + "Food"), "only the sheets");
            return null;
        });
    }

    @Test
    void showTheOntologyAddsParentBoxes() throws Exception {
        SheetGraph graph = built(sheets());
        SheetGraphPanel panel = shown(() -> graph, new ArrayList<SheetGraph.SheetRow>());
        drawn(panel);

        onTheEventThread(() -> {
            panel.showTheOntology().doClick();
            assertNotNull(panel.graph().getCellForId(EX + "Food"),
                    "the classes above the sheets' types, without building again");
            return null;
        });
    }

    @Test
    void aNewerRequestDropsAnOlderResult() throws Exception {
        Map<String, List<List<String>>> older = sheets();
        older.get("toppings").add(new ArrayList<String>(java.util.Arrays.asList("ex:stale",
                "stale", "ex:Topping")));
        SheetGraph olderGraph = built(older);
        SheetGraph newerGraph = built(sheets());
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch olderReturned = new CountDownLatch(1);
        AtomicInteger asked = new AtomicInteger();
        SheetGraphPanel panel = shown(() -> {
            if (asked.incrementAndGet() == 1) {
                try {
                    release.await(60, TimeUnit.SECONDS);
                } catch (InterruptedException stopped) {
                    Thread.currentThread().interrupt();
                }
                olderReturned.countDown();
                return olderGraph;
            }
            return newerGraph;
        }, new ArrayList<SheetGraph.SheetRow>());

        onTheEventThread(() -> {
            panel.redraw();
            return null;
        });
        drawn(panel);
        release.countDown();
        assertTrue(olderReturned.await(60, TimeUnit.SECONDS));
        Thread.sleep(300);

        onTheEventThread(() -> {
            assertNull(panel.graph().getCellForId(EX + "stale"),
                    "the older build, finishing last, did not replace the newer one");
            assertNotNull(panel.graph().getCellForId(EX + "basil"));
            return null;
        });
    }

    @Test
    void aboveFiveHundredBoxesTheCurrentSheetIsDrawn() throws Exception {
        Map<String, List<List<String>>> large = sheets();
        for (String sheet : new String[] {"pizzas", "toppings"}) {
            for (int i = 0; i < 300; i++) {
                large.get(sheet).add(new ArrayList<String>(java.util.Arrays.asList(
                        "ex:" + sheet + i, sheet + " " + i,
                        sheet.equals("pizzas") ? "ex:Pizza" : "ex:Topping")));
            }
        }
        SheetGraph graph = built(large);
        SheetGraphPanel panel = shown(() -> graph, new ArrayList<SheetGraph.SheetRow>());

        drawn(panel);

        onTheEventThread(() -> {
            assertNotNull(panel.graph().getCellForId(EX + "pizzas1"));
            assertNull(panel.graph().getCellForId(EX + "toppings1"),
                    "another sheet's rows wait for a choice of that sheet");
            assertTrue(panel.said().contains("500"), panel.said());
            return null;
        });
    }

    @Test
    void theRowsNotDrawnAreListedAndLeadToTheirRow() throws Exception {
        SheetGraph graph = built(sheets());
        List<SheetGraph.SheetRow> wentTo = new ArrayList<SheetGraph.SheetRow>();
        SheetGraphPanel panel = shown(() -> graph, wentTo);
        drawn(panel);

        onTheEventThread(() -> {
            assertTrue(panel.notDrawn().getModel().getSize() >= 1);
            SheetGraph.NotDrawn first = panel.notDrawn().getModel().getElementAt(0);
            assertEquals("pizzas", first.sheet());
            assertEquals(4, first.row());
            panel.goToNotDrawn(0);
            return null;
        });
        assertEquals(1, wentTo.size());
        assertEquals(4, wentTo.get(0).row());
    }

    @Test
    void aBoxLeadsToItsRow() throws Exception {
        SheetGraph graph = built(sheets());
        List<SheetGraph.SheetRow> wentTo = new ArrayList<SheetGraph.SheetRow>();
        SheetGraphPanel panel = shown(() -> graph, wentTo);
        drawn(panel);

        onTheEventThread(() -> {
            panel.goToBox(panel.graph().getCellForId(EX + "basil"));
            return null;
        });
        assertEquals("toppings", wentTo.get(0).sheet());
        assertEquals(4, wentTo.get(0).row());
    }

    @Test
    void annotationColumnsAreSaidOnce() throws Exception {
        Map<String, List<List<String>>> noted = sheets();
        noted.get("toppings").get(0).add("Note");
        noted.get("toppings").get(1).add("A rdfs:comment");
        SheetGraph graph = built(noted);
        AtomicReference<SheetGraphPanel> shownPanel = new AtomicReference<SheetGraphPanel>(
                shown(() -> graph, new ArrayList<SheetGraph.SheetRow>()));

        drawn(shownPanel.get());

        onTheEventThread(() -> {
            String said = shownPanel.get().said();
            assertTrue(said.contains("Annotation columns are not drawn"), said);
            assertEquals(said.indexOf("Annotation columns"), said.lastIndexOf("Annotation columns"),
                    "said once");
            return null;
        });
    }

    @Test
    void nothingIsDrawnBeforeItIsAskedFor() throws Exception {
        AtomicInteger asked = new AtomicInteger();
        SheetGraphPanel panel = shown(() -> {
            asked.incrementAndGet();
            return null;
        }, new ArrayList<SheetGraph.SheetRow>());

        onTheEventThread(() -> null);

        assertEquals(0, asked.get(), "the build waits for the pane to be asked to draw");
        assertFalse(panel.said().isEmpty());
    }
}

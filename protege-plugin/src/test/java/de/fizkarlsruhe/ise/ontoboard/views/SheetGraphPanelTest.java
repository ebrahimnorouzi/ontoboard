package de.fizkarlsruhe.ise.ontoboard.views;

import static de.fizkarlsruhe.ise.ontoboard.views.SuggestingEditorTest.onTheEventThread;
import static de.fizkarlsruhe.ise.ontoboard.views.SuggestingEditorTest.rows;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import de.fizkarlsruhe.ise.ontoboard.Counted;
import de.fizkarlsruhe.ise.ontoboard.robot.TemplateSheet;
import de.fizkarlsruhe.ise.ontoboard.sheet.SheetGraph;
import java.awt.Component;
import java.awt.Container;
import java.awt.GraphicsEnvironment;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.JComboBox;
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

    /**
     * The sheets' graph is painted by the board's own canvas (1.159.0, the look phase): its boxes
     * have the board's styles, and on a plain canvas a box on Cards had no shadow at all.
     */
    @Test
    void theSheetsGraphIsPaintedByTheBoardsCanvas() throws Exception {
        SheetGraphPanel panel = onTheEventThread(
                () -> new SheetGraphPanel(() -> null, row -> { }, () -> "pizzas"));
        assertTrue(panel.board().getCanvas()
                instanceof de.fizkarlsruhe.ise.ontoboard.canvas.BoardCanvas,
                "painted by " + panel.board().getCanvas().getClass().getName());
    }

    static SheetGraph built(Map<String, List<List<String>>> sheets) throws Exception {
        OWLOntology context = pizzeria();
        return SheetGraph.build(sheets, context, TemplateSheet.prefixesOf(context));
    }

    /** A pane on screen, drawing what {@code build} gives, the current sheet "pizzas". */
    private SheetGraphPanel shown(java.util.function.Supplier<SheetGraph> build,
            List<SheetGraph.SheetRow> wentTo) throws Exception {
        return shown(build, wentTo, () -> "pizzas");
    }

    /** A pane on screen, drawing what {@code build} gives, the editor showing {@code here}. */
    private SheetGraphPanel shown(java.util.function.Supplier<SheetGraph> build,
            List<SheetGraph.SheetRow> wentTo, java.util.function.Supplier<String> here)
            throws Exception {
        return onTheEventThread(() -> {
            SheetGraphPanel panel = new SheetGraphPanel(build, wentTo::add, here);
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

    /** The pizzeria's sheets with every row built, and {@code more} pizzas on "pizzas". */
    private static Map<String, List<List<String>>> withPizzas(int more) {
        Map<String, List<List<String>>> sheets = sheets();
        sheets.get("pizzas").remove(3);
        for (int i = 0; i < more; i++) {
            sheets.get("pizzas").add(new ArrayList<String>(java.util.Arrays.asList("ex:pizzas" + i,
                    "pizzas " + i, "ex:Pizza")));
        }
        return sheets;
    }

    /** How many boxes the pane's graph holds. */
    private static int boxesDrawn(SheetGraphPanel panel) {
        return panel.graph().getChildVertices(panel.graph().getDefaultParent()).length;
    }

    /** The ids of the boxes the pane's graph holds, those the drawing failed to take away too. */
    private static Set<String> boxIds(SheetGraphPanel panel) {
        Set<String> ids = new HashSet<String>();
        for (Object box : panel.graph().getChildVertices(panel.graph().getDefaultParent())) {
            ids.add(panel.graph().getIdForCell(box));
        }
        return ids;
    }

    /** The drop-down above the graph that chooses the sheets to draw. */
    @SuppressWarnings("unchecked")
    private static JComboBox<String> sheetChooser(Container in) {
        for (Component child : in.getComponents()) {
            if (child instanceof JComboBox) {
                return (JComboBox<String>) child;
            }
            if (child instanceof Container) {
                JComboBox<String> deeper = sheetChooser((Container) child);
                if (deeper != null) {
                    return deeper;
                }
            }
        }
        return null;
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

    /**
     * A build that finishes after a newer one was asked for is dropped. Looked at once the drop
     * has happened, not 300 ms after the older build returned: its result could reach the event
     * thread later than that, and the drop then went untested (1.159.0, Task 2's sweep).
     */
    @Test
    void aNewerRequestDropsAnOlderResult() throws Exception {
        Map<String, List<List<String>>> older = sheets();
        older.get("toppings").add(new ArrayList<String>(java.util.Arrays.asList("ex:stale",
                "stale", "ex:Topping")));
        SheetGraph olderGraph = built(older);
        SheetGraph newerGraph = built(sheets());
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch dropped = new CountDownLatch(1);
        AtomicInteger asked = new AtomicInteger();
        SheetGraphPanel panel = shown(() -> {
            if (asked.incrementAndGet() == 1) {
                try {
                    release.await(60, TimeUnit.SECONDS);
                } catch (InterruptedException stopped) {
                    Thread.currentThread().interrupt();
                }
                return olderGraph;
            }
            return newerGraph;
        }, new ArrayList<SheetGraph.SheetRow>());

        onTheEventThread(() -> {
            panel.whenDropped(dropped::countDown);
            panel.redraw();
            return null;
        });
        drawn(panel);
        release.countDown();
        assertTrue(dropped.await(60, TimeUnit.SECONDS), "the older result was not dropped");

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

    /** 300 pizzas and 300 toppings: more than 500 boxes together, fewer than 500 each. */
    private static Map<String, List<List<String>>> twoLargeSheets() {
        Map<String, List<List<String>>> large = sheets();
        for (String sheet : new String[] {"pizzas", "toppings"}) {
            for (int i = 0; i < 300; i++) {
                large.get(sheet).add(new ArrayList<String>(java.util.Arrays.asList(
                        "ex:" + sheet + i, sheet + " " + i,
                        sheet.equals("pizzas") ? "ex:Pizza" : "ex:Topping")));
            }
        }
        return large;
    }

    /**
     * S8 (1.159.0; 1.157.0's minor): drawn in place of all the sheets, the sheet the editor showed
     * stayed drawn when another tab was shown, and "Choose another sheet above" meant this pane's
     * list. The sheet shown now is drawn, and the pane says how to draw another.
     */
    @Test
    void aboveFiveHundredBoxesTheDrawingFollowsTheSheetShown() throws Exception {
        SheetGraph graph = built(twoLargeSheets());
        final java.util.concurrent.atomic.AtomicReference<String> here =
                new java.util.concurrent.atomic.AtomicReference<String>("pizzas");
        SheetGraphPanel panel = shown(() -> graph, new ArrayList<SheetGraph.SheetRow>(),
                here::get);
        drawn(panel);

        onTheEventThread(() -> {
            assertNotNull(panel.graph().getCellForId(EX + "pizzas1"), panel.said());
            here.set("toppings");
            panel.sheetShown();
            assertNotNull(panel.graph().getCellForId(EX + "toppings1"),
                    "the sheet shown now: " + panel.said());
            assertNull(panel.graph().getCellForId(EX + "pizzas1"), "not the one before");
            String said = panel.said();
            assertTrue(said.contains("toppings") && said.contains("tab")
                    && said.contains("this pane's list"), said);
            return null;
        });
    }

    /** S8: a sheet chosen in the pane's own list is the person's choice: another tab leaves it. */
    @Test
    void aSheetChosenInThePanesListStaysWhenAnotherIsShown() throws Exception {
        SheetGraph graph = built(twoLargeSheets());
        final java.util.concurrent.atomic.AtomicReference<String> here =
                new java.util.concurrent.atomic.AtomicReference<String>("toppings");
        SheetGraphPanel panel = shown(() -> graph, new ArrayList<SheetGraph.SheetRow>(),
                here::get);
        drawn(panel);

        onTheEventThread(() -> {
            sheetChooser(panel).setSelectedItem("pizzas");
            here.set("pizzas");
            panel.sheetShown();
            here.set("toppings");
            panel.sheetShown();
            assertEquals("pizzas", sheetChooser(panel).getSelectedItem());
            assertNotNull(panel.graph().getCellForId(EX + "pizzas1"));
            assertNull(panel.graph().getCellForId(EX + "toppings1"), panel.said());
            return null;
        });
    }

    /**
     * 1.157.0's review, finding 2: a sheet chosen above was drawn whole, however large - projected,
     * laid out and routed on the event thread each time the pane drew - and a sheet of thousands
     * of rows froze Protégé. Above 500 boxes it is not drawn, the drawing before it does not stay
     * as if it were this one, and the pane says why and what helps.
     */
    @Test
    void aChosenSheetOfMoreThanFiveHundredBoxesIsNotDrawn() throws Exception {
        SheetGraph graph = built(withPizzas(510));
        SheetGraphPanel panel = shown(() -> graph, new ArrayList<SheetGraph.SheetRow>(),
                () -> "toppings");
        drawn(panel);
        int boxes = graph.onCanvas(false, "pizzas").size();

        onTheEventThread(() -> {
            assertNotNull(panel.graph().getCellForId(EX + "basil"), "the toppings, drawn first");
            sheetChooser(panel).setSelectedItem("pizzas");
            assertEquals(0, boxesDrawn(panel), "pizzas, " + boxes + " boxes, is drawn, or the "
                    + "toppings stay");
            String said = panel.said();
            assertTrue(said.contains("pizzas") && said.contains(Counted.of(boxes, "box", "boxes"))
                    && said.contains("500") && said.contains("not drawn"), said);
            assertTrue(said.contains("Choose another sheet in this pane's list"), said);
            assertFalse(said.contains("Show the ontology"), "it is off: " + said);
            return null;
        });
    }

    /**
     * Found by finding 2's test: the graph is read-only, so its boxes cannot be deleted, and the
     * drawing takes a box no longer wanted away by deleting it - the sheet drawn before stayed
     * among the boxes of the sheet chosen, as if they were its own.
     */
    @Test
    void anotherSheetChosenLeavesNoBoxOfTheSheetBefore() throws Exception {
        SheetGraph graph = built(sheets());
        SheetGraphPanel panel = shown(() -> graph, new ArrayList<SheetGraph.SheetRow>());
        drawn(panel);

        onTheEventThread(() -> {
            sheetChooser(panel).setSelectedItem("toppings");
            assertTrue(boxIds(panel).contains(EX + "basil"), boxIds(panel).toString());
            sheetChooser(panel).setSelectedItem("pizzas");
            assertFalse(boxIds(panel).contains(EX + "basil"),
                    "basil, a topping no pizza has, is still drawn: " + boxIds(panel));
            assertTrue(boxIds(panel).contains(EX + "margherita"));
            return null;
        });
    }

    /** Finding 2: all the sheets fall back to the current one - not when it is above 500 too. */
    @Test
    void aCurrentSheetOfMoreThanFiveHundredBoxesIsNotDrawnInItsPlace() throws Exception {
        SheetGraph graph = built(withPizzas(510));
        SheetGraphPanel panel = shown(() -> graph, new ArrayList<SheetGraph.SheetRow>());

        drawn(panel);

        int boxes = graph.onCanvas(false, "pizzas").size();
        onTheEventThread(() -> {
            assertEquals(0, boxesDrawn(panel), "pizzas, the current sheet, " + boxes + " boxes");
            String said = panel.said();
            assertTrue(said.contains("pizzas") && said.contains(Counted.of(boxes, "box", "boxes"))
                    && said.contains("500") && said.contains("not drawn"), said);
            return null;
        });
    }

    /**
     * Finding 2: with no current sheet to fall back to, all the sheets were drawn, however many.
     * Show the ontology adds boxes, so turning it off is said to help when it is on.
     */
    @Test
    void allTheSheetsAboveFiveHundredBoxesWithNoCurrentSheetAreNotDrawn() throws Exception {
        SheetGraph graph = built(withPizzas(510));
        SheetGraphPanel panel = shown(() -> graph, new ArrayList<SheetGraph.SheetRow>(),
                () -> null);

        drawn(panel);

        int boxes = graph.onCanvas(false, null).size();
        onTheEventThread(() -> {
            assertEquals(0, boxesDrawn(panel), "the sheets, " + boxes + " boxes");
            String said = panel.said();
            assertTrue(said.contains("The sheets") && said.contains(Counted.of(boxes, "box",
                    "boxes")) && said.contains("500") && said.contains("not drawn"), said);
            panel.showTheOntology().doClick();
            assertEquals(0, boxesDrawn(panel));
            assertTrue(panel.said().contains("Show the ontology"), panel.said());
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

    /** Task 23's hand check: an empty list of rows not drawn took the graph's room. */
    @Test
    void theListOfRowsNotDrawnIsHiddenWhenEveryRowIsDrawn() throws Exception {
        Map<String, List<List<String>>> clean = sheets();
        clean.get("pizzas").remove(3);
        SheetGraph graph = built(clean);
        SheetGraphPanel panel = shown(() -> graph, new ArrayList<SheetGraph.SheetRow>());

        drawn(panel);

        onTheEventThread(() -> {
            assertFalse(javax.swing.SwingUtilities.getAncestorOfClass(javax.swing.JScrollPane.class,
                    panel.notDrawn()).isVisible(), "nothing to list, so no list");
            return null;
        });
    }

    /**
     * Task 23's hand check: on pizza-bfo's knowledge graph, with the ontology shown, the pane
     * first showed the graph's top left corner, where no box was: the hierarchy's top sat far
     * to the right. The first view is the topmost box.
     */
    @Test
    void theFirstViewShowsTheTopOfTheGraph() throws Exception {
        Map<String, List<List<String>>> wide = sheets();
        for (int i = 0; i < 300; i++) {
            wide.get("pizzas").add(new ArrayList<String>(java.util.Arrays.asList("ex:pizzas" + i,
                    "pizzas " + i, "ex:Pizza")));
        }
        SheetGraph graph = built(wide);
        SheetGraphPanel panel = shown(() -> graph, new ArrayList<SheetGraph.SheetRow>());

        drawn(panel);

        onTheEventThread(() -> {
            com.mxgraph.view.mxCellState top = null;
            for (Object cell : panel.graph().getChildVertices(panel.graph().getDefaultParent())) {
                com.mxgraph.view.mxCellState state = panel.graph().getView().getState(cell);
                if (state != null && (top == null || state.getY() < top.getY())) {
                    top = state;
                }
            }
            assertNotNull(top);
            java.awt.Rectangle seen = panel.board().getViewport().getViewRect();
            assertTrue(seen.intersects(top.getRectangle()), "the topmost box, at "
                    + top.getRectangle() + ", is in view: " + seen);
            return null;
        });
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

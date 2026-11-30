package de.fizkarlsruhe.ise.ontoboard.axiom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.JFrame;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.JTree;
import javax.swing.ListModel;
import javax.swing.SwingUtilities;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.TreePath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLEntity;
import org.semanticweb.owlapi.model.OWLObjectProperty;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyManager;

/**
 * F1 (1.156.0): the chooser's window - a search over a list, and the hierarchy beside it. Choose
 * target and Create relation both use it. Every part of it is reachable at the dialog's size,
 * choosing in the tree chooses in the list, typing narrows both, nothing is chosen until a person
 * chooses, and properties come under "Fit source -> target" and "Others".
 *
 * <p>Runs at the display's scale, and again at 1.5 in the surefire execution "scaled".
 */
class TermChooserPanelAtScaleTest {

    private static final String OBO = "http://purl.obolibrary.org/obo/";
    private static final String NS = "https://example.org/pizzabfo/";

    private JFrame frame;
    private OWLOntologyManager manager;
    private OWLDataFactory factory;
    private OWLOntology ontology;
    private OWLClass pizza;
    private OWLClass topping;

    @BeforeEach
    void anOntologyAndADisplay() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "the chooser needs a display");
        manager = OWLManager.createOWLOntologyManager();
        factory = manager.getOWLDataFactory();
        ontology = manager.createOntology(IRI.create("https://example.org/pizzabfo.owl"));
        OWLClass material = labelled(factory.getOWLClass(IRI.create(OBO + "BFO_0000040")),
                "material entity");
        OWLClass object = labelled(factory.getOWLClass(IRI.create(OBO + "BFO_0000030")),
                "object");
        OWLClass part = labelled(factory.getOWLClass(IRI.create(OBO + "BFO_0000024")),
                "fiat object part");
        OWLClass base = labelled(factory.getOWLClass(IRI.create(NS + "PIZZABFO_0000003")),
                "pizza base");
        pizza = labelled(factory.getOWLClass(IRI.create(NS + "PIZZABFO_0000001")), "pizza");
        topping = labelled(factory.getOWLClass(IRI.create(NS + "PIZZABFO_0000002")), "topping");
        manager.addAxiom(ontology, factory.getOWLSubClassOfAxiom(object, material));
        manager.addAxiom(ontology, factory.getOWLSubClassOfAxiom(part, material));
        manager.addAxiom(ontology, factory.getOWLSubClassOfAxiom(base, part));
        manager.addAxiom(ontology, factory.getOWLSubClassOfAxiom(pizza, object));
        manager.addAxiom(ontology, factory.getOWLSubClassOfAxiom(topping, object));
        OWLObjectProperty hasTopping = labelled(
                factory.getOWLObjectProperty(IRI.create(NS + "hasTopping")), "has topping");
        OWLObjectProperty bearerOf = labelled(
                factory.getOWLObjectProperty(IRI.create(NS + "bearerOf")), "bearer of");
        OWLClass bearer = labelled(factory.getOWLClass(IRI.create(NS + "qualityBearer")),
                "quality bearer");
        manager.addAxiom(ontology, factory.getOWLObjectPropertyDomainAxiom(hasTopping, pizza));
        manager.addAxiom(ontology, factory.getOWLObjectPropertyRangeAxiom(hasTopping, topping));
        manager.addAxiom(ontology, factory.getOWLObjectPropertyDomainAxiom(bearerOf, bearer));
    }

    private <T extends OWLEntity> T labelled(T entity, String label) {
        manager.addAxiom(ontology, factory.getOWLDeclarationAxiom(entity));
        manager.addAxiom(ontology, factory.getOWLAnnotationAssertionAxiom(factory.getRDFSLabel(),
                entity.getIRI(), factory.getOWLLiteral(label, "en")));
        return entity;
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

    /** At the dialog's size: the search, the list, the tree and the tick all in sight. */
    @Test
    void everyControlIsReachableAtTheDialogSize() throws Exception {
        TermChooserPanel panel = shown(TermChoices.classes(ontology,
                Collections.<IRI>emptyList(), true), "Show every class, not only the board's");

        onTheEventThread(() -> {
            Container content = frame.getContentPane();
            Rectangle inside = new Rectangle(0, 0, content.getWidth(), content.getHeight());
            Component[] parts = {find(panel, JTextField.class),
                    scrollOf(find(panel, JList.class)), scrollOf(find(panel, JTree.class)),
                    panel.beyondTheBoard()};
            for (Component part : parts) {
                assertNotNull(part);
                assertTrue(part.isShowing(), part.getClass().getSimpleName() + " is not showing");
                Rectangle at = SwingUtilities.convertRectangle(part.getParent(), part.getBounds(),
                        content);
                assertTrue(inside.contains(at), part.getClass().getSimpleName() + " at " + at
                        + " is not inside " + inside);
            }
            for (Component scroll : new Component[] {parts[1], parts[2]}) {
                assertTrue(scroll.getWidth() >= 150 && scroll.getHeight() >= 120,
                        "too small to use: " + scroll.getBounds());
            }
            painted(content);
            return null;
        });
    }

    @Test
    void choosingInTheTreeSelectsTheListEntry() throws Exception {
        TermChooserPanel panel = shown(TermChoices.classes(ontology,
                Collections.<IRI>emptyList(), true), null);

        onTheEventThread(() -> {
            JTree tree = find(panel, JTree.class);
            int row = rowOf(tree, "object");
            tree.setSelectionRow(row);

            assertEquals("object", panel.chosen().label());
            Object inList = find(panel, JList.class).getSelectedValue();
            assertTrue(inList instanceof TermChoices.Entry, String.valueOf(inList));
            assertEquals("object", ((TermChoices.Entry) inList).label());
            return null;
        });
    }

    @Test
    void typingFiltersListAndTree() throws Exception {
        TermChooserPanel panel = shown(TermChoices.classes(ontology,
                Collections.<IRI>emptyList(), true), null);

        onTheEventThread(() -> {
            find(panel, JTextField.class).setText("base");
            List<String> listed = entriesIn(find(panel, JList.class).getModel());
            assertEquals(Collections.singletonList("pizza base"), listed);
            JTree tree = find(panel, JTree.class);
            int row = rowOf(tree, "pizza base");
            assertTrue(row >= 0, "pizza base is not in sight in the tree");
            assertTrue(tree.isVisible(tree.getPathForRow(row)), "its ancestors are opened");
            return null;
        });
    }

    @Test
    void chosenIsNullUntilAClick() throws Exception {
        TermChooserPanel panel = shown(TermChoices.classes(ontology,
                Collections.<IRI>emptyList(), true), null);

        onTheEventThread(() -> {
            JList<?> list = find(panel, JList.class);
            assertNull(panel.chosen(), "nothing is chosen for the person");
            assertEquals(-1, list.getSelectedIndex());
            assertEquals(0, find(panel, JTree.class).getSelectionCount());
            find(panel, JTextField.class).setText("pizza base");
            assertNull(panel.chosen(), "one match is not a choice");
            assertEquals(-1, list.getSelectedIndex());

            list.setSelectedIndex(0);

            assertEquals("pizza base", panel.chosen().label());
            return null;
        });
    }

    /** One match and Enter: it is taken, and the dialog is told (Task 24: "boil", Enter). */
    @Test
    void enterWithOneMatchTakesIt() throws Exception {
        TermChooserPanel panel = shown(TermChoices.classes(ontology,
                Collections.<IRI>emptyList(), true), null);
        List<String> told = new ArrayList<String>();

        onTheEventThread(() -> {
            panel.onEnterWithOnlyMatch(() -> told.add("enter"));
            JTextField field = find(panel, JTextField.class);
            field.setText("obj");
            field.postActionEvent();
            assertTrue(told.isEmpty(), "two match obj: object and fiat object part");
            assertNull(panel.chosen());

            field.setText("pizza base");
            field.postActionEvent();

            assertEquals(Collections.singletonList("enter"), told);
            assertEquals("pizza base", panel.chosen().label());
            return null;
        });
    }

    @Test
    void theFitHeadingsShowForProperties() throws Exception {
        TermChooserPanel panel = shown(TermChoices.objectProperties(ontology, pizza, topping),
                null);

        onTheEventThread(() -> {
            JList<?> list = find(panel, JList.class);
            ListModel<?> model = list.getModel();
            List<String> rows = new ArrayList<String>();
            for (int at = 0; at < model.getSize(); at++) {
                Object row = model.getElementAt(at);
                rows.add(row instanceof TermChoices.Entry ? ((TermChoices.Entry) row).label()
                        : String.valueOf(row));
            }
            assertEquals(java.util.Arrays.asList("Fit pizza → topping", "has topping",
                    "Others", "bearer of"), rows);

            list.setSelectedIndex(0);
            assertNull(panel.chosen(), "a heading is not a property");
            return null;
        });
    }

    /**
     * A property's row keeps its grey line of domain and range in sight. In Create relation's
     * list, about 240 px wide, the probe of Task 25 found the first line wrapped onto a second,
     * and the cell, two lines high, had no room left for the scope.
     */
    @Test
    void aPropertyRowsScopeLineStaysInSightInANarrowList() throws Exception {
        TermChooserPanel panel = shown(TermChoices.objectProperties(ontology, pizza, topping),
                null);

        onTheEventThread(() -> {
            JList<Object> list = find(panel, JList.class);
            Object row = null;
            for (int at = 0; at < list.getModel().getSize() && row == null; at++) {
                if (list.getModel().getElementAt(at) instanceof TermChoices.Entry) {
                    row = list.getModel().getElementAt(at);
                }
            }
            javax.swing.JLabel cell = (javax.swing.JLabel) list.getCellRenderer()
                    .getListCellRendererComponent(list, row, 1, false, false);
            javax.swing.text.View html = (javax.swing.text.View) cell.getClientProperty(
                    javax.swing.plaf.basic.BasicHTML.propertyKey);
            assertNotNull(html, "a property's row is two lines of HTML");
            html.setSize(120, 0);
            float needed = html.getPreferredSpan(javax.swing.text.View.Y_AXIS);
            java.awt.Insets insets = cell.getInsets();
            assertTrue(needed + insets.top + insets.bottom <= list.getFixedCellHeight(),
                    needed + " px of text in a cell " + list.getFixedCellHeight() + " px high");
            return null;
        });
    }

    /**
     * Packed at its own size, as Create relation's dialog packs it, the list has room for its
     * rows and is no narrower than the tree. The probe of Task 25 found it about 240 px wide
     * beside a wider tree: the list's own width is a fixed 120 px, so it stopped there.
     */
    @Test
    void theListHasRoomForItsRowsWhenPacked() throws Exception {
        // As imported properties are named: a tree as wide as its longest label.
        labelled(factory.getOWLObjectProperty(IRI.create(NS + "longOne")),
                "is the specified input of some completely executed planned process");
        TermChooserPanel panel = shown(TermChoices.objectProperties(ontology, pizza, topping),
                null);

        onTheEventThread(() -> {
            frame.pack();
            frame.validate();
            Component list = scrollOf(find(panel, JList.class));
            Component tree = scrollOf(find(panel, JTree.class));
            assertTrue(list.getWidth() >= 300, "the list is " + list.getWidth() + " px");
            assertTrue(list.getWidth() >= tree.getWidth(),
                    "the list is " + list.getWidth() + " px, the tree " + tree.getWidth());
            return null;
        });
    }

    // ---------- plumbing ----------

    /** The panel in a window of the dialog's size, 620 x 460, off the screen. */
    private TermChooserPanel shown(TermChoices choices, String tick) throws Exception {
        return onTheEventThread(() -> {
            TermChooserPanel panel = tick == null ? new TermChooserPanel(choices, "a term")
                    : new TermChooserPanel(choices, "a term", tick);
            frame = new JFrame();
            JPanel content = new JPanel(new BorderLayout());
            content.add(panel, BorderLayout.CENTER);
            frame.setContentPane(content);
            frame.setSize(620, 460);
            // Off the screen: a test must not steal focus.
            frame.setLocation(-4000, -4000);
            frame.setVisible(true);
            frame.validate();
            return panel;
        });
    }

    private static Component scrollOf(Component inside) {
        Component up = inside;
        while (up != null && !(up instanceof JScrollPane)) {
            up = up.getParent();
        }
        return up;
    }

    private static List<String> entriesIn(ListModel<?> model) {
        List<String> labels = new ArrayList<String>();
        for (int at = 0; at < model.getSize(); at++) {
            Object row = model.getElementAt(at);
            if (row instanceof TermChoices.Entry) {
                labels.add(((TermChoices.Entry) row).label());
            }
        }
        return labels;
    }

    /** The tree's row of the entry labelled so, opening its ancestors to reach it; -1 if none. */
    private static int rowOf(JTree tree, String label) {
        for (int row = 0; row < tree.getRowCount(); row++) {
            TreePath path = tree.getPathForRow(row);
            Object node = path.getLastPathComponent();
            Object entry = node instanceof DefaultMutableTreeNode
                    ? ((DefaultMutableTreeNode) node).getUserObject() : null;
            if (entry instanceof TermChoices.Entry
                    && label.equals(((TermChoices.Entry) entry).label())) {
                return row;
            }
            if (!tree.isExpanded(row)) {
                tree.expandRow(row);
            }
        }
        return -1;
    }

    private static <T extends Component> T find(Container in, Class<T> type) {
        for (Component child : in.getComponents()) {
            if (type.isInstance(child)) {
                return type.cast(child);
            }
            if (child instanceof Container) {
                T found = find((Container) child, type);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    /** Painted at the display's scale, as a person sees it: it must paint without throwing. */
    private static BufferedImage painted(Component component) {
        AffineTransform scale = GraphicsEnvironment.getLocalGraphicsEnvironment()
                .getDefaultScreenDevice().getDefaultConfiguration().getDefaultTransform();
        BufferedImage picture = new BufferedImage(
                (int) Math.ceil(component.getWidth() * scale.getScaleX()),
                (int) Math.ceil(component.getHeight() * scale.getScaleY()),
                BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = picture.createGraphics();
        graphics.transform(scale);
        component.paint(graphics);
        graphics.dispose();
        String folder = System.getProperty("ontoboard.pictures");
        if (folder != null) {
            try {
                javax.imageio.ImageIO.write(picture, "png", new java.io.File(folder,
                        "term-chooser-" + scale.getScaleX() + ".png"));
            } catch (java.io.IOException unwritten) {
                throw new java.io.UncheckedIOException(unwritten);
            }
        }
        return picture;
    }

    private static <T> T onTheEventThread(Callable<T> work) throws Exception {
        AtomicReference<T> result = new AtomicReference<T>();
        AtomicReference<Throwable> thrown = new AtomicReference<Throwable>();
        SwingUtilities.invokeAndWait(() -> {
            try {
                result.set(work.call());
            } catch (Throwable failed) {
                thrown.set(failed);
            }
        });
        if (thrown.get() instanceof Exception) {
            throw (Exception) thrown.get();
        }
        if (thrown.get() instanceof Error) {
            throw (Error) thrown.get();
        }
        return result.get();
    }
}

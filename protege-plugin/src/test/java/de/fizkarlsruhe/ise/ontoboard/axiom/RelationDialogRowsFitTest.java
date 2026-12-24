package de.fizkarlsruhe.ise.ontoboard.axiom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.awt.Component;
import java.awt.Container;
import java.awt.GraphicsEnvironment;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.JDialog;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.JViewport;
import javax.swing.ListModel;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.AddImport;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLEntity;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyManager;

/**
 * M10 (1.160.0): Create relation's list cut its rows at the dialog's opening size. In the pizza
 * project the probe of Task 14 found 15 rows wider than the list's 273 px - "characteristic of -
 * obo:RO_0000052 · ontology_import" wanted 310 - and each lost its source mid-word, with no dots.
 * Every row is whole in the dialog as it opens: the imported rows the probe saw, and BFO 2020's
 * longest property labels.
 */
class RelationDialogRowsFitTest {

    private static final String OBO = "http://purl.obolibrary.org/obo/";
    private static final String SKOS = "http://www.w3.org/2004/02/skos/core#";

    /** Imported from a module named ontology_import, as the pizza project's were. */
    private static final String[][] IMPORTED = {
        {OBO + "RO_0000052", "characteristic of"},
        {SKOS + "broaderTransitive", "has broader transitive"},
        {SKOS + "narrowerTransitive", "has narrower transitive"},
        {OBO + "BFO_0000111", "has proper continuant part at all times"},
        {OBO + "BFO_0000137", "proper continuant part of at all times"},
    };

    @BeforeEach
    void display() {
        assumeFalse(GraphicsEnvironment.isHeadless(), "the dialog needs a display");
    }

    @Test
    void everyRowIsWholeInTheDialogAsItOpens() throws Exception {
        assertEquals("", cut());
    }

    /**
     * The rows wider than the list, in the dialog packed as it opens but not shown; "" when none
     * is.
     */
    private static String cut() throws Exception {
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLDataFactory factory = manager.getOWLDataFactory();
        IRI moduleIri = IRI.create("https://example.org/pizza/imports/ontology_import.owl");
        OWLOntology module = manager.createOntology(moduleIri);
        for (String[] property : IMPORTED) {
            labelled(module, factory.getOWLObjectProperty(IRI.create(property[0])), property[1]);
        }
        OWLOntology pizza = manager.createOntology(IRI.create("https://example.org/pizza.owl"));
        manager.applyChange(new AddImport(pizza, factory.getOWLImportsDeclaration(moduleIri)));
        OWLClass margherita = labelled(pizza,
                factory.getOWLClass(IRI.create("https://example.org/pizza#Margherita")),
                "margherita");
        OWLClass tomato = labelled(pizza,
                factory.getOWLClass(IRI.create("https://example.org/pizza#TomatoTopping")),
                "tomato topping");
        return onTheEventThread(() -> {
            RelationDialog.Form form = RelationDialog.build(pizza, margherita, tomato);
            JOptionPane pane = new JOptionPane(form.panel, JOptionPane.PLAIN_MESSAGE,
                    JOptionPane.OK_CANCEL_OPTION);
            // Packed, as RelationDialog's own opens it.
            JDialog dialog = pane.createDialog(null, "Create relation");
            try {
                assumeTrue(dialog.getSize().equals(dialog.getPreferredSize()),
                        "the screen holds the dialog at " + dialog.getSize() + " only");
                dialog.validate();
                @SuppressWarnings("unchecked")
                JList<Object> list = find(form.chooser, JList.class);
                int room = ((JViewport) list.getParent()).getExtentSize().width;
                // With a real ontology's properties the list scrolls, and its bar takes room:
                // the probe's 273 px. Five rows here do not need it, so it is taken off.
                JScrollBar bar = ((JScrollPane) list.getParent().getParent())
                        .getVerticalScrollBar();
                if (!bar.isVisible()) {
                    room -= bar.getPreferredSize().width;
                }
                ListModel<Object> model = list.getModel();
                List<String> cut = new ArrayList<String>();
                for (int at = 0; at < model.getSize(); at++) {
                    Object row = model.getElementAt(at);
                    if (!(row instanceof TermChoices.Entry)) {
                        continue;
                    }
                    Component cell = list.getCellRenderer().getListCellRendererComponent(list,
                            row, at, false, false);
                    if (cell.getPreferredSize().width > room) {
                        cut.add("\"" + row + "\" needs " + cell.getPreferredSize().width);
                    }
                }
                return cut.isEmpty() ? "" : "a list " + room + " px wide in a dialog of "
                        + dialog.getWidth() + " x " + dialog.getHeight() + ":\n"
                        + String.join("\n", cut);
            } finally {
                dialog.dispose();
            }
        });
    }

    private static <T extends OWLEntity> T labelled(OWLOntology ontology, T entity, String label) {
        OWLOntologyManager manager = ontology.getOWLOntologyManager();
        OWLDataFactory factory = manager.getOWLDataFactory();
        manager.addAxiom(ontology, factory.getOWLDeclarationAxiom(entity));
        manager.addAxiom(ontology, factory.getOWLAnnotationAssertionAxiom(factory.getRDFSLabel(),
                entity.getIRI(), factory.getOWLLiteral(label, "en")));
        return entity;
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

package de.fizkarlsruhe.ise.ontoboard.axiom;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.awt.Component;
import java.awt.Container;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.JTree;
import javax.swing.SwingUtilities;
import javax.swing.tree.DefaultMutableTreeNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyManager;

/**
 * The chooser's searched tree over a hierarchy with a cycle in it: two classes stated subclasses
 * of each other, which is one way to write that they are equivalent, and legal OWL. The searched
 * tree followed the way to a match from parent to child, and in a cycle it went round without
 * end - a StackOverflowError on the Swing thread at the key press (the 1.156.0 review).
 */
class TermChooserPanelTest {

    private static final String NS = "https://example.org/cycle#";

    private final OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
    private final OWLDataFactory factory = manager.getOWLDataFactory();
    private OWLOntology ontology;

    @BeforeEach
    void alphaAndBetaEachASubclassOfTheOtherUnderARoot() throws Exception {
        ontology = manager.createOntology(IRI.create("https://example.org/cycle"));
        OWLClass root = labelled("Root", "root");
        OWLClass alpha = labelled("Alpha", "alpha");
        OWLClass beta = labelled("Beta", "beta");
        manager.addAxiom(ontology, factory.getOWLSubClassOfAxiom(alpha, beta));
        manager.addAxiom(ontology, factory.getOWLSubClassOfAxiom(beta, alpha));
        manager.addAxiom(ontology, factory.getOWLSubClassOfAxiom(alpha, root));
    }

    private OWLClass labelled(String name, String label) {
        OWLClass type = factory.getOWLClass(IRI.create(NS + name));
        manager.addAxiom(ontology, factory.getOWLDeclarationAxiom(type));
        manager.addAxiom(ontology, factory.getOWLAnnotationAssertionAxiom(factory.getRDFSLabel(),
                type.getIRI(), factory.getOWLLiteral(label, "en")));
        return type;
    }

    @Test
    void aSearchThatFindsAClassInACycleShowsTheWayToItOnce() throws Exception {
        List<String> shown = onTheEventThread(() -> {
            TermChooserPanel panel = new TermChooserPanel(TermChoices.classes(ontology,
                    Collections.<IRI>emptyList(), true), "a class");
            panel.searchField().setText("alpha");
            return rowsOf(find(panel, JTree.class));
        });

        assertEquals(Arrays.asList("root", "alpha", "beta"), shown,
                "the way to alpha, beta under it, and round no further");
    }

    private static List<String> rowsOf(JTree tree) {
        List<String> rows = new ArrayList<String>();
        for (int row = 0; row < tree.getRowCount(); row++) {
            Object node = tree.getPathForRow(row).getLastPathComponent();
            Object entry = node instanceof DefaultMutableTreeNode
                    ? ((DefaultMutableTreeNode) node).getUserObject() : node;
            rows.add(entry instanceof TermChoices.Entry ? ((TermChoices.Entry) entry).label()
                    : String.valueOf(entry));
        }
        return rows;
    }

    private static <T extends Component> T find(Container in, Class<T> type) {
        for (Component part : in.getComponents()) {
            if (type.isInstance(part)) {
                return type.cast(part);
            }
            if (part instanceof Container) {
                T found = find((Container) part, type);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static <T> T onTheEventThread(Callable<T> work) throws Exception {
        AtomicReference<T> result = new AtomicReference<T>();
        AtomicReference<Throwable> failure = new AtomicReference<Throwable>();
        SwingUtilities.invokeAndWait(() -> {
            try {
                result.set(work.call());
            } catch (Throwable thrown) {
                failure.set(thrown);
            }
        });
        if (failure.get() instanceof Error) {
            throw (Error) failure.get();
        }
        if (failure.get() != null) {
            throw new AssertionError(failure.get());
        }
        return result.get();
    }
}

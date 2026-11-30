package de.fizkarlsruhe.ise.ontoboard.views;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.axiom.TermChoices;
import de.fizkarlsruhe.ise.ontoboard.axiom.TermChooserPanel;
import java.awt.Component;
import java.awt.Container;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import javax.swing.JList;
import javax.swing.ListModel;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyManager;

/**
 * D5, F1, H1 (1.156.0): Choose target is the terms chooser. It searches, shows the hierarchy,
 * offers every class with its tick (N8) - "Add another class to the canvas first" is gone - and
 * takes nothing until a target is chosen: a list with its first item chosen related the source to
 * whatever came first in the alphabet when OK was pressed.
 */
class ChooseTargetTest {

    private static final String NS = "https://example.org/pizzabfo/";

    private OWLOntology ontology;
    private IRI pizza;
    private IRI topping;
    private IRI material;
    private List<String> board;

    @BeforeEach
    void aBoardOfTwoClassesInAnOntologyOfFour() throws Exception {
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLDataFactory factory = manager.getOWLDataFactory();
        ontology = manager.createOntology(IRI.create("https://example.org/pizzabfo.owl"));
        pizza = labelled(manager, "PIZZABFO_0000001", "pizza");
        topping = labelled(manager, "PIZZABFO_0000002", "topping");
        material = labelled(manager, "BFO_0000040", "material entity");
        IRI object = labelled(manager, "BFO_0000030", "object");
        manager.addAxiom(ontology, factory.getOWLSubClassOfAxiom(factory.getOWLClass(object),
                factory.getOWLClass(material)));
        board = Arrays.asList(pizza.toString(), topping.toString());
    }

    private IRI labelled(OWLOntologyManager manager, String local, String label) {
        OWLDataFactory factory = manager.getOWLDataFactory();
        OWLClass type = factory.getOWLClass(IRI.create(NS + local));
        manager.addAxiom(ontology, factory.getOWLDeclarationAxiom(type));
        manager.addAxiom(ontology, factory.getOWLAnnotationAssertionAxiom(factory.getRDFSLabel(),
                type.getIRI(), factory.getOWLLiteral(label, "en")));
        return type.getIRI();
    }

    /** OK with nothing chosen relates nothing: it says to choose, and asks again. */
    @Test
    void okWithoutAChoiceRelatesNothing() throws Exception {
        Answers answers = new Answers();
        answers.forms.add(chooser -> true);
        answers.forms.add(chooser -> false);

        IRI target = chooseTarget(answers);

        assertNull(target, "Cancel chooses nothing");
        assertEquals(2, answers.shown, "the form came back after OK with nothing chosen");
        assertEquals(1, answers.told.size(), String.valueOf(answers.told));
        assertTrue(answers.told.get(0).startsWith("Choose a target first"), answers.told.get(0));
    }

    /** N8: a class that is not on the board, chosen with the tick, and put on the board. */
    @Test
    void aTargetBeyondTheBoardIsReturnedAndMarkedForTheBoard() throws Exception {
        Answers answers = new Answers();
        answers.forms.add(chooser -> {
            chooser.beyondTheBoard().setSelected(true);
            chooser.searchField().setText("material entity");
            chooser.searchField().postActionEvent();
            return true;
        });

        IRI target = chooseTarget(answers);

        assertEquals(material, target);
        assertTrue(SchemaCanvasView.offTheBoard(target, board), "it goes on the board");
        assertFalse(SchemaCanvasView.offTheBoard(topping, board), "it is on the board already");
    }

    @Test
    void theSourceIsNotOffered() throws Exception {
        List<String> boardOnly = new ArrayList<String>();
        List<String> everyClass = new ArrayList<String>();
        Answers answers = new Answers();
        answers.forms.add(chooser -> {
            boardOnly.addAll(labelsIn(chooser));
            chooser.beyondTheBoard().setSelected(true);
            everyClass.addAll(labelsIn(chooser));
            return false;
        });

        chooseTarget(answers);

        assertEquals(Arrays.asList("topping"), boardOnly, "the board's classes but the source");
        assertEquals(Arrays.asList("material entity", "object", "topping"), everyClass,
                "every class but the source");
    }

    /** With only the source on the board, the chooser starts on every class: nothing else to offer. */
    @Test
    void aBoardOfOnlyTheSourceOffersEveryClass() throws Exception {
        List<String> offered = new ArrayList<String>();
        board = Arrays.asList(pizza.toString());
        Answers answers = new Answers();
        answers.forms.add(chooser -> {
            offered.addAll(labelsIn(chooser));
            assertTrue(chooser.beyondTheBoard().isSelected(), "ticked from the start");
            return false;
        });

        chooseTarget(answers);

        assertEquals(Arrays.asList("material entity", "object", "topping"), offered);
    }

    // ---------- plumbing ----------

    /** The answers a person would give, one form at a time. */
    private static final class Answers implements SchemaCanvasView.TargetDialogs {
        final Deque<Function<TermChooserPanel, Boolean>> forms =
                new ArrayDeque<Function<TermChooserPanel, Boolean>>();
        final List<String> told = new ArrayList<String>();
        int shown;

        @Override
        public boolean form(TermChooserPanel chooser, String title) {
            shown++;
            return !forms.isEmpty() && forms.poll().apply(chooser);
        }

        @Override
        public void tell(String title, String message) {
            told.add(message);
        }
    }

    private IRI chooseTarget(Answers answers) throws Exception {
        AtomicReference<IRI> chosen = new AtomicReference<IRI>();
        AtomicReference<Throwable> thrown = new AtomicReference<Throwable>();
        SwingUtilities.invokeAndWait(() -> {
            try {
                chosen.set(SchemaCanvasView.chooseTarget(null, ontology, pizza.toString(), board,
                        answers));
            } catch (Throwable failed) {
                thrown.set(failed);
            }
        });
        if (thrown.get() instanceof Error) {
            throw (Error) thrown.get();
        }
        if (thrown.get() != null) {
            throw new AssertionError(thrown.get());
        }
        return chosen.get();
    }

    private static List<String> labelsIn(TermChooserPanel chooser) {
        JList<?> list = find(chooser, JList.class);
        ListModel<?> model = list.getModel();
        List<String> labels = new ArrayList<String>();
        for (int at = 0; at < model.getSize(); at++) {
            Object row = model.getElementAt(at);
            if (row instanceof TermChoices.Entry) {
                labels.add(((TermChoices.Entry) row).label());
            }
        }
        return labels;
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
}

package de.fizkarlsruhe.ise.ontoboard.views;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.axiom.TermChoices;
import de.fizkarlsruhe.ise.ontoboard.axiom.TermChooserPanel;
import java.awt.Component;
import java.awt.Container;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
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
 * H2 (1.156.0): Make it an editorial note... asks which term with the terms chooser - the terms
 * the note lies on first, nothing chosen, OK without a choice asking again.
 */
class NoteTermChooserTest {

    private static final String NS = "https://example.org/eggboil/";

    private OWLOntology ontology;
    private IRI boiling;
    private IRI raw;
    private IRI boiled;
    private List<String> board;

    @BeforeEach
    void anEggBoard() throws Exception {
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        ontology = manager.createOntology(IRI.create("https://example.org/eggboil.owl"));
        boiling = labelled(manager, "EGGBOIL_0000000", "egg boiling");
        raw = labelled(manager, "EGGBOIL_0000001", "raw egg");
        boiled = labelled(manager, "EGGBOIL_0000002", "boiled egg");
        board = Arrays.asList(boiling.toString(), raw.toString(), boiled.toString());
    }

    private IRI labelled(OWLOntologyManager manager, String local, String label) {
        OWLDataFactory factory = manager.getOWLDataFactory();
        OWLClass type = factory.getOWLClass(IRI.create(NS + local));
        manager.addAxiom(ontology, factory.getOWLDeclarationAxiom(type));
        manager.addAxiom(ontology, factory.getOWLAnnotationAssertionAxiom(factory.getRDFSLabel(),
                type.getIRI(), factory.getOWLLiteral(label, "en")));
        return type.getIRI();
    }

    @Test
    void theTermsTheNoteLiesOnComeFirstAndNothingIsChosen() throws Exception {
        List<String> offered = new ArrayList<String>();
        List<Object> chosenAtFirst = new ArrayList<Object>();
        Answers answers = new Answers();
        answers.forms.add(chooser -> {
            offered.addAll(labelsIn(chooser));
            chosenAtFirst.add(String.valueOf(chooser.chosen()));
            return true;
        });
        answers.forms.add(chooser -> {
            chooser.searchField().setText("raw egg");
            chooser.searchField().postActionEvent();
            return true;
        });

        IRI term = chooseTermForNote(Collections.singletonList(raw), answers);

        assertEquals(Arrays.asList("raw egg", "boiled egg", "egg boiling"), offered,
                "the term under the note first, then the board's in label order");
        assertEquals(Arrays.asList("null"), chosenAtFirst, "nothing chosen for the person");
        assertEquals(1, answers.told.size(), "OK without a term asked for one");
        assertTrue(answers.told.get(0).startsWith("Choose a term first"), answers.told.get(0));
        assertEquals(raw, term);
    }

    @Test
    void cancelChoosesNothing() throws Exception {
        assertNull(chooseTermForNote(Collections.<IRI>emptyList(), new Answers()));
    }

    // ---------- plumbing ----------

    private static final class Answers implements SchemaCanvasView.TargetDialogs {
        final Deque<Function<TermChooserPanel, Boolean>> forms =
                new ArrayDeque<Function<TermChooserPanel, Boolean>>();
        final List<String> told = new ArrayList<String>();

        @Override
        public boolean form(TermChooserPanel chooser, String title) {
            return !forms.isEmpty() && forms.poll().apply(chooser);
        }

        @Override
        public void tell(String title, String message) {
            told.add(message);
        }
    }

    private IRI chooseTermForNote(List<IRI> lyingOn, Answers answers) throws Exception {
        AtomicReference<IRI> chosen = new AtomicReference<IRI>();
        AtomicReference<Throwable> thrown = new AtomicReference<Throwable>();
        SwingUtilities.invokeAndWait(() -> {
            try {
                chosen.set(SchemaCanvasView.chooseTermForNote(null, ontology, board, lyingOn,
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

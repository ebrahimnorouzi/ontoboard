package de.fizkarlsruhe.ise.ontoboard.axiom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.function.Function;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.AddImport;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLEntity;
import org.semanticweb.owlapi.model.OWLObjectProperty;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyManager;

/**
 * D5 (1.156.0): Create relation chose its property for the person - the first in the alphabet -
 * so OK without a look related the two terms by it. Its property is chosen in the terms chooser
 * now: nothing at the start, the ones that fit first, OK without one asks for one, and New
 * property... makes one named what the search holds.
 */
class RelationDialogTest {

    private static final String OBO = "http://purl.obolibrary.org/obo/";
    private static final String EGG = "https://example.org/eggboil/EGGBOIL_";

    private OWLOntology edit;
    private OWLDataFactory df;
    private OWLClass boiling;
    private OWLClass boiled;
    private OWLObjectProperty output;

    private void label(OWLOntologyManager manager, OWLOntology in, OWLEntity entity, String label) {
        manager.addAxiom(in, df.getOWLDeclarationAxiom(entity));
        manager.addAxiom(in, df.getOWLAnnotationAssertionAxiom(df.getRDFSLabel(), entity.getIRI(),
                df.getOWLLiteral(label)));
    }

    @BeforeEach
    void eggProject() throws Exception {
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        df = manager.getOWLDataFactory();
        OWLOntology module = manager.createOntology(
                IRI.create("https://example.org/eggboil/imports/m.owl"));
        OWLClass process = df.getOWLClass(IRI.create(OBO + "COB_0000035"));
        OWLClass object = df.getOWLClass(IRI.create(OBO + "BFO_0000030"));
        OWLObjectProperty input = df.getOWLObjectProperty(IRI.create(OBO + "OBI_0000293"));
        output = df.getOWLObjectProperty(IRI.create(OBO + "OBI_0000299"));
        label(manager, module, process, "completely executed planned process");
        label(manager, module, object, "object");
        label(manager, module, input, "has specified input");
        label(manager, module, output, "has specified output");
        manager.addAxiom(module, df.getOWLObjectPropertyDomainAxiom(input, process));
        manager.addAxiom(module, df.getOWLObjectPropertyDomainAxiom(output, process));
        edit = manager.createOntology(IRI.create("https://example.org/eggboil/eggboil.owl"));
        manager.applyChange(new AddImport(edit, df.getOWLImportsDeclaration(
                IRI.create("https://example.org/eggboil/imports/m.owl"))));
        boiling = df.getOWLClass(IRI.create(EGG + "0001000"));
        boiled = df.getOWLClass(IRI.create(EGG + "0001002"));
        label(manager, edit, boiling, "egg boiling");
        label(manager, edit, boiled, "boiled egg");
        manager.addAxiom(edit, df.getOWLSubClassOfAxiom(boiling, process));
        manager.addAxiom(edit, df.getOWLSubClassOfAxiom(boiled, object));
    }

    /** A person at the dialog: what they do at each showing of the form. */
    private static final class Person implements RelationDialog.Dialogs {
        final Deque<Function<RelationDialog.Form, Boolean>> forms =
                new ArrayDeque<Function<RelationDialog.Form, Boolean>>();
        final List<String> titles = new ArrayList<String>();
        int shown;

        @Override
        public boolean form(RelationDialog.Form form) {
            shown++;
            return !forms.isEmpty() && forms.poll().apply(form);
        }

        @Override
        public void tell(String title, String message) {
            titles.add(title);
        }

        @Override
        public boolean ask(String title, String question) {
            return false;
        }
    }

    /** Chosen as a person can: its label typed, and Enter on the one match. */
    static void choose(RelationDialog.Form form, String label) {
        form.chooser.searchField().setText(label);
        form.chooser.searchField().postActionEvent();
    }

    @Test
    void noPropertyIsChosenAtTheStart() {
        RelationDialog.Form form = RelationDialog.build(edit, boiling, boiled);

        assertNull(form.chosen());
        assertNull(form.chooser.chosen());
    }

    @Test
    void okWithoutAPropertyAsksForOne() {
        RelationDialog.Form form = RelationDialog.build(edit, boiling, boiled);
        Person person = new Person();
        person.forms.add(shown -> true);
        person.forms.add(shown -> {
            choose(shown, "has specified output");
            return true;
        });

        RelationDialog.Choice choice = RelationDialog.ask(form, edit, person);

        assertEquals(Collections.singletonList("No property"), person.titles);
        assertEquals(2, person.shown, "the form came back");
        assertEquals(output, choice.getProperty());
        assertNull(choice.getNewPropertyName());
    }

    @Test
    void newPropertyTakesTheSearchText() {
        RelationDialog.Form form = RelationDialog.build(edit, boiling, boiled);
        Person person = new Person();
        person.forms.add(shown -> {
            shown.chooser.searchField().setText("has crust");
            shown.newProperty.doClick();
            return true;
        });

        RelationDialog.Choice choice = RelationDialog.ask(form, edit, person);

        assertNull(choice.getProperty());
        assertEquals("has crust", choice.getNewPropertyName());
        assertTrue(person.titles.isEmpty(), String.valueOf(person.titles));
    }

    @Test
    void theSentenceFollowsTheChosenProperty() {
        RelationDialog.Form form = RelationDialog.build(edit, boiling, boiled);
        choose(form, "has specified output");
        assertTrue(form.sentence.getText().contains(
                "Every egg boiling <b>has specified output</b> some boiled egg."),
                form.sentence.getText());
        choose(form, "has specified input");
        assertTrue(form.sentence.getText().contains("<b>has specified input</b>"),
                form.sentence.getText());
    }
}

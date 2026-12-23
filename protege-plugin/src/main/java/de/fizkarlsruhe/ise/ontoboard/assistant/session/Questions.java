package de.fizkarlsruhe.ise.ontoboard.assistant.session;

import de.fizkarlsruhe.ise.ontoboard.assistant.tasks.TaskLibrary;
import de.fizkarlsruhe.ise.ontoboard.assistant.tasks.TaskPrompts;
import de.fizkarlsruhe.ise.ontoboard.model.DisplayLabels;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLClassExpression;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLSubClassOfAxiom;

/**
 * The questions OntoBoard asks on the person's behalf when they press a button: the reasoner
 * problem, a definition. One place, because the benchmark asks exactly these: a score is only
 * what a user would get if the model was asked the same thing. Their words are the task prompts
 * (1.159.0, Phase 2): see {@link TaskPrompts}. Each asks the shipped prompts, or those of the
 * {@link TaskLibrary} it is given: a project's edits.
 */
public final class Questions {

    private Questions() {
    }

    public static String whyInconsistent() {
        return whyInconsistent(TaskLibrary.shipped());
    }

    public static String whyInconsistent(TaskLibrary prompts) {
        return prompts.ask("explain-inconsistency");
    }

    public static String whyUnsatisfiable(String label) {
        return whyUnsatisfiable(TaskLibrary.shipped(), label);
    }

    public static String whyUnsatisfiable(TaskLibrary prompts, String label) {
        return prompts.ask("explain-unsatisfiable", "label", label);
    }

    /** A result handed to the assistant, its chip the result as its dialog showed it (N12). */
    public static String explainResult() {
        return explainResult(TaskLibrary.shipped());
    }

    public static String explainResult(TaskLibrary prompts) {
        return prompts.ask("explain-result");
    }

    /** One row of a result handed to the assistant, with the row's term where it has one (N12). */
    public static String explainRow() {
        return explainRow(TaskLibrary.shipped());
    }

    public static String explainRow(TaskLibrary prompts) {
        return prompts.ask("explain-row");
    }

    /**
     * A sheet's findings handed to the assistant (1.159.0, S4): from the sheet editor, their rows
     * a chip; from Check sheets..., the result.
     */
    public static String explainFindings() {
        return explainFindings(TaskLibrary.shipped());
    }

    public static String explainFindings(TaskLibrary prompts) {
        return prompts.ask("explain-findings");
    }

    /**
     * "Ask the assistant for rows like this" in the sheet editor (1.159.0, S6): new rows for the
     * sheet, the rows asked from as a chip, each an add-row card.
     */
    public static String fillSheet() {
        return fillSheet(TaskLibrary.shipped());
    }

    public static String fillSheet(TaskLibrary prompts) {
        return prompts.ask("fill-sheet");
    }

    /**
     * "Ask the assistant for a fix" on a marked cell OntoBoard cannot fix itself (1.159.0, S7):
     * set-cell cards for the findings of the rows a chip.
     */
    public static String cleanSheet() {
        return cleanSheet(TaskLibrary.shipped());
    }

    public static String cleanSheet(TaskLibrary prompts) {
        return prompts.ask("clean-sheet");
    }

    /**
     * "Suggest a definition": genus-differentia, the genus being the asserted parent, as a
     * proposal the person accepts.
     *
     * @param parents the labels of the term's asserted named parents; empty for none
     * @param hasDefinition whether it has one already, which is then to be improved, not replaced
     *     for its own sake
     */
    public static String suggestDefinition(String subject, List<String> parents,
            boolean hasDefinition) {
        return suggestDefinition(TaskLibrary.shipped(), subject, parents, hasDefinition);
    }

    public static String suggestDefinition(TaskLibrary prompts, String subject,
            List<String> parents, boolean hasDefinition) {
        return prompts.ask("suggest-definition", "subject", subject, "parents",
                String.join(", ", parents), "hasDefinition", hasDefinition ? "yes" : "");
    }

    /**
     * "Suggest a better wording" on a label, definition or comment line of the term.
     *
     * @param language the line's language tag, or null for none
     */
    public static String betterWording(String subject, String property, String text,
            String language) {
        return betterWording(TaskLibrary.shipped(), subject, property, text, language);
    }

    public static String betterWording(TaskLibrary prompts, String subject, String property,
            String text, String language) {
        return prompts.ask("better-wording", "subject", subject, "property", property,
                "text", text, "language", language == null ? "" : language);
    }

    /**
     * "Write as OWL…": the person's sentence, as one axiom about the term. The prompt names every
     * restriction a sentence can need: it named only "some" and "only", which a sentence with a
     * number or one named value cannot use (1.145.0, review 1.144.0 bench-2).
     */
    public static String sentenceToAxiom(String subject, String sentence) {
        return sentenceToAxiom(TaskLibrary.shipped(), subject, sentence);
    }

    public static String sentenceToAxiom(TaskLibrary prompts, String subject, String sentence) {
        return prompts.ask("sentence-to-owl", "subject", subject, "sentence", sentence);
    }

    /** ✦ "Suggest a better axiom": a replacement for one axiom of the term. */
    public static String betterAxiom(String subject, String axiom) {
        return betterAxiom(TaskLibrary.shipped(), subject, axiom);
    }

    public static String betterAxiom(TaskLibrary prompts, String subject, String axiom) {
        return prompts.ask("better-axiom", "subject", subject, "axiom", axiom);
    }

    /**
     * A project's competency questions, given with their computed states as a chip: which cannot
     * be answered yet (1.159.0, C4).
     */
    public static String explainQuestions(TaskLibrary prompts) {
        return prompts.ask("explain-questions");
    }

    /**
     * What next? (1.159.0, C6): the project's state and its next step, worked out by OntoBoard,
     * given as a chip; the assistant words the step and offers its cards.
     */
    public static String whatNext(TaskLibrary prompts) {
        return prompts.ask("what-next");
    }

    /** "Revise…" on a proposal: what it proposes, and the person's words, trimmed. */
    public static String revise(String what, String request) {
        return revise(TaskLibrary.shipped(), what, request);
    }

    public static String revise(TaskLibrary prompts, String what, String request) {
        return prompts.ask("revise", "what", what, "request", request);
    }

    /** The labels of a class's asserted named superclasses, sorted; empty for anything else. */
    /**
     * The terms a sentence for "Write as OWL…" names, other than its subject, in the order they
     * appear: sent with it as chips, so the model sees what each one is (1.141.0, measured: given
     * only the subject's block, qwen2.5:7b wrote hasReinforcement for 'reinforced with'). The
     * benchmark builds its text-to-axiom context from the same list.
     */
    public static List<IRI> sentenceTerms(OWLOntology ontology, IRI subject, String sentence) {
        List<IRI> terms = new ArrayList<IRI>(
                new de.fizkarlsruhe.ise.ontoboard.assistant.chat.NameResolver(ontology)
                        .namedIn(sentence));
        terms.remove(subject);
        return terms;
    }

    public static List<String> parentsOf(OWLOntology ontology, IRI iri) {
        List<String> parents = new ArrayList<String>();
        OWLClass cls = ontology.getOWLOntologyManager().getOWLDataFactory().getOWLClass(iri);
        for (OWLOntology part : ontology.getImportsClosure()) {
            for (OWLSubClassOfAxiom axiom : part.getSubClassAxiomsForSubClass(cls)) {
                OWLClassExpression parent = axiom.getSuperClass();
                if (!parent.isAnonymous() && !parent.isOWLThing()) {
                    String label = DisplayLabels.forEntity(ontology, parent.asOWLClass());
                    if (!parents.contains(label)) {
                        parents.add(label);
                    }
                }
            }
        }
        Collections.sort(parents);
        return parents;
    }
}

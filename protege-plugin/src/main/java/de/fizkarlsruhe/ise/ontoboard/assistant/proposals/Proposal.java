package de.fizkarlsruhe.ise.ontoboard.assistant.proposals;

import de.fizkarlsruhe.ise.ontoboard.assistant.reuse.ReuseCandidates;
import de.fizkarlsruhe.ise.ontoboard.robot.TermExtract;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.util.OWLObjectDuplicator;

/**
 * One change the model suggested, as the person sees it on a card: what it is, why, and what
 * became of it. Immutable; a change of status is a new value with the same {@link #getId()}.
 *
 * <p>What the model wrote is kept as written ({@link #getSubject()}, {@link #getActionText()},
 * {@link #getPropertyText()}); what OntoBoard made of it ({@link #getSubjectIri()},
 * {@link #getPropertyIri()}, {@link #getMatchedAxiom()}, {@link #getReplaced()}) is filled in by
 * {@link ProposalValidator}, so a card never shows a guess as if the model had said it.
 */
public final class Proposal {

    /** What the change does. */
    public enum Action {
        /** Replace a label, definition or comment in its language. */
        SET("set"),
        /** Add a synonym, an example or a comment. */
        ADD("add"),
        /** Remove one logical axiom, written exactly as the context showed it. */
        REMOVE_AXIOM("remove-axiom"),
        /** Add one logical axiom, in Manchester syntax with the ontology's names (1.139.0). */
        ADD_AXIOM("add-axiom"),
        /** Replace one axiom, as shown, by another: a repair that changes (1.139.0). */
        REPLACE_AXIOM("replace-axiom"),
        /** A new class, under its parent when one is given (C1, 1.158.0). */
        ADD_CLASS("add-class"),
        /** A new relation: an object property (C1, 1.158.0). */
        ADD_RELATION("add-relation"),
        /** A test for a question, written as a file in the project (1.159.0, C4). */
        ADD_TEST("add-test"),
        /** A term to reuse, chosen among the candidates OntoBoard found (1.159.0, C3). */
        REUSE("reuse"),
        /** A sheet's cell set, in the open sheet editor (1.159.0, C5). */
        SET_CELL("set-cell"),
        /** A row added at the end of a sheet, in the open sheet editor (1.159.0, C5). */
        ADD_ROW("add-row"),
        /** A step OntoBoard offered, run as its button runs it: one at a time (1.159.0, C6). */
        RUN("run");

        /** Whether the action is about logic rather than an annotation. */
        public boolean isLogic() {
            return this == REMOVE_AXIOM || this == ADD_AXIOM || this == REPLACE_AXIOM;
        }

        /** Whether the action adds a term the ontology does not have yet (C1, 1.158.0). */
        public boolean isNewTerm() {
            return this == ADD_CLASS || this == ADD_RELATION;
        }

        /** Whether the action changes a sheet, not the ontology (1.159.0, C5). */
        public boolean isSheet() {
            return this == SET_CELL || this == ADD_ROW;
        }

        private final String word;

        Action(String word) {
            this.word = word;
        }

        public String getWord() {
            return word;
        }

        /** {@code set}, {@code add}, {@code remove-axiom} (or {@code remove axiom}); else null. */
        static Action of(String text) {
            String word = text == null ? "" : text.trim().toLowerCase(Locale.ROOT)
                    .replace('_', '-').replace(' ', '-');
            for (Action action : values()) {
                if (action.word.equals(word)) {
                    return action;
                }
            }
            return null;
        }
    }

    /**
     * The annotations a proposal may change. The first IRI is the one written when the term and
     * the ontology use none of them; the others are what an ontology may already use instead.
     */
    public enum Property {
        LABEL("label", true, "http://www.w3.org/2000/01/rdf-schema#label",
                "http://www.w3.org/2004/02/skos/core#prefLabel"),
        DEFINITION("definition", false, "http://purl.obolibrary.org/obo/IAO_0000115",
                "http://www.w3.org/2004/02/skos/core#definition"),
        COMMENT("comment", false, "http://www.w3.org/2000/01/rdf-schema#comment"),
        SYNONYM("synonym", true, "http://www.geneontology.org/formats/oboInOwl#hasExactSynonym",
                "http://www.w3.org/2004/02/skos/core#altLabel"),
        EXAMPLE("example", false, "http://purl.obolibrary.org/obo/IAO_0000112",
                "http://www.w3.org/2004/02/skos/core#example");

        private final String word;
        private final boolean oneLine;
        private final List<IRI> iris;

        Property(String word, boolean oneLine, String... iris) {
            this.word = word;
            this.oneLine = oneLine;
            IRI[] all = new IRI[iris.length];
            for (int i = 0; i < iris.length; i++) {
                all[i] = IRI.create(iris[i]);
            }
            this.iris = Collections.unmodifiableList(Arrays.asList(all));
        }

        public String getWord() {
            return word;
        }

        /** A name: a label or a synonym is one line. */
        public boolean isOneLine() {
            return oneLine;
        }

        public List<IRI> getIris() {
            return iris;
        }

        /** The word, or a CURIE or IRI of one of its properties; else null. */
        static Property of(String text) {
            String word = text == null ? "" : text.trim();
            for (Property property : values()) {
                if (property.word.equalsIgnoreCase(word)) {
                    return property;
                }
                for (IRI iri : property.iris) {
                    if (iri.toString().equals(word) || curies(iri).contains(word)) {
                        return property;
                    }
                }
            }
            return null;
        }

        private static List<String> curies(IRI iri) {
            String full = iri.toString();
            if (full.startsWith("http://purl.obolibrary.org/obo/")) {
                String local = full.substring("http://purl.obolibrary.org/obo/".length());
                return Arrays.asList("obo:" + local, local.replace('_', ':'));
            }
            if (full.startsWith("http://www.w3.org/2000/01/rdf-schema#")) {
                return Collections.singletonList("rdfs:" + iri.getShortForm());
            }
            if (full.startsWith("http://www.w3.org/2004/02/skos/core#")) {
                return Collections.singletonList("skos:" + iri.getShortForm());
            }
            if (full.startsWith("http://www.geneontology.org/formats/oboInOwl#")) {
                return Collections.singletonList("oboInOwl:" + iri.getShortForm());
            }
            return Collections.emptyList();
        }
    }

    /** What became of it. */
    public enum Status {
        /** Valid, waiting for the person. */
        OFFERED,
        /** Cannot be applied as written; {@link #getProblem()} says why. */
        INVALID,
        ACCEPTED,
        REJECTED,
        /** The person asked for a different version; the new answer brings new cards. */
        REVISED
    }

    private final int id;
    private final String actionText;
    private final Action action;
    private final String subject;
    private final String propertyText;
    private final Property property;
    private final String value;
    private final String language;
    private final String axiom;
    private final String with;
    private final String parent;
    private final IRI parentIri;
    private final OWLAxiom newAxiom;
    private final String reason;
    private final Status status;
    private final String problem;
    private final IRI subjectIri;
    private final IRI propertyIri;
    private final OWLAxiom matchedAxiom;
    private final List<String> replaced;
    private final List<String> notes;
    private final String shownAxiom;
    private final String shownWith;
    private final long decided;
    private final int together;
    /** The name the answer gave a new term the person renamed (N11, 1.158.0); null for none. */
    private final String renamedFrom;
    /** A test card's question and test (1.159.0, C4); null for any other card. */
    private final ProposedTest test;
    /** A reuse card's term and method (1.159.0, C3); null for any other card. */
    private final ProposedReuse reuse;
    /** A sheet card's change (1.159.0, C5); null for any other card. */
    private final ProposedSheetChange sheetChange;
    /** A step card's step (1.159.0, C6); null for any other card. */
    private final ProposedStep step;

    private Proposal(Builder b) {
        this.id = b.id;
        this.actionText = b.actionText;
        this.action = Action.of(b.actionText);
        this.subject = b.subject;
        this.propertyText = b.propertyText;
        this.property = Property.of(b.propertyText);
        this.value = b.value;
        this.language = b.language;
        this.axiom = b.axiom;
        this.with = b.with;
        this.parent = b.parent;
        this.parentIri = b.parentIri;
        this.newAxiom = b.newAxiom;
        this.reason = b.reason;
        this.status = b.status;
        this.problem = b.problem;
        this.subjectIri = b.subjectIri;
        this.propertyIri = b.propertyIri;
        this.matchedAxiom = b.matchedAxiom;
        this.notes = b.notes == null ? Collections.<String>emptyList()
                : Collections.unmodifiableList(b.notes);
        this.replaced = b.replaced == null ? Collections.<String>emptyList()
                : Collections.unmodifiableList(b.replaced);
        this.shownAxiom = b.shownAxiom;
        this.shownWith = b.shownWith;
        this.decided = b.decided;
        this.together = b.together;
        this.renamedFrom = b.renamedFrom;
        this.test = b.test != null ? b.test
                : b.question != null || b.templateText != null || b.className != null
                        || b.second != null || b.most != null || b.sparql != null
                        ? new ProposedTest(b.question, b.templateText, b.className, b.second,
                                b.most, b.sparql, null, null)
                        : null;
        this.reuse = b.reuse != null ? b.reuse
                : b.term != null || b.method != null
                        ? new ProposedReuse(b.term, b.method, null, null) : null;
        this.sheetChange = b.sheetChange != null ? b.sheetChange
                : b.sheet != null || b.row != null || b.heading != null || b.was != null
                        || !b.cells.isEmpty()
                        ? new ProposedSheetChange(b.sheet, b.row, b.heading, b.was, b.cells)
                        : null;
        this.step = b.step != null ? b.step
                : b.stepId != null ? new ProposedStep(b.stepId, null, null, null, null) : null;
    }

    /** A test card's question and test (1.159.0, C4); empty for any other card. */
    public ProposedTest getTest() {
        return test != null ? test : ProposedTest.NONE;
    }

    /** A test card checked: the file it writes and its text (1.159.0, C4). */
    Proposal withTest(String file, String text) {
        Builder b = toBuilder();
        b.test = getTest().checked(file, text);
        return b.build();
    }

    /** A sheet card's sheet, row, heading and cells (1.159.0, C5); empty for any other card. */
    public ProposedSheetChange getSheetChange() {
        return sheetChange != null ? sheetChange : ProposedSheetChange.NONE;
    }

    /** A sheet card checked: offered, with what the card says beside it (1.159.0, C5). */
    Proposal sheetChecked(List<String> sayAlso) {
        Builder b = toBuilder();
        b.notes = sayAlso;
        b.status = Status.OFFERED;
        b.problem = null;
        return b.build();
    }

    /** A step card's step (1.159.0, C6); empty for any other card. */
    public ProposedStep getStep() {
        return step != null ? step : ProposedStep.NONE;
    }

    /** A step card checked: the step OntoBoard offered under its id (1.159.0, C6). */
    Proposal stepChecked(ProposedStep offered) {
        Builder b = toBuilder();
        b.step = getStep().checked(offered);
        b.status = Status.OFFERED;
        b.problem = null;
        return b.build();
    }

    /** A reuse card's term and method (1.159.0, C3); empty for any other card. */
    public ProposedReuse getReuse() {
        return reuse != null ? reuse : ProposedReuse.NONE;
    }

    /**
     * A reuse card checked: the candidate its term names, the method, and what the card says
     * beside them (1.159.0, C3).
     */
    Proposal withReuse(ReuseCandidates.Candidate candidate, TermExtract.Method method,
            List<String> sayAlso) {
        Builder b = toBuilder();
        b.reuse = getReuse().checked(candidate, method);
        b.notes = sayAlso;
        b.status = Status.OFFERED;
        b.problem = null;
        return b.build();
    }

    public int getId() {
        return id;
    }

    /** The action as the model wrote it. */
    public String getActionText() {
        return actionText;
    }

    /** Null when the model wrote an action OntoBoard does not know. */
    public Action getAction() {
        return action;
    }

    /** The term as the model named it; null for a {@code remove-axiom} that names none. */
    public String getSubject() {
        return subject;
    }

    public String getPropertyText() {
        return propertyText;
    }

    /** Null when the model named a property OntoBoard does not know. */
    public Property getProperty() {
        return property;
    }

    /** As written; lines the model continued the value over are joined with "\n". */
    public String getValue() {
        return value;
    }

    /**
     * The value as it is written into the ontology: one paragraph, its lines joined by a space,
     * since a model breaking a definition over lines is wrapping, not writing two paragraphs.
     */
    public String getValueText() {
        return value == null ? "" : value.replaceAll("\\s*\\n\\s*", " ").trim();
    }

    /** A language tag; null for none. After validation, the one the change is written in. */
    public String getLanguage() {
        return language;
    }

    /** For {@code remove-axiom}: the axiom as the model copied it. */
    public String getAxiom() {
        return axiom;
    }

    /** For {@code replace-axiom}: the new axiom as the model wrote it. */
    public String getWith() {
        return with;
    }

    /** For {@code add-class}: the parent as the model named it; null for none (C1, 1.158.0). */
    public String getParent() {
        return parent;
    }

    /**
     * For {@code add-class}, after validation: the parent's IRI - a provisional one when the
     * answer adds the parent too; null for none, or for Thing, which is no parent to write.
     */
    public IRI getParentIri() {
        return parentIri;
    }

    /**
     * A valid new term (C1, 1.158.0): its provisional IRI, its parent's (null for none) and what
     * the card shows.
     */
    Proposal newTerm(IRI provisional, IRI parentShown, String shown) {
        Builder b = toBuilder();
        b.subjectIri = provisional;
        b.parentIri = parentShown;
        b.shownAxiom = shown;
        b.status = Status.OFFERED;
        b.problem = null;
        return b.build();
    }

    /**
     * No parent, or Thing as an axiom writes it: nothing to write under. "thing" is a name like
     * any other, as the parser reads it.
     */
    static boolean isThing(String parent) {
        String name = parent == null ? "" : parent.trim();
        return name.isEmpty() || name.equals("Thing") || name.equals("owl:Thing");
    }

    /** For {@code add-axiom} and {@code replace-axiom}, after validation: the axiom added. */
    public OWLAxiom getNewAxiom() {
        return newAxiom;
    }

    /**
     * What a card and the log show (review 1.139.0 I1): after validation, the axiom removed - or,
     * for {@code add-axiom}, added - as OntoBoard writes it, under the ontology's names; before,
     * or when invalid, the model's text.
     */
    public String getShownAxiom() {
        return shownAxiom != null ? shownAxiom : axiom;
    }

    /** For {@code replace-axiom}: the new axiom as it will be written; else the model's text. */
    public String getShownWith() {
        return shownWith != null ? shownWith : with;
    }

    /** The same proposal, with the axioms as they will be written. */
    Proposal shown(String axiomShown, String withShown) {
        Builder b = toBuilder();
        b.shownAxiom = axiomShown;
        b.shownWith = withShown;
        return b.build();
    }

    public String getReason() {
        return reason;
    }

    public Status getStatus() {
        return status;
    }

    /** Why it is INVALID; null otherwise. */
    public String getProblem() {
        return problem;
    }

    /** The term the subject resolved to, after validation. */
    public IRI getSubjectIri() {
        return subjectIri;
    }

    /** The annotation property the change is written with, after validation. */
    public IRI getPropertyIri() {
        return propertyIri;
    }

    /** For {@code remove-axiom}, after validation: the one axiom it matched. */
    public OWLAxiom getMatchedAxiom() {
        return matchedAxiom;
    }

    /** For {@code set}, after validation: the values it replaces, for striking through. */
    /** For logic, after validation: what the card should say beside it (the quantifier trap). */
    public List<String> getNotes() {
        return notes;
    }

    public List<String> getReplaced() {
        return replaced;
    }

    /** Accepted, rejected or revised: the decision's time is kept with it (C7, 1.158.0). */
    public Proposal withStatus(Status next) {
        Builder b = toBuilder();
        b.status = next;
        if (next == Status.ACCEPTED || next == Status.REJECTED || next == Status.REVISED) {
            b.decided = System.currentTimeMillis();
        }
        return b.build();
    }

    /**
     * When the person accepted, rejected or asked to revise it, in milliseconds since the epoch;
     * 0 until then (C7, 1.158.0).
     */
    public long getDecided() {
        return decided;
    }

    /**
     * How many changes the one Accept that applied this one applied - Accept all on its answer
     * (N9, 1.158.0); 0 for one accepted on its own, or not accepted.
     */
    public int getTogether() {
        return together;
    }

    /**
     * What the person changed before deciding (N11, 1.158.0): "renamed from 'thin base'" for a new
     * term renamed on the board; null for nothing - and for one renamed back to the answer's name.
     */
    public String getEdited() {
        return renamedFrom == null ? null : "renamed from '" + renamedFrom + "'";
    }

    /**
     * The name the answer gave a new term (N11, 1.158.0): what the reasoner's checks of the answer
     * called it, however often it has been renamed since.
     */
    public String getAnswersName() {
        return renamedFrom != null ? renamedFrom : ProposedTerms.spaced(subject);
    }

    /**
     * A new term under another name, before anything is written (N11, 1.158.0), and what its card
     * shows with it. What the answer called it is kept, however often it is renamed.
     */
    Proposal renamedTo(String name, String shown) {
        Builder b = toBuilder();
        String answered = getAnswersName();
        b.renamedFrom = answered.equals(name) ? null : answered;
        b.subject = name;
        b.shownAxiom = shown;
        return b.build();
    }

    /**
     * Shown with a new term's new name (N11, 1.158.0): the name where the card writes it - as the
     * parent it goes under, or the term it is about - its axioms as they will be written, and what
     * the card says beside them. Nobody edited this card: what it changes is the same.
     */
    Proposal reshown(String subjectNamed, String parentNamed, String axiomShown, String withShown,
            List<String> sayAlso) {
        Builder b = toBuilder();
        b.subject = subjectNamed;
        b.parent = parentNamed;
        b.shownAxiom = axiomShown;
        b.shownWith = withShown;
        b.notes = sayAlso;
        return b.build();
    }

    /** Accepted with the answer's other open changes, as one change, all at one moment (N9). */
    public Proposal acceptedTogether(int count, long at) {
        Builder b = toBuilder();
        b.status = Status.ACCEPTED;
        b.decided = at;
        b.together = count;
        return b.build();
    }

    /**
     * What the card's title says without the term: "Set the definition", "Add a synonym", "Add an
     * axiom" - how History counts the decisions by kind (C7, 1.158.0). An action OntoBoard does not
     * know keeps the model's word for it.
     */
    public String kind() {
        String words = title();
        if (action != null || actionText == null) {
            return words;
        }
        return (actionText.trim() + " " + words).trim();
    }

    /** The title's words before the term. */
    private String title() {
        if (action == Action.REMOVE_AXIOM) {
            return "Remove an axiom";
        }
        if (action == Action.ADD_AXIOM) {
            return "Add an axiom";
        }
        if (action == Action.REPLACE_AXIOM) {
            return "Replace an axiom";
        }
        if (action == Action.ADD_CLASS) {
            return "Add a class";
        }
        if (action == Action.ADD_RELATION) {
            return "Add a relation";
        }
        if (action == Action.ADD_TEST) {
            return "Write a test";
        }
        if (action == Action.REUSE) {
            return "Reuse a term";
        }
        if (action != null && action.isSheet()) {
            return "Change a sheet";
        }
        if (action == Action.RUN) {
            return "Run a step";
        }
        String what = property == null ? propertyText : property.getWord();
        // "Add an example": it said "Add a example" (C7, 1.158.0).
        String verb = action == Action.ADD ? (what != null && what.matches("(?i)[aeiou].*")
                ? "Add an " : "Add a ") : action == Action.SET ? "Set the " : "";
        return verb + (what == null ? "" : what);
    }

    /**
     * The same proposal, each provisional IRI it holds replaced by the IRI that term was minted
     * under (C1, 1.158.0): its term, its parent, its axiom.
     */
    public Proposal mintedAs(Map<IRI, IRI> minted, OWLDataFactory factory) {
        if (minted.isEmpty()) {
            return this;
        }
        Builder b = toBuilder();
        b.subjectIri = minted(minted, subjectIri);
        b.parentIri = minted(minted, parentIri);
        if (newAxiom != null) {
            b.newAxiom = new OWLObjectDuplicator(factory, minted)
                    .<OWLAxiom>duplicateObject(newAxiom);
        }
        return b.build();
    }

    private static IRI minted(Map<IRI, IRI> minted, IRI iri) {
        IRI to = iri == null ? null : minted.get(iri);
        return to != null ? to : iri;
    }

    /** INVALID, with a reason a person can act on. */
    public Proposal invalid(String why) {
        Builder b = toBuilder();
        b.status = Status.INVALID;
        b.problem = why;
        return b.build();
    }

    Proposal resolved(IRI subjectIri, IRI propertyIri, String language, OWLAxiom matched,
            List<String> replaced) {
        Builder b = toBuilder();
        b.subjectIri = subjectIri;
        b.propertyIri = propertyIri;
        b.language = language;
        b.matchedAxiom = matched;
        b.replaced = replaced;
        b.notes = notes;
        b.status = Status.OFFERED;
        b.problem = null;
        return b.build();
    }

    /** Valid logic: the axiom removed (null for an add) and the axiom added (null for a removal). */
    Proposal axioms(OWLAxiom removed, OWLAxiom added, List<String> sayAlso) {
        Builder b = toBuilder();
        b.matchedAxiom = removed;
        b.newAxiom = added;
        b.notes = sayAlso;
        b.status = Status.OFFERED;
        b.problem = null;
        return b.build();
    }

    /** "set definition of Concept", "remove-axiom": what a card's title says. */
    public String describe() {
        if (action != null && action.isLogic()) {
            return title();
        }
        // C4 (1.159.0): "Write a test for "Every pizza has some topping"".
        if (action == Action.ADD_TEST) {
            String question = getTest().getQuestion();
            return "Write a test" + (question == null || question.isEmpty() ? ""
                    : " for \"" + question + "\"");
        }
        // C3 (1.159.0): "Reuse "pizza topping", from https://example.org/kitchen.owl".
        if (action == Action.REUSE) {
            ReuseCandidates.Candidate found = getReuse().getCandidate();
            String term = getReuse().getTerm();
            return found != null ? "Reuse \"" + found.getLabel() + "\", from " + found.getSource()
                    : "Reuse " + (term == null || term.isEmpty() ? "a term" : term);
        }
        // C6 (1.159.0): "Run "Make the build pass"" - the step as OntoBoard offered it.
        if (action == Action.RUN) {
            ProposedStep offered = getStep();
            return offered.isOffered() ? "Run \"" + offered.getTitle() + "\""
                    : "Run " + (offered.getId() == null || offered.getId().isEmpty() ? "a step"
                            : offered.getId());
        }
        // C5 (1.159.0): "Change row 4 of pizzas, Toppings", "Add a row to pizzas".
        if (action != null && action.isSheet()) {
            ProposedSheetChange change = getSheetChange();
            return action == Action.ADD_ROW ? "Add a row to " + (change.getSheet() == null
                    ? "a sheet" : change.getSheet()) : "Change " + change.where(action);
        }
        // C1 (1.158.0): "Add the class thin base, under pizza base" - the parent as written.
        if (action != null && action.isNewTerm()) {
            String name = subject == null ? "" : " " + subject;
            return action == Action.ADD_RELATION ? "Add the relation" + name
                    : "Add the class" + name + (isThing(parent) ? "" : ", under " + parent.trim());
        }
        return title() + (subject == null ? "" : " of " + subject)
                + (language == null ? "" : " (" + language + ")");
    }

    @Override
    public String toString() {
        return describe() + " [" + status + "]";
    }

    private Builder toBuilder() {
        Builder b = new Builder(id);
        b.actionText = actionText;
        b.subject = subject;
        b.propertyText = propertyText;
        b.value = value;
        b.language = language;
        b.axiom = axiom;
        b.with = with;
        b.parent = parent;
        b.parentIri = parentIri;
        b.newAxiom = newAxiom;
        b.reason = reason;
        b.status = status;
        b.problem = problem;
        b.subjectIri = subjectIri;
        b.propertyIri = propertyIri;
        b.matchedAxiom = matchedAxiom;
        b.replaced = replaced;
        b.notes = notes;
        b.shownAxiom = shownAxiom;
        b.shownWith = shownWith;
        b.decided = decided;
        b.together = together;
        b.renamedFrom = renamedFrom;
        b.test = test;
        b.reuse = reuse;
        b.sheetChange = sheetChange;
        b.step = step;
        return b;
    }

    /** For {@link ProposalBlock} and tests. */
    static final class Builder {
        private final int id;
        String actionText;
        String subject;
        String propertyText;
        String value;
        String language;
        String axiom;
        String with;
        String parent;
        IRI parentIri;
        OWLAxiom newAxiom;
        String reason;
        Status status = Status.OFFERED;
        String problem;
        IRI subjectIri;
        IRI propertyIri;
        OWLAxiom matchedAxiom;
        List<String> replaced;
        List<String> notes;
        String shownAxiom;
        String shownWith;
        long decided;
        int together;
        String renamedFrom;
        ProposedTest test;
        String question;
        String templateText;
        String className;
        String second;
        String most;
        String sparql;
        ProposedReuse reuse;
        String term;
        String method;
        ProposedSheetChange sheetChange;
        String sheet;
        String row;
        String heading;
        String was;
        final Map<String, String> cells = new java.util.LinkedHashMap<String, String>();
        ProposedStep step;
        String stepId;

        Builder(int id) {
            this.id = id;
        }

        Proposal build() {
            return new Proposal(this);
        }
    }
}

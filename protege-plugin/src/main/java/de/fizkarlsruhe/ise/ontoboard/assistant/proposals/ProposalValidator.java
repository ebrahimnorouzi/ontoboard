package de.fizkarlsruhe.ise.ontoboard.assistant.proposals;

import de.fizkarlsruhe.ise.ontoboard.assistant.chat.NameResolver;
import de.fizkarlsruhe.ise.ontoboard.robot.QuestionTests;
import de.fizkarlsruhe.ise.ontoboard.assistant.context.AssistantRendering;
import de.fizkarlsruhe.ise.ontoboard.assistant.reuse.ReuseCandidates;
import de.fizkarlsruhe.ise.ontoboard.robot.TermExtract;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.semanticweb.owlapi.model.EntityType;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAnnotationAssertionAxiom;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLLiteral;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.parameters.Imports;

/**
 * Decides whether a proposal can be applied as the person will read it, before it becomes a
 * card. What fails is INVALID with a reason a person can act on, and is shown as text.
 *
 * <ul>
 *   <li>The subject resolves to exactly one term, by {@link NameResolver}: never the nearest
 *       match.</li>
 *   <li>The action and property are known, the value is not empty, and a label or synonym is one
 *       line.</li>
 *   <li>A term has one label and one definition per language: {@code add} for one it already has
 *       is refused (use {@code set}), and {@code set} for a synonym or example, which would
 *       replace them all, is refused (use {@code add}).</li>
 *   <li>A {@code remove-axiom} matches exactly one logical axiom of this ontology, compared as
 *       {@link AssistantRendering} writes it with whitespace normalised - the text the model was
 *       shown.</li>
 *   <li>An {@code add-class} or {@code add-relation} names a term by a name no term has, once in
 *       the answer; a new class's parent is a class of the ontology or one the answer adds, and
 *       does not go under it in turn. The answer's other blocks may use the new names; none sets
 *       a new term's English label, which is its name (C1, 1.158.0).</li>
 * </ul>
 *
 * <p>An instance keeps its name index and rendered axioms, so validating every proposal of an
 * answer reads the ontology once.
 */
public final class ProposalValidator {

    private final OWLOntology ontology;
    private NameResolver names;
    private Map<String, List<OWLAxiom>> own;
    private Map<String, List<OWLAxiom>> imported;
    private AxiomParser axioms;
    /** The terms the answer being read adds (C1, 1.158.0); none outside an answer. */
    private ProposedTerms terms = ProposedTerms.none();
    /** Names the answer's refused blocks would have added, by how the parser compares names. */
    private Map<String, String> refused = Collections.<String, String>emptyMap();

    public ProposalValidator(OWLOntology ontology) {
        this.ontology = ontology;
    }

    public static Proposal validate(OWLOntology ontology, Proposal proposal) {
        return new ProposalValidator(ontology).validate(proposal);
    }

    /**
     * The terms OntoBoard found to reuse and sent with the question (1.159.0, C3): the only terms
     * a reuse card may name.
     */
    public ProposalValidator withCandidates(List<ReuseCandidates.Candidate> found) {
        candidates = found == null ? Collections.<ReuseCandidates.Candidate>emptyList()
                : new ArrayList<ReuseCandidates.Candidate>(found);
        return this;
    }

    private List<ReuseCandidates.Candidate> candidates =
            Collections.<ReuseCandidates.Candidate>emptyList();

    /**
     * The steps OntoBoard offered with the question (1.159.0, C6): the only steps a step card may
     * run.
     */
    public ProposalValidator withSteps(List<ProposedStep> offered) {
        steps = offered == null ? Collections.<ProposedStep>emptyList()
                : new ArrayList<ProposedStep>(offered);
        return this;
    }

    private List<ProposedStep> steps = Collections.<ProposedStep>emptyList();

    /** The open sheet editor's check of a sheet card (1.159.0, C5). */
    public interface SheetCheck {

        /** Null when the card fits the sheet as it is now; otherwise why not. */
        String check(Proposal card);
    }

    /** Null while no sheet editor is open. */
    private SheetCheck sheets;

    /**
     * The open sheet editor's check, for sheet cards (1.159.0, C5); null when none is open, which
     * offers a card that is well formed, to be checked once Accept has opened the Sheets tab.
     */
    public ProposalValidator withSheets(SheetCheck check) {
        sheets = check;
        return this;
    }

    /** What a sheet card says while the sheet editor is open (1.159.0, C5). */
    static final String MADE_IN_THE_SHEETS = "It is made in the Sheets tab, where its Undo takes"
            + " it back: Edit > Undo does not. Saving the sheet is yours.";

    /** What a sheet card says while no sheet editor is open (1.159.0, C5). */
    static final String NO_SHEETS_OPEN = "No sheet editor is open: Accept offers to open the"
            + " OntoBoard Sheets tab, where it is checked and made.";

    /**
     * The blocks of one answer. The terms it adds are read first, so that its other blocks may
     * use them (C1, 1.158.0). A new class whose parent is another new class needs that one valid,
     * so they are read again, with the terms still valid, until none drops out.
     */
    public List<Proposal> validateAll(List<Proposal> proposals) {
        Proposal[] checked = new Proposal[proposals.size()];
        boolean[] inACircle = new boolean[proposals.size()];
        // The terms its reuse cards bring may be used by its other blocks (1.159.0, C3).
        Map<IRI, String> reusedNames = new java.util.LinkedHashMap<IRI, String>();
        Map<IRI, EntityType<?>> reusedKinds = new java.util.LinkedHashMap<IRI, EntityType<?>>();
        for (Proposal one : proposals) {
            ReuseCandidates.Candidate found = one.getAction() != Proposal.Action.REUSE
                    || methodNamed(one.getReuse().getMethodText()) == null ? null
                    : candidateNamed(termOf(one.getReuse()));
            EntityType<?> kind = found == null
                    || found.getWhere() == ReuseCandidates.Where.IMPORTED ? null
                    : found.getKind() == null ? EntityType.CLASS
                    : found.getKind().startsWith("Object") ? EntityType.OBJECT_PROPERTY
                    : found.getKind().startsWith("Class") ? EntityType.CLASS : null;
            if (kind != null) {
                IRI iri = IRI.create(found.getIri());
                reusedNames.put(iri, found.getLabel());
                reusedKinds.put(iri, kind);
            }
        }
        ProposedTerms known = ProposedTerms.of(proposals).withReused(reusedNames, reusedKinds);
        refused = Collections.<String, String>emptyMap();
        // A round can only lose terms: as many rounds as blocks is the most it takes.
        for (int round = 0; round <= proposals.size(); round++) {
            use(known);
            Map<String, String> seen = new HashMap<String, String>();
            for (int i = 0; i < proposals.size(); i++) {
                Proposal proposal = proposals.get(i);
                if (proposal.getAction() == null || !proposal.getAction().isNewTerm()) {
                    continue;
                }
                if (inACircle[i]) {
                    // Refused already, for what it is: read again, its parent would be unknown.
                    String name = ProposedTerms.spaced(proposal.getSubject());
                    seen.put(ProposedTerms.normal(name), name);
                } else {
                    checked[i] = newTerm(proposal, seen);
                }
            }
            refuseCircles(proposals, checked, inACircle);
            List<Proposal> added = new ArrayList<Proposal>();
            for (Proposal one : checked) {
                if (one != null) {
                    added.add(one);
                }
            }
            ProposedTerms next = ProposedTerms.of(added).withReused(reusedNames, reusedKinds);
            boolean settled = next.names().keySet().equals(known.names().keySet());
            known = next;
            refused = notAdded(added, known);
            if (settled) {
                break;
            }
        }
        use(known);
        List<Proposal> result = new ArrayList<Proposal>(proposals.size());
        for (int i = 0; i < proposals.size(); i++) {
            result.add(checked[i] != null ? checked[i] : validate(proposals.get(i)));
        }
        return result;
    }

    /**
     * The names of new terms whose blocks were refused: what uses one says so, rather than asking
     * for a block the answer has.
     */
    private static Map<String, String> notAdded(List<Proposal> newTerms, ProposedTerms known) {
        Map<String, String> notAdded = new HashMap<String, String>();
        for (Proposal one : newTerms) {
            String name = ProposedTerms.spaced(one.getSubject());
            if (one.getStatus() == Proposal.Status.INVALID && !name.isEmpty()
                    && !known.adds(name)) {
                notAdded.put(ProposedTerms.normal(name), name);
            }
        }
        return notAdded;
    }

    /**
     * Refuses the new classes whose parents lead back to them: two that each name the other, or
     * more in a circle. Accepted, they were one class to every reasoner, and no check says so
     * (1.158.0's review). Each is refused, as another parent for any one of them mends it.
     */
    private void refuseCircles(List<Proposal> proposals, Proposal[] checked,
            boolean[] inACircle) {
        Map<IRI, IRI> parents = new HashMap<IRI, IRI>();
        for (Proposal one : checked) {
            if (one != null && one.getStatus() == Proposal.Status.OFFERED
                    && ProposedTerms.isProposed(one.getParentIri())) {
                parents.put(one.getSubjectIri(), one.getParentIri());
            }
        }
        for (int i = 0; i < checked.length; i++) {
            IRI term = checked[i] == null || checked[i].getStatus() != Proposal.Status.OFFERED
                    ? null : checked[i].getSubjectIri();
            IRI parent = term == null ? null : parents.get(term);
            IRI up = parent;
            for (int step = 1; step < parents.size() && up != null && !up.equals(term); step++) {
                up = parents.get(up);
            }
            if (term != null && term.equals(up)) {
                inACircle[i] = true;
                checked[i] = proposals.get(i).invalid("This answer also puts its parent, '"
                        + terms.name(parent) + "', under it, so the two would be one class: one of"
                        + " them needs another parent.");
            }
        }
    }

    /** The terms an answer adds: names for the parser, and for the cards. */
    private void use(ProposedTerms next) {
        if (next != terms) {
            terms = next;
            axioms = null;
        }
    }

    public Proposal validate(Proposal proposal) {
        if (proposal.getAction() == null) {
            // Every action: add-axiom and replace-axiom (1.139.0) were left out of the list
            // (1.149.0, the 1.148.0 bench reviewer's declined note).
            return proposal.invalid("OntoBoard does not know the action \""
                    + nonNull(proposal.getActionText()) + "\": it knows set, add, remove-axiom,"
                    + " add-axiom, replace-axiom, add-class, add-relation, add-test, reuse,"
                    + " set-cell, add-row and run.");
        }
        if (proposal.getAction() == Proposal.Action.ADD_TEST) {
            return test(proposal);
        }
        if (proposal.getAction() == Proposal.Action.REUSE) {
            return reuse(proposal);
        }
        if (proposal.getAction() == Proposal.Action.RUN) {
            return step(proposal);
        }
        if (proposal.getAction().isSheet()) {
            return sheet(proposal);
        }
        if (proposal.getAction().isNewTerm()) {
            return newTerm(proposal, new HashMap<String, String>());
        }
        if (proposal.getAction() == Proposal.Action.REMOVE_AXIOM) {
            return axiom(proposal);
        }
        if (proposal.getAction() == Proposal.Action.ADD_AXIOM) {
            return addition(proposal);
        }
        if (proposal.getAction() == Proposal.Action.REPLACE_AXIOM) {
            return replacement(proposal);
        }
        return annotation(proposal);
    }

    /**
     * A sheet card (1.159.0, C5): well formed - a sheet; for set-cell a row, a heading and a
     * value; for add-row its cells - then checked by the open sheet editor, as {@code SheetFix}
     * checks a finding: the sheet and heading there, the cell still holding what the assistant
     * read, no identifier, every name it writes one the sheets or the ontology have. With no
     * editor open it is offered, and checked once Accept has opened the Sheets tab.
     */
    private Proposal sheet(Proposal proposal) {
        ProposedSheetChange change = proposal.getSheetChange();
        boolean row = proposal.getAction() == Proposal.Action.ADD_ROW;
        if (change.getSheet() == null) {
            return proposal.invalid("It names no sheet: the sheet's name goes after \"sheet:\","
                    + " as \"Rows of\" a sheet shows it.");
        }
        if (!row && change.getRow() < 1) {
            return proposal.invalid("It names no row: the row's number goes after \"row:\", as"
                    + " \"Rows of\" a sheet numbers it.");
        }
        if (!row && change.getHeading() == null) {
            return proposal.invalid("It names no column: the column's heading goes after"
                    + " \"heading:\".");
        }
        if (!row && proposal.getValue() == null) {
            return proposal.invalid("It gives no value: what the cell should hold goes after"
                    + " \"value:\".");
        }
        if (row && change.getCells().isEmpty()) {
            return proposal.invalid("A new row needs its cells: one \"cell <heading>: <value>\""
                    + " line each.");
        }
        if (sheets == null) {
            return proposal.sheetChecked(Collections.singletonList(NO_SHEETS_OPEN));
        }
        String refused = sheets.check(proposal);
        return refused != null ? proposal.invalid(refused)
                : proposal.sheetChecked(Collections.singletonList(MADE_IN_THE_SHEETS));
    }

    /**
     * A reuse card (1.159.0, C3): its term one of the candidates OntoBoard found and sent, named
     * by its IRI, and a method Import terms knows. The assistant chooses among the candidates; a
     * term it names itself is refused. A card checked once keeps its candidate, so that accepting
     * it later needs no candidates.
     */
    private Proposal reuse(Proposal proposal) {
        ProposedReuse reuse = proposal.getReuse();
        TermExtract.Method method = methodNamed(reuse.getMethodText());
        if (method == null) {
            return proposal.invalid("Import terms knows no method \"" + reuse.getMethodText()
                    + "\": BOT, TOP, STAR, MIREOT or SUBSET, and BOT when none is given.");
        }
        ReuseCandidates.Candidate found = reuse.getCandidate();
        String term = termOf(reuse);
        if (found == null && term.isEmpty()) {
            return proposal.invalid("It names no term: a candidate's IRI goes after \"term:\","
                    + " as \"Terms to reuse\" lists it.");
        }
        if (found == null) {
            found = candidateNamed(term);
        }
        if (found == null) {
            return proposal.invalid("\"" + term + "\" is not among the terms OntoBoard found"
                    + (candidates.isEmpty() ? "; none were sent with this question" : "")
                    + ". A reuse card chooses one of those listed in \"Terms to reuse\": the"
                    + " assistant never names a term itself.");
        }
        List<String> notes = new ArrayList<String>();
        if (found.getWhere() == ReuseCandidates.Where.IMPORTED) {
            notes.add("The project imports it already, from " + found.getSource() + ": use it"
                    + " as it is; there is nothing to import.");
        }
        return proposal.withReuse(found, method, notes);
    }

    /**
     * A step card (1.159.0, C6): its step one OntoBoard offered with the question, named by its
     * id, and one with something to run. The assistant chooses among the steps; one it names
     * itself is refused. A card checked once keeps its step.
     */
    private Proposal step(Proposal proposal) {
        ProposedStep step = proposal.getStep();
        if (!step.isOffered()) {
            String id = step.getId() == null ? "" : step.getId().trim();
            if (id.isEmpty()) {
                return proposal.invalid("It names no step: the step's id goes after \"step:\","
                        + " as \"Project state\" gives it.");
            }
            ProposedStep found = stepNamed(id);
            if (found == null) {
                return proposal.invalid("\"" + id + "\" is not a step OntoBoard offered"
                        + (steps.isEmpty() ? "; none was offered with this question"
                                : ": it offered " + stepIds())
                        + ". A step card runs one of the steps OntoBoard found: the assistant"
                        + " never names one itself.");
            }
            step = found;
        }
        if (step.getAction() == null) {
            return proposal.invalid("\"" + step.getTitle() + "\" has nothing to run: no button"
                    + " does it.");
        }
        return proposal.stepChecked(step);
    }

    /** An offered step by its id, or by a title only one step has, in any case. */
    private ProposedStep stepNamed(String id) {
        ProposedStep byTitle = null;
        int titled = 0;
        for (ProposedStep offered : steps) {
            if (offered.getId() != null && offered.getId().equalsIgnoreCase(id)) {
                return offered;
            }
            if (offered.getTitle() != null && offered.getTitle().equalsIgnoreCase(id)) {
                byTitle = offered;
                titled++;
            }
        }
        return titled == 1 ? byTitle : null;
    }

    /** The ids of the steps offered, as a step card names them. */
    private String stepIds() {
        List<String> ids = new ArrayList<String>();
        for (ProposedStep offered : steps) {
            ids.add(offered.getId());
        }
        return String.join(", ", ids);
    }

    /** A reuse card's term as written, without the angle brackets an IRI may come in. */
    private static String termOf(ProposedReuse reuse) {
        String term = reuse.getTerm() == null ? "" : reuse.getTerm().trim();
        if (term.startsWith("<") && term.endsWith(">")) {
            term = term.substring(1, term.length() - 1).trim();
        }
        return term;
    }

    /** A candidate by its IRI, or by a label that only one candidate has. */
    private ReuseCandidates.Candidate candidateNamed(String term) {
        ReuseCandidates.Candidate byLabel = null;
        int labelled = 0;
        for (ReuseCandidates.Candidate candidate : candidates) {
            if (candidate.getIri().equals(term)) {
                return candidate;
            }
            if (candidate.getLabel() != null && candidate.getLabel().equalsIgnoreCase(term)) {
                byLabel = candidate;
                labelled++;
            }
        }
        return labelled == 1 ? byLabel : null;
    }

    /** BOT when none is given; else the method by ROBOT's name, in any case. */
    static TermExtract.Method methodNamed(String text) {
        String name = text == null ? "" : text.trim();
        if (name.isEmpty()) {
            return TermExtract.Method.BOT;
        }
        for (TermExtract.Method method : TermExtract.Method.values()) {
            if (method.name().equalsIgnoreCase(name) || method.getLabel().equalsIgnoreCase(name)) {
                return method;
            }
        }
        return null;
    }

    /**
     * A test card (1.159.0, C4): a question, and its test from a template whose terms are all in
     * the ontology, or SPARQL that parses as a SELECT. Checked, the card carries the file it
     * writes and its text, the question its first line, so the card shows what Accept writes.
     */
    private Proposal test(Proposal proposal) {
        ProposedTest test = proposal.getTest();
        String question = test.getQuestion() == null ? ""
                : test.getQuestion().replaceAll("\\s+", " ").trim();
        if (question.isEmpty()) {
            return proposal.invalid("It asks no question: the question in words goes after"
                    + " \"question:\", and becomes the test's first line.");
        }
        String file = "src/sparql/" + QuestionTests.fileNameFor(question);
        if (test.getSparql() != null) {
            String sparql = test.getSparql().replaceAll("(?m)\\A(\\s*#[^\n]*\n)+", "").trim();
            org.apache.jena.query.Query query;
            try {
                query = org.apache.jena.query.QueryFactory.create(sparql);
            } catch (RuntimeException cannotParse) {
                if (isUpdate(sparql)) {
                    return proposal.invalid("Its SPARQL is an update, which would change data;"
                            + " a test only asks: a SELECT query whose every row breaks the rule.");
                }
                return proposal.invalid("Its SPARQL could not be read: "
                        + firstLine(cannotParse.getMessage()));
            }
            if (!query.isSelectType()) {
                return proposal.invalid("A test is a SELECT query whose every row breaks the"
                        + " rule, and Build asks it so; this one is not a SELECT.");
            }
            if (de.fizkarlsruhe.ise.ontoboard.robot.SparqlQuery.asksAnotherEndpoint(query)) {
                // 1.160.0, M29: Build would reach out to whatever address the model wrote.
                return proposal.invalid("Its SPARQL asks a remote endpoint (SERVICE); a project"
                        + " test asks the ontology, so it cannot hold one.");
            }
            return proposal.withTest(file, "# " + question + "\n" + sparql + "\n");
        }
        QuestionTests.Template template = templateNamed(test.getTemplateText());
        if (template == null) {
            List<String> words = new ArrayList<String>();
            for (QuestionTests.Template known : QuestionTests.Template.values()) {
                words.add("\"" + known.getWords() + "\"");
            }
            return proposal.invalid("It names no template OntoBoard has. The templates: "
                    + String.join(", ", words) + "; or SPARQL after \"sparql:\".");
        }
        String why = null;
        IRI cls = null;
        IRI property = null;
        IRI second = null;
        int most = 0;
        if (template.needsClass()) {
            cls = termNamed(test.getClassName(), "class", "class");
            why = cls == null ? missing : null;
        }
        if (why == null && template.needsProperty()) {
            property = termNamed(proposal.getPropertyText(), "property", "property");
            why = property == null ? missing : null;
            final IRI asked = property;
            if (why == null && template == QuestionTests.Template.EVERY_SUBCLASS_HAS_SOME_THAT_IS
                    && ontology.getObjectPropertiesInSignature(Imports.INCLUDED).stream()
                            .noneMatch(known -> known.getIRI().equals(asked))) {
                why = "\"" + proposal.getPropertyText() + "\" is no object property, and this"
                        + " template asks what a class's property points to.";
            }
        }
        if (why == null && template.needsSecondClass()) {
            second = termNamed(test.getSecond(), "second class", "second");
            why = second == null ? missing : null;
        }
        if (why == null && template == QuestionTests.Template.NO_MORE_THAN) {
            try {
                most = Integer.parseInt(test.getMost() == null ? "" : test.getMost().trim());
            } catch (NumberFormatException notANumber) {
                most = -1;
            }
            why = most < 0 ? "It gives no number for \"no more than\": it goes after \"most:\"."
                    : null;
        }
        if (why != null) {
            return proposal.invalid(why);
        }
        return proposal.withTest(file, QuestionTests.query(template, question, cls, property,
                second, most));
    }

    /** Why {@link #termNamed} found nothing, for the card. */
    private String missing;

    /**
     * The term {@code name} names, in the ontology or its imports; null with {@link #missing} set
     * when it names none, or several.
     */
    private IRI termNamed(String name, String kind, String key) {
        if (name == null || name.trim().isEmpty()) {
            missing = "It names no " + kind + ": it goes after \"" + key + ":\".";
            return null;
        }
        NameResolver.Resolution found = names().resolve(name.trim());
        if (found.isAmbiguous()) {
            missing = "\"" + name.trim() + "\" is ambiguous: it names "
                    + String.join(", ", found.getCandidates()) + ".";
            return null;
        }
        if (!found.isFound()) {
            missing = "\"" + name.trim() + "\" is not in this ontology.";
            return null;
        }
        // Of the kind the template asks: a property named as the class wrote a test nothing
        // can break, which passed for ever.
        IRI iri = found.getIri();
        boolean property = "property".equals(kind);
        boolean fits = property
                ? ontology.containsObjectPropertyInSignature(iri, Imports.INCLUDED)
                        || ontology.containsDataPropertyInSignature(iri, Imports.INCLUDED)
                : ontology.containsClassInSignature(iri, Imports.INCLUDED);
        if (!fits) {
            missing = "\"" + name.trim() + "\" is no " + (property ? "property" : "class")
                    + " of this ontology, and the template asks for one as its " + kind + ".";
            return null;
        }
        return iri;
    }

    /** The template named by its words, or by its name ("every-subclass-has-some"). */
    static QuestionTests.Template templateNamed(String text) {
        if (text == null) {
            return null;
        }
        String asked = text.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9<>]+", " ")
                .trim();
        for (QuestionTests.Template template : QuestionTests.Template.values()) {
            String words = template.getWords().toLowerCase(java.util.Locale.ROOT)
                    .replaceAll("[^a-z0-9<>]+", " ").trim();
            String name = template.name().toLowerCase(java.util.Locale.ROOT).replace('_', ' ');
            if (asked.equals(words) || asked.equals(name)) {
                return template;
            }
        }
        return null;
    }

    /** Whether {@code sparql} reads as a SPARQL update: INSERT, DELETE, LOAD, CLEAR and such. */
    private static boolean isUpdate(String sparql) {
        try {
            org.apache.jena.update.UpdateFactory.create(sparql);
            return true;
        } catch (RuntimeException notAnUpdate) {
            return false;
        }
    }

    private static String firstLine(String message) {
        if (message == null) {
            return "it is not SPARQL.";
        }
        int end = message.indexOf('\n');
        return (end < 0 ? message : message.substring(0, end)).trim();
    }

    /**
     * A class or relation the answer adds (C1, 1.158.0): named, by a name no term has yet, once in
     * the answer; a class under a class that exists or that the answer adds.
     *
     * @param seen the names earlier blocks of the answer add, as the parser compares names, each
     *     with the name as that block wrote it
     */
    private Proposal newTerm(Proposal proposal, Map<String, String> seen) {
        boolean relation = proposal.getAction() == Proposal.Action.ADD_RELATION;
        String kind = relation ? "relation" : "class";
        final String name = ProposedTerms.spaced(proposal.getSubject());
        if (name.isEmpty()) {
            return proposal.invalid("It names no " + kind + ": the new " + kind
                    + "'s name goes after \"subject:\".");
        }
        String before = seen.get(ProposedTerms.normal(name));
        if (before == null) {
            seen.put(ProposedTerms.normal(name), name);
        }
        String taken = taken(name, kind);
        if (taken != null) {
            return proposal.invalid(taken);
        }
        if (before != null) {
            return proposal.invalid("Another block of this answer adds '" + before
                    + "' already.");
        }
        IRI parentIri = null;
        String parent = proposal.getParent();
        if (parent != null && !parent.trim().isEmpty()) {
            if (relation) {
                return proposal.invalid("A new relation takes no parent here; state a"
                        + " sub-property with an add-axiom block of its own.");
            }
            // By name, as the parser compares names: read as a parent, the name would find this
            // block's own term, and lose it once the block is refused.
            if (ProposedTerms.normal(AxiomParser.unquote(parent)).equals(
                    ProposedTerms.normal(name))) {
                return proposal.invalid("A class cannot be its own parent.");
            }
            final String[] why = new String[1];
            OWLClass found = parser().namedClass(parent, problem -> why[0] = problem);
            if (found == null) {
                String needed = refused.get(ProposedTerms.normal(AxiomParser.unquote(parent)));
                return proposal.invalid(why[0] != null ? why[0]
                        : needed != null ? needs(needed)
                        : "'" + parent.trim() + "' is not a class of this ontology or one this"
                                + " answer adds: give an existing class as the parent, or add it"
                                + " with an add-class block of its own.");
            }
            parentIri = found.isOWLThing() ? null : found.getIRI();
        }
        final IRI provisional = ProposedTerms.iriOf(proposal);
        return proposal.newTerm(provisional, parentIri, shownTerm(ontology, relation, provisional,
                parentIri, iri -> iri.equals(provisional) ? name : terms.name(iri)));
    }

    /**
     * What a new term's card shows (C1, 1.158.0): the relation, the class, or the class under its
     * parent, under the names the answer gives its new terms.
     */
    private static String shownTerm(OWLOntology ontology, boolean relation, IRI term, IRI parent,
            java.util.function.Function<IRI, String> names) {
        String name = names.apply(term);
        if (relation) {
            return "ObjectProperty: " + AssistantRendering.name(name);
        }
        if (parent == null) {
            return "Class: " + AssistantRendering.name(name);
        }
        OWLDataFactory factory = ontology.getOWLOntologyManager().getOWLDataFactory();
        return AssistantRendering.render(ontology, factory.getOWLSubClassOfAxiom(
                factory.getOWLClass(term), factory.getOWLClass(parent)), names);
    }

    /**
     * Why a new term may not have this name, or null (C1). Taken by a term of any kind, as its own
     * name or a synonym: an axiom naming it would no longer say which is meant.
     */
    private String taken(String name, String kind) {
        NameResolver.Resolution taken = names().resolve(name);
        if (taken.getCandidates().isEmpty()) {
            return null;
        }
        return "'" + name + "' already names " + String.join(", ", taken.getCandidates())
                + (taken.isFound() ? " (" + taken.getIri() + ")" : "") + ": use "
                + (taken.isAmbiguous() ? "one of them" : "it") + " rather than adding another "
                + kind + ".";
    }

    /**
     * A new term on Accept (C1, 1.158.0): its name still no term's - one made on the board
     * meanwhile, say - and its parent still a class here.
     */
    private String stillNew(Proposal proposal, Set<IRI> coming) {
        String taken = taken(ProposedTerms.spaced(proposal.getSubject()),
                proposal.getAction() == Proposal.Action.ADD_RELATION ? "relation" : "class");
        if (taken != null) {
            return taken;
        }
        IRI parent = proposal.getParentIri();
        if (parent != null && !coming.contains(parent)
                && !ontology.containsClassInSignature(parent, Imports.INCLUDED)) {
            return "Its parent is no longer in the ontology: <" + parent + ">.";
        }
        return null;
    }

    /**
     * Why an axiom could not be read; when it needs a new term whose block of the answer was
     * refused, that (C1).
     */
    private String problem(AxiomParser.Result read) {
        for (String token : read.getUnknown()) {
            String name = refused.get(ProposedTerms.normal(AxiomParser.unquote(token)));
            if (name != null) {
                return needs(name);
            }
        }
        return read.getProblem();
    }

    private static String needs(String refusedName) {
        return "It needs '" + refusedName + "', which this answer adds in a block that cannot be"
                + " applied.";
    }

    /** A term the answer being read adds under this name (C1); else null. */
    private IRI added(String name) {
        IRI found = terms.iri(name, EntityType.CLASS);
        return found != null ? found : terms.iri(name, EntityType.OBJECT_PROPERTY);
    }

    /** An axiom to add: read against the ontology's names, and not one it already has. */
    private Proposal addition(Proposal proposal) {
        // Half of what was proposed vanished silently (review 1.140.0 M8).
        if (proposal.getWith() != null && !proposal.getWith().trim().isEmpty()) {
            return proposal.invalid("\"with:\" belongs to replace-axiom. To add two axioms, give"
                    + " each its own add-axiom block; for a definition, write one EquivalentTo"
                    + " axiom.");
        }
        AxiomParser.Result read = parser().parse(proposal.getAxiom());
        if (read.getAxiom() == null) {
            return proposal.invalid(problem(read));
        }
        OWLAxiom axiom = read.getAxiom();
        if (!axiom.isLogicalAxiom()) {
            return proposal.invalid("Only logic is added this way; a label, definition or"
                    + " comment is set or added as an annotation.");
        }
        if (alreadySays(axiom)) {
            return proposal.invalid("The ontology already says this.");
        }
        return proposal.axioms(null, axiom, QuantifierNotes.of(ontology, axiom, terms::name))
                .shown(AssistantRendering.render(ontology, axiom, terms::name), null);
    }

    /** An axiom, as shown, and the one to put in its place. */
    private Proposal replacement(Proposal proposal) {
        Proposal old = axiom(proposal);
        if (old.getStatus() != Proposal.Status.OFFERED) {
            return old;
        }
        if (proposal.getWith() == null || proposal.getWith().trim().isEmpty()) {
            return proposal.invalid("It names no new axiom: the replacement goes after"
                    + " \"with:\".");
        }
        AxiomParser.Result read = parser().parse(proposal.getWith());
        if (read.getAxiom() == null) {
            return proposal.invalid("The new axiom: " + problem(read));
        }
        OWLAxiom added = read.getAxiom();
        if (!added.isLogicalAxiom()) {
            return proposal.invalid("The new axiom must be logic, not an annotation.");
        }
        if (added.equals(old.getMatchedAxiom().getAxiomWithoutAnnotations())) {
            return proposal.invalid("The new axiom is the old one: nothing would change.");
        }
        if (alreadySays(added)) {
            return proposal.invalid("The ontology already says the new axiom; to drop the old"
                    + " one, a remove-axiom is enough.");
        }
        return old.axioms(old.getMatchedAxiom(), added,
                QuantifierNotes.of(ontology, added, terms::name))
                .shown(AssistantRendering.render(ontology, old.getMatchedAxiom()),
                        AssistantRendering.render(ontology, added, terms::name));
    }

    /**
     * On Accept, for an axiom card (review 1.139.0 I2): the axioms it showed still fit - the one
     * it removes is still there, every term of the one it adds is still in the ontology, and the
     * ontology does not already say that one. Null when it fits, else why not. The text is not
     * read again: another card of the same answer may have renamed a term it names.
     */
    public static String stillFits(OWLOntology ontology, Proposal proposal) {
        return stillFits(ontology, proposal, Collections.<IRI>emptySet());
    }

    /**
     * As {@link #stillFits(OWLOntology, Proposal)}, for a card accepted with others of its answer
     * (N9, 1.158.0): the terms in {@code coming} are added in the same change, so a card may name
     * them, and a new class may have one as its parent.
     */
    public static String stillFits(OWLOntology ontology, Proposal proposal, Set<IRI> coming) {
        if (proposal.getAction() != null && proposal.getAction().isNewTerm()) {
            return new ProposalValidator(ontology).stillNew(proposal, coming);
        }
        OWLAxiom removed = proposal.getMatchedAxiom();
        if (removed != null && !ontology.containsAxiom(removed)) {
            return "The axiom is already gone from the ontology.";
        }
        OWLAxiom added = proposal.getNewAxiom();
        if (added == null) {
            return null;
        }
        for (org.semanticweb.owlapi.model.OWLEntity entity : added.getSignature()) {
            if (!entity.isBuiltIn() && !coming.contains(entity.getIRI())
                    && !ontology.containsEntityInSignature(entity, Imports.INCLUDED)) {
                return "A term it uses is no longer in the ontology: <" + entity.getIRI() + ">.";
            }
        }
        return new ProposalValidator(ontology).alreadySays(added)
                ? "The ontology already says this." : null;
    }

    /** A new term renamed before anything is written (N11, 1.158.0): the cards, or why not. */
    public static final class Renaming {
        private final String why;
        private final List<Proposal> changed;

        Renaming(String why, List<Proposal> changed) {
            this.why = why;
            this.changed = changed;
        }

        /** Why nothing was renamed; null when it was. */
        public String getWhy() {
            return why;
        }

        /** The cards renamed or shown with the new name, the renamed one first. */
        public List<Proposal> getChanged() {
            return changed;
        }
    }

    /**
     * A new term of an answer renamed before anything is written (N11, 1.158.0): its card under the
     * new name, and every open card of the answer that uses the term shown with it - a class under
     * it, an axiom naming it, a value about it. Refused for no name, a name in use - by a term of
     * the ontology, or by another open new term of the answer - a change that adds no term, and
     * one already decided. The name it has already changes nothing.
     *
     * @param answer the answer's cards as they are now
     */
    public static Renaming rename(OWLOntology ontology, List<Proposal> answer, Proposal card,
            String name) {
        Proposal now = card;
        for (Proposal listed : answer) {
            if (listed.getId() == card.getId()) {
                now = listed;
            }
        }
        Proposal.Action action = now.getAction();
        if (action == null || !action.isNewTerm() || now.getSubjectIri() == null) {
            return refused("Only a new class or relation can be renamed.");
        }
        if (now.getStatus() != Proposal.Status.OFFERED) {
            return refused("Only an open change can be renamed: this one "
                    + decided(now.getStatus()) + ".");
        }
        String spaced = ProposedTerms.spaced(name);
        if (spaced.isEmpty()) {
            return refused("A new name is needed.");
        }
        if (spaced.equals(ProposedTerms.spaced(now.getSubject()))) {
            return new Renaming(null, Collections.<Proposal>emptyList());
        }
        IRI term = now.getSubjectIri();
        String wanted = ProposedTerms.normal(spaced);
        // Only an open new term holds its name: one sent back for revision is not made from this
        // answer, the revised one coming in the next (review).
        Set<IRI> open = new LinkedHashSet<IRI>();
        for (Proposal listed : answer) {
            if (listed.getStatus() == Proposal.Status.OFFERED && listed.getSubjectIri() != null) {
                open.add(listed.getSubjectIri());
            }
        }
        for (Map.Entry<IRI, String> other : ProposedTerms.of(answer).names().entrySet()) {
            if (!other.getKey().equals(term) && open.contains(other.getKey())
                    && ProposedTerms.normal(other.getValue()).equals(wanted)) {
                return refused("This answer adds '" + other.getValue() + "' already.");
            }
        }
        boolean relation = action == Proposal.Action.ADD_RELATION;
        String taken = new ProposalValidator(ontology).taken(spaced,
                relation ? "relation" : "class");
        if (taken != null) {
            return refused(taken);
        }
        // The answer's new terms under their names once this one has its new name.
        List<Proposal> after = new ArrayList<Proposal>(answer.size());
        for (Proposal listed : answer) {
            after.add(listed.getId() == now.getId() ? now.renamedTo(spaced, null) : listed);
        }
        ProposedTerms terms = ProposedTerms.of(after);
        List<Proposal> changed = new ArrayList<Proposal>();
        changed.add(now.renamedTo(spaced, shownTerm(ontology, relation, term, now.getParentIri(),
                terms::name)));
        for (Proposal other : answer) {
            if (other.getId() != now.getId() && other.getStatus() == Proposal.Status.OFFERED
                    && ProposedTerms.usedBy(other).contains(term)) {
                changed.add(reshown(ontology, other, term, spaced, terms));
            }
        }
        return new Renaming(null, changed);
    }

    private static Renaming refused(String why) {
        return new Renaming(why, Collections.<Proposal>emptyList());
    }

    /** What became of a change no longer open, as "this one ..." goes on. */
    private static String decided(Proposal.Status status) {
        switch (status) {
            case ACCEPTED:
                return "was accepted";
            case REJECTED:
                return "was rejected";
            case REVISED:
                return "was sent back for revision";
            default:
                return "cannot be applied";
        }
    }

    /**
     * A card of the answer that uses a renamed term, shown with the new name (N11, 1.158.0): as
     * the parent it goes under, the term it is about, or in the axiom it adds.
     */
    private static Proposal reshown(OWLOntology ontology, Proposal card, IRI term, String name,
            ProposedTerms terms) {
        Proposal.Action action = card.getAction();
        boolean itsOwn = action.isNewTerm();
        String subject = !itsOwn && term.equals(card.getSubjectIri()) ? name : card.getSubject();
        String parent = term.equals(card.getParentIri()) ? name : card.getParent();
        String axiomShown = card.getShownAxiom();
        String withShown = card.getShownWith();
        List<String> notes = card.getNotes();
        if (itsOwn) {
            axiomShown = shownTerm(ontology, action == Proposal.Action.ADD_RELATION,
                    card.getSubjectIri(), card.getParentIri(), terms::name);
        } else if (card.getNewAxiom() != null && action == Proposal.Action.ADD_AXIOM) {
            axiomShown = AssistantRendering.render(ontology, card.getNewAxiom(), terms::name);
            notes = QuantifierNotes.of(ontology, card.getNewAxiom(), terms::name);
        } else if (card.getNewAxiom() != null && action == Proposal.Action.REPLACE_AXIOM) {
            withShown = AssistantRendering.render(ontology, card.getNewAxiom(), terms::name);
            notes = QuantifierNotes.of(ontology, card.getNewAxiom(), terms::name);
        }
        return card.reshown(subject, parent, axiomShown, withShown, notes);
    }

    /** In the ontology or its imports, with or without annotations. */
    private boolean alreadySays(OWLAxiom axiom) {
        for (OWLOntology part : ontology.getImportsClosure()) {
            if (part.containsAxiomIgnoreAnnotations(axiom)) {
                return true;
            }
        }
        return false;
    }

    private AxiomParser parser() {
        if (axioms == null) {
            axioms = new AxiomParser(ontology, terms);
        }
        return axioms;
    }

    private Proposal annotation(Proposal proposal) {
        Proposal.Property property = proposal.getProperty();
        if (property == null) {
            return proposal.invalid("OntoBoard does not know the property \""
                    + nonNull(proposal.getPropertyText()) + "\": it knows label, definition,"
                    + " comment, synonym and example.");
        }
        if (proposal.getAction() == Proposal.Action.SET
                && (property == Proposal.Property.SYNONYM
                        || property == Proposal.Property.EXAMPLE)) {
            return proposal.invalid("\"set\" would replace every " + property.getWord()
                    + " of the term; a new " + property.getWord() + " is added with \"add\".");
        }
        if (proposal.getSubject() == null || proposal.getSubject().trim().isEmpty()) {
            return proposal.invalid("It names no subject, so OntoBoard cannot tell which term it"
                    + " is for.");
        }
        IRI subject = proposal.getSubjectIri();
        if (subject == null) {
            NameResolver.Resolution found = names().resolve(proposal.getSubject());
            if (found.isAmbiguous()) {
                return proposal.invalid("\"" + proposal.getSubject() + "\" is ambiguous: it"
                        + " names " + String.join(", ", found.getCandidates()) + ".");
            }
            // C1 (1.158.0): or a term the same answer adds.
            subject = found.isFound() ? found.getIri() : added(proposal.getSubject());
            if (subject == null) {
                String name = refused.get(ProposedTerms.normal(proposal.getSubject()));
                return proposal.invalid(name != null ? "It is about '" + name + "', which this"
                        + " answer adds in a block that cannot be applied."
                        : "\"" + proposal.getSubject() + "\" is not in this ontology.");
            }
        }
        // On Accept the card's term is checked again by its IRI, not its name, which another
        // card of the same answer may have just changed (1.138.0 review R5).
        if (!terms.names().containsKey(subject)
                && ontology.getEntitiesInSignature(subject, Imports.INCLUDED).isEmpty()) {
            return proposal.invalid("The term is no longer in this ontology.");
        }
        String value = proposal.getValueText();
        if (value.isEmpty()) {
            return proposal.invalid("It has no value.");
        }
        if (property.isOneLine() && proposal.getValue().indexOf('\n') >= 0) {
            return proposal.invalid("A " + property.getWord() + " must fit on one line.");
        }
        // Accept labels a new term with its name, in English: another label beside it made two,
        // which ODK's report fails (1.158.0's review). A translation is a label of its own.
        String newName = terms.name(subject);
        if (newName != null && property == Proposal.Property.LABEL
                && (proposal.getLanguage() == null
                        || "en".equalsIgnoreCase(proposal.getLanguage()))) {
            return proposal.invalid("'" + newName + "' is labelled with its name when it is added"
                    + (newName.equals(ProposedTerms.spaced(value)) ? ", so this adds nothing."
                            : ". For another label, give it another name."));
        }
        IRI propertyIri = propertyFor(property, subject);
        List<OWLAnnotationAssertionAxiom> existing = assertions(ontology, subject, propertyIri);
        List<OWLAnnotationAssertionAxiom> imported = new ArrayList<OWLAnnotationAssertionAxiom>();
        for (OWLOntology part : ontology.getImportsClosure()) {
            if (part != ontology) {
                imported.addAll(assertions(part, subject, propertyIri));
            }
        }
        String language = proposal.getLanguage() != null ? proposal.getLanguage()
                : languageOf(existing.isEmpty() ? imported : existing);
        List<String> same = new ArrayList<String>();
        for (OWLAnnotationAssertionAxiom axiom : inLanguage(existing, language)) {
            same.add(literal(axiom).getLiteral());
        }
        // Review I2: a value that lives in an import cannot be replaced from here, and a second
        // label or definition beside it is not what "set" promised.
        boolean replacing = proposal.getAction() == Proposal.Action.SET
                || property == Proposal.Property.LABEL
                || property == Proposal.Property.DEFINITION;
        // Imported values count in the language given exactly (an untagged one when none is):
        // a German definition beside an imported untagged one is a translation, added here
        // (1.138.0 review R6).
        List<OWLAnnotationAssertionAxiom> importedSame = new ArrayList<OWLAnnotationAssertionAxiom>();
        for (OWLAnnotationAssertionAxiom axiom : imported) {
            if (literal(axiom).getLang().equalsIgnoreCase(language == null ? "" : language)) {
                importedSame.add(axiom);
            }
        }
        if (same.isEmpty() && replacing && !importedSame.isEmpty()) {
            return proposal.invalid("The term's " + property.getWord() + " is in an imported"
                    + " ontology; change it there.");
        }
        if (same.contains(value)) {
            return proposal.invalid("The term already has this " + property.getWord() + ".");
        }
        if (proposal.getAction() == Proposal.Action.ADD && !same.isEmpty()
                && (property == Proposal.Property.LABEL
                        || property == Proposal.Property.DEFINITION)) {
            return proposal.invalid("The term already has a " + property.getWord()
                    + (language == null ? "" : " in " + language) + "; \"set\" replaces it.");
        }
        List<String> replaced = proposal.getAction() == Proposal.Action.SET ? same
                : Collections.<String>emptyList();
        return proposal.resolved(subject, propertyIri, language, null, replaced);
    }

    private Proposal axiom(Proposal proposal) {
        String text = key(proposal.getAxiom());
        if (text.isEmpty()) {
            return proposal.invalid("It names no axiom: the axiom must be copied exactly as the"
                    + " context shows it.");
        }
        List<OWLAxiom> matched = own().get(text);
        if (matched == null || matched.isEmpty()) {
            List<OWLAxiom> elsewhere = imported().get(text);
            if (elsewhere != null && !elsewhere.isEmpty()) {
                return proposal.invalid("The axiom is in an imported ontology, not in this one;"
                        + " it can only be removed there.");
            }
            return proposal.invalid("It matches no axiom of this ontology as the context shows"
                    + " it.");
        }
        if (matched.size() > 1) {
            return proposal.invalid("It matches " + matched.size() + " axioms that read alike;"
                    + " OntoBoard removes only an axiom it can name exactly.");
        }
        return proposal.resolved(null, null, null, matched.get(0),
                Collections.<String>emptyList())
                .shown(AssistantRendering.render(ontology, matched.get(0)), null);
    }

    /**
     * The property the term already uses for this (an ontology with skos:definition keeps it);
     * else the one the ontology uses; else OntoBoard's default, the first.
     */
    private IRI propertyFor(Proposal.Property property, IRI subject) {
        for (IRI iri : property.getIris()) {
            for (OWLOntology part : ontology.getImportsClosure()) {
                for (OWLAnnotationAssertionAxiom axiom : part.getAnnotationAssertionAxioms(subject)) {
                    if (axiom.getProperty().getIRI().equals(iri)) {
                        return iri;
                    }
                }
            }
        }
        for (IRI iri : property.getIris()) {
            if (ontology.containsAnnotationPropertyInSignature(iri, Imports.INCLUDED)) {
                return iri;
            }
        }
        return property.getIris().get(0);
    }

    /** The term's literal values of the property in this ontology: what a {@code set} can replace. */
    static List<OWLAnnotationAssertionAxiom> assertions(OWLOntology ontology, IRI subject,
            IRI property) {
        List<OWLAnnotationAssertionAxiom> found = new ArrayList<OWLAnnotationAssertionAxiom>();
        for (OWLAnnotationAssertionAxiom axiom : ontology.getAnnotationAssertionAxioms(subject)) {
            if (axiom.getProperty().getIRI().equals(property)
                    && axiom.getValue().asLiteral().isPresent()) {
                found.add(axiom);
            }
        }
        return found;
    }

    private static OWLLiteral literal(OWLAnnotationAssertionAxiom axiom) {
        return axiom.getValue().asLiteral().get();
    }

    /**
     * No language given: the one the term's values share; with several, English; with none, no
     * tag. "Set the label" then replaces the English label, not every label.
     */
    static String languageOf(List<OWLAnnotationAssertionAxiom> existing) {
        Set<String> languages = new LinkedHashSet<String>();
        for (OWLAnnotationAssertionAxiom axiom : existing) {
            languages.add(literal(axiom).getLang().toLowerCase(java.util.Locale.ROOT));
        }
        if (languages.size() == 1) {
            String only = languages.iterator().next();
            return only.isEmpty() ? null : only;
        }
        return languages.contains("en") ? "en" : null;
    }

    /**
     * What a {@code set} in this language replaces: the values in the language; when there are
     * none and a language was given, the untagged ones, which say the same thing in no language.
     */
    static List<OWLAnnotationAssertionAxiom> inLanguage(
            List<OWLAnnotationAssertionAxiom> existing, String language) {
        String wanted = language == null ? "" : language;
        List<OWLAnnotationAssertionAxiom> same = new ArrayList<OWLAnnotationAssertionAxiom>();
        for (OWLAnnotationAssertionAxiom axiom : existing) {
            if (literal(axiom).getLang().equalsIgnoreCase(wanted)) {
                same.add(axiom);
            }
        }
        if (same.isEmpty() && !wanted.isEmpty()) {
            for (OWLAnnotationAssertionAxiom axiom : existing) {
                if (literal(axiom).getLang().isEmpty()) {
                    same.add(axiom);
                }
            }
        }
        return same;
    }

    private NameResolver names() {
        if (names == null) {
            names = new NameResolver(ontology);
        }
        return names;
    }

    private Map<String, List<OWLAxiom>> own() {
        if (own == null) {
            own = index(Collections.singleton(ontology));
        }
        return own;
    }

    private Map<String, List<OWLAxiom>> imported() {
        if (imported == null) {
            Set<OWLOntology> others = new LinkedHashSet<OWLOntology>(ontology.getImportsClosure());
            others.remove(ontology);
            imported = index(others);
        }
        return imported;
    }

    /**
     * Each logical axiom under its rendering, with and without its annotations: a justification
     * shows an axiom without them, the ontology holds it with them.
     */
    private Map<String, List<OWLAxiom>> index(Set<OWLOntology> parts) {
        Map<String, List<OWLAxiom>> index = new HashMap<String, List<OWLAxiom>>();
        for (OWLOntology part : parts) {
            for (OWLAxiom axiom : part.getLogicalAxioms()) {
                Set<String> keys = new LinkedHashSet<String>();
                keys.add(key(AssistantRendering.render(ontology, axiom)));
                if (!axiom.getAnnotations().isEmpty()) {
                    keys.add(key(AssistantRendering.render(ontology,
                            axiom.getAxiomWithoutAnnotations())));
                }
                for (String key : keys) {
                    List<OWLAxiom> list = index.get(key);
                    if (list == null) {
                        list = new ArrayList<OWLAxiom>();
                        index.put(key, list);
                    }
                    if (!list.contains(axiom)) {
                        list.add(axiom);
                    }
                }
            }
        }
        return index;
    }

    static String normal(String text) {
        return text == null ? "" : text.trim().replaceAll("\\s+", " ");
    }

    /**
     * How an axiom is looked up: whitespace normalised and single quotes left out, so an axiom
     * copied without the quotes around a name with a space still names it (1.140.0, measured:
     * qwen2.5:7b wrote "has value Range: xsd:float" three rounds running). Two axioms that read
     * alike this way are refused as reading alike, never guessed between.
     */
    static String key(String text) {
        return normal(text).replace("'", "");
    }

    private static String nonNull(String text) {
        return text == null ? "" : text;
    }
}

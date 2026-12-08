package de.fizkarlsruhe.ise.ontoboard.assistant.proposals;

import de.fizkarlsruhe.ise.ontoboard.assistant.chat.NameResolver;
import de.fizkarlsruhe.ise.ontoboard.assistant.context.AssistantRendering;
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
 *       the answer; a new class's parent is a class of the ontology or one the answer adds. The
 *       answer's other blocks may use the new names (C1, 1.158.0).</li>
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
     * The blocks of one answer. The terms it adds are read first, so that its other blocks may
     * use them (C1, 1.158.0). A new class whose parent is another new class needs that one valid,
     * so they are read again, with the terms still valid, until none drops out.
     */
    public List<Proposal> validateAll(List<Proposal> proposals) {
        Proposal[] checked = new Proposal[proposals.size()];
        ProposedTerms known = ProposedTerms.of(proposals);
        // A round can only lose terms: as many rounds as blocks is the most it takes.
        for (int round = 0; round <= proposals.size(); round++) {
            use(known);
            Map<String, String> seen = new HashMap<String, String>();
            List<Proposal> added = new ArrayList<Proposal>();
            for (int i = 0; i < proposals.size(); i++) {
                Proposal proposal = proposals.get(i);
                if (proposal.getAction() != null && proposal.getAction().isNewTerm()) {
                    checked[i] = newTerm(proposal, seen);
                    added.add(checked[i]);
                }
            }
            ProposedTerms next = ProposedTerms.of(added);
            boolean settled = next.names().keySet().equals(known.names().keySet());
            known = next;
            if (settled) {
                break;
            }
        }
        use(known);
        // What uses a new term whose block was refused says so, rather than asking for a block
        // the answer has.
        Map<String, String> notAdded = new HashMap<String, String>();
        for (Proposal one : checked) {
            if (one != null && one.getStatus() == Proposal.Status.INVALID) {
                String name = ProposedTerms.spaced(one.getSubject());
                if (!name.isEmpty() && added(name) == null) {
                    notAdded.put(ProposedTerms.normal(name), name);
                }
            }
        }
        refused = notAdded;
        List<Proposal> result = new ArrayList<Proposal>(proposals.size());
        for (int i = 0; i < proposals.size(); i++) {
            result.add(checked[i] != null ? checked[i] : validate(proposals.get(i)));
        }
        return result;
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
                    + " add-axiom, replace-axiom, add-class and add-relation.");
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
                return proposal.invalid(why[0] != null ? why[0] : "'" + parent.trim()
                        + "' is not a class of this ontology or one this answer adds: give an"
                        + " existing class as the parent, or add it with an add-class block of"
                        + " its own.");
            }
            parentIri = found.isOWLThing() ? null : found.getIRI();
        }
        final IRI provisional = ProposedTerms.iriOf(proposal);
        String shown;
        if (relation) {
            shown = "ObjectProperty: " + AssistantRendering.name(name);
        } else if (parentIri == null) {
            shown = "Class: " + AssistantRendering.name(name);
        } else {
            OWLDataFactory factory = ontology.getOWLOntologyManager().getOWLDataFactory();
            shown = AssistantRendering.render(ontology, factory.getOWLSubClassOfAxiom(
                    factory.getOWLClass(provisional), factory.getOWLClass(parentIri)),
                    iri -> iri.equals(provisional) ? name : terms.name(iri));
        }
        return proposal.newTerm(provisional, parentIri, shown);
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
                return "It needs '" + name + "', which this answer adds in a block that cannot"
                        + " be applied.";
            }
        }
        return read.getProblem();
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

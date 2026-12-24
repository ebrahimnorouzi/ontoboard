package de.fizkarlsruhe.ise.ontoboard.assistant.proposals;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.assistant.MiniPizza;
import de.fizkarlsruhe.ise.ontoboard.assistant.context.AssistantRendering;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLOntology;

/**
 * Nothing becomes a card that could not be applied as the person reads it: each failure is
 * INVALID with a reason a person can act on.
 */
class ProposalValidatorTest {

    private final OWLOntology pizza = MiniPizza.load();
    private final OWLDataFactory factory = pizza.getOWLOntologyManager().getOWLDataFactory();

    private static Proposal one(String block) {
        List<Proposal> found = ProposalBlock.parse("```ontoboard-proposal\n" + block + "\n```");
        assertEquals(1, found.size());
        return found.get(0);
    }

    private Proposal validate(String block) {
        return ProposalValidator.validate(pizza, one(block));
    }

    private static void invalid(Proposal proposal, String because) {
        assertEquals(Proposal.Status.INVALID, proposal.getStatus(), proposal.getProblem());
        assertTrue(proposal.getProblem().contains(because), proposal.getProblem());
    }

    /**
     * The 1.148.0 bench reviewer's declined note: a card with an action OntoBoard does not know
     * said it knows set, add and remove-axiom, leaving out add-axiom and replace-axiom (1.139.0),
     * so a person, or a model asked again, was not told the action it needed.
     */
    @Test
    void anUnknownActionNamesEveryActionOntoBoardKnows() {
        Proposal proposal = validate("action: delete-axiom\naxiom: cheese topping SubClassOf"
                + " VegetarianTopping");

        invalid(proposal, "\"delete-axiom\"");
        String listed = proposal.getProblem().substring(proposal.getProblem().indexOf("it knows"));
        for (Proposal.Action action : Proposal.Action.values()) {
            // A word of its own: "add" is in "add-axiom" too.
            assertTrue(java.util.regex.Pattern.compile("(?<![\\w-])"
                    + java.util.regex.Pattern.quote(action.getWord()) + "(?![\\w-])")
                    .matcher(listed).find(), action.getWord() + " in: " + listed);
        }
    }

    /**
     * 1.140.0, from the live run: qwen2.5:7b copied "'has value' Range: xsd:float" as "has value
     * Range: xsd:float" three rounds running, and the right repair was refused each time.
     */
    @Test
    void anAxiomCopiedWithoutItsQuotesStillMatches() {
        Proposal proposal = validate("action: remove-axiom\naxiom: cheese topping SubClassOf"
                + " VegetarianTopping");

        assertEquals(Proposal.Status.OFFERED, proposal.getStatus(), proposal.getProblem());
        assertEquals(pizza.getOWLOntologyManager().getOWLDataFactory().getOWLSubClassOfAxiom(
                pizza.getOWLOntologyManager().getOWLDataFactory().getOWLClass(
                        MiniPizza.iri("CheeseTopping")),
                pizza.getOWLOntologyManager().getOWLDataFactory().getOWLClass(
                        MiniPizza.iri("VegetarianTopping"))), proposal.getMatchedAxiom());
    }

    /**
     * Review 1.140.0 M8: an add-axiom's "with:" was dropped without a word - in 6 of 13 live
     * answers it held the second direction of a definition.
     */
    @Test
    void anAddAxiomWithAWithIsRefusedWithTheReason() {
        invalid(validate("action: add-axiom\naxiom: Margherita SubClassOf hasTopping only"
                + " VegetarianTopping\nwith: VegetarianTopping SubClassOf Pizza"), "with:");
    }

    @Test
    void anUnknownSubjectIsInvalid() {
        invalid(validate("action: set\nsubject: calzone\nproperty: definition\nvalue: x"),
                "not in this ontology");
    }

    @Test
    void anAmbiguousSubjectIsInvalid() {
        pizza.getOWLOntologyManager().addAxiom(pizza, factory.getOWLAnnotationAssertionAxiom(
                factory.getRDFSLabel(), MiniPizza.iri("Country"), factory.getOWLLiteral("place")));
        pizza.getOWLOntologyManager().addAxiom(pizza, factory.getOWLAnnotationAssertionAxiom(
                factory.getRDFSLabel(), MiniPizza.iri("City"), factory.getOWLLiteral("place")));

        invalid(validate("action: set\nsubject: place\nproperty: definition\nvalue: x"),
                "ambiguous");
    }

    @Test
    void anEmptyValueIsInvalid() {
        invalid(validate("action: set\nsubject: vegetarian pizza\nproperty: definition\nvalue:"),
                "no value");
    }

    @Test
    void aLabelOverTwoLinesIsInvalid() {
        invalid(validate("action: set\nsubject: vegetarian pizza\nproperty: label\n"
                + "language: en\nvalue: veggie\npizza"), "one line");
    }

    @Test
    void anUnknownPropertyIsInvalid() {
        invalid(validate("action: add\nsubject: vegetarian pizza\nproperty: colour\nvalue: red"),
                "colour");
    }

    @Test
    void anUnknownActionIsInvalid() {
        invalid(validate("action: rename\nsubject: vegetarian pizza\nproperty: label\nvalue: x"),
                "rename");
    }

    @Test
    void anAxiomThatMatchesNothingIsInvalid() {
        invalid(validate("action: remove-axiom\naxiom: Pizza SubClassOf Calzone"),
                "matches no axiom");
    }

    @Test
    void aValueTheTermAlreadyHasIsInvalid() {
        invalid(validate("action: set\nsubject: vegetarian pizza\nproperty: definition\n"
                + "value: A pizza with no meat."), "already");
    }

    @Test
    void aGoodDefinitionIsOfferedWithWhatItReplaces() {
        Proposal proposal = validate("action: set\nsubject: vegetarian pizza\n"
                + "property: definition\nvalue: A pizza whose toppings are all vegetarian.");

        assertEquals(Proposal.Status.OFFERED, proposal.getStatus(), proposal.getProblem());
        assertEquals(MiniPizza.iri("VegetarianPizza"), proposal.getSubjectIri());
        assertEquals(IRI.create("http://purl.obolibrary.org/obo/IAO_0000115"),
                proposal.getPropertyIri());
        assertEquals(Arrays.asList("A pizza with no meat."), proposal.getReplaced());
    }

    /** "In its language": a label set without one replaces the English, not every label. */
    @Test
    void aLabelWithoutALanguageTakesEnglishWhenTheTermHasSeveral() {
        Proposal proposal = validate("action: set\nsubject: vegetarian pizza\nproperty: label\n"
                + "value: veggie pizza");

        assertEquals(Proposal.Status.OFFERED, proposal.getStatus(), proposal.getProblem());
        assertEquals("en", proposal.getLanguage());
        assertEquals(Arrays.asList("vegetarian pizza"), proposal.getReplaced());
    }

    @Test
    void anAddedAxiomIsReadAgainstTheOntology() {
        Proposal proposal = validate("action: add-axiom\n"
                + "axiom: 'vegetarian pizza' SubClassOf hasTopping some 'cheese topping'");

        assertEquals(Proposal.Status.OFFERED, proposal.getStatus(), proposal.getProblem());
        assertEquals(factory.getOWLSubClassOfAxiom(
                factory.getOWLClass(MiniPizza.iri("VegetarianPizza")),
                factory.getOWLObjectSomeValuesFrom(
                        factory.getOWLObjectProperty(MiniPizza.iri("hasTopping")),
                        factory.getOWLClass(MiniPizza.iri("CheeseTopping")))),
                proposal.getNewAxiom());
    }

    @Test
    void anAddedAxiomWithAnInventedNameIsInvalid() {
        invalid(validate("action: add-axiom\naxiom: Pizza SubClassOf hasTopping some Calzone"),
                "not in this ontology");
    }

    private List<Proposal> answer(String... blocks) {
        StringBuilder reply = new StringBuilder();
        for (String block : blocks) {
            reply.append("```ontoboard-proposal\n").append(block).append("\n```\n");
        }
        return new ProposalValidator(pizza).validateAll(ProposalBlock.parse(reply.toString()));
    }

    /**
     * C1 (1.158.0): a new term that cannot be added as written is refused with why - a name a
     * term already has, a parent that is no class here or in the answer, a name given twice.
     */
    @Test
    void aNewTermIsRefusedWhenItsNameIsTakenItsParentUnknownOrItsNameTwice() {
        List<Proposal> checked = answer(
                "action: add-class\nsubject: Cheese Topping",
                "action: add-class\nsubject: thin base\nparent: pizza bottom",
                "action: add-relation\nsubject: has base",
                "action: add-relation\nsubject: Has  Base",
                "action: add-class\nsubject: \nparent: Pizza");

        invalid(checked.get(0), "'Cheese Topping' already names cheese topping");
        invalid(checked.get(1), "'pizza bottom' is not a class of this ontology or one this"
                + " answer adds");
        assertEquals(Proposal.Status.OFFERED, checked.get(2).getStatus(),
                checked.get(2).getProblem());
        invalid(checked.get(3), "Another block of this answer adds 'has base'");
        invalid(checked.get(4), "It names no class");
    }

    /** C1: what an answer adds may be defined in the same answer, before anything exists. */
    @Test
    void aNewClassMayBeDefinedInTheSameAnswer() {
        List<Proposal> checked = answer("action: add-class\nsubject: thin base\nparent: Pizza",
                "action: set\nsubject: thin base\nproperty: definition\n"
                        + "value: A pizza base rolled thin.");

        assertEquals(Proposal.Status.OFFERED, checked.get(1).getStatus(),
                checked.get(1).getProblem());
        assertEquals(checked.get(0).getSubjectIri(), checked.get(1).getSubjectIri());
        assertTrue(checked.get(1).getReplaced().isEmpty());
        assertEquals("Set the definition of thin base", checked.get(1).describe());
    }

    /**
     * C1: a block naming a new term that cannot be added is refused too, never left waiting - and
     * says so, rather than asking for the add-class block the answer has.
     */
    @Test
    void aBlockUsingARefusedNewTermIsRefused() {
        List<Proposal> checked = answer(
                "action: add-class\nsubject: thin base\nparent: pizza bottom",
                "action: add-axiom\naxiom: 'thin base' SubClassOf hasTopping some 'cheese topping'",
                "action: set\nsubject: Thin Base\nproperty: definition\nvalue: A base rolled thin.");

        invalid(checked.get(1), "It needs 'thin base', which this answer adds in a block that"
                + " cannot be applied.");
        invalid(checked.get(2), "It is about 'thin base', which this answer adds in a block that"
                + " cannot be applied.");
    }

    /**
     * C1: Thing as written - "Thing" or "owl:Thing" - puts a new class at the top, as an axiom reads
     * it; "thing" is a name like any other, and the title says what was written. A class is never
     * its own parent.
     */
    @Test
    void aNewClassHasAnotherClassAsItsParent() {
        List<Proposal> checked = answer("action: add-class\nsubject: crust\nparent: owl:Thing",
                "action: add-class\nsubject: rim\nparent: thing",
                "action: add-class\nsubject: edge\nparent: edge");

        assertEquals(Proposal.Status.OFFERED, checked.get(0).getStatus(),
                checked.get(0).getProblem());
        assertEquals(null, checked.get(0).getParentIri());
        assertEquals("Add the class crust", checked.get(0).describe());
        invalid(checked.get(1), "'thing' is not a class of this ontology");
        assertEquals("Add the class rim, under thing", checked.get(1).describe());
        invalid(checked.get(2), "A class cannot be its own parent");
    }

    /**
     * The 1.158.0 review: two new classes that each name the other as their parent were both
     * offered, and accepted they are one class to every reasoner, which no check says. Every class
     * of such a circle is refused, as another parent for any one of them mends it; what needs one
     * of them says so, rather than asking for the add-class block the answer has.
     */
    @Test
    void newClassesUnderEachOtherAreRefused() {
        List<Proposal> checked = answer(
                "action: add-class\nsubject: thin base\nparent: crispy base",
                "action: add-class\nsubject: crispy base\nparent: 'thin base'",
                "action: add-class\nsubject: roman base\nparent: Thin Base",
                "action: add-class\nsubject: deep pan base\nparent: Pizza",
                "action: add-axiom\naxiom: 'crispy base' SubClassOf Pizza");

        assertEquals(Proposal.Status.OFFERED, checked.get(3).getStatus(),
                checked.get(3).getProblem());
        invalid(checked.get(0), "This answer also puts its parent, 'crispy base', under it, so the"
                + " two would be one class: one of them needs another parent.");
        invalid(checked.get(1), "This answer also puts its parent, 'thin base', under it, so the"
                + " two would be one class: one of them needs another parent.");
        invalid(checked.get(2), "It needs 'thin base', which this answer adds in a block that"
                + " cannot be applied.");
        invalid(checked.get(4), "It needs 'crispy base', which this answer adds in a block that"
                + " cannot be applied.");

        List<Proposal> three = answer("action: add-class\nsubject: thin base\nparent: crispy base",
                "action: add-class\nsubject: crispy base\nparent: roman base",
                "action: add-class\nsubject: roman base\nparent: thin base");
        invalid(three.get(0), "its parent, 'crispy base', under it");
        invalid(three.get(1), "its parent, 'roman base', under it");
        invalid(three.get(2), "its parent, 'thin base', under it");
    }

    /**
     * The 1.158.0 review: Accept labels a new class with its name, in English, so a label the same
     * answer set gave it two, and ODK's report fails a term with two. The same answer may
     * translate it.
     */
    @Test
    void aNewTermsNameIsItsEnglishLabel() {
        List<Proposal> checked = answer("action: add-class\nsubject: thin base\nparent: Pizza",
                "action: set\nsubject: thin base\nproperty: label\nvalue: thin base",
                "action: set\nsubject: Thin Base\nproperty: label\nlanguage: EN\n"
                        + "value: thin crust base",
                "action: add\nsubject: thin base\nproperty: label\nlanguage: de\n"
                        + "value: d\u00fcnner Boden",
                "action: add\nsubject: thin base\nproperty: synonym\nvalue: thin crust base");

        invalid(checked.get(1), "'thin base' is labelled with its name when it is added, so this"
                + " adds nothing.");
        invalid(checked.get(2), "'thin base' is labelled with its name when it is added. For"
                + " another label, give it another name.");
        for (int i : new int[] {0, 3, 4}) {
            assertEquals(Proposal.Status.OFFERED, checked.get(i).getStatus(),
                    checked.get(i).getProblem());
        }
    }

    @Test
    void anAxiomTheOntologyAlreadySaysIsInvalid() {
        invalid(validate("action: add-axiom\naxiom: Margherita SubClassOf NamedPizza"),
                "already");
    }

    @Test
    void aReplacementNeedsTheOldAxiomAndANewOne() {
        String old = AssistantRendering.render(pizza, factory.getOWLSubClassOfAxiom(
                factory.getOWLClass(MiniPizza.iri("CheeseTopping")),
                factory.getOWLClass(MiniPizza.iri("VegetarianTopping"))));

        Proposal good = validate("action: replace-axiom\naxiom: " + old
                + "\nwith: 'cheese topping' SubClassOf PizzaTopping");
        Proposal missing = validate("action: replace-axiom\naxiom: " + old);
        Proposal same = validate("action: replace-axiom\naxiom: " + old + "\nwith: " + old);

        assertEquals(Proposal.Status.OFFERED, good.getStatus(), good.getProblem());
        assertEquals(factory.getOWLSubClassOfAxiom(
                factory.getOWLClass(MiniPizza.iri("CheeseTopping")),
                factory.getOWLClass(MiniPizza.iri("PizzaTopping"))), good.getNewAxiom());
        assertTrue(good.getMatchedAxiom() != null);
        invalid(missing, "no new axiom");
        invalid(same, "nothing");
    }

    /** An edit file that imports the mini pizza, as an ODK -edit file imports BFO. */
    static OWLOntology importing(OWLOntology imported) {
        try {
            org.semanticweb.owlapi.model.OWLOntologyManager manager =
                    imported.getOWLOntologyManager();
            OWLOntology edit = manager.createOntology(IRI.create("http://example.org/edit"));
            manager.applyChange(new org.semanticweb.owlapi.model.AddImport(edit,
                    manager.getOWLDataFactory().getOWLImportsDeclaration(
                            imported.getOntologyID().getOntologyIRI().get())));
            return edit;
        } catch (org.semanticweb.owlapi.model.OWLOntologyCreationException failed) {
            throw new IllegalStateException(failed);
        }
    }

    /**
     * Review I2 (1.137.0): "Set the definition" of a term whose definition is in an import added
     * a second one beside it, with nothing struck through.
     */
    @Test
    void aValueOnlyInAnImportIsInvalid() {
        OWLOntology edit = importing(pizza);

        Proposal proposal = ProposalValidator.validate(edit, one("action: set\n"
                + "subject: vegetarian pizza\nproperty: definition\nvalue: A better one."));

        invalid(proposal, "imported ontology");
    }

    /**
     * Review R6 (1.138.0): an imported untagged definition refused a German one "change it
     * there", though nothing of the import would change: a translation is added here.
     */
    @Test
    void aTranslationOfAnImportedValueIsAddedHere() {
        OWLOntology edit = importing(pizza);

        Proposal proposal = ProposalValidator.validate(edit, one("action: set\n"
                + "subject: VegetarianTopping\nproperty: definition\nlanguage: de\n"
                + "value: Ein Belag ohne Fleisch oder Fisch."));

        assertEquals(Proposal.Status.OFFERED, proposal.getStatus(), proposal.getProblem());
    }

    @Test
    void aRemoveAxiomIsMatchedAsTheContextRendersIt() {
        OWLAxiom disjoint = factory.getOWLDisjointClassesAxiom(
                factory.getOWLClass(MiniPizza.iri("VegetarianTopping")),
                factory.getOWLClass(MiniPizza.iri("MeatTopping")));
        String shown = AssistantRendering.render(pizza, disjoint);

        Proposal proposal = validate("action: remove-axiom\naxiom:  "
                + shown.replace(" ", "   ") + "\nreason: x");

        assertEquals(Proposal.Status.OFFERED, proposal.getStatus(), proposal.getProblem());
        assertEquals(disjoint, proposal.getMatchedAxiom());
    }

    /**
     * A test card is checked before it is offered (1.159.0, C4): its template's terms in the
     * ontology, the test written from them with the question as its first line, its file named;
     * SPARQL accepted only as a SELECT that parses.
     */
    @Test
    void aTestCardIsChecked() {
        List<Proposal> checked = answer(
                "action: add-test\nquestion: Every kind of vegetarian pizza has some topping\n"
                        + "template: Every kind of <class> has some <property>\n"
                        + "class: vegetarian pizza\nproperty: hasTopping",
                "action: add-test\nquestion: Every kind of calzone has some topping\n"
                        + "template: Every kind of <class> has some <property>\n"
                        + "class: calzone\nproperty: hasTopping",
                "action: add-test\nquestion: Nothing is a city\nsparql: SELEC ?term WHERE { }",
                "action: add-test\nquestion: Nothing is a city\n"
                        + "sparql: INSERT DATA { <http://x/a> <http://x/b> <http://x/c> }",
                "action: add-test\nquestion: Nothing is both\n"
                        + "template: Nothing is both a <class> and a <second class>\n"
                        + "class: vegetarian pizza",
                "action: add-test\nquestion: Nothing is a city\n"
                        + "sparql: SELECT ?term WHERE { ?term a <" + MiniPizza.iri("City") + "> }");
        Proposal good = checked.get(0);
        org.junit.jupiter.api.Assertions.assertAll(
                () -> assertEquals(Proposal.Status.OFFERED, good.getStatus(), good.getProblem()),
                () -> assertEquals("src/sparql/every_kind_of_vegetarian_pizza_has_some_topping.rq",
                        good.getTest().getFile()),
                () -> assertTrue(good.getTest().getText() != null && good.getTest().getText()
                        .startsWith("# Every kind of vegetarian pizza has some topping\n"),
                        String.valueOf(good.getTest().getText())),
                () -> assertTrue(good.getTest().getText() != null && good.getTest().getText()
                        .contains("<" + MiniPizza.iri("hasTopping") + ">"), "its property"),
                () -> assertEquals(Proposal.Status.INVALID, checked.get(1).getStatus()),
                () -> assertTrue(String.valueOf(checked.get(1).getProblem()).contains("calzone"),
                        "the missing term named: " + checked.get(1).getProblem()),
                () -> assertEquals(Proposal.Status.INVALID, checked.get(2).getStatus(),
                        "SPARQL that does not parse"),
                () -> assertTrue(String.valueOf(checked.get(3).getProblem()).contains("SELECT"),
                        "an update refused: " + checked.get(3).getProblem()),
                () -> assertTrue(String.valueOf(checked.get(4).getProblem()).contains("second"),
                        "a template's term missing: " + checked.get(4).getProblem()),
                () -> assertEquals(Proposal.Status.OFFERED, checked.get(5).getStatus(),
                        String.valueOf(checked.get(5).getProblem())),
                () -> assertTrue(String.valueOf(checked.get(5).getTest().getText())
                        .startsWith("# Nothing is a city\n"), "the question first, by hand too"));
    }

    /**
     * A test card whose query asks another endpoint is refused (1.160.0, M29): a project test
     * asks the ontology, and Build would reach out to the address the model wrote.
     */
    @Test
    void aTestCardWithServiceIsRefused() {
        invalid(validate("action: add-test\nquestion: Nothing is a city\n"
                + "sparql: SELECT ?term WHERE { SERVICE <http://127.0.0.1:9/sparql>"
                + " { ?term a <" + MiniPizza.iri("City") + "> } }"), "remote endpoint");
    }

    /**
     * The same when the endpoint is named under a prefix (the final review's finding 9): Jena
     * writes it back as a prefixed name, which a reading of the text did not see.
     */
    @Test
    void aTestCardWithServiceUnderAPrefixIsRefused() {
        invalid(validate("action: add-test\nquestion: Nothing is a city\n"
                + "sparql: PREFIX : <http://127.0.0.1:9/> SELECT ?term WHERE { SERVICE :sparql"
                + " { ?term a <" + MiniPizza.iri("City") + "> } }"), "remote endpoint");
    }

    /**
     * A test card's terms are of the kind its template asks (1.159.0, C4): a property named as
     * the class would write a test that nothing can break, and it would pass for ever.
     */
    @Test
    void aTestCardsTermsAreOfTheKindItsTemplateAsks() {
        List<Proposal> checked = answer(
                "action: add-test\nquestion: Every kind of topping has some topping\n"
                        + "template: Every kind of <class> has some <property>\n"
                        + "class: hasTopping\nproperty: hasTopping",
                "action: add-test\nquestion: Every kind of pizza has some pizza\n"
                        + "template: Every kind of <class> has some <property>\n"
                        + "class: vegetarian pizza\nproperty: vegetarian pizza");
        org.junit.jupiter.api.Assertions.assertAll(
                () -> assertEquals(Proposal.Status.INVALID, checked.get(0).getStatus(),
                        "a property as the class"),
                () -> assertTrue(String.valueOf(checked.get(0).getProblem()).contains("no class"),
                        String.valueOf(checked.get(0).getProblem())),
                () -> assertEquals(Proposal.Status.INVALID, checked.get(1).getStatus(),
                        "a class as the property"),
                () -> assertTrue(String.valueOf(checked.get(1).getProblem()).contains("no property"),
                        String.valueOf(checked.get(1).getProblem())));
    }

    /**
     * C3 (1.159.0): a reuse card names one of the candidates OntoBoard found, by its IRI, and a
     * method Import terms knows; any other term is refused, and a term the project imports
     * already is used as it is. Checked once, the card keeps its candidate.
     */
    @Test
    void aReuseCardChoosesAmongTheCandidates() {
        java.util.List<de.fizkarlsruhe.ise.ontoboard.assistant.reuse.ReuseCandidates.Candidate>
                found = Arrays.asList(
                        new de.fizkarlsruhe.ise.ontoboard.assistant.reuse.ReuseCandidates
                                .Candidate("pizza topping",
                                "http://example.org/kitchen#pizza_topping", "Class",
                                "A food put on a pizza base.", "https://example.org/kitchen.owl",
                                de.fizkarlsruhe.ise.ontoboard.assistant.reuse.ReuseCandidates
                                        .Where.LOADED),
                        new de.fizkarlsruhe.ise.ontoboard.assistant.reuse.ReuseCandidates
                                .Candidate("cheese topping",
                                "http://example.org/foods#cheese_topping", "Class", null,
                                "imports/foods_import.owl",
                                de.fizkarlsruhe.ise.ontoboard.assistant.reuse.ReuseCandidates
                                        .Where.IMPORTED));
        ProposalValidator validator = new ProposalValidator(pizza).withCandidates(found);
        Proposal loaded = validator.validate(one(
                "action: reuse\nterm: http://example.org/kitchen#pizza_topping\nreason: Fits."));
        Proposal byMethod = validator.validate(one("action: reuse\n"
                + "term: <http://example.org/kitchen#pizza_topping>\nmethod: mireot"));
        Proposal imported = validator.validate(one(
                "action: reuse\nterm: http://example.org/foods#cheese_topping"));
        Proposal named = validator.validate(one(
                "action: reuse\nterm: http://purl.obolibrary.org/obo/FOODON_00001234"));
        Proposal method = validator.validate(one("action: reuse\n"
                + "term: http://example.org/kitchen#pizza_topping\nmethod: everything"));
        Proposal none = new ProposalValidator(pizza).validate(one(
                "action: reuse\nterm: http://example.org/kitchen#pizza_topping"));
        org.junit.jupiter.api.Assertions.assertAll(
                () -> assertEquals(Proposal.Status.OFFERED, loaded.getStatus(),
                        String.valueOf(loaded.getProblem())),
                () -> assertEquals("pizza topping", loaded.getReuse().getCandidate() == null
                        ? null : loaded.getReuse().getCandidate().getLabel()),
                () -> assertEquals(de.fizkarlsruhe.ise.ontoboard.robot.TermExtract.Method.BOT,
                        loaded.getReuse().getMethod()),
                () -> assertEquals(de.fizkarlsruhe.ise.ontoboard.robot.TermExtract.Method.MIREOT,
                        byMethod.getReuse().getMethod()),
                () -> assertEquals(Proposal.Status.OFFERED, imported.getStatus(),
                        String.valueOf(imported.getProblem())),
                () -> assertTrue(String.join(" ", imported.getNotes()).contains("as it is"),
                        "imported already: " + imported.getNotes()),
                () -> invalid(named, "not among the terms OntoBoard found"),
                () -> invalid(method, "BOT, TOP, STAR, MIREOT or SUBSET"),
                () -> invalid(none, "not among the terms OntoBoard found"),
                () -> assertEquals(Proposal.Status.OFFERED,
                        ProposalValidator.validate(pizza, loaded).getStatus(),
                        "checked again, without the candidates"));
    }
}

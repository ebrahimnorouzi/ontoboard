package de.fizkarlsruhe.ise.ontoboard.assistant.session;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.assistant.MiniPizza;
import de.fizkarlsruhe.ise.ontoboard.assistant.StandInModel;
import de.fizkarlsruhe.ise.ontoboard.assistant.chat.Turn;
import de.fizkarlsruhe.ise.ontoboard.assistant.connect.Connection;
import de.fizkarlsruhe.ise.ontoboard.assistant.connect.ConnectionKind;
import de.fizkarlsruhe.ise.ontoboard.assistant.context.AssistantRendering;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.Proposal;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.ProposalCheck;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.ProposedTerms;
import de.fizkarlsruhe.ise.ontoboard.robot.Reasoners;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.model.EntityType;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLNamedIndividual;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyChange;

/**
 * Proposals in a session: an answer's blocks become cards, Accept is one change list, and a
 * removal is checked by the reasoner before the person decides.
 */
class AssistantSessionProposalsTest {

    private static final Executor INLINE = Runnable::run;

    /** What a listener heard about proposals. */
    static final class Heard implements SessionListener {
        final List<Proposal> offered = new ArrayList<Proposal>();
        final List<Proposal> changed = new ArrayList<Proposal>();
        final List<ProposalCheck.Check> checks = new ArrayList<ProposalCheck.Check>();
        final List<String> notices = new ArrayList<String>();
        int proposalsAtFinish = -1;

        @Override
        public void onTurnFinished(Turn turn) {
            proposalsAtFinish = turn.getProposals().size();
        }

        @Override
        public void onProposals(Turn turn, List<Proposal> proposals) {
            offered.addAll(proposals);
        }

        @Override
        public void onProposalChanged(Proposal proposal) {
            changed.add(proposal);
        }

        @Override
        public void onProposalChecked(Proposal proposal, ProposalCheck.Check check) {
            checks.add(check);
        }

        @Override
        public void onNotice(String message) {
            notices.add(message);
        }
    }

    private final OWLOntology pizza = MiniPizza.load();
    private final OWLDataFactory factory = pizza.getOWLOntologyManager().getOWLDataFactory();
    private final StandInModel client = new StandInModel();
    private final Heard heard = new Heard();
    private final List<List<OWLOntologyChange>> applied = new ArrayList<List<OWLOntologyChange>>();
    private IRI selected = MiniPizza.iri("VegetarianPizza");
    private AssistantSession session;

    @BeforeEach
    void open() {
        session = new AssistantSession(new OntologyAccess() {
            @Override
            public OWLOntology ontology() {
                return pizza;
            }

            @Override
            public IRI selected() {
                return selected;
            }

            @Override
            public File ontologyFile() {
                return null;
            }
        }, INLINE, INLINE);
        session.setClientFactory((connection, key) -> client);
        session.addListener(heard);
        session.setConnection(Connection.of("Ollama", ConnectionKind.OLLAMA)
                .withModel("qwen2.5:7b"), "");
        session.setProposalApplier(changes -> {
            applied.add(changes);
            pizza.getOWLOntologyManager().applyChanges(changes);
        });
    }

    private static String block(String body) {
        return "I suggest this.\n```ontoboard-proposal\n" + body + "\n```\n";
    }

    private static final String DEFINITION = "action: set\nsubject: vegetarian pizza\n"
            + "property: definition\nvalue: A pizza whose toppings are all vegetarian.";

    private Proposal answerWith(String reply) {
        client.deltas = Arrays.asList(reply);
        session.send("Write a definition.");
        return heard.offered.get(heard.offered.size() - 1);
    }

    @Test
    void anAnswersBlocksAreOfferedOnTheTurnBeforeItIsShownFinished() {
        Proposal proposal = answerWith(block(DEFINITION));

        assertEquals(Proposal.Status.OFFERED, proposal.getStatus(), proposal.getProblem());
        assertEquals(1, session.turns().get(0).getProposals().size());
        assertEquals(1, heard.proposalsAtFinish, "the card is there when the turn is drawn");
    }

    @Test
    void acceptingADefinitionIsOneApplyWithRemoveAddAndProvenance() {
        Proposal proposal = answerWith(block(DEFINITION));

        session.accept(proposal);

        assertEquals(1, applied.size());
        assertEquals(2, applied.get(0).size());
        OWLAxiom added = applied.get(0).get(1).getAxiom();
        assertEquals("OntoBoard assistant (ollama qwen2.5:7b)", added.getAnnotations().iterator()
                .next().getValue().asLiteral().get().getLiteral());
        assertEquals(Proposal.Status.ACCEPTED,
                session.turns().get(0).getProposals().get(0).getStatus());
        assertEquals(Proposal.Status.ACCEPTED, heard.changed.get(0).getStatus());
    }

    /** C7 (1.158.0): Accept, Reject and Revise keep when they were decided; an offer has no time. */
    @Test
    void acceptRejectAndReviseKeepWhenTheyWereDecided() {
        Proposal accepted = answerWith(block(DEFINITION));
        assertEquals(0, accepted.getDecided(), "not decided yet");
        long before = System.currentTimeMillis();

        session.accept(accepted);
        session.reject(answerWith(block("action: set\nsubject: vegetarian pizza\n"
                + "property: comment\nvalue: Popular.")));
        assertTrue(session.revise(answerWith(block("action: add\nsubject: vegetarian pizza\n"
                + "property: synonym\nvalue: veggie pie")), "shorter"));

        long after = System.currentTimeMillis();
        List<Proposal.Status> statuses = new ArrayList<Proposal.Status>();
        for (int turn = 0; turn < 3; turn++) {
            Proposal decided = session.turns().get(turn).getProposals().get(0);
            statuses.add(decided.getStatus());
            assertTrue(decided.getDecided() >= before && decided.getDecided() <= after,
                    decided + " decided at " + decided.getDecided() + ", not between " + before
                            + " and " + after);
        }
        assertEquals(Arrays.asList(Proposal.Status.ACCEPTED, Proposal.Status.REJECTED,
                Proposal.Status.REVISED), statuses);
    }

    @Test
    void acceptingTwiceAppliesOnce() {
        Proposal proposal = answerWith(block(DEFINITION));

        session.accept(proposal);
        session.accept(proposal);

        assertEquals(1, applied.size());
    }

    @Test
    void provenanceOffWritesNoAnnotation() {
        session.setProvenance(false);
        Proposal proposal = answerWith(block(DEFINITION));

        session.accept(proposal);

        assertTrue(applied.get(0).get(1).getAxiom().getAnnotations().isEmpty());
    }

    @Test
    void anAxiomAlreadyGoneBecomesInvalid() {
        OWLAxiom disjoint = factory.getOWLDisjointClassesAxiom(
                factory.getOWLClass(MiniPizza.iri("VegetarianTopping")),
                factory.getOWLClass(MiniPizza.iri("MeatTopping")));
        Proposal proposal = answerWith(block("action: remove-axiom\naxiom: "
                + AssistantRendering.render(pizza, disjoint)));
        pizza.getOWLOntologyManager().removeAxiom(pizza, disjoint);

        session.accept(proposal);

        assertTrue(applied.isEmpty());
        Proposal now = session.turns().get(0).getProposals().get(0);
        assertEquals(Proposal.Status.INVALID, now.getStatus());
        assertTrue(now.getProblem().contains("already gone"), now.getProblem());
    }

    @Test
    void aDefinitionChangedMeanwhileIsCheckedAgainOnAccept() {
        Proposal proposal = answerWith(block(DEFINITION));
        pizza.getOWLOntologyManager().addAxiom(pizza, factory.getOWLAnnotationAssertionAxiom(
                factory.getOWLAnnotationProperty(IRI.create(
                        "http://purl.obolibrary.org/obo/IAO_0000115")), selected,
                factory.getOWLLiteral("A pizza whose toppings are all vegetarian.")));

        session.accept(proposal);

        assertTrue(applied.isEmpty());
        assertEquals(Proposal.Status.INVALID,
                session.turns().get(0).getProposals().get(0).getStatus());
    }

    /**
     * Review I1 (1.137.0): the card struck through "A pizza with no meat."; the person then
     * rewrote the definition in Protégé. Accept must not replace their text, which the card
     * never showed.
     */
    @Test
    void aDefinitionEditedToAnotherValueIsNotReplacedUnseen() {
        Proposal proposal = answerWith(block(DEFINITION));
        org.semanticweb.owlapi.model.OWLAnnotationProperty definition =
                factory.getOWLAnnotationProperty(IRI.create(
                        "http://purl.obolibrary.org/obo/IAO_0000115"));
        pizza.getOWLOntologyManager().removeAxiom(pizza, factory.getOWLAnnotationAssertionAxiom(
                definition, selected, factory.getOWLLiteral("A pizza with no meat.")));
        pizza.getOWLOntologyManager().addAxiom(pizza, factory.getOWLAnnotationAssertionAxiom(
                definition, selected, factory.getOWLLiteral("A pizza without meat or fish.")));

        session.accept(proposal);

        assertTrue(applied.isEmpty(), "nothing the card did not show is replaced");
        Proposal now = session.turns().get(0).getProposals().get(0);
        assertEquals(Proposal.Status.INVALID, now.getStatus());
        assertTrue(now.getProblem().contains("changed since"), now.getProblem());
    }

    @Test
    void aRemovalIsCheckedByTheReasonerBeforeAccept() {
        OWLNamedIndividual x = factory.getOWLNamedIndividual(MiniPizza.iri("x"));
        pizza.getOWLOntologyManager().addAxiom(pizza, factory.getOWLClassAssertionAxiom(
                factory.getOWLClass(MiniPizza.iri("VegetarianTopping")), x));
        OWLAxiom meat = factory.getOWLClassAssertionAxiom(
                factory.getOWLClass(MiniPizza.iri("MeatTopping")), x);
        pizza.getOWLOntologyManager().addAxiom(pizza, meat);
        session.setReasoner(Reasoners.Choice.HERMIT.newFactory(), "HermiT");

        answerWith(block("action: remove-axiom\naxiom: " + AssistantRendering.render(pizza, meat)));

        assertEquals(1, heard.checks.size());
        assertTrue(heard.checks.get(0).isSolved(), heard.checks.get(0).describe());
        assertTrue(heard.checks.get(0).describe().contains("HermiT"),
                heard.checks.get(0).describe());
        assertTrue(applied.isEmpty(), "checking applies nothing");
    }

    /**
     * Asked by the person (1.151.0): after the repair was accepted, the chip still told the model
     * the ontology was inconsistent. Accepting a change asks the reasoner about the problem at
     * once, and the chip goes when the problem has.
     */
    @Test
    void acceptingARepairAsksTheReasonerAboutTheProblemAtOnce() {
        org.semanticweb.owlapi.reasoner.OWLReasonerFactory hermit =
                Reasoners.Choice.HERMIT.newFactory();
        session.setReasoner(hermit, "HermiT");
        String removal = removalOfAClash();
        session.addContext(de.fizkarlsruhe.ise.ontoboard.assistant.context.Problems
                .inconsistency(pizza, de.fizkarlsruhe.ise.ontoboard.assistant.context.Problems
                        .diagnose(pizza, hermit), "HermiT"));
        Proposal proposal = answerWith(removal);

        session.accept(proposal);

        for (de.fizkarlsruhe.ise.ontoboard.assistant.context.ContextItem item
                : session.context()) {
            assertFalse(item.getKind()
                    == de.fizkarlsruhe.ise.ontoboard.assistant.context.ContextItem.Kind.PROBLEM,
                    session.context().toString());
        }
        assertTrue(heard.notices.toString().contains("HermiT finds no such problem now"),
                heard.notices.toString());
        assertEquals(1, client.calls, "nothing more was sent");

        // Another change to the logic before the next question: what the reasoner found may no
        // longer hold, so it is not said.
        pizza.getOWLOntologyManager().addAxiom(pizza, factory.getOWLSubClassOfAxiom(
                factory.getOWLClass(MiniPizza.iri("Gone")),
                factory.getOWLClass(MiniPizza.iri("VegetarianTopping"))));
        session.ontologyChanged();
        answerWith("Fine.");
        assertFalse(client.asked.getSystem().contains("asked again after the ontology changed"),
                client.asked.getSystem());
    }

    private String removalOfAClash() {
        OWLNamedIndividual x = factory.getOWLNamedIndividual(MiniPizza.iri("x"));
        pizza.getOWLOntologyManager().addAxiom(pizza, factory.getOWLClassAssertionAxiom(
                factory.getOWLClass(MiniPizza.iri("VegetarianTopping")), x));
        OWLAxiom meat = factory.getOWLClassAssertionAxiom(
                factory.getOWLClass(MiniPizza.iri("MeatTopping")), x);
        pizza.getOWLOntologyManager().addAxiom(pizza, meat);
        return block("action: remove-axiom\naxiom: " + AssistantRendering.render(pizza, meat));
    }

    /**
     * Review I4 (1.137.0): checks queued on the model's executor, so the next question waited
     * behind a long classification. They have an executor of their own now.
     */
    @Test
    void checksRunOnTheirOwnExecutor() {
        List<Runnable> queued = new ArrayList<Runnable>();
        session.setCheckExecutor(queued::add);
        session.setReasoner(Reasoners.Choice.HERMIT.newFactory(), "HermiT");

        answerWith(removalOfAClash());

        assertTrue(heard.checks.isEmpty(), "the model's executor did not run the check");
        assertEquals(1, queued.size());
        queued.remove(0).run();
        assertEquals(1, heard.checks.size());
        assertTrue(heard.checks.get(0).isSolved(), heard.checks.get(0).describe());
    }

    @Test
    void stopSkipsChecksNotYetStarted() {
        List<Runnable> queued = new ArrayList<Runnable>();
        session.setCheckExecutor(queued::add);
        session.setReasoner(Reasoners.Choice.HERMIT.newFactory(), "HermiT");
        answerWith(removalOfAClash());

        session.stop();
        queued.remove(0).run();

        assertEquals(1, heard.checks.size());
        assertTrue(String.valueOf(heard.checks.get(0).getError()).contains("Stopped"),
                String.valueOf(heard.checks.get(0).getError()));
    }

    /**
     * Review R5 (1.138.0): accepting the label made the same answer's definition card invalid,
     * because Accept looked the term up by its old name again.
     */
    @Test
    void acceptingALabelLeavesTheSameAnswersDefinitionCardGood() {
        answerWith(block("action: set\nsubject: vegetarian pizza\nproperty: label\n"
                + "language: en\nvalue: veggie pizza") + block(DEFINITION));
        List<Proposal> cards = session.turns().get(0).getProposals();

        session.accept(cards.get(0));
        session.accept(cards.get(1));

        assertEquals(2, applied.size());
        assertEquals(Proposal.Status.ACCEPTED,
                session.turns().get(0).getProposals().get(1).getStatus());
    }

    /**
     * Review R4: two cards both struck the one untagged label; accepting the English one took it
     * away, and the German one, which would now only add, was refused as "changed".
     */
    @Test
    void aCardWhoseStruckValueIsAlreadyGoneMayStillAdd() {
        pizza.getOWLOntologyManager().addAxiom(pizza, factory.getOWLAnnotationAssertionAxiom(
                factory.getRDFSLabel(), MiniPizza.iri("VegetarianTopping"),
                factory.getOWLLiteral("veg topping")));
        answerWith(block("action: set\nsubject: veg topping\nproperty: label\nlanguage: en\n"
                + "value: vegetarian topping") + block("action: set\nsubject: veg topping\n"
                + "property: label\nlanguage: de\nvalue: vegetarisches Topping"));
        List<Proposal> cards = session.turns().get(0).getProposals();

        session.accept(cards.get(0));
        session.accept(cards.get(1));

        assertEquals(2, applied.size(), session.turns().get(0).getProposals().toString());
    }

    /** Review R2 (1.138.0): Stop interrupts the reasoning under way, not only the queue. */
    @Test
    void stopInterruptsACheckUnderWay() throws Exception {
        java.util.concurrent.CountDownLatch started = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.ExecutorService thread =
                java.util.concurrent.Executors.newSingleThreadExecutor();
        session.setCheckExecutor(thread);
        session.setReasoner(de.fizkarlsruhe.ise.ontoboard.assistant.proposals
                .ProposalValidatorTestAccess.endless(started), "Endless");
        answerWith(removalOfAClash());
        assertTrue(started.await(10, java.util.concurrent.TimeUnit.SECONDS), "it started");

        session.stop();
        thread.shutdown();

        assertTrue(thread.awaitTermination(10, java.util.concurrent.TimeUnit.SECONDS),
                "the check ended");
        assertEquals(1, heard.checks.size());
        assertTrue(String.valueOf(heard.checks.get(0).getError()).contains("Stopped"),
                String.valueOf(heard.checks.get(0).getError()));
    }

    /** 1.139.0: "∃ made explicit" - an added axiom is one change, naming the model. */
    @Test
    void acceptingAnAddedAxiomAddsItWithProvenance() {
        Proposal proposal = answerWith(block("action: add-axiom\n"
                + "axiom: 'vegetarian pizza' SubClassOf hasTopping some 'cheese topping'"));

        session.accept(proposal);

        assertEquals(1, applied.size());
        OWLAxiom added = applied.get(0).get(0).getAxiom();
        assertTrue(pizza.containsAxiomIgnoreAnnotations(added));
        assertEquals("OntoBoard assistant (ollama qwen2.5:7b)", added.getAnnotations().iterator()
                .next().getValue().asLiteral().get().getLiteral());
    }

    @Test
    void aReplacementWhoseOldAxiomIsGoneIsNotApplied() {
        OWLAxiom old = factory.getOWLSubClassOfAxiom(
                factory.getOWLClass(MiniPizza.iri("CheeseTopping")),
                factory.getOWLClass(MiniPizza.iri("VegetarianTopping")));
        Proposal proposal = answerWith(block("action: replace-axiom\naxiom: "
                + AssistantRendering.render(pizza, old)
                + "\nwith: 'cheese topping' SubClassOf PizzaTopping"));
        pizza.getOWLOntologyManager().removeAxiom(pizza, old);

        session.accept(proposal);

        assertTrue(applied.isEmpty());
        assertEquals(Proposal.Status.INVALID,
                session.turns().get(0).getProposals().get(0).getStatus());
    }

    @Test
    void rejectingMarksItRejectedAndAppliesNothing() {
        Proposal proposal = answerWith(block(DEFINITION));

        session.reject(proposal);
        session.accept(proposal);

        assertTrue(applied.isEmpty());
        assertEquals(Proposal.Status.REJECTED,
                session.turns().get(0).getProposals().get(0).getStatus());
    }

    /**
     * Review 1.139.0 I2: Accept read an axiom card's text again by name, so renaming 'cheese
     * topping' in the same answer made its add and replace cards "not in this ontology".
     */
    @Test
    void acceptingALabelLeavesAxiomCardsOffered() {
        answerWith(block("action: set\nsubject: cheese topping\nproperty: label\n"
                + "language: en\nvalue: cheese")
                + block("action: add-axiom\naxiom: Margherita SubClassOf hasTopping only"
                        + " 'cheese topping'")
                + block("action: replace-axiom\naxiom: 'cheese topping' SubClassOf"
                        + " VegetarianTopping\nwith: 'cheese topping' SubClassOf PizzaTopping"));
        List<Proposal> cards = session.turns().get(0).getProposals();
        for (Proposal card : cards) {
            assertEquals(Proposal.Status.OFFERED, card.getStatus(), card.getProblem());
        }

        session.accept(cards.get(0));
        session.accept(cards.get(1));
        session.accept(cards.get(2));

        List<Proposal> after = session.turns().get(0).getProposals();
        assertEquals(Proposal.Status.ACCEPTED, after.get(1).getStatus(), after.get(1).getProblem());
        assertEquals(Proposal.Status.ACCEPTED, after.get(2).getStatus(), after.get(2).getProblem());
        assertEquals(3, applied.size());
    }

    /** Review 1.139.0 I3: Revise on an axiom card sent "for null null". */
    @Test
    void reviseAnAxiomCardNamesTheAxiom() {
        Proposal added = answerWith(block("action: add-axiom\naxiom: Margherita SubClassOf"
                + " hasTopping only 'cheese topping'"));
        client.deltas = Arrays.asList("ok");
        session.revise(added, "use some");
        Proposal replaced = answerWith(block("action: replace-axiom\naxiom: 'cheese topping'"
                + " SubClassOf VegetarianTopping\nwith: 'cheese topping' SubClassOf PizzaTopping"));
        client.deltas = Arrays.asList("ok");
        session.revise(replaced, "keep it vegetarian");

        List<Turn> turns = session.turns();
        assertEquals("Revise your proposal for adding Margherita SubClassOf hasTopping only"
                + " 'cheese topping': use some", turns.get(1).getMessage());
        assertEquals("Revise your proposal for replacing 'cheese topping' SubClassOf"
                + " VegetarianTopping with 'cheese topping' SubClassOf PizzaTopping: keep it"
                + " vegetarian", turns.get(3).getMessage());
    }

    /** C1 (1.158.0): Revise on a new class's card says which class, as the card does. */
    @Test
    void reviseANewClassCardNamesTheClass() {
        Proposal added = answerWith(block("action: add-class\nsubject: thin base\nparent: Pizza"));
        client.deltas = Arrays.asList("ok");

        session.revise(added, "call it thin crust");

        assertEquals("Revise your proposal for adding the class thin base, under Pizza: call it"
                + " thin crust", session.turns().get(1).getMessage());
    }

    // ------------------------------------------------- C1: a new term accepted (N8, items 4-5)

    private static final String THIN_BASE = "action: add-class\nsubject: thin base\nparent: Pizza";
    private static final String USES_IT = "action: add-axiom\naxiom: 'thin base' SubClassOf"
            + " hasTopping some CheeseTopping";

    private String lastNotice() {
        return heard.notices.isEmpty() ? null : heard.notices.get(heard.notices.size() - 1);
    }

    /**
     * C1 (1.158.0): Accept mints the new class as the board would and writes it under that IRI;
     * the answer's other cards hold the minted term from then on, so the axiom that used it fits.
     */
    @Test
    void acceptingANewClassMintsItAndTheAnswersOtherCardsFollow() {
        session.setTermMinting(TermMinting.fromNames());
        answerWith(block(THIN_BASE) + block(USES_IT));
        assertEquals(Proposal.Status.OFFERED, heard.offered.get(1).getStatus(),
                heard.offered.get(1).getProblem());

        session.accept(heard.offered.get(0));

        IRI minted = MiniPizza.iri("ThinBase");
        assertEquals(1, applied.size());
        for (OWLOntologyChange change : applied.get(0)) {
            assertFalse(change.isAxiomChange() && ProposedTerms.usedIn(change.getAxiom()),
                    change + " still names the provisional term");
        }
        assertTrue(pizza.containsAxiomIgnoreAnnotations(factory.getOWLSubClassOfAxiom(
                factory.getOWLClass(minted), factory.getOWLClass(MiniPizza.iri("Pizza")))));
        List<Proposal> cards = session.turns().get(0).getProposals();
        assertEquals(Proposal.Status.ACCEPTED, cards.get(0).getStatus());
        assertEquals(minted, cards.get(0).getSubjectIri(), "the record names the minted term");
        assertEquals(Proposal.Status.OFFERED, cards.get(1).getStatus(), cards.get(1).getProblem());
        assertFalse(ProposedTerms.usedIn(cards.get(1).getNewAxiom()),
                "the axiom holds the minted term: " + cards.get(1).getNewAxiom());

        session.accept(cards.get(1));

        assertEquals(2, applied.size());
        assertTrue(pizza.containsAxiomIgnoreAnnotations(factory.getOWLSubClassOfAxiom(
                factory.getOWLClass(minted), factory.getOWLObjectSomeValuesFrom(
                        factory.getOWLObjectProperty(MiniPizza.iri("hasTopping")),
                        factory.getOWLClass(MiniPizza.iri("CheeseTopping"))))));
        assertEquals(Proposal.Status.ACCEPTED,
                session.turns().get(0).getProposals().get(1).getStatus());
    }

    /**
     * C1: a change using a new class - an axiom, or a class under it - waits for it, and says
     * which card to accept first.
     */
    @Test
    void aCardNeedingANewClassNamesTheCardToAcceptFirst() {
        session.setTermMinting(TermMinting.fromNames());
        answerWith(block(THIN_BASE) + block(USES_IT)
                + block("action: add-class\nsubject: thin crust base\nparent: thin base"));
        assertEquals(Proposal.Status.OFFERED, heard.offered.get(2).getStatus(),
                heard.offered.get(2).getProblem());

        session.accept(heard.offered.get(1));
        session.accept(heard.offered.get(2));

        assertTrue(applied.isEmpty(), "nothing is applied before the class exists");
        List<Proposal> cards = session.turns().get(0).getProposals();
        assertEquals(Proposal.Status.OFFERED, cards.get(1).getStatus(),
                "it can be accepted once the class is");
        assertEquals(Proposal.Status.OFFERED, cards.get(2).getStatus());
        String first = "Accept \"Add the class thin base, under Pizza\" first: this change needs"
                + " it.";
        assertEquals(Arrays.asList(first, first),
                heard.notices.subList(Math.max(0, heard.notices.size() - 2), heard.notices.size()));
    }

    /** C1: rejecting a new class leaves what needs it nothing to apply, and says why. */
    @Test
    void rejectingANewClassMakesWhatNeedsItCannotBeApplied() {
        session.setTermMinting(TermMinting.fromNames());
        answerWith(block(THIN_BASE) + block(USES_IT)
                + block("action: set\nsubject: thin base\nproperty: definition\nvalue: A base"
                        + " rolled thin.")
                + block("action: add-class\nsubject: thin crust base\nparent: thin base")
                + block("action: add-axiom\naxiom: 'thin crust base' DisjointWith Country"));
        for (Proposal offered : heard.offered) {
            assertEquals(Proposal.Status.OFFERED, offered.getStatus(), offered.getProblem());
        }

        session.reject(heard.offered.get(0));

        List<Proposal> cards = session.turns().get(0).getProposals();
        assertEquals(Proposal.Status.REJECTED, cards.get(0).getStatus());
        for (int i = 1; i < 4; i++) {
            assertEquals(Proposal.Status.INVALID, cards.get(i).getStatus(), cards.get(i).toString());
            assertEquals("It needs 'thin base', which was rejected.", cards.get(i).getProblem());
        }
        assertEquals(Proposal.Status.INVALID, cards.get(4).getStatus(),
                "what needs a class that needs it needs it too");
        assertEquals("It needs 'thin crust base', which this answer adds in a block that cannot be"
                + " applied.", cards.get(4).getProblem());
        session.accept(cards.get(1));
        assertTrue(applied.isEmpty());
    }

    /** C1: a new class sent back to be revised will not be made from this card either. */
    @Test
    void revisingANewClassMakesWhatNeedsItCannotBeApplied() {
        answerWith(block(THIN_BASE) + block(USES_IT));
        client.deltas = Arrays.asList("ok");

        assertTrue(session.revise(heard.offered.get(0), "call it thin crust"));

        Proposal axiom = session.turns().get(0).getProposals().get(1);
        assertEquals(Proposal.Status.INVALID, axiom.getStatus());
        assertEquals("It needs 'thin base', which was sent back for revision.",
                axiom.getProblem());
    }

    /**
     * N11 (1.158.0): a new class renamed before anything is written is made under the new name,
     * and so is what uses it; the record keeps what the answer called it however often it was
     * renamed, and renamed back, nothing was edited.
     */
    @Test
    void aNewClassRenamedBeforeAcceptingIsMadeUnderTheNewName() {
        session.setTermMinting(TermMinting.fromNames());
        answerWith(block(THIN_BASE) + block(USES_IT));
        Proposal thin = heard.offered.get(0);

        assertNull(session.rename(thin, "crust"));
        assertNull(session.rename(thin, "thin crust"));
        Proposal renamed = session.turns().get(0).getProposals().get(0);
        assertEquals("thin crust", renamed.getSubject());
        assertEquals("renamed from 'thin base'", renamed.getEdited());
        assertEquals(Proposal.Status.OFFERED, renamed.getStatus());
        assertTrue(applied.isEmpty(), "nothing is written");
        assertEquals(4, heard.changed.size(), "each rename: the card, and the change using it");
        assertNull(session.rename(thin, "thin base"));
        assertNull(session.turns().get(0).getProposals().get(0).getEdited(),
                "renamed back: nothing edited");
        assertNull(session.rename(thin, "Crisp"));

        assertNull(session.acceptAll(session.turns().get(0)));

        IRI minted = MiniPizza.iri("Crisp");
        assertTrue(pizza.containsAxiomIgnoreAnnotations(factory.getOWLSubClassOfAxiom(
                factory.getOWLClass(minted), factory.getOWLClass(MiniPizza.iri("Pizza")))));
        assertTrue(pizza.containsAxiomIgnoreAnnotations(factory.getOWLAnnotationAssertionAxiom(
                factory.getRDFSLabel(), minted, factory.getOWLLiteral("Crisp", "en"))));
        assertTrue(pizza.containsAxiomIgnoreAnnotations(factory.getOWLSubClassOfAxiom(
                factory.getOWLClass(minted), factory.getOWLObjectSomeValuesFrom(
                        factory.getOWLObjectProperty(MiniPizza.iri("hasTopping")),
                        factory.getOWLClass(MiniPizza.iri("CheeseTopping"))))));
        assertEquals("renamed from 'thin base'",
                session.turns().get(0).getProposals().get(0).getEdited());
    }

    /**
     * N11: a name in use - a term of the ontology's, or another new term of the answer - no name,
     * a change that adds no term, or one already decided: nothing is renamed, and why not is said.
     */
    @Test
    void aNewClassIsNotRenamedToANameInUseNorOnceDecided() {
        answerWith(block(THIN_BASE)
                + block("action: add-class\nsubject: crispy base\nparent: Pizza")
                + block(USES_IT));
        List<Proposal> before = new ArrayList<Proposal>(session.turns().get(0).getProposals());
        Proposal thin = before.get(0);

        String taken = session.rename(thin, "cheese topping");
        assertNotNull(taken);
        assertTrue(taken.startsWith("'cheese topping' already names"), taken);
        assertEquals("This answer adds 'crispy base' already.",
                session.rename(thin, " Crispy  Base "));
        assertEquals("A new name is needed.", session.rename(thin, "  "));
        assertEquals("Only a new class or relation can be renamed.",
                session.rename(before.get(2), "crust"));
        assertEquals(before, new ArrayList<Proposal>(session.turns().get(0).getProposals()),
                "nothing changed");
        assertTrue(heard.changed.isEmpty());

        session.reject(before.get(1));
        assertEquals("Only an open change can be renamed: this one was rejected.",
                session.rename(before.get(1), "deep base"));
        assertTrue(applied.isEmpty());
    }

    /**
     * N11 (review): a new term sent back for revision is not made from this answer - the revised
     * one comes in the next - so its name is free for another new term of the answer.
     */
    @Test
    void aNameSentBackForRevisionIsFreeToRenameTo() {
        answerWith(block(THIN_BASE) + block("action: add-class\nsubject: crust\nparent: Pizza"));
        List<Proposal> cards = session.turns().get(0).getProposals();
        client.deltas = Arrays.asList("ok");
        assertTrue(session.revise(cards.get(1), "call it a rim"));
        assertEquals(Proposal.Status.REVISED,
                session.turns().get(0).getProposals().get(1).getStatus());

        assertNull(session.rename(cards.get(0), "crust"));
        assertEquals("crust", session.turns().get(0).getProposals().get(0).getSubject());
    }

    /**
     * N11 (review): a listener that fails when told of changes applied - a board that could not
     * keep their boxes - does not undo the Accept: the card says accepted, and a second Accept
     * writes nothing again.
     */
    @Test
    void aListenerThatFailsWhenChangesAreAppliedLeavesTheCardsAccepted() {
        session.addListener(new SessionListener() {
            @Override
            public void onApplied(Turn turn, List<Proposal> cards, Map<IRI, IRI> minted) {
                throw new IllegalStateException("the board could not keep the boxes");
            }
        });
        Proposal proposal = answerWith(block(DEFINITION));

        assertDoesNotThrow(() -> {
            session.accept(proposal);
        });

        assertEquals(1, applied.size());
        assertEquals(Proposal.Status.ACCEPTED,
                session.turns().get(0).getProposals().get(0).getStatus());
        session.accept(proposal);
        assertEquals(1, applied.size(), "accepted once");
    }

    /**
     * F8 (1.159.0, N6): a listener that throws when a card of Accept all is decided - a column or
     * a board with a bug - leaves every card of it accepted. The cards after the first stayed
     * open, and a second Accept all could write their changes again.
     */
    @Test
    void aListenerThatThrowsOnACardLeavesEveryCardOfAcceptAllAccepted() {
        session.setTermMinting(TermMinting.fromNames());
        answerWith(block(DEFINITION) + block(THIN_BASE) + block(USES_IT));
        Turn turn = session.turns().get(0);
        assertEquals(3, turn.getProposals().size(), turn.getProposals().toString());
        session.addListener(new SessionListener() {
            @Override
            public void onProposalChanged(Proposal proposal) {
                throw new IllegalStateException("the column could not show it");
            }
        });

        assertDoesNotThrow(() -> {
            assertNull(session.acceptAll(turn), "applied");
        });

        assertEquals(1, applied.size(), "one list of changes");
        for (Proposal card : session.turns().get(0).getProposals()) {
            assertEquals(Proposal.Status.ACCEPTED, card.getStatus(), card.describe());
        }
        session.acceptAll(session.turns().get(0));
        assertEquals(1, applied.size(), "a second Accept all writes nothing");
    }

    /**
     * N11 (review): the reasoner's verdict names a new class as its card does now - renamed while
     * the check ran, or after it - not by the name the answer gave it, nor by the identifier it
     * has until it is made.
     */
    @Test
    void theReasonerNamesANewTermAsItsCardDoesNow() {
        List<Runnable> queued = new ArrayList<Runnable>();
        session.setCheckExecutor(queued::add);
        session.setReasoner(Reasoners.Choice.HERMIT.newFactory(), "HermiT");
        session.setTermMinting(TermMinting.fromNames());
        List<ProposalCheck.Check> together = new ArrayList<ProposalCheck.Check>();
        session.addListener(new SessionListener() {
            @Override
            public void onTogetherChecked(Turn turn, ProposalCheck.Check check) {
                together.add(check);
            }
        });
        answerWith(block(THIN_BASE) + block("action: add-axiom\naxiom: 'thin base' SubClassOf"
                + " (hasTopping some MeatTopping) and (hasTopping only VegetarianTopping)"));
        Turn turn = session.turns().get(0);
        Proposal thin = turn.getProposals().get(0);
        Proposal clash = turn.getProposals().get(1);
        assertEquals(Proposal.Status.OFFERED, clash.getStatus(),
                String.valueOf(clash.getProblem()));

        assertNull(session.rename(thin, "crust"));
        for (Runnable check : new ArrayList<Runnable>(queued)) {
            check.run();
        }

        String alone = "HermiT, on a copy with this change: crust becomes unsatisfiable.";
        String both = "HermiT, on a copy with these 2 changes: crust becomes unsatisfiable.";
        assertEquals(alone, session.checkOf(clash).describe());
        assertEquals(alone, heard.checks.get(heard.checks.size() - 1).describe());
        assertEquals(both, turn.getTogetherCheck().describe());
        assertEquals(both, together.get(together.size() - 1).describe());

        assertNull(session.rename(thin, "pan base"));

        assertEquals(alone.replace("crust", "pan base"), session.checkOf(clash).describe());
        assertEquals(alone.replace("crust", "pan base"),
                heard.checks.get(heard.checks.size() - 1).describe(), "told again");
        assertEquals(both.replace("crust", "pan base"), turn.getTogetherCheck().describe());
        assertEquals(both.replace("crust", "pan base"),
                together.get(together.size() - 1).describe(), "told again");
    }

    /** C1: with no identifier to give - no ID range - nothing is written, and the card stays. */
    @Test
    void nothingIsAppliedWhenNoIdentifierCanBeMinted() {
        final List<String> asked = new ArrayList<String>();
        session.setTermMinting(new TermMinting() {
            @Override
            public List<IRI> mint(OWLOntology ontology, List<String> names,
                    List<EntityType<?>> types) {
                // As the board's "No identifiers for you yet", once it has said why.
                asked.addAll(names);
                return null;
            }

            @Override
            public List<OWLOntologyChange> stamp(OWLOntology ontology, IRI iri) {
                return new ArrayList<OWLOntologyChange>();
            }
        });
        Proposal added = answerWith(block(THIN_BASE));

        session.accept(added);

        assertEquals(Arrays.asList("thin base"), asked);
        assertTrue(applied.isEmpty());
        assertEquals(Proposal.Status.OFFERED,
                session.turns().get(0).getProposals().get(0).getStatus(),
                "it can be accepted again once there is a range");
        assertEquals("No identifier could be minted for thin base, so nothing was applied.",
                lastNotice());
    }

    /** C1: a name taken since the answer came - on the board, say - is not given twice. */
    @Test
    void aNewClassWhoseNameWasTakenSinceCannotBeApplied() {
        session.setTermMinting(TermMinting.fromNames());
        Proposal added = answerWith(block(THIN_BASE));
        IRI made = MiniPizza.iri("PizzaBase");
        pizza.getOWLOntologyManager().addAxiom(pizza,
                factory.getOWLDeclarationAxiom(factory.getOWLClass(made)));
        pizza.getOWLOntologyManager().addAxiom(pizza, factory.getOWLAnnotationAssertionAxiom(
                factory.getRDFSLabel(), made, factory.getOWLLiteral("thin base", "en")));

        session.accept(added);

        assertTrue(applied.isEmpty());
        Proposal now = session.turns().get(0).getProposals().get(0);
        assertEquals(Proposal.Status.INVALID, now.getStatus());
        assertTrue(now.getProblem().startsWith("'thin base' already names thin base"),
                now.getProblem());
    }

    /**
     * C1: a name whose identifier a term has already - ThinBase, labelled "slim base" - is not
     * made into another label on that term.
     */
    @Test
    void aNewClassWhoseIdentifierATermHasCannotBeApplied() {
        session.setTermMinting(TermMinting.fromNames());
        IRI existing = MiniPizza.iri("ThinBase");
        pizza.getOWLOntologyManager().addAxiom(pizza,
                factory.getOWLDeclarationAxiom(factory.getOWLClass(existing)));
        pizza.getOWLOntologyManager().addAxiom(pizza, factory.getOWLAnnotationAssertionAxiom(
                factory.getRDFSLabel(), existing, factory.getOWLLiteral("slim base", "en")));
        Proposal added = answerWith(block(THIN_BASE));
        assertEquals(Proposal.Status.OFFERED, added.getStatus(), added.getProblem());

        session.accept(added);

        assertTrue(applied.isEmpty());
        Proposal now = session.turns().get(0).getProposals().get(0);
        assertEquals(Proposal.Status.INVALID, now.getStatus());
        assertEquals("Its identifier would be <http://example.org/mini-pizza#ThinBase>, which a"
                + " term of this ontology has already: Revise can ask for another name.",
                now.getProblem());
    }

    /** C1: a view that cannot make terms - none was given - writes nothing, and says so. */
    @Test
    void withoutMintingANewClassIsNotApplied() {
        Proposal added = answerWith(block(THIN_BASE));

        session.accept(added);

        assertTrue(applied.isEmpty());
        assertEquals(Proposal.Status.OFFERED,
                session.turns().get(0).getProposals().get(0).getStatus());
        assertEquals("This view cannot make new terms; nothing was applied.", lastNotice());
    }

    @Test
    void reviseSendsTheFixedWordingAndMarksItRevised() {
        Proposal proposal = answerWith(block(DEFINITION));
        client.deltas = Arrays.asList("ok");

        session.revise(proposal, "mention the base");

        assertEquals("Revise your proposal for vegetarian pizza definition: mention the base",
                session.turns().get(1).getMessage());
        assertEquals(Proposal.Status.REVISED,
                session.turns().get(0).getProposals().get(0).getStatus());
    }

    /** Review (1.137.0): Revise while an answer was coming cleared the field and sent nothing. */
    /** 1.141.0: a sentence that cannot be sent while busy adds no chips either. */
    @Test
    void writeAsOwlWhileBusyAddsNothing() {
        List<Runnable> queue = new ArrayList<Runnable>();
        AssistantSession busy = new AssistantSession(new OntologyAccess() {
            @Override
            public OWLOntology ontology() {
                return pizza;
            }

            @Override
            public IRI selected() {
                return selected;
            }

            @Override
            public File ontologyFile() {
                return null;
            }
        }, queue::add, INLINE);
        busy.setClientFactory((connection, key) -> client);
        busy.setConnection(Connection.of("Ollama", ConnectionKind.OLLAMA).withModel("m"), "");
        busy.send("first");

        busy.writeAsOwl("Every vegetarian pizza hasTopping at least one cheese topping.");

        assertEquals(1, busy.context().size(), busy.context().toString());
        assertEquals(1, busy.turns().size());
    }

    @Test
    void reviseWhileBusyIsNotSentAndTheCardStaysOpen() {
        Proposal proposal = answerWith(block(DEFINITION));
        List<Runnable> queue = new ArrayList<Runnable>();
        AssistantSession busy = new AssistantSession(new OntologyAccess() {
            @Override
            public OWLOntology ontology() {
                return pizza;
            }

            @Override
            public IRI selected() {
                return selected;
            }

            @Override
            public File ontologyFile() {
                return null;
            }
        }, queue::add, INLINE);
        busy.setClientFactory((connection, key) -> client);
        busy.setConnection(Connection.of("Ollama", ConnectionKind.OLLAMA).withModel("m"), "");
        busy.send("first");
        queue.remove(0).run();
        Proposal card = busy.turns().get(0).getProposals().get(0);
        busy.send("second");

        boolean sent = busy.revise(card, "shorter");

        assertFalse(sent);
        assertEquals(Proposal.Status.OFFERED, busy.turns().get(0).getProposals().get(0)
                .getStatus());
        assertTrue(session.revise(proposal, "shorter"), "not busy: sent");
    }

    @Test
    void suggestADefinitionAsksForTheGenusFromTheAssertedParent() {
        client.deltas = Arrays.asList("ok");

        session.suggestDefinition();

        String asked = session.turns().get(0).getMessage();
        assertTrue(asked.contains("vegetarian pizza"), asked);
        assertTrue(asked.contains("Pizza"), asked);
        assertTrue(asked.contains("ontoboard-proposal"), asked);
    }

    /** Review I2: the header said "Suggest" (it reads imports) while the request said "Write". */
    @Test
    void suggestADefinitionSeesAnImportedDefinition() {
        final OWLOntology edit = de.fizkarlsruhe.ise.ontoboard.assistant.proposals
                .ProposalValidatorTestAccess.importing(pizza);
        AssistantSession onEdit = new AssistantSession(new OntologyAccess() {
            @Override
            public OWLOntology ontology() {
                return edit;
            }

            @Override
            public IRI selected() {
                return selected;
            }

            @Override
            public File ontologyFile() {
                return null;
            }
        }, INLINE, INLINE);
        onEdit.setClientFactory((connection, key) -> client);
        onEdit.setConnection(Connection.of("Ollama", ConnectionKind.OLLAMA).withModel("m"), "");
        client.deltas = Arrays.asList("ok");

        onEdit.suggestDefinition();

        assertTrue(onEdit.turns().get(0).getMessage().startsWith("Suggest a better definition"),
                onEdit.turns().get(0).getMessage());
    }

    @Test
    void suggestADefinitionWithNothingSelectedSaysSo() {
        selected = null;

        session.suggestDefinition();

        assertTrue(session.turns().isEmpty());
        assertFalse(heard.notices.isEmpty());
    }

    // ------------------------------------- N9: an answer's changes accepted together, one Undo

    /** Three classes, a relation and a definition: one answer, five cards. */
    private static final String BASES = block("action: add-class\nsubject: pizza base")
            + block("action: add-class\nsubject: thin base\nparent: pizza base")
            + block("action: add-class\nsubject: deep pan base\nparent: pizza base")
            + block("action: add-relation\nsubject: has base")
            + block("action: set\nsubject: thin base\nproperty: definition\n"
                    + "value: A pizza base rolled thin.");

    /** The term the ontology labels so; null when none is. */
    private IRI labelled(String label) {
        for (org.semanticweb.owlapi.model.OWLAnnotationAssertionAxiom assertion : pizza.getAxioms(
                org.semanticweb.owlapi.model.AxiomType.ANNOTATION_ASSERTION)) {
            if (assertion.getProperty().isLabel() && assertion.getSubject() instanceof IRI
                    && assertion.getValue().asLiteral().isPresent()
                    && assertion.getValue().asLiteral().get().getLiteral().equals(label)) {
                return (IRI) assertion.getSubject();
            }
        }
        return null;
    }

    /**
     * N9 (1.158.0): Accept all on an answer's open cards hands the applier one list - one
     * applyChanges, so one Edit > Undo - and Protégé's own history, undoing it, leaves the
     * ontology as it was.
     */
    @Test
    void acceptAllAppliesOneListAndOneUndoTakesItAllBack() {
        session.setTermMinting(TermMinting.fromNames());
        org.semanticweb.owlapi.model.OWLOntologyManager manager = pizza.getOWLOntologyManager();
        // As Protégé keeps its history: what the manager applied, one entry for each call.
        org.protege.editor.owl.model.history.HistoryManagerImpl history =
                new org.protege.editor.owl.model.history.HistoryManagerImpl(manager);
        manager.addOntologyChangeListener(history::logChanges);
        java.util.Set<OWLAxiom> before = new java.util.HashSet<OWLAxiom>(pizza.getAxioms());
        answerWith(BASES);
        Turn turn = session.turns().get(0);
        for (Proposal card : turn.getProposals()) {
            assertEquals(Proposal.Status.OFFERED, card.getStatus(), card + ": " + card.getProblem());
        }

        assertEquals(null, session.conflicts(turn));
        assertEquals(null, session.acceptAll(turn));

        assertEquals(1, applied.size(), "one list, so one Undo");
        IRI base = labelled("pizza base");
        IRI thin = labelled("thin base");
        IRI deepPan = labelled("deep pan base");
        IRI hasBase = labelled("has base");
        assertTrue(base != null && thin != null && deepPan != null && hasBase != null,
                pizza.getAxioms().toString());
        assertTrue(pizza.containsAxiomIgnoreAnnotations(factory.getOWLSubClassOfAxiom(
                factory.getOWLClass(thin), factory.getOWLClass(base))));
        assertTrue(pizza.containsAxiomIgnoreAnnotations(factory.getOWLSubClassOfAxiom(
                factory.getOWLClass(deepPan), factory.getOWLClass(base))));
        assertTrue(pizza.containsObjectPropertyInSignature(hasBase));
        assertTrue(pizza.getAnnotationAssertionAxioms(thin).stream().anyMatch(assertion ->
                assertion.getProperty().getIRI().toString().endsWith("IAO_0000115")
                        && assertion.getValue().asLiteral().get().getLiteral()
                                .equals("A pizza base rolled thin.")),
                pizza.getAnnotationAssertionAxioms(thin).toString());
        long decided = turn.getProposals().get(0).getDecided();
        for (Proposal card : turn.getProposals()) {
            assertEquals(Proposal.Status.ACCEPTED, card.getStatus(), card.toString());
            assertEquals(5, card.getTogether(), card.toString());
            assertEquals(decided, card.getDecided(), "accepted at one moment: " + card);
            assertFalse(ProposedTerms.isProposed(card.getSubjectIri()), card.toString());
        }
        assertEquals(1, history.getLoggedChanges().size(), "one Undo");

        history.undo();

        assertEquals(before, new java.util.HashSet<OWLAxiom>(pizza.getAxioms()));
    }

    /**
     * N9: one card that no longer fits - its axiom gone since the answer - and Accept all applies
     * nothing: it says which card and why, and that card cannot be applied.
     */
    @Test
    void acceptAllAppliesNothingWhenOneNoLongerFits() {
        OWLAxiom margherita = factory.getOWLSubClassOfAxiom(
                factory.getOWLClass(MiniPizza.iri("Margherita")),
                factory.getOWLClass(MiniPizza.iri("NamedPizza")));
        answerWith(block(DEFINITION) + block("action: remove-axiom\naxiom: "
                + AssistantRendering.render(pizza, margherita)));
        Turn turn = session.turns().get(0);
        assertEquals(Proposal.Status.OFFERED, turn.getProposals().get(1).getStatus(),
                turn.getProposals().get(1).getProblem());
        pizza.getOWLOntologyManager().removeAxiom(pizza, margherita);

        String why = session.acceptAll(turn);

        assertTrue(applied.isEmpty());
        assertEquals("Nothing was applied: \"Remove an axiom\" no longer fits. The axiom is"
                + " already gone from the ontology.", why);
        assertEquals(Proposal.Status.OFFERED, turn.getProposals().get(0).getStatus());
        assertEquals(Proposal.Status.INVALID, turn.getProposals().get(1).getStatus());
        assertEquals("The axiom is already gone from the ontology.",
                turn.getProposals().get(1).getProblem());
    }

    /** N9: two settings of one definition cannot go in together; Accept all says so. */
    @Test
    void twoSettingsOfOneAnnotationCannotBeAcceptedTogether() {
        answerWith(block(DEFINITION) + block("action: set\nsubject: vegetarian pizza\n"
                + "property: definition\nvalue: A pizza without meat or fish."));
        Turn turn = session.turns().get(0);

        String conflict = session.conflicts(turn);

        assertEquals("Two of these set the definition of vegetarian pizza: reject one first.",
                conflict);
        assertEquals(conflict, session.acceptAll(turn));
        assertTrue(applied.isEmpty());
        for (Proposal card : turn.getProposals()) {
            assertEquals(Proposal.Status.OFFERED, card.getStatus(), card.toString());
        }
    }

    /**
     * The 1.158.0 review: a definition in no language and one in English were taken for two
     * values, and Accept all gave a term both. A value in no language says what one in any language
     * does, as a set reads it; values in two languages are translations, and go in together.
     */
    @Test
    void aValueInNoLanguageAndOneInEnglishCannotBeAcceptedTogether() {
        String cheese = "action: set\nsubject: cheese topping\nproperty: definition\n";
        answerWith(block(cheese + "value: A topping of cheese.")
                + block(cheese + "language: en\nvalue: A topping made of cheese."));
        Turn turn = session.turns().get(0);

        assertEquals("Two of these set the definition of cheese topping: reject one first.",
                session.conflicts(turn));
        assertEquals(session.conflicts(turn), session.acceptAll(turn));
        assertTrue(applied.isEmpty());

        answerWith(block(cheese + "language: en\nvalue: A topping made of cheese.")
                + block(cheese + "language: de\nvalue: Ein Belag aus K\u00e4se."));
        Turn translated = session.turns().get(1);
        assertEquals(null, session.conflicts(translated));
        assertEquals(null, session.acceptAll(translated));
        assertEquals(1, applied.size());
        assertEquals(2, pizza.getAnnotationAssertionAxioms(MiniPizza.iri("CheeseTopping")).stream()
                .filter(said -> said.getProperty().getIRI().toString().endsWith("IAO_0000115"))
                .count());
    }

    /**
     * N9: the reasoner checks the answer as a whole as well as each card - two axioms, each
     * harmless alone, leave Margherita without instances together.
     */
    @Test
    void theWholeAnswerIsCheckedTogetherAsWellAsEachCard() {
        session.setReasoner(Reasoners.Choice.HERMIT.newFactory(), "HermiT");
        List<ProposalCheck.Check> together = new ArrayList<ProposalCheck.Check>();
        session.addListener(new SessionListener() {
            @Override
            public void onTogetherChecked(Turn turn, ProposalCheck.Check check) {
                together.add(check);
            }
        });

        answerWith(block("action: add-axiom\naxiom: Margherita SubClassOf 'vegetarian pizza'")
                + block("action: add-axiom\naxiom: Margherita SubClassOf hasTopping some"
                        + " MeatTopping"));

        assertEquals(2, heard.checks.size());
        for (ProposalCheck.Check alone : heard.checks) {
            assertTrue(alone.isSafe(), alone.describe());
        }
        assertEquals(1, together.size());
        assertEquals(Arrays.asList("Margherita"), together.get(0).getNewlyUnsatisfiable());
        assertEquals("HermiT, on a copy with these 2 changes: Margherita becomes unsatisfiable.",
                together.get(0).describe());
        assertTrue(together.get(0) == session.turns().get(0).getTogetherCheck());
    }

    /**
     * N9: every card that no longer fits says so after one Accept all, not one per press - a new
     * class whose name a term took since, the change that uses that class, and a removal of an
     * axiom already gone - and nothing is applied.
     */
    @Test
    void acceptAllMarksEveryCardThatNoLongerFitsAtOnce() {
        session.setTermMinting(TermMinting.fromNames());
        OWLAxiom margherita = factory.getOWLSubClassOfAxiom(
                factory.getOWLClass(MiniPizza.iri("Margherita")),
                factory.getOWLClass(MiniPizza.iri("NamedPizza")));
        answerWith(block(THIN_BASE) + block(USES_IT)
                + block("action: remove-axiom\naxiom: " + AssistantRendering.render(pizza,
                        margherita))
                + block(DEFINITION));
        Turn turn = session.turns().get(0);
        for (Proposal card : turn.getProposals()) {
            assertEquals(Proposal.Status.OFFERED, card.getStatus(), card + ": " + card.getProblem());
        }
        // Since the answer: a class named thin base, and the axiom gone.
        IRI slim = MiniPizza.iri("SlimBase");
        pizza.getOWLOntologyManager().addAxiom(pizza,
                factory.getOWLDeclarationAxiom(factory.getOWLClass(slim)));
        pizza.getOWLOntologyManager().addAxiom(pizza, factory.getOWLAnnotationAssertionAxiom(
                factory.getRDFSLabel(), slim, factory.getOWLLiteral("thin base", "en")));
        pizza.getOWLOntologyManager().removeAxiom(pizza, margherita);

        String why = session.acceptAll(turn);

        assertTrue(applied.isEmpty());
        assertTrue(why.startsWith("Nothing was applied: \"Add the class thin base, under Pizza\""
                + " no longer fits. 'thin base' already names"), why);
        List<Proposal> cards = turn.getProposals();
        assertEquals(Proposal.Status.INVALID, cards.get(0).getStatus());
        assertEquals(Proposal.Status.INVALID, cards.get(1).getStatus());
        assertEquals("It needs 'thin base', which this answer adds in a block that cannot be"
                + " applied.", cards.get(1).getProblem());
        assertEquals(Proposal.Status.INVALID, cards.get(2).getStatus());
        assertEquals("The axiom is already gone from the ontology.", cards.get(2).getProblem());
        assertEquals(Proposal.Status.OFFERED, cards.get(3).getStatus());
    }

    /**
     * N9, found in Task 13: Accept all checks each identifier made from a name, as Accept does - one
     * a term has already is refused, and nothing is applied.
     */
    @Test
    void acceptAllRefusesAnIdentifierATermHasAlready() {
        session.setTermMinting(TermMinting.fromNames());
        IRI existing = MiniPizza.iri("ThinBase");
        pizza.getOWLOntologyManager().addAxiom(pizza,
                factory.getOWLDeclarationAxiom(factory.getOWLClass(existing)));
        pizza.getOWLOntologyManager().addAxiom(pizza, factory.getOWLAnnotationAssertionAxiom(
                factory.getRDFSLabel(), existing, factory.getOWLLiteral("slim base", "en")));
        answerWith(block(THIN_BASE) + block(DEFINITION));
        Turn turn = session.turns().get(0);

        String why = session.acceptAll(turn);

        assertTrue(applied.isEmpty());
        String taken = "Its identifier would be <http://example.org/mini-pizza#ThinBase>, which a"
                + " term of this ontology has already: Revise can ask for another name.";
        assertEquals("Nothing was applied: \"Add the class thin base, under Pizza\" cannot be"
                + " made. " + taken, why);
        assertEquals(Proposal.Status.INVALID, turn.getProposals().get(0).getStatus());
        assertEquals(taken, turn.getProposals().get(0).getProblem());
        assertEquals(Proposal.Status.OFFERED, turn.getProposals().get(1).getStatus());
    }

    /** N9: a removal and a replacement of the same axiom cannot be accepted together. */
    @Test
    void twoChangesTakingAwayOneAxiomCannotBeAcceptedTogether() {
        OWLAxiom margherita = factory.getOWLSubClassOfAxiom(
                factory.getOWLClass(MiniPizza.iri("Margherita")),
                factory.getOWLClass(MiniPizza.iri("NamedPizza")));
        String shown = AssistantRendering.render(pizza, margherita);
        answerWith(block("action: remove-axiom\naxiom: " + shown)
                + block("action: replace-axiom\naxiom: " + shown
                        + "\nwith: Margherita SubClassOf Pizza"));
        Turn turn = session.turns().get(0);
        for (Proposal card : turn.getProposals()) {
            assertEquals(Proposal.Status.OFFERED, card.getStatus(), card + ": " + card.getProblem());
        }

        assertEquals("Two of these take away the same axiom, " + shown + ": reject one first.",
                session.conflicts(turn));
        assertEquals(session.conflicts(turn), session.acceptAll(turn));
        assertTrue(applied.isEmpty());
    }

    private static final String TEST_CARD = "action: add-test\n"
            + "question: Every kind of vegetarian pizza has some topping\n"
            + "template: Every kind of <class> has some <property>\n"
            + "class: vegetarian pizza\nproperty: hasTopping";

    private static final String TEST_FILE =
            "src/sparql/every_kind_of_vegetarian_pizza_has_some_topping.rq";

    /** The project's files a test card writes, in memory. */
    private final java.util.Map<String, String> files =
            new java.util.LinkedHashMap<String, String>();

    private void writesTests() {
        session.setTestWriter(new TestWriter() {
            @Override
            public Written write(String question, String text) {
                String path = "src/sparql/" + de.fizkarlsruhe.ise.ontoboard.robot.QuestionTests
                        .fileNameFor(question);
                files.put(path, text);
                return new Written(path, "Saved as " + path + ".");
            }

            @Override
            public String textAt(String path) {
                return files.get(path);
            }

            @Override
            public void remove(String path) {
                files.remove(path);
            }
        });
    }

    /** An accepted test card writes its file, and changes nothing in the ontology (1.159.0, C4). */
    @Test
    void anAcceptedTestCardWritesItsFile() {
        writesTests();
        Proposal card = answerWith(block(TEST_CARD));
        session.accept(card);
        Proposal now = heard.changed.isEmpty() ? null : heard.changed.get(heard.changed.size() - 1);
        org.junit.jupiter.api.Assertions.assertAll(
                () -> assertTrue(files.containsKey(TEST_FILE), "written: " + files.keySet()),
                () -> assertTrue(String.valueOf(files.get(TEST_FILE)).startsWith(
                        "# Every kind of vegetarian pizza has some topping"), "its text"),
                () -> assertTrue(applied.isEmpty(), "no ontology change"),
                () -> assertEquals(Proposal.Status.ACCEPTED, now == null ? null : now.getStatus()));
    }

    /**
     * Its Undo removes the file only if it is as the card wrote it; changed since, it is left and
     * the card says why.
     */
    @Test
    void itsUndoRemovesOnlyAnUnchangedFile() {
        writesTests();
        Proposal card = answerWith(block(TEST_CARD));
        session.accept(card);
        files.put(TEST_FILE, files.get(TEST_FILE) + "# edited by hand\n");
        boolean changedOne = session.undoTest(card);
        boolean keptChanged = files.containsKey(TEST_FILE);
        String said = heard.notices.isEmpty() ? "" : heard.notices.get(heard.notices.size() - 1);
        files.put(TEST_FILE, files.get(TEST_FILE).replace("# edited by hand\n", ""));
        boolean unchanged = session.undoTest(card);
        org.junit.jupiter.api.Assertions.assertAll(
                () -> assertFalse(changedOne, "a changed file is not removed"),
                () -> assertTrue(keptChanged, "it is left"),
                () -> assertTrue(said.contains("changed"), "and said: " + said),
                () -> assertTrue(unchanged, "an unchanged one is"),
                () -> assertFalse(files.containsKey(TEST_FILE), "removed"));
    }

    /**
     * 1.160.0, M37: a test file an accepted card wrote that is not there now - moved or removed
     * outside the assistant - is listed for What next?'s chip.
     */
    @Test
    void aTestFileRemovedOutsideTheAssistantIsListedAsGone() {
        writesTests();
        Proposal card = answerWith(block(TEST_CARD));
        session.accept(card);
        List<String> there = session.testsGone();
        files.remove(TEST_FILE);

        assertEquals(java.util.Collections.emptyList(), there, "there while it is");
        assertEquals(java.util.Arrays.asList(TEST_FILE), session.testsGone());
    }

    /**
     * A file that was there before Accept, with the same test, is not the card's to remove: its
     * Undo leaves it and says so (1.160.0, M30).
     */
    @Test
    void undoLeavesATestFileThatWasThereBefore() {
        writesTests();
        Proposal card = answerWith(block(TEST_CARD));
        session.accept(card);
        String text = files.get(TEST_FILE);
        session.undoTest(card);
        files.put(TEST_FILE, text);
        session.accept(card);
        boolean removed = session.undoTest(card);
        String said = heard.notices.isEmpty() ? "" : heard.notices.get(heard.notices.size() - 1);
        Proposal now = heard.changed.isEmpty() ? null : heard.changed.get(heard.changed.size() - 1);
        org.junit.jupiter.api.Assertions.assertAll(
                () -> assertFalse(removed, "not removed"),
                () -> assertEquals(text, files.get(TEST_FILE), "it is left as it was"),
                () -> assertTrue(said.contains("there before"), "and said: " + said),
                () -> assertEquals(Proposal.Status.OFFERED, now == null ? null : now.getStatus(),
                        "the card is offered again"));
    }

    /**
     * Accept all applies the ontology's changes as one, and leaves the test card to be accepted
     * on its own: a file is not undone with Edit > Undo.
     */
    @Test
    void acceptAllAppliesTheOntologysChangesThenOffersTheTest() {
        writesTests();
        answerWith(block(DEFINITION) + block(TEST_CARD));
        Turn turn = session.turns().get(0);
        session.acceptAll(turn);
        Proposal test = null;
        for (Proposal proposal : turn.getProposals()) {
            if (proposal.getAction() == Proposal.Action.ADD_TEST) {
                test = proposal;
            }
        }
        Proposal card = test;
        String said = String.join(" | ", heard.notices);
        org.junit.jupiter.api.Assertions.assertAll(
                () -> assertEquals(1, applied.size(), "the definition, applied"),
                () -> assertTrue(files.isEmpty(), "no file written by Accept all"),
                () -> assertEquals(Proposal.Status.OFFERED, card == null ? null : card.getStatus()),
                () -> assertTrue(said.contains("test"), "the card says why: " + said));
    }

    /**
     * C3 (1.159.0): the candidates a turn sent are the terms its reuse cards may name: one found
     * is offered, any other refused; Accept all leaves a reuse card to its own Accept.
     */
    @Test
    void aReuseCardChoosesAmongTheCandidatesSent() {
        session.addContext(de.fizkarlsruhe.ise.ontoboard.assistant.context.ContextItem.candidates(
                Arrays.asList(new de.fizkarlsruhe.ise.ontoboard.assistant.reuse.ReuseCandidates
                        .Candidate("pizza topping", "http://example.org/kitchen#pizza_topping",
                        "Class", null, "https://example.org/kitchen.owl",
                        de.fizkarlsruhe.ise.ontoboard.assistant.reuse.ReuseCandidates.Where
                                .LOADED))));
        answerWith(block(DEFINITION) + block("action: reuse\n"
                + "term: http://example.org/kitchen#pizza_topping")
                + block("action: reuse\nterm: http://example.org/kitchen#cheese"));
        Turn turn = session.turns().get(0);
        List<Proposal> cards = new ArrayList<Proposal>(turn.getProposals());
        session.acceptAll(turn);
        List<Proposal> now = session.turns().get(0).getProposals();
        String said = String.join(" | ", heard.notices);
        org.junit.jupiter.api.Assertions.assertAll(
                () -> assertEquals(3, cards.size()),
                () -> assertEquals(Proposal.Status.OFFERED, cards.get(1).getStatus(),
                        String.valueOf(cards.get(1).getProblem())),
                () -> assertEquals(Proposal.Status.INVALID, cards.get(2).getStatus()),
                () -> assertEquals(1, applied.size(), "the definition, applied"),
                () -> assertEquals(Proposal.Status.OFFERED, now.get(1).getStatus(),
                        "the reuse card is left to its own Accept"),
                () -> assertTrue(said.contains("Import terms"), "the card says why: " + said));
    }

    /** A stand-in for Import terms: what it was opened with (1.159.0, C3). */
    private final List<String> opened = new ArrayList<String>();

    /** @param pressed whether the person presses Import in the form */
    private void importsWith(boolean pressed) {
        session.setImportRunner((candidate, method) -> {
            opened.add(candidate.getIri() + " " + method);
            return pressed;
        });
    }

    private static de.fizkarlsruhe.ise.ontoboard.assistant.context.ContextItem candidatesChip() {
        return de.fizkarlsruhe.ise.ontoboard.assistant.context.ContextItem.candidates(
                Arrays.asList(new de.fizkarlsruhe.ise.ontoboard.assistant.reuse.ReuseCandidates.Candidate(
                        "pizza topping", "http://example.org/kitchen#pizza_topping", "Class",
                        "A food put on a pizza base.", "https://example.org/kitchen.owl",
                        de.fizkarlsruhe.ise.ontoboard.assistant.reuse.ReuseCandidates.Where.LOADED),
                        new de.fizkarlsruhe.ise.ontoboard.assistant.reuse.ReuseCandidates
                                .Candidate("cheese topping",
                                "http://example.org/foods#cheese_topping", "Class", null,
                                "imports/foods_import.owl",
                                de.fizkarlsruhe.ise.ontoboard.assistant.reuse.ReuseCandidates
                                        .Where.IMPORTED)));
    }

    /**
     * C3 (1.159.0): accepting a reuse card opens Import terms with its term, source and method;
     * the card is accepted once Import is pressed there, and stays open while it is not.
     */
    @Test
    void acceptingAReuseCardOpensImportTerms() {
        importsWith(false);
        session.addContext(candidatesChip());
        Proposal card = answerWith(block("action: reuse\n"
                + "term: http://example.org/kitchen#pizza_topping\nmethod: MIREOT"));
        session.accept(card);
        Proposal closed = session.turns().get(0).getProposals().get(0);
        String saidClosed = lastNotice();
        importsWith(true);
        session.accept(closed);
        Proposal accepted = session.turns().get(0).getProposals().get(0);
        String said = lastNotice();
        org.junit.jupiter.api.Assertions.assertAll(
                () -> assertEquals(Arrays.asList(
                        "http://example.org/kitchen#pizza_topping MIREOT",
                        "http://example.org/kitchen#pizza_topping MIREOT"), opened),
                () -> assertEquals(Proposal.Status.OFFERED, closed.getStatus(),
                        "not imported: still open"),
                () -> assertTrue(saidClosed.contains("stays open"), saidClosed),
                () -> assertEquals(Proposal.Status.ACCEPTED, accepted.getStatus()),
                () -> assertTrue(accepted.getDecided() > 0, "when it was decided"),
                () -> assertTrue(said.contains("Import terms"), said),
                () -> assertTrue(applied.isEmpty(), "the card itself applies nothing"));
    }

    /** C3 (1.159.0): a term the project imports already is used as it is: nothing is opened. */
    @Test
    void aTermImportedAlreadyIsUsedAsItIs() {
        importsWith(true);
        session.addContext(candidatesChip());
        Proposal card = answerWith(block("action: reuse\n"
                + "term: http://example.org/foods#cheese_topping"));
        session.accept(card);
        Proposal now = session.turns().get(0).getProposals().get(0);
        String said = lastNotice();
        org.junit.jupiter.api.Assertions.assertAll(
                () -> assertTrue(opened.isEmpty(), "Import terms is not opened: " + opened),
                () -> assertEquals(Proposal.Status.ACCEPTED, now.getStatus()),
                () -> assertTrue(said.contains("as it is"), said));
    }

    /** C3 (1.159.0): a view that cannot open Import terms says so, and the card stays open. */
    @Test
    void withoutImportTermsAReuseCardStaysOpen() {
        session.addContext(candidatesChip());
        Proposal card = answerWith(block("action: reuse\n"
                + "term: http://example.org/kitchen#pizza_topping"));
        session.accept(card);
        String said = lastNotice();
        org.junit.jupiter.api.Assertions.assertAll(
                () -> assertEquals(Proposal.Status.OFFERED,
                        session.turns().get(0).getProposals().get(0).getStatus()),
                () -> assertTrue(said.contains("cannot open Import terms"), said));
    }

    /**
     * C6 (1.159.0): an accepted reuse card whose term the imports closure does not declare is an
     * import not made - a next step; a card still open, or a term imported already, is not.
     */
    @Test
    void anAcceptedReuseWhoseTermIsNotImportedIsAnImportNotMade() {
        importsWith(true);
        session.addContext(candidatesChip());
        Proposal topping = answerWith(block("action: reuse\n"
                + "term: http://example.org/kitchen#pizza_topping"));
        List<String> whileOpen = session.importsNotMade();
        session.accept(topping);
        Proposal cheese = answerWith(block("action: reuse\n"
                + "term: http://example.org/foods#cheese_topping"));
        session.accept(cheese);

        assertTrue(whileOpen.isEmpty(), "an open card: " + whileOpen);
        assertEquals(Arrays.asList("pizza topping"), session.importsNotMade());
    }

    /** A term to reuse, and a change that uses it (1.159.0, C3). */
    private static final String REUSE_TOPPING = "action: reuse\n"
            + "term: http://example.org/kitchen#pizza_topping";
    private static final String USES_TOPPING = "action: add-axiom\n"
            + "axiom: 'vegetarian pizza' SubClassOf hasTopping some 'pizza topping'";

    /**
     * C3 (1.159.0): a change using a term to reuse is offered with it, and waits for it - its
     * card first, then its import - and is applied once the imports bring the term.
     */
    @Test
    void aChangeUsingATermToReuseWaitsForItsImport() {
        session.addContext(candidatesChip());
        answerWith(block(REUSE_TOPPING) + block(USES_TOPPING));
        Proposal reuse = session.turns().get(0).getProposals().get(0);
        Proposal uses = session.turns().get(0).getProposals().get(1);
        session.accept(uses);
        String first = lastNotice();
        importsWith(true);
        session.accept(reuse);
        session.accept(session.turns().get(0).getProposals().get(1));
        String importing = lastNotice();
        int before = applied.size();
        // Import terms brought it in: the imports closure declares it.
        pizza.getOWLOntologyManager().addAxiom(pizza, factory.getOWLDeclarationAxiom(
                factory.getOWLClass(IRI.create("http://example.org/kitchen#pizza_topping"))));
        session.accept(session.turns().get(0).getProposals().get(1));
        Proposal now = session.turns().get(0).getProposals().get(1);
        org.junit.jupiter.api.Assertions.assertAll(
                () -> assertEquals(Proposal.Status.OFFERED, uses.getStatus(),
                        String.valueOf(uses.getProblem())),
                () -> assertTrue(first.contains("first"), first),
                () -> assertTrue(importing.contains("not in the imports yet"), importing),
                () -> assertEquals(0, before, "nothing applied before the import"),
                () -> assertEquals(1, applied.size(), "applied once it was imported"),
                () -> assertEquals(Proposal.Status.ACCEPTED, now.getStatus(),
                        String.valueOf(now.getProblem())));
    }

    /** C3 (1.159.0): Accept all leaves a change that waits for an import, and says so. */
    @Test
    void acceptAllLeavesAChangeThatWaitsForAnImport() {
        session.addContext(candidatesChip());
        answerWith(block(DEFINITION) + block(REUSE_TOPPING) + block(USES_TOPPING));
        session.acceptAll(session.turns().get(0));
        List<Proposal> now = session.turns().get(0).getProposals();
        String said = String.join(" | ", heard.notices);
        org.junit.jupiter.api.Assertions.assertAll(
                () -> assertEquals(1, applied.size(), "the definition, applied"),
                () -> assertEquals(Proposal.Status.OFFERED, now.get(2).getStatus(),
                        String.valueOf(now.get(2).getProblem())),
                () -> assertTrue(said.contains("waits for"), said));
    }

    /** C3 (1.159.0): a term to reuse rejected leaves what uses it nothing to apply. */
    @Test
    void rejectingATermToReuseMakesWhatUsesItCannotBeApplied() {
        session.addContext(candidatesChip());
        answerWith(block(REUSE_TOPPING) + block(USES_TOPPING));
        session.reject(session.turns().get(0).getProposals().get(0));
        Proposal uses = session.turns().get(0).getProposals().get(1);
        org.junit.jupiter.api.Assertions.assertAll(
                () -> assertEquals(Proposal.Status.INVALID, uses.getStatus()),
                () -> assertTrue(String.valueOf(uses.getProblem()).contains("pizza topping")
                        && String.valueOf(uses.getProblem()).contains("rejected"),
                        String.valueOf(uses.getProblem())));
    }

    /** C3 (1.159.0): a term from the pattern library is accepted in the library, at its pattern. */
    @Test
    void aLibraryCardOpensThePatternLibrary() {
        importsWith(false);
        session.addContext(de.fizkarlsruhe.ise.ontoboard.assistant.context.ContextItem.candidates(
                Arrays.asList(new de.fizkarlsruhe.ise.ontoboard.assistant.reuse.ReuseCandidates.Candidate("price",
                        "http://example.org/price#Price", "Class", null, "price",
                        de.fizkarlsruhe.ise.ontoboard.assistant.reuse.ReuseCandidates.Where.LIBRARY))));
        Proposal card = answerWith(block("action: reuse\nterm: http://example.org/price#Price"));
        session.accept(card);
        String said = lastNotice();
        org.junit.jupiter.api.Assertions.assertAll(
                () -> assertEquals(Arrays.asList("http://example.org/price#Price BOT"), opened),
                () -> assertTrue(said.contains("pattern library") && said.contains("stays open"),
                        said));
    }
}

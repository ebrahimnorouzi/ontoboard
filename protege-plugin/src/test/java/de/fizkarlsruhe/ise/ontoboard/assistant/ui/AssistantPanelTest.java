package de.fizkarlsruhe.ise.ontoboard.assistant.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.assistant.MiniPizza;
import de.fizkarlsruhe.ise.ontoboard.assistant.StandInModel;
import de.fizkarlsruhe.ise.ontoboard.assistant.chat.NameResolver;
import de.fizkarlsruhe.ise.ontoboard.assistant.connect.Connection;
import de.fizkarlsruhe.ise.ontoboard.assistant.connect.ConnectionKind;
import de.fizkarlsruhe.ise.ontoboard.assistant.context.ContextItem;
import de.fizkarlsruhe.ise.ontoboard.assistant.context.TermLine;
import de.fizkarlsruhe.ise.ontoboard.assistant.context.TermLines;
import de.fizkarlsruhe.ise.ontoboard.assistant.session.AssistantSession;
import de.fizkarlsruhe.ise.ontoboard.assistant.session.OntologyAccess;
import java.awt.Component;
import java.awt.Container;
import java.awt.GraphicsEnvironment;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.AbstractButton;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLOntology;

/** The assistant column (spec D6), built on the event thread against a scripted model. */
class AssistantPanelTest {

    private final OWLOntology pizza = MiniPizza.load();
    private final IRI selected = MiniPizza.iri("VegetarianPizza");
    /** What the host says is selected in Protégé; null for nothing. */
    private IRI hostSelected = selected;

    @BeforeEach
    void needsADisplay() {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(), "Swing needs a display");
    }

    /** How many times the column asked about the project's questions (1.159.0, C4). */
    private int questionsAsked;
    private int whatNextAsked;

    private class TestHost implements AssistantPanel.Host {
        @Override
        public void explainQuestions() {
            questionsAsked++;
        }

        @Override
        public void whatNext() {
            whatNextAsked++;
        }

        @Override
        public List<TermLine> lines() {
            return TermLines.of(pizza, selected);
        }

        @Override
        public String termTitle() {
            return "vegetarian pizza";
        }

        @Override
        public boolean selectedIsUnsatisfiable() {
            return false;
        }

        @Override
        public void explainSelected() {
        }

        @Override
        public void explainProblem() {
        }

        @Override
        public List<AssistantPanel.Candidate> complete(String prefix) {
            return Collections.emptyList();
        }

        @Override
        public IRI selectedIri() {
            return hostSelected;
        }

        @Override
        public void openSettings() {
        }

        @Override
        public String destination() {
            return "Ollama · localhost (this machine)";
        }

        @Override
        public String titleOf(ContextItem item) {
            return item.getKind() == ContextItem.Kind.TERM ? item.getIri().getShortForm()
                    : item.getKind().toString();
        }

        @Override
        public int sizeOf(ContextItem item) {
            return 10;
        }

        @Override
        public void saveConversation() {
        }

        @Override
        public void showWhatIsSent(String draft) {
        }
    }

    private static <T> T onEdt(java.util.concurrent.Callable<T> work) throws Exception {
        AtomicReference<T> result = new AtomicReference<T>();
        AtomicReference<Exception> failure = new AtomicReference<Exception>();
        SwingUtilities.invokeAndWait(() -> {
            try {
                result.set(work.call());
            } catch (Exception thrown) {
                failure.set(thrown);
            }
        });
        if (failure.get() != null) {
            throw failure.get();
        }
        return result.get();
    }

    private AssistantSession session(List<String> deltas) {
        return session(deltas, Runnable::run);
    }

    /** @param worker where the model call runs; a queue keeps the session busy until run */
    private AssistantSession session(List<String> deltas, java.util.concurrent.Executor worker) {
        AssistantSession session = new AssistantSession(new OntologyAccess() {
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
        }, worker, Runnable::run);
        StandInModel model = new StandInModel();
        model.deltas = deltas;
        session.setClientFactory((connection, key) -> model);
        session.setConnection(Connection.of("Ollama", ConnectionKind.OLLAMA).withModel("m"), "");
        session.setProposalApplier(changes -> {
            applied.add(changes);
            pizza.getOWLOntologyManager().applyChanges(changes);
        });
        return session;
    }

    private final List<List<org.semanticweb.owlapi.model.OWLOntologyChange>> applied =
            new ArrayList<List<org.semanticweb.owlapi.model.OWLOntologyChange>>();

    @Test
    void aQuestionAndItsAnswerAreTwoBubbles() throws Exception {
        int bubbles = onEdt(() -> {
            AssistantPanel panel = new AssistantPanel(new TestHost());
            AssistantSession session = session(Arrays.asList("Every ", "pizza."));
            panel.showSession(session);
            session.send("What is it?");
            return panel.bubbleCount();
        });

        assertEquals(2, bubbles);
    }

    /** The maintainer's case: a definition offered as a card, applied by Accept. */
    @Test
    void aProposalIsACardWhoseAcceptAppliesIt() throws Exception {
        String reply = "I suggest:\n```ontoboard-proposal\naction: set\nsubject: vegetarian pizza\n"
                + "property: definition\nvalue: A pizza whose toppings are all vegetarian.\n```";

        String after = onEdt(() -> {
            AssistantPanel panel = new AssistantPanel(new TestHost());
            AssistantSession session = session(Arrays.asList(reply));
            panel.showSession(session);
            session.send("Write a definition.");
            List<ProposalCard> cards = panel.cards();
            assertEquals(1, cards.size());
            assertTrue(cards.get(0).text().contains("A pizza with no meat."),
                    "the old value is shown, struck through: " + cards.get(0).text());
            cards.get(0).acceptButton().doClick();
            return panel.cards().get(0).text();
        });

        assertEquals(1, applied.size());
        assertTrue(after.contains("Accepted"), after);
    }

    @Test
    void theAnswerIsShownWithoutItsProposalBlock() throws Exception {
        String reply = "I suggest:\n```ontoboard-proposal\naction: set\nsubject: vegetarian pizza\n"
                + "property: definition\nvalue: A pizza whose toppings are all vegetarian.\n```";

        String shown = onEdt(() -> {
            AssistantPanel panel = new AssistantPanel(new TestHost());
            AssistantSession session = session(Arrays.asList(reply));
            panel.showSession(session);
            session.send("Write a definition.");
            return panel.transcriptText();
        });

        assertTrue(shown.contains("I suggest:"), shown);
        assertFalse(shown.contains("ontoboard-proposal"), shown);
    }

    @Test
    void theStatusFollowsTheSession() throws Exception {
        String status = onEdt(() -> {
            AssistantPanel panel = new AssistantPanel(new TestHost());
            AssistantSession session = session(Arrays.asList("ok"));
            panel.showSession(session);
            session.send("q");
            return panel.statusText();
        });

        assertTrue(status.startsWith("Done in "), status);
    }

    @Test
    void suggestADefinitionIsOneClickFromTheHeader() throws Exception {
        String asked = onEdt(() -> {
            AssistantPanel panel = new AssistantPanel(new TestHost());
            AssistantSession session = session(Arrays.asList("ok"));
            panel.showSession(session);
            for (AbstractButton button : buttons(panel)) {
                if ("Suggest a definition".equals(button.getText())) {
                    button.doClick();
                }
            }
            return session.turns().isEmpty() ? "" : session.turns().get(0).getMessage();
        });

        assertTrue(asked.contains("definition for vegetarian pizza"), asked);
    }

    /**
     * 1.136.0's "What is sent" sat in a FlowLayout row that wrapped it onto a second line the row
     * gave no height to, so in the real column it was never painted (reported by the maintainer).
     */
    @Test
    void whatIsSentIsReachableInANarrowColumn() throws Exception {
        boolean visible = onEdt(() -> {
            AssistantPanel panel = new AssistantPanel(new TestHost());
            panel.showSession(session(Arrays.asList("x")));
            panel.setSize(280, 700);
            layOut(panel);
            for (AbstractButton button : buttons(panel)) {
                if ("What is sent".equals(button.getText()) && insideEveryAncestor(button, panel)) {
                    return true;
                }
            }
            return false;
        });

        assertTrue(visible, "no \"What is sent\" button is inside the area its row paints");
    }

    /**
     * Review (1.137.0): the footer's button row measured itself at its old width, so after the
     * column narrowed the second row of buttons was cut off until something else changed.
     */
    @Test
    void theButtonsWrapAfterTheColumnNarrows() throws Exception {
        List<String> clipped = onEdt(() -> {
            AssistantPanel panel = new AssistantPanel(new TestHost());
            panel.showSession(session(Arrays.asList("x")));
            panel.setSize(600, 700);
            layOut(panel);
            panel.setSize(200, 700);
            layOut(panel);
            List<String> cut = new ArrayList<String>();
            for (AbstractButton button : buttons(panel)) {
                String text = button.getText();
                if (Arrays.asList("Send", "What is sent", "Clear", "Save…").contains(text)
                        && !insideEveryAncestor(button, panel)) {
                    cut.add(text);
                }
            }
            return cut;
        });

        assertTrue(clipped.isEmpty(), "cut off: " + clipped);
    }

    private static void layOut(Container container) {
        container.doLayout();
        for (Component child : container.getComponents()) {
            if (child instanceof Container) {
                layOut((Container) child);
            }
        }
    }

    private static List<AbstractButton> buttons(Container container) {
        List<AbstractButton> found = new ArrayList<AbstractButton>();
        for (Component child : container.getComponents()) {
            if (child instanceof AbstractButton) {
                found.add((AbstractButton) child);
            }
            if (child instanceof Container) {
                found.addAll(buttons((Container) child));
            }
        }
        return found;
    }

    /** Within its parent's height and width, and so on up to the panel. */
    private static boolean insideEveryAncestor(Component component, Container top) {
        Component at = component;
        while (at != top && at.getParent() != null) {
            Container parent = at.getParent();
            if (at.getWidth() == 0 || at.getHeight() == 0
                    || at.getX() + at.getWidth() > parent.getWidth() + 1
                    || at.getY() + at.getHeight() > parent.getHeight() + 1) {
                return false;
            }
            at = parent;
        }
        return true;
    }

    @Test
    void linesBecomeRowsWithASparkButton() throws Exception {
        int lines = TermLines.of(pizza, selected).size();

        int buttons = onEdt(() -> {
            AssistantPanel panel = new AssistantPanel(new TestHost());
            panel.showSession(session(Arrays.asList("x")));
            panel.refresh();
            return panel.sparkButtonCount();
        });

        assertEquals(lines, buttons);
    }

    @Test
    void explainThisAxiomOnlyOnSemantics() throws Exception {
        List<TermLine> lines = TermLines.of(pizza, selected);
        int annotation = -1;
        int semantics = -1;
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).getGroup() == TermLine.Group.ANNOTATION && annotation < 0) {
                annotation = i;
            }
            if (lines.get(i).getGroup() == TermLine.Group.SEMANTICS && semantics < 0) {
                semantics = i;
            }
        }
        final int a = annotation;
        final int s = semantics;

        List<List<String>> menus = onEdt(() -> {
            AssistantPanel panel = new AssistantPanel(new TestHost());
            panel.showSession(session(Arrays.asList("x")));
            panel.refresh();
            return Arrays.asList(items(panel.menuForLine(a)), items(panel.menuForLine(s)));
        });

        // The first annotation line is the label: it can be reworded (round 2), not explained.
        assertEquals(Arrays.asList("Ask about this line", "Suggest a better wording"),
                menus.get(0));
        assertEquals(Arrays.asList("Ask about this line", "Explain this axiom",
                "Suggest a better axiom"), menus.get(1));
    }

    /** 1.139.0: an added axiom is a card with the axiom and, for "only" alone, the trap said. */
    @Test
    void anAddedAxiomIsACardWithItsAxiomAndANote() throws Exception {
        String reply = "```ontoboard-proposal\naction: add-axiom\n"
                + "axiom: 'vegetarian pizza' SubClassOf hasTopping only 'cheese topping'\n```";

        String card = onEdt(() -> {
            AssistantPanel panel = new AssistantPanel(new TestHost());
            AssistantSession session = session(Arrays.asList(reply));
            panel.showSession(session);
            session.send("Only cheese.");
            return panel.cards().get(0).text();
        });

        assertTrue(card.contains("Add an axiom"), card);
        assertTrue(card.contains("hasTopping only 'cheese topping'"), card);
        assertTrue(card.contains("satisfies it"), card);
    }

    /**
     * Review 1.139.0 I1: the card shows the axiom Accept writes, under the ontology's names - a
     * synonym the model used appears as the term it stands for.
     */
    @Test
    void anAxiomCardShowsTheAxiomAsItWillBeWritten() throws Exception {
        String reply = "```ontoboard-proposal\naction: add-axiom\n"
                + "axiom: 'veggie pizza' SubClassOf hasTopping some 'cheese topping'\n```";

        String card = onEdt(() -> {
            AssistantPanel panel = new AssistantPanel(new TestHost());
            AssistantSession session = session(Arrays.asList(reply));
            panel.showSession(session);
            session.send("Cheese.");
            return panel.cards().get(0).text();
        });

        assertTrue(card.contains("'vegetarian pizza' SubClassOf hasTopping some 'cheese topping'"),
                card);
        assertFalse(card.contains("veggie"), card);
    }

    /**
     * C1 (1.158.0): a new class is a card saying what Accept will add, and an axiom of the same
     * answer that uses it is a card too, with the name the answer gave it.
     */
    @Test
    void aNewClassIsACardWithWhatItAdds() throws Exception {
        String reply = "```ontoboard-proposal\naction: add-class\nsubject: thin base\n"
                + "parent: Pizza\n```\n```ontoboard-proposal\naction: add-axiom\n"
                + "axiom: 'thin base' SubClassOf hasTopping some 'cheese topping'\n```";

        List<String> cards = onEdt(() -> {
            AssistantPanel panel = new AssistantPanel(new TestHost());
            AssistantSession session = session(Arrays.asList(reply));
            panel.showSession(session);
            session.send("Bases.");
            List<String> texts = new ArrayList<String>();
            for (ProposalCard card : panel.cards()) {
                texts.add(card.text());
            }
            return texts;
        });

        assertEquals(2, cards.size(), cards.toString());
        assertTrue(cards.get(0).contains("Add the class thin base, under Pizza"), cards.get(0));
        assertTrue(cards.get(0).contains("'thin base' SubClassOf Pizza"), cards.get(0));
        assertTrue(cards.get(1).contains("'thin base' SubClassOf hasTopping some"
                + " 'cheese topping'"), cards.get(1));
        assertFalse(cards.get(1).contains("Cannot be applied"), cards.get(1));
    }

    /**
     * N6 (1.159.0): a card's title cut short at the column's width - a new class with a long
     * name, whose parent is the part that is cut - can be read whole on hover.
     */
    @Test
    void aLongCardTitleIsReadableWhole() throws Exception {
        String reply = "```ontoboard-proposal\naction: add-class\nsubject: stuffed crust base"
                + " with a ring of mozzarella\nparent: Pizza\n```";

        String[] title = onEdt(() -> {
            AssistantPanel panel = new AssistantPanel(new TestHost());
            AssistantSession session = session(Arrays.asList(reply));
            panel.showSession(session);
            session.send("Bases.");
            JLabel label = titleOf(panel.cards().get(0));
            return new String[] {label.getText(), label.getToolTipText()};
        });

        assertTrue(title[0].startsWith("Add the class stuffed crust base"), title[0]);
        assertEquals(title[0], title[1], "the whole title, on hover");
    }

    /** The card's title: the label that says what the card does. */
    private static JLabel titleOf(Container card) {
        for (Component part : card.getComponents()) {
            String text = part instanceof JLabel ? ((JLabel) part).getText() : null;
            if (text != null && text.startsWith("Add the class")) {
                return (JLabel) part;
            }
            if (part instanceof Container) {
                JLabel found = titleOf((Container) part);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    /** Two synonyms for vegetarian pizza: an answer with two open changes. */
    private static final String TWO_SYNONYMS = "```ontoboard-proposal\naction: add\n"
            + "subject: vegetarian pizza\nproperty: synonym\nvalue: veggie pie\n```\n"
            + "```ontoboard-proposal\naction: add\nsubject: vegetarian pizza\n"
            + "property: synonym\nvalue: green pizza\n```";

    /** Shown, it and every parent up to the top. */
    private static boolean shown(Component component, Container top) {
        for (Component at = component; at != null && at != top; at = at.getParent()) {
            if (!at.isVisible()) {
                return false;
            }
        }
        return true;
    }

    /**
     * N9 (1.158.0): an answer with two or more open changes has a bar above its cards - Accept
     * all and Reject all, within reach in a narrow column. Accept all applies them as one list,
     * and then the bar is gone.
     */
    @Test
    void anAnswerWithTwoOpenProposalsHasTheBar() throws Exception {
        List<String> seen = onEdt(() -> {
            AssistantPanel panel = new AssistantPanel(new TestHost());
            javax.swing.JFrame frame = new javax.swing.JFrame();
            try {
                frame.setContentPane(panel);
                frame.addNotify();
                AssistantSession session = session(Arrays.asList(TWO_SYNONYMS));
                panel.showSession(session);
                session.send("Synonyms.");
                sized(frame, 260);
                settled(frame);
                ConversationPanel conversation = find(panel, ConversationPanel.class);
                List<String> found = new ArrayList<String>();
                AbstractButton acceptAll = null;
                for (AbstractButton button : buttons(conversation)) {
                    String text = button.getText();
                    if (text.endsWith(" all") && shown(button, conversation)) {
                        found.add(text + (insideEveryAncestor(button, conversation) ? ""
                                : " (cut off)"));
                        if ("Accept all".equals(text)) {
                            acceptAll = button;
                        }
                    }
                }
                found.add(conversation.text().contains("2 changes") ? "says 2 changes"
                        : conversation.text());
                if (acceptAll != null) {
                    acceptAll.doClick();
                    settled(frame);
                }
                found.add("applied " + applied.size());
                for (AbstractButton button : buttons(conversation)) {
                    if ("Accept all".equals(button.getText()) && shown(button, conversation)) {
                        found.add("the bar is still there");
                    }
                }
                return found;
            } finally {
                frame.dispose();
            }
        });

        assertEquals(Arrays.asList("Accept all", "Reject all", "says 2 changes", "applied 1"),
                seen);
    }

    /** N9: one open change - the other cannot be applied - and no bar: its card's Accept is it. */
    @Test
    void anAnswerWithOneOpenProposalHasNoBar() throws Exception {
        String reply = "```ontoboard-proposal\naction: add\nsubject: vegetarian pizza\n"
                + "property: synonym\nvalue: veggie pie\n```\n```ontoboard-proposal\n"
                + "action: set\nsubject: calzone of the moon\nproperty: label\nvalue: moon\n```";

        List<String> seen = onEdt(() -> {
            AssistantPanel panel = new AssistantPanel(new TestHost());
            AssistantSession session = session(Arrays.asList(reply));
            panel.showSession(session);
            session.send("A synonym.");
            ConversationPanel conversation = find(panel, ConversationPanel.class);
            List<String> found = new ArrayList<String>();
            for (AbstractButton button : buttons(conversation)) {
                if (button.getText().endsWith(" all") && shown(button, conversation)) {
                    found.add(button.getText());
                }
            }
            found.add(panel.cards().size() + " cards");
            return found;
        });

        assertEquals(Arrays.asList("2 cards"), seen);
    }

    /** N9: the bar says what the reasoner finds of the answer as a whole. */
    @Test
    void theBarSaysWhatTheReasonerFindsOfTheWhole() throws Exception {
        String reply = "```ontoboard-proposal\naction: add-axiom\n"
                + "axiom: Margherita SubClassOf 'vegetarian pizza'\n```\n"
                + "```ontoboard-proposal\naction: add-axiom\n"
                + "axiom: Margherita SubClassOf hasTopping some MeatTopping\n```";

        String text = onEdt(() -> {
            AssistantPanel panel = new AssistantPanel(new TestHost());
            AssistantSession session = session(Arrays.asList(reply));
            session.setReasoner(de.fizkarlsruhe.ise.ontoboard.robot.Reasoners.Choice.HERMIT
                    .newFactory(), "HermiT");
            panel.showSession(session);
            session.send("Margherita.");
            return find(panel, ConversationPanel.class).text();
        });

        assertTrue(text.contains("HermiT, on a copy with these 2 changes: Margherita becomes"
                + " unsatisfiable."), text);
    }

    /**
     * N9: the bar's verdict is of the changes the reasoner had together. Once one of them is
     * decided on its own, Accept all would apply the others, and the bar no longer shows it.
     */
    @Test
    void theBarDropsTheVerdictOnceACardIsDecidedAlone() throws Exception {
        String reply = "```ontoboard-proposal\naction: add\nsubject: vegetarian pizza\n"
                + "property: synonym\nvalue: veggie pie\n```\n"
                + "```ontoboard-proposal\naction: add-axiom\n"
                + "axiom: Margherita SubClassOf 'vegetarian pizza'\n```\n"
                + "```ontoboard-proposal\naction: add-axiom\n"
                + "axiom: Margherita SubClassOf hasTopping some MeatTopping\n```";

        List<String> seen = onEdt(() -> {
            AssistantPanel panel = new AssistantPanel(new TestHost());
            AssistantSession session = session(Arrays.asList(reply));
            session.setReasoner(de.fizkarlsruhe.ise.ontoboard.robot.Reasoners.Choice.HERMIT
                    .newFactory(), "HermiT");
            panel.showSession(session);
            session.send("Margherita.");
            ConversationPanel conversation = find(panel, ConversationPanel.class);
            List<String> found = new ArrayList<String>();
            String before = conversation.text();
            found.add(before.contains("on a copy with these 3 changes") ? "verdict" : before);
            session.reject(session.turns().get(0).getProposals().get(0));
            String after = conversation.text();
            found.add(after.contains("2 changes in this answer") ? "bar" : after);
            found.add(after.contains("on a copy with these 3 changes") ? "the verdict of 3"
                    : "no verdict");
            return found;
        });

        assertEquals(Arrays.asList("verdict", "bar", "no verdict"), seen);
    }

    /**
     * N9: two settings of one definition cannot go in together. The bar names them and Accept
     * all is off; Reject all is not.
     */
    @Test
    void aConflictTurnsAcceptAllOffAndTheBarSaysWhy() throws Exception {
        // Neither is the definition the ontology has, "A pizza with no meat."
        String reply = "```ontoboard-proposal\naction: set\nsubject: vegetarian pizza\n"
                + "property: definition\nvalue: A pizza with vegetable toppings only.\n```\n"
                + "```ontoboard-proposal\naction: set\nsubject: vegetarian pizza\n"
                + "property: definition\nvalue: A pizza without meat or fish.\n```";

        List<String> seen = onEdt(() -> {
            AssistantPanel panel = new AssistantPanel(new TestHost());
            AssistantSession session = session(Arrays.asList(reply));
            panel.showSession(session);
            session.send("Definitions.");
            ConversationPanel conversation = find(panel, ConversationPanel.class);
            List<String> found = new ArrayList<String>();
            for (AbstractButton button : buttons(conversation)) {
                if (button.getText().endsWith(" all") && shown(button, conversation)) {
                    found.add(button.getText() + (button.isEnabled() ? "" : " (off)"));
                }
            }
            String text = conversation.text();
            found.add(text.contains("Two of these set the definition of vegetarian pizza: reject"
                    + " one first.") ? "says why" : text);
            return found;
        });

        assertEquals(Arrays.asList("Accept all (off)", "Reject all", "says why"), seen);
    }

    /**
     * S8 (1.159.0): an answer of sheet cards is accepted together in the Sheets tab, whose Undo
     * takes it back. The bar says so, and never that Edit &gt; Undo does.
     */
    @Test
    void anAnswerOfSheetCardsSaysTheSheetsTabsUndoTakesItBack() throws Exception {
        String reply = "```ontoboard-proposal\naction: set-cell\nsheet: pizzas\nrow: 4\n"
                + "heading: Toppings\nwas: nothing called this\nvalue: mushroom\n```\n"
                + "```ontoboard-proposal\naction: set-cell\nsheet: pizzas\nrow: 3\n"
                + "heading: Label\nwas: funghi\nvalue: funghi pizza\n```";

        List<String> seen = onEdt(() -> {
            AssistantPanel panel = new AssistantPanel(new TestHost());
            AssistantSession session = session(Arrays.asList(reply));
            panel.showSession(session);
            session.send("The sheet.");
            ConversationPanel conversation = find(panel, ConversationPanel.class);
            String text = conversation.text();
            List<String> found = new ArrayList<String>();
            found.add(text.contains("2 changes in this answer") ? "bar" : text);
            found.add(text.contains("Edit > Undo takes all of it back") ? text : "not Edit > Undo");
            found.add(text.contains("One change in the Sheets tab: its Undo takes all of it back;"
                    + " Edit > Undo does not.") ? "the Sheets tab's Undo" : text);
            for (AbstractButton button : buttons(conversation)) {
                if ("Accept all".equals(button.getText())) {
                    String tip = button.getToolTipText();
                    found.add(tip.contains("Undo in the Sheets tab takes all of it back")
                            && !tip.contains("Edit > Undo takes") ? "its tip too" : tip);
                }
            }
            return found;
        });

        assertEquals(Arrays.asList("bar", "not Edit > Undo", "the Sheets tab's Undo",
                "its tip too"), seen);
    }

    /**
     * S8 (1.159.0): with changes to the ontology, Accept all leaves a sheet card to its own card.
     * The bar says both.
     */
    @Test
    void anAnswerOfBothSaysTheSheetCardIsAcceptedOnItsOwn() throws Exception {
        String reply = "```ontoboard-proposal\naction: set-cell\nsheet: pizzas\nrow: 4\n"
                + "heading: Toppings\nwas: nothing called this\nvalue: mushroom\n```\n"
                + "```ontoboard-proposal\naction: add-axiom\n"
                + "axiom: Margherita SubClassOf 'vegetarian pizza'\n```\n"
                + "```ontoboard-proposal\naction: add\nsubject: vegetarian pizza\n"
                + "property: synonym\nvalue: veggie pie\n```";

        String text = onEdt(() -> {
            AssistantPanel panel = new AssistantPanel(new TestHost());
            AssistantSession session = session(Arrays.asList(reply));
            panel.showSession(session);
            session.send("Both.");
            return find(panel, ConversationPanel.class).text();
        });

        assertTrue(text.contains("3 changes in this answer"), text);
        assertTrue(text.contains("The changes to the ontology go in as one change: one Edit > Undo"
                + " takes all of it back. A sheet card is accepted on its own card."), text);
    }

    /**
     * N3 (1.159.0, C6): a step card runs on its own card, never with Accept all: the bar counts
     * only the changes it applies, and the card says what Accept runs.
     */
    @Test
    void aStepCardsWordsAreInTheCardsOwnFontNotAQuerys() throws Exception {
        // N6 (seen in a probe): the step's words came in the monospaced face of a test's query.
        String reply = "```ontoboard-proposal\naction: run\nstep: failed-build\n"
                + "reason: The build failed.\n```";

        Object family = onEdt(() -> {
            AssistantPanel panel = new AssistantPanel(new TestHost());
            AssistantSession session = session(Arrays.asList(reply));
            session.addContext(de.fizkarlsruhe.ise.ontoboard.assistant.context.ContextItem
                    .projectState("The last build failed.", Arrays.asList(
                            de.fizkarlsruhe.ise.ontoboard.assistant.proposals.ProposedStep
                                    .offered("failed-build", "Make the build pass",
                                            "The last build failed at make test.",
                                            "de.fizkarlsruhe.ise.ontoboard.menu.BuildAction",
                                            "Build..."))));
            panel.showSession(session);
            session.send("What next?");
            ProposalCard card = find(panel, ProposalCard.class);
            javax.swing.text.AttributeSet words = card.changePane().getStyledDocument()
                    .getCharacterElement(0).getAttributes();
            return words.isDefined(javax.swing.text.StyleConstants.FontFamily)
                    ? words.getAttribute(javax.swing.text.StyleConstants.FontFamily) : "the card's";
        });

        assertEquals("the card's", family);
    }

    @Test
    void aStepCardIsNotCountedAmongTheChangesAcceptAllApplies() throws Exception {
        String reply = "```ontoboard-proposal\naction: run\nstep: failed-build\n"
                + "reason: The build failed.\n```\n"
                + "```ontoboard-proposal\naction: add-axiom\n"
                + "axiom: Margherita SubClassOf 'vegetarian pizza'\n```\n"
                + "```ontoboard-proposal\naction: add\nsubject: vegetarian pizza\n"
                + "property: synonym\nvalue: veggie pie\n```";

        List<String> seen = onEdt(() -> {
            AssistantPanel panel = new AssistantPanel(new TestHost());
            AssistantSession session = session(Arrays.asList(reply));
            session.addContext(de.fizkarlsruhe.ise.ontoboard.assistant.context.ContextItem
                    .projectState("The last build failed.", Arrays.asList(
                            de.fizkarlsruhe.ise.ontoboard.assistant.proposals.ProposedStep
                                    .offered("failed-build", "Make the build pass",
                                            "The last build failed at make test.",
                                            "de.fizkarlsruhe.ise.ontoboard.menu.BuildAction",
                                            "Build..."))));
            panel.showSession(session);
            session.send("What next?");
            ConversationPanel conversation = find(panel, ConversationPanel.class);
            String text = conversation.text();
            List<String> found = new ArrayList<String>();
            found.add(text.contains("2 changes in this answer") ? "two" : text);
            found.add(text.contains("Run \"Make the build pass\"") ? "the step" : text);
            found.add(text.contains("Accept runs Build..., as its menu item does") ? "what runs"
                    : text);
            String tip = null;
            for (AbstractButton button : buttons(conversation)) {
                if ("Accept".equals(button.getText()) && button.getToolTipText() != null
                        && button.getToolTipText().startsWith("Run ")) {
                    tip = button.getToolTipText();
                }
            }
            found.add(tip != null && tip.contains("Edit > Undo does not take a run back")
                    ? "its tip" : String.valueOf(tip));
            return found;
        });

        assertEquals(Arrays.asList("two", "the step", "what runs", "its tip"), seen);
    }

    /**
     * 1.160.0, M27: an accepted step card reads "Ran", as the decisions' table records it - Accept
     * pressed its button, which cannot tell whether its form was then cancelled.
     */
    @Test
    void aRunCardReadsRan() throws Exception {
        String reply = "```ontoboard-proposal\naction: run\nstep: failed-build\n"
                + "reason: The build failed.\n```";

        String badge = onEdt(() -> {
            AssistantPanel panel = new AssistantPanel(new TestHost());
            AssistantSession session = session(Arrays.asList(reply));
            session.addContext(de.fizkarlsruhe.ise.ontoboard.assistant.context.ContextItem
                    .projectState("The last build failed.", Arrays.asList(
                            de.fizkarlsruhe.ise.ontoboard.assistant.proposals.ProposedStep
                                    .offered("failed-build", "Make the build pass",
                                            "The last build failed at make test.",
                                            "de.fizkarlsruhe.ise.ontoboard.menu.BuildAction",
                                            "Build..."))));
            panel.showSession(session);
            session.send("What next?");
            ProposalCard card = find(panel, ProposalCard.class);
            card.show(card.getProposal().withStatus(
                    de.fizkarlsruhe.ise.ontoboard.assistant.proposals.Proposal.Status.ACCEPTED));
            return card.text().split("\n")[1];
        });

        assertEquals("Ran", badge);
    }

    /** A host whose window has a board, or not, and that records what is shown on it. */
    private final class BoardHost extends TestHost {
        /** Whether the window has a board: a board opened or closed changes it. */
        boolean board;
        final List<String> shownOnBoard = new ArrayList<String>();
        String refusal;

        BoardHost(boolean board) {
            this.board = board;
        }

        @Override
        public boolean hasBoard() {
            return board;
        }

        @Override
        public String showOnBoard(de.fizkarlsruhe.ise.ontoboard.assistant.chat.Turn turn) {
            shownOnBoard.add(turn.getMessage());
            return refusal;
        }
    }

    /**
     * N10 (1.158.0): an answer's bar brings its changes back onto the board - "Show on the board",
     * there while a board is open in the window - and says why when it cannot.
     */
    @Test
    void showOnTheBoardHandsTheAnswersChangesToTheBoard() throws Exception {
        String reply = "```ontoboard-proposal\naction: add-class\nsubject: thin base\n"
                + "parent: Pizza\n```\n```ontoboard-proposal\naction: add-axiom\naxiom: Margherita"
                + " SubClassOf hasTopping some MeatTopping\n```";

        List<String> seen = onEdt(() -> {
            List<String> found = new ArrayList<String>();
            for (boolean board : new boolean[] {false, true}) {
                BoardHost host = new BoardHost(board);
                AssistantPanel panel = new AssistantPanel(host);
                AssistantSession session = session(Arrays.asList(reply));
                panel.showSession(session);
                session.send("Bases.");
                ConversationPanel conversation = find(panel, ConversationPanel.class);
                AbstractButton show = null;
                for (AbstractButton button : buttons(conversation)) {
                    if ("Show on the board".equals(button.getText())
                            && shown(button, conversation)) {
                        show = button;
                    }
                }
                if (show == null) {
                    found.add("no button");
                    continue;
                }
                show.doClick();
                found.add(String.valueOf(host.shownOnBoard));
                host.refusal = "The board is closed.";
                show.doClick();
                found.add(conversation.text().contains("The board is closed.") ? "says why"
                        : conversation.text());
            }
            return found;
        });

        assertEquals(Arrays.asList("no button", "[Bases.]", "says why"), seen);
    }

    /**
     * N6 (1.159.0): "Show on the board" follows a board opened after the answer came, and goes
     * with the board closed; the column is told. It was decided at the bar's last refresh: no
     * button once the board opened, and a button answering "No board is open" once it closed.
     */
    @Test
    void showOnTheBoardFollowsABoardOpenedAfterTheAnswer() throws Exception {
        String reply = "```ontoboard-proposal\naction: add-class\nsubject: thin base\n"
                + "parent: Pizza\n```\n```ontoboard-proposal\naction: add-axiom\naxiom: Margherita"
                + " SubClassOf hasTopping some MeatTopping\n```";

        List<String> seen = onEdt(() -> {
            BoardHost host = new BoardHost(false);
            AssistantPanel panel = new AssistantPanel(host);
            AssistantSession session = session(Arrays.asList(reply));
            panel.showSession(session);
            session.send("Bases.");
            ConversationPanel conversation = find(panel, ConversationPanel.class);
            List<String> found = new ArrayList<String>();
            found.add(showOnTheBoard(conversation));
            host.board = true;
            panel.boardsChanged();
            found.add(showOnTheBoard(conversation));
            host.board = false;
            panel.boardsChanged();
            found.add(showOnTheBoard(conversation));
            return found;
        });

        assertEquals(Arrays.asList("no button", "Show on the board", "no button"), seen);
    }

    /** The bar's "Show on the board", if it is shown. */
    private static String showOnTheBoard(ConversationPanel conversation) {
        for (AbstractButton button : buttons(conversation)) {
            if ("Show on the board".equals(button.getText()) && shown(button, conversation)) {
                return button.getText();
            }
        }
        return "no button";
    }

    /** 1.139.0 review M6: "Write as OWL…" while an answer was coming dropped the sentence. */
    @Test
    void writeAsOwlIsDisabledWhileBusy() throws Exception {
        List<Boolean> enabled = onEdt(() -> {
            AssistantPanel panel = new AssistantPanel(new TestHost());
            List<Runnable> queue = new ArrayList<Runnable>();
            AssistantSession session = session(Arrays.asList("ok"), queue::add);
            panel.showSession(session);
            AbstractButton write = null;
            for (AbstractButton button : buttons(panel)) {
                if ("Write as OWL…".equals(button.getText())) {
                    write = button;
                }
            }
            List<Boolean> seen = new ArrayList<Boolean>();
            seen.add(write.isEnabled());
            session.send("Busy now.");
            seen.add(write.isEnabled());
            queue.remove(0).run();
            seen.add(write.isEnabled());
            return seen;
        });

        assertEquals(Arrays.asList(true, false, true), enabled);
    }

    /** 1.142.0 (review 1.141.0 I1): a sentence that was not sent is not lost. */
    @Test
    void aSentenceThatWasNotSentIsOfferedAgain() throws Exception {
        List<String> starts = onEdt(() -> {
            AssistantPanel panel = new AssistantPanel(new TestHost());
            AssistantSession session = session(Arrays.asList("ok"));
            session.setConnection(null, "");
            panel.showSession(session);
            List<String> seen = new ArrayList<String>();
            panel.setSentenceAsker((subject, start) -> {
                seen.add(start);
                return "Every vegetarian pizza has a cheese topping.";
            });
            AbstractButton write = null;
            for (AbstractButton button : buttons(panel)) {
                if ("Write as OWL…".equals(button.getText())) {
                    write = button;
                }
            }
            write.doClick();
            write.doClick();
            return seen;
        });

        assertEquals(Arrays.asList("", "Every vegetarian pizza has a cheese topping."), starts);
    }

    /** 1.142.0 (review 1.141.0 I1): one way out of many chips, enabled only when there are any. */
    @Test
    void removeAllEmptiesTheChips() throws Exception {
        List<Object> seen = onEdt(() -> {
            AssistantPanel panel = new AssistantPanel(new TestHost());
            AssistantSession session = session(Arrays.asList("ok"));
            panel.showSession(session);
            AbstractButton removeAll = null;
            for (AbstractButton button : buttons(panel)) {
                if ("Remove all".equals(button.getText())) {
                    removeAll = button;
                }
            }
            List<Object> states = new ArrayList<Object>();
            states.add(removeAll != null);
            if (removeAll != null) {
                session.addContext(ContextItem.term(MiniPizza.iri("CheeseTopping"), false));
                states.add(removeAll.isEnabled());
                removeAll.doClick();
                states.add(session.context().size());
                states.add(removeAll.isEnabled());
            }
            return states;
        });

        assertEquals(Arrays.<Object>asList(true, true, 1, false), seen);
    }

    @Test
    void writeAsOwlSendsThePersonsSentence() throws Exception {
        String asked = onEdt(() -> {
            AssistantPanel panel = new AssistantPanel(new TestHost());
            AssistantSession session = session(Arrays.asList("ok"));
            panel.showSession(session);
            panel.setSentenceAsker((subject, start) ->
                    "Every vegetarian pizza has a cheese topping.");
            for (AbstractButton button : buttons(panel)) {
                if ("Write as OWL…".equals(button.getText())) {
                    button.doClick();
                }
            }
            return session.turns().isEmpty() ? "" : session.turns().get(0).getMessage();
        });

        assertTrue(asked.contains("Every vegetarian pizza has a cheese topping."), asked);
    }

    @Test
    void aBetterWordingIsAskedForAsAProposal() throws Exception {
        List<TermLine> lines = TermLines.of(pizza, selected);
        int definition = -1;
        for (int i = 0; i < lines.size(); i++) {
            if ("definition".equals(lines.get(i).getKey())) {
                definition = i;
            }
        }
        final int d = definition;

        String asked = onEdt(() -> {
            AssistantPanel panel = new AssistantPanel(new TestHost());
            AssistantSession session = session(Arrays.asList("ok"));
            panel.showSession(session);
            for (Component item : panel.menuForLine(d).getComponents()) {
                if (item instanceof JMenuItem
                        && "Suggest a better wording".equals(((JMenuItem) item).getText())) {
                    ((JMenuItem) item).doClick();
                }
            }
            return session.turns().get(0).getMessage();
        });

        assertTrue(asked.contains("A pizza with no meat."), asked);
        assertTrue(asked.contains("property: definition"), asked);
        assertTrue(asked.contains("ontoboard-proposal"), asked);
    }

    private static List<String> items(JPopupMenu menu) {
        List<String> texts = new ArrayList<String>();
        for (Component item : menu.getComponents()) {
            if (item instanceof JMenuItem) {
                texts.add(((JMenuItem) item).getText());
            }
        }
        return texts;
    }

    private static int conversationHeight(AssistantPanel panel, java.awt.Window frame,
            List<ContextItem> items) {
        panel.onContextChanged(items);
        frame.validate();
        frame.validate();
        javax.swing.JSplitPane split = find(panel, javax.swing.JSplitPane.class);
        return ((javax.swing.JScrollPane) split.getBottomComponent()).getViewport().getHeight();
    }

    private static <T> T find(Container root, Class<T> kind) {
        for (Component child : root.getComponents()) {
            if (kind.isInstance(child)) {
                return kind.cast(child);
            }
            if (child instanceof Container) {
                T inside = find((Container) child, kind);
                if (inside != null) {
                    return inside;
                }
            }
        }
        return null;
    }

    /**
     * H4 (1.156.0): OntoBoard > Assistant > Ask about the selected term... puts the cursor in the
     * question box, with the selected term the first chip.
     */
    @Test
    void askAboutSelectedPutsTheTermFirst() throws Exception {
        AssistantSession session = session(Collections.<String>emptyList());
        javax.swing.JFrame frame = onEdt(() -> new javax.swing.JFrame("Ask about the selected term"));
        try {
            AssistantPanel panel = onEdt(() -> {
                AssistantPanel built = new AssistantPanel(new TestHost());
                built.showSession(session);
                frame.setContentPane(built);
                frame.setSize(420, 600);
                frame.setVisible(true);
                return built;
            });

            assertTrue(onEdt(panel::askAboutSelected));

            assertEquals(ContextItem.term(selected, true), session.context().get(0),
                    "the selected term is the first chip");
            java.lang.reflect.Field kept = AssistantPanel.class.getDeclaredField("input");
            kept.setAccessible(true);
            javax.swing.JTextArea input = (javax.swing.JTextArea) kept.get(panel);
            long until = System.currentTimeMillis() + 3000;
            while (!onEdt(input::isFocusOwner) && System.currentTimeMillis() < until) {
                Thread.sleep(50);
            }
            Assumptions.assumeTrue(onEdt(frame::isActive),
                    "the window was not given the focus, so nothing in it can hold the cursor");
            assertTrue(onEdt(input::isFocusOwner), "the cursor is in the question box");
        } finally {
            onEdt(() -> {
                frame.dispose();
                return null;
            });
        }
    }

    /** Nothing selected: nothing to ask about, and the column says what to do. */
    @Test
    void askingWithNothingSelectedSaysToSelectATerm() throws Exception {
        hostSelected = null;
        AssistantSession session = session(Collections.<String>emptyList());
        AssistantPanel panel = onEdt(() -> {
            AssistantPanel built = new AssistantPanel(new TestHost());
            built.showSession(session);
            return built;
        });

        assertFalse(onEdt(panel::askAboutSelected));
        java.lang.reflect.Field kept = AssistantPanel.class.getDeclaredField("notice");
        kept.setAccessible(true);
        javax.swing.JTextArea notice = (javax.swing.JTextArea) kept.get(panel);
        String said = onEdt(notice::getText);
        assertTrue(said.contains("Select a term"), said);
    }

    private static javax.swing.JTextArea area(AssistantPanel panel, String name) throws Exception {
        java.lang.reflect.Field kept = AssistantPanel.class.getDeclaredField(name);
        kept.setAccessible(true);
        return (javax.swing.JTextArea) kept.get(panel);
    }

    private AssistantPanel panelFor(AssistantSession session) throws Exception {
        return onEdt(() -> {
            AssistantPanel built = new AssistantPanel(new TestHost());
            built.showSession(session);
            return built;
        });
    }

    /**
     * N12 (1.158.0): a result's question is sent as Send sends what is typed, and what the person
     * had typed stays in the box.
     */
    @Test
    void aQuestionAskedIsSentAndWhatWasTypedStays() throws Exception {
        AssistantSession session = session(Arrays.asList("Because."));
        AssistantPanel panel = panelFor(session);
        javax.swing.JTextArea input = area(panel, "input");

        onEdt(() -> {
            input.setText("my own draft");
            panel.ask("Explain this result.");
            return null;
        });

        assertEquals(1, session.turns().size());
        assertEquals("Explain this result.", session.turns().get(0).getMessage());
        assertEquals("my own draft", onEdt(input::getText));
    }

    /** With no model set up, the question waits in the box, and the column says what is missing. */
    @Test
    void aQuestionAskedWithNoModelWaitsInTheBox() throws Exception {
        AssistantSession session = session(Collections.<String>emptyList());
        session.setConnection(null, "");
        AssistantPanel panel = panelFor(session);
        javax.swing.JTextArea input = area(panel, "input");

        onEdt(() -> {
            input.setText("my own draft");
            panel.ask("Explain this result.");
            return null;
        });

        assertTrue(session.turns().isEmpty());
        assertEquals("my own draft\nExplain this result.", onEdt(input::getText),
                "after what was typed, which is kept");
        String said = onEdt(area(panel, "notice")::getText);
        assertTrue(said.contains("Set up a model in the Settings tab first."), said);
    }

    /** While an answer is coming, the question waits in the box, and the column says so. */
    @Test
    void aQuestionAskedWhileAnAnswerIsComingWaitsInTheBox() throws Exception {
        List<Runnable> queued = new ArrayList<Runnable>();
        AssistantSession session = session(Arrays.asList("Because."), queued::add);
        AssistantPanel panel = panelFor(session);
        javax.swing.JTextArea input = area(panel, "input");

        onEdt(() -> {
            session.send("first");
            panel.ask("Explain this result.");
            return null;
        });

        assertEquals(1, session.turns().size(), "only the first");
        assertEquals("Explain this result.", onEdt(input::getText));
        String said = onEdt(area(panel, "notice")::getText);
        assertTrue(said.contains("An answer is still coming"), said);
    }

    /**
     * 1.160.0, M31: a task's question that waited in the box and was edited before Send keeps
     * its task, recorded as edited before sending; it was known by its exact text alone.
     */
    @Test
    void anEditedTaskQuestionKeepsItsTask() throws Exception {
        AssistantSession session = session(Arrays.asList("Build first."));
        session.setConnection(null, "");
        AssistantPanel panel = panelFor(session);
        javax.swing.JTextArea input = area(panel, "input");
        String asked = de.fizkarlsruhe.ise.ontoboard.assistant.session.Questions.whatNext(
                de.fizkarlsruhe.ise.ontoboard.assistant.tasks.TaskLibrary.shipped());

        onEdt(() -> {
            panel.ask(asked);
            session.setConnection(Connection.of("Ollama", ConnectionKind.OLLAMA).withModel("m"),
                    "");
            input.setText(input.getText() + "\nKeep it to one step.");
            for (AbstractButton button : buttons(panel)) {
                if ("Send".equals(button.getText())) {
                    button.doClick();
                }
            }
            return null;
        });

        assertEquals(1, session.turns().size(), "sent");
        de.fizkarlsruhe.ise.ontoboard.assistant.tasks.TaskUse task =
                session.turns().get(0).getTask();
        assertTrue(task != null && task.getId().equals("what-next"), String.valueOf(task));
        assertTrue(task.describe().contains("edited before sending"), task.describe());
        assertTrue(task.record().contains("edited before sending"), task.record());
    }

    /**
     * 1.160.0, M31: a box emptied and typed again is the person's own question, not the task's.
     */
    @Test
    void aQuestionTypedAfterTheBoxWasEmptiedIsNoTasks() throws Exception {
        AssistantSession session = session(Arrays.asList("Build first."));
        session.setConnection(null, "");
        AssistantPanel panel = panelFor(session);
        javax.swing.JTextArea input = area(panel, "input");
        String asked = de.fizkarlsruhe.ise.ontoboard.assistant.session.Questions.whatNext(
                de.fizkarlsruhe.ise.ontoboard.assistant.tasks.TaskLibrary.shipped());

        onEdt(() -> {
            panel.ask(asked);
            session.setConnection(Connection.of("Ollama", ConnectionKind.OLLAMA).withModel("m"),
                    "");
            input.setText("");
            return null;
        });
        onEdt(() -> {
            input.setText("Which pizzas have no base?");
            for (AbstractButton button : buttons(panel)) {
                if ("Send".equals(button.getText())) {
                    button.doClick();
                }
            }
            return null;
        });

        assertEquals(1, session.turns().size(), "sent");
        assertEquals(null, session.turns().get(0).getTask());
    }

    /**
     * Taken by the session, which asks the reasoner about a problem chip again first: sent once
     * the reasoner has answered, so not left in the box to be sent twice.
     */
    @Test
    void aQuestionWaitingForTheReasonerIsNotLeftInTheBox() throws Exception {
        AssistantSession session = session(Arrays.asList("Because."));
        List<Runnable> queued = new ArrayList<Runnable>();
        session.setCheckExecutor(queued::add);
        session.setReasoner(de.fizkarlsruhe.ise.ontoboard.robot.Reasoners.Choice.HERMIT
                .newFactory(), "HermiT");
        session.addContext(ContextItem.problem("Why the ontology is inconsistent", "OLD WHY"));
        session.ontologyChanged();
        AssistantPanel panel = panelFor(session);
        javax.swing.JTextArea input = area(panel, "input");

        onEdt(() -> {
            panel.ask("Explain this result.");
            return null;
        });

        assertTrue(session.isBusy(), "it waits for the reasoner");
        assertEquals(1, queued.size());
        assertEquals("", onEdt(input::getText));
    }

    private List<ContextItem> chips(int count) {
        String[] names = {"CheeseTopping", "VegetarianTopping", "Pizza", "NamedPizza",
            "MeatTopping", "hasTopping", "Margherita", "Topping", "hasBase", "PizzaBase",
            "TomatoTopping"};
        List<ContextItem> items = new ArrayList<ContextItem>();
        items.add(ContextItem.term(selected, true));
        for (int i = 0; items.size() < count; i++) {
            items.add(ContextItem.term(MiniPizza.iri(names[i % names.length]), false));
        }
        return items;
    }

    /**
     * Review 1.144.0 settings-ui: every row of chips took its height from the conversation, where
     * answers and proposal cards appear - twelve chips in the assistant's column left it one line,
     * and with a larger font the chips slid under the header. After two rows they scroll.
     */
    @Test
    void manyChipsLeaveTheConversationItsRoom() throws Exception {
        int[] heights = onEdt(() -> {
            AssistantPanel panel = new AssistantPanel(new TestHost());
            javax.swing.JFrame frame = new javax.swing.JFrame();
            try {
                frame.setContentPane(panel);
                frame.setSize(384, 540);
                frame.addNotify();
                return new int[] {conversationHeight(panel, frame, chips(4)),
                    conversationHeight(panel, frame, chips(12))};
            } finally {
                frame.dispose();
            }
        });

        assertTrue(heights[1] >= heights[0], "4 chips leave " + heights[0] + " px, 12 leave "
                + heights[1] + " px");
    }

    /** A sheet change's notice, as the Sheets tab's assistant column showed it in E4. */
    private static final String SHEET_NOTICE = "Changed Kind in row 4 of pizza-extras (row 3 when"
            + " the assistant read it) to \"named pizza\". Undo in the Sheets tab takes it back"
            + " (edit of pizza-extras row 4 column 3). Edit > Undo does not reach it, and saving"
            + " is yours: Save in the Sheets tab writes the sheet.";

    /**
     * E4 (1.159.0): at the column the Sheets tab gives the assistant on a 1152 x 720 screen
     * (277 x 511), a sheet change's notice - six lines there - and the term lines, sized while
     * the column was taller, left the conversation no height at all: the cards "Ask the
     * assistant for a fix" brings could not be seen. The conversation keeps room for a card
     * before the term lines keep theirs: all the room there is, in a column too short for both.
     */
    @Test
    void aLongNoticeLeavesTheConversationRoomForACard() throws Exception {
        hostSelected = null;
        AssistantSession session = session(Collections.<String>emptyList());
        int[] seen = onEdt(() -> {
            AssistantPanel panel = new AssistantPanel(new TestHost());
            panel.showSession(session);
            javax.swing.JFrame frame = new javax.swing.JFrame();
            try {
                frame.setContentPane(panel);
                frame.addNotify();
                panel.onContextChanged(chips(7));
                column(frame, 277, 900);
                settled(frame);
                painted(panel);
                javax.swing.JSplitPane split = find(panel, javax.swing.JSplitPane.class);
                split.setDividerLocation(300);
                settled(frame);
                column(frame, 277, 511);
                settled(frame);
                panel.onNotice(SHEET_NOTICE);
                settled(frame);
                int[] shortColumn = shares(panel, split);
                column(frame, 277, 620);
                settled(frame);
                int[] roomier = shares(panel, split);
                return new int[] {shortColumn[0], shortColumn[1], roomier[0], roomier[1],
                    panel.getFontMetrics(panel.getFont()).getHeight()};
            } finally {
                frame.dispose();
            }
        });

        int line = seen[4];
        assertTrue(seen[0] > 0 && (seen[0] >= 5 * line || seen[1] == 0), "in 511 px the"
                + " conversation shows " + seen[0] + " px and the term lines " + seen[1]
                + " px; five lines are " + 5 * line + " px");
        assertTrue(seen[2] >= 5 * line && seen[3] > 0, "in 620 px the conversation shows "
                + seen[2] + " px and the term lines " + seen[3] + " px; five lines are "
                + 5 * line + " px");
    }

    /** How much the conversation and the term lines show. */
    private static int[] shares(AssistantPanel panel, javax.swing.JSplitPane split) {
        return new int[] {
            shownHeight(((javax.swing.JScrollPane) split.getBottomComponent()).getViewport(),
                    panel),
            shownHeight(((javax.swing.JScrollPane) split.getTopComponent()).getViewport(), panel)};
    }

    /**
     * E4 (1.159.0): the notice is at most three lines high in the column - a longer one scrolls,
     * all of it kept - and so from its first showing: measured before it had ever been laid out,
     * it wrapped as if it were no wider than its border, thousands of pixels high.
     */
    @Test
    void aLongNoticeScrollsAfterThreeLines() throws Exception {
        hostSelected = null;
        AssistantSession session = session(Collections.<String>emptyList());
        Object[] seen = onEdt(() -> {
            AssistantPanel panel = new AssistantPanel(new TestHost());
            panel.showSession(session);
            javax.swing.JFrame frame = new javax.swing.JFrame();
            try {
                frame.setContentPane(panel);
                frame.addNotify();
                column(frame, 277, 511);
                panel.onNotice(SHEET_NOTICE);
                frame.validate();
                javax.swing.JTextArea notice = area(panel, "notice");
                javax.swing.JScrollPane box = (javax.swing.JScrollPane)
                        SwingUtilities.getAncestorOfClass(javax.swing.JScrollPane.class, notice);
                java.awt.Insets insets = notice.getInsets();
                int line = notice.getFontMetrics(notice.getFont()).getHeight();
                int most = 3 * line + insets.top + insets.bottom;
                javax.swing.JScrollBar bar = box == null ? null : box.getVerticalScrollBar();
                return new Object[] {shownHeight(notice, panel), most, notice.getText(),
                    box != null, bar == null ? 0 : bar.getMaximum() - bar.getVisibleAmount(),
                    box == null ? -1 : box.getViewport().getViewPosition().y};
            } finally {
                frame.dispose();
            }
        });

        int shown = (Integer) seen[0];
        int most = (Integer) seen[1];
        assertTrue(shown > 0 && shown <= most, "the notice shows " + shown + " px; three lines"
                + " are " + most + " px");
        assertEquals(SHEET_NOTICE, seen[2], "the notice keeps all it says");
        assertTrue((Boolean) seen[3], "a longer notice scrolls");
        assertTrue((Integer) seen[4] > 0, "the rest of it is reached by scrolling");
        assertEquals(0, seen[5], "it shows its beginning");
    }

    /** The frame's content this size, the window's borders aside. */
    private static void column(java.awt.Window frame, int width, int height) {
        java.awt.Insets insets = frame.getInsets();
        frame.setSize(width + insets.left + insets.right, height + insets.top + insets.bottom);
        frame.validate();
    }

    /**
     * The panel painted once, as a screen shows it: a split pane shares a resize out by its
     * parts' least heights only once it has been painted.
     */
    private static void painted(javax.swing.JComponent panel) {
        java.awt.image.BufferedImage image = new java.awt.image.BufferedImage(
                Math.max(1, panel.getWidth()), Math.max(1, panel.getHeight()),
                java.awt.image.BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D g = image.createGraphics();
        try {
            panel.paint(g);
        } finally {
            g.dispose();
        }
    }

    /** How much of {@code part} is on screen in {@code root}: every ancestor clips it. */
    private static int shownHeight(Component part, Component root) {
        java.awt.Rectangle shown = new java.awt.Rectangle(0, 0, part.getWidth(), part.getHeight());
        for (Component at = part; at != root && at.getParent() != null; at = at.getParent()) {
            shown.translate(at.getX(), at.getY());
            Container up = at.getParent();
            shown = shown.intersection(new java.awt.Rectangle(0, 0, up.getWidth(), up.getHeight()));
            if (shown.isEmpty()) {
                return 0;
            }
        }
        return shown.height;
    }

    private static void invalidateAll(Component component) {
        component.invalidate();
        if (component instanceof Container) {
            for (Component child : ((Container) component).getComponents()) {
                invalidateAll(child);
            }
        }
    }

    /** The column this wide, the window's borders aside, and laid out once, as one resize is. */
    private static void sized(java.awt.Window frame, int width) {
        java.awt.Insets insets = frame.getInsets();
        frame.setSize(width + insets.left + insets.right, 620 + insets.top + insets.bottom);
        frame.validate();
    }

    /** Everything measured again until nothing changes: a column laid out from scratch. */
    private static void settled(java.awt.Window frame) {
        for (int pass = 0; pass < 3; pass++) {
            invalidateAll(frame);
            frame.validate();
        }
    }

    /** The chips' height, the bottom of the lowest chip, and the chips' scroll bar's maximum. */
    private static int[] chipRows(AssistantPanel panel) {
        javax.swing.JScrollPane scroll = find(find(panel, ChipsPanel.class),
                javax.swing.JScrollPane.class);
        Component view = scroll.getViewport().getView();
        int bottom = 0;
        for (Component chip : ((Container) view).getComponents()) {
            bottom = Math.max(bottom, chip.getY() + chip.getHeight());
        }
        return new int[] {view.getHeight(), bottom, scroll.getVerticalScrollBar().getMaximum()};
    }

    /** Twelve chips in a column built at this width. */
    private int[] freshChipRows(int width) {
        AssistantPanel panel = new AssistantPanel(new TestHost());
        javax.swing.JFrame frame = new javax.swing.JFrame();
        try {
            frame.setContentPane(panel);
            frame.addNotify();
            panel.onContextChanged(chips(12));
            sized(frame, width);
            settled(frame);
            return chipRows(panel);
        } finally {
            frame.dispose();
        }
    }

    /**
     * Review 1.145.0 ui-1: after one resize of the column - Protégé maximised or restored - the
     * chips kept the height they had at the old width. Narrowed, the last chips and their × could
     * not be scrolled to; widened, the bar scrolled into blank space.
     */
    @Test
    void theChipsAreMeasuredAgainAfterOneResize() throws Exception {
        int[][] seen = onEdt(() -> {
            AssistantPanel panel = new AssistantPanel(new TestHost());
            javax.swing.JFrame frame = new javax.swing.JFrame();
            try {
                frame.setContentPane(panel);
                frame.addNotify();
                panel.onContextChanged(chips(12));
                sized(frame, 430);
                settled(frame);
                sized(frame, 280);
                int[] narrowed = chipRows(panel);
                sized(frame, 600);
                int[] widened = chipRows(panel);
                return new int[][] {narrowed, freshChipRows(280), widened, freshChipRows(600)};
            } finally {
                frame.dispose();
            }
        });

        assertTrue(seen[0][0] >= seen[0][1], "at 280 px the chips are " + seen[0][0]
                + " px tall and the last one ends at " + seen[0][1]);
        assertEquals(seen[1][0], seen[0][0], "the chips' height at 280 px, against a fresh layout");
        assertEquals(seen[3][2], seen[2][2],
                "the chips' scroll bar's maximum at 600 px, against a fresh layout");
    }

    /**
     * Review 1.145.0 ui-5, deferred to 1.147.0: a chip about as wide as the column - a long term
     * name, or the scroll bar beside three rows - had its × outside the row, where nobody can
     * reach it. Its name is shortened instead, and the × stays in reach.
     */
    @Test
    void aChipWiderThanTheRowKeepsItsRemoveButtonInReach() throws Exception {
        String name = "ATermNameSoLongThatItsChipIsWiderThanTheWholeAssistantColumnInProtege";
        int[] seen = onEdt(() -> {
            AssistantPanel panel = new AssistantPanel(new TestHost());
            javax.swing.JFrame frame = new javax.swing.JFrame();
            try {
                frame.setContentPane(panel);
                frame.setSize(300, 540);
                frame.addNotify();
                panel.onContextChanged(Arrays.asList(ContextItem.term(selected, true),
                        ContextItem.term(MiniPizza.iri(name), false)));
                frame.validate();
                frame.validate();
                AbstractButton remove = null;
                for (AbstractButton button : buttons(panel)) {
                    if ("\u00d7".equals(button.getText())) {
                        remove = button;
                    }
                }
                javax.swing.JViewport rows = (javax.swing.JViewport) SwingUtilities
                        .getAncestorOfClass(javax.swing.JViewport.class, remove);
                java.awt.Rectangle at = SwingUtilities.convertRectangle(remove.getParent(),
                        remove.getBounds(), rows);
                return new int[] {at.x + at.width, rows.getWidth(), at.width};
            } finally {
                frame.dispose();
            }
        });

        assertTrue(seen[2] > 0, "the x is laid out");
        assertTrue(seen[0] <= seen[1], "the x ends at " + seen[0] + " px in a row " + seen[1]
                + " px wide");
    }

    /** Each chip's × that is below the chips' scrollable area or beyond the row, by its name. */
    private static List<String> removeButtonsOutOfReach(AssistantPanel panel) {
        javax.swing.JViewport port = find(find(panel, ChipsPanel.class),
                javax.swing.JScrollPane.class).getViewport();
        Container rows = (Container) port.getView();
        List<String> out = new ArrayList<String>();
        for (AbstractButton button : buttons(rows)) {
            if (!"×".equals(button.getText())) {
                continue;
            }
            java.awt.Rectangle at = SwingUtilities.convertRectangle(button.getParent(),
                    button.getBounds(), rows);
            if (at.width == 0 || at.x < 0 || at.x + at.width > port.getWidth()
                    || at.y + at.height > rows.getHeight()) {
                out.add(((JLabel) button.getParent().getComponent(0)).getText() + " at y "
                        + at.y + ".." + (at.y + at.height) + ", rows " + rows.getHeight()
                        + " px tall");
            }
        }
        return out;
    }

    /**
     * Review 1.147.0 ui-2: widened in one step - Protégé maximised, the column dragged wider - a
     * long name shortened for the old width grows, and the short chip after it goes down a row.
     * The viewport sized the rows from the old names, so after that one validate the last chips
     * and their × are below the scrollable area. The review saw them stay there because its
     * probe validated again inside the same event; in Protégé the events the resize queued run
     * first. The rows' own resize event makes their viewport revalidate (JViewport's
     * ViewListener), and resizing the rows dropped the preferred size measured from the old
     * names, so the next validate measures the new ones and every × is in reach.
     */
    @Test
    void theLastChipsStayInReachAfterTheColumnWidensInOneStep() throws Exception {
        List<ContextItem> items = Arrays.asList(ContextItem.term(selected, true),
                ContextItem.term(MiniPizza.iri(
                        "ATermNameSoLongThatItsChipIsWiderThanTheWholeAssistantColumnInProtege"),
                        false),
                ContextItem.term(MiniPizza.iri("Pizza"), false),
                ContextItem.term(MiniPizza.iri("HeatTreatmentProcessThatChangesTheMicrostructure"
                        + "OfAMetallicAlloyByControlledHeatingAndCooling"), false),
                ContextItem.term(MiniPizza.iri("Food"), false),
                ContextItem.hierarchy());
        javax.swing.JFrame frame = onEdt(() -> new javax.swing.JFrame());
        try {
            AtomicReference<AssistantPanel> panel = new AtomicReference<AssistantPanel>();
            List<String> at280 = onEdt(() -> {
                panel.set(new AssistantPanel(new TestHost()));
                frame.setContentPane(panel.get());
                frame.addNotify();
                panel.get().onContextChanged(items);
                sized(frame, 280);
                settled(frame);
                List<String> before = removeButtonsOutOfReach(panel.get());
                sized(frame, 384);
                return before;
            });
            // invokeAndWait runs this after the events the layout at 384 px queued.
            List<String> at384 = onEdt(() -> {
                frame.validate();
                return removeButtonsOutOfReach(panel.get());
            });

            assertEquals(Collections.<String>emptyList(), at280, "out of reach at 280 px");
            assertEquals(Collections.<String>emptyList(), at384,
                    "out of reach at 384 px, after the work queued and one more validate");
        } finally {
            onEdt(() -> {
                frame.dispose();
                return null;
            });
        }
    }

    /**
     * M33 (1.160.0): in the column beside the Sheets tab's editor, 269 px wide, the Context row's
     * controls - Add selected, the name box, More and Remove all, with their label - wrapped to
     * three lines. They fit two, each inside the row, and the label is still shown.
     */
    @Test
    void contextRowFitsTwoLinesAt269px() throws Exception {
        String lines = onEdt(() -> {
            AssistantPanel panel = new AssistantPanel(new TestHost());
            javax.swing.JFrame frame = new javax.swing.JFrame();
            try {
                frame.setContentPane(panel);
                frame.addNotify();
                panel.onContextChanged(chips(2));
                sized(frame, 269);
                settled(frame);
                ChipsPanel chips = find(panel, ChipsPanel.class);
                Container controls = (Container) ((java.awt.BorderLayout) chips.getLayout())
                        .getLayoutComponent(java.awt.BorderLayout.SOUTH);
                // A line starts below the last one's lowest control: FlowLayout centres each
                // control in its line, so a label starts lower than the button beside it.
                int rows = 0;
                int lineBottom = Integer.MIN_VALUE;
                StringBuilder outside = new StringBuilder();
                StringBuilder where = new StringBuilder();
                for (Component control : controls.getComponents()) {
                    if (control.getY() >= lineBottom) {
                        rows++;
                        lineBottom = control.getY() + control.getHeight();
                    } else {
                        lineBottom = Math.max(lineBottom, control.getY() + control.getHeight());
                    }
                    where.append(' ').append(control.getClass().getSimpleName())
                            .append(control.getBounds());
                    if (control.getX() + control.getWidth() > controls.getWidth()
                            || control.getY() + control.getHeight() > controls.getHeight()) {
                        outside.append(' ').append(control.getClass().getSimpleName());
                    }
                }
                int labels = labelsShowing(chips, "Context:");
                return rows + " lines, outside:" + outside + "; " + labels + " label; in "
                        + controls.getSize() + ":" + where;
            } finally {
                frame.dispose();
            }
        });

        assertTrue(lines.startsWith("1 lines, outside:; 1 label;")
                || lines.startsWith("2 lines, outside:; 1 label;"), lines);
    }

    @Test
    void theSelectionChipHasNoRemoveButton() throws Exception {
        int removable = onEdt(() -> {
            ChipsPanel chips = new ChipsPanel(new TestHost(), new ChipsPanel.Actions() {
                @Override
                public void remove(ContextItem item) {
                }

                @Override
                public void add(ContextItem item) {
                }

                @Override
                public void removeAllChips() {
                }
            });
            chips.setItems(Arrays.asList(ContextItem.term(selected, true),
                    ContextItem.term(MiniPizza.iri("CheeseTopping"), false)));
            return chips.removeButtonCount();
        });

        assertEquals(1, removable);
    }

    @Test
    void streamedTextAppearsInTheTranscript() throws Exception {
        String text = onEdt(() -> {
            AssistantPanel panel = new AssistantPanel(new TestHost());
            AssistantSession session = session(Arrays.asList("Every ", "pizza."));
            panel.showSession(session);
            session.send("What is it?");
            return panel.transcriptText();
        });

        assertTrue(text.contains("What is it?"), text);
        assertTrue(text.contains("Every pizza."), text);
    }

    @Test
    void aNeedsBarListsFoundNotFoundAndAmbiguous() throws Exception {
        OWLDataFactory factory = pizza.getOWLOntologyManager().getOWLDataFactory();
        pizza.getOWLOntologyManager().addAxiom(pizza, factory.getOWLAnnotationAssertionAxiom(
                factory.getRDFSLabel(), MiniPizza.iri("Country"),
                factory.getOWLLiteral("place")));
        pizza.getOWLOntologyManager().addAxiom(pizza, factory.getOWLAnnotationAssertionAxiom(
                factory.getRDFSLabel(), MiniPizza.iri("City"), factory.getOWLLiteral("place")));
        NameResolver resolver = new NameResolver(pizza);
        List<NameResolver.Resolution> needs = Arrays.asList(resolver.resolve("cheese topping"),
                resolver.resolve("calzone"), resolver.resolve("place"));

        String shown = onEdt(() -> {
            NeedsBar bar = new NeedsBar(found -> { });
            bar.setNeeds(needs);
            return allText(bar);
        });

        assertTrue(shown.contains("Add cheese topping, and ask again"), shown);
        assertTrue(shown.contains("not in this ontology: calzone"), shown);
        assertTrue(shown.contains("ambiguous: place"), shown);
    }

    /**
     * Task 44 (1.160.0): the needs bar's words wrap at the column's width. On one line its button
     * ran past the edge of a narrow column - seen in Protege on pizza's sheet, six terms in a
     * column 277 wide - so the person could not read all the terms the click adds and sends.
     */
    @Test
    void aNeedsBarsWordsWrapAtTheColumnsWidth() throws Exception {
        OWLDataFactory factory = pizza.getOWLOntologyManager().getOWLDataFactory();
        for (int i = 1; i <= 6; i++) {
            pizza.getOWLOntologyManager().addAxiom(pizza, factory.getOWLDeclarationAxiom(
                    factory.getOWLClass(MiniPizza.iri("Needed" + i))));
            pizza.getOWLOntologyManager().addAxiom(pizza, factory.getOWLAnnotationAssertionAxiom(
                    factory.getRDFSLabel(), MiniPizza.iri("Needed" + i),
                    factory.getOWLLiteral("a needed term with a long name " + i)));
        }
        NameResolver resolver = new NameResolver(pizza);
        List<NameResolver.Resolution> needs = new ArrayList<NameResolver.Resolution>();
        for (int i = 1; i <= 6; i++) {
            needs.add(resolver.resolve("a needed term with a long name " + i));
            needs.add(resolver.resolve("a missing term with a long name " + i));
        }

        String cut = onEdt(() -> {
            NeedsBar bar = new NeedsBar(found -> { });
            bar.setNeeds(needs);
            JLabel next = new JLabel("Context:");
            javax.swing.JPanel column = new javax.swing.JPanel(new StackLayout(2));
            column.add(bar);
            column.add(next);
            column.setSize(277, 2000);
            laidOut(column);
            StringBuilder out = new StringBuilder();
            for (javax.swing.JComponent part : wordsIn(bar)) {
                java.awt.Rectangle at = SwingUtilities.convertRectangle(part.getParent(),
                        part.getBounds(), column);
                java.awt.Insets insets = part.getInsets();
                java.awt.FontMetrics metrics = part.getFontMetrics(part.getFont());
                int room = Math.max(1, at.width - insets.left - insets.right);
                // At least this many lines, whatever the wrapping: fewer cannot hold the words.
                int lines = (int) Math.ceil(0.95 * metrics.stringWidth(plain(text(part))) / room);
                if (at.x + at.width > column.getWidth()) {
                    out.append("past the edge: ");
                } else if (at.height - insets.top - insets.bottom
                        < lines * (metrics.getHeight() - 1)) {
                    out.append("too short for its words: ");
                } else if (at.y + at.height > bar.getY() + bar.getHeight()) {
                    out.append("below the bar: ");
                } else {
                    continue;
                }
                out.append(at).append(" preferred ").append(part.getPreferredSize())
                        .append(" lines ").append(lines).append(" of ")
                        .append(metrics.getHeight()).append(": ")
                        .append(plain(text(part))).append('\n');
            }
            if (next.getY() < bar.getY() + bar.getHeight()) {
                out.append("the next part over the bar\n");
            }
            return out.toString();
        });

        assertEquals("", cut, "every word of the bar in the column");
    }

    /**
     * Task 44 (1.160.0): the needs bar's lines start at its left edge, under its button. The
     * button's row was centred and the lines were not, so the box put the lines' left edge near
     * the bar's middle.
     */
    @Test
    void aNeedsBarsLinesStartAtItsLeftEdge() throws Exception {
        OWLDataFactory factory = pizza.getOWLOntologyManager().getOWLDataFactory();
        pizza.getOWLOntologyManager().addAxiom(pizza, factory.getOWLAnnotationAssertionAxiom(
                factory.getRDFSLabel(), MiniPizza.iri("Country"),
                factory.getOWLLiteral("place")));
        pizza.getOWLOntologyManager().addAxiom(pizza, factory.getOWLAnnotationAssertionAxiom(
                factory.getRDFSLabel(), MiniPizza.iri("City"), factory.getOWLLiteral("place")));
        NameResolver resolver = new NameResolver(pizza);
        List<NameResolver.Resolution> needs = Arrays.asList(resolver.resolve("cheese topping"),
                resolver.resolve("calzone"), resolver.resolve("place"));

        String elsewhere = onEdt(() -> {
            NeedsBar bar = new NeedsBar(found -> { });
            bar.setNeeds(needs);
            javax.swing.JPanel column = new javax.swing.JPanel(new StackLayout(2));
            column.add(bar);
            column.setSize(277, 2000);
            laidOut(column);
            int left = bar.getX() + bar.getInsets().left;
            StringBuilder out = new StringBuilder();
            for (javax.swing.JComponent part : wordsIn(bar)) {
                int x = SwingUtilities.convertPoint(part.getParent(), part.getLocation(), column).x;
                if (x != left) {
                    out.append("at ").append(x).append(", not ").append(left).append(": ")
                            .append(plain(text(part))).append('\n');
                }
            }
            return out.toString();
        });

        assertEquals("", elsewhere, "every line at the bar's left edge");
    }

    /**
     * How many labels under {@code container} read {@code text}, visible and laid out with a
     * width: the test's frame is never shown, so none is "showing".
     */
    private static int labelsShowing(Container container, String text) {
        int count = 0;
        for (Component child : container.getComponents()) {
            if (child instanceof JLabel && text.equals(((JLabel) child).getText())
                    && child.isVisible() && child.getWidth() > 0) {
                count++;
            }
            if (child instanceof Container) {
                count += labelsShowing((Container) child, text);
            }
        }
        return count;
    }

    /** Lays out a container that is never shown, and everything in it. */
    private static void laidOut(Container container) {
        container.doLayout();
        for (Component child : container.getComponents()) {
            if (child instanceof Container) {
                laidOut((Container) child);
            }
        }
    }

    /** The labels and buttons under {@code container}. */
    private static List<javax.swing.JComponent> wordsIn(Container container) {
        List<javax.swing.JComponent> out = new ArrayList<javax.swing.JComponent>();
        for (Component child : container.getComponents()) {
            if (child instanceof JLabel || child instanceof AbstractButton) {
                out.add((javax.swing.JComponent) child);
            }
            if (child instanceof Container) {
                out.addAll(wordsIn((Container) child));
            }
        }
        return out;
    }

    private static String text(javax.swing.JComponent part) {
        return part instanceof JLabel ? ((JLabel) part).getText()
                : ((AbstractButton) part).getText();
    }

    /** The words of a label's text, without HTML's tags and escapes. */
    private static String plain(String text) {
        return text.replaceAll("<[^>]*>", "").replace("&lt;", "<").replace("&gt;", ">")
                .replace("&amp;", "&");
    }

    private static String allText(Container container) {
        StringBuilder out = new StringBuilder();
        for (Component child : container.getComponents()) {
            if (child instanceof JLabel) {
                out.append(((JLabel) child).getText()).append('\n');
            } else if (child instanceof AbstractButton) {
                out.append(((AbstractButton) child).getText()).append('\n');
            }
            if (child instanceof Container) {
                out.append(allText((Container) child));
            }
        }
        return out.toString();
    }

    /**
     * A test card (1.159.0, C4) names the file it writes and says how it is asked; accepted, it
     * writes the file and offers an Undo of its own, which removes it.
     */
    @Test
    void aTestCardNamesItsFileAndUndoesIt() throws Exception {
        String reply = "I suggest:\n```ontoboard-proposal\naction: add-test\n"
                + "question: Every kind of vegetarian pizza has some topping\n"
                + "template: Every kind of <class> has some <property>\n"
                + "class: vegetarian pizza\nproperty: hasTopping\n```";
        final java.util.Map<String, String> files = new java.util.LinkedHashMap<String, String>();
        String[] seen = onEdt(() -> {
            AssistantPanel panel = new AssistantPanel(new TestHost());
            AssistantSession session = session(Arrays.asList(reply));
            session.setTestWriter(new de.fizkarlsruhe.ise.ontoboard.assistant.session.TestWriter() {
                @Override
                public Written write(String question, String text) {
                    String path = "src/sparql/" + de.fizkarlsruhe.ise.ontoboard.robot
                            .QuestionTests.fileNameFor(question);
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
            panel.showSession(session);
            session.send("Write a test.");
            ProposalCard card = panel.cards().get(0);
            String offered = card.text();
            boolean undoBefore = card.undoButton().isVisible();
            card.acceptButton().doClick();
            ProposalCard accepted = panel.cards().get(0);
            String afterAccept = accepted.text() + " | undo " + accepted.undoButton().isVisible()
                    + " | files " + files.keySet();
            accepted.undoButton().doClick();
            ProposalCard undone = panel.cards().get(0);
            return new String[] {offered, Boolean.toString(undoBefore), afterAccept,
                undone.text() + " | accept " + undone.acceptButton().isVisible() + " | files "
                        + files.keySet()};
        });
        org.junit.jupiter.api.Assertions.assertAll(
                () -> assertTrue(seen[0].contains(
                        "src/sparql/every_kind_of_vegetarian_pizza_has_some_topping.rq"),
                        "the file named: " + seen[0]),
                () -> assertTrue(seen[0].contains("asserted axioms"), "how it is asked: " + seen[0]),
                () -> assertEquals("false", seen[1], "no Undo before Accept"),
                () -> assertTrue(seen[2].contains("Accepted") && seen[2].contains("undo true")
                        && seen[2].contains(".rq"), "accepted, written, Undo shown: " + seen[2]),
                () -> assertTrue(seen[3].contains("accept true") && seen[3].contains("files []"),
                        "undone: removed, open again: " + seen[3]));
    }

    /**
     * C3 (1.159.0): a reuse card shows the term, where OntoBoard found it and the method, and
     * its Accept says it opens Import terms, whose files stay in the project.
     */
    @Test
    void aReuseCardSaysWhatAcceptOpens() throws Exception {
        String reply = "I suggest:\n```ontoboard-proposal\naction: reuse\n"
                + "term: http://example.org/kitchen#pizza_topping\nmethod: MIREOT\n```";
        String[] seen = onEdt(() -> {
            AssistantPanel panel = new AssistantPanel(new TestHost());
            AssistantSession session = session(Arrays.asList(reply));
            session.addContext(de.fizkarlsruhe.ise.ontoboard.assistant.context.ContextItem
                    .candidates(Arrays.asList(new de.fizkarlsruhe.ise.ontoboard.assistant.reuse.ReuseCandidates.Candidate(
                                "pizza topping", "http://example.org/kitchen#pizza_topping", "Class",
                                "A food put on a pizza base.", "https://example.org/kitchen.owl",
                                de.fizkarlsruhe.ise.ontoboard.assistant.reuse.ReuseCandidates.Where.LOADED))));
            panel.showSession(session);
            session.send("Which terms could be reused?");
            ProposalCard card = panel.cards().get(0);
            return new String[] {card.text(), String.valueOf(card.acceptButton()
                    .getToolTipText())};
        });
        org.junit.jupiter.api.Assertions.assertAll(
                () -> assertTrue(seen[0].contains("pizza topping"), seen[0]),
                () -> assertTrue(seen[0].contains("<http://example.org/kitchen#pizza_topping>"),
                        seen[0]),
                () -> assertTrue(seen[0].contains("https://example.org/kitchen.owl"), seen[0]),
                () -> assertTrue(seen[0].contains("MIREOT"), seen[0]),
                () -> assertTrue(seen[1].contains("Import terms"), seen[1]),
                () -> assertTrue(seen[1].contains("files"), seen[1]));
    }

    /**
     * 1.160.0, M14: a reuse card says what its method brings in words - BOT the term with all it
     * says about its ancestors, often hundreds of axioms - not the method's name alone.
     */
    @Test
    void aReuseCardSaysWhatBotBrings() throws Exception {
        String reply = "I suggest:\n```ontoboard-proposal\naction: reuse\n"
                + "term: http://example.org/kitchen#pizza_topping\nmethod: BOT\n```";
        String text = onEdt(() -> {
            AssistantPanel panel = new AssistantPanel(new TestHost());
            AssistantSession session = session(Arrays.asList(reply));
            session.addContext(de.fizkarlsruhe.ise.ontoboard.assistant.context.ContextItem
                    .candidates(Arrays.asList(new de.fizkarlsruhe.ise.ontoboard.assistant.reuse.ReuseCandidates.Candidate(
                                "pizza topping", "http://example.org/kitchen#pizza_topping", "Class",
                                "A food put on a pizza base.", "https://example.org/kitchen.owl",
                                de.fizkarlsruhe.ise.ontoboard.assistant.reuse.ReuseCandidates.Where.LOADED))));
            panel.showSession(session);
            session.send("Which terms could be reused?");
            return panel.cards().get(0).text();
        });

        assertTrue(text.contains("everything it says about its ancestors"), text);
        assertTrue(text.contains("BOT"), text);
    }

    /** C3 (1.159.0): a pattern's term: its Accept opens the pattern library at the pattern. */
    @Test
    void aLibraryCardSaysItOpensThePatternLibrary() throws Exception {
        String reply = "I suggest:\n```ontoboard-proposal\naction: reuse\n"
                + "term: http://example.org/price#Price\n```";
        String[] seen = onEdt(() -> {
            AssistantPanel panel = new AssistantPanel(new TestHost());
            AssistantSession session = session(Arrays.asList(reply));
            session.addContext(de.fizkarlsruhe.ise.ontoboard.assistant.context.ContextItem
                    .candidates(Arrays.asList(new de.fizkarlsruhe.ise.ontoboard.assistant.reuse.ReuseCandidates.Candidate("price",
                                "http://example.org/price#Price", "Class", null, "price",
                                de.fizkarlsruhe.ise.ontoboard.assistant.reuse.ReuseCandidates.Where.LIBRARY))));
            panel.showSession(session);
            session.send("Which terms could be reused?");
            ProposalCard card = panel.cards().get(0);
            return new String[] {card.text(), String.valueOf(card.acceptButton()
                    .getToolTipText())};
        });
        org.junit.jupiter.api.Assertions.assertAll(
                () -> assertTrue(seen[0].contains("in the pattern library: price"), seen[0]),
                () -> assertTrue(seen[1].contains("pattern library"), seen[1]),
                () -> org.junit.jupiter.api.Assertions.assertFalse(
                        seen[0].contains("Import terms brings it"), seen[0]));
    }

    /**
     * R7 (1.159.0), from the Claude probe: Accept all leaves reuse cards out - each opens Import
     * terms - so an answer of two reuse cards has no bar offering it, nor one Edit > Undo.
     */
    @Test
    void twoReuseCardsHaveNoAcceptAll() throws Exception {
        String reply = "I suggest:\n```ontoboard-proposal\naction: reuse\n"
                + "term: http://example.org/kitchen#pizza_topping\n```\n"
                + "```ontoboard-proposal\naction: reuse\n"
                + "term: http://example.org/kitchen#has_topping\nmethod: MIREOT\n```";
        String[] seen = onEdt(() -> {
            AssistantPanel panel = new AssistantPanel(new TestHost());
            AssistantSession session = session(Arrays.asList(reply));
            session.addContext(de.fizkarlsruhe.ise.ontoboard.assistant.context.ContextItem
                    .candidates(Arrays.asList(
                            new de.fizkarlsruhe.ise.ontoboard.assistant.reuse.ReuseCandidates.Candidate("pizza topping",
                                    "http://example.org/kitchen#pizza_topping", "Class",
                                    "A food put on a pizza base.",
                                    "https://example.org/kitchen.owl", de.fizkarlsruhe.ise.ontoboard.assistant.reuse.ReuseCandidates.Where.LOADED),
                            new de.fizkarlsruhe.ise.ontoboard.assistant.reuse.ReuseCandidates.Candidate("has topping",
                                    "http://example.org/kitchen#has_topping", "Object property",
                                    "A pizza's relation to what is put on it.",
                                    "https://example.org/kitchen.owl", de.fizkarlsruhe.ise.ontoboard.assistant.reuse.ReuseCandidates.Where.LOADED))));
            panel.showSession(session);
            session.send("Which terms could be reused?");
            return barOf(panel);
        });
        org.junit.jupiter.api.Assertions.assertAll(
                () -> assertEquals("2", seen[0], "two reuse cards"),
                () -> org.junit.jupiter.api.Assertions.assertFalse(
                        seen[1].contains("changes in this answer"), seen[1]),
                () -> assertEquals("", seen[2], "no Accept all, no Reject all"));
    }

    /**
     * R7 (1.159.0): Accept all leaves test cards out too - a test is a file, which Edit > Undo
     * does not take back - so two test cards have no bar either.
     */
    @Test
    void twoTestCardsHaveNoAcceptAll() throws Exception {
        String reply = "I suggest:\n```ontoboard-proposal\naction: add-test\n"
                + "question: Every kind of vegetarian pizza has some topping\n"
                + "template: Every kind of <class> has some <property>\n"
                + "class: vegetarian pizza\nproperty: hasTopping\n```\n"
                + "```ontoboard-proposal\naction: add-test\n"
                + "question: Every kind of Margherita has some topping\n"
                + "template: Every kind of <class> has some <property>\n"
                + "class: Margherita\nproperty: hasTopping\n```";
        String[] seen = onEdt(() -> {
            AssistantPanel panel = new AssistantPanel(new TestHost());
            AssistantSession session = session(Arrays.asList(reply));
            panel.showSession(session);
            session.send("Write tests.");
            return barOf(panel);
        });
        org.junit.jupiter.api.Assertions.assertAll(
                () -> assertEquals("2", seen[0], "two test cards"),
                () -> org.junit.jupiter.api.Assertions.assertFalse(
                        seen[1].contains("changes in this answer"), seen[1]),
                () -> assertEquals("", seen[2], "no Accept all, no Reject all"));
    }

    /** How many cards, what the conversation says, and the "... all" buttons a person sees. */
    private static String[] barOf(AssistantPanel panel) {
        ConversationPanel conversation = find(panel, ConversationPanel.class);
        StringBuilder all = new StringBuilder();
        for (AbstractButton button : buttons(conversation)) {
            if (button.getText().endsWith(" all") && shown(button, conversation)) {
                all.append(button.getText()).append(';');
            }
        }
        return new String[] {String.valueOf(panel.cards().size()), conversation.text(),
            all.toString()};
    }

    /**
     * More offers the project's competency questions (1.159.0, C4): which the ontology cannot
     * answer yet, asked with their states.
     */
    @Test
    void moreOffersTheQuestions() throws Exception {
        String item = onEdt(() -> {
            AssistantPanel panel = new AssistantPanel(new TestHost());
            for (javax.swing.JMenuItem offered : panel.chips().scopeItems()) {
                if (offered.getText().startsWith("Competency questions")) {
                    offered.doClick();
                    return offered.getText();
                }
            }
            return null;
        });
        assertTrue(item != null, "a Competency questions item in More");
        assertEquals(1, questionsAsked, "it asks about them");
    }

    /** N4 (1.159.0, C6): More offers What next?, the project's next step worded. */
    @Test
    void moreOffersWhatNext() throws Exception {
        String item = onEdt(() -> {
            AssistantPanel panel = new AssistantPanel(new TestHost());
            for (javax.swing.JMenuItem offered : panel.chips().scopeItems()) {
                if (offered.getText().startsWith("What next?")) {
                    offered.doClick();
                    return offered.getText();
                }
            }
            return null;
        });
        assertTrue(item != null, "a What next? item in More");
        assertEquals(1, whatNextAsked, "it asks what comes next");
    }

    /**
     * Task 44 (1.160.0): a term opens at its first line. Each line is a text area, and the caret
     * of a new one, put in place after the area was made, scrolled the lines to itself: the last
     * line won, and a term showed its last line with the first ones out of sight - seen in
     * Protege on pizza's Pizza, in a column with room for one line.
     */
    @Test
    void aTermOpensAtItsFirstLine() throws Exception {
        javax.swing.JFrame frame = onEdt(() -> new javax.swing.JFrame("A term's first line"));
        try {
            AssistantPanel panel = shownIn(frame);
            javax.swing.JViewport port = linesPort(panel);

            refreshed(panel, frame);

            overflowing(port);
            assertEquals(0, (int) onEdt(() -> port.getViewPosition().y),
                    "the first line is at the top");
        } finally {
            disposed(frame);
        }
    }

    /** Task 44 (1.160.0): an edit refreshes the lines; they stay where they were being read. */
    @Test
    void theSameTermKeepsWhereItsLinesWereRead() throws Exception {
        javax.swing.JFrame frame = onEdt(() -> new javax.swing.JFrame("The same term again"));
        try {
            AssistantPanel panel = shownIn(frame);
            javax.swing.JViewport port = linesPort(panel);
            refreshed(panel, frame);
            overflowing(port);
            scrolledTo(port, 7);

            refreshed(panel, frame);

            assertEquals(7, (int) onEdt(() -> port.getViewPosition().y),
                    "where the person had scrolled to");
        } finally {
            disposed(frame);
        }
    }

    /** Task 44 (1.160.0): another term starts at its first line, wherever the last one was. */
    @Test
    void anotherTermStartsAtItsFirstLine() throws Exception {
        javax.swing.JFrame frame = onEdt(() -> new javax.swing.JFrame("Another term"));
        try {
            AssistantPanel panel = shownIn(frame);
            javax.swing.JViewport port = linesPort(panel);
            refreshed(panel, frame);
            overflowing(port);
            scrolledTo(port, 7);

            hostSelected = MiniPizza.iri("Margherita");
            refreshed(panel, frame);

            assertEquals(0, (int) onEdt(() -> port.getViewPosition().y),
                    "the other term's first line is at the top");
        } finally {
            disposed(frame);
        }
    }

    /**
     * Task 44 (1.160.0): the conversation follows the newest while the person is at its end,
     * also when a card's check comes after the answer and makes the card taller. It stayed where
     * it was, so the newest card's Accept and Reject went out of view below the check's words -
     * seen in Protege with Claude's card on the inconsistent pizza.
     */
    @Test
    void aCheckThatComesAfterTheAnswerKeepsTheConversationAtItsEnd() throws Exception {
        String reply = "```ontoboard-proposal\naction: add-axiom\n"
                + "axiom: Margherita SubClassOf 'vegetarian pizza'\n```";
        AssistantSession session = session(Arrays.asList(reply));
        List<Runnable> queued = new ArrayList<Runnable>();
        session.setCheckExecutor(queued::add);
        session.setReasoner(de.fizkarlsruhe.ise.ontoboard.robot.Reasoners.Choice.HERMIT
                .newFactory(), "HermiT");
        javax.swing.JFrame frame = onEdt(() -> new javax.swing.JFrame("A check that comes later"));
        try {
            AssistantPanel panel = onEdt(() -> {
                AssistantPanel built = new AssistantPanel(new TestHost());
                built.showSession(session);
                frame.setContentPane(built);
                frame.setSize(300, 640);
                frame.setVisible(true);
                return built;
            });
            settle();
            for (int turn = 1; turn <= 3; turn++) {
                onEdt(() -> {
                    session.send("One axiom, as a card.");
                    return null;
                });
                settle();
                if (turn < 3) {
                    checked(queued);
                }
            }
            javax.swing.JViewport port = (javax.swing.JViewport) onEdt(
                    () -> find(panel, ConversationPanel.class).getParent());
            overflowing(port);
            assertEquals("at its end", onEdt(() -> end(port)), "the answer has come");

            checked(queued);

            assertEquals("at its end", onEdt(() -> end(port)), "its card's check has come");
        } finally {
            disposed(frame);
        }
    }

    /**
     * Task 44 (1.160.0): a person reading higher up stays there when a card's check comes - the
     * check's words no longer scroll the conversation to themselves.
     */
    @Test
    void aCheckThatComesWhileThePersonReadsHigherUpLeavesThemThere() throws Exception {
        String reply = "```ontoboard-proposal\naction: add-axiom\n"
                + "axiom: Margherita SubClassOf 'vegetarian pizza'\n```";
        AssistantSession session = session(Arrays.asList(reply));
        List<Runnable> queued = new ArrayList<Runnable>();
        session.setCheckExecutor(queued::add);
        session.setReasoner(de.fizkarlsruhe.ise.ontoboard.robot.Reasoners.Choice.HERMIT
                .newFactory(), "HermiT");
        javax.swing.JFrame frame = onEdt(() -> new javax.swing.JFrame("Reading higher up"));
        try {
            AssistantPanel panel = onEdt(() -> {
                AssistantPanel built = new AssistantPanel(new TestHost());
                built.showSession(session);
                frame.setContentPane(built);
                frame.setSize(300, 640);
                frame.setVisible(true);
                return built;
            });
            settle();
            for (int turn = 1; turn <= 3; turn++) {
                onEdt(() -> {
                    session.send("One axiom, as a card.");
                    return null;
                });
                settle();
                if (turn < 3) {
                    checked(queued);
                }
            }
            javax.swing.JViewport port = (javax.swing.JViewport) onEdt(
                    () -> find(panel, ConversationPanel.class).getParent());
            overflowing(port);
            onEdt(() -> {
                port.setViewPosition(new java.awt.Point(0, 40));
                return null;
            });
            settle();
            assertEquals(40, (int) onEdt(() -> port.getViewPosition().y), "reading at 40");

            checked(queued);

            assertEquals(40, (int) onEdt(() -> port.getViewPosition().y),
                    "still where the person reads");
        } finally {
            disposed(frame);
        }
    }

    /**
     * Task 44 (1.160.0): the person's own drag still scrolls the conversation - selecting an
     * answer past the edge of what shows - though its text's carets no longer scroll it on
     * their own.
     */
    @Test
    void aDragPastTheConversationsEdgeStillScrollsIt() throws Exception {
        StringBuilder reply = new StringBuilder();
        for (int i = 1; i <= 40; i++) {
            reply.append("Line ").append(i).append(" of a long answer.\n");
        }
        AssistantSession session = session(Arrays.asList(reply.toString()));
        javax.swing.JFrame frame = onEdt(() -> new javax.swing.JFrame("A drag past the edge"));
        try {
            AssistantPanel panel = onEdt(() -> {
                AssistantPanel built = new AssistantPanel(new TestHost());
                built.showSession(session);
                frame.setContentPane(built);
                frame.setSize(300, 640);
                frame.setVisible(true);
                return built;
            });
            settle();
            onEdt(() -> {
                session.send("A long answer.");
                return null;
            });
            settle();
            javax.swing.JViewport port = (javax.swing.JViewport) onEdt(
                    () -> find(panel, ConversationPanel.class).getParent());
            javax.swing.JTextArea answer = onEdt(() -> startingWith(port.getView(), "Line 1 "));
            org.junit.jupiter.api.Assertions.assertNotNull(answer, "the answer's text");
            int top = onEdt(() -> {
                int y = SwingUtilities.convertPoint(answer, 0, 0, port.getView()).y;
                port.setViewPosition(new java.awt.Point(0, y));
                return y;
            });
            settle();
            assertEquals(top, (int) onEdt(() -> port.getViewPosition().y), "at the answer's top");

            onEdt(() -> {
                int below = port.getViewRect().y + port.getViewRect().height + 40
                        - SwingUtilities.convertPoint(answer, 0, 0, port.getView()).y;
                answer.dispatchEvent(mouse(answer, java.awt.event.MouseEvent.MOUSE_PRESSED, 5));
                answer.dispatchEvent(mouse(answer, java.awt.event.MouseEvent.MOUSE_DRAGGED,
                        below));
                return null;
            });
            settle();
            int after = onEdt(() -> port.getViewPosition().y);
            onEdt(() -> {
                answer.dispatchEvent(mouse(answer, java.awt.event.MouseEvent.MOUSE_RELEASED, 5));
                return null;
            });

            assertTrue(after > top, "the drag scrolled the conversation from " + top + " to "
                    + after);
        } finally {
            disposed(frame);
        }
    }

    /** The left button's press, drag or release at {@code y} in {@code area}. */
    private static java.awt.event.MouseEvent mouse(Component area, int id, int y) {
        return new java.awt.event.MouseEvent(area, id, System.currentTimeMillis(),
                java.awt.event.InputEvent.BUTTON1_DOWN_MASK, 10, y, 1, false,
                id == java.awt.event.MouseEvent.MOUSE_DRAGGED
                        ? java.awt.event.MouseEvent.NOBUTTON
                        : java.awt.event.MouseEvent.BUTTON1);
    }

    /** The first text area under {@code root} whose words start so. */
    private static javax.swing.JTextArea startingWith(Component root, String start) {
        if (root instanceof javax.swing.JTextArea
                && ((javax.swing.JTextArea) root).getText().startsWith(start)) {
            return (javax.swing.JTextArea) root;
        }
        if (root instanceof Container) {
            for (Component child : ((Container) root).getComponents()) {
                javax.swing.JTextArea found = startingWith(child, start);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    /** The one check that waits, run on the event thread, as the session hands its result. */
    private static void checked(List<Runnable> queued) throws Exception {
        assertEquals(1, queued.size(), "one check waits");
        onEdt(() -> {
            queued.remove(0).run();
            return null;
        });
        settle();
    }

    /** "at its end", the newest card's Accept shown whole; or where the conversation is. */
    private static String end(javax.swing.JViewport port) {
        java.awt.Rectangle shown = port.getViewRect();
        Container view = (Container) port.getView();
        AbstractButton accept = null;
        for (AbstractButton button : buttons(view)) {
            if ("Accept".equals(button.getText())) {
                accept = button;
            }
        }
        java.awt.Rectangle at = accept == null ? null : SwingUtilities.convertRectangle(
                accept.getParent(), accept.getBounds(), view);
        int below = view.getHeight() - (shown.y + shown.height);
        if (below <= 0 && at != null && shown.contains(at)) {
            return "at its end";
        }
        return "showing " + shown.y + ".." + (shown.y + shown.height) + " of " + view.getHeight()
                + " (" + below + " px below), the newest Accept at "
                + (at == null ? "none" : at.y + ".." + (at.y + at.height));
    }

    /** The panel shown in a window too short for its term's lines. */
    private AssistantPanel shownIn(javax.swing.JFrame frame) throws Exception {
        AssistantSession session = session(Collections.<String>emptyList());
        AssistantPanel panel = onEdt(() -> {
            AssistantPanel built = new AssistantPanel(new TestHost());
            built.showSession(session);
            frame.setContentPane(built);
            frame.setSize(300, 440);
            frame.setVisible(true);
            return built;
        });
        settle();
        return panel;
    }

    /**
     * Refreshed as a selection or an edit refreshes it, and laid out before the new lines' carets
     * have their say - as in Protege, where the header's new words had the layout queued first.
     */
    private static void refreshed(AssistantPanel panel, javax.swing.JFrame frame)
            throws Exception {
        onEdt(() -> {
            panel.refresh();
            frame.validate();
            return null;
        });
        settle();
    }

    /** Runs what the event thread was given: a new caret puts itself in place later. */
    private static void settle() throws Exception {
        for (int round = 0; round < 5; round++) {
            onEdt(() -> null);
        }
    }

    /** The lines need more room than they have, or where they start says nothing. */
    private static void overflowing(javax.swing.JViewport port) throws Exception {
        int lacking = onEdt(() -> port.getView().getHeight() - port.getExtentSize().height);
        assertTrue(lacking > 20, "the lines' room is short of what they need by " + lacking
                + " px, not more than 20");
    }

    private static void scrolledTo(javax.swing.JViewport port, int y) throws Exception {
        onEdt(() -> {
            port.setViewPosition(new java.awt.Point(0, y));
            return null;
        });
        assertEquals(y, (int) onEdt(() -> port.getViewPosition().y), "scrolled to " + y);
    }

    private static javax.swing.JViewport linesPort(AssistantPanel panel) throws Exception {
        java.lang.reflect.Field kept = AssistantPanel.class.getDeclaredField("lines");
        kept.setAccessible(true);
        return (javax.swing.JViewport) ((Component) kept.get(panel)).getParent();
    }

    private static void disposed(javax.swing.JFrame frame) throws Exception {
        onEdt(() -> {
            frame.dispose();
            return null;
        });
    }
}

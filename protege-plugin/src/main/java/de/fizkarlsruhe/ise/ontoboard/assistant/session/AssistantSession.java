package de.fizkarlsruhe.ise.ontoboard.assistant.session;

import de.fizkarlsruhe.ise.ontoboard.assistant.chat.Assembled;
import de.fizkarlsruhe.ise.ontoboard.assistant.chat.NameResolver;
import de.fizkarlsruhe.ise.ontoboard.assistant.chat.NeedBlock;
import de.fizkarlsruhe.ise.ontoboard.assistant.chat.RenderedItem;
import de.fizkarlsruhe.ise.ontoboard.assistant.chat.RequestAssembler;
import de.fizkarlsruhe.ise.ontoboard.assistant.chat.Turn;
import de.fizkarlsruhe.ise.ontoboard.assistant.connect.ChatRequest;
import de.fizkarlsruhe.ise.ontoboard.assistant.connect.Connection;
import de.fizkarlsruhe.ise.ontoboard.assistant.connect.ConnectionKind;
import de.fizkarlsruhe.ise.ontoboard.assistant.connect.ModelCallException;
import de.fizkarlsruhe.ise.ontoboard.assistant.connect.ModelClient;
import de.fizkarlsruhe.ise.ontoboard.assistant.connect.ModelClients;
import de.fizkarlsruhe.ise.ontoboard.assistant.connect.Reply;
import de.fizkarlsruhe.ise.ontoboard.assistant.context.AssistantRendering;
import de.fizkarlsruhe.ise.ontoboard.assistant.context.ContextBuilder;
import de.fizkarlsruhe.ise.ontoboard.assistant.context.ContextItem;
import de.fizkarlsruhe.ise.ontoboard.assistant.context.Problems;
import de.fizkarlsruhe.ise.ontoboard.assistant.context.TermLine;
import de.fizkarlsruhe.ise.ontoboard.assistant.context.Tokens;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.Proposal;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.ProposalBlock;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.ProposalChanges;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.ProposalCheck;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.ProposalValidator;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.ProposedStep;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.ProposedTerms;
import de.fizkarlsruhe.ise.ontoboard.assistant.reuse.ReuseCandidates;
import de.fizkarlsruhe.ise.ontoboard.assistant.roles.FixedRules;
import de.fizkarlsruhe.ise.ontoboard.assistant.roles.RoleLibrary;
import de.fizkarlsruhe.ise.ontoboard.reason.BoundedReasoning;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.EntityType;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyChange;
import org.semanticweb.owlapi.model.OWLOntologyCreationException;
import org.semanticweb.owlapi.model.OWLOntologyID;
import org.semanticweb.owlapi.model.OWLOntologyManager;
import org.semanticweb.owlapi.model.parameters.Imports;
import org.semanticweb.owlapi.reasoner.OWLReasonerFactory;

/**
 * One conversation about one ontology: its context chips, its turns, and every check made before
 * anything leaves the machine.
 *
 * <p>The ontology changes in one place only: {@link #accept}, which the person presses on a
 * proposal card. It validates the proposal again against the ontology as it is now, builds one
 * change list, and hands it to the {@link ProposalApplier}; nothing else here writes.
 *
 * <p>Before a request is sent, in this order: a connection must be set up; a project marked
 * "local models only" refuses a connection that is not local; an Ollama connection refuses a
 * request bigger than its context length, rather than letting Ollama cut it silently; and the
 * first request of the session to a cloud model is confirmed by the person. Each refusal is a
 * notice and nothing is sent.
 *
 * <p>Threads: every method is called on the UI executor, the context is rendered there (the OWL
 * API is not safe to read while Protégé edits), only the model call runs on the background
 * executor, and every delta comes back through the UI executor in order.
 */
public final class AssistantSession {

    private final OntologyAccess access;
    private final Executor background;
    private final Executor ui;
    private final List<SessionListener> listeners = new CopyOnWriteArrayList<SessionListener>();

    private static final org.slf4j.Logger LOGGER =
            org.slf4j.LoggerFactory.getLogger(AssistantSession.class);
    private final List<ContextItem> added = new ArrayList<ContextItem>();
    /** The chips the last sentence sent with "Write as OWL…" added; the next one replaces them. */
    private final List<ContextItem> sentenceChips = new ArrayList<ContextItem>();
    private final List<Turn> turns = new ArrayList<Turn>();

    private ClientFactory clientFactory = ModelClients::create;
    private Confirmer confirmer;
    private Connection connection;
    private String apiKey = "";
    private String roleName = "Ontology expert";
    private String roleText = RoleLibrary.shipped("ontology-expert");

    /** Writes a test card's file (1.159.0, C4); null where no project can be written. */
    private TestWriter testWriter;

    /**
     * The test cards whose file was there at Accept, with the same test (1.160.0, M30): their
     * Undo leaves the file, which the card did not write.
     */
    private final Set<Integer> testsThereBefore = new HashSet<Integer>();

    public void setTestWriter(TestWriter testWriter) {
        this.testWriter = testWriter;
    }

    /** The window's open sheet editor, or null (1.159.0, C5): where a sheet card is made. */
    private java.util.function.Supplier<SheetEditing> sheets = () -> null;

    /** What offers to open the Sheets tab for a sheet card; none in a test (1.159.0, C5). */
    private SheetOpener sheetOpener;

    /** Where sheet cards are checked and made: the window's open sheet editor (1.159.0, C5). */
    public void setSheets(java.util.function.Supplier<SheetEditing> sheets) {
        this.sheets = sheets == null ? () -> null : sheets;
    }

    /** What offers to open the Sheets tab when a sheet card is accepted with none open. */
    public void setSheetOpener(SheetOpener opener) {
        this.sheetOpener = opener;
    }

    /** The open sheet editor, or null - also when asking for it failed. */
    private SheetEditing openSheets() {
        try {
            return sheets.get();
        } catch (RuntimeException failed) {
            return null;
        }
    }

    /** The editor's check of sheet cards; null with none open (1.159.0, C5). */
    private static ProposalValidator.SheetCheck sheetCheck(final SheetEditing editor,
            final Turn turn) {
        return editor == null ? null
                : card -> editor.check(SheetChange.of(card, rowsRead(turn)));
    }

    /** The rows a turn's sheet chips read (E1, 1.159.0); none for no turn. */
    private static Map<String, Object> rowsRead(Turn turn) {
        return turn == null ? Collections.<String, Object>emptyMap() : turn.getRowsRead();
    }

    /**
     * Accepts a sheet card (1.159.0, C5): checked again and made by the open sheet editor, as one
     * change its Undo takes back; nothing is written until the person saves. With no editor open
     * it offers to open the Sheets tab, and the card stays open.
     */
    private void acceptSheet(Turn turn, Proposal now) {
        SheetEditing editor = openSheets();
        if (editor == null) {
            offerTheSheetsTab();
            return;
        }
        String refused = editor.applyAll(Collections.singletonList(SheetChange.of(now,
                rowsRead(turn))));
        if (refused != null) {
            update(turn, now.invalid(refused));
            return;
        }
        update(turn, now.withStatus(Proposal.Status.ACCEPTED));
        notice(madeInTheSheets(editor));
    }

    /**
     * Several sheet cards, made as one change of the sheet editor's (1.159.0, C5).
     *
     * @return null when they were made; else why nothing was
     */
    private String acceptSheets(Turn turn, List<Proposal> cards) {
        SheetEditing editor = openSheets();
        if (editor == null) {
            offerTheSheetsTab();
            return SheetEditing.NONE_OPEN;
        }
        List<SheetChange> changes = new ArrayList<SheetChange>();
        for (Proposal card : cards) {
            SheetChange change = SheetChange.of(card, rowsRead(turn));
            // The one that no longer fits says so on its card.
            String refused = editor.check(change);
            if (refused != null) {
                update(turn, card.invalid(refused));
                return "Nothing was changed: \"" + card.describe() + "\" no longer fits. "
                        + refused;
            }
            changes.add(change);
        }
        String refused = editor.applyAll(changes);
        if (refused != null) {
            return refused;
        }
        long at = System.currentTimeMillis();
        for (Proposal card : cards) {
            update(turn, card.acceptedTogether(cards.size(), at));
        }
        notice(madeInTheSheets(editor));
        return null;
    }

    /** No sheet editor is open: the person is asked whether to open the Sheets tab. */
    private void offerTheSheetsTab() {
        boolean opened;
        try {
            opened = sheetOpener != null && sheetOpener.offerToOpen(SheetEditing.NONE_OPEN);
        } catch (RuntimeException failed) {
            notice("The OntoBoard Sheets tab could not be opened: " + failed.getMessage());
            return;
        }
        notice(opened ? "The OntoBoard Sheets tab is open: accept the card again once it shows"
                + " the sheet." : SheetEditing.NONE_OPEN);
    }

    /** What a sheet card's Accept says: what it did, how to take it back, and who saves. */
    /**
     * A card's sheet change was taken back by the Sheets tab's Undo (1.160.0, M36): said in place
     * of the notice that said it was made. The card stays as it is.
     */
    public void takenBackInTheSheets(String what) {
        if (what != null && !what.trim().isEmpty()) {
            notice("Taken back in the Sheets tab: " + what.trim() + ".");
        }
    }

    private static String madeInTheSheets(SheetEditing editor) {
        return (editor.lastChange() + " " + editor.undoHint()).trim() + " Edit > Undo does not"
                + " reach it, and saving is yours: Save in the Sheets tab writes the sheet.";
    }

    /** What opens Import terms for an accepted reuse card (1.159.0, C3); none in a test. */
    private ImportRunner importRunner;

    /**
     * The terms of this conversation's accepted reuse cards that the imports closure does not
     * declare (1.159.0, C6): Import terms was pressed, and the import is not made - or not loaded
     * yet. A term the project imported already is not one, nor is a card still open.
     */
    public List<String> importsNotMade() {
        List<String> labels = new ArrayList<String>();
        OWLOntology ontology = access.ontology();
        for (Turn turn : turns()) {
            for (Proposal card : turn.getProposals()) {
                ReuseCandidates.Candidate found = card.getReuse().getCandidate();
                if (card.getAction() != Proposal.Action.REUSE
                        || card.getStatus() != Proposal.Status.ACCEPTED || found == null
                        || card.getReuse().isImportedAlready()) {
                    continue;
                }
                boolean declared = ontology != null && !ontology.getEntitiesInSignature(
                        IRI.create(found.getIri()), Imports.INCLUDED).isEmpty();
                if (!declared && !labels.contains(found.getLabel())) {
                    labels.add(found.getLabel());
                }
            }
        }
        return labels;
    }

    /** What runs an accepted step card's action (1.159.0, C6); none in a test. */
    private ActionRunner actionRunner;

    public void setActionRunner(ActionRunner actionRunner) {
        this.actionRunner = actionRunner;
    }

    public void setImportRunner(ImportRunner importRunner) {
        this.importRunner = importRunner;
    }

    /**
     * Accepts a step card (1.159.0, C6): its step's action run as its button runs it - Build,
     * Release, a term shown - through the view's runner. The card is accepted once it ran; a run
     * refused leaves it open. What the step does is its own: Edit > Undo does not take it back.
     */
    private void acceptStep(Turn turn, Proposal now) {
        Proposal ready = new ProposalValidator(access.ontology())
                .withSteps(turn == null ? null : turn.getSteps()).validate(now);
        if (ready.getStatus() != Proposal.Status.OFFERED) {
            update(turn, ready);
            return;
        }
        ProposedStep step = ready.getStep();
        String label = buttonWords(step);
        if (actionRunner == null) {
            notice("This view cannot run \"" + label + "\"; nothing was run.");
            return;
        }
        String refused;
        try {
            refused = actionRunner.run(step.getAction());
        } catch (RuntimeException failed) {
            refused = failed.getMessage() == null ? failed.toString() : failed.getMessage();
        }
        if (refused != null) {
            notice("\"" + label + "\" did not run: " + refused + " The card stays open.");
            return;
        }
        update(turn, ready.withStatus(Proposal.Status.ACCEPTED));
        notice("Ran \"" + label + "\" for \"" + step.getTitle() + "\", as its menu item does:"
                + " it says what it did. Edit > Undo does not take a run back.");
    }

    /** "Build" for "Build...": a button's words, without the dots of an item that asks more. */
    private static String buttonWords(ProposedStep step) {
        String label = step.getActionLabel() == null ? step.getTitle() : step.getActionLabel();
        return label == null ? "the step" : label.replaceAll("(\\.\\.\\.|\u2026)$", "").trim();
    }

    /** The words with a capital first letter, to begin a notice. */
    private static String capital(String words) {
        return words.isEmpty() ? words : Character.toUpperCase(words.charAt(0))
                + words.substring(1);
    }

    /**
     * Accepts a reuse card (1.159.0, C3): checked again, then Import terms opened with its term,
     * source and method, where the person presses Import. The card is accepted once they do; a
     * form closed leaves it open. A term the project imports already is used as it is: nothing
     * is opened.
     */
    private void acceptReuse(Turn turn, Proposal now) {
        Proposal ready = ProposalValidator.validate(access.ontology(), now);
        if (ready.getStatus() != Proposal.Status.OFFERED) {
            update(turn, ready);
            return;
        }
        ReuseCandidates.Candidate candidate = ready.getReuse().getCandidate();
        if (ready.getReuse().isImportedAlready()) {
            update(turn, ready.withStatus(Proposal.Status.ACCEPTED));
            notice("\"" + candidate.getLabel() + "\" is imported already, from "
                    + candidate.getSource() + ": it is used as it is, with no import.");
            return;
        }
        // A pattern's term is brought by the pattern library, opened at the pattern.
        boolean library = candidate.getWhere() == ReuseCandidates.Where.LIBRARY;
        String opens = library ? "the pattern library" : "Import terms";
        if (importRunner == null) {
            notice("This view cannot open " + opens + "; nothing was imported.");
            return;
        }
        boolean pressed;
        try {
            pressed = importRunner.open(candidate, ready.getReuse().getMethod());
        } catch (RuntimeException failed) {
            notice(capital(opens) + " could not be opened: " + failed.getMessage());
            return;
        }
        if (!pressed) {
            notice(capital(opens) + " did not import \"" + candidate.getLabel() + "\": the card"
                    + " stays open.");
            return;
        }
        update(turn, ready.withStatus(Proposal.Status.ACCEPTED));
        notice(library
                ? "The pattern library imports \"" + candidate.getLabel() + "\" with the pattern "
                        + candidate.getSource() + " and says what it wrote; its files stay in"
                        + " the project."
                : "Import terms imports \"" + candidate.getLabel() + "\" from "
                        + candidate.getSource() + " and says what it wrote; its files stay in"
                        + " the project.");
    }

    /**
     * The test files this conversation's accepted cards wrote that are not there now (1.160.0,
     * M37): moved or removed since, outside the assistant, as What next? says. Empty with no
     * place to write tests.
     */
    public List<String> testsGone() {
        List<String> gone = new ArrayList<String>();
        if (testWriter == null) {
            return gone;
        }
        for (Turn turn : turns()) {
            for (Proposal card : turn.getProposals()) {
                String path = card.getTest().getFile();
                if (card.getAction() == Proposal.Action.ADD_TEST
                        && card.getStatus() == Proposal.Status.ACCEPTED && path != null
                        && !gone.contains(path) && testWriter.textAt(path) == null) {
                    gone.add(path);
                }
            }
        }
        return gone;
    }

    /**
     * A test card's Undo (1.159.0, C4): its file removed, if it is as the card wrote it.
     *
     * @return whether the file was removed
     */
    public boolean undoTest(Proposal proposal) {
        Proposal now = current(proposal);
        if (now == null || now.getAction() != Proposal.Action.ADD_TEST
                || now.getStatus() != Proposal.Status.ACCEPTED || testWriter == null) {
            return false;
        }
        Turn turn = proposalTurns.get(now.getId());
        String path = now.getTest().getFile();
        String there = testWriter.textAt(path);
        if (there != null && !there.equals(now.getTest().getText())) {
            notice(path + " has changed since the card wrote it, so it is left as it is. Remove"
                    + " it from src/sparql yourself if it should go.");
            return false;
        }
        if (there != null && testsThereBefore.remove(now.getId())) {
            // Not the card's to remove (1.160.0, M30): the same test was there before Accept.
            update(turn, now.withStatus(Proposal.Status.OFFERED));
            notice(path + " was there before the card, with the same test, so it is left as it"
                    + " is.");
            return false;
        }
        if (there != null) {
            try {
                testWriter.remove(path);
            } catch (java.io.IOException cannotRemove) {
                notice(path + " could not be removed: " + cannotRemove.getMessage());
                return false;
            }
        }
        update(turn, now.withStatus(Proposal.Status.OFFERED));
        notice(there == null ? path + " was not there any more." : "Removed " + path + ".");
        return true;
    }

    /**
     * Accepts a test card (1.159.0, C4): checked again, then its file written - never over a
     * file of the same name that holds another test. It changes nothing in the ontology, so Edit
     * > Undo does not take it back; the card's own Undo does.
     */
    private void acceptTest(Turn turn, Proposal now) {
        if (testWriter == null) {
            notice("This view cannot write the project's files; nothing was written.");
            return;
        }
        Proposal ready = ProposalValidator.validate(access.ontology(), now);
        if (ready.getStatus() != Proposal.Status.OFFERED) {
            update(turn, ready);
            return;
        }
        String path = ready.getTest().getFile();
        String there = testWriter.textAt(path);
        if (there != null && !there.equals(ready.getTest().getText())) {
            update(turn, ready.invalid(path + " is there already, with another test. Check and"
                    + " test > Write a test from a question... replaces a test when asked."));
            return;
        }
        TestWriter.Written written;
        try {
            written = testWriter.write(ready.getTest().getQuestion(), ready.getTest().getText());
        } catch (java.io.IOException cannotWrite) {
            notice("The test could not be written: " + cannotWrite.getMessage());
            return;
        }
        if (there != null) {
            testsThereBefore.add(ready.getId());
        } else {
            testsThereBefore.remove(ready.getId());
        }
        update(turn, ready.withStatus(Proposal.Status.ACCEPTED));
        notice(written.getMessage().trim());
    }

    /** The task prompts the buttons' questions are asked with (1.159.0, Phase 2). */
    private de.fizkarlsruhe.ise.ontoboard.assistant.tasks.TaskLibrary prompts =
            de.fizkarlsruhe.ise.ontoboard.assistant.tasks.TaskLibrary.shipped();

    /** The project's task prompts, or the person's: the questions are asked with them. */
    public void setPrompts(de.fizkarlsruhe.ise.ontoboard.assistant.tasks.TaskLibrary prompts) {
        this.prompts = prompts == null
                ? de.fizkarlsruhe.ise.ontoboard.assistant.tasks.TaskLibrary.shipped() : prompts;
    }

    /** The task prompts the questions are asked with. */
    public de.fizkarlsruhe.ise.ontoboard.assistant.tasks.TaskLibrary prompts() {
        return prompts;
    }
    private boolean localModelsOnly;
    /** Consent is to a destination: a second cloud host is asked about again (review #4). */
    private final java.util.Set<String> confirmedHosts = new java.util.HashSet<String>();
    /**
     * Each chip's text, rendered once per version of the ontology (review #2): the column asks
     * for sizes and previews at every selection change, and a whole-ontology chip rendered on the
     * event thread each time froze the editor on a large ontology.
     */
    private final java.util.Map<ContextItem, String> rendered =
            new java.util.HashMap<ContextItem, String>();
    private int renders;
    private boolean busy;
    private ModelClient current;
    private String lastMessage;

    private ProposalApplier applier;
    private TermMinting minting;
    private boolean provenance = true;
    private OWLReasonerFactory reasonerFactory;
    private String reasonerName = "";
    /** Which turn each proposal belongs to, by id: its status lives on the turn. */
    private final Map<Integer, Turn> proposalTurns = new HashMap<Integer, Turn>();
    private final Map<Integer, ProposalCheck.Check> checks =
            new HashMap<Integer, ProposalCheck.Check>();
    /**
     * The reasoner's verdicts as it gave them, by card and by answer: its new terms named as the
     * answer named them, or by their provisional IRIs. Shown under the names the cards have now
     * (N11 review).
     */
    private final Map<Integer, ProposalCheck.Check> heardChecks =
            new HashMap<Integer, ProposalCheck.Check>();
    private final Map<Turn, ProposalCheck.Check> togetherHeard =
            new java.util.IdentityHashMap<Turn, ProposalCheck.Check>();
    /** Where reasoner checks run; the model's executor until the host gives them their own. */
    private Executor checkExecutor;
    /** Checks under way, by answer; {@link #stop()} cancels them. Touched on the UI executor. */
    private final List<ProposalCheck.Run> runs = new ArrayList<ProposalCheck.Run>();
    /**
     * The column's own reasoning under way - the asking again, Explain the reasoner problem, Why
     * is this unsatisfiable? - which {@link #stop()} ends too (1.160.0, M1): Stop dropped the wait
     * and the reasoning went on. Ended by any thread.
     */
    private final Set<BoundedReasoning> reasonings = java.util.Collections.newSetFromMap(
            new java.util.concurrent.ConcurrentHashMap<BoundedReasoning, Boolean>());
    /**
     * How many times the logic of the ontology has changed, and the count at which each problem
     * chip was explained. A chip is what the reasoner found then: every later question told the
     * model the ontology was inconsistent - after the repair was accepted too - without asking
     * the reasoner whether it still was (1.151.0, asked by the person). One from before the last
     * change is asked about again before it is sent.
     */
    private int version;
    private final Map<ContextItem, Integer> explainedAt = new HashMap<ContextItem, Integer>();
    /** The asking again under way, or null; Stop clears it, and what it finds is then dropped. */
    private Object asking;
    /** The question waiting for it, sent once the reasoner has answered. */
    private String waiting;
    /**
     * What the reasoner found when it was asked again and a problem was gone, said once in the
     * next request: the conversation still holds the question about it and its answer, and with
     * the chip gone and nothing said a model went on as if the problem were there. Dropped when
     * the logic changes again, as it may no longer hold.
     */
    private String foundAgain;
    /** For the status line: removals still being checked, and the answer's words so far. */
    private int pendingChecks;
    private int words;
    private boolean inWord;

    public AssistantSession(OntologyAccess access, Executor background, Executor ui) {
        this.access = access;
        this.background = background;
        this.ui = ui;
    }

    /** Without one, Accept changes nothing and says so. */
    public void setProposalApplier(ProposalApplier applier) {
        this.applier = applier;
    }

    /**
     * How Accept mints a new class or relation (C1, 1.158.0); without one, a new term's Accept
     * changes nothing and says so.
     */
    public void setTermMinting(TermMinting minting) {
        this.minting = minting;
    }

    /** Whether what Accept adds names the model, as {@code dcterms:contributor} (spec D5). */
    public void setProvenance(boolean provenance) {
        this.provenance = provenance;
    }

    /** The reasoner a removal is checked with; null for no checks. */
    public void setReasoner(OWLReasonerFactory factory, String name) {
        this.reasonerFactory = factory;
        this.reasonerName = name == null ? "" : name;
    }

    /**
     * Reasoner checks on an executor of their own (review I4), so the next question is not
     * queued behind a long classification.
     */
    public void setCheckExecutor(Executor executor) {
        this.checkExecutor = executor;
    }

    /** What the reasoner said about a removal, once checked; null until then. */
    public ProposalCheck.Check checkOf(Proposal proposal) {
        return proposal == null ? null : checks.get(proposal.getId());
    }

    /**
     * An answer in flight is stopped only when the connection itself changed: a Settings tick
     * that leaves it as it was must not cut an answer off (round-1 M4, 1.137.0 review).
     */
    public void setConnection(Connection connection, String apiKey) {
        boolean changed = !java.util.Objects.equals(this.connection, connection);
        this.connection = connection;
        this.apiKey = apiKey == null ? "" : apiKey;
        if (changed && busy) {
            stop();
        }
    }

    /** @param renderedText the role's text with its field filled in */
    public void setRole(String name, String renderedText) {
        this.roleName = name == null ? "" : name;
        this.roleText = renderedText == null ? "" : renderedText;
    }

    public void setLocalModelsOnly(boolean localModelsOnly) {
        this.localModelsOnly = localModelsOnly;
    }

    /** Without one, nothing is sent to a cloud model: there is nobody to ask. */
    public void setConfirmer(Confirmer confirmer) {
        this.confirmer = confirmer;
    }

    public void setClientFactory(ClientFactory clientFactory) {
        this.clientFactory = clientFactory;
    }

    public void addListener(SessionListener listener) {
        listeners.add(listener);
    }

    public void removeListener(SessionListener listener) {
        listeners.remove(listener);
    }

    public Connection getConnection() {
        return connection;
    }

    public String getRoleName() {
        return roleName;
    }

    public boolean isBusy() {
        return busy;
    }

    public List<Turn> turns() {
        return Collections.unmodifiableList(new ArrayList<Turn>(turns));
    }

    /**
     * The ontology this conversation reads and changes: the object it was made for. One removed
     * and its file opened again is another object with the same ID (F11, N6, 1.159.0).
     */
    public OWLOntology ontology() {
        return access.ontology();
    }

    /** The selected term first, following the selection; then what the person added. */
    public List<ContextItem> context() {
        List<ContextItem> items = new ArrayList<ContextItem>();
        IRI selected = access.selected();
        if (selected != null) {
            items.add(ContextItem.term(selected, true));
        }
        for (ContextItem item : added) {
            if (!items.contains(item)) {
                items.add(item);
            }
        }
        return items;
    }

    /**
     * Adds a chip. A reasoner problem with the same title replaces the one there (review #1):
     * explaining again after a fix must send the new justification, not keep the old one. A
     * result replaces every result chip there: "Result: Build failed" asked about after the next
     * build is that build's (N12, 1.158.0), and a release's refusal asked about after it is asked
     * about alone - the build's failure went with it, and with every later question (N6, 1.159.0).
     */
    public void addContext(ContextItem item) {
        if (item != null && item.getKind() == ContextItem.Kind.PROBLEM) {
            added.remove(item);
            added.add(item);
            explainedAt.remove(item);
            explainedAt.put(item, version);
        } else if (item != null && item.getKind() == ContextItem.Kind.RESULT) {
            for (java.util.Iterator<ContextItem> each = added.iterator(); each.hasNext();) {
                if (each.next().getKind() == ContextItem.Kind.RESULT) {
                    each.remove();
                }
            }
            added.add(item);
        } else if (item != null && !added.contains(item)) {
            added.add(item);
        }
        // A chip the person adds is theirs, even when a sentence had added it already: the next
        // sentence leaves it (1.145.0, review 1.143.0 M-6).
        sentenceChips.remove(item);
        fireContextChanged();
    }

    /**
     * Adds chips handed over together, for one question (1.160.0, Phase 2's end), in their order:
     * each as {@link #addContext} adds it, except that the results among them replace only the
     * result chips there before, never one another. Fill hands over a sheet's rows and its labels
     * together, and the labels replaced the rows.
     */
    public void addTogether(List<ContextItem> items) {
        boolean resultSeen = false;
        for (ContextItem item : items) {
            if (item != null && item.getKind() == ContextItem.Kind.RESULT && resultSeen) {
                added.remove(item);
                added.add(item);
                sentenceChips.remove(item);
                continue;
            }
            resultSeen |= item != null && item.getKind() == ContextItem.Kind.RESULT;
            addContext(item);
        }
        fireContextChanged();
    }

    /** The ontology changed: every chip is rendered again the next time it is needed. */
    public void ontologyChanged() {
        ontologyChanged(true);
    }

    /**
     * As {@link #ontologyChanged()}; a change to the logic - an axiom that is not an annotation
     * or a declaration, an import - also leaves each problem chip to be asked about again before
     * it is sent. An annotation cannot make the ontology consistent or a class satisfiable.
     */
    public void ontologyChanged(boolean logic) {
        rendered.clear();
        if (logic) {
            version++;
            foundAgain = null;
        }
    }

    /** Estimated tokens a chip adds, from the cache. */
    public int sizeOf(ContextItem item) {
        return Tokens.estimate(render(item));
    }

    /** How many times a chip was actually rendered, for tests. */
    int renders() {
        return renders;
    }

    private String render(ContextItem item) {
        return render(item, false);
    }

    /**
     * @param preview for "What is sent", where a problem chip from before the last change says
     *     it is asked about again first: shown as it was, it told the person reading it that the
     *     ontology was inconsistent though it no longer was
     */
    private String render(ContextItem item, boolean preview) {
        if (item.getKind() == ContextItem.Kind.PROBLEM) {
            return preview && reasonerFactory != null && isStale(item)
                    ? "The ontology was edited after this was computed: when you send, "
                            + (reasonerName.isEmpty() ? "the reasoner" : reasonerName) + " is"
                            + " asked again first, and this is left out if the problem is gone.\n"
                            + item.getText()
                    : item.getText();
        }
        if (item.getKind() == ContextItem.Kind.RESULT) {
            // What happened then, as it was made: never rendered again, nor kept in the cache,
            // which a later result of the same name would find there (N12, 1.158.0).
            return item.getText();
        }
        String text = rendered.get(item);
        if (text == null) {
            text = ContextBuilder.render(access.ontology(), item);
            rendered.put(item, text);
            renders++;
        }
        return text;
    }

    /** The chip that follows the selection stays; it changes when the selection does. */
    public void removeContext(ContextItem item) {
        if (item == null || item.isFollowingSelection()) {
            return;
        }
        added.remove(item);
        sentenceChips.remove(item);
        explainedAt.remove(item);
        fireContextChanged();
    }

    /** Every chip but the one that follows the selection (1.142.0, review 1.141.0 I1). */
    public void removeAllContext() {
        added.clear();
        sentenceChips.clear();
        explainedAt.clear();
        fireContextChanged();
    }

    /** What sending this draft now would send, for "What is sent". */
    public Assembled preview(String draft) {
        return fitted(draft, new ArrayList<String>(), true);
    }

    /** Whether a problem chip was explained before the logic last changed. */
    private boolean isStale(ContextItem item) {
        Integer at = explainedAt.get(item);
        return at == null || at != version;
    }

    /** The problem chips explained before the logic last changed, in the order shown. */
    private List<ContextItem> stale() {
        List<ContextItem> stale = new ArrayList<ContextItem>();
        for (ContextItem item : added) {
            if (item.getKind() == ContextItem.Kind.PROBLEM && isStale(item)) {
                stale.add(item);
            }
        }
        return stale;
    }

    /** The first line a problem chip gets when the reasoner could not be asked again. */
    private static final String NOT_CHECKED =
            "Not checked again since the ontology was last edited: ";

    /**
     * Asks the reasoner about each chip again, on a copy taken here, where the ontology may be
     * read: then {@link #askedAgain} keeps it as found now, or drops it, and sends the question
     * waiting, if any.
     */
    private void askAgain(final List<ContextItem> stale) {
        final OWLReasonerFactory factory = reasonerFactory;
        final String name = reasonerName.isEmpty() ? "The reasoner" : reasonerName;
        final OWLOntology ontology = access.ontology();
        final Set<OWLAxiom> snapshot = ProposalCheck.snapshot(ontology);
        final OWLOntologyID id = ontology.getOntologyID();
        final int at = version;
        final Object token = new Object();
        asking = token;
        if (waiting != null) {
            busy = true;
        }
        status("The ontology changed since the problem was explained: " + name + " checks it"
                + " again…", true);
        final BoundedReasoning bound = startReasoning(null);
        Runnable work = () -> {
            List<ContextItem> found = new ArrayList<ContextItem>();
            String failure = null;
            try {
                OWLOntology copy = copyOf(id, snapshot);
                for (ContextItem problem : stale) {
                    found.add(Problems.now(copy, factory, problem.getSubject(), name, bound));
                }
            } catch (Throwable failed) {
                failure = failed.getMessage() == null ? failed.getClass().getSimpleName()
                        : failed.getMessage();
            } finally {
                reasoned(bound, null);
            }
            final List<ContextItem> now = found;
            final String why = failure;
            ui.execute(() -> askedAgain(token, stale, now, why, at, name));
        };
        try {
            (checkExecutor != null ? checkExecutor : background).execute(work);
        } catch (RuntimeException refused) {
            reasoned(bound, null);
            askedAgain(token, stale, new ArrayList<ContextItem>(), "it could not start: "
                    + refused, at, name);
        }
    }

    /**
     * A reasoning of the column's own, bounded by {@link Problems#LIMIT_MILLIS}, that Stop ends
     * (1.160.0, M1); with {@code status}, the column says it is working - and offers Stop - until
     * {@link #reasoned}.
     */
    public BoundedReasoning startReasoning(String status) {
        BoundedReasoning bound = new BoundedReasoning(Problems.LIMIT_MILLIS);
        reasonings.add(bound);
        if (status != null) {
            status(status, true);
        }
        return bound;
    }

    /**
     * That reasoning is over: its watchdog ended and forgotten; with {@code status}, the column
     * says it - " " for nothing - unless Stop has ended the reasoning and said so already.
     */
    public void reasoned(BoundedReasoning bound, String status) {
        bound.close();
        if (reasonings.remove(bound) && status != null && !bound.isCancelled()) {
            status(status, false);
        }
    }

    private static OWLOntology copyOf(OWLOntologyID id, Set<OWLAxiom> axioms)
            throws OWLOntologyCreationException {
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLOntology copy = manager.createOntology(id);
        manager.addAxioms(copy, axioms);
        return copy;
    }

    /**
     * What the reasoner found: each chip as it finds the problem now, or gone; or, when it could
     * not run, each chip as it was, saying so. Then the question waiting is sent.
     */
    private void askedAgain(Object token, List<ContextItem> stale, List<ContextItem> found,
            String failure, int at, String name) {
        if (asking != token) {
            return;
        }
        asking = null;
        List<String> gone = new ArrayList<String>();
        List<String> solved = new ArrayList<String>();
        for (int i = 0; i < stale.size(); i++) {
            ContextItem old = stale.get(i);
            int index = added.indexOf(old);
            if (index < 0) {
                continue;
            }
            explainedAt.remove(old);
            ContextItem now;
            if (failure != null) {
                String text = old.getText().startsWith(NOT_CHECKED)
                        ? old.getText().substring(old.getText().indexOf('\n') + 1)
                        : old.getText();
                now = ContextItem.problem(old.getTitle(), NOT_CHECKED + name + " could not run ("
                        + failure + "). This is the problem as it was before.\n" + text,
                        old.getSubject());
            } else {
                now = found.get(i);
            }
            if (now == null) {
                added.remove(index);
                gone.add("\"" + old.getTitle() + "\"");
                solved.add(old.getSubject() == null ? "the ontology consistent"
                        : ContextBuilder.titleOf(access.ontology(),
                                ContextItem.term(old.getSubject(), false)) + " satisfiable");
            } else if (!now.equals(old) && added.contains(now)) {
                // A class's problem that gave way to the inconsistency, shown already.
                added.remove(index);
            } else {
                added.set(index, now);
                explainedAt.put(now, at);
            }
        }
        fireContextChanged();
        if (failure != null) {
            notice(name + " could not check the problem again (" + failure + "): it is sent as it"
                    + " was explained, saying so.");
        } else if (!gone.isEmpty()) {
            notice(name + " finds no such problem now, so " + String.join(" and ", gone)
                    + (gone.size() == 1 ? " is" : " are") + " no longer sent.");
            if (at == version) {
                foundAgain = name + ", asked again after the ontology changed, finds "
                        + String.join(" and ", solved) + " now.";
            }
        }
        String message = waiting;
        waiting = null;
        busy = false;
        if (message != null) {
            send(message, false);
        } else {
            status(name + " checked the problem again.", false);
        }
    }

    /**
     * The request, with older turns left out if an Ollama connection's context could not
     * otherwise hold it and an answer (review #6): num_ctx covers both, and a prompt that fills
     * it is cut by Ollama in the middle of the answer - the role and fixed rules first.
     */
    private Assembled fitted(String message, List<String> titles) {
        return fitted(message, titles, false);
    }

    /** @param preview for "What is sent": see {@link #render(ContextItem, boolean)} */
    private Assembled fitted(String message, List<String> titles, boolean preview) {
        List<String> first = new ArrayList<String>();
        Assembled assembled = assemble(message, first, RequestAssembler.HISTORY_BUDGET_TOKENS,
                preview);
        if (connection != null && connection.getKind() == ConnectionKind.OLLAMA) {
            int room = connection.getContextLength() - connection.getMaxOutputTokens();
            int tokens = assembled.getEstimatedTokens();
            if (tokens > room) {
                List<de.fizkarlsruhe.ise.ontoboard.assistant.connect.Message> messages =
                        assembled.getRequest().getMessages();
                int history = 0;
                for (int i = 0; i < messages.size() - 1; i++) {
                    history += Tokens.estimate(messages.get(i).getText());
                }
                int budget = Math.max(0, room - (tokens - history));
                first.clear();
                assembled = assemble(message, first, budget, preview);
            }
        }
        titles.addAll(first);
        return assembled;
    }

    public void send(String message) {
        send(message, true);
    }

    /**
     * @param askAgain whether a problem chip explained before the logic last changed is asked
     *     about again first: false once it was, for this question
     */
    private void send(String message, boolean askAgain) {
        if (busy || message == null || message.trim().isEmpty()) {
            return;
        }
        if (connection == null) {
            notice("Set up a model in the Settings tab first.");
            return;
        }
        if (localModelsOnly && !connection.isLocal()) {
            notice("This project allows local models only (assistant/project.properties), and "
                    + connection.getName() + " sends to " + connection.getHost() + ".");
            return;
        }
        if (askAgain && asking != null) {
            // Asked already, since a change was accepted: the question waits for the answer.
            waiting = message;
            busy = true;
            return;
        }
        if (askAgain && reasonerFactory != null) {
            List<ContextItem> stale = stale();
            if (!stale.isEmpty()) {
                waiting = message;
                askAgain(stale);
                return;
            }
        }
        List<String> titles = new ArrayList<String>();
        Assembled assembled = fitted(message, titles);
        int tokens = assembled.getEstimatedTokens();
        if (connection.getKind() == ConnectionKind.OLLAMA
                && tokens + connection.getMaxOutputTokens() > connection.getContextLength()) {
            notice(String.format(Locale.ROOT, "This request is about %,d tokens and %s has a"
                    + " context length of %,d, which must also hold an answer of up to %,d"
                    + " tokens. Remove some chips (× on a chip, or Remove all), clear the"
                    + " conversation, or raise the context length in Settings.", tokens,
                    connection.getName(),
                    connection.getContextLength(), connection.getMaxOutputTokens()));
            return;
        }
        if (!connection.isLocal() && !confirmedHosts.contains(connection.getHost())) {
            if (confirmer == null
                    || !confirmer.confirmCloudSend(connection.getHost(), tokens, subject())) {
                notice("Not sent.");
                return;
            }
            confirmedHosts.add(connection.getHost());
        }
        final Turn turn = new Turn(message, titles, connection.getName(),
                connection.getKind().getId() + " " + connection.getModel());
        // Which task's prompt asked it, if one did (1.159.0, Phase 2).
        turn.setTask(de.fizkarlsruhe.ise.ontoboard.assistant.tasks.TaskUses.of(message));
        // The terms to reuse it sends are the only ones its reuse cards may name (1.159.0, C3).
        List<ReuseCandidates.Candidate> sent = new ArrayList<ReuseCandidates.Candidate>();
        for (ContextItem item : context()) {
            sent.addAll(item.getCandidates());
        }
        turn.setCandidates(sent);
        // The steps it offers are the only ones its step cards may run (1.159.0, C6).
        List<ProposedStep> offered = new ArrayList<ProposedStep>();
        for (ContextItem item : context()) {
            offered.addAll(item.getSteps());
        }
        turn.setSteps(offered);
        // The rows its sheet chips read, each by what identified it then (E1, 1.159.0): a sheet
        // card changes the row it read, wherever a row put in or taken out above has moved it.
        Map<String, Object> rowsRead = new LinkedHashMap<String, Object>();
        for (ContextItem item : context()) {
            rowsRead.putAll(item.getRowsRead());
        }
        turn.setRowsRead(rowsRead);
        turns.add(turn);
        // Said once: this request carries it.
        foundAgain = null;
        lastMessage = message;
        busy = true;
        final ModelClient client = clientFactory.create(connection, apiKey);
        current = client;
        tell(listener -> listener.onTurnStarted(turn));
        final ChatRequest request = assembled.getRequest();
        words = 0;
        inWord = false;
        status(String.format(Locale.ROOT, "Sending ~%,d tokens to %s…", tokens,
                connection.getHost()), true);
        final String waiting = "Waiting for " + (connection.getModel().isEmpty()
                ? connection.getName() : connection.getModel()) + "…";
        Runnable call = () -> {
            try {
                ui.execute(() -> status(waiting, true));
                final Reply reply = client.chat(request, delta -> ui.execute(() -> {
                    turn.append(delta);
                    countWords(delta);
                    tell(listener -> listener.onText(turn, delta));
                    status("Writing… " + words + (words == 1 ? " word" : " words"), true);
                }));
                ui.execute(() -> finish(turn, reply));
            } catch (final ModelCallException failure) {
                ui.execute(() -> fail(turn, failure));
            } catch (final RuntimeException unexpected) {
                ui.execute(() -> fail(turn, new ModelCallException(
                        ModelCallException.Kind.BAD_REPLY, "The answer could not be read: "
                                + unexpected, unexpected)));
            } catch (final Throwable broken) {
                // An Error (a stack overflow, a class missing from the bundle) must end the
                // turn too, or the session stays busy and every later question is ignored
                // (round-1 M7).
                ui.execute(() -> fail(turn, new ModelCallException(
                        ModelCallException.Kind.BAD_REPLY, "The assistant failed: "
                                + broken, broken)));
            }
        };
        try {
            background.execute(call);
        } catch (RuntimeException refused) {
            fail(turn, new ModelCallException(ModelCallException.Kind.BAD_REPLY,
                    "The assistant could not start the call: " + refused, refused));
        }
    }

    /** Asks about one line of the selected term. */
    public void askAboutLine(TermLine line) {
        send("About this line of " + subject() + ": " + line.getRendered()
                + "\nWhat does it say, and is it well written?");
    }

    /** Asks for one axiom in plain language. */
    public void explainLine(TermLine line) {
        send("Explain this axiom in plain language: what it says, what follows from it, and what"
                + " it does not say.\n" + line.getRendered());
    }

    /**
     * "Suggest a definition" for the selected term: genus-differentia from its asserted parent,
     * asked for as a proposal (spec, round 2).
     */
    public void suggestDefinition() {
        IRI selected = access.selected();
        if (selected == null) {
            notice("Select a term first: the definition is written for the selected term.");
            return;
        }
        OWLOntology ontology = access.ontology();
        // The imports closure, as the column's lines read it (review I2).
        boolean hasDefinition = false;
        for (OWLOntology part : ontology.getImportsClosure()) {
            for (org.semanticweb.owlapi.model.OWLAnnotationAssertionAxiom axiom
                    : part.getAnnotationAssertionAxioms(selected)) {
                if (Proposal.Property.DEFINITION.getIris().contains(
                        axiom.getProperty().getIRI())) {
                    hasDefinition = true;
                }
            }
        }
        send(Questions.suggestDefinition(prompts, subject(), Questions.parentsOf(ontology,
                selected), hasDefinition));
    }

    /** "Suggest a better wording" for a label, definition or comment line, as a proposal. */
    public void suggestWording(TermLine line) {
        // The value and its language as the literal has them: the line shows " (en)" after a
        // tagged value, and an untagged one can end in "(SEM)" (1.138.0 R3).
        send(Questions.betterWording(prompts, subject(), line.getKey(), line.getValue(),
                line.getLanguage()));
    }

    /**
     * "Write as OWL…": the person's sentence, asked for as one add-axiom proposal (1.139.0), with
     * the terms it names as chips (1.141.0). Since 1.142.0 (review 1.141.0 I1) they are one
     * sentence's chips at a time: the next sentence's replace them, chips the person added stay,
     * nothing is added when nothing is sent, and terms that would not fit an Ollama context are
     * left out, last first - the model can still ask for them.
     */
    public void writeAsOwl(String sentence) {
        if (sentence == null || sentence.trim().isEmpty()) {
            return;
        }
        String message = Questions.sentenceToAxiom(prompts, subject(), sentence.trim());
        // Not while an answer is coming: send() refuses then, and chips without the sentence
        // would only puzzle.
        if (busy) {
            send(message);
            return;
        }
        List<ContextItem> addedBefore = new ArrayList<ContextItem>(added);
        List<ContextItem> sentenceBefore = new ArrayList<ContextItem>(sentenceChips);
        added.removeAll(sentenceChips);
        sentenceChips.clear();
        List<ContextItem> fresh = new ArrayList<ContextItem>();
        for (IRI term : Questions.sentenceTerms(access.ontology(), access.selected(), sentence)) {
            ContextItem item = ContextItem.term(term, false);
            if (!added.contains(item)) {
                added.add(item);
                fresh.add(item);
            }
        }
        List<ContextItem> leftOut = new ArrayList<ContextItem>();
        while (!fresh.isEmpty() && !fits(message)) {
            ContextItem dropped = fresh.remove(fresh.size() - 1);
            added.remove(dropped);
            leftOut.add(0, dropped);
        }
        int turnsBefore = turns.size();
        send(message);
        if (turns.size() == turnsBefore) {
            added.clear();
            added.addAll(addedBefore);
            sentenceChips.addAll(sentenceBefore);
        } else {
            sentenceChips.addAll(fresh);
            if (!leftOut.isEmpty()) {
                // Said, not dropped silently (1.145.0, review 1.143.0 M-5).
                List<String> titles = new ArrayList<String>();
                for (ContextItem item : leftOut) {
                    titles.add(ContextBuilder.titleOf(access.ontology(), item));
                }
                notice("Left out to fit " + connection.getName() + "'s context length: "
                        + String.join(", ", titles) + ". The model can ask for them, or a larger"
                        + " context length in Settings sends them too.");
            }
        }
        fireContextChanged();
    }

    /** Whether this message, with the chips as they are, fits the connection's context. */
    private boolean fits(String message) {
        if (connection == null || connection.getKind() != ConnectionKind.OLLAMA) {
            return true;
        }
        return fitted(message, new ArrayList<String>()).getEstimatedTokens()
                + connection.getMaxOutputTokens() <= connection.getContextLength();
    }

    /** ✦ "Suggest a better axiom" on a semantics line (1.139.0). */
    public void suggestBetterAxiom(TermLine line) {
        send(Questions.betterAxiom(prompts, subject(), line.getRendered()));
    }

    /**
     * Accepts a proposal: validated again against the ontology as it is now, then applied as one
     * change list. Once only; a proposal that no longer fits becomes INVALID with the reason.
     */
    public void accept(Proposal proposal) {
        Proposal now = current(proposal);
        if (now == null || now.getStatus() != Proposal.Status.OFFERED) {
            return;
        }
        Turn turn = proposalTurns.get(now.getId());
        if (now.getAction() == Proposal.Action.ADD_TEST) {
            acceptTest(turn, now);
            return;
        }
        if (now.getAction() == Proposal.Action.REUSE) {
            acceptReuse(turn, now);
            return;
        }
        if (now.getAction() == Proposal.Action.RUN) {
            acceptStep(turn, now);
            return;
        }
        if (now.getAction() != null && now.getAction().isSheet()) {
            acceptSheet(turn, now);
            return;
        }
        OWLOntology ontology = access.ontology();
        // C1 (1.158.0): a change using a term this answer adds waits for that term's card.
        Proposal needed = needs(turn, now);
        if (needed != null) {
            if (needed.getStatus() == Proposal.Status.OFFERED) {
                notice("Accept \"" + needed.describe() + "\" first: this change needs it.");
            } else if (needed.getAction() == Proposal.Action.REUSE
                    && needed.getStatus() == Proposal.Status.ACCEPTED) {
                notice("\"" + needed.getReuse().getCandidate().getLabel() + "\" is not in the"
                        + " imports yet: accept this once Import terms has brought it in.");
            } else {
                update(turn, now.invalid(whyNot(needed)));
            }
            return;
        }
        boolean newTerm = now.getAction() != null && now.getAction().isNewTerm();
        Proposal ready;
        if (now.getAction() != null && (now.getAction().isLogic() || newTerm)) {
            // The axioms the card showed, checked as they are: reading the text again by name
            // failed once another card of the answer renamed a term it uses (review 1.139.0 I2).
            // A new term: its name still free, its parent still here (C1).
            String why = ProposalValidator.stillFits(ontology, now);
            if (why != null) {
                update(turn, now.invalid(why));
                return;
            }
            ready = now;
        } else {
            ready = ProposalValidator.validate(ontology, now);
            if (ready.getStatus() != Proposal.Status.OFFERED) {
                update(turn, ready);
                return;
            }
            // Review I1: applied only as the card showed it. If the term changed meanwhile,
            // what Accept would replace is not what was struck through.
            if (!sameChange(now, ready)) {
                update(turn, now.invalid(changedSince(now)));
                return;
            }
        }
        if (applier == null) {
            notice("This view cannot change the ontology; nothing was applied.");
            return;
        }
        Map<IRI, IRI> minted = Collections.<IRI, IRI>emptyMap();
        List<OWLOntologyChange> stamps = Collections.<OWLOntologyChange>emptyList();
        if (newTerm) {
            // Minted as the board mints (C1, N8): the provisional IRI is never written.
            if (minting == null) {
                notice("This view cannot make new terms; nothing was applied.");
                return;
            }
            String name = ProposedTerms.spaced(ready.getSubject());
            List<IRI> iris = minting.mint(ontology, Collections.singletonList(name),
                    Collections.<EntityType<?>>singletonList(
                            ready.getAction() == Proposal.Action.ADD_RELATION
                                    ? EntityType.OBJECT_PROPERTY : EntityType.CLASS));
            if (iris == null || iris.size() != 1 || iris.get(0) == null) {
                notice("No identifier could be minted for " + name + ", so nothing was applied.");
                return;
            }
            String taken = identifierTaken(ontology, iris.get(0));
            if (taken != null) {
                update(turn, now.invalid(taken));
                return;
            }
            minted = Collections.singletonMap(ready.getSubjectIri(), iris.get(0));
            stamps = minting.stamp(ontology, iris.get(0));
        }
        String by = provenance ? "OntoBoard assistant (" + turn.getModel() + ")" : null;
        List<OWLOntologyChange> changes = new ArrayList<OWLOntologyChange>(
                ProposalChanges.build(ontology, ready, by, minted));
        changes.addAll(stamps);
        applier.apply(changes);
        applied(turn, Collections.singletonList(ready), minted);
        OWLDataFactory factory = ontology.getOWLOntologyManager().getOWLDataFactory();
        update(turn, ready.mintedAs(minted, factory).withStatus(Proposal.Status.ACCEPTED));
        follow(turn, minted, factory);
        // The session's own change, heard here whatever the host's listener does. A repair
        // accepted, the chip still told the model the ontology was inconsistent: the reasoner is
        // asked at once (1.151.0, asked by the person).
        boolean logic = ready.getAction() != null && ready.getAction().isLogic();
        ontologyChanged(logic);
        if (logic && reasonerFactory != null && asking == null && !busy) {
            List<ContextItem> stale = stale();
            if (!stale.isEmpty()) {
                askAgain(stale);
            }
        }
    }

    /**
     * The person declined it; it stays on the card, marked. A new term rejected leaves what needs
     * it nothing to apply (C1).
     */
    public void reject(Proposal proposal) {
        Proposal now = current(proposal);
        if (now != null && (now.getStatus() == Proposal.Status.OFFERED
                || now.getStatus() == Proposal.Status.INVALID)) {
            Turn turn = proposalTurns.get(now.getId());
            Proposal rejected = now.withStatus(Proposal.Status.REJECTED);
            update(turn, rejected);
            dropWhatNeeds(turn, rejected);
        }
    }

    /**
     * Accepts an answer's open changes together (N9, 1.158.0): each checked again as Accept checks
     * one, the new terms minted together, and every change handed to the applier as one list, so
     * one Edit &gt; Undo takes all of it back. All or nothing: a change that no longer fits is
     * marked so on its card, as are the changes that need a term it would have made, and nothing
     * is applied.
     *
     * @return null when it was applied; else why nothing was, for the answer's bar
     */
    public String acceptAll(Turn turn) {
        List<Proposal> open = open(turn);
        if (open.size() < 2) {
            return "Accept all is for two or more open changes; accept this one on its card.";
        }
        // A test card writes a file, which Edit > Undo does not take back: never with the
        // ontology's changes, but on its own card after them (1.159.0, C4).
        List<Proposal> files = new ArrayList<Proposal>();
        for (Proposal card : open) {
            if (card.getAction() == Proposal.Action.ADD_TEST) {
                files.add(card);
            }
        }
        if (!files.isEmpty()) {
            open.removeAll(files);
            notice((files.size() == 1 ? "The test card is" : "The " + files.size()
                    + " test cards are") + " not accepted with the others: a test is a file,"
                    + " which Edit > Undo does not take back. Accept it on its card.");
            if (open.isEmpty()) {
                return "Accept all applies changes to the ontology; accept a test on its card.";
            }
        }
        // A step card runs its step as its button does, which Edit > Undo does not take back
        // (1.159.0, C6): on its own card, never with the others.
        List<Proposal> runs = new ArrayList<Proposal>();
        for (Proposal card : open) {
            if (card.getAction() == Proposal.Action.RUN) {
                runs.add(card);
            }
        }
        if (!runs.isEmpty()) {
            open.removeAll(runs);
            notice((runs.size() == 1 ? "The step card is" : "The " + runs.size()
                    + " step cards are") + " not accepted with the others: a step runs as its"
                    + " menu item does, which Edit > Undo does not take back. Run it on its card.");
            if (open.isEmpty()) {
                return "Accept all applies changes to the ontology; a step is run on its card.";
            }
        }
        // A reuse card opens Import terms, where the person presses Import (1.159.0, C3): on its
        // own card, never with the others.
        List<Proposal> imports = new ArrayList<Proposal>();
        for (Proposal card : open) {
            if (card.getAction() == Proposal.Action.REUSE) {
                imports.add(card);
            }
        }
        if (!imports.isEmpty()) {
            open.removeAll(imports);
            notice((imports.size() == 1 ? "The reuse card is" : "The " + imports.size()
                    + " reuse cards are") + " not accepted with the others: accepting one opens"
                    + " Import terms, where you press Import. Accept it on its card.");
            if (open.isEmpty()) {
                return "Accept all applies changes to the ontology; a term to reuse is accepted"
                        + " on its card.";
            }
        }
        // A change using a term to reuse waits for its import (1.159.0, C3).
        List<Proposal> waiting = new ArrayList<Proposal>();
        for (Proposal card : open) {
            Proposal needed = needs(turn, card);
            if (needed != null && needed.getAction() == Proposal.Action.REUSE) {
                waiting.add(card);
            }
        }
        if (!waiting.isEmpty()) {
            open.removeAll(waiting);
            notice((waiting.size() == 1 ? "One change waits" : waiting.size() + " changes wait")
                    + " for a term to reuse: accept " + (waiting.size() == 1 ? "it" : "them")
                    + " once Import terms has brought the term in.");
            if (open.isEmpty()) {
                return "Nothing to apply yet: the changes wait for a term to reuse.";
            }
        }
        String conflict = conflicts(turn);
        if (conflict != null) {
            return conflict;
        }
        // Sheet cards are made by the sheet editor, as one change its Undo takes back (1.159.0,
        // C5): together when they are all the open cards, else each on its own card.
        List<Proposal> sheetCards = new ArrayList<Proposal>();
        for (Proposal card : open) {
            if (card.getAction().isSheet()) {
                sheetCards.add(card);
            }
        }
        if (!sheetCards.isEmpty() && sheetCards.size() == open.size()) {
            return acceptSheets(turn, sheetCards);
        }
        if (!sheetCards.isEmpty()) {
            open.removeAll(sheetCards);
            notice((sheetCards.size() == 1 ? "The sheet card is" : "The " + sheetCards.size()
                    + " sheet cards are") + " not accepted with the others: a sheet is changed"
                    + " in the Sheets tab, whose Undo is not Edit > Undo. Accept it on its card.");
        }
        if (applier == null) {
            return "This view cannot change the ontology; nothing was applied.";
        }
        OWLOntology ontology = access.ontology();
        // The terms the answer adds are made in the same change: the others may use them.
        Set<IRI> coming = new LinkedHashSet<IRI>();
        List<Proposal> terms = new ArrayList<Proposal>();
        for (Proposal card : open) {
            if (card.getAction().isNewTerm() && card.getSubjectIri() != null) {
                coming.add(card.getSubjectIri());
                terms.add(card);
            }
        }
        List<Proposal> ready = new ArrayList<Proposal>();
        List<Proposal> failed = new ArrayList<Proposal>();
        String why = null;
        for (Proposal card : open) {
            Proposal checked = again(turn, ontology, card, coming);
            if (checked.getStatus() == Proposal.Status.OFFERED) {
                ready.add(checked);
            } else {
                if (why == null) {
                    why = "Nothing was applied: \"" + card.describe() + "\" no longer fits. "
                            + checked.getProblem();
                }
                failed.add(checked);
            }
        }
        if (why != null) {
            // Every card that no longer fits says so, not one per press.
            for (Proposal card : failed) {
                update(turn, card);
                dropWhatNeeds(turn, card);
            }
            return why;
        }
        Map<IRI, IRI> minted = Collections.<IRI, IRI>emptyMap();
        List<OWLOntologyChange> stamps = new ArrayList<OWLOntologyChange>();
        if (!terms.isEmpty()) {
            if (minting == null) {
                return "This view cannot make new terms; nothing was applied.";
            }
            List<String> names = new ArrayList<String>();
            List<EntityType<?>> types = new ArrayList<EntityType<?>>();
            for (Proposal term : terms) {
                names.add(ProposedTerms.spaced(term.getSubject()));
                types.add(term.getAction() == Proposal.Action.ADD_RELATION
                        ? EntityType.OBJECT_PROPERTY : EntityType.CLASS);
            }
            // Together, as the board mints several: no two the same, one range claimed once.
            List<IRI> iris = minting.mint(ontology, names, types);
            if (iris == null || iris.size() != names.size() || iris.contains(null)) {
                return "No identifiers could be minted for " + String.join(", ", names)
                        + ", so nothing was applied.";
            }
            minted = new LinkedHashMap<IRI, IRI>();
            for (int i = 0; i < terms.size(); i++) {
                String taken = identifierTaken(ontology, iris.get(i));
                if (taken != null) {
                    Proposal refused = terms.get(i).invalid(taken);
                    update(turn, refused);
                    dropWhatNeeds(turn, refused);
                    return "Nothing was applied: \"" + terms.get(i).describe()
                            + "\" cannot be made. " + taken;
                }
                minted.put(terms.get(i).getSubjectIri(), iris.get(i));
            }
            for (IRI iri : iris) {
                stamps.addAll(minting.stamp(ontology, iri));
            }
        }
        String by = provenance ? "OntoBoard assistant (" + turn.getModel() + ")" : null;
        // Two cards making the same change - one axiom added twice - make it once.
        Set<OWLOntologyChange> changes = new LinkedHashSet<OWLOntologyChange>();
        for (Proposal card : ready) {
            changes.addAll(ProposalChanges.build(ontology, card, by, minted));
        }
        changes.addAll(stamps);
        applier.apply(new ArrayList<OWLOntologyChange>(changes));
        applied(turn, ready, minted);
        OWLDataFactory factory = ontology.getOWLOntologyManager().getOWLDataFactory();
        long decided = System.currentTimeMillis();
        boolean logic = false;
        RuntimeException unshown = null;
        for (Proposal card : ready) {
            RuntimeException notShown = updateQuietly(turn,
                    card.mintedAs(minted, factory).acceptedTogether(ready.size(), decided));
            if (unshown == null) {
                unshown = notShown;
            }
            logic |= card.getAction().isLogic();
        }
        ontologyChanged(logic);
        if (logic && reasonerFactory != null && asking == null && !busy) {
            List<ContextItem> stale = stale();
            if (!stale.isEmpty()) {
                askAgain(stale);
            }
        }
        if (unshown != null) {
            // Accepted all the same: every card says so (F8). What failed is said once.
            notice("Accepted. The column could not show it: " + unshown);
        }
        return null;
    }

    /** The person declined every open change of the answer (N9); each stays on its card, marked. */
    public void rejectAll(Turn turn) {
        for (Proposal card : open(turn)) {
            update(turn, card.withStatus(Proposal.Status.REJECTED));
        }
    }

    /**
     * Why an answer's open changes cannot be accepted together, or null (N9, 1.158.0): two give
     * one term's label or definition in one language, or one sets a value another adds to; or two
     * take away the same axiom. Each could be accepted alone.
     */
    public String conflicts(Turn turn) {
        List<Proposal> writes = new ArrayList<Proposal>();
        Set<OWLAxiom> removing = new HashSet<OWLAxiom>();
        Set<String> cells = new HashSet<String>();
        for (Proposal card : open(turn)) {
            Proposal.Action action = card.getAction();
            // C5 (1.159.0): two cards setting one cell.
            if (action == Proposal.Action.SET_CELL) {
                SheetChange cell = SheetChange.of(card);
                if (!cells.add(cell.getSheet() + "\n" + cell.getRow() + "\n"
                        + cell.getHeading())) {
                    return "Two of these change " + card.getSheetChange().where(action)
                            + ": reject one first.";
                }
            }
            if ((action == Proposal.Action.SET || action == Proposal.Action.ADD)
                    && card.getProperty() != null) {
                for (Proposal other : writes) {
                    if (sameValue(card, other) && (replaces(card) || replaces(other))) {
                        return "Two of these set the " + card.getProperty().getWord() + " of "
                                + ProposedTerms.spaced(card.getSubject()) + ": reject one first.";
                    }
                }
                writes.add(card);
            }
            OWLAxiom removed = ProposalCheck.removed(card);
            if (removed != null && !removing.add(removed)) {
                return "Two of these take away the same axiom, "
                        + AssistantRendering.render(access.ontology(), removed)
                        + ": reject one first.";
            }
        }
        return null;
    }

    /**
     * Whether two cards give the same property of one term in one language. No language is any: a
     * set in a language replaces a value that has none, and accepted together the two left a term
     * with both (1.158.0's review).
     */
    private static boolean sameValue(Proposal one, Proposal other) {
        return java.util.Objects.equals(one.getSubjectIri(), other.getSubjectIri())
                && java.util.Objects.equals(one.getPropertyIri(), other.getPropertyIri())
                && (one.getLanguage() == null || other.getLanguage() == null
                        || one.getLanguage().equalsIgnoreCase(other.getLanguage()));
    }

    /**
     * A value that is the term's only one in its language once applied: a set, a label, a
     * definition.
     */
    private static boolean replaces(Proposal card) {
        return card.getAction() == Proposal.Action.SET
                || card.getProperty() == Proposal.Property.LABEL
                || card.getProperty() == Proposal.Property.DEFINITION;
    }

    /** The answer's cards still to decide: offered, each with an action. */
    private static List<Proposal> open(Turn turn) {
        List<Proposal> open = new ArrayList<Proposal>();
        if (turn != null) {
            for (Proposal card : turn.getProposals()) {
                if (card.getStatus() == Proposal.Status.OFFERED && card.getAction() != null) {
                    open.add(card);
                }
            }
        }
        return open;
    }

    /**
     * A card of Accept all, checked again as Accept checks one (N9, 1.158.0), the terms in
     * {@code coming} made in the same change: OFFERED and ready to apply, or INVALID and why.
     */
    private Proposal again(Turn turn, OWLOntology ontology, Proposal card, Set<IRI> coming) {
        Set<IRI> missing = new LinkedHashSet<IRI>(ProposedTerms.usedBy(card));
        missing.removeAll(coming);
        if (!missing.isEmpty()) {
            for (Proposal other : turn.getProposals()) {
                if (other.getAction() != null && other.getAction().isNewTerm()
                        && missing.contains(other.getSubjectIri())) {
                    return card.invalid(whyNot(other));
                }
            }
            return card.invalid("It needs a term this answer adds in a block that cannot be"
                    + " applied.");
        }
        if (card.getAction().isLogic() || card.getAction().isNewTerm()) {
            String why = ProposalValidator.stillFits(ontology, card, coming);
            return why == null ? card : card.invalid(why);
        }
        if (coming.contains(card.getSubjectIri())) {
            // About a term made in this change: nothing of it can have changed meanwhile.
            return card;
        }
        Proposal ready = ProposalValidator.validate(ontology, card);
        if (ready.getStatus() != Proposal.Status.OFFERED) {
            return ready;
        }
        return sameChange(card, ready) ? ready : card.invalid(changedSince(card));
    }

    /** Review I1: what Accept would replace is not what the card struck through. */
    private static String changedSince(Proposal card) {
        String what = card.getProperty() == null ? "value" : card.getProperty().getWord();
        return "The term's " + what + " changed since this was suggested; ask again to see a"
                + " suggestion against it as it is now.";
    }

    /**
     * A name made into an identifier a term has already - ThinBase, labelled otherwise - would
     * give that term another label, not make one (C1). Null when the identifier is free.
     */
    private static String identifierTaken(OWLOntology ontology, IRI iri) {
        return ontology.getEntitiesInSignature(iri, Imports.INCLUDED).isEmpty() ? null
                : "Its identifier would be <" + iri + ">, which a term of this ontology has"
                        + " already: Revise can ask for another name.";
    }

    /**
     * The card of this answer that adds a term this change uses and is not yet in the ontology
     * (C1, 1.158.0): a class its axiom names, the class it goes under, the term it is about.
     * Null when it uses none.
     */
    private Proposal needs(Turn turn, Proposal now) {
        Set<IRI> uses = ProposedTerms.usedBy(now);
        if (turn == null) {
            return null;
        }
        for (Proposal other : turn.getProposals()) {
            if (other.getId() != now.getId() && other.getAction() != null
                    && other.getAction().isNewTerm() && uses.contains(other.getSubjectIri())) {
                return other;
            }
        }
        // A term to reuse that the imports do not bring yet (1.159.0, C3).
        Set<IRI> names = termsIn(now);
        for (Proposal other : turn.getProposals()) {
            if (other.getId() != now.getId() && waitsFor(other, names)) {
                return other;
            }
        }
        return null;
    }

    /**
     * Whether a change naming these terms waits for this card: a reuse card whose term it names
     * and the imports closure does not declare yet (1.159.0, C3).
     */
    private boolean waitsFor(Proposal card, Set<IRI> names) {
        ReuseCandidates.Candidate found = card.getAction() == Proposal.Action.REUSE
                ? card.getReuse().getCandidate() : null;
        return found != null && names.contains(IRI.create(found.getIri()))
                && !access.ontology().containsEntityInSignature(IRI.create(found.getIri()),
                        Imports.INCLUDED);
    }

    /** The terms a card names: in the axiom it adds, as the parent it goes under, its subject. */
    private static Set<IRI> termsIn(Proposal proposal) {
        Set<IRI> terms = new HashSet<IRI>();
        if (proposal.getNewAxiom() != null) {
            for (org.semanticweb.owlapi.model.OWLEntity entity
                    : proposal.getNewAxiom().getSignature()) {
                terms.add(entity.getIRI());
            }
        }
        if (proposal.getParentIri() != null) {
            terms.add(proposal.getParentIri());
        }
        if (proposal.getSubjectIri() != null) {
            terms.add(proposal.getSubjectIri());
        }
        return terms;
    }

    /** Why what needs this new term cannot be applied, as the card's status says (C1). */
    private static String whyNot(Proposal needed) {
        ReuseCandidates.Candidate reused = needed.getReuse().getCandidate();
        String name = "It needs '" + (reused != null ? reused.getLabel()
                : ProposedTerms.spaced(needed.getSubject())) + "', which ";
        if (needed.getStatus() == Proposal.Status.REJECTED) {
            return name + "was rejected.";
        }
        if (needed.getStatus() == Proposal.Status.REVISED) {
            return name + "was sent back for revision.";
        }
        return name + (reused != null ? "this answer reuses" : "this answer adds")
                + " in a block that cannot be applied.";
    }

    /**
     * What needs a new term that will not be made from its card - rejected, or sent back to be
     * revised - cannot be applied, and says why; and what needs those, in turn (C1, 1.158.0).
     */
    private void dropWhatNeeds(Turn turn, Proposal card) {
        boolean reuse = card.getAction() == Proposal.Action.REUSE
                && card.getReuse().getCandidate() != null;
        if (turn == null || card.getAction() == null
                || !((card.getAction().isNewTerm() && card.getSubjectIri() != null) || reuse)) {
            return;
        }
        String why = whyNot(card);
        for (Proposal listed : new ArrayList<Proposal>(turn.getProposals())) {
            // As it is now: one dropped further down this loop is not dropped again.
            Proposal other = turn.proposal(listed.getId());
            if (other != null && other.getId() != card.getId()
                    && other.getStatus() == Proposal.Status.OFFERED
                    && (reuse ? waitsFor(card, termsIn(other))
                            : ProposedTerms.usedBy(other).contains(card.getSubjectIri()))) {
                Proposal dropped = other.invalid(why);
                update(turn, dropped);
                dropWhatNeeds(turn, dropped);
            }
        }
    }

    /**
     * The answer's open cards, each provisional IRI they hold as the term was minted (C1,
     * 1.158.0): the axiom that used the new class, a class under it, its definition.
     */
    private void follow(Turn turn, Map<IRI, IRI> minted, OWLDataFactory factory) {
        if (turn == null || minted.isEmpty()) {
            return;
        }
        for (Proposal listed : new ArrayList<Proposal>(turn.getProposals())) {
            Proposal other = turn.proposal(listed.getId());
            if (other != null && other.getStatus() == Proposal.Status.OFFERED
                    && !Collections.disjoint(ProposedTerms.usedBy(other), minted.keySet())) {
                update(turn, other.mintedAs(minted, factory));
            }
        }
    }

    /**
     * Renames a class or relation an answer adds, before anything is written (N11, 1.158.0): its
     * card, and every open card of the answer that uses it, under the new name, so Accept makes it
     * under that name. The record keeps what the answer called it.
     *
     * @return null when renamed, or already so named; else why not
     */
    public String rename(Proposal newTerm, String name) {
        Proposal now = current(newTerm);
        if (now == null) {
            return "This change is no longer in the conversation.";
        }
        Turn turn = proposalTurns.get(now.getId());
        ProposalValidator.Renaming renaming = ProposalValidator.rename(access.ontology(),
                turn.getProposals(), now, name);
        if (renaming.getWhy() != null) {
            return renaming.getWhy();
        }
        for (Proposal changed : renaming.getChanged()) {
            update(turn, changed);
        }
        nameChecksAgain(turn);
        return null;
    }

    /**
     * "Revise your proposal for <subject> <property>: <what the person typed>".
     *
     * @return whether it was sent; not while an answer is coming, so the card keeps the text
     */
    public boolean revise(Proposal proposal, String request) {
        Proposal now = current(proposal);
        if (busy || now == null || request == null || request.trim().isEmpty()
                || (now.getStatus() != Proposal.Status.OFFERED
                        && now.getStatus() != Proposal.Status.INVALID)) {
            return false;
        }
        String what;
        if (now.getAction() == Proposal.Action.REMOVE_AXIOM) {
            what = "removing " + now.getShownAxiom();
        } else if (now.getAction() == Proposal.Action.ADD_AXIOM) {
            what = "adding " + now.getShownAxiom();
        } else if (now.getAction() == Proposal.Action.REPLACE_AXIOM) {
            what = "replacing " + now.getShownAxiom() + " with " + now.getShownWith();
        } else if (now.getAction() != null && now.getAction().isNewTerm()) {
            // C1 (1.158.0): "adding the class thin base, under pizza base", as the card says.
            what = "adding " + now.describe().replaceFirst("^Add ", "");
        } else {
            what = now.getSubject() + " " + (now.getProperty() == null ? now.getPropertyText()
                    : now.getProperty().getWord());
        }
        int before = turns.size();
        send(Questions.revise(prompts, what, request.trim()));
        if (turns.size() > before) {
            Turn turn = proposalTurns.get(now.getId());
            Proposal revised = now.withStatus(Proposal.Status.REVISED);
            update(turn, revised);
            // C1: the revised term comes in the new answer; this card's will not be made.
            dropWhatNeeds(turn, revised);
            return true;
        }
        return false;
    }

    /** The same term, property, language and replaced values as the card showed. */
    private static boolean sameChange(Proposal shown, Proposal now) {
        return java.util.Objects.equals(shown.getSubjectIri(), now.getSubjectIri())
                && java.util.Objects.equals(shown.getMatchedAxiom(), now.getMatchedAxiom())
                && java.util.Objects.equals(shown.getNewAxiom(), now.getNewAxiom())
                && java.util.Objects.equals(shown.getPropertyIri(), now.getPropertyIri())
                && java.util.Objects.equals(shown.getLanguage(), now.getLanguage())
                // What Accept would replace now must be among what the card struck through:
                // fewer is fine (one was taken away by another card), others are not (1.138.0 R4).
                && new java.util.HashSet<String>(shown.getReplaced())
                        .containsAll(now.getReplaced());
    }

    private Proposal current(Proposal proposal) {
        Turn turn = proposal == null ? null : proposalTurns.get(proposal.getId());
        return turn == null ? null : turn.proposal(proposal.getId());
    }

    private void update(Turn turn, Proposal next) {
        RuntimeException failed = updateQuietly(turn, next);
        if (failed != null) {
            notice("The column could not show the change to a card: " + failed);
        }
    }

    /**
     * The card replaced, and every listener told: one that throws - a column or a board with a
     * bug - keeps neither the others from hearing it nor the cards after it from being decided.
     * Accept all's later cards stayed open, and a second Accept all could write them again (F8,
     * N6, 1.159.0).
     *
     * @return the first listener's failure, or null
     */
    private RuntimeException updateQuietly(Turn turn, Proposal next) {
        if (turn != null) {
            turn.replaceProposal(next);
        }
        return tell(listener -> listener.onProposalChanged(next));
    }

    /**
     * Changes applied, heard before their cards say so (N11, 1.158.0): a board drawing them keeps
     * their boxes where it drew them, before it is drawn again without them.
     */
    private void applied(Turn turn, List<Proposal> cards, Map<IRI, IRI> minted) {
        List<Proposal> applied = Collections.unmodifiableList(new ArrayList<Proposal>(cards));
        for (SessionListener listener : listeners) {
            try {
                listener.onApplied(turn, applied, minted);
            } catch (RuntimeException failed) {
                // Applied all the same: the cards must say so, or a second Accept writes the
                // changes again (review). What failed is said rather than lost.
                notice("Applied. The board could not keep the boxes where it drew them: "
                        + failed);
            }
        }
    }

    /**
     * Each offered change to the logic - a removal, an addition, a replacement - checked on
     * copies in the background. The snapshot is taken here, on the editor's thread, where the
     * ontology may be read; the ontology as it is is reasoned once for all of them. An answer
     * with two or more changes to the logic or new terms is also checked as a whole, every open
     * change on one copy, as Accept all would apply them (N9, 1.158.0): two axioms each harmless
     * alone may not be together.
     *
     * @return how many checks were started: the cards', and the whole answer's
     */
    private int check(List<Proposal> proposals, final Turn turn) {
        if (reasonerFactory == null) {
            return 0;
        }
        List<Proposal> logic = new ArrayList<Proposal>();
        List<Proposal> open = new ArrayList<Proposal>();
        int changesLogic = 0;
        for (Proposal proposal : proposals) {
            // A test, a term to reuse, a sheet's change and a step run leave the ontology as
            // it is (1.159.0).
            if (proposal.getAction() == null
                    || proposal.getStatus() != Proposal.Status.OFFERED
                    || proposal.getAction() == Proposal.Action.ADD_TEST
                    || proposal.getAction() == Proposal.Action.REUSE
                    || proposal.getAction() == Proposal.Action.RUN
                    || proposal.getAction().isSheet()) {
                continue;
            }
            open.add(proposal);
            if (proposal.getAction().isLogic()) {
                logic.add(proposal);
            }
            if (proposal.getAction().isLogic() || proposal.getAction().isNewTerm()) {
                changesLogic++;
            }
        }
        final boolean whole = changesLogic >= 2;
        if (logic.isEmpty() && !whole) {
            return 0;
        }
        final OWLReasonerFactory factory = reasonerFactory;
        final String name = reasonerName.isEmpty() ? "the reasoner" : reasonerName;
        final Set<OWLAxiom> snapshot = ProposalCheck.snapshot(access.ontology());
        // Every open change, as Accept all builds them: the new terms under their provisional
        // IRIs, which name nothing else.
        final Set<OWLAxiom> removedAll = new HashSet<OWLAxiom>();
        final Set<OWLAxiom> addedAll = new HashSet<OWLAxiom>();
        if (whole) {
            OWLDataFactory df = access.ontology().getOWLOntologyManager().getOWLDataFactory();
            for (Proposal proposal : open) {
                OWLAxiom removed = ProposalCheck.removed(proposal);
                if (removed != null) {
                    removedAll.add(removed);
                }
                addedAll.addAll(ProposalChanges.added(proposal, df));
            }
        }
        final int changes = open.size();
        final String what = "these " + changes + " changes";
        final ProposalCheck.Run run = new ProposalCheck.Run();
        runs.add(run);
        pendingChecks += logic.size() + (whole ? 1 : 0);
        String cards = logic.size() + (logic.size() == 1 ? " proposal" : " proposals");
        status(!whole ? "Checking " + cards + " with " + name + "…"
                : logic.isEmpty() ? "Checking the answer's " + changes + " changes together"
                        + " with " + name + "…"
                : "Checking " + cards + ", and all " + changes + " changes together, with "
                        + name + "…", true);
        final List<Proposal> toCheck = new ArrayList<Proposal>(logic);
        Executor executor = checkExecutor != null ? checkExecutor : background;
        try {
            executor.execute(() -> {
                ProposalCheck.Verdict before = null;
                for (final Proposal proposal : toCheck) {
                    ProposalCheck.Check check;
                    // Each proposal's check ends in a verdict or a reason, whatever is thrown
                    // (review R8): a card must not say "Checking…" forever.
                    try {
                        if (run.isCancelled()) {
                            check = ProposalCheck.failed(name, "Stopped before it ran.");
                        } else {
                            if (before == null) {
                                before = ProposalCheck.before(snapshot, factory, run);
                            }
                            check = ProposalCheck.after(snapshot, before, factory,
                                    ProposalCheck.removed(proposal), proposal.getNewAxiom(),
                                    name, run);
                        }
                    } catch (Throwable failed) {
                        check = ProposalCheck.failed(name, String.valueOf(failed));
                    }
                    final ProposalCheck.Check verdict = check;
                    ui.execute(() -> checked(proposal, verdict, turn));
                }
                if (whole) {
                    ProposalCheck.Check together;
                    try {
                        if (run.isCancelled()) {
                            together = ProposalCheck.failed(name, "Stopped before it ran.");
                        } else {
                            if (before == null) {
                                before = ProposalCheck.before(snapshot, factory, run);
                            }
                            together = ProposalCheck.after(snapshot, before, factory, removedAll,
                                    addedAll, name, run);
                        }
                    } catch (Throwable failed) {
                        together = ProposalCheck.failed(name, String.valueOf(failed));
                    }
                    final ProposalCheck.Check verdict = together.about(what);
                    ui.execute(() -> togetherChecked(turn, verdict, changes));
                }
                ui.execute(() -> runs.remove(run));
            });
        } catch (RuntimeException refused) {
            runs.remove(run);
            for (Proposal proposal : toCheck) {
                checked(proposal, ProposalCheck.failed(name, "The check could not start: "
                        + refused), turn);
            }
            if (whole) {
                togetherChecked(turn, ProposalCheck.failed(name, "The check could not start: "
                        + refused).about(what), changes);
            }
        }
        return logic.size() + (whole ? 1 : 0);
    }

    /**
     * What the reasoner found of the whole answer (N9): kept on the turn with how many changes it
     * had, and told.
     */
    private void togetherChecked(Turn turn, ProposalCheck.Check check, int changes) {
        togetherHeard.put(turn, check);
        ProposalCheck.Check shown = check.named(namesNow(turn));
        turn.setTogetherCheck(shown, changes);
        tell(listener -> listener.onTogetherChecked(turn, shown));
        pendingChecks--;
        if (pendingChecks == 0 && !busy) {
            status(done(turn), false);
        }
    }

    private void checked(Proposal proposal, ProposalCheck.Check check, Turn turn) {
        heardChecks.put(proposal.getId(), check);
        ProposalCheck.Check shown = check.named(namesNow(turn));
        checks.put(proposal.getId(), shown);
        Proposal now = current(proposal);
        tell(listener -> listener.onProposalChecked(now == null ? proposal : now, shown));
        pendingChecks--;
        if (pendingChecks == 0 && !busy) {
            status(done(turn), false);
        }
    }

    /**
     * By what the reasoner called each new term of an answer - the name the answer gave it, or its
     * provisional IRI where the copy had no label for it - the name its card has now (N11 review).
     */
    private static Map<String, String> namesNow(Turn turn) {
        Map<String, String> names = new HashMap<String, String>();
        if (turn == null) {
            return names;
        }
        for (Proposal card : turn.getProposals()) {
            if (card.getAction() == null || !card.getAction().isNewTerm()
                    || card.getSubject() == null) {
                continue;
            }
            String now = ProposedTerms.spaced(card.getSubject());
            names.put(card.getAnswersName(), now);
            names.put(ProposedTerms.iriOf(card).toString(), now);
        }
        return names;
    }

    /**
     * The reasoner's verdicts on an answer said again under the names its cards have now, a new
     * term of it renamed (N11 review): told where a name in them changed.
     */
    private void nameChecksAgain(Turn turn) {
        if (turn == null) {
            return;
        }
        Map<String, String> names = namesNow(turn);
        for (Proposal card : turn.getProposals()) {
            ProposalCheck.Check heard = heardChecks.get(card.getId());
            if (heard == null) {
                continue;
            }
            ProposalCheck.Check shown = heard.named(names);
            if (sameNames(checks.get(card.getId()), shown)) {
                continue;
            }
            checks.put(card.getId(), shown);
            tell(listener -> listener.onProposalChecked(card, shown));
        }
        ProposalCheck.Check together = togetherHeard.get(turn);
        if (together != null) {
            ProposalCheck.Check shown = together.named(names);
            if (!sameNames(turn.getTogetherCheck(), shown)) {
                turn.setTogetherCheck(shown, turn.getTogetherChanges());
                tell(listener -> listener.onTogetherChecked(turn, shown));
            }
        }
    }

    private static boolean sameNames(ProposalCheck.Check was, ProposalCheck.Check now) {
        return was != null && was.getUnsatisfiableBefore().equals(now.getUnsatisfiableBefore())
                && was.getUnsatisfiableAfter().equals(now.getUnsatisfiableAfter());
    }

    private void countWords(String delta) {
        for (int i = 0; i < delta.length(); i++) {
            boolean space = Character.isWhitespace(delta.charAt(i));
            if (!space && !inWord) {
                words++;
            }
            inWord = !space;
        }
    }

    /** "Done in 3.2 s": from the question to the last check. */
    private static String done(Turn turn) {
        double seconds = (System.currentTimeMillis() - turn.getStarted()) / 1000.0;
        return seconds < 10 ? String.format(Locale.ROOT, "Done in %.1f s", seconds)
                : String.format(Locale.ROOT, "Done in %d s", Math.round(seconds));
    }

    private void status(String text, boolean working) {
        tell(listener -> listener.onStatus(text, working));
    }

    /** The terms the model asked for, added as chips; then the same question again. */
    public void addAndAskAgain(List<NameResolver.Resolution> resolutions) {
        if (busy) {
            return;
        }
        for (NameResolver.Resolution resolution : resolutions) {
            if (resolution.isFound() && !added.contains(ContextItem.term(resolution.getIri(),
                    false))) {
                added.add(ContextItem.term(resolution.getIri(), false));
            }
        }
        fireContextChanged();
        if (lastMessage != null) {
            send(lastMessage);
        }
    }

    /**
     * Stops the answer coming, the reasoner check under way, and the checks not yet started; and
     * the asking again about a problem, with the question waiting for it, which is not sent.
     */
    public void stop() {
        for (ProposalCheck.Run run : new ArrayList<ProposalCheck.Run>(runs)) {
            run.cancel();
        }
        boolean reasoning = false;
        for (BoundedReasoning bound : new ArrayList<BoundedReasoning>(reasonings)) {
            bound.cancel();
            reasoning = true;
        }
        if (reasoning && asking == null) {
            status("Stopped.", false);
        }
        ModelClient client = current;
        if (client != null) {
            client.stop();
        }
        if (asking != null) {
            asking = null;
            waiting = null;
            busy = false;
            status("Stopped.", false);
        }
    }

    /**
     * Forgets the conversation; the session's cloud confirmation stands. The listeners hear it: a
     * board drawing one of its answers takes it off (N10, 1.158.0).
     */
    public void clear() {
        if (!busy) {
            turns.clear();
            proposalTurns.clear();
            checks.clear();
            heardChecks.clear();
            togetherHeard.clear();
            lastMessage = null;
            tell(listener -> listener.onCleared());
        }
    }

    private Assembled assemble(String message, List<String> titles, int historyBudget,
            boolean preview) {
        OWLOntology ontology = access.ontology();
        List<RenderedItem> items = new ArrayList<RenderedItem>();
        for (ContextItem item : context()) {
            String title = ContextBuilder.titleOf(ontology, item);
            titles.add(title);
            items.add(new RenderedItem(title, render(item, preview)));
        }
        if (foundAgain != null) {
            titles.add("The reasoner, asked again");
            items.add(new RenderedItem("The reasoner, asked again", foundAgain));
        }
        int maxOutput = connection == null ? Connection.DEFAULT_MAX_OUTPUT_TOKENS
                : connection.getMaxOutputTokens();
        return RequestAssembler.assemble(roleText, FixedRules.text(),
                ContextBuilder.header(ontology), items, turns, message, maxOutput, historyBudget);
    }

    /** What a question is about, in words: the selected term's label, or "the ontology". */
    private String subject() {
        IRI selected = access.selected();
        return selected == null ? "the ontology"
                : ContextBuilder.titleOf(access.ontology(), ContextItem.term(selected, true));
    }

    /**
     * What a cut answer's notice says: the limit it reached and how to give it more. For a kind
     * given room to think beyond the answer (1.160.0, F1), what was sent and how it was split, so
     * the person's own number is not taken for the limit reached.
     */
    private String cutNotice() {
        int answer = connection == null ? Connection.DEFAULT_MAX_OUTPUT_TOKENS
                : connection.getMaxOutputTokens();
        int room = connection == null ? 0 : connection.getKind().thinkingRoom();
        if (room == 0) {
            return "The answer was cut at its length limit, " + answer + " tokens. In Settings,"
                    + " the connection's Max answer length gives it more; a model that thinks"
                    + " first, as Claude Opus does, spends part of it thinking.";
        }
        int sent = connection.getKind().tokensSent(answer);
        return String.format(Locale.ROOT, "The answer was cut at its length limit: %,d tokens,"
                + " %,d for the answer and %,d for thinking. In Settings, the connection's Max"
                + " answer length gives the answer more.", sent, answer, sent - answer);
    }

    private void finish(Turn turn, Reply reply) {
        turn.finish(reply);
        busy = false;
        current = null;
        String stop = reply == null || reply.getStopReason() == null ? ""
                : reply.getStopReason();
        // A model that declines offers nothing to accept, whatever it wrote before it stopped.
        boolean declined = "refusal".equals(stop);
        List<Proposal> proposals = declined ? new ArrayList<Proposal>()
                : new ProposalValidator(access.ontology()).withCandidates(turn.getCandidates())
                        .withSteps(turn.getSteps())
                        .withSheets(sheetCheck(openSheets(), turn))
                        .validateAll(ProposalBlock.parse(turn.getReply()));
        turn.setProposals(proposals);
        for (Proposal proposal : proposals) {
            proposalTurns.put(proposal.getId(), turn);
        }
        tell(listener -> listener.onTurnFinished(turn));
        // Said, not left to a sentence that stops mid-way (1.159.0, C4's probe: Claude Opus
        // thinks first, and its thinking counts toward the limit).
        if ("max_tokens".equals(stop) || "length".equals(stop)) {
            notice(cutNotice());
        } else if (declined) {
            notice("The model declined to answer this request: it stopped with a refusal."
                    + " Nothing it wrote is offered as a change.");
        }
        if (!proposals.isEmpty()) {
            tell(listener -> listener.onProposals(turn, proposals));
        }
        if (check(proposals, turn) == 0) {
            status(done(turn), false);
        }
        List<String> names = NeedBlock.parse(reply.getText());
        if (!names.isEmpty()) {
            NameResolver resolver = new NameResolver(access.ontology());
            List<NameResolver.Resolution> resolutions = new ArrayList<NameResolver.Resolution>();
            for (String name : names) {
                resolutions.add(resolver.resolve(name));
            }
            tell(listener -> listener.onNeeds(resolutions));
        }
    }

    private void fail(Turn turn, ModelCallException failure) {
        boolean stopped = failure.getKind() == ModelCallException.Kind.STOPPED;
        turn.fail(stopped ? "Stopped." : failure.getMessage());
        busy = false;
        current = null;
        tell(listener -> listener.onTurnFinished(turn));
        status(stopped ? "Stopped." : "Failed: " + failure.getMessage(), false);
        if (!stopped) {
            notice(failure.getMessage());
        }
    }

    /**
     * Tells every listener (1.160.0, M6): one that throws is logged and the rest are told all
     * the same, and the session goes on. Only the cards' listeners were caught: a throw from
     * onTurnFinished skipped the proposals and the last status, and one from onContextChanged
     * reached whoever had changed the context.
     *
     * @return the first failure, or null
     */
    private RuntimeException tell(java.util.function.Consumer<SessionListener> what) {
        RuntimeException first = null;
        for (SessionListener listener : listeners) {
            try {
                what.accept(listener);
            } catch (RuntimeException failed) {
                LOGGER.warn("An assistant listener failed; the others were told", failed);
                if (first == null) {
                    first = failed;
                }
            }
        }
        return first;
    }

    private void notice(String message) {
        tell(listener -> listener.onNotice(message));
    }

    private void fireContextChanged() {
        List<ContextItem> items = context();
        tell(listener -> listener.onContextChanged(items));
    }
}

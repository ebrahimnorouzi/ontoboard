package de.fizkarlsruhe.ise.ontoboard.views;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.assistant.StandInModel;
import de.fizkarlsruhe.ise.ontoboard.assistant.chat.Turn;
import de.fizkarlsruhe.ise.ontoboard.assistant.connect.Connection;
import de.fizkarlsruhe.ise.ontoboard.assistant.connect.ConnectionKind;
import de.fizkarlsruhe.ise.ontoboard.assistant.context.SheetRowsChip;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.Proposal;
import de.fizkarlsruhe.ise.ontoboard.assistant.session.AssistantSession;
import de.fizkarlsruhe.ise.ontoboard.assistant.session.OntologyAccess;
import de.fizkarlsruhe.ise.ontoboard.assistant.session.SessionListener;
import de.fizkarlsruhe.ise.ontoboard.assistant.session.SheetEditing;
import de.fizkarlsruhe.ise.ontoboard.sheet.IriGenerator;
import de.fizkarlsruhe.ise.ontoboard.sheet.SheetAudit;
import de.fizkarlsruhe.ise.ontoboard.sheet.SheetBook;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLOntology;

/**
 * S5 (1.159.0, C5): the assistant's sheet cards - a cell set, a row added - checked as SheetFix
 * checks and accepted in the sheet editor alone: one Undo there, the sheets checked again, nothing
 * written until the person saves. A cell that changed since, an identifier from the model and a
 * name that names nothing are refused.
 */
class SheetCardTest {

    @TempDir
    File folder;

    private OWLOntology pizzeria;
    private SheetBook book;
    private SheetEditing open;
    private int rechecks;
    private final List<String> notices = new ArrayList<String>();
    private final List<String> offered = new ArrayList<String>();
    private final StandInModel client = new StandInModel();
    private AssistantSession session;

    private static final String MUSHROOM = "action: set-cell\nsheet: pizzas\nrow: 4\n"
            + "heading: Toppings\nwas: nothing called this\nvalue: mushroom\n"
            + "reason: The row names no topping.";

    private static final String HAWAII = "action: add-row\nsheet: pizzas\ncell Label: hawaii\n"
            + "cell Kind: ex:Pizza\ncell Toppings: tomato\nreason: The menu has a hawaii.";

    @BeforeEach
    void open() throws Exception {
        write("pizzas.tsv", "ID\tLabel\tKind\tToppings\n"
                + "ID\tLABEL\tTYPE\tI 'has topping'\n"
                + "ex:pizza_001\tfunghi\tex:Pizza\ttomato\n"
                + "ex:pizza_002\todd pizza\tex:Pizza\tnothing called this\n");
        write("toppings.tsv", "ID\tLabel\tKind\n"
                + "ID\tLABEL\tTYPE\n"
                + "ex:topping_001\ttomato\tex:Topping\n"
                + "ex:topping_002\tmushroom\tex:Topping\n");
        pizzeria = SheetGraphPanelTest.pizzeria();
        book = SheetBook.open(folder).against(pizzeria, "the open ontology");
        open = new SheetBookEditing(new SheetBookEditing.Editor() {
            @Override
            public SheetBook book() {
                return book;
            }

            @Override
            public String shownSheet() {
                return "pizzas";
            }

            @Override
            public List<Integer> selectedRows() {
                return Collections.emptyList();
            }

            @Override
            public void changed(String sheet) {
                rechecks++;
            }

            @Override
            public IriGenerator identifiers(String sheet) {
                return IriGenerator.forSheet(book, sheet, pizzeria, null, "tester");
            }
        });
        session = new AssistantSession(new OntologyAccess() {
            @Override
            public OWLOntology ontology() {
                return pizzeria;
            }

            @Override
            public IRI selected() {
                return null;
            }

            @Override
            public File ontologyFile() {
                return null;
            }
        }, Runnable::run, Runnable::run);
        session.setClientFactory((connection, key) -> client);
        session.addListener(new SessionListener() {
            @Override
            public void onNotice(String message) {
                notices.add(message);
            }
        });
        session.setConnection(Connection.of("Ollama", ConnectionKind.OLLAMA)
                .withModel("qwen2.5:7b"), "");
        session.setSheets(() -> open);
        session.setSheetOpener(why -> {
            offered.add(why);
            return false;
        });
    }

    @Test
    void aCardWhoseCellChangedIsRefused() {
        Proposal card = card(block(MUSHROOM));
        assertEquals(Proposal.Status.OFFERED, card.getStatus(), card.getProblem());
        book.setCell("pizzas", 4, 4, "something else");

        session.accept(card);
        Proposal after = now(card);
        assertEquals(Proposal.Status.INVALID, after.getStatus());
        assertTrue(after.getProblem().contains("changed after the assistant read it"),
                after.getProblem());
        assertEquals("something else", book.cell("pizzas", 4, 4), "the person's text stays");

        Proposal stale = card(block(MUSHROOM.replace("was: nothing called this",
                "was: olives")));
        assertEquals(Proposal.Status.INVALID, stale.getStatus(),
                "one that does not hold what it says is refused when it is offered");
    }

    @Test
    void anIdentifierFromTheModelIsRefused() {
        Proposal cell = card(block("action: set-cell\nsheet: pizzas\nrow: 4\nheading: ID\n"
                + "was: ex:pizza_002\nvalue: ex:pizza_099"));
        assertEquals(Proposal.Status.INVALID, cell.getStatus());
        assertTrue(cell.getProblem().contains("identifier"), cell.getProblem());

        Proposal row = card(block("action: add-row\nsheet: pizzas\ncell ID: ex:pizza_003\n"
                + "cell Label: hawaii\ncell Kind: ex:Pizza"));
        assertEquals(Proposal.Status.INVALID, row.getStatus());
        assertTrue(row.getProblem().contains("identifier"), row.getProblem());
        assertEquals(4, book.get("pizzas").getLastRow(), "no row added");
    }

    @Test
    void aNameThatResolvesToNothingIsRefused() {
        Proposal cell = card(block(MUSHROOM.replace("value: mushroom", "value: pineapple")));
        assertEquals(Proposal.Status.INVALID, cell.getStatus());
        assertTrue(cell.getProblem().contains("pineapple"), cell.getProblem());

        Proposal row = card(block(HAWAII.replace("cell Toppings: tomato",
                "cell Toppings: pineapple")));
        assertEquals(Proposal.Status.INVALID, row.getStatus());
        assertTrue(row.getProblem().contains("pineapple"), row.getProblem());
        assertEquals("nothing called this", book.cell("pizzas", 4, 4),
                "checked on a copy: the sheet is as it was");
        assertEquals(4, book.get("pizzas").getLastRow());
        assertTrue(!book.isUnsaved(), "nothing to save");
    }

    @Test
    void anAcceptedCardIsOneUndoAndRechecks() {
        Proposal card = card(block(MUSHROOM));
        int before = rechecks;

        session.accept(card);
        assertEquals(Proposal.Status.ACCEPTED, now(card).getStatus(), now(card).getProblem());
        assertEquals("mushroom", book.cell("pizzas", 4, 4));
        assertEquals(before + 1, rechecks, "the editor checks its sheets again");
        String said = notices.get(notices.size() - 1);
        assertTrue(said.contains("Undo in the Sheets tab") && said.contains("Edit > Undo")
                && said.contains("Save"), said);

        book.undo();
        assertEquals("nothing called this", book.cell("pizzas", 4, 4), "one Undo takes it back");
    }

    @Test
    void nothingIsWrittenUntilSave() throws Exception {
        byte[] file = Files.readAllBytes(pizzas());
        session.accept(card(block(MUSHROOM)));
        session.accept(card(block(HAWAII)));
        assertEquals("mushroom", book.cell("pizzas", 4, 4));
        assertEquals(5, book.get("pizzas").getLastRow());
        assertArrayEquals(file, Files.readAllBytes(pizzas()), "the file as it was");
        assertTrue(book.isUnsaved(), "the person saves");
    }

    @Test
    void anAddedRowIsGivenItsIdentifierByOntoBoard() {
        Proposal card = card(block(HAWAII));
        assertEquals(Proposal.Status.OFFERED, card.getStatus(), card.getProblem());

        session.accept(card);
        assertEquals(Proposal.Status.ACCEPTED, now(card).getStatus(), now(card).getProblem());
        assertEquals(5, book.get("pizzas").getLastRow());
        assertEquals("hawaii", book.cell("pizzas", 5, 2));
        assertEquals("tomato", book.cell("pizzas", 5, 4));
        assertEquals("ex:pizza_003", book.cell("pizzas", 5, 1),
                "OntoBoard's identifier, in the shape of the sheet's own");
        assertTrue(notices.get(notices.size() - 1).contains("ex:pizza_003"), notices.toString());

        book.undo();
        assertEquals(4, book.get("pizzas").getLastRow(), "the row and its identifier: one Undo");
    }

    @Test
    void withNoEditorOpenAcceptOffersTheSheetsTab() {
        open = null;
        Proposal card = card(block(MUSHROOM));
        assertEquals(Proposal.Status.OFFERED, card.getStatus(), card.getProblem());
        assertTrue(String.join(" ", card.getNotes()).contains("Sheets tab"),
                card.getNotes().toString());

        session.accept(card);
        assertEquals(Collections.singletonList(SheetEditing.NONE_OPEN), offered);
        assertEquals(Proposal.Status.OFFERED, now(card).getStatus(), "accepted once it is open");
        assertEquals("nothing called this", book.cell("pizzas", 4, 4));
    }

    @Test
    void acceptAllTakesTheSheetCardsAsOneChange() {
        List<Proposal> cards = answer(block(MUSHROOM) + block("action: set-cell\n"
                + "sheet: pizzas\nrow: 3\nheading: Label\nwas: funghi\nvalue: funghi pizza"));
        assertEquals(2, cards.size());
        assertNull(session.acceptAll(last()));
        for (Proposal card : cards) {
            assertEquals(Proposal.Status.ACCEPTED, now(card).getStatus(), now(card).getProblem());
            assertEquals(2, now(card).getTogether());
        }
        assertEquals("funghi pizza", book.cell("pizzas", 3, 2));
        assertEquals("mushroom", book.cell("pizzas", 4, 4));

        book.undo();
        assertEquals("funghi", book.cell("pizzas", 3, 2));
        assertEquals("nothing called this", book.cell("pizzas", 4, 4), "both, in one Undo");
    }

    @Test
    void twoCardsForOneCellAreNotAcceptedTogether() {
        answer(block(MUSHROOM) + block(MUSHROOM.replace("value: mushroom", "value: tomato")));
        String why = session.acceptAll(last());
        assertNotNull(why);
        assertTrue(why.contains("reject one first"), why);
        assertEquals("nothing called this", book.cell("pizzas", 4, 4));
    }

    /**
     * S6 (1.159.0, C5): a fill answer's rows - the one naming nothing refused, the others added
     * together, each given its own identifier by OntoBoard, in one Undo.
     */
    @Test
    void aFillAnswersRowsAreAddedTogetherEachWithItsOwnIdentifier() {
        List<Proposal> cards = answer(block(HAWAII) + block("action: add-row\nsheet: pizzas\n"
                + "cell Label: marinara\ncell Kind: ex:Pizza\ncell Toppings: tomato")
                + block(HAWAII.replace("hawaii", "tropical").replace("cell Toppings: tomato",
                        "cell Toppings: pineapple")));
        assertEquals(3, cards.size());
        assertEquals(Proposal.Status.OFFERED, cards.get(0).getStatus(), cards.get(0).getProblem());
        assertEquals(Proposal.Status.OFFERED, cards.get(1).getStatus(), cards.get(1).getProblem());
        assertEquals(Proposal.Status.INVALID, cards.get(2).getStatus());

        assertNull(session.acceptAll(last()));
        assertEquals(6, book.get("pizzas").getLastRow());
        assertEquals("hawaii", book.cell("pizzas", 5, 2));
        assertEquals("marinara", book.cell("pizzas", 6, 2));
        assertEquals("ex:pizza_003", book.cell("pizzas", 5, 1));
        assertEquals("ex:pizza_004", book.cell("pizzas", 6, 1), "each its own");

        book.undo();
        assertEquals(4, book.get("pizzas").getLastRow(), "both rows: one Undo");
    }

    /**
     * S7 (1.159.0, C5): a clean answer for a name two terms share - the cell set to the one term's
     * identifier, its finding gone once accepted. A card that writes the shared name into another
     * cell is refused: it would make the finding it should answer.
     */
    @Test
    void aNameTwoTermsShareIsCleanedByTheOnesIdentifier() throws Exception {
        write("toppings.tsv", "ID\tLabel\tKind\n"
                + "ID\tLABEL\tTYPE\n"
                + "ex:topping_001\ttomato\tex:Topping\n"
                + "ex:topping_002\tmushroom\tex:Topping\n"
                + "ex:topping_003\ttomato\tex:Topping\n");
        book = SheetBook.open(folder).against(pizzeria, "the open ontology");
        assertTrue(ambiguousAt(3), "the finding answered: " + book.audit("pizzas"));

        List<Proposal> cards = answer(block("action: set-cell\nsheet: pizzas\nrow: 3\n"
                + "heading: Toppings\nwas: tomato\nvalue: ex:topping_001\n"
                + "reason: Two toppings are called tomato; this row means ex:topping_001.")
                + block(MUSHROOM.replace("value: mushroom", "value: tomato")));
        assertEquals(Proposal.Status.OFFERED, cards.get(0).getStatus(), cards.get(0).getProblem());
        assertEquals(Proposal.Status.INVALID, cards.get(1).getStatus(),
                "the shared name, written into row 4");
        assertTrue(cards.get(1).getProblem().contains("tomato"), cards.get(1).getProblem());

        session.accept(cards.get(0));
        assertEquals(Proposal.Status.ACCEPTED, now(cards.get(0)).getStatus(),
                now(cards.get(0)).getProblem());
        assertEquals("ex:topping_001", book.cell("pizzas", 3, 4));
        assertFalse(ambiguousAt(3), "answered: " + book.audit("pizzas"));
    }

    private boolean ambiguousAt(int row) {
        for (SheetAudit.Finding finding : book.audit("pizzas")) {
            if (finding.getKind() == SheetAudit.Kind.AMBIGUOUS_NAME && finding.getRow() == row) {
                return true;
            }
        }
        return false;
    }

    /** C6 (1.159.0): the open sheets' findings, counted by sheet, for the next step. */
    @Test
    void theOpenSheetsFindingsAreCountedBySheet() {
        java.util.Map<String, Integer> found = open.findingsBySheet();

        assertTrue(found.containsKey("pizzas") && found.get("pizzas") >= 1, found.toString());
        assertFalse(found.containsKey("toppings"), found.toString());
    }

    /**
     * E1 (I1): the chip the assistant read identifies its rows. A row put in above one since
     * moves it down, and the card changes it there, not the row that took its number.
     */
    @Test
    void aCardFollowsTheRowTheChipSentWhenARowGoesInAboveIt() {
        session.addContext(SheetRowsChip.of(open, "pizzas", Arrays.asList(4),
                Collections.<String>emptyList()));
        Proposal card = card(block(MUSHROOM));
        assertEquals(Proposal.Status.OFFERED, card.getStatus(), card.getProblem());
        book.insertRow("pizzas", 3);
        book.setCell("pizzas", 4, 4, "nothing called this");

        session.accept(card);

        assertEquals(Proposal.Status.ACCEPTED, now(card).getStatus(), now(card).getProblem());
        assertEquals("mushroom", book.cell("pizzas", 5, 4), "odd pizza, the row it read");
        assertEquals("nothing called this", book.cell("pizzas", 4, 4),
                "the row put in above it");
    }

    private static String block(String body) {
        return "```ontoboard-proposal\n" + body + "\n```\n";
    }

    private List<Proposal> answer(String reply) {
        client.deltas = Arrays.asList("I suggest this.\n" + reply);
        session.send("Fix the sheet.");
        return last().getProposals();
    }

    private Proposal card(String reply) {
        return answer(reply).get(0);
    }

    private Turn last() {
        return session.turns().get(session.turns().size() - 1);
    }

    private Proposal now(Proposal card) {
        for (Turn turn : session.turns()) {
            for (Proposal proposal : turn.getProposals()) {
                if (proposal.getId() == card.getId()) {
                    return proposal;
                }
            }
        }
        throw new AssertionError("no card " + card.getId());
    }

    private Path pizzas() {
        return new File(folder, "pizzas.tsv").toPath();
    }

    private void write(String name, String text) throws Exception {
        Files.write(new File(folder, name).toPath(), text.getBytes(StandardCharsets.UTF_8));
    }
}

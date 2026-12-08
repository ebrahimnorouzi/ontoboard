package de.fizkarlsruhe.ise.ontoboard.menu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.assistant.context.ContextItem;
import de.fizkarlsruhe.ise.ontoboard.assistant.session.Questions;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.model.IRI;

/**
 * N12 (1.158.0): a result handed to the assistant - what its dialog showed, as the text of one
 * chip: capped, saying what it left out, and with no key in it.
 */
class ResultContextTest {

    private static final List<String> NO_KEYS = Collections.<String>emptyList();

    /** A build that stopped: 400 rows and 301 lines of log, far more than a chip holds. */
    private static OperationResult longBuild() {
        OperationResult.Builder build = OperationResult.of("Build")
                .columns("rule", "term", "message");
        for (int i = 1; i <= 400; i++) {
            build.row("missing_definition", "term " + i, "Term " + i
                    + " has no definition, and every term needs one.");
        }
        for (int i = 1; i <= 300; i++) {
            build.note("log line " + i + " of the make run, saying what it did at this step");
        }
        // The reason is the log's last line too.
        return build.failed("make prepare_release stopped: 400 terms have no definition.")
                .build();
    }

    private static int count(String text, String start) {
        int lines = 0;
        for (String line : text.split("\n")) {
            if (line.startsWith(start)) {
                lines++;
            }
        }
        return lines;
    }

    @Test
    void aLongResultIsCappedAndSaysWhatItLeftOut() {
        List<ContextItem> chips = ResultContext.of(longBuild(), NO_KEYS);

        assertEquals(1, chips.size(), chips.toString());
        ContextItem chip = chips.get(0);
        assertEquals(ContextItem.Kind.RESULT, chip.getKind());
        assertEquals("Result: Build failed", chip.getTitle());
        String text = chip.getText();
        assertEquals(6000, ResultContext.CAP);
        assertTrue(text.length() <= ResultContext.CAP, text.length() + " characters");
        assertTrue(text.startsWith("OntoBoard: Build\n"), text);
        assertTrue(text.contains("make prepare_release stopped: 400 terms have no definition."),
                text);
        assertTrue(text.contains("\nrule | term | message\n"), "the table's columns: " + text);
        assertTrue(text.contains("\nmissing_definition | term 1 | Term 1 has no definition"),
                "its first rows: " + text);
        Matcher rows = Pattern.compile("and (\\d+) more rows, not sent\\.").matcher(text);
        assertTrue(rows.find(), text);
        int rowsSent = count(text, "missing_definition | ");
        assertEquals(400, rowsSent + Integer.parseInt(rows.group(1)), "every row sent or counted");
        Matcher log = Pattern.compile("the first (\\d+) lines of the log, not sent").matcher(text);
        assertTrue(log.find(), text);
        int logSent = count(text, "log line ") + 1;
        assertEquals(301, logSent + Integer.parseInt(log.group(1)), "every line sent or counted");
        assertTrue(text.contains("\nlog line 300 of the make run"), "the log's last lines: "
                + text);
        assertFalse(text.contains("log line 1 of the make run"), "not its first: " + text);
        assertTrue(text.endsWith("\nmake prepare_release stopped: 400 terms have no definition.\n"),
                "the log's last line last: " + text);
        assertTrue(rowsSent >= 20 && logSent >= 20, "both have room: " + rowsSent + " rows, "
                + logSent + " lines");
    }

    /**
     * Beside a table of any length, a short log is sent whole: the room it needs is kept for it,
     * and the table has the rest (self-review: a log of one line was left out when the table's
     * last row left it less room than a "not sent" line would need, and a log of two was cut
     * when its first line was shorter than that line).
     */
    @Test
    void aShortLogIsSentWholeBesideATableOfAnyLength() {
        for (int count = 1; count <= 400; count++) {
            OperationResult.Builder build = OperationResult.of("Quality report")
                    .columns("rule", "term", "message");
            for (int i = 1; i <= count; i++) {
                build.row("missing_definition", "term " + i, "No definition.");
            }
            OperationResult result = build.summary(count + " violations.").note("ok")
                    .warn(count + " violations.").build();

            String text = ResultContext.of(result, NO_KEYS).get(0).getText();

            assertTrue(text.endsWith("\nLog:\nok\n" + count + " violations.\n"), count
                    + " rows: " + text);
            assertTrue(text.length() <= ResultContext.CAP, count + " rows: " + text.length());
        }
    }

    /**
     * A table that fits is sent whole, however long the log beside it: no row is left out for
     * room kept for a "not sent" line that is not needed (self-review).
     */
    @Test
    void aTableThatFitsIsSentWholeBesideALongLog() {
        OperationResult.Builder build = OperationResult.of("Build").columns("step", "said")
                .row("prepare", "the first step, which says a good deal more than the next one")
                .row("x", "y");
        for (int i = 1; i <= 300; i++) {
            build.note("log line " + i + " of the make run, saying what it did at this step");
        }

        String text = ResultContext.of(build.failed("It stopped.").build(), NO_KEYS).get(0)
                .getText();

        assertTrue(text.contains("\nstep | said\nprepare | the first step, which says a good"
                + " deal more than the next one\nx | y\n\nLog:\n"), text);
        assertFalse(text.contains("more row"), text);
        assertTrue(text.length() <= ResultContext.CAP, text.length() + " characters");
    }

    /** A key OntoBoard knows, and one shaped like a cloud key, never reach a chip (KeyRedactor). */
    @Test
    void aKeyInTheLogIsRedacted() {
        String known = "my-own-proxy-key-0123456789";
        String shaped = "sk-ant-api03-Zx9Qw8Er7Ty6Ui5Op4As3Df2";
        OperationResult result = OperationResult.of("Release").columns("step", "said")
                .row("upload", "the server refused " + known)
                .note("curl -H 'x-api-key: " + shaped + "' https://api.example.org/v1")
                .failed("The upload was refused for the key " + known + ".").build();

        String whole = ResultContext.of(result, Collections.singletonList(known)).get(0)
                .getText();
        String row = ResultContext.ofRow(result, 0, Collections.singletonList(known)).get(0)
                .getText();

        for (String text : Arrays.asList(whole, row)) {
            assertFalse(text.contains(known), text);
            assertFalse(text.contains("Zx9Qw8Er7Ty6Ui5Op4As3Df2"), text);
            assertTrue(text.contains("the server refused (your key)"), text);
            assertTrue(text.contains("The upload was refused for the key (your key)."), text);
        }
        assertTrue(whole.contains("x-api-key: (a key)"), whole);
    }

    /**
     * A row's chip holds the operation, the summary and that row; the row's term comes as a term
     * chip, so the model reads the term's axioms too.
     */
    @Test
    void aRowCarriesItsTerm() {
        String margherita = "http://example.org/pizza#Margherita";
        OperationResult result = OperationResult.of("Quality report")
                .columns("rule", "term", "message")
                .rowAbout(margherita, "missing_definition", "margherita", "No definition.")
                .row("ontology_iri", "", "The ontology IRI does not resolve.")
                .summary("2 violations of the ROBOT report.")
                .warn("2 violations.").build();

        List<ContextItem> chips = ResultContext.ofRow(result, 0, NO_KEYS);

        assertEquals(2, chips.size(), chips.toString());
        assertEquals(ContextItem.Kind.RESULT, chips.get(0).getKind());
        assertEquals("Result: Quality report finished with warnings - row 1",
                chips.get(0).getTitle());
        String text = chips.get(0).getText();
        assertTrue(text.startsWith("OntoBoard: Quality report\n"), text);
        assertTrue(text.contains("2 violations of the ROBOT report."), text);
        assertTrue(text.contains("\nrule: missing_definition\n"), text);
        assertTrue(text.contains("\nterm: margherita\n"), text);
        assertTrue(text.contains("\nmessage: No definition.\n"), text);
        assertFalse(text.contains("does not resolve"), "only that row: " + text);
        assertEquals(ContextItem.term(IRI.create(margherita), false), chips.get(1));

        List<ContextItem> aboutNone = ResultContext.ofRow(result, 1, NO_KEYS);
        assertEquals(1, aboutNone.size(), "a row about no term: " + aboutNone);
        assertTrue(aboutNone.get(0).getText().contains(
                "\nmessage: The ontology IRI does not resolve.\n"), aboutNone.get(0).getText());
        assertEquals("Result: Quality report finished with warnings - row 2",
                aboutNone.get(0).getTitle());
    }

    /**
     * A row too long for a chip is cut there, saying how many of its columns were not sent; a row
     * the result does not have gives the whole result's chip.
     */
    @Test
    void aRowTooLongForAChipSaysWhatItLeftOut() {
        String[] names = new String[20];
        String[] cells = new String[20];
        for (int c = 0; c < 20; c++) {
            names[c] = "column" + c;
            cells[c] = new String(new char[400]).replace('\0', 'x');
        }
        OperationResult result = OperationResult.of("SPARQL").columns(names).row(cells)
                .summary("1 row.").build();

        String text = ResultContext.ofRow(result, 0, NO_KEYS).get(0).getText();

        assertTrue(text.length() <= ResultContext.CAP, text.length() + " characters");
        Matcher more = Pattern.compile("and (\\d+) more columns, not sent\\.").matcher(text);
        assertTrue(more.find(), text);
        assertEquals(20, count(text, "column") + Integer.parseInt(more.group(1)), text);
        assertEquals("Result: SPARQL finished", ResultContext.ofRow(result, 5, NO_KEYS).get(0)
                .getTitle(), "a row it does not have");
    }

    /** The questions asked with them, in the words of the notes (N12). */
    @Test
    void aResultAndARowAreAskedAboutAsTheNotesSay() {
        assertEquals("Explain this result: what went wrong, why, and how to fix it. Where the fix"
                + " is a change to the ontology, propose it.", Questions.explainResult());
        assertEquals("Explain this row of the result, and how to fix it. Where the fix is a change"
                + " to the ontology, propose it.", Questions.explainRow());
    }
}

package de.fizkarlsruhe.ise.ontoboard.assistant.history;

import de.fizkarlsruhe.ise.ontoboard.assistant.chat.Turn;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.Proposal;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.ProposalChanges;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.ProposalCheck;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.util.SimpleRenderer;

/**
 * A saved conversation's decisions as a table, one row per proposal (C7, 1.158.0): written beside
 * the conversation's Markdown at every save, and read back by History's summary, a spreadsheet and
 * the study's scripts.
 *
 * <p>Tab-separated in UTF-8, its first row naming the columns. A value holding a tab, a line break
 * or a double quote is put in double quotes, a quote inside doubled, as spreadsheets and pandas
 * read it. One a spreadsheet would calculate has an apostrophe before it ({@link #startsAFormula}),
 * taken off again here. A table is read back by its columns' names, so one with columns this version
 * does not know, or in another order, reads the same.
 */
public final class DecisionTable {

    /**
     * The columns, in the order they are written. {@code context} names the chips the question
     * was sent with, one per line - "Result: Build failed" for a question about a result (N12,
     * 1.158.0). {@code together} is how many changes were accepted with this one as one change,
     * by Accept all (N9, 1.158.0); empty for one accepted on its own. {@code edited} is what the
     * person changed before deciding - "renamed from 'thin base'" for a new term renamed on the
     * board (N11) - empty for nothing. {@code adds} and {@code removes} hold the axioms the change
     * adds and removes, one per line, as {@link #render} writes them.
     */
    public static final List<String> COLUMNS = Collections.unmodifiableList(Arrays.asList(
            "turn", "asked", "model", "question", "context", "kind", "term", "iri", "was", "now",
            "why", "reasoner", "problem", "decision", "decided", "together", "edited", "adds",
            "removes", "prompt"));

    private DecisionTable() {
    }

    /**
     * One row per proposal of these turns, the turns numbered from 1 as the Markdown numbers them.
     *
     * @param checks what the reasoner said of a proposal on a copy, or null
     */
    public static List<Map<String, String>> rows(List<Turn> turns,
            Function<Proposal, ProposalCheck.Check> checks) {
        OWLDataFactory factory = OWLManager.getOWLDataFactory();
        List<Map<String, String>> rows = new ArrayList<Map<String, String>>();
        int number = 0;
        for (Turn turn : turns) {
            number++;
            for (Proposal proposal : turn.getProposals()) {
                Map<String, String> row = new LinkedHashMap<String, String>();
                row.put("turn", Integer.toString(number));
                row.put("asked", when(turn.getStarted()));
                row.put("model", turn.getModel() == null || turn.getModel().isEmpty()
                        ? nonNull(turn.getConnectionName()) : turn.getModel());
                row.put("question", turn.getMessage().trim());
                row.put("context", context(turn));
                row.put("kind", proposal.kind());
                // A test card is about its question (1.159.0, C4), a reuse card its term (C3), a
                // sheet card where in the sheet (C5).
                de.fizkarlsruhe.ise.ontoboard.assistant.reuse.ReuseCandidates.Candidate reused =
                        proposal.getReuse().getCandidate();
                row.put("term", proposal.getAction() == Proposal.Action.RUN
                        ? nonNull(proposal.getStep().getTitle())
                        : proposal.getAction() == Proposal.Action.ADD_TEST
                        ? nonNull(proposal.getTest().getQuestion())
                        : proposal.getAction() != null && proposal.getAction().isSheet()
                        ? proposal.getSheetChange().where(proposal.getAction())
                        : reused != null ? reused.getLabel() : nonNull(proposal.getSubject()));
                row.put("iri", reused != null ? reused.getIri()
                        : proposal.getSubjectIri() == null ? ""
                        : proposal.getSubjectIri().toString());
                row.put("was", was(proposal));
                row.put("now", now(proposal));
                row.put("why", proposal.getReason() == null ? "" : proposal.getReason().trim());
                ProposalCheck.Check check = checks.apply(proposal);
                row.put("reasoner", check == null ? "" : check.describe());
                row.put("problem", nonNull(proposal.getProblem()));
                row.put("decision", decision(proposal));
                row.put("decided", proposal.getDecided() > 0 ? when(proposal.getDecided()) : "");
                row.put("together", proposal.getTogether() > 0
                        ? Integer.toString(proposal.getTogether()) : "");
                row.put("edited", nonNull(proposal.getEdited()));
                // One that cannot be applied changes nothing, whatever it resolved to.
                boolean applies = proposal.getStatus() != Proposal.Status.INVALID;
                row.put("adds", applies ? rendered(ProposalChanges.added(proposal, factory)) : "");
                row.put("removes", applies ? rendered(ProposalChanges.removed(proposal)) : "");
                // The task prompt that asked, and its hash (1.159.0, Phase 2); empty for a
                // question the person typed.
                row.put("prompt", turn.getTask() == null ? "" : turn.getTask().record());
                rows.add(row);
            }
        }
        return rows;
    }

    /**
     * An axiom as the table keeps it: annotations aside, IRIs in full, on one line - a line break
     * in a literal written as {@code \n}, a backslash as {@code \\}. Two axioms read the same
     * exactly when they are the same axiom, annotations aside.
     */
    public static String render(OWLAxiom axiom) {
        return new SimpleRenderer().render(axiom.getAxiomWithoutAnnotations())
                .replace("\\", "\\\\").replace("\r", "\\r").replace("\n", "\\n");
    }

    /** The rows as a table, in {@link #COLUMNS}. */
    public static String text(List<Map<String, String>> rows) {
        return text(COLUMNS, rows);
    }

    /** The rows as a table with these columns; a column a row lacks is empty. */
    public static String text(List<String> columns, List<Map<String, String>> rows) {
        StringBuilder out = new StringBuilder();
        line(out, columns);
        for (Map<String, String> row : rows) {
            List<String> values = new ArrayList<String>(columns.size());
            for (String column : columns) {
                values.add(nonNull(row.get(column)));
            }
            line(out, values);
        }
        return out.toString();
    }

    /**
     * A table read back, each row by the names in its first line: every one of {@link #COLUMNS},
     * empty where the table lacks it, then any other the table has.
     *
     * @throws IOException where a quoted value is never closed, naming the line it starts on
     */
    public static List<Map<String, String>> read(String text) throws IOException {
        List<String> problems = new ArrayList<String>();
        List<Map<String, String>> rows = read(text, problems);
        if (!problems.isEmpty()) {
            throw new IOException(problems.get(0));
        }
        return rows;
    }

    /**
     * A table read as far as it goes (C7, 1.158.0, for History's summary): the rows before a
     * quoted value that is never closed, and why it stops added to {@code problems}.
     */
    public static List<Map<String, String>> read(String text, List<String> problems) {
        List<List<String>> records = records(text, problems);
        List<Map<String, String>> rows = new ArrayList<Map<String, String>>();
        if (records.isEmpty()) {
            return rows;
        }
        List<String> header = records.get(0);
        for (List<String> values : records.subList(1, records.size())) {
            Map<String, String> row = new LinkedHashMap<String, String>();
            for (String column : COLUMNS) {
                row.put(column, "");
            }
            for (int c = 0; c < header.size() && c < values.size(); c++) {
                String value = values.get(c);
                row.put(header.get(c), value.startsWith("'") && startsAFormula(value)
                        ? value.substring(1) : value);
            }
            rows.add(row);
        }
        return rows;
    }

    private static List<List<String>> records(String text, List<String> problems) {
        List<List<String>> records = new ArrayList<List<String>>();
        List<String> record = new ArrayList<String>();
        StringBuilder field = new StringBuilder();
        boolean quoted = false;
        int line = 1;
        int quoteLine = 0;
        int n = text.length();
        int i = text.startsWith("\uFEFF") ? 1 : 0;
        while (i < n) {
            char c = text.charAt(i);
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < n && text.charAt(i + 1) == '"') {
                        field.append('"');
                        i += 2;
                    } else {
                        quoted = false;
                        i++;
                    }
                    continue;
                }
                if (c == '\n') {
                    line++;
                }
                field.append(c);
                i++;
                continue;
            }
            if (c == '"' && field.length() == 0) {
                // Only at a value's start: a quote inside one written by hand is a quote.
                quoted = true;
                quoteLine = line;
            } else if (c == '\t') {
                record.add(field.toString());
                field.setLength(0);
            } else if (c == '\n' || c == '\r') {
                if (c == '\r' && i + 1 < n && text.charAt(i + 1) == '\n') {
                    i++;
                }
                record.add(field.toString());
                field.setLength(0);
                if (record.size() > 1 || !record.get(0).isEmpty()) {
                    records.add(record);
                }
                record = new ArrayList<String>();
                line++;
            } else {
                field.append(c);
            }
            i++;
        }
        if (quoted) {
            // The record it is in is left out, and every one before it kept.
            problems.add("A quoted value starting on line " + quoteLine
                    + " is never closed, so the table stops there");
            return records;
        }
        if (field.length() > 0 || !record.isEmpty()) {
            record.add(field.toString());
            records.add(record);
        }
        return records;
    }

    /**
     * Whether a spreadsheet would calculate the value rather than show it: apostrophes and white
     * space aside, it starts with =, +, - or @. The values are a model's words and the person's, and
     * "=HYPERLINK(...)" became a link in the opened table (1.158.0's review). One that starts so
     * after apostrophes of its own gets one more, so that each reads back as it was.
     */
    private static boolean startsAFormula(String value) {
        int at = 0;
        while (at < value.length() && value.charAt(at) == '\'') {
            at++;
        }
        while (at < value.length() && Character.isWhitespace(value.charAt(at))) {
            at++;
        }
        return at < value.length() && "=+-@".indexOf(value.charAt(at)) >= 0;
    }

    private static void line(StringBuilder out, List<String> values) {
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) {
                out.append('\t');
            }
            String value = startsAFormula(values.get(i)) ? "'" + values.get(i) : values.get(i);
            if (value.indexOf('\t') >= 0 || value.indexOf('\n') >= 0 || value.indexOf('\r') >= 0
                    || value.indexOf('"') >= 0) {
                out.append('"').append(value.replace("\"", "\"\"")).append('"');
            } else {
                out.append(value);
            }
        }
        out.append('\n');
    }

    /** What the card struck through: a set's old values, or the axiom removed. */
    private static String was(Proposal proposal) {
        Proposal.Action action = proposal.getAction();
        if (action == Proposal.Action.REMOVE_AXIOM || action == Proposal.Action.REPLACE_AXIOM) {
            return nonNull(proposal.getShownAxiom());
        }
        if (action == Proposal.Action.SET) {
            return String.join("\n", proposal.getReplaced());
        }
        if (action == Proposal.Action.SET_CELL) {
            return proposal.getSheetChange().getWas();
        }
        return "";
    }

    /** What the card wrote under it: the value, the axiom added, or the term added (C1). */
    private static String now(Proposal proposal) {
        Proposal.Action action = proposal.getAction();
        if (action == Proposal.Action.ADD_AXIOM || (action != null && action.isNewTerm())) {
            return nonNull(proposal.getShownAxiom());
        }
        if (action == Proposal.Action.REPLACE_AXIOM) {
            return nonNull(proposal.getShownWith());
        }
        if (action == Proposal.Action.SET || action == Proposal.Action.ADD) {
            return proposal.getValueText();
        }
        if (action == Proposal.Action.ADD_TEST) {
            return nonNull(proposal.getTest().getFile());
        }
        if (action == Proposal.Action.SET_CELL) {
            return proposal.getValueText();
        }
        if (action == Proposal.Action.ADD_ROW) {
            return proposal.getSheetChange().cellsText();
        }
        if (action == Proposal.Action.REUSE && proposal.getReuse().getCandidate() != null
                && proposal.getReuse().getCandidate().getWhere()
                        == de.fizkarlsruhe.ise.ontoboard.assistant.reuse.ReuseCandidates.Where
                                .LIBRARY) {
            return "the pattern library: " + proposal.getReuse().getCandidate().getSource();
        }
        if (action == Proposal.Action.REUSE && proposal.getReuse().getCandidate() != null) {
            return proposal.getReuse().isImportedAlready() ? "used as it is, imported from "
                    + proposal.getReuse().getCandidate().getSource()
                    : proposal.getReuse().getCandidate().getSource() + ", "
                            + proposal.getReuse().getMethod().getLabel();
        }
        if (action == Proposal.Action.RUN) {
            return nonNull(proposal.getStep().getActionLabel());
        }
        return "";
    }

    /**
     * An accepted step card's decision (1.159.0, C6): a step run is not a change to the ontology,
     * so it is never checked as one still in effect.
     */
    public static final String RAN = "ran";

    /** As {@link #decision(Proposal.Status)} words it; an accepted step card "ran" (C6). */
    static String decision(Proposal proposal) {
        return proposal.getAction() == Proposal.Action.RUN
                && proposal.getStatus() == Proposal.Status.ACCEPTED ? RAN
                : decision(proposal.getStatus());
    }

    /** As the Markdown words it, without the reason a proposal cannot be applied. */
    static String decision(Proposal.Status status) {
        switch (status) {
            case ACCEPTED:
                return "accepted";
            case REJECTED:
                return "rejected";
            case REVISED:
                return "revision asked";
            case INVALID:
                return "cannot be applied";
            default:
                return "not decided";
        }
    }

    private static String rendered(List<OWLAxiom> axioms) {
        List<String> lines = new ArrayList<String>(axioms.size());
        for (OWLAxiom axiom : axioms) {
            lines.add(render(axiom));
        }
        return String.join("\n", lines);
    }

    /** "2026-12-05T14:30:12+01:00": local time with its offset. */
    private static String when(long millis) {
        return new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.ROOT)
                .format(new Date(millis));
    }

    private static String nonNull(String text) {
        return text == null ? "" : text;
    }

    /** The titles of the chips the question was sent with, one per line (N12). */
    private static String context(Turn turn) {
        List<String> titles = new ArrayList<String>();
        for (String title : turn.getContextTitles()) {
            titles.add(nonNull(title).replaceAll("[\\r\\n]+", " ").trim());
        }
        return String.join("\n", titles);
    }
}

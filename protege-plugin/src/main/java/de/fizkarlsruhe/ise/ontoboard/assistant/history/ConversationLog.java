package de.fizkarlsruhe.ise.ontoboard.assistant.history;

import de.fizkarlsruhe.ise.ontoboard.assistant.chat.Turn;
import de.fizkarlsruhe.ise.ontoboard.assistant.connect.Reply;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.Proposal;
import de.fizkarlsruhe.ise.ontoboard.assistant.proposals.ProposalCheck;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.text.SimpleDateFormat;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/**
 * One conversation, saved in the project as Markdown (round-2 spec, "Chat history";
 * maintainer: "saved and annotated clearly, when, which models used").
 *
 * <ul>
 *   <li>A header: when it started, which OntoBoard, which ontology and version, which
 *       connection and model, which role.</li>
 *   <li>Each turn: when it was asked, the context sent, the model that answered with its time
 *       and tokens, the answer as it came, and its proposals with what the person did.</li>
 * </ul>
 *
 * <p>Each write is the whole conversation, so the file is always complete and a crash loses at
 * most the answer in progress. Every write goes through {@link KeyRedactor} first.
 */
public final class ConversationLog {

    /** What the header says. */
    public static final class Header {
        private final long started;
        private final String ontoBoardVersion;
        private final String ontologyIri;
        private final String ontologyVersionIri;
        private final String connectionName;
        private final String kind;
        private final String host;
        private final String model;
        private final String role;

        public Header(long started, String ontoBoardVersion, String ontologyIri,
                String ontologyVersionIri, String connectionName, String kind, String host,
                String model, String role) {
            this.started = started;
            this.ontoBoardVersion = ontoBoardVersion;
            this.ontologyIri = ontologyIri;
            this.ontologyVersionIri = ontologyVersionIri;
            this.connectionName = connectionName;
            this.kind = kind;
            this.host = host;
            this.model = model;
            this.role = role;
        }
    }

    private final File file;
    private final File table;
    private final Header header;

    private ConversationLog(File file, Header header) {
        this.file = file;
        this.table = tableOf(file);
        this.header = header;
    }

    /**
     * A log in {@code directory} named {@code stem.md}, or {@code stem-2.md} and so on when that
     * name is taken: two conversations started in the same second are two files. A name whose
     * table is left without its Markdown is taken too (C7, 1.158.0).
     */
    public static ConversationLog start(File directory, String stem, Header header) {
        File file = new File(directory, stem + ".md");
        for (int n = 2; file.exists() || tableOf(file).exists(); n++) {
            file = new File(directory, stem + "-" + n + ".md");
        }
        return new ConversationLog(file, header);
    }

    /** "2026-11-06-143012-ollama.tsv" beside "2026-11-06-143012-ollama.md". */
    static File tableOf(File markdown) {
        String name = markdown.getName();
        return new File(markdown.getParentFile(), (name.endsWith(".md")
                ? name.substring(0, name.length() - ".md".length()) : name) + ".tsv");
    }

    /** "2026-11-06-143012-ollama": the start, in local time, and the connection's name. */
    public static String stem(long started, String connectionName) {
        String name = connectionName == null ? "" : connectionName.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        String when = new SimpleDateFormat("yyyy-MM-dd-HHmmss", Locale.ROOT)
                .format(new Date(started));
        return name.isEmpty() ? when : when + "-" + name;
    }

    public File getFile() {
        return file;
    }

    /**
     * The table of its decisions beside it, one row per proposal (C7, 1.158.0): see
     * {@link DecisionTable}.
     */
    public File getTable() {
        return table;
    }

    /**
     * Writes the whole conversation, keys redacted, replacing what the file held - and the table
     * of its decisions beside it, from the same turns (C7, 1.158.0).
     */
    public void write(List<Turn> turns, Collection<String> keys,
            Function<Proposal, ProposalCheck.Check> checks) throws IOException {
        File directory = file.getAbsoluteFile().getParentFile();
        Files.createDirectories(directory.toPath());
        replace(file, KeyRedactor.redact(render(turns, checks), keys));
        List<java.util.Map<String, String>> rows = DecisionTable.rows(turns, checks);
        // Value by value: a key matched across the whitespace between two values would take the
        // tab between them with it.
        for (java.util.Map<String, String> row : rows) {
            row.replaceAll((column, value) -> KeyRedactor.redact(value, keys));
        }
        replace(table, DecisionTable.text(rows));
    }

    /** Written whole beside it first, then moved over it: a crash leaves the file as it was. */
    private static void replace(File target, String text) throws IOException {
        File partial = new File(target.getAbsoluteFile().getParentFile(),
                target.getName() + ".part");
        Files.write(partial.toPath(), text.getBytes(StandardCharsets.UTF_8));
        Files.move(partial.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
    }

    String render(List<Turn> turns, Function<Proposal, ProposalCheck.Check> checks) {
        StringBuilder out = new StringBuilder();
        out.append("# OntoBoard assistant conversation\n\n");
        out.append("| | |\n|---|---|\n");
        row(out, "Started", new SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.ROOT)
                .format(new Date(header.started)));
        row(out, "OntoBoard", header.ontoBoardVersion);
        row(out, "Ontology", header.ontologyIri);
        row(out, "Ontology version", header.ontologyVersionIri);
        row(out, "Connection", header.connectionName + " (" + header.kind + ") at "
                + header.host);
        row(out, "Model", header.model);
        row(out, "Role", header.role);
        out.append("\nWritten by OntoBoard after each answer. Keys are never written: a key"
                + " OntoBoard knows reads \"(your key)\", and anything shaped like one \"(a"
                + " key)\".\n");
        int number = 0;
        for (Turn turn : turns) {
            number++;
            out.append("\n## ").append(number).append(" · You · ")
                    .append(new SimpleDateFormat("HH:mm:ss", Locale.ROOT)
                            .format(new Date(turn.getStarted())))
                    .append("\n\n").append(turn.getMessage().trim()).append("\n\n");
            if (turn.getTask() != null) {
                // The task's prompt and its hash (1.159.0, Phase 2): the words that asked.
                out.append("Task prompt: ").append(turn.getTask().describe()).append("\n\n");
            }
            if (!turn.getContextTitles().isEmpty()) {
                out.append("Context: ").append(String.join(", ", turn.getContextTitles()))
                        .append("\n\n");
            }
            out.append("### Assistant · ").append(answeredBy(turn)).append("\n\n");
            out.append(turn.getReply().trim()).append('\n');
            if (turn.getError() != null) {
                out.append("\n_Ended early: ").append(turn.getError()).append("_\n");
            }
            if (!turn.getProposals().isEmpty()) {
                out.append("\n**Proposals**\n\n");
                int together = 0;
                for (Proposal proposal : turn.getProposals()) {
                    proposal(out, proposal, checks.apply(proposal));
                    together = Math.max(together, proposal.getTogether());
                }
                // N9 (1.158.0): accepted by Accept all, and what the reasoner found of them all.
                if (together > 0) {
                    out.append("\nAccepted together: ").append(together)
                            .append(" changes, one Undo.\n");
                }
                if (turn.getTogetherCheck() != null) {
                    out.append("\nChecked together: ").append(turn.getTogetherCheck().describe())
                            .append('\n');
                }
            }
        }
        return out.toString();
    }

    private static void row(StringBuilder out, String name, String value) {
        String shown = value == null || value.trim().isEmpty() ? "(none)"
                : value.replace("|", "\\|").replace('\n', ' ');
        out.append("| ").append(name).append(" | ").append(shown).append(" |\n");
    }

    /** "qwen2.5:7b (ollama) · 4.2 s · 1,840 → 96 tokens". */
    private static String answeredBy(Turn turn) {
        String model = turn.getModel();
        int space = model.indexOf(' ');
        StringBuilder out = new StringBuilder();
        if (space > 0) {
            out.append(model.substring(space + 1)).append(" (").append(model, 0, space)
                    .append(')');
        } else {
            out.append(model.isEmpty() ? turn.getConnectionName() : model);
        }
        Reply info = turn.getReplyInfo();
        if (info != null) {
            if (info.getMillis() > 0) {
                out.append(String.format(Locale.ROOT, " · %.1f s", info.getMillis() / 1000.0));
            }
            if (info.getInputTokens() != Reply.UNKNOWN
                    && info.getOutputTokens() != Reply.UNKNOWN) {
                out.append(String.format(Locale.ROOT, " · %,d → %,d tokens",
                        info.getInputTokens(), info.getOutputTokens()));
            }
        }
        return out.toString();
    }

    private static void proposal(StringBuilder out, Proposal proposal,
            ProposalCheck.Check check) {
        out.append("- ").append(proposal.describe()).append(": ").append(done(proposal))
                .append('\n');
        if (proposal.getAction() != null && proposal.getAction().isLogic()) {
            // As written, under the ontology's names (review 1.139.0 I1).
            if (proposal.getAction() == Proposal.Action.REMOVE_AXIOM) {
                out.append("  - axiom: ").append(nonNull(proposal.getShownAxiom())).append('\n');
            } else if (proposal.getAction() == Proposal.Action.ADD_AXIOM) {
                out.append("  - adds: ").append(nonNull(proposal.getShownAxiom())).append('\n');
            } else {
                out.append("  - removes: ").append(nonNull(proposal.getShownAxiom()))
                        .append('\n');
                out.append("  - adds: ").append(nonNull(proposal.getShownWith())).append('\n');
            }
            for (String note : proposal.getNotes()) {
                out.append("  - note: ").append(note).append('\n');
            }
            if (check != null) {
                out.append("  - reasoner: ").append(check.describe()).append('\n');
            }
        } else if (proposal.getAction() != null && proposal.getAction().isNewTerm()) {
            // C1 (1.158.0): what the card said it adds, under the name it shows - the answer's, or
            // the one the person gave it on the board (N11); one that cannot be applied adds
            // nothing, and gets no line saying it does.
            if (proposal.getShownAxiom() != null) {
                out.append("  - adds: ").append(proposal.getShownAxiom()).append('\n');
            }
            // N11 (1.158.0): what the person changed before deciding, as the table's "edited".
            if (proposal.getEdited() != null) {
                out.append("  - edited: ").append(proposal.getEdited()).append('\n');
            }
        } else {
            for (String was : proposal.getReplaced()) {
                out.append("  - was: ").append(was).append('\n');
            }
            if (proposal.getAction() == Proposal.Action.RUN) {
                // C6 (1.159.0): a step card runs its step's button; it has no value.
                if (proposal.getStep().getActionLabel() != null) {
                    out.append("  - runs: ").append(proposal.getStep().getActionLabel())
                            .append('\n');
                }
            } else if (proposal.getAction() == Proposal.Action.ADD_TEST) {
                // C4 (1.159.0): a test card writes a file; it has no value.
                if (proposal.getTest().getFile() != null) {
                    out.append("  - writes: ").append(proposal.getTest().getFile()).append('\n');
                }
            } else if (proposal.getAction() == Proposal.Action.REUSE) {
                // C3 (1.159.0): a reuse card brings a term from its source; it has no value.
                de.fizkarlsruhe.ise.ontoboard.assistant.reuse.ReuseCandidates.Candidate found =
                        proposal.getReuse().getCandidate();
                if (found != null) {
                    out.append("  - reuses: ").append(found.getIri()).append(", from ")
                            .append(found.getWhere() == de.fizkarlsruhe.ise.ontoboard.assistant
                                    .reuse.ReuseCandidates.Where.LIBRARY
                                    ? "the pattern library: " + found.getSource()
                                    : found.getSource() + ", "
                                            + (proposal.getReuse().isImportedAlready()
                                                    ? "used as it is"
                                                    : proposal.getReuse().getMethod().getLabel()))
                            .append('\n');
                }
            } else if (proposal.getAction() != null && proposal.getAction().isSheet()) {
                // C5 (1.159.0): where in the sheet; what the cell held and holds now, or the new
                // row's cells.
                de.fizkarlsruhe.ise.ontoboard.assistant.proposals.ProposedSheetChange sheet =
                        proposal.getSheetChange();
                out.append("  - in: ").append(sheet.where(proposal.getAction())).append('\n');
                if (proposal.getAction() == Proposal.Action.ADD_ROW) {
                    out.append("  - adds: ").append(sheet.cellsText()).append('\n');
                } else {
                    out.append("  - was: ").append(sheet.getWas()).append('\n');
                    out.append("  - now: ").append(proposal.getValueText()).append('\n');
                }
            } else {
                out.append("  - now: ").append(proposal.getValueText()).append('\n');
            }
        }
        if (proposal.getReason() != null && !proposal.getReason().trim().isEmpty()) {
            out.append("  - why: ").append(proposal.getReason().trim()).append('\n');
        }
    }

    private static String done(Proposal proposal) {
        switch (proposal.getStatus()) {
            case ACCEPTED:
                return proposal.getAction() == Proposal.Action.RUN ? DecisionTable.RAN
                        : "accepted";
            case REJECTED:
                return "rejected";
            case REVISED:
                return "revision asked";
            case INVALID:
                return "cannot be applied (" + nonNull(proposal.getProblem()) + ")";
            default:
                return "not decided";
        }
    }

    private static String nonNull(String text) {
        return text == null ? "" : text;
    }
}

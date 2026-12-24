package de.fizkarlsruhe.ise.ontoboard.menu;

import de.fizkarlsruhe.ise.ontoboard.prov.Provenance;
import de.fizkarlsruhe.ise.ontoboard.prov.ProvenanceSettings;
import de.fizkarlsruhe.ise.ontoboard.Counted;
import de.fizkarlsruhe.ise.ontoboard.robot.Explanations;
import de.fizkarlsruhe.ise.ontoboard.robot.TemplateSheet;
import de.fizkarlsruhe.ise.ontoboard.sheet.BuildRecord;
import de.fizkarlsruhe.ise.ontoboard.sheet.SheetAudit;
import de.fizkarlsruhe.ise.ontoboard.sheet.SheetBook;
import java.io.File;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.semanticweb.owlapi.model.AddAxiom;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAnnotationAssertionAxiom;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLEntity;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyChange;
import org.semanticweb.owlapi.model.RemoveAxiom;

/**
 * ROBOT &gt; Template - a spreadsheet of terms, turned into axioms.
 *
 * <p>The single most used ROBOT feature in OBO projects, and the one that decides whether a domain
 * expert can contribute at all. Somebody who knows what a copolymer is, and has no intention of
 * learning Manchester syntax, fills in a spreadsheet; forty terms with definitions, parents and
 * sources arrive as axioms in one step. Until now that workflow lived entirely on the command line,
 * which is precisely where the person it is for will not go.
 */
public class TemplateAction extends OntoBoardAction {

    private static final long serialVersionUID = 1L;

    private static final String OPTION_FILE = "file";
    private static final String OPTION_OUTCOME = "outcome";

    /** How many rows of a table are worth reading before it stops being a report. */
    private static final int MAX_LISTED = 500;

    /** What to do with the result. */
    private enum Outcome {
        CHECK("Check it, change nothing"),
        ADD("Add the axioms to this ontology"),
        FOLDER("Add every sheet in its folder"),
        STARTER("Write me a template to start from");

        private final String label;

        Outcome(String label) {
            this.label = label;
        }

        String getLabel() {
            return label;
        }
    }

    private volatile File file;
    private volatile Outcome outcome = Outcome.CHECK;

    @Override
    protected String operationName() {
        return "Build from sheets";
    }

    /**
     * Where Browse begins: the folder the sheet editor finds for the active ontology, so a
     * project's templates are one click away rather than six folders down from home.
     */
    private String templatesFolder() {
        try {
            org.semanticweb.owlapi.model.OWLOntology active = getOWLModelManager() == null ? null
                    : getOWLModelManager().getActiveOntology();
            de.fizkarlsruhe.ise.ontoboard.sheet.TemplateDiscovery found =
                    de.fizkarlsruhe.ise.ontoboard.sheet.TemplateDiscovery.of(fileOf(active));
            File folder = found.getFolderForNewSheets();
            return folder == null || !folder.isDirectory() ? "" : folder.getAbsolutePath();
        } catch (RuntimeException noOntology) {
            return "";
        }
    }

    @Override
    protected boolean configure() {
        Map<String, String> chosen = ParameterDialog.show(getOWLWorkspace(), "Build from sheets",
                "A ROBOT template is a table whose first row is your own column headings, whose "
                        + "second row says what each column means, and whose remaining rows are "
                        + "terms - one per row. TSV or CSV.",
                Arrays.asList(
                        Parameter.of(OPTION_FILE, "Template file", Parameter.Kind.FILE)
                                .required()
                                .defaultValue(file == null ? "" : file.getAbsolutePath())
                                .startIn(templatesFolder())
                                .help("The spreadsheet, saved as .tsv or .csv. Every spreadsheet "
                                        + "program exports both; which one you pick makes no "
                                        + "difference except that a definition containing a comma "
                                        + "is less trouble in a TSV.\n\nIf you have not written "
                                        + "one yet, name a file that does not exist and choose "
                                        + "'Write me a template to start from'.")
                                .build(),
                        Parameter.of(OPTION_OUTCOME, "Then", Parameter.Kind.CHOICE)
                                .choices(Outcome.CHECK.getLabel(), Outcome.ADD.getLabel(),
                                        Outcome.FOLDER.getLabel(), Outcome.STARTER.getLabel())
                                .defaultValue(Outcome.CHECK.getLabel())
                                .required()
                                .help("Check it first. Every problem in the sheet is reported at "
                                        + "once, with its row and column - unlike ROBOT itself, "
                                        + "which stops at the first one.\n\nA sheet may name "
                                        + "the rows of every other sheet in the same folder, by "
                                        + "label or by ID, in any order: they are all read "
                                        + "before this one is built. 'Add every sheet in its "
                                        + "folder' builds all of them that way at once.\n\n"
                                        + "Adding the axioms "
                                        + "puts them straight into the ontology you have open, "
                                        + "where Edit > Undo reverses the lot in one step. An ODK "
                                        + "project may prefer to keep template output in its own "
                                        + "component file, which the Makefile regenerates - in "
                                        + "that case run the template from the command line and "
                                        + "let the build own the file.")
                                .build()));
        if (chosen == null) {
            return false;
        }
        String path = chosen.get(OPTION_FILE);
        file = path == null || path.trim().isEmpty() ? null : new File(path.trim());
        for (Outcome candidate : Outcome.values()) {
            if (candidate.getLabel().equals(chosen.get(OPTION_OUTCOME))) {
                outcome = candidate;
            }
        }
        return true;
    }

    @Override
    protected OperationResult run(OWLOntology ontology) {
        OperationResult.Builder result = OperationResult.of(operationName());
        if (file == null) {
            return result.failed("No template file was given.").build();
        }
        if (outcome == Outcome.STARTER) {
            return writeStarter(ontology, result);
        }
        if (!file.isFile()) {
            return result.failed(file.getAbsolutePath() + " is not there. To start from a "
                    + "worked example, run this again with 'Write me a template to start "
                    + "from'.").build();
        }
        Map<String, List<List<String>>> sheets = sheetsBeside(file, result);
        warnAboutTheSheets(sheets, outcome == Outcome.FOLDER ? null : file.getName(), ontology,
                result);
        if (outcome == Outcome.FOLDER) {
            return addFolder(ontology, sheets, result);
        }

        // The other sheets in the folder are read first, so this one can name their rows - as
        // the sheet editor offers them and Check sheets... accepts them.
        TemplateSheet.Names names = TemplateSheet.namesOf(sheets, ontology, prefixesOf(ontology),
                file.getName());
        List<List<String>> rows = TemplateSheet.read(file);
        TemplateSheet.Result sheet = TemplateSheet.run(file.getName(), rows, ontology,
                prefixesOf(ontology),
                IRI.create("http://www.ontoboard.org/template/" + file.getName()), names);

        result.note("Template: " + file.getAbsolutePath());
        noteNames(names, file.getName(), result);
        result.note("Rows of terms: " + sheet.getDataRows());
        reportProblems(sheet, result);
        for (TemplateSheet.Problem warning : sheet.getWarnings()) {
            result.warn(warning.where() + ": " + warning.getMessage());
        }

        if (sheet.isTemplateUnusable()) {
            return result.failed("The row saying what the columns mean could not be read, so "
                    + "nothing was generated. Every other row depends on it.").build();
        }
        result.note("Axioms generated: " + sheet.getAxiomCount());

        if (outcome == Outcome.CHECK) {
            return result.summary(describe(sheet) + " Nothing was changed.").build();
        }
        return add(ontology, sheet, rows, sheets, result);
    }

    /** Every problem, with its row and column, so the whole sheet can be fixed in one pass. */
    private void reportProblems(TemplateSheet.Result sheet, OperationResult.Builder result) {
        if (sheet.getProblems().isEmpty()) {
            return;
        }
        result.columns("Where", "Cell", "Problem");
        int listed = 0;
        for (TemplateSheet.Problem problem : sheet.getProblems()) {
            if (listed++ >= MAX_LISTED) {
                break;
            }
            result.row(problem.where(), problem.getCell(), problem.getMessage());
        }
        if (sheet.getProblems().size() > MAX_LISTED) {
            result.note("Listing the first " + MAX_LISTED + " of "
                    + sheet.getProblems().size() + ".");
        }
        if (!sheet.isTemplateUnusable()) {
            result.warn(sheet.getProblems().size() + " row"
                    + (sheet.getProblems().size() == 1 ? "" : "s")
                    + " could not be read in full. What those rows say beyond the failing cell - "
                    + "usually the identifier and the label - is still generated, so adding the "
                    + "axioms now would create those terms without the part that failed.");
        }
    }

    /**
     * Builds the sheet into the ontology, through the model manager so that undo works, and
     * replacing what its earlier builds added that it no longer says (E6, 1.156.0). A graph's
     * first record reads the folder's other sheets too (N57, 1.157.0).
     */
    private OperationResult add(OWLOntology ontology, TemplateSheet.Result sheet,
            List<List<String>> rows, Map<String, List<List<String>>> folder,
            OperationResult.Builder result) {
        File graphFile = fileOf(ontology);
        String key = sheetKey(graphFile, file);
        File chosen = file;
        Plan plan = buildInto(ontology, graphFile,
                Collections.singletonMap(key, sheet.getOntology()),
                Collections.singletonMap(key, SheetRows.of(rows, prefixesOf(ontology), sheet)),
                ProvenanceSettings.load(), askedInDialogs(), throughProtege(), result,
                goneFrom(graphFile), false,
                () -> unbuiltBeside(ontology, prefixesOf(ontology), graphFile, folder, chosen));
        if (plan == null) {
            return result.build();
        }
        if (plan.changes().isEmpty()) {
            if (sheet.getAxiomCount() == 0) {
                return result.failed("The template produced no axioms, so there is nothing to "
                        + "add.").build();
            }
            return result.summary("Nothing to add - this ontology already has every axiom the "
                    + "template produces.").build();
        }
        result.note(UNDO_NOTE);
        return result.summary(builtFromRows(plan.added(), plan.removals().size(),
                sheet.getDataRows(), sheet.getProblems().size())).build();
    }

    /** What a build's log says of Undo: it takes back what was taken away as well. */
    static final String UNDO_NOTE = "Edit > Undo takes the whole build back in one step.";

    /** "Added 2 axioms and took away 1 from 3 rows." (E6, 1.156.0). */
    static String builtFromRows(int added, int removed, int rows, int problems) {
        return "Added " + Counted.of(added, "axiom", "axioms")
                + (removed == 0 ? "" : " and took away " + removed) + " from "
                + Counted.of(rows, "row", "rows") + "."
                + (problems == 0 ? "" : " " + Counted.of(problems, "row", "rows") + " "
                        + Counted.word(problems, "was", "were")
                        + " only partly read - see the table.");
    }

    /** What adding these generated ontologies changes: their axioms the ontology lacks, and who
     * added the terms that are new - with the provenance settings given. */
    static List<OWLOntologyChange> changesFor(OWLOntology ontology, List<OWLOntology> generated,
            ProvenanceSettings settings) {
        List<OWLOntologyChange> changes = new ArrayList<OWLOntologyChange>();
        java.util.Set<OWLAxiom> seen = new java.util.HashSet<OWLAxiom>();
        java.util.Set<IRI> introduced = new java.util.LinkedHashSet<IRI>();
        for (OWLOntology each : generated) {
            if (each == null) {
                continue;
            }
            for (OWLAxiom axiom : each.getAxioms()) {
                if (!ontology.containsAxiom(axiom) && seen.add(axiom)) {
                    changes.add(new AddAxiom(ontology, axiom));
                }
            }
            for (OWLEntity entity : each.getSignature()) {
                // New means new to the ontology AND to everything it imports, and never OWL's own
                // vocabulary. pizza-bfo's graph imports the ontology's release, and a row typed
                // hawaiian - a class only the release declares - had the participant stamped as
                // its contributor, along with rdfs:label and rdf:PlainLiteral. EditWatcher keeps
                // the same rule: a term somebody else owns is not ours to stamp.
                if (entity.isBuiltIn() || ontology.containsEntityInSignature(entity.getIRI(),
                        org.semanticweb.owlapi.model.parameters.Imports.INCLUDED)) {
                    continue;
                }
                introduced.add(entity.getIRI());
            }
        }
        if (changes.isEmpty()) {
            return changes;
        }
        // Who added these terms, on the same terms as everywhere else. A batch of forty terms
        // arriving anonymously is exactly the case where "who added this" gets asked later.
        if (settings.shouldStamp(ontology, false)) {
            changes.addAll(0, Provenance.declareProperties(ontology));
            for (IRI term : introduced) {
                changes.addAll(Provenance.stampNew(ontology, term, settings.canonicalAgent(),
                        Provenance.today()));
            }
        }
        return changes;
    }

    // ==================================================== building a sheet again (E6, 1.156.0, N17)
    //
    // A build only ever added: a label corrected in a sheet gave the individual a second label,
    // and nothing told which of the two the sheet had built (guide B, B-S6). Each build now keeps
    // a record beside the graph of what each sheet added, and the next build of a sheet takes away
    // what the sheet no longer says - in the same change as what it adds, so that one Undo takes
    // the build back.

    /** At most this many of a build's changes are listed in its log, each kind. */
    private static final int MAX_CHANGES_LISTED = 50;

    /** The preview's first column. */
    static final String TAKES_AWAY = "Takes away";
    /** The preview's first column for what a sheet that is gone built (N56, 1.157.0). */
    static final String TAKES_AWAY_GONE = "Takes away - built by a sheet that is gone";
    static final String ADDS = "Adds";

    /** What a build asks the person: the action asks in dialogs, a test answers. */
    interface Questions {

        /**
         * Whether the axioms the sheets produce, which a graph without a record already has, are
         * taken as theirs - so that a later build takes one away when its sheet stops saying it.
         */
        boolean takeAsTheirs(int axioms);

        /** Whether to apply a plan that takes axioms away; the plan is the preview. */
        boolean apply(Plan plan);
    }

    /** One axiom a build adds or takes away: the sheet it is the record of, and its row. */
    static final class Change {
        private final String sheet;
        private final int row;
        private final OWLAxiom axiom;

        Change(String sheet, int row, OWLAxiom axiom) {
            this.sheet = sheet;
            this.row = row;
            this.axiom = axiom;
        }

        String getSheet() {
            return sheet;
        }

        /**
         * The row whose identifier the axiom is about, numbered as the spreadsheet numbers it;
         * 0 when no row of the sheet is - a row that is gone, say.
         */
        int getRow() {
            return row;
        }

        OWLAxiom getAxiom() {
            return axiom;
        }

        /** "templates/01_cities.tsv, row 3", or the sheet alone. */
        String where() {
            return row > 0 ? sheet + ", row " + row : sheet;
        }

        @Override
        public String toString() {
            return where() + ": " + axiom;
        }
    }

    /** What building the sheets changes in the graph, and what the record holds after it. */
    static final class Plan {
        private final List<Change> additions;
        private final List<Change> removals;
        private final List<Change> changedByHand;
        private final List<OWLOntologyChange> changes;
        private final BuildRecord recordAfter;
        private final Set<String> goneSheets;

        Plan(List<Change> additions, List<Change> removals, List<Change> changedByHand,
                List<OWLOntologyChange> changes, BuildRecord recordAfter, Set<String> goneSheets) {
            this.additions = Collections.unmodifiableList(additions);
            this.removals = Collections.unmodifiableList(removals);
            this.changedByHand = Collections.unmodifiableList(changedByHand);
            this.changes = Collections.unmodifiableList(changes);
            this.recordAfter = recordAfter;
            this.goneSheets = Collections.unmodifiableSet(new LinkedHashSet<String>(goneSheets));
        }

        /** What the sheets add, each with its sheet and row. */
        List<Change> additions() {
            return additions;
        }

        /** What the sheets no longer say, taken away: each with its sheet and row. */
        List<Change> removals() {
            return removals;
        }

        /**
         * What the sheets' builds added, no longer say, and the graph no longer has: changed by
         * hand, reported and not touched.
         */
        List<Change> changedByHand() {
            return changedByHand;
        }

        /** Everything, as one list: the removals and the additions, for one Undo. */
        List<OWLOntologyChange> changes() {
            return changes;
        }

        /** How many axioms the changes add, the provenance properties' declarations included. */
        int added() {
            int added = 0;
            for (OWLOntologyChange change : changes) {
                if (change.isAddAxiom()) {
                    added++;
                }
            }
            return added;
        }

        /** What the record holds once the changes are applied. */
        BuildRecord recordAfter() {
            return recordAfter;
        }

        /**
         * The recorded sheets whose files are gone, which this build - of a whole folder - lets
         * go: what only they built is among the removals (N56, 1.157.0).
         */
        Set<String> goneSheets() {
            return goneSheets;
        }
    }

    /** Where a sheet's rows are: each identifier's row, and the rows ROBOT could not read. */
    static final class SheetRows {
        static final SheetRows NONE = new SheetRows(Collections.<IRI, Integer>emptyMap(),
                Collections.<Integer>emptySet());

        private final Map<IRI, Integer> rowOf;
        private final Set<Integer> partlyRead;

        private SheetRows(Map<IRI, Integer> rowOf, Set<Integer> partlyRead) {
            this.rowOf = rowOf;
            this.partlyRead = partlyRead;
        }

        /** The rows of a sheet as the build read it, with the problems its build found. */
        static SheetRows of(List<List<String>> rows, Map<String, String> prefixes,
                TemplateSheet.Result built) {
            Set<Integer> partly = new HashSet<Integer>();
            if (built != null) {
                for (TemplateSheet.Problem problem : built.getProblems()) {
                    partly.add(problem.getRow());
                }
            }
            return new SheetRows(TemplateSheet.rowsByIri(rows, prefixes), partly);
        }

        /** The row the axiom is about: its subject's, or failing that a term's; 0 for none. */
        int rowOf(OWLAxiom axiom) {
            IRI subject = subjectOf(axiom);
            if (subject != null && rowOf.containsKey(subject)) {
                return rowOf.get(subject);
            }
            List<IRI> terms = new ArrayList<IRI>();
            for (OWLEntity entity : axiom.getSignature()) {
                terms.add(entity.getIRI());
            }
            Collections.sort(terms);
            for (IRI term : terms) {
                if (rowOf.containsKey(term)) {
                    return rowOf.get(term);
                }
            }
            return 0;
        }

        /** Whether ROBOT could not read the row in full: one of its cells is a problem. */
        boolean wasPartlyRead(int row) {
            return row > 0 && partlyRead.contains(row);
        }
    }

    /**
     * Builds the sheets' output into the graph: plans the change against the record beside the
     * graph, asks where the person decides, applies the plan as one change - one Undo - and
     * records what each sheet holds after it.
     *
     * <p>A graph without a record - built before 1.156.0 - is asked once whether what the sheets
     * produce, which it already has, is theirs. A plan that takes something away is shown first,
     * and nothing is applied before the person agrees. A record that cannot be read is left as it
     * is: the build then adds, as before, and takes nothing away.
     *
     * @param graphFile the graph's file; null when it has never been saved, and no record is kept
     * @param builtBySheet what each sheet built, by {@link #sheetKey}; a sheet that could not be
     *                     built is not among them, and keeps what its record holds
     * @param apply applies a list of changes as one; the action's goes through Protégé, for Undo
     * @return the plan applied; an empty one when there was nothing to change; null when nothing
     *         was applied, because the person said no or the run was stopped
     */
    static Plan buildInto(OWLOntology graph, File graphFile, Map<String, OWLOntology> builtBySheet,
            Map<String, SheetRows> rowsBySheet, ProvenanceSettings settings, Questions questions,
            java.util.function.Consumer<List<OWLOntologyChange>> apply,
            OperationResult.Builder result) {
        return buildInto(graph, graphFile, builtBySheet, rowsBySheet, settings, questions, apply,
                result, sheet -> false, false, Collections::<String, OWLOntology>emptyMap);
    }

    /**
     * Builds the sheets' output into the graph, as above, with what the action knows of the
     * sheets' files (findings 8 and 9 of the 1.156.0 review, N56, N57, 1.157.0).
     *
     * <ul>
     * <li>A recorded sheet whose file is gone was deleted, or moved. A build of the whole folder
     * takes away what only it built - shown first, under its own heading - and lets it go from the
     * record; what a sheet built now still says is that sheet's, so a sheet moved keeps it under
     * its new path. A build of one sheet leaves it, and says so.</li>
     * <li>A name in another case for the same file - typed so on Windows - is the same sheet: the
     * record keeps one entry, under the name built now.</li>
     * <li>A graph's first record reads every sheet of the folder, asks about what they produce
     * that the graph has - a new sheet built first has none of it (S8, 1.160.0) - and, when the
     * person takes that as the sheets', records it so that no sheet's axioms are taken for
     * another's; only the sheets asked for are built into the graph.</li>
     * </ul>
     *
     * @param gone whether a recorded sheet's file is gone: {@link #goneFrom}
     * @param wholeFolder whether every sheet of the folder is built now
     * @param unbuiltBeside what the folder's other sheets produce, read and not built; asked for
     *                      only by a graph's first record, before its question
     */
    static Plan buildInto(OWLOntology graph, File graphFile, Map<String, OWLOntology> builtBySheet,
            Map<String, SheetRows> rowsBySheet, ProvenanceSettings settings, Questions questions,
            java.util.function.Consumer<List<OWLOntologyChange>> apply,
            OperationResult.Builder result, java.util.function.Predicate<String> gone,
            boolean wholeFolder,
            java.util.function.Supplier<Map<String, OWLOntology>> unbuiltBeside) {
        Map<String, OWLOntology> built = new LinkedHashMap<String, OWLOntology>();
        for (Map.Entry<String, OWLOntology> sheet : builtBySheet.entrySet()) {
            if (sheet.getValue() != null) {
                built.put(sheet.getKey(), sheet.getValue());
            }
        }
        File recordFile = graphFile == null ? null : BuildRecord.fileFor(graphFile);
        BuildRecord record = BuildRecord.none();
        boolean keep = recordFile != null;
        if (keep) {
            try {
                record = BuildRecord.read(recordFile);
            } catch (IOException unreadable) {
                keep = false;
                result.warn("Nothing the sheets no longer say is taken away, and what this build "
                        + "adds is not recorded: " + said(unreadable) + ". The file was left as "
                        + "it is: put it right, or take it from the project's history, before "
                        + "the sheets are built again.");
            }
        }
        // A name in another case for the same file is the same sheet (N56, 1.157.0).
        boolean joined = keep && sameSheetsJoined(record, built.keySet(), graphFile);
        boolean asked = false;
        if (keep && !record.exists()) {
            // N57 (1.157.0): every sheet of the folder is read, so that an axiom two sheets say
            // is recorded as both's, and one dropping it leaves it to the other. S8 (1.160.0):
            // read before the count, which runs over them too - a new sheet built first has
            // none of its terms in the graph, and its sheets beside were not asked about.
            Map<String, OWLOntology> every = new LinkedHashMap<String, OWLOntology>(built);
            for (Map.Entry<String, OWLOntology> other : unbuiltBeside.get().entrySet()) {
                if (other.getValue() != null && !every.containsKey(other.getKey())) {
                    every.put(other.getKey(), other.getValue());
                }
            }
            int already = alreadyInTheGraph(graph, every);
            if (already > 0) {
                asked = true;
                if (questions.takeAsTheirs(already)) {
                    record = adopted(graph, every, record);
                    int unbuilt = every.size() - built.size();
                    result.note(Counted.of(already, "axiom", "axioms")
                            + " the sheets produce, which the graph already had, are recorded as "
                            + "theirs: a build takes one away when its sheet stops saying it."
                            + (unbuilt == 0 ? "" : " The folder's other "
                                    + Counted.of(unbuilt, "sheet", "sheets") + " "
                                    + Counted.word(unbuilt, "was", "were")
                                    + " read for the record, and not built."));
                } else {
                    result.note("The axioms the sheets produce, which the graph already had, stay "
                            + "as they are, whatever the sheets say later; what this build adds is "
                            + "recorded.");
                }
            }
        }
        // N56 (1.157.0): a recorded sheet whose file is gone. A build of the folder takes away
        // what only it built; a build of one sheet leaves it, and says so below.
        Set<String> goneSheets = new LinkedHashSet<String>();
        if (keep) {
            Set<String> recorded = new LinkedHashSet<String>(record.sheets());
            recorded.addAll(record.sheetsThatTookAway());
            for (String sheet : recorded) {
                if (!built.containsKey(sheet) && gone.test(sheet)) {
                    goneSheets.add(sheet);
                }
            }
        }
        Plan plan = planFor(graph, built, rowsBySheet, record, settings,
                wholeFolder ? goneSheets : Collections.<String>emptySet());
        if (!plan.changes().isEmpty()) {
            if (!plan.removals().isEmpty() && !questions.apply(plan)) {
                result.summary("Nothing was changed.");
                return null;
            }
            if (BackgroundRun.abandoned()) {
                result.failed("Stopped before anything was changed.");
                return null;
            }
            apply.accept(plan.changes());
        }
        // Written when it changed: what a build took away is let go by the first build that finds
        // it gone, which changes nothing else.
        if (keep && (asked || joined || !plan.changes().isEmpty()
                || !plan.changedByHand().isEmpty() || !plan.recordAfter().sameAs(record))) {
            writeRecord(recordFile, plan.recordAfter(), result);
        } else if (recordFile == null && !plan.changes().isEmpty()) {
            result.note("What each sheet added is not recorded: the graph has not been saved to "
                    + "a file. Save it, and the next build keeps a record beside it.");
        }
        List<Change> unsaid = new ArrayList<Change>();
        List<Change> ofGone = new ArrayList<Change>();
        for (Change removal : plan.removals()) {
            (plan.goneSheets().contains(removal.getSheet()) ? ofGone : unsaid).add(removal);
        }
        listIn(result, "Taken away, as the sheets no longer say "
                + (unsaid.size() == 1 ? "it" : "them"), unsaid, graph);
        listIn(result, "Taken away, built by a sheet that is gone", ofGone, graph);
        listIn(result, Counted.of(plan.changedByHand().size(), "axiom", "axioms")
                + " the sheets built before, and no longer say, had been changed by hand - "
                + (plan.changedByHand().size() == 1 ? "it is" : "they are") + " no longer in "
                + "the graph - and " + Counted.word(plan.changedByHand().size(), "was", "were")
                + " left as " + (plan.changedByHand().size() == 1 ? "it is" : "they are"),
                plan.changedByHand(), graph);
        if (!wholeFolder) {
            for (String sheet : goneSheets) {
                for (OWLAxiom axiom : record.addedBy(sheet)) {
                    if (graph.containsAxiom(axiom)) {
                        result.note("The record holds what " + sheet + " built, whose file is "
                                + "gone. This build, of one sheet, leaves it; '"
                                + Outcome.FOLDER.getLabel() + "' offers to take away what it "
                                + "built and no other sheet says.");
                        break;
                    }
                }
            }
        }
        return plan;
    }

    /**
     * What building the sheets changes in the graph, against the record of what their earlier
     * builds added.
     *
     * <ul>
     * <li>What the sheets say and the graph lacks is added, with the stamps of the terms that are
     * new, as before 1.156.0.</li>
     * <li>An axiom a built sheet's record holds, which the sheet no longer says and the graph
     * still has, is taken away - unless another sheet has a claim on it: one built now that says
     * it, or one not built now whose record holds it.</li>
     * <li>One the graph no longer has was changed by hand: it is reported, and not touched.</li>
     * <li>One an earlier build took away, which the graph has again - the build undone, or the
     * graph closed unsaved - is taken away again, unless a sheet says it now; the record keeps it
     * until a build finds it gone.</li>
     * <li>One about a row ROBOT could not read in full stays: a typo in a cell is not a change
     * anybody meant.</li>
     * </ul>
     */
    static Plan planFor(OWLOntology graph, Map<String, OWLOntology> builtBySheet,
            Map<String, SheetRows> rowsBySheet, BuildRecord record, ProvenanceSettings settings) {
        return planFor(graph, builtBySheet, rowsBySheet, record, settings,
                Collections.<String>emptySet());
    }

    /**
     * What building the sheets changes, as above, when the whole folder is built and some recorded
     * sheets' files are gone (N56, 1.157.0). A sheet that is gone says nothing, so its claims no
     * longer hold: what it built that the graph has and no sheet built now says is taken away; what
     * a sheet built now says is that sheet's. The record lets it go, keeping what it takes away now
     * until a later build finds it gone, as for every sheet - so that after Undo, the build again
     * takes it away again.
     *
     * @param goneSheets the recorded sheets whose files are gone; none for a build of one sheet
     */
    static Plan planFor(OWLOntology graph, Map<String, OWLOntology> builtBySheet,
            Map<String, SheetRows> rowsBySheet, BuildRecord record, ProvenanceSettings settings,
            Set<String> goneSheets) {
        Map<String, OWLOntology> built = new LinkedHashMap<String, OWLOntology>();
        for (Map.Entry<String, OWLOntology> sheet : builtBySheet.entrySet()) {
            if (sheet.getValue() != null) {
                built.put(sheet.getKey(), sheet.getValue());
            }
        }
        List<OWLOntologyChange> additions = changesFor(graph,
                new ArrayList<OWLOntology>(built.values()), settings);
        Map<String, Set<OWLAxiom>> addedBy = addedBySheet(built, additions);
        Set<OWLAxiom> added = new HashSet<OWLAxiom>();
        for (OWLOntologyChange change : additions) {
            if (change.isAddAxiom()) {
                added.add(change.getAxiom());
            }
        }

        // What the sheets no longer say.
        List<Change> removals = new ArrayList<Change>();
        List<Change> byHand = new ArrayList<Change>();
        Set<OWLAxiom> removed = new HashSet<OWLAxiom>();
        Set<OWLAxiom> reported = new HashSet<OWLAxiom>();
        for (String sheet : built.keySet()) {
            SheetRows rows = rowsOf(rowsBySheet, sheet);
            for (OWLAxiom axiom : record.addedBy(sheet)) {
                if (says(sheet, axiom, built)) {
                    continue;
                }
                int row = rows.rowOf(axiom);
                if (!graph.containsAxiom(axiom)) {
                    if (reported.add(axiom)) {
                        byHand.add(new Change(sheet, row, axiom));
                    }
                } else if (!rows.wasPartlyRead(row)
                        && !claimedElsewhere(sheet, axiom, built, record, goneSheets)
                        && removed.add(axiom)) {
                    removals.add(new Change(sheet, row, axiom));
                }
            }
            // What an earlier build took away and the graph has again - the build undone, or the
            // graph closed unsaved: it goes again, unless a sheet says it now (the 1.156.0 review).
            for (OWLAxiom axiom : record.takenAwayBy(sheet)) {
                if (!graph.containsAxiom(axiom) || says(sheet, axiom, built)) {
                    continue;
                }
                int row = rows.rowOf(axiom);
                if (!rows.wasPartlyRead(row)
                        && !claimedElsewhere(sheet, axiom, built, record, goneSheets)
                        && removed.add(axiom)) {
                    removals.add(new Change(sheet, row, axiom));
                }
            }
        }

        // What only a sheet that is gone built (N56, 1.157.0): it says nothing now. What it took
        // away and the graph has again goes again, as for a sheet built now.
        for (String sheet : goneSheets) {
            Set<OWLAxiom> its = new LinkedHashSet<OWLAxiom>(record.addedBy(sheet));
            its.addAll(record.takenAwayBy(sheet));
            for (OWLAxiom axiom : its) {
                if (graph.containsAxiom(axiom)
                        && !claimedElsewhere(sheet, axiom, built, record, goneSheets)
                        && removed.add(axiom)) {
                    removals.add(new Change(sheet, 0, axiom));
                }
            }
        }

        // What each built sheet holds after the build.
        BuildRecord after = record.copy();
        for (String sheet : built.keySet()) {
            SheetRows rows = rowsOf(rowsBySheet, sheet);
            Set<OWLAxiom> kept = new LinkedHashSet<OWLAxiom>();
            for (OWLAxiom axiom : record.addedBy(sheet)) {
                boolean stays = (graph.containsAxiom(axiom) && !removed.contains(axiom))
                        || added.contains(axiom);
                if (stays && (says(sheet, axiom, built)
                        || rows.wasPartlyRead(rows.rowOf(axiom)))) {
                    kept.add(axiom);
                }
            }
            // What it took away, the graph has again and it says again is its own once more.
            for (OWLAxiom axiom : record.takenAwayBy(sheet)) {
                if (graph.containsAxiom(axiom) && !removed.contains(axiom)
                        && says(sheet, axiom, built)) {
                    kept.add(axiom);
                }
            }
            kept.addAll(addedBy.get(sheet));
            // What it says that another sheet's record holds is its too, so that the other one
            // dropping it does not take it away.
            Set<String> others = new LinkedHashSet<String>(record.sheets());
            others.addAll(record.sheetsThatTookAway());
            for (String other : others) {
                if (other.equals(sheet)) {
                    continue;
                }
                Set<OWLAxiom> theirs = new LinkedHashSet<OWLAxiom>(record.addedBy(other));
                theirs.addAll(record.takenAwayBy(other));
                for (OWLAxiom axiom : theirs) {
                    if (graph.containsAxiom(axiom) && !removed.contains(axiom)
                            && says(sheet, axiom, built)) {
                        kept.add(axiom);
                    }
                }
            }
            after.setAddedBy(sheet, kept);
            // What it took away is kept until a later build finds it gone from the graph; one
            // whose row was read in part waits, as what that row built does.
            Set<OWLAxiom> gone = new LinkedHashSet<OWLAxiom>();
            for (Change removal : removals) {
                if (removal.getSheet().equals(sheet)) {
                    gone.add(removal.getAxiom());
                }
            }
            for (OWLAxiom axiom : record.takenAwayBy(sheet)) {
                if (graph.containsAxiom(axiom) && !removed.contains(axiom)
                        && !kept.contains(axiom) && rows.wasPartlyRead(rows.rowOf(axiom))) {
                    gone.add(axiom);
                }
            }
            after.setTakenAwayBy(sheet, gone);
        }
        // A sheet that is gone is let go: what it takes away now is kept until a later build
        // finds it gone from the graph, as for every sheet.
        for (String sheet : goneSheets) {
            after.setAddedBy(sheet, Collections.<OWLAxiom>emptySet());
            Set<OWLAxiom> taken = new LinkedHashSet<OWLAxiom>();
            for (Change removal : removals) {
                if (removal.getSheet().equals(sheet)) {
                    taken.add(removal.getAxiom());
                }
            }
            after.setTakenAwayBy(sheet, taken);
        }

        sortByRow(removals);
        sortByRow(byHand);
        List<OWLOntologyChange> changes = new ArrayList<OWLOntologyChange>();
        for (Change removal : removals) {
            changes.add(new RemoveAxiom(graph, removal.getAxiom()));
        }
        changes.addAll(additions);
        List<Change> listed = new ArrayList<Change>();
        for (OWLOntologyChange change : additions) {
            if (!change.isAddAxiom()) {
                continue;
            }
            for (Map.Entry<String, Set<OWLAxiom>> sheet : addedBy.entrySet()) {
                if (sheet.getValue().contains(change.getAxiom())) {
                    listed.add(new Change(sheet.getKey(), rowsOf(rowsBySheet, sheet.getKey())
                            .rowOf(change.getAxiom()), change.getAxiom()));
                    break;
                }
            }
        }
        sortByRow(listed);
        return new Plan(listed, removals, byHand, changes, after, goneSheets);
    }

    /** How many of the axioms the sheets produce the graph already has. */
    static int alreadyInTheGraph(OWLOntology graph, Map<String, OWLOntology> builtBySheet) {
        Set<OWLAxiom> already = new HashSet<OWLAxiom>();
        for (OWLOntology output : builtBySheet.values()) {
            if (output == null) {
                continue;
            }
            for (OWLAxiom axiom : output.getAxioms()) {
                if (graph.containsAxiom(axiom)) {
                    already.add(axiom);
                }
            }
        }
        return already.size();
    }

    /**
     * The record with what the sheets produce, which the graph already has, as theirs: the
     * adoption question's Yes, for a graph built before 1.156.0. The stamps stay nobody's: who
     * added a term may be a hand edit's to keep.
     */
    static BuildRecord adopted(OWLOntology graph, Map<String, OWLOntology> builtBySheet,
            BuildRecord record) {
        BuildRecord adopted = record.copy();
        for (Map.Entry<String, OWLOntology> sheet : builtBySheet.entrySet()) {
            if (sheet.getValue() == null) {
                continue;
            }
            Set<OWLAxiom> theirs = new LinkedHashSet<OWLAxiom>(record.addedBy(sheet.getKey()));
            for (OWLAxiom axiom : sheet.getValue().getAxioms()) {
                if (graph.containsAxiom(axiom)) {
                    theirs.add(axiom);
                }
            }
            adopted.setAddedBy(sheet.getKey(), theirs);
        }
        return adopted;
    }

    /** The question a graph without a record is asked, once. */
    static String adoptionQuestion(int axioms) {
        return "Take the axioms these sheets produce, which the graph already has, as theirs?\n\n"
                + "The graph has no record of what its sheets added: it was built before "
                + "OntoBoard 1.156.0, or never by OntoBoard. "
                + Counted.of(axioms, "axiom", "axioms") + " the sheets produce "
                + Counted.word(axioms, "is", "are") + " in it already.\n\n"
                + "Taken as the sheets': when a sheet stops saying one, a later build takes it "
                + "away - a corrected label replaces the old one. The first build reads every "
                + "sheet in the folder for this, so that no sheet's axioms are taken for "
                + "another's, and builds only the sheets asked for.\n"
                + "Left as they are: they stay, whatever the sheets say, as before 1.156.0; what "
                + "this build adds is the sheets'.";
    }

    /**
     * The preview's rows: what is taken away first, each with its row; then what a sheet that is
     * gone built; then what is added.
     */
    static List<String[]> previewRows(Plan plan,
            java.util.function.Function<OWLAxiom, String> render) {
        List<String[]> rows = new ArrayList<String[]>();
        for (Change removal : plan.removals()) {
            if (!plan.goneSheets().contains(removal.getSheet())) {
                rows.add(new String[] {TAKES_AWAY, removal.where(),
                        render.apply(removal.getAxiom())});
            }
        }
        // What a sheet that is gone built, under its own heading (N56, 1.157.0): term by term,
        // the identifiers' numbers in order, and within a term as each reads (S8, 1.159.0) - not
        // as the record kept them, which put a deleted sheet's 1,560 axioms in no order anybody
        // could follow. A sheet mints its identifiers in order, so this is near its rows' order.
        List<Change> ofGone = new ArrayList<Change>();
        final Map<OWLAxiom, String> shown = new java.util.HashMap<OWLAxiom, String>();
        for (Change removal : plan.removals()) {
            if (plan.goneSheets().contains(removal.getSheet())) {
                ofGone.add(removal);
                shown.put(removal.getAxiom(), String.valueOf(render.apply(removal.getAxiom())));
            }
        }
        Collections.sort(ofGone, new java.util.Comparator<Change>() {
            @Override
            public int compare(Change one, Change other) {
                int bySheet = one.getSheet().compareTo(other.getSheet());
                if (bySheet != 0) {
                    return bySheet;
                }
                int byTerm = inNumberOrder(aboutOf(one.getAxiom()), aboutOf(other.getAxiom()));
                if (byTerm != 0) {
                    return byTerm;
                }
                String reads = shown.get(one.getAxiom());
                String otherReads = shown.get(other.getAxiom());
                int byWords = String.CASE_INSENSITIVE_ORDER.compare(reads, otherReads);
                return byWords != 0 ? byWords : reads.compareTo(otherReads);
            }
        });
        for (Change removal : ofGone) {
            rows.add(new String[] {TAKES_AWAY_GONE, removal.where(),
                    shown.get(removal.getAxiom())});
        }
        for (Change addition : plan.additions()) {
            rows.add(new String[] {ADDS, addition.where(), render.apply(addition.getAxiom())});
        }
        return rows;
    }

    /** What the preview says above its list. */
    static String previewSummary(Plan plan) {
        int ofGone = 0;
        for (Change removal : plan.removals()) {
            if (plan.goneSheets().contains(removal.getSheet())) {
                ofGone++;
            }
        }
        int unsaid = plan.removals().size() - ofGone;
        String what = ofGone == 0
                ? Counted.of(unsaid, "axiom", "axioms") + " the sheets no longer say"
                : unsaid == 0
                        ? Counted.of(ofGone, "axiom", "axioms") + " built by a sheet that is gone"
                        : Counted.of(unsaid, "axiom", "axioms") + " the sheets no longer say and "
                                + ofGone + " built by a sheet that is gone";
        return "Building the sheets again takes away " + what + ", and adds " + plan.added()
                + ". What goes is listed first, with the row it is about."
                + (plan.changedByHand().isEmpty() ? ""
                        : " " + Counted.of(plan.changedByHand().size(), "axiom", "axioms")
                                + " the sheets built had been changed by hand, and "
                                + Counted.word(plan.changedByHand().size(), "is", "are")
                                + " left as " + (plan.changedByHand().size() == 1 ? "it is."
                                        : "they are."));
    }

    /** Whether a built sheet says the axiom: its output holds it, or it stamps the sheet's term. */
    private static boolean says(String sheet, OWLAxiom axiom,
            Map<String, OWLOntology> builtBySheet) {
        OWLOntology output = builtBySheet.get(sheet);
        if (output == null) {
            return false;
        }
        if (output.containsAxiom(axiom)) {
            return true;
        }
        IRI term = stampedTerm(axiom);
        return term != null && ownersOf(term, builtBySheet).contains(sheet);
    }

    /**
     * Whether another sheet has a claim on the axiom: one built now that says it, or one not built
     * now whose record holds it - it may well still say it - unless its file is gone (N56).
     */
    private static boolean claimedElsewhere(String sheet, OWLAxiom axiom,
            Map<String, OWLOntology> builtBySheet, BuildRecord record, Set<String> goneSheets) {
        for (String other : builtBySheet.keySet()) {
            if (!other.equals(sheet) && says(other, axiom, builtBySheet)) {
                return true;
            }
        }
        for (String other : record.sheets()) {
            if (!other.equals(sheet) && !builtBySheet.containsKey(other)
                    && !goneSheets.contains(other) && record.addedBy(other).contains(axiom)) {
                return true;
            }
        }
        return false;
    }

    private static SheetRows rowsOf(Map<String, SheetRows> rowsBySheet, String sheet) {
        SheetRows rows = rowsBySheet == null ? null : rowsBySheet.get(sheet);
        return rows == null ? SheetRows.NONE : rows;
    }

    /** By sheet, then by row - the rows that are gone last - keeping the record's order. */
    private static void sortByRow(List<Change> changes) {
        Collections.sort(changes, new java.util.Comparator<Change>() {
            @Override
            public int compare(Change one, Change other) {
                int bySheet = one.getSheet().compareTo(other.getSheet());
                return bySheet != 0 ? bySheet : Integer.compare(rank(one), rank(other));
            }

            private int rank(Change change) {
                return change.getRow() == 0 ? Integer.MAX_VALUE : change.getRow();
            }
        });
    }

    /** The changes of one kind in the build's log, each with where it is and what it says. */
    private static void listIn(OperationResult.Builder result, String heading,
            List<Change> changes, OWLOntology graph) {
        if (changes.isEmpty()) {
            return;
        }
        result.note(heading + ":");
        int listed = 0;
        for (Change change : changes) {
            if (listed++ >= MAX_CHANGES_LISTED) {
                result.note("... and " + (changes.size() - MAX_CHANGES_LISTED) + " more.");
                break;
            }
            result.note("- " + change.where() + ": " + rendered(graph, change.getAxiom()));
        }
    }

    /**
     * The axiom as the build's log says it: as the explanations write it, with labels - and an
     * annotation's subject by its label too, which the Manchester renderer writes as a whole IRI,
     * and its literal as written.
     */
    static String rendered(OWLOntology graph, OWLAxiom axiom) {
        if (!(axiom instanceof OWLAnnotationAssertionAxiom)) {
            return Explanations.render(graph, axiom);
        }
        OWLAnnotationAssertionAxiom assertion = (OWLAnnotationAssertionAxiom) axiom;
        return named(graph, assertion.getSubject()) + " "
                + Explanations.render(graph, assertion.getProperty()) + " "
                + named(graph, assertion.getValue());
    }

    /** A term by its label, quoted where it has a space; a literal as written. */
    private static String named(OWLOntology graph, org.semanticweb.owlapi.model.OWLObject value) {
        if (value instanceof IRI) {
            for (OWLEntity entity : graph.getEntitiesInSignature((IRI) value,
                    org.semanticweb.owlapi.model.parameters.Imports.INCLUDED)) {
                String label = de.fizkarlsruhe.ise.ontoboard.model.DisplayLabels.forEntity(graph,
                        entity);
                return label.contains(" ") ? "'" + label + "'" : label;
            }
            return "<" + value + ">";
        }
        if (value instanceof org.semanticweb.owlapi.model.OWLLiteral) {
            org.semanticweb.owlapi.model.OWLLiteral literal =
                    (org.semanticweb.owlapi.model.OWLLiteral) value;
            String text = "\"" + literal.getLiteral() + "\"";
            if (literal.hasLang()) {
                return text + "@" + literal.getLang();
            }
            return literal.isRDFPlainLiteral() || literal.getDatatype().isString() ? text
                    : text + "^^" + de.fizkarlsruhe.ise.ontoboard.model.DisplayLabels.forEntity(
                            graph, literal.getDatatype());
        }
        return Explanations.render(graph, value);
    }

    /** Writes the record beside the graph and says where; one that cannot be written is said. */
    private static void writeRecord(File recordFile, BuildRecord record,
            OperationResult.Builder result) {
        try {
            record.write(recordFile);
        } catch (IOException | RuntimeException cannotWrite) {
            result.warn("What each sheet added could not be recorded in "
                    + recordFile.getAbsolutePath() + ": " + said(cannotWrite) + ".");
            return;
        }
        result.wrote(recordFile);
        result.note("What each sheet added is recorded in " + recordFile.getName()
                + ", beside the graph. Commit it with the project.");
    }

    /**
     * What each sheet added, of the changes a build applied: the axioms its output holds, and the
     * provenance stamps of the terms it {@link #ownersOf owns}. An axiom two sheets produce is
     * each one's, so that one sheet dropping it does not take it from the other. The declarations
     * of the provenance properties are no sheet's: every stamp in the graph uses them, a hand
     * edit's too.
     */
    static Map<String, Set<OWLAxiom>> addedBySheet(Map<String, OWLOntology> builtBySheet,
            List<OWLOntologyChange> applied) {
        Set<OWLAxiom> added = new HashSet<OWLAxiom>();
        for (OWLOntologyChange change : applied) {
            if (change.isAddAxiom()) {
                added.add(change.getAxiom());
            }
        }
        Map<String, Set<OWLAxiom>> bySheet = new LinkedHashMap<String, Set<OWLAxiom>>();
        for (Map.Entry<String, OWLOntology> sheet : builtBySheet.entrySet()) {
            Set<OWLAxiom> its = new LinkedHashSet<OWLAxiom>();
            if (sheet.getValue() != null) {
                for (OWLAxiom axiom : sheet.getValue().getAxioms()) {
                    if (added.contains(axiom)) {
                        its.add(axiom);
                    }
                }
            }
            bySheet.put(sheet.getKey(), its);
        }
        for (OWLAxiom axiom : added) {
            IRI term = stampedTerm(axiom);
            if (term == null) {
                continue;
            }
            for (String owner : ownersOf(term, builtBySheet)) {
                bySheet.get(owner).add(axiom);
            }
        }
        return bySheet;
    }

    /**
     * The sheets a term's stamps belong to: those whose rows declare it - ROBOT declares each
     * row's own term and no other - or, where none of them does, those that name it.
     */
    private static List<String> ownersOf(IRI term, Map<String, OWLOntology> builtBySheet) {
        List<String> declaring = new ArrayList<String>();
        List<String> naming = new ArrayList<String>();
        for (Map.Entry<String, OWLOntology> sheet : builtBySheet.entrySet()) {
            OWLOntology built = sheet.getValue();
            if (built == null) {
                continue;
            }
            if (declares(built, term)) {
                declaring.add(sheet.getKey());
            } else if (built.containsEntityInSignature(term)) {
                naming.add(sheet.getKey());
            }
        }
        return declaring.isEmpty() ? naming : declaring;
    }

    /** The term a provenance stamp is about - who added it, or when - or null. */
    private static IRI stampedTerm(OWLAxiom axiom) {
        if (!(axiom instanceof OWLAnnotationAssertionAxiom)) {
            return null;
        }
        OWLAnnotationAssertionAxiom assertion = (OWLAnnotationAssertionAxiom) axiom;
        IRI property = assertion.getProperty().getIRI();
        if (!Provenance.CONTRIBUTOR.equals(property) && !Provenance.CREATED.equals(property)) {
            return null;
        }
        return assertion.getSubject() instanceof IRI ? (IRI) assertion.getSubject() : null;
    }

    private static boolean declares(OWLOntology built, IRI term) {
        for (OWLEntity entity : built.getEntitiesInSignature(term)) {
            if (!built.getDeclarationAxioms(entity).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    /** The term an axiom is about, for an order; after every term when it is about no one. */
    private static String aboutOf(OWLAxiom axiom) {
        IRI subject = subjectOf(axiom);
        return subject == null ? "\uffff" : subject.toString();
    }

    /**
     * Two strings in order, their runs of digits read as numbers (S8, 1.159.0): pizza_2 before
     * pizza_10, PB_0000301 before PB_0000302.
     */
    static int inNumberOrder(String one, String other) {
        int at = 0;
        int otherAt = 0;
        while (at < one.length() && otherAt < other.length()) {
            char mine = one.charAt(at);
            char theirs = other.charAt(otherAt);
            if (isDigit(mine) && isDigit(theirs)) {
                int end = at;
                while (end < one.length() && isDigit(one.charAt(end))) {
                    end++;
                }
                int otherEnd = otherAt;
                while (otherEnd < other.length() && isDigit(other.charAt(otherEnd))) {
                    otherEnd++;
                }
                String number = withoutLeadingZeros(one.substring(at, end));
                String otherNumber = withoutLeadingZeros(other.substring(otherAt, otherEnd));
                if (number.length() != otherNumber.length()) {
                    return number.length() - otherNumber.length();
                }
                int byDigits = number.compareTo(otherNumber);
                if (byDigits != 0) {
                    return byDigits;
                }
                at = end;
                otherAt = otherEnd;
            } else {
                if (mine != theirs) {
                    return mine - theirs;
                }
                at++;
                otherAt++;
            }
        }
        return (one.length() - at) - (other.length() - otherAt);
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    private static String withoutLeadingZeros(String digits) {
        int first = 0;
        while (first < digits.length() - 1 && digits.charAt(first) == '0') {
            first++;
        }
        return digits.substring(first);
    }

    /** What an axiom is about, as a row is about its identifier; null when no one term. */
    private static IRI subjectOf(OWLAxiom axiom) {
        if (axiom instanceof org.semanticweb.owlapi.model.OWLDeclarationAxiom) {
            return ((org.semanticweb.owlapi.model.OWLDeclarationAxiom) axiom).getEntity()
                    .getIRI();
        }
        if (axiom instanceof OWLAnnotationAssertionAxiom) {
            org.semanticweb.owlapi.model.OWLAnnotationSubject subject =
                    ((OWLAnnotationAssertionAxiom) axiom).getSubject();
            return subject instanceof IRI ? (IRI) subject : null;
        }
        org.semanticweb.owlapi.model.OWLIndividual individual = null;
        if (axiom instanceof org.semanticweb.owlapi.model.OWLClassAssertionAxiom) {
            individual = ((org.semanticweb.owlapi.model.OWLClassAssertionAxiom) axiom)
                    .getIndividual();
        } else if (axiom instanceof org.semanticweb.owlapi.model.OWLPropertyAssertionAxiom) {
            individual = ((org.semanticweb.owlapi.model.OWLPropertyAssertionAxiom<?, ?>) axiom)
                    .getSubject();
        } else if (axiom instanceof org.semanticweb.owlapi.model.OWLSubClassOfAxiom) {
            org.semanticweb.owlapi.model.OWLClassExpression sub =
                    ((org.semanticweb.owlapi.model.OWLSubClassOfAxiom) axiom).getSubClass();
            return sub.isAnonymous() ? null : sub.asOWLClass().getIRI();
        }
        return individual != null && individual.isNamed()
                ? individual.asOWLNamedIndividual().getIRI() : null;
    }

    /**
     * How the record knows a sheet: its path from the graph's folder, with forward slashes -
     * {@code templates/01_cities.tsv} for {@code kg/pizzabfo-kg.ttl} - the same on every machine
     * the project is checked out on. A sheet the graph's folder has no path to, on another drive,
     * by its whole path.
     */
    static String sheetKey(File graphFile, File sheet) {
        File folder = graphFile == null ? null : graphFile.getAbsoluteFile().getParentFile();
        if (folder == null) {
            return sheet.getName();
        }
        java.nio.file.Path to = sheet.getAbsoluteFile().toPath().normalize();
        try {
            return folder.toPath().normalize().relativize(to).toString()
                    .replace(File.separatorChar, '/');
        } catch (IllegalArgumentException otherDrive) {
            return to.toString().replace(File.separatorChar, '/');
        }
    }

    /**
     * Whether a recorded sheet's file is gone - deleted, or moved away: it is not at its path from
     * the graph's folder (N56, 1.157.0). A sheet not built this time is there. On Windows a path in
     * another case names the same file, as the file system says.
     */
    static java.util.function.Predicate<String> goneFrom(File graphFile) {
        final File folder = graphFile == null ? null : graphFile.getAbsoluteFile().getParentFile();
        return sheet -> folder != null && !sheetFile(folder, sheet).isFile();
    }

    /** The file a record's sheet names: by its path from the graph's folder, or its whole path. */
    private static File sheetFile(File folder, String sheet) {
        File whole = new File(sheet);
        return whole.isAbsolute() ? whole : new File(folder, sheet);
    }

    /**
     * Puts what the record holds for a name in another case of a sheet built now - the same file,
     * its name typed another way on Windows - under the name built now: one sheet, one entry
     * (N56, 1.157.0). Where the file system tells the cases apart they are two files, and stay two
     * sheets.
     *
     * @return whether the record changed
     */
    static boolean sameSheetsJoined(BuildRecord record, Set<String> built, File graphFile) {
        File folder = graphFile == null ? null : graphFile.getAbsoluteFile().getParentFile();
        if (folder == null) {
            return false;
        }
        boolean joined = false;
        Set<String> recorded = new LinkedHashSet<String>(record.sheets());
        recorded.addAll(record.sheetsThatTookAway());
        for (String sheet : built) {
            for (String other : recorded) {
                if (other.equals(sheet) || !other.equalsIgnoreCase(sheet)
                        || !sameFile(sheetFile(folder, other), sheetFile(folder, sheet))) {
                    continue;
                }
                Set<OWLAxiom> added = new LinkedHashSet<OWLAxiom>(record.addedBy(other));
                added.addAll(record.addedBy(sheet));
                Set<OWLAxiom> takenAway = new LinkedHashSet<OWLAxiom>(record.takenAwayBy(other));
                takenAway.addAll(record.takenAwayBy(sheet));
                record.setAddedBy(other, null);
                record.setTakenAwayBy(other, null);
                record.setAddedBy(sheet, added);
                record.setTakenAwayBy(sheet, takenAway);
                joined = true;
            }
        }
        return joined;
    }

    private static boolean sameFile(File one, File other) {
        try {
            return java.nio.file.Files.isSameFile(one.toPath(), other.toPath());
        } catch (IOException | java.nio.file.InvalidPathException notThere) {
            return false;
        }
    }

    /**
     * What the other sheets of the chosen sheet's folder produce, read as the folder's build reads
     * them and not built into the graph, keyed as the record keys them: for a graph's first
     * record (N57, 1.157.0).
     */
    static Map<String, OWLOntology> unbuiltBeside(OWLOntology graph, Map<String, String> prefixes,
            File graphFile, Map<String, List<List<String>>> folder, File chosen) {
        File directory = chosen.getAbsoluteFile().getParentFile();
        Map<String, OWLOntology> outputs = new LinkedHashMap<String, OWLOntology>();
        for (Map.Entry<String, TemplateSheet.Result> sheet : TemplateSheet.runAll(folder, graph,
                prefixes, "http://www.ontoboard.org/template/").entrySet()) {
            if (!sheet.getKey().equals(chosen.getName())
                    && !sheet.getValue().isTemplateUnusable()) {
                outputs.put(sheetKey(graphFile, new File(directory, sheet.getKey())),
                        sheet.getValue().getOntology());
            }
        }
        return outputs;
    }

    /**
     * The preview's table: its first column as wide as its longest heading - the one for what a
     * sheet that is gone built is long (N56, 1.157.0) - and the axioms taking the rest.
     */
    static javax.swing.JTable previewTable(List<String[]> rows) {
        javax.swing.table.DefaultTableModel model = new javax.swing.table.DefaultTableModel(
                rows.toArray(new Object[0][]), new Object[] {"", "Where", "Axiom"}) {
            private static final long serialVersionUID = 1L;

            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        javax.swing.JTable table = new javax.swing.JTable(model);
        table.setAutoResizeMode(javax.swing.JTable.AUTO_RESIZE_LAST_COLUMN);
        java.awt.FontMetrics metrics = table.getFontMetrics(table.getFont());
        int heading = 80;
        for (String[] row : rows) {
            heading = Math.max(heading, metrics.stringWidth(row[0]) + 16);
        }
        table.getColumnModel().getColumn(0).setMinWidth(heading);
        table.getColumnModel().getColumn(0).setPreferredWidth(heading);
        table.getColumnModel().getColumn(1).setPreferredWidth(200);
        table.getColumnModel().getColumn(2).setPreferredWidth(Math.max(240, 520 - heading));
        return table;
    }

    /** The person's answers, asked in dialogs over Protégé's window. */
    private Questions askedInDialogs() {
        return new Questions() {
            @Override
            public boolean takeAsTheirs(final int axioms) {
                final boolean[] yes = new boolean[1];
                String failed = onDispatchThread(new Step() {
                    @Override
                    public void take() {
                        Object[] options = {"Take them as the sheets'", "Leave them as they are"};
                        yes[0] = javax.swing.JOptionPane.showOptionDialog(front(),
                                ReleaseAction.wrapped(adoptionQuestion(axioms)),
                                "Build from sheets", javax.swing.JOptionPane.YES_NO_OPTION,
                                javax.swing.JOptionPane.QUESTION_MESSAGE, null, options,
                                options[0]) == 0;
                    }
                });
                return failed == null && yes[0];
            }

            @Override
            public boolean apply(final Plan plan) {
                final boolean[] yes = new boolean[1];
                String failed = onDispatchThread(new Step() {
                    @Override
                    public void take() {
                        yes[0] = showPreview(plan);
                    }
                });
                return failed == null && yes[0] && !BackgroundRun.abandoned();
            }
        };
    }

    /**
     * The preview of a build that takes axioms away: what goes first, each with its row, then what
     * is added. Nothing is applied before the person agrees.
     */
    private boolean showPreview(Plan plan) {
        List<String[]> rows = previewRows(plan,
                new java.util.function.Function<OWLAxiom, String>() {
                    @Override
                    public String apply(OWLAxiom axiom) {
                        return getOWLModelManager().getRendering(axiom);
                    }
                });
        javax.swing.JScrollPane list = new javax.swing.JScrollPane(previewTable(rows));
        list.setPreferredSize(new java.awt.Dimension(720, 260));
        javax.swing.JPanel panel = new javax.swing.JPanel(new java.awt.BorderLayout(0, 8));
        panel.add(ReleaseAction.wrapped(previewSummary(plan)), java.awt.BorderLayout.NORTH);
        panel.add(list, java.awt.BorderLayout.CENTER);
        panel.add(new javax.swing.JLabel(UNDO_NOTE), java.awt.BorderLayout.SOUTH);
        return javax.swing.JOptionPane.showOptionDialog(front(), panel, "Build from sheets",
                javax.swing.JOptionPane.OK_CANCEL_OPTION, javax.swing.JOptionPane.QUESTION_MESSAGE,
                null, PREVIEW_CHOICES, PREVIEW_CHOICES[PREVIEW_STARTS_ON]) == 0;
    }

    /** The preview's buttons: Build, which applies the plan, and Cancel. */
    static final Object[] PREVIEW_CHOICES = {"Build", "Cancel"};

    /**
     * The button the preview starts on, which Enter presses: Cancel, as every other question
     * that takes something away or publishes it starts on the safe answer (the 1.156.0 review).
     */
    static final int PREVIEW_STARTS_ON = 1;

    /** The window a question goes over: the one in front, or Protégé's. */
    private java.awt.Component front() {
        java.awt.Window active = java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager()
                .getActiveWindow();
        return active != null ? active : getOWLWorkspace();
    }

    /** Applies a build's changes through Protégé, as one change: one Undo. */
    private java.util.function.Consumer<List<OWLOntologyChange>> throughProtege() {
        return new java.util.function.Consumer<List<OWLOntologyChange>>() {
            @Override
            public void accept(List<OWLOntologyChange> changes) {
                applyOnEventThread(changes);
            }
        };
    }

    /**
     * The sheets of the chosen sheet's folder by file name, as the sheet editor reads them - with
     * the chosen one always among them, and a word about every file that is not.
     *
     * <p>The sheet editor knows a sheet by its name without the extension, so of cities.csv and
     * cities.tsv it reads one; and it reads .tsv and .csv only, where Template... also takes .tab.
     * Either way the chosen sheet could be left out of its own folder's build without a word.
     */
    static Map<String, List<List<String>>> sheetsBeside(File chosen,
            OperationResult.Builder result) {
        File directory = chosen.getAbsoluteFile().getParentFile();
        SheetBook folder = SheetBook.open(directory);
        Map<String, List<List<String>>> sheets = new LinkedHashMap<String, List<List<String>>>();
        java.util.Set<String> accounted = new java.util.HashSet<String>();
        for (SheetBook.Sheet sheet : folder.getSheets()) {
            sheets.put(sheet.getFile().getName(), sheet.getRows());
            accounted.add(sheet.getFile().getName());
        }
        for (SheetBook.Unreadable unreadable : folder.getUnreadable()) {
            accounted.add(unreadable.getFile().getName());
            result.warn(unreadable.getFile().getName() + " was not read, so no sheet can name "
                    + "its rows: " + unreadable.getReason());
        }
        if (!sheets.containsKey(chosen.getName())) {
            String stem = stemOf(chosen.getName());
            for (java.util.Iterator<String> each = sheets.keySet().iterator(); each.hasNext();) {
                String other = each.next();
                if (stemOf(other).equalsIgnoreCase(stem)) {
                    each.remove();
                    result.warn(other + " was set aside: it has the chosen sheet's name with "
                            + "another extension.");
                }
            }
            List<List<String>> rows = new ArrayList<List<String>>();
            for (List<String> row : TemplateSheet.read(chosen)) {
                rows.add(new ArrayList<String>(row));
            }
            sheets.put(chosen.getName(), rows);
            accounted.add(chosen.getName());
        }
        File[] files = directory == null ? null : directory.listFiles();
        if (files != null) {
            for (File each : files) {
                String lower = each.getName().toLowerCase(java.util.Locale.ROOT);
                if (each.isFile() && (lower.endsWith(".tsv") || lower.endsWith(".csv"))
                        && !accounted.contains(each.getName())
                        && !sheets.containsKey(each.getName())) {
                    result.warn(each.getName() + " was not read: a file of the same name with "
                            + "another extension was read in its place.");
                }
            }
        }
        return sheets;
    }

    private static String stemOf(String name) {
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    /**
     * What to say about the sheets before any is built.
     *
     * @param building the sheet about to be built, by file name; null for every sheet
     */
    static void warnAboutTheSheets(Map<String, List<List<String>>> sheets, String building,
            OWLOntology ontology, OperationResult.Builder result) {
        warnAmbiguous(sheets, ontology, result);
        warnDatatypesWrittenTwice(sheets, building, result);
        warnSilentHeadings(sheets, building, ontology, result);
    }

    /**
     * A heading whose property ROBOT passes over without a word (1.157.0, N20): in an {@code I}
     * column a label nobody has, or a prefix nobody declares, leaves the column out; a label two
     * properties share takes one of them. The rest ROBOT reports itself, on each row, so they
     * are not said twice. Said of the sheets being built.
     */
    private static void warnSilentHeadings(Map<String, List<List<String>>> sheets,
            String building, OWLOntology ontology, OperationResult.Builder result) {
        de.fizkarlsruhe.ise.ontoboard.sheet.HeadingProperty.Context context =
                de.fizkarlsruhe.ise.ontoboard.sheet.HeadingProperty.Context.of(ontology, sheets,
                        TemplateSheet.prefixesOf(ontology));
        for (Map.Entry<String, List<List<String>>> sheet : sheets.entrySet()) {
            if ((building != null && !building.equals(sheet.getKey()))
                    || sheet.getValue() == null || sheet.getValue().size() < 2) {
                continue;
            }
            for (de.fizkarlsruhe.ise.ontoboard.robot.TemplateColumns.Column column
                    : de.fizkarlsruhe.ise.ontoboard.robot.TemplateColumns.of(sheet.getValue())
                            .getColumns()) {
                de.fizkarlsruhe.ise.ontoboard.sheet.HeadingProperty property =
                        de.fizkarlsruhe.ise.ontoboard.sheet.HeadingProperty.resolve(column,
                                context);
                if (property.silentInTheBuild()) {
                    result.warn(sheet.getKey() + ", column \"" + column.getHeading() + "\" ("
                            + column.getSpec() + "): " + property.problem());
                }
            }
        }
    }

    /**
     * A cell that writes a datatype its column already gives keeps it as text, and the value is
     * not a valid one - see {@link SheetAudit.Kind#DATATYPE_TWICE} (1.135.2). Said of the sheets
     * being built: the others only lend the names of their rows.
     */
    private static void warnDatatypesWrittenTwice(Map<String, List<List<String>>> sheets,
            String building, OperationResult.Builder result) {
        List<SheetAudit.Finding> twice = new ArrayList<SheetAudit.Finding>();
        for (Map.Entry<String, List<List<String>>> sheet : sheets.entrySet()) {
            if (building == null || building.equals(sheet.getKey())) {
                twice.addAll(SheetAudit.datatypesWrittenTwice(sheet.getKey(), sheet.getValue()));
            }
        }
        if (twice.isEmpty()) {
            return;
        }
        SheetAudit.Finding first = twice.get(0);
        result.warn(twice.size() + (twice.size() == 1 ? " cell writes" : " cells write")
                + " a datatype its column already gives, and ROBOT keeps it as part of the text, "
                + "so the value written is not a valid one: " + first.where() + " says \""
                + first.getCell() + "\"; write \"" + first.getSuggestion() + "\". "
                + "Knowledge graph > Check sheets... lists every one.");
    }

    /**
     * A name two sheets - or a sheet and the ontology - give to different things resolves to
     * whichever ROBOT happens to pick. Measured on a real workbook: one institute's label carried
     * two IRIs across sheets, and nine cells named it.
     *
     * <p>Counted as Check sheets... counts and lists them, with the same audit: the names the
     * sheets use (1.135.2). Every label the index held twice was counted before, the imports'
     * among them, and this counted more names than Check sheets... listed.
     */
    private static void warnAmbiguous(Map<String, List<List<String>>> sheets,
            OWLOntology ontology, OperationResult.Builder result) {
        de.fizkarlsruhe.ise.ontoboard.sheet.LabelIndex index =
                de.fizkarlsruhe.ise.ontoboard.sheet.LabelIndex.empty()
                        .plus(ontology, "the open ontology");
        for (Map.Entry<String, List<List<String>>> sheet : sheets.entrySet()) {
            index = index.plus(sheet.getKey(), sheet.getValue());
        }
        int ambiguous = SheetAudit.ambiguousNamesIn(sheets, index).size();
        if (ambiguous > 0) {
            result.warn(ambiguous + (ambiguous == 1 ? " name means" : " names mean") + " more "
                    + "than one thing across these sheets, and a cell naming one gets whichever "
                    + "ROBOT picks. Knowledge graph > Check sheets... lists them.");
        }
    }

    /** Which other sheets this one could name rows of, and which could not be read for it. */
    private static void noteNames(TemplateSheet.Names names, String self,
            OperationResult.Builder result) {
        List<String> others = new ArrayList<String>(names.getSheets());
        others.remove(self);
        if (!others.isEmpty()) {
            result.note("Rows it may name from the other sheets in its folder: "
                    + String.join(", ", others));
        }
        for (String unavailable : names.getUnavailable()) {
            result.warn(unavailable);
        }
    }

    /**
     * Every sheet in the chosen sheet's folder, built against the same names - so any sheet may
     * name a row of any other, in whatever order the files happen to sort - and added in one step.
     *
     * <p>The way a knowledge graph spread over sheets was built before was one sheet at a time, in
     * an order the author had to work out - cities before the pizzerias in them - and two sheets
     * that name each other could not be built at all.
     */
    private OperationResult addFolder(OWLOntology ontology,
            Map<String, List<List<String>>> sheets, OperationResult.Builder result) {
        File directory = file.getAbsoluteFile().getParentFile();
        result.note("Folder: " + directory.getAbsolutePath());
        for (String unavailable : TemplateSheet.namesOf(sheets, ontology, prefixesOf(ontology))
                .getUnavailable()) {
            result.warn(unavailable);
        }
        if (sheets.isEmpty()) {
            return result.failed("There are no sheets in " + directory.getAbsolutePath()
                    + " - a sheet is a .tsv or .csv with a heading row and a template row.")
                    .build();
        }
        Map<String, TemplateSheet.Result> built = TemplateSheet.runAll(sheets, ontology,
                prefixesOf(ontology), "http://www.ontoboard.org/template/");

        List<OWLOntology> generated = new ArrayList<OWLOntology>();
        List<String> unusable = new ArrayList<String>();
        int rows = 0;
        int problems = 0;
        for (Map.Entry<String, TemplateSheet.Result> sheet : built.entrySet()) {
            TemplateSheet.Result outcomeOfSheet = sheet.getValue();
            rows += outcomeOfSheet.getDataRows();
            if (outcomeOfSheet.isTemplateUnusable()) {
                unusable.add(sheet.getKey());
            } else {
                generated.add(outcomeOfSheet.getOntology());
            }
            for (TemplateSheet.Problem problem : outcomeOfSheet.getProblems()) {
                if (problems == 0) {
                    result.columns("Sheet", "Where", "Cell", "Problem");
                }
                if (problems++ < MAX_LISTED) {
                    result.row(sheet.getKey(), problem.where(), problem.getCell(),
                            problem.getMessage());
                }
            }
            for (TemplateSheet.Problem warning : outcomeOfSheet.getWarnings()) {
                result.warn(sheet.getKey() + ", " + warning.where() + ": "
                        + warning.getMessage());
            }
        }
        if (problems > MAX_LISTED) {
            result.note("Listing the first " + MAX_LISTED + " of " + problems + ".");
        }
        if (!unusable.isEmpty()) {
            result.warn("Nothing was built from " + String.join(", ", unusable) + ": the row "
                    + "saying what the columns mean could not be read.");
        }
        result.note(sheetsNote(sheets.size(), rows));

        int usable = 0;
        for (OWLOntology each : generated) {
            if (each != null && each.getAxiomCount() > 0) {
                usable++;
            }
        }
        File graphFile = fileOf(ontology);
        Map<String, OWLOntology> bySheet = new LinkedHashMap<String, OWLOntology>();
        Map<String, SheetRows> rowsBySheet = new LinkedHashMap<String, SheetRows>();
        for (Map.Entry<String, TemplateSheet.Result> sheet : built.entrySet()) {
            if (sheet.getValue().isTemplateUnusable()) {
                continue;
            }
            String key = sheetKey(graphFile, new File(directory, sheet.getKey()));
            bySheet.put(key, sheet.getValue().getOntology());
            rowsBySheet.put(key, SheetRows.of(sheets.get(sheet.getKey()), prefixesOf(ontology),
                    sheet.getValue()));
        }
        Plan plan = buildInto(ontology, graphFile, bySheet, rowsBySheet, ProvenanceSettings.load(),
                askedInDialogs(), throughProtege(), result, goneFrom(graphFile), true,
                Collections::<String, OWLOntology>emptyMap);
        if (plan == null) {
            return result.build();
        }
        if (plan.changes().isEmpty()) {
            if (usable == 0) {
                return result.failed("No sheet in the folder produced anything to add - see the "
                        + "problems listed.").build();
            }
            return result.summary("Nothing to add - this ontology already has every axiom the "
                    + "sheets produce.").build();
        }
        result.note(UNDO_NOTE);
        return result.summary(builtSummary(plan.added(), plan.removals().size(), usable,
                sheets.size(), problems)).build();
    }

    /**
     * Writes a template to start from.
     *
     * <p>The blank page is the real barrier. Somebody told to "fill in a ROBOT template" and left
     * with an empty spreadsheet has to go and find the documentation, and most of them do not come
     * back.
     */
    private OperationResult writeStarter(OWLOntology ontology, OperationResult.Builder result) {
        // THE NAME HAS TO MATCH WHAT IS WRITTEN. What comes out is tab-separated text, and
        // asking for a spreadsheet is the obvious thing to do - somebody typed templates.xlsx
        // and got 562 bytes of TSV with an .xlsx name, which Excel then refused to open and
        // which ROBOT would not have read either. Writing one format under another format's
        // extension is worse than refusing, because the file looks fine until something tries
        // to use it.
        String lower = file.getName().toLowerCase();
        if (!lower.endsWith(".tsv") && !lower.endsWith(".csv")) {
            String suggested = file.getName();
            int dot = suggested.lastIndexOf('.');
            suggested = (dot > 0 ? suggested.substring(0, dot) : suggested) + ".tsv";
            return result.failed("A starter is tab-separated text, so it has to be named .tsv "
                    + "or .csv - \"" + file.getName() + "\" says it is something else, and "
                    + "writing TSV into it would give you a file nothing can open. Name it \""
                    + suggested + "\" instead. Every spreadsheet program opens a .tsv, and "
                    + "saves back to one.").build();
        }
        if (file.exists()) {
            return result.failed(file.getAbsolutePath() + " already exists. Overwriting it would "
                    + "destroy whatever is in it - name a file that does not exist.").build();
        }
        if (file.getParentFile() != null && !file.getParentFile().isDirectory()
                && !file.getParentFile().mkdirs()) {
            return result.failed("Could not create " + file.getParentFile().getAbsolutePath())
                    .build();
        }
        String[] ids = starterIdentifiersFor(ontology, fileOf(ontology),
                file.getAbsoluteFile().getParentFile());
        try {
            Files.write(file.toPath(),
                    TemplateSheet.starterWithIris(ids[0], ids[1], ids[2])
                            .getBytes(Charset.forName("UTF-8")));
        } catch (IOException cannotWrite) {
            return result.failed("Could not write " + file.getAbsolutePath() + ": "
                    + cannotWrite.getMessage()).build();
        }
        result.wrote(file);
        result.note("Open it in any spreadsheet program. Keep the first two rows: the first is "
                + "your own headings, the second says what each column means.");
        result.note("The example rows are there to be replaced - and to be run, so you can see "
                + "what comes out before you have written anything.");
        return result.summary("Wrote a template with the columns an OBO term needs: an "
                + "identifier, a label, a parent, a definition and where the definition came "
                + "from.").build();
    }

    /**
     * The editing ontology's prefixes, so a project's own CURIEs resolve in a template. Its
     * manager is Protégé's, so this is what Protégé's format gives (1.157.0: shared with the
     * sheet editor's heading check and graph, which must read what this build reads).
     */
    private Map<String, String> prefixesOf(OWLOntology ontology) {
        return TemplateSheet.prefixesOf(ontology);
    }

    /**
     * The project's own prefix, for the example identifiers in a starter template.
     *
     * <p>Taken from the ontology IRI rather than the prefix map, because the prefix map is full of
     * other people's namespaces and there is no way to tell which one is the project's - whereas
     * {@code .../obo/mwo.owl} says "mwo" unambiguously.
     */
    /**
     * Three identifiers for the starter's example rows, free and in the project's own shape.
     *
     * <p>Read from {@code -idranges.owl}, which is the file that decides what this project's
     * identifiers look like, and continued past the highest already in the ontology so the
     * rows cannot land on a published term. Where there is no id ranges file - an ontology
     * that is not an ODK project - the ontology's own IRI gives the namespace, and failing
     * that the rows fall back to {@code ex:}, which at least resolves because ROBOT knows it.
     *
     * <p>Static and package-visible so a test can check the three against a real project
     * without opening Prot&eacute;g&eacute;.
     */
    public static String[] starterIdentifiersFor(OWLOntology ontology, File ontologyFile) {
        return starterIdentifiersFor(ontology, ontologyFile, null);
    }

    /**
     * The same, continuing after the identifiers the sheets in {@code sheetsFolder} hold: two
     * sheets made with New sheet... held the same three, NFDI_0030000 to NFDI_0030002 (1.155.0,
     * the user's nfdicore).
     *
     * @param sheetsFolder the folder the new sheet goes into; null to look at none
     */
    public static String[] starterIdentifiersFor(OWLOntology ontology, File ontologyFile,
            File sheetsFolder) {
        String namespace = "";
        int digits = 7;
        long aboveEveryRange = 0;
        File rangesFile = de.fizkarlsruhe.ise.ontoboard.odk.TermMinter
                .findRangesFile(ontologyFile);
        if (rangesFile != null) {
            try {
                de.fizkarlsruhe.ise.ontoboard.odk.IdRanges ranges =
                        de.fizkarlsruhe.ise.ontoboard.odk.IdRanges.parse(
                                new String(Files.readAllBytes(rangesFile.toPath()),
                                        Charset.forName("UTF-8")));
                if (ranges != null && ranges.getIdPrefix() != null
                        && !ranges.getIdPrefix().trim().isEmpty()) {
                    namespace = ranges.getIdPrefix().trim();
                    digits = ranges.getIdDigits() > 0 ? ranges.getIdDigits() : 7;
                    for (de.fizkarlsruhe.ise.ontoboard.odk.IdRanges.Range range
                            : ranges.getRanges()) {
                        aboveEveryRange = Math.max(aboveEveryRange, range.getUpper());
                    }
                }
            } catch (IOException | RuntimeException | Error noRanges) {
                namespace = "";
            }
        }
        if (namespace.isEmpty()) {
            return new String[] {"ex:0000001", "ex:0000002", "ex:0000003"};
        }

        // ABOVE EVERY ALLOCATED RANGE, not merely above what this file happens to mention.
        //
        // The first version of this took the highest identifier in the ontology's signature
        // and added one, which is right when the ontology holds its own terms and dangerous
        // when it does not. nfdicore-edit.owl is fifty-three lines that import components:
        // zero NFDI_ identifiers in the file itself. So "highest in use" came back as nought
        // and the starter proposed NFDI_0000001 - a live published term, "obsolete NFDI
        // resource" - onto which it would have asserted rdfs:label "an example term" and
        // reported a clean success.
        //
        // An id ranges file declares the blocks allocated to each editor, so one past the
        // highest upper bound is outside all of them by construction, whatever any single
        // file happens to contain. The signature is still consulted, because a project can
        // have terms above its declared ranges, and the larger of the two wins.
        long next = Math.max(Math.max(aboveEveryRange, highestUnder(ontology, namespace)),
                highestInSheets(sheetsFolder, namespace)) + 1;
        String[] ids = new String[3];
        for (int at = 0; at < 3; at++) {
            ids[at] = namespace + pad(next + at, digits);
        }
        return ids;
    }

    /**
     * The highest number under this namespace that a sheet in the folder holds, or zero: read as
     * text, the identifier's own part - {@code NFDI_0030000} - wherever it stands, as a sheet
     * may write it whole or as a CURIE.
     */
    static long highestInSheets(File folder, String namespace) {
        File[] files = folder == null ? null : folder.listFiles();
        if (files == null || namespace == null || namespace.isEmpty()) {
            return 0;
        }
        int cut = Math.max(namespace.lastIndexOf('/'), namespace.lastIndexOf('#')) + 1;
        String local = namespace.substring(cut);
        java.util.regex.Pattern identifier = java.util.regex.Pattern.compile(local.isEmpty()
                ? java.util.regex.Pattern.quote(namespace) + "([0-9]+)"
                : "(?<![A-Za-z0-9])" + java.util.regex.Pattern.quote(local) + "([0-9]+)");
        long highest = 0;
        for (File file : files) {
            String name = file.getName().toLowerCase(java.util.Locale.ROOT);
            if (!file.isFile() || !(name.endsWith(".tsv") || name.endsWith(".csv"))) {
                continue;
            }
            try {
                java.util.regex.Matcher found = identifier.matcher(new String(
                        Files.readAllBytes(file.toPath()), Charset.forName("UTF-8")));
                while (found.find()) {
                    try {
                        highest = Math.max(highest, Long.parseLong(found.group(1)));
                    } catch (NumberFormatException tooLong) {
                        // Digits beyond a long are no identifier this numbering hands out.
                    }
                }
            } catch (IOException unreadable) {
                // A sheet that cannot be read holds nothing to continue after.
            }
        }
        return highest;
    }

    /** The highest number already used under this namespace, or zero. */
    private static long highestUnder(OWLOntology ontology, String namespace) {
        long highest = 0;
        if (ontology == null) {
            return highest;
        }
        for (org.semanticweb.owlapi.model.OWLEntity entity : ontology.getSignature(
                org.semanticweb.owlapi.model.parameters.Imports.INCLUDED)) {
            String iri = entity.getIRI().toString();
            if (!iri.startsWith(namespace)) {
                continue;
            }
            String rest = iri.substring(namespace.length());
            if (rest.isEmpty()) {
                continue;
            }
            boolean digitsOnly = true;
            for (int at = 0; at < rest.length(); at++) {
                if (!Character.isDigit(rest.charAt(at))) {
                    digitsOnly = false;
                    break;
                }
            }
            if (!digitsOnly) {
                continue;
            }
            try {
                highest = Math.max(highest, Long.parseLong(rest));
            } catch (NumberFormatException tooBig) {
                continue;
            }
        }
        return highest;
    }

    private static String pad(long number, int digits) {
        StringBuilder text = new StringBuilder(Long.toString(number));
        while (text.length() < digits) {
            text.insert(0, '0');
        }
        return text.toString();
    }

    private String projectPrefixOf(OWLOntology ontology) {
        if (ontology == null || !ontology.getOntologyID().getOntologyIRI().isPresent()) {
            return "ex";
        }
        String iri = ontology.getOntologyID().getOntologyIRI().get().toString();
        int slash = iri.lastIndexOf('/');
        String last = slash < 0 ? iri : iri.substring(slash + 1);
        int dot = last.indexOf('.');
        String name = dot < 0 ? last : last.substring(0, dot);
        return name.matches("[A-Za-z][A-Za-z0-9_-]*") ? name : "ex";
    }

    private String describe(TemplateSheet.Result sheet) {
        if (sheet.getProblems().isEmpty()) {
            return sheet.getDataRows() + " row" + (sheet.getDataRows() == 1 ? "" : "s")
                    + " read, producing " + sheet.getAxiomCount() + " axioms with nothing wrong.";
        }
        return sheet.getProblems().size() + " problem"
                + (sheet.getProblems().size() == 1 ? "" : "s") + " in " + sheet.getDataRows()
                + " rows.";
    }

    /** "1 sheet, 3 rows of terms; ..." in the build's log (D11, 1.156.0). */
    static String sheetsNote(int sheets, int rows) {
        return de.fizkarlsruhe.ise.ontoboard.Counted.of(sheets, "sheet", "sheets") + ", "
                + de.fizkarlsruhe.ise.ontoboard.Counted.of(rows, "row", "rows")
                + " of terms; every sheet could name the rows of every other.";
    }

    /**
     * {@link #addedSummary}, or with what was taken away: "Added 3 axioms and took away 1 from 2
     * of 2 sheets." (E6, 1.156.0).
     */
    static String builtSummary(int added, int removed, int usable, int sheets, int problems) {
        if (removed == 0) {
            return addedSummary(added, usable, sheets, problems);
        }
        return "Added " + Counted.of(added, "axiom", "axioms") + " and took away " + removed
                + " from " + usable + " of " + Counted.of(sheets, "sheet", "sheets") + "."
                + (problems == 0 ? "" : " " + Counted.of(problems, "row", "rows") + " "
                        + Counted.word(problems, "was", "were")
                        + " only partly read - see the table.");
    }

    /** "Added 1 axiom from 1 of 1 sheet." (D11, 1.156.0). */
    static String addedSummary(int axioms, int usable, int sheets, int problems) {
        return "Added " + de.fizkarlsruhe.ise.ontoboard.Counted.of(axioms, "axiom", "axioms") + " from " + usable
                + " of " + de.fizkarlsruhe.ise.ontoboard.Counted.of(sheets, "sheet", "sheets") + "."
                + (problems == 0 ? "" : " " + de.fizkarlsruhe.ise.ontoboard.Counted.of(problems, "row", "rows") + " "
                        + de.fizkarlsruhe.ise.ontoboard.Counted.word(problems, "was", "were")
                        + " only partly read - see the table.");
    }
}

package de.fizkarlsruhe.ise.ontoboard.menu;

import de.fizkarlsruhe.ise.ontoboard.odk.GitTags;
import de.fizkarlsruhe.ise.ontoboard.odk.Release;
import de.fizkarlsruhe.ise.ontoboard.odk.ReleaseDiff;
import de.fizkarlsruhe.ise.ontoboard.odk.ReleaseHistory;
import de.fizkarlsruhe.ise.ontoboard.robot.AxiomDiff;
import de.fizkarlsruhe.ise.ontoboard.robot.RobotException;
import de.fizkarlsruhe.ise.ontoboard.robot.OntologySource;
import de.fizkarlsruhe.ise.ontoboard.robot.RobotException;
import java.io.File;
import java.net.URI;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.OWLOntology;

/**
 * Project &gt; Compare releases - what changed between two versions, by term.
 *
 * <p>Every one of five expert panels asked for this independently, in its own words: at the
 * entailment level, as {@code robot diff}, as "what changed since I last looked, in sentences", by
 * term, and as <em>added, obsoleted, redefined, moved</em>. One question, four audiences.
 *
 * <p>An axiom diff was never the answer on its own. {@code robot diff} produces one, and a release
 * that renamed a single term runs to dozens of lines of it without ever using the word "renamed".
 * What a curator needs before publishing is which terms came, went, changed meaning or moved - and
 * above all whether anything was <b>removed</b> rather than obsoleted, since that breaks every
 * consumer that imported it and no axiom diff distinguishes the two unless you already know.
 */
public class CompareReleasesAction extends OntoBoardAction {

    private static final long serialVersionUID = 1L;

    private static final String OPTION_FROM = "from";
    private static final String OPTION_TO = "to";
    private static final String OPTION_NOTES = "notes";
    private static final String OPTION_AXIOMS = "axioms";
    private static final String OPTION_PUBLISHED = "published";
    private static final String OPTION_DIFF_FILE = "diffFile";

    /** Enough of an axiom diff to review; the whole of a large one is unreadable in a dialog. */
    private static final int MAX_AXIOM_LINES = 300;

    /** What the later side is when somebody wants to compare a release against their edits. */
    private static final String WORKING_COPY = "what I have open now";

    /** The From side when the project has no releases: what is given below takes its place. */
    private static final String GIVEN_BELOW = "a web address or file, given below";

    private volatile String from = "";
    private volatile String to = WORKING_COPY;
    private volatile boolean writeNotes;
    private volatile boolean showAxioms;
    private volatile String publishedUrl = "";
    private volatile File diffFile;

    @Override
    protected String operationName() {
        return "Compare releases";
    }

    @Override
    protected boolean configure() {
        File editFile = fileOf(getOWLModelManager().getActiveOntology());
        List<String> releases = releasesOf(editFile);
        // No releases of its own is no reason to refuse: a contributor's question is usually
        // "what have I changed against the published version", and the address of that was the
        // option this dialog offered - after the refusal that kept anybody from reaching it.
        List<String> fromChoices = releases.isEmpty()
                ? java.util.Collections.singletonList(GIVEN_BELOW) : releases;

        List<String> laterChoices = new ArrayList<String>();
        laterChoices.add(WORKING_COPY);
        laterChoices.addAll(releases);

        List<Parameter> parameters = Arrays.asList(
                Parameter.of(OPTION_FROM, "From", Parameter.Kind.CHOICE)
                        .choices(fromChoices.toArray(new String[0]))
                        .defaultValue(fromChoices.get(0))
                        .required()
                        .help("The earlier version. Releases are listed newest first: the "
                                + "project's git tags such as v1.0.0 that hold the ontology - "
                                + "what ODK's release makes - and the copies under releases/.")
                        .build(),
                Parameter.of(OPTION_TO, "To", Parameter.Kind.CHOICE)
                        .choices(laterChoices.toArray(new String[0]))
                        .defaultValue(WORKING_COPY)
                        .required()
                        .help("The later version. '" + WORKING_COPY + "' compares a release "
                                + "against your unreleased edits, which is the question to ask "
                                + "before cutting the next one.")
                        .build(),
                Parameter.of(OPTION_PUBLISHED,
                        "Or compare against a published release (web address or file)",
                        Parameter.Kind.TEXT)
                        .help("Fill this in and it replaces the 'From' side: the release is "
                                + "downloaded from this address and compared against the later "
                                + "version you chose.\n\nThis is ODK's release_diff - it "
                                + "downloads the currently published release and diffs the new "
                                + "build against it, which answers the question a release PR has "
                                + "to answer: what will consumers see change?\n\nUsually the "
                                + "ontology's own PURL, which resolves to whatever is published "
                                + "now.")
                        .build(),
                Parameter.of(OPTION_DIFF_FILE, "Write the axiom diff to (optional)",
                        Parameter.Kind.FILE)
                        .help("Writes ROBOT's axiom diff as markdown, which is what ODK's "
                                + "release_diff target produces at reports/release-diff.md. Needs "
                                + "'Also list every axiom that changed' to be on - that is the "
                                + "diff being written.")
                        .build(),
                Parameter.of(OPTION_AXIOMS, "Also list every axiom that changed",
                        Parameter.Kind.FLAG)
                        .defaultValue("false")
                        .help("The table above answers what a release note is written from - which "
                                + "terms were added, obsoleted, redefined or moved. This adds "
                                + "ROBOT's own axiom diff underneath it, which answers what "
                                + "exactly changed.\n\nThey are different questions: a term that "
                                + "gained a definition and a term that changed parents both look "
                                + "like 'some axioms went, some came' to an axiom diff, which is "
                                + "why the term-level table exists. Turn this on when reviewing a "
                                + "release rather than describing it.")
                        .build(),
                Parameter.of(OPTION_NOTES, "Write release notes beside the later release",
                        Parameter.Kind.FLAG)
                        .defaultValue("false")
                        .help("Writes CHANGES.md next to the later release, generated from this "
                                + "comparison rather than remembered. Ignored when the later side "
                                + "is your working copy, which is not a release and has nowhere "
                                + "to put them.")
                        .build());

        Map<String, String> chosen = ParameterDialog.show(getOWLWorkspace(), "Compare releases",
                "What changed between two versions of this ontology, term by term.", parameters);
        if (chosen == null) {
            return false;
        }
        from = chosen.get(OPTION_FROM);
        to = chosen.get(OPTION_TO);
        writeNotes = "true".equalsIgnoreCase(chosen.get(OPTION_NOTES));
        showAxioms = "true".equalsIgnoreCase(chosen.get(OPTION_AXIOMS));
        publishedUrl = chosen.get(OPTION_PUBLISHED) == null
                ? "" : chosen.get(OPTION_PUBLISHED).trim();
        String diffPath = chosen.get(OPTION_DIFF_FILE);
        diffFile = diffPath == null || diffPath.trim().isEmpty()
                ? null : new File(diffPath.trim());
        return true;
    }

    /**
     * What is open, as a release would hold it - History's working copy
     * ({@link ReleaseHistory#asReleased}). Compared as it is, nfdicore's edit file, 20 axioms that
     * import its terms from two components, lost 356 terms against 3.0.5 (Phase 7, 2026-11-20).
     */
    static ReleaseHistory.AsReleased workingCopy(OWLOntology open, File editFile)
            throws org.semanticweb.owlapi.model.OWLOntologyCreationException {
        return ReleaseHistory.asReleasedFor(open, editFile);
    }

    /**
     * The individuals one version has and the other does not, as History lists them: "Individual
     * added" and "Individual removed", each with its short form (D9, 1.156.0).
     */
    static List<String[]> individualRows(OWLOntology earlier, OWLOntology later) {
        java.util.Set<String> before = ReleaseHistory.individualsOf(earlier);
        java.util.Set<String> after = ReleaseHistory.individualsOf(later);
        List<String[]> rows = new java.util.ArrayList<String[]>();
        for (String iri : after) {
            if (!before.contains(iri)) {
                rows.add(new String[] {"Individual added", ReleaseHistory.shortForm(iri), "", ""});
            }
        }
        for (String iri : before) {
            if (!after.contains(iri)) {
                rows.add(new String[] {"Individual removed", ReleaseHistory.shortForm(iri), "",
                    ""});
            }
        }
        return rows;
    }

    /**
     * What Compare looks at, and the count History and a release's record show (D9, 1.156.0):
     * "Compared: classes, properties and individuals, imports included. Logical axioms, imports
     * included: 172 -> 273."
     */
    static String comparedNote(OWLOntology earlier, OWLOntology later) {
        return "Compared: classes, properties and individuals, imports included. "
                + "Logical axioms, imports included: "
                + de.fizkarlsruhe.ise.ontoboard.robot.OntologyMeasurements
                        .logicalAxiomsIncludingImports(earlier) + " -> "
                + de.fizkarlsruhe.ise.ontoboard.robot.OntologyMeasurements
                        .logicalAxiomsIncludingImports(later) + ".";
    }

    @Override
    protected OperationResult run(OWLOntology ontology) {
        OperationResult.Builder result = OperationResult.of(operationName());
        File editFile = fileOf(ontology);
        File projectRoot = ReleaseAction.projectRootOf(editFile);
        String id = Release.ontologyIdFrom(editFile);

        // "From" must be the earlier of the two. Both dropdowns are filled newest-first and the
        // From default is the newest release, so picking the top of each - the natural way to
        // "compare the last two releases" - handed them over backwards. ReleaseDiff.between is
        // asymmetric, so every term added since the older release came back as REMOVED, and the
        // deliberate data-loss warning fired: "N terms were removed rather than obsoleted.
        // Anything that imported them now references nothing." A false alarm of exactly the kind
        // that teaches people to ignore real ones. Compared as versions, not as text: as text
        // 0.10.0 sorts before 0.9.0, so a semantic project's tenth minor release was refused as
        // "earlier" than its ninth.
        if (GIVEN_BELOW.equals(from) && publishedUrl.isEmpty()) {
            return result.failed("This project has no releases of its own yet. Give the web "
                    + "address or the file of the version to compare against, under 'Or compare "
                    + "against a published release'. OntoBoard > Build and release > Release keeps a dated "
                    + "copy of each release from now on.").build();
        }
        if (!GIVEN_BELOW.equals(from) && !WORKING_COPY.equals(to) && !isEarlier(from, to)) {
            return result.failed("'From' must be an earlier release than 'To'. You picked From="
                    + from + " and To=" + to + ", which would report everything added since "
                    + to + " as having been removed. Both lists are newest-first, so the earlier "
                    + "release is further down.").build();
        }

        OWLOntology earlier;
        OWLOntology later;
        ReleaseHistory.Entry laterRelease;
        // A1 (1.156.0): how the working copy was reasoned, said with the notes; null otherwise.
        String reasoning = null;
        try {
            List<ReleaseHistory.Entry> releases = ReleaseHistory.releasesOf(projectRoot, id);
            earlier = publishedUrl.isEmpty()
                    ? load(find(releases, from, id))
                    : loadPublished(publishedUrl, result);
            laterRelease = WORKING_COPY.equals(to) ? null : find(releases, to, id);
            if (laterRelease == null) {
                ReleaseHistory.AsReleased working = workingCopy(ontology, editFile);
                later = working.ontology();
                reasoning = working.said();
            } else {
                later = load(laterRelease);
            }
        } catch (RobotException cannotLoad) {
            return result.failed(cannotLoad.getMessage()).build();
        } catch (org.semanticweb.owlapi.model.OWLOntologyCreationException cannotCopy) {
            return result.failed("What is open could not be copied to be compared: "
                    + cannotCopy.getMessage()).build();
        }
        result.note("From: " + from);
        result.note("To: " + to);
        if (reasoning != null) {
            result.note("Compared: " + reasoning + ".");
        }
        // How each was checked, as its release recorded it: a comparison of two releases one
        // reasoner passed and another never asked is read differently (1.155.0).
        for (String checked : checkedNotes(editFile,
                publishedUrl.isEmpty() ? from : GIVEN_BELOW, to)) {
            result.note(checked);
        }

        ReleaseDiff diff = ReleaseDiff.between(earlier, later);
        result.note(comparedNote(earlier, later));
        result.columns("Change", "Term", "Was", "Now");
        for (ReleaseDiff.TermChange change : diff.getChanges()) {
            result.row(change.getChange().getLabel(),
                    ReleaseDiff.shortForm(change.getIri()),
                    change.getBefore(), change.getAfter());
        }
        // D9 (1.156.0): the individuals too, as History lists them.
        for (String[] row : individualRows(earlier, later)) {
            result.row(row);
        }

        // Said as a warning, not a row, because it is the one outcome nobody downstream can undo.
        if (!diff.removals().isEmpty()) {
            result.warn(diff.removals().size() + " term"
                    + (diff.removals().size() == 1 ? " was" : "s were")
                    + " removed rather than obsoleted. Anything that imported them now references "
                    + "nothing, and no consumer is told. Obsoleting keeps the term and the "
                    + "reference; removing it does not.");
        }

        if (writeNotes && laterRelease != null && laterRelease.folder() == null) {
            result.note("No notes written: " + to + " is a git tag with no folder under "
                    + "releases/, so there is nowhere beside it to put them.");
        } else if (writeNotes && laterRelease != null) {
            File notes = new File(laterRelease.folder(), "CHANGES.md");
            try {
                java.nio.file.Files.write(notes.toPath(),
                        diff.asReleaseNotes(to, later).getBytes("UTF-8"));
                result.wrote(notes);
            } catch (java.io.IOException cannotWrite) {
                result.warn("Could not write " + notes.getAbsolutePath() + ": "
                        + cannotWrite.getMessage());
            }
        } else if (writeNotes) {
            result.note("No notes written: '" + WORKING_COPY + "' is not a release, so there is "
                    + "nowhere to put them.");
        }

        if (showAxioms) {
            appendAxiomDiff(result, earlier, later);
        }

        return result.summary(diff.summary()).build();
    }

    /**
     * ROBOT's axiom diff, as notes under the term-level table.
     *
     * <p>Notes rather than rows: the table's columns are term-shaped - change, term, before, after -
     * and an axiom diff has no such shape. Forcing it into those columns would misrepresent it.
     *
     * <p>A failure here is a warning, not a failure of the whole comparison: the term-level answer
     * is the one the user asked for, and it has already been computed.
     */
    private void appendAxiomDiff(OperationResult.Builder result, OWLOntology earlier,
            OWLOntology later) {
        try {
            AxiomDiff.Result axioms = AxiomDiff.between(earlier, later, AxiomDiff.defaultOptions());
            if (axioms.isIdentical()) {
                result.note("Axiom diff: the two are identical axiom for axiom.");
                if (diffFile != null) {
                    result.note("Nothing written to " + diffFile.getName()
                            + ": there is no difference to write.");
                }
                return;
            }
            if (diffFile != null) {
                try {
                    java.nio.file.Files.write(diffFile.toPath(),
                            axioms.getText().getBytes("UTF-8"));
                    result.wrote(diffFile);
                } catch (java.io.IOException cannotWrite) {
                    result.warn("Could not write " + diffFile.getAbsolutePath() + ": "
                            + cannotWrite.getMessage());
                }
            }
            java.util.List<String> lines = axioms.getLines();
            result.note("Axiom diff (" + lines.size() + " lines):");
            int shown = 0;
            for (String line : lines) {
                if (shown >= MAX_AXIOM_LINES) {
                    result.note("  ... " + (lines.size() - MAX_AXIOM_LINES) + " more lines.");
                    break;
                }
                result.note("  " + line);
                shown++;
            }
        } catch (RobotException cannotDiff) {
            result.warn("The axiom diff could not be produced, so only the term-level comparison "
                    + "above is available: " + cannotDiff.getMessage());
        }
    }

    /**
     * A release, loaded into a manager of its own.
     *
     * <p>Its own manager because a release declares the same ontology IRI as the edit file, and
     * loading it into Protege's would either collide with what is open or silently return the
     * open one - which would compare a thing with itself and report that nothing had changed.
     */
    /**
     * The published release, downloaded.
     *
     * <p>ODK's release_diff fetches the currently published artefact and diffs the new build
     * against it, which is the question a release pull request has to answer: what will consumers
     * see change? A local release cannot answer that - it is what this project believes it
     * published, not what is actually there.
     */
    private OWLOntology loadPublished(String url, OperationResult.Builder result) {
        result.note("From: " + url + " (downloaded)");
        try {
            // toIri, so a file path works as well as a web address.
            return OntologySource.load(OWLManager.createOWLOntologyManager(),
                    OntologySource.toIri(url));
        } catch (RuntimeException cannotLoad) {
            throw new RobotException("Could not download the published release from " + url
                    + ": " + cannotLoad.getMessage() + ". A PURL that has never been published "
                    + "resolves to nothing, which is the usual reason.", cannotLoad);
        }
    }

    /**
     * The release {@code version} of the project {@code editFile} is in, loaded: its folder's
     * file, or what its git tag holds.
     */
    static OWLOntology release(File editFile, String version) {
        return load(find(projectReleasesOf(editFile), version, Release.ontologyIdFrom(editFile)));
    }

    private static List<ReleaseHistory.Entry> projectReleasesOf(File editFile) {
        return ReleaseHistory.releasesOf(ReleaseAction.projectRootOf(editFile),
                Release.ontologyIdFrom(editFile));
    }

    private static ReleaseHistory.Entry find(List<ReleaseHistory.Entry> releases, String version,
            String id) {
        for (ReleaseHistory.Entry release : releases) {
            if (release.version().equals(version)) {
                return release;
            }
        }
        throw new RobotException("There is no release " + version + " of " + id
                + ": no folder releases/" + version + "/ and no git tag "
                + GitTags.tagFor(version) + " holding " + id + ".owl.");
    }

    private static OWLOntology load(ReleaseHistory.Entry release) {
        if (release.file() != null || release.tag() == null) {
            return load(new File(release.folder(), release.id() + ".owl"));
        }
        try {
            return release.load();
        } catch (org.semanticweb.owlapi.model.OWLOntologyCreationException unreadable) {
            throw new RobotException("Could not read release " + release.version()
                    + " from the git tag " + release.tag() + ": " + unreadable.getMessage(),
                    unreadable);
        }
    }

    private static OWLOntology load(File release) {
        if (!release.isFile()) {
            throw new RobotException("There is no release at " + release.getAbsolutePath());
        }
        return OntologySource.load(OWLManager.createOWLOntologyManager(),
                org.semanticweb.owlapi.model.IRI.create(release.toURI()));
    }

    /** Whether release {@code one} came before {@code other}: by version, or else by name. */
    /**
     * How each of the two was checked, as its release recorded it (1.155.0): its reasoner and
     * what it said. A release with no record, the copy that is open, and a published file given
     * below say so.
     */
    static List<String> checkedNotes(File editFile, String from, String to) {
        List<ReleaseHistory.Entry> releases = editFile == null
                ? Collections.<ReleaseHistory.Entry>emptyList() : projectReleasesOf(editFile);
        List<String> notes = new ArrayList<String>();
        for (String version : new String[] {from, to}) {
            notes.add(checkedNote(releases, version));
        }
        return notes;
    }

    private static String checkedNote(List<ReleaseHistory.Entry> releases, String version) {
        if (WORKING_COPY.equals(version)) {
            return "What is open now is not released: no release's reasoner has checked it.";
        }
        if (GIVEN_BELOW.equals(version)) {
            return "The published release given below is not one this project kept: there is no "
                    + "record of how it was checked.";
        }
        for (ReleaseHistory.Entry release : releases) {
            if (release.version().equals(version)) {
                String verdict = de.fizkarlsruhe.ise.ontoboard.odk.ReleaseRecord
                        .verdictIn(release.record());
                return verdict == null
                        ? version + " has no record of how it was checked: it was released "
                                + "before OntoBoard kept one, or without OntoBoard."
                        : version + " was checked: " + verdict;
            }
        }
        return version + " has no record of how it was checked.";
    }

    static boolean isEarlier(String one, String other) {
        de.fizkarlsruhe.ise.ontoboard.odk.OntologyVersion first =
                de.fizkarlsruhe.ise.ontoboard.odk.OntologyVersion.parseOrNull(one);
        de.fizkarlsruhe.ise.ontoboard.odk.OntologyVersion second =
                de.fizkarlsruhe.ise.ontoboard.odk.OntologyVersion.parseOrNull(other);
        return first != null && second != null ? first.compareTo(second) < 0
                : one.compareTo(other) < 0;
    }

    /**
     * The releases this project has, newest first: its git tags {@code v<version>} - ODK's
     * releases - and its folders under {@code releases/}, either convention (2026-10-12, 3.0.2).
     * Newest first because the comparison people want is nearly always against the last release;
     * by number, not as text, or 3.9.0 would be offered ahead of 3.10.0.
     */
    static List<String> releasesOf(File editFile) {
        List<String> versions = new ArrayList<String>();
        if (editFile == null) {
            return versions;
        }
        for (ReleaseHistory.Entry release : projectReleasesOf(editFile)) {
            versions.add(release.version());
        }
        return versions;
    }

    /** The ontology's own file, or null when it has never been saved. */
}

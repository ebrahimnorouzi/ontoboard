package de.fizkarlsruhe.ise.ontoboard.menu;

import de.fizkarlsruhe.ise.ontoboard.odk.MakeRun;
import de.fizkarlsruhe.ise.ontoboard.odk.OdkContainer;
import de.fizkarlsruhe.ise.ontoboard.odk.OdkEngine;
import de.fizkarlsruhe.ise.ontoboard.odk.OdkImage;
import de.fizkarlsruhe.ise.ontoboard.odk.OdkRelease;
import de.fizkarlsruhe.ise.ontoboard.odk.OdkRoute;
import de.fizkarlsruhe.ise.ontoboard.odk.OntologyVersion;
import de.fizkarlsruhe.ise.ontoboard.odk.Release;
import de.fizkarlsruhe.ise.ontoboard.odk.ReleaseDiff;
import de.fizkarlsruhe.ise.ontoboard.odk.ReleaseRoute;
import de.fizkarlsruhe.ise.ontoboard.odk.ReleaseRun;
import de.fizkarlsruhe.ise.ontoboard.odk.Toolchain;
import de.fizkarlsruhe.ise.ontoboard.proc.ProcessRunner;
import de.fizkarlsruhe.ise.ontoboard.prov.EditorNotes;
import de.fizkarlsruhe.ise.ontoboard.robot.QualityFinding;
import de.fizkarlsruhe.ise.ontoboard.robot.QualityReport;
import de.fizkarlsruhe.ise.ontoboard.odk.ExportFormats;
import de.fizkarlsruhe.ise.ontoboard.robot.Reasoners;
import de.fizkarlsruhe.ise.ontoboard.robot.RobotException;
import de.fizkarlsruhe.ise.ontoboard.robot.RobotTransform;
import java.io.File;
import java.net.URI;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyManager;
import org.semanticweb.owlapi.model.parameters.Imports;

/**
 * Project &gt; Release - turn the edit file into a published version.
 *
 * <p>The ODK layout already gives a project two files: {@code mwo-edit.owl}, which people edit, and
 * {@code mwo.owl}, which the build produces. That is the "edit version and published version" half
 * of the request, and it is already there. What was missing is everything that makes the second one
 * a release rather than a copy.
 *
 * <p>A release without a version IRI is a file with the same name as last month's. Somebody who
 * imported it has no way to say which one their results came from, no way to pin it, and no way to
 * tell whether a disagreement with a colleague is about method or about which Tuesday they
 * downloaded it. So this stamps a dated version IRI, keeps a dated copy that will never change
 * again, and refuses to run over a report the project's own rules call failing.
 *
 * <p>The edit ontology is never touched. Everything happens on a copy in a manager of its own, and
 * what Protege has open is exactly as it was whether the release succeeds or fails.
 */
public class ReleaseAction extends OntoBoardAction {

    private static final long serialVersionUID = 1L;

    private static final String OPTION_SCHEME = "scheme";
    private static final String OPTION_DATE = "date";
    private static final String OPTION_CHECK = "check";
    private static final String OPTION_REASON = "reason";
    private static final String OPTION_REASONER = "reasoner";
    private static final String OPTION_MERGE = "merge";
    private static final String OPTION_STRIP = "strip";

    private volatile String date = "";
    private volatile OntologyVersion version;
    private volatile boolean check = true;
    private volatile boolean reason = true;
    private volatile Reasoners.Choice reasoner = Reasoners.DEFAULT;
    private volatile boolean merge;
    private volatile boolean strip;

    /** Set in {@link #configure()} when the project is an ODK project; null for the older layout. */
    private volatile OdkReleaseForm.Start odkStart;
    private volatile Map<String, String> odkChosen;
    /** Where ODK runs, decided with the form so that the run does not ask the machine again. */
    private volatile String runtime = "docker";
    private volatile String image = MakeRun.DEFAULT_IMAGE;
    private volatile String imageNote;
    private volatile OdkContainer.Host host = OdkContainer.Host.unknown();

    /** Who builds the release of an ODK project, decided when Release... is chosen. */
    private volatile ReleaseRoute odkRoute;
    private volatile File odkEditFile;

    /** Writes the project, or runs make or git in it: waits for a run kept behind. */
    @Override
    protected boolean writesTheProject() {
        return true;
    }

    @Override
    protected String operationName() {
        return "Release";
    }

    /**
     * Only an ODK project's release goes on behind: it is built from the files on disk. Any other
     * reads the ontology open in Protege - the report, the reasoner, the copy released - on the
     * run's own thread, and would read it while it is edited (the 1.155.0 review's open
     * question). Until a release is set up, none does.
     */
    @Override
    protected boolean canRunBehind() {
        return odkStart != null;
    }

    /** A release file is not released as an ontology of its own: one is made from the edit file. */
    @Override
    protected String worksBesideTheFile() {
        return ReleaseFileRefusal.RELEASING;
    }

    @Override
    protected boolean configure() {
        odkStart = null;
        File editFile = null;
        try {
            editFile = openOntologyOrNull() == null ? null : fileOf(openOntologyOrNull());
        } catch (RuntimeException notSaved) {
            editFile = null;
        }
        // An ODK project is released by ODK - its Makefile, or the project's own script - from
        // the file on disk. A project of OntoBoard's older layout is carried over first: up
        // to 1.135 it was released here, and one more release made that way would be one
        // more to carry over. An ontology that is in no project is released where it is,
        // from what is open.
        boolean odk = editFile != null && OdkRelease.isOdkProject(editFile);
        String older = odk ? null : carriedOverFirst(editFile);
        if (older != null) {
            refuse(older);
            return false;
        }
        // A release is made from what is open, so unsaved changes went into it while the edit
        // file never had them: a release nobody could make again from the project, and one a "No"
        // on quitting would make permanent. Build asked this; Release did not.
        if (SaveFirst.isNeeded(getOWLModelManager()) && SaveFirst.ask(getOWLWorkspace(),
                getOWLModelManager(), odk ? "The ontology has changes that are not saved yet. "
                        + "ODK builds the release from the file on disk, so it would not have "
                        + "them."
                        : "The ontology has changes that are not saved yet. A release "
                        + "is made from what is open, so it would have them and your edit file "
                        + "would not.",
                "Save and release", null, "Cannot release") != SaveFirst.Answer.SAVED) {
            return false;
        }
        String today = LocalDate.now().toString();
        OntologyVersion declared = Release.declaredVersionOf(openOntologyOrNull());
        if (odk) {
            return configureOdk(editFile, declared, today);
        }
        final File projectRoot = editFile == null ? null : projectRootOf(editFile);
        final String ontologyId = editFile == null ? null : Release.ontologyIdFrom(editFile);
        OntologyVersion proposed = proposedVersion(declared, projectRoot, ontologyId, today);

        Map<String, String> values = new java.util.LinkedHashMap<String, String>();
        values.put(OPTION_SCHEME, proposed.getScheme().getLabel());
        values.put(OPTION_DATE, proposed.getText());
        values.put(OPTION_CHECK, "true");
        values.put(OPTION_REASON, "true");
        // The release reasons with the person's choice, HermiT first (1.155.0): it is asked before
        // anything is written, and ELK misses what an inverse property or a datatype implies.
        values.put(OPTION_REASONER,
                de.fizkarlsruhe.ise.ontoboard.odk.ReleaseReasoners.preselected(editFile));
        // On when there is something to merge: the guide promises the release is the merged,
        // reasoned file people use, and with it off a first release that imports anything warned
        // about a catalog nobody who reads the guide has heard of.
        values.put(OPTION_MERGE, String.valueOf(!getOWLModelManager().getActiveOntology()
                .getImportsDeclarations().isEmpty()));
        values.put(OPTION_STRIP, "false");

        // A loop, because the rule spans two fields - the version has to be written in the
        // convention that was chosen - and a per-field validator cannot express that. Re-showing
        // with what was typed rather than with the defaults is the difference between a
        // correction and starting again, which is what the ODK wizard was asked for too.
        Map<String, String> chosen;
        while (true) {
            chosen = ParameterDialog.show(getOWLWorkspace(), "Release",
                    "Produces the published version from the file you have open. Your edit file "
                            + "is not modified.",
                    parametersFrom(values, declared, today));
            if (chosen == null) {
                return false;
            }
            values = chosen;
            List<String> problems = versionProblems(chosen, today);
            if (problems.isEmpty()) {
                String clash = clashWithReleases(projectRoot, ontologyId,
                        OntologyVersion.parseOrNull(chosen.get(OPTION_DATE).trim()));
                if (clash != null) {
                    problems.add(clash);
                }
            }
            if (problems.isEmpty()) {
                // Ruling 18: the same date again replaces that release - asked, not warned of
                // afterwards. Cancel is the default; it releases nothing.
                String sameDay = sameDayQuestion(projectRoot, ontologyId,
                        OntologyVersion.parseOrNull(chosen.get(OPTION_DATE).trim()));
                if (sameDay != null && javax.swing.JOptionPane.showOptionDialog(
                        getOWLWorkspace(), sameDay, "A release of that date is there",
                        javax.swing.JOptionPane.DEFAULT_OPTION,
                        javax.swing.JOptionPane.QUESTION_MESSAGE, null,
                        new Object[] {"Replace", "Cancel"}, "Cancel") != 0) {
                    return false;
                }
                break;
            }
            StringBuilder message = new StringBuilder();
            for (String problem : problems) {
                message.append("- ").append(problem).append('\n');
            }
            javax.swing.JOptionPane.showMessageDialog(getOWLWorkspace(),
                    message.toString().trim(), "The version needs changing",
                    javax.swing.JOptionPane.WARNING_MESSAGE);
        }

        version = OntologyVersion.of(chosen.get(OPTION_DATE).trim());
        date = version.getText();
        check = "true".equalsIgnoreCase(chosen.get(OPTION_CHECK));
        reason = "true".equalsIgnoreCase(chosen.get(OPTION_REASON));
        reasoner = Reasoners.byLabel(chosen.get(OPTION_REASONER));
        merge = "true".equalsIgnoreCase(chosen.get(OPTION_MERGE));
        strip = "true".equalsIgnoreCase(chosen.get(OPTION_STRIP));
        return true;
    }

    /**
     * Why OntoBoard itself cannot build a release of this project, asked before the form is
     * shown: [0] the fast release, [1] the one that fetches the imports first; null where it
     * can. As the release runs: make clean first, then the target - so a project with a
     * clean of its own is told here, and not after the form has been filled in.
     */
    static String[] whyTheEngineCannot(File editFile, Map<String, String> variables) {
        String clean = OdkEngine.whyNot(editFile, "clean", variables);
        String fast = clean != null ? clean
                : OdkEngine.whyNot(editFile, "prepare_release_fast", variables);
        return new String[] {fast, fast != null ? fast
                : OdkEngine.whyNot(editFile, "prepare_release", variables)};
    }

    /**
     * Why Release... does not release this file's project, or null: a project OntoBoard
     * 1.135 or before made is carried over first.
     */
    static String carriedOverFirst(File editFile) {
        return editFile != null && de.fizkarlsruhe.ise.ontoboard.odk.OdkMigration
                .isOntoBoards1x(projectRootOf(editFile))
                ? de.fizkarlsruhe.ise.ontoboard.odk.OdkMigration.CARRY_OVER
                        + " After that, Release... makes ODK's release of it." : null;
    }

    /**
     * Release... for an ODK project: who builds it, then the form.
     *
     * <p>ODK's own tools where they are installed on the machine, else ODK in its container,
     * else OntoBoard itself with ODK's Makefile ({@link ReleaseRoute}). What cannot work is
     * said here, before the form: a release script that cannot be run; the setting "always in
     * a container" without one; a project OntoBoard itself does not build. An image is never
     * fetched on the quiet - it is five gigabytes.
     */
    private boolean configureOdk(File editFile, OntologyVersion declared, String today) {
        // Asking the machine and the engine takes a moment before the form is on screen to say
        // anything (minor 9): the wait cursor says it meanwhile.
        java.awt.Component window = getOWLWorkspace();
        java.awt.Cursor was = window.getCursor();
        window.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.WAIT_CURSOR));
        OdkReleaseForm.Start start;
        try {
            start = whoReleases(editFile, declared, today);
        } finally {
            window.setCursor(was);
        }
        if (start == null) {
            return false;
        }
        return chooseTheRelease(start);
    }

    /**
     * Who releases - the container, ODK's tools, OntoBoard itself - and whether anybody can; a
     * refusal is shown. The form's start, with the route; null when nobody can release.
     */
    private OdkReleaseForm.Start whoReleases(File editFile, OntologyVersion declared,
            String today) {
        ProcessRunner.Runner real = ProcessRunner.real();
        OdkReleaseForm.Start start = OdkReleaseForm.start(editFile, declared, today, real);
        if (start.refusal() != null) {
            refuse(start.refusal());
            return null;
        }
        String found = MakeRun.containerRuntime(real);
        OdkImage.Choice choice = found == null ? null : OdkImage.forProject(
                start.facts().ontology(), OdkImage.probe(found, real));
        boolean container = choice != null && choice.reference() != null;
        OdkRoute.Use use = OdkRoute.use();
        boolean nativeEnvironment = Toolchain.nativeEnvironment() != null;
        String script = start.script() == null ? null : start.script().file().getName();
        String noContainer = container ? null
                : found == null ? OdkRoute.noContainerBecause(real)
                        : "ODK's image is not on this machine";
        // OntoBoard's own engine is asked only where it would be the one to build: reading
        // the Makefile through for two targets takes a moment.
        String whyNotFast = null;
        String whyNotFull = null;
        Map<String, String> variables = null;
        if (!container && script == null && OdkRoute.mayRunWithoutContainer(use)
                && !nativeEnvironment) {
            // As the release runs it, after make clean.
            variables = new java.util.LinkedHashMap<String, String>();
            variables.put("VERSION",
                    OdkReleaseForm.defaults(start).get(OdkReleaseForm.VERSION));
            String[] cannot = whyTheEngineCannot(editFile, variables);
            whyNotFast = cannot[0];
            whyNotFull = cannot[1];
        }
        // 1.155.0: a project's own script is run by OntoBoard itself where every line can run
        // here - asked only where OntoBoard would be the one to run it.
        String whyNotScript = script == null || container ? null
                : de.fizkarlsruhe.ise.ontoboard.odk.ProjectScript.whyNotOnTheEngine(editFile,
                        start.script().file());
        ReleaseRoute route = ReleaseRoute.decide(nativeEnvironment, container, use, noContainer,
                container || choice == null ? null : choice.note(), script, whyNotScript,
                whyNotFast, whyNotFull);
        // Refused for want of DOSDP-Tools: offered, and the engine asked again once it is there.
        // Declined, the offer was the refusal.
        String cure = variables == null ? null : DosdpOffer.forRelease(route.refusal());
        if (cure != null) {
            if (DosdpOffer.ask(getOWLWorkspace(), cure, "Cannot release", false)
                    != DosdpOffer.Answer.INSTALLED) {
                return null;
            }
            String[] cannot = whyTheEngineCannot(editFile, variables);
            route = ReleaseRoute.decide(nativeEnvironment, container, use, noContainer,
                    container || choice == null ? null : choice.note(), script, whyNotScript,
                    cannot[0], cannot[1]);
        }
        if (route.refusal() != null) {
            refuse(route.refusal());
            return null;
        }
        odkRoute = route;
        odkEditFile = editFile;
        imageNote = null;
        if (route.kind() == ReleaseRoute.Kind.CONTAINER) {
            runtime = found;
            image = choice.reference();
            imageNote = choice.note();
            host = OdkContainer.Host.detect(found, real);
        }
        return start.withRoute(route);
    }

    /** What is said before the form, and the form: the release as chosen. False when cancelled. */
    private boolean chooseTheRelease(OdkReleaseForm.Start start) {
        // Before the build, not in the question after it: a release's commit leaves new files
        // out, and a tag without a new import module is a project that does not build.
        String notice = OdkReleaseForm.newFilesNotice(start);
        if (notice != null) {
            Object[] options = {"Cancel, to commit first", "Release anyway"};
            int answer = javax.swing.JOptionPane.showOptionDialog(getOWLWorkspace(),
                    wrapped(notice), "New files that are not committed",
                    javax.swing.JOptionPane.DEFAULT_OPTION,
                    javax.swing.JOptionPane.WARNING_MESSAGE, null, options, options[0]);
            if (answer != 1) {
                return false;
            }
        }

        // Re-shown with what was typed, as the older form is: a correction, not a new start.
        Map<String, String> values = OdkReleaseForm.defaults(start);
        while (true) {
            // Under the form, the release in plain words and make's commands (E3).
            Map<String, String> chosen = ParameterDialog.show(getOWLWorkspace(), "Release",
                    OdkReleaseForm.explanation(start), OdkReleaseForm.parameters(start, values),
                    OdkReleaseForm.lineUnder(start));
            if (chosen == null) {
                return false;
            }
            values = chosen;
            List<String> problems = OdkReleaseForm.problems(start, chosen);
            if (problems.isEmpty()) {
                break;
            }
            StringBuilder message = new StringBuilder();
            for (String problem : problems) {
                message.append("- ").append(problem).append('\n');
            }
            javax.swing.JOptionPane.showMessageDialog(getOWLWorkspace(),
                    wrapped(message.toString().trim()), "The release needs changing",
                    javax.swing.JOptionPane.WARNING_MESSAGE);
        }
        odkChosen = values;
        odkStart = start;
        return true;
    }

    /** The title of a refusal before the release runs, and its chip's name (N13). */
    private static final String CANNOT_RELEASE = "Cannot release";

    /**
     * A refusal before the release runs, as it always said it - and beside OK, where there is an
     * assistant to ask, "Ask the assistant" (N13, 1.158.0): pressed, the refusal closes and the
     * column is asked why, the refusal as a chip. Every command's refusal is built the same way
     * since 1.159.0 (Task 9): {@link ResultDialog#refusal}.
     */
    static javax.swing.JOptionPane refusal(String refusal, ResultDialog.Asking asking,
            java.util.function.Supplier<java.util.Collection<String>> keys) {
        return ResultDialog.refusal(CANNOT_RELEASE, wrapped(refusal), refusal, asking, keys);
    }

    /** Says a refusal before the release runs, over the workspace (N13: it can be asked about). */
    private void refuse(String refusal) {
        ResultDialog.say(getOWLWorkspace(), CANNOT_RELEASE, refusal(refusal,
                ResultDialog.asker(getOWLWorkspace()), ResultContext::knownKeys));
    }

    /** A long sentence as a message a dialog shows at a readable width. */
    static javax.swing.JComponent wrapped(String message) {
        javax.swing.JTextArea text = new javax.swing.JTextArea(message);
        text.setEditable(false);
        text.setLineWrap(true);
        text.setWrapStyleWord(true);
        text.setOpaque(false);
        text.setBorder(javax.swing.BorderFactory.createEmptyBorder());
        text.setColumns(52);
        text.setFont(javax.swing.UIManager.getFont("Label.font"));
        text.setSize(text.getPreferredSize().width, Short.MAX_VALUE);
        return text;
    }

    /** The release of an ODK project, on the worker thread, by whoever builds it. */
    private OperationResult releaseWithOdk() {
        final OdkReleaseForm.Start start = odkStart;
        ReleaseRoute.Kind by = odkRoute == null ? ReleaseRoute.Kind.CONTAINER : odkRoute.kind();
        OdkRelease.Odk odk;
        if (by == ReleaseRoute.Kind.ITSELF) {
            odk = OdkRelease.byOntoBoardItself(odkEditFile,
                    new java.util.function.BooleanSupplier() {
                        @Override
                        public boolean getAsBoolean() {
                            return BackgroundRun.abandoned();
                        }
                    });
        } else if (by == ReleaseRoute.Kind.NATIVE) {
            odk = OdkRelease.inNativeEnvironment(
                    Toolchain.activationScript(Toolchain.nativeEnvironment()),
                    start.facts().ontology(), ProcessRunner.real(), null);
        } else {
            odk = OdkRelease.inContainer(runtime, image, host, start.facts().ontology(),
                    ProcessRunner.real(), null);
        }
        // Said first: the image, when it is not the project's own ODK; ROBOT's memory, when
        // OntoBoard builds it and the project asks for more than Protégé has.
        String routeNote = by == ReleaseRoute.Kind.ITSELF
                ? de.fizkarlsruhe.ise.ontoboard.odk.RobotMemory.noteHere(
                        start.facts().ontology())
                : imageNote;
        return OdkReleaseForm.run(operationName(), start, odkChosen, odk,
                ProcessRunner.real(), odkAsks(staging -> askToCommit(staging,
                        start.facts().root()), BackgroundRun::abandoned,
                        this::goOnWithoutVerdict, this::putBack), routeNote,
                protegeReadsAgain());
    }

    /**
     * A release that kept its import statements: said, with the button that releases it again
     * as one self-contained file - "imports not merged", which the testers of 1.132.0 asked a
     * button for.
     *
     * @param mergedAgain the same release again, the imports merged in
     */
    static void keepsItsImports(OperationResult.Builder result, int imports,
            final java.util.function.Supplier<OperationResult> mergedAgain) {
        // Found by releasing a real project: the dated copy sits under releases/, outside the
        // directory catalog-v001.xml covers, so its imports resolve only over the network.
        // That is how OBO publishes - the PURL layer answers for them - but it means the file
        // is not self-contained, and somebody opening the dated copy offline gets an ontology
        // missing everything the imports hold.
        result.warn("This release keeps its " + imports + " import statement"
                + (imports == 1 ? "" : "s") + ", and the dated copy sits outside the directory "
                + "catalog-v001.xml covers - so opening it will try to fetch them over the "
                + "network. That is what OBO publishes; for a file that stands on its own, "
                + "release it again as one self-contained file.", new OperationResult.Fix() {
                    @Override
                    public String label() {
                        return "Release it again as one self-contained file";
                    }

                    @Override
                    public OperationResult apply() {
                        return mergedAgain.get();
                    }
                });
    }

    /** The git commands of a release as the question shows them, in a view that scrolls. */
    static javax.swing.JScrollPane commandsShown(String commands) {
        javax.swing.JTextArea text = new javax.swing.JTextArea(commands);
        text.setEditable(false);
        text.setFont(new java.awt.Font(java.awt.Font.MONOSPACED, java.awt.Font.PLAIN,
                text.getFont().getSize()));
        // The line that adds the release's files is long. Wrapped, all of it is on screen; a
        // wrapped line is still one line of the text, so it copies as the command it is.
        text.setLineWrap(true);
        text.setWrapStyleWord(true);
        text.setCaretPosition(0);
        javax.swing.JScrollPane scroll = new javax.swing.JScrollPane(text);
        scroll.setPreferredSize(new java.awt.Dimension(680, 300));
        return scroll;
    }

    /**
     * The answer the question to commit starts on: Not now when the run is behind - it comes up
     * while the person works on, and a stray Enter committed and tagged - or when files were
     * saved while it ran, which the release may hold some of or none (the 1.155.0 review's I3,
     * I4).
     */
    static String commitDefault(boolean behind, boolean savedMeanwhile) {
        return behind || savedMeanwhile ? "Not now" : "Commit and tag";
    }

    /** The answer "Release without the check?" starts on: No when the run is behind (I4). */
    static String withoutTheCheckDefault(boolean behind) {
        return behind ? "No" : "Yes";
    }

    /** The window in front - the progress dialog while a release runs - else the workspace. */
    private java.awt.Component inFront() {
        java.awt.Window front = java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager()
                .getActiveWindow();
        return front != null ? front : getOWLWorkspace();
    }

    /**
     * Shows the git commands a release is about to run, and asks.
     *
     * <p>Called from the worker; the question is put on the event thread and waited for. It
     * is owned by the window that is in front - the progress dialog, which is modal - so that
     * it cannot open behind it.
     */
    private boolean askToCommit(final ReleaseRun.Staging staging, final File root) {
        if (BackgroundRun.abandoned()) {
            return false;
        }
        // Asked here, on the run's own thread, which knows whether it was kept behind.
        final String startsOn = commitDefault(BackgroundRun.questionWaits(),
                !staging.savedMeanwhile().isEmpty());
        final boolean[] agreed = new boolean[1];
        Runnable ask = new Runnable() {
            @Override
            public void run() {
                javax.swing.JScrollPane scroll =
                        commandsShown(OdkReleaseForm.confirmation(staging, root));
                Object[] options = {"Commit and tag", "Not now"};
                java.awt.Window front = java.awt.KeyboardFocusManager
                        .getCurrentKeyboardFocusManager().getActiveWindow();
                agreed[0] = javax.swing.JOptionPane.showOptionDialog(
                        front != null ? front : getOWLWorkspace(), scroll,
                        "Record the release in git", javax.swing.JOptionPane.YES_NO_OPTION,
                        javax.swing.JOptionPane.QUESTION_MESSAGE, null, options, startsOn)
                        == javax.swing.JOptionPane.YES_OPTION;
            }
        };
        try {
            if (javax.swing.SwingUtilities.isEventDispatchThread()) {
                ask.run();
            } else {
                javax.swing.SwingUtilities.invokeAndWait(ask);
            }
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
            return false;
        } catch (java.lang.reflect.InvocationTargetException failed) {
            return false;
        }
        return agreed[0] && !BackgroundRun.abandoned();
    }

    /** The ontology Protege has open, or null - read in {@link #configure} before any work. */
    private OWLOntology openOntologyOrNull() {
        try {
            return getOWLModelManager() == null ? null : getOWLModelManager().getActiveOntology();
        } catch (RuntimeException noOntology) {
            return null;
        }
    }

    /**
     * Why the typed version cannot be released, or nothing.
     *
     * <p>Two rules, and both have bitten real projects. A version that is neither shape produces
     * a release directory nothing can sort. And a version written in one convention while the
     * other is selected would publish, say, {@code .../mwo/releases/3.0.2/mwo.owl} - a shape that
     * belongs to neither history, under an IRI that cannot be taken back.
     */
    /**
     * As {@link #versionProblems(Map)}, and a dated version after {@code today} refused: a
     * dated version says when it was released (1.155.0).
     *
     * @param today as the release's date is written, {@code 2026-11-19}
     */
    static List<String> versionProblems(Map<String, String> values, String today) {
        List<String> problems = versionProblems(values);
        String typed = values.get(OPTION_DATE) == null ? "" : values.get(OPTION_DATE).trim();
        OntologyVersion parsed = OntologyVersion.parseOrNull(typed);
        OntologyVersion now = today == null ? null : OntologyVersion.parseOrNull(today);
        if (problems.isEmpty() && parsed != null && now != null
                && parsed.getScheme() == OntologyVersion.Scheme.DATE
                && now.getScheme() == OntologyVersion.Scheme.DATE && parsed.compareTo(now) > 0) {
            problems.add("A dated version says when it was released; " + typed
                    + " is after today, " + today + ".");
        }
        return problems;
    }

    static List<String> versionProblems(Map<String, String> values) {
        List<String> problems = new java.util.ArrayList<String>();
        String typed = values.get(OPTION_DATE) == null ? "" : values.get(OPTION_DATE).trim();
        OntologyVersion.Scheme wanted =
                OntologyVersion.Scheme.byLabel(values.get(OPTION_SCHEME));
        OntologyVersion parsed = OntologyVersion.parseOrNull(typed);
        if (parsed == null) {
            problems.add("'" + typed + "' is neither a date (" + OntologyVersion.Scheme.DATE
                    .getExample() + ") nor a semantic version ("
                    + OntologyVersion.Scheme.SEMANTIC.getExample() + "). The version names the "
                    + "release directory and goes into the version IRI, so it has to be one "
                    + "that sorts.");
            return problems;
        }
        if (parsed.getScheme() != wanted) {
            problems.add("You chose \"" + wanted.getLabel() + "\" but typed " + typed
                    + ", which is " + (wanted == OntologyVersion.Scheme.DATE
                            ? "a semantic version" : "a date")
                    + ". Change one of the two, because they publish under different IRIs: "
                    + wanted.getExample() + " is what \"" + wanted.getLabel() + "\" expects.");
        }
        return problems;
    }

    /**
     * What the dialog proposes: the version after the newer of what the edit file declares and
     * the newest release in the same convention.
     *
     * <p>A release never writes its version back into the edit file, so an edit file can declare
     * the scaffold's 0.1.0 for good while {@code releases/} climbs to 1.0.0. Proposing from the
     * edit file alone offered 0.1.1 over a published 1.0.0 - found on both of OntoBoard's own test
     * projects while preparing an expert test.
     */
    static OntologyVersion proposedVersion(OntologyVersion declared, File projectRoot,
            String ontologyId, String today) {
        OntologyVersion proposed =
                declared == null ? OntologyVersion.of(today) : declared.suggestNext(today);
        OntologyVersion newest = newestRelease(projectRoot, ontologyId, proposed.getScheme());
        if (newest != null && newest.compareTo(proposed) >= 0) {
            OntologyVersion after = newest.suggestNext(today);
            // A dated project releasing again today: today is not after today, and that is the
            // one case where the proposal may equal the newest release - see clashWithReleases.
            if (after.compareTo(newest) > 0) {
                proposed = after;
            }
        }
        return proposed;
    }

    /** The newest release under releases/ in this convention that holds its file, or null. */
    static OntologyVersion newestRelease(File projectRoot, String ontologyId,
            OntologyVersion.Scheme scheme) {
        if (projectRoot == null || ontologyId == null || scheme == null) {
            return null;
        }
        File[] directories = new File(projectRoot, "releases").listFiles();
        if (directories == null) {
            return null;
        }
        OntologyVersion best = null;
        for (File directory : directories) {
            if (!directory.isDirectory()) {
                continue;
            }
            OntologyVersion found = OntologyVersion.parseOrNull(directory.getName());
            // A directory without the release file in it is not a release - the same test
            // previousRelease applies when it picks what to compare against.
            if (found == null || found.getScheme() != scheme
                    || !Release.releaseFile(projectRoot, ontologyId, found.getText()).isFile()) {
                continue;
            }
            if (best == null || found.compareTo(best) > 0) {
                best = found;
            }
        }
        return best;
    }

    /**
     * Why the typed version clashes with the releases already made, or null.
     *
     * <p>Semantic: a version at or below the newest release is refused. The same number again
     * writes over a release somebody may already have imported, and a lower one publishes a
     * version that sorts before what is already out. Dated: only a date before the newest is
     * refused, because cutting a release again on the same day is what OBO's generated Makefile
     * does - it replaces that day's.
     */
    static String clashWithReleases(File projectRoot, String ontologyId,
            OntologyVersion releasing) {
        if (releasing == null) {
            return null;
        }
        OntologyVersion newest = newestRelease(projectRoot, ontologyId, releasing.getScheme());
        if (newest == null) {
            return null;
        }
        int order = releasing.compareTo(newest);
        boolean dated = releasing.getScheme() == OntologyVersion.Scheme.DATE;
        if (order > 0 || (order == 0 && dated)) {
            return null;
        }
        String instead = dated ? "Release with today's date - which replaces that day's "
                + "release - or, to keep both, under a semantic version."
                : "Type a version above it - " + newest.nextPatch().getText()
                        + " if nothing moved, " + newest.nextMinor().getText()
                        + " if terms were added.";
        if (order == 0) {
            return "releases/" + newest.getText() + " already exists, and a release is never "
                    + "written over: somebody may already have imported it. " + instead;
        }
        return "releases/ already has " + newest.getText() + ", which is newer than "
                + releasing.getText() + ", so " + releasing.getText() + " would be published "
                + "below a version that is already out. " + instead;
    }

    /**
     * What a dated release asks when its date is the newest release's own (ruling 18), or null:
     * cut again it replaces {@code releases/<date>}, as OBO's generated Makefile does - and that
     * release may have been taken already, so it is not replaced unseen. A number is never
     * released again ({@link #clashWithReleases}), so it asks nothing.
     */
    static String sameDayQuestion(File projectRoot, String ontologyId,
            OntologyVersion releasing) {
        if (releasing == null || releasing.getScheme() != OntologyVersion.Scheme.DATE) {
            return null;
        }
        OntologyVersion newest = newestRelease(projectRoot, ontologyId, releasing.getScheme());
        if (newest == null || releasing.compareTo(newest) != 0) {
            return null;
        }
        return "Replace the " + releasing.getText() + " release? releases/" + releasing.getText()
                + " holds a release made under that date, and somebody may already have taken it."
                + " To keep it, release under a semantic version instead.";
    }

    /** The form, with whatever was typed last time already in it. */
    private List<Parameter> parametersFrom(Map<String, String> values, OntologyVersion declared,
            String today) {
        String history = declared == null
                ? "This ontology declares no version yet, so this is its first release."
                : "This ontology currently declares " + declared.describe() + ". The next one "
                        + "is proposed after the newer of that and the newest release under "
                        + "releases/, in the same convention - a release that switches "
                        + "convention starts a second version history beside the first.";
        return Arrays.asList(
                Parameter.of(OPTION_SCHEME, "Versioning", Parameter.Kind.CHOICE)
                        .choices(OntologyVersion.Scheme.labels().toArray(new String[0]))
                        .defaultValue(values.get(OPTION_SCHEME))
                        .help("How this project names its releases, and it changes the published "
                                + "IRI rather than only the text. Dated publishes OBO's "
                                + ".../releases/" + today + "/<id>.owl, which is what ODK's "
                                + "Makefile does by itself (VERSION = $(TODAY)). Semantic "
                                + "publishes .../<id>/1.2.0, numbered MAJOR.MINOR.PATCH as "
                                + "semver.org defines it. "
                                + history)
                        .build(),
                Parameter.of(OPTION_DATE, "Version", Parameter.Kind.TEXT)
                        .defaultValue(values.get(OPTION_DATE))
                        .required()
                        .help("Not decoration: it becomes the version IRI and the name of the "
                                + "directory the copy is kept in, so it is what anybody uses to "
                                + "say which release they were looking at. A date for the dated "
                                + "convention, MAJOR.MINOR.PATCH for the semantic one - where "
                                + "patch means nothing moved, minor means terms were added, and "
                                + "major means something published is gone or has moved. A "
                                + "leading v, as in the git tag, is ignored.")
                        .build(),
                Parameter.of(OPTION_CHECK, "Refuse to release on an error",
                        Parameter.Kind.FLAG)
                        .defaultValue(values.get(OPTION_CHECK))
                        .help("Two checks. ROBOT's quality report, with this project's own "
                                + "profile.txt, stopping if anything comes back at error. And "
                                + "whether this release drops a term the last one published - "
                                + "which breaks every ontology that imported it, silently, and is "
                                + "almost always a mistake nobody noticed. A release is the one "
                                + "artefact you cannot take back once somebody has imported it, "
                                + "so it is the right place to be strict. The report needs "
                                + "Protege 5.6; on 5.5 it is skipped and the result says so "
                                + "rather than pretending it passed.")
                        .build(),
                Parameter.of(OPTION_REASON, "Write down the inferences", Parameter.Kind.FLAG)
                        .defaultValue(values.get(OPTION_REASON))
                        .help("Runs the reasoner and records its conclusions as ordinary subclass "
                                + "axioms, so a consumer who never runs a reasoner still sees the "
                                + "whole hierarchy. This is what 'make reason' does and what most "
                                + "distinguishes a release from the edit file.")
                        .build(),
                Parameter.of(OPTION_REASONER, "Reasoner", Parameter.Kind.CHOICE)
                        .choices(releaseReasonerChoices().toArray(new String[0]))
                        .defaultValue(values.get(OPTION_REASONER))
                        .help("The reasoner this release reasons with. Before anything is "
                                + "written it is asked whether the ontology, with its imports, "
                                + "is consistent and every class can have members; either "
                                + "problem stops the release, with the axioms that cause it. "
                                + "With 'Write down the inferences' it also writes them. ELK "
                                + "and Whelk reason in OWL 2 EL: they ignore inverse "
                                + "properties, universal restrictions, cardinalities, unions "
                                + "and negation, so a contradiction that needs one of them "
                                + "goes unseen. HermiT and JFact read all of OWL 2 DL; on a "
                                + "large ontology they take longer.")
                        .build(),
                Parameter.of(OPTION_MERGE, "One self-contained file (merge the imports in)",
                        Parameter.Kind.FLAG)
                        .defaultValue(values.get(OPTION_MERGE))
                        .help("Copies every imported axiom into the release and drops the import "
                                + "statements, giving one self-contained file. OBO projects "
                                + "publish this as the '-full' artefact alongside the ordinary "
                                + "one, because it is convenient to consume and enormous to read. "
                                + "Off gives the release the same imports the edit file has.")
                        .build(),
                Parameter.of(OPTION_STRIP, "Leave the editorial notes out", Parameter.Kind.FLAG)
                        .defaultValue(values.get(OPTION_STRIP))
                        .help("Removes IAO:0000116 editor notes and IAO:0000232 curator notes "
                                + "from the release. Their own definition permits this - a note "
                                + "'may not be included in the publication version' - but it is "
                                + "permission, not instruction, and plenty of published OBO "
                                + "ontologies keep them because they explain the modelling. Off "
                                + "by default for that reason.")
                        .build());
    }

    /** The reasoners a release can use - not Structural, which concludes nothing (1.155.0). */
    static List<String> releaseReasonerChoices() {
        return de.fizkarlsruhe.ise.ontoboard.odk.ReleaseReasoners.names();
    }

    /**
     * What a release of an ontology in no project records of itself (1.155.0): RELEASE.md beside
     * its dated copy, as an ODK project's release keeps one.
     *
     * @param verdict    what the reasoner said, or null when it was not asked
     * @param reportSaid what the quality report found, or how it was not run
     * @return the record written
     */
    static File recordBeside(File dated, File edit, String id, String version, String date,
            String verdict, String reportSaid, String previous, String changes)
            throws java.io.IOException {
        File record = new File(dated.getParentFile(), "RELEASE.md");
        java.nio.file.Files.write(record.toPath(), de.fizkarlsruhe.ise.ontoboard.odk.ReleaseRecord
                .markdown(de.fizkarlsruhe.ise.ontoboard.odk.ReleaseRecord.standalone(dated, edit,
                        id, version, date, verdict, reportSaid, previous, changes))
                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
        return record;
    }

    /** What the quality report found for this release, or how it was not run: for its record. */
    private volatile String reportSaid;

    /**
     * D1 (1.155.0) for a release of an ontology in no project: what the reasoner the person
     * chose says about the open ontology, with the imports it was loaded with.
     *
     * @param goOn asked when the reasoner did not finish in time: whether to release unchecked
     * @return why nothing is released, or null to go on (what was found is in {@code result})
     */
    static String whatTheReasonerSays(OWLOntology ontology, String reasoner, long limitMillis,
            java.util.function.BooleanSupplier stopped,
            java.util.function.Predicate<de.fizkarlsruhe.ise.ontoboard.odk.ReleaseVerdict> goOn,
            OperationResult.Builder result) {
        return whatTheReasonerSays(ontology, reasoner, limitMillis, stopped, goOn, result, null);
    }

    /** The same, handing the verdict on - to the release's record. */
    static String whatTheReasonerSays(OWLOntology ontology, String reasoner, long limitMillis,
            java.util.function.BooleanSupplier stopped,
            java.util.function.Predicate<de.fizkarlsruhe.ise.ontoboard.odk.ReleaseVerdict> goOn,
            OperationResult.Builder result,
            java.util.function.Consumer<de.fizkarlsruhe.ise.ontoboard.odk.ReleaseVerdict> found) {
        return whatTheReasonerSays(ontology, reasoner, limitMillis, stopped, goOn, result, found,
                de.fizkarlsruhe.ise.ontoboard.odk.ReleaseVerdict::check);
    }

    /**
     * Who is asked about the ontology: the release's reasoner, or in a test one that cannot finish
     * - a "did not finish" is never tested with a small limit given to a real one (1.159.0, N1).
     */
    interface Asker {
        de.fizkarlsruhe.ise.ontoboard.odk.ReleaseVerdict ask(OWLOntology ontology, String reasoner,
                long limitMillis, java.util.function.BooleanSupplier stopped);
    }

    /** The same, asking {@code asker}. */
    static String whatTheReasonerSays(OWLOntology ontology, String reasoner, long limitMillis,
            java.util.function.BooleanSupplier stopped,
            java.util.function.Predicate<de.fizkarlsruhe.ise.ontoboard.odk.ReleaseVerdict> goOn,
            OperationResult.Builder result,
            java.util.function.Consumer<de.fizkarlsruhe.ise.ontoboard.odk.ReleaseVerdict> found,
            Asker asker) {
        de.fizkarlsruhe.ise.ontoboard.odk.ReleaseVerdict verdict =
                asker.ask(ontology, reasoner, limitMillis, stopped);
        if (found != null) {
            found.accept(verdict);
        }
        result.note("Checked by " + verdict.reasoner() + ": " + verdict.kind().name()
                .toLowerCase(java.util.Locale.ROOT).replace('_', ' '));
        if (verdict.kind() == de.fizkarlsruhe.ise.ontoboard.odk.ReleaseVerdict.Kind.TIMED_OUT) {
            if (goOn == null || !goOn.test(verdict)) {
                return verdict.said() + " The release was not checked, so it was not made. "
                        + "Nothing was released.";
            }
            result.warn("Released not checked by " + verdict.reasoner() + ": "
                    + verdict.said());
            return null;
        }
        if (verdict.stopsARelease()) {
            String why = verdict.said() + " Nothing was released.";
            return verdict.explanation().isEmpty() ? why : why + "\n\n" + verdict.explanation();
        }
        String misses = de.fizkarlsruhe.ise.ontoboard.odk.ReleaseReasoners.whatItMisses(
                verdict.reasoner());
        if (misses != null) {
            result.warn("Checked and released with " + verdict.reasoner() + ". " + misses);
        }
        return null;
    }

    /**
     * What an ODK project's release asks the person: whether to commit, whether they stopped it,
     * and whether to go on when the reasoner did not finish - which it answered "no" without
     * asking, so a reasoner that ran past the limit refused every large project's release (the
     * final review of 1.155.0).
     */
    static de.fizkarlsruhe.ise.ontoboard.odk.OdkRelease.Asks odkAsks(
            final java.util.function.Predicate<ReleaseRun.Staging> commit,
            final java.util.function.BooleanSupplier stopped,
            final java.util.function.Predicate<de.fizkarlsruhe.ise.ontoboard.odk.ReleaseVerdict>
                    goOn) {
        return odkAsks(commit, stopped, goOn, (changed, why) -> false);
    }

    /**
     * The same, and whether to put back what a stopped release's run changed (D6, 1.156.0).
     */
    static de.fizkarlsruhe.ise.ontoboard.odk.OdkRelease.Asks odkAsks(
            final java.util.function.Predicate<ReleaseRun.Staging> commit,
            final java.util.function.BooleanSupplier stopped,
            final java.util.function.Predicate<de.fizkarlsruhe.ise.ontoboard.odk.ReleaseVerdict>
                    goOn,
            final java.util.function.BiPredicate<List<File>, String> putBack) {
        return new de.fizkarlsruhe.ise.ontoboard.odk.OdkRelease.Asks() {
            @Override
            public boolean putBack(List<File> changed, String why) {
                return putBack.test(changed, why);
            }

            @Override
            public boolean commit(ReleaseRun.Staging staging) {
                return commit.test(staging);
            }

            @Override
            public boolean stopped() {
                return stopped.getAsBoolean();
            }

            @Override
            public boolean goOnWithoutVerdict(
                    de.fizkarlsruhe.ise.ontoboard.odk.ReleaseVerdict verdict) {
                return goOn.test(verdict);
            }
        };
    }

    /**
     * Asked on the Swing thread when a release stopped after its run changed files (D6, 1.156.0):
     * the stop and every file it changed, with Put them back - which returns the project to where
     * it was - as the button the question starts on, and Keep them.
     */
    private boolean putBack(final List<File> changed, final String why) {
        final boolean[] back = {false};
        Runnable ask = () -> {
            Object[] options = {"Put them back", "Keep them"};
            back[0] = javax.swing.JOptionPane.showOptionDialog(inFront(),
                    wrapped(why + " Put " + (changed.size() == 1 ? "it" : "them") + " back as "
                            + (changed.size() == 1 ? "it was" : "they were")
                            + " before the release?"),
                    "The release stopped", javax.swing.JOptionPane.YES_NO_OPTION,
                    javax.swing.JOptionPane.WARNING_MESSAGE, null, options, options[0]) == 0;
        };
        if (javax.swing.SwingUtilities.isEventDispatchThread()) {
            ask.run();
        } else {
            try {
                javax.swing.SwingUtilities.invokeAndWait(ask);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return false;
            } catch (java.lang.reflect.InvocationTargetException failed) {
                return false;
            }
        }
        return back[0];
    }

    /** Asked on the Swing thread when the reasoner did not finish in time. */
    private boolean goOnWithoutVerdict(
            final de.fizkarlsruhe.ise.ontoboard.odk.ReleaseVerdict verdict) {
        final boolean[] yes = {false};
        // On the run's own thread, which knows whether it was kept behind: then No is where the
        // question starts (the 1.155.0 review's I4).
        final String startsOn = withoutTheCheckDefault(BackgroundRun.questionWaits());
        // Owned by the window in front - the progress dialog, which is modal - as the
        // question to commit is, so that it cannot open behind it.
        Runnable ask = () -> {
            Object[] options = {"Yes", "No"};
            yes[0] = javax.swing.JOptionPane.showOptionDialog(inFront(),
                    wrapped(verdict.said() + " Release without the check? The result will say it "
                            + "was not checked."), "The reasoner did not finish",
                    javax.swing.JOptionPane.YES_NO_OPTION, javax.swing.JOptionPane.WARNING_MESSAGE,
                    null, options, startsOn) == javax.swing.JOptionPane.YES_OPTION;
        };
        if (javax.swing.SwingUtilities.isEventDispatchThread()) {
            ask.run();
        } else {
            try {
                javax.swing.SwingUtilities.invokeAndWait(ask);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return false;
            } catch (java.lang.reflect.InvocationTargetException failed) {
                return false;
            }
        }
        return yes[0];
    }

    @Override
    protected OperationResult run(OWLOntology ontology) {
        OperationResult released = release(ontology);
        // Kept for the next step (C6, 1.159.0): a failed Release is the step until one passes.
        // One the person stopped is not kept (E1, M1).
        RunRecords.forThisPerson().recordRelease(fileOf(ontology), released,
                System.currentTimeMillis(), BackgroundRun.abandoned());
        return released;
    }

    private OperationResult release(OWLOntology ontology) {
        if (odkStart != null) {
            return releaseWithOdk();
        }
        OperationResult.Builder result = OperationResult.of(operationName());

        File editFile = fileOf(ontology);
        if (editFile == null) {
            return result.failed("This ontology has not been saved, so there is no project to "
                    + "release it into. Save it first.").build();
        }
        String id = Release.ontologyIdFrom(editFile);
        File projectRoot = projectRootOf(editFile);
        result.note("Project: " + projectRoot.getAbsolutePath());
        result.note("Version: " + version.describe());
        // Two release paths that disagree about the version is how a project ends up with two
        // histories. MatWerk keeps the version in src/ontology/release.sh, so if that file names
        // a different one, say so before anything is written rather than after it is published.
        String disagreement = whatReleaseScriptSays(editFile, version);
        if (disagreement != null) {
            result.warn(disagreement);
        }

        // Refuse before doing any work. A release is the one artefact that cannot be taken back
        // once somebody has imported it.
        if (check) {
            String refusal = whatTheReportSays(ontology, editFile, result);
            if (refusal != null) {
                return result.failed(refusal).build();
            }
        } else {
            result.warn("The quality report was not run, so nothing checked this release against "
                    + "the project's own rules.");
            reportSaid = "not run: \"Refuse to release on an error\" was off.";
        }
        // D1 (1.155.0): what the reasoner the person chose says, before anything is written.
        final de.fizkarlsruhe.ise.ontoboard.odk.ReleaseVerdict[] checked =
                new de.fizkarlsruhe.ise.ontoboard.odk.ReleaseVerdict[1];
        String contradiction = whatTheReasonerSays(ontology, reasoner.getLabel(),
                de.fizkarlsruhe.ise.ontoboard.odk.ReleaseVerdict.DEFAULT_LIMIT_MILLIS,
                BackgroundRun::abandoned, this::goOnWithoutVerdict, result, v -> checked[0] = v);
        if (contradiction != null) {
            return result.failed(contradiction).build();
        }

        String overwriting = Release.wouldOverwrite(projectRoot, id, date);
        if (overwriting != null) {
            result.warn(overwriting);
        }

        OWLOntology release;
        try {
            release = copyForRelease(ontology);
        } catch (Exception cannotCopy) {
            return result.failed("Could not prepare the release: " + cannotCopy.getMessage())
                    .build();
        }

        if (reason) {
            try {
                RobotTransform.Diff inferred = RobotTransform.preview(release,
                        RobotTransform.Kind.REASON, reasoner.newFactory());
                release.getOWLOntologyManager().applyChanges(inferred.getChanges());
                result.note("Reasoner: " + reasoner.getLabel());
                result.note("Inferences written: " + inferred.getAdded());
                // What HermiT sees and ELK cannot: said before the release is written, not after.
                String second = de.fizkarlsruhe.ise.ontoboard.odk.OdkTargets.secondOpinion(
                        ontology, reasoner.newFactory());
                if (second != null) {
                    result.warn(second);
                }
            } catch (RobotException cannotReason) {
                return result.failed(RobotTransform.isAboutTheModel(cannotReason)
                        ? cannotReason.getMessage() + " Nothing was released."
                        : "The reasoner could not finish, so nothing was written: "
                                + cannotReason.getMessage()).build();
            }
        }
        if (strip) {
            List<org.semanticweb.owlapi.model.OWLOntologyChange> removed =
                    EditorNotes.strip(release);
            release.getOWLOntologyManager().applyChanges(removed);
            result.note("Editorial notes removed: " + removed.size());
        }

        String previous = previousRelease(projectRoot, id, date);
        try {
            release.getOWLOntologyManager().applyChanges(Release.stamp(release, version,
                    previous == null ? null : OntologyVersion.of(previous)));
        } catch (IllegalArgumentException cannotStamp) {
            return result.failed(cannotStamp.getMessage()).build();
        }
        result.note("Version IRI: " + Release.versionIriOf(release));
        if (Release.priorVersionOf(release) != null) {
            result.note("Follows: " + Release.priorVersionOf(release));
        }

        if (BackgroundRun.abandoned()) {
            return result.failed("Stopped before anything was written.").build();
        }

        // Against the last release, before anything is written. A term that is gone rather than
        // obsoleted breaks every ontology that imported it and tells nobody, so this is the last
        // moment it can be caught for free.
        ReleaseDiff diff = null;
        if (previous != null) {
            try {
                diff = ReleaseDiff.between(
                        loadRelease(Release.releaseFile(projectRoot, id, previous)), release);
                result.note("Compared with the " + previous + " release: " + diff.summary());
                if (!diff.removals().isEmpty()) {
                    for (ReleaseDiff.TermChange removed : diff.removals()) {
                        result.warn("Removed: " + ReleaseDiff.shortForm(removed.getIri())
                                + (removed.getBefore().isEmpty() ? ""
                                        : " (" + removed.getBefore() + ")"));
                    }
                    if (check) {
                        boolean one = diff.removals().size() == 1;
                        ReleaseDiff.TermChange first = diff.removals().get(0);
                        String named = ReleaseDiff.shortForm(first.getIri())
                                + (first.getBefore().isEmpty() ? "" : ", " + first.getBefore());
                        return result.failed((one ? "1 term that the " + previous
                                        + " release published is gone from this one (" + named
                                        + "), and nothing was written. Obsolete it instead - mark"
                                        + " it owl:deprecated with a replacement - so everything"
                                        + " that imported it still resolves; Edit > Undo brings"
                                        + " it back so you can. To drop it anyway, untick"
                                : diff.removals().size() + " terms that the " + previous
                                        + " release published are gone from this one, and nothing"
                                        + " was written. Obsolete them instead - mark them"
                                        + " owl:deprecated with a replacement - so everything that"
                                        + " imported them still resolves; Edit > Undo brings them"
                                        + " back so you can. To drop them anyway, untick")
                                + " \"Refuse to release on an error\".").build();
                    }
                }
            } catch (RuntimeException cannotCompare) {
                result.warn("Could not compare with the " + previous + " release: "
                        + cannotCompare.getMessage());
            }
        }

        // The formats the project declares, which OntoBoard's own scaffold writes into every
        // project it creates and then, until 1.98.0, ignored: a release from this menu was one
        // RDF/XML file whatever export_formats said, so it disagreed with the build of the very
        // project it had generated. NFDIcore asks for owl and ttl.
        de.fizkarlsruhe.ise.ontoboard.odk.ExportFormats.Wanted formats =
                de.fizkarlsruhe.ise.ontoboard.odk.ExportFormats.wantedBy(
                        editFile.getAbsoluteFile().getParentFile());
        if (formats.wasDeclared()) {
            StringBuilder named = new StringBuilder();
            for (de.fizkarlsruhe.ise.ontoboard.odk.ExportFormats.Format format
                    : formats.getWritable()) {
                named.append(named.length() == 0 ? "" : ", ").append(format.getKey());
            }
            result.note("Formats, from this project's export_formats: " + named);
        }

        File dated = Release.releaseFile(projectRoot, id, date);
        // The project root, which is where the generated Makefile's prepare_release copies it
        // (cp ../../releases/$(TODAY)/$(ONT).owl ../../$(ONT).owl) and where a PURL resolves. This
        // wrote src/ontology/<id>.owl instead - the file `make reason` overwrites and `make clean`
        // deletes, and which the scaffold gitignores for exactly that reason. So the menu and the
        // build published to two different places, and the menu's copy was one `git add -A` would
        // not even stage.
        File published = new File(projectRoot, id + ".owl");
        // Never the file the user has open. projectRootOf falls back to the ontology's own
        // directory for any layout that is not src/ontology/, and ontologyIdFrom only strips an
        // "-edit" suffix - so an ontology opened at C:/work/pizza.owl gave a project root of
        // C:/work and a published path of C:/work/pizza.owl, which is the edit file. The release
        // was then written over it: inferences materialised as asserted axioms, editorial notes
        // stripped if that box was ticked, a dated versionIRI stamped in - while the dialog said
        // the edit file would not be modified.
        // An ontology saved by hand, not in a project folder: its published copy would be the
        // file itself. That used to refuse the release and tell the user to move their files;
        // the dated copy under releases/ is safe wherever the file is, so it is made, and only
        // the copy at the top - the one that would overwrite the edit file - is left out.
        boolean publishAtTop = true;
        try {
            if (published.getCanonicalFile().equals(editFile.getCanonicalFile())) {
                publishAtTop = false;
                result.note("Not in a project folder, so the release is kept under releases/"
                        + " beside " + editFile.getName() + ", and no copy is written over the"
                        + " file you edit. OntoBoard > Project > New ODK project... makes a"
                        + " project whose releases also get a published copy of their own.");
            }
        } catch (java.io.IOException cannotCompare) {
            return result.failed("Could not work out where the release would go relative to "
                    + editFile.getName() + ": " + cannotCompare.getMessage()).build();
        }
        try {
            if (dated.getParentFile() != null && !dated.getParentFile().isDirectory()
                    && !dated.getParentFile().mkdirs()) {
                return result.failed("Could not create " + dated.getParentFile().getAbsolutePath())
                        .build();
            }
            OWLOntologyManager manager = release.getOWLOntologyManager();
            for (de.fizkarlsruhe.ise.ontoboard.odk.ExportFormats.Format format
                    : formats.getWritable()) {
                manager.saveOntology(release, format.newWriter(),
                        IRI.create(ExportFormats.named(dated, format).toURI()));
                if (publishAtTop) {
                    manager.saveOntology(release, format.newWriter(),
                            IRI.create(ExportFormats.named(published, format).toURI()));
                }
            }
        } catch (Exception cannotWrite) {
            return result.failed("Could not write the release: " + cannotWrite.getMessage())
                    .build();
        }
        for (de.fizkarlsruhe.ise.ontoboard.odk.ExportFormats.Format format
                : formats.getWritable()) {
            result.wrote(ExportFormats.named(dated, format));
            if (publishAtTop) {
                result.wrote(ExportFormats.named(published, format));
            }
        }
        // What the project asked for and did not get. A release missing a file somebody's
        // pipeline consumes is worse when nothing said it was missing.
        if (!formats.getUnsupported().isEmpty()) {
            result.warn("This project's export_formats also asks for "
                    + String.join(", ", formats.getUnsupported())
                    + ". Those are not written here; the project's own build produces them.");
        }

        // Generated, not remembered. Release notes written from memory are written once, badly,
        // and then not at all.
        if (diff != null) {
            File notes = new File(dated.getParentFile(), "CHANGES.md");
            try {
                java.nio.file.Files.write(notes.toPath(),
                        diff.asReleaseNotes(date, release).getBytes("UTF-8"));
                result.wrote(notes);
            } catch (java.io.IOException cannotWrite) {
                result.warn("The release was written but its notes were not: "
                        + cannotWrite.getMessage());
            }
        }

        // What the release records of itself (1.155.0), as an ODK project's release keeps one.
        try {
            result.wrote(recordBeside(dated, editFile, id, version.getText(), date,
                    checked[0] == null ? null : checked[0].said(), reportSaid, previous,
                    diff == null ? null : diff.summary()));
        } catch (java.io.IOException | RuntimeException cannotWrite) {
            result.warn("The release was written but its record, RELEASE.md, was not: "
                    + cannotWrite.getMessage());
        }

        result.note("The dated copy is what the version IRI names, so leave it alone - it is the "
                + "only thing that makes the IRI mean anything.");
        result.note("The copy at the project root is the same file under the name a PURL resolves "
                + "to, which is where `make prepare_release` puts it as well.");
        if (!merge && !release.getImportsDeclarations().isEmpty()) {
            // Its button makes the same release again with the imports merged in: the same
            // version, so it takes the place of this one, as releasing it again would.
            keepsItsImports(result, release.getImportsDeclarations().size(), () -> {
                merge = true;
                return run(ontology);
            });
        }
        return result.summary("Released " + id + " " + version.getText() + ": "
                + release.getAxiomCount() + " axioms, "
                + (publishAtTop ? "written to " + published.getName() + " and " : "")
                + "kept as " + relative(projectRoot, dated) + ".").build();
    }

    /**
     * Why the release should not go out, or null.
     *
     * <p>Against the project's own {@code profile.txt}, so this agrees with what its CI would say
     * rather than with ROBOT's defaults.
     */
    private String whatTheReportSays(OWLOntology ontology, File editFile,
            OperationResult.Builder result) {
        Map<String, String> options = QualityReport.optionsFor(editFile);
        options.put(QualityReport.OPTION_FAIL_ON, "error");
        try {
            List<QualityFinding> findings = QualityReport.run(ontology, options);
            int errors = 0;
            for (QualityFinding finding : findings) {
                if (finding.getSeverity() == QualityFinding.Severity.ERROR) {
                    errors++;
                    if (errors <= 10) {
                        result.warn(finding.getRule() + ": " + finding.getSubject() + " - "
                                + finding.getMessage());
                    }
                }
            }
            File profile = QualityReport.profileBeside(editFile);
            result.note("Checked against: "
                    + (profile == null ? "ROBOT's built-in profile" : profile.getAbsolutePath()));
            if (errors > 0) {
                return errors + " error" + (errors == 1 ? "" : "s")
                        + " in the quality report, so nothing was written. Fix them, or turn the "
                        + "check off if you know what you are publishing.";
            }
            reportSaid = "OntoBoard's quality report, with " + (profile == null
                    ? "ROBOT's built-in profile" : profile.getName()) + ": no errors - an error "
                    + "stops the release.";
            return null;
        } catch (RobotException cannotReport) {
            // Not a silent pass. A release that skipped its own gate and did not say so is worse
            // than one that refused.
            result.warn("The quality report could not run here, so this release was not checked: "
                    + cannotReport.getMessage());
            reportSaid = "could not run here, so this release was not checked against its rules: "
                    + cannotReport.getMessage();
            return null;
        }
    }

    /**
     * The most recent release before {@code date}, or null when this is the first.
     *
     * <p>Dates sort lexically because they are ISO, which is most of why the format is insisted
     * on elsewhere.
     */
    static String previousRelease(File projectRoot, String ontologyId, String date) {
        OntologyVersion releasing = OntologyVersion.parseOrNull(date);
        if (releasing == null) {
            return null;
        }
        File releases = new File(projectRoot, "releases");
        File[] directories = releases.listFiles();
        if (directories == null) {
            return null;
        }
        OntologyVersion best = null;
        for (File directory : directories) {
            if (!directory.isDirectory()) {
                continue;
            }
            OntologyVersion found = OntologyVersion.parseOrNull(directory.getName());
            // Same convention only. A dated release and a semantic one are not two points on
            // one line: a project that released 2026-01-01 and is now cutting 3.0.0 has two
            // histories, and diffing across them would compare two things that were never
            // consecutive - then refuse the release over every term that "disappeared".
            if (found == null || found.getScheme() != releasing.getScheme()
                    || found.compareTo(releasing) >= 0
                    || !Release.releaseFile(projectRoot, ontologyId, found.getText()).isFile()) {
                continue;
            }
            if (best == null || found.compareTo(best) > 0) {
                best = found;
            }
        }
        return best == null ? null : best.getText();
    }

    /**
     * Why the project's own release script disagrees with what is being cut, or null.
     *
     * <p>MatWerk keeps the version in {@code src/ontology/release.sh} ({@code VERSION=3.0.2}),
     * which is the other way its releases are made. Two release paths with two different
     * versions is how a project ends up publishing 3.0.2 twice, or skipping it, and the
     * discrepancy is invisible in both places - each is internally consistent. Checked before
     * anything is written, and reported rather than enforced: cutting a version the script has
     * not caught up with is a legitimate thing to do deliberately.
     */
    static String whatReleaseScriptSays(File editFile, OntologyVersion releasing) {
        if (editFile == null || editFile.getParentFile() == null) {
            return null;
        }
        File script = new File(editFile.getParentFile(), "release.sh");
        if (!script.isFile()) {
            return null;
        }
        String declared = null;
        try {
            for (String line : java.nio.file.Files.readAllLines(script.toPath(),
                    java.nio.charset.Charset.forName("UTF-8"))) {
                String trimmed = line.trim();
                if (trimmed.startsWith("VERSION=")) {
                    declared = trimmed.substring("VERSION=".length()).trim()
                            .replace("\"", "").replace("'", "");
                }
            }
        } catch (java.io.IOException | RuntimeException cannotRead) {
            return null;
        }
        if (declared == null || declared.isEmpty() || declared.startsWith("$")) {
            return null;
        }
        OntologyVersion scripted = OntologyVersion.parseOrNull(declared);
        if (scripted != null && scripted.equals(releasing)) {
            return null;
        }
        return script.getName() + " in this project says VERSION=" + declared + ", and this "
                + "release is " + releasing.getText() + ". Those are the two ways this project "
                + "cuts a release, so one of them is about to publish a version the other does "
                + "not know about.";
    }

    /**
     * A previous release, in a manager of its own.
     *
     * <p>Its own manager because it declares the same ontology IRI as the edit file: loading it
     * into Protege's would either collide with what is open or quietly hand back the open one,
     * and comparing a thing with itself reports that nothing changed.
     */
    private OWLOntology loadRelease(File file) {
        return de.fizkarlsruhe.ise.ontoboard.robot.OntologySource.load(
                OWLManager.createOWLOntologyManager(), IRI.create(file.toURI()));
    }

    /** The release ontology, in a manager of its own so the edit file is untouched. */
    private OWLOntology copyForRelease(OWLOntology ontology) throws Exception {
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        IRI iri = ontology.getOntologyID().getOntologyIRI().isPresent()
                ? ontology.getOntologyID().getOntologyIRI().get()
                : null;
        if (iri == null) {
            throw new IllegalStateException("This ontology has no IRI of its own, so it cannot "
                    + "carry a version IRI. Give it one in the ontology header before releasing.");
        }
        OWLOntology release = manager.createOntology(
                new HashSet<OWLAxiom>(ontology.getAxioms(
                        merge ? Imports.INCLUDED : Imports.EXCLUDED)), iri);
        if (!merge) {
            // The imports travel with the release; only a merged one is self-contained.
            for (org.semanticweb.owlapi.model.OWLImportsDeclaration declaration
                    : ontology.getImportsDeclarations()) {
                manager.applyChange(new org.semanticweb.owlapi.model.AddImport(release,
                        declaration));
            }
        }
        for (org.semanticweb.owlapi.model.OWLAnnotation annotation : ontology.getAnnotations()) {
            manager.applyChange(new org.semanticweb.owlapi.model.AddOntologyAnnotation(release,
                    annotation));
        }
        return release;
    }

    /**
     * The project root, which for an ODK layout is two directories above the edit file.
     *
     * <p>{@code src/ontology/mwo-edit.owl} means releases belong in {@code <project>/releases},
     * not in {@code src/ontology/releases}.
     */
    public static File projectRootOf(File editFile) {
        File ontologyDir = editFile.getParentFile();
        if (ontologyDir == null) {
            return new File(".");
        }
        File src = ontologyDir.getParentFile();
        if ("ontology".equalsIgnoreCase(ontologyDir.getName()) && src != null
                && "src".equalsIgnoreCase(src.getName()) && src.getParentFile() != null) {
            return src.getParentFile();
        }
        return ontologyDir;
    }

    private static String relative(File root, File file) {
        try {
            return root.toPath().toAbsolutePath().normalize()
                    .relativize(file.toPath().toAbsolutePath().normalize())
                    .toString().replace('\\', '/');
        } catch (IllegalArgumentException elsewhere) {
            return file.getAbsolutePath();
        }
    }

    /** The ontology's own file, or null when it has never been saved. */
}

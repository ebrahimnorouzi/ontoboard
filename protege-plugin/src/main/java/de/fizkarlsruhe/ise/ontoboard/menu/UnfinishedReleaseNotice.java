package de.fizkarlsruhe.ise.ontoboard.menu;

import de.fizkarlsruhe.ise.ontoboard.Counted;
import de.fizkarlsruhe.ise.ontoboard.git.GitRepo;
import de.fizkarlsruhe.ise.ontoboard.odk.OdkRelease;
import de.fizkarlsruhe.ise.ontoboard.odk.OdkRoute;
import de.fizkarlsruhe.ise.ontoboard.odk.ReleaseProducts;
import de.fizkarlsruhe.ise.ontoboard.odk.ReleaseSnapshot;
import de.fizkarlsruhe.ise.ontoboard.proc.ProcessRunner;
import java.awt.Component;
import java.awt.Rectangle;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import javax.swing.JDialog;
import javax.swing.JOptionPane;
import org.protege.editor.owl.OWLEditorKit;
import org.protege.editor.owl.model.OWLModelManager;
import org.protege.editor.owl.model.event.EventType;
import org.protege.editor.owl.model.event.OWLModelManagerChangeEvent;
import org.protege.editor.owl.model.event.OWLModelManagerListener;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLOntology;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * A release Protégé was closed during, said when an ontology of its project is opened again, with
 * the files its run changed offered back (finding 6 of the 1.156.0 review, N58, 1.157.0).
 *
 * <p>A release that stops while Protégé runs names what its run changed - refreshed import
 * modules, release files at the project's top - and offers to put it back. One that stopped
 * because Protégé was closed left them, and the next start said nothing: git showed them, to
 * someone who knew to look. A release now leaves a mark beside the edit file while it has its copy
 * of what it may rewrite ({@link ReleaseSnapshot#mark}), and takes it away when it ends. A mark
 * found when the project opens, with no release of it running, is one that did not end.
 */
public final class UnfinishedReleaseNotice implements OWLModelManagerListener {

    private static final Logger LOGGER = LoggerFactory.getLogger(UnfinishedReleaseNotice.class);

    /** The question's title. */
    static final String TITLE = "A release that did not finish";

    /** How many files the question names before it counts the rest. */
    static final int NAMED = 8;

    /** What the person may answer. */
    public enum Answer {
        /**
         * The release's container, which still runs, stopped and taken away by its name; then
         * the files are asked about (1.160.0, S2).
         */
        STOP("Stop it now"),
        /** Each file the run changed as it was before the release, from the release's copy. */
        PUT_BACK("Put them back"),
        /** The files as the run left them: the mark and the copy go. */
        KEEP("Keep them as they are"),
        /** Nothing now: asked again at the next opening. */
        LATER("Later");

        private final String label;

        Answer(String label) {
            this.label = label;
        }

        /** The button's words. */
        public String label() {
            return label;
        }
    }

    /** What is asked about one release that did not finish. */
    static final class Question {
        private final File mark;
        private final ReleaseSnapshot copy;
        private final String text;
        private final List<String> files;
        /** The run's files, which Put them back gives back: those {@link #files} names. */
        private final List<File> changed;
        private final List<String> since;
        private final List<Answer> answers;
        private final List<String> labels;
        /** What Stop it now runs, {@code <runtime> rm -f <name>}; null when nothing runs. */
        private final List<String> stop;
        /** What asked the runtime, and runs {@link #stop}. */
        private final ProcessRunner.Runner runner;

        private Question(File mark, ReleaseSnapshot copy, String text, List<String> files,
                List<File> changed, List<String> since, List<Answer> answers,
                List<String> labels) {
            this(mark, copy, text, files, changed, since, answers, labels, null, null);
        }

        private Question(File mark, ReleaseSnapshot copy, String text, List<String> files,
                List<File> changed, List<String> since, List<Answer> answers,
                List<String> labels, List<String> stop, ProcessRunner.Runner runner) {
            this.mark = mark;
            this.copy = copy;
            this.text = text;
            this.files = Collections.unmodifiableList(files);
            this.changed = Collections.unmodifiableList(changed);
            this.since = Collections.unmodifiableList(since);
            this.answers = Collections.unmodifiableList(answers);
            this.labels = Collections.unmodifiableList(labels);
            this.stop = stop == null ? null : Collections.unmodifiableList(stop);
            this.runner = runner;
        }

        /** The release's mark. */
        File mark() {
            return mark;
        }

        /** What is said, and asked. */
        String text() {
            return text;
        }

        /**
         * The files the run changed, from the project's top: those the copy and the project
         * differ in, as the question first found them, and still so; or, the copy gone, as git
         * says they differ from the last commit.
         */
        List<String> files() {
            return files;
        }

        /** The files changed since the question was first asked: kept, whatever the answer. */
        List<String> since() {
            return since;
        }

        /** The answers offered, in the buttons' order. */
        List<Answer> answers() {
            return answers;
        }

        /** The buttons' words, one for each answer. */
        List<String> labels() {
            return labels;
        }
    }

    private final OWLEditorKit kit;
    /** Whether a question is being looked for or asked: one at a time. */
    private boolean asking;
    /** Where Later was answered: the ontology opened then, whose imports do not ask again. */
    private final Map<File, OWLOntology> laterAt = new HashMap<File, OWLOntology>();

    private UnfinishedReleaseNotice(OWLEditorKit kit) {
        this.kit = kit;
    }

    /** Watches the editor kit's ontologies from now on; what stops it. Never throws. */
    public static Runnable watch(OWLEditorKit kit) {
        try {
            final OWLModelManager models = kit.getModelManager();
            final UnfinishedReleaseNotice notice = new UnfinishedReleaseNotice(kit);
            models.addListener(notice);
            return () -> models.removeListener(notice);
        } catch (Throwable notWatched) {
            LOGGER.warn("OntoBoard does not say when a release did not finish", notWatched);
            return () -> { };
        }
    }

    /** How long the runtime is given to say whether a container runs, or to stop it. */
    private static final long RUNTIME_MINUTES = 1;

    /**
     * The question for a document opened, or null: there is no mark beside the edit file of its
     * project, or the release that left it runs now.
     *
     * @param runner runs git, asked only when the release's copy is gone, and the program that
     *               ran the release's container, asked whether it still runs (S2, 1.160.0)
     */
    static Question decide(File document, ProcessRunner.Runner runner) {
        for (File mark : marksFor(document)) {
            if (mark.isFile() && !ReleaseSnapshot.isRunning(mark)) {
                return questionFor(mark, runner);
            }
        }
        return null;
    }

    /**
     * Where the mark of an opened document's project may be: beside it, as beside the edit file; a
     * folder up, for an import module or a component; beside the edit file of the release file it
     * is.
     */
    private static Set<File> marksFor(File document) {
        Set<File> marks = new LinkedHashSet<File>();
        if (document == null) {
            return marks;
        }
        File folder = document.getAbsoluteFile().getParentFile();
        if (folder != null) {
            marks.add(new File(folder, ReleaseSnapshot.MARK));
            if (folder.getParentFile() != null) {
                marks.add(new File(folder.getParentFile(), ReleaseSnapshot.MARK));
            }
        }
        try {
            ReleaseProducts.Product product = ReleaseProducts.of(document);
            if (product != null) {
                marks.add(ReleaseSnapshot.markBeside(product.editFile()));
            }
        } catch (RuntimeException notAReleaseFile) {
            LOGGER.debug("OntoBoard: {} is not read as a release file", document, notAReleaseFile);
        }
        return marks;
    }

    private static Question questionFor(File markFile, ProcessRunner.Runner runner) {
        File beside = markFile.getAbsoluteFile().getParentFile();
        ReleaseSnapshot.Mark mark;
        try {
            mark = ReleaseSnapshot.Mark.read(markFile);
        } catch (IOException unreadable) {
            return withoutTheCopy(markFile, beside, "A release of this project began and did "
                    + "not finish, and its mark beside the edit file cannot be read ("
                    + unreadable.getMessage() + ").", runner);
        }
        String began = "A release of " + mark.version() + " began on " + mark.began()
                + " and did not finish: Protégé was closed during it.";
        // S2 (1.160.0): its container, asked first. One that still runs may still write into the
        // project, so the files are not offered back while it runs; one the runtime cannot be
        // asked about never hides them - a warning says how to stop it first.
        if (!mark.container().isEmpty()) {
            String[] why = new String[1];
            Boolean runs = stillRuns(mark, runner, why);
            if (Boolean.TRUE.equals(runs)) {
                return stillRunning(markFile, mark, began, runner);
            }
            if (runs == null) {
                began += " Whether its container, " + mark.container() + ", still runs could "
                        + "not be asked (" + why[0] + "): if it does, it may write into the "
                        + "project after the files are put back. In a terminal, \""
                        + String.join(" ", stopCommand(mark)) + "\" stops it first.";
            }
        }
        File root;
        ReleaseSnapshot copy;
        try {
            OdkRelease.Facts facts = OdkRelease.Facts.of(mark.editFile());
            root = facts.root();
            copy = ReleaseSnapshot.reopen(root, facts.ontology(), mark.editFile(), mark.copy());
        } catch (RuntimeException notAProject) {
            return withoutTheCopy(markFile, beside, began + " Its project cannot be read now ("
                    + notAProject.getMessage() + ").", runner);
        }
        if (copy == null) {
            return withoutTheCopy(markFile, root, began + " The copy it kept of the files it "
                    + "could change is gone, or no longer whole - the system cleans its "
                    + "temporary folder - so they cannot be put back from here.", runner);
        }
        // The run's files are those the question found when it was first asked, each still as it
        // was then. Any other is the person's, changed after Later, and never touched: compared
        // with the copy alone, every later change counted as the run's (1.157.0's review,
        // finding 1).
        List<File> theRuns = new ArrayList<File>();
        List<String> files = new ArrayList<String>();
        List<String> since = new ArrayList<String>();
        Map<String, String> found = new java.util.LinkedHashMap<String, String>();
        try {
            for (File file : copy.changed()) {
                String path = root.getAbsoluteFile().toPath().relativize(
                        file.getAbsoluteFile().toPath()).toString().replace('\\', '/');
                String now = ReleaseSnapshot.fingerprint(file);
                if (mark.seen() == null || now.equals(mark.seen().get(path))) {
                    theRuns.add(file);
                    files.add(path);
                    found.put(path, now);
                } else {
                    since.add(path);
                }
            }
        } catch (IOException cannotCompare) {
            return withoutTheCopy(markFile, root, began + " Its copy of the files it could "
                    + "change cannot be compared with them (" + cannotCompare.getMessage() + ").",
                    runner);
        }
        if (mark.seen() == null) {
            try {
                ReleaseSnapshot.Mark.writeSeen(markFile, found);
            } catch (IOException | RuntimeException notKept) {
                LOGGER.warn("OntoBoard: what the release's run changed is not kept in {}",
                        markFile, notKept);
            }
        }
        if (files.isEmpty()) {
            String text = since.isEmpty() ? began + " Its run had changed no file."
                    : began + " None of the files its run changed is as it was when this was "
                            + "first asked, so none is put back. " + sinceSaid(since);
            return new Question(markFile, copy, text, files, theRuns, since,
                    Collections.singletonList(Answer.KEEP), Collections.singletonList("OK"));
        }
        boolean one = files.size() == 1;
        String text = began + " Its run changed " + Counted.of(files.size(), "file", "files")
                + ", which " + (one ? "is" : "are") + " not as " + (one ? "it was" : "they were")
                + " before it: " + named(files) + ".\n\nPut " + (one ? "it" : "them")
                + " back as " + (one ? "it was" : "they were") + ", or keep "
                + (one ? "it" : "them") + " as the run left " + (one ? "it" : "them")
                + "? The edit file and the board's files are never put back."
                + (since.isEmpty() ? "" : "\n\n" + sinceSaid(since));
        List<Answer> answers = Arrays.asList(Answer.PUT_BACK, Answer.KEEP, Answer.LATER);
        return new Question(markFile, copy, text, files, theRuns, since, answers,
                labelsOf(answers));
    }

    /**
     * Whether the release's container still runs, as the program that ran it says: true; false,
     * when it says so or no longer has it - a container run with --rm is gone once it ends; null
     * when it could not be asked, with why in {@code why[0]}. A program OntoBoard does not run
     * containers with itself is never run: the mark is a file in the project.
     */
    private static Boolean stillRuns(ReleaseSnapshot.Mark mark, ProcessRunner.Runner runner,
            String[] why) {
        if (!OdkRoute.mayRunContainersWith(mark.runtime())) {
            why[0] = mark.runtime() + " is not a program OntoBoard runs containers with";
            return null;
        }
        try {
            ProcessRunner.Outcome asked = runner.run(null, Arrays.asList(mark.runtime(),
                    "inspect", "-f", "{{.State.Running}}", mark.container()), RUNTIME_MINUTES,
                    null);
            String said = asked.lastMeaningfulLine();
            if (asked.isSuccess() && (said.equals("true") || said.equals("false"))) {
                return said.equals("true");
            }
            if (!asked.isSuccess() && said.toLowerCase(Locale.ROOT).contains("no such")) {
                return false;
            }
            why[0] = asked.timedOut() ? "it did not answer within a minute"
                    : said.isEmpty() ? "it exited with " + asked.getExitCode() : said;
            return null;
        } catch (IOException | RuntimeException cannotAsk) {
            why[0] = cannotAsk.getMessage();
            return null;
        }
    }

    /** {@code <runtime> rm -f <name>}: stops the release's container and takes it away. */
    private static List<String> stopCommand(ReleaseSnapshot.Mark mark) {
        return Arrays.asList(mark.runtime(), "rm", "-f", mark.container());
    }

    /** The question while the release's container still runs: stop it, or Later. */
    private static Question stillRunning(File markFile, ReleaseSnapshot.Mark mark, String began,
            ProcessRunner.Runner runner) {
        String text = began + " Its container, " + mark.container() + ", still runs, and may "
                + "still be writing into the project, so the files its run changed are not "
                + "offered back while it runs.\n\nStop it now (" + String.join(" ",
                        stopCommand(mark)) + "), or answer Later to be asked again when the "
                + "project is opened.";
        List<Answer> answers = Arrays.asList(Answer.STOP, Answer.LATER);
        return new Question(markFile, null, text, Collections.<String>emptyList(),
                Collections.<File>emptyList(), Collections.<String>emptyList(), answers,
                labelsOf(answers), stopCommand(mark), runner);
    }

    /** The files changed after the question was first asked: the person's, never touched. */
    private static String sinceSaid(List<String> since) {
        boolean one = since.size() == 1;
        return "Changed since this was first asked, and so kept as " + (one ? "it is" : "they are")
                + " whatever the answer: " + named(since) + ".";
    }

    /** The question when the files cannot be put back from here: what git says differs. */
    private static Question withoutTheCopy(File mark, File root, String said,
            ProcessRunner.Runner git) {
        List<String> files = new ArrayList<String>();
        String gitSays;
        try {
            ProcessRunner.Outcome status = git.run(root, GitRepo.statusCommand(),
                    GitRepo.TIMEOUT_MINUTES, null);
            if (!status.isSuccess()) {
                throw new IOException(GitRepo.explain("status", status.getExitCode(),
                        status.getOutput()));
            }
            files.addAll(GitRepo.parseStatus(status.getOutput()).getChanged());
            gitSays = files.isEmpty() ? " Git says no file it knows differs from the last commit."
                    : " Git says " + Counted.of(files.size(), "file differs", "files differ")
                            + " from the last commit: " + named(files) + ". In a terminal at the "
                            + "top of the repository, git restore <file> puts one back as it was "
                            + "committed.";
        } catch (IOException | RuntimeException noGit) {
            gitSays = " Git could not say which files differ (" + noGit.getMessage() + "): where "
                    + "it runs, git status lists them, and git restore <file> puts one back as it "
                    + "was committed.";
        }
        List<Answer> answers = Arrays.asList(Answer.KEEP, Answer.LATER);
        return new Question(mark, null, said + gitSays, files, Collections.<File>emptyList(),
                Collections.<String>emptyList(), answers, labelsOf(answers));
    }

    private static List<String> labelsOf(List<Answer> answers) {
        List<String> labels = new ArrayList<String>();
        for (Answer answer : answers) {
            labels.add(answer.label());
        }
        return labels;
    }

    /** The first files by name, and how many more. */
    private static String named(List<String> files) {
        return String.join(", ", files.subList(0, Math.min(NAMED, files.size())))
                + (files.size() > NAMED ? " and " + (files.size() - NAMED) + " more" : "");
    }

    /**
     * Does what the answer says. Put them back gives each file back from the copy; Keep leaves
     * them; both take the mark and the copy away. Later leaves everything, for the next opening.
     * Files that could not all be put back keep the mark and the copy, to be asked about again.
     *
     * @return what to say after it; null for nothing
     */
    static String answer(Question question, Answer answer) {
        if (answer == Answer.STOP) {
            if (question.stop == null) {
                throw new IllegalStateException("There is no container to stop");
            }
            String failed;
            try {
                ProcessRunner.Outcome stopped = question.runner.run(null, question.stop,
                        RUNTIME_MINUTES, null);
                String said = stopped.lastMeaningfulLine();
                if (stopped.isSuccess() || said.toLowerCase(Locale.ROOT).contains("no such")) {
                    // The mark stays: the files are asked about next.
                    return null;
                }
                failed = said.isEmpty() ? "it exited with " + stopped.getExitCode() : said;
            } catch (IOException | RuntimeException cannotStop) {
                failed = cannotStop.getMessage();
            }
            return "The release's container could not be stopped (" + failed + "). In a "
                    + "terminal, \"" + String.join(" ", question.stop) + "\" stops it.";
        }
        if (answer == Answer.PUT_BACK) {
            if (question.copy == null) {
                throw new IllegalStateException("There is no copy to put the files back from");
            }
            try {
                // The run's files only: one changed after Later is the person's (finding 1).
                question.copy.restore(question.changed);
            } catch (IOException | RuntimeException cannotPutBack) {
                return "Not every file could be put back (" + cannotPutBack.getMessage() + "). "
                        + "The copy is kept in " + question.copy.folder() + ", and this is asked "
                        + "again when the project is opened.";
            }
            question.copy.discard();
            ReleaseSnapshot.unmark(question.mark);
            return "Put back as " + (question.files.size() == 1 ? "it was" : "they were")
                    + " before the release: " + Counted.of(question.files.size(), "file", "files")
                    + ".";
        }
        if (answer == Answer.KEEP) {
            if (question.copy != null) {
                question.copy.discard();
            }
            ReleaseSnapshot.unmark(question.mark);
            return question.files.isEmpty() || question.copy == null ? null
                    : "Kept as the release's run left " + (question.files.size() == 1 ? "it"
                            : "them") + ": " + Counted.of(question.files.size(), "file", "files")
                            + ".";
        }
        return null;
    }

    // ---------------------------------------------------------------------------- in Protégé

    @Override
    public void handleChange(OWLModelManagerChangeEvent event) {
        if (event.isType(EventType.ONTOLOGY_LOADED)) {
            javax.swing.SwingUtilities.invokeLater(this::lookNow);
        }
    }

    /**
     * Runs {@code show} once {@code over} is showing with a size: now, or at the first shown or
     * resized event that finds it so - once (L1, 1.160.0). Under Xvfb the question opened at
     * the screen's corner while Protégé's window was elsewhere, asked - the tester guessed -
     * while the window was still being laid out after the project opened.
     */
    static void whenItHasASize(final Component over, final Runnable show) {
        if (hasASize(over)) {
            show.run();
            return;
        }
        over.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentShown(ComponentEvent event) {
                ifItHasOne();
            }

            @Override
            public void componentResized(ComponentEvent event) {
                ifItHasOne();
            }

            private void ifItHasOne() {
                if (hasASize(over)) {
                    over.removeComponentListener(this);
                    show.run();
                }
            }
        });
    }

    private static boolean hasASize(Component over) {
        return over.isShowing() && over.getWidth() > 0 && over.getHeight() > 0;
    }

    /** The window {@code part} is in; {@code part} itself while it is in none. */
    private static Component windowOf(Component part) {
        java.awt.Window window = javax.swing.SwingUtilities.getWindowAncestor(part);
        return window != null ? window : part;
    }

    /**
     * The question in a dialog centred over {@code over} and kept inside its screen (L1,
     * 1.160.0), starting on its last button: the button chosen, or -1 when it was closed.
     */
    private static int chosenIn(Component over, Question question) {
        Object[] labels = question.labels().toArray();
        Object later = labels[labels.length - 1];
        JOptionPane pane = new JOptionPane(ReleaseAction.wrapped(question.text()),
                JOptionPane.WARNING_MESSAGE, JOptionPane.DEFAULT_OPTION, null, labels, later);
        pane.setInitialValue(later);
        pane.setComponentOrientation(over.getComponentOrientation());
        JDialog dialog = pane.createDialog(over, TITLE);
        pane.selectInitialValue();
        dialog.setLocation(Windows.centredOver(new Rectangle(over.getLocationOnScreen(),
                over.getSize()), dialog.getSize(), Windows.usableScreenOf(over)));
        dialog.setVisible(true);
        dialog.dispose();
        Object value = pane.getValue();
        for (int at = 0; at < labels.length; at++) {
            if (labels[at].equals(value)) {
                return at;
            }
        }
        return -1;
    }

    /** On the event thread: the opened ontology's file, looked at off it - git may be asked. */
    private void lookNow() {
        if (asking) {
            return;
        }
        try {
            OWLModelManager models = kit.getModelManager();
            final OWLOntology active = models.getActiveOntology();
            IRI document = active == null ? null
                    : models.getOWLOntologyManager().getOntologyDocumentIRI(active);
            final File file = document == null || !"file".equalsIgnoreCase(document.getScheme())
                    ? null : new File(URI.create(document.toString()));
            if (file == null) {
                return;
            }
            asking = true;
            Thread looking = new Thread(() -> {
                Question question = null;
                try {
                    question = decide(file, ProcessRunner.real());
                } catch (Throwable notLooked) {
                    LOGGER.warn("OntoBoard could not look for a release that did not finish",
                            notLooked);
                }
                final Question found = question;
                javax.swing.SwingUtilities.invokeLater(() -> ask(found, active));
            }, "OntoBoard: a release that did not finish");
            looking.setDaemon(true);
            looking.start();
        } catch (Throwable notLooked) {
            asking = false;
            LOGGER.warn("OntoBoard could not look for a release that did not finish", notLooked);
        }
    }

    /**
     * On the event thread: asks once Protégé's window is showing with a size, over it (L1,
     * 1.160.0). One question at a time still: none is looked for while this one waits.
     */
    private void ask(final Question question, final OWLOntology openedAt) {
        if (question == null || laterAt.get(question.mark()) == openedAt) {
            asking = false;
            return;
        }
        try {
            final Component over = windowOf(kit.getWorkspace());
            whenItHasASize(over, () -> askNow(question, openedAt, over));
        } catch (Throwable notAsked) {
            asking = false;
            LOGGER.warn("OntoBoard could not ask about a release that did not finish", notAsked);
        }
    }

    /**
     * On the event thread: asks, starting on Later - Put them back writes files - and does what
     * the answer says. What Protégé has open from a file put back is read again.
     */
    private void askNow(Question question, OWLOntology openedAt, Component over) {
        boolean handedOn = false;
        try {
            LOGGER.info("OntoBoard: {}", question.text());
            int chosen = chosenIn(over, question);
            Answer answer = chosen < 0 ? Answer.LATER : question.answers().get(chosen);
            if (answer == Answer.LATER) {
                laterAt.put(question.mark(), openedAt);
                return;
            }
            if (answer == Answer.STOP) {
                // Asking goes on: the container stopped, the files are asked about.
                stopThenAskAgain(question, openedAt);
                handedOn = true;
                return;
            }
            String said = answer(question, answer);
            if (answer == Answer.PUT_BACK && !question.mark().exists()) {
                WhatARunWrote.Done done = OntoBoardAction.readsAgain(kit.getModelManager())
                        .readAgain(question.changed);
                for (String notRead : done.notRead()) {
                    said += " " + notRead;
                }
            }
            if (said != null) {
                LOGGER.info("OntoBoard: {}", said);
                javax.swing.JOptionPane.showMessageDialog(kit.getWorkspace(),
                        ReleaseAction.wrapped(said), TITLE,
                        javax.swing.JOptionPane.INFORMATION_MESSAGE);
            }
        } catch (Throwable notAsked) {
            LOGGER.warn("OntoBoard could not ask about a release that did not finish", notAsked);
        } finally {
            if (!handedOn) {
                asking = false;
            }
        }
    }

    /**
     * Off the event thread, as the runtime may take its time: the release's container stopped,
     * then the question asked again - of the files now, or of the container, if it still runs.
     */
    private void stopThenAskAgain(final Question question, final OWLOntology openedAt) {
        Thread stopping = new Thread(() -> {
            String said = null;
            Question next = null;
            try {
                said = answer(question, Answer.STOP);
                next = question.mark().isFile() ? questionFor(question.mark(), question.runner)
                        : null;
            } catch (Throwable notStopped) {
                LOGGER.warn("OntoBoard could not stop a release's container", notStopped);
            }
            final String stoppedSaid = said;
            final Question asked = next;
            javax.swing.SwingUtilities.invokeLater(() -> {
                if (stoppedSaid != null) {
                    LOGGER.info("OntoBoard: {}", stoppedSaid);
                    javax.swing.JOptionPane.showMessageDialog(kit.getWorkspace(),
                            ReleaseAction.wrapped(stoppedSaid), TITLE,
                            javax.swing.JOptionPane.WARNING_MESSAGE);
                }
                ask(asked, openedAt);
            });
        }, "OntoBoard: stopping a release's container");
        stopping.setDaemon(true);
        stopping.start();
    }
}

package de.fizkarlsruhe.ise.ontoboard.odk;

import de.fizkarlsruhe.ise.ontoboard.ImportLinksOnOpen;
import de.fizkarlsruhe.ise.ontoboard.git.PullRequest;
import de.fizkarlsruhe.ise.ontoboard.menu.BackgroundRun;
import de.fizkarlsruhe.ise.ontoboard.proc.ProcessRunner;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * gh, as ODK's {@code public_release} calls it, through the GitHub CLI on this machine (E7,
 * 1.156.0; design note N18): {@code gh release create v<version> --title "<version> Release"
 * --draft <the release's files> --generate-notes}, a draft release of the version on GitHub with
 * the release's files, its notes written by GitHub from what was merged since the last one.
 *
 * <p>OntoBoard holds no GitHub token: it runs the GitHub CLI the person has signed in, as
 * <i>Pull request...</i> does ({@link PullRequest}). Without it, or signed out, the line is
 * refused before anything of the target runs, saying which. Before the release is made the person
 * is asked, naming the repository, the tag and the files: it is an action on GitHub, which nothing
 * else a build does is. Of the GitHub CLI, only {@code release create} is run, with ODK's options;
 * anything else is named and refused.
 */
final class OdkGh implements RecipeShell.Tool {

    /** Asks the person before a release is created on GitHub; true to create it. */
    interface Asker {
        boolean createRelease(String question);

        /** Whether anybody can be asked: not when Protégé runs without a screen. */
        default boolean canAsk() {
            return true;
        }
    }

    /**
     * Asks in a dialog in front of Protégé, from the run's own thread, as one of the run's open
     * questions: its progress window does not come up over it. Nobody to ask is No.
     */
    static final Asker IN_A_DIALOG = new Asker() {
        @Override
        public boolean canAsk() {
            return !java.awt.GraphicsEnvironment.isHeadless();
        }

        @Override
        public boolean createRelease(final String question) {
            if (java.awt.GraphicsEnvironment.isHeadless()) {
                return false;
            }
            final boolean[] yes = new boolean[1];
            Runnable ask = new Runnable() {
                @Override
                public void run() {
                    Object[] options = {"Create the release", "Cancel"};
                    java.awt.Window front = java.awt.KeyboardFocusManager
                            .getCurrentKeyboardFocusManager().getActiveWindow();
                    yes[0] = javax.swing.JOptionPane.showOptionDialog(front,
                            ImportLinksOnOpen.wrapped(question), "Release on GitHub",
                            javax.swing.JOptionPane.OK_CANCEL_OPTION,
                            javax.swing.JOptionPane.QUESTION_MESSAGE, null, options, options[1])
                            == 0;
                }
            };
            AtomicInteger asking = BackgroundRun.asking();
            if (asking != null) {
                asking.incrementAndGet();
            }
            try {
                if (javax.swing.SwingUtilities.isEventDispatchThread()) {
                    ask.run();
                } else {
                    javax.swing.SwingUtilities.invokeAndWait(ask);
                }
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return false;
            } catch (java.lang.reflect.InvocationTargetException failed) {
                return false;
            } finally {
                if (asking != null) {
                    asking.decrementAndGet();
                }
            }
            return yes[0];
        }
    };

    /** How long an upload of a release's files may take. */
    private static final long RELEASE_MINUTES = 30;

    private final ProcessRunner.Runner runner;
    private final Asker asker;
    /** Why gh cannot make a release here, once asked; null when it can. */
    private String unavailable;
    private boolean checked;

    /**
     * @param runner how the GitHub CLI is run: {@link ProcessRunner#real()}, or a stand-in
     * @param asker who is asked before a release is made: {@link #IN_A_DIALOG}, or a stand-in
     */
    OdkGh(ProcessRunner.Runner runner, Asker asker) {
        this.runner = runner;
        this.asker = asker;
    }

    /** What a line asks: the tag, the title, and the files. */
    private static final class Asked {
        String tag;
        String title;
        boolean draft;
        boolean notes;
        final List<String> files = new ArrayList<String>();
    }

    @Override
    public String whyNot(List<String> arguments) {
        try {
            read(arguments);
        } catch (IllegalArgumentException notRead) {
            return notRead.getMessage();
        }
        return whyUnavailable();
    }

    /** The line's words; IllegalArgumentException with the reason for one that is not run. */
    private static Asked read(List<String> arguments) {
        String line = "'gh " + String.join(" ", arguments) + "'";
        if (arguments.size() < 2 || !arguments.get(0).equals("release")
                || !arguments.get(1).equals("create")) {
            throw new IllegalArgumentException(line + " is not run here: of the GitHub CLI, "
                    + "OntoBoard's own engine runs 'gh release create', as ODK's public_release "
                    + "does, and nothing else");
        }
        Asked asked = new Asked();
        for (int at = 2; at < arguments.size(); at++) {
            String word = arguments.get(at);
            if (word.equals("--title") || word.equals("-t")) {
                if (at + 1 >= arguments.size()) {
                    throw new IllegalArgumentException(line + " gives '" + word + "' nothing");
                }
                asked.title = arguments.get(++at);
            } else if (word.startsWith("--title=")) {
                asked.title = word.substring("--title=".length());
            } else if (word.equals("--draft") || word.equals("-d")) {
                asked.draft = true;
            } else if (word.equals("--generate-notes")) {
                asked.notes = true;
            } else if (word.startsWith("-")) {
                throw new IllegalArgumentException(line + " is not run here: of gh release "
                        + "create's options, OntoBoard's own engine passes the ones ODK's "
                        + "public_release gives (--title, --draft, --generate-notes), and '"
                        + word + "' is not among them");
            } else if (asked.tag == null) {
                asked.tag = word;
            } else {
                asked.files.add(word);
            }
        }
        if (asked.tag == null) {
            throw new IllegalArgumentException(line + " names no tag to release");
        }
        return asked;
    }

    /** Why gh cannot make a release here - not installed, or signed out - or null. Asked once. */
    private String whyUnavailable() {
        if (checked) {
            return unavailable;
        }
        checked = true;
        ProcessRunner.Outcome said;
        try {
            said = runner.run(null, PullRequest.authCommand(), 1, ignored -> { });
        } catch (IOException cannotStart) {
            said = new ProcessRunner.Outcome(-1, Collections.singletonList(
                    "Cannot run program \"gh\": " + cannotStart.getMessage()), false);
        }
        if (PullRequest.isGhMissing(said.getExitCode(), said.getOutput())) {
            unavailable = "'gh release create' needs the GitHub CLI (gh), and it is not on this "
                    + "machine's PATH. OntoBoard runs it rather than holding a GitHub token of "
                    + "its own: install it from cli.github.com and run 'gh auth login' once.";
        } else if (PullRequest.whyUnavailable(said.getExitCode(), said.getOutput()) != null) {
            unavailable = "'gh release create' needs the GitHub CLI signed in, and it is not: "
                    + "run 'gh auth login' in a terminal once. OntoBoard holds no GitHub token "
                    + "of its own.";
        }
        return unavailable;
    }

    @Override
    public int run(final RecipeShell.Call call) throws IOException {
        Asked asked = read(call.arguments());
        String why = whyUnavailable();
        if (why != null) {
            call.complain(why);
            return 1;
        }
        // The repository gh makes it in: the one this folder is a clone of.
        ProcessRunner.Outcome repository = runner.run(call.folder(), Arrays.asList(
                PullRequest.GH, "repo", "view", "--json", "nameWithOwner", "--jq",
                ".nameWithOwner"), 2, ignored -> { });
        String name = repository.isSuccess() ? repository.lastMeaningfulLine() : null;
        if (name == null || name.trim().isEmpty()) {
            call.complain("gh: no release was created: the GitHub CLI finds no GitHub "
                    + "repository for this project's folder"
                    + (repository.getOutput().isEmpty() ? "."
                            : " (" + repository.lastMeaningfulLine() + ")."));
            return 1;
        }
        if (!asker.canAsk()) {
            call.complain("gh: the release " + asked.tag + " was not created on GitHub: there "
                    + "was nobody to ask, as Protégé runs without a screen.");
            return 1;
        }
        if (!asker.createRelease(question(name.trim(), asked, call.folder()))) {
            call.complain("gh: the release " + asked.tag + " was not created on GitHub: you "
                    + "chose not to.");
            return 1;
        }
        List<String> command = new ArrayList<String>();
        command.add(PullRequest.GH);
        command.addAll(call.arguments());
        ProcessRunner.Outcome made = runner.run(call.folder(), command, RELEASE_MINUTES,
                call::say);
        return made.getExitCode() < 0 ? 1 : made.getExitCode();
    }

    /**
     * The question before a release is made on GitHub: the repository, the tag, the files - each
     * as {@link #shown} names it - and whether everybody sees the release at once.
     */
    static String question(String repository, String tag, String title, boolean draft,
            boolean notes, List<String> files) {
        StringBuilder text = new StringBuilder("Create the release " + tag
                + (title == null ? "" : " (\"" + title + "\")") + " on GitHub, in the repository "
                + repository + ", with " + (files.size() == 1 ? "1 file" : files.size()
                        + " files") + "?\n");
        for (String file : files) {
            text.append("\n    ").append(file);
        }
        text.append("\n\nThe GitHub CLI you have signed in makes it, as ODK's public_release "
                + "does");
        // The 1.156.0 review: without --draft the question did not say the release is public.
        text.append(draft ? ", as a draft: nobody sees it until it is published on GitHub"
                : ", published at once: everybody sees it");
        if (notes) {
            text.append(". GitHub writes its notes from what was merged since the last release");
        }
        return text.append('.').toString();
    }

    private static String question(String repository, Asked asked, File folder) {
        List<String> shown = new ArrayList<String>();
        File project = projectOf(folder);
        for (String file : asked.files) {
            shown.add(shown(file, folder, project));
        }
        return question(repository, asked.tag, asked.title, asked.draft, asked.notes, shown);
    }

    /**
     * A file the release takes, as the question names it: from the project's top, or by its
     * whole path, as outside the project, when it is not in it (the 1.156.0 review: a file's last
     * name alone made a file from elsewhere look like one of the project's releases).
     */
    static String shown(String file, File folder, File project) {
        File given = new File(file);
        File at = given.isAbsolute() || file.startsWith("/") ? given : new File(folder, file);
        File whole;
        try {
            whole = at.getCanonicalFile();
        } catch (IOException unresolved) {
            whole = at.getAbsoluteFile();
        }
        java.nio.file.Path top = project.toPath();
        java.nio.file.Path path = whole.toPath();
        return path.startsWith(top) ? top.relativize(path).toString().replace('\\', '/')
                : whole.getPath() + " (outside the project)";
    }

    /**
     * The project a folder of it belongs to: the nearest folder holding {@code .git}, the clone
     * gh releases from; else the one above {@code src/ontology}; else the folder itself.
     */
    static File projectOf(File folder) {
        File start;
        try {
            start = folder.getCanonicalFile();
        } catch (IOException unresolved) {
            start = folder.getAbsoluteFile();
        }
        for (File at = start; at != null; at = at.getParentFile()) {
            if (new File(at, ".git").exists()) {
                return at;
            }
        }
        File src = start.getParentFile();
        if ("ontology".equals(start.getName()) && src != null && "src".equals(src.getName())
                && src.getParentFile() != null) {
            return src.getParentFile();
        }
        return start;
    }
}

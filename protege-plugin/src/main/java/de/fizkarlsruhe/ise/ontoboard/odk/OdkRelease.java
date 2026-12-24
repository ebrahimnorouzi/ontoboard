package de.fizkarlsruhe.ise.ontoboard.odk;

import de.fizkarlsruhe.ise.ontoboard.git.GitRepo;
import de.fizkarlsruhe.ise.ontoboard.proc.ProcessRunner;
import de.fizkarlsruhe.ise.ontoboard.robot.OntologySource;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.EntityType;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLOntology;

/**
 * A release of an ODK project, from the version chosen to the tag.
 *
 * <p>ODK builds it: {@code make prepare_release} in ODK's container, or the project's own
 * {@code release.sh} there when it has one. Around that, this does what a maintainer does by
 * hand: refuses a version that has been released; asks the Makefile which files the release is
 * made of; holds the new release against the previous one and stops when a published term is
 * gone; keeps a copy under {@code releases/<version>/} for a project OntoBoard made; and
 * commits and tags, after the git commands have been shown and agreed to. Nothing is pushed.
 *
 * <p>No Swing and no Protégé here. ODK is reached through {@link Odk} and git through a
 * {@link ProcessRunner.Runner}, so a test can stand in for both.
 */
public final class OdkRelease {

    /** The label of the choice that stops a release which drops a published term. */
    public static final String REFUSE_LABEL = "Refuse to release when a published term is gone";

    /** The box that lets a release that cannot be compared with the last one go on (F6). */
    public static final String UNCOMPARED_LABEL =
            "Release even when it cannot be compared with the last release";

    /** The box that fetches the imports again first; a stop names it (D7, 1.156.0). */
    public static final String REFRESH_LABEL = "Refresh the imports first";

    /** A full release prints tens of thousands of lines; the transcript keeps this many. */
    static final int MAX_LINES = 4000;

    /** How many earlier releases are asked for their file before giving up on comparing. */
    private static final int RELEASES_TRIED = 5;

    /** How much of a released file is read for its header. */
    private static final int HEAD_BYTES = 256 * 1024;

    private OdkRelease() {
    }

    // ------------------------------------------------------------------ the project

    /** What an ODK project says of itself, read from its Makefile. */
    public static final class Facts {
        private static final Pattern ASSIGNMENT = Pattern.compile(
                "(?m)^([A-Za-z_][A-Za-z0-9_]*)[ \\t]*([:?]?)=[ \\t]*(.*?)[ \\t]*\\r?$");
        private static final Pattern REFERENCE =
                Pattern.compile("\\$[({]([A-Za-z_][A-Za-z0-9_]*)[)}]");

        private final File root;
        private final File ontology;
        private final String id;
        private final String ontbase;

        private Facts(File root, File ontology, String id, String ontbase) {
            this.root = root;
            this.ontology = ontology;
            this.id = id;
            this.ontbase = ontbase;
        }

        /**
         * @param editFile the project's edit file, {@code <project>/src/ontology/<id>-edit.owl}
         * @throws IllegalStateException when that is not in an ODK project, with the reason
         */
        public static Facts of(File editFile) {
            File ontology = editFile == null ? null : editFile.getAbsoluteFile().getParentFile();
            File src = ontology == null ? null : ontology.getParentFile();
            File root = src == null ? null : src.getParentFile();
            if (root == null || !"ontology".equalsIgnoreCase(ontology.getName())
                    || !"src".equalsIgnoreCase(src.getName())) {
                throw new IllegalStateException("This is not an ODK project: an ODK project "
                        + "keeps its edit file in <project>/src/ontology, and this one is in "
                        + (ontology == null ? "no folder" : ontology.getAbsolutePath()) + ".");
            }
            File makefile = new File(ontology, "Makefile");
            if (!makefile.isFile()) {
                throw new IllegalStateException("This is not an ODK project: there is no "
                        + "Makefile in " + ontology.getAbsolutePath() + ".");
            }
            Map<String, String> variables = new LinkedHashMap<String, String>();
            try {
                Matcher line = ASSIGNMENT.matcher(new String(
                        Files.readAllBytes(makefile.toPath()), StandardCharsets.UTF_8));
                while (line.find()) {
                    if (!variables.containsKey(line.group(1))) {
                        variables.put(line.group(1), line.group(3));
                    }
                }
            } catch (IOException unreadable) {
                throw new IllegalStateException(makefile.getAbsolutePath() + " could not be "
                        + "read: " + unreadable.getMessage(), unreadable);
            }
            String id = expanded("ONT", variables, 0);
            if (id == null || !id.matches("[A-Za-z0-9][A-Za-z0-9_.-]*")) {
                throw new IllegalStateException("The Makefile in " + ontology.getAbsolutePath()
                        + " does not name its ontology (a line ONT= ...), so it is not one ODK "
                        + "wrote.");
            }
            // make keeps a variable's last value, and ODK's Makefile reads the project's own
            // last: what that file sets is what make uses. A base read from ODK's Makefile
            // alone put a version IRI of another shape than ODK's under the wrong address
            // (review of 1.153.0). "?=" gives a value only to what has none.
            File own = new File(ontology, id + ".Makefile");
            if (own.isFile()) {
                try {
                    Matcher line = ASSIGNMENT.matcher(new String(
                            Files.readAllBytes(own.toPath()), StandardCharsets.UTF_8));
                    while (line.find()) {
                        if (!"?".equals(line.group(2))
                                || !variables.containsKey(line.group(1))) {
                            variables.put(line.group(1), line.group(3));
                        }
                    }
                } catch (IOException unreadable) {
                    // What ODK's Makefile says stands.
                }
            }
            String ontbase = expanded("ONTBASE", variables, 0);
            return new Facts(root, ontology, id,
                    ontbase != null && ontbase.matches("https?://\\S+") ? ontbase : null);
        }

        /** A variable's value with the variables it names filled in, or null when unknown. */
        private static String expanded(String name, Map<String, String> variables, int depth) {
            String value = variables.get(name);
            if (value == null || depth > 8) {
                return null;
            }
            Matcher reference = REFERENCE.matcher(value);
            StringBuffer filled = new StringBuffer();
            while (reference.find()) {
                String inner = expanded(reference.group(1), variables, depth + 1);
                if (inner == null) {
                    return null;
                }
                reference.appendReplacement(filled, Matcher.quoteReplacement(inner));
            }
            reference.appendTail(filled);
            return filled.toString();
        }

        /** The repository's top: where ODK puts the release files. */
        public File root() {
            return root;
        }

        /** {@code src/ontology}: where the Makefile is, and where make runs. */
        public File ontology() {
            return ontology;
        }

        /** {@code ONT}: the ontology's id, which its files are named after. */
        public String id() {
            return id;
        }

        /** {@code ONTBASE}: what its version IRIs start with; null when not said plainly. */
        public String ontbase() {
            return ontbase;
        }
    }

    // ------------------------------------------------------------------ what is asked

    /** A release, as the person chose it. */
    public static final class Request {
        private final File editFile;
        private final String version;
        private final VersionIriShape shape;
        private final boolean refreshImports;
        private final boolean refuseRemovedTerms;
        private final boolean releaseUncompared;
        private final boolean commitNewFiles;
        private final List<String> newFiles;
        private final String reasoner;
        private final long limitMillis;

        /**
         * A release that stops where it cannot be compared with the last release.
         *
         * @param shape              the version IRI's shape; null for ODK's. A project released
         *                           by a script of its own has the shape its script writes
         * @param refreshImports     false to build from the imports as they are, which needs
         *                           no network: {@code prepare_release_fast}
         * @param refuseRemovedTerms stop before anything is copied or committed when a term the
         *                           previous release published is gone
         */
        public Request(File editFile, String version, VersionIriShape shape,
                boolean refreshImports, boolean refuseRemovedTerms) {
            this(editFile, version, shape, refreshImports, refuseRemovedTerms, false);
        }

        /**
         * @param releaseUncompared go on, with a warning, where the last release cannot be read
         *                          to compare this one with ({@link #UNCOMPARED_LABEL}); false
         *                          stops there (F6)
         */
        public Request(File editFile, String version, VersionIriShape shape,
                boolean refreshImports, boolean refuseRemovedTerms, boolean releaseUncompared) {
            this(editFile, version, shape, refreshImports, refuseRemovedTerms,
                    releaseUncompared, false);
        }

        /**
         * @param commitNewFiles commit the project's new files first, in a commit of their
         *                       own, so that the release's tag holds them
         *                       ({@link ReleaseRun#newFilesOfTheProject}); false leaves them out
         *                       of the release's commit, as 1.153.0 did
         */
        public Request(File editFile, String version, VersionIriShape shape,
                boolean refreshImports, boolean refuseRemovedTerms, boolean releaseUncompared,
                boolean commitNewFiles) {
            this(editFile, version, shape, refreshImports, refuseRemovedTerms, releaseUncompared,
                    commitNewFiles, null);
        }

        /**
         * @param newFiles the new files the form's box named, from git's status before the
         *                 build: only those are committed first (the 1.154.0 review's M1); null
         *                 for the project's new files as git lists them after the build
         */
        public Request(File editFile, String version, VersionIriShape shape,
                boolean refreshImports, boolean refuseRemovedTerms, boolean releaseUncompared,
                boolean commitNewFiles, List<String> newFiles) {
            this.editFile = editFile;
            this.version = version == null ? "" : version.trim();
            this.shape = shape == null ? VersionIriShape.of(VersionIriShape.Kind.ODK) : shape;
            this.refreshImports = refreshImports;
            this.refuseRemovedTerms = refuseRemovedTerms;
            this.releaseUncompared = releaseUncompared;
            this.commitNewFiles = commitNewFiles;
            this.newFiles = newFiles == null ? null
                    : Collections.unmodifiableList(new ArrayList<String>(newFiles));
            this.reasoner = null;
            this.limitMillis = ReleaseVerdict.DEFAULT_LIMIT_MILLIS;
        }

        private Request(Request from, String reasoner, long limitMillis) {
            this.editFile = from.editFile;
            this.version = from.version;
            this.shape = from.shape;
            this.refreshImports = from.refreshImports;
            this.refuseRemovedTerms = from.refuseRemovedTerms;
            this.releaseUncompared = from.releaseUncompared;
            this.commitNewFiles = from.commitNewFiles;
            this.newFiles = from.newFiles;
            this.reasoner = reasoner == null || reasoner.trim().isEmpty() ? null : reasoner.trim();
            this.limitMillis = limitMillis;
        }

        /**
         * The same release, with the reasoner the person chose (1.155.0): it is asked before
         * anything is built, and ODK reasons with it ({@code REASONER=}).
         *
         * @param limitMillis how long the check may take before the person is asked
         */
        public Request withReasoner(String reasoner, long limitMillis) {
            return new Request(this, reasoner, limitMillis);
        }

        /** The reasoner the person chose, or null where none was named (the project's own). */
        public String reasoner() {
            return reasoner;
        }

        public long limitMillis() {
            return limitMillis;
        }

        public File editFile() {
            return editFile;
        }

        public String version() {
            return version;
        }

        public VersionIriShape shape() {
            return shape;
        }

        public boolean refreshesImports() {
            return refreshImports;
        }

        public boolean refusesRemovedTerms() {
            return refuseRemovedTerms;
        }

        /** Whether it goes on where it cannot be compared with the last release. */
        public boolean releasesUncompared() {
            return releaseUncompared;
        }

        /** Whether the project's new files are committed first, in a commit of their own. */
        public boolean commitsNewFilesFirst() {
            return commitNewFiles;
        }

        /** The new files the form's box named; null where none were named. */
        public List<String> newFiles() {
            return newFiles;
        }
    }

    /** ODK: something that runs a command in the project's {@code src/ontology}. */
    public interface Odk {
        /**
         * @param inContainer      the command as ODK's container sees it: {@code make ...}
         * @param passThroughRunSh for the project's own script, whose {@code sh run.sh make
         *                         ...} lines have to run make where they stand
         */
        ProcessRunner.Outcome run(List<String> inContainer, boolean passThroughRunSh)
                throws IOException;

        /** The same command as a line for the transcript, ready to paste into a terminal. */
        String shown(List<String> inContainer, boolean passThroughRunSh);

        /**
         * Whether the project's Makefile is run as it is - by make, in ODK's container or with
         * ODK's tools - rather than by OntoBoard's engine, which runs only ODK's own (F5).
         */
        default boolean runsTheMakefileAsItIs() {
            return true;
        }

        /**
         * Whether a project's own script is run by a shell - in ODK's container - which reads a
         * carriage return as part of a word, and so is given {@link ReleaseRun.Script#shellWords};
         * OntoBoard's engine reads the script itself and does not (1.155.0).
         */
        default boolean runsScriptsInAShell() {
            return true;
        }

        /** What builds the release, with its versions, as the release's record says it. */
        default String describe() {
            return "ODK";
        }

        /**
         * The program that runs ODK's container - docker, podman, or the path to one - or null
         * where no container runs (1.160.0, S2): the release names its container, and its mark
         * says the name and this program.
         */
        default String runtime() {
            return null;
        }

        /**
         * As {@link #run(List, boolean)}, with the container given that name: a stop, a quit,
         * the release's mark and the next open's question know it by the name. Where no
         * container runs, the name is not used.
         */
        default ProcessRunner.Outcome run(List<String> inContainer, boolean passThroughRunSh,
                String container) throws IOException {
            return run(inContainer, passThroughRunSh);
        }
    }

    /** The person, asked before git records anything. */
    public interface Asks {
        /** Whether to run these commands. They are shown first; that is what this is for. */
        boolean commit(ReleaseRun.Staging staging);

        /**
         * Whether the person has stopped waiting for the release. Asked once ODK has built
         * it, before OntoBoard writes anything of its own: a release that went on to copy
         * its files to releases/ after it was stopped left a folder nobody was told of,
         * for which the version was refused as released the next time (review of 1.153.0).
         */
        default boolean stopped() {
            return false;
        }

        /**
         * Whether to release although the reasoner did not finish within the limit, so that
         * nobody knows whether the ontology is consistent (1.155.0). Not asked for a finding: an
         * inconsistent ontology or a class with no members is never released (D1).
         */
        default boolean goOnWithoutVerdict(ReleaseVerdict verdict) {
            return false;
        }

        /**
         * Whether to put back the files the release's run changed, now that it has stopped (D6,
         * 1.156.0): asked once, with every file named, before the stop is reported. No keeps them
         * as the run left them.
         *
         * @param changed the files that differ from the copy kept before the run, sorted
         * @param why     why the release stopped, as the result will say it
         */
        default boolean putBack(List<File> changed, String why) {
            return false;
        }
    }

    /**
     * ODK's own tools installed on this machine - ODK Core's native environment, on Linux and
     * macOS: the same commands, run in a shell after the environment's activation script, as
     * Build runs a target there.
     *
     * <p>Each word is quoted for that shell. A version IRI's pattern reaches make with make's
     * {@code $@} in it, which a shell would otherwise take for its own.
     *
     * @param activationScript the environment's {@code activate-odk-environment.sh}
     */
    public static Odk inNativeEnvironment(final File activationScript,
            final File ontologyDirectory, final ProcessRunner.Runner runner,
            final ProcessRunner.Sink sink) {
        return new Odk() {
            @Override
            public ProcessRunner.Outcome run(List<String> command, boolean passThroughRunSh)
                    throws IOException {
                StringBuilder line = new StringBuilder();
                for (String word : command) {
                    line.append(line.length() == 0 ? "" : " ").append(Toolchain.quote(word));
                }
                return runner.run(ontologyDirectory, Toolchain.nativeCommandFor(activationScript,
                        line.toString()), MakeRun.TIMEOUT_MINUTES, sink);
            }

            @Override
            public String shown(List<String> command, boolean passThroughRunSh) {
                return ReleaseRun.shown(command) + "   (in the native ODK environment)";
            }

            @Override
            public String describe() {
                return "ODK's own tools installed on this machine (" + activationScript
                        + ")";
            }
        };
    }

    /** ODK's container on this machine. */
    public static Odk inContainer(final String runtime, final String image,
            final OdkContainer.Host host, final File ontologyDirectory,
            final ProcessRunner.Runner runner, final ProcessRunner.Sink sink) {
        return new Odk() {
            @Override
            public ProcessRunner.Outcome run(List<String> inContainer, boolean passThroughRunSh)
                    throws IOException {
                return runner.run(ontologyDirectory, command(inContainer, passThroughRunSh),
                        MakeRun.TIMEOUT_MINUTES, sink);
            }

            @Override
            public String shown(List<String> inContainer, boolean passThroughRunSh) {
                return ReleaseRun.shown(command(inContainer, passThroughRunSh));
            }

            @Override
            public String describe() {
                return "ODK's container, " + image + " (" + runtime + ")";
            }

            @Override
            public String runtime() {
                return runtime.trim();
            }

            @Override
            public ProcessRunner.Outcome run(List<String> inContainer, boolean passThroughRunSh,
                    String container) throws IOException {
                List<String> named = new ArrayList<String>(command(inContainer,
                        passThroughRunSh));
                // After "run": the name is the runtime's, before the image and its command.
                named.add(2, "--name");
                named.add(3, container);
                return runner.run(ontologyDirectory, named, MakeRun.TIMEOUT_MINUTES, sink);
            }

            private List<String> command(List<String> inContainer, boolean passThroughRunSh) {
                List<String> command = MakeRun.containerCommandFor(runtime, ontologyDirectory,
                        image, host, inContainer);
                return passThroughRunSh ? OdkContainer.withPassThroughRunSh(command,
                        OdkContainer.passThroughStub()) : command;
            }
        };
    }

    /**
     * OntoBoard itself in ODK's place, for a machine where ODK's container does not run:
     * make's targets are run by OntoBoard's own engine ({@link OdkEngine}) - ODK's Makefile
     * read and run as make runs it, ROBOT inside this JVM, no container, no make, no shell.
     *
     * <p>What is no target of make is not run this way: a project's own release script is a
     * shell script, and what it does between its calls of make is the shell's to do.
     *
     * @param stopped asked before each line of a recipe: whether the person has stopped the
     *                run; may be null
     */
    public static Odk byOntoBoardItself(final File editFile,
            final java.util.function.BooleanSupplier stopped) {
        return new Odk() {
            /**
             * Whether how the Makefile differs from ODK's has been said in this route's run: a
             * release calls make several times - clean, the build, its files, or a script's own
             * calls - and the person reads it once, before the first (1.155.0).
             */
            private boolean noticeSaid;

            @Override
            public ProcessRunner.Outcome run(List<String> command, boolean passThroughRunSh) {
                if (command.size() == 2 && command.get(0).equals("sh")
                        && !command.get(1).equals("run.sh")) {
                    // A project's own release script (1.155.0): read and run by OntoBoard
                    // itself, each call of make on this engine, each line said as it starts.
                    return script(command.get(1));
                }
                if (command.isEmpty() || !command.get(0).equals("make")) {
                    return refused("'" + String.join(" ", command) + "' is no target of make, "
                            + "and no script of the project's own. OntoBoard itself runs ODK's "
                            + "Makefile and the project's release script.");
                }
                MakeLine line = MakeLine.read(command.subList(1, command.size()));
                if (line.refusal() != null) {
                    return refused(line.refusal());
                }
                String goal = line.goal();
                Map<String, String> variables = line.variables();
                OdkEngine.Outcome outcome = OdkEngine.run(editFile, goal, variables, stopped);
                List<String> said = new ArrayList<String>(outcome.getTranscript());
                if (!said.isEmpty()) {
                    String notice = FallbackEligibility.of(editFile, goal, variables).notice();
                    if (notice != null && said.get(0).equals(notice)) {
                        if (noticeSaid) {
                            said.remove(0);
                        }
                        noticeSaid = true;
                    }
                }
                if (!outcome.isOk()) {
                    said.add(outcome.getFailure());
                }
                // A run the person stopped is one that was ended, as a process is: who
                // reads the outcome then says so, and not that make failed.
                return new ProcessRunner.Outcome(outcome.isOk() ? 0 : 2, said, false,
                        outcome.wasStopped());
            }

            @Override
            public String shown(List<String> command, boolean passThroughRunSh) {
                return ReleaseRun.shown(command) + "   (run by OntoBoard itself, inside Protege)";
            }

            @Override
            public String describe() {
                String robot = robotVersion();
                return "OntoBoard's own engine (ODK " + de.fizkarlsruhe.ise.ontoboard.odk.seed
                        .OdkPin.VERSION + "'s Makefile, ROBOT" + (robot == null ? "" : " " + robot)
                        + ", inside Protégé)";
            }

            @Override
            public boolean runsTheMakefileAsItIs() {
                // The engine says itself, first in its transcript, how a Makefile differs from
                // ODK's (1.155.0): the note for make's own routes is not said again.
                return false;
            }

            @Override
            public boolean runsScriptsInAShell() {
                return false;
            }

            /** The project's own release script, read and run by OntoBoard itself. */
            private ProcessRunner.Outcome script(String name) {
                File ontology = editFile.getAbsoluteFile().getParentFile();
                File file = new File(ontology, name);
                String text;
                try {
                    text = new String(java.nio.file.Files.readAllBytes(file.toPath()),
                            java.nio.charset.StandardCharsets.UTF_8);
                } catch (IOException unreadable) {
                    return refused("The project's " + name + " could not be read: "
                            + unreadable.getMessage());
                }
                Map<String, RecipeShell.Tool> tools = OdkTools.forProject(stopped);
                ProjectScript.Plan plan = ProjectScript.read(text, tools);
                try {
                    return ProjectScript.run(plan, ontology, make -> run(make, false), tools,
                            stopped);
                } catch (IOException broke) {
                    return refused(broke.getMessage());
                }
            }

            private ProcessRunner.Outcome refused(String why) {
                return new ProcessRunner.Outcome(1, Collections.singletonList(why), false);
            }
        };
    }

    /** The version of the ROBOT inside OntoBoard, as its jar says it; null when it does not. */
    static String robotVersion() {
        try (java.io.InputStream in = org.obolibrary.robot.CommandLineHelper.class
                .getClassLoader().getResourceAsStream(
                        "META-INF/maven/org.obolibrary.robot/robot-core/pom.properties")) {
            if (in == null) {
                return null;
            }
            java.util.Properties pom = new java.util.Properties();
            pom.load(in);
            return pom.getProperty("version");
        } catch (IOException | RuntimeException unread) {
            return null;
        }
    }

    // ------------------------------------------------------------------ what came of it

    /** What a release did. */
    public static final class Outcome {
        private final String failure;
        private final List<String> transcript;
        private final List<File> written;
        private final List<String> warnings;
        private final List<String> later;
        private final boolean committed;
        private final String tag;
        private final String summary;

        private final ReleaseVerdict verdict;
        private final List<List<String>> removedTerms;
        private final List<String> removedTermIris;

        private Outcome(String failure, Log log, boolean committed, String tag, String summary) {
            this.failure = failure;
            this.transcript = Collections.unmodifiableList(new ArrayList<String>(log.transcript));
            this.written = Collections.unmodifiableList(new ArrayList<File>(log.written));
            this.warnings = Collections.unmodifiableList(new ArrayList<String>(log.warnings));
            this.later = Collections.unmodifiableList(new ArrayList<String>(log.later));
            this.committed = committed;
            this.tag = tag;
            this.summary = summary;
            this.verdict = log.verdict;
            this.removedTerms = Collections.unmodifiableList(
                    new ArrayList<List<String>>(log.removedTerms));
            this.removedTermIris = Collections.unmodifiableList(
                    new ArrayList<String>(log.removedTermIris));
        }

        /**
         * Every published term this release no longer has, a row each: the term, the import that
         * held it before the release's run, and its kind (D7, 1.156.0). Empty when none is gone.
         */
        public List<List<String>> getRemovedTerms() {
            return removedTerms;
        }

        /** The IRI of each row of {@link #getRemovedTerms}, in their order. */
        public List<String> getRemovedTermIris() {
            return removedTermIris;
        }

        /** What the release's reasoner said before anything was built; null if it was not asked. */
        public ReleaseVerdict getVerdict() {
            return verdict;
        }

        public boolean isOk() {
            return failure == null;
        }

        /** Why it stopped, in a sentence that says what is on disk now; null when it did not. */
        public String getFailure() {
            return failure;
        }

        /** The commands run, each before its output. */
        public List<String> getTranscript() {
            return transcript;
        }

        /** The release files, their copies and the notes. */
        public List<File> getWritten() {
            return written;
        }

        public List<String> getWarnings() {
            return warnings;
        }

        /** Whether the release is a commit and a tag now. */
        public boolean isCommitted() {
            return committed;
        }

        /** The tag made, or null. */
        public String getTag() {
            return tag;
        }

        /** What happened, and what is left for the person to do. */
        public String getSummary() {
            return summary;
        }

        /**
         * The git commands that were not run, each a line to copy, under a line that says
         * where to run them; empty when the release is recorded.
         */
        public List<String> getLater() {
            return later;
        }
    }

    /** What is said along the way. */
    private static final class Log {
        /** What the release's reasoner said before the build (1.155.0). */
        private ReleaseVerdict verdict;
        private final List<String> transcript = new ArrayList<String>();
        private final List<File> written = new ArrayList<File>();
        private final List<String> warnings = new ArrayList<String>();
        private final List<String> later = new ArrayList<String>();
        private final List<List<String>> removedTerms = new ArrayList<List<String>>();
        private final List<String> removedTermIris = new ArrayList<String>();

        /**
         * The git commands that were not run, kept as lines to copy. The sentence that says
         * where they are goes into the summary: what a dialog shows as a sentence cannot be
         * copied, and a summary of ten lines leaves the log no room.
         */
        String leftForLater(String heading, List<List<String>> commands) {
            later.add(heading);
            for (List<String> command : commands) {
                later.add(ReleaseRun.shown(command));
            }
            later.add("git push --follow-tags");
            return " The git commands for that are at the end of the log.";
        }

        void note(String line) {
            transcript.add(line);
        }

        void warn(String warning) {
            warnings.add(warning);
        }

        void ran(String shown, ProcessRunner.Outcome outcome) {
            List<String> output = outcome.getOutput();
            transcript.addAll(output.subList(0, Math.min(MAX_LINES, output.size())));
            if (output.size() > MAX_LINES) {
                warnings.add("The transcript of '" + shown + "' is cut after " + MAX_LINES
                        + " of " + output.size() + " lines.");
            }
        }

        Outcome failed(String why) {
            return new Outcome(why, this, false, null, why);
        }
    }

    // ------------------------------------------------------------------ the release

    /**
     * Releases the project.
     *
     * @param git  runs git, in the project's root
     * @param asks may be null, which is a no
     */
    public static Outcome run(Request request, Odk odk, ProcessRunner.Runner git, Asks asks) {
        return run(request, odk, git, asks, ReleaseVerdict::check);
    }

    /** What asks the reasoner the person chose about the edit file, before anything is built. */
    interface Verdicts {
        ReleaseVerdict check(File editFile, String reasoner, long limitMillis,
                java.util.function.BooleanSupplier stopped);
    }

    /**
     * As {@link #run(Request, Odk, ProcessRunner.Runner, Asks)}, with what asks the reasoner given:
     * a test gives one that cannot finish in time, where a limit of 1 ms was a race a fast machine
     * won (1.156.0's first macOS run).
     */
    static Outcome run(Request request, Odk odk, ProcessRunner.Runner git, Asks asks,
            Verdicts verdicts) {
        // N58 (1.157.0): the mark the release leaves beside the edit file while it has its copy,
        // taken away however it ends. Only Protégé closing during the release leaves it, for the
        // next start to ask about.
        File[] mark = new File[1];
        Outcome outcome = null;
        try {
            outcome = run(request, odk, git, asks, verdicts, mark);
            return outcome;
        } finally {
            // S2 (1.160.0): a release that did not finish while Protégé quits keeps its mark, as
            // one Protégé's closing cut off always did: its quit took the container away, and the
            // release, woken by that, ended here before Protégé did.
            boolean cutOff = ReleaseContainers.quitting() && (outcome == null || !outcome.isOk());
            if (mark[0] != null && !cutOff) {
                ReleaseSnapshot.unmark(mark[0]);
            }
        }
    }

    /**
     * Why a release cannot begin while the mark beside the edit file waits (1.160.0, S4); null
     * when there is no mark. A mark whose release runs in this Protégé is that release's own.
     */
    static String unsettled(File mark) {
        if (!mark.isFile()) {
            return null;
        }
        if (ReleaseSnapshot.isRunning(mark)) {
            return "A release of this project is running in this Protégé: let it finish, or stop "
                    + "it, before releasing again.";
        }
        ReleaseSnapshot.Mark read;
        try {
            read = ReleaseSnapshot.Mark.read(mark);
        } catch (IOException unreadable) {
            return "A release of this project began and did not finish, and its mark beside the "
                    + "edit file cannot be read (" + unreadable.getMessage() + "). Open the "
                    + "project again and answer its question before releasing. Nothing was "
                    + "built, copied, committed or tagged.";
        }
        if (read == null) {
            return null;
        }
        return "Release " + read.version() + ", begun on " + read.began() + ", did not finish, "
                + "and its question is not answered yet: open the project again and answer it "
                + "(Put them back, or Keep them as they are) before releasing again. Nothing was "
                + "built, copied, committed or tagged.";
    }

    private static Outcome run(Request request, Odk odk, ProcessRunner.Runner git, Asks asks,
            Verdicts verdicts, File[] mark) {
        // What is saved in the project from now on is said before the commit (1.155.0, I3).
        long started = System.currentTimeMillis();
        Log log = new Log();
        Facts facts;
        try {
            facts = Facts.of(request.editFile);
        } catch (IllegalStateException notOdk) {
            return log.failed(notOdk.getMessage());
        }
        String version = request.version;
        if (OntologyVersion.parseOrNull(version) == null) {
            return log.failed("'" + version + "' is not a version: a date such as 2026-11-11, "
                    + "or numbers such as 1.0.0.");
        }
        List<String> tags = GitTags.releases(facts.root(), git);
        String released = ReleaseRun.whyNotThisVersion(facts.root(), version, tags);
        if (released != null) {
            return log.failed(released);
        }
        // S4 (1.160.0): an unfinished release's mark is never written over. Its question, asked
        // when the project opens, is the one way back to the files as they were before that run,
        // and a new release's mark took its place.
        String unsettled = unsettled(ReleaseSnapshot.markBeside(request.editFile));
        if (unsettled != null) {
            return log.failed(unsettled);
        }

        // D1 (1.155.0): what the reasoner the person chose says, before anything is built. The
        // user's egg project went out inconsistent because ODK reasons with ELK unless told
        // otherwise, and ELK does not read inverse properties.
        String chosen = ReleaseReasoners.canonical(request.reasoner);
        String asking = chosen != null ? chosen : ReleaseReasoners.preselected(request.editFile);
        ReleaseVerdict verdict = verdicts.check(request.editFile, asking,
                request.limitMillis, asks == null ? null : asks::stopped);
        log.verdict = verdict;
        log.note(verdict.said());
        if (verdict.kind() == ReleaseVerdict.Kind.TIMED_OUT) {
            if (asks == null || !asks.goOnWithoutVerdict(verdict)) {
                return log.failed(verdict.said() + " The release was not checked, so it was "
                        + "not made. Nothing was built, copied, committed or tagged.");
            }
            log.warn("Released not checked by " + asking + ": " + verdict.said());
        } else if (verdict.stopsARelease()) {
            String why = verdict.said() + " Nothing was built, copied, committed or tagged.";
            if (!verdict.explanation().isEmpty()) {
                why += "\n\n" + verdict.explanation();
            }
            return log.failed(why);
        }
        String misses = ReleaseReasoners.whatItMisses(asking);
        if (misses != null) {
            log.warn("Checked and released with " + asking + ". " + misses);
        }

        // What builds it: the project's own script when it has one, else ODK's target - one run of
        // make, or two where the imports are refreshed with their own version IRIs (D1, 1.156.0).
        List<String> command;
        List<List<String>> runs;
        boolean passThrough = false;
        ReleaseRun.Script script;
        try {
            script = ReleaseRun.scriptIn(facts.ontology());
            if (script != null) {
                String why = whyNotThisScript(script, version);
                if (why != null) {
                    return log.failed(why);
                }
                if (odk.runsScriptsInAShell()) {
                    command = script.shellWords();
                    if (script.hasWindowsLineEndings()) {
                        log.note(script.file().getName() + " has Windows line endings, as Git "
                                + "for Windows checks files out. The shell in ODK's container "
                                + "would take each carriage return for part of a word, so it "
                                + "runs a copy without them; the file is not changed.");
                    }
                } else {
                    command = Arrays.asList("sh", script.file().getName());
                }
                runs = Collections.singletonList(command);
                passThrough = new File(facts.ontology(), "run.sh").isFile();
                if (chosen != null) {
                    log.warn("The project's " + script.file().getName() + " reasons with the "
                            + "reasoner it chooses; " + chosen + " was asked before it ran.");
                }
            } else {
                if (facts.ontbase() == null
                        && request.shape.kind() != VersionIriShape.Kind.ODK) {
                    return log.failed("The Makefile of this project does not say plainly what "
                            + "its version IRIs start with (a line ONTBASE= ...), so a version "
                            + "IRI of another shape than ODK's cannot be written from here. "
                            + "Release with ODK's shape, " + VersionIriShape.of(
                                    VersionIriShape.Kind.ODK).pattern() + ".");
                }
                runs = ReleaseRun.releaseRuns(version, request.shape, facts.ontbase(),
                        request.refreshImports, chosen);
                command = runs.get(runs.size() - 1);
            }
        } catch (IllegalStateException cannotRead) {
            return log.failed(cannotRead.getMessage());
        } catch (IllegalArgumentException cannotSay) {
            return log.failed(cannotSay.getMessage());
        }

        // D6 (1.156.0): what the runs may rewrite, kept until the release goes on, so that a stop
        // can name what changed and put it back.
        ReleaseSnapshot snapshot = null;
        try {
            snapshot = ReleaseSnapshot.take(facts.root(), facts.ontology(), request.editFile());
        } catch (IOException | RuntimeException cannotKeep) {
            log.warn("No copy of the files the release may rewrite could be kept ("
                    + cannotKeep.getMessage() + "), so if it stops they cannot be put back.");
        }
        // S2 (1.160.0): the release's container, by a name of its own, the same for each of its
        // runs - one ends, and is removed, before the next starts. The mark says it: the next
        // open asks whether it still runs before it offers the files back, and a quit takes it
        // away.
        String runtime = odk.runtime();
        String container = runtime == null ? null : ReleaseContainers.newName();
        // N58 (1.157.0): with its copy, the release's mark - for a start after Protégé was closed
        // during it to say so, and offer the files back.
        if (snapshot != null) {
            try {
                mark[0] = snapshot.mark(version, started, runtime, container);
            } catch (IOException | RuntimeException cannotMark) {
                log.warn("The release could not leave its mark beside the edit file ("
                        + cannotMark.getMessage() + "): if Protégé is closed during it, the next "
                        + "start will not say what its run changed.");
            }
        }
        ProcessRunner.Outcome built = null;
        int runsDone = 0;
        try {
            if (script == null) {
                // What a test left behind is not taken for the release's own.
                ProcessRunner.Outcome cleaned = ran(ReleaseRun.cleanArguments(), false, odk,
                        container, log);
                if (!cleaned.isSuccess()) {
                    return stopped(log, snapshot, asks, facts.root(),
                            MakeRun.explain("clean", cleaned)
                                    + " Nothing was built, copied, committed or tagged.");
                }
            }
            for (List<String> run : runs) {
                command = run;
                built = ran(run, passThrough, odk, container, log);
                if (!built.isSuccess()) {
                    break;
                }
                runsDone++;
            }
        } catch (IOException cannotStart) {
            return stopped(log, snapshot, asks, facts.root(), cannotStart.getMessage()
                    + (runsDone == 0 ? " Nothing was built, copied, committed or tagged."
                            : " The imports were refreshed; nothing else was built, and nothing "
                                    + "was copied, committed or tagged."));
        }
        if (!built.isSuccess()) {
            return stopped(log, snapshot, asks, facts.root(), (script == null
                    ? whyTheBuildStopped(command.get(1), built, request.editFile)
                    : whyTheScriptStopped(script, built))
                    + " Nothing was copied, committed or tagged.");
        }

        // Which files it is made of: the Makefile's to say.
        List<File> assets = Collections.emptyList();
        String why;
        try {
            ProcessRunner.Outcome listed = ran(Arrays.asList("make", "-s",
                    "show_release_assets"), false, odk, container, log);
            if (listed.isSuccess()) {
                assets = assetsIn(listed.getOutput(), facts, log);
            }
            why = listed.isSuccess() ? "it named no file that is there"
                    : MakeRun.explain("show_release_assets", listed);
        } catch (IOException cannotStart) {
            why = cannotStart.getMessage();
        }
        if (assets.isEmpty()) {
            return stopped(log, snapshot, asks, facts.root(), "The release was built, but 'make "
                    + "show_release_assets' did not say which files it is made of (" + why
                    + "), so nothing was copied, committed or tagged. The files are at the top of "
                    + "the project: commit them yourself, or bring the project's Makefile up to "
                    + "date with OntoBoard > Project > Update project files... and release again.");
        }
        log.written.addAll(assets);
        if (asks != null && asks.stopped()) {
            return stopped(log, snapshot, asks, facts.root(), STOPPED_ONCE_BUILT);
        }

        // Against the release before it. A term that is gone rather than obsoleted breaks every
        // ontology that imported it and tells nobody; this is the last moment to catch it
        // before the release is a commit somebody pulls.
        ReleaseDiff diff = null;
        OWLOntology after = null;
        File primary = new File(facts.root(), facts.id() + ".owl");
        Last last = assets.contains(primary) ? lastRelease(facts, tags, version) : null;
        if (last != null) {
            // F6 (ruling 16): the comparison is the last check before the release is a commit
            // somebody pulls - so it stops here, as for a term that is gone, unless the person
            // said to go on without it. Which file could not be read is said: the release just
            // built, or the last one (the 1.154.0 review's M2).
            String uncompared = null;
            try {
                after = load(primary);
            } catch (RuntimeException cannotRead) {
                uncompared = "Could not compare with the " + last.version + " release: the "
                        + "release just built, " + primary.getName() + ", could not be read - "
                        + firstLineOf(cannotRead);
                log.note("What reading " + primary.getName() + " said: "
                        + cannotRead.getMessage());
            }
            if (uncompared == null) {
                try {
                    diff = ReleaseDiff.between(last.load(), after);
                    log.note("Compared with the " + last.version + " release: "
                            + diff.summary());
                } catch (RuntimeException cannotCompare) {
                    uncompared = "Could not compare with the " + last.version + " release: "
                            + firstLineOf(cannotCompare);
                    log.note("What reading the " + last.version + " release said: "
                            + cannotCompare.getMessage());
                }
            }
            if (uncompared != null) {
                if (!request.releaseUncompared) {
                    return stopped(log, snapshot, asks, facts.root(), uncompared
                            + " ODK built the release files and put them "
                            + "at the top of the project; nothing was copied to releases/, "
                            + "committed or tagged. " + (after == null
                                    ? "Look at " + primary.getName() + ", which ODK's build "
                                            + "wrote, and release again"
                                    : "Put the " + last.version + " release right where it is "
                                            + "kept (releases/" + last.version + "/ or its tag) "
                                            + "and release again")
                            + " - or tick \"" + UNCOMPARED_LABEL + "\".");
                }
                log.warn(uncompared);
            }
        }
        if (diff != null && !diff.removals().isEmpty()) {
            // D7 (1.156.0): every term gone is a row of the result's table, with the import that
            // held it before this release's run - read from the copy D6 keeps - and its kind.
            File imports = new File(facts.ontology(), "imports");
            Map<IRI, String> heldBy = importsThatHeld(diff.removals(), imports,
                    snapshot == null ? null : snapshot::before);
            Set<IRI> byTheRefresh = request.refreshImports
                    ? goneFromTheirModules(heldBy, imports) : Collections.<IRI>emptySet();
            String ownPrefix = ownTermPrefix(facts.ontology(), facts.id());
            List<List<String>> rows = removedRows(diff.removals(), heldBy, ownPrefix);
            for (int at = 0; at < rows.size(); at++) {
                log.removedTerms.add(rows.get(at));
                log.removedTermIris.add(diff.removals().get(at).getIri().toString());
            }
            if (request.refuseRemovedTerms) {
                return stopped(log, snapshot, asks, facts.root(), whyTermsAreMissed(
                        diff.removals(), last.version, ownPrefix, heldBy, byTheRefresh,
                        facts.id()));
            }
            log.warn(goneSentence(diff.removals(), last.version) + ". The table lists each, "
                    + "with the import that held it.");
        }

        // Holding two ontologies against each other takes its time on large ones: asked
        // again, before the first file of OntoBoard's own is written.
        if (asks != null && asks.stopped()) {
            return stopped(log, snapshot, asks, facts.root(), STOPPED_ONCE_BUILT);
        }
        // The release goes on: what it rewrote is the release now (D6).
        if (snapshot != null) {
            snapshot.discard();
        }

        // The copy that ODK's version IRIs point at, for a project that keeps one.
        boolean kept = ReleaseRun.keepsReleasesFolder(facts.root());
        if (kept) {
            try {
                log.written.addAll(ReleaseRun.copyToReleases(facts.root(), version, assets));
                if (diff != null) {
                    File notes = new File(facts.root(), "releases/" + version + "/CHANGES.md");
                    Files.write(notes.toPath(), diff.asReleaseNotes(version, after)
                            .getBytes(StandardCharsets.UTF_8));
                    log.written.add(notes);
                }
            } catch (IOException cannotCopy) {
                return log.failed("The release was built, but could not be copied to releases/"
                        + version + ": " + cannotCopy.getMessage() + ". Nothing was committed "
                        + "or tagged.");
            } catch (RuntimeException cannotCopy) {
                return log.failed("The release was built, but could not be copied to releases/"
                        + version + ": " + cannotCopy.getMessage() + " Nothing was committed "
                        + "or tagged.");
            }
        }

        // What the release records of itself (1.155.0): its log always; RELEASE.md beside its
        // copy - and the tag's message - where the project keeps one.
        // A script's release says that the script reasons with its own reasoner: the check
        // was asked before it ran (the final review of 1.155.0).
        String checked = log.verdict == null ? null : log.verdict.said();
        if (checked != null && script != null) {
            checked += " The project's " + script.file().getName() + " reasons with the "
                    + "reasoner it chooses; " + log.verdict.reasoner() + " was asked before it "
                    + "ran.";
        }
        ReleaseRecord.Facts recordFacts = ReleaseRecord.collect(facts.root(), facts.id(),
                version, java.time.LocalDate.now().toString(), odk.describe(),
                checked,
                last == null ? null : last.version, diff == null ? null : diff.summary());
        if (script == null) {
            // D8 (1.156.0): the next release's form starts from this choice. A project's own
            // script decides for itself, and its record says nothing of one.
            recordFacts.importsRefreshed(request.refreshImports);
        }
        String record = ReleaseRecord.markdown(recordFacts);
        log.note("");
        for (String line : record.split("\n")) {
            log.note(line);
        }
        String tagMessage = null;
        if (kept) {
            File recorded = new File(facts.root(), "releases/" + version + "/RELEASE.md");
            try {
                Files.write(recorded.toPath(), record.getBytes(StandardCharsets.UTF_8));
                log.written.add(recorded);
                tagMessage = "releases/" + version + "/RELEASE.md";
            } catch (IOException cannotWrite) {
                log.warn("The release's record could not be written to " + recorded + ": "
                        + cannotWrite.getMessage() + ". It is in this log.");
            }
        }

        String done = "Released " + facts.id() + " " + version + ": " + assets.size()
                + (assets.size() == 1 ? " file" : " files") + " at the top of the project"
                + (kept ? ", a copy under releases/" + version : "");
        return recorded(facts, version, assets, git, asks, log, done,
                request.commitsNewFilesFirst(), request.newFiles(), tagMessage, started);
    }

    /** How many changed files a stop names before it counts the rest. */
    private static final int CHANGED_NAMED = 8;

    /**
     * A release that stops after its runs began (D6, 1.156.0): the stop names every file the runs
     * changed - against the copy kept before them - and the person is asked whether to put them
     * back as they were. The copy goes either way, unless putting back failed: then the stop says
     * where it is.
     */
    private static Outcome stopped(Log log, ReleaseSnapshot snapshot, Asks asks, File root,
            String why) {
        // S2 (1.160.0): Protégé quits, and its quit took the release's container away. Nobody is
        // asked, nothing is put back, and the copy stays with the mark: the next open asks.
        if (snapshot == null || ReleaseContainers.quitting()) {
            return log.failed(why);
        }
        StringBuilder said = new StringBuilder(why);
        try {
            List<File> changed = snapshot.changed();
            if (!changed.isEmpty()) {
                List<String> names = new ArrayList<String>();
                for (File file : changed) {
                    names.add(root.getAbsoluteFile().toPath().relativize(
                            file.getAbsoluteFile().toPath()).toString().replace('\\', '/'));
                }
                // The question names them; the result says what became of them in a clause, as a
                // refusal is kept short for the log under it, which names them all.
                String asked = why + (changed.size() == 1 ? " The run changed one file: "
                        : " The run changed " + changed.size() + " files: ")
                        + String.join(", ", names.subList(0, Math.min(CHANGED_NAMED,
                                names.size())))
                        + (names.size() > CHANGED_NAMED
                                ? " and " + (names.size() - CHANGED_NAMED) + " more" : "")
                        + ".";
                boolean back = asks != null && asks.putBack(changed, asked);
                if (back) {
                    snapshot.restore();
                    // What was put back is no longer written: the result's "Wrote:" named the
                    // files put back (Task 10's probe walk).
                    java.util.Set<java.nio.file.Path> givenBack =
                            new java.util.HashSet<java.nio.file.Path>();
                    for (File file : changed) {
                        givenBack.add(file.toPath().toAbsolutePath().normalize());
                    }
                    log.written.removeIf(file -> givenBack.contains(
                            file.toPath().toAbsolutePath().normalize()));
                }
                log.note("");
                log.note((back ? "Put back as they were before the release: "
                        : "Kept as the release's run left them: ") + String.join(", ", names));
                said.append(changed.size() == 1
                        ? (back ? " The file it changed was put back."
                                : " The file it changed is kept; the log names it.")
                        : (back ? " The " + changed.size() + " files it changed were put back."
                                : " The " + changed.size() + " files it changed are kept; the "
                                        + "log names them."));
            }
        } catch (IOException | RuntimeException cannotPutBack) {
            said.append(" Not every file could be put back (").append(cannotPutBack.getMessage())
                    .append("); the copy made before the run is kept in ")
                    .append(snapshot.folder()).append('.');
            return log.failed(said.toString());
        }
        snapshot.discard();
        return log.failed(said.toString());
    }

    /** Said of a release the person stopped when ODK's part was done and OntoBoard's not begun. */
    static final String STOPPED_ONCE_BUILT = "You stopped the release after ODK had built "
            + "it. The release files are at the top of the project; nothing was copied to "
            + "releases/, committed or tagged, so this version can still be released.";

    /**
     * Why ODK's build of a release stopped, as Build says it of the same run: the check and
     * the terms that break it, what the reasoner found, what takes the ontology out of its
     * profile. make's own last line is a row of a check's answer, or the file a check
     * writes; on its own it sent people to the wrong window (review of 1.153.0).
     */
    private static String whyTheBuildStopped(String target, ProcessRunner.Outcome built,
            File editFile) {
        String runners = MakeRun.explain(target, built);
        return built.wasCancelled() || built.timedOut() ? runners
                : OdkTargets.whyARunFailed(target, built.getOutput(), runners, editFile, null);
    }

    /**
     * Runs one command through ODK, into the transcript.
     *
     * @param container the release's container, which a quit takes away while it runs; null
     *                  where no container runs
     * @throws IOException when it could not be started, saying which command and why
     */
    private static ProcessRunner.Outcome ran(List<String> command, boolean passThrough, Odk odk,
            String container, Log log) throws IOException {
        String shown = odk.shown(command, passThrough);
        log.note("$ " + shown);
        if (container != null) {
            ReleaseContainers.started(odk.runtime(), container);
        }
        try {
            ProcessRunner.Outcome outcome = container == null ? odk.run(command, passThrough)
                    : odk.run(command, passThrough, container);
            log.ran(shown, outcome);
            return outcome;
        } catch (IOException cannotStart) {
            throw new IOException("Could not start '" + shown + "': "
                    + cannotStart.getMessage() + ".", cannotStart);
        } catch (RuntimeException cannotStart) {
            throw new IOException("Could not start '" + shown + "': "
                    + cannotStart.getMessage() + ".", cannotStart);
        } finally {
            if (container != null) {
                ReleaseContainers.finished(container);
            }
        }
    }

    // ------------------------------------------------------------------ the project's script

    /**
     * Why the project's release script cannot be run from here whatever the version, or null
     * when it can: no version to read in it. Its line endings stop nothing (1.155.0): ODK's
     * container is given a copy without the carriage returns, and OntoBoard's engine reads
     * them as line ends.
     */
    public static String whyNotAScriptToRun(ReleaseRun.Script script) {
        String name = script.file().getName();
        String scripted = script.version();
        if (scripted == null || scripted.trim().isEmpty() || scripted.contains("$")) {
            return "This project is released by its own " + name + ", and that script has no "
                    + "line VERSION=<version> to read, so OntoBoard cannot tell which version "
                    + "it would release - and would tag the wrong one. Run the script in a "
                    + "terminal, or give it a line such as VERSION=1.0.0 for OntoBoard to set.";
        }
        return null;
    }

    /** Why the project's release script is not run for this version, or null when it is. */
    static String whyNotThisScript(ReleaseRun.Script script, String version) {
        String name = script.file().getName();
        String never = whyNotAScriptToRun(script);
        if (never != null) {
            return never;
        }
        String scripted = script.version();
        if (!scripted.trim().equals(version)) {
            return "This project is released by its own " + name + ", which says VERSION="
                    + scripted.trim() + ", and this release is " + version + ". Set the line "
                    + "in the script to the version being released, so that what is built and "
                    + "what is tagged are the same release.";
        }
        return null;
    }

    private static String whyTheScriptStopped(ReleaseRun.Script script,
            ProcessRunner.Outcome outcome) {
        String name = script.file().getName();
        if (outcome.wasCancelled() || outcome.timedOut()) {
            return MakeRun.explain(name, outcome);
        }
        String tail = outcome.lastMeaningfulLine();
        return name + " failed (exit " + outcome.getExitCode() + ")"
                + (tail.isEmpty() ? "." : ": " + tail) + " What it had written by then is "
                + "still there.";
    }

    // ------------------------------------------------------------------ the release's files

    /**
     * The files {@code make show_release_assets} names, as files of the project.
     *
     * <p>The paths are from {@code src/ontology}, on one line. A runtime may print lines of its
     * own around it, so the line is the last one that names a file which is there.
     */
    private static List<File> assetsIn(List<String> output, Facts facts, Log log) {
        Path root = facts.root().toPath().toAbsolutePath().normalize();
        for (int i = output.size() - 1; i >= 0; i--) {
            List<File> there = new ArrayList<File>();
            List<String> missing = new ArrayList<String>();
            List<String> outside = new ArrayList<String>();
            for (String word : output.get(i).trim().split("\\s+")) {
                if (word.isEmpty()) {
                    continue;
                }
                Path path;
                try {
                    path = facts.ontology().toPath().toAbsolutePath().resolve(word).normalize();
                } catch (RuntimeException notAPath) {
                    missing.add(word);
                    continue;
                }
                if (!path.startsWith(root) || path.equals(root)) {
                    outside.add(word);
                } else if (!path.toFile().isFile()) {
                    missing.add(word);
                } else if (!there.contains(path.toFile())) {
                    there.add(path.toFile());
                }
            }
            if (!there.isEmpty()) {
                if (!missing.isEmpty()) {
                    log.warn("The Makefile also names " + String.join(", ", missing) + " as "
                            + (missing.size() == 1 ? "a release file" : "release files")
                            + ", and the build left no such file, so "
                            + (missing.size() == 1 ? "it is" : "they are")
                            + " not part of what was recorded.");
                }
                if (!outside.isEmpty()) {
                    log.warn("The Makefile also names " + String.join(", ", outside) + " as "
                            + (outside.size() == 1 ? "a release file" : "release files")
                            + ". That is outside the project's folder, so it is not part of "
                            + "what was recorded: a commit holds what is in the repository.");
                }
                return there;
            }
        }
        return Collections.emptyList();
    }

    // ------------------------------------------------------------------ the release before

    /** An earlier release, and its main file. */
    private static final class Last {
        private final String version;
        private final File file;
        private final byte[] bytes;

        Last(String version, File file, byte[] bytes) {
            this.version = version;
            this.file = file;
            this.bytes = bytes;
        }

        /** The start of the file as text: where an ontology's header is, whatever its size. */
        String head() throws IOException {
            byte[] start = new byte[HEAD_BYTES];
            int length = 0;
            if (bytes != null) {
                length = Math.min(bytes.length, HEAD_BYTES);
                System.arraycopy(bytes, 0, start, 0, length);
            } else {
                java.io.InputStream in = new java.io.FileInputStream(file);
                try {
                    int read;
                    while (length < HEAD_BYTES
                            && (read = in.read(start, length, HEAD_BYTES - length)) > 0) {
                        length += read;
                    }
                } finally {
                    in.close();
                }
            }
            return new String(start, 0, length, StandardCharsets.UTF_8);
        }

        OWLOntology load() {
            if (file != null) {
                return OdkRelease.load(file);
            }
            File copy = null;
            try {
                copy = File.createTempFile("ontoboard-release", ".owl");
                Files.write(copy.toPath(), bytes);
                return OdkRelease.load(copy);
            } catch (IOException cannotCopy) {
                throw new IllegalStateException("the " + version + " release could not be "
                        + "read out of git: " + cannotCopy.getMessage(), cannotCopy);
            } finally {
                if (copy != null) {
                    copy.delete();
                }
            }
        }
    }

    /**
     * A release, in a manager of its own: it has the IRI of the ontology that is open, and
     * Protégé's manager would hand that one back.
     */
    private static OWLOntology load(File file) {
        return OntologySource.loadLeavingOutMissingImports(
                OWLManager.createOWLOntologyManager(), IRI.create(file.toURI()));
    }

    /**
     * The release before {@code version} - or the newest of all, for null - that has the
     * project's main file: under {@code releases/<version>/}, or at its tag.
     *
     * <p>The same way of numbering only: a project that released 2026-01-01 and now releases
     * 3.0.0 has two histories, and comparing across them would report every term of the one as
     * dropped by the other.
     */
    private static Last lastRelease(Facts facts, List<String> tags, String version) {
        OntologyVersion releasing = version == null ? null : OntologyVersion.parseOrNull(version);
        List<OntologyVersion> earlier = new ArrayList<OntologyVersion>();
        for (OntologyVersion found : released(facts, tags)) {
            if (releasing != null && (found.getScheme() != releasing.getScheme()
                            || found.compareTo(releasing) >= 0)) {
                continue;
            }
            earlier.add(found);
        }
        String main = facts.id() + ".owl";
        int tried = 0;
        for (OntologyVersion candidate : earlier) {
            File folder = new File(facts.root(), "releases/" + candidate.getText() + "/" + main);
            if (folder.isFile()) {
                return new Last(candidate.getText(), folder, null);
            }
            String tag = GitTags.tagFor(candidate.getText());
            if (tags.contains(tag) && tried++ < RELEASES_TRIED) {
                byte[] bytes = GitTags.fileAt(facts.root(), tag, main);
                if (bytes != null) {
                    return new Last(candidate.getText(), null, bytes);
                }
            }
        }
        return null;
    }

    /**
     * The versions this project has released, newest first: the folders under
     * {@code releases/} and the release tags, each version once.
     *
     * @param tags the project's release tags ({@link GitTags#releases})
     */
    public static List<OntologyVersion> released(Facts facts, List<String> tags) {
        List<String> names = new ArrayList<String>();
        File[] folders = new File(facts.root(), "releases").listFiles();
        for (File folder : folders == null ? new File[0] : folders) {
            String[] inside = folder.list();
            if (inside != null && inside.length > 0) {
                names.add(folder.getName());
            }
        }
        for (String tag : tags) {
            names.add(GitTags.versionOf(tag));
        }
        List<OntologyVersion> versions = new ArrayList<OntologyVersion>();
        for (String name : names) {
            OntologyVersion found = name == null ? null : OntologyVersion.parseOrNull(name);
            if (found != null && !versions.contains(found)) {
                versions.add(found);
            }
        }
        return OntologyVersion.newestFirst(versions);
    }

    /**
     * A make command line as OntoBoard's own engine reads it: one target, its variables, -s and
     * -B. The check of a project's own script reads its lines so too, so that a line the engine
     * would refuse is named before anything runs (the final review of 1.155.0: the check read
     * every target and skipped every option).
     */
    static final class MakeLine {
        private final String goal;
        private final Map<String, String> variables;
        private final String refusal;

        private MakeLine(String goal, Map<String, String> variables, String refusal) {
            this.goal = goal;
            this.variables = variables;
            this.refusal = refusal;
        }

        /** @param words the line's words after {@code make} */
        static MakeLine read(List<String> words) {
            String goal = null;
            Map<String, String> variables = new LinkedHashMap<String, String>();
            for (String word : words) {
                int equals = word.indexOf('=');
                if (word.equals("-s")) {
                    // make's "say no recipe line": asked for where only what a recipe prints
                    // is wanted. The lines make says are told apart by whoever reads the output.
                    continue;
                } else if (word.equals("-B") || word.equals("--always-make")) {
                    // Every target made again: carried with the variables, as make carries both
                    // to a make below it.
                    variables.put(de.fizkarlsruhe.ise.ontoboard.odk.make.MakeFile.ALWAYS_MAKE,
                            "");
                } else if (equals > 0
                        && word.substring(0, equals).matches("[A-Za-z_][A-Za-z0-9_.-]*")) {
                    variables.put(word.substring(0, equals), word.substring(equals + 1));
                } else if (goal == null && !word.startsWith("-")) {
                    goal = word;
                } else {
                    return new MakeLine(null, variables, "'" + word + "' on make's command line "
                            + "is not read by OntoBoard's own engine: it takes one target and "
                            + "variables.");
                }
            }
            if (goal == null) {
                return new MakeLine(null, variables,
                        "make without a target is not run by OntoBoard's own engine.");
            }
            return new MakeLine(goal, variables, null);
        }

        String goal() {
            return goal;
        }

        Map<String, String> variables() {
            return variables;
        }

        /** Why the engine does not run the line, or null when it reads it. */
        String refusal() {
            return refusal;
        }
    }

    /** What went wrong, in its first line: a parser's message can run to pages. */
    private static String firstLineOf(RuntimeException failure) {
        String message = failure.getMessage() == null ? failure.getClass().getSimpleName()
                : failure.getMessage().trim();
        int end = message.indexOf('\n');
        String line = (end < 0 ? message : message.substring(0, end)).trim();
        return line.length() > 200 ? line.substring(0, 200) + "..." : line;
    }

    private static String named(ReleaseDiff.TermChange removed) {
        return ReleaseDiff.shortForm(removed.getIri())
                + (removed.getBefore().isEmpty() ? "" : " (" + removed.getBefore() + ")");
    }

    /** How many terms a stop's sentence names; the result's table holds every one (D7). */
    private static final int NAMED_IN_A_STOP = 6;

    /**
     * "2 terms that the 1.0.0 release published are gone from this one: A and B" - every one,
     * up to {@link #NAMED_IN_A_STOP}, then how many more the table lists (D7, 1.156.0: the stop
     * named the first one "among them" and left the rest to the log).
     */
    static String goneSentence(List<ReleaseDiff.TermChange> removals, String previous) {
        List<String> names = new ArrayList<String>();
        for (ReleaseDiff.TermChange removed : removals) {
            names.add(named(removed));
        }
        String listed;
        if (names.size() > NAMED_IN_A_STOP) {
            listed = String.join(", ", names.subList(0, NAMED_IN_A_STOP)) + " and "
                    + (names.size() - NAMED_IN_A_STOP) + " more, which the table lists";
        } else if (names.size() > 1) {
            listed = String.join(", ", names.subList(0, names.size() - 1)) + " and "
                    + names.get(names.size() - 1);
        } else {
            listed = names.isEmpty() ? "" : names.get(0);
        }
        return (removals.size() == 1 ? "1 term that the " + previous + " release published is "
                : removals.size() + " terms that the " + previous + " release published are ")
                + "gone from this one: " + listed;
    }

    /**
     * A row of the result's table for each term gone: the term, the import that held it before
     * the release's run - or "this project's own", or "-" when no module held it - and its kind,
     * as the earlier release declares it (D7, 1.156.0).
     */
    static List<List<String>> removedRows(List<ReleaseDiff.TermChange> removals,
            Map<IRI, String> heldBy, String ownPrefix) {
        String namespace = namespaceOf(ownPrefix);
        List<List<String>> rows = new ArrayList<List<String>>();
        for (ReleaseDiff.TermChange removed : removals) {
            String module = heldBy.get(removed.getIri());
            String from = module != null ? module
                    : namespace != null && removed.getIri().toString().startsWith(namespace)
                            ? "this project's own" : "-";
            rows.add(Arrays.asList(named(removed), from,
                    removed.getType().getPrintName().toLowerCase(java.util.Locale.ROOT)));
        }
        return rows;
    }

    /**
     * For each term gone, the import module that held it before this release's run - "bfo_import"
     * - read from {@code before}'s copy of each {@code *_import.owl}, or from the module itself
     * when there is no copy.
     */
    static Map<IRI, String> importsThatHeld(List<ReleaseDiff.TermChange> removals, File imports,
            java.util.function.Function<File, File> before) {
        Map<IRI, String> held = new LinkedHashMap<IRI, String>();
        File[] modules = imports.listFiles();
        if (modules == null) {
            return held;
        }
        Arrays.sort(modules);
        for (File module : modules) {
            String name = module.getName();
            if (!name.endsWith("_import.owl")) {
                continue;
            }
            List<IRI> open = new ArrayList<IRI>();
            for (ReleaseDiff.TermChange removed : removals) {
                if (!held.containsKey(removed.getIri())) {
                    open.add(removed.getIri());
                }
            }
            File was = before == null ? null : before.apply(module);
            for (IRI iri : mentionedIn(was != null ? was : module, open)) {
                held.put(iri, name.substring(0, name.length() - ".owl".length()));
            }
        }
        return held;
    }

    /** Of the terms {@code heldBy} places in a module, the ones that module no longer holds. */
    static Set<IRI> goneFromTheirModules(Map<IRI, String> heldBy, File imports) {
        Map<String, List<IRI>> byModule = new LinkedHashMap<String, List<IRI>>();
        for (Map.Entry<IRI, String> held : heldBy.entrySet()) {
            List<IRI> iris = byModule.get(held.getValue());
            if (iris == null) {
                iris = new ArrayList<IRI>();
                byModule.put(held.getValue(), iris);
            }
            iris.add(held.getKey());
        }
        Set<IRI> gone = new java.util.LinkedHashSet<IRI>();
        for (Map.Entry<String, List<IRI>> module : byModule.entrySet()) {
            Set<IRI> still = mentionedIn(new File(imports, module.getKey() + ".owl"),
                    module.getValue());
            for (IRI iri : module.getValue()) {
                if (!still.contains(iri)) {
                    gone.add(iri);
                }
            }
        }
        return gone;
    }

    /**
     * Which of {@code iris} a file mentions, as RDF/XML writes an IRI ({@code "..."}) or a
     * functional or Turtle file does ({@code <...>}). Line by line, so a large module is not read
     * whole; nothing when the file cannot be read.
     */
    private static Set<IRI> mentionedIn(File file, java.util.Collection<IRI> iris) {
        Set<IRI> found = new java.util.LinkedHashSet<IRI>();
        if (iris.isEmpty() || !file.isFile()) {
            return found;
        }
        try (java.io.BufferedReader in = Files.newBufferedReader(file.toPath(),
                StandardCharsets.UTF_8)) {
            String line;
            while ((line = in.readLine()) != null && found.size() < iris.size()) {
                for (IRI iri : iris) {
                    String text = iri.toString();
                    if (!found.contains(iri) && (line.contains("\"" + text + "\"")
                            || line.contains("<" + text + ">"))) {
                        found.add(iri);
                    }
                }
            }
        } catch (IOException | RuntimeException unreadable) {
            return found;
        }
        return found;
    }

    /**
     * Why a release with terms gone was refused, and what to do, by whose terms they are: one of
     * the project's own is brought back and deprecated; one an import brought is named in that
     * import's term list, where its source still has it - a project cannot deprecate another's
     * terms. MWO's release after a Build was refused for 20 PMDco terms its module no longer
     * brings, and told to deprecate them (Phase 7, 2026-11-20).
     *
     * @param ownPrefix the prefix of the project's own identifiers - its ID ranges' idprefix
     *                  ({@link #ownTermPrefix}); null when not known, and then both ways are said
     */
    static String whyTermsAreMissed(List<ReleaseDiff.TermChange> removals, String previous,
            String ownPrefix) {
        return whyTermsAreMissed(removals, previous, ownPrefix,
                Collections.<IRI, String>emptyMap(), Collections.<IRI>emptySet(), null);
    }

    /**
     * The same, knowing where the terms were (D7, N15, 1.156.0).
     *
     * <p>When the refresh of the imports took every one of them out of its module, that is said,
     * with the way to keep them and the way to release without refreshing. When all of those are
     * annotation properties, it is ODK's import recipe: with {@code strip_annotation_properties}
     * on, as it is by default, a module keeps only the annotation properties
     * {@code import_group}'s {@code annotation_properties} lists or the import's term list names
     * (an import product's own {@code annotation_properties} is read only by a module with a rule
     * of its own). pizza-bfo's 1.1.1 release with Refresh lost six that way (2026-11-26).
     *
     * @param heldBy              for a term gone, the import module that held it before this
     *                            release's run ("bfo_import"); empty when not known
     * @param removedByTheRefresh the terms gone that were in their module before the run and are
     *                            not in it after
     * @param id                  the project's id, for its ODK configuration; null when not known
     */
    static String whyTermsAreMissed(List<ReleaseDiff.TermChange> removals, String previous,
            String ownPrefix, Map<IRI, String> heldBy, Set<IRI> removedByTheRefresh, String id) {
        boolean one = removals.size() == 1;
        String it = one ? "it" : "them";
        // Short: the dialog that shows it keeps the build's log on screen below. Every term that
        // is gone is a row of the result's table, with the import that held it.
        String gone = goneSentence(removals, previous);
        String built = " ODK built the release files and put them at the top of the project; "
                + "nothing was copied to releases/, committed or tagged. ";
        String untick = "To drop " + it + " anyway, untick \"" + REFUSE_LABEL + "\".";
        boolean allByTheRefresh = !removals.isEmpty();
        boolean allAnnotationProperties = !removals.isEmpty();
        Set<String> modules = new java.util.TreeSet<String>();
        for (ReleaseDiff.TermChange removed : removals) {
            allByTheRefresh &= removedByTheRefresh.contains(removed.getIri())
                    && heldBy.get(removed.getIri()) != null;
            allAnnotationProperties &= removed.getType() == EntityType.ANNOTATION_PROPERTY;
            if (heldBy.get(removed.getIri()) != null) {
                modules.add(heldBy.get(removed.getIri()));
            }
        }
        if (allByTheRefresh) {
            String where = String.join(" and ", modules);
            List<String> lists = new ArrayList<String>();
            for (String module : modules) {
                lists.add("src/ontology/imports/" + (module.endsWith("_import")
                        ? module.substring(0, module.length() - "_import".length()) : module)
                        + "_terms.txt");
            }
            String termLists = String.join(" and ", lists);
            String unticked = "release with \"" + REFRESH_LABEL + "\" unticked, which keeps the "
                    + "modules as they are";
            if (allAnnotationProperties) {
                String config = id == null ? "the project's ODK configuration"
                        : "src/ontology/" + id + "-odk.yaml";
                return gone + " - " + (one ? "an annotation property" : "annotation properties")
                        + " ODK's import recipe does not keep: the refresh of the imports rebuilt "
                        + where + " without " + it + "." + built + "To keep " + it + ", name "
                        + it + " in " + termLists + ", or add " + it + " to annotation_properties"
                        + " under import_group in " + config + ", beside rdfs:label, IAO:0000115 "
                        + "and OMO:0002000; then release again. Or " + unticked + ". " + untick;
            }
            return gone + " - the refresh of the imports rebuilt " + where + " without " + it
                    + "." + built + "Release again with \"" + REFRESH_LABEL + "\" unticked, "
                    + "which keeps the modules as they are; or, to keep " + it + " after a "
                    + "refresh, name " + it + " in " + termLists + ", where the source still has "
                    + it + ". " + untick;
        }
        String list = "its import's term list (src/ontology/imports/<import>_terms.txt)";
        String namespace = namespaceOf(ownPrefix);
        int own = 0;
        for (ReleaseDiff.TermChange removed : removals) {
            if (namespace != null && removed.getIri().toString().startsWith(namespace)) {
                own++;
            }
        }
        int imported = removals.size() - own;
        if (namespace == null) {
            return gone + "." + built + "Bring a term of this project's own back and mark it "
                    + "owl:deprecated with a replacement, so that what imported it still "
                    + "resolves; name one that came with an import in " + list + ", where its "
                    + "source still has it; then release again. " + untick;
        }
        if (imported == 0) {
            return gone + "." + built + "Bring " + it + " back and mark " + it
                    + " owl:deprecated with a replacement, so that what imported " + it
                    + " still resolves; then release again. " + untick;
        }
        if (own == 0) {
            return gone + (one ? " - not this project's own: it came with an import"
                    : " - none of them this project's own: they came with its imports")
                    + ", built again from " + (one ? "its source, which no longer brings it"
                            : "their sources, which no longer bring them") + "." + built
                    + "Name " + (one ? "it" : "each") + " in " + list + " to keep " + it
                    + ", where the source still has " + it + "; then release again. " + untick;
        }
        return gone + " - " + own + " of them this project's own, " + imported + " from its "
                + "imports." + built + "Bring this project's own back and mark them "
                + "owl:deprecated with a replacement, so that what imported them still "
                + "resolves; name an import's in " + list + ", where its source still has it; "
                + "then release again. " + untick;
    }

    /** A prefix's namespace: up to its last slash or hash; null for none. */
    private static String namespaceOf(String prefix) {
        if (prefix == null || prefix.trim().isEmpty()) {
            return null;
        }
        int end = Math.max(prefix.lastIndexOf('/'), prefix.lastIndexOf('#'));
        return end < 0 ? prefix : prefix.substring(0, end + 1);
    }

    /**
     * The prefix of the project's own identifiers - the idprefix of {@code <id>-idranges.owl}
     * beside the edit file - or null when there is none to read.
     */
    static String ownTermPrefix(File ontologyFolder, String id) {
        File ranges = ontologyFolder == null || id == null ? null
                : new File(ontologyFolder, id + "-idranges.owl");
        if (ranges == null || !ranges.isFile()) {
            return null;
        }
        try {
            String prefix = IdRanges.parse(new String(Files.readAllBytes(ranges.toPath()),
                    StandardCharsets.UTF_8)).getIdPrefix();
            return prefix == null || prefix.trim().isEmpty() ? null : prefix.trim();
        } catch (IOException | RuntimeException unreadable) {
            return null;
        }
    }

    // ------------------------------------------------------------------ what the dialog proposes

    /** What a release dialog starts from: the last release and the shape of its version IRI. */
    public static final class Proposal {
        private final String lastVersion;
        private final String lastVersionIri;
        private final VersionIriShape shape;

        private Proposal(String lastVersion, String lastVersionIri, VersionIriShape shape) {
            this.lastVersion = lastVersion;
            this.lastVersionIri = lastVersionIri;
            this.shape = shape;
        }

        /** The newest release there is, or null before the first. */
        public String lastVersion() {
            return lastVersion;
        }

        /** Its version IRI, or null when it has none or could not be read. */
        public String lastVersionIri() {
            return lastVersionIri;
        }

        /** The shape that release has when it is one of the three named ones, else ODK's. */
        public VersionIriShape shape() {
            return shape;
        }
    }

    /**
     * Reads the project's last release for what a dialog proposes.
     *
     * <p>Only the start of the released file is read, where its header is: this is asked when
     * the dialog opens, and a release can be hundreds of megabytes.
     *
     * @param tags the project's release tags ({@link GitTags#releases})
     * @throws IllegalStateException when the file is not in an ODK project
     */
    public static Proposal proposal(File editFile, List<String> tags) {
        VersionIriShape odk = VersionIriShape.of(VersionIriShape.Kind.ODK);
        Facts facts = Facts.of(editFile);
        Last last = lastRelease(facts, tags, null);
        if (last == null) {
            return new Proposal(null, null, odk);
        }
        try {
            String versionIri = versionIriIn(last.head());
            VersionIriShape shape = VersionIriShape.detect(versionIri, facts.ontbase(),
                    last.version, facts.id() + ".owl");
            return new Proposal(last.version, versionIri, shape == null ? odk : shape);
        } catch (IOException unreadable) {
            return new Proposal(last.version, null, odk);
        } catch (RuntimeException unreadable) {
            return new Proposal(last.version, null, odk);
        }
    }

    /** {@link #proposal(File, List)}, asking git for the tags. */
    public static Proposal proposal(File editFile, ProcessRunner.Runner git) {
        return proposal(editFile, GitTags.releases(Facts.of(editFile).root(), git));
    }

    /** How an ontology's header says its version IRI, in the syntaxes a release comes in. */
    private static final Pattern[] VERSION_IRI = {
        // RDF/XML, which is what ODK writes an .owl in
        Pattern.compile("<owl:versionIRI\\s+rdf:resource\\s*=\\s*[\"']([^\"'\\s]+)[\"']"),
        // Turtle
        Pattern.compile("owl:versionIRI\\s+<([^>\\s]+)>"),
        // functional and Manchester syntax: the second IRI of the header
        Pattern.compile("Ontology\\s*[(:]\\s*<[^>\\s]+>\\s*<([^>\\s]+)>"),
    };

    /** The version IRI in the start of an ontology file, or null when it shows none. */
    static String versionIriIn(String head) {
        for (Pattern syntax : VERSION_IRI) {
            Matcher header = syntax.matcher(head);
            if (header.find()) {
                return header.group(1).replace("&amp;", "&");
            }
        }
        return null;
    }

    /**
     * Whether the file is the edit file of an ODK project: one built by ODK's Makefile. A
     * project of OntoBoard's older layout has a Makefile as well - OntoBoard wrote it and
     * builds it itself - and is not released this way until it has been converted.
     */
    public static boolean isOdkProject(File editFile) {
        try {
            return !MakeRun.writtenByOntoBoard(Facts.of(editFile).ontology());
        } catch (IllegalStateException notOne) {
            return false;
        }
    }

    /** The shape a release dialog starts with: the last release's, or ODK's. */
    public static VersionIriShape proposedShape(File editFile, ProcessRunner.Runner git) {
        return proposal(editFile, git).shape();
    }

    // ------------------------------------------------------------------ git

    /**
     * The commit and the tag: shown, agreed to, run. A release that is not recorded says why.
     *
     * @param commitNewFirst whether the project's new files are committed first, in a commit
     *                       of their own, so that the tag holds them
     * @param started        when the release began: what was saved in the project since is
     *                       named in the question to commit
     */
    private static Outcome recorded(Facts facts, String version, List<File> assets,
            ProcessRunner.Runner git, Asks asks, Log log, String done, boolean commitNewFirst,
            List<String> newFiles, String tagMessage, long started) {
        String where = facts.root().getAbsolutePath();
        String tag = GitTags.tagFor(version);
        if (GitRepo.repositoryFor(new File(facts.ontology(), "Makefile")) == null) {
            log.warn(where + " is not a git repository, so the release was not committed and "
                    + "no tag " + tag + " was made. An ODK release is a commit with that tag; "
                    + "'git init' there makes the project a repository.");
            return new Outcome(null, log, false, null, done + ". Not committed: the project is "
                    + "not a git repository.");
        }
        if (!ProcessRunner.isAvailable(git, "git", "--version")) {
            ReleaseRun.Staging later = ReleaseRun.staging(facts.root(), facts.id(), version,
                    assets, Collections.<String>emptyList());
            log.warn("git is not installed, or not on the PATH Protege was started with, so "
                    + "the release was not committed and no tag " + tag + " was made.");
            return new Outcome(null, log, false, null, done + ". Not committed: git is not "
                    + "installed." + log.leftForLater(forLater(where), later.commands()));
        }
        List<String> status;
        try {
            ProcessRunner.Outcome asked = git.run(facts.root(), GitRepo.statusCommand(),
                    GitRepo.TIMEOUT_MINUTES, null);
            if (!asked.isSuccess()) {
                throw new IOException(GitRepo.explain("status", asked.getExitCode(),
                        asked.getOutput()));
            }
            status = asked.getOutput();
        } catch (IOException cannotAsk) {
            ReleaseRun.Staging later = ReleaseRun.staging(facts.root(), facts.id(), version,
                    assets, Collections.<String>emptyList());
            log.warn("git would not say what state the repository is in (" + cannotAsk.getMessage()
                    + "), so the release was not committed and no tag " + tag + " was made.");
            return new Outcome(null, log, false, null, done + ". Not committed: git status "
                    + "failed." + log.leftForLater(forLater(where), later.commands()));
        }
        ReleaseRun.Staging staging = ReleaseRun.staging(facts.root(),
                GitRepo.repositoryFor(new File(facts.ontology(), "Makefile")), facts.id(),
                version, assets, status, commitNewFirst, newFiles, tagMessage)
                .withSavedMeanwhile(SavedMeanwhile.under(facts.root(), started));
        List<String> conflicted = GitRepo.parseStatus(status).getConflicted();
        if (!conflicted.isEmpty()) {
            log.warn("A merge or rebase is unfinished in this repository - in conflict: "
                    + String.join(", ", conflicted) + " - so the release was not committed: a "
                    + "commit now would record the conflict markers. Finish that first.");
            return new Outcome(null, log, false, null, done + ". Not committed: a merge is "
                    + "unfinished." + log.leftForLater(forLater(where), staging.commands()));
        }
        if (asks == null || !asks.commit(staging)) {
            return new Outcome(null, log, false, null, done + ". Not committed."
                    + log.leftForLater(forLater(where), staging.commands()));
        }
        List<List<String>> commands = staging.commands();
        for (int i = 0; i < commands.size(); i++) {
            List<String> command = commands.get(i);
            log.note("$ " + ReleaseRun.shown(command));
            String why;
            try {
                ProcessRunner.Outcome outcome = git.run(facts.root(), command,
                        GitRepo.TIMEOUT_MINUTES, null);
                log.ran(ReleaseRun.shown(command), outcome);
                why = GitRepo.explain(command.get(1), outcome.getExitCode(), outcome.getOutput());
            } catch (IOException cannotRun) {
                why = "git " + command.get(1) + " could not be started: " + cannotRun.getMessage();
            }
            if (why != null) {
                boolean isCommitted = "tag".equals(command.get(1));
                String failure = (isCommitted ? "The release is committed, but the tag " + tag
                        + " was not made: " : "The release is written, but git did not record "
                        + "it: ") + why + " When that is sorted out, run what was not run."
                        + log.leftForLater("Not run yet, in " + where + ":",
                                commands.subList(i, commands.size()));
                return new Outcome(failure, log, isCommitted, null, failure);
            }
        }
        String branch = staging.branch();
        List<String> first = staging.committedFirst();
        return new Outcome(null, log, true, tag, done + ", committed and tagged " + tag
                + (branch != null ? " on " + branch
                        : staging.onNoBranch() ? " on no branch (a detached HEAD)" : "")
                + (first.isEmpty() ? "" : ", after the project's " + ReleaseRun.described(first)
                        + " in a commit of " + (first.size() == 1 ? "its" : "their")
                        + " own (\"" + ReleaseRun.newFilesMessage(version) + "\")")
                + ". Nothing was pushed - when you are ready, in a terminal: "
                + "git push --follow-tags");
    }

    /** The line above the commands of a release that was not recorded. */
    private static String forLater(String where) {
        return "To record the release later, in " + where + ":";
    }
}

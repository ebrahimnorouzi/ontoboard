package de.fizkarlsruhe.ise.ontoboard.odk;

import de.fizkarlsruhe.ise.ontoboard.proc.ProcessRunner;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * How one of the project's own scripts would be run, and where.
 *
 * <p>The same division of labour as {@link MakeRun}: this decides the route and composes the
 * command, and something else executes it. Keeping the decision separate from the execution is
 * what makes it testable without launching anything, which for a class whose job is to run
 * arbitrary code is not a small point.
 *
 * <p><b>The container is the normal route, not the fallback.</b> Measured on a real ODK project,
 * all three of its scripts need something that exists only inside {@code obolibrary/odkfull} -
 * {@code /usr/bin/time}, {@code /tools/odk.py}, {@code amm}. Offering to run them on the host
 * would offer a failure.
 */
public final class ScriptRun {

    /**
     * Shorter than a build's 45 minutes.
     *
     * <p>A build is a known quantity that legitimately takes an hour. A script is arbitrary code
     * somebody has just chosen to run, so it gets a shorter leash on principle rather than on
     * evidence - fifteen minutes is longer than every script in the project this was measured
     * against needs, and short enough that a runaway nobody is watching does not hold a thread
     * for an afternoon.
     *
     * <p>Since 1.85.0 the Stop button kills a running script outright, so the timeout is the
     * backstop rather than the only way out. It still matters: the button needs somebody sitting
     * in front of it.
     */
    public static final long TIMEOUT_MINUTES = 15;

    /** Where a script would run. */
    public enum Route {
        /** Inside the project's own ODK image. The normal answer for a real ODK project. */
        IN_CONTAINER,

        /** In a native ODK environment the user has pointed OntoBoard at. */
        NATIVE,

        /** Directly, with the interpreter on this machine's PATH. */
        HOST,

        /** Nowhere, yet. */
        NOT_RUNNABLE
    }

    /** A decision: the route, the command, and what to say when there is no route. */
    public static final class Plan {
        private final Route route;
        private final List<String> command;
        private final String advice;

        Plan(Route route, List<String> command, String advice) {
            this.route = route;
            this.command = command == null ? null
                    : java.util.Collections.unmodifiableList(new ArrayList<String>(command));
            this.advice = advice;
        }

        public Route getRoute() {
            return route;
        }

        /** The command to run, or null when there is no route. */
        public List<String> getCommand() {
            return command;
        }

        /** What the user needs in order to run this, when they cannot. */
        public String getAdvice() {
            return advice;
        }

        /** The command as one line, which is what the user is shown before it runs. */
        public String asCommandLine() {
            if (command == null) {
                return "";
            }
            StringBuilder line = new StringBuilder();
            for (String part : command) {
                if (line.length() > 0) {
                    line.append(' ');
                }
                line.append(part.contains(" ") ? "\"" + part + "\"" : part);
            }
            return line.toString();
        }
    }

    /**
     * What running a script takes, found on this machine (1.157.0, N44): the plan, why the image
     * is not the project's own ODK when it runs in one that is not, or why it cannot run here.
     */
    public static final class Prepared {
        private final Plan plan;
        private final String imageNote;
        private final String refusal;

        public Prepared(Plan plan, String imageNote, String refusal) {
            this.plan = plan;
            this.imageNote = imageNote;
            this.refusal = refusal;
        }

        public Plan plan() {
            return plan;
        }

        /** Why the image is not the project's own ODK; null when it is, or there is none. */
        public String imageNote() {
            return imageNote;
        }

        /** Why it cannot run here, and what would let it; null when it can. */
        public String refusal() {
            return refusal;
        }
    }

    /** Asked to run {@code exit 0}, not to say their version. */
    private static final java.util.Set<String> SHELLS = new java.util.HashSet<String>(
            Arrays.asList("sh", "bash", "dash", "ash", "ksh", "mksh", "zsh"));

    private ScriptRun() {
    }

    /**
     * Whether this interpreter runs here (1.157.0, N44). A shell is asked to run
     * {@code exit 0}: Debian's and Ubuntu's {@code /bin/sh} is dash, which has no
     * {@code --version} and failed that probe, so a script was never offered the machine's own
     * route there. Any other interpreter is asked for its version.
     */
    public static boolean probe(String interpreter, ProcessRunner.Runner runner) {
        if (interpreter == null) {
            return false;
        }
        List<String> asked = SHELLS.contains(interpreter)
                ? Arrays.asList(interpreter, "-c", "exit 0")
                : Arrays.asList(interpreter, "--version");
        try {
            return runner.run(null, asked, 1, null).isSuccess();
        } catch (java.io.IOException notThere) {
            return false;
        } catch (RuntimeException notThere) {
            return false;
        }
    }

    /**
     * Finds where a script runs on this machine, and the command (1.157.0, N44): in the
     * project's image under a container runtime, else in the native ODK environment, else with
     * its interpreter here. It runs programs to find out, each given a minute, so it is called
     * off the event thread: the drop-down asked on it, and Protege stood still meanwhile.
     *
     * @param activationScript the native ODK environment's activation script, or null
     * @param runner           what runs the probes
     */
    public static Prepared prepare(ProjectScripts.Script script, File ontologyDirectory,
            List<String> arguments, File activationScript, ProcessRunner.Runner runner) {
        String runtime = MakeRun.containerRuntime(runner);
        // The image for this project that is on this machine, or none: a runtime handed a name
        // it does not have downloads it, five gigabytes, without a word.
        OdkImage.Choice image = runtime == null ? null
                : OdkImage.forProject(ontologyDirectory, OdkImage.probe(runtime, runner));
        String reference = image == null ? null : image.reference();
        // The interpreter is asked only when the machine's own route is the one left.
        boolean inTheContainer = reference != null
                && ProjectScripts.containerPathOf(script.getFile(), ontologyDirectory) != null;
        boolean onPath = !inTheContainer && activationScript == null
                && probe(script.getInterpreter(), runner);
        Plan plan = planFor(script, ontologyDirectory, runtime, activationScript, onPath,
                arguments, reference,
                reference == null ? OdkContainer.Host.unknown()
                        : OdkContainer.Host.detect(runtime, runner),
                reference == null ? null : passThroughRunSh());
        if (plan.getRoute() == Route.NOT_RUNNABLE) {
            // A runtime but no image: the image is the reason, and its note says what to do.
            return new Prepared(plan, null,
                    image != null && reference == null ? image.note() : plan.getAdvice());
        }
        // Why the image is not the project's own ODK, when it is not.
        return new Prepared(plan, plan.getRoute() == Route.IN_CONTAINER && image != null
                ? image.note() : null, null);
    }

    /**
     * The pass-through run.sh for the container, or null when it cannot be written: the script
     * then runs as it did before there was one.
     */
    private static File passThroughRunSh() {
        try {
            return OdkContainer.passThroughStub();
        } catch (RuntimeException cannotWrite) {
            return null;
        }
    }

    /**
     * How to run {@code script}, given what this machine has.
     *
     * <p>Container first, because that is where a real ODK project's scripts can actually run;
     * then a native ODK environment; then the host, which is the right answer only for a script
     * a project wrote for itself rather than one ODK supplied.
     *
     * <p>Everything this depends on is a parameter. It would be shorter to read the container
     * runtime and the native environment in here, but the native environment is a user
     * preference, and a decision that reads one silently cannot be tested without the machine
     * it is tested on leaking into the answer.
     *
     * @param ontologyDirectory the project's {@code src/ontology}
     * @param runtime the container runtime, or null when none answers
     * @param activationScript the native ODK environment's activation script, or null
     */
    public static Plan planFor(ProjectScripts.Script script, File ontologyDirectory,
            String runtime, File activationScript, boolean interpreterOnPath) {
        return planFor(script, ontologyDirectory, runtime, activationScript, interpreterOnPath,
                java.util.Collections.<String>emptyList());
    }

    /**
     * The same, with arguments for the script.
     *
     * <p>They are appended as separate elements of the command list, never joined into a string
     * for a shell to split again - so a path with a space in it arrives as one argument and a
     * semicolon in one cannot start a second command. The native route is the exception, because
     * it genuinely composes a shell line, and every argument is quoted there.
     */
    public static Plan planFor(ProjectScripts.Script script, File ontologyDirectory,
            String runtime, File activationScript, boolean interpreterOnPath,
            List<String> arguments) {
        return planFor(script, ontologyDirectory, runtime, activationScript, interpreterOnPath,
                arguments, MakeRun.DEFAULT_IMAGE, OdkContainer.Host.unknown(), null);
    }

    /**
     * The same, for a caller that is going to run the command: in the image chosen for the
     * project, on the machine as it is, and with a pass-through {@code run.sh}.
     *
     * <p>The two shorter forms decide the route and nothing else - they name the image without
     * a tag and know nothing of the machine. Whatever is actually run comes from this one.
     *
     * @param image            the ODK image, with its tag, that is on this machine
     *                         ({@link OdkImage#forProject}); null when none is, and then the
     *                         container is no route, because a runtime given an image it does
     *                         not have downloads it
     * @param host             the machine ({@link OdkContainer.Host#detect})
     * @param passThroughRunSh {@link OdkContainer#passThroughStub()}, mounted over the project's
     *                         run.sh so that a script saying {@code sh run.sh make ...} runs make
     *                         where it stands; null to mount nothing
     */
    public static Plan planFor(ProjectScripts.Script script, File ontologyDirectory,
            String runtime, File activationScript, boolean interpreterOnPath,
            List<String> arguments, String image, OdkContainer.Host host,
            File passThroughRunSh) {
        List<String> extra = arguments == null
                ? java.util.Collections.<String>emptyList() : arguments;
        if (script == null || !script.isRunnable()) {
            return new Plan(Route.NOT_RUNNABLE, null,
                    script == null ? "No script was chosen." : script.getWhyNotRunnable());
        }
        String inContainer = ProjectScripts.containerPathOf(script.getFile(), ontologyDirectory);

        if (runtime != null && !runtime.trim().isEmpty() && image != null
                && inContainer != null) {
            List<String> inside = new ArrayList<String>(
                    Arrays.asList(script.getInterpreter(), inContainer));
            inside.addAll(extra);
            List<String> command = MakeRun.containerCommandFor(runtime, ontologyDirectory,
                    image, host, inside);
            // Only over a run.sh that is there: a runtime asked to mount over a file that is
            // not makes one, and that one would be left in the project.
            if (passThroughRunSh != null && new File(ontologyDirectory, "run.sh").isFile()) {
                command = OdkContainer.withPassThroughRunSh(command, passThroughRunSh);
            }
            return new Plan(Route.IN_CONTAINER, command, null);
        }

        if (activationScript != null) {
            StringBuilder line = new StringBuilder(script.getInterpreter()).append(' ')
                    .append(Toolchain.quote(script.getFile().getAbsolutePath()));
            for (String argument : extra) {
                // Quoted, because this one route really does hand a string to a shell.
                line.append(' ').append(Toolchain.quote(argument));
            }
            return new Plan(Route.NATIVE,
                    Toolchain.nativeCommandFor(activationScript, line.toString()), null);
        }

        if (interpreterOnPath) {
            List<String> here = new ArrayList<String>(Arrays.asList(
                    script.getInterpreter(), script.getFile().getAbsolutePath()));
            here.addAll(extra);
            return new Plan(Route.HOST, here, null);
        }

        return new Plan(Route.NOT_RUNNABLE, null,
                "Nothing here can run " + script.getName() + ". It needs "
                        + script.getInterpreter() + ", and this machine has no container "
                        + "runtime, no native ODK environment, and no " + script.getInterpreter()
                        + " on PATH. A real ODK project's scripts usually need the ODK image "
                        + "itself - start Docker or Podman, or point OntoBoard at a native ODK "
                        + "environment under OntoBoard > Check requirements.");
    }

    /**
     * What to warn about before running, or null.
     *
     * <p>Only the line endings so far, and only because the failure they cause names the wrong
     * thing: a shell in a Linux container reading a script whose first line ends {@code \r}
     * reports "cannot execute: required file not found", which reads as a missing interpreter.
     * ODK's own documentation warns about it, and every script in the project this was measured
     * against has CRLF endings.
     */
    public static String warningFor(ProjectScripts.Script script, Route route) {
        if (script == null || !script.hasWindowsLineEndings()) {
            return null;
        }
        if (route != Route.IN_CONTAINER && route != Route.NATIVE) {
            return null;
        }
        return script.getName() + " has Windows line endings. A shell inside the container will "
                + "report \"cannot execute: required file not found\", which names the "
                + "interpreter rather than the real cause. Convert it to Unix endings first - "
                + "git's core.autocrlf is the usual reason it looks like this in a checkout.";
    }
}

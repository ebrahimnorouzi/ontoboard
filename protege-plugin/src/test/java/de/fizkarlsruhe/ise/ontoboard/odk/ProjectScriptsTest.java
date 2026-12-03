package de.fizkarlsruhe.ise.ontoboard.odk;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.proc.ProcessRunner;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Finding a project's own scripts, and working out what would run each one.
 *
 * <p>An ODK Makefile sets {@code SHELL = $(SCRIPTSDIR)/run-command.sh} when {@code ODK_DEBUG=yes},
 * so with debugging on every recipe line runs through one; OntoBoard's builds pass
 * {@code ODK_DEBUG=no} (1.157.0). And on a real project they are container-only - its three
 * scripts need
 * {@code /usr/bin/time}, {@code /tools/odk.py} and {@code amm}, none of which exists on a
 * developer's machine - so the interesting question is never "can we exec this here".
 */
class ProjectScriptsTest {

    /** A project laid out the way ODK lays one out. */
    private static File projectWith(File root, String... nameThenContent) throws Exception {
        File ontology = new File(new File(root, "src"), "ontology");
        File scripts = new File(new File(root, "src"), "scripts");
        assertTrue(ontology.mkdirs() && scripts.mkdirs());
        for (int at = 0; at < nameThenContent.length; at += 2) {
            Files.write(new File(scripts, nameThenContent[at]).toPath(),
                    nameThenContent[at + 1].getBytes(StandardCharsets.UTF_8));
        }
        return ontology;
    }

    // ---------- discovery ----------

    /** Scripts are found, in a stable order. */
    @Test
    void theScriptsAreListedInNameOrder(@TempDir File root) throws Exception {
        File ontology = projectWith(root,
                "zebra.sh", "#!/bin/sh\necho z\n",
                "alpha.py", "print('a')\n");

        List<ProjectScripts.Script> scripts = ProjectScripts.in(ontology);

        assertEquals(2, scripts.size());
        assertEquals("alpha.py", scripts.get(0).getName());
        assertEquals("zebra.sh", scripts.get(1).getName());
    }

    /** A project with no scripts directory has no scripts, and does not throw looking. */
    @Test
    void noScriptsDirectoryIsNotAnError(@TempDir File root) throws Exception {
        File ontology = new File(new File(root, "src"), "ontology");
        assertTrue(ontology.mkdirs());

        assertTrue(ProjectScripts.in(ontology).isEmpty());
        assertTrue(ProjectScripts.in(null).isEmpty());
    }

    /**
     * A Makefile that moves the directory is honoured.
     *
     * <p>Assuming {@code src/scripts} would tell a project that moved it that it has no
     * scripts, which is a confident wrong answer rather than a missing feature.
     */
    @Test
    void theMakefileCanMoveTheScriptsDirectory(@TempDir File root) throws Exception {
        File ontology = projectWith(root, "ignored.sh", "#!/bin/sh\n");
        File elsewhere = new File(root, "tools");
        assertTrue(elsewhere.mkdirs());
        Files.write(new File(elsewhere, "real.sh").toPath(),
                "#!/bin/sh\n".getBytes(StandardCharsets.UTF_8));
        Files.write(new File(ontology, "Makefile").toPath(),
                "SCRIPTSDIR = ../../tools\nall:\n\techo hi\n".getBytes(StandardCharsets.UTF_8));

        List<ProjectScripts.Script> scripts = ProjectScripts.in(ontology);

        assertEquals(1, scripts.size(), scripts.toString());
        assertEquals("real.sh", scripts.get(0).getName());
    }

    /** A SCRIPTSDIR built from other variables cannot be resolved, so the default is used. */
    @Test
    void anUnresolvableScriptsDirFallsBack(@TempDir File root) throws Exception {
        File ontology = projectWith(root, "here.sh", "#!/bin/sh\n");
        Files.write(new File(ontology, "Makefile").toPath(),
                "SCRIPTSDIR = $(ROOT)/scripts\n".getBytes(StandardCharsets.UTF_8));

        assertEquals("here.sh", ProjectScripts.in(ontology).get(0).getName());
    }

    // ---------- what would run it ----------

    /** A shebang wins, and the path in it is reduced to the program. */
    @Test
    void theShebangNamesTheInterpreter() {
        assertEquals("sh", ProjectScripts.interpreterFromShebang("#!/bin/sh"));
        assertEquals("bash", ProjectScripts.interpreterFromShebang("#!/usr/bin/bash -e"));
        assertNull(ProjectScripts.interpreterFromShebang("echo not a shebang"));
        assertNull(ProjectScripts.interpreterFromShebang(null));
    }

    /** {@code env} names the program in its argument, which is how most scripts are written. */
    @Test
    void envNamesTheProgramAfterIt() {
        assertEquals("python3", ProjectScripts.interpreterFromShebang("#!/usr/bin/env python3"));
        assertEquals("ruby", ProjectScripts.interpreterFromShebang("#!/usr/bin/env ruby"));
    }

    /** With no shebang, the extension decides - and only from a known table. */
    @Test
    void theExtensionDecidesWhenThereIsNoShebang(@TempDir File root) throws Exception {
        File ontology = projectWith(root,
                "update_repo.sh", "ROOTDIR=../..\n",
                "validate.sc", "import $ivy.`x`\n",
                "mystery.dat", "not a script\n");

        List<ProjectScripts.Script> scripts = ProjectScripts.in(ontology);

        assertEquals("amm", byName(scripts, "validate.sc").getInterpreter());
        assertEquals("sh", byName(scripts, "update_repo.sh").getInterpreter());

        ProjectScripts.Script mystery = byName(scripts, "mystery.dat");
        assertNull(mystery.getInterpreter());
        assertFalse(mystery.isRunnable());
        assertTrue(mystery.getWhyNotRunnable().contains("no #! line"),
                mystery.getWhyNotRunnable());
    }

    /**
     * Windows line endings are reported, because the failure they cause names the wrong thing.
     *
     * <p>A shell in a Linux container reading a script whose first line ends with a carriage
     * return says "cannot execute: required file not found" - which reads as a missing
     * interpreter, and costs an afternoon. Every script in the project this was measured
     * against has CRLF endings.
     */
    @Test
    void windowsLineEndingsAreReported(@TempDir File root) throws Exception {
        File ontology = projectWith(root,
                "crlf.sh", "#!/bin/sh\r\necho hi\r\n",
                "unix.sh", "#!/bin/sh\necho hi\n");

        assertTrue(byName(ProjectScripts.in(ontology), "crlf.sh").hasWindowsLineEndings());
        assertFalse(byName(ProjectScripts.in(ontology), "unix.sh").hasWindowsLineEndings());
    }

    // ---------- the container path ----------

    /** A script under the repository root becomes a path the container can see. */
    @Test
    void aScriptBecomesAContainerPath(@TempDir File root) throws Exception {
        File ontology = projectWith(root, "x.sh", "#!/bin/sh\n");
        File script = new File(new File(new File(root, "src"), "scripts"), "x.sh");

        assertEquals("/work/src/scripts/x.sh",
                ProjectScripts.containerPathOf(script, ontology));
    }

    /**
     * A script outside the mount has no container path, and gets null rather than a guess.
     *
     * <p>A path the container cannot see fails inside it with a message about the file, which
     * sends somebody looking for a missing script rather than at the mount.
     */
    @Test
    void aScriptOutsideTheMountHasNoContainerPath(@TempDir File root) throws Exception {
        File ontology = projectWith(root, "x.sh", "#!/bin/sh\n");
        File outside = new File(root.getParentFile(), "elsewhere.sh");

        assertNull(ProjectScripts.containerPathOf(outside, ontology));
        assertNull(ProjectScripts.containerPathOf(null, ontology));
        assertNull(ProjectScripts.containerPathOf(new File("x.sh"), null));
    }

    /**
     * A path that climbs out of the mount is refused, however it is written.
     *
     * <p>{@code <root>/../elsewhere/x.sh} begins with the root's own text, so comparing the
     * paths as written accepts it and composes {@code /work/../elsewhere/x.sh} - a path the
     * container cannot see, for which it reports a missing file rather than a missing mount.
     */
    @Test
    void aPathThatClimbsOutOfTheMountIsRefused(@TempDir File root) throws Exception {
        File ontology = projectWith(root, "x.sh", "#!/bin/sh");
        File climbing = new File(root, ".." + File.separator + "elsewhere" + File.separator
                + "x.sh");

        assertNull(ProjectScripts.containerPathOf(climbing, ontology));
    }

    /**
     * A sibling directory whose name starts with the root's is refused.
     *
     * <p>Root {@code .../p} and script {@code .../p-backup/x.sh}: a bare prefix test accepts it
     * and yields {@code /work/-backup/x.sh}.
     */
    @Test
    void aSiblingWithALongerNameIsRefused(@TempDir File root) throws Exception {
        File project = new File(root, "p");
        File ontology = projectWith(project, "x.sh", "#!/bin/sh");
        File sibling = new File(new File(root, "p-backup"), "x.sh");

        assertNull(ProjectScripts.containerPathOf(sibling, ontology));
    }

    /**
     * The container path has no {@code ..} in it, because the user has to read the command.
     *
     * <p>A real project declares {@code SCRIPTSDIR = ../scripts}, which would otherwise reach
     * the confirmation dialog as {@code /work/src/ontology/../scripts/run-command.sh}.
     */
    @Test
    void theContainerPathIsTidy(@TempDir File root) throws Exception {
        File ontology = projectWith(root, "run-command.sh", "#!/bin/sh");
        Files.write(new File(ontology, "Makefile").toPath(),
                "SCRIPTSDIR = ../scripts\n".getBytes(StandardCharsets.UTF_8));
        ProjectScripts.Script script = ProjectScripts.in(ontology).get(0);

        String path = ProjectScripts.containerPathOf(script.getFile(), ontology);

        assertEquals("/work/src/scripts/run-command.sh", path);
    }

    // ---------- the route ----------

    /** With a container runtime, the script runs in the project's image. */
    @Test
    void theContainerIsTheNormalRoute(@TempDir File root) throws Exception {
        File ontology = projectWith(root, "update_repo.sh", "ROOTDIR=../..\n");
        ProjectScripts.Script script = ProjectScripts.in(ontology).get(0);

        ScriptRun.Plan plan = ScriptRun.planFor(script, ontology, "docker", null, false);

        assertEquals(ScriptRun.Route.IN_CONTAINER, plan.getRoute());
        assertTrue(plan.getCommand().contains("docker"), plan.asCommandLine());
        assertTrue(plan.getCommand().contains("/work/src/scripts/update_repo.sh"),
                plan.asCommandLine());
        assertTrue(plan.asCommandLine().contains("-w /work/src/ontology"),
                "the working directory the project's own wrapper uses: " + plan.asCommandLine());
    }

    /**
     * A script that says {@code sh run.sh make ...} - a release script does, line after line -
     * cannot start Docker from inside the container. For that run the project's run.sh is
     * covered by one that runs what it is given, and the image is the one chosen for the project.
     */
    @Test
    void inTheContainerAScriptGetsAPassThroughRunSh(@TempDir File root) throws Exception {
        File ontology = projectWith(root, "release.sh", "sh run.sh make prepare_release\n");
        Files.write(new File(ontology, "run.sh").toPath(),
                "#!/bin/sh\n".getBytes(StandardCharsets.UTF_8));
        File stub = new File(root, "run-passthrough.sh");
        ProjectScripts.Script script = ProjectScripts.in(ontology).get(0);

        ScriptRun.Plan plan = ScriptRun.planFor(script, ontology, "docker", null, false,
                Collections.<String>emptyList(), "obolibrary/odkfull:v1.6.1",
                OdkContainer.Host.unknown(), stub);

        assertEquals(ScriptRun.Route.IN_CONTAINER, plan.getRoute());
        assertTrue(plan.getCommand().contains(stub.getAbsolutePath().replace('\\', '/')
                + ":/work/src/ontology/run.sh:ro"), plan.asCommandLine());
        assertTrue(plan.getCommand().contains("obolibrary/odkfull:v1.6.1"),
                plan.asCommandLine());
        assertEquals("/work/src/scripts/release.sh",
                plan.getCommand().get(plan.getCommand().size() - 1));
    }

    /** A runtime makes what it is asked to mount over: a project without run.sh gains none. */
    @Test
    void aProjectWithoutRunShGetsNothingMountedOverIt(@TempDir File root) throws Exception {
        File ontology = projectWith(root, "x.sh", "#!/bin/sh\n");
        ProjectScripts.Script script = ProjectScripts.in(ontology).get(0);

        ScriptRun.Plan plan = ScriptRun.planFor(script, ontology, "docker", null, false,
                Collections.<String>emptyList(), "obolibrary/odkfull:v1.6.1",
                OdkContainer.Host.unknown(), new File(root, "run-passthrough.sh"));

        assertEquals(ScriptRun.Route.IN_CONTAINER, plan.getRoute());
        assertFalse(plan.asCommandLine().contains("run.sh:ro"), plan.asCommandLine());
    }

    /** Without an image on the machine the container is no route: nothing is downloaded. */
    @Test
    void withoutAnImageTheContainerIsNoRoute(@TempDir File root) throws Exception {
        File ontology = projectWith(root, "x.sh", "#!/bin/sh\n");
        ProjectScripts.Script script = ProjectScripts.in(ontology).get(0);

        ScriptRun.Plan plan = ScriptRun.planFor(script, ontology, "docker", null, true,
                Collections.<String>emptyList(), null, OdkContainer.Host.unknown(), null);

        assertEquals(ScriptRun.Route.HOST, plan.getRoute());
    }

    /** With nothing at all, the refusal says what to install rather than failing later. */
    @Test
    void withNothingAvailableItRefusesAndAdvises(@TempDir File root) throws Exception {
        File ontology = projectWith(root, "x.sh", "#!/bin/sh\n");
        ProjectScripts.Script script = ProjectScripts.in(ontology).get(0);

        ScriptRun.Plan plan = ScriptRun.planFor(script, ontology, null, null, false);

        assertEquals(ScriptRun.Route.NOT_RUNNABLE, plan.getRoute());
        assertNull(plan.getCommand());
        assertNotNull(plan.getAdvice());
        assertTrue(plan.getAdvice().contains("Check requirements"), plan.getAdvice());
    }

    /**
     * Without a container, a native ODK environment runs it.
     *
     * <p>ODK supports a native environment on Linux and macOS, and a user who installed one
     * should not be told to start Docker.
     */
    @Test
    void theNativeEnvironmentIsTheSecondChoice(@TempDir File root) throws Exception {
        File ontology = projectWith(root, "x.sh", "#!/bin/sh\n");
        File bin = new File(new File(root, "odkenv"), "bin");
        assertTrue(bin.mkdirs());
        File activation = new File(bin, "activate-odk-environment.sh");
        Files.write(activation.toPath(), "export PATH\n".getBytes(StandardCharsets.UTF_8));
        ProjectScripts.Script script = ProjectScripts.in(ontology).get(0);

        ScriptRun.Plan plan = ScriptRun.planFor(script, ontology, null, activation, false);

        assertEquals(ScriptRun.Route.NATIVE, plan.getRoute());
        assertTrue(plan.asCommandLine().contains("x.sh"), plan.asCommandLine());
    }

    /** The host is last, and only with the interpreter actually on PATH. */
    @Test
    void theHostIsTheLastChoice(@TempDir File root) throws Exception {
        File ontology = projectWith(root, "x.sh", "#!/bin/sh\n");
        ProjectScripts.Script script = ProjectScripts.in(ontology).get(0);

        ScriptRun.Plan plan = ScriptRun.planFor(script, ontology, null, null, true);

        assertEquals(ScriptRun.Route.HOST, plan.getRoute());
        assertEquals("sh", plan.getCommand().get(0));
        assertEquals(2, plan.getCommand().size(), plan.asCommandLine());
    }

    /**
     * The decision reads nothing but its arguments.
     *
     * <p>It would be shorter to look the native environment up inside {@code planFor}, but it
     * lives in a user preference, and then this machine's settings would decide what the test
     * asserts.
     */
    @Test
    void theDecisionDependsOnNothingAmbient(@TempDir File root) throws Exception {
        File ontology = projectWith(root, "x.sh", "#!/bin/sh\n");
        ProjectScripts.Script script = ProjectScripts.in(ontology).get(0);

        for (int repeat = 0; repeat < 2; repeat++) {
            assertEquals(ScriptRun.Route.NOT_RUNNABLE,
                    ScriptRun.planFor(script, ontology, null, null, false).getRoute());
        }
    }

    /** A script nothing can interpret is refused before any route is considered. */
    @Test
    void anUninterpretableScriptIsRefused(@TempDir File root) throws Exception {
        File ontology = projectWith(root, "mystery.dat", "x\n");
        ProjectScripts.Script script = ProjectScripts.in(ontology).get(0);

        assertEquals(ScriptRun.Route.NOT_RUNNABLE,
                ScriptRun.planFor(script, ontology, "docker", null, true).getRoute());
    }

    /** The CRLF warning fires for the container, where it actually bites. */
    @Test
    void theLineEndingWarningIsForTheContainer(@TempDir File root) throws Exception {
        File ontology = projectWith(root, "crlf.sh", "#!/bin/sh\r\n");
        ProjectScripts.Script script = ProjectScripts.in(ontology).get(0);

        assertNotNull(ScriptRun.warningFor(script, ScriptRun.Route.IN_CONTAINER));
        assertTrue(ScriptRun.warningFor(script, ScriptRun.Route.IN_CONTAINER)
                .contains("required file not found"));
        assertNull(ScriptRun.warningFor(script, ScriptRun.Route.HOST),
                "a Windows host runs a CRLF script perfectly well");
    }

    /** A script's timeout is shorter than a build's, because nothing can cancel it yet. */
    @Test
    void aScriptGetsAShorterLeashThanABuild() {
        assertTrue(ScriptRun.TIMEOUT_MINUTES < MakeRun.TIMEOUT_MINUTES,
                "arbitrary code must not hold a thread as long as a known build may");
    }

    private static ProjectScripts.Script byName(List<ProjectScripts.Script> scripts, String name) {
        for (ProjectScripts.Script script : scripts) {
            if (name.equals(script.getName())) {
                return script;
            }
        }
        throw new AssertionError(name + " not among " + scripts);
    }

    // ---------- what each is for (1.157.0, F5) ----------

    private static final String TIDY = "#!/bin/sh\n"
            + "# Sorts the term list. Run it before a release.\n#\n# Usage: sh tidy.sh\n"
            + "set -e\nsort terms.txt\n";

    /** A script's header comment, under its #! line, says what it is for. */
    @Test
    void aScriptSaysWhatItIsForInItsHeader(@TempDir File root) throws Exception {
        ProjectScripts.Script tidy = ProjectScripts.in(projectWith(root, "tidy.sh", TIDY)).get(0);

        assertEquals("Sorts the term list. Run it before a release.\n\nUsage: sh tidy.sh",
                tidy.about());
        assertFalse(tidy.odks());
        assertTrue(tidy.isRunnable());
    }

    /** The list shows the header's first sentence; a header with none, its first line. */
    @Test
    void theListShowsTheFirstSentence(@TempDir File root) throws Exception {
        File ontology = projectWith(root, "tidy.sh", TIDY,
                "plain.py", "#!/usr/bin/env python3\n# Counts the classes\nprint(1)\n");

        List<ProjectScripts.Script> scripts = ProjectScripts.in(ontology);

        assertEquals("Counts the classes", byName(scripts, "plain.py").purpose());
        assertEquals("Sorts the term list.", byName(scripts, "tidy.sh").purpose());
    }

    @Test
    void aScriptWithoutAHeaderSaysHowToGiveItOne(@TempDir File root) throws Exception {
        ProjectScripts.Script bare = ProjectScripts.in(projectWith(root, "bare.sh",
                "#!/bin/sh\necho hi\n")).get(0);

        assertEquals("No description yet", bare.purpose());
        assertTrue(bare.about().contains("a comment at the top, under the #! line"), bare.about());
    }

    /** ODK's own carry no comment: OntoBoard says what each is, by its name. */
    @Test
    void odksOwnScriptsAreSaidAsSuch(@TempDir File root) throws Exception {
        File ontology = projectWith(root,
                "run-command.sh", "#!/bin/sh\nODK_DEBUG_FILE=${ODK_DEBUG_FILE:-debug.log}\n"
                        + "/usr/bin/time /bin/sh \"$@\"\n",
                "update_repo.sh", "#!/bin/sh\nexec /tools/odk.py update\n",
                "validate_id_ranges.sc", "import java.io.File\n");

        List<ProjectScripts.Script> scripts = ProjectScripts.in(ontology);

        for (ProjectScripts.Script script : scripts) {
            assertTrue(script.odks(), script.getName());
        }
        assertTrue(byName(scripts, "run-command.sh").purpose().startsWith("ODK's debugging shell"));
        assertTrue(byName(scripts, "update_repo.sh").purpose().startsWith("ODK's repository update"));
        assertTrue(byName(scripts, "validate_id_ranges.sc").purpose()
                .startsWith("ODK's check of the ID ranges"));
    }

    /** ODK's debugging shell is make's, one recipe line at a time: not offered to Run. */
    @Test
    void runCommandIsNotRunOnItsOwn(@TempDir File root) throws Exception {
        ProjectScripts.Script shell = ProjectScripts.in(projectWith(root, "run-command.sh",
                "#!/bin/sh\n/usr/bin/time /bin/sh \"$@\"\n")).get(0);

        assertFalse(shell.isRunnable());
        assertTrue(shell.getWhyNotRunnable().contains("ODK_DEBUG"), shell.getWhyNotRunnable());
    }

    /** A project's own header wins over ODK's text, for a script that kept ODK's name. */
    @Test
    void aScriptsOwnHeaderWinsOverOdksText(@TempDir File root) throws Exception {
        ProjectScripts.Script update = ProjectScripts.in(projectWith(root, "update_repo.sh",
                "#!/bin/sh\n# Pulls the shared terms.\ngit pull\n")).get(0);

        assertEquals("Pulls the shared terms.", update.purpose());
    }

    // ---------- finding the route, off the event thread (1.157.0, N44) ----------

    /** A machine made in the test: what it was asked, and the commands it answers. */
    private static ProcessRunner.Runner answering(final List<List<String>> asked,
            final String... answers) {
        return (directory, command, minutes, sink) -> {
            asked.add(command);
            boolean answered = Arrays.asList(answers).contains(String.join(" ", command));
            return new ProcessRunner.Outcome(answered ? 0 : 1, Collections.<String>emptyList(),
                    false);
        };
    }

    /**
     * A shell is asked to run "exit 0", never --version: Debian's and Ubuntu's /bin/sh is dash,
     * which has no --version, so the machine's own route was never offered there (N44).
     */
    @Test
    void aShellIsProbedByRunningIt() {
        List<List<String>> asked = new ArrayList<List<String>>();
        assertTrue(ScriptRun.probe("sh", answering(asked, "sh -c exit 0")), "dash answers this");
        assertTrue(ScriptRun.probe("bash", answering(asked, "bash -c exit 0")));
        assertTrue(ScriptRun.probe("python3", answering(asked, "python3 --version")));
        assertFalse(ScriptRun.probe("perl", answering(asked)), "nothing answers");

        assertEquals(Arrays.asList("sh", "-c", "exit 0"), asked.get(0));
        assertEquals(Arrays.asList("python3", "--version"), asked.get(2));
    }

    /**
     * The route is found with the runner given - by whoever calls it, off the event thread - and
     * a machine with nothing but a shell runs a shell script there.
     */
    @Test
    void theRouteIsFoundWithTheRunnerItIsGiven(@TempDir File root) throws Exception {
        File ontology = projectWith(root, "tidy.sh", "#!/bin/sh\necho tidy\n");
        ProjectScripts.Script tidy = ProjectScripts.in(ontology).get(0);
        List<List<String>> asked = new ArrayList<List<String>>();

        ScriptRun.Prepared here = ScriptRun.prepare(tidy, ontology, Arrays.asList("one"), null,
                answering(asked, "sh -c exit 0"));

        assertNull(here.refusal());
        assertEquals(ScriptRun.Route.HOST, here.plan().getRoute());
        assertEquals(Arrays.asList("sh", tidy.getFile().getAbsolutePath(), "one"),
                here.plan().getCommand());
        assertTrue(asked.contains(Arrays.asList("sh", "-c", "exit 0")), asked.toString());

        ScriptRun.Prepared nowhere = ScriptRun.prepare(tidy, ontology,
                Collections.<String>emptyList(), null, answering(asked));
        assertEquals(ScriptRun.Route.NOT_RUNNABLE, nowhere.plan().getRoute());
        assertTrue(nowhere.refusal().contains("Nothing here can run tidy.sh"), nowhere.refusal());
    }

    /** .gitkeep and its like are not scripts. */
    @Test
    void hiddenFilesAreLeftOut(@TempDir File root) throws Exception {
        List<ProjectScripts.Script> scripts = ProjectScripts.in(projectWith(root,
                ".gitkeep", "", "a.sh", "#!/bin/sh\n"));

        assertEquals(1, scripts.size());
        assertEquals("a.sh", scripts.get(0).getName());
    }
}

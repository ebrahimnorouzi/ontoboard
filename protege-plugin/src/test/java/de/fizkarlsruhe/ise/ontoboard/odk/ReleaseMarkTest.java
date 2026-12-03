package de.fizkarlsruhe.ise.ontoboard.odk;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.odk.seed.Goldens;
import de.fizkarlsruhe.ise.ontoboard.proc.ProcessRunner;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The mark a release leaves beside the edit file while it has its copy of what it may rewrite
 * (finding 6 of the 1.156.0 review, N58, 1.157.0): written with the copy, taken away however the
 * release ends, and never committed. Only Protégé closing during the release leaves it, for the
 * next start to ask about.
 */
class ReleaseMarkTest {

    private static final String RELEASED = "Prefix(:=<https://example.org/eggboil/>)\n"
            + "Ontology(<https://example.org/eggboil/eggboil.owl>\nDeclaration(Class(:Egg))\n)\n";

    @TempDir
    File temp;

    private File root;
    private File edit;
    private boolean buildFails;
    private final List<ReleaseRun.Staging> asked = new ArrayList<ReleaseRun.Staging>();

    /** What the mark said while ODK built, whether its release ran then, and its copy was there. */
    private ReleaseSnapshot.Mark seen;
    private boolean runningThen;
    private boolean copyThen;

    @BeforeEach
    void anOdkProject() throws IOException {
        root = new File(temp, "eggboil");
        for (Map.Entry<String, byte[]> file : Goldens.seedTree("eggboil").entrySet()) {
            File target = new File(root, file.getKey());
            Files.createDirectories(target.getParentFile().toPath());
            Files.write(target.toPath(), file.getValue());
        }
        assertTrue(new File(root, ".git").mkdir(), "a repository, as Create leaves it");
        edit = new File(root, "src/ontology/eggboil-edit.owl");
    }

    private File mark() {
        return ReleaseSnapshot.markBeside(edit);
    }

    private static ProcessRunner.Outcome ok(String... lines) {
        return new ProcessRunner.Outcome(0, Arrays.asList(lines), false);
    }

    /** ODK: looks at the mark while it builds, then writes the release file - or fails. */
    private OdkRelease.Odk odk() {
        return new OdkRelease.Odk() {
            @Override
            public ProcessRunner.Outcome run(List<String> command, boolean passThroughRunSh)
                    throws IOException {
                if (command.contains("show_release_assets")) {
                    return ok("../../eggboil.owl");
                }
                if (command.contains("clean")) {
                    return ok();
                }
                seen = ReleaseSnapshot.Mark.read(mark());
                runningThen = ReleaseSnapshot.isRunning(mark());
                copyThen = seen != null && seen.copy().isDirectory();
                if (buildFails) {
                    return new ProcessRunner.Outcome(2, Collections.singletonList(
                            "make: *** [Makefile:124: reason_test] Error 1"), false);
                }
                Files.write(new File(root, "eggboil.owl").toPath(),
                        RELEASED.getBytes(StandardCharsets.UTF_8));
                return ok("Release files are now in ../..");
            }

            @Override
            public String shown(List<String> command, boolean passThroughRunSh) {
                return String.join(" ", command);
            }
        };
    }

    /** git: lists what is new while the release runs - its mark among it, as git would. */
    private ProcessRunner.Runner git() {
        return new ProcessRunner.Runner() {
            @Override
            public ProcessRunner.Outcome run(File workingDirectory, List<String> command,
                    long timeoutMinutes, ProcessRunner.Sink sink) {
                if (command.contains("status")) {
                    return ok("## main", "?? eggboil.owl", "?? src/ontology/eggboil-extra.owl",
                            "?? src/ontology/" + ReleaseSnapshot.MARK);
                }
                return command.contains("--version") ? ok("git version 2.47.0") : ok();
            }
        };
    }

    /** A release that commits the project's new files first, as git lists them after the build. */
    private OdkRelease.Outcome release() {
        return OdkRelease.run(new OdkRelease.Request(edit, "1.0.0",
                VersionIriShape.of(VersionIriShape.Kind.ODK), false, true, false, true), odk(),
                git(), new OdkRelease.Asks() {
                    @Override
                    public boolean commit(ReleaseRun.Staging staging) {
                        asked.add(staging);
                        return true;
                    }
                });
    }

    /** While the release runs its mark says its version, when it began and where its copy is. */
    @Test
    void theMarkIsWrittenWithTheCopyAndGoneAtTheEnd() {
        long before = System.currentTimeMillis();

        OdkRelease.Outcome outcome = release();

        assertTrue(outcome.isOk(), outcome.getFailure());
        assertNotNull(seen, "beside the edit file while ODK built");
        assertEquals("1.0.0", seen.version());
        assertTrue(seen.started() >= before && seen.started() <= System.currentTimeMillis(),
                "when it began: " + seen.started());
        assertEquals(edit.getAbsoluteFile(), seen.editFile().getAbsoluteFile());
        assertTrue(copyThen, "naming its copy, there then");
        assertTrue(runningThen, "its release running, so nothing asks about it");
        assertFalse(mark().exists(), "gone at the end");
        assertFalse(ReleaseSnapshot.isRunning(mark()));
    }

    /** A release that stops takes its mark away: it ended, and said what its run had changed. */
    @Test
    void aStoppedReleaseTakesItsMarkAway() {
        buildFails = true;

        OdkRelease.Outcome outcome = release();

        assertFalse(outcome.isOk());
        assertNotNull(seen, "there while ODK built");
        assertFalse(mark().exists(), "gone when it stopped");
        assertFalse(ReleaseSnapshot.isRunning(mark()));
    }

    /** The commit never takes the mark: not with the new files first, nor said as left out. */
    @Test
    void theMarkIsNeverStaged() {
        OdkRelease.Outcome outcome = release();

        assertTrue(outcome.isOk(), outcome.getFailure());
        assertEquals(1, asked.size());
        ReleaseRun.Staging staging = asked.get(0);
        assertEquals(Collections.singletonList("src/ontology/eggboil-extra.owl"),
                staging.committedFirst(), "the project's new file goes first, and only it");
        for (List<String> command : staging.commands()) {
            assertFalse(command.toString().contains(ReleaseSnapshot.MARK), command.toString());
        }
        assertFalse(staging.leftOut().toString().contains(ReleaseSnapshot.MARK),
                "nor said to be left out: " + staging.leftOut());
    }
}

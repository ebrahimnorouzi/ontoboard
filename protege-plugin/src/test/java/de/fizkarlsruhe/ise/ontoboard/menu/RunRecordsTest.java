package de.fizkarlsruhe.ise.ontoboard.menu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * C6 (1.159.0), N2: Build and Release keep their last result per project, in the person's
 * preferences, for the next step's "failing check".
 */
class RunRecordsTest {

    @TempDir
    File folder;

    private final Map<String, String> kept = new HashMap<String, String>();
    private final RunRecords records = new RunRecords(new RunRecords.Store() {
        @Override
        public String get(String key) {
            String value = kept.get(key);
            return value == null ? "" : value;
        }

        @Override
        public void put(String key, String value) {
            kept.put(key, value);
        }
    });

    /** A project at the end of the guide's path, so the next step is after it. */
    private static Guide.Facts finished() {
        Guide.Facts facts = new Guide.Facts();
        facts.inProject = true;
        facts.hasRequirements = true;
        facts.patterns = 1;
        facts.importModules = 2;
        facts.ownClasses = 10;
        facts.ownTests = 3;
        facts.releases = 2;
        facts.gitRepository = true;
        return facts;
    }

    private ProjectState.Step nextAfter(File root) {
        return ProjectState.builder(finished()).lastBuild(records.last(root,
                RunRecords.Run.BUILD)).lastRelease(records.last(root, RunRecords.Run.RELEASE))
                .make().next();
    }

    @Test
    void aFailedBuildIsTheNextStepsFailingCheck() {
        records.record(folder, RunRecords.Run.BUILD, "test", false,
                Arrays.asList("owldef-self-import-violation.sparql"), 1000L);

        ProjectState.Step step = nextAfter(folder);

        assertEquals(ProjectState.Kind.FAILED_BUILD, step.getKind());
        assertTrue(step.getWords().contains("owldef-self-import-violation.sparql"),
                step.getWords());
    }

    @Test
    void aLaterGreenBuildOfTheSameTargetClearsIt() {
        records.record(folder, RunRecords.Run.BUILD, "test", false, Arrays.asList("make test"),
                1000L);
        records.record(folder, RunRecords.Run.BUILD, "test", true,
                Collections.<String>emptyList(), 2000L);

        ProjectState.LastRun last = records.last(folder, RunRecords.Run.BUILD);

        assertNotNull(last);
        assertTrue(last.isSucceeded());
        assertEquals(2000L, last.getTime());
        assertEquals(ProjectState.Kind.NONE, nextAfter(folder).getKind());
    }

    @Test
    void aGreenRunOfAnotherTargetLeavesTheFailure() {
        records.record(folder, RunRecords.Run.BUILD, "test", false, Arrays.asList("make test"),
                1000L);
        records.record(folder, RunRecords.Run.BUILD, "help", true,
                Collections.<String>emptyList(), 2000L);

        ProjectState.LastRun last = records.last(folder, RunRecords.Run.BUILD);

        assertFalse(last.isSucceeded());
        assertEquals(Arrays.asList("make test"), last.getFailed());
    }

    @Test
    void aFailedReleaseIsKeptApartFromTheBuilds() {
        records.record(folder, RunRecords.Run.RELEASE, "release", false,
                Collections.<String>emptyList(), 1000L);

        assertNull(records.last(folder, RunRecords.Run.BUILD));
        assertEquals(ProjectState.Kind.FAILED_RELEASE, nextAfter(folder).getKind());
    }

    @Test
    void eachProjectHasItsOwnRecord() throws IOException {
        File other = new File(folder, "other");
        assertTrue(other.mkdirs());
        records.record(folder, RunRecords.Run.BUILD, "test", false, Arrays.asList("make test"),
                1000L);

        assertNull(records.last(other, RunRecords.Run.BUILD));
        assertTrue(RunRecords.keyOf(new File(folder, "a/very/long/path/to/a/project/folder"
                + "/that/goes/on/and/on/and/on/for/quite/a/while/longer/still"),
                RunRecords.Run.RELEASE).length() <= RunRecords.MAX_KEY);
    }

    /** A Build's record names the checks ROBOT said failed, as the transcript has them. */
    @Test
    void aBuildsRecordNamesTheChecksThatFailed() throws IOException {
        File edit = new File(folder, "src/ontology/pizza-edit.owl");
        assertTrue(edit.getParentFile().mkdirs());
        assertTrue(edit.createNewFile());
        OperationResult failed = OperationResult.of("Build").note("robot verify ...")
                .note("FAIL Rule ../sparql/owldef-self-import-violation.sparql: 1 violation(s)")
                .note("term,label").note("http://x/A,a")
                .failed("make test failed.").build();
        OperationResult passed = OperationResult.of("Build").note("all done").build();

        records.recordBuild(edit, "test", failed, 1000L);
        ProjectState.LastRun red = records.last(folder, RunRecords.Run.BUILD);
        records.recordBuild(edit, "test", passed, 2000L);
        ProjectState.LastRun green = records.last(folder, RunRecords.Run.BUILD);

        assertNotNull(red, "kept for the project around the edit file");
        assertEquals(Arrays.asList("owldef-self-import-violation.sparql"), red.getFailed());
        assertTrue(green.isSucceeded());
    }

    /** E1 (M1): a run the person stopped says nothing about the project, so it is not kept. */
    @Test
    void aStoppedRunIsNotKept() throws IOException {
        File edit = new File(folder, "src/ontology/pizza-edit.owl");
        assertTrue(edit.getParentFile().mkdirs());
        assertTrue(edit.createNewFile());
        OperationResult passed = OperationResult.of("Build").note("all done").build();
        OperationResult stopped = OperationResult.of("Build").failed("Stopped.").build();

        records.recordBuild(edit, "test", passed, 1000L, false);
        records.recordBuild(edit, "test", stopped, 2000L, true);
        records.recordRelease(edit, stopped, 3000L, true);

        ProjectState.LastRun build = records.last(folder, RunRecords.Run.BUILD);
        assertTrue(build != null && build.isSucceeded() && build.getTime() == 1000L,
                "the green Build stays: " + build);
        assertNull(records.last(folder, RunRecords.Run.RELEASE), "no Release kept");
    }
}

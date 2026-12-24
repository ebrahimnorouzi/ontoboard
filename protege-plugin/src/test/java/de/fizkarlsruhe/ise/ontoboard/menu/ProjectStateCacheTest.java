package de.fizkarlsruhe.ise.ontoboard.menu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * C6 (1.159.0), N1: the state is worked out off the event thread and kept until something it
 * reads changes - the ontology, the edit file, git's index or HEAD.
 */
class ProjectStateCacheTest {

    @TempDir
    File root;

    private static ProjectState state() {
        return ProjectState.builder(new Guide.Facts()).make();
    }

    @Test
    void theSameKeyIsWorkedOutOnce() {
        ProjectStateCache cache = new ProjectStateCache(Runnable::run, Runnable::run);
        AtomicInteger runs = new AtomicInteger();
        Supplier<ProjectState> source = () -> {
            runs.incrementAndGet();
            return state();
        };
        List<ProjectState> told = new ArrayList<ProjectState>();

        cache.get(Arrays.asList("a", 1L), source, told::add);
        cache.get(Arrays.asList("a", 1L), source, told::add);
        cache.get(Arrays.asList("a", 2L), source, told::add);

        assertEquals(2, runs.get());
        assertEquals(3, told.size());
        assertSame(told.get(0), told.get(1));
    }

    @Test
    void theKeyChangesWithTheEditFileAndGit() throws IOException {
        File edit = new File(root, "src/ontology/pizza-edit.owl");
        edit.getParentFile().mkdirs();
        Files.write(edit.toPath(), "x".getBytes("UTF-8"));
        File git = new File(root, ".git");
        git.mkdirs();
        File index = new File(git, "index");
        Files.write(index.toPath(), "i".getBytes("UTF-8"));
        Files.write(new File(git, "HEAD").toPath(), "ref: refs/heads/main\n".getBytes("UTF-8"));

        Object first = ProjectStateCache.keyOf(edit, 7L);
        Object same = ProjectStateCache.keyOf(edit, 7L);
        Object edited = ProjectStateCache.keyOf(edit, 8L);
        assertTrue(index.setLastModified(index.lastModified() + 5000L));
        Object staged = ProjectStateCache.keyOf(edit, 7L);
        assertTrue(edit.setLastModified(edit.lastModified() + 5000L));
        Object saved = ProjectStateCache.keyOf(edit, 7L);

        assertEquals(first, same);
        assertTrue(!first.equals(edited), "an edit");
        assertTrue(!first.equals(staged), "git's index");
        assertTrue(!staged.equals(saved), "the edit file");
    }

    /**
     * N6 (found with Claude in a probe): a test written by Write a test from a question..., the
     * requirements, or an import module change what the questions and the guide read, with no
     * edit to the ontology and no commit - so they change the key.
     */
    @Test
    void aTestARequirementOrAnImportWrittenChangesTheKey() throws IOException {
        File edit = new File(root, "src/ontology/pizza-edit.owl");
        edit.getParentFile().mkdirs();
        Files.write(edit.toPath(), "x".getBytes("UTF-8"));

        Object before = ProjectStateCache.keyOf(edit, 7L);
        File sparql = new File(root, "src/sparql");
        sparql.mkdirs();
        File test = new File(sparql, "cq3_which_pizzas_are_spicy.rq");
        Files.write(test.toPath(), "# Which pizzas are spicy?\n".getBytes("UTF-8"));
        Object tested = ProjectStateCache.keyOf(edit, 7L);
        File requirements = new File(root, "docs/xd/requirements.md");
        requirements.getParentFile().mkdirs();
        Files.write(requirements.toPath(), "| CQ | Question |\n".getBytes("UTF-8"));
        Object asked = ProjectStateCache.keyOf(edit, 7L);
        File imports = new File(root, "src/ontology/imports");
        imports.mkdirs();
        Files.write(new File(imports, "bfo_import.owl").toPath(), "<x/>".getBytes("UTF-8"));
        Object imported = ProjectStateCache.keyOf(edit, 7L);
        assertTrue(test.setLastModified(test.lastModified() + 5000L));
        Object rewritten = ProjectStateCache.keyOf(edit, 7L);

        assertTrue(!before.equals(tested), "a test written");
        assertTrue(!tested.equals(asked), "the requirements");
        assertTrue(!asked.equals(imported), "an import module");
        assertTrue(!imported.equals(rewritten), "a test rewritten");
        assertEquals(rewritten, ProjectStateCache.keyOf(edit, 7L), "nothing more changed");
    }

    /**
     * 1.160.0, F3: with no Sheets editor, the findings are read from the sheet files, so a sheet
     * written outside the editor - added, or rewritten later - changes what keys the state.
     */
    @Test
    void aChangedSheetFileChangesTheKey() throws IOException {
        File templates = new File(root, "src/templates");
        templates.mkdirs();
        File menu = new File(templates, "menu.tsv");
        Files.write(menu.toPath(), "ID\tLabel\nID\tLABEL\n".getBytes("UTF-8"));

        Object before = ProjectStateCache.filesKeyOf(templates);
        assertTrue(menu.setLastModified(menu.lastModified() + 5000L));
        Object rewritten = ProjectStateCache.filesKeyOf(templates);
        Files.write(new File(templates, "extras.tsv").toPath(), "ID\n".getBytes("UTF-8"));
        Object added = ProjectStateCache.filesKeyOf(templates);

        assertTrue(!before.equals(rewritten), "a sheet rewritten");
        assertTrue(!rewritten.equals(added), "a sheet added");
        assertEquals(added, ProjectStateCache.filesKeyOf(templates), "nothing more changed");
        assertEquals(ProjectStateCache.filesKeyOf(null), ProjectStateCache.filesKeyOf(null));
    }

    /**
     * 1.160.0, M21: the questions' key is what the tests read - the ontology, its changes, the
     * tests, the requirements, the import modules - and not the edit file's time, so a save
     * without edits keeps it.
     */
    @Test
    void theQuestionsKeyKeepsASaveAndFollowsTheTests() throws IOException {
        File edit = new File(root, "src/ontology/pizza-edit.owl");
        edit.getParentFile().mkdirs();
        Files.write(edit.toPath(), "x".getBytes("UTF-8"));
        Object ontology = new Object();

        Object before = ProjectStateCache.questionsKeyOf(edit, ontology, 7L);
        assertTrue(edit.setLastModified(edit.lastModified() + 5000L));
        Object saved = ProjectStateCache.questionsKeyOf(edit, ontology, 7L);
        Object edited = ProjectStateCache.questionsKeyOf(edit, ontology, 8L);
        Object another = ProjectStateCache.questionsKeyOf(edit, new Object(), 7L);
        File sparql = new File(root, "src/sparql");
        sparql.mkdirs();
        Files.write(new File(sparql, "cq3_which_pizzas_are_spicy.rq").toPath(),
                "# Which pizzas are spicy?\n".getBytes("UTF-8"));
        Object tested = ProjectStateCache.questionsKeyOf(edit, ontology, 7L);

        assertEquals(before, saved, "a save without edits");
        assertTrue(!saved.equals(edited), "an edit");
        assertTrue(!saved.equals(another), "another ontology from the same file");
        assertTrue(!saved.equals(tested), "a test written");
    }

    /** In a worktree, .git is a file that names the folder git keeps the index in. */
    @Test
    void aWorktreesIndexIsReadWhereItsGitFileSays() throws IOException {
        File kept = new File(root, "main/.git/worktrees/w");
        kept.mkdirs();
        File index = new File(kept, "index");
        Files.write(index.toPath(), "i".getBytes("UTF-8"));
        File edit = new File(root, "w/src/ontology/pizza-edit.owl");
        edit.getParentFile().mkdirs();
        Files.write(edit.toPath(), "x".getBytes("UTF-8"));
        Files.write(new File(root, "w/.git").toPath(), ("gitdir: " + kept.getAbsolutePath()
                + "\n").getBytes("UTF-8"));

        Object before = ProjectStateCache.keyOf(edit, 1L);
        assertTrue(index.setLastModified(index.lastModified() + 5000L));
        Object after = ProjectStateCache.keyOf(edit, 1L);

        assertTrue(!before.equals(after), "the worktree's index");
    }

    /**
     * The event thread asks and goes on; the answer comes back on it. By construction, not by the
     * clock (1.160.0, T1): the source is held until the test lets it go, so a get that waits for
     * it cannot come back first - it hangs, and the guard says so after 30 s - and no answer can
     * come, and nothing be kept, before then.
     */
    @Test
    void aSlowSourceKeepsTheEventThreadFree() throws Exception {
        ProjectStateCache cache = ProjectStateCache.offTheEventThread();
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch answered = new CountDownLatch(1);
        AtomicReference<Boolean> onEventThread = new AtomicReference<Boolean>();
        AtomicReference<ProjectState> told = new AtomicReference<ProjectState>();
        Supplier<ProjectState> slow = () -> {
            try {
                release.await();
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
            }
            return state();
        };

        try {
            assertTimeoutPreemptively(Duration.ofSeconds(30),
                    () -> SwingUtilities.invokeAndWait(() -> cache.get("key", slow, now -> {
                        onEventThread.set(SwingUtilities.isEventDispatchThread());
                        told.set(now);
                        answered.countDown();
                    })), "the event thread waited for the source");

            assertEquals(1, answered.getCount(), "answered before the source was let go");
            assertNull(cache.last(), "a state kept before the source was let go");
        } finally {
            // Let go whatever happened, so a get that waits frees the event thread for the
            // tests after this one.
            release.countDown();
        }

        assertTrue(answered.await(30, TimeUnit.SECONDS), "the answer came");
        assertNotNull(told.get());
        assertEquals(Boolean.TRUE, onEventThread.get());
    }

    /** A state worked out for a key that has changed meanwhile is not kept as the new one's. */
    @Test
    void aStateForAKeyNoLongerAskedIsNotKept() {
        List<Runnable> queued = new ArrayList<Runnable>();
        ProjectStateCache cache = new ProjectStateCache(queued::add, Runnable::run);
        AtomicInteger runs = new AtomicInteger();
        Supplier<ProjectState> source = () -> {
            runs.incrementAndGet();
            return state();
        };
        List<ProjectState> told = new ArrayList<ProjectState>();

        cache.get("old", source, told::add);
        cache.get("new", source, told::add);
        queued.get(0).run();
        cache.get("new", source, told::add);

        assertEquals(1, runs.get(), "only the old one has run");
        assertEquals(1, told.size(), "the old asker is told");
        assertEquals(2, queued.size(), "the new key waits for its own run");
    }

    /**
     * A source that fails - an Error as well as an exception - still answers its askers, with no
     * state, says why, and frees its key, so the next ask is worked out again (1.160.0, M20).
     * Before, an Error held the key for good, and What next? said "Working out what comes
     * next..." for ever.
     */
    @Test
    void aSourceThatFailsStillAnswersItsAskers() {
        ProjectStateCache cache = new ProjectStateCache(Runnable::run, Runnable::run);
        List<String> told = new ArrayList<String>();
        Object key = Arrays.asList("a", 1L);

        cache.get(key, () -> {
            throw new NoClassDefFoundError("org/example/Gone");
        }, state -> told.add("error: " + state));
        String afterTheError = cache.failure();
        cache.get(key, () -> {
            throw new IllegalStateException("edited meanwhile");
        }, state -> told.add("exception: " + state));
        String afterTheException = cache.failure();
        cache.get(key, ProjectStateCacheTest::state,
                state -> told.add(state == null ? "none" : "a state"));

        org.junit.jupiter.api.Assertions.assertAll(
                () -> assertEquals(Arrays.asList("error: null", "exception: null", "a state"),
                        told),
                () -> assertTrue(String.valueOf(afterTheError).contains("org/example/Gone"),
                        "why: " + afterTheError),
                () -> assertTrue(String.valueOf(afterTheException).contains("edited meanwhile"),
                        "why: " + afterTheException),
                () -> assertEquals(null, cache.failure(), "a state worked out clears it"));
    }
}

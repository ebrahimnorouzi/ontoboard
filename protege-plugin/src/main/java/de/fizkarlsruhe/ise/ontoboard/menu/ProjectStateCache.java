package de.fizkarlsruhe.ise.ontoboard.menu;

import de.fizkarlsruhe.ise.ontoboard.git.GitRepo;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.swing.SwingUtilities;

/**
 * Keeps a project's {@link ProjectState} until something it reads changes (C6, 1.159.0): the
 * ontology (a count of its changes), the edit file's time, and git's index and HEAD. A state is
 * worked out on a worker and handed back on the event thread, which asks and goes on: the guide's
 * facts run git, and the questions run queries.
 *
 * <p>Called on the event thread. One run per key: an asker for a key being worked out waits for
 * that run; a state worked out for a key no longer the latest is handed to its askers and not
 * kept.
 */
public final class ProjectStateCache {

    private static final org.slf4j.Logger LOGGER =
            org.slf4j.LoggerFactory.getLogger(ProjectStateCache.class);

    private final Executor worker;
    private final Executor eventThread;
    private Object keptFor;
    private ProjectState kept;
    private Object latest;
    /** Why the last state could not be worked out; null once one was (1.160.0, M20). */
    private String failure;
    private final Map<Object, List<Consumer<ProjectState>>> waiting =
            new HashMap<Object, List<Consumer<ProjectState>>>();
    /** The questions' answers, kept across states (1.160.0, M21). */
    private final ProjectStates.Answers answers = new ProjectStates.Answers();

    /**
     * @param worker where a state is worked out
     * @param eventThread where it is handed back
     */
    public ProjectStateCache(Executor worker, Executor eventThread) {
        this.worker = worker;
        this.eventThread = eventThread;
    }

    /** A cache that works states out on a thread of its own and hands them to the event thread. */
    public static ProjectStateCache offTheEventThread() {
        return new ProjectStateCache(Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "OntoBoard project state");
            thread.setDaemon(true);
            return thread;
        }), SwingUtilities::invokeLater);
    }

    /**
     * Hands {@code then} the state for {@code key}: at once when it was worked out for this key,
     * else once {@code source} has worked it out on the worker. A source that fails - an Error
     * too - hands null, says why in {@link #failure()}, and frees the key, so the next ask works
     * it out again (1.160.0, M20: an Error had held the key for good).
     */
    public void get(final Object key, final Supplier<ProjectState> source,
            Consumer<ProjectState> then) {
        latest = key;
        if (kept != null && key.equals(keptFor)) {
            then.accept(kept);
            return;
        }
        List<Consumer<ProjectState>> askers = waiting.get(key);
        if (askers != null) {
            askers.add(then);
            return;
        }
        askers = new ArrayList<Consumer<ProjectState>>();
        askers.add(then);
        waiting.put(key, askers);
        worker.execute(() -> {
            ProjectState worked = null;
            String why = null;
            try {
                worked = source.get();
            } catch (Throwable failed) {
                why = failed.getMessage() == null ? failed.getClass().getSimpleName()
                        : failed.getClass().getSimpleName() + ": " + failed.getMessage();
                LOGGER.warn("The project's state could not be worked out", failed);
            }
            final ProjectState result = worked;
            final String failed = result == null && why == null ? "no state came back" : why;
            eventThread.execute(() -> hand(key, result, failed));
        });
    }

    /** On the event thread: the key freed, the state kept if it is the latest, every asker told. */
    private void hand(Object key, ProjectState result, String why) {
        List<Consumer<ProjectState>> told = waiting.remove(key);
        failure = result == null ? why : null;
        if (result != null && key.equals(latest)) {
            kept = result;
            keptFor = key;
        }
        if (told == null) {
            return;
        }
        RuntimeException first = null;
        for (Consumer<ProjectState> asker : told) {
            try {
                asker.accept(result);
            } catch (RuntimeException askerFailed) {
                // One asker's trouble never leaves the others waiting; it is thrown after.
                first = first == null ? askerFailed : first;
            }
        }
        if (first != null) {
            throw first;
        }
    }

    /**
     * Why the last state could not be worked out, in a line the column can show; null when the
     * last one was (1.160.0, M20).
     */
    public String failure() {
        return failure;
    }

    /**
     * Where the states this cache works out keep the questions' answers (1.160.0, M21): a save
     * without edits is a new state, and its questions are the ones kept.
     */
    public ProjectStates.Answers answers() {
        return answers;
    }

    /** The last state kept, whatever it was worked out for; null before the first. */
    public ProjectState last() {
        return kept;
    }

    /** Forgets the state kept, so the next ask works it out again. */
    public void forget() {
        kept = null;
        keptFor = null;
    }

    /**
     * What a state reads, as a key: the edit file and its time, the ontology's count of changes,
     * git's index and HEAD - their times, read without running git - and anything else the
     * caller knows changes it, such as the sheets' findings.
     */
    public static Object keyOf(File editFile, long ontologyChanges, Object... alsoRead) {
        List<Object> key = new ArrayList<Object>();
        key.add(editFile == null ? "" : editFile.getAbsolutePath());
        key.add(editFile == null ? 0L : editFile.lastModified());
        key.add(ontologyChanges);
        File repository = editFile == null ? null : GitRepo.repositoryFor(editFile);
        File git = repository == null ? null : gitDirectory(new File(repository, ".git"));
        key.add(git == null ? 0L : new File(git, "index").lastModified());
        key.add(git == null ? 0L : new File(git, "HEAD").lastModified());
        // What the questions and the guide read beside the ontology (N6, found with Claude in a
        // probe): the tests, the requirements and the import modules. A test written by Write a
        // test from a question... changes neither the ontology nor a commit.
        File root = editFile == null ? null : ReleaseAction.projectRootOf(editFile);
        if (root != null) {
            key.add(filesIn(new File(root, "src/sparql")));
            key.add(new File(root, "docs/requirements.md").lastModified());
            key.add(new File(root, "docs/xd/requirements.md").lastModified());
            key.add(filesIn(new File(editFile.getParentFile(), "imports")));
        }
        key.addAll(Arrays.asList(alsoRead));
        return key;
    }

    /**
     * What the questions read, as a key (1.160.0, M21): the ontology - which one, and its count
     * of changes, which a reload's patch raises too - the tests, the requirements and the import
     * modules. Not the edit file's time and not git: a save without edits keeps it.
     */
    public static Object questionsKeyOf(File editFile, Object ontology, long ontologyChanges) {
        List<Object> key = new ArrayList<Object>();
        key.add(editFile == null ? "" : editFile.getAbsolutePath());
        key.add(System.identityHashCode(ontology));
        key.add(ontologyChanges);
        File root = editFile == null ? null : ReleaseAction.projectRootOf(editFile);
        if (root != null) {
            key.add(filesIn(new File(root, "src/sparql")));
            key.add(new File(root, "docs/requirements.md").lastModified());
            key.add(new File(root, "docs/xd/requirements.md").lastModified());
            key.add(filesIn(new File(editFile.getParentFile(), "imports")));
        }
        return key;
    }

    /**
     * A folder's files as a key: how many, and the newest one's time - a file written, removed or
     * rewritten changes it. Read without opening any.
     */
    static List<Long> filesIn(File folder) {
        File[] files = folder.listFiles();
        long count = 0L;
        long newest = 0L;
        if (files != null) {
            for (File file : files) {
                if (file.isFile()) {
                    count++;
                    newest = Math.max(newest, file.lastModified());
                }
            }
        }
        return Arrays.asList(count, newest);
    }

    /**
     * A folder and its files as a key, for a caller whose state reads them (1.160.0, F3: the
     * sheet files What next? reads when no editor holds the sheets); the same for no folder.
     */
    public static Object filesKeyOf(File folder) {
        if (folder == null) {
            return Collections.emptyList();
        }
        return Arrays.asList(folder.getAbsolutePath(), filesIn(folder));
    }

    /**
     * The folder git keeps a checkout's index and HEAD in: {@code .git} itself, or, in a worktree,
     * the folder its {@code .git} file names.
     */
    static File gitDirectory(File dotGit) {
        if (!dotGit.isFile()) {
            return dotGit;
        }
        try {
            for (String line : java.nio.file.Files.readAllLines(dotGit.toPath(),
                    java.nio.charset.StandardCharsets.UTF_8)) {
                if (line.startsWith("gitdir:")) {
                    File named = new File(line.substring("gitdir:".length()).trim());
                    return named.isAbsolute() ? named : new File(dotGit.getParentFile(),
                            named.getPath());
                }
            }
        } catch (java.io.IOException unreadable) {
            return dotGit;
        }
        return dotGit;
    }
}

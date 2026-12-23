package de.fizkarlsruhe.ise.ontoboard.menu;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.protege.editor.core.prefs.Preferences;
import org.protege.editor.core.prefs.PreferencesManager;

/**
 * The last result of each Build target and of Release, per project, on this machine (C6,
 * 1.159.0): whether it succeeded, what failed, and when - the next step's "failing check". Kept
 * in the person's own preferences, keyed by the project's folder: a run is this machine's, never
 * the team's, so nothing goes into the project.
 *
 * <p>One record per target: a green {@code make help} after a red {@code make test} leaves the
 * test failing; a green {@code make test} clears it.
 */
public final class RunRecords {

    /** What ran. */
    public enum Run {
        BUILD("build"), RELEASE("release");

        private final String id;

        Run(String id) {
            this.id = id;
        }
    }

    /** Where the records are kept: one string per key. */
    public interface Store {
        /** The value, or empty for none. */
        String get(String key);

        void put(String key, String value);
    }

    static final String PREFERENCE_SET = "de.fizkarlsruhe.ise.ontoboard";
    static final String PREFIX = "lastRun.";
    /** {@code java.util.prefs.Preferences.MAX_KEY_LENGTH}. */
    static final int MAX_KEY = 80;
    /** Release's one "target". */
    static final String RELEASE_TARGET = "release";

    private final Store store;

    public RunRecords(Store store) {
        this.store = store;
    }

    /** The records in this person's Protégé preferences. */
    public static RunRecords forThisPerson() {
        final Preferences preferences = PreferencesManager.getInstance()
                .getApplicationPreferences(PREFERENCE_SET);
        return new RunRecords(new Store() {
            @Override
            public String get(String key) {
                return preferences.getString(key, "");
            }

            @Override
            public void put(String key, String value) {
                preferences.putString(key, value);
            }
        });
    }

    /**
     * Keeps a run's result in place of the target's last one.
     *
     * @param failed the checks that failed, or the target itself; empty when it succeeded
     * @param time when it ended, in milliseconds since 1970
     */
    public void record(File projectRoot, Run run, String target, boolean succeeded,
            List<String> failed, long time) {
        if (projectRoot == null || target == null) {
            return;
        }
        Map<String, String[]> records = read(projectRoot, run);
        List<String> names = new ArrayList<String>();
        for (String name : failed) {
            names.add(clean(name).replace('|', ' '));
        }
        records.put(clean(target), new String[] {clean(target), succeeded ? "ok" : "failed",
                Long.toString(time), String.join("|", names)});
        StringBuilder value = new StringBuilder();
        for (String[] record : records.values()) {
            value.append(String.join("\t", record)).append('\n');
        }
        store.put(keyOf(projectRoot, run), value.toString());
    }

    /**
     * The project's last result of this run: the newest failure among its targets, a target's
     * failure cleared only by a later success of the same target; else the newest success; null
     * when nothing was recorded.
     */
    public ProjectState.LastRun last(File projectRoot, Run run) {
        if (projectRoot == null) {
            return null;
        }
        String[] newestFailed = null;
        String[] newest = null;
        for (String[] record : read(projectRoot, run).values()) {
            if ("failed".equals(record[1]) && (newestFailed == null
                    || time(record) > time(newestFailed))) {
                newestFailed = record;
            }
            if (newest == null || time(record) > time(newest)) {
                newest = record;
            }
        }
        String[] shown = newestFailed != null ? newestFailed : newest;
        if (shown == null) {
            return null;
        }
        List<String> failed = new ArrayList<String>();
        if (!shown[3].isEmpty()) {
            Collections.addAll(failed, shown[3].split("\\|"));
        }
        return new ProjectState.LastRun("ok".equals(shown[1]), failed, time(shown));
    }

    /**
     * Keeps a Build's result: the checks ROBOT said failed, by name, or else the target - an
     * empty list for one that succeeded.
     */
    public void recordBuild(File editFile, String target, OperationResult result, long time) {
        File root = editFile == null ? null : ReleaseAction.projectRootOf(editFile);
        if (root == null || result == null) {
            return;
        }
        List<String> failed = new ArrayList<String>();
        if (!result.isSuccess()) {
            for (de.fizkarlsruhe.ise.ontoboard.odk.OdkTargets.Failed check
                    : de.fizkarlsruhe.ise.ontoboard.odk.OdkTargets.failed(result.getLog(),
                            editFile.getParentFile())) {
                if (!failed.contains(check.name())) {
                    failed.add(check.name());
                }
            }
            if (failed.isEmpty()) {
                failed.add("make " + target);
            }
        }
        record(root, Run.BUILD, target, result.isSuccess(), failed, time);
    }

    /**
     * The same, for a Build the person may have stopped (E1, 1.159.0, M1): a stopped one says
     * nothing about the project, so it is not kept and the last one before it stands.
     */
    public void recordBuild(File editFile, String target, OperationResult result, long time,
            boolean stopped) {
        if (!stopped) {
            recordBuild(editFile, target, result, time);
        }
    }

    /** The same, for a Release the person may have stopped: a stopped one is not kept (M1). */
    public void recordRelease(File editFile, OperationResult result, long time,
            boolean stopped) {
        if (!stopped) {
            recordRelease(editFile, result, time);
        }
    }

    /** Keeps a Release's result; its summary says why one failed, so no names. */
    public void recordRelease(File editFile, OperationResult result, long time) {
        File root = editFile == null ? null : ReleaseAction.projectRootOf(editFile);
        if (root == null || result == null) {
            return;
        }
        record(root, Run.RELEASE, RELEASE_TARGET, result.isSuccess(),
                Collections.<String>emptyList(), time);
    }

    private Map<String, String[]> read(File projectRoot, Run run) {
        Map<String, String[]> records = new LinkedHashMap<String, String[]>();
        String value = store.get(keyOf(projectRoot, run));
        if (value == null) {
            return records;
        }
        for (String line : value.split("\n")) {
            String[] cells = line.split("\t", -1);
            if (cells.length == 4 && !cells[0].isEmpty() && cells[2].matches("\\d+")) {
                records.put(cells[0], cells);
            }
        }
        return records;
    }

    private static long time(String[] record) {
        return Long.parseLong(record[2]);
    }

    private static String clean(String text) {
        return text == null ? "" : text.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ')
                .trim();
    }

    /** The project's key: the run, and a digest of its folder's path, within 80 characters. */
    static String keyOf(File projectRoot, Run run) {
        String path;
        try {
            path = projectRoot.getCanonicalPath();
        } catch (java.io.IOException unreadable) {
            path = projectRoot.getAbsolutePath();
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-1").digest(
                    path.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : digest) {
                hex.append(String.format("%02x", b & 0xff));
            }
            return PREFIX + run.id + "." + hex;
        } catch (NoSuchAlgorithmException none) {
            return PREFIX + run.id + "." + Integer.toHexString(path.hashCode());
        }
    }
}

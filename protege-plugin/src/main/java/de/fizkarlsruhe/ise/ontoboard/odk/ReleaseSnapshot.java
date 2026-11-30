package de.fizkarlsruhe.ise.ontoboard.odk;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * The files a release may rewrite, kept until the release goes on (D6, 1.156.0).
 *
 * <p>A release that stopped - a published term gone, a check that failed, the person's Stop - used
 * to leave whatever its run had rewritten: the refreshed import modules, the release files at the
 * project's top. Nothing said so, and the working tree looked like a release half made. So before
 * its first run of make a release copies what ODK's targets may write, and when it stops it can
 * name exactly the files that changed and put each back byte for byte.
 *
 * <p>What is kept is where ODK's {@code prepare_release} and {@code refresh-imports} write: the
 * files at the project's top (where {@code copy_release_files} puts the release) and its
 * {@code imports/}, {@code subsets/}, {@code reports/} and {@code mappings/} there; the files of
 * {@code src/ontology/} and its {@code imports/}, {@code components/}, {@code subsets/} and
 * {@code reports/}; {@code src/patterns/} and {@code src/mappings/}. Not the mirrors, {@code tmp/}
 * or {@code target/}: git ignores them, {@code make clean} empties them anyway, and a mirror can
 * be hundreds of megabytes. Nor the edit file and OntoBoard's files beside an ontology: a release
 * does not write them, and the person may save them while it runs. Copies are made with today's
 * dates, so a machine's cleanup of week-old temporary files cannot take them while the release
 * runs.
 */
public final class ReleaseSnapshot {

    /** Folders at the project's top that a release fills, read whole. */
    private static final List<String> AT_THE_TOP =
            Arrays.asList("imports", "subsets", "reports", "mappings");

    /** Folders of {@code src/ontology} that a release or a refresh fills, read whole. */
    private static final List<String> IN_THE_ONTOLOGY =
            Arrays.asList("imports", "components", "subsets", "reports");

    /** Folders of {@code src} that a release fills, read whole. */
    private static final List<String> IN_SRC = Arrays.asList("patterns", "mappings");

    /** Never read, wherever they are: git ignores them and make's clean empties them. */
    private static final Set<String> NEVER =
            new HashSet<String>(Arrays.asList("mirror", "tmp", "target", ".git"));

    private final File root;
    private final File ontology;
    private final File folder;
    /** The project's edit file, absolute; null when not known. */
    private final java.nio.file.Path editFile;
    /** Each kept file, as its path from the project's root, with / between the names. */
    private final Set<String> kept = new TreeSet<String>();
    /** Each kept file's date when it was kept: given back with its bytes, as make reads dates. */
    private final java.util.Map<String, java.nio.file.attribute.FileTime> dates =
            new java.util.HashMap<String, java.nio.file.attribute.FileTime>();

    private ReleaseSnapshot(File root, File ontology, File folder, File editFile) {
        this.root = root.getAbsoluteFile();
        this.ontology = ontology.getAbsoluteFile();
        this.folder = folder;
        this.editFile = editFile == null ? null
                : editFile.getAbsoluteFile().toPath().normalize();
    }

    /**
     * Copies what a release may rewrite into a new folder under the system's temporary folder.
     *
     * @param srcOntology the project's {@code src/ontology}, where make runs
     * @throws IOException when a file could not be copied; nothing is kept then
     */
    public static ReleaseSnapshot take(File projectRoot, File srcOntology) throws IOException {
        return take(projectRoot, srcOntology, null);
    }

    /**
     * As {@link #take(File, File)}, for a project whose edit file is {@code editFile}: it is not
     * kept, as a release only reads it, and the person may save it while a release kept behind
     * runs.
     *
     * @param editFile the project's edit file; null when not known
     */
    public static ReleaseSnapshot take(File projectRoot, File srcOntology, File editFile)
            throws IOException {
        if (!srcOntology.getAbsoluteFile().toPath().startsWith(
                projectRoot.getAbsoluteFile().toPath())) {
            throw new IllegalArgumentException(srcOntology + " is not inside " + projectRoot);
        }
        File folder = Files.createTempDirectory("ontoboard-release-copy-").toFile();
        ReleaseSnapshot snapshot = new ReleaseSnapshot(projectRoot, srcOntology, folder,
                editFile);
        try {
            for (File file : snapshot.candidates()) {
                String path = snapshot.pathOf(file);
                File copy = new File(folder, path);
                Files.createDirectories(copy.getParentFile().toPath());
                snapshot.dates.put(path, Files.getLastModifiedTime(file.toPath()));
                // From a stream, so the copy is today's: Files.copy keeps the original's date
                // on Windows, and a week-old copy can be cleaned away mid-run.
                try (InputStream in = Files.newInputStream(file.toPath())) {
                    Files.copy(in, copy.toPath());
                }
                snapshot.kept.add(path);
            }
        } catch (IOException | RuntimeException cannotCopy) {
            snapshot.discard();
            throw cannotCopy;
        }
        return snapshot;
    }

    /**
     * The files that differ from the copy now: rewritten, new, or gone - sorted by their path.
     */
    public List<File> changed() throws IOException {
        Set<String> changed = new TreeSet<String>();
        Set<String> now = new HashSet<String>();
        for (File file : candidates()) {
            String path = pathOf(file);
            now.add(path);
            if (!kept.contains(path) || !sameBytes(file, new File(folder, path))) {
                changed.add(path);
            }
        }
        for (String path : kept) {
            if (!now.contains(path)) {
                changed.add(path);
            }
        }
        List<File> files = new ArrayList<File>();
        for (String path : changed) {
            files.add(new File(root, path));
        }
        return files;
    }

    /**
     * Puts every changed file back as it was: a rewritten or gone one from the copy, byte for
     * byte; one the run made is deleted, with the folders it left empty that were not there.
     */
    public void restore() throws IOException {
        for (File file : changed()) {
            String path = pathOf(file);
            if (kept.contains(path)) {
                Files.createDirectories(file.getParentFile().toPath());
                Files.copy(new File(folder, path).toPath(), file.toPath(),
                        StandardCopyOption.REPLACE_EXISTING);
                if (dates.containsKey(path)) {
                    Files.setLastModifiedTime(file.toPath(), dates.get(path));
                }
            } else {
                Files.deleteIfExists(file.toPath());
                removeEmptyFolders(file.getParentFile());
            }
        }
    }

    /** Takes the copy away. */
    public void discard() {
        delete(folder);
    }

    /** Where the copy is: named when files could not all be put back. */
    public File folder() {
        return folder;
    }

    /**
     * The copy of {@code file} as it was kept, or null when it was not kept. D7 (1.156.0): which
     * import held a term the release lost is read from the module as it was before the run.
     */
    public File before(File file) {
        String path = pathOf(file);
        return kept.contains(path) ? new File(folder, path) : null;
    }

    // ------------------------------------------------------------------ where a release writes

    private List<File> candidates() {
        List<File> found = new ArrayList<File>();
        filesIn(root, false, found);
        for (String name : AT_THE_TOP) {
            filesIn(new File(root, name), true, found);
        }
        filesIn(ontology, false, found);
        for (String name : IN_THE_ONTOLOGY) {
            filesIn(new File(ontology, name), true, found);
        }
        File src = ontology.getParentFile();
        if (src != null) {
            for (String name : IN_SRC) {
                filesIn(new File(src, name), true, found);
            }
        }
        found.removeIf(this::thePersons);
        Collections.sort(found);
        return found;
    }

    /**
     * Whether a file is the person's and never a release's: the edit file, which a release only
     * reads, and OntoBoard's own files beside an ontology - its board, the board's look, a graph's
     * build record. A release kept behind with Keep working runs while the person works, and they
     * may save these meanwhile (the 1.156.0 review): they are not kept, so never put back.
     */
    private boolean thePersons(File file) {
        if (editFile != null && file.getAbsoluteFile().toPath().normalize().equals(editFile)) {
            return true;
        }
        String name = file.getName();
        return name.endsWith(".ontoboard.json") || name.endsWith(".ontoboard-look.json")
                || name.endsWith(".ontoboard-built.json");
    }

    private static void filesIn(File folder, boolean whole, List<File> found) {
        File[] entries = folder.listFiles();
        if (entries == null) {
            return;
        }
        for (File entry : entries) {
            if (NEVER.contains(entry.getName())) {
                continue;
            }
            if (entry.isFile()) {
                found.add(entry.getAbsoluteFile());
            } else if (whole && entry.isDirectory()) {
                filesIn(entry, true, found);
            }
        }
    }

    private String pathOf(File file) {
        return root.toPath().relativize(file.getAbsoluteFile().toPath()).toString()
                .replace('\\', '/');
    }

    /** The empty folders a deleted file leaves, up to the project's root, that no copy holds. */
    private void removeEmptyFolders(File from) {
        File at = from;
        while (at != null && !at.equals(root) && at.getAbsolutePath().startsWith(
                root.getAbsolutePath())) {
            String[] left = at.list();
            if (left == null || left.length > 0 || new File(folder, pathOf(at)).isDirectory()) {
                return;
            }
            if (!at.delete()) {
                return;
            }
            at = at.getParentFile();
        }
    }

    private static boolean sameBytes(File a, File b) throws IOException {
        if (!b.isFile() || a.length() != b.length()) {
            return false;
        }
        try (InputStream one = Files.newInputStream(a.toPath());
                InputStream other = Files.newInputStream(b.toPath())) {
            byte[] left = new byte[65536];
            byte[] right = new byte[65536];
            while (true) {
                int read = readFully(one, left);
                if (read != readFully(other, right)) {
                    return false;
                }
                if (read <= 0) {
                    return true;
                }
                for (int i = 0; i < read; i++) {
                    if (left[i] != right[i]) {
                        return false;
                    }
                }
            }
        }
    }

    private static int readFully(InputStream in, byte[] buffer) throws IOException {
        int total = 0;
        while (total < buffer.length) {
            int read = in.read(buffer, total, buffer.length - total);
            if (read < 0) {
                break;
            }
            total += read;
        }
        return total;
    }

    private static void delete(File file) {
        File[] entries = file.listFiles();
        if (entries != null) {
            for (File entry : entries) {
                delete(entry);
            }
        }
        if (file.exists() && !file.delete()) {
            file.deleteOnExit();
        }
    }
}

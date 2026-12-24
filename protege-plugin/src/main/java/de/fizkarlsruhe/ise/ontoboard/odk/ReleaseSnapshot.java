package de.fizkarlsruhe.ise.ontoboard.odk;

import com.fasterxml.jackson.core.util.DefaultIndenter;
import com.fasterxml.jackson.core.util.DefaultPrettyPrinter;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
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
 *
 * <p>While a release has its copy it leaves a mark beside the edit file, {@value #MARK}: its
 * version, when it started and where the copy is (finding 6 of the 1.156.0 review, N58, 1.157.0).
 * The release takes it away when it ends, however it ends. A mark found when the project opens
 * again is a release Protégé was closed during: the copy, opened again from its list of what it
 * kept, offers the files back.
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

    /**
     * The mark of a release under way, beside the edit file (N58, 1.157.0): never kept, compared
     * or put back, and never committed.
     */
    public static final String MARK = ".ontoboard-release-unfinished.json";

    /** In the copy: each kept file's date and path, for a later start to open it again. */
    static final String KEPT_LIST = ".ontoboard-release-copy.tsv";

    /** The kept list's last line, before the number of files it lists. */
    private static final String ENDS = "kept\t";

    /** The marks of the releases this Protégé runs now: nothing asks about them. */
    private static final Set<java.nio.file.Path> RUNNING =
            Collections.synchronizedSet(new HashSet<java.nio.file.Path>());

    private static final ObjectMapper MAPPER = new ObjectMapper();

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
            snapshot.writeKeptList();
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
            restore(file, pathOf(file));
        }
    }

    /**
     * Puts back only these of the changed files (1.157.0's review, finding 1): what a release's
     * run changed, and none the person changed after answering Later.
     */
    public void restore(java.util.Collection<File> only) throws IOException {
        Set<String> wanted = new HashSet<String>();
        for (File file : only) {
            wanted.add(pathOf(file));
        }
        for (File file : changed()) {
            String path = pathOf(file);
            if (wanted.contains(path)) {
                restore(file, path);
            }
        }
    }

    private void restore(File file, String path) throws IOException {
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

    /**
     * A file's bytes as one SHA-256, in hex; empty when there is no file. What a question first
     * found is remembered by it (finding 1).
     */
    public static String fingerprint(File file) throws IOException {
        if (!file.isFile()) {
            return "";
        }
        java.security.MessageDigest digest;
        try {
            digest = java.security.MessageDigest.getInstance("SHA-256");
        } catch (java.security.NoSuchAlgorithmException never) {
            throw new IOException("SHA-256 is not available", never);
        }
        try (InputStream in = Files.newInputStream(file.toPath())) {
            byte[] buffer = new byte[65536];
            for (int read = in.read(buffer); read >= 0; read = in.read(buffer)) {
                digest.update(buffer, 0, read);
            }
        }
        StringBuilder hex = new StringBuilder();
        for (byte each : digest.digest()) {
            hex.append(String.format("%02x", each & 0xff));
        }
        return hex.toString();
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

    // ------------------------------------------------------------------ the mark (N58, 1.157.0)

    /**
     * Marks the release this copy was taken for as under way: beside the edit file, a file says
     * its version, when it started and where this copy is, so that a start after Protégé was
     * closed during it can say so and offer its files back. Until {@link #unmark} takes the mark
     * away the release runs, and nothing asks about it.
     *
     * @return the mark
     * @throws IllegalStateException when the copy was taken without the edit file
     */
    public File mark(String version, long started) throws IOException {
        return mark(version, started, null, null);
    }

    /**
     * As {@link #mark(String, long)}, naming the release's container and the program that runs
     * it (1.160.0, S2): the next open asks whether that container still runs before it offers
     * the files back.
     *
     * @param runtime   null where no container runs
     * @param container null where no container runs
     */
    public File mark(String version, long started, String runtime, String container)
            throws IOException {
        if (editFile == null) {
            throw new IllegalStateException("The copy was taken without the edit file to mark");
        }
        File mark = markBeside(editFile.toFile());
        RUNNING.add(keyOf(mark));
        try {
            Mark.write(mark, version, started, folder, editFile.toFile(), runtime, container);
        } catch (IOException | RuntimeException notWritten) {
            RUNNING.remove(keyOf(mark));
            throw notWritten;
        }
        return mark;
    }

    /** The mark beside an edit file, there or not. */
    public static File markBeside(File editFile) {
        return new File(editFile.getAbsoluteFile().getParentFile(), MARK);
    }

    /** Takes a release's mark away, as the release ends however it ends: it runs no longer. */
    public static void unmark(File mark) {
        try {
            Files.deleteIfExists(mark.toPath());
        } catch (IOException | RuntimeException cannotDelete) {
            mark.deleteOnExit();
        }
        RUNNING.remove(keyOf(mark));
    }

    /** Whether the release that wrote the mark runs in this Protégé now. */
    public static boolean isRunning(File mark) {
        return RUNNING.contains(keyOf(mark));
    }

    private static java.nio.file.Path keyOf(File mark) {
        return mark.getAbsoluteFile().toPath().normalize();
    }

    /**
     * A release's copy, opened again by a later start from its list of what it kept and when each
     * file had last changed. Null when it is gone or no longer whole - the system cleans its
     * temporary folder - as a copy that lost files would put back too little, and take a file it
     * no longer holds for one the run made, and delete it.
     *
     * @param folder the copy, as the release's mark names it
     */
    public static ReleaseSnapshot reopen(File projectRoot, File srcOntology, File editFile,
            File folder) {
        File list = new File(folder, KEPT_LIST);
        if (!list.isFile()) {
            return null;
        }
        ReleaseSnapshot snapshot = new ReleaseSnapshot(projectRoot, srcOntology, folder,
                editFile);
        try {
            List<String> lines = Files.readAllLines(list.toPath(), StandardCharsets.UTF_8);
            // The list ends with how many files it lists: one cut short is not whole.
            int listed = lines.size() - 1;
            if (listed < 0 || !lines.get(listed).equals(ENDS + listed)) {
                return null;
            }
            for (String line : lines.subList(0, listed)) {
                int tab = line.indexOf('\t');
                String path = tab <= 0 ? "" : line.substring(tab + 1);
                // A path that leads out of the project, or of the copy, makes the list not whole
                // (1.157.0's review, finding 9): Put them back wrote a file beyond the project.
                if (tab <= 0 || !inside(projectRoot, path) || !inside(folder, path)
                        || !new File(folder, path).isFile()) {
                    return null;
                }
                snapshot.kept.add(path);
                snapshot.dates.put(path, java.nio.file.attribute.FileTime.fromMillis(
                        Long.parseLong(line.substring(0, tab))));
            }
        } catch (IOException | RuntimeException notWhole) {
            return null;
        }
        return snapshot;
    }

    /** Whether a path from a copy's list, taken from {@code folder}, stays inside it. */
    private static boolean inside(File folder, String path) {
        try {
            java.nio.file.Path base = folder.getAbsoluteFile().toPath().normalize();
            return base.resolve(path).normalize().startsWith(base);
        } catch (java.nio.file.InvalidPathException notAPath) {
            return false;
        }
    }

    /** Writes the copy's list of what it kept, each with its date; its last line, how many. */
    private void writeKeptList() throws IOException {
        StringBuilder lines = new StringBuilder();
        for (String path : kept) {
            lines.append(dates.get(path).toMillis()).append('\t').append(path).append('\n');
        }
        lines.append(ENDS).append(kept.size()).append('\n');
        Files.write(new File(folder, KEPT_LIST).toPath(),
                lines.toString().getBytes(StandardCharsets.UTF_8));
    }

    /** What a release's mark says: its version, when it began, its copy, and the edit file. */
    public static final class Mark {
        /** When a release began, as {@link #began} says it. */
        private static final java.time.format.DateTimeFormatter WHEN =
                java.time.format.DateTimeFormatter.ofPattern("d MMMM 'at' HH:mm",
                        java.util.Locale.ENGLISH).withZone(ZoneId.systemDefault());

        /** What the mark says of itself, to whoever opens it. */
        private static final String ABOUT = "OntoBoard: a release of this project began and "
                + "has not finished. The release takes this file away when it ends; if Protégé "
                + "was closed during it, OntoBoard asks about it when the project opens again.";

        private final File file;
        private final String version;
        private final long started;
        private final File copy;
        private final File editFile;
        /** The program that runs the release's container; "" for none (1.160.0, S2). */
        private final String runtime;
        /** The release's container, by the name it gave it; "" for none (1.160.0, S2). */
        private final String container;
        /** What the question first found the run had changed: see {@link #writeSeen}. */
        private final java.util.Map<String, String> seen;

        private Mark(File file, String version, long started, File copy, File editFile,
                String runtime, String container, java.util.Map<String, String> seen) {
            this.file = file;
            this.version = version;
            this.started = started;
            this.copy = copy;
            this.editFile = editFile;
            this.runtime = runtime;
            this.container = container;
            this.seen = seen == null ? null : Collections.unmodifiableMap(seen);
        }

        /**
         * Writes a mark: UTF-8, LF. The edit file by its name, as it is beside the mark; the copy
         * by its whole path, in the system's temporary folder.
         */
        public static void write(File file, String version, long started, File copy,
                File editFile) throws IOException {
            write(file, version, started, copy, editFile, null, null);
        }

        /**
         * As {@link #write(File, String, long, File, File)}, with the release's container and
         * the program that runs it (1.160.0, S2): the next open asks it whether the container
         * still runs before it offers the files back.
         *
         * @param runtime   null, or the program that runs the container
         * @param container null, or the container's name, as {@link ReleaseContainers} gives it
         */
        public static void write(File file, String version, long started, File copy,
                File editFile, String runtime, String container) throws IOException {
            ObjectNode root = MAPPER.createObjectNode();
            root.put("about", ABOUT);
            root.put("version", version);
            root.put("started", OffsetDateTime.ofInstant(Instant.ofEpochMilli(started),
                    ZoneId.systemDefault()).toString());
            root.put("copy", copy.getAbsolutePath());
            root.put("editFile", editFile.getName());
            if (container != null && runtime != null) {
                root.put("runtime", runtime);
                root.put("container", container);
            }
            writeTree(file, root);
        }

        /**
         * Adds to a mark what the question found when it was first asked (1.157.0's review,
         * finding 1): each file the run had changed, by its path from the project's top, with the
         * {@link ReleaseSnapshot#fingerprint} of its bytes then. After Later the person works on,
         * and a later question offers back only the files still as they were found.
         */
        public static void writeSeen(File file, java.util.Map<String, String> seen)
                throws IOException {
            JsonNode read = MAPPER.readTree(file);
            if (!(read instanceof ObjectNode)) {
                throw new IOException(file.getName() + " is not a release's mark");
            }
            ObjectNode found = ((ObjectNode) read).putObject("seen");
            for (java.util.Map.Entry<String, String> each
                    : new java.util.TreeMap<String, String>(seen).entrySet()) {
                found.put(each.getKey(), each.getValue());
            }
            writeTree(file, (ObjectNode) read);
        }

        /** UTF-8, LF, two spaces in. */
        private static void writeTree(File file, ObjectNode root) throws IOException {
            DefaultPrettyPrinter printer = new DefaultPrettyPrinter();
            printer.indentObjectsWith(new DefaultIndenter("  ", "\n"));
            Files.write(file.toPath(), (MAPPER.writer(printer).writeValueAsString(root) + "\n")
                    .getBytes(StandardCharsets.UTF_8));
        }

        /**
         * The mark in the file; null when there is none.
         *
         * @throws IOException when there is one, and it cannot be read
         */
        public static Mark read(File file) throws IOException {
            if (!file.isFile()) {
                return null;
            }
            JsonNode root = MAPPER.readTree(file);
            for (String field : new String[] {"version", "started", "copy", "editFile"}) {
                if (root == null || !root.path(field).isTextual()
                        || root.path(field).asText().isEmpty()) {
                    throw new IOException(file.getName() + " says no " + field);
                }
            }
            String editFile = root.path("editFile").asText();
            // By its name alone, beside the mark (finding 9): a path to another folder made
            // another project the one whose files were put back.
            if (editFile.contains("/") || editFile.contains("\\") || editFile.equals(".")
                    || editFile.equals("..")) {
                throw new IOException(file.getName() + " names an edit file that is not beside it: "
                        + editFile);
            }
            // S2 (1.160.0): the release's container goes into a command at the next open, so a
            // name OntoBoard did not give - another container, a word a command takes for an
            // option - or one with no program to run it is not read. A mark 1.159.0 wrote has
            // neither.
            String container = root.path("container").asText("");
            String runtime = container.isEmpty() ? "" : root.path("runtime").asText("");
            if (!container.isEmpty() && (!ReleaseContainers.isAReleaseContainer(container)
                    || runtime.trim().isEmpty())) {
                throw new IOException(file.getName() + " names a container OntoBoard did not "
                        + "name, or none to run it with: " + container);
            }
            java.util.Map<String, String> seen = null;
            if (root.path("seen").isObject()) {
                seen = new java.util.TreeMap<String, String>();
                for (java.util.Iterator<java.util.Map.Entry<String, JsonNode>> fields =
                        root.path("seen").fields(); fields.hasNext();) {
                    java.util.Map.Entry<String, JsonNode> field = fields.next();
                    if (field.getValue().isTextual()) {
                        seen.put(field.getKey(), field.getValue().asText());
                    }
                }
            }
            try {
                return new Mark(file, root.path("version").asText(),
                        OffsetDateTime.parse(root.path("started").asText()).toInstant()
                                .toEpochMilli(),
                        new File(root.path("copy").asText()),
                        new File(file.getAbsoluteFile().getParentFile(), editFile), runtime,
                        container, seen);
            } catch (java.time.format.DateTimeParseException notATime) {
                throw new IOException(file.getName() + " says no time it began", notATime);
            }
        }

        /** The mark's file. */
        public File file() {
            return file;
        }

        /** The version the release was making. */
        public String version() {
            return version;
        }

        /** When the release began, as the system's clock counts. */
        public long started() {
            return started;
        }

        /** The program that runs the release's container; "" when it ran none (S2, 1.160.0). */
        public String runtime() {
            return runtime;
        }

        /**
         * The release's container, by the name the release gave it; "" when it ran none, or the
         * mark is older than 1.160.0 (S2).
         */
        public String container() {
            return container;
        }

        /**
         * When the release began, as OntoBoard says it - "2 December at 14:05" - in the question
         * a later start asks, and in a release's refusal while the mark waits (1.160.0, S4).
         */
        public String began() {
            return WHEN.format(Instant.ofEpochMilli(started));
        }

        /** Where the release kept its copy of what it may rewrite. */
        public File copy() {
            return copy;
        }

        /** The project's edit file, beside the mark. */
        public File editFile() {
            return editFile;
        }

        /**
         * What the question first found the run had changed, path to fingerprint; null when it
         * has not been asked yet.
         */
        public java.util.Map<String, String> seen() {
            return seen;
        }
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
        found.removeIf(ReleaseSnapshot::ours);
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

    /** OntoBoard's own files of a release: its mark, and a copy's list. Never a release's. */
    private static boolean ours(File file) {
        return file.getName().equals(MARK) || file.getName().equals(KEPT_LIST);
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

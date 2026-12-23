package de.fizkarlsruhe.ise.ontoboard.odk;

import de.fizkarlsruhe.ise.ontoboard.proc.ProcessRunner;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * A project's releases, read from its git tags.
 *
 * <p>ODK keeps the files of a release out of git until they are committed for it, and a release
 * is then a commit with a tag {@code v<version>}. For a project that keeps no {@code releases/}
 * folder - an ODK repository OntoBoard did not make - the tags are the only record there is:
 * which versions exist, and what a released file held.
 *
 * <p>Read-only. Where there is no repository, or no git, there are no releases.
 */
public final class GitTags {

    /** The letter a release's tag starts with, as OntoBoard writes it. */
    private static final String PREFIX = "v";

    private static final java.util.concurrent.atomic.AtomicInteger HOLDING_ASKED =
            new java.util.concurrent.atomic.AtomicInteger();

    /** How many times {@link #holding} started git. For tests. */
    static int holdingAsked() {
        return HOLDING_ASKED.get();
    }

    private static final java.util.concurrent.atomic.AtomicInteger STARTED =
            new java.util.concurrent.atomic.AtomicInteger();

    /** How many git processes GitTags has started itself. For tests (N2, 1.158.0). */
    static int started() {
        return STARTED.get();
    }

    /** The reader open on this thread, while {@link #reading} is. */
    private static final ThreadLocal<Reader> OPEN = new ThreadLocal<Reader>();

    /** What {@link #reading} returns: closing it ends the git process. */
    public interface Reading extends java.io.Closeable {
        @Override
        void close();
    }

    /**
     * Until it is closed, {@link #fileAt} and {@link #rootFiles} for this project, on this thread,
     * are asked of one git process - {@code git cat-file --batch}, started at the first question -
     * where each started a process of its own (N2, 1.158.0). On a busy machine a git process took
     * 4 to 17 s to start, and History started one for each release, and one for each file of a
     * release kept under a name of its own. Opened again on the same thread before it is closed,
     * it is the one already open; for no project, it is nothing.
     */
    public static Reading reading(File projectRoot) {
        if (projectRoot == null || OPEN.get() != null) {
            return () -> {
            };
        }
        final Reader reader = new Reader(projectRoot);
        OPEN.set(reader);
        return new Reading() {
            private boolean closed;

            @Override
            public void close() {
                if (!closed) {
                    closed = true;
                    OPEN.remove();
                    reader.close();
                }
            }
        };
    }

    /** The reader open on this thread for this project, or null. */
    private static Reader openFor(File projectRoot) {
        Reader reader = OPEN.get();
        return reader != null && reader.serves(projectRoot) ? reader : null;
    }

    private GitTags() {
    }

    /** The tag of a version: {@code v1.0.0}. */
    public static String tagFor(String version) {
        return PREFIX + version;
    }

    /**
     * The version a tag names, or null when the tag is not a release's: {@code v1.2.0} - and, as
     * some projects wrote theirs, {@code V1.2.0} and {@code v.1.2.0} (1.158.0: PMDco's V2.0.1 and
     * v.2.0.2 hold its releases 2.0.1 and 2.0.2). What OntoBoard writes is {@link #tagFor}'s.
     */
    public static String versionOf(String tag) {
        if (tag == null || tag.length() < 2 || (tag.charAt(0) != 'v' && tag.charAt(0) != 'V')) {
            return null;
        }
        String rest = tag.substring(tag.charAt(1) == '.' ? 2 : 1);
        if (rest.isEmpty() || rest.charAt(0) < '0' || rest.charAt(0) > '9') {
            return null;
        }
        OntologyVersion version = OntologyVersion.parseOrNull(rest);
        return version == null ? null : version.getText();
    }

    /**
     * The release tags of a project, newest version first.
     *
     * <p>By version, not by name and not by when the tag was made: 1.10.0 is after 1.2.0, and a
     * tag put on an old commit later is still the old release.
     */
    public static List<String> releases(File projectRoot, ProcessRunner.Runner runner) {
        List<String> tags = releasesOrNull(projectRoot, runner);
        return tags == null ? new ArrayList<String>() : tags;
    }

    /**
     * {@link #releases}, or null when git could not be asked or did not answer - which an empty
     * list does not tell apart from a repository without release tags.
     */
    static List<String> releasesOrNull(File projectRoot, ProcessRunner.Runner runner) {
        return releasesOrNull(projectRoot, runner, new ArrayList<String>());
    }

    /**
     * {@link #releasesOrNull(File, ProcessRunner.Runner)}, with what git said where it could not
     * be asked or did not answer added to {@code gitSaid}: its own lines, or why it could not be
     * run (N10, 1.159.0: in a folder that belongs to another account git refuses, and says how to
     * let it - History said "No releases yet").
     */
    static List<String> releasesOrNull(File projectRoot, ProcessRunner.Runner runner,
            List<String> gitSaid) {
        List<String> tags = new ArrayList<String>();
        try {
            // V too: git matches these patterns case for case (versionOf, 1.158.0).
            ProcessRunner.Outcome listed = runner.run(projectRoot,
                    Arrays.asList("git", "tag", "--list", PREFIX + "*", "V*"), 1, null);
            if (!listed.isSuccess()) {
                gitSaid.addAll(listed.getOutput());
                if (listed.timedOut()) {
                    gitSaid.add("git did not answer within a minute.");
                }
                return null;
            }
            for (String line : listed.getOutput()) {
                if (versionOf(line.trim()) != null) {
                    tags.add(line.trim());
                }
            }
        } catch (IOException noGit) {
            gitSaid.add(String.valueOf(noGit.getMessage()));
            return null;
        } catch (RuntimeException noGit) {
            gitSaid.add(String.valueOf(noGit.getMessage()));
            return null;
        }
        Collections.sort(tags, new Comparator<String>() {
            @Override
            public int compare(String a, String b) {
                return OntologyVersion.of(versionOf(b)).compareTo(OntologyVersion.of(versionOf(a)));
            }
        });
        return tags;
    }

    /**
     * A file as a release has it, byte for byte, or null when that release has no such file -
     * or there is no such tag, no repository, no git.
     *
     * @param path from the project's root, with {@code /}
     */
    /**
     * The message of an annotated release tag - what follows its header - or null for a tag
     * that has none, or when git could not be asked (1.155.0: a release's record).
     */
    public static String messageOf(File projectRoot, String tag) {
        if (versionOf(tag) == null) {
            return null;
        }
        File out = null;
        try {
            out = File.createTempFile("ontoboard-tag", ".txt");
            STARTED.incrementAndGet();
            Process git = new ProcessBuilder("git", "cat-file", "tag", "refs/tags/" + tag)
                    .directory(projectRoot)
                    .redirectOutput(out)
                    .redirectError(ProcessBuilder.Redirect.appendTo(out.getAbsoluteFile()
                            .getParentFile().toPath().resolve(out.getName() + ".err").toFile()))
                    .start();
            git.getOutputStream().close();
            if (!git.waitFor(60, TimeUnit.SECONDS)) {
                git.destroyForcibly();
                return null;
            }
            if (git.exitValue() != 0) {
                return null;
            }
            String text = new String(Files.readAllBytes(out.toPath()), StandardCharsets.UTF_8)
                    .replace("\r\n", "\n");
            int body = text.indexOf("\n\n");
            return body < 0 ? null : text.substring(body + 2);
        } catch (IOException noGit) {
            return null;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return null;
        } finally {
            if (out != null) {
                out.delete();
                new File(out.getParentFile(), out.getName() + ".err").delete();
            }
        }
    }

    /**
     * The files at the project's root in a release tag - {blob id, name} each - or an empty list
     * where git could not be asked (1.155.0: a release held under a name of its own is looked for
     * among them).
     */
    static List<String[]> rootFiles(File projectRoot, String tag) {
        List<String[]> files = new ArrayList<String[]>();
        if (versionOf(tag) == null) {
            return files;
        }
        Reader reader = openFor(projectRoot);
        if (reader != null) {
            try {
                // The tree of the folder git runs in, in the tag, as ls-tree lists it.
                Reader.Answer tree = reader.ask("refs/tags/" + tag + ":./");
                return tree != null && "tree".equals(tree.type) ? Reader.filesIn(tree) : files;
            } catch (IOException unanswered) {
                // Asked as before, in a process of its own.
            }
        }
        File out = null;
        try {
            out = File.createTempFile("ontoboard-tree", ".txt");
            // Run in the project's folder, the tree listed is that folder's in the tag: a project
            // may be a folder of a larger repository.
            STARTED.incrementAndGet();
            Process git = new ProcessBuilder("git", "ls-tree", "refs/tags/" + tag)
                    .directory(projectRoot)
                    .redirectOutput(out)
                    .redirectError(new File(out.getParentFile(), out.getName() + ".err"))
                    .start();
            git.getOutputStream().close();
            if (!git.waitFor(60, TimeUnit.SECONDS)) {
                git.destroyForcibly();
                return files;
            }
            if (git.exitValue() != 0) {
                return files;
            }
            // "<mode> blob <id>\t<name>", a line each.
            for (String line : Files.readAllLines(out.toPath(), StandardCharsets.UTF_8)) {
                int tab = line.indexOf('\t');
                String[] fields = tab < 0 ? new String[0] : line.substring(0, tab).split(" ");
                if (fields.length == 3 && "blob".equals(fields[1])) {
                    files.add(new String[] {fields[2], line.substring(tab + 1)});
                }
            }
            return files;
        } catch (IOException noGit) {
            return files;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return files;
        } finally {
            if (out != null) {
                out.delete();
                new File(out.getParentFile(), out.getName() + ".err").delete();
            }
        }
    }

    public static byte[] fileAt(File projectRoot, String tag, String path) {
        if (versionOf(tag) == null || path.startsWith("-") || path.contains(":")) {
            return null;
        }
        Reader reader = openFor(projectRoot);
        if (reader != null) {
            try {
                Reader.Answer held = reader.ask("refs/tags/" + tag + ":./" + path);
                return held != null && "blob".equals(held.type) ? held.content : null;
            } catch (IOException unanswered) {
                // Asked as before, in a process of its own.
            }
        }
        File out = null;
        try {
            // To a file, not through a pipe read as text: the bytes are the release's. "./"
            // makes git read the path from the folder it is run in: a project may be a folder
            // of a larger repository, and a bare path would be taken from that one's top.
            out = File.createTempFile("ontoboard-tag", ".bin");
            STARTED.incrementAndGet();
            Process git = new ProcessBuilder("git", "show", tag + ":./" + path)
                    .directory(projectRoot)
                    .redirectOutput(out)
                    .redirectError(ProcessBuilder.Redirect.appendTo(out.getAbsoluteFile()
                            .getParentFile().toPath().resolve(out.getName() + ".err").toFile()))
                    .start();
            git.getOutputStream().close();
            if (!git.waitFor(60, TimeUnit.SECONDS)) {
                git.destroyForcibly();
                return null;
            }
            return git.exitValue() == 0 ? Files.readAllBytes(out.toPath()) : null;
        } catch (IOException noGit) {
            return null;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return null;
        } finally {
            if (out != null) {
                out.delete();
                new File(out.getParentFile(), out.getName() + ".err").delete();
            }
        }
    }

    /**
     * Which of these release tags hold a file, each with the file as git names it - its blob's
     * id, which changes when the file does and never otherwise. Empty where there is no
     * repository, or no git.
     *
     * <p>One git process for all of them ({@code git cat-file --batch-check}), where asking tag by
     * tag would start one each: a project with seventy releases would start seventy.
     *
     * @param path from the project's root, with {@code /}
     * @return tag to blob id, in the order the tags were given
     */
    public static Map<String, String> holding(File projectRoot, List<String> tags, String path) {
        Map<String, String> held = heldOrNull(projectRoot, tags, path);
        return held == null ? new LinkedHashMap<String, String>() : held;
    }

    /**
     * {@link #holding}, or null when git could not be asked or did not answer every question -
     * which an empty map does not tell apart from tags that hold no such file.
     */
    static Map<String, String> heldOrNull(File projectRoot, List<String> tags, String path) {
        Map<String, String[]> held = heldAnyOrNull(projectRoot, tags,
                java.util.Collections.singletonList(path));
        if (held == null) {
            return null;
        }
        Map<String, String> blobs = new LinkedHashMap<String, String>();
        for (Map.Entry<String, String[]> one : held.entrySet()) {
            blobs.put(one.getKey(), one.getValue()[0]);
        }
        return blobs;
    }

    /**
     * For each of these release tags, the first of the paths it holds - {blob id, path} - or
     * null when git could not be asked or did not answer every question. One git process for
     * every tag and every path (1.155.0: a release may hold its ontology as .ttl or .obo).
     *
     * @param paths from the project's root, with {@code /}, in the order they are preferred
     */
    static Map<String, String[]> heldAnyOrNull(File projectRoot, List<String> tags,
            List<String> paths) {
        Map<String, String[]> held = new LinkedHashMap<String, String[]>();
        List<String> asked = new ArrayList<String>();
        for (String tag : tags) {
            if (versionOf(tag) != null) {
                asked.add(tag);
            }
        }
        List<String> named = new ArrayList<String>();
        for (String path : paths) {
            if (!path.startsWith("-") && !path.contains(":") && !path.contains("\n")
                    && !path.contains("\r")) {
                named.add(path);
            }
        }
        if (asked.isEmpty() || named.isEmpty()) {
            return held;
        }
        StringBuilder questions = new StringBuilder();
        for (String tag : asked) {
            for (String path : named) {
                // refs/tags/, so a branch of the same name is not what is read; "./" for a
                // project in a folder of a larger repository, as in fileAt.
                questions.append("refs/tags/").append(tag).append(":./").append(path)
                        .append('\n');
            }
        }
        File out = null;
        try {
            out = File.createTempFile("ontoboard-tags", ".txt");
            HOLDING_ASKED.incrementAndGet();
            STARTED.incrementAndGet();
            Process git = new ProcessBuilder("git", "cat-file", "--batch-check")
                    .directory(projectRoot)
                    .redirectOutput(out)
                    .redirectError(new File(out.getParentFile(), out.getName() + ".err"))
                    .start();
            try (OutputStream questionsTo = git.getOutputStream()) {
                questionsTo.write(questions.toString().getBytes(StandardCharsets.UTF_8));
            }
            if (!git.waitFor(60, TimeUnit.SECONDS)) {
                git.destroyForcibly();
                return null;
            }
            if (git.exitValue() != 0) {
                return null;
            }
            // One answer a line, in the order asked: "<id> blob <size>", or "<asked> missing".
            List<String> answers = Files.readAllLines(out.toPath(), StandardCharsets.UTF_8);
            if (answers.size() < asked.size() * named.size()) {
                return null;
            }
            for (int at = 0; at < asked.size(); at++) {
                for (int path = 0; path < named.size(); path++) {
                    String[] words = answers.get(at * named.size() + path).trim().split(" ");
                    if (words.length == 3 && "blob".equals(words[1])
                            && !held.containsKey(asked.get(at))) {
                        held.put(asked.get(at), new String[] {words[0], named.get(path)});
                    }
                }
            }
            return held;
        } catch (IOException noGit) {
            return null;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return null;
        } finally {
            if (out != null) {
                out.delete();
                new File(out.getParentFile(), out.getName() + ".err").delete();
            }
        }
    }

    /**
     * One {@code git cat-file --batch} in a project's folder, asked one object at a time (N2,
     * 1.158.0). Given a line naming an object, it answers {@code <id> <type> <size>}, the object's
     * bytes and a newline - or a line saying it has no such object, and nothing more - and it
     * flushes each answer, so a question can wait for its answer before the next is asked.
     *
     * <p>An answer must come within a minute, as one {@code git show} had to: past that the
     * process is ended, and each question after it is asked as before, in a process of its own.
     */
    private static final class Reader {

        /** As long as one answer may take. */
        private static final long ANSWER_MILLIS = 60_000;

        /** {@code <id> <type> <size>}: the object is there, and its bytes follow. */
        private static final java.util.regex.Pattern FOUND =
                java.util.regex.Pattern.compile("([0-9a-f]{40,64}) ([a-z]+) (\\d{1,10})");

        /** What git holds under a name. */
        static final class Answer {
            final String id;
            final String type;
            final byte[] content;

            Answer(String id, String type, byte[] content) {
                this.id = id;
                this.type = type;
                this.content = content;
            }
        }

        private final File projectRoot;
        private Process git;
        private OutputStream questions;
        private java.io.InputStream answers;
        private File errors;
        /** git could not be started, or did not answer: it is not asked again. */
        private boolean broken;
        /** When the answer asked for must have come; 0 while nothing is asked. */
        private volatile long due;

        Reader(File projectRoot) {
            this.projectRoot = projectRoot.getAbsoluteFile();
        }

        boolean serves(File root) {
            return root != null && projectRoot.equals(root.getAbsoluteFile());
        }

        /**
         * What git holds under {@code name} - {@code refs/tags/v1.0.0:./demo.owl} - or null where
         * it holds nothing so named.
         *
         * @throws IOException when git could not be asked, or did not answer in time
         */
        Answer ask(String name) throws IOException {
            if (broken) {
                throw new IOException("git did not answer an earlier question");
            }
            if (name.indexOf('\n') >= 0 || name.indexOf('\r') >= 0) {
                throw new IOException("git reads a name from one line: " + name);
            }
            try {
                if (git == null) {
                    start();
                }
                due = System.currentTimeMillis() + ANSWER_MILLIS;
                questions.write((name + "\n").getBytes(StandardCharsets.UTF_8));
                questions.flush();
                java.util.regex.Matcher found = FOUND.matcher(line());
                if (!found.matches()) {
                    // "<name> missing", or ambiguous: nothing follows.
                    return null;
                }
                long size = Long.parseLong(found.group(3));
                if (size > Integer.MAX_VALUE - 16) {
                    throw new IOException(name + " is too large to read: " + size + " bytes");
                }
                byte[] content = new byte[(int) size];
                for (int read = 0; read < content.length;) {
                    int more = answers.read(content, read, content.length - read);
                    if (more < 0) {
                        throw new IOException("git stopped in the middle of " + name);
                    }
                    read += more;
                }
                if (answers.read() != '\n') {
                    throw new IOException("git's answer for " + name + " did not end as it should");
                }
                return new Answer(found.group(1), found.group(2), content);
            } catch (IOException | RuntimeException failed) {
                broken = true;
                close();
                throw failed instanceof IOException ? (IOException) failed
                        : new IOException(failed);
            } finally {
                due = 0;
            }
        }

        /** One line of git's answer, without its newline. */
        private String line() throws IOException {
            java.io.ByteArrayOutputStream line = new java.io.ByteArrayOutputStream();
            for (int next = answers.read(); next != '\n'; next = answers.read()) {
                if (next < 0) {
                    throw new IOException("git stopped answering");
                }
                if (line.size() > 65_536) {
                    throw new IOException("git's answer has no end of line");
                }
                line.write(next);
            }
            return new String(line.toByteArray(), StandardCharsets.UTF_8);
        }

        private void start() throws IOException {
            errors = File.createTempFile("ontoboard-batch", ".err");
            STARTED.incrementAndGet();
            // Asked refs/tags/<tag>:./<path>: "./" makes git read the path from the folder it is
            // run in, as fileAt's git show does - a project may be a folder of a larger repository.
            git = new ProcessBuilder("git", "cat-file", "--batch").directory(projectRoot)
                    .redirectError(errors).start();
            questions = git.getOutputStream();
            answers = new java.io.BufferedInputStream(git.getInputStream(), 1 << 16);
            final Process watched = git;
            Thread watch = new Thread(() -> {
                try {
                    while (watched.isAlive()) {
                        long by = due;
                        if (by != 0 && System.currentTimeMillis() > by) {
                            // A read waiting on it then ends: the pipe closes with it.
                            watched.destroyForcibly();
                            return;
                        }
                        Thread.sleep(200);
                    }
                } catch (InterruptedException ended) {
                    Thread.currentThread().interrupt();
                }
            }, "OntoBoard git tags reader");
            watch.setDaemon(true);
            watch.start();
        }

        /** Ends git: given no more questions, it ends by itself, else within 5 s it is ended. */
        void close() {
            Process running = git;
            if (running == null) {
                return;
            }
            git = null;
            try {
                questions.close();
            } catch (IOException gone) {
                // It has ended already.
            }
            try {
                if (!running.waitFor(5, TimeUnit.SECONDS)) {
                    running.destroyForcibly();
                }
            } catch (InterruptedException interrupted) {
                running.destroyForcibly();
                Thread.currentThread().interrupt();
            }
            try {
                answers.close();
            } catch (IOException gone) {
                // Nothing is left to read.
            }
            errors.delete();
        }

        /**
         * A tree's files - {blob id, name} each, as {@code git ls-tree} lists its blobs - read
         * from its bytes: for each entry {@code <mode> <name>}, a zero byte and the id's bytes.
         * Its folders and submodules are left out.
         */
        static List<String[]> filesIn(Answer tree) {
            List<String[]> files = new ArrayList<String[]>();
            byte[] bytes = tree.content;
            int idLength = tree.id.length() / 2;
            int at = 0;
            while (at < bytes.length) {
                int space = indexOf(bytes, (byte) ' ', at);
                int end = space < 0 ? -1 : indexOf(bytes, (byte) 0, space + 1);
                if (end < 0 || end + 1 + idLength > bytes.length) {
                    break;
                }
                String mode = new String(bytes, at, space - at, StandardCharsets.US_ASCII);
                if (!"40000".equals(mode) && !"160000".equals(mode)) {
                    StringBuilder id = new StringBuilder(2 * idLength);
                    for (int b = end + 1; b < end + 1 + idLength; b++) {
                        id.append(Character.forDigit((bytes[b] >> 4) & 0xF, 16))
                                .append(Character.forDigit(bytes[b] & 0xF, 16));
                    }
                    files.add(new String[] {id.toString(),
                        new String(bytes, space + 1, end - space - 1, StandardCharsets.UTF_8)});
                }
                at = end + 1 + idLength;
            }
            return files;
        }

        private static int indexOf(byte[] bytes, byte wanted, int from) {
            for (int at = from; at < bytes.length; at++) {
                if (bytes[at] == wanted) {
                    return at;
                }
            }
            return -1;
        }
    }
}

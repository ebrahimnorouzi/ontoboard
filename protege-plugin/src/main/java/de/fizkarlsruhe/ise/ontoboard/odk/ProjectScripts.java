package de.fizkarlsruhe.ise.ontoboard.odk;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * The scripts a project keeps in {@code src/scripts}, and how each one would be run.
 *
 * <p>Asked for directly: "it should be possible that users have scripts and it should be run
 * everything inside the protege". Nothing in the plugin read, listed or ran them.
 *
 * <p><b>They are not peripheral.</b> An ODK Makefile sets
 * {@code SHELL = $(SCRIPTSDIR)/run-command.sh} when {@code ODK_DEBUG=yes}, so with debugging on
 * every recipe line runs through a script in this directory (OntoBoard's builds pass
 * {@code ODK_DEBUG=no}: corrected in 1.157.0). Running one by hand is the same kind of act as
 * running a target.
 *
 * <p><b>And on a real project they are container-only.</b> Measured on the one this was built
 * against: {@code run-command.sh} invokes {@code /usr/bin/time}, {@code update_repo.sh} invokes
 * {@code /tools/odk.py}, and {@code validate_id_ranges.sc} is an Ammonite script needing
 * {@code amm}. All three of those exist only inside {@code obolibrary/odkfull}. So "run it on
 * this machine" is the answer that would fail, and the container route is the real one - which
 * is why this class reports a route rather than assuming a shell.
 */
public final class ProjectScripts {

    /** Where ODK puts them, unless the Makefile says otherwise. */
    static final String DEFAULT_DIRECTORY = "src/scripts";

    /** Interpreters inferred from an extension when a script carries no shebang. */
    private static final String[][] BY_EXTENSION = {
        {".sh", "sh"},
        {".bash", "bash"},
        {".py", "python3"},
        {".pl", "perl"},
        {".rb", "ruby"},
        {".sc", "amm"},
    };

    /** One script, as found on disk. */
    public static final class Script {
        private final File file;
        private final String interpreter;
        private final boolean crlf;
        private final String whyNotRunnable;
        private final String about;

        Script(File file, String interpreter, boolean crlf, String whyNotRunnable) {
            this(file, interpreter, crlf, whyNotRunnable, null);
        }

        Script(File file, String interpreter, boolean crlf, String whyNotRunnable, String about) {
            this.file = file;
            this.interpreter = interpreter;
            this.crlf = crlf;
            this.whyNotRunnable = whyNotRunnable;
            this.about = about;
        }

        /**
         * What it is for (1.157.0, F5): its header comment - the comment under its #! line - or,
         * for ODK's own, which carry none, OntoBoard's words; else how to give it one.
         */
        public String about() {
            if (about != null) {
                return about;
            }
            String[] odks = ODKS.get(getName());
            return odks != null ? odks[1] : NO_DESCRIPTION;
        }

        /** The first sentence of {@link #about}, for the list. */
        public String purpose() {
            if (about == null) {
                String[] odks = ODKS.get(getName());
                return odks != null ? odks[0] : "No description yet";
            }
            String line = about.split("\n", 2)[0].trim();
            int end = line.indexOf(". ");
            String sentence = end < 0 ? line : line.substring(0, end + 1);
            return sentence.length() <= 100 ? sentence : sentence.substring(0, 99) + "\u2026";
        }

        /** Whether it is one of the scripts ODK puts in a project. */
        public boolean odks() {
            return ODKS.containsKey(getName());
        }

        public File getFile() {
            return file;
        }

        public String getName() {
            return file.getName();
        }

        /** The program that would run it - from its shebang, else from its extension. */
        public String getInterpreter() {
            return interpreter;
        }

        /**
         * Whether the file has Windows line endings.
         *
         * <p>Worth surfacing rather than silently working around. A shell in a Linux container
         * reading a script whose first line ends {@code \r} reports "cannot execute: required
         * file not found", naming the interpreter rather than the line ending, and people lose
         * an afternoon to it. ODK's own documentation warns about the same thing, and all three
         * scripts in the project this was measured against have CRLF endings.
         */
        public boolean hasWindowsLineEndings() {
            return crlf;
        }

        /** Why OntoBoard will not offer to run it, or null. */
        public String getWhyNotRunnable() {
            return whyNotRunnable;
        }

        public boolean isRunnable() {
            return whyNotRunnable == null;
        }

        @Override
        public String toString() {
            return getName() + (interpreter == null ? "" : " (" + interpreter + ")");
        }
    }

    /** What a script with no header comment is told. */
    static final String NO_DESCRIPTION = "No description yet: a comment at the top, under the #! "
            + "line, says what a script is for.";

    /**
     * ODK's own scripts, which carry no comment, by name: the line for the list, and the whole
     * description (1.157.0, F5).
     */
    private static final java.util.Map<String, String[]> ODKS = odks();

    private static java.util.Map<String, String[]> odks() {
        java.util.Map<String, String[]> odks = new java.util.LinkedHashMap<String, String[]>();
        odks.put(RUN_COMMAND, new String[] {
            "ODK's debugging shell, used by make only with ODK_DEBUG=yes",
            "ODK's debugging shell. With ODK_DEBUG=yes, every recipe line of the Makefile runs "
                    + "through it and is timed into debug.log; OntoBoard's builds pass "
                    + "ODK_DEBUG=no and do not use it. It is not run on its own."});
        odks.put("update_repo.sh", new String[] {
            "ODK's repository update, from older ODK.",
            "ODK's repository update, from older ODK. "
                    + "OntoBoard > Project > Update project files... does this now."});
        odks.put("validate_id_ranges.sc", new String[] {
            "ODK's check of the ID ranges, from older ODK.",
            "ODK's check of the ID ranges file, from older ODK: an Ammonite script, run by amm, "
                    + "which only ODK's container has."});
        return java.util.Collections.unmodifiableMap(odks);
    }

    /** ODK's debugging shell, which make runs a recipe line at a time. */
    static final String RUN_COMMAND = "run-command.sh";

    private ProjectScripts() {
    }

    /**
     * Every script in the project's scripts directory, in name order.
     *
     * <p>The directory is {@code src/scripts} unless the Makefile declares {@code SCRIPTSDIR},
     * which a project may move. Reading the Makefile for it rather than assuming means a
     * project that moved the directory is not told it has no scripts.
     *
     * @param ontologyDirectory the project's {@code src/ontology}
     */
    public static List<Script> in(File ontologyDirectory) {
        File directory = directoryFor(ontologyDirectory);
        List<Script> scripts = new ArrayList<Script>();
        if (directory == null || !directory.isDirectory()) {
            return scripts;
        }
        File[] found = directory.listFiles();
        if (found == null) {
            return scripts;
        }
        List<File> files = new ArrayList<File>();
        for (File candidate : found) {
            // A hidden file - .gitkeep, .DS_Store - is not a script (1.157.0).
            if (candidate.isFile() && !candidate.getName().startsWith(".")) {
                files.add(candidate);
            }
        }
        // Sorted, so the list does not reshuffle between openings of the same project.
        Collections.sort(files, new java.util.Comparator<File>() {
            @Override
            public int compare(File left, File right) {
                return left.getName().compareToIgnoreCase(right.getName());
            }
        });
        for (File file : files) {
            scripts.add(describe(file));
        }
        return Collections.unmodifiableList(scripts);
    }

    /**
     * The scripts directory, honouring a {@code SCRIPTSDIR} the Makefile declares; null when
     * there is no project around the ontology. It need not exist yet.
     */
    public static File directoryFor(File ontologyDirectory) {
        if (ontologyDirectory == null) {
            return null;
        }
        File src = ontologyDirectory.getParentFile();
        File root = src == null ? null : src.getParentFile();
        if (root == null) {
            return null;
        }
        String declared = scriptsDirIn(new File(ontologyDirectory, "Makefile"));
        if (declared != null) {
            // SCRIPTSDIR is written relative to src/ontology, which is where make runs.
            File moved = new File(ontologyDirectory, declared);
            if (moved.isDirectory()) {
                return tidied(moved);
            }
        }
        return tidied(new File(root, DEFAULT_DIRECTORY.replace('/', File.separatorChar)));
    }

    /**
     * The same directory without the {@code ..} segments in it.
     *
     * <p>A real project declares {@code SCRIPTSDIR = ../scripts}, which resolves to
     * {@code src/ontology/../scripts}. That path works, but it is shown to the user - in the
     * "looked in" message and, once it has been turned into a container path, in the command
     * they have to read and agree to before anything runs. A command with {@code ..} in the
     * middle of it is harder to check, and checking it is the whole point of showing it.
     */
    private static File tidied(File directory) {
        try {
            return directory.getCanonicalFile();
        } catch (IOException notResolvable) {
            return directory.getAbsoluteFile();
        }
    }

    /** The {@code SCRIPTSDIR = ...} a Makefile declares, or null. */
    static String scriptsDirIn(File makefile) {
        if (makefile == null || !makefile.isFile()) {
            return null;
        }
        try {
            for (String line : new String(Files.readAllBytes(makefile.toPath()),
                    StandardCharsets.UTF_8).split("\r?\n")) {
                String trimmed = line.trim();
                if (!trimmed.startsWith("SCRIPTSDIR")) {
                    continue;
                }
                int equals = trimmed.indexOf('=');
                if (equals < 0) {
                    continue;
                }
                String value = trimmed.substring(equals + 1).trim();
                if (!value.isEmpty() && !value.contains("$")) {
                    // A value built from other variables cannot be resolved without running
                    // make, and guessing at one would point the list at the wrong directory.
                    return value;
                }
            }
        } catch (IOException unreadable) {
            return null;
        }
        return null;
    }

    /**
     * One file: its interpreter, its line endings, what it is for, and whether this can offer to
     * run it.
     */
    static Script describe(File file) {
        String head = headOf(file);
        String firstLine = head == null ? null : head.split("\n", 2)[0];
        boolean crlf = firstLine != null && firstLine.endsWith("\r");
        String about = head == null ? null : headerOf(head);
        // ODK's debugging shell is make's, a recipe line at a time (1.157.0).
        String notOnItsOwn = RUN_COMMAND.equals(file.getName()) && about == null
                ? "ODK's debugging shell is make's: with ODK_DEBUG=yes it runs each recipe line "
                        + "of the Makefile. It is not a script to run on its own."
                : null;
        String shebang = interpreterFromShebang(firstLine);
        if (shebang != null) {
            return new Script(file, shebang, crlf, notOnItsOwn, about);
        }
        String name = file.getName().toLowerCase(Locale.ROOT);
        for (String[] pair : BY_EXTENSION) {
            if (name.endsWith(pair[0])) {
                return new Script(file, pair[1], crlf, notOnItsOwn, about);
            }
        }
        return new Script(file, null, crlf,
                "OntoBoard cannot tell what would run this: it has no #! line and no extension "
                        + "it recognises. Give it a shebang, or run it yourself.", about);
    }

    /**
     * The comment under a script's #! line, up to the first line that is not a comment - '#' for
     * the shells, Python, Perl and Ruby, '//' for Ammonite - its lines kept, a blank comment line
     * kept as a blank line. Null when there is none (1.157.0, F5).
     */
    static String headerOf(String head) {
        String[] lines = head.split("\r?\n", -1);
        java.util.List<String> kept = new ArrayList<String>();
        for (int at = lines.length > 0 && lines[0].startsWith("#!") ? 1 : 0; at < lines.length;
                at++) {
            String line = lines[at].trim();
            String said;
            if (line.startsWith("#") && !line.startsWith("#!")) {
                said = line.substring(1).trim();
            } else if (line.startsWith("//")) {
                said = line.substring(2).trim();
            } else {
                break;
            }
            // An editor's mode line says nothing about the script.
            if (said.contains("-*-")) {
                continue;
            }
            if (!said.isEmpty() || !kept.isEmpty() && !kept.get(kept.size() - 1).isEmpty()) {
                kept.add(said);
            }
        }
        while (!kept.isEmpty() && kept.get(kept.size() - 1).isEmpty()) {
            kept.remove(kept.size() - 1);
        }
        return kept.isEmpty() ? null : String.join("\n", kept);
    }

    /**
     * The program named by a {@code #!} line, or null.
     *
     * <p>{@code #!/usr/bin/env python3} names the program in its argument rather than in the
     * path, which is the form most scripts use now - so the last word wins where the first is
     * {@code env}.
     */
    static String interpreterFromShebang(String firstLine) {
        if (firstLine == null || !firstLine.startsWith("#!")) {
            return null;
        }
        String[] words = firstLine.substring(2).trim().split("\\s+");
        if (words.length == 0 || words[0].isEmpty()) {
            return null;
        }
        String program = words[0];
        if (program.endsWith("env") && words.length > 1) {
            program = words[1];
        }
        int slash = Math.max(program.lastIndexOf('/'), program.lastIndexOf('\\'));
        return slash < 0 ? program : program.substring(slash + 1);
    }

    /**
     * The file's first 4 KB, its line endings kept, or null when it cannot be read: its first
     * line, and the header comment under it.
     */
    private static String headOf(File file) {
        try {
            byte[] head = new byte[4096];
            int read = 0;
            try (java.io.InputStream stream = Files.newInputStream(file.toPath())) {
                for (int got; read < head.length
                        && (got = stream.read(head, read, head.length - read)) > 0;) {
                    read += got;
                }
            }
            return read <= 0 ? "" : new String(head, 0, read, StandardCharsets.UTF_8);
        } catch (IOException unreadable) {
            return null;
        }
    }

    /**
     * The path a container would use for a script, given the project's own mount.
     *
     * <p>The mount is the repository root at {@code /work}, so a host path under the root
     * becomes a {@code /work/...} path. Returning null rather than guessing when the script is
     * outside the root, because a path the container cannot see would fail inside it with a
     * message about the file rather than about the mount.
     *
     * <p>Both paths are resolved before they are compared. Comparing them as written would let
     * two things through that the container cannot see: {@code <root>/../elsewhere/x.sh}, which
     * begins with the root's own text but climbs out of it, and {@code <root>-backup/x.sh},
     * which begins with the root's text and is simply a different directory. Each would compose
     * a plausible {@code /work/...} path for a file that is not under the mount, and the
     * container would then complain about the file rather than about the mount.
     */
    static String containerPathOf(File script, File ontologyDirectory) {
        if (script == null || ontologyDirectory == null) {
            return null;
        }
        File src = ontologyDirectory.getParentFile();
        File root = src == null ? null : src.getParentFile();
        if (root == null) {
            return null;
        }
        // The trailing separator matters: without it a sibling directory whose name merely
        // starts with the root's would be accepted and mapped to a path inside the mount.
        String under = resolved(root).toLowerCase(Locale.ROOT) + "/";
        String scriptPath = resolved(script);
        if (!scriptPath.toLowerCase(Locale.ROOT).startsWith(under)) {
            return null;
        }
        return "/work/" + scriptPath.substring(under.length());
    }

    /** An absolute path with {@code ..} resolved and forward slashes, never a trailing one. */
    private static String resolved(File file) {
        File absolute;
        try {
            absolute = file.getCanonicalFile();
        } catch (IOException notResolvable) {
            absolute = file.getAbsoluteFile();
        }
        String path = absolute.getPath().replace('\\', '/');
        while (path.length() > 1 && path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        return path;
    }

    /** The interpreters this class knows, for a message that lists them. */
    static List<String> knownExtensions() {
        List<String> extensions = new ArrayList<String>();
        for (String[] pair : BY_EXTENSION) {
            extensions.add(pair[0]);
        }
        return Collections.unmodifiableList(new ArrayList<String>(Arrays.asList(
                extensions.toArray(new String[0]))));
    }
}

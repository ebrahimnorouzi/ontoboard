package de.fizkarlsruhe.ise.ontoboard.odk;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * A project script's text (1.157.0, F5): read, saved as it was read, and made new from a template.
 *
 * <p>Saved as it was read, because git shows what a save changed and a script's other bytes are
 * not the edit. The same encoding - UTF-8 when the file is that, else Latin-1, which keeps any
 * byte - and each line's own ending (S5, 1.160.0: one CRLF line made a save all CRLF): a changed
 * line takes the ending of the line it replaced, a new line the file's most common, LF on a tie.
 * Written in place, so the file keeps its executable bit: a new file moved over it would not, and
 * git would show a mode change nobody made. Never over a file that changed on disk since it was
 * read.
 */
public final class ScriptText {

    /** The file changed on disk since it was read: nothing was written. */
    public static final class ChangedOnDisk extends IOException {
        private static final long serialVersionUID = 1L;

        ChangedOnDisk(File file) {
            super(file.getName() + " changed on disk since it was opened, and was not written "
                    + "over. Revert reads it as it is now.");
        }
    }

    private final File file;
    private final byte[] read;
    private final String text;
    /**
     * What ends each line of the file, "\r\n" or "\n": one for each {@code \n} of
     * {@link #text}, in order.
     */
    private final List<String> endings;
    private final Charset charset;

    private ScriptText(File file, byte[] read, String text, List<String> endings,
            Charset charset) {
        this.file = file;
        this.read = read;
        this.text = text;
        this.endings = endings;
        this.charset = charset;
    }

    /** The script as it is on disk. */
    public static ScriptText read(File script) throws IOException {
        byte[] bytes = Files.readAllBytes(script.toPath());
        Charset charset = isUtf8(bytes) ? StandardCharsets.UTF_8 : StandardCharsets.ISO_8859_1;
        String raw = new String(bytes, charset);
        List<String> endings = new ArrayList<String>();
        for (int at = raw.indexOf('\n'); at >= 0; at = raw.indexOf('\n', at + 1)) {
            endings.add(at > 0 && raw.charAt(at - 1) == '\r' ? "\r\n" : "\n");
        }
        return new ScriptText(script, bytes, raw.replace("\r\n", "\n"), endings, charset);
    }

    /** Its text, each line ending a plain {@code \n}. */
    public String text() {
        return text;
    }

    /** Whether a line of the file ends in CRLF; a save keeps each line's own ending. */
    public boolean crlf() {
        return endings.contains("\r\n");
    }

    /** UTF-8, or Latin-1 for a file that is not UTF-8. */
    public Charset charset() {
        return charset;
    }

    public File file() {
        return file;
    }

    /**
     * Writes the edited text in place of the file, as it was read: the same encoding, and each
     * line's ending as {@link #endingsFor} chooses it. An unchanged text writes nothing.
     *
     * @return the script as now saved
     * @throws ChangedOnDisk when the file is not what was read
     */
    public ScriptText save(String edited) throws IOException {
        String normal = edited.replace("\r\n", "\n");
        if (normal.equals(text)) {
            return this;
        }
        if (!Arrays.equals(Files.readAllBytes(file.toPath()), read)) {
            throw new ChangedOnDisk(file);
        }
        if (!charset.newEncoder().canEncode(normal)) {
            throw new IOException(file.getName() + " is not UTF-8, and the text has characters "
                    + "it cannot hold. Nothing was written.");
        }
        String[] lines = normal.split("\n", -1);
        List<String> chosen = endingsFor(text.split("\n", -1), endings, lines);
        StringBuilder written = new StringBuilder(normal.length() + chosen.size());
        for (int line = 0; line < lines.length; line++) {
            written.append(lines[line]);
            if (line < chosen.size()) {
                written.append(chosen.get(line));
            }
        }
        byte[] bytes = written.toString().getBytes(charset);
        // In place: the file keeps its executable bit, which a new file moved over it would not.
        Files.write(file.toPath(), bytes, StandardOpenOption.WRITE,
                StandardOpenOption.TRUNCATE_EXISTING);
        return new ScriptText(file, bytes, normal, chosen, charset);
    }

    /**
     * The ending of each edited line but the last piece (S5, 1.160.0). The lines the edit left at
     * the head and the tail keep their own; a changed line between takes the ending of the line
     * it replaced, at the same place; a line more, or one that had none - the file's last, with
     * no line ending - the file's most common ending, LF on a tie.
     *
     * @param before  the text as read, split at each {@code \n}
     * @param endings what ended each of {@code before}'s lines but the last piece
     * @param after   the edited text, split the same way
     */
    static List<String> endingsFor(String[] before, List<String> endings, String[] after) {
        int most = Math.min(before.length, after.length);
        int head = 0;
        while (head < most && before[head].equals(after[head])) {
            head++;
        }
        int tail = 0;
        while (tail < most - head
                && before[before.length - 1 - tail].equals(after[after.length - 1 - tail])) {
            tail++;
        }
        int crlf = java.util.Collections.frequency(endings, "\r\n");
        String common = crlf > endings.size() - crlf ? "\r\n" : "\n";
        List<String> chosen = new ArrayList<String>(after.length - 1);
        for (int line = 0; line < after.length - 1; line++) {
            int was;
            if (line < head) {
                was = line;
            } else if (line >= after.length - tail) {
                was = line - after.length + before.length;
            } else {
                // Between: the line it replaced, where there was one.
                was = line < before.length - tail ? line : -1;
            }
            chosen.add(was >= 0 && was < endings.size() ? endings.get(was) : common);
        }
        return chosen;
    }

    /**
     * What is wrong with a new script's name, or null: letters, digits, '.', '_' and '-' only, not
     * hidden, and no file of that name there already.
     */
    public static String nameProblem(File folder, String name) {
        if (name == null || name.trim().isEmpty()) {
            return "Give the script a name.";
        }
        if (!name.matches("[A-Za-z0-9._-]+")) {
            return "A script's name has letters, digits, '.', '_' and '-' only: no folders and no "
                    + "spaces.";
        }
        if (name.startsWith(".")) {
            return "A name starting with '.' is a hidden file, which the scripts list leaves out.";
        }
        if (new File(folder, name).exists()) {
            return name + " is there already.";
        }
        return null;
    }

    /**
     * A new script from the template its name's ending chooses - Python for {@code .py}, the
     * shell for any other - with a header comment to replace: what it is for. The folder is made
     * when there is none; the file is written with LF line endings and made executable.
     *
     * @throws IOException when the name will not do, a file of that name is there, or it cannot
     *     be written
     */
    public static File create(File folder, String name) throws IOException {
        String problem = nameProblem(folder, name);
        if (problem != null) {
            throw new IOException(problem);
        }
        if (!folder.isDirectory() && !folder.mkdirs()) {
            throw new IOException("Could not make the folder " + folder + ".");
        }
        File script = new File(folder, name);
        // CREATE_NEW: never over a file that appeared since the name was checked.
        Files.write(script.toPath(), template(name).getBytes(StandardCharsets.UTF_8),
                StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        if (FileSystems.getDefault().supportedFileAttributeViews().contains("posix")) {
            Files.setPosixFilePermissions(script.toPath(),
                    PosixFilePermissions.fromString("rwxr-xr-x"));
        } else {
            script.setExecutable(true, false);
        }
        return script;
    }

    /** The template for a new script of this name. */
    static String template(String name) {
        String header = "# What this script does, in a sentence: Project scripts shows it beside "
                + "the name.\n"
                + "# Run it from Project scripts, which shows the command first.\n";
        if (name.toLowerCase(java.util.Locale.ROOT).endsWith(".py")) {
            return "#!/usr/bin/env python3\n" + header + "import sys\n\n\n"
                    + "def main(arguments):\n"
                    + "    print(\"" + name + " has nothing to do yet.\")\n"
                    + "    return 0\n\n\n"
                    + "if __name__ == \"__main__\":\n"
                    + "    sys.exit(main(sys.argv[1:]))\n";
        }
        return "#!/bin/sh\n" + header + "set -e\n\n"
                + "echo \"" + name + " has nothing to do yet.\"\n";
    }

    private static boolean isUtf8(byte[] bytes) {
        try {
            StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes));
            return true;
        } catch (CharacterCodingException notUtf8) {
            return false;
        }
    }
}

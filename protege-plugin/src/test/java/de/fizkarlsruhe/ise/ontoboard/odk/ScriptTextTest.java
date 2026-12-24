package de.fizkarlsruhe.ise.ontoboard.odk;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.attribute.PosixFilePermissions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A project script read, saved as it was read, and made new (1.157.0, F5): its bytes, its line
 * endings and its executable bit stay as they were, and nothing is written over a file that
 * changed on disk.
 */
class ScriptTextTest {

    private static File write(File folder, String name, byte[] bytes) throws IOException {
        File file = new File(folder, name);
        Files.write(file.toPath(), bytes);
        return file;
    }

    private static byte[] utf8(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private static boolean posix() {
        return FileSystems.getDefault().supportedFileAttributeViews().contains("posix");
    }

    /** Saved without an edit, a script is the same bytes, mixed line endings and all. */
    @Test
    void aScriptIsSavedAsItWasRead(@TempDir File folder) throws Exception {
        byte[] bytes = utf8("#!/bin/sh\r\n# Tidies.\r\necho hi\n");
        File script = write(folder, "tidy.sh", bytes);

        ScriptText read = ScriptText.read(script);
        read.save(read.text());

        assertArrayEquals(bytes, Files.readAllBytes(script.toPath()));
    }

    @Test
    void aCrlfScriptStaysCrlf(@TempDir File folder) throws Exception {
        File script = write(folder, "a.sh", utf8("#!/bin/sh\r\necho a\r\n"));

        ScriptText read = ScriptText.read(script);
        assertTrue(read.crlf());
        read.save(read.text() + "echo b\n");

        assertArrayEquals(utf8("#!/bin/sh\r\necho a\r\necho b\r\n"),
                Files.readAllBytes(script.toPath()));
    }

    @Test
    void anLfScriptStaysLf(@TempDir File folder) throws Exception {
        File script = write(folder, "a.sh", utf8("#!/bin/sh\necho a\n"));

        ScriptText read = ScriptText.read(script);
        assertFalse(read.crlf());
        read.save("#!/bin/sh\necho b\n");

        assertArrayEquals(utf8("#!/bin/sh\necho b\n"), Files.readAllBytes(script.toPath()));
    }

    /**
     * S5 (1.160.0): one CRLF line made every line of a save CRLF, so git showed each line of a
     * mixed script changed. Each line keeps its own ending; a changed line, the one of the line
     * it replaced - and a second save goes on from what the first wrote.
     */
    @Test
    void aMixedFileKeepsEachLinesEnding(@TempDir File folder) throws Exception {
        File script = write(folder, "mixed.sh", utf8("a\r\nb\nc\r\n"));

        ScriptText saved = ScriptText.read(script).save("a\nB\nc\n");

        assertArrayEquals(utf8("a\r\nB\nc\r\n"), Files.readAllBytes(script.toPath()));
        saved.save("A\nB\nc\n");
        assertArrayEquals(utf8("A\r\nB\nc\r\n"), Files.readAllBytes(script.toPath()));
    }

    /** S5: a line added takes the file's most common ending. */
    @Test
    void aLineAddedToAMixedFileTakesTheMostCommonEnding(@TempDir File folder) throws Exception {
        File script = write(folder, "mixed.sh", utf8("a\r\nb\nc\r\n"));

        ScriptText.read(script).save("a\nb\nc\nd\n");

        assertArrayEquals(utf8("a\r\nb\nc\r\nd\r\n"), Files.readAllBytes(script.toPath()));
    }

    /** S5: as many CRLF lines as LF lines, a line added takes LF - a choice, not a record. */
    @Test
    void aTieGivesLf(@TempDir File folder) throws Exception {
        File script = write(folder, "tied.sh", utf8("a\r\nb\n"));

        ScriptText.read(script).save("a\nb\nc\n");

        assertArrayEquals(utf8("a\r\nb\nc\n"), Files.readAllBytes(script.toPath()));
    }

    /**
     * S5: the file's last line had no ending; with a line after it, it takes the most common
     * one, and the new last line has none, as the edit has it.
     */
    @Test
    void aLastLineWithoutAnEndingTakesTheCommonOneWhenALineFollows(@TempDir File folder)
            throws Exception {
        File script = write(folder, "open.sh", utf8("a\r\nb"));

        ScriptText.read(script).save("a\nb\nc");

        assertArrayEquals(utf8("a\r\nb\r\nc"), Files.readAllBytes(script.toPath()));
    }

    /** A script that is not UTF-8 is read and written as Latin-1, its bytes kept. */
    @Test
    void aLatin1ScriptKeepsItsBytes(@TempDir File folder) throws Exception {
        byte[] latin1 = {'#', '!', '/', 'b', 'i', 'n', '/', 's', 'h', '\n', '#', ' ', (byte) 0xE9, '\n'};
        File script = write(folder, "old.sh", latin1);

        ScriptText read = ScriptText.read(script);
        assertEquals(StandardCharsets.ISO_8859_1, read.charset());
        read.save(read.text() + "echo ok\n");

        byte[] now = Files.readAllBytes(script.toPath());
        assertEquals((byte) 0xE9, now[12]);
        assertEquals(latin1.length + "echo ok\n".length(), now.length);
    }

    @Test
    void savingKeepsTheExecutableBit(@TempDir File folder) throws Exception {
        assumeTrue(posix(), "a file system with an executable bit");
        File script = write(folder, "run.sh", utf8("#!/bin/sh\necho a\n"));
        Files.setPosixFilePermissions(script.toPath(), PosixFilePermissions.fromString("rwxr-xr-x"));

        ScriptText.read(script).save("#!/bin/sh\necho b\n");

        assertEquals("rwxr-xr-x",
                PosixFilePermissions.toString(Files.getPosixFilePermissions(script.toPath())));
    }

    /** A script changed on disk since it was read is not written over. */
    @Test
    void aScriptChangedOnDiskIsNotOverwritten(@TempDir File folder) throws Exception {
        File script = write(folder, "a.sh", utf8("#!/bin/sh\necho a\n"));
        ScriptText read = ScriptText.read(script);
        Files.write(script.toPath(), utf8("#!/bin/sh\necho theirs\n"));

        assertThrows(ScriptText.ChangedOnDisk.class, () -> read.save("#!/bin/sh\necho mine\n"));
        assertArrayEquals(utf8("#!/bin/sh\necho theirs\n"), Files.readAllBytes(script.toPath()));
    }

    @Test
    void aNewShellScriptIsMadeFromTheTemplate(@TempDir File folder) throws Exception {
        File made = ScriptText.create(folder, "tidy.sh");

        String text = new String(Files.readAllBytes(made.toPath()), StandardCharsets.UTF_8);
        assertTrue(text.startsWith("#!/bin/sh\n# "), text);
        assertTrue(text.contains("set -e"), text);
        assertFalse(text.contains("\r"), "LF only");
        assertTrue(ProjectScripts.describe(made).purpose().startsWith("What this script does"),
                ProjectScripts.describe(made).purpose());
    }

    @Test
    void aNewPythonScriptIsMadeFromTheTemplate(@TempDir File folder) throws Exception {
        File made = ScriptText.create(folder, "count.py");

        String text = new String(Files.readAllBytes(made.toPath()), StandardCharsets.UTF_8);
        assertTrue(text.startsWith("#!/usr/bin/env python3\n# "), text);
        assertEquals("python3", ProjectScripts.describe(made).getInterpreter());
    }

    @Test
    void aNewScriptMakesTheFolder(@TempDir File root) throws Exception {
        File folder = new File(new File(root, "src"), "scripts");

        File made = ScriptText.create(folder, "tidy.sh");

        assertTrue(made.isFile());
    }

    @Test
    void aNewScriptIsExecutable(@TempDir File folder) throws Exception {
        assumeTrue(posix(), "a file system with an executable bit");

        assertTrue(Files.isExecutable(ScriptText.create(folder, "tidy.sh").toPath()));
    }

    /** A new script is never written over one already there. */
    @Test
    void aNewScriptIsNeverWrittenOverAnother(@TempDir File folder) throws Exception {
        File there = write(folder, "tidy.sh", utf8("#!/bin/sh\necho mine\n"));

        assertThrows(IOException.class, () -> ScriptText.create(folder, "tidy.sh"));
        assertArrayEquals(utf8("#!/bin/sh\necho mine\n"), Files.readAllBytes(there.toPath()));
    }

    @Test
    void aNameIsChecked(@TempDir File folder) throws Exception {
        write(folder, "taken.sh", utf8("#!/bin/sh\n"));

        for (String bad : new String[] {"", "a/b.sh", "a\\b.sh", "a b.sh", ".hidden.sh", "taken.sh"}) {
            assertNotNull(ScriptText.nameProblem(folder, bad), "'" + bad + "'");
        }
        assertNull(ScriptText.nameProblem(folder, "ok-name_1.sh"));
    }
}

package de.fizkarlsruhe.ise.ontoboard.proc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * S3 on Windows (1.160.0): what a program of Cygwin's family started, read from the family's
 * own table - Git for Windows' {@code ps -e}, as it printed it on 2026-12-22 while a script's
 * {@code sleep} ran on after Stop. Words and numbers only: no process is started here.
 */
class CygwinProcessesTest {

    /**
     * Git's table while the script ran: its shell (Windows' 60808) and the shell's
     * {@code sleep} (95380), and beside them another session's shell with a {@code sleep} of
     * its own, a Java, and the {@code ps} that printed this.
     */
    private static final List<String> SEEN = Arrays.asList(
            "      PID    PPID    PGID     WINPID   TTY         UID    STIME COMMAND",
            "    59269       1   59269      47500  ?        1064181 16:12:56 /usr/bin/bash",
            "    59260       1   59260      60808  ?        1064181 16:12:55 /usr/bin/sh",
            "    48034       1   48034      76432  ?        1064181 11:57:12 /usr/bin/bash",
            "    59241   59205   59202      77036  ?        1064181 16:12:53 "
                    + "/c/Program Files/Java/jdk-11/bin/java",
            "    59263   59260   59260      95380  ?        1064181 16:12:56 /usr/bin/sleep",
            "    58874   48034   48034      79260  ?        1064181 16:12:08 /usr/bin/sleep",
            "    59356       1   59356      66224  ?        1064181 16:13:06 /usr/bin/ps");

    private static Set<Long> ids(Long... ids) {
        return new HashSet<Long>(Arrays.asList(ids));
    }

    private static List<Long> windowsIds(List<CygwinProcesses.Row> rows) {
        List<Long> ids = new ArrayList<Long>();
        for (CygwinProcesses.Row row : rows) {
            ids.add(row.windowsId());
        }
        return ids;
    }

    @Test
    void theTableIsRead() {
        List<CygwinProcesses.Row> table = CygwinProcesses.parse(SEEN);

        assertNotNull(table);
        assertEquals(7, table.size());
        CygwinProcesses.Row sleep = table.get(4);
        assertEquals(59263, sleep.id());
        assertEquals(59260, sleep.parent());
        assertEquals(59260, sleep.group());
        assertEquals(95380, sleep.windowsId());
    }

    /** The case as seen: Windows held the shell alone, and the table names its sleep. */
    @Test
    void whatAShellStartedIsFoundByItsParent() {
        List<CygwinProcesses.Row> below = CygwinProcesses.startedBy(
                CygwinProcesses.parse(SEEN), ids(60808L));

        assertEquals(Collections.singletonList(95380L), windowsIds(below),
                "the script's sleep, and not the other session's");
    }

    /** Nothing of the family in what Windows held: nothing from its table. */
    @Test
    void aTreeWithNoneOfTheFamilyGetsNothing() {
        assertTrue(CygwinProcesses.startedBy(CygwinProcesses.parse(SEEN), ids(4L, 123456L))
                .isEmpty());
    }

    /**
     * A program whose parent has ended - the family then says parent 1 - still has the group
     * of the shell that leads it.
     */
    @Test
    void aProgramWhoseParentEndedIsFoundByItsGroup() {
        List<CygwinProcesses.Row> table = CygwinProcesses.parse(Arrays.asList(
                "      PID    PPID    PGID     WINPID   TTY         UID    STIME COMMAND",
                "    59260       1   59260      60808  ?        1064181 16:12:55 /usr/bin/sh",
                "    59270       1   59260      95390  ?        1064181 16:12:57 /usr/bin/sleep",
                "    58874   48034   48034      79260  ?        1064181 16:12:08 /usr/bin/sleep"));

        assertEquals(Collections.singletonList(95390L),
                windowsIds(CygwinProcesses.startedBy(table, ids(60808L))));
    }

    /**
     * A group is followed from the program that leads it and from no other: one of ours that
     * is in another's group does not make that group ours.
     */
    @Test
    void aGroupIsFollowedOnlyFromItsLeader() {
        List<CygwinProcesses.Row> table = CygwinProcesses.parse(Arrays.asList(
                "      PID    PPID    PGID     WINPID   TTY         UID    STIME COMMAND",
                "    48034       1   48034      76432  ?        1064181 11:57:12 /usr/bin/bash",
                "    59263   48034   48034      95380  ?        1064181 16:12:56 /usr/bin/sh",
                "    58874   48034   48034      79260  ?        1064181 16:12:08 /usr/bin/sleep"));

        assertTrue(CygwinProcesses.startedBy(table, ids(95380L)).isEmpty(),
                "the leader's other program is not ours");
    }

    /**
     * A generation at a time: what one of them started in turn is asked for once that one is
     * held to be ours - the tree looks at each before it takes it.
     */
    @Test
    void whatAProgramStartedInTurnComesWithTheNextAsking() {
        List<CygwinProcesses.Row> table = CygwinProcesses.parse(Arrays.asList(
                "      PID    PPID    PGID     WINPID   TTY         UID    STIME COMMAND",
                "    59260       1   59260      60808  ?        1064181 16:12:55 /usr/bin/sh",
                "    59263   59260   59263      95380  ?        1064181 16:12:56 /usr/bin/make",
                "    59300   59263   59263      95400  ?        1064181 16:12:57 /usr/bin/sh"));

        assertEquals(Collections.singletonList(95380L),
                windowsIds(CygwinProcesses.startedBy(table, ids(60808L))));
        assertEquals(Collections.singletonList(95400L),
                windowsIds(CygwinProcesses.startedBy(table, ids(60808L, 95380L))));
    }

    /** A stopped or waiting program has a letter before its numbers. */
    @Test
    void aRowWithAStateLetterIsRead() {
        List<CygwinProcesses.Row> table = CygwinProcesses.parse(Arrays.asList(
                "      PID    PPID    PGID     WINPID   TTY         UID    STIME COMMAND",
                "I   59263   59260   59260      95380  pty0     1064181   Dec 21 /usr/bin/cat"));

        assertEquals(1, table.size());
        assertEquals(59263, table.get(0).id());
        assertEquals(95380, table.get(0).windowsId());
    }

    /** A line that is no row is left out, and the rows around it stay. */
    @Test
    void aLineThatIsNoRowIsLeftOut() {
        List<CygwinProcesses.Row> table = CygwinProcesses.parse(Arrays.asList(
                "      PID    PPID    PGID     WINPID   TTY         UID    STIME COMMAND",
                "",
                "    59260       1   59260      60808  ?        1064181 16:12:55 /usr/bin/sh",
                "    what is this",
                "    59263   59260   59260      95380  ?        1064181 16:12:56 /usr/bin/sleep"));

        assertEquals(Arrays.asList(60808L, 95380L), windowsIds(table));
    }

    /**
     * A program that has ended, and that its parent has not collected yet, stays in the table
     * as {@code <defunct>} with the Windows id it had. Such a row is nobody to stop. The rows
     * here are made after ps's own word for it: this machine's table never showed one.
     */
    @Test
    void aRowOfAnEndedProgramIsLeftOut() {
        List<CygwinProcesses.Row> table = CygwinProcesses.parse(Arrays.asList(
                "      PID    PPID    PGID     WINPID   TTY         UID    STIME COMMAND",
                "    59260       1   59260      60808  ?        1064181 16:12:55 /usr/bin/sh",
                "    59263   59260   59260      95380  ?        1064181 16:12:56 <defunct>",
                "    59264   59260   59260      95384  ?        1064181 16:12:56 /usr/bin/sleep"));

        assertEquals(Arrays.asList(60808L, 95384L), windowsIds(table));
        assertEquals(Collections.singletonList(95384L),
                windowsIds(CygwinProcesses.startedBy(table, ids(60808L))),
                "the id an ended program had is not taken for a program the shell started");
    }

    /**
     * Nor does an ended program lead a group: the Windows id in its row may be the id that
     * one of ours has now, and what its group still holds is not ours by that.
     */
    @Test
    void anEndedProgramLeadsNoGroup() {
        List<CygwinProcesses.Row> table = CygwinProcesses.parse(Arrays.asList(
                "      PID    PPID    PGID     WINPID   TTY         UID    STIME COMMAND",
                "    59100       1   59100      60808  ?        1064181 16:02:10 <defunct>",
                "    59101       1   59100      70000  ?        1064181 16:02:11 /usr/bin/sleep",
                "    59260       1   59260      60808  ?        1064181 16:12:55 /usr/bin/sh"));

        assertTrue(CygwinProcesses.startedBy(table, ids(60808L)).isEmpty(),
                "another's program, in the group an ended program led, is not ours");
    }

    /** Words that are not the table - another program called ps, an error - are no table. */
    @Test
    void wordsThatAreNotTheTableAreNone() {
        assertNull(CygwinProcesses.parse(null));
        assertNull(CygwinProcesses.parse(Collections.<String>emptyList()));
        assertNull(CygwinProcesses.parse(Arrays.asList("ps: unknown option -- e",
                "Try `ps --help' for more information.")));
        assertNull(CygwinProcesses.parse(Arrays.asList(
                "  PID TTY          TIME CMD", "  812 pts/0    00:00:00 bash")));
    }

    /** A program of the family has the family's runtime beside it; any other has not. */
    @Test
    void theRuntimeBesideAProgramTellsTheFamily(@TempDir Path folder) throws Exception {
        Path gits = Files.createDirectories(folder.resolve("Git").resolve("usr").resolve("bin"));
        Files.write(gits.resolve("sh.exe"), new byte[0]);
        Files.write(gits.resolve("msys-2.0.dll"), new byte[0]);
        Path cygwins = Files.createDirectories(folder.resolve("cygwin64").resolve("bin"));
        Files.write(cygwins.resolve("bash.exe"), new byte[0]);
        Files.write(cygwins.resolve("cygwin1.dll"), new byte[0]);
        Path windows = Files.createDirectories(folder.resolve("System32"));
        Files.write(windows.resolve("cmd.exe"), new byte[0]);

        assertEquals(gits.toFile(),
                CygwinProcesses.familyFolderOf(gits.resolve("sh.exe").toString()));
        assertEquals(cygwins.toFile(),
                CygwinProcesses.familyFolderOf(cygwins.resolve("bash.exe").toString()));
        assertNull(CygwinProcesses.familyFolderOf(windows.resolve("cmd.exe").toString()));
        assertNull(CygwinProcesses.familyFolderOf(null));
        assertNull(CygwinProcesses.familyFolderOf(""));
        assertNull(CygwinProcesses.familyFolderOf("sh.exe"), "a bare name has no folder");
    }

    /** A ps that is not there cannot be asked: no lines, and nothing thrown. */
    @Test
    void aPsThatIsNotThereGivesNothing(@TempDir Path folder) {
        assertNull(CygwinProcesses.ask(new File(folder.toFile(), "ps.exe")));
    }
}

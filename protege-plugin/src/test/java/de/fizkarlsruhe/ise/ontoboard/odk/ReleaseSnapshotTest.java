package de.fizkarlsruhe.ise.ontoboard.odk;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * D6 (1.155.0 study walk): a release that stopped left the files its run had rewritten - the
 * refreshed modules, the release files at the project's top - and said nothing of them. A release
 * now keeps a copy of what ODK's targets may write before its first run, and when it stops it can
 * name exactly what changed and put each file back.
 */
class ReleaseSnapshotTest {

    @TempDir
    File temp;

    private File root;
    private File ontology;

    private static File write(File file, String text) throws IOException {
        Files.createDirectories(file.getParentFile().toPath());
        Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
        return file;
    }

    private static String read(File file) throws IOException {
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    @BeforeEach
    void aProject() throws IOException {
        root = new File(temp, "egg");
        ontology = new File(root, "src/ontology");
        write(new File(root, "egg.owl"), "the 0.9.0 release");
        write(new File(root, "README.md"), "# egg");
        write(new File(ontology, "egg-edit.owl"), "the edit file");
        write(new File(ontology, "imports/bfo_import.owl"), "bfo module, old");
        write(new File(ontology, "imports/iao_import.owl"), "iao module");
        write(new File(ontology, "imports/iao_terms.txt"), "IAO:0000115");
        write(new File(ontology, "mirror/bfo.owl"), "a mirror, git-ignored and large");
        write(new File(ontology, "tmp/seed.txt"), "make's scratch");
        write(new File(root, "src/patterns/definitions.owl"), "pattern definitions");
    }

    /**
     * D7 (1.156.0): which import held a term the release lost is read from the module as it was
     * before the run - the copy - and a file the copy does not hold has nothing to say.
     */
    @Test
    void beforeGivesEachFileAsItWasKept() throws IOException {
        ReleaseSnapshot snapshot = ReleaseSnapshot.take(root, ontology);
        try {
            File module = new File(ontology, "imports/bfo_import.owl");
            write(module, "bfo module, refreshed");

            assertEquals("bfo module, old", read(snapshot.before(module)));
            org.junit.jupiter.api.Assertions.assertNull(
                    snapshot.before(new File(ontology, "imports/pato_import.owl")));
            org.junit.jupiter.api.Assertions.assertNull(
                    snapshot.before(new File(ontology, "mirror/bfo.owl")), "a mirror is not kept");
        } finally {
            snapshot.discard();
        }
    }

    /** What the run changed, and only that: rewritten, new and gone; a mirror and tmp/ are not kept. */
    @Test
    void changedListsExactlyTheRewrittenFiles() throws IOException {
        ReleaseSnapshot snapshot = ReleaseSnapshot.take(root, ontology);
        write(new File(ontology, "imports/bfo_import.owl"), "bfo module, refreshed");
        write(new File(ontology, "imports/iao_import.owl"), "iao module");
        write(new File(root, "egg.obo"), "format-version: 1.2");
        Files.delete(new File(root, "src/patterns/definitions.owl").toPath());
        write(new File(ontology, "mirror/bfo.owl"), "a newer mirror");
        write(new File(ontology, "tmp/seed.txt"), "make's other scratch");

        assertEquals(Arrays.asList("egg.obo", "src/ontology/imports/bfo_import.owl",
                "src/patterns/definitions.owl"), relative(snapshot.changed()));
        snapshot.discard();
    }

    @Test
    void restorePutsBackEachByteAndRemovesNewFiles() throws IOException {
        byte[] before = Files.readAllBytes(new File(ontology, "imports/bfo_import.owl").toPath());
        ReleaseSnapshot snapshot = ReleaseSnapshot.take(root, ontology);
        write(new File(ontology, "imports/bfo_import.owl"), "bfo module, refreshed");
        write(new File(root, "egg.obo"), "format-version: 1.2");
        write(new File(root, "imports/bfo_import.owl"), "the module, copied to the top");
        Files.delete(new File(root, "src/patterns/definitions.owl").toPath());

        snapshot.restore();

        assertArrayEquals(before,
                Files.readAllBytes(new File(ontology, "imports/bfo_import.owl").toPath()));
        assertFalse(new File(root, "egg.obo").exists(), "a file the run made is gone again");
        assertFalse(new File(root, "imports/bfo_import.owl").exists());
        assertEquals("pattern definitions", read(new File(root, "src/patterns/definitions.owl")));
        assertTrue(snapshot.changed().isEmpty(), "nothing differs from the copy now");
        snapshot.discard();
        assertFalse(snapshot.folder().exists(), "discard takes the copy away");
    }

    /**
     * The copy is made with today's dates: a machine's cleanup of temporary files a week old took
     * copies made with their originals' dates in the middle of a run (memory, 1.153.0).
     */
    @Test
    void copiesHaveFreshDates() throws IOException {
        File old = new File(ontology, "imports/iao_import.owl");
        Files.setLastModifiedTime(old.toPath(),
                FileTime.fromMillis(System.currentTimeMillis() - 30L * 24 * 3600 * 1000));

        ReleaseSnapshot snapshot = ReleaseSnapshot.take(root, ontology);

        File copy = new File(snapshot.folder(), "src/ontology/imports/iao_import.owl");
        assertTrue(copy.isFile(), "the copy keeps the file's place: " + copy);
        assertTrue(copy.lastModified() > System.currentTimeMillis() - 60_000L,
                "copied with a fresh date");
        assertTrue(snapshot.folder().getAbsolutePath().startsWith(
                new File(System.getProperty("java.io.tmpdir")).getAbsolutePath()),
                "under the system's temporary folder");
        snapshot.discard();
    }

    /**
     * The 1.156.0 review: kept behind with Keep working, a release runs while the person works and
     * saves the edit file, or moves the board and so saves its file. A release only reads the edit
     * file and never writes OntoBoard's files beside an ontology - the board, its look, a graph's
     * build record - so they are not kept: never named as the run's, never put back over what the
     * person saved.
     */
    @Test
    void whatThePersonSavesWhileTheReleaseRunsIsNeverPutBack() throws IOException {
        File edit = new File(ontology, "egg-edit.owl");
        File board = write(new File(ontology, "egg-edit.owl.ontoboard.json"), "the board");
        File look = write(new File(ontology, "egg-edit.owl.ontoboard-look.json"), "its look");
        File record = write(new File(root, "kg.ttl.ontoboard-built.json"), "a graph's record");
        ReleaseSnapshot snapshot = ReleaseSnapshot.take(root, ontology, edit);
        try {
            write(edit, "the edit file, saved while the release ran");
            write(board, "the board, its boxes moved meanwhile");
            write(look, "its look, changed meanwhile");
            write(record, "built again meanwhile");
            write(new File(ontology, "imports/bfo_import.owl"), "bfo module, refreshed");

            assertEquals(Arrays.asList("src/ontology/imports/bfo_import.owl"),
                    relative(snapshot.changed()), "only what the release's run wrote");
            snapshot.restore();

            assertEquals("bfo module, old", read(new File(ontology, "imports/bfo_import.owl")));
            assertEquals("the edit file, saved while the release ran", read(edit));
            assertEquals("the board, its boxes moved meanwhile", read(board));
            assertEquals("its look, changed meanwhile", read(look));
            assertEquals("built again meanwhile", read(record));
            org.junit.jupiter.api.Assertions.assertNull(snapshot.before(edit),
                    "the edit file is not in the copy");
        } finally {
            snapshot.discard();
        }
    }

    /**
     * N58 (1.157.0): a later start opens the copy again from its list - what it kept, and when
     * each file had last changed - and puts back as the release would have, dates and all.
     */
    @Test
    void aCopyIsOpenedAgainFromItsList() throws IOException {
        File module = new File(ontology, "imports/bfo_import.owl");
        FileTime then = FileTime.fromMillis(System.currentTimeMillis() - 3L * 24 * 3600 * 1000);
        Files.setLastModifiedTime(module.toPath(), then);
        File edit = new File(ontology, "egg-edit.owl");
        ReleaseSnapshot taken = ReleaseSnapshot.take(root, ontology, edit);
        try {
            write(module, "bfo module, refreshed");
            write(new File(root, "egg.obo"), "format-version: 1.2");

            ReleaseSnapshot again = ReleaseSnapshot.reopen(root, ontology, edit, taken.folder());

            assertEquals(relative(taken.changed()), relative(again.changed()));
            again.restore();
            assertEquals("bfo module, old", read(module));
            assertEquals(then.toMillis(), Files.getLastModifiedTime(module.toPath()).toMillis(),
                    "with the date it had");
            assertFalse(new File(root, "egg.obo").exists(), "a file the run made is gone");
        } finally {
            taken.discard();
        }
    }

    /**
     * N58: a copy the system's cleanup took a file from is not opened again - it would put back
     * too little, and take the file it lost for one the run made, and delete it - nor is one whose
     * list is cut short.
     */
    @Test
    void aCopyThatIsNotWholeIsNotOpenedAgain() throws IOException {
        File edit = new File(ontology, "egg-edit.owl");
        ReleaseSnapshot taken = ReleaseSnapshot.take(root, ontology, edit);
        try {
            File list = new File(taken.folder(), ReleaseSnapshot.KEPT_LIST);
            List<String> lines = Files.readAllLines(list.toPath(), StandardCharsets.UTF_8);
            Files.write(list.toPath(), lines.subList(0, lines.size() - 1), StandardCharsets.UTF_8);
            org.junit.jupiter.api.Assertions.assertNull(
                    ReleaseSnapshot.reopen(root, ontology, edit, taken.folder()),
                    "its list cut short");

            Files.write(list.toPath(), lines, StandardCharsets.UTF_8);
            org.junit.jupiter.api.Assertions.assertNotNull(
                    ReleaseSnapshot.reopen(root, ontology, edit, taken.folder()), "whole again");
            Files.delete(new File(taken.folder(), "src/ontology/imports/iao_import.owl").toPath());
            org.junit.jupiter.api.Assertions.assertNull(
                    ReleaseSnapshot.reopen(root, ontology, edit, taken.folder()),
                    "a file it kept gone");
        } finally {
            taken.discard();
        }
    }

    /**
     * A copy's list reaches nothing beyond the project (1.157.0's review, finding 9): a line
     * {@code ../beyond.txt} passed, and Put them back wrote the copy's file outside the project. A
     * project fetched from elsewhere can bring a mark, and a copy where the mark points.
     */
    @Test
    void aCopysListReachesNothingBeyondTheProject() throws IOException {
        File edit = new File(ontology, "egg-edit.owl");
        File crafted = new File(temp, "copies/crafted");
        write(new File(temp, "copies/beyond.txt"), "planted");
        write(new File(crafted, ReleaseSnapshot.KEPT_LIST), "0\t../beyond.txt\nkept\t1\n");

        ReleaseSnapshot opened = ReleaseSnapshot.reopen(root, ontology, edit, crafted);
        if (opened != null) {
            opened.restore();
        }

        assertFalse(new File(temp, "beyond.txt").exists(), "nothing is written beyond the project");
        org.junit.jupiter.api.Assertions.assertNull(opened,
                "a list naming a file beyond the project is not opened");
    }

    /**
     * A mark names its edit file beside it, by its name alone (finding 9): one naming a file in
     * another folder would make another project the one whose files are put back.
     */
    @Test
    void aMarkNamesItsEditFileBesideIt() throws IOException {
        File mark = write(new File(ontology, ReleaseSnapshot.MARK), "{\"version\": \"1.0.0\","
                + " \"started\": \"2026-12-02T14:05:00+01:00\", \"copy\": \"somewhere\","
                + " \"editFile\": \"../../elsewhere/src/ontology/other-edit.owl\"}\n");

        org.junit.jupiter.api.Assertions.assertThrows(IOException.class,
                () -> ReleaseSnapshot.Mark.read(mark));
    }

    /**
     * S2 (1.160.0): a mark names the release's container and the program that runs it, for the
     * next open to ask whether the container still runs before it offers the files back.
     */
    @Test
    void aMarkNamesItsContainer() throws IOException {
        File mark = new File(ontology, ReleaseSnapshot.MARK);
        ReleaseSnapshot.Mark.write(mark, "1.0.0", 1766300000000L, new File(temp, "copy"),
                new File(ontology, "egg-edit.owl"), "podman", "ontoboard-release-19b3c1d2e40-1");

        ReleaseSnapshot.Mark read = ReleaseSnapshot.Mark.read(mark);

        assertEquals("podman", read.runtime());
        assertEquals("ontoboard-release-19b3c1d2e40-1", read.container());
    }

    /** A mark 1.159.0 wrote, before a release named its container: none to ask about. */
    @Test
    void anOlderMarkReadsWithoutAContainer() throws IOException {
        File mark = write(new File(ontology, ReleaseSnapshot.MARK), "{\"version\": \"1.0.0\","
                + " \"started\": \"2026-12-02T14:05:00+01:00\", \"copy\": \"somewhere\","
                + " \"editFile\": \"egg-edit.owl\"}\n");

        ReleaseSnapshot.Mark read = ReleaseSnapshot.Mark.read(mark);

        assertEquals("", read.container());
        assertEquals("", read.runtime());
    }

    /**
     * A container's name goes into a command at the next open: a mark that names one OntoBoard
     * did not name - another container, words a command would take for an option - or names one
     * with no program to run it, is not read.
     */
    @Test
    void aMarkNamingAContainerOntoBoardDidNotNameIsNotRead() throws IOException {
        String[][] named = {{"docker", "my-database"}, {"docker", "--help"},
                {"docker", "ontoboard-release-19b3c1d2e40-1 x"},
                {"", "ontoboard-release-19b3c1d2e40-1"}};
        for (final String[] each : named) {
            final File mark = write(new File(ontology, ReleaseSnapshot.MARK), "{\"version\": "
                    + "\"1.0.0\", \"started\": \"2026-12-02T14:05:00+01:00\", \"copy\": "
                    + "\"somewhere\", \"editFile\": \"egg-edit.owl\", \"runtime\": \"" + each[0]
                    + "\", \"container\": \"" + each[1] + "\"}\n");

            org.junit.jupiter.api.Assertions.assertThrows(IOException.class,
                    () -> ReleaseSnapshot.Mark.read(mark), Arrays.toString(each));
        }
    }

    private List<String> relative(List<File> files) {
        List<String> names = new ArrayList<String>();
        for (File file : files) {
            names.add(root.toPath().relativize(file.toPath()).toString().replace('\\', '/'));
        }
        return names;
    }
}

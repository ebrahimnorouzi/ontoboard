package de.fizkarlsruhe.ise.ontoboard.menu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.menu.UnfinishedReleaseNotice.Answer;
import de.fizkarlsruhe.ise.ontoboard.menu.UnfinishedReleaseNotice.Question;
import de.fizkarlsruhe.ise.ontoboard.odk.ReleaseSnapshot;
import de.fizkarlsruhe.ise.ontoboard.odk.seed.Goldens;
import de.fizkarlsruhe.ise.ontoboard.proc.ProcessRunner;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A release Protégé was closed during, said when its project is opened again, with the files its
 * run changed offered back (finding 6 of the 1.156.0 review, N58, 1.157.0). The release here is
 * what one Protégé was closed during leaves: its copy, its mark, and the files its run changed.
 */
class UnfinishedReleaseNoticeTest {

    @TempDir
    File temp;

    private File root;
    private File edit;
    private File module;
    private File released;
    private ReleaseSnapshot copy;
    /** 2 December 2026 at 14:05, wherever the test runs. */
    private final long started = LocalDateTime.of(2026, 12, 2, 14, 5)
            .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();

    private static void write(File file, String text) throws IOException {
        Files.createDirectories(file.getParentFile().toPath());
        Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
    }

    private static String text(File file) throws IOException {
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    @BeforeEach
    void aReleaseProtegeWasClosedDuring() throws IOException {
        root = new File(temp, "eggboil");
        for (Map.Entry<String, byte[]> file : Goldens.seedTree("eggboil").entrySet()) {
            File target = new File(root, file.getKey());
            Files.createDirectories(target.getParentFile().toPath());
            Files.write(target.toPath(), file.getValue());
        }
        File ontology = new File(root, "src/ontology");
        edit = new File(ontology, "eggboil-edit.owl");
        module = new File(ontology, "imports/egg_import.owl");
        released = new File(root, "eggboil.owl");
        write(module, "the module before the release");
        copy = ReleaseSnapshot.take(root, ontology, edit);
        // The release's run: the module refreshed, a release file written - and Protégé closed.
        write(module, "the module refreshed");
        write(released, "the release file");
        ReleaseSnapshot.Mark.write(ReleaseSnapshot.markBeside(edit), "1.2.0", started,
                copy.folder(), edit);
    }

    @AfterEach
    void theCopyGoes() {
        copy.discard();
    }

    /** git is not asked while the copy is there. */
    private static ProcessRunner.Runner noGit() {
        return new ProcessRunner.Runner() {
            @Override
            public ProcessRunner.Outcome run(File folder, List<String> command, long minutes,
                    ProcessRunner.Sink sink) throws IOException {
                throw new IOException("git was asked: " + command);
            }
        };
    }

    private static ProcessRunner.Runner gitSaying(final String... status) {
        return new ProcessRunner.Runner() {
            @Override
            public ProcessRunner.Outcome run(File folder, List<String> command, long minutes,
                    ProcessRunner.Sink sink) {
                List<String> lines = new ArrayList<String>(Arrays.asList("## main"));
                lines.addAll(Arrays.asList(status));
                return new ProcessRunner.Outcome(0, lines, false);
            }
        };
    }

    @Test
    void anUnfinishedReleaseIsSaidWithTheFilesItChanged() throws IOException {
        Question question = UnfinishedReleaseNotice.decide(edit, noGit());

        assertNotNull(question, "asked when the edit file opens");
        assertTrue(question.text().startsWith("A release of 1.2.0 began on 2 December at 14:05 "
                + "and did not finish: Protégé was closed during it."), question.text());
        assertEquals(Arrays.asList("eggboil.owl", "src/ontology/imports/egg_import.owl"),
                question.files(), "the files not as they were, as the copy and the project "
                        + "compare now - never the edit file");
        for (String file : question.files()) {
            assertTrue(question.text().contains(file), question.text());
        }
        assertEquals(Arrays.asList(Answer.PUT_BACK, Answer.KEEP, Answer.LATER),
                question.answers());
        assertNotNull(UnfinishedReleaseNotice.decide(released, noGit()),
                "asked when a release file of the project opens");
        assertNotNull(UnfinishedReleaseNotice.decide(module, noGit()),
                "and an import module");
    }

    @Test
    void putThemBackRestoresAndTakesTheMarkAway() throws IOException {
        String said = UnfinishedReleaseNotice.answer(
                UnfinishedReleaseNotice.decide(edit, noGit()), Answer.PUT_BACK);

        assertEquals("the module before the release", text(module));
        assertFalse(released.exists(), "the file the run made is gone");
        assertFalse(ReleaseSnapshot.markBeside(edit).exists(), "the mark is taken away");
        assertFalse(copy.folder().exists(), "and the copy");
        assertTrue(said.contains("2 files"), said);
        assertNull(UnfinishedReleaseNotice.decide(edit, noGit()), "not asked again");
    }

    @Test
    void keepThemTakesTheMarkAway() throws IOException {
        UnfinishedReleaseNotice.answer(UnfinishedReleaseNotice.decide(edit, noGit()),
                Answer.KEEP);

        assertEquals("the module refreshed", text(module));
        assertTrue(released.exists(), "kept as the run left it");
        assertFalse(ReleaseSnapshot.markBeside(edit).exists());
        assertFalse(copy.folder().exists());
        assertNull(UnfinishedReleaseNotice.decide(edit, noGit()), "not asked again");
    }

    @Test
    void laterAsksAgain() throws IOException {
        assertNull(UnfinishedReleaseNotice.answer(UnfinishedReleaseNotice.decide(edit, noGit()),
                Answer.LATER));

        assertEquals("the module refreshed", text(module));
        assertTrue(ReleaseSnapshot.markBeside(edit).exists(), "the mark stays");
        assertNotNull(UnfinishedReleaseNotice.decide(edit, noGit()), "asked at the next opening");
    }

    /**
     * Put them back gives back what the run changed, and nothing done after Later (1.157.0's
     * review, finding 1). The run's files are those the question found when it was first asked,
     * each as it was then. One changed after that, and one made after it, are the person's: kept
     * as they are whatever the answer, and named.
     */
    @Test
    void putThemBackLeavesWhatChangedAfterLater() throws IOException {
        File catalog = new File(root, "src/ontology/catalog-v001.xml");
        assertTrue(catalog.isFile(), "a file the release kept, and its run left alone");
        UnfinishedReleaseNotice.answer(UnfinishedReleaseNotice.decide(edit, noGit()), Answer.LATER);
        // The person works on: the module refreshed again, the catalog edited, a new import.
        write(module, "the person's own refresh");
        write(catalog, "the person's catalog");
        File imported = new File(root, "src/ontology/imports/x_import.owl");
        write(imported, "a module imported after Later");

        Question again = UnfinishedReleaseNotice.decide(edit, noGit());

        assertEquals(Arrays.asList("eggboil.owl"), again.files(),
                "the run's files, still as first found: " + again.text());
        for (String since : new String[] {"src/ontology/catalog-v001.xml",
                "src/ontology/imports/egg_import.owl", "src/ontology/imports/x_import.owl"}) {
            assertTrue(again.text().contains(since), "named as changed since: " + again.text());
        }
        UnfinishedReleaseNotice.answer(again, Answer.PUT_BACK);
        assertFalse(released.exists(), "the run's release file is taken away");
        assertEquals("the person's own refresh", text(module));
        assertEquals("the person's catalog", text(catalog));
        assertTrue(imported.isFile(), "a file made after Later stays");
        assertFalse(ReleaseSnapshot.markBeside(edit).exists(), "the mark is taken away");
    }

    @Test
    void aCopyThatIsGoneSaysGitRestore() throws IOException {
        // The system cleaned its temporary folder before the project was opened again.
        copy.discard();

        Question question = UnfinishedReleaseNotice.decide(edit, gitSaying(
                " M src/ontology/imports/egg_import.owl", "?? notes.txt"));

        assertNotNull(question);
        assertTrue(question.text().contains("is gone"), question.text());
        assertTrue(question.text().contains("git restore"), question.text());
        assertEquals(Arrays.asList("src/ontology/imports/egg_import.owl"), question.files(),
                "what git says is changed - not a file it was never told of");
        assertEquals(Arrays.asList(Answer.KEEP, Answer.LATER), question.answers());
        UnfinishedReleaseNotice.answer(question, Answer.KEEP);
        assertFalse(ReleaseSnapshot.markBeside(edit).exists());
        assertEquals("the module refreshed", text(module));
    }

    @Test
    void aRunningReleaseIsNotAsked() throws IOException {
        // The mark of a release this Protégé runs, kept behind with Keep working.
        File mark = copy.mark("1.2.0", started);
        try {
            assertNull(UnfinishedReleaseNotice.decide(edit, noGit()));
        } finally {
            ReleaseSnapshot.unmark(mark);
        }
    }
}

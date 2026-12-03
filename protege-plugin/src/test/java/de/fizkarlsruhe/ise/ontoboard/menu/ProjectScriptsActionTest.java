package de.fizkarlsruhe.ise.ontoboard.menu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.odk.FileStamps;
import de.fizkarlsruhe.ise.ontoboard.proc.ProcessRunner;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A project script's run, as Project scripts makes it (1.157.0, N44): Stop kills the script the
 * run started - a real one here, since what is tested is whether a real process dies - and
 * Protege reads again what it has open of the files the run wrote, as after Build.
 */
class ProjectScriptsActionTest {

    /** Something that runs long enough to be stopped, on whatever this is. */
    private static List<String> aLongCommand() {
        return System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT)
                .contains("win")
                ? Arrays.asList("cmd", "/c", "ping", "-n", "60", "127.0.0.1")
                : Arrays.asList("sleep", "60");
    }

    @Test
    void stopKillsTheScript() throws Exception {
        ProcessRunner.Cancellation stop = new ProcessRunner.Cancellation();
        AtomicReference<ProjectScriptsWindow.Ran> ran =
                new AtomicReference<ProjectScriptsWindow.Ran>();
        AtomicReference<Exception> failed = new AtomicReference<Exception>();
        CountDownLatch done = new CountDownLatch(1);
        Thread worker = new Thread(() -> {
            try {
                ran.set(ProjectScriptsAction.ran(aLongCommand(), null, line -> { }, stop,
                        ProcessRunner.real(), FileStamps.of(Collections.<File>emptyList()),
                        written -> WhatARunWrote.Done.nothing()));
            } catch (Exception thrown) {
                failed.set(thrown);
            } finally {
                done.countDown();
            }
        }, "project-script-stop-test");
        worker.setDaemon(true);
        long begun = System.currentTimeMillis();
        worker.start();
        // Long enough for the process to exist, far short of its own minute.
        Thread.sleep(600);
        stop.cancel();

        assertTrue(done.await(20, TimeUnit.SECONDS), "the run did not return after Stop");
        assertNotNull(ran.get(), "threw instead of returning: " + failed.get());
        assertTrue(ran.get().outcome().wasCancelled(), ran.get().outcome().toString());
        assertTrue(System.currentTimeMillis() - begun < 30000, "it waited for the script");
    }

    @Test
    void whatTheRunWroteIsReadAgain(@TempDir File folder) throws Exception {
        File open = new File(folder, "pizza.owl");
        Files.write(open.toPath(), "before".getBytes(StandardCharsets.UTF_8));
        FileStamps before = FileStamps.of(Collections.singletonList(open));
        List<String> lines = new ArrayList<String>();
        List<List<File>> readAgain = new ArrayList<List<File>>();
        ProcessRunner.Runner writing = (directory, command, minutes, sink) -> {
            Files.write(open.toPath(), "after, and longer".getBytes(StandardCharsets.UTF_8));
            sink.line("wrote pizza.owl");
            return new ProcessRunner.Outcome(0, Collections.<String>emptyList(), false);
        };

        ProjectScriptsWindow.Ran ran = ProjectScriptsAction.ran(Arrays.asList("tidy"), folder,
                lines::add, new ProcessRunner.Cancellation(), writing, before, written -> {
                    readAgain.add(written);
                    return new WhatARunWrote.Done(written,
                            Collections.singletonList("other.owl could not be read again."));
                });

        assertEquals(Collections.singletonList("wrote pizza.owl"), lines, "the output streamed");
        assertEquals(1, readAgain.size());
        assertEquals("pizza.owl", readAgain.get(0).get(0).getName());
        assertTrue(ran.readAgain().contains("pizza.owl"), ran.readAgain());
        assertEquals(Collections.singletonList("other.owl could not be read again."),
                ran.notRead());
    }

    @Test
    void nothingWrittenIsNothingReadAgain(@TempDir File folder) throws Exception {
        File open = new File(folder, "pizza.owl");
        Files.write(open.toPath(), "as it is".getBytes(StandardCharsets.UTF_8));
        List<List<File>> readAgain = new ArrayList<List<File>>();
        ProjectScriptsWindow.Ran ran = ProjectScriptsAction.ran(Arrays.asList("look"), folder,
                line -> { }, new ProcessRunner.Cancellation(),
                (directory, command, minutes, sink) -> new ProcessRunner.Outcome(0,
                        Collections.<String>emptyList(), false),
                FileStamps.of(Collections.singletonList(open)), written -> {
                    readAgain.add(written);
                    return WhatARunWrote.Done.nothing();
                });

        assertTrue(readAgain.isEmpty(), "Protege was not asked");
        assertNull(ran.readAgain());
        assertTrue(ran.notRead().isEmpty());
    }
}

package de.fizkarlsruhe.ise.ontoboard.menu;

import static de.fizkarlsruhe.ise.ontoboard.menu.FindTermsWindowTest.onTheEventThread;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import de.fizkarlsruhe.ise.ontoboard.odk.ReleaseHistory;
import de.fizkarlsruhe.ise.ontoboard.proc.ProcessRunner;
import de.fizkarlsruhe.ise.ontoboard.tools.Download;
import java.awt.GraphicsEnvironment;
import java.awt.Window;
import java.awt.event.WindowEvent;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.swing.JDialog;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.formats.RDFXMLDocumentFormat;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyManager;

/**
 * N2 (1.158.0), History of a large project, as the user found it on PMDco: "not showing and stuck".
 * Its releases were looked for on the Swing thread before the window opened - two git processes,
 * seconds each on a busy machine - and its table stayed empty until every release and the working
 * copy were read. Now the window opens at once, and each release shows as it is read.
 */
class HistoryActionTest {

    private static final String DEMO = "https://example.org/demo#";
    private static final OWLDataFactory DF = OWLManager.getOWLDataFactory();

    @BeforeEach
    void display() {
        assumeFalse(GraphicsEnvironment.isHeadless(), "the window needs a display");
    }

    @Test
    void theWindowOpensBeforeTheReleasesAreFound(@TempDir File project) throws Exception {
        CountDownLatch found = new CountDownLatch(1);
        HistoryAction history = new HistoryAction();
        history.lister = (root, id) -> {
            waitOn(found);
            return new ReleaseHistory.Listing(Collections.<ReleaseHistory.Entry>emptyList(),
                    Collections.<String>emptyList(), false);
        };
        JDialog dialog = onTheEventThread(() -> history.showFor(null, null, "demo",
                editFile(project), project, workingCopy("A")));
        try {
            onTheEventThread(() -> {
                assertTrue(dialog.isVisible(), "the window is open while its releases are found");
                assertTrue(history.statusText().startsWith("Looking for releases"),
                        history.statusText());
                return null;
            });
        } finally {
            found.countDown();
            onTheEventThread(() -> {
                dialog.dispose();
                return null;
            });
        }
    }

    @Test
    void theFirstReleasesShowBeforeTheLastIsRead(@TempDir File project) throws Exception {
        release(project, "1.0.0", "A");
        release(project, "1.1.0", "A", "B");
        release(project, "1.2.0", "A", "B", "C");
        CountDownLatch last = new CountDownLatch(1);
        HistoryAction history = new HistoryAction();
        history.loader = entry -> {
            if ("1.2.0".equals(entry.version())) {
                waitOn(last);
            }
            return entry.load();
        };
        JDialog dialog = onTheEventThread(() -> history.showFor(null, null, "demo",
                editFile(project), project, workingCopy("A", "B", "C")));
        try {
            until(() -> history.rows() == 2, "the first two releases shown");
            Thread.sleep(300);
            assertEquals(2, (int) onTheEventThread(history::rows), "the last is not read yet");
            last.countDown();
            until(() -> history.rows() == 4, "the three releases and the working copy shown");
        } finally {
            last.countDown();
            onTheEventThread(() -> {
                dialog.dispose();
                return null;
            });
        }
    }

    /**
     * The working copy reasoned apart (N2, 1.158.0): its releases are shown and can be chosen
     * meanwhile, and "Compare without reasoning" ends it, the working copy then shown compared as
     * it is.
     */
    @Test
    void theReleasesCanBeChosenWhileTheWorkingCopyIsReasoned(@TempDir File project)
            throws Exception {
        release(project, "1.0.0", "A");
        release(project, "1.1.0", "A", "B");
        CountDownLatch reasoning = new CountDownLatch(1);
        HistoryAction history = new HistoryAction();
        history.workingCopyReader = (copy, file, newest, stop) -> {
            reasoning.countDown();
            long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
            while (!stop.isStopped() && System.nanoTime() < end) {
                Thread.sleep(20);
            }
            return ReleaseHistory.workingCopyVersion(copy, file, newest, stop);
        };
        JDialog dialog = onTheEventThread(() -> history.showFor(null, null, "demo",
                editFile(project), project, workingCopy("A", "B", "C")));
        try {
            assertTrue(reasoning.await(20, TimeUnit.SECONDS), "the working copy is reasoned");
            until(() -> history.rows() == 2, "the two releases shown");
            onTheEventThread(() -> {
                assertTrue(history.statusText().contains("reasoning"), history.statusText());
                assertTrue(history.stopReasoning().isShowing(),
                        "Compare without reasoning is offered");
                history.table().setRowSelectionInterval(0, 0);
                assertTrue(history.detailsText().contains("1.1.0"),
                        "a release chosen meanwhile shows what changed in it");
                history.stopReasoning().doClick();
                return null;
            });
            until(() -> history.rows() == 3, "the working copy shown once stopped");
            onTheEventThread(() -> {
                assertTrue(history.statusText().contains("compared without reasoning: stopped"),
                        history.statusText());
                assertFalse(history.stopReasoning().isShowing(), "nothing is left to stop");
                return null;
            });
        } finally {
            onTheEventThread(() -> {
                dialog.dispose();
                return null;
            });
        }
    }

    /**
     * A status as long as PMDco's when HermiT did not finish is read whole (1.159.0, Task 3): on
     * a label it was cut at the window's edge - "... HermiT did not finish within 180 seconds.
     * Choose one to see what ..." - and what came after was lost. It wraps, beside "Compare
     * without reasoning" too.
     */
    @Test
    void aLongStatusIsReadWhole(@TempDir File project) throws Exception {
        HistoryAction history = new HistoryAction();
        history.lister = (root, id) -> new ReleaseHistory.Listing(
                Collections.<ReleaseHistory.Entry>emptyList(), Collections.<String>emptyList(),
                false);
        JDialog dialog = onTheEventThread(() -> history.showFor(null, null, "demo",
                editFile(project), project, null));
        try {
            until(() -> !history.statusText().startsWith("Looking for releases"),
                    "the history read");
            onTheEventThread(() -> {
                javax.swing.JComponent line = history.statusLine();
                assertTrue(line instanceof javax.swing.text.JTextComponent,
                        "a status line that wraps: " + line.getClass().getSimpleName());
                javax.swing.text.JTextComponent text = (javax.swing.text.JTextComponent) line;
                text.setText("23 releases, newest first, and the working copy above them - the "
                        + "working copy compared without reasoning: HermiT did not finish "
                        + "within 3 minutes - HermiT did not stop when asked, and runs on in the "
                        + "background until it ends. Choose one to see what changed in it.");
                for (boolean beside : new boolean[] {false, true}) {
                    history.stopReasoning().setVisible(beside);
                    dialog.validate();
                    java.awt.Rectangle end = text.modelToView(text.getDocument().getLength());
                    assertTrue(end != null && end.x <= text.getWidth()
                            && end.y + end.height <= text.getHeight(),
                            "its end, " + end + ", within the line, " + text.getSize()
                                    + (beside ? ", beside Compare without reasoning" : ""));
                }
                return null;
            });
        } finally {
            onTheEventThread(() -> {
                dialog.dispose();
                return null;
            });
        }
    }

    /**
     * The version tags that hold no release are named (N2, 1.158.0), where History said nothing:
     * on PMDco 14 of its 24 tags. The line names the first five, its tooltip every one.
     */
    @Test
    void theTagsLeftOutAreNamed(@TempDir File project) throws Exception {
        List<String> tags = Arrays.asList("v2.0.8", "v2.0.7", "v2.0.6", "v2.0.5", "v2.0.4",
                "v2.0.3", "v2.0.0");
        HistoryAction history = new HistoryAction();
        history.lister = (root, id) -> new ReleaseHistory.Listing(
                Collections.<ReleaseHistory.Entry>emptyList(), tags, false);
        JDialog dialog = onTheEventThread(() -> history.showFor(null, null, "demo",
                editFile(project), project, null));
        try {
            until(() -> !history.leftOutText().isEmpty(), "the tags left out named");
            onTheEventThread(() -> {
                assertEquals("7 tags hold no release of demo at the project's root - no "
                        + "demo.owl, and no file declaring its ontology IRI - and are not "
                        + "listed: v2.0.8, v2.0.7, v2.0.6, v2.0.5, v2.0.4 and 2 more.",
                        history.leftOutText());
                assertTrue(history.leftOutToolTip().contains("v2.0.3, v2.0.0"),
                        history.leftOutToolTip());
                return null;
            });
        } finally {
            onTheEventThread(() -> {
                dialog.dispose();
                return null;
            });
        }
        assertEquals("1 tag holds no demo.owl at the project's root and is not listed: v1.0.0. "
                + "Neither the edit file nor a release named demo.owl declares the ontology's "
                + "IRI, so which of its files would be the release cannot be told.",
                HistoryAction.tagsLeftOutLine("demo", Arrays.asList("v1.0.0"), true));
    }

    /**
     * A repository whose git could not be asked, or did not answer: the window says so, where it
     * listed the folders as if they were every release (1.158.0's Review Focus 1).
     */
    @Test
    void theWindowSaysWhenGitDidNotAnswer(@TempDir File project) throws Exception {
        HistoryAction history = new HistoryAction();
        history.lister = (root, id) -> new ReleaseHistory.Listing(
                Collections.<ReleaseHistory.Entry>emptyList(), Collections.<String>emptyList(),
                false, true);
        JDialog dialog = onTheEventThread(() -> history.showFor(null, null, "demo",
                editFile(project), project, null));
        try {
            until(() -> !history.leftOutText().isEmpty(), "why the tags are not listed");
            onTheEventThread(() -> {
                assertEquals("git could not be asked, or did not answer, which tags hold "
                        + "releases of demo: releases kept only as git tags are not listed.",
                        history.leftOutText());
                return null;
            });
        } finally {
            onTheEventThread(() -> {
                dialog.dispose();
                return null;
            });
        }
    }

    /**
     * N10 (1.159.0), the user's report: PMDco cloned into a folder that belongs to another
     * account - made by a Protege run as administrator - where git refuses to work ("dubious
     * ownership"). History said "No releases yet" and that Release... makes one, of a project
     * with 23 releases; where it looked, what git said and what to do were nowhere.
     */
    @Test
    void noReleasesSaysWhereItLookedAndWhatGitSaid(@TempDir File project, @TempDir File cache)
            throws Exception {
        onGitHub(project);
        String at = project.getAbsolutePath().replace('\\', '/');
        HistoryAction history = new HistoryAction();
        history.lister = (root, id) -> ReleaseHistory.listing(root, id, refused(at), cache);
        JDialog dialog = opened(history, project, null);
        try {
            until(() -> !history.statusText().startsWith("Looking for releases"),
                    "what was found said");
            onTheEventThread(() -> {
                assertEquals("No releases of demo are listed: git refused to work in "
                        + project.getAbsolutePath() + ", so its tags could not be read.",
                        history.statusText());
                String below = history.leftOutText();
                assertTrue(below.contains("dubious ownership"), below);
                assertTrue(below.contains("belongs to another account"), below);
                assertTrue(below.contains("git config --global --add safe.directory " + at),
                        below);
                return null;
            });
        } finally {
            disposed(dialog);
        }
    }

    /** Nothing released yet: the status says where it looked (N10, 1.159.0). */
    @Test
    void noReleasesYetSaysWhereItLooked(@TempDir File project) throws Exception {
        HistoryAction history = new HistoryAction();
        history.lister = (root, id) -> new ReleaseHistory.Listing(
                Collections.<ReleaseHistory.Entry>emptyList(), Collections.<String>emptyList(),
                false);
        JDialog dialog = opened(history, project, null);
        try {
            until(() -> !history.statusText().startsWith("Looking for releases"),
                    "what was found said");
            assertEquals("No releases of demo yet in " + project.getAbsolutePath()
                    + ". A release is a git tag such as v1.0.0 that holds demo.owl, or a copy "
                    + "under releases/. Build and release > Release... makes one, and it will "
                    + "be listed here.", onTheEventThread(history::statusText));
        } finally {
            disposed(dialog);
        }
    }

    /**
     * Releases kept as folders are listed where git refuses to work, and beneath them git's
     * reason and its fix are said, as the tags are not looked at (N10, 1.159.0).
     */
    @Test
    void whereFoldersAreListedGitsRefusalIsSaidBeneath(@TempDir File project,
            @TempDir File cache) throws Exception {
        onGitHub(project);
        release(project, "1.0.0", "A");
        String at = project.getAbsolutePath().replace('\\', '/');
        HistoryAction history = new HistoryAction();
        history.lister = (root, id) -> ReleaseHistory.listing(root, id, refused(at), cache);
        JDialog dialog = opened(history, project, null);
        try {
            until(() -> history.statusText().contains("newest first"), "its release read");
            onTheEventThread(() -> {
                String below = history.leftOutText();
                assertTrue(below.startsWith("Releases kept only as git tags are not listed: git "
                        + "refused to work in " + project.getAbsolutePath()), below);
                assertTrue(below.contains("git config --global --add safe.directory " + at),
                        below);
                return null;
            });
        } finally {
            disposed(dialog);
        }
    }

    /**
     * N10 (1.159.0): PMDco's 23 releases on GitHub carry no files, and "Fetch the whole history
     * from GitHub..." answered that it "has 0 releases with pmdco's file, and History shows every
     * one" - as if History had them all, while it showed none.
     */
    @Test
    void aRepositoryWhoseReleasesCarryNoFilesIsSaidSo(@TempDir File project) throws Exception {
        onGitHub(project);
        release(project, "1.0.0", "A");
        HistoryAction history = new HistoryAction();
        history.gitHub = () -> url -> {
            byte[] releases = ("[{\"tag_name\": \"v1.1.0\", \"draft\": false, \"assets\": []},"
                    + " {\"tag_name\": \"v1.0.0\", \"draft\": false, \"assets\": [{"
                    + "\"name\": \"demo-base.owl\", \"size\": 30, \"browser_download_url\": "
                    + "\"https://github.com/o/demo/releases/download/v1.0.0/demo-base.owl\"}]}]")
                    .getBytes(StandardCharsets.UTF_8);
            return new Download.Opened(new ByteArrayInputStream(releases), releases.length);
        };
        JDialog dialog = opened(history, project, null);
        try {
            until(() -> history.statusText().contains("newest first"), "its release read");
            onTheEventThread(() -> {
                history.fetch().doClick();
                return null;
            });
            until(() -> history.statusText().startsWith("github.com/o/demo has"),
                    "github.com's answer said");
            assertEquals("github.com/o/demo has 2 releases, none with demo.owl attached, so "
                    + "there is nothing to download. History reads the releases from the "
                    + "project's git tags and releases/.",
                    onTheEventThread(history::statusText));
        } finally {
            disposed(dialog);
        }
    }

    /**
     * The 1.158.0 review: the X only hid the window, so nothing it did ended: on PMDco the
     * reasoner went on for its three minutes behind a window nobody saw.
     */
    @Test
    void theXEndsTheReasoning(@TempDir File project) throws Exception {
        release(project, "1.0.0", "A");
        CountDownLatch reasoning = new CountDownLatch(1);
        CountDownLatch ended = new CountDownLatch(1);
        HistoryAction history = new HistoryAction();
        history.workingCopyReader = untilStopped(reasoning, ended);
        JDialog dialog = opened(history, project, workingCopy("A", "B"));
        try {
            assertTrue(reasoning.await(20, TimeUnit.SECONDS), "the working copy is reasoned");
            pressX(dialog);
            assertTrue(ended.await(5, TimeUnit.SECONDS), "closed, its reasoning is stopped");
        } finally {
            disposed(dialog);
        }
    }

    /** Closed while its releases are read: no further one is read, and nothing is reasoned. */
    @Test
    void closedWhileItReadsHistoryReadsNothingMore(@TempDir File project) throws Exception {
        release(project, "1.0.0", "A");
        release(project, "1.1.0", "A", "B");
        release(project, "1.2.0", "A", "B", "C");
        CountDownLatch second = new CountDownLatch(1);
        CountDownLatch goOn = new CountDownLatch(1);
        List<String> after = Collections.synchronizedList(new ArrayList<String>());
        BlockingQueue<String> settled = new LinkedBlockingQueue<String>();
        HistoryAction history = new HistoryAction();
        history.settled = settled::add;
        history.loader = entry -> {
            if ("1.1.0".equals(entry.version())) {
                second.countDown();
                waitOn(goOn);
            } else if ("1.2.0".equals(entry.version())) {
                after.add("1.2.0 read");
            }
            return entry.load();
        };
        history.workingCopyReader = (copy, file, newest, stop) -> {
            after.add("the working copy reasoned");
            return ReleaseHistory.workingCopyVersion(copy, file, newest, stop);
        };
        JDialog dialog = opened(history, project, workingCopy("A", "B", "C"));
        try {
            assertTrue(second.await(20, TimeUnit.SECONDS), "the second release is being read");
            pressX(dialog);
            goOn.countDown();
            // Once the reading is done (1.159.0, Task 2's sweep): a release read after the close
            // was read before that; a reasoning started for the closed window would show its stop.
            assertTrue(settled(settled, "releases", 1), "the reading done");
            assertEquals(Collections.<String>emptyList(), new ArrayList<String>(after));
            assertFalse(onTheEventThread(() -> history.stopReasoning().isVisible()),
                    "a reasoning started for a window that is closed");
        } finally {
            goOn.countDown();
            disposed(dialog);
        }
    }

    /**
     * The menu keeps one History for the whole session, and every window it opened shared its rows:
     * opened again while the first still read, the second listed releases twice (the 1.158.0
     * review). Each window has its own.
     */
    @Test
    void eachWindowListsItsOwnReleases(@TempDir File project) throws Exception {
        release(project, "1.0.0", "A");
        release(project, "1.1.0", "A", "B");
        release(project, "1.2.0", "A", "B", "C");
        CountDownLatch goOn = new CountDownLatch(1);
        AtomicBoolean held = new AtomicBoolean();
        HistoryAction menu = new HistoryAction();
        menu.loader = entry -> {
            if ("1.1.0".equals(entry.version()) && held.compareAndSet(false, true)) {
                waitOn(goOn);
            }
            return entry.load();
        };
        List<String> every = Arrays.asList(ReleaseHistory.WORKING_COPY, "1.2.0", "1.1.0", "1.0.0");
        HistoryAction first = menu.another();
        JDialog one = opened(first, project, workingCopy("A", "B", "C"));
        JDialog two = null;
        try {
            until(() -> first.rows() == 1, "the first window's first release");
            HistoryAction second = menu.another();
            two = opened(second, project, workingCopy("A", "B", "C"));
            until(() -> second.statusText().contains("newest first"), "the second window's, all");
            goOn.countDown();
            until(() -> first.rows() >= 4 && first.statusText().contains("newest first"),
                    "the first window's, all");
            Thread.sleep(1000);
            assertEquals(every, onTheEventThread(() -> names(second)), "the second window");
            assertEquals(every, onTheEventThread(() -> names(first)), "the first window");
        } finally {
            goOn.countDown();
            disposed(one);
            disposed(two);
        }
    }

    /**
     * Read again, as a fetch from GitHub does at its end: the reasoning before it ends, and what it
     * would have shown does not come into the new list.
     */
    @Test
    void readingAgainEndsTheReasoningBefore(@TempDir File project) throws Exception {
        release(project, "1.0.0", "A");
        CountDownLatch reasoning = new CountDownLatch(1);
        CountDownLatch ended = new CountDownLatch(1);
        HistoryAction.WorkingCopyReader slow = untilStopped(reasoning, ended);
        AtomicBoolean again = new AtomicBoolean();
        BlockingQueue<String> settled = new LinkedBlockingQueue<String>();
        HistoryAction history = new HistoryAction();
        history.settled = settled::add;
        history.workingCopyReader = (copy, file, newest, stop) -> again.compareAndSet(false, true)
                ? slow.read(copy, file, newest, stop)
                : ReleaseHistory.workingCopyVersion(copy, file, newest, stop);
        JDialog dialog = opened(history, project, workingCopy("A", "B"));
        try {
            assertTrue(reasoning.await(20, TimeUnit.SECONDS), "the working copy is reasoned");
            onTheEventThread(() -> {
                history.find("demo", editFile(project), project);
                return null;
            });
            assertTrue(ended.await(5, TimeUnit.SECONDS), "the reasoning before is stopped");
            until(() -> history.statusText().contains("newest first"), "the history read again");
            // Both reasonings done, the one before too (1.159.0, Task 2's sweep): what it would
            // have shown has had its chance to come in.
            assertTrue(settled(settled, "reasoning", 2), "both reasonings done");
            assertEquals(Arrays.asList(ReleaseHistory.WORKING_COPY, "1.0.0"),
                    onTheEventThread(() -> names(history)));
            assertFalse(onTheEventThread(() -> history.stopReasoning().isShowing()),
                    "nothing is left to stop");
        } finally {
            disposed(dialog);
        }
    }

    /** What it offers to fetch is what the list lacks, so it waits for the list. */
    @Test
    void fetchingFromGitHubWaitsForTheReleasesHere(@TempDir File project) throws Exception {
        onGitHub(project);
        release(project, "1.0.0", "A");
        CountDownLatch goOn = new CountDownLatch(1);
        HistoryAction history = new HistoryAction();
        history.loader = entry -> {
            waitOn(goOn);
            return entry.load();
        };
        JDialog dialog = opened(history, project, null);
        try {
            until(() -> history.statusText().startsWith("Read 0 of 1"), "its release being read");
            assertFalse(onTheEventThread(() -> history.fetch().isEnabled()),
                    "off while the releases are read");
            goOn.countDown();
            until(() -> history.fetch().isEnabled(), "on once they are");
        } finally {
            goOn.countDown();
            disposed(dialog);
        }
    }

    /** Closed while github.com is asked: no question comes up for a window that is gone. */
    @Test
    void closedWhileGitHubIsAskedItAsksThePersonNothing(@TempDir File project) throws Exception {
        onGitHub(project);
        release(project, "1.0.0", "A");
        CountDownLatch asked = new CountDownLatch(1);
        CountDownLatch answer = new CountDownLatch(1);
        BlockingQueue<String> settled = new LinkedBlockingQueue<String>();
        HistoryAction history = new HistoryAction();
        history.settled = settled::add;
        history.gitHub = () -> url -> {
            asked.countDown();
            waitOn(answer);
            byte[] releases = ("[{\"tag_name\": \"v1.1.0\", \"draft\": false, \"assets\": [{"
                    + "\"name\": \"demo.owl\", \"size\": 30, \"browser_download_url\": "
                    + "\"https://github.com/o/demo/releases/download/v1.1.0/demo.owl\"}]}]")
                    .getBytes(StandardCharsets.UTF_8);
            return new Download.Opened(new ByteArrayInputStream(releases), releases.length);
        };
        JDialog dialog = opened(history, project, null);
        try {
            until(() -> history.statusText().contains("newest first"), "its release read");
            onTheEventThread(() -> {
                history.fetch().doClick();
                return null;
            });
            assertTrue(asked.await(20, TimeUnit.SECONDS), "github.com is asked");
            pressX(dialog);
            answer.countDown();
            // Until the answer's worker is done, or a question shows (1.159.0, Task 2's sweep): a
            // question asked in its place would hold that worker until it is answered.
            Window question = null;
            boolean done = false;
            long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
            while (!done && question == null && System.nanoTime() < end) {
                done = "github".equals(settled.poll(25, TimeUnit.MILLISECONDS));
                question = onTheEventThread(() -> showing("Fetch the history from GitHub"));
            }
            disposed(question);
            assertNull(question, "a question about a window that is closed");
            assertTrue(done, "github.com's answer taken");
        } finally {
            answer.countDown();
            disposed(dialog);
        }
    }

    /**
     * M38 (1.160.0): git refused to say which tags hold releases, and no release was found
     * otherwise. The working copy has nothing to be compared with: it is not a "first release",
     * and the project may have many.
     */
    @Test
    void noReadableReleaseIsNotAFirstRelease(@TempDir File project) throws Exception {
        HistoryAction history = new HistoryAction();
        history.lister = (root, id) -> new ReleaseHistory.Listing(
                Collections.<ReleaseHistory.Entry>emptyList(), Collections.<String>emptyList(),
                false, true);
        JDialog dialog = opened(history, project, workingCopy("A", "B"));
        try {
            until(() -> history.rows() == 1, "the working copy listed");
            onTheEventThread(() -> {
                history.table().setRowSelectionInterval(0, 0);
                return null;
            });
            until(() -> !history.detailsText().isEmpty(), "the working copy described");
            onTheEventThread(() -> {
                assertEquals("Nothing to compare with: no release could be read",
                        history.table().getValueAt(0, history.table().getColumnCount() - 1));
                assertTrue(history.detailsText().contains("Nothing to compare with: no release"
                        + " could be read"), history.detailsText());
                assertFalse(history.detailsText().toLowerCase(java.util.Locale.ROOT)
                        .contains("first release"), history.detailsText());
                return null;
            });
        } finally {
            disposed(dialog);
        }
    }

    /** A working copy's reasoning that goes on until it is stopped, or for ten seconds. */
    private static HistoryAction.WorkingCopyReader untilStopped(CountDownLatch started,
            CountDownLatch stopped) {
        return (copy, file, newest, stop) -> {
            started.countDown();
            long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            while (!stop.isStopped() && System.nanoTime() < end) {
                Thread.sleep(20);
            }
            if (stop.isStopped()) {
                stopped.countDown();
            }
            return ReleaseHistory.workingCopyVersion(copy, file, newest, stop);
        };
    }

    private static JDialog opened(HistoryAction history, File project, OWLOntology copy)
            throws Exception {
        return onTheEventThread(() -> history.showFor(null, null, "demo", editFile(project),
                project, copy));
    }

    /**
     * Whether {@code what} is told {@code times} times within 20 seconds, by {@link
     * HistoryAction#settled}; what else is told is passed over.
     */
    private static boolean settled(BlockingQueue<String> told, String what, int times)
            throws InterruptedException {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        int seen = 0;
        while (seen < times) {
            long left = end - System.nanoTime();
            String next = left > 0 ? told.poll(left, TimeUnit.NANOSECONDS) : null;
            if (next == null) {
                return false;
            }
            if (what.equals(next)) {
                seen++;
            }
        }
        return true;
    }

    /** The window's X, as the window system presses it; the closing has been heard on return. */
    private static void pressX(JDialog dialog) throws Exception {
        onTheEventThread(() -> {
            dialog.dispatchEvent(new WindowEvent(dialog, WindowEvent.WINDOW_CLOSING));
            return null;
        });
        onTheEventThread(() -> null);
    }

    private static void disposed(Window window) throws Exception {
        onTheEventThread(() -> {
            if (window != null) {
                window.dispose();
            }
            return null;
        });
    }

    private static Window showing(String title) {
        for (Window window : Window.getWindows()) {
            if (window.isShowing() && window instanceof JDialog
                    && title.equals(((JDialog) window).getTitle())) {
                return window;
            }
        }
        return null;
    }

    /** The versions listed, from the top. */
    private static List<String> names(HistoryAction history) {
        List<String> names = new ArrayList<String>();
        for (int row = 0; row < history.table().getRowCount(); row++) {
            names.add(String.valueOf(history.table().getValueAt(row, 0)));
        }
        return names;
    }

    /** git as it answers in a folder that belongs to another account (N10, 1.159.0). */
    private static ProcessRunner.Runner refused(String at) {
        return (folder, command, minutes, sink) -> new ProcessRunner.Outcome(128, Arrays.asList(
                "fatal: detected dubious ownership in repository at '" + at + "'",
                "'" + at + "' is owned by:",
                "\t'S-1-5-32-544'",
                "but the current user is:",
                "\t'S-1-5-21-1111111111-2222222222-3333333333-1001'",
                "To add an exception for this directory, call:",
                "",
                "\tgit config --global --add safe.directory " + at), false);
    }

    /** The project's origin is on github.com, as its repository's configuration says. */
    private static void onGitHub(File project) throws Exception {
        File git = new File(project, ".git");
        assertTrue(git.mkdirs());
        Files.write(new File(git, "config").toPath(), ("[remote \"origin\"]\n"
                + "\turl = https://github.com/o/demo.git\n").getBytes(StandardCharsets.UTF_8));
    }

    private static void waitOn(CountDownLatch latch) {
        try {
            latch.await(30, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private static void until(Callable<Boolean> condition, String what) throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (!onTheEventThread(condition)) {
            assertTrue(System.nanoTime() < end, "never: " + what);
            Thread.sleep(25);
        }
    }

    private static File editFile(File project) {
        return new File(new File(new File(project, "src"), "ontology"), "demo-edit.owl");
    }

    private static OWLOntology workingCopy(String... classes) throws Exception {
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLOntology ontology = manager.createOntology(IRI.create("https://example.org/demo.owl"));
        for (String name : classes) {
            manager.addAxiom(ontology,
                    DF.getOWLDeclarationAxiom(DF.getOWLClass(IRI.create(DEMO + name))));
        }
        return ontology;
    }

    /** A release as OntoBoard keeps it: releases/<version>/demo.owl. */
    private static void release(File project, String version, String... classes)
            throws Exception {
        OWLOntology ontology = workingCopy(classes);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ontology.getOWLOntologyManager().saveOntology(ontology, new RDFXMLDocumentFormat(), out);
        File file = new File(new File(new File(project, "releases"), version), "demo.owl");
        assertTrue(file.getParentFile().mkdirs());
        Files.write(file.toPath(), out.toByteArray());
    }
}

package de.fizkarlsruhe.ise.ontoboard.menu;

import static de.fizkarlsruhe.ise.ontoboard.menu.FindTermsWindowTest.onTheEventThread;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import de.fizkarlsruhe.ise.ontoboard.odk.ReleaseHistory;
import java.awt.GraphicsEnvironment;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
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
